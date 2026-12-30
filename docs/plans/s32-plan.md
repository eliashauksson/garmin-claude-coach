**Approved by the user 2026-12-29.**

# S32 plan: Stretching routines

Planned by: Opus 5.6, 2026-12-29. Needs the moving figure of S31 (Strength page) for its pages.

## Goal

The coach suggests about four short routines a week, three of about 15 minutes in the evening and one of 7 in the morning, that fit the sport, the goal and the day's training. You accept, edit or skip them. Every stretch has a moving figure, how to do it, what you should feel, common mistakes and an easier version. A guided mode counts the holds.

**What you will see** (prototype, `/mnt/project-files/stretching/prototype/index.html`): suggestions in the week, a page per routine, a page per stretch, the guided routine, and the reasons with their sources.

## Decided by the user (2026-12-29)

- The coach places the routines in the weekly suggestions.
- The choice of stretches rests on research per sport and follows the goal.
- Moving figures and notes as for strength.

## My choices, open to change

- **Editing:** remove or add stretches, and "Always include" for one you want each time (taken over from what the user asked for in strength).
- **"Where do you feel stiff?"**, asked once and changeable: those areas get more time, as stiff people gain most.
- **Four a week** (d), 70 to 80 s per muscle and side: 4 to 5 min a week. Gains level off at about 10; this is a compromise with the time it takes.
- **No promises the studies don't support:** not against injuries, soreness or bad posture.

## What research says

General: more flexibility, moderate certainty (189 studies); not recommended against injury, for recovery or posture (20 experts, 2025); no effect on soreness (11 trials, very low certainty); holds over 60 s cost 4 to 7.5% strength right afterwards; strength training through the full range gains about as much flexibility (11 trials).

| Sport | Routine | What the choice rests on |
|---|---|---|
| Road running | calves, hip flexors, backs of the thighs, buttocks | Coaching practice. No benefit against injury; running economy unchanged (very low certainty) |
| Trail, mountains | ankles, calves, front of the thighs, hips | Coaching practice. No trial found with hikers, mountaineers or ski tourers |
| Cycling | hip flexors, front of the thighs, buttocks, chest, upper back | Coaching practice. No trial found. Hamstring flexibility didn't change posture on the bike (96 and 14 riders) |
| Swimming | upper back, chest, shoulders, ankles | Low-quality trials: range improves, posture with strength added; pain not shown |
| Triathlon | a mix of the three | No trial found with triathletes |

So the general rules (dose, timing) have good support, and which stretches suit a sport mostly doesn't. The app says so on the page. Sources are linked in the prototype. They were read through summaries of the pages, some in part, and must be read in full before the rules go into `training-principles.md` and `docs/research/sport-training.md`. The Cochrane review on running injuries couldn't be opened.

## Approach

- **Content belongs to the app, not to Claude.** 15 stretches and 6 routines are fixed data (`/mnt/project-files/stretching/prototype/stretches.js`, `moves.js`). Claude picks a routine's ID and day only: nothing is invented, and a week costs few extra tokens.
- **Session IDs** `STRETCH_…` in `planned_workouts`. Changed while building: they are not in `plan-rules/sessions`. `plan/workouts` leaves them out and `plan/stretches` returns them, so no load, week's time, strength minimum, hard session, signal or push can count them. Claude suggests them in a list of their own (`stretching`).
- **Trial** (`trial.clj`, made-up week, today's code): filed as strength, a routine silences "No strength session", and a recorded gym session ticks off the stretching instead. With a kind of its own both are gone, but it shows as "missed" the next day.
- **So** a routine is done by finishing it or by a tap, is never "missed", and starts no adjustment.
- **Timing rules:** long holds in the evening, never before a hard session or lifting on the same day; morning routine moves instead of holding; nothing into pain or on an injured spot.
- **Storage:** edits per routine, "Always include" and stiff areas, per athlete, in the backup.
- Nothing is sent to Garmin or COROS.

## Tests

| Test | Expected value from |
|---|---|
| A week with and without stretching gives the same warnings, load and minutes | the rule above |
| A day with only stretching is a rest day | the rule above |
| A gym recording never ticks off stretching | hand-written day |
| An undone routine is never missed and starts no adjustment | hand-written week |
| Each routine's length | holds x sides x sets + 10 s per change, by hand |
| Every stretch has a figure, all notes and three languages | the list of fields |
| Edits and "Always include" survive the next week's suggestions | hand-written weeks |

## Done when

`echo '{}' | .claude/hooks/test-on-stop.sh --always` passes, `make build` has no warnings, the page check runs in three languages and on a phone's width, and the user has looked at it.

## Out of scope

Sending to a watch, yoga classes, exercises for injuries. The notes were not checked by a physiotherapist.

## Where it stopped

2026-12-29: built and tested on made-up data in three languages, on a phone's width and a wide screen. It sits on top of step S31, whose figure it uses, so S31 merges first. The user looked at it and said it looks good. Reviewed by Codex and the `reviewer` subagent; what held up is fixed. A real answer from Claude with routines was good (2026-12-30). Merged 2026-12-30. The figure and its notes come from S31's `views/figure`, which this step taught to stay on one side for the guided mode.

Differs from the plan above:

- **Sources.** Eleven of the sixteen are read in full. Only the abstract could be read of the dose review [22], the Cochrane review [25], the hip flexor trial [30], the review of calf stretches [31] and the one on cramps [33].
- **Dose.** As in the approved prototype, some routines hold a muscle for one set of 40 s (hips and buttocks in the mountain routine, buttocks in the all-round one), below the 70 to 80 s named above.
