# Status

Read this first after a break. Claude updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

## Current step

S17 (released as v1.29.0 on 2026-12-25, not on the server yet): the wiki, under More › Wiki (`#/wiki`), in three languages. Three parts: the Metrics page, whose entries have "More detail" (formula or what
Garmin says, worked example, what moves it, where it misleads, how the coach uses it); "How a training is built", one made-up runner from the goal to the morning of a session; and the training
principles, the shared basics and a page for each main sport, with a chapter for each discipline. Every page ends with "Research findings" and links to the studies (the user's wish). The texts are data in
`src/cljc/coach/wiki/`; `coach.wiki.pages` explains their shape. `wiki-test` holds them to `training-principles.md`, `docs/research/sport-training.md` and the app's own rules: **after a change to a section
of `training-principles.md` it fails until the wiki's page was checked.** The rules are in `docs/conventions.md` (Interface; Kept in step by hand). Nothing Claude gets has changed.

S16 (released as v1.28.0 on 2026-12-25, with the fixes of the smoke test's findings). Triathletes and duathletes get weekly plans, adjustments and
season plans across all their sports. The user chose two linked sessions per brick (ride then `BRICK` or `BRICK_RP`, same half-day, counted once)
and deferred splitting multisport recordings. See `:parts` in `coach.main-sport`, `plan-rules/check-week`, `plan-rules/together` and `plan/with-done`.
Other sports keep their planning and coach requests, plans and warnings.

Installer Java (merged 2026-12-25). The push to `main` reaches new installations without a release. New installations failed when Adoptium took
`api.adoptium.net` offline after a security incident on 2026-12-24. Both installers now download Temurin 21.0.13.1 (21.0.12.1 on Windows ARM)
from Adoptium’s GitHub releases and refuse the archive unless its SHA-256 matches the installer’s checksum. Existing installations keep their Java.
To change versions, see [Making a release](docs/development.md#making-a-release).

First week warning (released as v1.27.0 on 2026-12-25). If this week was never planned, next week’s proposal is checked against the higher main-sport time
of the last two full weeks. For mountain athletes, use that week’s climbing too. This week counts only once its minutes exceed both totals. If neither full week
had main-sport training, skip both comparisons. Other checks are unchanged. See `planner/unplanned-now?` and `planner/compared-week`.

S14 (released as v1.27.0 on 2026-12-25): a new athlete is interviewed on the Athlete page. The first question is fixed (`coach.first-question`), then Claude asks about
experience and age, time, preferences and injuries (`coach.interview`), with what the app has recorded and answers to tap. It proposes the whole athlete file, which
is saved only when the athlete uses it, and the page then offers the season plan. It offers every main sport, swimming included. Athletes who have a file see no
change, apart from this: an answer to a chat that was closed no longer opens it again, and restoring a backup closes an open chat.

S15 (released as v1.27.0 on 2026-12-25): an athlete whose main sport is swimming gets weekly plans, adjustments and a season plan. Swims are written as sets with
metres, pace per 100 m and rests at the wall. The paces follow the critical swim speed (CSS), whose test takes the place of the AeT test. See SWIMMING in
`training-principles.md`, `:swimming` in `coach.main-sport` and `plan-rules/check-week`. The user chose to count a swim's whole recorded time, not to send
swims to devices yet, and to keep scoring their load by heart rate. After the reviews the CSS test was exempted from the 15-minute limit and the week's share.
Everyone's recorded swims now show metres and pace per 100 m. Requests, plans and warnings of the other sports are the same as before.

S13 (released as v1.27.0 on 2026-12-25): an athlete without a race, or without a date yet, gets a season plan too, a block of 12 weeks without taper
or race week (`season-plan/target!`, `ongoing` in the athlete's overview). In its last three weeks Today and Plan › Season offer the next 12 weeks. They
start only on the athlete's click and keep the weeks that are left; an earlier redraft may change all of them. For athletes with a race date
requests, plans and warnings are the same as before. After the update Claude rewrites an overview without a race date once, as it lacks `ongoing`.

S12 (released as v1.27.0 on 2026-12-25) adds weeks, adjustments and season plans for mountaineering, ski touring, trekking and hiking.
See MOUNTAIN SPORTS in `training-principles.md`, `coach.main-sport` and `plan-rules/check-week`. The user chose to count runs
with mountain activities, keep rides extra, include short breaks on hikes and tours, and plan and check ascent while keeping
pack weight as text. After review, the user chose to resume mountain checks 14 days after the goal starts.
Claude rewrites each pre-S12 runner overview once after the update because it may now identify a mountain sport.

S8, the buffer step that ends M1 (year in review): built, checked, merged and released as v1.24.0 (2026-12-22). M1 is approved after the checks on the phone.
What is left is under Next action. The advisor has been off since S6 (2026-12-21).

Wrong warnings (released as v1.26.1 on 2026-12-24). For runners and cyclists, the weekly check counts completed and remaining planned minutes in the
preceding week (if that week was planned, see First week warning above). After a marked recovery week it uses the higher total from that week and the last non-recovery week within four weeks. With 42 days of
plan history, Monday's signals recognize last week's hard sessions. Planned hard sessions no longer trigger the high-effort warning for easy
or long sessions, regardless of length.

S11 (released as v1.26.0 on 2026-12-24): an athlete whose main sport is cycling gets weekly plans, adjustments and a season plan for cycling, with ride
sessions and checks of their own. The sport comes from the athlete document (`athlete/sport`); what differs between running and cycling is in
`coach.main-sport`. For runners nothing changes.

S10 (released as v1.26.0 on 2026-12-24): `training-principles.md` has rules for cycling, mountain sports, swimming and triathlon, and running starts
at 5K. `claude/unsent-sections` filters sport rules by athlete. Everyone gets RUNNING. Interviews get all sections.
The evidence is in `docs/research/sport-training.md`.

S9 (released as v1.25.1 on 2026-12-24): two new rules for today's runners. Only a tested aerobic threshold can lead to ADS, until the test one
hard session a week; no run more than 10% longer than the longest of the last 30 days. The rules are in `training-principles.md` (ADS;
RUNNING, Progression), the checks in `plan-rules/check-week`, what counts as a run before in `planner/lengths-before`.

Newest models (released as v1.25.0 on 2026-12-23): once a day the app looks for a newer Claude model in each line, tests it and
switches by itself (`coach.models`). The rules are in `docs/conventions.md` (Claude), the details in the Execute notes and fixes
of `docs/plans/newest-models-plan.md`.

The workflow changed on 2026-12-25. `CLAUDE.md` says which way a piece of work goes and what holds for this project, the skills in `.claude/skills/`
have the procedures, and `development-workflow.md` the reasons, the plan template and the record formats. One session takes a step from plan to
merge: the `executor` builds, and `reviewer`, `/code-review` and Codex review once. Claude writes plans, records and commit messages. Codex writes the
README, guides, research, the texts around pictures and interface text, from facts and in one run for each step. This replaces the choice of
2026-12-24 that Codex writes everything people read. A bounded change has a short plan and two reviews. S10 and S11 had no Codex review.

The checks run faster since later that day, and none was dropped. Every full test run goes through the stop hook's script, which records the pass for
exactly the code it tested, for all worktrees, so nobody repeats it; the clean checkout before a merge always runs (`--always`). `/code-review` and Codex
start once the code is final and its tests pass, beside the documents, and the `reviewer` when the documents are done. The order is in
`.claude/skills/step/checks.md`.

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
- S8: the buffer step of M1: the main athlete's rights and private files on a server, one sport rule (`coach.sport`), every activity
  scored once more, `api/routes` split up. 352 tests. Merge approved 2026-12-22.
- Newest models: the app moves to the newest Claude model of each line by itself, tests it first and goes back if the API
  rejects it; Settings chooses a line. 382 tests. Approved 2026-12-23.
- S9: only a tested aerobic threshold blocks hard training, and no run is more than 10% longer than the longest of the last 30 days.
  391 tests. Approved 2026-12-24.
- S10: the rules for cycling, mountain sports, swimming and triathlon (text only, not sent to Claude yet), and for 5K. 393 tests. Approved
  2026-12-24.
- S11: plans for cyclists: the main sport from the athlete document, eight new ride sessions, checks and signals for rides. 413 tests. Approved
  2026-12-24.
- Codex reviewer: OpenAI's Codex reviews a step beside the other two reviews, behind a fence (`tools/codex-review.sh`). The app is unchanged. Approved
  2026-12-24.
- Codex writer: Codex writes reader-facing text in its own style, including step plans and interface text (`tools/codex-write.sh`). Claude decides
  the content and checks the facts. The app is unchanged. The user approved the step and its merge on 2026-12-24.
- Wrong warnings: corrected weekly comparisons and Monday signals. 421 tests. Approved 2026-12-24.
- S12: Mountain plans with ascent and goal days. 448 tests. Approved 2026-12-24.
- S13: Training without a race day in blocks of 12 weeks. 458 tests. Approved 2026-12-24.
- S15: Plans for swimmers, with swims as sets in metres. 477 tests. Approved 2026-12-24.
- S14: The first interview for new athletes. 487 tests. Approved 2026-12-24.
- First week warning. 495 tests. Approved 2026-12-24.
- Installer Java. 498 tests. Approved 2026-12-25.
- S16. Triathlon and duathlon. 521 tests. Approved 2026-12-25.
- New workflow: shorter `CLAUDE.md`, skills, and Codex scripts that use less. The app is unchanged. Approved 2026-12-25.
- Faster checks: a test pass counts everywhere, and the code is reviewed beside the documents. The app is unchanged. Approved 2026-12-25.
- Smoke test: Claude goes through the dashboard in Chrome, in full before a release and in buffer steps. The app is unchanged. Approved 2026-12-25.
- S17: the wiki: every metric in depth, how a training is built, the training principles of each sport and the research behind them. 539 tests. Approved 2026-12-25.

## Not yet checked

Installation on Linux and Windows ARM computers remains untested. The GitHub workflow runs on neither ARM platform.

Faster checks: how much time they save in a real step.

v1.29.0: the full smoke test didn't run before this release (the user skipped it). S17's short page check had run in Chromium. Run the full one, in Chrome, before the next release.

The user, on the phone (one sitting):

- The year in review in Safari, once someone has an iPhone at hand. On the user's phone it looks right (2026-12-22).
- Claude's review of two years, in two languages (a few cents each).
- Saving the picture from the home-screen app and from a desktop, and sharing it from the phone.
- The Map tab: does the heat show sooner, and does a pinch right after a drag look right?
- One coach's note: is the shorter form (since v1.21.1) good?
- "Send to device" once to Garmin and once to COROS. It was never tried against real accounts; only the user presses it.

The other athlete:

- Their own year on their phone. M1 is not done without it. Their totals may have moved with the new sport rule.

Claude, after the release:

- S16: Check a real triathlete’s or duathlete’s first weeks, recorded bricks and a race. Only fictional athletes tested.
  Fixes after Codex’s second review passed tests without further review.
- Check real weeks after a season plan starts midweek. The trial used stored running weeks only. Real rides, mountain weeks and swims remain untested.
- S14: the interview of a real new athlete, above all right after the first sync and while the history loads. All was tried with made-up athletes only.
- S14 had no Codex review, and the fixes made after its other two reviews and the swimming part were tested but not reviewed again.
- S15: a real swimmer's first weeks, and a recorded open-water swim with GPS. All was tried with made-up swimmers only.
- S15 had no Codex review, and the fixes made after its other two reviews were tested but not reviewed again.
- S13: a real athlete's first block, a week inside it and the next block. All were tried with made-up athletes only.
- S12: Inspect a real mountain athlete’s first weeks. Check `MTN_DOWN`, `MTN_REC` and `MTN_LT_TEST` in real requests.
- The time and memory of peak matching in a sync with a new activity on the server: none was new in the first sync.
- Cycling: the limits on real rides (the stored copy has almost none), and a week by Opus with the last changes to a cyclist's instructions.
- Newest models: a real switch, the first time Anthropic releases a newer model. Until then it was seen only in tests and on
  made-up data. The first daily check on the server left no error in its log.
- Newest models: coach's notes and athlete chat at medium effort and the athlete summary at high, on real answers. They were
  chosen from the prompts and Anthropic's documentation, without a trial.
- S9: a real weekly plan and a real adjustment under the new rules.
- S10: a real plan for a 5K goal; tried once with a made-up runner only.
- Check the first real weekly plans two weeks ahead and after a recovery week, and Monday's signals.

## Known limits

- Single multisport recordings (bricks or races) count as Other, outside sport totals. Both brick sessions appear missed.
- Bricks take that day’s first run after any ride, risking mismatches after bike commutes or skipped brick runs.
- Most triathlon trials were small and mainly involved trained men. Duathlon evidence is scarce.
- Swims count with their whole recorded time, so talking at the wall counts too unless the watch is paused. COROS includes pauses as well.
- Wrist heart rate reads low in the water, so the load of swims comes out too low, lowering triathlon totals. Scoring by pace waits for more real swims.
- Most evidence behind the swimming rules comes from young, trained swimmers (`docs/research/sport-training.md`).
- Swims can't be sent to a device: COROS takes no swim workouts, and Garmin needs the pool's length.
- Recorded flat walks count as mountain time. Long breaks count unless the watch is paused. COROS includes pauses too.
  Recorded runs without measured or planned ascent count as flat. Mountaineering and trekking rules rely on coaching practice
  without training trials.
- Rides without a power meter are scored with the one threshold heart rate the app knows (Garmin's comes from running), so a cyclist's load can come out
  a little low.
- When the main sport changes while a batch request is on its way, its week is checked with the new sport's thresholds.
- Peaks: an elevation tile that fails to decode fails its whole square on every retry.
- A Garmin login lasts about 180 days, an estimate: Garmin does not say when it ends.
- Speed: the first `/api/peaks/squares` after the app starts takes about 1.2 s on the server; only the Peaks page's
  download map waits for it. Keeping the counts in the database would need a migration.
- Speed: a very long activity takes up to about 0.4 s to answer on the server (usual ones 20 to 30 ms): its whole
  stream is sent, and thinning it would change the charts.
- The parser for Garmin's menstrual calendar has not seen a real response.
- The French texts were not read by a native speaker, and the wiki's German and French ones neither.
- The wiki's research findings rest on `docs/research/sport-training.md`: most papers were read only as abstracts, and most trials are small, with young, trained men. The pages say so.
- Each dictionary has about 2,680 entries. The jar build fails at about 4,500 ("Method code too large"): split them by area before 3,700 (measured for S17).
- `wiki-test` compares figures, labels and links with the source line, not the meaning, and a wrong figure that stands elsewhere on the same line passes. A new or changed rule is read beside its source.
- Restoring a backup needs a browser that sends `Sec-Fetch-Site` (Safari from 16.4, 2023): only such a page gets the token.
- The 3D map was checked without terrain tiles and with software graphics; how the snapped summits sit on the terrain was not.
- The year's best cycling power was compared with the activities on made-up data only: no stored ride has power, so the card
  doesn't show. Compare it with Trends' power curve once one does.
- A new Claude model's cost is an estimate from the price of the one before it until an app update brings the real price. If it
  is dearer, costs and spending limits read too low until then.
- The test of a new model shows that it answers in the app's format, not that its plans are as good.
- Owner-only permissions need a POSIX file system. On Windows the data folder keeps what the user's profile gives it.

## Conventions

The rules later steps depend on are in `docs/conventions.md`, grouped by area.

## Next action

1. The checks above, on the server's v1.28.0. Then the user approves, and `m1` is tagged.
2. v1.29.0 is released (2026-12-25); the server still has v1.28.0. Releases and server updates are asked for separately.
3. All sports chosen 2026-12-23 have plans. Once a real sample exists, split multisport watch recordings in a small separate step.
   Sending swims to Garmin is a small step of its own, after a session was sent once to a real account.
4. Draft the next milestone with the user (documents only, approved like a plan).

`make offline` opens the project's own `data/`, which is empty; for a look at real pages use `out/s08/serve.sh 8192 $PWD new`.
`out/` holds `s08/` (`checks.mjs` drives every page in Chromium and Firefox, `same_api.py` compares the API of two versions,
`check_year.py` the year against the raw tables, `break.sh` breaks each rule once in copies, `pics.mjs` and `compose.mjs`
make `docs/img/year.jpg`), `pictures/` (the other pictures of `docs/img/`: `all.sh`, `serve.sh`, `shots.mjs`, `shrink.sh`),
`speed/` (`serve.sh` starts a version on a trial copy without logins, sync or downloads), `s07/`
and `s06/` (made-up databases, Playwright 1.48 in `s06/pw/`), `cycle-science/` (the notes of cycle-science.md) and `s13/` (`athletes.clj`: a cyclist and a hiker
without a race; `real.clj`, `next.clj` and `overview.clj` send real requests; `same.sh` runs `same.clj` on an exported copy of the code, for comparing two versions for athletes with
a race; `look/` has the database, server and pictures of the look), `s15/` (`trial.clj`, `real.clj` and `adjust.clj` send real requests for made-up swimmers; `same.sh` compares two versions for
the other sports; `brk.clj` breaks each rule once in a copy; `pic/` has the database, server and pictures of the look), `s14/` (`live.sh` runs live interviews with five made-up athletes, `season.clj` a season
plan for the file one of them left; `look/run.sh` clicks through the interview with a stand-in for Claude, `look/` has the database and server of the look). What the clean-up deleted is listed in `out/deleted/`.
`first-week/` holds `made.clj` (a made-up runner, all seven days), `real.py` (read-only comparison of yardsticks on stored real weeks), `break.clj`
and the prototype, `proto.patch`.
`release-v1.29.0/` holds its notes and `upgrade.sh` (v1.28.0's jar against the new one). `release-v1.28.0/` (and `release-v1.27.0/`) holds the notes, `upgrade.sh` (compares two versions on database copies), `pages.mjs` (visits every page of the packaged app),
`checks.mjs` (the smoke test's page checks in Chromium) and `look.mjs` (a picture of every page, the 2D map's clicks and a tooltip).
`installer-java/` holds `trial.sh` (checks a made-up archive) and logs from both GitHub runs.
`s16/` holds `trial.clj` (before approval), `real.clj` with `real.sh` (live requests for fictional athletes, results in `real/`),
`same.sh` (compares two versions for a runner, cyclist, mountaineer and swimmer), `breaks.clj` (breaks each rule once),
`all_tests.sh` (lint and all tests in two halves) and `pic/` (inspection database, server and pictures).
`s17/` holds the wiki's texts in three languages (`texts/`, `findings-*.txt`; the code is what counts since the merge), `check_texts.py` (rules against their source lines), `check_links.py` (every study
against Crossref), `garmin-facts.md` (what Garmin publishes, with links), `look2.mjs`, `sweep.mjs` and `fresh.mjs` (page checks in Chromium), `dump.mjs` (saves pages for comparing two builds) and `wiki-pic.mjs` (`docs/img/wiki.png`).

## Open questions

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
  - ADS checks miss `RACE_PACE` and `RIDE_LONG_RP` across sports despite possible blocks above Z2.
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
