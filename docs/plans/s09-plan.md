# S9 plan: two new rules for today's runners

Planned by: Opus 5.6, 2026-12-23
Approved by user: 2026-12-23, with the four choices under Decided

**Goal.** Only a *tested* aerobic threshold (AeT) can block hard training (ADS); until the test, at most one hard session a week. No run is
more than 10% longer than the longest of the last 30 days. The new sports are the next step.

**Why.** The rules assume an untested AeT 15-20% below the lactate threshold and call a gap over 10% ADS, so every untested athlete is barred
from hard sessions. In a cohort of 5205 runners (Schuster Brandt Frandsen et al. 2025, 10.1136/bjsports-2024-109380) a single run >10% longer
than the longest of the last 30 days went with more overuse injuries (hazard ratio 1.64 for >10-30%), the week-to-week change did not.

**Conventions touched:** Claude (personal values come from the document; requests go through `claude/request`), Code (`plan-rules` stays
pure; `i18n/t` for texts), Interface (every text in German and French).

## What was tried
Both limits were replayed on a stored copy (one athlete, nine weekly proposals): a few planned runs break the new limit and none the +30 min
one. All of them are easy runs, which today's check doesn't look at. Of the runs actually done, 11% were over the new limit, 6% over the old
one; measured in km instead of minutes the count is the same. The ADS check never ran, as no threshold was known: the block comes from the
rules text alone.

## Decided (user, 2026-12-23)
1. `athlete.md` still overrides the general rules. If it says an untested athlete counts as ADS, that stays so until the athlete changes it.
2. The run limit is 10%, but always at least 5 minutes.
3. The AeT drift test (about 75 min) is not exempt from it: who runs less builds up to it first.
4. A higher number of hard sessions in `athlete.md` doesn't lift the limit of one before the test; a lower one still counts.

## Steps

### 1. `training-principles.md` (terse style of the file; defaults marked (d))
- ADS: per sport, and only a tested AeT can lead to it. Untested AeT: no ADS conclusion; plan the AeT test in the next suitable week; at most
  1 hard session/wk until then (d). A tested gap >10% keeps today's text. The line under the zones ("Untested AeT: assume …") stays for zones.
- Plan procedure: step 2 (ADS y/n/untested) and step 7 (the limits) to match.
- RUNNING, Progression: no run >10% longer than the longest of the last 30 d (at least +5 min, at most +30 min) (d); easy runs too; races and
  race simulations exempt. The "≤~30 min/wk" lines in TRAIL and ULTRA stay and point to it.

### 2. Is the AeT tested? (`coach.athlete-chat`, `coach.athlete`)
- New key `aet_tested` in `setting-keys` and in the instructions: 1 when the file says the aerobic threshold comes from the athlete's own test
  (drift test or lab), 0 when it is estimated, provisional, from Garmin or not given. `athlete/settings` drops 0, so missing means untested.
- `ensure-summary!` also rewrites a summary whose settings lack the key, as it does for `:race_legs`: once, in the background.

### 3. `plan-rules/check-week`
- Tested: the gap check as today. Not tested (or not known): no gap check; the weekly limit of hard sessions is 1, or the athlete's own if
  lower, with a warning of its own that says the AeT isn't tested yet. An `LT_TEST` counts as hard, as today.
- One run-length check replaces the "+30 min" one, for every planned run with a duration except `:race-sim?`. L = the longest run on the 1 to 30
  days before the run's date, among `:runs` (a new option, [{:date :min}]) and the week's own earlier runs (race simulations left out). Limit:
  L + 10%, at least L + 5, at most L + 30 minutes; use exact arithmetic (11/10), so 60 -> 66 passes. Without an L the check is skipped. The
  warning names the run's date and length, the limit and L. The cap of the athlete and the 35% check stay as they are.

### 4. `coach.planner`
- `:runs`: recorded runs (minutes as in `week-summary`) and, from today on, the runs planned before the checked week; a week with an open proposal
  counts with its pending sessions, otherwise with its sessions of status `planned`. So weeks planned ahead can't add up.
- `validate` and `validate-adjustment` both pass it. In an adjustment the sessions as they would be after the changes count.
- `context` also gives Claude `longest_run_last_30_days_min`; the instructions name it if they list the fields.
- `:longest_min` goes from `prev` if nothing else reads it there.

### 5. Texts and documents
- The new warnings in `i18n_de.cljc` and `i18n_fr.cljc`; the texts they replace go. Docstrings of `plan-rules` and `athlete/settings`.
- `docs/` and `README.md` only where they name the old rules. `STATUS.md`, `HISTORY.md` and `PLAN.md` are the main session's.

## Not included
New sports, the 5K rules, and the weekly increase in adjustments, which isn't checked today either.

## Tests
- Hard sessions: tested with a gap over and under 10%, untested, no values at all; one and two hard sessions; a lower and a higher limit of the
  athlete's own; an `LT_TEST`.
- Run length: 60 -> 66 passes, 67 warns; 30 -> 35 passes, 36 warns; from 320 min +30 passes, +31 warns; an easy run counts; race simulation; a
  run 30 and 31 days before; no history; an earlier run in the same week; a planned week and an open proposal before the checked week; a session
  planned before today that wasn't done doesn't count; an adjustment.
- `ensure-summary!`: a summary without `aet_tested` is rewritten once, one with it isn't. No test calls the API.
- Break each new rule once on purpose, see its test fail, restore it.

## Done when
- `echo '{}' | .claude/hooks/test-on-stop.sh` (with `COACH_SHARED_DIR=$(mktemp -d)`) and `make build` pass with 0 warnings.
- Main session: the trial repeated with the real code gives the same count (`out/s09/`); three made-up documents (tested, provisional, not
  mentioned) sent to Haiku are read correctly, under 1 cent.

**Time:** building about 15 minutes, checks and reviews 25.

## Execute notes
- A week with an open proposal counts with its pending sessions and those already accepted from it (step 4 named only the pending ones).
  Otherwise an accepted long run was left out while another session was undecided, and the next week got a false warning.
- A session already done counts with its recorded run, never with its planned time. Planned race simulations never count as the longest run.
- `longest_run_last_30_days_min` includes planned runs before the target week; "Ask the coach" gets it too, as it uses the same `context`.
- `athlete/settings` drops 0, so "no hard sessions at all" in `athlete.md` can't be told from "not given" (as before): the check uses 1.
- An adjustment sees the sessions from today on, as before, so a hard session done earlier in the week isn't counted.
- After the two reviews (user informed, 2026-12-24): an adjustment also reports a run of an unchanged week that it puts over the limit, counts
  undecided sessions of an open proposal, and is checked against the plan as it is when the answer arrives. Runs on race day are exempt. A run
  marked done by hand counts with its planned time, one recorded with 0 minutes doesn't. An undecided session of the past no longer hides the
  week's planned runs, and today's counts only until a run is recorded. `aet_tested` is about a test in running. An `AET_TEST` says that
  its result belongs in `athlete.md`.
- After the second review: `longest_run_last_30_days_min` is what the last day of the week sees, so Claude's limit is never above the check's;
  a run that was over the limit before an adjustment isn't reported again when its limit moves; changes for days passed since the
  request was sent are dropped.
- Left as approved: no check without a run in 30 days; untested until the summary is rewritten.
- The trial repeated with the real code (`out/s09/replay.clj`) finds one planned run fewer than the throwaway script: recorded runs are rounded to
  whole minutes, as in `week-summary`, and a run of exactly +5 minutes passes. The script compared raw seconds.
- Haiku read five made-up documents correctly (`out/s09/tested.clj`: drift test, lab, provisional, only the lactate threshold tested, not mentioned); a sixth, tested only on the bike, was added after the reviews.
