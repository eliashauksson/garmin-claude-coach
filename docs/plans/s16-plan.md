# S16 plan: plans for triathletes and duathletes

Planned by: Opus 5.6, 2026-12-24  
Estimated time: building about 30 min, checks about 1 h  
Approved by user: 2026-12-24  
Based on: `main` once the first-week fix (branch `fix/first-week-warning`, `docs/plans/first-week-plan.md`) is merged. S14 is (bb93a05)

## Goal

Finish the sports chosen on 2026-12-23. For the first time, one main sport combines several sports. Plan weeks, adjustments and seasons
across all of them, including bricks and the TRIATHLON / DUATHLON rules in `training-principles.md`. Consider growth, hard sessions,
tests and thresholds both per sport and across the week.

Keep sessions and checks unchanged for runners, cyclists, swimmers and mountain athletes. Preserve their planner, season-plan and
coach requests byte for byte. Everyone's athlete chat will learn about both new sports.

## Decisions

### User, 2026-12-24

1. Link two sessions in the same slot on the same day. A ride followed immediately by a run makes a brick. Give each its own time,
   blocks, recording to tick it off and workout to send separately. Count one session, hard if either part is hard. The rejected
   single workout would need a sport per step and two recordings per match, and couldn't be sent to a device.
2. Defer splitting a watch's single multisport activity to a small follow-up. There's no real sample to test. In the brick run's
   description, ask the athlete to record the ride and run as two activities.

Keep the decisions in `PLAN.md` from 2026-12-23 and 2026-12-24. Every race sport is the athlete's own. Keep the long run midweek,
never adjacent to the long ride. Step 5 gives the weekly growth, duration and hard-session limits.

### S16 defaults and scope

3. Add `:triathlon` and `:duathlon`. Duathletes get neither swims nor the SWIMMING section.
4. Keep the 10% total and running limits after breaks too. Don't allow 20% to regain a previous volume. Skip growth checks for a
   sport with zero minutes in the comparison week. (d)
5. As with swims in S15, apply the 50% share only from three runs a week, counting brick runs. With one or two, keep the
   distance-based limit or 30%, and the 35% weekly limit (step 5). (d)
6. Require a day with no sessions. A recovery swim, ride or run still counts as training (TRIATHLON / DUATHLON, Counting).
7. Schedule at most one test per week, never in recovery weeks. Put an easy or rest day on each side. Start with CSS
   (critical swim speed), then bike AeT, run AeT, FTP and LT, skipping inapplicable tests. (d)
8. Request one brick a week in the specific period and none in base. Give instructions only, without a period check.
9. Leave race day free of planned sessions.
10. Apply personal `run_increase_pct` and `long_run_max_min` only to running.

## Conventions touched

Follow Code for pure namespaces and pin dates in tests. Follow Claude for `unsent-sections`, `main-sport/sports`, the sport named in
each request and grades on changed rules. Under Sync and data, only `coach.sport` classifies activities and only
`analysis/training-secs` decides which time counts. Follow Interface in all three languages. Nothing new needs manual synchronization.

## What was tried

Use the gitignored `out/s16/trial.clj` as the model for instructions, sessions and response schema. Run from the worktree
`out/s16/wt` as described at the top of the script. Opus planned five build weeks, where limits are tightest, for fictional athletes.
The trial cost 1.21 USD. Each week took about 70–90 seconds.

- First pass, one week each for an Olympic athlete with all tests, a first-time half-distance athlete with none and a duathlete
  tested only in running. All four growth limits, shares, longest sessions and hard-session counts held. Session sums matched
  `targets`. All three bricks paired ride then run in one slot and requested two recordings.
- The duathlete got bike AeT the day before the long run. The beginner got a base-period brick. One CSS test's blocks differed
  from `duration_min` by a minute. `planner/with-block-time` corrects the duration from the blocks.
- Second pass with those two athletes and the wording of decisions 7 and 8 found no violations.

Adjustments, season plans, race week, open water and ADS in just one sport remain untried.

## Steps

### 1. Define the parts

In `main-sport/sports`, set `:parts` to `[:swimming :cycling :running]` for triathlon and `[:cycling :running]` for duathlon.
Use their kinds for `:volume-kinds`, set `:total "total_min"` and `:longest "longest_session"`, and omit `:kind` and `:long-limit`.
Enable `:sets?` for triathlon alone among the two. Use the trial's `:prompt` plus decision 9 and supply all shared `:texts` keys
(`entries-test`).

Add `main-sport/parts` (the sport itself for existing entries) and `main-sport/kinds` (the parts' kinds). Use these throughout
instead of testing for `:triathlon` by name. Extend `analysis/whole-time-kind` so triathletes count full recorded swim time like swimmers.

Replace `:section` with a `:sections` set. Give both `## TRIATHLON / DUATHLON` and `## CYCLING`, adding `## SWIMMING` for triathlon.
Remove `claude/unplanned-sections` and update referring docstrings. Compute `claude/unsent-sections` as the union across entries
minus the athlete's sections.

### 2. Offer sessions

Add two `:run` entries with `:brick?` in `plan-rules/sessions` and names in `ui/session-names-en`.

- `BRICK` — “Easy run straight off the bike (Z1-Z2)”, easy.
- `BRICK_RP` — “Run straight off the bike at race effort”, hard with `:z3?`.

Offer these two runs only to triathletes and duathletes. Also offer both `REC`, `EASY`, `EASY_ST`, `HILL_SPRINT`, `LONG`, `RACE_PACE`,
`TEMPO`, `THR`, `VO2`, `AET_TEST`, `LT_TEST`, all nine `RIDE…` sessions and all three gym sessions. Add all six `SWIM_…` for triathlon.

### 3. Read values per sport

In `athlete-chat`, accept `sport` values "triathlon" (swim, bike, run, any distance including off-road) and "duathlon" (run, bike,
run). As in S12 and S15, regenerate stored "running" overviews once after the update via `athlete/sport-choice-current?`.

For both, read `easy_hr_max`, `steady_hr`, `lt_hr` and `aet_tested` as running values. Add `ride_easy_hr_max`, `ride_steady_hr`,
`ride_lt_hr`, `ride_aet_tested`, `css_tested` and `long_course`. Set all six to 0 for other main sports. Set `long_course` to 1
for half or full distance or a duathlon over about 4 hours. Pure `main-sport/part-settings` returns each part's usual keys.
Swimming gets only `:aet_tested` from `css_tested`.

Add both choices to `interview/main-sports` and “A triathlon” among the answers in `first-question`. Ask triathletes about pool
length and CSS. Ask both about a power meter and bike tests.

### 4. Build planner and season-plan requests

- In `planner/week-summary`, include `total_min`, the usual run fields, `ride_min`, `rides`, `longest_ride_min` and, for triathlon,
  `swim_min`, `swims`, `swim_km`, `longest_swim_min`. Replace `easy_pct` with `run_easy_pct` and `ride_easy_pct`. Use each sport's
  own limit and omit its percentage if absent.
- In context, compare each kind only with itself over 30 days. Include `longest_ride_last_30_days_min`, `longest_run_last_30_days_min` and,
  for triathlon, `longest_swim_last_30_days_min`, `last_css_test` and `pace_100m`.
- Require response `targets` of `total_min`, `ride_min`, `run_min`, `longest_session`, `quality` and, for triathlon, `swim_min`.
  Triathlon steps include `distance_m` and allow `swim_pace`, `hr`, `pace`, `power`, `open`. Use ordinary steps for duathlon.
  Preserve all existing sports' schemas.
- In `validate`, use the total's comparison week for every part. Use last week, or the last normal week after recovery. When the
  current week was never planned, use the full week that the first-week fix chooses by the total's minutes.

### 5. Check the week

For entries with `:parts`, add separate functions alongside `volume-warnings` in `plan-rules/check-week`. Warn on these violations.

- Growth exceeds 10% overall or 10% in running (personal percentage if supplied). For swims and rides separately, warn only
  when growth exceeds both 10% and 20 minutes. Word the total and each part for all three comparison weeks (last, last normal, full),
  as the first-week fix does for the other sports.
- The longest ride, swim or run exceeds 35% of weekly minutes summed across parts. Also cap the longest run at 90 minutes
  for SHORT (sprint, Olympic) or 2 hours for LONG (half, full), using `long_course` from step 3 for duathlon.
  From three runs, take the smaller of that time cap and 50% of running minutes. For either frequency, raise this result
  to 30% of running minutes if greater. Keep the 35% weekly ceiling and any personal run cap independent.
- A session exceeds its kind's 30-day limit from S9, S11 and S15. Allow the previous longest plus 10% for runs
  (increase bounded to 5–30 minutes), 20 minutes for rides or 15 minutes for swims. Exempt CSS tests from this and the swim share.
- Hard sessions exceed two overall (or `quality_max`) or one in any untested part. Group a date and slot containing a brick run
  as one session, including a duathlete's run before the ride. Apply decision 1 to its intensity.
- A tested AeT–LT gap over 10% (ADS) coincides with Z3–Z5 work in that same sport. Check runs and rides separately, never swims.
- A brick run lacks a ride in its slot, or the week lacks a rest day under decision 6.

Retain checks for consecutive key days, strength, 48 hours, Transition and the final 10 days.

### 6. Match recordings

In `plan/with-done`, reserve the first recorded run starting after a ride that day for the brick run. Match remaining sessions
in start order. If no run followed a ride, give the brick run what other sessions leave. List it after its ride within the slot.
Preserve matching on days without brick runs.

### 7. Adjust during the week

In `adapt`, check overly hard easy sessions, drift, high effort and efficiency per part with its texts, limits and `part-settings`.
Skip swim drift, efficiency and heart-rate checks. Include the part in signal keys so two sports can signal in one week.
Preserve existing sports' keys. Combine missed minutes across parts and keep “The last two key sessions felt easy” across sports.

In `readiness`, ease `BRICK_RP` to `BRICK` and `BRICK` to `REC`. Otherwise use each sport's usual changes. After bad sleep move
both morning brick sessions to the evening.

### 8. Update pages

In `views/plan.cljs`, `ui.cljs` and dictionaries, show “Target {0} min training” and minutes per sport on proposals.
For “replaces …”, compare brick runs only with planned brick runs and exclude them from all other comparisons so the run
can't appear to replace its ride. Show “Triathlon” or “Duathlon” on Athlete. Keep sending unchanged. Ride and run go as
separate workouts. Swims can't be sent.

### 9. Update rules (main session)

In TRIATHLON / DUATHLON of `training-principles.md`, add decisions 4–9, marking each (d), and a line on tests.

### 10. Update documents (Codex)

Update `README.md`, `docs/user-guide.html`, `docs/conventions.md` (parts and bricks), `docs/architecture.md`,
`docs/research/sport-training.md`, `docs/img/README.md`, `PLAN.md` (decisions 1 and 2), `STATUS.md` and `HISTORY.md`.
Add one picture, `docs/img/plan-triathlete.png`, showing a specific-period week with a brick for a new fictional athlete.

## Correctness

Compare the branch against `main` with `out/s15/same.sh` running `same.clj` on both versions. Add a fictional swimmer to the runner,
cyclist and mountaineer. Require byte-identical week, adjustment, season-plan and coach-chat requests and all warnings.
Only athlete-chat and interview requests may differ.

## Tests

Create `test/coach/triathlon_test.clj`. Deliberately break each new rule once, observe the test fail and restore the rule.

- Verify parts, kinds and sections per sport, ensuring no other sport gets TRIATHLON / DUATHLON and duathletes get no SWIMMING.
  Enumerate offered sessions, check names
  for every ID and verify `part-settings`.
- Test just below and above each growth limit for total, run, swim and ride. Cover 10% versus 20 minutes, zero previous time,
  recovery weeks, a current week that was never planned and personal percentages.
- Test two and three runs, SHORT and LONG, including when 30% wins. Cover 35% for rides and swims, CSS exemption and each
  sport's 30-day limit.
- Count a hard ride and hard brick run as one together and two in different slots. Count run-bike-run once. Test one hard
  session per untested sport, two overall and ADS confined to one sport.
- Flag a brick run without a ride and a recovery swim on the only potential rest day.
- Match two same-day runs including a brick in both recording orders, then with no post-ride run. Verify unchanged non-brick days.
- Check both sports' `week-summary`, context and schemas. Only triathlon of the pair gets metres and `swim_pace`. Validate batch
  answers by request sport. Leave no `{placeholder}` in instructions.
- Trigger `adapt` for an overly hard ride and run together that week. Check `readiness` and sending for both brick sessions.
  Verify swims can't be sent.

## Done when

- With `COACH_SHARED_DIR=$(mktemp -d)`, `echo '{}' | .claude/hooks/test-on-stop.sh` and `make build` pass without warnings.
  The comparison passes.
- Haiku reads sport and new settings correctly from seven fictional documents (about 0.04 USD). Use Olympic and half-distance
  triathletes, a duathlete, runner, cyclist, swimmer and a runner who once did a triathlon.
- Send real requests for the fictional half-distance athlete and duathlete (about 1.30 USD). For each, request a specific week
  with a brick, race week, adjustment after a sore knee and season plan. Require no unjustified step 5 warnings.
- The user inspects Plan, a brick on its day, Athlete and the picture with a fictional triathlete on port 8090.

## Risks

- The first-week fix changes `planner/finish-week!`, `planner/validate`, `plan-rules` and the texts in `main-sport/sports`. Wait for its
  merge to start and read its code first: `prev` and the text keys may differ from this plan's words.
- Four growth limits may suppress training or trigger excessive warnings. If more than one real week above draws a warning,
  have the app compute weekly `limits`, include them in the request and retry.
- Brick matching and counting affect shared code. Include days with two runs in the Correctness comparison.

## Out of scope

Defer splitting multisport recordings and transitions, aquathlon, aquabike, swimrun, sending swims, pace-based swim scoring,
race-pace calculators and checks for sport splits, two sessions per sport or brick period.

## Known limits, for `STATUS.md`

A brick or race recorded as one multisport activity counts as “Other”. Its minutes are missing from sport totals and both brick sessions look
missed. Swim load reads low, lowering triathlon totals. Heart-rate scoring shares one threshold across rides and runs.
Most trials were small and mainly involved trained men. Duathlon evidence is scarce.

## Execute notes

- **2026-12-24, before building:** the first-week fix is merged (a4e8a04). The plan fits it; the real names are:
  - `planner/compared-week` chooses the week to compare with and returns `{:min :after :which}`, `:which` being `:last`, `:normal` or `:full`. It is nil when
    `:full-weeks` is given and neither has training: then neither the total nor any part is compared. For a sport with `:parts` it chooses by the total, and every
    part's minutes come from the same week, the one before the Monday `:after`.
  - `prev` has the flag `:last-full?` beside `:before-recovery?`. `plan-rules/compared-with` turns them into the text key `:volume`, `:volume-build` or `:volume-full`.
  - Limits are compared in whole numbers (`(> (* 100 mins) (* (+ 100 cap) base))`), as 1.15 x 100 is a little below 115 in floating point. Do the same for the parts.
- **While building, 2026-12-24:** the page of a session shows its `goal` and its steps, but the description only in the proposal. So the sentence about recording two activities (decision 2) goes
  into the `goal` of the ride and of the brick run. The proposal and the session's page show it, and it goes to the watch with the workout.
- For an adjustment to a week that has begun, the shares of the week (35%, 50%) aren't checked, as the days left say nothing about them. The 90 min or 2 h of the longest run still are; 30% of the running left may exceed them, as it is
  then also at most 30% of the whole week's.
- `out/s15/same.sh` compares the main folder with an old copy of `main` and has no swimmer. Make `out/s16/same.sh` and `same.clj` from it (scripts and results stay in
  gitignored `out/s16/`): `git archive a4e8a04` against this checkout, with the swimmer and with days that have two runs.
- **2026-12-25, after `/simplify`** (the results are the same, `out/s16/same.sh` included):
  - A combined sport's `:texts` hold only those about the whole week (`:volume…`, `:rest-day`, `:bad-sleep`, `:missed`), not all shared keys as step 1 says: the rest is read per part (`part-texts`), so
    copies of it would never be shown. `entries-test` checks both.
  - `:part-settings` in the entry says how a part's own settings are called; running needs none, as the bare names are its own. `:target-types` in the entries of swimming and triathlon replaces
    `workout/swim-target-types`.
  - `main-sport/kinds` gives runs first for every sport, so length warnings about runs come first.
- **2026-12-25, after the first reviews:**
  - Only rides and runs in the slot belong to a brick (`plan-rules/together`), not a swim in it: a hard swim there is a hard session of its own.
  - In the signals about high effort and the last two key sessions both parts of a brick count as hard when one that was done is (`plan-rules/part-of-hard`). The limit of
    one hard session in an untested sport still looks at that sport's own part: an easy run off a hard ride isn't a hard run.
  - Claude's instructions say with which week to compare when last week isn't over or was never planned, as the check does, and that only a brick puts two sessions in one slot.
  - An adjustment that takes the ride away from a brick run in another week gets the warning about a brick run without a ride (`planner/validate-adjustment`).
  - With `:last-full?` a part's warning says that its minutes are those of the week with more training in total, as they needn't be the higher ones of the two weeks.
  - The pill on a proposal reads "Total target {0} min", the writer's wording.
  - One more real request, for a made-up duathlete whose current week was never planned (0.20 USD): 385 min after 366 in the last full week, 170 of running after 157, no warnings, a brick in one slot.
  - Step 6 stays as approved: the brick run gets the first run after any ride that day. After a commute by bike, or when the brick run is dropped and another run follows later that day, the
    wrong session is ticked off. Known limit.
