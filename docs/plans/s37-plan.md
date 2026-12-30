Approved by the user on 2026-12-29, with all three recommended choices. Building starts after the strength (S31) and stretching (S32) are merged.

# S37 plan: Strength & mobility, easier to use

Planned by: Opus 5.6, 2026-12-29. Research: https://claude.ai/artifact/TcApjPNGx83Ry1YjMgQtDs

## Goal

You can follow a session without watching the phone, fit it into a short day, and change one thing for today without changing your program.

**What you will see**

1. **One menu entry, "Strength & mobility"**, with both parts, the week's goal and what comes next.
2. **Sounds** at each change of side or stretch, when a hold begins, and at the end of a rest. A switch turns them off.
3. **"Only today"** in the gym: swap an exercise for one with the same movement, or skip it. The program stays.
4. **A short version** of every session and evening routine.
5. **Warm-up sets** before the first heavy exercise.
6. **A goal for the week**, such as "1 of 2 strength, 2 of 3 stretching". No streak, nothing turns red.
7. **Time to change position** in stretching: 5, 10, 15 or 20 seconds (10 today).

## Decided by the user (2026-12-29): the recommended option each time

1. **One entry or two?** *Recommended:* one entry, with two kinds of session inside. Or: two entries as now.
2. **Stretching while you lift twice a week.** *Recommended:* two or three routines instead of four, as strength training improves flexibility about as much. Or: stay at four.
3. **Voice as well as sounds?** *Recommended:* sounds only, first. A voice in three languages differs from phone to phone.

## Approach

- **Short versions, worked out with today's data.** An evening routine with one round instead of two takes 8 to 10 minutes instead of 13 to 15. The morning routine (7 minutes) stays as it is. A strength session keeps its first two exercises with all sets: session A for runners takes about 26 minutes instead of 38. What is left out keeps its weight for next time, as the log already does.
- **Warm-up sets** come from the day's weight: about 50% × 5, then 75% × 3, rounded to the plates (my judgement; the studies disagree on how much warm-up sets help). They are shown, not logged, and don't count for the next weight. None without a weight.
- **Only today:** the open session changes, not the program. The swapped exercise uses its own earlier log, or starts with "find your weight".
- **Sounds** are made in the browser, without files. A phone allows them only after a tap, so "Start" switches them on. Stays off on a silent phone.
- **The week's goal** counts what the plan holds and what is ticked off. It changes no load, no rule and no warning.
- **The entry:** the page list of the menu editor (S36) gets one entry in place of two; a menu someone already saved must keep working. The old addresses go on working.
- **Weekly plan (only with choice 2):** one line in the stretching rules of `training-principles.md`.
- **Storage:** sounds and change time per athlete, in the backup. No table changes expected.

## Tests

| Test | Expected value from |
|---|---|
| Length of each short version | holds × sides + change time, by hand |
| Warm-up weights | a table by hand, rounded to 2.5 kg |
| A swap for today leaves the program and the other exercise's weight alone | hand-written session |
| A skipped exercise keeps its next weight | hand-written log |
| One sound per change, none while paused or switched off | hand-written routine |
| The week's goal changes no warning, load or minutes | the same week with and without it |
| A saved menu with the two old entries | hand-written menu |

## Done when

Lint, tests and `make build` pass without warnings; page check in three languages at phone width, light and dark; your look; both reviews. **Sound must be tried on your real phone**, as it can't be checked in the cloud.

## Out of scope

Sending exercises to a watch, controls on the lock screen, voice, mobility test, films, recovery map. The gentler restart after a break and the screen staying on are asked separately, with the strength merge.

## Execute notes

2026-12-30: built on `step/s37-strength-mobility` (pushed as `claude/project-thread-l0hzy9`), after S31 and S32 were merged. Stopped at the user's look; then the two reviews, the records and the merge.

Decided while building:

- **Sounds on or off is kept per device,** not per athlete: the switch must work in a gym without reception, and a laptop may be loud where a phone is quiet. The change time is per athlete, in `stretch_prefs`.
- **The minutes in the plan** (`duration_min` of a routine) stay those with 10 seconds to change; the pages show the athlete's own.
- **The barbell** is never lighter than 20 kg in the warm-up, and a warm-up set as heavy as the working set is left out.
- **A swapped exercise** counts the break from its own last log, not from the last strength session: it may be months ago. It takes as many sets as the one it replaces. Nothing heavy for the legs is offered in the last 10 days before the goal.
- **The week's goal:** skipped sessions drop out, missed ones stay. Strength without a planned session counts once a day. A routine started without a plan isn't stored anywhere, so it isn't counted.
- Texts are by Claude: Codex is missing in the cloud.

**After the first look (2026-12-30)** the user found trousers behind the leg and the red muscle areas unconvincing, so the figures' drawing was replaced: one closed body with a depth per pixel, muscles in their anatomical shape, and a small body from the front and from behind in the corner (`docs/figures.md`). The poses are unchanged; the first view of hip_flexor, hamstring_strap, figure_four, hipside and hipthrust is turned, so that the muscle is seen.

**After the second look (2026-12-30)** the user asked for a muscle figure instead of a dressed person: all muscles in white, the working ones in red. Clothes, skin and hair are gone. `rotate` and `shoulder_cross` are now seen from where their muscle shows.

**After the third look (2026-12-30)** the user chose two ideas from other apps: main muscles in red and helping ones in orange, with a legend under the figure, and strong lines between muscle groups. Which muscles help was set from general anatomy, compared with [NASM on the squat](https://blog.nasm.org/biomechanics-of-the-squat) and [an open textbook for the upper body](https://ecampusontario.pressbooks.pub/humanmovement/?p=2126); the rest has no source of its own.

**Final review (2026-12-30):** Codex 10 findings, the `reviewer` 8, five of them the same. Fixed: a swap works without a connection, keeps clear of heavy legs before the goal, and takes the weight from the exercise's own newest log, however old, also when the program has it in the other session; warm-up sets follow a weight changed on the page; "Short" holds for one session; the switch for the sounds works in a browser that keeps nothing; strength only the watch recorded counts for the week without a plan, too; undoing a swap also clears the mistake shown; the guide no longer promises silence on a silent phone. The two tests that proved too little are stronger. The sounds have no automatic test, as the project has none for browser code; that nothing sounds while they are off was tried in Chromium.

Not checked: how the sounds are heard on a real phone, Safari.
