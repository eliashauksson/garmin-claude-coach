# S43 plan: Parts without a path in the route builder

Approved by user: 2027-01-02 ("Approve as recommended")
Planned by: Opus 5.6, 2027-01-02. Follows S26 (route builder), S39 (peaks) and S41 (changing a section).

## Goal

Where no mapped path leads to a point or a summit, the app draws the easiest line over the terrain. Asked for by the user on 2027-01-02, who tried it
on a trial map and wants that version, without routes from the SAC.

- **Off at first.** A route stays on mapped paths, as today. If a point or a summit is more than 50 m from a path, the page asks: "… is 400 m from the
  nearest path. Allow parts without a path?" **Allow** or **Stay on paths**.
- **Paths first.** The route follows paths as far as it can, small ones too, and only then crosses open ground. That part has its own dashed
  line, its length, its steepest spot, and "No path: check on site". "Add a peak" and points added or dragged work the same way.
- **The athlete decides what is allowed:** steepest ground (30, 35, 40 or 45°), climbing (none, scrambling, climbing), glaciers, scree, dense bushes,
  alpine paths (T4 and harder), wildlife rest zones. At first: 35°, no climbing, no glaciers, no bushes, no alpine paths, rest zones kept out of.
- **No reasonable line:** the page says what is in the way ("steep rock, up to 47°"), offers to allow it, and draws nothing there.

## Choices for the user

1. **How long "Allow" lasts.** *Recommended:* for this route only; what is allowed (35°, no glaciers, …) is remembered. Every new route starts with the
   feature off. Or: it stays on until switched off.
2. **For which sports.** *Recommended:* hiking and trail running. Or: hiking only.
3. **Wildlife rest zones, Switzerland only.** *Recommended:* yes. swisstopo's server is then asked for the zones around a part without a path, so it
   sees that area. Or: leave them out, with a sentence that the app doesn't know them.

Decided by Claude, easy to change later: via ferratas stay avoided, as today. A straight line by hand stays as it is. A part without a path is at most
6 km long. The settings fold away under the switch.

## Approach

**What the trial showed** (18 × 14 km around Wengen; `engine.js` and its checks, outside the repository)

The trial used swisstopo's data. The app would use the two services it already has, which also cover other countries: Mapterhorn for heights and
OpenFreeMap (OpenStreetMap) for paths, rock, scree, glaciers and bushes. Both were compared with the same search:

| | swisstopo | Mapterhorn z14 | Mapterhorn z15 |
| --- | --- | --- | --- |
| Hidden mountain paths for which a way was found, up to 35° | 21 of 40 | 22 of 40 | 23 of 40 |
| The same up to 40° | 35 of 40 | 37 of 40 | 34 of 40 |
| Share of such a line within 100 m of the real path, up to 40° (median) | 76 % | 92 % | 91 % |
| Official ski routes for which a way was found | 20 of 27 | 24 of 27 | 20 of 27 |

- **z15 is needed.** At z14 the terrain is too smooth: it offered the Eiger as a scramble. At z15 and with swisstopo's data it isn't. Where
  Mapterhorn has nothing finer than z14, the limits are 3° lower; where it has only the 30 m data, the feature says that it can't be used.
- **It isn't a safe route.** Rock steps of a few metres, crevasses and loose ground aren't in the data. On a glacier the line can cross crevasses, so
  a part on a glacier gets a warning of its own. The public page of a shared route shows both.

**Search.** `coach.pathless` (new, pure): squares of 10 m, each with its steepness and ground; Dijkstra as in `hill-loops`, with a cost per metre by
climb, ground and steepness. It starts at the point that is off the paths and ends at the path squares around it. The up to three best places to leave
the paths go to BRouter, and the least total counts. So BRouter still decides everything on paths. Both ends of a part may be off the paths.
A short search took 0.05 s in the trial (median), 1 s at most.

**Ground.** `coach.ground-tiles` (new): reads OpenFreeMap's vector tiles (a small reader of our own, no new library) and keeps them in memory.
Heights come through `peaks/heights`' way to Mapterhorn. A part of 2 km needs some 10 to 20 tiles.

**In the route.** `route/stretches` gets a third sort beside paths and straight lines. New kinds on the line for no path, glacier, scree and steep rock.
What was allowed is part of the draft and of the saved route (new column `routes.pathless`, empty for existing ones), so that undo, updating and
"Change a section" give the same line. `foot.brf` gets a parameter for alpine paths.

**Privacy.** Mapterhorn and OpenFreeMap see the area of such a part from the server too, and swisstopo with choice 3: README's Privacy table.

## Tests

- Search on made-up ground where the answer can be worked out by hand: a plane, a wall with one gap, a lake, a glacier allowed and not, a slope just
  below and above the limit, no way at all with the right reason.
- Steepness from a plane of known angle. The tile reader on a tile written by hand from the format's description.
- Off: every existing route gives the same line and asks no new server. The question comes at 51 m and not at 49 m.
- A saved route from before the new column opens unchanged. Each setting is in the draft's undo.
- By script with real tiles, not in the test run: the table above again. And where the app leaves the paths, against the trial's search over paths and
  ground in one, for 60 summits: the total may be at most 10 % worse in 9 of 10. This is built first, as it is the one part the trial didn't have.

## Done when

- `make lint`, `make test` and `make build` pass without warnings, and the script's figures hold.
- English, German and French; looked at on a computer and at a phone's width; README with its Privacy table, user guide, `docs/architecture.md`,
  `docs/known-limits.md`.
- The user has had a look, at the Tschuggen and one place of their own.

## Out of scope

Routes or descriptions of the SAC, the athlete's own recordings as known ways, avoiding crevasses, snow and avalanches, bikes, round trips over open
ground, reading signs off a map picture (the thin dotted lines checked near the Tschuggen are seasonal streams, not paths).

## Execute notes

- The search for the best place to leave the paths works outwards from the far point over squares and takes mapped paths three times as cheap as open
  ground. The engine then measures the way to the best three places. A place it can't reach (a station, a via ferrata) is dropped and the search starts again.
- Rest zones are avoided whatever their period, and the period is shown: the app doesn't know when the route will be walked.
- Not in the plan: a limit of 6 km and 120 tiles for one search, and the reason with a button when something closes the way.
- The check on 60 summits near Wengen (ground up to 45°, climbing and glaciers allowed): of the 40 with a line that could be compared, 36 are at most 10 %
  worse than one search over everything, 1.20 times at worst. Without that comparison and with the app's own limits: 1 to 3 s as a rule, at most 19 s.
  No new place to leave the paths is looked for after 12 s, which the plan didn't have.
- Codex was missing (cloud session), so Claude wrote the texts.
- To check again with real tiles: `/mnt/project-files/pathless/scripts/leave-the-paths.clj` (not in the repository).
