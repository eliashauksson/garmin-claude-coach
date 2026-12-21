# History

The full record of every step, newest at the end, never rewritten. The format is in `development-workflow.md`, section 10. Only the "Fixes needed after merge" lines are filled in later, by buffer steps.
What was built before the workflow (up to v1.23.1) is in `git log` and the `v*` releases.

- S1 (the year's numbers): approved 2026-12-13. 311 tests (302 before), passing with `make test`. A new read-only route; no
  change to existing behaviour, config or the database.
  - **Built:** `coach.year` (pure): span, totals, sports, months, weekdays, streaks, biggest activities. `coach.year-data`:
    its DB glue. Route `/api/year/:year`, `year!` in `coach.api.http`. Plan: `docs/plans/s01-plan.md`.
  - **Decided** (user): hours are elapsed time, as on Today; any activity makes a day active; streak weeks are Monday weeks,
    cut at the year's ends; checked on made-up data.
  - **Found:** the app counts hours in two ways, elapsed on Today and moving on Trends and the activity page. The project's
    own `data/coach.db` has no activities, so the check used a temporary database and not `make offline`.
  - **Reviews:** `/code-review medium`, 0 findings. `/simplify` skipped, 439 changed lines.
  - **Runs:** `curl` on the made-up database for a full year, the current one, one without data and a bad year; the numbers
    matched the plan's table. The answer was also looked at in Firefox.
  - Models: plan Opus/high (in place of Fable), execute Opus/high, advisor off; both in one session
  - Review rounds before approval: 1
  - Plan changes during execute: none
  - Fixes needed after merge (filled in later):
  - Not checked: the numbers and the speed on a real database.
- S2 (the story and its first cards): approved 2026-12-13. 311 tests (311 before; `year-data-test` extended), passing with
  `make test`. A new page and one changed rule in `/api/year/:year`; no change to config or the database.
  - **Built:** `views/year.cljs`: the page `#/year?y=…&c=<card>`, a full-screen story with a progress bar, taps, swipes,
    arrow keys, Escape and a year picker. Cards: opening, totals, sports, months, weekdays, biggest days, streaks, kept as
    data in `cards`. Rows on More and, in December and January, on Today. `charts/*tokens*`, `ui/family-by-id`, the action
    `:replace-hash`, the metrics entry `year-review`. Plan: `docs/plans/s02-plan.md`.
  - **Decided** (user): the name in three languages; the card in the URL and the story as one history entry; dark in both
    themes with a colour per chapter; a 0.2 s fade, none with reduced motion; months and weekdays as two cards; no
    comparison when the records begin inside the year before. That rule stays as it is although COROS rides can hide a
    Garmin history that was never loaded (Open questions).
  - **Found:** a `var()` token is worked out where it is defined, so a part of the page with its own base tokens needs the
    derived ones again. They are now in one rule, `:root, .story`; all 72 tokens have the same values as before in both
    themes.
  - **Reviews:** `/code-review medium`, 4 findings, 3 fixed (a new card kept the scroll position, the picker kept the
    focus, the picker vanished while a year loaded or failed), 1 left to Open questions. `/simplify` ran (541 changed lines
    without the plan): one query, a copied animation and a copied token list removed. The advisor was asked twice.
  - **Runs:** the story driven in Chromium with Playwright on a made-up database: taps, swipes, keys, back, reload, the
    picker, a year with one activity and one with none, three languages at three sizes, the light theme, reduced motion.
    The user looked at the same database.
  - Models: plan Fable/high, execute Opus/high, advisor fable
  - Review rounds before approval: 1
  - Plan changes during execute: none in design; `recorded-before?` replaced by the years already loaded, the derived
    tokens in one shared rule instead of set again on `.story`
  - Fixes needed after merge (filled in later):
  - Not checked: real data and its speed, a real phone, Firefox, the Today row in January and on 1 February, the charts of
    Trends and Today on real data.
- S3 (map and peaks): approved 2026-12-15. 315 tests (311 before; `year-data-test` and the API's `year-test` extended),
  passing with `make test`. Two new sections in `/api/year/:year` and a new route; no change to config or the database.
  - **Built:** the cards tracks and peaks in `views/year.cljs`. `year/drawing` and `year/peaks` (pure), their queries in
    `year-data`, `track/busiest-area` and `track/thin`, `/api/year/:year/tracks`, `coach.year-tracks` (the canvas),
    `peaks/peaks-by-ids` made public, the metrics entry extended. Plan: `docs/plans/s03-plan.md`.
  - **Decided** (user): a drawing without a map under it; the tracks that start within 50 km of the busiest start, the
    rest counted; a colour per sport; up to five first-time peaks; peaks compared as a count; the Map tab unchanged.
  - **Found:** with "lighter" the routes repeated most turned white, so the lines are drawn over each other at 65 %. Each
    card is a route of its own, so tapping on asked for the slow tracks once per card: `load-route!` now skips what is
    under way. The same guard in `fetch!` would have broken the calendar's endless scrolling, which waits for its answer.
  - **Measured:** the tracks answer of 98 made-up tracks: 0.03 s, 27 KB.
  - **Reviews:** `/code-review medium`, 3 findings, 2 fixed (the repeated requests, old numbers after a visit was removed),
    1 left to Open questions (a far GPS fix or a long tour makes the drawing tiny). `/simplify` ran: one order for the
    peaks, one legend, no redraw on a sync poll. What changed after the review was tested but not reviewed again. The
    advisor was asked twice.
  - **Runs:** both cards driven in Chromium with Playwright on made-up databases, one with repeated routes: three
    languages, a phone's and a desktop's size, resizing, taps, keys, back, a failed and a slow answer, a visit removed.
  - Models: plan Fable/high, execute Opus/high, advisor fable
  - Review rounds before approval: 1
  - Plan changes during execute: none in design; more of `app.cljs` than the one line planned (Execute notes)
  - Fixes needed after merge (filled in later):
  - Not checked: real data and its speed (due before this step, missed), a real phone, Firefox.
- S4 (fitness and records): approved 2026-12-15. 320 tests (315 before; `year-data-test` extended), passing with `make
  test`. Four new sections in `/api/year/:year`; no new route, no change to config or the database.
  - **Built:** the cards fitness, power, running and zones in `views/year/fitness.cljs`; the nine older cards moved to
    `views/year/activities.cljs`, what they share to `views/year/common.cljs`. `year/fitness`, `year/power`, `year/running`
    and `year/zones` (pure), their queries in `year-data`, the metrics entry "year-fitness", `ui/zone-split` (the zone bar,
    shared with Trends). Plan: `docs/plans/s04-plan.md`.
  - **Decided** (user): four cards, one headline number each; only what is stored, no Garmin records; the app's FTP
    estimate only; five durations; the hardest week by TSS; peak fitness, best power and the Z1-Z2 share against the same
    dates of the year before, the rest against the year's own start.
  - **Found:** the two sport-family rules disagree on e-bikes, so the year's best power could have been an e-bike ride the
    power curve leaves out. It now uses the power curve's rule; the totals still count e-bikes as bike (Open questions).
  - **Measured:** the answer for a year of 465 made-up activities over 2.5 years: about 0.1 s, 13 KB.
  - **Reviews:** `/code-review medium`, 1 finding, fixed (the e-bikes). `/simplify` ran on all but the move: one zone bar
    instead of two, `dur-label` moved to `ui`, `headline` takes a change. What changed after the review was tested but not
    reviewed again. The advisor was asked twice.
  - **Runs:** the cards driven in Chromium with Playwright on a made-up database: three languages, three sizes, keys, a
    swipe, taps, links and back, parts of the data missing.
  - Models: plan Fable/high, execute Opus/high, advisor fable
  - Review rounds before approval: 1
  - Plan changes during execute: best power takes its rides by `metrics/sport-family`, not `overview/family`
  - Fixes needed after merge (filled in later):
  - Not checked: real data, a real phone, Firefox.
- S5 (recovery, plan and coach): approved 2026-12-15. 322 tests (320 before; `year-data-test` extended), passing with
  `make test`. Two new sections in `/api/year/:year`; no new route, no change to config or the database.
  - **Built:** the cards sleep and heart at rest in `views/year/recovery.cljs`, plan and coach in `views/year/coach.cljs`.
    `year/recovery` and `year/coach` (pure), their queries in `year-data`, `plan/workouts` with today as an argument, the
    metrics entry "year-recovery". Plan: `docs/plans/s05-plan.md`.
  - **Decided** (user): nothing about the cycle or pain; three cards, one headline number each; a health number is compared
    only when the year before has at least half as many measured days. Set by the plan: a month needs 10 measured days to be
    named lowest or highest; today's steps and today's open sessions are not counted; an adjustment counts when at least
    one of its changes was accepted; red and yellow as colours.
  - **Found:** the app kept the year's loaded answer after a change, so the coach card showed old counts; `app/api!` now
    drops it after every successful change.
  - **Measured:** the answer for a year on a made-up database (689 activities, 517 health days, 59 planned sessions): 0.07
    to 0.11 s, 13 KB.
  - **Reviews:** `/code-review medium`, 2 findings: 1 fixed (the old counts), 1 fixed in part (the same month as lowest and
    highest; two months can still show the same rounded value). The fixes were tested but not reviewed again. `/simplify`
    skipped (406 added lines without the plan). The advisor was asked three times.
  - **Runs:** the cards driven in Chromium with Playwright on a made-up database: three languages, three sizes, taps, a
    swipe, keys, links and back, parts of the data missing, a session skipped and an RPE saved.
  - Models: plan Fable/high, execute Opus/high, advisor fable
  - Review rounds before approval: 1
  - Plan changes during execute: none in design; one line of `app.cljs` more than planned, small ones in the Execute notes
  - Fixes needed after merge (filled in later):
  - Not checked: real data, a real phone, Firefox, accepting an adjustment with the year loaded.
