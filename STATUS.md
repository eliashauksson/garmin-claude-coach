# Status

Read this first after a break. Claude updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

## Current step

S8, the buffer step that ends M1 (year in review): not planned yet. `IMPLEMENTATION.md` has the steps; S1 to S7 and the
speed step are done. Since S6 the newer `development-workflow.md` holds (2026-12-21): a trial before a plan is
approved, every new test seen to fail once, the user's look first, `/simplify` before `/code-review`, the advisor off,
trials and browser runs in the gitignored `out/<step>/`.

## Done

Everything up to v1.23.1 was built before the workflow: see `git log` and the `v*` releases.

- M1 drafted: the year in review as a story of cards, eight steps. Approved 2026-12-13.
- S1: the year's numbers, `/api/year/:year` (`coach.year`, `coach.year-data`), no interface yet. 311 tests. Approved 2026-12-13.
- S2: the year in review as a full-screen story, `#/year`, with its first seven cards (`views/year.cljs`), opened from
  More and, in December and January, from Today. 311 tests. Approved 2026-12-13.
- S3: two more cards, the year's GPS tracks as a drawing (`/api/year/:year/tracks`, `coach.year-tracks`) and the summits
  reached. 315 tests. Approved 2026-12-15.
- S4: four more cards, what the training did: fitness (CTL), cycling power, running and heart-rate zones. The cards moved
  into `views/year/`. 320 tests. Approved 2026-12-15.
- S5: three more cards: sleep, heart at rest (resting heart rate and HRV), plan and coach. 322 tests. Approved
  2026-12-15.
- S6: the last card, the year as one picture of 1080 × 1920 to save or share (`coach.year-picture`,
  `views/year/summary.cljs`), the GPS tracks on it only when switched on. 324 tests. Approved 2026-12-21.
- S7: Claude's review of the year, written on the athlete's click (`coach.year-review`, `views/year/review.cljs`).
  333 tests. Approved 2026-12-21.
- Speed step: the Map tab draws the heat once where it drew it twice, and the Peaks page's download map remembers its
  counts; everything else was measured and left as it is. 334 tests. Approved 2026-12-21.

## Not yet checked

- Speed step: the Map tab on a real phone, in Safari and in Firefox: does the heat show sooner, and does a pinch right
  after a drag look right? The times are from Chromium on a laptop, slowed to resemble a phone.
- Speed step: `/api/peaks/squares` on the server after the next release; and peak matching's time and memory in a sync
  with a new activity.

- S7: a review on real data, for two years and in two languages (Done when, point 4), with summit names and cycling power
  in it; Claude wrote three on made-up data.
- S7: the card on a real phone and in Firefox; French read by someone who speaks it.
- S7: a review while the spending limit is reached or the credits are out; only a stand-in answer was seen.

- S6: what the user tries on the phone and desktop (Done when, point 4): saving from the home-screen app and from a
  desktop in two languages, sharing from the phone, the switch, the earlier cards. Claude saw it in Chromium only.
- S6: "Share picture" at all: Chromium on Linux can't share files, so the button never showed, and the change for a tap
  before the file is made (Safari's NotAllowedError, then nothing) was neither run nor reviewed again.
- S6: the picture on real data, and in Firefox and Safari.
- S6: a year without GPS tracks (no switch), the "Loading…" state while the tracks load, the switch tapped twice
  quickly.

- S5: the three cards on real data: the averages against Trends, the sessions against the Plan page, the notes and
  adjustments against Settings' Claude tab.
- S5: the three cards on a real phone and in Firefox.
- S5: that the coach card counts an adjustment right after it is accepted; Claude tried a skipped session and an RPE,
  which take the same way (`app/api!`).
- S4: the four cards on real data: CTL against Trends, best power against the power curve, the dates of the FTP and VO2
  max changes, the first date of the race predictions.
- S4: the four cards on a real phone and in Firefox.
- S1: the year's numbers on a real database; only made-up activities were used.
- S3: the tracks card on real tracks: is 50 km the right area? A good part of the tracks starts outside it.
- S3: the peaks numbers against the Peaks page on real data.
- S3: the canvas on a real phone, and both cards in Firefox.
- S3: all pages after the change to `load-route!` (nothing under way is asked for twice; a sync and a restart load
  everything again) and the calendar's endless scrolling; Claude tried only the story and the Peaks page.
- S2: the story on a real phone (safe areas of the home-screen app, swipe, the picker), and in Firefox; Claude drove it
  in Chromium only.
- S2: the Today row in January (it opens last year) and its end on 1 February.
- S2: the charts of Trends and Today in both themes on real data, after `charts/css-var` and the colour tokens in
  `app.css` changed. The token values are the same as before; the made-up data drew hardly any charts there.

Carried over from before the workflow:

- "Send to device" has not been tried against real Garmin and COROS accounts (COROS tool access and its answer format, Garmin's walking and strength types).
- The parser for Garmin's menstrual calendar has not seen a real response.
- The Today card's history over long ranges was checked with made-up data only.
- The shorter coach's note (v1.21.1) was not looked at on real output.
- The 3D map with snapped summits and the snapping progress line were not checked in a browser.

## Known limits

- Peaks: an elevation tile that fails to decode fails its whole square on every retry.
- A Garmin login lasts about 180 days, an estimate: Garmin does not say when it ends.
- Speed: the first `/api/peaks/squares` after the app starts takes about 1.2 s on the server; only the Peaks page's
  download map waits for it. Keeping the counts in the database would need a migration.
- Speed: a very long activity takes up to about 0.4 s to answer on the server (usual ones 20 to 30 ms): its whole
  stream is sent, and thinning it would change the charts.

## Conventions

The rules later steps depend on are in `docs/conventions.md`, grouped by area.

## Next action

A plan session (`claude`, Opus 5.6, effort high, plan mode): "plan S8". Read `CLAUDE.md`, "Buffer steps", and
`IMPLEMENTATION.md`, S8, first. `out/` holds `speed/` (`serve.sh` starts a version on a trial copy without logins, sync or
downloads; `api_times.py`, `sync_watch.py`, `load.mjs`, `maptime.mjs` measure; `same.mjs`, `behaviour.mjs`, `three.mjs` compare
two versions of the map), `s07/` (`drive.mjs`, `layout.mjs`, `refused.mjs`, `mutate.clj`, the made-up database), `s06/`
(the made-up database's seed `seed.clj`, the Playwright scripts `drive.mjs` and `check2.mjs` with Playwright 1.48 in
`pw/`, the broken-on-purpose script `mutate.clj`, the saved pictures) and `cycle-science/` (the sources and notes of
cycle-science.md).

## Open questions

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
- Buffer step: `coach.peak-density` is pure but not in the `pure` ns-group of `.clj-kondo/config.edn`.
- Buffer step: source files over 600 lines are `heat.cljs`, `peaks.clj`, `api.clj`, `app.cljs`, `planner.clj`, `db.clj`, `garmin_mcp.clj` and `analysis.clj`. Functions over 60 lines that are more than a table of data or routes: `heat/map-2d`, `load/section`, `costs/settings-card`, `metrics/activity-metrics`, `planner/context`.
- Buffer step: the sport families exist three times (`overview/family`, `metrics/sport-family`, `ui/families`) and are
  not in Conventions' "Kept in step by hand". Can two go, or a test hold them together? They disagree: e-bike keys
  (`e_bike_mountain`) and `cyclocross` are "bike" for `overview/family` but not for `metrics/sport-family`, so the power
  curve, the FTP and the year's best power leave such rides out while the totals count them as bike (found in S4).
- Buffer step: `activity/peak-labels` is an older copy of `ui/dur-label` for the same five durations ("60 min" against "1 h").
- Year in review, tracks card: one very long tour, or a stray GPS fix far away that became a segment of its own, makes the
  frame huge and the home tracks tiny. It doesn't show in four real years (2026-12-15). Clip the frame around the area, or
  leave far segments out of it, once it does?
- After a change the app reloads only the open page; other pages loaded before keep their old answers until the next
  sync (found in S3; `app/api!` drops only the year in review's, after every change since S5). Drop them all there?
- Buffer step: `analysis/activities` reads and parses each row's `route` (the old activity cards' thumbnail), and
  nothing seems to draw it any more. Can it go, with the column (found in the speed step)?
- Speed: `/api/volume?from=all` takes 180 ms on the server, at most 285, and grows with the years, as it loads every
  activity with all its columns. The year in review's `/tracks` would take about 0.35 s with 1000 tracks in a year (made
  up, on a laptop): `busiest-area` and `year/bbox` are the places to look.
- Buffer step: the distance between two positions is calculated the same way in `track/metres-between`,
  `terrain/distance-m` and `summits/dist-m`. Can one serve all?
