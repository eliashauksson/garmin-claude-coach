# S39 plan: Suggested loops to new places, and over many peaks

Approved by user: 2026-12-30 ("Approve, also when drawing")
Planned by: Opus 5.6, 2026-12-30. Follows S26 (route builder).

## Goal

"Suggest a loop" gets a choice of what the loop is for: **Any** (as now), **New places** or **Peaks**.

- **New places** looks at the athlete's heatmap and prefers roads and paths they haven't been on. Each suggestion says how much of it is new,
  and the map shows the athlete's own tracks faintly below it.
- **Peaks** puts as many summits on the way as the length allows. Each suggestion lists its peaks with their heights.

Asked for by the user (2026-12-30): "it takes a look at your heat map where we have been, and it takes the route where you have not been, so you
explore new regions. The second one is like peak maxing. So it maximizes the peaks on the route."

## Choices for the user

1. **Also for routes drawn by hand?** *Recommended:* yes. "Prefer new places" as a switch next to "Avoid climbs", and a button "Add a peak",
   which takes the best summit near the way with each press and can be undone. Or: only for suggested loops, less to build.

Decided by Claude, easy to change later: tracks of all sports count as "been there"; all summits count, with a switch "Only new ones" for those
not reached yet; a loop over peaks may be up to a quarter longer than asked for and go up and down the same path.

## Approach

**What the trial showed** (real engine, roads and peaks; made-up tracks, 116 km around one town)
- **New places works.** The engine can make circles on the map expensive to cross. With one on every 60 m of the tracks, the known part of 12 loops
  of 15 km fell from 60 to 26 % on average, and 7 of them still had the right length. In the picture, 12 km: 25 % new before, 79 % after.
- **It costs time.** With 900 km of tracks close by, one question took 3 to 4 s for 15 km and 10 s for 40 km. Circles of 70 m on every 100 m
  took about a third off.
- **Peaks works where there are some.** Today's loops hardly ever pass a summit. Choosing summits first and then routing through them gave 4 peaks on
  17 km and 7 on 28 km in the hills, 1 or 2 on 15 km in high mountains, in 2 to 6 s.

**New places.** `coach.explored` (new, pure) turns the tracks in `activity_metrics.track` into cells of 100 m. Only those the loop's circle can reach go to
the engine, at most 2,500, the nearest to the start first. The engine's question, and with it the cache's key, gets these circles. The share of new
ways is counted on the line itself: pieces further than 40 m from every track. Of loops of a good length those with the most new ways come first.

**Peaks.** `coach.peak-loops` (new, pure) picks from the summits in the shared peak list: start with none, always add the one that
costs the least detour, improve the order, stop at the length. Then the engine finds the real way; when it is too long, the most expensive summit goes, at
most three times. A summit counts as in the app's own summit log: the way passes within 75 m. One no path leads to is left out.
Alpine routes and via ferratas stay excluded, as now. Peaks are known only where their area has been downloaded; elsewhere the page says so.

**Unchanged:** nothing about the tracks leaves the computer, since the engine runs on it. No new table, no new library. Each athlete sees only their own
tracks and summits. A saved route stays as it was shown.

## Tests

- Cells and share of new ways: made-up straight tracks, where both can be worked out by hand.
- Peak choice: a grid of made-up summits, small enough to compare with the best of all orders by trying every one.
- API: another athlete's tracks don't count; a length or a purpose that doesn't exist is refused; no peaks loaded says so.
- With the real engine, by script, not in the test run: the 12 loops of the trial, share of new ways and time; peaks at five starts.

## Done when

- `make lint`, `make test` and `make build` pass without warnings.
- The trial's 12 loops of 15 km are on average at least 60 % new, and three suggestions come within 20 s, also with 900 km of tracks close by.
- 15 km from the trial's start in the hills give at least 3 peaks, as there; every peak listed is within 75 m of the way.
- English, German and French; the page looked at on a computer and at a phone's width; README and user guide.
- The user has had a look, on their own heatmap.

## Risks

- S38 (sharing a route) changes the same page. Whichever is merged second merges the other in first.
- A heatmap so dense that everything near the start is known: the loop then has the most new ways there are, and the figure says how few.
- Long loops (200 km and more) with "New places" may take longer than the engine's limit of 25 s. If so, that choice gets its own longest length.

## Out of scope

Routes over several days, "tiles" or squares to collect, other athletes' heatmaps, new regions far away from the start.

## Execute notes
- The circles were too slow for the bikes (50 s for one question of 40 km). Instead each known road gets a zigzag line across it, which costs the engine
  2,000 m to cross, every 200 m: faster and better at avoiding (15 km: 86 % new instead of 79 %). At most 300 such lines of 1 km, those nearest to
  the straight lines between the points. They are worked out once for all tracks, in the background when the page opens. A quick ordinary loop first
  shows how large the circle should be, and a loop within 12 % of the length is taken instead of 7 %.
- First try on a large real heatmap, 12 km on foot: 2 s where the athlete had hardly been, but 60 s at the usual start, because the known
  roads were sorted anew for each question. With made-up tracks as dense, the version with the change above takes 5 s for four directions, and a
  40 km gravel loop 27 s for all eight; the first loops show earlier.
- Peaks: over a town in the hills 15 km gave 3 and 4 peaks, 25 km 7, a 50 km gravel loop up to 17; all directions together in 1 to 6 s. Where the only
  summits are so near that the loop would be too short, it is led around on one side (the first real try gave nothing there).
- New column `routes.explore`: a saved route keeps its switch, or dragging a point after opening it would change the whole way.
- Added on the athlete's wish while S39 waited for the look: three levels of climbing. "Normal" is as before. "Avoid climbs" is stricter (loops climb 18 to 24 % less than "Normal" on average, before 1 to 15 %; 90 km of road 470 m instead of 1,460, for 16 % more distance). "Seek climbs" makes a
  level metre feel five times as long as one at 8 % (on foot 15 %) or steeper, up or down. Between fixed points that gave 1.8 to 14 times the climbing for
  0 to 24 % more distance; loops of the same length climb about twice as much (gravel 40 km: 1,630 m instead of 860 m at the most). Suggested loops are
  sorted by climbing per kilometre when it is sought or avoided. The column `routes.flat` holds the level, so no migration: 1 was "avoid" already.
- The athlete's try: a hike with "Avoid climbs" still climbed 400 m though a flat river is close. The engine chose the ways well, but the loop's three
  points lay on a circle, whatever was there: on hills. Now `coach.hill-loops` chooses them by the terrain. From a start in a river valley, 20 km
  on foot: 43 to 124 m in the eight directions (before 113 to 407), gravel 40 km 117 to 326 m, road 200 km 750 to 830 m where "Normal" climbs 2,800 to
  3,300. "Seek climbs", gravel 40 km: 940 to 1,710 m. A direction takes 1 to 5 s, up to 9 for gravel, 15 for 200 km of road. In the list the climbing
  counts much more than the exact length.
- Other than planned: summits are chosen up to six times, not three drops, each time with what the engine has shown. "Add the nearest peak" takes the nearest
  summit with a way up, not the "best". `coach.explored` isn't pure: it reads the tracks from the database.
- Final review (Codex and a second reader, on 3588e88): 14 findings, all looked at. Fixed, each with a test: "Prefer new ones" did nothing on a suggested loop;
  a drawn route could be saved with another line than the shown one after a sync; "Add the nearest peak" beside a straight line gave a summit without a way;
  a loop over peaks gave up after one that was too long; "Only new ones" counted old ones too; roads ridden twice in one activity, and the share of new ways
  by points instead of metres; peaks of a square nobody asked for; a fifth summit never tried; loops of one direction compared by climbing instead of
  climbing per kilometre. Left: how long loops over thousands of summits take (known limits).
- "Done when", honestly: the 12 loops of the trial were 86 % new on average with the zigzag lines. Three suggestions within 20 s held at the usual start (4 to 10 s per
  direction, two at a time), not for every length: a 40 km gravel loop from a start
  with very many tracks took 27 to 50 s for all eight directions, the first ones earlier.
- The reviewer then saw these fixes and found four things in them, all corrected with tests: summits whose names are still coming, or of the downloaded world, count
  as here; a sync while the way is looked for; tracks looked through again only when a track or a sport has changed; loops over peaks get longer step by step.
