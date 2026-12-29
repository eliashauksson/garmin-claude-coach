**Approved by the user 2026-12-29.**

# S29 plan: Laps from the watch

Planned by: Opus 5.6, 2026-12-29. The second half of looking back (S28, choice 1 there).

## Goal

The app knows the laps of an activity and compares an interval session with the last time the athlete did the same one.

**What the user will see**

- **"Laps" beside "Splits" and "Climbs" on the activity page,** open first when it was an interval session: each lap with distance, time, pace
  (speed on rides, per 100 m in the pool) and heart rate. A tapped lap shows in the charts and on the map, as splits do now. Automatic laps
  of 1 km only repeat the splits, so they aren't shown.
- **One line above it:** the average pace of the fast laps and how far apart the fastest and the slowest were.
- **"The same session before" under "How it compares":** the last five times of, say, 6 × 1 km, each with its fast-lap pace and heart rate, and how
  today differs from the last one. A tap opens that day.

## Choices for the user

1. **How far back.** All Garmin runs, rides and swims, the newest first and 40 at each sync, so about 700 activities take one to two days in the
   background. *Recommended:* the comparison is of use from the start. Or: only new activities, and it fills up over the months.
2. **What counts as the same session.** Fast laps equally long (within 8 %), and their number the same or one more or less. *Recommended:* 5 × 1 km
   and 6 × 1 km are worth comparing, 3 × 1 km and 8 × 1 km are not. Or: exactly the same number.
3. **Old COROS rides.** Left without laps. *Recommended:* new ones bring theirs along in the file that is loaded anyway, while old ones would each
   need a second download, and COROS limits those per day. Or: load them again, a few a day.

## Approach

**What the trial showed** (`out/s29/trial.py`, made-up laps, 3,000 sessions a row, with laps 2 to 6 % off an even pace):

| | Read right | Not seen | Read wrong |
|---|---|---|---|
| Workout sent to the watch, which names each lap | 100 % | 0 % | 0 % |
| Laps by the lap button | 84–92 % | 7–8 % | 1–8 % |

None of 15,000 ordinary runs with automatic laps (steady, faster and faster, hilly, tempo) was taken for intervals. Lap-button sessions are
misread most when the warm-up or a break is about as long as a fast lap.

**Not tried: real laps.** The first stage is therefore the loading alone, tried on the user's own account from their computer, about 40 activities,
reported as counts. If the watch names its laps otherwise than expected, I come back before building the page.

- **Loading:** Garmin through `get_activity_splits`, one reading request per activity, in the sync after everything else, like the exercises of strength
  sessions; the tool is allowed already. A failure never fails the sync, and "no laps" is remembered. COROS: the `lap` messages of the FIT file.
  Still nothing is written to either.
- **Table** `activity_laps` (activity, laps as JSON, when fetched), a migration that changes no present row. It goes when an activity is dropped.
- **`coach.laps`,** new, pure: from laps to the fast ones. The watch's lap types where there are any; else fast laps at least 12 % quicker than those
  between them. At least three, equally long. It also says whether laps are only automatic, and finds the same session before.
- **Page and answer:** laps join `/api/activities/:id/compare`; no new route. E-bike rides get laps but no comparison.
- **Privacy:** nothing new leaves the machine and nothing goes to Claude. Three languages, a wiki entry each for laps and the same session.

## Tests

| Test | Expected value from |
|---|---|
| Fast laps found: named by the watch, by the lap button; automatic and hilly laps not | laps written by hand |
| Average pace and spread of the fast laps | total time ÷ total distance, by hand |
| The same session: one more, two more, 7 % and 9 % longer, another sport | the limits above |
| Garmin's and a FIT file's laps give the same rows | one made-up session in both shapes |
| 40 a sync, newest first, each asked once; a failure leaves the sync whole and is tried again | a made-up source |
| An old database opens; a dropped activity takes its laps along | rows written before the migration |

## Done when

- `echo '{}' | .claude/hooks/test-on-stop.sh --always` passes and `make build` has no warnings.
- Laps of the user's own activities are loaded and they looked at the page.
- The page check runs in three languages and at a phone's width.
- README, user guide, wiki, conventions and architecture have the laps.

## Out of scope

- Planned against actual by lap, laps as input for the coach, editing laps, pool lengths one by one. Rides on climbs: S28 compares those.

## Execute notes

- Built: loading, table, `coach.laps`, the laps and "The same session before" on the activity page, texts in three languages, two wiki entries,
  README, user guide, architecture, conventions. All tests pass (705), each new rule was seen failing with its rule broken.
- **The page was built before the trial on real laps,** other than planned: the login on the user's computer had run out, so the trial waits for a new
  one. Only made-up laps have been read so far. If the watch names its laps otherwise, `coach.laps` changes; Garmin's answer is stored
  too (`raw`), so nothing has to be loaded again.
- Sessions without distances (strength exercises by time) have no "same session before".
- **The user approved the look** on made-up data (2026-12-29).
- **Reviews** (Codex 10 findings, the `reviewer` 11, some the same), all fixed with a test each: laps lost when one had no start, a ride from COROS
  that Garmin has too kept no laps, wrong pace with a distance missing, pauses standing still hid the fast laps, two pressed laps taken for
  automatic, workouts without rests, 5 × 1 km told in minutes one day and metres the next, no spread for rides and swims, 25 m told as 30 m.
  A second read of the fixes: 5 × 3 km no longer the same as 5 × 2 km in the same time, and Garmin is still asked when COROS's laps came first.
  On a phone the laps now show their times in place of the bars. "The last five times" are this one and four before.
- **Two faults of S28,** found by the release check of v1.30.0, are fixed here too: one climb listed several times (what a longer way up was cut to
  wasn't compared with the known climbs, and cutting could make two of them alike), and "Longest time" counted breaks. `repeats/version` is 3: every
  database looks through its activities once more. Names stay,
  and hidden places too, but for a hidden copy of a climb that is still in the list.
- **The trial on real laps** (2026-12-29, read only, counts only): 40 of the newest activities and, agreed separately, 15 that looked like intervals. All
  loaded; lap times add up to the activity within 5 s in all 55; no ordinary activity was taken for intervals. Garmin calls the fast laps of a
  workout ACTIVE and the breaks RECOVERY, and calls many ordinary laps INTERVAL. Of 12 real sessions 7 were read right at first. Missed: 3 with breaks
  as long as the fast laps. Wrong: 2 whose last steps were skipped, which leaves laps of a second. Also one planned in minutes was told in metres.
  `coach.laps` now covers all of these, with tests in the same shapes. Not among the 55: a session made with the lap button alone.
- **Checked again** on the saved answers: 12 of 12 sessions with the right number of repeats, none of the other 43 taken for one, two sensible matches of
  the same session. The user approved the merge on 2026-12-29, after a preview with their own laps was ready.
