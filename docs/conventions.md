# Conventions

Rules a later step could break without knowing, grouped by area. Read the groups your step touches. How each
namespace works is in [architecture.md](architecture.md).

## Code
- `!` suffix for side effects (`start!`, `save!`, `incremental!`).
- Pure namespaces: no database, files, network or Claude, enforced by `make lint` for those `conventions_test` holds
  to its list.
- Line length, sorted requires and no local named `t`: enforced by `make lint`. A long string (a `t` text is one
  literal, the dictionary key) may run over on its own line.
- Errors: `(throw (ex-info (i18n/t "User-facing message {0}" …) {:data …}))`. Background jobs catch Throwable,
  `println` it and record the result.
- Tests: `test/coach/<ns>_test.clj` with clojure.test; some are named by feature (batch, claude_key, credits). A test
  whose data has dates pins today, or it breaks once those dates are past.

## Writing to Garmin and COROS
- Sync never writes. The only write is a planned workout or route the athlete sends with "Send to device" (`coach.push`),
  through `call-write`, limited to each connector's `write-tools`, and for Garmin's courses through `garmin-courses/call!`, limited to
  the four commands of `resources/garmin/courses.py`. Only courses the app made itself are deleted. Read calls refuse tools outside the read-only allowlist.

## Claude
- Claude never changes anything by itself: proposals and edits are stored and applied only when the athlete accepts.
- Every Claude call goes through `claude/request` or its batches, so it is logged with its cost. A new task gets an
  entry in `ai-settings/tasks` and `defaults`.
- `ai-settings/all` is what the athlete chose or the default, `in-use` what a request gets now, with the better models while the
  Max credit lasts (`costs/credit`). Requests ask `for-task`. A choice made by hand always wins.
- Tasks and saved choices name a line of models ("opus"), never a version. The app moves to a line's newest model by
  itself, after a test request (`models/check!`), and never leaves a bundled one. A new line needs an entry in
  `models/lines`, a new model a price in `costs/prices` (until then its cost is an estimate); a release bundles the
  newest tested models (`models/lines`, `:bundled`).
- `claude-models.edn` changes only through `models/change!` (one lock for all apps), and no request is sent inside it.
- Only an answer that ended with `end_turn` is used; every other stop reason is an error, logged as failed with its cost.
- A cost on the page that an estimated price is in gets "≈" (`:estimated` in the answers of `coach.costs`), sums too.
- The year's review is written from `year-review/context` only: rounded numbers and the names of summits, never an
  activity's name, an id or a track (`year_review_test`, `context-test`). A new section of the year's answer reaches Claude
  only once it is named there, and any change to it offers "Write again" for every stored review.
- Claude's shared prompt includes `training-principles.md`. List each sport-specific heading under `:sections` in every
  `main-sport/sports` entry that needs it. `claude/unsent-sections` excludes sections listed only for other main sports.
  Everyone gets RUNNING. The first interview (`:any`) gets all sections. A new rule for a listed sport
  ends with a grade ([A], [B], [C]) or "(d)", and an [A] or [B] has a finding with its source in `docs/research/sport-training.md`.
- The athlete's own sessions (`plan-rules/own?`) are theirs: no proposal, replaced week or deleted season plan changes them
  (`validate-adjustment`, `accept-all!`, `clear-upcoming!`), a week with nothing else counts as unplanned, and they are never
  offered to Claude as sessions, sent to a device or translated. Requests take plan rows from `plan/request-rows`, which marks
  them `own`; `planner/own-rules` go along only then or with extra training, so all other requests stay as they were.
- Extra training starts at most one suggestion per question (`adapt/own-key`, the IDs of the activities), except that a failed
  request asks again. A changed own session starts one that takes the place of every other, running ones too, with their
  signals and note (`planner/restart!`): the page shows only the newest. Days fitted to an own session that is off, lighter or
  moved since then are a question of their own (`back:` keys in `adapt_signals`), open until a request answers it.
- What differs between main sports (offered sessions, words in the instructions, field names, limits, the texts of checks and
  signals) is in `main-sport/sports`; the docstring of `coach.main-sport` lists what else a new sport needs. Requests and answers follow the
  sport named in the request's context (`main-sport/of-request`), not the athlete's sport when a batch comes back. A
  runner's requests name no sport.
- A main sport can combine others in `:parts`. Use `main-sport/parts` for the sports, `main-sport/kinds` for session
  kinds (runs first) and `main-sport/part-settings` for each sport's settings. Never branch on `:triathlon` or `:duathlon`.
- Mark the run straight after a ride with `:brick?` in `plan-rules/sessions`. Plan both in the same half of the same day.
  `plan-rules/together` groups them as one session, hard if either is hard. `plan/with-done` matches them separately,
  reserving the day's first run after a ride for the brick. Otherwise it uses a run left over after other matches.
- Personal values (main sport, thresholds, limits, race date, goal time) are read from the athlete document, never hard-coded.
- An athlete trains to a race date or `ongoing`, without one; a race date always wins (`athlete/race`, `season-plan/target!`). A
  season plan without a race has a nil `:race_date` (the column is NOT NULL and holds ""), and `plan/current-season` marks it
  `:ongoing`. Requests for an athlete with a race date never mention any of this, so they stay as they were.
- The first interview sends Claude numbers only (`interview/recorded`), never an activity's name, a place or a track, and only from the
  first day the app has data for: weeks not loaded yet must not look like weeks without training.

## Athletes and the API
- One app serves several athletes. State that belongs to an athlete uses `context/per-athlete-atom`, never a plain
  global `atom`; work on another thread keeps the athlete (`context/athlete-fn` for executors, futures carry it).
- Data shared by all athletes lives in shared/peaks.db, the rest in the athlete's own database. No SQL joins across the two.
  Settings for the whole app are EDN files in the app folder (`claude-limits.edn`, `claude-credit.edn`, `claude-models.edn`, `sharing.edn`).
- The server listens on 127.0.0.1 only. Which requests may call a route is decided in `api.security`; routes only the
  main athlete may use are wrapped in its `admin-only` in `api.clj`, as is whatever stops or changes the app for
  everyone. A new route that changes something is one of these or on the list in `api_routes_test`.
- Only `coach.share-site` is reachable from the internet, and only where the owner set it up (`sharing.edn`). It is a server of its own
  on 127.0.0.1, answers GET alone, reads through `db/shared-route` alone and never uses the dashboard's routes (`sharing_test`,
  `nothing-else-is-public`). What its page shows is listed in its docstring: no athlete's name, time or activity.
- What restarts the app for a restore or a move waits for every athlete's sync (`api/when-idle`).

## Sync and data
- An empty fetched day never replaces a stored day that has data (`sync_test`, `empty-days-never-overwrite-test`).
- An activity the athlete deleted is in `deleted_activities` and nowhere else shown. A query on a table with an `activity_id` joins `activities` or
  adds `deleted/kept`, and whatever stores activities skips it (`deleted_test`).
- Raw source JSON is kept on every row, so metrics can be recomputed without fetching again.
- Which sport a type key is, is decided in `coach.sport` only: `family` for totals and colours, `unassisted-ride?`
  (no e-bikes) for power, FTP and training load from power, `fulfils?` for matching activities to planned sessions
  (`session-kind` for non-mountain sessions).
- Use `analysis/training-secs` for weekly summaries, plan checks and adjustment signals. Mountain activities in mountain
  plans and swims in swimming or triathlon plans count for their full recorded time, with short breaks and rests at the wall
  (`analysis/whole-time-kind`). All other activities use moving time, including runs. If one time is missing, use the
  other. These exceptions never affect training load or figures for runners and cyclists.
- A swim's pace per 100 m comes from its moving time (`analysis/swim-pace`), never from the time that counts in the plan. A swim is
  scored by heart rate, and isn't compared step by step with its plan: a pool recording has no speed second by second.
- For mountain athletes, swimmers and triathletes, `coach.api/with-training-time` sets `:training_s`.
  `ui/active-secs` reads it for the calendar, its activity cards, the day page, "Last activity" and "How did it go?" on
  Today and "Latest activities" in Trends. If a mountain activity lacks
  measured ascent, use the matched session’s planned ascent. Without either, `plan-rules/week-before-ascent` returns
  nil, skipping that week’s ascent comparison.
- Laps are stored as read (`coach.laps`) and as the source sent them (`activity_laps.raw`); which were fast is worked out when shown. So
  either rule can change without loading again. An empty list means "asked, none". Laps from a workout go by the watch's own words, others by their pace.
- Change how activities are scored (a sport rule, a formula) → raise `analysis/scoring-rules`: every database then scores
  all its activities once more, or old and new ones would follow different rules.

## Interface
- Data the device never measured is hidden: no card, chart or tile for a metric not in `:has`
  (`analysis/available` → `ui/has?`, `ui/measured?`). One missed day stays visible as a gap ("—"). New UI for optional
  data follows the same rule. The year in review doesn't use `:has`: `/api/year/:year` leaves out every section and
  number the year has no data for (`coach.year`), and the page shows what is there.
- A new page goes into `coach.layout/pages`, a new card of Today into `coach.layout/cards` and `views/today`'s `card`; the menu, More and the edit
  lists follow from there. A new page also goes into the setup's gallery (`coach.features`, with a picture of made-up data; `features_test`), and what has to be set up
  once into `coach.setup/steps`. What needs the athlete's attention whatever they chose (setup, errors, the next block's offer) isn't a card.
- English is the dictionary key; German is Swiss ("ss", never "ß", "du"), French is Swiss ("tu"). Wrap text in `t`
  (`tk` in data) and add both translations (`i18n_test`).
- Every shown metric has an entry in `coach.wiki.metrics-daily` or `coach.wiki.metrics-training`, linked with `:info "<id>"` or
  `ui/info`. Its `:more` has what the app does with the value; Garmin's own values link to Garmin's page (`wiki-test`).
- The wiki's principles pages say what `training-principles.md` says, nothing else. An item's `:src` begins its line there, `:also` is found
  in `docs/research/sport-training.md`, and `:grade` is the line's own. Each page ends with "Research findings", whose links are the
  sources that the research line names. The data's shape is in `coach.wiki.pages`; `wiki-test` holds figures, labels, links and safety rules.
- Inside the year story (`.story`) the colours are the dark tokens in both themes; a chart reads them from its own node
  (`charts/*tokens*`). A new token made from another with `var()` goes into app.css's `:root, .story` rule.
- The year in review compares with the year before only when the athlete's records begin before it (`year-data/summary`),
  and a health number only when that year is at least half as well measured (`year/recovery`).
- Segments of stacked bars touch, without gaps: use `charts/stacked`. No table toggle per chart.

## Cycle tracking
- Everything is off unless the athlete is female and has turned it on. No phase-based periodization; flags are a
  prompt to see a doctor, never a diagnosis. Only mood and illness tags reach the planner.

## Peaks and maps
- Heights and prominences come from the dataset and are never calculated here; only positions are refined.
- Never load the whole `peaks` table (11.9 M rows): query by view or by requested square.
- A peak's id, its square and the name matching use the dataset's position, not the snapped one.
- Change the Overpass query → bump `peaks/osm-query-version`. Change snapping → bump `peaks/snap-version`.
- Looking back: change which climbs, routes or efforts are found → bump `repeats/version`; what they are called → `naming/version`;
  the query for places → `map-names/query-version`. Times count by the clock, stops included, but for the longest time. A name the athlete gave always wins.
- GPS tracks never leave the machine; a planned route does when the athlete sends or shares it. Overpass is asked for whole tiles only, never for a box around a track. A new outside service goes into the README's Privacy table.
- The year in review's picture is made in the browser and uploaded nowhere. The tracks are on it only once the athlete
  switches them on, which is page state: never a URL parameter or a stored setting.
- A flyover is made in the browser too. The first and last 200 m stay out of it until the athlete switches that off (page
  state again), also out of the camera's path; its distance and climbing are the activity's own totals. A
  highlight in the hidden part is left out, and the next best is never shown as the fastest or highest.
- The credits of Esri and Mapterhorn stand in every frame of a film. Everything saved as a video goes through `coach.video`.
- A film of Place by place leaves out what lies within 400 m of the middle of any area with a start or finish (`coach.hidden`), until the athlete
  switches that off (page state). The areas come from a fixed grid: never around a start itself, or several starts from one door would give it
  away. Camera, dots and flights use the area's middle too.
- Tiles of openstreetmap.org are only asked for what is in the picture and for the next second, also while filming, and the film shows its credit in every frame.

## Kept in step by hand
Rules that exist more than once, with no test that holds all the copies together:
- A shown metric ↔ its entry in `coach.wiki.metrics-daily` or `-training`; a formula or limit in the code ↔ the words about it there
  (`wiki-test` recalculates the worked examples only).
- The wording of a rule in `training-principles.md` ↔ its item on the wiki's page, in three languages (`wiki-test` holds the rest).
- Carbohydrate during a session: the "Fuel" lines of `training-principles.md` ↔ `eating/during-band` ↔ `docs/research/eating.md`, "During a session".
- Fuel and drink: the drinking lines of `training-principles.md` (thirst, never so much that weight rises) ↔ `fuel/fluid`; the days before a race ↔ `eating/bands`, `:race`; both ↔
  `docs/research/eating.md`. The ids of `fuel/suggestions` ↔ `eating/fuel-ids` (held by `fuel-test`) and are stored: never rename one.
- Recipes: their ids are stored with the athlete's marks: never rename one. A food in both `eating/foods` and `recipes/foods` has the same values; the reference
  values of `recipes/good-for` ↔ `docs/research/eating.md`, "Recipes".
- Optional data: the column in `analysis/available` ↔ the `ui/has?` checks of the views that show it.
- Privacy: the README's table ↔ the list at the top of docs/development.md ↔ the privacy entries of peaks and routing in docs/architecture.md.
- The strength program: phases and repetitions in `coach.strength` ↔ the strength rules in `training-principles.md` ↔ the words on the page
  (`weeks-card`). The exercises there ↔ `figures/strength.js` ↔ `exercise-texts` are held together by `figures-test`.
- The route builder: which surfaces are paved, gravel or natural in `route/ground` ↔ in `resources/brouter/bike.brf` and `foot.brf`; the hundreds, tens
  and ones of `route/setting`, and on foot its thousands (alpine paths) ↔ the head comments and formulas there; "Seek climbs": the factor 5 and the slopes 8 % and
  15 % in `coach.hill-loops` ↔ `levelfactor` and `elevationbufferreduce` in both profiles; the ground colours in `route-style`'s `light` and `dark` ↔ `--paved` … `--straight` and `--wild` in app.css and share.css.
- Parts without a path: the kinds of ground in `pathless/grounds` ↔ their names in `ground-tiles` ↔ what `route/off-path-kind` keeps of them on the line.

`conventions_test` holds the pure namespaces to the lint list, and the files the app reads from the repository root to
`build.clj` and the stop hook.
