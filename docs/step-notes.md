# What finished steps left for later ones

Newest first, roughly. Read the entries of the area you change; the full record of each step is in `HISTORY.md`. Moved out of `STATUS.md` on 2026-12-29.

S17 (released as v1.29.0 and on the server 2026-12-25): the wiki, under More › Wiki (`#/wiki`), in three languages. Three parts: the Metrics page, whose entries have "More detail" (formula or what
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
To change versions, see [Making a release](development.md#making-a-release).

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

## Every step in a line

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
- S25: Own sessions in the plan, extra training and suggestions around it. 567 tests. Approved 2026-12-29.
