**Approved by the user 2026-12-29.**

# S25 plan: Own sessions in the training plan

Planned by: Opus 5.6, 2026-12-29. S18 to S20 and S24 belong to other branches; S21 to S23 are left free.

## Goal

The athlete puts a session of their own into the plan, such as a ride with a friend. It is marked as extra, counts in the week, and
the coach suggests how to change the days around it. A recorded activity that no planned session explains is marked the same way.

Asked for by the user (2026-12-29). They chose "Suggest changes, I accept them": Claude proposes by itself, nothing changes without
their yes. Moving planned sessions to another day is a step of its own, after this one.

**What the user will see**

- **"Add own session"** on Plan › Week and on the day page: sport, day, AM or PM, minutes, effort (easy, moderate, hard); name, distance and ascent if wanted. It can be edited and removed.
- **An "Extra" mark** and a look of its own (a dashed border, as in the sketch) in the week, the calendar, the day page and Today.
- **The week's time in two parts:** "Planned 4:15 h + extra 2:00 h". An extra never fills the bar of the planned sessions.
- **"Extra" or "Instead of the planned one"** on a recorded activity, to correct what the app guessed.
- **A suggestion** for the days to the end of next week, reviewed like every adjustment today.

## Choices for the user

1. **When an extra session starts a suggestion:** when the day's extra load is at least the athlete's average day (Fitness, CTL), and at least 30 TSS. *Recommended;* see the table. Or: after every extra session, which costs a request to Claude each time.
2. **The coach never changes an own session,** also when the signs say rest. It then says so in its summary and the athlete decides. *Recommended.* Or: it may propose to shorten it.

## Approach

**What the trial showed** (`out/s25/trial.clj`, made-up data, today's code):

- Accepting a week with "replace sessions already planned" deletes an own session.
- One own session in a future week stops the coach from planning that week.
- A change by Claude to an own session is let through.
- With a planned ride of 60 min and an own one of 120 min on a day, a single recording of 118 min ticks off the wrong one, and the own one shows as missed.
- An extra ride of 2.5 h raises no signal.

So own sessions can't simply be stored like the coach's. The limit of choice 1, with load = hours × IF² × 100:

| Extra | TSS | CTL 15 | CTL 30 | CTL 50 | CTL 80 |
|---|---|---|---|---|---|
| Commute, 20 min easy | 12 | no | no | no | no |
| Walk, 45 min | 19 | no | no | no | no |
| Easy ride, 1 h | 42 | yes | yes | no | no |
| Walk, 2 h | 50 | yes | yes | yes | no |
| Hard group ride, 1 h | 81 | yes | yes | yes | yes |
| Ride with a friend, 2 h easy | 85 | yes | yes | yes | yes |

Not tried: how good Claude's suggestions are. That needs a key and a real week.

**Storage.** `planned_workouts` gets `own` (0 or 1), `sport` and `effort`; a new table `activity_plan` holds the athlete's corrections (activity, and the workout it was, or none for "extra"). Existing rows stay as they are. A backup has both.

**`plan-rules`.** Kind and hardness of an own session come from its sport and effort, not from the session library. A hard one counts as a hard session, and its minutes count where its sport does. Sports the coach never plans have no kind and count only in load. Claude can't use own sessions as an ID.

**Estimated load** until the recording is there: easy IF 0.65, moderate 0.78, hard 0.90 (d). Shown with "≈".

**Matching (`plan/with-done`).** The athlete's correction first. Then, only on days with an own session, the activity goes to the session of its sport with the closest planned time. All other days match as today. What is left over is extra.

**Protection.** `accept-all!`, `clear-upcoming!` and `validate-adjustment` leave own sessions alone. `weeks-to-plan` and `unplanned-now?` don't count them.

**Claude.** The requests for a week and an adjustment mark own sessions as fixed: plan around them, protect key sessions and the hard/easy spacing, take easy volume first, never make up for it. Cross-training counts as the principles say. Without own or extra sessions the requests stay byte for byte the same.

**Starting a suggestion.** Saving, changing or removing an own session above the limit starts an adjustment at once. After a sync, `adapt/signals` has a new signal `:extra` for unplanned activities of the last two days above the limit. `check!` keeps its rule of one automatic adjustment a day. An own session that was entered ahead and went about as planned (within 20%) raises no second one.

**Routes.** New: `POST /api/plan/workouts`, `PUT /api/activities/:id/plan`. The present `PATCH` and `DELETE` serve editing and removing. Own sessions can't be sent to a device in this step.

## Tests

| Test | Expected value from |
|---|---|
| Each of the first four trial findings, now the other way round | the rule above, by hand |
| The limit at, just below and above CTL, and at 30 TSS | the formula, by hand |
| Estimated load per effort | hours × IF² × 100, by hand |
| Matching: correction, closest time, a recording for one of two | hand-written days |
| Days without own sessions match as before | the present tests, unchanged |
| A hard own session next to a hard one is warned about | `training-principles.md`, Load & recovery |
| Requests without own sessions are unchanged | the request on `main` |
| An old database opens, its plan unchanged | rows written before the migration |
| Planned and extra time add up to all recorded time | the sum over the activities |

## Done when

- `echo '{}' | .claude/hooks/test-on-stop.sh --always` passes, `make build` has no warnings.
- The page check runs on made-up data in three languages, on a phone's width too, and the user has looked at it.
- README, user guide, conventions and architecture have the new sessions. Nothing new leaves the machine but own sessions in the plan sent to Claude: README's Privacy table.

## Out of scope

- Moving planned sessions (the next step). Recurring own sessions. Structure (intervals) for own sessions. Sending them to a watch.

## Execute notes

- **No new columns in `planned_workouts`.** The ID of an own session (`OWN_RIDE_EASY`) carries sport and effort; the only
  new table is `activity_plan`, the athlete's corrections.
- **A correction is looked up only where one exists.** Tests whose sessions have no ID showed that "no correction"
  matched a session without an ID.
- **The form lies above the coach's card**, so that it is in reach on a phone when a day page opens it.
- **Checked:** lint 0 warnings, `make build` 0 warnings, all tests. On a made-up runner in Chromium with a stand-in for
  Claude: add, suggestion, accept, edit, correct an activity both ways, remove; German, French, phone width; no errors in
  the console. Week and adjustment requests of a runner without anything extra are identical to `main`'s, byte for byte.
- **Not checked:** a real answer from Claude to the new signals.

- **The user's look (2026-12-29):** approved, from pictures of the made-up runner. After it the wording changed (Codex) and the
  suggestions work as below; nothing else that is visible.
- **Editing** has a route of its own, `PUT /api/plan/workouts/:id/own`, as the form's fields need checking.
- **Reviews** (Codex 10 findings, `reviewer` 9 faults and 5 gaps in the tests): all held up. Fixed, among them: skipping an own
  session started nothing; a new suggestion left the older one open out of sight, which stopped all automatic ones; a
  failed request lost the signal; making a session lighter, undoing a skip and own sessions late in the week started
  nothing; a day's own sessions were weighed one by one; the names of own sessions were translated; a recording could tick off the
  wrong planned ride. Two older flaws went to `docs/open-questions.md`.
- **When a suggestion is taken back:** if an own session goes, gets light or moves and nothing of its suggestion was accepted, the
  suggestion is withdrawn. If some of it was, or the coach had planned with the session, Claude is asked how the old day's
  surroundings go back; the question stays open until a request answers it.
- **Second look at the fixes** (`reviewer`, 6 faults): all held up and are fixed. Among them: a new name could count as "lighter",
  a moved session named the wrong day, a second own session dropped the first one's question. The part was made simpler for it: one
  function (`restart!`) builds the one open adjustment anew from all that is open.
- **Third look, at that function alone** (6 faults, all in rare sequences): five fixed with tests (old notes sent as current, a
  failed request in between, a second move, a ride done meanwhile, a week planned only partly with the session), the sixth is in
  `docs/known-limits.md`. The days are asked back only from the version they were last fitted to (`planner/fitted-to`).
