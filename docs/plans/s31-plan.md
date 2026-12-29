**Approved by the user 2026-12-29.**

# S31 plan: Strength programs, moving figures and logging

Planned by: Opus 5.6, 2026-12-29. Asked for by the user (voice, 2026-12-29). Prototype: https://claude.ai/artifact/18t2yAFY2HtrZzkDC3sCyy

## Goal

- **A Strength page.** Claude proposes a fixed program that runs to the goal: 20 weeks to the race means a 20-week program (the user's wish, 2026-12-29). Without a dated goal it runs in blocks of 12 weeks. It has sessions A and B, chosen from sport, goal, equipment and history. The user accepts it, edits it, marks exercises as "always in", adds their own, or asks Claude in words. Nothing counts before the yes.
- **The week plan** places A and B on fitting days, once or twice a week. Exercises stay; only repetitions and weight change.
- **Every exercise has a moving figure,** what to do, what you should feel, common mistakes with their remedy (a tap shows the mistake), and an easier version.
- **Logging on the phone:** set by set in the gym with a rest timer, or all at once afterwards, filled in as planned.
- **Progress** per exercise, and next time's weight worked out from the log.

## What is there already

- The rules ask for strength all year (at least 1 a week), heavy work 2 times a week for 8–12 weeks in base, and 48 h distance to hard sessions. The coach already plans "Gym: lower body / upper body / maintenance", but as one line of text, without exercises.
- **Garmin:** sync already reads a strength activity's exercises, sets, repetitions and heaviest weight, and the coach sees them. The app can send a strength session, but without exercises. Garmin's format takes exercise, repetitions, rest and weight.
- **COROS:** its official connection takes no strength workouts. Such a session stays on the phone. Whether its files carry the sets is not checked.
- There is no log for sets, no program and no exercise list.

## How the weeks are split

4 weeks to learn (3 × 10), 8–12 heavy weeks (3 × 6, then 3 × 4) as in the training rules, then once a week, still heavy but short, until the goal; no heavy leg work in the last 10 days. Example for 20 weeks: 1–4, 5–10, 11–16, 17–20. Under 15 weeks the heavy part gets shorter. If more than about 10 weeks of upkeep would remain, Claude proposes a second heavy block. If the goal moves, Claude suggests the new split and the user accepts it.

## What the research says

| Sport | Exercises | Evidence |
|---|---|---|
| Running | squat, Romanian deadlift, split squat, step-up, calf raise, trunk and hips | Heavy loads (80% of the maximum or more) improved economy a little, lighter ones not clearly [1]. Hip and core training: a third fewer leg injuries in 325 new runners [2]. Strong calves: 4% less energy in a small trial, with isometric work [3] |
| Cycling | squat, single-leg press or split squat, calf raise, plus hinge and trunk | 17 studies: better time trials and efficiency, low certainty; about 4 leg exercises, 3–4 sets [4]. Trials used half squat, one-leg press, hip flexion, toe raise [5] |
| Swimming | pull-up, row, push-up, squat, shoulder rotation, trunk | Strength plus swimming beat swimming alone, no method clearly best, mostly young competitors [6] |
| Mountains | step-up, squat, hinge, calf raise, trunk | Strength plus endurance improved loaded marching (soldiers, in our rules). The exercise choice is coaching practice |
| Triathlon | squat, hinge, split squat, pull, calf raise, trunk | 26 weeks, 8–12 repetitions, then 1–6: better bike and run economy, 25 athletes [7] |

- **A fixed program is right:** changing exercises often or at random may slow progress; planned, small variation can help (8 studies, young men) [8].
- **Weight by "how many more could you have done":** about as good as percentages of a tested maximum [9], and needs no maximum test.
- Exercise by exercise the evidence is thin: trials test whole programmes. The app will say so.

1 Llanos-Lagos 2024, doi 10.1007/s40279-023-01978-y · 2 Run RCT 2024, pubmed 38724071 · 3 Bohm 2021, PMC7893283 · 4 Llanos-Lagos 2026, doi 10.1007/s00421-025-05883-2 · 5 Kristoffersen 2019, PMC6724228 · 6 Fone 2022, PMC8804114 · 7 Luckin-Baldwin 2021, doi 10.1123/ijspp.2020-0170 · 8 Kassiano 2022, pubmed 35438660 · 9 PMC8762534

## Choices for the user

1. **Equipment.** *Recommended:* asked once (gym with barbell, dumbbells at home, or no equipment), changeable per session. Or: gym only.
2. **How often.** *Recommended:* 2 a week in base, 1 a week near races, as the rules say. Or: always 1.
3. **Log.** *Recommended:* both ways, in the gym and afterwards. Or: only afterwards, simpler.
4. **Next weight.** *Recommended:* a fixed rule in the app (all repetitions and 2 or more left: one step up; missed: the same; missed twice: 5% less). Free, instant, and you can always change it. Claude only builds and changes the program. Or: Claude sets every weight, which costs a request each time.
5. **Watch.** *Recommended:* phone first; sending sessions with exercises to Garmin as a step of its own, as it writes to Garmin. A recorded session and the log become one entry either way.

## Approach

- **Tables** (migration, the athlete's own database): `strength_programs` (dates, status, sessions as data), `strength_logs` (planned workout, activity, exercise, set, repetitions, weight, how many left). `exercise_sets` from Garmin stays; where both exist, the log wins.
- **`coach.strength`** (.cljc, pure): list of exercises, phases from the weeks to the goal, next weight, checks of a program. **`coach.strength-plan`**: Claude's proposal and changes, with a fixed answer schema: only exercises from the list or the athlete's own.
- **Week planner:** `GYM_LOWER` and the others stay as day types; a planned one points to session A or B. The 48 h, taper and maintenance rules stay as they are.
- **Figures:** the drawing code from the prototype (own work, about 25 KB, no library, no licence), shared with the stretching step. First list: 13 exercises, about 25 at the end.
- **In the gym without reception** the log stays on the phone and is sent when the connection is back.
- **Privacy:** goal, equipment and logs go to Claude with the plan, as training data does today. Nothing goes to Garmin or COROS.

## Tests

Next weight and phases against a table worked out by hand; program checks with broken programs; merge of log and Garmin sets on made-up activities; figures: limb lengths constant and feet not below the floor in every pose; the log through lost connection and reload. One paid trial of a proposal only after asking.

## Done when

`make lint`, `make test`, `make build` without warnings; page check on phone size in light and dark; the user's look at figures and gym mode; both reviews.

## Out of scope

Sending exercises to Garmin, videos, counting repetitions, maximum tests, stretching (its own step).

## Execute notes

- `strength_logs` has one row per session with its exercises as data, not one per set: a session is always read and sent as a whole.
- Added: the app's own suggestion per sport without Claude, so that a program can be started and edited without an API key.
- The next weight isn't stored; it is worked out from the logs on reading, so a corrected or deleted log corrects it too.
- 25 exercises are in; the equipment is chosen for the program, not for each session.
- The branch shares `coach.views.figure` and `docs/figures.md` with the stretching step (S32), which builds on it.
- A look at the fixes found more: the answer "how many more" no longer counts as a changed set when the day changes, a program begins when
  it is accepted, a full browser storage loses no log, and logs sent at the same time wait for each other.
- After the reviews: the form for afterwards also asks how many more were possible. Without an answer, all planned sets done count as
  enough for one step up (a choice; the plan says only "2 or more left"). While Claude's change waits for a yes, the program can't be edited.
- After a break (`break-days`, asked on the merge card): from 15 days after an exercise's last log its weight no longer grows, from 28 days it is
  10% less. The numbers are judgement, not from a study. In a commit of its own, as is the screen that stays on in the gym.
- **Where it stopped (2026-12-29):** the user is happy with the look ("I'm happy with the page"). Both reviews are done and their findings
  fixed. Open: one paid trial of a proposal (only after asking), `HISTORY.md` and `STATUS.md`, and the merge with the user's yes.
