# First week plan: a fair comparison when the current week was never planned

Planned by: Opus 5.6, 2026-12-24
Estimated time: building about 15 min, checks about 30 min
Approved by user: 2026-12-24
Based on: `main` at bb93a05

## Goal

A season plan can start any day. Automatic planning skips this week's remainder and proposes next week.
Most newcomers would see “Running time 168 min is more than +10% over last week's 45 min” right after their first interview.
The warning compares their usual 168 minutes with just a few days.
With no minutes on Monday or Tuesday, the check misses even excessive increases.

## Decided in this plan

For running, cycling, mountain sports and swimming, change only next week's comparison when this week was never planned.

1. Compare main-sport minutes against the higher of the last two full weeks, even if the season marks this week for recovery.
2. If neither contains main-sport training, skip weekly comparisons. A few days alone tell too little.
   Keep longest-session, hard-session and rest-day checks.
3. Otherwise, if minutes already completed this week exceed both totals, use this week and today's wording.

Elsewhere retain completed plus still-planned training and existing recovery rules.

## Conventions touched

Keep `plan-rules`, `season` and `main-sport` pure. Pin today in tests. Localize interface changes. Preserve Claude requests.

## What was tried

Under gitignored `out/first-week/`, `made.clj` proposed next week through `planner/finish-week!` on all seven days
for a fictional runner training 160 min/week. With this week unplanned, current code falsely warned Wednesday–Sunday at 168 min (+5%)
and missed Monday–Tuesday at 260 min (+63%). Against 160 min, `proto/` never warned at 168 and always warned at 260.
Both agreed with this week planned.

`real.py` averaged warning rates across Tuesday–Sunday using stored real running weeks. No real rides, mountain weeks or swims were tried.

| Next week's plan | Current code | Last full week | Higher of last two | Best of last four |
|---|---|---|---|---|
| Last four full weeks' average | 49% | 40% | 14% | 0% |
| 40% above four-week best (should warn) | 62% | 98% | 98% | 98% |
| Resume four-week best after two light weeks (should warn) | 36% | 61% | 69% | 0% |

Two weeks forgive one light week while still detecting rebounds after breaks. Four missed every such rebound.

## Steps

1. Add a private `planner` predicate. The week preceding `monday` must contain `plan/today`, with empty `plan/workouts`
   (cancelled sessions excluded) and no undecided sessions in `proposed-week`. Only then have `finish-week!` pass `validate`
   both full weeks' Mondays as `:full-weeks` alongside `:normal-week` in `before`. Both fit within `lengths-before`'s 30 days.
2. In `planner/validate`, select once among previous, last normal and full weeks. Let `:full-weeks` override
   `:normal-week`. Call `rules/week-before-min` and, for mountain ascent, `rules/week-before-ascent` with the Monday following
   each week measured. Take ascent from the week chosen by minutes. Set `:full-week? true` inside `prev` only when using a full week.
   Preserve `:peak_min` and `:peak_ascent`.
3. For that flag, add third wordings in `plan-rules/volume-warnings` and `climbing-warning` (both rising-time and other cases).
   In `main-sport/sports`, beside each sport's `:volume` and `:volume-build`, adapt this example.
   “Running time {0} min is more than +{1}% over {2} min, the higher of your last two full weeks (Running: Progression).”
   Preserve limits (10% or personal, 20% returning to previously held levels except swimmers).
4. Update `validate` and `check-week` docstrings. Codex writes all six messages in English, German and French.
   Leave user guide, README and pictures unchanged. None explains this comparison.
   After approval remove the first-week question from `STATUS.md` and update `HISTORY.md`.

## Tests

Break each new test deliberately once. Keep existing tests unchanged.

- Fictional runner through `finish-week!`, with an unplanned current week. Pin today to Monday, Thursday and Sunday.
  +5% passes, +63% warns naming the higher full week.
- Light and normal weeks select normal. Exceed both this week and verify current wording and minutes.
  Two weeks without main-sport training suppress comparison.
- Preserve planned, partly completed, missed-session (counts as planned), open-proposal and week-after-next behavior.
- Unplanned recovery week uses full weeks.
- Verify cyclist, swimmer and mountain minutes, matching mountain ascent and each sport's messages.

## Done when

Pass `make lint` (zero warnings), `make test` and `make build`. Reproduce prototype results with `made.clj`.
`out/s13/same.sh` must match `main` for fictional runner, cyclist and mountaineer requests, plans and warnings.
Explain every difference. Allow only warnings immediately following an unplanned current week.

## Risks

- `out/s16/wt` branches from pre-S14 `main`. If that session touches `planner/validate` or `plan-rules`, whoever merges second integrates both.
- Accept rare midweek season deletion after completing planned sessions. They survive, keeping the week planned and comparison unchanged.

## Out of scope

Telling Claude the last of `last_6_weeks` is incomplete, planning this week's remainder and checking weekly increases
in adjustments (open in `STATUS.md`).

## Execute notes

- **The plan contradicted itself in one place; found while building.** "Keep existing tests unchanged" doesn't hold for `batch-answer-follows-its-request` (`planner_test`). It checks that an answer is
  judged by the sport it was asked for, and expects "Riding time 133 min is more than +20% over last week's 110 min". Its current week was never planned, has one ride of 110 min, and the two full weeks before are empty, so
  decision 2 skips the comparison. The user approved on 2026-12-24: one more line in the test's data, a planned gym session in that week. What the test checks stays the same.
- The flag in `prev` is `:last-full?`, as `check-week` has an option `:full-week?` with another meaning.
- `planner/compared-week` chooses the compared week for all cases. On a tie a full week counts.
- After the reviews (found by Codex): a week exactly at the athlete's own limit could still warn, as 1.15 x 100 is a little below 115 in floating point. The comparison now uses whole numbers, for every week. The default
  limits of 10% and 20% were never affected.
