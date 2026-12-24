# S15 plan: plans for swimmers

Planned by: Opus 5.6, 2026-12-24  
Estimated time: building about 35 min, checks about 45 min  
Approved by user: 2026-12-24  
Based on: `main` once S13 (training without a race day) and S14 (the first interview) are merged

## Goal

Give pool and open-water swimmers weekly plans, adjustments and a season plan. Write sets in metres with pace per 100 m and wall rests.
Check plans against SWIMMING in `training-principles.md`. Preserve runners’, cyclists’ and mountain athletes’ sessions and checks.
Only athlete chat gets swimming instructions for everyone. Triathlon builds on S15 next.

## Decided (user, 2026-12-24)

1. Count full recorded swim time including wall rests in plans and afterwards, like S12 hikes and ski tours.
2. Defer sending swims to devices to a small follow-up. COROS accepts no swim workouts. Garmin needs pool length
   and sending any session remains untried with a real account.
3. Keep scoring swim load by heart rate despite low wrist readings in water. Defer pace scoring against critical swim speed (CSS)
   until more real swims are available for validation.

Keep `PLAN.md` decisions. One main sport at a time. CSS testing replaces AeT testing. ADS never blocks hard swims.
Apply the agreed longest-swim limits below.

### Decisions in this plan

4. Give swim steps metres and derive swimming time from distance and pace.
5. Follow SWIMMING’s 10% weekly time growth ceiling even after breaks. Other sports’ +20% allowance when regaining previous volume
   doesn’t apply.
6. Cap each swim at the greater of 90 minutes and 35% of weekly endurance time. From three swims onwards also enforce
   the half-week ceiling. Omit only that ceiling with one or two swims.
7. Allow 15 minutes beyond the longest swim in the preceding 30 days (d). The rules allow 10–15 minutes weekly.

## Conventions touched

- Code — keep pure namespaces pure and pin dates in tests.
- Claude — use `main-sport/sports`, `unsent-sections` and the request’s sport, including when checking batch answers. Grade changed rules.
- Sync and data — only `coach.sport` classifies activities. Only `analysis/training-secs` selects training time.
- Interface — cover three languages. Keep each displayed metric and its `views/metrics.cljs` entry aligned by hand.

## What was tried

Use gitignored `out/s15/trial.clj` as the model for instructions, sessions and response schema. Run it from the repository root.
Opus planned four weeks for 0.70 USD. Two fictional swimmers, one with tested CSS and one without, each needed a build week
and a recovery week.

- All 13 swims balanced exactly in minutes and metres. Every step’s pace and distance matched its time.
- With CSS, paced sets stayed in zone (easy 77–89%, threshold 95–100% of CSS speed), except one 4 × 50 m build-up in a warm-up (86–92%).
  Otherwise Claude used RPE.
- Build weeks grew 5% and 6%. The untested swimmer went from two longer swims to three shorter ones within 10%. All limits held.
- Without tested CSS, Claude deferred testing to “next week” twice. Step 4’s stricter wording remains untried.
- One pool recording (`out/s15/swim1.py`, `swim2.py`) had roughly half as much moving as recorded time.
  Second-by-second samples contained heart rate but lacked speed, preventing stepwise pool pace comparisons.

Untested scenarios include adjustments, season plans, open water and swimmers who also run or ride.

## Steps

### 1. Main sport

- Add `:swimming` to `main-sport/sports` with kind `:swim`, volume kinds `#{:swim}`, `swim_min`, `longest_swim`
  and `:longest_swim_last_30_days_min`. Move `## SWIMMING` here from `claude/unplanned-sections`.
  Unplanned swims count as long from 75 min (d). Copy mountain’s `:steady-kind :run` and both running texts.
  Use these texts (`:drift`, `:fitter`) for runs only. Skip drift and efficiency tracking for swims.
- Give every entry an `:untested` text for `entries-test`. Keep existing warnings elsewhere and name the CSS test for swimmers.
- In `athlete-chat`, set `sport` to "swimming" for pool and open water. Keep triathlon under "running".
  Set swimmers’ `aet_tested` to 1 only for CSS from their own test in the file. Use only water-tested `easy_hr_max`,
  `steady_hr` and `lt_hr`, otherwise 0. Apply `run_increase_pct` and `long_run_max_min` to swims.
  Allow “CSS / 1:45 per 100 m” in `stats`. Regenerate old "running" overviews once after updating, as in S12
  (`athlete/sport-choice-current?`).
- Map the entire "swim" family to `:swim` in `sport/session-kind`. In `analysis/training-secs` count `duration_s`
  for swims given sport `:swimming` or kind `:swim`. Extend `api/with-training-time` to swimmers. Keep moving time for runners’ swims.
- Once S14 merges, include swimming in the interview’s first question, “Main sport: swimming” line and recorded data
  (swims, time, metres).

### 2. Sessions

Add these `:swim` entries to `plan-rules/sessions`.

| ID | Session | Flags |
|---|---|---|
| `SWIM_REC` | Technique or recovery swim, Rec–Z1 | easy, rest |
| `SWIM_EASY` | Aerobic swim, Z1–Z2 | easy |
| `SWIM_LONG` | Long aerobic swim, pool or open water, Z1–Z2 | long, easy |
| `SWIM_THR` | Threshold repeats, Z4 | hard, z3 |
| `SWIM_VO2` | VO2max repeats or sprints, Z5 | hard, z3 |
| `SWIM_CSS_TEST` | CSS test, 400 m and 200 m all-out | hard, z3, test |

Also offer `REC`, `EASY`, `RIDE`, `HIKE`, `GYM_LOWER`, `GYM_UPPER`, `GYM_MAINT`.
In `ui.cljs`, add names to `ui/session-names-en` and colour `SWIM…` as swimming in `ui/planned-family`.
Return `:unsupported` for `:swim` in `device-workout/sendable` for both services.

### 3. Sets

- Parameterize `planner` JSON schemas and Malli `Blocks` by main sport for week, adjustment and structure backfill.
  Only swimmers get integer `distance_m` per step (0 without swimming) and target choices `swim_pace`, `hr`, `power`, `open`.
  Preserve other schemas exactly. Blocks already use JSON storage. No database change.
- In `workout`, parse `swim_pace` as m:ss per 100 m with 2 s tolerance. Skip recording comparison, verdict and chart.
  Have `planner/with-block-time` compute session `distance_km` from step metres including repeats.
- In `views/structure.cljs`, `views/plan.cljs` and `ui.cljs`, replace swum step times with “200 m · 1:49–1:53 /100 m”.
  Label zero-distance swim recoveries “Rest”. Show swim metres (“2200 m”) on Plan, calendar and session pages.
  Accept metres in proposal edits. Keep kilometres elsewhere.

### 4. Claude requests

In `planner`, `season-plan` and `debrief`, use {placeholders} for differing instructions on `lthr` and AeT testing,
steps and targets. Preserve wording for all three existing sports.

- Follow the trial. Count full water time, sum steps for `distance_km`, prescribe sets in metres (pool-length multiples)
  and use RPE until tested, then derive paces from CSS. Never judge swims by wrist HR.
  Tell Claude to treat `lthr` as a running threshold and use it only for runs and rides.
  Omit place names and water temperatures. Include OPEN WATER safety rules in session text.
- First check the previous and target weeks. If either has a planned, proposed or completed CSS test, skip scheduling another.
  Otherwise, if the athlete’s own test result is missing or older than 8 weeks, schedule one `SWIM_CSS_TEST` this week.
  Defer it to next week only for a recovery week or poor readiness and explain any deferral in `warnings`.
- Give swimmers’ `week-summary` fields `swim_min`, `swims`, `swim_km`, `longest_swim_min`.
  For their swims add `pace_100m` (“1:49”) to `recent_activities` and the coach’s activity note.
  Use moving time because including rests makes the swimmer look too slow.

### 5. Swimmer checks in `plan-rules/check-week`

Apply decisions 5–7. Keep the last normal week as baseline after recovery. The athlete’s own growth limit takes precedence.
Enforce the athlete’s duration cap on every swim too.
Add `:swim` alongside `:run`, `:hike`, `:ride` in endurance time. Check every swim including those outside `SWIM_LONG`.
Compare swims only with swims and runs with runs. Allow one hard session weekly until CSS testing, then two. Suppress ADS warnings.

Preserve checks for consecutive hard or long days, rest days (`SWIM_REC` alone qualifies), strength, 48 hours after leg strength,
Transition and race day.

### 6. During the week

In `readiness` and `adapt`, low HRV changes key swims to `SWIM_EASY` and easy swims to `SWIM_REC`.
Rest when both vitals are bad. Poor sleep shifts morning swims to evening. Handle high and low effort and missed minutes.
Flag overly hard easy swims by HR only with a water-tested limit in the file.

### 7. Pages

Show a “Target {0} min swimming” pill and longest swim on proposals (`translate/response-texts` follows the entry).
Show “Swimming” on Athlete. For everyone show recorded swim metres and moving pace per 100 m instead of km/h.
On Metrics replace swim pace (sTSS) in TSS guidance with heart rate. No CSS threshold gets saved for scoring.
In “Planned vs actual”, explain pace per 100 m and why swim pace targets get no comparison.

### 8. Rules (main session)

In SWIMMING of `training-principles.md`, mark each clarification (d). Include wall rests, apply 50% from three swims
and allow about an hour in the pool for CSS testing.

### 9. Documents (Codex)

Update `README.md`, `docs/user-guide.html`, `docs/conventions.md` (time), `docs/architecture.md`,
`docs/research/sport-training.md` (fix running-only introduction), `docs/img/README.md`, `PLAN.md` (1–3), `STATUS.md`, `HISTORY.md`.
Add only `docs/img/plan-swimmer.png` (week) and `docs/img/swim-session.png` (sets) using a fictional swimmer.

## Correctness

Compare branch against `main` using S12’s `same.clj` and `same.sh` (look in `out/codex-reviewer/wt/out/s12/` or locate after cleanup).
For a fictional runner, cyclist and mountaineer require byte-identical week, adjustment, season-plan and coach-chat requests
and identical warnings. Only athlete-chat requests differ.

## Tests

Break each new rule deliberately, observe failure and restore it.

- Cover pool, open water, triathlon, unknown sport and activities fulfilling swims.
- Verify full swim time for swimmers across comparisons and pages, moving time for their runs and runners’ swims.
- Enumerate swimmer sessions explicitly. Check unchanged lists elsewhere and names for every ID.
- Check swimmer-only `distance_m` and `swim_pace` across all three schemas and exact equality elsewhere.
- Check that metres add up across repeats. Test pace parsing, bounds and absence of a `swim_pace` verdict.
- Test at and just above 10% (including regained volume and post-recovery), +15 min, 50%, 90 min and 35%
  with one, two and three swims, personal cap and one/two hard sessions before/after testing. Verify no ADS warning.
- Check swimmer-only SWIMMING and `pace_100m`, complete placeholder substitution and batch validation by request sport.
- Test swimmer `readiness` and `adapt`, unchanged behaviour elsewhere and blocked Garmin and COROS sends.

## Done when

- With `COACH_SHARED_DIR=$(mktemp -d)` exported, `echo '{}' | .claude/hooks/test-on-stop.sh` and `make build` pass
  with zero warnings. Correctness comparison passes.
- Haiku identifies sport from six fictional documents (about 0.03 USD) covering masters swimmer, open-water swimmer,
  triathlete, runner who swims, cyclist and unspecified sport.
- Real requests for a fictional swimmer without tested CSS yield a week including the test, adjustment and season plan (about 0.60 USD).
- User reviews fictional Plan, swim session, Athlete and recorded swim on port 8090 and both pictures.

## Risks

S13 and S14 overlap in `planner`, `season-plan`, `athlete`, `athlete-chat`. Wait for both merges unless S14 is postponed,
then omit step 1’s interview work. If Claude still defers testing, revise swimmer wording alone and retry.

## Out of scope

Triathlon, simultaneous main sports, sending swims to devices, pace-based load, stepwise pace comparison, extracting CSS from recordings,
race-pace swims, pool-length setting and automated temperature or open-water safety checks (Claude follows written rules).

## Known limits, for `STATUS.md`

Wall conversations count unless paused. COROS counts pauses too. HR understates swim load. Evidence mainly covers young trained swimmers.

## Execute notes

- **Started before S13 and S14 (user, 2026-12-24).** The step is built on `main` at 9430ba4, without either of them. Leave out the interview
  point of step 1 (“Once S14 merges …”): S14 has to offer swimming itself, or S15 adds it if S14 is merged first. Whichever of S13 and S15 is
  merged second takes in the other's changes in `planner`, `season-plan`, `athlete`, `athlete-chat` and the dictionaries, and runs all checks
  again.
- **S13 was merged during the build.** The branch was rebased onto it (`main` at 4c9d640) without a conflict, before the clean-up and the
  reviews. S14 is still open, so the interview point stays out and S14 has to offer swimming.

Small choices the plan left open, made while building:

- **Keys of a sport's entry** (`main-sport/sports`): `:sets?` (steps in metres), `:no-ads?`, `:strict-growth?` (no 20% back to a
  level already held) and `:cap-every?`. `:long-limit` also gets the number of sessions.
- **A swim's `intensity`** gives pace or RPE, never a heart rate. The shared text asks for “the zone with its HR range”.
- **Planned against actual:** the table is left out on a recorded swim. Every “Actual” in it would be empty.
- **Race day:** a goal swim over the 90 min or 35% limit gets that warning, as a runner's long run on race day does. The +15 min check leaves
  race day out.
- **Runs of a swimmer** get no drift or efficiency signal: only the main sport's activities are watched.
- **Kilometres stay** on the map popup, the feedback card, “Last activity”, the activity table and the year in review, as the plan says.
- **CSS test:** with the stricter wording Claude put the test into the planned week (one real request). The season plan, asked at the same
  moment, put it two weeks later.
- **Interface texts:** Codex had used up its quota, so Claude wrote them in all three languages.
- **After the reviews:** the CSS test, an hour with a long rest, is exempt from the +15 min and the week's share, not from the athlete's own
  cap: a beginner would have been warned about the test the plan asks for. `last_css_test` tells Claude when one was done, so it asks for a
  missing result and plans no second test. A swim without a moving time gets no `pace_100m`, and steps outside swims never have metres.
