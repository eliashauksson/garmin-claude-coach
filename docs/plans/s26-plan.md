# S26 plan: Route builder

Approved by user: 2026-12-29 ("Build it as planned")
Planned by: Opus 5.6, 2026-12-29. S18 to S20, S24 and S25 belong to other branches; S21 to S23 are left free. Sending a route to
the watch is a step of its own, S27, right after this one.

## Goal

The Map tab gets a second side, **Routes**, as in the approved prototype. The athlete draws a route for road, gravel, hiking or trail
running by tapping the map, anywhere in the world. It follows real roads and paths, and shows distance, climbing, time, surfaces and
the height profile. The app also suggests round trips of a chosen length. Routes are saved in the app and can be downloaded as GPX.

Asked for by the user (2026-12-29): the route builder is the piece missing for the app to replace the others; mostly cycling, above
all gravel, then hiking and trail running. They liked the prototype and asked for the plan, provided it works on a phone.

## Choices for the user

1. **Where routes are worked out:** on the athlete's own computer or server. *Recommended.* The engine BRouter (free, MIT) runs beside
   the app. Before the first route in a region it downloads that region's roads once: 255 MB for the square with most of Switzerland,
   70 to 200 MB for its neighbours. Planned routes then stay private and don't depend on someone else's server. Or: ask the
   public server brouter.de each time. Nothing to download, but it sees and logs every route with its coordinates, and it is one person's small server.
2. **The map under it:** the light and dark map of the prototype, from OpenFreeMap (free, no key), with satellite, swisstopo and the
   other maps of the Map tab to switch to. *Recommended.* It is a new outside server that sees the area looked at. Or: only today's maps.
3. **Sending to Garmin or COROS:** as S27. *Recommended,* because it writes to real accounts and needs one test by the user on each.
   Until then the GPX file can be imported by hand. Or: all in one, larger step.

## Approach

**What the trial showed** (BRouter 1.7.10, Java 21, 128 MB for its work, a cloud machine, random routes around four Swiss places):

| | 3 km between points | 10 km | 25 km |
|---|---|---|---|
| Road, typical / slowest of 12 | 0.08 / 0.8 s | 0.2 / 0.9 s | 0.5 / 1.8 s |
| Gravel | 0.02 / 0.2 s | 0.1 / 0.9 s | 0.6 / 3.0 s |
| Hiking | 0.03 / 0.2 s | 0.1 / 0.8 s | 0.3 / 0.7 s |

It took about 320 MB of memory in all, and more memory for its work made it no faster. Every piece of the route comes with its
OpenStreetMap tags, so the surface, and whether it is only assumed, can be shown as in the prototype. **Round trips:** its own
function gave usable loops for gravel and road in 6 of 8 directions near Belp and Zurich, in 4 and 24 s. Hikes went the same way
twice too often (2 of 8), and in a deep valley no direction worked. **Not tried:** a small server or Raspberry Pi, and a real phone.

- **`coach.routing`,** new: starts BRouter as a process of its own (128 MB, reachable from this machine only, two routes at a time, one
  for the whole install), at the first route, and stops it after 10 idle minutes. The program file comes from BRouter's GitHub release
  at the first use and is refused unless its SHA-256 matches. Squares go into the shared folder like the peak blocks, after the
  athlete agreed to the size, and are fetched again only when asked: the author pays for the traffic.
- **`coach.route`,** new, pure (`.cljc`): surfaces from tags, climbing, profile, time, dead ends, GPX. The rules are the prototype's.
- **Profiles:** four of our own in `resources/brouter/`, made from BRouter's (MIT, credited), with the prototype's two settings.
- **Round trips:** eight directions, then our own rules on top: cut off dead ends, drop loops more than 15 % off the length or with more
  than 15 % ridden twice, show up to three, the first as soon as it is there. If fewer fit, the page says so.
- **Time:** a general model of speed by slope and surface, times the athlete's own factor: the median of recorded against modelled
  time of the last year's activities of that sport. With fewer than 5 it stays general, and the page says which it is.
- **Data:** a table `routes` for each athlete (a migration; backups hold it by themselves): name, sport, settings, points, line,
  figures. Routes `/api/routes` (list, save, rename, delete, GPX) and `/api/routes/find`, `/loops`, `/squares`; at most 50 points.
- **Page:** `#/map/routes`, MapLibre as in S20, whose loader (`coach.vendor`) it needs: S20 is merged first, or the file is taken over
  unchanged. Look and touch behaviour as in the prototype, with one difference: "Show all gravel" works only when zoomed in, as the map
  carries tracks from about zoom 13. Undo, redo and an unsaved route survive a reload. Three languages.
- **Privacy:** README table, `docs/development.md` and architecture: BRouter's server sees which 5° square is fetched, OpenFreeMap the
  area looked at. The planned route goes nowhere. Nothing is sent to Claude.

### Alternatives dropped
- The prototype's own router: fast, but the app would have to turn OpenStreetMap data into its format for the whole world.
- GraphHopper, Valhalla: need more memory and data of their own making. OpenRouteService: a key and daily limits.

## Tests

| Test | Expected value from |
|---|---|
| Surface of a piece, known or assumed | a table by hand from OpenStreetMap's own definitions of `surface` and `tracktype` |
| Climbing | the recorded climb of real rides in the local data, and Garmin's own figure, beside ours on the same line |
| Distance | 1° of a meridian = 111.19 km, by hand |
| Time factor | median by hand; 4 activities change nothing, 5 do |
| Dead ends, ridden twice | drawn by hand: a loop with a spur of 200 m |
| GPX | parsed back: same points and heights; a name with `<&"` |
| Engine | a stand-in process: started once for two requests, stopped when idle, a wrong checksum refused, a missing square asked for |
| Requests | coordinates outside the world, 51 points, an unknown sport: 400; another athlete's route: 404 |

Each new test is seen to fail once with its rule broken. The drawing on the map is checked in Chromium, with touch.

## Done when
1. `make lint` 0 warnings, `make test` passes, `make build` without warnings.
2. With made-up data: a route and a loop for each sport on a computer's and a phone's size, upright and sideways; engine killed,
   offline and disk full each give a clear message.
3. The user has planned a gravel ride on his own computer and on his phone, and imported its GPX.

## Risks
- **A server with 2 GB:** the engine needs about 320 MB while routes are drawn. It stops when idle; measured before the release.
- **OpenFreeMap may end or change:** then the other maps remain. **Patchy surfaces:** shown as assumed, never as known.

## Out of scope
Sending to devices (S27), turn-by-turn directions, weather along the way, importing GPX, points of interest, sharing routes, linking a
route to a planned session, Claude suggesting routes.

**Rough time:** one to two hours for building and checks, plus the user's look. Earlier steps recorded no times.

## Execute notes

Built 2026-12-29 in a cloud session, on `claude/project-thread-mszu9h` (locally `step/s26-routes`).

**Different from the plan, and why**
- Two profiles with three settings instead of four profiles: BRouter keeps a profile by the sum of its parameters, so
  settings are one number (`setting`), and road and gravel, hike and trail, share most of their rules.
- Round trips are drawn on our own circles instead of BRouter's round-trip function, and the page asks for one direction
  at a time, two at once. Usable near Belp in 7 or 8 of 8 directions for every sport, in the valley at Interlaken 5 or 6.
- The GPX is made in the browser: it has the line already, and no request holds a route.
- The athlete's time factor learns from the newest 40 activities of the last year.
- One engine for each running app, not for the whole install. It stops after 10 idle minutes.
- `coach.vendor` and `coach.files` are taken over unchanged from S20's branch, which isn't merged.

**Added after the first look, on the user's wish (2026-12-29): straight lines where there is no path**
- A point can be reached in a straight line: `[lon lat true]`, in the draft, the request and saved routes. A switch beside
  undo sets it for the next points, a point's menu for the way to it; both kinds mix in one route.
- The page offers it where the roads aren't downloaded, where BRouter finds no way, and where the nearest way is over 300 m
  from the point (BRouter goes to the nearest one, up to kilometres off, without saying so).
- Straight parts need no downloaded roads. Their heights come from Mapterhorn (`peaks/heights`), moved to meet the road's at
  both ends; without a connection they rise steadily, and the page says so. Time counts them as natural ground, a guess.
- For the Privacy table: the server fetches Mapterhorn's tiles, some 7 km wide, that straight parts cross.

**Checked:** in Chromium on made-up rides: drawing, dragging points and the line, undo, redo, reload, loops for all four sports,
saving, renaming, GPX, every ground, 3D; phone size upright and sideways with touch; engine killed (starts again by itself), no
connection, disk full, app gone, a first download (Madeira, 2 MB).
**Not checked:** a real phone, Safari, Windows, a small server; climbing and time against real rides, as the cloud has none.

**Reviews (2026-12-29):** Codex on the user's computer and the `reviewer`, 19 findings, four of them in both. Fixed: suggested loops
could replace a drawing and its undo steps; a saved loop got back its dead ends; GPX and saving took the old way while a new one was
looked for; missing heights weren't noted in a saved route, nor when only some were missing; roads loaded again weren't used for ways
already found; two routes at once could stop each other's engine; an engine that couldn't be noted on a full disk stayed unknown; a
point put on a long piece of the line could land in the next leg; walkers were led over private ways that cyclists may use; a round
trip tried again ended 22 m beside its start; the athlete's time was learned before the streams had come. Cycleways and minor roads
without a surface now count as assumed; streets and main roads stay "paved", on purpose. Left as a known limit: the date line.

**Stopped at:** the user has seen it and finds it good (2026-12-29). Waits for the approval of the merge; then the records.
