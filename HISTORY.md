# History

The full record of every step, newest at the end, never rewritten. The skill `step`, "Merge", says what an entry has. Entries until 2026-12-27 have a longer form, whose "Fixes needed after merge" lines buffer steps filled in.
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
  - Fixes needed after merge (filled in later): S2 (a year in which the records begin is no longer compared with)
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
  - Fixes needed after merge (filled in later): S3 (tapping on asked for the same answer once per card)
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
  - Fixes needed after merge (filled in later): S5 (the year's numbers stayed old after a change; S3 had fixed it for the peaks only)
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
  - Fixes needed after merge (filled in later): S8 (the sport rules that disagreed on e-bikes and cyclocross are one)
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
  - Fixes needed after merge (filled in later): none
  - Not checked: real data, a real phone, Firefox, accepting an adjustment with the year loaded.
- S6 (the summary card as a picture): approved 2026-12-21. 324 tests (322 before), passing with `make test`. A new last
  card in the story; no server code, route, config or database change.
  - **Built:** `coach.year-picture` (pure): `blocks` (what is on the picture, raw numbers) and `layout` (where each block
    stands on 1080 × 1920). `views/year/summary.cljs`: the texts from the story's own helpers, the drawing on a canvas,
    which is also what the card shows, the PNG made after every drawing, "Save picture" and, where the browser can share
    files, "Share picture". The tracks switch is page state (`[:ui :year-picture-tracks]`), off after every start.
    `year-tracks/colours`, `year/common` `height-text`, one CSS rule for a switch's knob. Plan: `docs/plans/s06-plan.md`.
  - **Decided** (user, 2026-12-15): 1080 × 1920; the card is the picture itself; on it the year (with "So far, to" in a year
    in progress), hours, the four totals, three sports, peaks and the highest; tracks only when switched on; no name of the
    athlete or of the app; two buttons. Set by the plan: no training load, each block only with its data, the tracks at
    least 520 px high, text shrinks to 60 % before it is cut, blue.
  - **Found:** a font shrunk once by the measured ratio can still be a hair too wide, so a long highest peak lost its
    " m"; it now shrinks until it fits. A tap on "Share picture" before the file was made shared after Safari's
    permission for the tap had passed, which made it save instead; that error now does nothing (the next tap shares).
  - **Written:** `README.md`, `docs/user-guide.html`, `docs/architecture.md`, `docs/conventions.md` (Peaks and maps: the
    tracks only once switched on), on the step branch.
  - **Checks:** lint 0 warnings, `make build` 0 warnings. Chromium with Playwright on a made-up database (`out/s06/`):
    three languages at 390 × 844, 360 × 640 and desktop, tracks off and on; eight saved PNGs, each 1080 × 1920 and looked
    at; tracks on, off and saved at once without tracks; the switch off after a reload; the picture dark in the light
    theme; taps, a swipe and keys leave the last card, the switch and buttons don't; the tracks and peaks cards and the
    Map tab's peaks switch as before. 17 rules broken on purpose (`out/s06/mutate.clj`), each caught.
  - **Reviews:** `/code-review medium` in the first execute session: its findings fixed (the buttons off while the tracks
    load, a second share tap, no file when the PNG can't be made, no `roundRect`). `/simplify` ran (about 690 changed
    lines): seven cleanups, two skipped. `/code-review medium` again after it: 1 finding (the early share tap), fixed and
    tested, not reviewed again.
  - **Size:** no function over 60 lines. `summary.cljs` is 260 lines (the plan said about 170). `app.cljs` (781) grew by 3.
  - Models: plan Fable/high, execute Opus/high in two sessions (built 2026-12-15, checked 2026-12-21), advisor fable
  - Review rounds before approval: 1
  - Plan changes during execute: none in design; small ones in the Execute notes
  - Fixes needed after merge (filled in later): none
  - Not checked: the user's phone and desktop checks (not reported), sharing at all, real data, Firefox and Safari, a
    year without tracks, the loading state, a quick double tap on the switch.
- S7 (Claude's review of the year): approved 2026-12-21. 333 tests (324 before), passing with `make test`. A new card
  before the summary, a new table `year_reviews`, a new route `POST /api/year/:year/review`, a new Claude task `year_review`.
  - **Built:** `coach.year-review`: `context` (pure, all Claude sees of a year), storage, `with-review` (adds `:review` to
    `/api/year/:year`), `write-soon!`. `views/year/review.cljs`: the card before, while and after writing, stale and failed.
    The task in `ai-settings` (Opus 5.5, medium, never through the batch), the texts in `translate/current-texts`, a label
    on the costs page. Plan: `docs/plans/s07-plan.md`.
  - **Decided** (user): Opus 5.5 at medium; only on the athlete's click; three short paragraphs and one thing to build on;
    numbers only, no takeaways of the coach's notes; summit names go to Claude. Set by the plan: rounded as the cards print,
    no ready-made changes, a failed rewrite keeps the earlier text, a request pending over 15 minutes counts as failed.
  - **Trial** before the plan was approved: seven reviews, no number missing from the input.
  - **Written:** `README.md` (also its Privacy table), `docs/user-guide.html`, `docs/architecture.md`,
    `docs/conventions.md` (Claude: the review is written from `context` only).
  - **Checks:** lint 0 warnings, `make build` 0 warnings. Chromium with Playwright on a made-up database (`out/s07/`): three
    real reviews (12 s for the first, about 0.05 USD each), one translated into German, the other states with stand-in
    answers, taps and keys, every card measured at four sizes. 21 rules broken on purpose (`out/s07/mutate.clj`), each caught.
  - **Reviews:** `/code-review high`, 4 findings, all fixed: a long review ran over the year picker, weekdays were bare
    numbers, a late answer could replace a newer review, a refused click said nothing. The fixes were tested but not
    reviewed again. `/simplify` skipped (389 added lines).
  - **Size:** no function over 60 lines. `api.clj` (849) grew by 12, `app.cljs` (782) by 1.
  - Models: plan Fable/high, execute Opus 5.6, advisor off
  - Review rounds before approval: 1
  - Plan changes during execute: none in design; small ones in the Execute notes
  - Fixes needed after merge (filled in later): none
  - Not checked: a review on real data, a real phone, Firefox, the spending limit or credits running out.
- Speed step (between S7 and S8): approved 2026-12-21. 334 tests (333 before), passing with `make test`. Measured first, then
  only the two things over the limits (an API answer over 300 ms on the server, a page over 2 s on the phone) made faster.
  - **Built:** `heat.cljs`: the tracks are decoded straight into JS arrays, the first zoom to them isn't animated, and
    however many events ask for a drawing, there is one per frame. `peaks.clj`: `shown-per-square` counts each loaded
    square once and remembers it (`shown-counts`). Plan: `docs/plans/speed-step-plan.md`.
  - **Decided** (user): the two limits; only these two fixes.
  - **Measured:** the Map tab's heat after 1.8 s instead of 2.3 s (1.6 s with a full cache; Chromium, slowed to resemble a
    phone), 2 full drawings while opening instead of 4. `/api/peaks/squares` 14 ms instead of about 50 on a laptop, same
    bytes; on the server it took 230 ms, 1.2 s when not asked for in a while. Everything else was under the limits, but
    for the longest activity (355 ms). Two scheduled syncs: 38 and 34 s, at most 342 MB.
  - **Trial** before the plan was approved: splitting the map code off `main.js` would save about 0.1 s on Today, so it was
    dropped. The slow places expected from reading the code (`analysis/activities`, `analysis/pmc`) were not over a limit.
  - **Written:** `docs/architecture.md`, `STATUS.md` (Known limits, Open questions). README and pictures not affected.
  - **Checks:** lint 0 warnings, `make build` 0 warnings. Heat and pins identical to `main` in 13 views (`out/speed/same.mjs`).
    Three rules broken on purpose, each caught by `squares-are-counted-once`.
  - **Reviews:** `reviewer` and `/code-review medium`, 2 findings in the code, both fixed: the view wasn't remembered after
    opening (3D opened elsewhere), and a zoom right after a drag showed the heat again. `out/speed/behaviour.mjs` failed on
    both before the fixes. The fixes were tested but not reviewed again. `/simplify` skipped (under 500 lines).
  - **Size:** `map-2d` 120 lines (114 before). `heat.cljs` (1395) grew by 14, `peaks.clj` (1219) by 13.
  - Models: plan Opus 5.6/xhigh, execute Opus 5.6 with the `executor` and `reviewer` subagents, in one session, advisor off
  - Review rounds before approval: 1
  - Plan changes during execute: none in design; the two fixes are in the Execute notes
  - Fixes needed after merge (filled in later): none
  - Not checked: a real phone, a real pinch, Safari and Firefox, the squares on the server (after the next release), peak
    matching in a sync. The user's look was at the build before the two fixes.
- S8 (the buffer step that ends M1): built 2026-12-21 and 2026-12-22, merge approved 2026-12-22. 352 tests (334 before), passing with
  `make test`. No new features. Plan: `docs/plans/s08-plan.md`.
  - **Security:** quitting, updating and starting with the computer are the main athlete's; both restore routes need the token,
    take at most 1 GB and wait for every athlete's sync, also for one that starts during the upload. The data folder and
    `config.edn` are the owner's only, from the start on and while data is moved. A backup's copy of the database, which
    everyone on the computer could read in `/tmp`, is made in the data folder.
  - **One sport rule:** `coach.sport` (`family`, `unassisted-ride?`, `session-kind`) replaces the copies in `overview`, `metrics`, `ui`,
    `plan`, `planner` and `adapt`. `analysis/scoring-rules`: each database scores all its activities once after the update.
  - **Found by the checks:** the first change from the Map tab to Peaks removed the map twice, and the error broke off the
    render (`charts/once-gone!`). It was on `main` too.
  - **Decided** (user, 2026-12-21): the six decisions in the plan. 2026-12-22: virtual, ultra and obstacle runs are scored by
    pace like every run, and any run fulfils a planned run, as any ride does a planned ride (`sport/session-kind`).
  - **Checks:** lint 0 warnings, `make build` 0 warnings. 343 API answers identical to `main` but for `route`, which nothing
    draws. `load-model compare` and `readiness-estimate compare` identical. The year's numbers equal to the raw tables and
    Trends for six real years. Every page, card and the calendar in Chromium and Firefox, in both themes; the 3D map draws the
    same. 462 colour values unchanged since S2. 42 rules broken on purpose, each caught. Backend coverage
    79.7 % of lines (77.6 % before).
  - **Reviews:** `/simplify` (four agents), the `reviewer` subagent and `/code-review high`. Fixed: old rides kept their old scores,
    an existing `config.edn` stayed readable, a sync during an upload was cut off, left database copies were never deleted,
    e-bikes' heart rate no longer counted for the threshold estimate, moved data was open while it was copied. The fixes were
    tested, not reviewed again. Left: old Safari versions can't restore (Known limits).
  - **Written:** README and user guide with a picture of the year (`docs/img/year.jpg`), `docs/img/README.md`, `docs/server.md`,
    Conventions, architecture. Athletes' first names replaced by made-up ones; the git history keeps the old ones.
  - **Size:** `api/routes` (292 lines) split into a function per group, the longest 67. `api.clj` grew from 849 to 928 lines.
  - Models: plan Opus 5.6, execute Opus 5.6 in two sessions, advisor off
  - Review rounds before approval:
  - Plan changes during execute: `quit` gets no token; the rest is in the Execute notes
  - Fixes needed after merge (filled in later):
  - Released as v1.24.0 on 2026-12-22. On the server the first sync and the rescoring of every athlete took 2.5 minutes together, at
    most 173 MB; no activity was lost and the summed training load moved by 2 at most. `/api/peaks/squares` answers in 0.25 s the
    first time measured, then in 0.02 s; the year in under 0.2 s.
  - Checked after the release: the year in review looks right on the user's phone; the peaks card of every year equals the Peaks page
    (`out/s08/server_year.py`).
  - Not checked: see `STATUS.md`, Not yet checked.
- Newest models (after S8): approved 2026-12-23. 382 tests (352 before), passing with the stop hook. Changes what Settings offers, the
  saved choices (converted when read) and some defaults; a new shared file, `claude-models.edn`; no change to the database.
  - **Asked** (user): the app should use the newest Fable, Opus, Sonnet and Haiku by itself when one is released.
  - **Built:** `coach.models` (lines, versions, the shared state, the daily check, going back), `claude/list-models`, only `end_turn`
    counts as a finished answer, `costs/price-of` with estimated prices, lines in place of models in `ai-settings` and on the
    costs page. Plan: `docs/plans/newest-models-plan.md`.
  - **Decided** (user, 2026-12-22): the seven points under the plan's Goal and the fixes after the review. 2026-12-23: coach's notes and
    athlete chat go from low to medium effort, the athlete summary from low to high, without a trial; the sentence about "≈" stands
    in two places, at the top of the page and below the model table, in place of every card that shows one.
  - **Trial** before the plan was approved: the API's list of models names each one's line and lifecycle, but no price.
  - **Written:** `README.md` (also its Privacy table), `docs/user-guide.html`, `docs/architecture.md`, `docs/conventions.md` (Claude),
    `docs/development.md`, `PLAN.md` (decision log).
  - **By eye** (user, 2026-12-23): the settings page looks right. The sentence was cut to two places after that look.
  - **Checks:** lint 0 warnings, `make build` 0 warnings. The settings page in Chromium on a made-up database, at two sizes and in three
    languages: no errors, nothing wider than the screen, the menu texts fit (`out/newest-models/look.mjs`). The sentence about "≈" in
    five cases (`notes.mjs`). The new rules broken on purpose in two rounds (`break.log`, `break-fixes.log`), each caught.
  - **Reviews:** two, with `/simplify` between them. The first had six findings, all fixed (the plan's fixes 1 to 6); the second two, both
    fixed: an answer under a dated model id had no price, and the tests took the lock of the project's `shared/` folder. The cut of
    the sentence was checked in the browser, not reviewed.
  - **Size:** `costs/settings-card` 101 lines (91 before), mostly a table. `api.clj` grew from 928 to 948 lines.
  - Models: Opus 5.6
  - Fixes needed after merge (filled in later):
  - Not checked: a real switch to a newer model, Firefox, a real phone, the new effort levels on real answers.
- S9 (two new rules for today's runners): approved 2026-12-24. 391 tests (382 before), passing with the stop hook. Changes the coaching rules,
  the plan checks and what Claude is sent; a new number in the athlete's summary (`aet_tested`); no change to config or the database.
  - **Asked** (user): two of five decisions from the research on more sports, split off because they change plans of today's athletes.
  - **Built:** the rules in `training-principles.md`; `plan-rules` (`too-long-runs`, one hard session until the AeT is tested);
    `planner/runs-before`, `longest_run_last_30_days_min` for Claude, both checks in adjustments too; `aet_tested` in `athlete-chat`.
    Plan: `docs/plans/s09-plan.md`.
  - **Decided** (user, 2026-12-23): the two rules (`PLAN.md`) and the four choices in the plan.
  - **Trial** before the plan was approved: both limits on a stored copy; few planned runs break the new one, all of them easy runs, which the
    old check didn't look at. Repeated with the real code.
  - **Written:** `training-principles.md`, `PLAN.md`, `STATUS.md`. README, user guide, pictures and `docs/` don't name the old rules.
  - **By eye:** nothing new to see but the texts of two warnings.
  - **Checks:** lint 0 warnings, `make build` 0 warnings. Haiku read six made-up documents correctly twice (`out/s09/tested.clj`, about 3 cents
    in all). The rules broken on purpose, 27 while building and 14 for the fixes (`out/s09/break.py`), each caught.
  - **Reviews:** `reviewer`, 5 findings, 4 fixed; `/code-review medium`, 11 findings, 8 fixed, the others as approved or in Open questions; a
    second `reviewer` after the fixes, 3 findings, all fixed. The last fixes were tested, not reviewed again. The main one: an adjustment
    didn't report a run of an unchanged week that it put over the limit. `/simplify` skipped (under 500 lines).
  - **Size:** `check-week` 74 lines, `planner/context` about 65, both longer than before. `planner.clj` grew from 710 to 779 lines.
  - Models: Opus 5.6; executor Opus 5.6/medium, reviewer Opus 5.6/high
  - Time, estimated / actual: building 15 / 11 min; checks 25 min / not measured, with two review rounds instead of one
  - Review rounds before approval: 1
  - Plan changes while building: small ones, in the Execute notes
  - Fixes needed after merge (filled in later):
  - Not checked: a real plan written under the new rules.
- S10 (rules for the new sports, text only, and for 5K): approved 2026-12-24. 393 tests (391 before), passing with the stop hook. Changes the
  coaching rules for a 5K goal; four new sections aren't sent to Claude yet. No change to the interface, config, the database or sync.
  - **Asked** (user): rules for eight sports and 5K, from the research of 2026-12-23. Second part after S9.
  - **Built:** CYCLING, MOUNTAIN SPORTS, SWIMMING, TRIATHLON / DUATHLON and the 5K lines in `training-principles.md`; `claude/unsent-sections` and
    `without-sections`; the public record `docs/research/sport-training.md` (245 papers with a DOI, and web pages). Plan: `docs/plans/s10-plan.md`.
  - **Decided** (user): three of the five decisions of 2026-12-23, five with the plan and three more before the merge, asked one at a time: the
    triathlete's long run, the growth of swimming and cycling, the longest swim (`PLAN.md`).
  - **Trial** before the plan was approved: the drafts combined in memory; without the new sections the text was exactly the old one.
  - **Written:** `docs/conventions.md`, `docs/architecture.md`, `docs/development.md`, `PLAN.md`, `STATUS.md`. README and user guide don't change, as
    nothing new can be used but the 5K rules.
  - **By eye:** nothing to see in the dashboard.
  - **Checks:** lint 0 warnings, `make app` with the new file in the jar. `out/s10/check.py`: 205 rules, each with a grade or (d), each [A] or [B] with a
    source in the record. Eight rules broken on purpose (`out/s10/break.py`), each caught. The safety rules compared with CDC, UIAA, four bodies
    for swimming and 17 abstracts: none wrong, four points added. No cited paper is retracted (`out/s10/retracted.py`). A real week by Opus for a
    made-up 5K runner followed the rules (`out/s10/trial.clj`, 11 cents).
  - **Reviews:** `reviewer`, 4 findings, and `/code-review medium`, 1, the same as the first of them: a retracted meta-analysis was cited. A second
    `reviewer` after the last three decisions, 6 findings; the main one: SWIMMING's own 10% undid the 20 minutes. All fixed; the last fixes were not
    reviewed again. `/simplify` skipped (15 lines of source).
  - **Size:** no function or source file over the limits.
  - Models: Opus 5.6; executor Opus 5.6/medium, reviewer Opus 5.6/high
  - Time, estimated / actual: building 25 min / about 17 until the pause; checks 30 min / not measured, with a pause and three decisions between
  - Review rounds before approval: 2
  - Plan changes while building: decisions 6 to 8 before the merge; small ones in the Execute notes
  - Fixes needed after merge (filled in later):
  - Not checked: a real plan for a real 5K goal; the new sports' rules in a plan, as nothing uses them yet.
- S11 (plans for cyclists): approved 2026-12-24. 413 tests (393 before), passing with the stop hook. New behaviour for athletes whose main sport is
  cycling; for runners the same requests, checks and signals. A new field in the athlete's overview; no change to config, the database or sync.
  - **Asked** (user): cycling as the first of the new sports.
  - **Built:** `coach.main-sport` (what differs between the sports), `athlete/sport`, eight ride sessions, `plan-rules` (`too-long`, `volume-warnings`),
    `planner`, `season-plan`, `claude/unsent-sections` by sport, `readiness` and `adapt` for rides, `athlete-chat/await-summary!`, the sport on the Athlete
    page, riding time and longest ride on a proposal. Plan: `docs/plans/s11-plan.md`.
  - **Decided** (user): four points with the plan (`PLAN.md`): the sport from the document, one main sport, e-bikes, no stage races.
  - **Trial** before the plan was approved: a week each for two made-up riders kept every limit (24 cents).
  - **Written:** `README.md`, `docs/user-guide.html`, `docs/conventions.md`, `docs/architecture.md`, `PLAN.md`, `STATUS.md`. No picture in `docs/img/` changes.
  - **By eye:** the user looked at the Plan and Athlete pages with a made-up cyclist on port 8090; Chromium in three languages, on a desktop and a phone,
    without errors.
  - **Checks:** lint and `make build` 0 warnings. `out/s11/same.sh`: 9060 outputs for a made-up runner the same as on `main`, and the request that adds
    blocks to old sessions. 54 rules broken on purpose (`out/s11/break.clj`), each caught. Haiku read the sport from six made-up documents, all right; a
    real season plan, week and adjustment by Opus for a made-up cyclist followed the rules (`out/s11/look/paid.clj`, 45 cents in all).
  - **Reviews:** `/simplify` (719 changed lines of source): the sport stored once instead of twice, one rule for the sessions that are checked and eased.
    `reviewer`, 5 findings, 4 fixed; `/code-review medium`, 3, 2 fixed, one the same as the reviewer's first: the automatic planning could run before the
    overview named the new sport. Left: a change of sport during a batch (Known limits), last week's sessions in Monday's signals (Open questions). The
    fixes were tested, not reviewed again.
  - **Size:** `planner.clj` grew from 779 to 820 lines. `check-week` is down to 62 lines, `planner/context` about 68, `adapt/signals` 113 as before.
  - Models: Opus 5.6; executor Opus 5.6/medium, reviewer Opus 5.6/high
  - Time, estimated / actual: building 30 / 31 min; checks 40 / 25 min
  - Review rounds before approval: 1
  - Plan changes while building: small ones, in the Execute notes
  - Fixes needed after merge (filled in later):
  - Not checked: real rides; a plan by Opus after the last changes to a cyclist's instructions; the year review's request for a runner wasn't compared with `main`.
- Codex reviewer (after S11): approved 2026-12-24. The app is unchanged: 413 tests as before, passing with the stop hook. New tools and changed rules for
  how a step is reviewed.
  - **Asked** (user): a review by a model of another company, without asking in between, and with nothing private reaching OpenAI.
  - **Built:** `tools/codex-review.sh`, `tools/codex-review-relay.js` and their test `tools/codex-review-test.sh`. Plan: `docs/plans/codex-reviewer-plan.md`.
  - **Decided** (user): Codex reviews beside the other two, on trial (`PLAN.md`).
  - **Trial** before the plan was approved: on S9 Codex had 8 findings, 3 held up, 2 of them seen by no other review (in `STATUS.md`, Open questions). Its own
    permission settings fail open, so it runs behind a fence of its own.
  - **Written:** `development-workflow.md`, `CLAUDE.md`, `PLAN.md`, `STATUS.md`. README and user guide don't change, as the app doesn't.
  - **By eye:** nothing to see in the dashboard.
  - **Checks:** lint 0 warnings, `tools/codex-review-test.sh` passed in 32 s with two other runs beside it, `--check` passed. The rules of the later fixes were
    broken on purpose, each caught. A short real request to Codex worked in the final fence.
  - **Reviews:** `reviewer`, `/code-review` and Codex on the first version: the fixes are round 3 of the plan. Codex (gpt-6.3-astra) again, 6 findings: 3 fixed, 2 true only
    within milliseconds, 1 harmless. `reviewer` on the whole branch, 6 findings: 4 fixed, 2 noted as known; the main one: the fence showed all of `/etc`. Codex on the
    final diff, 5 findings: 4 fixed, 1 noted as known. The last fixes were tested, not reviewed again. `/simplify` skipped (no program code of the app).
  - **Size:** no function over 60 lines but the tests' groups; the test script has 668 lines.
  - Models: Opus 5.6; executor Opus 5.6/medium, reviewer Opus 5.6/high, Codex gpt-6.3-astra/high
  - Time, estimated / actual: 10 to 15 min in all / not measured, much longer: three more rounds of fixes
  - Plan changes while building: rounds 2 to 5, in the Execute notes
  - Fixes needed after merge (filled in later):
  - Not checked: a review of a normal step from the main checkout; a login that Codex really renews during a review.
- Codex writer (after the Codex reviewer). The user approved the step and its merge on 2026-12-24. The app is unchanged, still at 413 tests.
  - **Asked** (user): Have Codex write everything people read in the project because the user prefers its style.
  - **Built:** `tools/codex-write.sh`, `tools/codex-writer.md` and `tools/codex-write-test.sh`. The writer and reviewer share `tools/codex-fence.sh` and
    `tools/codex-test-setup.sh`, split out of the review scripts.
  - **Decided** (user): After comparing both styles side by side, the user chose Codex's own style. Claude decides the content and checks the facts.
    Codex rewrites Claude's step plans and supplies the final interface text for Claude to insert verbatim. See `PLAN.md`.
  - **Trial** before the plan was approved: Codex rewrote the documents for two finished steps, Newest models and S9. See `docs/plans/codex-writer-plan.md`.
  - **Written:** Codex updated `CLAUDE.md`, `development-workflow.md`, `PLAN.md` and `STATUS.md`. Claude corrected 7 rules before review and 7 afterward.
    Codex wrote both records here and in `STATUS.md` (Claude made no corrections). No app changes meant no README or user guide changes.
  - **By eye:** The user viewed the style comparison page. Nothing changed in the dashboard.
  - **Checks:** Lint gave 0 warnings. With three other jobs running, `tools/codex-write-test.sh` passed in 36 s and `tools/codex-review-test.sh` in 35 s.
    The checks caught all 61 rules the `executor` deliberately broke and all 8 changes the main session made to test the fixes.
    Codex rewrote a made-up step plan in 1 min 2 s and kept every point.
  - **Reviews:** First of two Codex trials after S11. All 8 findings from `reviewer` were fixed or covered. The one from `/code-review medium` was fixed.
    All 8 from Codex (gpt-6.3-astra) held up, 6 unique to Codex. The fixes left one gap. An edit in the last milliseconds can still be overwritten.
    Codex found 6 more on the final diff. Five were fixed. Partial replacement in shared folders remains a known risk.
    The last fixes were tested without another review. The step skipped `/simplify` because it changed no app code.
  - **Size:** Only test functions exceed 60 lines.
  - Models: Opus 5.6, executor Opus 5.6/medium, reviewer Opus 5.6/high, Codex gpt-6.3-astra (high for reviews, medium for writing)
  - Time, estimated / actual: building 20 / about 10 min, documents, reviews and fixes 40 min / not measured
  - Plan changes while building: Minor changes are in the Execute notes.
  - Fixes needed after merge (filled in later):
  - Not checked: Codex writing interface text or rewriting a real step plan.
- Wrong warnings. User-approved, merged and released as v1.26.1 2026-12-24. 421 tests (413 before).
  - **Asked** (user): Stop false weekly time and Monday effort warnings for runners and cyclists.
  - **Built:** Compare against completed and remaining planned minutes, excluding misses. After marked recovery weeks, use the last normal
    week's total if higher and within four weeks. Signals see 42 days of past plans.
  - **Decided** (user): Approve `docs/plans/wrong-warnings-plan.md` as written. After review, include recovery comparisons and long hard sessions.
  - **Trial** before planning: Stored data showed neither warning. `out/wrong-warnings/made.clj` reproduced both with a fictional runner and
    exposed a missing check two weeks ahead. The post-build rerun matched expectations.
  - **Written:** Codex wrote the plan, these records and its first interface text (one warning, three languages, used verbatim). Claude's corrections: 0.
  - **By eye:** No pictures. Only one new message.
  - **Checks:** Lint and `make build` gave 0 warnings. Breaking each new test's rule made it fail. Second definitions untouched.
  - **Reviews:** Skipped `/simplify` (115 changed source lines). Before review the `executor` added planned race simulations to weekly totals.
    `/code-review medium` (1) caught the comparison after recovery. `reviewer` (4) caught rounding, today's second pending run and
    long hard sessions. All fixed. Counting manual completions was intentional. Codex (3) also caught rounding. The corrected signal checks
    the last two rated hard sessions. Both rounds flagged missing records, now written. Codex's second round (5) also found two open
    questions (`STATUS.md`), recordings under 30 seconds excluded (unchanged) and today's second run after accepting the first
    (fixed with a test, no further review).
  - **Size:** `planner.clj` (829 lines) and `adapt/signals` were already long. Both listed for the next buffer step.
  - Models: Opus 5.6, Codex
  - Time, estimated / actual: building 10–15 / 21 min, checks and fixes 25–30 plus 20–30 for additions / unmeasured
  - Review rounds before approval: 2
  - Plan changes while building: Execute notes.
  - Fixes needed after merge (filled in later):
  - Not checked: Real plans and real Monday signals.
- S12 (plans for mountain athletes): approved and merged 2026-12-24, released as v1.27.0 2026-12-25. 448 tests (421 before) passed with the stop hook.
  New for mountaineering, ski touring, trekking and hiking. Runner/cyclist warnings and requests (week, adjustment, season plan,
  coach chat) unchanged. `planned_workouts` and `proposal_items` gained `ascent_m`. No config/sync changes.
  - **Asked** (user): Add mountain sports next.
  - **Built:** `:mountain` in `coach.main-sport`, eleven `MTN_…` sessions, `analysis/training-secs`, ascent from proposal through acceptance,
    updated signals and readiness. `plan-rules` checks weekly time and ascent, longest day, loaded sessions and three easy days
    after `MTN_ME`, except goal days. Calendar and day page show total mountain time via `:training_s`.
  - **Decided** (user): Three choices in `PLAN.md` (runs count, plan ascent, include short breaks). After reviews, resume
    mountain checks 14 days after the goal starts. Rejected waiting until the following Monday or a new season plan.
  - **Trial** before approval: Compared real weeks against limits. A fictional mountaineer and ski tourer each got a week
    within every limit (33 cents, 25 announced).
  - **Written:** Codex wrote `docs/plans/s12-plan.md`, 31 interface texts in three languages, `README.md`, `docs/user-guide.html`,
    `docs/conventions.md`, `docs/architecture.md`, `docs/img/README.md` and these records. Claude changed two texts, corrected zero statements in the documents, one in
    these records, and replaced one athlete’s activity counts with proportions before plan publication. Added `docs/img/plan-mountain.png`.
  - **By eye** (user): “Looks right” (fictional mountaineer, Plan and Athlete, port 8090). Chromium, three languages,
    desktop and phone, no errors. Later calendar total read in Chromium only.
  - **Checks:** Lint and `make build` gave zero warnings. `out/s12/same.sh` matched `main` on 18,126 fictional runner/cyclist outputs.
    Caught all deliberate breaks (executor 49, goal days 2, later fixes 29), one after correcting its test.
    Haiku identified sports in 6/6 fictional documents. Opus followed the rules for a fictional trekker’s season plan, week and
    adjustment (47 cents total).
  - **Reviews:** Over 700 changed source lines prompted `/simplify` (shared session fields, repeated lookups removed).
    Fixed 4/5 `reviewer` findings, 8/8 `/code-review high` and 8/13 Codex (five unique). Codex rechecked fixes.
    Fixed 1/9 (run replacing undecided mountain session counted twice), tested without further review. Rest accepted or in `STATUS.md`.
  - **Size:** `planner.clj` 892 lines, `api.clj` 956, `db.clj` 670, `analysis.clj` 608, `adapt/signals` 118, `planner/context` 77,
    `plan-rules/check-week` 70, `readiness/check` 65. `analysis.clj` had 599 lines before, the rest was long already.
  - Models: Opus 5.6/high, executor Opus 5.6/medium, reviewer Opus 5.6/high, Codex gpt-6.3-astra
  - Time, estimated / actual: building 45 / about 25 min, checks 45 / about 45 min
  - Review rounds before approval: 1
  - Plan changes while building: 14-day exemption. Rest in Execute notes.
  - Fixes needed after merge (filled in later):
  - Not checked: A real mountain athlete's weeks or `MTN_DOWN`, `MTN_REC` and `MTN_LT_TEST` in real requests.
- S13 (training without a race day): approved and merged 2026-12-24, released as v1.27.0 2026-12-25. 458 tests (448 before) passed with the stop hook.
  Athletes without a race date get a season plan of 12 weeks and are offered the next one before it ends. No migration, config or sync changes: the column
  `season_plans.race_date` holds "" for such a plan.
  - **Asked** (user): Better onboarding for new athletes, as a chat with Claude. Its first question is what they train for, and the app could plan only
    towards a race, so this step came first. The chat itself is S14, planned but not approved.
  - **Built:** `ongoing` in the athlete's overview, `season-plan/target!`, `next-block?` and `keep-block`, `season/block-ending?`, a forecast to the end of the block, the
    offer on Today and Plan › Season, and pages that no longer speak of a race day to athletes without one.
  - **Decided** (user): Real ongoing plans, the next block only on a click, and free redrafts before a block's last three weeks (`PLAN.md`).
  - **Trial** before approval: Three made-up new athletes interviewed by Claude, a plan to a race, two blocks (0.69 USD, with those for S14).
  - **Written:** Codex wrote both step plans and 14 interface texts in three languages. Claude corrected two texts and brought the plans in line with S12, merged meanwhile.
    Then Codex's quota ran out: Claude wrote `README.md`, `docs/user-guide.html`, `docs/architecture.md`, `docs/conventions.md`, `docs/img/README.md`, `PLAN.md` and
    these records. Added `docs/img/plan-ongoing.png`.
  - **By eye** (user): "Looks right" (made-up cyclist in week 10 of 12, Season and Today, port 8090), with provisional texts. Chromium, three languages, desktop and
    phone, no errors. The final texts were seen by Claude on the README picture only.
  - **Checks:** Lint and `make build` gave zero warnings. `out/s13/same.sh` matched `main` on 27,210 records for a made-up runner, cyclist and mountaineer with a race.
    Caught all deliberate breaks (executor 28, one after correcting its test; later changes 3). Opus planned a valid block and week each for a made-up cyclist and hiker, and the next
    block with the weeks left unchanged (0.60 USD). Haiku read seven made-up files right, 28 of 28, after two fixes.
  - **Reviews:** `/simplify` skipped (416 changed source lines). `reviewer` and `/code-review high`: four findings held up and were fixed, three of them found by both: an offer
    whose click could only fail, weeks kept only by instruction, a past race that blocked ongoing training, and `ongoing` missing in the overview request. The fixes were tested but not reviewed again.
    Codex didn't review: its quota was used up, and the user chose to merge without waiting.
  - **Size:** `planner.clj` 894 lines, `api.clj` 958, `analysis.clj` 610, `api/plan-routes` 69; all were long already.
  - Models: Opus 5.6/high, executor Opus 5.6/medium, reviewer Opus 5.6/high, Codex as writer
  - Time, estimated / actual: building 25 min, checks 40 min / not measured, with an interruption while building
  - Review rounds before approval: 1
  - Plan changes while building: free redrafts early in a block. Rest in Execute notes.
  - Fixes needed after merge (filled in later):
  - Not checked: A real athlete's block. The French texts by a native speaker.
- S15 (plans for swimmers): approved and merged 2026-12-24, released as v1.27.0 2026-12-25. 477 tests (458 before) passed with the stop hook.
  New for athletes whose main sport is swimming. Everyone's recorded swims show metres and pace per 100 m. No migration, config or sync changes.
  - **Asked** (user): Plan swimming, the next of the new sports, and start before S13 and S14 were merged.
  - **Built:** `:swimming` in `coach.main-sport` with six `SWIM_` sessions, steps in metres with paces per 100 m (`distance_m`, `swim_pace`), `coach.workout/total-m` and `swim?`,
    `analysis/swim-pace`, the swim checks in `plan-rules`, `last_css_test` in the planner's context. The plan page shows a swim's sets, the page of a recorded swim metres and pace per 100 m.
    `device-workout/sendable` refuses swims.
  - **Decided** (user): Whole recorded time, no sending yet, load by heart rate, and the limits for swimmers (`PLAN.md`). Kilometres stay on the map popup, the feedback card,
    "Last activity", the activity table and the year in review.
  - **Trial** before approval: Four real weeks for made-up swimmers, 13 swims. All metres, paces and rests added up (0.70 USD, plus up to 0.40 for a run the app's restart cut off).
  - **Written:** Codex wrote the step plan. Then its quota ran out: Claude wrote the interface texts in three languages, `README.md`, `docs/user-guide.html`, `docs/architecture.md`,
    `docs/conventions.md`, `docs/research/sport-training.md`, `docs/img/README.md`, `PLAN.md` and these records. Added `docs/img/plan-swimmer.png` and `docs/img/swim-session.png`.
  - **By eye** (user): "Looks good" (made-up swimmer, port 8190). Chromium, three languages, desktop and phone, no errors, before the fixes after the reviews.
  - **Checks:** Lint and `make build` gave zero warnings. `out/s15/same.sh` matched `main` with S13 on 27,177 records for a made-up runner, cyclist and mountaineer.
    Caught all deliberate breaks (executor 45, after `/simplify` 7, after the reviews 9). Haiku read the main sport right in 6 of 6 made-up documents.
    Opus planned valid weeks and a season for an untested made-up swimmer and replaced swims by walks for a painful shoulder. With a planned or just finished CSS test it added no second one in a week or
    in three adjustments (about 1.14 USD together).
  - **Reviews:** `/simplify` ran. `/code-review high`: three findings shown, all fixed (the CSS test broke the app's own limits; it was planned again until its result was written down; a pace that included
    rests). `reviewer`: six findings, three fixed (a second test in an adjustment, a run with metres treated as a swim, wrong names in the Execute notes), one left to `STATUS.md`,
    two needed nothing (kilometres the user had accepted, records due after approval). The fixes were tested but not reviewed again.
    Codex didn't review: its quota was used up in two attempts, and the user chose to go on without it.
  - **Size:** `planner.clj` 916 lines, `api.clj` 958, `analysis.clj` 627. `planner/context`, `plan-rules/check-week` and `activity/view` grew. All were long already.
  - Models: Opus 5.6/xhigh, executor Opus 5.6/medium, reviewer Opus 5.6/high, Codex as writer of the plan
  - Time, estimated / actual: building 35 / about 23 min, checks 45 min / not measured, with waits for Codex
  - Review rounds before approval: 1
  - Plan changes while building: the CSS test's exemption. Rest in Execute notes.
  - Fixes needed after merge (filled in later):
  - Not checked: A real swimmer's weeks, a recorded open-water swim. The French texts by a native speaker.
- S14 (the first interview): approved and merged 2026-12-24, after S15, released as v1.27.0 2026-12-25. 487 tests (477 before) passed with the stop hook.
  A new athlete answers the coach's questions, about five, and gets the athlete file to check. No migration, config or sync changes, and no new route.
  - **Asked** (user): Better onboarding: a chat with Claude that starts with the most important questions, what they train for, experience, available time and preferences.
  - **Built:** `coach.interview` (instructions, `recorded`, `chat`), `coach.first-question`, `views/interview`. `POST /api/athlete/chat` is the interview while there is no athlete file.
    The page keeps the proposal and sends it back as a draft; the server saves nothing. `claude/unsent-sections` has `:any` for an athlete whose sport isn't known yet.
  - **Decided** (user): The questions and their order, that S14 is built after S13, and to go on without Codex after first waiting for its quota.
  - **Trial** before approval: with S13. Three made-up athletes, each with a file after five answers.
  - **Written:** Codex wrote the step plan. Then its quota ran out: Claude updated the plan and wrote the interface texts in three languages, `README.md` (also its Privacy table),
    `docs/user-guide.html`, `docs/architecture.md`, `docs/conventions.md`, `docs/img/README.md` and these records. Added `docs/img/onboarding.png`.
  - **By eye** (user): "Looks right" (made-up runner without a file, port 8090, provisional texts, four answers to tap instead of today's five).
  - **Checks:** Lint and `make build` gave zero warnings. `out/s13/same.sh` matched `main` with S15 on 27,210 records for a made-up runner, cyclist and mountaineer. A test holds the chat
    of an athlete with a file to its old request. Caught all deliberate breaks (executor 33, later 5). Playwright clicked through the interview against a stand-in for Claude, 16 checks.
    Live interviews with five made-up athletes (English, German, French; a race, a climb, a lake crossing, a race without a date, no race), two of them again after the fixes: every file complete, every season plan
    valid, someone with chest tightness sent to a doctor first. Three season plans needed a second request: two didn't finish in time, one lost its connection (about 2.10 USD together, 0.60 estimated).
  - **Reviews:** `/simplify` skipped: 494 changed source lines before the reviews, 524 with the fixes and swimming. `reviewer` and `/code-review medium`: four findings held up and were fixed, all found by both: loads
    not worked out yet sent as 0 while the history loads, no warning about a season plan in that time, a proposal that outlived a restored backup, and an interview without the principles of cycling and mountain sports.
    Two problems the executor noticed were fixed before: old COROS rides that made weeks without Garmin data look like a break, and late answers that opened a closed chat again.
    The fixes and the swimming part were tested but not reviewed again. Codex didn't review.
  - **Size:** `planner.clj`, `api.clj`, `app.cljs` (823 lines) grew a little; all were long already. No new function is over 60 lines.
  - Models: Opus 5.6/high, executor Opus 5.6/medium, reviewer Opus 5.6/high, Codex as writer of the plan
  - Time, estimated / actual: building 25 / about 17 min, checks 40 min / not measured, with waits for Codex
  - Review rounds before approval: 1
  - Plan changes while building: only loaded weeks in `recorded`, swimming. Rest in Execute notes.
  - Fixes needed after merge (filled in later):
  - Not checked: A real new athlete. The French texts by a native speaker.
- First week warning. Approved and merged 2026-12-24, released as v1.27.0 2026-12-25. 495 tests (487 before) passed with the stop hook.
  No migration, config or sync changes. Claude’s requests stayed the same.
  - **Asked** (user): Before release, fix new athletes’ false first-week “+10%” warning.
  - **Built:** `planner/unplanned-now?` identifies an unplanned current week. `planner/compared-week` picks the week and `plan-rules/compared-with` selects the wording.
    Six new warning texts. Whole-number arithmetic for weekly time limits.
  - **Decided** (user): Use the higher of the last two full weeks. Add one line of data to `batch-answer-follows-its-request`, which relied on the old comparison.
  - **Trial** before approval: Reproduced with a made-up runner on all seven days, compared four yardsticks on stored real running weeks
    (table in [the plan](docs/plans/first-week-plan.md#what-was-tried)) and tried a prototype.
  - **Written:** Codex wrote the plan and six texts in English, German and French, inserted verbatim. Claude's corrections: 0.
    Codex wrote these records. README, user guide and pictures unchanged.
  - **By eye** (user): Only the warning texts were new on screen. Nobody viewed them in the app.
  - **Checks:** Lint and `make build` gave no warnings. With a planned week, `out/s13/same.sh` matched `main` on 27,210 records for a made-up runner, cyclist and mountaineer.
    Caught all deliberate breaks (executor 29, one after review). Final code matched the prototype.
  - **Reviews:** Skipped `/simplify` (106 changed source lines). `reviewer` found no bugs, `/code-review medium` no important issues. Codex found two pre-existing issues in two rounds.
    Fixed rounding that could warn exactly at a personal limit such as 15%. Left the hidden open proposal in `STATUS.md`. The comparison is fairer there now.
  - **Size:** `planner.clj` 953 lines, already long.
  - Models: Opus 5.6/high, executor Opus 5.6/medium, reviewer Opus 5.6/high, Codex as writer and reviewer
  - Time, estimated / actual: building 15 / about 20 min including a stop for the test, checks 30 / about 15 min
  - Review rounds before approval: 1
  - Plan changes while building: one planned gym session in the test data.
  - Fixes needed after merge (filled in later):
  - Not checked: Real first weeks, real rides, mountain weeks or swims, French texts by a native speaker.
- Installer Java. Approved and merged 2026-12-25, before the release of v1.27.0 the same day. All 498 tests (495 before) passed with the stop hook. The app, database and configuration stayed unchanged.
  - **Asked** (user): The installation test failed. Secure the installers before v1.27.0.
  - **Built:** Both scripts pin the Java version, filenames and checksums. `verify` in `install.sh` and `Verify` in `install.ps1` check SHA-256 before extraction.
    Added `installers_test` and “An altered Java is refused” for Windows and Linux in `release.yml`.
  - **Decided** (user): Approved the plan and branch push for GitHub tests.
  - **Trial** before approval: The Java section of `install.sh` unpacked a small made-up archive but stopped on a wrong checksum, truncation or no working `sha256sum`.
    Compared checksums with GitHub, nixpkgs, Scoop and Adoptium’s Dockerfile. Neither ARM file had an independent source. See [the table](docs/plans/installer-java-plan.md#the-files).
  - **Written:** Codex wrote the plan, the release instructions in `docs/development.md`, the open questions and these records. Claude's corrections: 1.
    README, user guide and pictures unchanged.
  - **By eye** (user): Nothing new on screen in the app.
  - **Checks:** Lint gave no warnings. Frontend unchanged, so skipped `make build`. Two six-minute GitHub runs, the second with review fixes.
    On fresh Windows and Linux machines, installer copies with altered checksums refused Java. The originals installed Java and the app. Both smoke tests passed.
    Caught all deliberate breaks (executor 11, two after review).
  - **Reviews:** Skipped `/simplify` (`src` unchanged). `reviewer` had one minor finding. `/code-review medium` found no important issues. Codex reviewed twice.
    Fixed tests that let a repeated version assignment and a second Java URL pass. Windows now reports files it cannot check and removes rejected downloads from the temp folder.
    Left unchanged: Windows line endings break the new tests. The suite runs only on Linux.
  - **Size:** `install.sh` 310 lines, `install.ps1` 196.
  - Models: Opus 5.6/high, executor Opus 5.6/medium, reviewer Opus 5.6/high, Codex as writer and reviewer
  - Time, estimated / actual: building 10 / about 10 min, checks 25 / about 20 min
  - Review rounds before approval: 1
  - Plan changes while building: Windows checks the refusal message instead of the exit code. See [Execute notes](docs/plans/installer-java-plan.md#execute-notes).
  - Fixes needed after merge (filled in later):
  - Not checked: ARM installations and `shellcheck` (not installed).
- S16 (plans for triathletes and duathletes). Approved and merged 2026-12-25, released as v1.28.0 the same day. 521 tests (498 before) passed.
  No migration or sync changes. Six new overview settings. Expanded sport choices trigger one rewrite of old running overviews by Claude.
  - **Asked** (user): Plan triathlon and duathlon next.
  - **Built:** `:triathlon` and `:duathlon` use `:parts` in `coach.main-sport`. Added `BRICK` and `BRICK_RP`. `plan-rules/check-week` checks each sport and the whole week.
    `plan/with-done` matches bricks by start time. `adapt/part-signals` evaluates each sport. Interview and athlete chat support both.
  - **Decided** (user): Link two sessions per brick. Rejected one multisport workout. Split multisport recordings separately later.
  - **Trial** before approval: Opus planned five fictional build weeks for 1.21 USD.
  - **Written:** Codex wrote the plan, 27 interface texts then three warnings in English, German and French, `README.md`, `docs/user-guide.html`, `docs/img/README.md`,
    `docs/conventions.md`, `docs/architecture.md`, `docs/research/sport-training.md` and these records. Claude's corrections: 1 (a French warning’s verb assumed a man).
    Added `docs/img/plan-triathlete.png`.
  - **By eye** (user): “Looks good” (fictional triathlete’s plan, brick on its day, Athlete page).
  - **Checks:** Warning-free lint and `make build`. `out/s16/all_tests.sh` substituted for the stop hook (same lint and tests, parallel halves).
    `out/s16/same.sh` matched `main` on 48,231 records for a fictional runner, cyclist, mountaineer and swimmer. Caught all 61 deliberate breaks.
    Haiku correctly extracted sports and values from seven fictional documents. Live requests for fictional athletes drew no app warnings (specific week, race week,
    adjustment and season plan about 1.83 USD, then 0.20 USD for a week after an unplanned week). Phone and desktop (three languages) showed no script errors or overflow.
  - **Reviews:** Ran `/simplify` (over 500 changed source lines). `reviewer` found four minor issues. Fixed fatigue signals from hard bricks’ easy parts and
    overlooked hard swims sharing a brick’s slot. Kept matching after bike commutes as planned (also found by `/code-review medium`) and duplicate gym warnings.
    Codex (two rounds) confirmed the signal and alone found five more, all fixed. Moving rides across weeks stranded brick runs. The first fix counted
    skipped rides. A warning called one sport’s minutes the higher of two weeks. Instructions omitted comparison weeks for unfinished or unplanned
    weeks and contradicted AM/PM rules for bricks. Other findings predated S16 (see `STATUS.md`) or didn’t hold up (an easy run after a hard ride stays easy).
    Final fixes unreviewed.
  - **Size:** Already long (lines) `planner.clj` 979, `api.clj` 962, `analysis.clj` 627. Older definitions over 60 lines include
    `adapt/signals` 84 (118 before `/simplify`), `athlete-chat/system-intro` 77, `planner/context` 75, `plan-rules/check-week` 70, `api/plan-routes` 68, `readiness/check` 66.
  - Models: Opus 5.6/high, executor Opus 5.6/medium, reviewer Opus 5.6/high, Codex as writer and reviewer
  - Time, estimated / actual: building 30 / about 25 min, checks 60 / about 35 min
  - Review rounds before approval: 1
  - Plan changes while building: See [Execute notes](docs/plans/s16-plan.md#execute-notes).
  - Fixes needed after merge (filled in later): `sending-test` passed only on a computer with Garmin and COROS logins, so GitHub's first release run of v1.28.0 stopped
    at the tests and published nothing. The test now sets the logins itself; all 521 tests also pass in an empty home folder.
  - Not checked: Real triathletes and duathletes, recorded bricks, French texts by a native speaker.
- New workflow (after S16): approved 2026-12-25. The app is unchanged: 521 tests as before, passing with the stop hook. New rules, skills and tools for
  Claude and Codex on `chore/workflow-2026-12`. The plan covered another project too and is not in this repository.
  - **Asked** (user): bring over the whole new version of the general workflow, which uses less of Codex's limit.
  - **Built:** `CLAUDE.md` with 1,398 words (2,301 before), the skills `step`, `buffer-step` and `write-docs` in `.claude/skills/`, and
    `development-workflow.md` without the parts for new projects (5,000 words, 12,400 before). The Codex scripts of the general workflow with this
    project's settings: they put plan and diff into the prompt, write from facts with a cheaper model, and show what is left of the limit.
    The stop hook gives its reason as JSON. `tools/python/check_docs.py` finds names of files in the documents that don't exist.
  - **Decided** (user): Claude writes plans, records and commit messages again, and Codex the texts for readers. Codex reviews a step once. See `PLAN.md`.
  - **Trial** before the plan was approved, in copies: which skill starts for eleven kinds of request, the script tests and the hook. At first 4 of 10 sessions
    read the whole `development-workflow.md` for nothing; one sentence in `CLAUDE.md` stopped that.
  - **Found:** with the old hook, a missing header ("No such file or directory") let Claude stop although the build failed. In a real session Claude Code
    took it for a missing hook. With the new one Claude names the header.
  - **Written:** Claude wrote everything; Codex was not used. `STATUS.md` and `docs/development.md` follow the new rules.
  - **By eye:** Nothing changed in the dashboard.
  - **Checks:** `tools/codex-review-test.sh` 271 and `tools/codex-write-test.sh` 222 checks, `test_check_docs.py` 12 tests, the hook with stand-ins 8 of 8.
    All 23 trial sessions on the finished branches started the right skill, or none. Two rules broken on purpose, both caught.
  - **Reviews:** `reviewer`, 8 findings and one open question. Seven findings were fixed, among them a lost rule: names in credits and cited papers stay in Codex's texts.
    One is accepted: no test looks at the real efforts and limits, as they are meant to be changed. The open question, whether Claude sees the hook's reason, was
    settled in a real session: it does. `/code-review` and Codex did not run (agreed in the plan). The fixes were tested, not reviewed again.
  - Models: plan Opus 5.6/xhigh, executor Opus 5.6/medium, reviewer Opus 5.6/high
  - Time, estimated / actual, with the other project: building 15 / about 6 min, checks and fixes 25 / about 15 min
  - Review rounds before approval: 1
  - Plan changes while building: small ones, none to the rules.
  - Fixes needed after merge (filled in later):
  - Not checked: a real step under these rules, and how much of Codex's limit it saves.
- Faster checks (after the new workflow): approved 2026-12-25. The app is unchanged: 521 tests as before, passing with the stop hook. The workflow's
  files only, on `chore/faster-checks`. The plan covered another project too and is not in this repository.
  - **Asked** (user): make the workflow faster, as every check and test takes a while. No check is dropped.
  - **Measured** (session logs of S14 to S16 here and of three steps of the other project, from the end of the build to the end of the step, 11.4
    hours together): 35 % studies, reviews and Codex in the background, 33 % waiting for the user, 14 % Claude, 12 % tests and builds, 6 % other
    commands. A review takes 2 to 5 minutes, and they run side by side. Full test runs by hand were not recorded, so the stop hook repeated them on
    the same code (S16).
  - **Built:** the stop hook records a pass by the content of the files, in the git folder that all worktrees share; `--always` runs all the same, for
    the clean checkout. It locks its checkout and doesn't count a pass if the code changed during the run. `/code-review` and Codex start before the
    documents are done, the `reviewer` after. Checks that don't depend on the user's look run during it. The rule on slow commands holds for the main
    session too. Codex's warning about a changed diff only looks at what Codex reviews. In `CLAUDE.md` (1,398 words) examples and repetitions went to
    stay under the limit.
  - **Decided** (user): the hook watches `installer/` and `build.clj` too, which `installers_test` and `conventions_test` read. Before, a change to
    these alone was not tested again.
  - **Written:** Claude wrote everything; Codex was not used.
  - **Checks:** the stop hook for real in a new worktree, and a second time, when it ended at once. The hook with stand-ins 29 of 29; in the general
    workflow eleven of its rules broken on purpose, all caught. A change to `installer/` or `build.clj` makes the hook test again.
    `tools/codex-review-test.sh` 274 checks.
  - **Reviews:** the change itself was reviewed twice in the general workflow (10 findings; 9 fixed, one not confirmed: a killed test run may go on
    beside the next one). `reviewer` on the transfer to both projects, 6 findings: a pointer, an instruction and a note on `make app` were put back,
    two are accepted (shorter sentences; the time in the hook's header), one was decided by the user (above). `/code-review` and Codex did not run.
    The last fixes were tested, not reviewed again.
  - Models: Opus 5.6/xhigh, reviewer Opus 5.6/high; no executor
  - Review rounds before approval: 1
  - Fixes needed after merge (filled in later):
  - Not checked: a real step under these rules, and how much time it saves.
- Smoke test in Chrome: approved 2026-12-25. The skill `smoke-test`, with which Claude goes through the whole dashboard in the user's Chrome on made-up data. The app is
  unchanged. `serve.sh` starts it cut off from logins, sync and Claude, `sweep.js` checks every page. First run: 18 pages on a desktop and at phone width, 15 in an empty app,
  three languages, both themes, the main actions; six findings, in `STATUS.md` (Open questions). Five faults made on purpose, all caught. The first
  version missed content that is too wide, as `app.css` clips the page; the earlier scripts in `out/` measure it the same way and miss it too. Not reviewed. Claude wrote it.
  - **Decided** (user): the full run before every release and in buffer steps, the short page check when a step changes what the dashboard shows. The rules are in
    `docs/development.md` (Making a release) and the skills `buffer-step`, `step` (check 1) and `smoke-test`.
  - **Checks:** `serve.sh` also tried from a worktree, where steps are sometimes built: it runs the worktree's code on the data of the main checkout.
  - Not checked: the short page check in a real step.
- Fixes of the smoke test's six findings: approved 2026-12-25. After a change, also of the language, and when Claude finishes something, every other page's data is dropped (`app/refresh!`;
  `year/without-years` is gone); the 3D map clears its track with an empty list; the Map tab's notices start beside the menu; the detail of Body Battery is named after
  what it shows, the day's highest; "Last activity", "How did it go?" and "Latest activities" show the time that `ui/active-secs` gives; signals and plan warnings show
  dates as the pages do, Claude's requests keep theirs. The user looked at Today, Plan and the map, before the fixes from the reviews.
  - **Checks:** 521 tests. Page checks (`smoke.agree()`, new, and additions to `pages` and `map3d`) found all six on the old build, none on the new one; ten rules of
    the pages and four of the server broken on purpose, all caught. They ran in Chromium, as Chrome wasn't connected. Not checked in a run: the reload after
    a translation and after a new athlete's summary, which need Claude.
  - **Reviews:** `/code-review medium`: the new test could start a real Claude request on a computer with a key, fixed. `reviewer`: two gaps (the language, the athlete's
    summary and translations left other pages old; the Map's own error was still under the menu) and four checks that were too weak, fixed; an answer on its way can
    bring old data back, in `STATUS.md` (Open questions). `reviewer` on these fixes: a plan that Claude finishes while another page is open left the others old, fixed;
    that last fix was checked in a run, not reviewed again.
- Day page: the heading "Planned" goes once all of the day's sessions are done; it stood there with nothing under it (found by the full smoke test before v1.28.0, already so in v1.27.0). 2026-12-25.
  521 tests. `smoke.pages()` now reports a heading with nothing under it: it did on the old build, not on the new one. All page checks ran again on both test apps, in Chromium.
  The full smoke test on the code before this fix: script checks, clicks and the 3D map in Chrome, the look at the pages, the 2D map's clicks and the tooltip in Chromium, because
  Chrome draws nothing while its window is covered. The update from v1.27.0 was tried on copies of the data: 343 answers compared, only the planned field `moving_s` is new.
- v1.28.0 (S16, the six fixes, the day page): released 2026-12-25 and put on the server the same day, after a backup for each athlete; all pages answered 12 s after the start of the
  update. The first release run stopped at a test that needed logins (see S16), so the tag was set anew on the corrected commit, with the user's yes; nothing had been published.
- The stop hook runs the tests in an empty home folder and without the variables that hold logins, as GitHub does: 2026-12-25. A test that needs this computer's logins
  now fails here too, not only at a release. With the old `sending-test` the hook fails as GitHub's run did; on the present code all 521 tests pass. `make test` by hand still sees the logins.
- S17 (the wiki). Approved and merged 2026-12-25. 539 tests (521 before), passing with the stop hook. New pages and texts only: no migration, no change to the API, the formulas, the plan rules or what Claude gets
  (`git diff` of `src/clj` and `training-principles.md` is empty).
  - **Asked** (user): a more in-depth wiki: first all metrics in more detail, then a page that shows how a training is built; a page on the training principles of every sport the app plans; and, after the
    sample, a list of the research findings with links at the end of each page.
  - **Built:** `#/wiki` (`views/wiki.cljs`) with "How a training is built", the shared basics and five sport pages (15 chapters for disciplines); "More detail" for the 59 metrics outside the basics, found by the search
    too; 83 research findings with 114 links to studies. Texts as data in `src/cljc/coach/wiki/`, 771 of them in each dictionary. "Metrics explained" on More became "Wiki".
  - **Decided** (user): the plan, and the sample's shape, depth and tone ("Yes, like this"). By the plan: in the app, not on the website; pages by main sport, chapters by discipline; labels for how sure a rule is.
  - **Measured / Found:** `main.js` was expected to grow by a quarter (trial before approval). Codex's three finished writing runs took about 81,000 tokens. The principles pages have 1,280 to 1,750 English words, not
    900 to 1,100, as every rule kept its figures. Three present texts contradicted the facts and were corrected: Body Battery starts at 5, W/kg uses the last weigh-in, and the load ratio's levels are Garmin's (optimal to 1.4).
    All 245 DOIs of the research document fit Crossref's title, first author and year. The Metrics search took 80–170 ms for a word with the longer texts, now 30–60 ms (Chromium).
  - **Written:** Codex wrote the five remaining principles pages and Garmin's own values, in three runs; Claude corrected statements on each page. A fourth run was stopped after 10 minutes without an answer, so Claude wrote the 105 texts about the
    app's own values, all findings, `README.md`, `docs/user-guide.html`, `docs/img/README.md`, `docs/conventions.md`, `docs/architecture.md` and these records, and had written the sample. New picture `docs/img/wiki.png`.
  - **By eye** (user, 2026-12-25): the sample, the finished pages ("Yes, like this") and the final state in the running app ("looks good").
  - **Checks:** lint, `make build` and `make app` without warnings (`make app` before the last corrections of texts). Page check of `smoke-test` with 26 pages on a desktop and a phone, `smoke.agree()` and the 3D map, in Chromium; every wiki page
    in three languages at two widths. Every rule read beside its source line; `check_texts.py`: 407 rules, nothing to look at. Rules broken on purpose: all caught, after two tests were strengthened (42 days of fitness; the
    recovery weeks' and the growth's figures). 57 saved pages were the same before and after `/simplify`.
  - **Reviews:** `/simplify` with four reviewers (shared findings written once, copies replaced by helpers, the search). `/code-review medium`: the stop hook didn't test again when only the research document changed, fixed, with a test.
    `reviewer`: 7 findings, all held up, all fixed; wrong or contradictory texts and gaps in the documents, no code bug. The fixes were tested, not reviewed again. Codex's review didn't run: a writing run had failed.
  - **Size:** no new function over 60 lines, no new file over 600. `app.cljs` (833) and `app.css` (1,221) were long before.
  - Models: Opus 5.6/xhigh, executor and reviewer as their files set, Codex as writer
  - Time, estimated / actual: building 50 min, checks 1 h / about 2 h 20 min in all, with the user's looks and the research findings, which were not in the plan
  - Review rounds before approval: 2 (the research findings; the final state)
  - Plan changes while building: the research findings; see [Execute notes](docs/plans/s17-plan.md#execute-notes).
  - Fixes needed after merge (filled in later):
  - Not checked: the German and French texts by a native speaker, the pages in Chrome and on a real phone, the studies beyond what `docs/research/sport-training.md` says.
- v1.29.0 (S17): released 2026-12-25 and put on the server the same day, after a backup for each athlete; it answered with the new version 12 s after the start of the update, and all three dashboards have the wiki. GitHub's run passed at the first try in 6 minutes: the tests, the build and both installers on fresh Windows and Linux machines. The published
  file's checksum fits, and it starts in an empty folder with the wiki in it. The update from v1.28.0 was tried on a copy of the made-up runner's data: 281 answers compared, all the same but the path of a
  file that differs between the two folders. Java 21.0.13.1 was still the newest. Codex wrote the notes; Claude corrected 2 statements (the title promised the reader's own training plan; the athlete file).
  - Not checked: the full smoke test. Chrome wasn't connected, and the user chose to skip it.
- One heavy job at a time on the whole computer (the workflow's files only): asked for by the user 2026-12-25, on `chore/one-heavy-job`. The app is unchanged. The stop hook, `CLAUDE.md` and the `step` skill use the script `heavy.sh` in `~/.claude/tools/`: a heavy job waits until no other runs, in any session or project, and Claude says what it waits for and about how long. This replaces "at most two", which each session had to remember by itself. The script and the hook's waiting are tested and reviewed in the workflow's own repository.
  - **Limits:** tests that are started without the script are not recognised, as their process is only called `java`.
- Branch first, commits as backup, and only a timing has the computer to itself (the workflow's files and one test): asked for by the user, approved 2026-12-27, on `chore/branch-first`. The app is unchanged. `branch-guard.sh` refuses edits and commits on `main`, on `claude/...` branches and on a detached checkout; the git hook runs it before `make lint`. The stop hook tests the folder the session works in, two runs in one folder wait for each other, and its log is now in `out/stop-hook/`: `make app` deletes `target/`, where nothing of the tests lies any more, so the two can run side by side. Heavy jobs run side by side again, which replaces the entry above. A Codex review can be made against another branch than `main` (`REVIEW_BASE`). Branches are still not pushed, as the repository is public.
  - **Found:** the tests in `peaks_test.clj` went through the peak worker's own pauses, up to 10 s each while the processor is over 60 % busy (`peaks/cpu-limit`). Beside other jobs they ran into the stop hook's limit of 800 s. The tests now switch the pause off; the app keeps it.
  - **Checks:** the tests of the guard, of the stop hook, of both Codex scripts and of `check_docs.py`. Six rules broken on purpose in copies, each caught: the guard's line in the git hook, the lock between two runs of the stop hook, the guard on `claude/...`, the stop hook's change of folder, `REVIEW_BASE`, and a lint error in a commit on a branch.
  - Not checked: the guard and the stop hook inside a running Claude Code session.
- A smaller workflow (the workflow's files and records only): asked for by the user and approved 2026-12-29, after the one that landmotun got the same day, on `chore/slim-workflow`. The app is unchanged. `CLAUDE.md` and the skills `step` and `write-docs` are rewritten; `checks.md`, the skill `buffer-step` and `development-workflow.md` are gone, with the `executor`, the bounded change, the fresh reader of plans, the separate tester, and `/code-review` and `/simplify` in ordinary steps (`PLAN.md`, decision log). The `reviewer` is now in this repository, `.claude/agents/`.
  - **Moved:** the lists of `STATUS.md`, word for word, to `docs/known-limits.md`, `docs/open-questions.md`, `docs/step-notes.md` and `docs/out-folder.md`. Left out were only the two paragraphs on the workflow of 2026-12-25 and the entry on how much time its faster checks save.
  - **Checks:** the full tests (539), those of the stop hook (five new cases), the branch guard and `check_docs.py` pass. A fresh subagent read the change: 9 findings, 7 fixed. Left: without `heavy.sh`, a failing run by hand may be repeated once by the automatic one; old check numbers in the finished S8 of `IMPLEMENTATION.md`.
  - Not checked: a real step under these rules; the two Codex scripts' tests in full, which fail in the same places on `main` in this cloud container, as it has no `bwrap`.
  - **Stop hook:** it also tests where `heavy.sh` is missing, as in a cloud session; until now it skipped the tests there. Where Clojure is missing it says that nothing was tested and lets Claude stop.
- Older training rules researched again, and two new training limits (`docs/plans/training-limits-plan.md`). Approved and merged 2026-12-29, not released.
  - **Asked** (user): research again, with Opus 5.6, what an older model had researched: the general rules, running from 10K to ultra, and the menstrual cycle. The user took all proposed changes and approved the plan of the two that alter warnings.
  - **Built:** new rule texts in `training-principles.md` and `cycle-science.md`, their evidence in `docs/research/sport-training.md`, and the wiki in three languages. A gap between the thresholds of 10–15% now allows one hard session a week in that sport; above 15% there is no Z3–Z5 (before: none above 10%). From three runs a week on, the long run may take half the endurance time, up to 3 hours, or 35% once that is more.
  - **Reviews:** Codex and the `reviewer`, on the user's computer. One bug: above 15%, two race-pace sessions gave no warning, while 10–15% did. Also skimo and base texts that contradicted the middle level, a stale cycling line, and "15%" shown for 15.3%. A second look by the `reviewer` found the same bug in weeks that mix race pace with Z3–Z5. All fixed; the fix of that last one was tested, not reviewed again.
  - **Checks:** full tests, lint and `make build` without warnings from a clean checkout; the new rules broken on purpose, each caught by a test.
  - Not checked: a real weekly plan from Claude under the new rules; the German and French texts by a native speaker. Codex didn't review `docs/research/sport-training.md`.
- S25 (own sessions in the plan): approved 2026-12-29. 567 tests. New table `activity_plan`; three new routes.
  - **Built:** the athlete adds sessions of their own on Plan › Week and the day page (sport, day, minutes, effort). They and recorded training that
    nobody planned are marked "Extra", count in the load and stand beside the week's planned time. On an activity's page the athlete corrects
    what the app guessed. A heavy extra session starts a suggested adjustment. Plan: `docs/plans/s25-plan.md`.
  - **Decided** (user): Claude suggests by itself, nothing changes without a yes; a suggestion from the athlete's average day (CTL) and 30 TSS on; the
    coach never changes an own session; moving planned sessions is a later step.
  - **Reviews:** Codex 10 findings, the `reviewer` 14, then 6 each in two looks at the fixes. Most were about when a suggestion starts, is replaced
    or is taken back; that part was rewritten once (`planner/restart!`, `suggest-around!`). Fixed with tests, except two older flaws (open questions)
    and one rare case (known limits).
  - **Runs:** for a made-up runner without extra training the requests to Claude are the same, byte for byte, as before. Pages checked in Chromium.
  - **Not checked:** a real answer from Claude to the new signals; Safari and a phone; the README's plan pictures lack the new button.
- S20 (flyover videos): approved 2026-12-29. 581 tests. New library `mediabunny` (MPL-2.0), loaded only on the flyover's page.
  - **Built:** a button under an activity's map opens a film of its route over 3D satellite terrain, with the numbers, the elevation profile and
    highlights (highest point, top speed, a run's fastest minute). It is saved as an MP4 in the browser, in portrait or landscape, and uploaded
    nowhere. Everything saved as a video goes through `coach.video`. Plan: `docs/plans/s20-plan.md`.
  - **Decided** (user): the first and last 200 m are hidden by default, with a switch; after the first look closer, faster and with highlights "if
    sensible".
  - **Measured:** a 10 km run makes a film of 18.5 s, saved in 35 s in Chrome on the user's computer (Intel Iris Xe).
  - **Reviews:** Codex 10 findings, the `reviewer` 8 and gaps in the tests; all fixed. Among them: a sync that ended threw away a film being saved,
    failed map tiles left holes, and short routes hid less than 200 m. The fixes were tested, not reviewed again.
  - **Checks:** full tests, lint and `make build` without warnings from a clean checkout; the rules of `coach.flyover` broken on purpose, each
    caught. Saving, cancelling, a sync, failing tiles and playing again in Chromium; ten real recordings on the user's computer.
  - **Not checked:** Safari and phones; the German and French texts by a native speaker. A ridge can still hide a little of the route.
- S30 (better models while the Max credit lasts): approved 2026-12-29. 598 tests. New file `claude-credit.edn` in the app folder; new route `PUT /api/claude/credit`.
  - **Built:** a switch on the API costs page says that there is a Claude Max plan with its $100 of API credit a month. Then plans use Fable and chats
    Opus, both at high effort, until all athletes together spent $90 in 31 days; after that the token-saving models. Plan: `docs/plans/s30-plan.md`.
  - **Decided** (user): a switch, as the API tells neither the plan nor the credit left; Fable for plans; a choice made by hand always wins.
  - **Measured:** a paid trial with a made-up cyclist, 2.09 USD, 7 of 7 answers valid. A week plan on Fable takes about two minutes and costs about $0.60, or
    $0.29 in the batch. An active athlete goes from about $6 to $13 a month; how many requests that means is a guess.
  - **Reviews:** the `reviewer` 5 findings, Codex 8, the `reviewer` 5 more on those fixes; all fixed. Most were about spending left out of the sum and about
    choices made on a page that was no longer up to date. The very last fixes were tested, not reviewed again.
  - **Checks:** full tests, lint and `make build` without warnings from a clean checkout; the rules broken on purpose, each caught by a test. The page in Chromium in
    three languages, also at a phone's width.
  - **Not checked:** the switch with real spending on the server; the German and French texts by a native speaker (Claude wrote them, not Codex).
- S24 (wear of gear): approved 2026-12-29. 627 tests. New tables `gear`, `gear_parts`, `activity_gear` and `activity_things`; new page Gear under More.
  - **Built:** bikes, shoes and anything else (skis, a backpack), each with parts and jobs, counted in km, hours or days. A part has a range: from its
    start the app asks for a check, then ever more often. The range learns from what wore out before. Plan: `docs/plans/s24-plan.md`.
  - **Decided** (user): ranges instead of limits; one default bike and one default pair, changed per activity, and no guessing; parts are never preset;
    after the first look, also gear that isn't on the list and parts of anything.
  - **Runs:** on a copy of the user's data the kilometres matched the recorded activities (45 runs and hikes, 1 ride). `/api/gear` took 13 to 75 ms.
  - **Reviews:** Codex and the `reviewer`, on the user's computer; findings fixed with tests, three left in the open questions. The most important:
    a choice made by hand could be lost when a COROS ride was joined with its Garmin copy, deleted gear added again got none of its activities, and
    short ranges were rounded wrongly.
  - **Checks:** full tests, lint and `make build` without warnings, before the merge of `main` also from a clean checkout; the rules broken on purpose,
    each caught except one that is guarded twice. The page in Chromium in three languages, also at a phone's width.
  - **Not checked:** a real sync with Garmin or COROS; Firefox and Safari; the last fixes to the dialogs after `main` was merged in, beyond adding,
    ranges and choosing; the German and French texts by a native speaker.
- S18 (animations of a time frame): approved 2026-12-29. 653 tests. New routes `/api/animation` and `/api/animation/places`; new page Animations under More.
  - **Built:** five animations of any time frame, on the page and as cards of the year in review: Tangle, Month by month, Layers, One way (all
    kilometres across a globe with real countries) and Place by place (the routes of each place at once, on the map). Plan: `docs/plans/s18-plan.md`.
  - **Decided** (user): all of them, for a time frame the athlete picks; saving as a video is the next step (S19). After looks on the user's own data: a real
    globe for One way; no frame around the map, flights between places, places of 5 km around, and all routes always in the picture.
  - **Found:** OpenStreetMap's tile policy forbids loading an animation's map ahead, so the page asks only for the next second.
  - **Measured:** frames of 17 ms in the median in Chromium, with 2,473 routes at once 100 ms for the slowest twentieth.
  - **Reviews:** Codex 10 findings and the `reviewer`'s; fixed with tests where the code is shared with the server, except places across the 180th
    meridian (known limits). The fixes were tested, not reviewed again.
  - **Checks:** full tests, lint and a release build without warnings from a clean checkout, `main` with S24 and S30 included; the rules broken on
    purpose, each caught. No route leaves the picture in any frame on made-up data, nor on the user's own before the last fixes.
  - **Not checked:** a phone and Safari; a real sync while an animation runs; the German and French texts by a native speaker.
- S28 (looking back at past activities): approved 2026-12-29. 705 tests. New tables `activity_lines`, `places`, `place_efforts` and `record_exclusions`, and
  `map_names` in the shared database; new page Looking back under More, "How it compares" and splits on every activity's page.
  - **Built:** the app finds climbs and routes done again in the recordings, with every time, two days side by side and times at the same heart rate;
    records and how they improved; a search over all activities; this year against earlier ones. Plan: `docs/plans/s28-plan.md`.
  - **Decided** (user): laps from the watch as a step of their own (S29); the comparison at the end of the activity's page; climbs and routes get their
    names from the map by themselves, and the athlete can rename them at any time. For that the app asks Overpass by itself, for whole 0.25° tiles.
  - **Measured:** 2,000 made-up activities take 34 s once, an activity's comparison at most 0.13 s. It ran on the user's real recordings without errors.
  - **Reviews:** Codex 10 findings, the `reviewer` 5 and gaps in the tests; all but two fixed (the plan has them). The most important: an activity whose
    sport was corrected later kept its old rankings, and pages opened during the first run stayed half finished. The `reviewer` read those fixes
    too and found two more faults; the last fixes were tested, not reviewed again.
  - **Checks:** full tests, lint and a release build without warnings from a clean checkout, `main` with S18, S24 and S30 included; the rules broken on
    purpose, each caught except one that is guarded twice. The pages in Chromium in three languages, also at a phone's width.
  - **Not checked:** Safari and a real phone; the last fixes on real recordings; the German and French texts by a native speaker (Claude wrote them).
- S26 (route builder): approved 2026-12-29. 746 tests. New table `routes`; new routes `/api/routes…`; new page Map › Routes. Nothing is sent to
  Garmin or COROS; that is S27.
  - **Built:** routes for road, gravel, hiking and trail running, drawn point by point or suggested as a loop of a given length, with climbing,
    surface, time and height profile; straight lines where the map has no path; saving and GPX. `coach.routes`, `coach.routing` (BRouter 1.7.10 as a
    process of its own, own profiles in `resources/brouter/`), `coach.route` and `coach.route-draft` (pure). Plan: `docs/plans/s26-plan.md`.
  - **Decided** (user): the plan as written; straight lines, mixable with paths, after seeing the first version.
  - **Measured:** roads come in 5° squares, 65 and 255 MB for two of them; the engine takes about 320 MB of memory while it runs.
  - **Reviews:** Codex and the reviewer, 19 findings, 18 fixed. The ones that mattered: loops replaced a drawing, a saved loop differed from the one
    shown, GPX took the old way while a new one was looked for, walkers were led over private ways. Left as a known limit: the date line.
  - **Checks:** full tests, lint and a release build without warnings from a clean checkout, `main` with S18 and S28 included; the rules broken
    once each; the page in Chromium at desktop and phone size, in three languages.
  - Not checked: a real phone, Safari, Windows, the server; climbing and time against real rides.
- S19 (an animation as a video): approved 2026-12-29. 749 tests. No new route, table or library.
  - **Built:** "Save video" on the Animations page makes an upright MP4 (720 x 1280) of any of the five animations, in the browser, through `coach.video`.
    The map of Place by place is darkened tile by tile instead of by CSS, so that page and film look the same. Plan: `docs/plans/s19-plan.md`.
  - **Decided** (user): in Place by place the areas around starts and finishes stay empty by default, with a switch.
  - **Changed from the plan:** the empty circles come from a fixed grid of 300 m (`coach.hidden`). Circles moved by chance would have pointed at a door
    as soon as several starts from it lay on each other.
  - **Measured:** a film of 17.7 s saved in 4.9 s in Chrome on the user's computer (6 MB); Place by place, 60 s of film, in 43 s in Chromium with software
    graphics (46 MB).
  - **Reviews:** the `reviewer` 5 findings, Codex 7, three of them the same; fixed, or written down as a limit. The most important: a map tile that failed once stopped the film, another
    start city while saving let a film begin again by itself, and the guide promised too much about how well a home is hidden. The fixes were tested, not reviewed again.
  - **Checks:** full tests, lint and a release build without warnings from a clean checkout; the rules of `coach.hidden` broken on purpose, each caught. All five
    saved in Chromium on made-up data; cancelling, failing tiles, a browser without an encoder.
  - **Not checked:** a phone, Safari and Firefox; a sync that ends while a film is saved; the German and French texts by a native speaker.
- v1.30.0 (S18, S20, S24, S25, S26, S28, S30, the training rules of 2026-12-29): released 2026-12-29 from f930396 and put on the server the same day, after a backup for each athlete.
  It answered with the new version after 12 to 15 s, 20 of 20 pages and API addresses per athlete answer, and the installed file has the published checksum. The one-time look through the old activities
  took under a minute, naming the climbs and routes about two; the app peaked at 288 MB. GitHub's run passed at the first try, as did two trial runs without publishing.
  - **Before it:** the full smoke test in Chromium, and the update from v1.29.0 on a copy of the made-up data: no old row lost or changed, 279 answers compared, 239 with new fields only, 1 other file path.
  - **Decided** (user): released with the findings unfixed. The Garmin "Log in" stays grey when the browser fills in the fields without an input event (old, form unchanged since v1.29.0); one climb can be listed
    several times under Repeats (S28); "Longest time" in the records is elapsed time, the list shows moving time. Fixes are made on branches of their own.
  - A cloud session can't push a tag or edit a release (HTTP 403): the tag was pushed from the user's computer.
- Fix (2026-12-29): the Garmin login in Settings also works with an email and password that a password manager filled in: its button stayed grey, as the
  app only knew what was typed. An empty field gets the focus. Checked in Chromium with a stand-in for the login; `/code-review medium`.
- S29 (laps from the watch) and two fixes of S28: approved 2026-12-29. 763 tests. New table `activity_laps`; no new route. Nothing is written to Garmin or COROS,
  and nothing new leaves the machine.
  - **Built:** the laps of runs, rides and swims, from Garmin (one reading request per activity, 40 a sync, newest first) and from COROS's FIT files; the tab "Laps" on
    an activity's page with how even the fast ones were; "The same session before", this one and up to four earlier ones. `coach.laps` (pure). Plan: `docs/plans/s29-plan.md`.
  - **Fixed:** one climb was listed several times under Repeats; "Longest time" counted breaks. `repeats/version` 3: every database looks through its activities once more.
  - **Decided** (user): the plan as written, old laps included; the look, on made-up data; reading 15 more activities that looked like intervals.
  - **Measured on real laps** (55 activities, read only): all loaded. Garmin calls a workout's fast laps ACTIVE and many ordinary laps INTERVAL. At first 7 of 12 real
    sessions were read right; after the rules were changed 12 of 12, and none of the other 43 was taken for one.
  - **Reviews:** Codex 10 findings, the `reviewer` 11, then 4 on the fixes and 4 on the climbs; all fixed. The most important: Garmin's answer wasn't kept, a COROS ride that
    Garmin has too lost its laps, and a run that shortened two climbs at once would have failed. The rules changed after the real laps were tested, not reviewed again.
  - **Checks:** full tests, lint and a build without warnings from a clean checkout; the rules broken on purpose, each caught. The page in Chromium in three languages and
    at a phone's width, and on the user's computer with their own laps.
  - **Not checked:** laps pressed only by hand on a real session; real laps from COROS; Safari and a real phone; the German and French texts by a native speaker.
- S27 (a planned route to the watch): approved 2026-12-29. 765 tests before S29 came in. Three new columns in `routes`, one script, no new library.
  - **Built:** "Send to device" for a saved route: a private course in Garmin Connect with its heights, queued for the device, or a file in the route library of
    the COROS app. Garmin through a small script of our own with four commands (`coach.garmin-courses`), as the pinned connector loses the heights and can't queue a course.
    Plan: `docs/plans/s27-plan.md`.
  - **Decided** (user): one press goes as far as the device; one test course in their account before building (made, checked and deleted again).
  - **Tried for real** (user): the first press failed before it reached Garmin (a wrong type in the start of the script, which the tests had stood in for); the second
    brought the route to the watch.
  - **Reviews:** Codex 10 findings, the `reviewer` 7, then 6 on the fixes; all fixed. The most important: a straight, flat stretch ridden there and back got lost when the
    line was thinned; a route could go to another device than the one shown; COROS counted an unclear answer as sent. The last fixes were tested, not reviewed again.
  - **Checks:** full tests, lint and a build without warnings from a clean checkout; the rules broken on purpose, each caught; the page in Chromium with stand-ins.
  - **Not checked:** COROS for real, sending the same route again for real, a real phone, Safari. The README's picture doesn't show the new button yet.
- v1.31.0 (S19, S27, S29, the Garmin login fix, two fixes of S28): released 2026-12-29 from 8f0129a and put on the server the same day, after a backup for each athlete.
  It answered with the new version after 14 s, 21 of 21 addresses per athlete answer, the installed file has the published checksum, and no activity, workout or feedback was lost. The new look through old
  activities took about 3 minutes, and the first laps (about 40 per athlete) came with the first sync. GitHub's run passed at the first try, as did a trial run without publishing.
  - **Before it:** the smoke test in Chromium (all pages and the new features; the other buttons were tried on v1.30.0 the same day) and the update from v1.30.0 on a copy of the made-up data: 278 of 279 answers the
    same, 1 other file path. The three findings of v1.30.0 are fixed. Two small new ones are in the open questions.
- S33 (eating suggestions): approved 2026-12-29. 807 tests. No new table and no new library; two switches per athlete, off until switched on.
  - **Built:** the page Eating and a card on Today: how much carbohydrate and protein the day's training asks for, example meals placed around it with a label and
    "Another idea", food during a session, nutrients and supplements, for seven ways of eating and what an athlete avoids. Fixed rules (`coach.eating`, pure); Ask the coach
    names the same amounts. Research: `docs/research/eating.md`. Plan: `docs/plans/s33-plan.md`.
  - **Decided** (user): suggestions first, then fuel plans (S34) and recipes (S35); "How you eat" on the Athlete page; only the supplements that fit the coming training;
    three changes after research on nutrition apps (labels, swapping, folded nutrients).
  - **Reviews:** Codex 10 findings, the `reviewer` 10, then 7 on the fixes; all fixed or the plan corrected. The most important: after an edit of the athlete file an allergy or illness was
    unknown until Claude had read it, and amounts were shown; an answer of Claude for the text before an edit passed for the new one; light athletes were asked for up to 83% of
    a very long day's energy as carbohydrate. The last fixes were tested, not reviewed again.
  - **Checks:** full tests, lint and a build without warnings from a clean checkout; the rules broken on purpose, each caught; the page in Chromium in three languages and at a phone's width.
  - **Not checked:** a real answer from Claude (overview with how the athlete eats, the chat), real athletes' data, Safari and a real phone, the German and French texts by a native speaker.
    Claude wrote the texts, not Codex. The README has no picture of the page.
- S36 (own menu and Today page): approved 2026-12-29. 815 tests. No new table and no new library.
  - **Built:** Edit on More puts each page into the menu, under More or away, and Edit on Today switches each card on or off; arrows set the order.
    `coach.layout` (pure) has the one list of pages and cards, and a new one shows for everyone at its default place. The server keeps the choice per athlete
    (`/api/layout`). Two cards are new and off by default: goal race, fitness and form. Plan: `docs/plans/s36-plan.md`.
  - **Decided** (user): the default stays as it was; the look, after a clickable draft. Claude: a phone's bar holds three pages, the others stand at the top of More there;
    the offer to plan the next block always shows; a hidden card changes nothing in the plan.
  - **Reviews:** Codex 10 findings, the `reviewer` 9; fixed, except two kept on purpose. The most important: a device with an old copy could overwrite the server's choice,
    and quick changes were lost on a reload. The fixes, and the merge with S33 (Eating), were tested, not reviewed again.
  - **Checks:** full tests, lint and a build without warnings; the rules broken on purpose, each caught; in Chromium the default Today and More measure the same as in `main`
    before, with eating suggestions off and on, on a computer and at a phone's width; two devices, quick taps, full browser storage, German and French.
  - **Not checked:** a real phone, Safari, the German and French texts by a native speaker. Claude wrote the texts, not Codex. Some README pictures need retaking.
- Longer round trips in the route builder (direct, 2026-12-30): up to 300 km by road bike, 250 gravel, 80 hiking, 160 trail (were 100, 80, 30, 40); the bikes' slider moves in
  steps of 5 km. Tried with the real engine and roads: three loops of 300 km took 33 seconds. With it: a way over 100 km is looked for when a dragged point is let go, not
  before; a search that takes too long isn't repeated; roads missing for a larger circle are offered; the lines kept in memory are limited by their points.
- S31 (strength training): approved 2026-12-29, merged 2026-12-30. Two new tables (programs, logs), no new library.
  - **Built:** the page Strength under More: a program of two sessions, A and B, that runs up to the goal, from Claude or from the app's own suggestion; 25 exercises with a
    moving figure, steps and common mistakes; an editor, own exercises and "Always in"; logging in the gym or afterwards, also without a connection; the next weight by a fixed
    rule; progress; a link from the week plan and one entry with the watch's recording. Research per sport: `docs/research/sport-training.md`. Plan: `docs/plans/s31-plan.md`.
  - **Decided** (user): the prototype and the look; the length follows the goal, not a fixed 12 or 20 weeks; approve and edit everything; a gentler restart after a
    break (over two weeks no step up, from four weeks about 10% less; the numbers are judgement).
  - **Reviews:** Codex 10 findings, the `reviewer` 10, then 5 on the fixes and 7 on the restart rule; all fixed. The most important could lose written-down sets: a correction
    beside an open session, two tabs without a connection, a full browser storage, two logs sent at the same time. The last fixes were tested, not reviewed again.
  - **Checks:** full tests, lint and a build without warnings from a clean checkout; the rules broken on purpose, each caught; the page in Chromium in three languages and at a
    phone's width.
  - **Tried for real** (by Claude on the user's computer, at the user's request): one program for a made-up runner with a tight calf, in 20 seconds for $0.06:
    usable, within the 45 minutes asked for, with less calf work.
  - **Not checked:** a real change of a program by Claude, a real phone, Safari, the German and French texts by a native speaker. The storage in the browser has no automatic test.
- S34 (fuel and drink): approved 2026-12-29, merged 2026-12-30. No new table (two new columns in the workout feedback) and no new library.
  - **Built:** a plan for each planned long session and, from two weeks before it, the goal race: what to eat before, g of carbohydrate and ml an hour, what to pack, what
    to do afterwards. A new athlete gets suggestions; the coach asks in a talk what they like, and those fuels come first. After a long session they tap what they had and how
    the stomach was: what went well comes first, what went badly drops out. Sweat tests with the own scale set the amount to drink. Fixed rules (`coach.fuel`, pure).
    Research: `docs/research/eating.md`. Plan: `docs/plans/s34-plan.md`.
  - **Decided** (user): the coach asks in a talk, not a list; the look. Claude: 15 g an hour more only after a good session two weeks or more after the last change.
  - **Reviews:** the `reviewer` 15 findings, Codex 10; all fixed. The most important: the least to drink could miss the 2% limit, and the swim of a triathlon counted as time to
    drink; own fuels could go against the way of eating; the day's meals and the plan named different amounts; a food that went badly could stay on the list. The fixes were
    tested, not reviewed again.
  - **Checks:** 909 tests, lint and a build without warnings from a clean checkout; the rules broken on purpose, each caught; the pages in Chromium in three languages at a phone's width.
  - **Tried for real** (on the user's computer, agreed): one talk of a made-up runner, 3 requests, $0.07; it asked, proposed the text and the plan used it, but left out the porridge
    before the race. The prompt was changed after that and not tried again.
  - **Not checked:** a real athlete's data, a real race, a real phone, Safari, the German and French texts by a native speaker. Claude wrote the texts, not Codex.
- S32 (stretching routines): approved 2026-12-29, merged 2026-12-30. 927 tests. One new table (`stretch_prefs`), no new library.
  - **Built:** the weekly suggestions bring short stretching routines, mornings and evenings, accepted one by one and shown on Plan, Today, the day and the calendar; the page
    Stretching under More: 15 stretches with a moving figure, how to do them, what to feel and common mistakes; routines per main sport that the athlete changes ("Always include",
    taking out, stiff places); a guided mode with a clock. A routine is no session: no load, never missed, never sent to a watch. Plan: `docs/plans/s32-plan.md`.
  - **Decided** (user): the coach places them in the weekly suggestions; the prototype and the look; science per sport (`docs/research/sport-training.md`).
  - **Reviews:** Codex 10 findings, the `reviewer` 10, 17 different ones; fixed, except the dose of some routines, kept as in the prototype. The most important: a week turned down
    except for its routine was planned again, at a cost each time; deleting the season plan left routines behind; "Done" could claim a routine that wasn't saved. The fixes, and the
    merge with S31, S33, S34 and S36, were tested, not reviewed again.
  - **Checks:** full tests, lint and a build without warnings; the rules broken on purpose, each caught; the guided mode and the week's suggestion clicked through in Chromium.
  - **Tried for real** (on the user's computer, agreed): one week for a made-up runner with stiff calves and hips, $0.11: legs on Monday, Wednesday and Friday evening, the moving
    routine on Sunday morning, each with a fitting reason; no warning by the app. Claude didn't pick the hips routine.
  - **Not checked:** a week of a real athlete, a real phone, Safari, the notes by a physiotherapist, the German and French texts by a native speaker. Five of the
    sixteen studies were read as abstracts only.
- S39 (loops to new places and over peaks, three levels of climbing): approved and merged 2026-12-30. 956 tests. New column `routes.explore`, no new table and no new library.
  - **Built:** a suggested loop has a goal: any, new places (prefers ways off the athlete's heatmap and says how much is new) or peaks (as many as fit, also only those not
    reached yet). For drawn routes "Prefer new ones" and "Add the nearest peak". Climbing: avoid, normal, seek; for the first and the last the loop's points are chosen by the
    terrain (`coach.hill-loops`). Plan: `docs/plans/s39-plan.md`.
  - **Decided** (user): also when drawing; three levels of climbing; "Avoid climbs" has to find the flat way beside a river (it climbed 400 m on a hike); then the look.
  - **Figures** (real engine and roads): "Avoid climbs" from one start, average of four directions: hike 12 km 109 to 44 m, 20 km 215 to 105 m, gravel 40 km 456 to 135 m. New
    places: 86 % new on average for 15 km. Up to 10 s per direction, a 40 km gravel loop where the athlete has been a lot 27 to 50 s for all eight.
  - **Reviews:** Codex and a second reader 14 findings, the reviewer 5 more in the fixes; the plan lists the most important. The corrections after the last look were tested,
    not reviewed again.
  - **Checks:** full tests, lint and a build without warnings from a clean checkout; the rules broken on purpose, each caught; on the user's computer a loop of both kinds and
    an added peak on their own data.
  - **Not checked:** a real phone, Safari, Windows, a small server, a walked loop; the German and French texts by a native speaker. Claude wrote the texts, Codex proposed corrections.
- S35 (recipes): approved and merged 2026-12-30. No new table, no new library, no request to Claude, nothing leaves the machine.
  - **Built:** 36 recipes of the app's own (`coach.recipes`, pure); under each breakfast, lunch and dinner on the Eating page one that fits how the athlete eats, weighed for the day's
    training, for one to six people; favourites and "Not for me"; a page with all of them in the Wiki, with a search; a switch, on while the eating suggestions are. Plan: `docs/plans/s35-plan.md`.
  - **Decided** (user): a fixed collection of 36, no shopping list; after the first look the page with all recipes, where both marks can be changed.
  - **Figures:** over about 34,000 portions the carbohydrate is within 10%, or 10 g, in more than 98%, never more than 25 g off; protein at most 10 g short; no plate above 900 g.
  - **Reviews:** the `reviewer` 7 findings, Codex 10, two of them the same; all fixed but one (seven quick recipes have two steps, not three). The most important: steps named nuts or
    cheese to athletes who avoid them; the two days before a race weren't measured, and a heavy athlete's breakfast missed up to 47 g; from a shared pan the athlete could get up to 15 g of
    protein too little. The fixes were tested, not reviewed again.
  - **Checks:** 942 tests, lint and a build without warnings from a clean checkout; the rules broken on purpose, each caught; the food values against the database's file; the
    pages in Chromium at a phone's width, before the reviews also in German and French.
  - **Not checked:** nobody has cooked the recipes; a real athlete's data, a real phone, Safari, the German and French texts by a native speaker. Claude wrote the texts, not Codex.
- S37 (Strength & mobility): approved 2026-12-29, merged 2026-12-30. No table change, no new library, nothing new leaves the machine.
  - **Built:** one menu entry for strength and stretching with the week's goal; sounds at each change and at the end of a rest; swap or skip an exercise only for today; short versions;
    warm-up sets; 5 to 20 seconds to change; two or three routines in weeks with two strength sessions. The moving figures drawn anew (`docs/figures.md`). Plan: `docs/plans/s37-plan.md`.
  - **Decided** (user): one entry, sounds without a voice, fewer routines in weeks with two strength sessions. In three looks: muscle figures in white instead of dressed people, main
    muscles red and helping ones orange, strong lines between muscle groups.
  - **Figures:** a short strength session takes about 26 minutes instead of 38, a short evening routine 8 to 10 instead of 13 to 15; one picture of a figure is drawn in about 16 ms on
    the user's computer (30 ms are available).
  - **Reviews:** Codex 10 findings, the `reviewer` 8, five the same; all faults fixed. The most important: a swap failed without a connection, and after a long break from that exercise
    could ask for more weight instead of less. The fixes were tested, not reviewed again.
  - **Checks:** 987 tests, lint and a build without warnings from a clean checkout; the rules broken on purpose, each caught; all 40 figures looked at; the fixes tried in Chromium.
  - **Not checked:** the sounds on a real phone, and Safari; no automatic test for the sounds, as the project has none for browser code; which muscles help rests on general anatomy.
    Claude wrote the texts, not Codex.
- S38 (sharing a planned route): approved and merged 2026-12-30. One new table (`shared_routes`), no new library. The first pages of the app that are open to the internet.
  - **Built:** "Create link" makes a page of a saved route that friends open without an account: map, height profile, figures and GPX file. A small server of its own inside the app
    (`coach.share-site`, port 8079) serves only those pages, Tailscale Funnel makes them public on port 10000, the dashboards stay private. The panel also has "Send to device", the
    GPX file, and Strava and Komoot (saves the file and opens their upload page). Plan: `docs/plans/s38-plan.md`.
  - **Decided** (user): a web page with the GPX file rather than only the file; on their own server; port 10000 there for a trial with a made-up route.
  - **Figures:** on 4 Mbit/s and 60 ms the map's picture is there after about 1 s, the live map after 3.4 s; the first version took 6 s, which the user found slow. On their phone,
    on mobile data: "its rather quick".
  - **Reviews:** the `reviewer` 7 findings, Codex 10, two of them the same; all fixed or written down. The most important: "Stop sharing" could be undone by a link still being made;
    the pages stayed open when `sharing.edn` was removed; the setup script could take a port in use. Known limit: a restored backup brings back links stopped since. The fixes were
    tested, not reviewed again.
  - **Checks:** 1002 tests, with S37 merged in, lint and a build without warnings from a clean checkout; rules broken on purpose, each
    caught; the panel in Chromium, desktop and phone; on the user's server only the shared page answered from outside.
  - **Not checked:** WhatsApp's picture, Safari, a real upload to Strava or Komoot, the setup script's `--share` on a real server, the German and French texts by a native speaker.
- The jar build (direct, 2026-12-30): it failed with "Method code too large", as each dictionary had grown to 4,767 texts. They are split by area (`i18n-de` and `i18n-fr`, each with
  `-wiki`, `-routes`, `-eating`); the merged dictionaries are the same as before, text for text. `i18n-test` stops at 3,700 per part and at a text in two parts. Found before v1.32.0.
- Stretching, guided mode (direct, 2026-12-30): when "Next" ended the last stretch, "Close" did nothing and no other routine started until a reload, as the stopped clock was made
  anew without its timer. Found by the smoke test before v1.32.0; browser code, so without an automatic test.
- Shared routes (direct, 2026-12-30): the pin of the start stood one pin's height too low on the friends' page, as the map's own class was overwritten. Found by the same smoke test.
- v1.32.0 (S31 to S39, three fixes): released 2026-12-30 from 2578fc0 and put on the server the same day, after a backup for each athlete.
  It answered with the new version after 12 s, the installed file is the released one, and no activity, workout or feedback was lost. The trial page of S38 was taken off; links to planned
  routes are on for all three athletes (port 10000). From outside, only that port answers, with "not found" for the start page and the dashboard's addresses. No real route was shared for the check.
  - **Before it:** the full smoke test in Chromium and the update from v1.31.0 on a copy of the made-up data. It found the three faults above; the jar had not been built since v1.31.0.
- Branches (direct, 2026-12-31): 19 merged `claude/project-thread-...` branches had stayed on GitHub, as cloud sessions pushed under the assigned name and are refused deletions. Branches are now
  pushed under a name that says what the work is, and the clean-up after a merge covers GitHub and looks for leftovers. Rules in `CLAUDE.md` and the skill `step`.
- S40 (a guided setup for new athletes): approved and merged 2026-12-31. No new table (sync_state `setup`, `history_loaded`), no new library, nothing new leaves the machine.
  - **Built:** `#/setup`, eleven steps from the watch to the training plan and the Today page, each to be done, left for later or, if optional, declined; at the end a gallery of
    everything the app can do. Today lists what is still to set up, More leads back. The last 18 weeks load first, complete with scores, and a plan asked for earlier waits for them;
    older years follow by themselves. Stretching routines can be switched off. `coach.setup`, `coach.setup-data`, `coach.features`, `views/setup`. Plan: `docs/plans/s40-plan.md`.
  - **Decided** (user): every step can be skipped or done later; no pictures on the welcome page; the rest as in the clickable draft ("I like it"), and the built version: "Looks good".
  - **Figures:** a plan reads 12 weeks and today's fitness, whose time constant is 42 days: 18 weeks bring it to 95 %. Before, a first plan was built on 4 weeks.
  - **Reviews:** the `reviewer` 6 faults, `/code-review high` 8 in place of Codex (the user's choice), and the `reviewer` again on the fixes, 4 small ones. All fixed but one: an install from
    before with the full history, no athlete file and no plan fetches the older VO2 max once more. The most important: a waiting plan never started for athletes from before the setup;
    pages stayed empty until the whole history was loaded; a second plan could replace one made meanwhile.
  - **Checks:** all tests, lint and a build without warnings from a clean checkout; rules broken on purpose, each caught; the whole way in Chromium, desktop and phone, three languages,
    light and dark, with a made-up watch and coach: everything later, stopped and resumed, without Claude, a second athlete, slow loading.
  - **Not checked:** real Garmin and real Claude, the time it takes, Safari, a real phone. Claude wrote the texts, not Codex.
- Fix (2027-01-01): on the Map tab of a wide, low screen (a small laptop, a phone on its side) a long menu covered the left part of the peaks switch; it now stands beside the menu, like the other controls. Checked in Chromium with 3, 6 and 12 pages in the menu.
- Fix (2027-01-01): in a phone's browser with its address bar on the screen (Safari on an iPhone) the map was taller than the screen, and the peaks switch and the lower end of the route panel lay behind the tab bar. Checked in Chromium with the bars imitated, not on an iPhone.
- Suggested loops on a phone (direct, 2027-01-01): folded, the panel shows the loops as one row of short buttons with length and climbing (and the number of peaks) instead of three
  cards, so that the map stays in sight (the user's report). Checked in Chromium at two phone sizes and a computer's; no automatic test, as the project has none for the browser code.
- Peaks page around a map (direct, 2027-01-01, the user's wish): on top a map of all bagged peaks (`peaks_map.cljs`), then the numbers and the list; the download map and the whole world
  moved to the bottom. Near peaks share a bubble that zooms in, a peak's popup opens its row in the list, and a link to one peak now scrolls to its row. Checked in Chromium on made-up
  data, computer and phone, light and dark; no automatic test, as the project has none for the browser code. `/code-review medium`: six faults, all fixed;
  one was older: a peak's name from OpenStreetMap went into the map labels as HTML, also on the Map tab. The README's `peaks.png` shows the old order.
- Guided setup (direct, 2027-01-01): a season plan finished while another step was open didn't show on the plan step until a reload, and the button there would have ordered a second one. What
  the pages have loaded is now dropped when something in the setup changes, and the server drafts no second plan from the setup. Found by the smoke test before v1.33.0.
- Peaks while planning a route (2027-01-01): a button on the route map shows or hides the peaks (a tap on one gives its name and adds it), and "Add the nearest peak" first shows the summit and the new way, to accept or decline.
- v1.33.0 (S40 and the fixes and changes of 2027-01-01): released 2027-01-01 from 09efdbf and put on the server the same day, after a backup for each athlete. It answered with the new version after
  16 s, the installed file is the released one, and no activity, workout or feedback was lost. Nobody was led into the setup and no history was loaded again.
  - **Before it:** the smoke test in Chromium and the update from v1.32.0 on a copy of the made-up data. It found the plan that stayed hidden in the setup, fixed before the release.
- The figures test on Node 18 (direct, 2027-01-01): `coach.figures-test` failed there, as Node 18 doesn't see by itself that the figures' files are modules. A one-line `package.json` beside them says so.
  Seen failing and passing with Node 18.19.1, and passing with Node 22. Nothing the browser loads changed.
- **S41, editing saved routes** (2027-01-01, merged 2027-01-02), after research on how other apps do it (the user's wish). On a route opened from the list, "Update route" puts the changed
  one in its place, with its name and its link, and "Save as new" keeps both. "Change a section": two marks on the route, then another way between them, or only that part kept.
  - **The user decided:** these three of five proposals; a shared link shows the updated route; one button for redoing and cutting; the look, on a preview on their computer.
  - **Design:** what is kept stays the line it was, point for point. Asked again, the engine changed over 2 % of the rest in 13 of 45 loops, at most 21 %. With the lines kept, 48 loops on real
    roads stayed the same outside the section. Such a way has a name, `:edit`, in the draft, and saving sends the line the map shows.
  - **Reviews:** Codex 10 findings, the `reviewer` 6 faults, mostly the same, and 3 more on the fixes. Fixed but for one in `docs/open-questions.md` (the same route updated on a second device).
    The most important: an update could bring back a link ended meanwhile, save another way than the one on the map, and after Undo the old route passed for the saved one and another was sent.
  - **Checks:** 1046 tests, lint and both builds without warnings; the tests from a clean checkout; rules broken on purpose, each noticed in the end; the whole way in Chromium, computer and phone size.
  - **Not checked:** a real phone, Safari, sending an updated route, a link's new pictures in a browser. The README's `route.jpg` lacks the new button.
- **S42, deleting an activity** (2027-01-01, merged 2027-01-02, the user's wish). "Delete activity" at the bottom of an activity's page; Settings lists the deleted ones, each with "Bring it back".
  - **The user decided:** only in this app, not in Garmin Connect or COROS; the plan; the look, from pictures.
  - **Design:** the row moves to `deleted_activities`, what belongs to it stays under its id, and both sync paths look there. Trial: a plainly deleted activity was back after the next sync.
  - **Reviews:** the `reviewer` 4 points and 3 on the fixes, Codex 9, partly the same. Fixed but for three in `docs/open-questions.md`. The most important: an activity brought back could be missing
    from climbs and routes, a deleted false start kept out the real ride, and a sync running at that moment could bring a deleted one back.
  - **Checks:** after deleting, every page shows what a database shows that never had the activity, and after bringing it back what it showed before. 1054 tests from a clean checkout, lint and
    both builds without warnings; rules broken on purpose, each noticed; the whole way in Chromium, computer and phone size, before the fixes, which changed nothing visible.
  - **Not checked:** a sync with a real account, a real phone. Claude wrote the texts, as the cloud session has no Codex.
- v1.34.0 (S41, S42): released 2027-01-02 from 2e563bf and put on the server the same day, after a tested backup for each athlete. It answered with the new version after 14 s, the installed
  file is the released one, and no activity, workout, route or feedback was lost. The log has no new errors, and route links are still on.
  - **Before it:** the full smoke test in Chromium and the update from v1.33.0 on made-up data. It found three older faults; the user chose to release first and fix them after.
- Three older faults found by the smoke test before v1.34.0 (direct, 2027-01-02). A whole route or section got one surface, and so a wrong time, when the road engine's first piece ended where the line begins
  (`route/line`); a "?" led to the old results after a search in Metrics; Looking back said "Exactly as much" when two years were only the same once rounded, now "About as much". The review found two faults in
  the fix, both mended. Tests for the surfaces and the years, seen failing with the old rules; the "?" in Chromium. Routes saved before keep their surfaces until they are changed. Not checked: the real road engine.
- The route planner can be put away on a phone (direct, 2027-01-02, the user's wish): a tap on the grey bar leaves only the bar, another brings the panel back as it was; a swipe goes one size further
  (`coach.route-sheet`). Before, a tap switched between folded and all settings; now a swipe up, or a tap on the tab, opens them. The panel comes back by itself when it has something new to read or answer.
  The review found seven cases where an answer stayed hidden or a size got lost, all mended.
  Tests seen failing with the rules broken; tapped and swiped in Chromium at phone size with a made-up way. Not checked: a real phone, Safari.
- v1.34.1 (the three older faults and the route planner that can be put away): released 2027-01-02 from 67ab46d and put on the server the same day, after a tested backup for each athlete. It answered with the
  new version after 12 s, the installed file is the released one, all counts are as before the update, and the log has no new errors.
  - **Before it:** the smoke test in Chromium and the update from v1.34.0 on made-up data, nothing new found. With the real road engine, 90 routes (45 starting on an existing line) and 90 redone sections:
    all surfaces match the engine's own messages. The old code got 4 of the 90 routes wrong.
- Suggested loops on a phone (direct, 2027-01-02, the user's report on v1.34.1). Since a tap on the grey bar hides the planner, only an unexplained swipe led to "Save route", and after it the loops stood below all
  settings. Now the folded planner shows "Save route" as soon as there is a route, under loops also "Details" (the loop's figures and profile under Draw, `route-sheet/opened`), and unfolded the loops come first.
  The review found four faults in the fix, all mended: among them a later loop that could take the place of the one being saved.
  Tests seen failing with the rules broken; every button tapped in Chromium at phone size with made-up loops. Not checked: a real phone, Safari.
- "Can't reach the coach server" (direct, 2027-01-02): one failed check was enough for it, and it stayed for 30 s, as on the user's phone that day while the server ran. Now the app checks again after 4 s and
  says it only when that fails too (`coach.reach`). A check counts as failed after 10 s without an answer, and one that a newer check has overtaken doesn't count: both found by the review.
  Tests seen failing with the rule broken; tried in Chromium with checks that fail once, twice, hang and overlap. Not checked: a real phone that wakes up.
- Ski days by run and lift (direct, 2027-01-02, the user's wish): resort skiing and snowboarding show runs and lifts instead of kilometres, ski tours climbs and runs (`coach.snow`), and the activity's map draws
  them in two colours. Under Looking back, days with lifts don't count in distance and climbing unless a switch there is on (the user: the whole day, not only the lift rides); their time does. The year in review
  and Trends are unchanged. Checked against Garmin's own lift list on six real resort days: 67 of 69 lifts agree, two short ones are joined to the lift beside them.
  `/code-review medium` found five faults, all mended, among them a short practice lift that broke the page. Looked at in Chromium on made-up data. Not checked: a real phone, Safari.
  Claude wrote the texts, as the cloud session has no Codex.
