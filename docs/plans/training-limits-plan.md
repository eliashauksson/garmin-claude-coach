# Training limits plan: three levels for the threshold gap, and a longer long run

Planned by: Opus 5.6, 2026-12-29
Approved by user: 2026-12-29

**Goal.** Two warnings become less strict, because the research redone in December 2026 found no study behind them
(`docs/research/sport-training.md`, "General rules" and "Running, 10K to ultra"). The other rule changes are texts and are
already on this branch.

## What the user will see

1. **The gap between the thresholds** (running, cycling, mountain sports; each sport of a triathlon by itself), only with
   a tested aerobic threshold:

   | Gap | Today | New |
   |---|---|---|
   | up to 10% | up to 2 hard sessions a week | the same |
   | over 10%, up to 15% | no Z3–Z5 | mostly easy, at most 1 hard session a week |
   | over 15% | no Z3–Z5 | no Z3–Z5, until a new test |

2. **The long run** of a runner may take half of the week's endurance time, up to 3 hours, or 35% once that is more:

   | Endurance time a week | Longest long run today | New |
   |---|---|---|
   | 3 h | 63 min | 90 min |
   | 5 h | 105 min | 150 min |
   | 6 h | 126 min | 180 min |
   | 10 h | 210 min | 210 min |

   The half counts from three runs a week on. Unchanged: no run more than 10% longer than the longest of the last 30 days,
   the 5K's 45–75 minutes, the athlete's own cap, and the long runs of triathletes.

## Decided here

- 15% is a default of the app (d). No study sets it. About a fifth of recreational runners would exceed it (estimated from
  the means and standard deviations of 165 runners).
- An athlete's own lower limit on hard sessions still wins. Swimming keeps its exception.
- With one or two runs a week the limit is 35% or 90 minutes, whichever is more, as in swimming.

## Approach

- `plan_rules.clj`: `ads-gap` returns the gap and its level. The middle level sets the limit of hard sessions to 1, in
  `intensity-warnings` and, for each sport, in `combined-intensity-warnings`. New warning texts in three languages.
- `main_sport.clj`: `:long-limit` and `:share` of running, in the way cycling and swimming have them.
- `training-principles.md`: ADS, Intensity distribution, Long session, ROAD, the 5K line, and every "non-ADS" that means
  "no hard session at all". Then the wiki pages and "How a training is built", with their hashes and translations.
- `docs/research/sport-training.md`: "Where the app differs" in the general, running and 5K chapters.

## Tests

- Gap: thresholds at exactly 10% and 15% and one beat beyond, from the formula (lactate threshold 200: 180, 179, 170,
  169), with 0, 1 and 2 hard sessions; untested; own limit of 0 and 1; triathlon with the gap in one sport only.
- Long run: the table above by hand, one minute over each limit; one, two and three runs; a mountain week over 8.6 h.
- Each rule broken once to see its test fail.

## Done when

`echo '{}' | .claude/hooks/test-on-stop.sh` passes, `make build` has no warnings, and both reviews of the skill `step` are
done.

## Out of scope

The 10% weekly growth, the drift test, and the limits of cycling, swimming and triathlon sessions.

## Execute notes

- Found by both reviews: race-pace sessions are hard but not marked Z3–Z5, so two of them gave a warning at a gap of 12% and
  none at 20%. Above 15% the limit of one hard session now holds as well.
- The gap is shown to a tenth, rounded up: "15%" for 15.3% looked like the level below.
- Claude plans the long run by running time; the app warns by endurance time. The rule says so now. The old 30% and 35% had
  the same difference.
- Texts that the middle level contradicted: the base period and skimo racing. Also the cycling line on "GENERAL's 4–8" weeks.
- A second look at these fixes found the same gap in weeks that mix race pace with Z3–Z5: both warnings now appear there.
