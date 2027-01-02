# Architecture

The namespaces, the data flow and where to look. Read the entries your step touches, not the whole file. The rules a
later step could break are in [conventions.md](conventions.md); the decisions and their reasons are in
[PLAN.md](../PLAN.md). Keep an entry current when its namespace changes.

## Namespaces (src/clj)
- api: JSON API under /api + static files, 127.0.0.1 only: the route table (`routes`, a function per group: `plan-routes`, `peak-routes`, …),
  server start/stop, `-main` entry point
  - api.jobs: the background sync/Coros/history jobs and their state (`sync-state`); after the guided setup the history follows the sync by itself · api.security: which requests may
    call the API (other websites, dashboard token, main athlete only) · api.http: JSON responses, request body, 400/500 handling
- app: installed app: version/updates, autostart, restart, :pending actions in config.edn
- paths: app/data folder resolution, lock file, server mode + allowed hosts (docs/server.md);
  data folder and config.edn readable by their owner only (POSIX); `instance`: an extra
  athlete on a server (installer/add-athlete.sh) gets its own config-<name>.edn, data (athletes/<name>/data),
  Garmin/Coros logins and dashboard token (`per-instance`); only the Claude key and sync.lock (syncs take turns) are shared.
  One app serves all athletes: athletes.edn in the app folder lists name + port, `server-athletes`, started by `api/-main --server`
  (without it, $COACH_INSTANCE runs one app per athlete as before)
- context: the current athlete (`*athlete*`, bound per request/job: `with-athlete`, `athlete-fn` for executors; futures carry it) and
  `per-athlete-atom`, an atom with one value per athlete. State that is per athlete (sync state, DB handles, language, tokens) uses it;
  a new global `atom` that holds an athlete's data must too
- push: sends one planned workout to Garmin Connect (upload + schedule) or the COROS schedule, on the athlete's button press only; Garmin on its own
  write-only server (`garmin-mcp/write-tools`, refused while a sync runs), COROS via `coros-mcp/call-write`; remembers what was sent so resending replaces it
  · a saved route (S27, `garmin-route!`, `coros-route!`): a private Garmin course queued for the device (state `course-device`), the earlier
  one deleted after the new one arrived; a GPX in COROS's route library, where an earlier copy stays
- garmin-courses: runs `resources/garmin/courses.py` in the pinned garmin_mcp's environment (uvx) with the athlete's login: JSON lines, four commands
  (devices, create, delete, queue). Needed as garmin_mcp loses a course's heights and can't queue one · device-course: pure, a route as Garmin's
  course and COROS's GPX, thinned
- device-workout: pure, a planned session's blocks as a Garmin workout / COROS course, and `sendable`
- source: `DataSource` protocol (read-only), `HealthSource` (sleep breathing history, weigh-ins, acclimation, strength sets),
  `LapSource` (the laps of one activity), `ActivitySource` for activity-only sources · garmin-mcp: DataSource over a local garmin_mcp server · mcp: minimal MCP client (stdio, Streamable HTTP)
- coros-mcp: ActivitySource over COROS's official remote MCP server (rides from FIT files) · coros-auth: Coros OAuth (PKCE, token in ~/.config/coach/coros.json) · fit: FIT file decoding (Garmin FIT SDK)
- sync: incremental + backfill from a DataSource into the DB (upserts; tables `weigh_ins`, `acclimation`, `exercise_sets`: 20
  strength activities a round, "[]" = checked, none; `activity_laps`: 40 a sync, last of all, newest first; COROS laps come with the FIT file, and go to the same ride on Garmin if that has none but automatic ones). `load-history!` loads the
  `plan-weeks` (18, S40) before the first sync completely, scores included, then calls `on-plan-weeks`, then the rest; `history-loaded?` is its end · sync.sources: rides from activity-only sources (`activities-only!`, `coros!`), merged with the same ride on Garmin
- deleted: activities the athlete deleted, only here: `delete!` moves the row from `activities` to `deleted_activities`, `restore!` moves it back; what
  belongs to it stays under its id. `kept` is the SQL for queries that read such a table without `activities`. Both sync paths look there too
- db: SQLite schema/queries; raw source JSON kept on every row
- metrics: pure TSS/NP/IF/CTL/ATL/TSB, power curve/eFTP/cycling VO2 max etc. · analysis: glue between db and metrics, API queries, eFTP stored as bike FTP (source "estimate")
- overview: everything behind the dashboard start page (/api/overview)
- year: pure, the year in review's numbers (totals against the same dates of the year before, sports, months, weekdays,
  streaks, biggest activities; hours are elapsed time, as on Today; `peaks`: the summits reached; `drawing`: the tracks of
  the busiest area as thinned lines; `fitness`, `power`, `running`, `zones`: what the training did, start and end of the year
  by `start-end`; `recovery`: sleep, steps, resting heart rate and HRV; `coach`: planned sessions, RPE, adjustments, notes) ·
  year-data: its DB glue, rows through `overview/activity`, peaks through `peaks/peaks-by-ids`, CTL through `analysis/pmc`,
  planned sessions through `plan/workouts`, the FTP estimates, measured VO2 max, race predictions, health days, adjustments
  and coach's notes from their tables; answers `/api/year/:year` and, fetched apart because it is large, `/api/year/:year/tracks`
- animation: pure, what the animations of a time frame are drawn from: `groups` (weeks, months or years, at most 24), the
  city One way begins in, and `answer`: the activities with their totals and shapes, never a coordinate or name of a place
  passed (`:start` is only the nearest listed city) · animation-data: its DB glue, answers `/api/animation?from=&to=`
  and, with the real routes of each place, `/api/animation/places` (`places`, for the one animation on a map)
- readiness: pure morning readiness check · adapt: signals that the plan should adapt. Sleep breathing rate and SpO2 are judged
  against the athlete's own 60 days (`analysis/wellness-with-limits`, limits in metrics.clj)
- **Data the device never measured is hidden**: `analysis/available` (any value in the last 180 days) is sent as `:has` with
  /api/overview and /api/day; a metric not in it has no card, chart or tile (`ui/has?`; `ui/measured?` for cards that appear only
  with data), while one missed day stays visible as a gap ("—"). A value the app estimates counts. Activity tiles without a
  value are left out. New UI for optional data follows the same rule
- readiness-score: pure, Garmin's training readiness rebuilt from raw data (six factors + combination, `fit`) · readiness-estimate: its DB glue, shown when Garmin has no score, refit after each sync, CLI `compare`
- epoc: pure, Garmin-style training load (peak EPOC) from HR or power, acute load · load-model: its DB glue, fitted to Garmin's loads (refit every 20 new ones), power calibration, CLI `compare`; gives rides Garmin never saw (Coros) `activity_metrics.load_est`
- cycle: pure, opt-in cycle tracking (women only): period starts (athlete's log wins over Garmin's), typical length, phase per day (counted from
  the last start, so ovulation/luteal are estimates; hormonal contraception → bleeding days only), `predict`, `flags` (missed/irregular periods, heavy
  bleeding: a prompt to see a doctor, never a diagnosis), `patterns` (her own HRV/RHR/symptom/RPE by phase over six cycles; the planner and
  readiness use it from 3 cycles), `context` for the planner · cycle-data: its DB glue: profile (`sex_override`, `cycle_tracking`,
  `contraception` in sync_state; effective sex is the override else Garmin's, never used for hrTSS), `cycle_log` (athlete: period start + end (the logged end shortens or lengthens the menstrual phase and fills the bleeding days), flow, severity symptoms, yes/no `tags` in groups mood/sex/discharge/other; only mood + illness tags reach the planner) + `cycle_days` (Garmin,
  `CycleSource`/`get_menstrual_calendar_data`, parser `garmin-mcp/cycle-rows` guesses the undocumented shape), `sync!`, `overview` (Today card and Day page), `days` (calendar), `summary` (Trends, `/api/cycle/summary`: stats, history rows, `symptom-map` by cycle day, phase days, patterns; shown as tiles, a bar per cycle with the usual 21–35 band, a symptom heatmap and HRV/RHR by phase). Everything is
  off unless female + tracking on. Evidence says no phase-based periodization: the planner's `cycle-rules` (added to the system prompt only when the
  data has `menstrual_cycle`) adapt to logged symptoms and individual readiness, not to the phase alone
- strength (cljc): the strength program (S31, pure): `exercises` (25 ids with movement, step, equipment), `phases` from the weeks to the goal,
  `target` (next time's sets, repetitions and weight from the logs), `error` and `warnings` of a program, `with-details` (what of Claude's answer
  counts as changed) · strength-sports: pure, the app's own suggestion and its science per main sport · strength-session: pure, the session being
  written down, also short, swapped or skipped for one day (`swap-today`, `skip-today`: the program stays) · exercise-texts: the words of each exercise · strength-data: their DB glue. Tables `strength_programs` (`writing`, `failed`, `proposed`,
  `active`, `accepted`, `ended`; a change of the program is a row with `change_of`) and `strength_logs` (the id comes from the phone, so a
  log sent twice is one). Weights are worked out from the logs on reading; only what the athlete set by hand is stored (`:set_at`). A log ticks off
  the day's planned gym session, and log and recording of a day are one entry (`logs-of-activities`). `planned-letters` says which planned
  session is A or B (one planned for the upper body never gets the leg session), `day-sessions` what an earlier day asked for, `planner-context` is what the week planner gets · strength-plan: Claude's proposal or change (task `strength_plan`);
  exercises outside the list or without the equipment are left out, those marked always in stay
- gear (cljc): wear of bikes, their parts and shoes (S24, pure): the items to add with their published ranges, `next-check`, `learned` (weights
  1, 2 and 1/2), `gear-for` (the default of an activity's day), `things-for` (the other things it counts for) · gear-data: its DB glue. Tables `gear`, `gear_parts` (a replacement ends a row and
  starts the next), `activity_gear` (stored per activity, so another default never changes old ones), `activity_things` (any number of other things
  per activity; `used` 0 is a "no" that stays); `assign-new!` runs after each sync
- eating (cljc): what and how much to eat on a day (S33, pure): `ways` of eating, `foods` with values of the Swiss Food Composition Database and tags
  of what they contain, `need` (level and band of carbohydrate from the day's sessions and the next day's), `during`, `meals` (ideas to swap, a carbohydrate label, placed around the training by its `:slot`), `nutrients`,
  `supplements`, `from-summary` (makes the athlete overview's `eating` safe). No calorie target, on purpose. Evidence: [research/eating.md](research/eating.md)
  · eating-data: its DB glue: the switches (state keys `eating`, `eating_grams`, both per athlete), `page` (`GET/PUT /api/eating`), `today-card`
  (in the overview), `how` (the way of eating for the Athlete page, `:eats` of `GET /api/athlete`) and `for-chat` (what Ask the coach gets, only while it is on). It also knows the goal race (`race`), counts it on its day and has the two days before filled up (`:loading?`). `who` works out the g an hour the athlete is used to (`:used`)
- recipes (cljc): the 36 recipes (S35, pure) with their `foods` per 100 g (carbohydrate, protein and what `good-for` names), `for-meal` (which fit the way
  of eating, favourites first, then in turn by day), `fitted` (stand-ins for what is avoided), `cook` (weighed for the meal's `:target` of `eating/meals`,
  the others at the table get `usual`; `:share` is the athlete's part of the pan), `steps` (a text's "[milk=milk|plant drink]" names the food that goes in) and `listing` (search and filters of the list page)
  · eating-data holds the settings: state keys `eating_recipes` (the switch), `recipe_people` and `recipe_marks` (by recipe id, "favourite" or
  "hidden"), all per athlete, changed with `PUT /api/recipes`; `:recipes` of `GET /api/eating` carries them, the weighing happens in the browser
- fuel (cljc): food and drink for a long session or the goal race (S34, pure): `plan`, from `select` (own fuels, then `suggestions`; `verdicts` from
  what went well or badly), `fluid` (the weather, own sweat tests), `practised` and `target` (g an hour, starting from what the stomach is used to) and
  `pack` (whole bottles and pieces). The g an hour are those of `eating/during`, and `eating/start-g` picks the one in them for the plan and the day's meals. Evidence: [research/eating.md](research/eating.md)
  · fuel-data: its DB glue: `session-plan` (`GET /api/fuel?session=`), `race-plan`, `page` (`:fuel` of `GET /api/eating`), `with-choices` (what "How did it go?"
  offers to tap) and `save!` (`PUT /api/fuel`). State keys, all per athlete: `fuel_tests`, `fuel_usual`, `fuel_weather` (by session, `w` and its id, or `race-` and its date),
  `fuel_restored`. What was eaten is in `activity_feedback` (`fuel_items`, `stomach`). Own fuels come from the athlete overview (`eating.fuels`)
- stretching (cljc): pure, the 15 stretches, the routines and which fit a main sport, what the athlete changed (`toggle`, `take-out`, `put-in`),
  a routine's `steps` and length, and the guided mode (`start`, `tick`) · stretch-texts (cljc): their words and the evidence · stretching-data: the
  choices (table `stretch_prefs`, one JSON row) and what Claude is told and may answer (`guide`, `schema`, `rows`). A routine lies in
  `planned_workouts` as `STRETCH_…`, but `plan/workouts` leaves it out and `plan/stretches` returns it, so no rule, load, signal or push sees it
- main-sport: pure, `sports` defines running, cycling, mountain, swimming, triathlon and duathlon plans. `combined` builds
  the last two entries from cycling and running (`:parts`), adding swimming for triathlon. Each entry sets the available sessions,
  Claude's instructions (`fill`), field names, limits and texts. Only `:mountain` sets `:climbing?` to plan and check
  ascent. Swimming and triathlon set `:sets?` for swim steps in metres (`distance_m`) with pace per 100 m (`swim_pace`).
  The athlete's main sport comes from `athlete/sport`. Requests name it unless it's running (`in-context`).
  Batch answers are checked against the sport of the original request (`of-request`)
- plan-rules: pure checks of a week against training-principles.md (warnings only) and the session library (`sessions`).
  `combined-warnings` checks the week as a whole and each sport separately, including whether a brick run has a ride
  in the same slot. `together` groups the pair for counting hard sessions. See `plan/with-done` for recording matches
- season: date helpers + week position in the season, and when a block without a race ends (`block-ending?`)
- season-plan: Claude drafts every week to race day or, for an athlete without a race date (`target!`), a block of 12 weeks
  (`block-weeks`, `block-phases`: no taper, no race week). `next-block?` says when the pages offer the next one; the draft starts
  only on the athlete's click and keeps the weeks that are left (`current_block`)
- plan: storage for weeks, proposals and accepted workouts. Both `proposal_items` and `planned_workouts` store planned
  ascent in metres in `ascent_m`. The athlete's own sessions are rows too, their ID (`OWN_RIDE_EASY`, `plan-rules/own-sessions`)
  carries sport and effort. `activity_plan` holds the athlete's corrections (activity → session, NULL = extra); `with-done` takes
  them first, then own sessions by the closest time (`own-matches`), then the rest. `extras`: the recorded activities that came on top
  · planner: Claude week proposals, adjustments, session structure. `suggest-around!` starts the adjustment after an own session
  changed (routes `POST /api/plan/workouts`, `PUT /api/plan/workouts/:id/own`), `check!` the one after unplanned training
- coach-chat: Ask the coach (`#/coach`, `POST /api/coach/chat`): answers from the planner's context + signals + notes; it never changes the plan, it only
  returns an `adjust_note` the athlete can send to the normal adjustment (review/accept on the Plan page)
- debrief: the coach's short note per workout (`activity_debriefs`; half-price batch after each sync via `jobs/notes-soon!`, instant on a click or
  `POST /api/activities/:id/debrief`); shown on the activity page and Today, its takeaway goes into the planner context as `:coach_note`
- claude: every Claude call (`request`, half-price batches), API key, shared system prompt (`knowledge`/`principles`: training-principles.md
  and athlete.md). `unsent-sections` filters out rules specific to other main sports using each entry's `:sections`.
  [research/sport-training.md](research/sport-training.md) gives the evidence and sources for the sport sections
  and the 5K rules. The app doesn't read it
- year-review: Claude's review of a year, on the athlete's click (table `year_reviews`, `POST /api/year/:year/review`):
  `context` is all Claude sees of the year and is stored with the text, so `shown` knows when the numbers have moved;
  `with-review` adds it to the answer of `/api/year/:year`, which the page polls while it is pending
- models: the offered lines (Fable, Opus, Sonnet, Haiku) and the model of each in use (`current`): the bundled one or a newer one the
  app moved to. `check!` runs once a day in the main athlete's app (`api/start-model-checker!`, not with `--no-sync`): the API's model
  list, a made-up test request that the new model must answer itself, then the switch. When the API rejects the new model later,
  `claude/request` sends the request once more on the model before and, if that answers, goes back (`go-back!`); a rejected batch
  request only makes the app test the model again, once a day (`recheck!`), and go back if it fails. State: `claude-models.edn` in the
  app folder, shared by all athletes, changed under `paths/with-lock`
- ai-settings: line of models/effort/delivery per task (`tasks`, `defaults`) · costs: per-request Claude cost log, `prices`, `price-of`
  (a model without a price gets its predecessor's, marked as an estimate), `credit` (the monthly API credit of Claude Max: a switch in
  `claude-credit.edn`, for all athletes, and what they spent in 31 days; anything unknown counts as used up). While it lasts, `ai-settings/in-use` gives the better models
- translate: translates Claude's texts once into all languages (translations table)
- athlete: athlete.md read/save/backup, `settings` and the main sport (`sport`) from its overview; the last known sport holds
  while a changed text has no overview yet · athlete-chat: editing athlete.md as a chat with Claude. `system-intro`
  tells Claude how to identify the main sport and extract separate thresholds for running and cycling
- interview: the same route (`POST /api/athlete/chat`) while there is no athlete.md. Claude asks a new athlete, with what the app has
  recorded (`recorded`), and proposes the whole file. The server saves nothing: the page (views/interview) keeps the proposal and
  sends it back as `draft`, which Claude edits further · first-question: pure, the fixed opening, shown by the page and sent by the server
- auth: Garmin login expiry countdown · backup: zip snapshots of DB + athlete docs
- peaks: peak bagging, komoot-style. **The peaks are the summits of the Kirmse/de Ferranti world prominence dataset (2023, every
  summit ≥ 30 m prominence); we calculate no heights or prominences ourselves (only positions are refined, see Snapping).** The dataset is cut into 10° blocks (`make prominence-data`,
  dev/prominence_data.clj) and, with `official-ch.csv.gz` (swisstopo's swissNAMES3D summits, `make official-names`), uploaded as
  assets of the GitHub release `peaks-data-2023` of this repo (`peaks/data-url`; `$COACH_PEAKS_DATA_URL` may be a URL or a
  folder, for dev/tests). resources/peaks/blocks.edn lists the blocks that exist (rest of the world is sea).
  Flow per requested 1° square (`run-once!`): `load-datasets!` (the square's block into `peaks`, Switzerland's official names
  once, then `rematch-square!`) → detection for activities whose blocks are loaded → `load-names!` (OSM `natural=peak|volcano|hill` nodes with a `name` or `name:xx` per tile through Overpass, then rematch; `peak_tiles.query_version` vs
  `peaks/osm-query-version`: bump it when the query asks for more and tiles of an older version are fetched again, still shown as ready) → `relink-summits!`. Rematching is from scratch and idempotent.
  **Snapping** (between loading and names): the dataset's positions are often tens of metres off, so every summit of a
  requested square is moved to the top of Mapterhorn's terrain (`terrain/snap`: highest local top within 150 m, ≥ 3 m
  higher, no saddle > 10 m on the way, not nearer another summit's position than its own) into `peaks.lat_snap lon_snap
  ele_snap snap_zoom`. `lat`/`lon` and the id stay the dataset's (squares, names, SQL `WHERE`); the map and queries show
  `coalesce(lat_snap, lat)`; names are matched on the original positions; the height shown stays. Order: squares under
  tracks (`peak_squares.track`) → detection → the other requested squares; world-loaded summits are not moved until their
  square is requested. `peaks/snap-version` (bump = move again), `snapped_version`/`snap_message` per square, stops after
  3 failures in a row and retries. Tiles: z13 where Mapterhorn's `download_urls.json` lists finer data, else z11,
  ≤ 5/s, an in-memory LRU, nothing on disk. `clojure -M:dev -m snap-check <coach.db> <square> [radius …]` shows what
  snapping does to an athlete's bags and the names, writing nothing.
  A dataset summit's id comes from its position (`summits/dataset-peak-id`, ≥ 10^13). Names: swisstopo (Switzerland only) > OSM, one donor per summit
  (`summits/match-donors`, ≤ 250 m, donor height −60…+250 m over the dataset's, which runs low on sharp summits); a last pass (`summits/loose-pairs`) lets a leftover named donor within 600 m and ±20 m of a summit name it if mutual nearest; a donor's
  height replaces the dataset's `ele` (`ele_dem` keeps it). OSM/official points with no summit nearby are not shown; a summit nobody named shows "Near X" (`peaks.near_name`/`near_m`: the nearest named summit, OSM or official point within 3 km,
  `summits/nearest-names`, set by `rename-nearby!` at the end of every `rematch-square!`; one-time `backfill-near-names!`) or, with nothing near, unnamed with its height. `peak_links` (OSM id → summit) moves athletes' old bags
  (athlete `summits.osm_id` was renamed `peak_id`). The dataset's licence is not stated: ask the author before publishing a release.
  Squares come from three places: the default (Switzerland), the athlete's picks on the Peaks page map (≤ 100 at once, name
  search through Nominatim), and every athlete's tracks: the first round of each athlete queues all squares their activities
  touch, then each round those of the activities not checked yet (`queue-track-squares!`; virtual/indoor sports touch none).
  The whole world's dataset can be asked for in one go (main athlete, Peaks page; `request-world!`, `/api/peaks/world`, meta `world`): `world-work!`
  (its own worker and lock `peaks-world`, started by `jobs/peaks-soon!`, so it never waits behind the names) loads every block of
  blocks.edn, one per step, resuming after a stop or failure (~1.5 GB in shared/peaks.db). No Overpass names for it
  (weeks for ~200k tiles): those still come per requested square, other summits show their height or "Near X".
  One peak worker runs at a time for the whole install (`peaks-work` lock) and waits between steps while the machine's
  CPU is above `peaks/cpu-limit` (60%); detection indexes the track in a grid, so a peak is only compared with nearby fixes.
  Square states: queued (block missing) → names (peaks loaded, OSM names to come) → ready; failed keeps the error and retries.
  How many summits a loaded square has is counted once and remembered while the app runs (`shown-per-square`): the count
  can't change, and counting walks the whole world's band of latitude.
  `request!`/`work!` run one background worker per athlete (after each sync, at start, when squares are added). Shown: a peak
  with prominence ≥ 30 m (`peaks/min-prominence`, fixed). The map gets only what its view draws (`/api/peaks?bbox&zoom&cell`:
  `coach.peak-density` prominence floors per zoom, then the most prominent √n peaks per ~80 px cell; there are 11.9 M peaks in the
  world, 1 M on the server): never load the whole `peaks` table. The `listed` columns are unused (peak lists were removed).
  Shared by all athletes: `peaks`, `dataset_blocks`, `official_peaks`, `peak_links`, `osm_peaks`, `peak_tiles`, `peak_squares`,
  `meta` live in shared/peaks.db (`$COACH_SHARED_DIR`, else shared/ in the app folder; `paths/shared-file`), so a block one
  athlete loads is there for everybody; downloads take turns (`paths/with-lock "peaks-fetch"`). Per athlete: `summits`
  (gps | manual | dismissed), `summits_checked`. No SQL joins across the two databases (merged in Clojure).
  `activity_metrics.peaks` is something else (best HR/power), hence "summits"
  - summits: pure, detection (track within 75 m of either position, original or snapped, and, with altitude, within
    80 m below the summit's height, 120 m for a pass within 25 m, since barometric altitude drifts; activities in
    squares still to be snapped are bagged but stay pending, so they are checked again), tiles/squares,
    dataset ids and `match-donors`
  - terrain: pure, Terrarium decoding, Web Mercator (512 px tiles), the search for a summit's top
  - privacy: GitHub sees which 10° blocks are loaded, Overpass the tile/square boxes (for climb and route names, by itself, the 0.25° tiles
    they lie in: `map-names`), Nominatim the search text,
    Mapterhorn the elevation tiles around all summits of the requested squares (never chosen by tracks within a square);
    Claude the names of the summits reached, when the athlete asks for a year's review; tracks never leave the machine
- routes: the route builder's API (S26, `/api/routes…`): `find!` a way through the athlete's points, `find-loop!` one round trip per direction (S39: through a circle's
  points, or `purpose` "new" or "peaks"), `add-peak` the nearest summit beside a way,
  saved routes (table `routes`), `send!` one through `push`, `learn!` the athlete's own time factor from recorded activities. A way with straight parts is put together
  here: `route/stretches`, the engine for the parts along paths, `peaks/heights` (Mapterhorn's tiles, in memory) for the straight ones.
  `section!` changes one section of the line the page shows (S41, cljc route-section) and `update!` puts a changed route in the place
  of the saved one. Such a line has a name, the draft's `:edit`, under which it is found again (`edited`, in memory, or the saved route itself), as the
  engine might find another way through the same points
- Parts without a path (S43), on foot only and only if the athlete allows them (`:pathless` in the draft and the saved route, the column `routes.pathless`):
  - pathless: pure, the search over squares of about 10 m: what a step costs, the best places to leave the paths (`explore` from the far point
    outwards, `exits`), the line itself (`way`) and what closes it (`in-the-way`)
  - ground-tiles: those squares, from Mapterhorn's z15 heights and OpenFreeMap's vector tiles (a small reader of our own), and the wildlife rest zones from
    swisstopo; at most 120 tiles a search, the last 300 kept in memory
  - off-paths: both with the engine: for each of at most three places to leave the paths the engine's way there plus the line from it, the cheapest wins.
    A place the engine can't reach counts as dead and the search starts again, up to four times. `routes/way-through` uses it
- sharing: links to saved routes (S38): the install's `sharing.edn`, codes, pictures (table `shared_routes`) · share-site: the pages behind them, a
  server of its own on 127.0.0.1 that Tailscale Funnel makes public (`start!`ed by `api/start!`, one for all athletes); it writes the page's HTML and texts.
  Its files are in `resources/public/share/`, its script is the build `:share` (cljs shared-page)
- explored (S39): where the athlete has been, from the heatmap's tracks: `hurdles`, zigzag lines across known roads that cost the engine
  2,000 m to cross, worked out once per sync (`prepare!`) (a line's cost counts per crossing, so along a road it has to be crossed again and again), and `new-share` of a way
- peak-loops (S39): pure, which summits fit into a round trip, by straight lines: always the one with the least detour, order untangled (2-opt)
- hill-loops (S39): pure, where a round trip should lead that avoids or seeks climbs: Dijkstra over 80 × 80 heights around the start, without knowing
  any road; `routes/hill-loop` tries up to 12 of its proposals on real ways and takes the flattest (or hilliest) of the first two good ones and the ordinary loop
- routing: the engine, BRouter 1.7.10 as a process of its own on 127.0.0.1 (128 MB for its work, about 320 MB in all, two routes at a time, one for
  each running app, stops after 10 idle minutes). Program and 5° squares of roads in shared/brouter/, fetched at the first use and after the
  athlete agreed (`offer`, `load-squares!`). The rules for the ways are ours: resources/brouter/bike.brf and foot.brf. Climbs
  are sought by making level metres feel five times as long, as the engine can't reward anything. Three quirks: it caches a
  profile by the *sum* of its parameters, so they get one number, `setting`; some pairs of points find no way until the end is nudged some 20 m
  (`nudged`); its log holds coordinates and is thrown away
  - privacy: brouter.de sees which square a route needs (its size is asked for before the athlete is) and downloads, OpenFreeMap (vector map, in the browser) and the other grounds the area looked at,
    Mapterhorn that, the tiles straight parts cross and those around parts without a path; for these OpenFreeMap also sees the tiles from the server, and
    swisstopo boxes of about 7 km in Switzerland (not if rest zones don't matter); a planned route goes only to Garmin or COROS, when the athlete sends it, never to Claude
- repeats: pure, a recording as a line (a point every 20 m), the climbs on it, where another recording follows a known climb or route
- efforts: pure, splits, best efforts, records and how they improved, similar activities, times at the same heart rate
- laps: pure, a watch's laps in one shape (Garmin, FIT), the fast ones of an interval session, whether two sessions are the same one
- looking-back: DB glue for all three. `update!` looks at every recording once per `repeats/version`, and again when its sport is corrected (after each sync, in the background,
  `api.jobs/looking-back-soon!`); then `name-places!`. Tables: `places` (climbs and routes; `name` is the athlete's, `map_name` the
  map's as JSON), the times each was done, the best efforts and the records left out: see "looking back" in `db/ddl`. All but the
  athlete's names, hidden places and left-out records can be worked out again
  - naming: pure, which places on the map name a climb (pass, hut, summit, village or named field at the top, from the village at its start) or a
    route (start, most notable place, end), as {:form …}; the interface makes the words
  - map-names: those places from Overpass, whole 0.25° tiles, kept in shared/peaks.db (`map_names`, `map_name_tiles`)

## Namespaces (src/cljs, src/cljc)
- app: state, routing, `fetch!` of /api URLs · ui: formatters + shared components · charts: ECharts/Leaflet mount
  (`*tokens*`: the element an ECharts option reads its colour tokens from)
  Tabs: Today `#/`, More `#/more` and between them the pages the athlete chose (`coach.layout`; by default Plan `#/plan?view=…`, Trends `#/trends`,
  Map `#/map`). The active tab of a page that isn't in the menu, and of Settings, is More; the wiki opens `#/metrics`. Activity, Day and Session pages light up Plan. Old links: `#/calendar` →
  Plan calendar view, `#/costs` → Settings' Claude tab, `#/activities` and unknown routes → Today
- heat: the Map tab's heatmap (canvas; grounds: OSM dark/light, Esri satellite, Tracestrack Topo (athlete's key in config.edn `:tracestrack-key`, Settings → Maps, `/api/map-keys`), OpenTopoMap, CyclOSM, swisstopo, Humanitarian: `extra-grounds`; their tile servers see the viewed area) and activity pins (start points merged by `track/cluster`, a click opens a popup
  linking to the activity), 2D on Leaflet, 3D terrain on MapLibre GL 6 (not bundled: resources/public/vendor/maplibre/, copied by `npm install`, loaded on first 3D use by coach.vendor)
- own (cljc): pure, the form's choices for the athlete's own sessions and a week's planned and extra time · views/own: the form,
  that line, the correction on an activity's page
- views/: today (start page; its cards in views/dashboard/), animations (`#/animations?a=<animation>&p=year|12m|all|own&from=&to=`, under More: the time frame, the
  five animations, One way's start city), trends (long-term sections, jump bar), plan (`?view=week|calendar|season`),
  calendar (the Plan page's calendar view), heatmap (Map tab), more (the More tab's list), athlete, settings, costs,
  metrics (explains every metric: search and layout, the entries are in coach.wiki), wiki (`#/wiki?p=<page>&s=<section>`: the
  start page, "How a training is built" with its drawings, the training principles), day, activity, feedback, load, season, status (error banner), workout (a planned
  session's card), structure (block profile/list, planned vs actual bits), year (the year in review `#/year?y=…&c=<card>`:
  full-screen story, `cards` is its list, a card that needs more than the year's answer has its own URL in `urls`, `:info`
  is the metrics entry its "?" opens; also its row on Today in December and January; the cards are in views/year/: activities,
  fitness, recovery, coach, motion (the five animations of the year), review (Claude's review), summary (the year as one picture: draws coach.year-picture's layout on a canvas, keeps its PNG
  ready, saves and shares it), and common for what they share)
- views/flyover (`#/activities/:id/flyover`, opened from the activity's map): an activity's film in full screen, its options (page state) and
  saving; what the film is doing is under `[:ui :flyover]`. flyover-map draws it: MapLibre's picture of the second is copied to a canvas of
  the film's size, which gets the texts and is both what is shown and what is filmed
- cljc flyover: pure, the flight as a function of the film's time: `route` prepares the GPS stream (ends hidden, resampled, a smoothed camera
  path, its highlights), `clear-view` keeps mountains out of the camera's sight, `at` says for a second where the camera is, how far the
  athlete has come and which labels show
- views/compare: "How it compares", the splits and the laps on an activity's page. views/looking-back (`#/looking-back?tab=activities|repeats|records|years`,
  `&place=<id>` a climb or route): the tabs are in views/looking_back/, with parts for what they share (`place-name`)
- cljc years: pure, this year against earlier ones
- video: any drawing that depends on the time saved as an MP4, frame by frame (`record!`: WebCodecs and mediabunny, in
  resources/public/vendor/mediabunny/); it knows nothing of what is drawn. files: saving and sharing a file made in the browser.
  canvas-text: the app's font on a canvas. vendor: loads the libraries under /vendor/ on their first use
- views/routes (`#/map/routes`, the Map tab's second side): the route builder's panels and profile · route-page: what its buttons do, state under
  `[:routes]`, the drawing kept in the browser over a reload · route-map: its MapLibre map, points and line to drag,
  the peaks (coach.heat's) and the route over a peak that is only offered yet (`:offer`) and the section being changed (`:section`)
  · route-style: how the own map and a route on it look, route-chart: the height profile, both also for shared-page · route-picture: the two pictures of a shared route, for WhatsApp and below its page's map
- cljc route: pure, what an engine's answer means (ground per piece from OpenStreetMap's tags, climbing, time), straight lines, round trips
  (`circle`, `cut-spurs`, `pick-loops`), GPX. A line is `[lon lat height kind]`; its head comment says what `kind` holds · cljc route-draft: pure, the
  route being drawn with undo and redo; a point `[lon lat true]` is reached in a straight line · cljc route-section: pure, two marks on a route's line:
  another way between them (`redo`) or only what is between them (`keep-only`); what is kept stays the line it was, point for point
  · cljc route-sheet: pure, how much of the panel a phone shows (all, folded, only its handle) and what brings a panel back that was put away
- cljc reach: pure, when the page says that it can't reach the server (two checks in a row without an answer) and when it checks next
- year-tracks: draws the year's GPS tracks on a canvas, without a map (`draw!` takes any 2D context and rectangle: the
  tracks card and the summary's picture)
- motion-canvas: draws four of the animations (Tangle, Month by month, Layers, One way) on a canvas and plays all five; finished
  lines are baked onto canvases of their own, so a frame costs only the new ones. With reduced motion only the end shows
- motion-map: the fifth, Place by place: the map (OpenStreetMap tiles, drawn here and not by Leaflet), the routes and the
  camera's flights from place to place, each on its canvas (`motion/flight-view` is the path)
- motion-film: an animation saved as a video. The scenes of motion-canvas and motion-map draw on a hidden stage of fixed size, and each picture
  is put together with title and totals on the film's canvas, which the page shows meanwhile; state under `[:ui :film]`
- cljc hidden: pure, the areas around starts and finishes that a film of Place by place leaves empty
- cljc motion: pure, the animations' timing: what is drawn after some seconds, how bright a line is, the counters
- cljc cities: pure, 238 cities with their names in three languages, and the great-circle maths One way needs.
- motion-globe: the globe under One way: land, borders and countries' names from resources/public/world.json
  (`dev/world_data.mjs`), so without a map service. An outline that reaches the far side is moved out to the globe's rim
- cljc i18n: `t`/`tk`, language from server · i18n-de / i18n-fr: dictionaries keyed by English text, put together from
  parts by area (`-wiki`, `-routes`, `-eating`, `-setup`; the rest in the namespace itself), as the jar can't hold one map of all
- cljc sky: pure, the night sky behind the 3D globe (sidereal time, precession, camera frame, galactic coords); data in resources/public/sky/ (`make sky`)
- cljc peak-density: pure, which peaks the map draws at a zoom (prominence bands: 1500 m at the world view, 1000 m from zoom 3, 500 m at 5 … all at zoom 10); the 3D
  map's layers are made from its `tiers`
- mobility (cljc): pure, the week's goal for strength and stretching and the next routine (S37); only the page reads it, no rule or load does ·
  views/mobility: the page Strength & mobility (`#/strength-mobility`, under More), the one entry for the two pages below · sound: the tones of
  the guided routine and the end of a rest (Web Audio, started by a tap; on or off per device in localStorage `sounds`)
- strength-page: the state of the Strength page (`#/strength`) and its actions `[:strength op …]`. The open session and logs not yet
  sent are kept in localStorage, shared by all tabs (`strength-live`, `strength-outbox`) and sent on opening the page or when the connection is back · views/strength:
  its views; the page's class is `strength-page`, as `.chip.strength` exists · awake: keeps the phone's screen on in the gym
  · views/figure: the moving figure (`stage`, `still`, `controls`,
  `notes`), used for any move in `resources/public/figures/` (own code, format in docs/figures.md)
- layout (cljc): pure, the one list of the menu's and More's `pages` and of Today's `cards` (S36), and the rules for the athlete's choice (`arrange`:
  every item exactly once, a new one at its default place, one that replaces others (`:was`) where the first of them was) · layout-data: keeps it in sync_state `layout_pages` and `layout_cards`, null while it is the default; `/api/layout`
  · views/arrange: the edit lists (`#/more?edit=1`, `#/?edit=1`); `app/arrange!` saves each tap, `views/today`'s `card` draws a card by its id
- setup (cljc): pure, the guided setup (S40): its `steps`, who sees which (`shown`), a step's state from facts and the athlete's marks
  (`state-of`), what is left on Today (`left`), and who is led into it (`opens?`: nobody with an athlete file or a season plan) · setup-data: its glue. The facts
  are read anew each time, only the marks, the status and a waiting plan are kept (sync_state `setup`); `/api/sync` `:setup`, `PUT /api/setup`.
  `request-plan!` drafts the season plan, or keeps the wish until the 18 weeks are loaded (`weeks-arrived!`) · features (cljc): the gallery, every page of
  `layout/pages` at least once; pictures in resources/public/img/features/ · views/setup: the pages (`#/setup?step=…`), with a frame of their own
  instead of the menu; most steps show the card of the page they stand for. Also `today-card`, "Still to set up"
- views/gear: the Gear page (`#/gear`, under More) with its dialogs (`[:ui :gear]`), `today-card` when something is due, and `chooser`, the bike or
  shoes of an activity, inside `views/feedback`
- views/eating: the Eating page (`#/eating`, under More), `today-card`, `settings-card` and `way-card` (on the Athlete page) · views/fuel: the plan's `card` (session page, Eating page), `habits-card` (usual g, sweat tests) and
  `eaten`, the question in the feedback form · views/recipes: the recipe under a meal (`block`) and the list of all (`#/recipes`, from the wiki)
- views/stretching: the Stretching page (`#/stretching`): overview, routine (`?r=`, planned `&w=`), stretch (`?s=`) and guided mode;
  also `plan-row`, `proposal-part` and `line` for Plan, Today, a day and the calendar · stretch-player: the guided mode's clock
  (`[:ui :stretch-play]`), wake lock, ticks the planned routine off
- views/peaks: the Peaks page (`#/peaks`, under More): the map of the bagged peaks (`peaks_map.cljs`, near ones as a bubble), stats, the list, at
  the bottom the download map (`square_map.cljs`: 1° squares, search); the Map tab
  draws peaks like komoot: rounded triangles with a white outline (grey, bagged crimson), under the activity pins
- cljc sport: pure, the sport family of a Garmin type key (`family`), the rides that count for power (`unassisted-ride?`,
  no e-bikes), session matching (`fulfils?` uses `session-kind` for non-mountain sessions) and what counts in the plan's
  checks (`trains?`). Every other namespace asks here
- cljc track: pure, GPS tracks for the heatmap (split, simplify, encoded polyline); stored in `activity_metrics.track`;
  for the year in review the area most tracks start in (`busiest-area`) and coarser lines (`thin`); for the animations a
  track as a shape without a place (`shape`)
- cljc year-picture: pure, what is on the year in review's picture (`blocks`) and where (`layout`)
- cljc wiki/: pure, the wiki's texts as data. pages (their shape, the list of the principles' pages and `metrics`, the Metrics page's groups):
  basics, running, cycling, mountain, swimming, triathlon; findings (the research findings that several pages share); training (the example of "How a training is built": season, week, session and mornings, held to the app's own rules
  by `wiki-test`); metrics-daily, metrics-training (the Metrics page's entries)
- cljc workout: pure, a planned session's blocks (steps with hr/pace/power targets, in a swim metres and swim paces): expand, total time and
  metres, compare with an activity stream (never a swim, `swim?`)

## Data flow
garmin-mcp (via mcp, implements source/DataSource) → sync → db → analysis/metrics → overview, readiness, adapt, plan-rules
→ planner / season-plan → claude (costs, ai-settings, translate) → plan → api → frontend (`js/fetch` in coach.app).
coros-mcp (HTTP, coros-auth) → sync/coros! → db: new rides only, each fetched once; runs after the Garmin sync in `run-job!`, failures kept apart.
api starts garmin-mcp via `requiring-resolve` in `run-job!`; the frontend requires coach.i18n and coach.workout from cljc.

## Where to look
- Plan logic: planner.clj (prompt/context), claude.clj (requests, batches), main_sport.clj, plan_rules.clj, adapt.clj, readiness.clj, season_plan.clj, plan.clj; routes `/api/plan…` in api.clj
- UI: src/cljs/coach/views/*.cljs; shared bits in ui.cljs, charts.cljs
- i18n: wrap text in `t` (or `tk` in data), then add the de/fr entries; i18n_test checks they exist
- AI/cost settings: claude.clj (requests, key), models.clj (lines, the newest model), ai_settings.clj (`tasks`), costs.clj (`prices`), views/costs.cljs, views/settings.cljs
- Auth: auth.clj (Garmin login), `/api/garmin/login|code`, coros_auth.clj + `/api/coros/login|callback`, `/api/claude/key`
- Metrics: metrics.clj (pure) + analysis.clj
- Metrics docs: coach.wiki.metrics-daily and -training explain every shown metric (entries by :id), views/metrics.cljs shows them; cards and tiles link there with `:info "<id>"` / `ui/info`. A new metric shown in the UI gets an entry and a link
