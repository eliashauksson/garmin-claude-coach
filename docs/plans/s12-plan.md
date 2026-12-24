# S12 plan: plans for mountain athletes

Planned by: Opus 5.6, 2026-12-24
Approved by user: 2026-12-24, with the limits marked (d)

**Goal.** Give mountaineers, ski tourers and trekkers weekly plans, adjustments and a season plan for their main sport. Use mountain sessions,
planned climbing metres and checks based on MOUNTAIN SPORTS in `training-principles.md`. Keep runners’ and cyclists’ sessions and checks unchanged.
Their planner, season-plan and coach requests must match byte for byte. Everyone’s athlete chat gets instructions for the new sport.

**Conventions touched:**
- Claude — `unsent-sections`, `main-sport/sports`, the sport specified in each request and grades for new rules.
- Code — keep `plan-rules`, `main-sport`, `readiness`, `adapt` and `sport` pure. Pin today in tests.
- Sync and data — classify activities only in `coach.sport`.
- Interface — use `t`/`tk` and supply German and French translations.

## What was tried
The scripts in `out/s12/` (gitignored) used a stored copy of real hikes, ski tours and runs that the app hadn’t planned.
Only proportions are given here.

- `trial.py` compared each week with the previous week. Hikes and ski tours alone allowed about a third of the comparisons. Including runs gave
  about 85%. Rides added little.
- `active.py` compared watch times with GPS tracks. Moving time missed slow climbs and fell more than 20% short on about half of the ski
  tours and a third of the hikes. Total time ran more than 20% over on a third of all.
- `ascent.py` found climbing data for nearly every activity. Step 4 would flag climbing in more than a quarter of the weeks, seldom
  without a time warning.
- `trial.clj` provides the model for the prompt, sessions and schema. For 33 cents Claude planned a week each for a fictional mountaineer
  (threshold tested) and ski tourer (untested). Time rose 2% and 5% respectively. Climbing held steady and both weeks met every limit.
  The tourer’s AeT test was an uphill walk. The app treats that test as a run, so the walk would never tick it off and the plan would trigger
  a warning that the run is too long. Step 2 gives mountain athletes their own tests.

The trial omitted `MTN_REC`, `MTN_DOWN`, `MTN_AET_TEST`, `MTN_LT_TEST`, adjustments, season plans and trekkers.

## Decided (user, 2026-12-24)
1. Count hikes, mountaineering, ski tours and runs together. Rides remain extra training.
2. Plan, display, edit and check climbing metres. Keep pack weight in `intensity` as text. It isn’t recorded, so it can’t be checked.
3. For hikes, mountaineering and ski tours, use total recorded time including short breaks in plans and afterwards. Use moving time for runs.

The numbers marked (d) in steps 4 and 5 were approved with this plan. The climbing limits have no source. The rules let long sessions grow by about 30 min a
week. Comparing with the longest day of the last 30 days, as for runs, is new.

## Steps

### 1. The main sport (`main-sport`, `athlete-chat`, `sport`, `analysis`)
- Add one `:mountain` entry to `main-sport/sports`. The athlete document determines the subsection (MOUNTAINEERING, SKI TOURING / SKIMO or TREKKING).
  Allow several kinds to contribute time. Count `:mountain` and `:run` here and one kind each for running and cycling.
- Athlete chat should return "mountain" for `sport` when the main sport is mountaineering, ski touring, skimo, trekking or hiking.
  Fall back to the goal. Trail running remains running. Set `race_date` to the first day of a multi-day goal.
  Use values on foot or skis in `settings`. Apply `long_run_max_min` to one mountain day and `run_increase_pct` to weekly time growth.
- Show "Mountain sports" on the Athlete page.
- In `coach.sport`, match `:mountain` to hiking, walking, mountaineering, stair climbing or ski touring (Garmin `backcountry_skiing…`,
  COROS `backcountry_skiing`). Exclude resort skiing, cross-country skiing and climbing. Only if that day has no matching recording may a run
  (e.g. treadmill or uphill) fill in. Planned runs that day have first claim. Preserve the runner’s `HIKE` match.
- Centralise time in `analysis`. Use `duration_s` for a mountain athlete’s mountain activities and `active-secs` otherwise.
  Call it for earlier sessions, the week summary, `plan/deviation` and `adapt`. Leave scoring and `scoring-rules` unchanged.

### 2. Sessions (`plan-rules/sessions`, `ui.cljs`)
Add these sessions of kind `:mountain`.

| ID | Session | Flags |
| --- | --- | --- |
| `MTN_REC` | Recovery walk in Rec-Z1 | easy, rest |
| `MTN_EASY` | Easy uphill hike, skin or stairs | easy |
| `MTN_LONG` | Long mountain day | long, easy |
| `MTN_B2B` | Day after a long day | long, b2b, easy |
| `MTN_PACK` | Loaded hike at or below AeT | easy, loaded |
| `MTN_DOWN` | Downhill conditioning | easy |
| `MTN_ME` | Weighted uphill muscular endurance | hard, z3, loaded, heavy legs |
| `MTN_THR` | Uphill threshold intervals | hard, z3 |
| `MTN_VO2` | Uphill VO2max or sprint repeats | hard, z3 |
| `MTN_AET_TEST` | Uphill drift test | key, test |
| `MTN_LT_TEST` | 30 min all-out uphill | hard, z3, test |

Offer mountain athletes these plus `REC`, `EASY`, `EASY_ST`, `HILL_SPRINT`, `RIDE` and the three gym sessions. Keep runner and cyclist lists intact.
Add names to `ui/session-names-en` and translate into German and French. Give `MTN_…` the hike colour in `ui/planned-family`.
In `device-workout`, send `:mountain` to Garmin and COROS like `:hike`.

### 3. Climbing metres (`db`, `plan`, `planner`, the pages)
- Use the migration list to add `ascent_m INTEGER` to `planned_workouts` and `proposal_items`. Leave the new column empty in existing rows.
- Only for mountain athletes, include `ascent_m` on every session (0 where inapplicable) in weekly plans and adjustments, and in the `targets` of
  weekly plans (adjustments have none).
  Send recorded climbing in `last_6_weeks` and `recent_activities`, planned climbing on sessions in the previous week, target week and open proposal.
- Show "1050 m ↑" beside minutes and kilometres on the Plan page, calendar session and session page. For sessions with climbing, add
  "Climbing (m)" to the proposal edit form. Preserve climbing through edits, acceptance, undo and adjustments.

### 4. Checks (`plan-rules/check-week`), for mountain athletes
- **Time.** Compare mountain plus run minutes with the previous week, using the last normal week after recovery. Keep today’s limits.
  Allow +20% returning to a previously held level. Otherwise use the athlete’s limit or +10% by default.
- **Climbing.** Use the same comparison week. Skip if it lacks both recorded and planned climbing. Give each case its own warning.
  - Time up more than 5% (d) — allow 5% more climbing, at least 100 m (d).
  - Otherwise allow 20% more, at least 300 m (d). Use this case if neither time nor climbing exceeds its peak over the last six weeks.
- **Longest day.** Limit each mountain session to 30 min beyond the longest hike, tour, climb or run 1 to 30 days earlier
  (TRAIL / MOUNTAIN, Long sessions). Apply the athlete’s cap. Skip the weekly share check. Keep checking individual runs against runs alone.
- **Loaded sessions.** Warn when `MTN_PACK` or `MTN_ME` comes less than 7 days after another one, this week or planned in the week before (the
  rules: one per 7 to 14 days). Within the week, allow no hard, long or test sessions in the three days after `MTN_ME`.
- **Goal days.** From `race-date` onward, for 14 days (d; the limit was added after the reviews, see Execute notes), skip mountain sessions in
  length, loaded and consecutive-day checks. Goals can span several days.
- **Heavy legs.** Check `MTN_ME` before key sessions and in the final 10 days. Never compare it with itself. For `MTN_PACK`, apply only the
  final 10-day restriction of these two checks.
- Count `MTN_REC` alone as rest. Use flags for hard sessions, ADS, Transition and strength.
- Cite each rule section by its exact name in warnings. Preserve all runner and cyclist warnings.

### 5. What Claude gets, and during the week (`claude`, `planner`, `season-plan`, `readiness`, `adapt`)
- Move "## MOUNTAIN SPORTS" from `unplanned-sections` to the new entry. Retain RUNNING. Mountain athletes get about 6,000 extra characters of rules
  compared with runners.
- Follow the trial. Ask Claude to coach mountain sports. Supply `longest_day_last_30_days_min` and the longest run. Request `mountain_min`,
  `longest_day`, `quality` and `ascent_m` in `targets`. Count breaks in total time. Increase only one of time and climbing.
  Give pack weight in kg in `intensity`.
  Omit routes, summits and snow conditions. Avalanche and weather conditions override the plan. The current instructions name a ski tour as an
  example of what is never planned. Make that example sport-specific.
  Adapt season plan instructions likewise.
- Add `mountain_min`, `ascent_m`, `longest_day_min` and `mountain_sessions` to mountain athletes’ `week-summary`. Base `easy_pct` on both kinds.
- The main session edits Claude’s input, `training-principles.md`. Under MOUNTAIN SPORTS, "Weekly increase", add step 4’s climbing limits
  and total time, each graded (d).
- In `readiness`, low HRV changes key mountain sessions to `MTN_EASY` and easy ones to `MTN_REC`. Both become rest when both vitals are bad.
  Poor sleep moves morning sessions to evening except `MTN_LONG` and `MTN_B2B`, which need daylight.
- In `adapt`, check mountain sessions and runs for easy sessions done too hard, high and low effort and missed minutes.
  Unplanned sessions count as long from 180 min (d). Keep drift and efficiency on runs because the app
  calculates them from pace or power, which hikes and tours don’t have.
- Include `longest_day` in `translate/response-texts`. Show mountain time, longest day and climbing in proposal pills.

### 6. Documents and picture
- Show a fictional mountaineer’s week with climbing metres in `docs/img/plan-mountain.png`. Include it in the README and the `docs/img/README.md`
  table. Keep `plan-week.png` and `plan-cyclist.png` unchanged.
- Explain running, cycling and mountain plans, specifying the sport, climbing metres and total time in `README.md` and `docs/user-guide.html`.
  Document which time counts and where that’s decided in `docs/conventions.md`. Update `docs/architecture.md`.
- After approval update `STATUS.md`, `HISTORY.md` and `PLAN.md` with the three decisions.

## Not included
Swimming, triathlon, climbing as a sport, pack weight as a number or any check of it, planned descent, weekly climbing in season plans,
altitude checks (Claude follows the rules text) and movement derived from GPS tracks. Skip climbing checks in adjustments, which also skip
weekly time checks.

## Known limits, for `STATUS.md`
- Long breaks count unless the watch is paused. COROS includes pauses in total time.
- Recorded flat walks count as mountain time.
- Mountaineering and trekking rules rely on coaching practice without training trials.

## Tests
- Cover mountaineering, ski touring, trekking, trail running and missing sport. Test matching activity types, substitute runs with and without
  a planned run taking precedence, and unchanged hike matching for runners.
- Verify total hike and tour time and moving run time at every comparison. Preserve a runner’s hike and a cyclist’s week.
- Spell out runner and cyclist session lists. Check every ID has a name in `ui.cljs`.
- Migrate an older database. Check old rows lack climbing and new values survive proposal, edit, acceptance, adjustment and undo.
- Test limits and just above them for time, climbing (time rising or not, both minimums, return to prior levels, after recovery, unknown climbing)
  and +30 min. Cover loaded sessions 6 and 7 days apart, also across weeks, days three and four after `MTN_ME`, `MTN_ME` alone, the first two goal
  days and `MTN_REC` as rest.
- Verify knowledge for all three sports, no `ascent_m` for runners or cyclists, and batch validation against the request’s sport.
- Test mountain `readiness` and `adapt` and unchanged results for others.
- Break each new rule once, observe its test fail, then restore it.

## Done when
- `echo '{}' | .claude/hooks/test-on-stop.sh` (with `COACH_SHARED_DIR=$(mktemp -d)`) and `make build` pass with 0 warnings.
- Model `out/s12/same.clj` on `out/s11/same.clj`. Compare `main` with the branch for a fictional runner and cyclist.
  Require identical requests (week, adjustment, season plan, coach chat) and warnings.
- In the main session, have Haiku read the sport from six fictional documents (about 3 cents). Generate a real week, adjustment and season plan
  for a fictional trekker (about 50 cents). The user reviews Plan and Athlete on port 8090 and the picture.
- Run `/code-review high` for the database change.

**Time.** Allow about 45 minutes to build and about 45 for checks, picture and reviews. S11 took 31 and 25 respectively without a new field.

## Execute notes

Small choices the plan left open, made while building:

- **Weekly time, climbing and the longest day** include runs; `mountain_sessions` counts mountain activities only. A week with a known 0 m of climbing
  is a base like any other, an unknown one skips the climbing check.
- **A run stands in** for a mountain session only on a day without a mountain recording, and planned runs take theirs first.
- **The athlete's own cap** holds for every mountain session, not only long ones, but not for the goal's days.
- **Goal days:** for 14 days from the first day of the goal on (`plan-rules/goal-days`), mountain sessions count in neither the week's time and
  climbing nor its rest day, length, loaded
  and consecutive-day checks. The rest day and the weekly numbers were added after the build: a goal over several days would have warned otherwise.
  Without the 14 days, which the user chose after the reviews, the checks stayed off until the next season plan.
- **Adjustments** also warn when a loaded session comes too close to one in a week they don't touch.
- **Flags** in `plan-rules/sessions`: `:loaded?`, `:daylight?` (long and back-to-back days stay in the morning after a bad night) and
  `:three-easy-after?` (`MTN_ME`).
- **Drift and efficiency** are watched on runs only: hikes and tours have no pace or power to compare.
- **The coach's note** on an activity uses the total time too, but doesn't get the planned climbing.
- **"Ascent (m)"** can be edited only on a session that has climbing.
- **After the reviews:** a mountain session is ticked off by the activity closest to its planned time, not by the first of the day. Garmin's
  `rucking` and `floor_climbing` count. An overview that says "running" and was made before the mountain option is written once more. The three
  easy days and the 7 days between loaded sessions also look at loaded sessions already done this week, and at undecided loaded ones. Climbing the watch
  didn't measure counts as planned; if that is unknown too, the week isn't compared (a recorded run without it counts as flat). The calendar and the day page show the total time as well.
- **Wording:** Codex's texts say "Ascent" where the plan says climbing. Two of the 31 were changed: "Loaded hike" keeps its short name, and the
  longest-day warning says "the longest", as planned days count too. The missing rest day keeps the translations the other sports have.
- **After the build** the code was simplified: one list of a session's fields for weeks and adjustments, the longest-before check reads
  `:volume-kinds`, goal days are filtered once in `check-week`, and lookups are no longer repeated.
