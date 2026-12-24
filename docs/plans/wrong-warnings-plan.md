# Wrong warnings plan: compare with the whole week, and remember last week's plan

Planned by: Opus 5.6, 2026-12-24
Approved by user: 2026-12-24

**Goal.** Prevent two false warnings for runners and cyclists.

- When you plan next week, “Running time … is more than +10% over last week's” can appear because the app compares a full week with just the minutes recorded so far.
- On Monday the app loses sight of last week's plan. It can mistake a planned hard session for an easy one and report “RPE 9 on an easy/long run”. That can prompt a plan adjustment.

## What was tried

The trial used the app's own functions and a fictional runner in `out/wrong-warnings/made.clj` (gitignored).
The plan called for 250 minutes this week, 271 next week (+8%) and 500 the week after that (double this week's time).

| Trial | Current result | With the fix |
| --- | --- | --- |
| Plan next week on each day of this week | Comparing 271 with 50, 110 or 155 minutes gives a false warning Tuesday through Saturday. | Compare with 250 every day. No warning. |
| Plan the 500-minute week | The preceding week has 0 recorded minutes. The check never runs on any day. | Compare with the planned 271 minutes and warn. |
| Rate Thursday's tempo run RPE 9 | No signal Sunday. A false warning Monday and Tuesday. | No signal on any of those days. |

The laptop copy couldn't reproduce either problem because its recorded training ends before its plans begin. The fix hasn't been tried on real plans.

## Decided in this plan

1. Use the week immediately before the one being planned. Add the minutes recorded to those still planned from today onward. Exclude missed sessions.
2. Give the signals the plan going back **42 days**. The user was previously told 14. Recorded activities go back 42 days, and the efficiency signal compares easy runs or rides across that whole period.
3. Keep the wording of all messages.

## Steps

Check Code and Claude in `docs/conventions.md`. Keep `plan-rules` and `adapt` pure, pin today's date in tests and leave Claude's instructions and schemas unchanged.

### 1. Last week's time (`planner/validate`)

- Reuse `before`, which already gets the sessions for length checks from `planner/lengths-before`. Add a small function beside `lengths` in `plan-rules` to sum minutes over the seven days before `monday`.
- Sum `:runs` from `before` for runners and `:rides` for cyclists. In `:prev`, replace the main sport’s total from the last entry in `:last_6_weeks` with this sum.
- Keep `:peak_min` at the highest recorded weekly total in `:last_6_weeks`. A planned week alone doesn't establish a peak.
- Continue to skip the weekly increase check when the preceding week has neither recorded nor planned minutes. Keep this check out of `validate-adjustment`.

### 2. The plan behind the signals (`planner/adapt-inputs`)

- Load `:workouts` from 42 days before today through the end of next week. Update the `adapt/signals` docstring accordingly.
- Preserve the filters in `adapt/signals`. Only this week's missed sessions and missed minutes count. Upcoming sessions start today.

### 3. Tests (each broken once on purpose)

- `validate` — Plan next week midweek. Expect no warning at +8% and a warning at +30%.
  Check two weeks ahead against a planned week, a past week as before, missed sessions excluded and a cyclist's total excluding an e-bike ride.
- `adapt-inputs` with `signals` — On Monday, expect no high-effort signal for last week's hard session at RPE 9 and a signal for an easy run at RPE 9.
  Test the date limits for missed sessions, missed minutes and upcoming sessions. A session missed last week gives no “missed” signal this week.

## What the athlete notices besides

- For the first time, a plan two weeks ahead can trigger the weekly time warning.
- “The last two key sessions felt easy” looks back 14 days. Until now it could identify only this week's key sessions. It will be able to pair one from each week and can prompt a Claude request for an adjustment proposal.

## Not in this step

Leave the questions about hard sessions, runs over the limit without a warning and weekly time in adjustments open.

## Documents

Remove the two questions this step resolves from `STATUS.md` and update `HISTORY.md`. Skip README text and pictures because this adds no feature or visual change.

## Done when

Lint reports no warnings, all tests pass and `made.clj` reproduces the fixed results using the app's own `validate` and `adapt-inputs`.
Complete reviews by `reviewer`, `/code-review medium` and Codex. Release v1.26.1 needs a separate request.

## Execute notes

- `plan-rules/lengths` left out planned race simulations, as the length check exempts them. The week before then looked too short, against decision 1.
  They now stay in the list, marked `:race-sim?`. The weekly time counts them. `longest-before` and `too-long` skip them, as before.
- The reviews showed that comparing with a recovery week warns about every normal week after it (300 min after 180 min), against "from last build week" in
  `training-principles.md`. Changed with the user's approval, 2026-12-24: when the season plan marks the week before as `:cutback`, the base is the last week before it that
  isn't marked, up to four weeks back (`season/week-before-recovery`), unless the recovery week had more time. It has a warning text of its own, so decision 3 holds only for the existing texts.
- Also approved then: a session planned to be hard gives no "RPE 9 on an easy/long run", however long it is. Before, 75 min (rides 150) made it a long one.
- Fixed after the reviews: "The last two key sessions felt easy" looks at the last two rated hard sessions, not the last two that felt easy; the week's recorded time is
  rounded once; a second undecided run of today still counts after the first is recorded.
