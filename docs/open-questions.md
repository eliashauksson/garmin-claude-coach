# Open questions

Findings outside a step's scope, ideas a review left, measurements for later. Moved out of `STATUS.md` on 2026-12-29; older texts that say "`STATUS.md`, Open questions" mean this file.

- The rows on More and Today open their page at the scroll position of the page before; the menu and the wiki's links start at the top (found in S17, from the code, not new). `more/row` could
  always scroll to the top, and its `:click` would go.
- A planned session that was marked done by hand, without a recording, doesn't show on its day page (found in the code 2026-12-25, not new): `day/planned-day` leaves out
  what is done, and the list above has recordings only. Show it there as done?
- An answer that was already on its way when something is changed can put old data back (found in review 2026-12-25, from the code; not new, narrow timing):
  `app/refresh!` drops what is stored, `app/fetch!` stores whatever arrives. Ignore answers to requests from before the last change?
- Two times are left (found while fixing the smoke test's findings, 2026-12-25). Elapsed: the sums of `coach.overview` (hours of the last 28 days and per
  week, minutes per day in the heatmap), the year in review (decided in S1) and the popup of an activity on the map. Moving, or the time that counts in
  the plan: "Weekly volume" in Trends, the calendar, the activity, Today's "Last activity". Use the second one everywhere?
- Both installers download the latest uv from GitHub without verifying it, as they did with Java before this step. Pin a version and checksum?
- The installers keep the app’s existing Java, so it gets no security updates through them. Replace it when the installer offers a newer version?
- An adjustment in the middle of a week judges the longest session against the days that are left, without the sessions already done. A warning can be
  false or missing, in every sport (found in S15). Triathlon and duathlon skip 35% and 50% shares. Count the whole week? Then remove `:rest-of-week?`.
- Codex found a pre-S12 issue in `views/plan.cljs`. “Cancel edit” hides a proposed session’s form but retains edits. “Accept” saves them.
- Codex found three rare gaps in mountain checks. Adjustments adding `MTN_ME` miss undecided hard or long sessions in the next
  three days. The six-week ascent peak excludes sessions without measured ascent. When recovery and preceding normal weeks tie
  on minutes, the recovery week supplies the ascent comparison.
- `mountain-test/requests-test`, like `triathlon-test/context-test`, uses the real date and could fail across midnight. `planner/context` reads the clock.
- Snowshoeing (`snow_shoe_ws`) and `backcountry_snowboarding` don’t count as mountain activities.
- Season plan instructions omit multi-day goals in race week.
- In the dark theme the 3D map's buttons "Show all activities" and "Fullscreen" are white on white, so they look empty (found while retaking
  the pictures). They take the browser's button colour; the 2D map's have their own. Set a dark colour in `app.css`?
- The check of hard sessions knows less than the rules text (found in S9): "no hard sessions" in `athlete.md` (0) can't be told from "not
  given"; a line there that treats an untested athlete as ADS gives no warning, Claude only reads it; and an adjustment doesn't count a hard
  session done earlier in the week. A setting for the first two, and the whole week for the third?
- Two cases in which a run over the new limit gives no warning (found by Codex in S9, reproduced; live since v1.25.1). A week
  replanned after it has begun: a missed run still listed in the proposal raises the limit for later days (`planner/validate`). An adjustment while a
  weekly proposal is open: the planned run the proposal would replace still counts (`planner/finish-adjustment!`).
- After more than 30 days without a run no planned run is checked for its length, as decided in S9; before, a long run was still compared with
  the last six weeks. Does the rule for returning after a break need a check of its own?
- The weekly increase in training time isn't checked in adjustments (running found in S9). This affects every sport. Triathlon and duathlon also skip rest-day checks.
- Codex’s S16 findings
  - ADS checks miss `RACE_PACE` and `RIDE_LONG_RP` across sports despite possible blocks above Z2. Since the training limits
    (2026-12-29) more than one a week gives a warning; the first still doesn't.
  - Recorded CSS tests can raise the 30-day swim duration limit. Manual completion can’t.
  - Cross-week moves alone skip the original week’s 35% recheck.
  - `diff-badge` in `views/plan.cljs` labels replacements of sessions accepted from earlier proposals “new” (pre-S12).
- Translations change names, though the prompt says they stay: a race's name (S7's trial) and a summit's ("Grosser
  Hinterer …" became "der Grosse Hintere …" in German). Tighten `translate/system-text`?
- The costs page has no label for the tasks `debrief` and `coach_chat`: they show their ids in grey (found in S7).
- An error of a refused request (`:flash`) stays until the next request, so one from another page can show on the review
  card, as on the Plan page (found in S7). Clear it when the page changes?
- The average RPE on real data is close to 1, which looks like another scale (found in S7's trial; belongs to S5's check).
- Year in review: the first COROS sync reaches back to 2015, the first Garmin sync only four weeks. With old COROS rides
  and the Garmin history not loaded, the year before looks recorded but is mostly missing, and the changes mislead. Also
  require a loaded Garmin history (`sync/history-complete?`)? Left as it is for now (user, 2026-12-13).
- Year in review: a health number is compared once the year before has half as many measured days, though they may cover
  only a part of it. In the made-up data the records begin in May 2025, so a whole 2026 is compared with May to December.
  Also require the same months (found in S5)?
- Year in review: a coach's note that finishes while the year is loaded is counted only after the next change or sync
  (found in S5).
- May the prominence dataset be redistributed? Its licence is not stated; ask the author.
- Year in review, tracks card: one very long tour, or a stray GPS fix far away that became a segment of its own, makes the
  frame huge and the home tracks tiny. It doesn't show in four real years (2026-12-15). Clip the frame around the area, or
  leave far segments out of it, once it does?
- Speed: `/api/volume?from=all` takes 180 ms on the server, at most 285, and grows with the years, as it loads every
  activity with all its columns. The year in review's `/tracks` would take about 0.35 s with 1000 tracks in a year (made
  up, on a laptop): `busiest-area` and `year/bbox` are the places to look.
- Garmin's names for the changes in a triathlon ("bikeToRunTransition") contain "run" or "bike", so `coach.sport` counts them
  as one, also for a planned session. None is in the trial copy (found in S8). Leave them out once one shows up?
- Source files over 600 lines, left as they are: `heat.cljs` (1394), `peaks.clj` (1219), `api.clj` (956), `app.cljs`, `planner.clj`,
  `db.clj`, `analysis.clj`, `garmin_mcp.clj`. Functions over 60 lines that are more than a table: `adapt/signals`, `heat/map-2d`, `load/section`,
  `costs/settings-card`, `activity/view`, `plan-rules/check-week`, `readiness/check`, `metrics/activity-metrics`, `planner/context`.
  Of the routes, `plan-routes` (67). The map comes first: it has no unit tests.
- No test reaches 177 of the backend's functions (197 before S8; 79.7 % of lines run, 77.6 % before). Most are in
  `api` 17, `load_model` 13, `planner` 12, `peaks` 12, `mcp` 12, `garmin_mcp` 12, `debrief` 9, `app` 9.
  `python3 out/s08/untested.py out/s08/cov-after` lists them. Which of them deserve a test?
- The user guide is wider than a phone's screen (602 px at 390): two long button names and the privacy table (found in S8).
- Replicant called the unmount hook twice for one node, on the first change from Map to Peaks (found in S8). `charts/once-gone!`
  guards the maps; the cause in the library was not found. Look into it when Replicant is updated?
- Moving the data to a disk that fills up leaves a partial copy there; it is owner-only, and Settings reports the failure.
- An upload over the limit is refused while the browser still sends: it may show a network error instead of the message.
- `coach.test-helpers` holds only what the model tests share: `temp-dir` and `temp-ds` are written out in most test files.
- `docs/server.md` says that only the Claude key is shared between athletes, but the peak data is too, as it says itself further down. It also doesn't say that
  testing the Claude key still works once a spending limit is reached (found by Codex in the writer's trial). Correct both when a step touches the file?
- Codex (Wrong warnings) found “The last two key sessions felt easy” checks only hard sessions. Include long sessions and tests as
  `plan-rules/key-session?` does?
- Codex (Wrong warnings) found `plan/with-done` can swap effort ratings between same-day sessions of one sport. The query leaves recordings
  unordered. Sort by start time?
- `planner/proposed-week` and `sessions-to-come` consult only the latest proposal. A failed second proposal hides an older open one for that week,
  so later weeks’ checks miss its undecided sessions. Codex found this pre-existing issue. Look for the latest open proposal instead?
- Two wordings for swimmers are missing in the interview's instructions (`interview/instructions`, noted by the S15 session): that `swim_min` includes the rests at the wall, so that
  no pace is worked out from it, and to ask whether they swim in a pool or in open water. The live interview with a made-up swimmer went well without them. Add them?
- Codex (S24): a gear's use (road, gravel ...) is stored once, so changing it also moves its worn-out parts to the new use, and they teach that range.
  Right after a slip, wrong when a road bike becomes a gravel bike. Store the use with each part when it ends?
- S24: gear keeps only one period as default. Switched from A to B and back to A days later, a ride from A's first period that is synced only then
  gets no gear, and the athlete has to choose it. Keep every period?
- S24: "Retired gear keeps its kilometres" is also said of things counted in hours or days. Reword it when a step touches the page?
- Accepting a week with "replace" also deletes sessions of that week that a recording has fulfilled, as their stored status is
  still `planned` (found by Codex in S25, not new). A correction the athlete made to such an activity then points to nothing. Keep what is done?
- "Re-plan rest of week" and "Re-plan week" can leave an older adjustment open that no page shows, and `planner/check!` starts nothing
  while one is open (found in S25, not new; `planner/restart!` withdraws the older one). Do the same for the buttons?
- Moving a planned session to another day (the user, 2026-12-29: a later, separate step). `PATCH /api/plan/workouts/:id` already
  takes a date; the button and the check of the week are missing.
- Peak bagging (both found by S28's review, not new): after "load history" the old activities wait for the next sync before their
  summits are looked for (`jobs/run-history!` starts only looking back), and `peaks/fetch-box!` takes an Overpass answer that ran out
  of time (HTTP 200 with a `remark`) for a complete one. `map-names/fetch!` checks it. Do the same for the summit names?
- The smoke test has two gaps (found before v1.30.0): `sweep.js` doesn't know the pages Gear, Looking back, Animations and Routes, and `serve.sh`
  promises an app without downloads, but naming climbs asks Overpass. Add the pages, and switch the naming off there?
- S31: the Strength page can't be opened or reloaded without a connection (the app has no offline copy of itself); only a page that is open
  goes on working. Keep the page on the phone?
- S31: sending a session with its exercises to Garmin was left out on purpose, as a step of its own. COROS's official connection takes none.
- Map > Routes: the message after "Straight line instead of paths" (`.route-note`) lies over the map for 4 s and takes the taps, on a phone over a good
  part of it, so the first point can get lost (found before v1.31.0, not new). Let taps through?
- Laps: an activity whose laps Garmin answers with "not found" is asked for again at every sync, one of its 40 places (seen once on the server with v1.31.0).
  Remember that answer?
- S31: in the weeks before a goal both strength sessions are planned as `GYM_MAINT`, which the check "less than 48 h before a key session" doesn't
  look at, though a squat may be in it (the reviewer). Only the prompt keeps that distance. Check it for programs too?
- S31: the storage of the open session and of waiting logs (`strength-page`) has no automatic test, as the project has none for the browser code. It
  was tried in Chromium: two tabs, a lost connection, a refused log, a correction beside an open session.
- Plan: "Accept all remaining" takes the sessions as Claude proposed them and drops what was typed under "Edit" but not accepted yet (found in the
  review of S32, not new; stretching routines keep the day chosen). Send the edits along, or say so?
- In the two days before a race the text asks for little fibre, but one of the example dinners is rice with beans (`eating/meals`, found in S35's review, from S34). The
  recipes put beans and lentils last on those days. Leave that example out then?
- S38: if someone types a dashboard's port into the `tailscale funnel` command by hand, the dashboard is open to the internet, and it has no login (the
  installer refuses its own ports there). Let the dashboard refuse what comes through Funnel? Tailscale is said to mark such requests; not looked up yet.
- The jar is built only by the Release workflow and `make app`, so a build that fails is found only at a release (v1.32.0: too large dictionaries). Build it in the check at a step's end too?
- S40: without Claude, the setup's step "You and your goal" promises "A short talk. Tap an answer or write your own", but only offers writing or uploading a file (smoke test of v1.33.0). Another text then?
- S41: a page that stays open while another device updates the same saved route shows the old way and still sends, by its id, the new one. Let the page send what
  it believes it sends (`changed_at`) and the server refuse another version?
- S42: a false start on one device and the real ride on the other within 5 minutes still count as one ride when they arrive (`sources/same-ride`, as before S42), so the
  real one isn't stored, and deleting the false start brings it in only while a sync still asks for that day. Should the length count there too?
- S42: the power calibration (`load-model/calibrate-power!`) stays as it was when deleting leaves fewer than three rides with power and heart rate. Forget it then?
- S42: shoes or a thing added "from" a day while an activity of then is deleted don't count it once it is back (only defaults are given to it); its page sets them.
