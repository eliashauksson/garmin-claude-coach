# S18 plan: Animations of any time frame

Planned by: Opus 5.6, 2026-12-29
Estimated time: building 30 to 45 minutes, checks about 45 minutes (rough: earlier steps recorded no times)
Approved by user: 2026-12-29
Checked before approval: 21 points, all changed the plan

## Goal
Four animations of the athlete's own routes, drawn one after another while the totals count up:
- **Tangle:** all routes in one circle.
- **Month by month:** a small drawing for each month; at the end they merge into one.
- **Layers:** a turning 3D stack, the first activity at the bottom; at the end it folds flat.
- **One way:** all kilometres laid end to end across a globe, with a pin for each activity.

They get a page of their own, **Animations** (`#/animations`, under More), where the athlete picks an animation and
any time frame and plays it. The year in review (`#/year`) shows all four for its year.

Decided by the user (2026-12-29): all four of the prototype, and that athletes generate them themselves for a time
frame. Everything is drawn by our own code in the spirit of formetry.net, a paid product whose site offers no licence
for reuse: none of its code, texts, names, colours or pictures.

## Conventions touched
- *Peaks and maps:* GPS tracks never leave the machine. The new answer holds shapes without coordinates. Of the place
  it tells only the listed city nearest to where most tracks start; the picture of the summary stays without it.
- *Interface:* dark tokens inside `.story`, read from the canvas's own node (`charts/*tokens*`); three languages.
- *Code:* `coach.year`, `coach.track` and the new pure namespaces stay pure; tests pin today. The sport family comes
  from `coach.sport`. No migration, no writes, no second definition, nothing sent to Claude.

## Approach
- **One answer for any time frame,** `/api/animation?from=2026-01-01&to=2026-12-31`: every activity, the oldest first
  (`analysis/activities` gives the newest first), also those without GPS, which count in the totals but draw no line.
  Without `from` it begins with the first activity ("All time"), without `to` it ends today; the answer says both
  dates. Kilometres, hours and metres go out unrounded, or the counters would drift from the totals card.
- **No GPS track in the time frame:** the page says so in place of all four animations; the story leaves the cards
  out.
- **The server scales each route** around the middle of its frame so that its farthest point is 100 away, longitude
  shrunk by the cosine of the middle latitude, as whole numbers. A gap in the GPS is drawn as a straight line. Up to
  600 activities get 60 points each, more get 20.
- **One player, four drawings.** One pure function turns the time into how many activities are drawn, how new each
  line is and how far the ending is. Each drawing is a function of that state, so the finished one can be drawn alone.
- **Finished lines are drawn once,** on a second canvas; a frame draws only the new ones. The months keep one such
  canvas each and move them as pictures while they merge. Layers turns, so it can't: it draws at most 250 evenly
  chosen routes, and the page then says how many of how many. The totals always count everything.
- **How long a line stays bright** is a share of the running time (5 %), not a number of activities.
- **Groups of "Month by month":** calendar weeks (from Monday) when the time frame touches at most 13, else calendar
  months when it touches at most 24, else calendar years. The server works them out, as the date code is Clojure only.
  The page names it to match ("Week by week", "Year by year"). The grid has 3 columns up to 12 groups, 4 up to 16,
  else 5: a year has 12 months, "Last 12 months" mostly touches 13.
- **One way** starts at the listed city that is the nearest one for the most tracks' starts, the first such city on a
  tie; on the page the athlete can choose another. Not `track/busiest-area`: it compares every start with every other,
  about 8 million distances for twelve years. The line runs along the great circle to the listed city whose distance
  from the start is closest to the total. The ending names it only when it is within 10 % of the total, else just the
  kilometres. Beyond 20,000 km the line goes on in the same direction, and the ending says "0.6 times around the
  Earth", with one decimal (40,030 km each).
- **On the page:** time frames "This year", "Last 12 months", "All time" and "Own dates" (two date fields), the four
  animations as a choice, the start city for One way, and "Play again". The choices are in the address
  (`#/animations?a=layers&from=…&to=…`), except the start city, which is page state.
- **In the story** a tap still moves on, so there is no button there: opening the card again plays it again.
- **Reduced motion:** with `prefers-reduced-motion` the finished drawing shows at once; "Play again" is left out.
- **Always dark:** on the page too the animation stands on a dark stage, `.motion-stage`, which joins `.story` in both
  token rules of `app.css`.
- **Colours:** each line in its sport's colour, bright while new, then dim, with the story's legend.

### What was tried
A prototype with made-up data, 390 × 844 at double resolution in Chromium, without a graphics card. Milliseconds a
frame:

| Activities, points each | Tangle, all lines each frame | Tangle, finished lines once | Layers, all | Layers, limited |
|---|---|---|---|---|
| 181, 60 | 19.7 | 1.7 | 16.0 | 18.3 (181) |
| 543, 60 | 53.6 | 4.2 | 43.4 | 26.8 (272) |
| 2,896, 20 | 143.8 | 11.0 | 115.9 | 22.0 (362) |

30 frames a second need less than 33. By these times 400 routes of 60 points would take about 40, hence the limit of
250 (about 25). One way needs at most 14 ms. Not tried: a phone.

### Alternatives dropped
- The existing tracks answer: it leaves out activities outside the busiest area and has neither dates nor totals.
- Scaling in the browser: it would send every coordinate to the page for nothing.
- A 3D library, or the Map tab's globe: a few lines of code do it, and the globe needs map tiles from outside.
- Splitting the globe into a later step: it shares the player, the page and the answer.

## Steps
1. `src/cljc/coach/track.cljc`: `(shape segments n)`: the points of all segments, thinned evenly to at most `n` with
   the first and last kept, scaled as above, as a flat vector `[x y x y …]`, y up. Nil when all points are the same.
2. `src/cljc/coach/cities.cljc`, new, pure: about 240 cities `{:id :en :de :fr :lat :lon}` from Natural Earth's
   populated places (public domain; the table `naturalearth_cities` in the PyPI package geopandas 0.14.4, which has
   English names only). The German and French names, where they differ, are written by hand; `(nearest lat lon)`,
   `(distance-km a b)` on a sphere of 6,371 km, `(target start km)`, `(along start end km)` → `[lat lon]`.
3. `src/clj/coach/animation.clj`, new, pure: `(answer acts start)` → `{:from :to :unit "week"|"month"|"year" :groups
   ["2026-01-01" …] :start "<city id>" :activities [{:date :group :family :km :hours :climb_m :shape}]}`, `:groups`
   the first day of each and `:group` an index into it, from the fields that `year/totals` sums, a missing value left
   out. `(groups from to)` stands there. `src/clj/coach/animation_data.clj`, new: `(animation ds from to)`, `{}`
   without any. `api.clj`: the route, both dates through `iso-date!`, and `from` after `to` is a 400 with a text.
4. `src/cljc/coach/motion.cljc`, new, pure: `(state t n)` → `{:at :ending}` for `t` seconds (14 s of drawing, 2.2 s of
   ending), `(freshness i at n)`, `(so-far acts at)` (totals and date at that moment), `(sampled acts limit)`,
   `(ending km target-km)` (what One way says at the end). Add the new pure namespaces to the `pure` lint group.
5. `src/cljs/coach/motion_canvas.cljs`, new: the four drawings, the canvas element, its loop and its counters. The
   loop stops at the end, when the canvas is unmounted and while the page is hidden. The counters are written straight
   into their elements, or the whole page would render on every frame. `resources/public/land.json`: the outline of
   the land as one string for each 2° of latitude from -56° to 80°, a bit for each dot, four bits to a hex digit (2.4
   kB). It is made by `dev/land_data.mjs` from the npm packages world-atlas 2 (Natural Earth 110m), d3-geo and
   topojson-client, run by hand in `out/s18/`; they don't go into `package.json`. The prototype has the script and the
   code that reads it.
6. `src/cljs/coach/views/animations.cljs`, new: the page; its route in `app.cljs`, its row in `views/more.cljs`.
7. `src/cljs/coach/views/year/motion.cljs`, new: four story cards after `:tracks`, shown when `:tracks` is; the URL in
   `views/year.cljs`'s `urls`.
8. `app.css`, the texts in `i18n_de.cljc` and `i18n_fr.cljc`, and an entry `animations` for the page's "?" in the
   wiki.
9. Documents: `docs/architecture.md` (namespaces, route), `README.md` and `docs/user-guide.html` (the page, the
   cards), `docs/development.md` (the command for `land.json`). Pictures: a new one of the page, `docs/img/year.jpg`
   retaken. The Privacy table doesn't change: nothing new leaves the machine.

## Correctness
- The last values of the counters equal the totals card's for the same dates.
- The answer holds no latitude or longitude; it names one city.
- `make test` runs on the JVM only, so `motion` and `cities` use plain arithmetic and no dates.
- The existing cards, their order and all existing answers stay the same.

## Tests
| Test | Input and expected value | Broken on purpose |
|---|---|---|
| `track/shape` | A square 0.01° of latitude high and as many metres wide at 60° N: corners at ±71 (100/√2, by hand) | no cosine |
| `track/shape` | A straight line twice as long as another ends at ±100 like it; 200 points give at most 60, first and last kept; one repeated point gives nil | the last point dropped |
| `cities` | A quarter of the equator is 10,008 km (6,371 · π/2, by hand); `along` for 0 km is the start; `nearest` of a city's own place is that city | degrees as radians |
| `cities/target` | Three cities on the equator at 0°, 10° and 30° (0, 1,112 and 3,336 km): 2,000 km gives the second, 2,400 the third | always the next one farther out |
| `animation/answer` | An activity without GPS is in the list, without `:shape`; rows given newest first come out oldest first | filtered out; not sorted |
| `animation/answer` | 600 activities keep 60 points, 601 get 20 | the limit ignored |
| `animation/answer` | Two starts near one city, one near another: `:start` is the first city | the first start's city taken |
| `animation/groups` | From a Monday, 91 days touch 13 weeks and give weeks, 92 give months; 1 January 2025 to 31 December 2026 gives 24 months, a day more gives years | each limit moved by one |
| `animation-data` | km, hours and climb, summed and then rounded as `year/totals` does, equal it for the same made-up activities with odd metres and seconds | rounded for each activity |
| `animation-data` | For a square track at 60° N, 150° E the whole answer equals one written by hand, with corners at ±71, so any other key or raw point fails | the raw points sent |
| `motion/state` | 0 at 0 s; all at 14 s with `:ending` 0; `:ending` 1 from 16.2 s; never falling | the ending starts at 12 s |
| `motion/freshness` | With 100 activities a line is at 1 while drawn, 0.5 after 2.5 more and 0 after 5 (5 %, by hand) | a fixed number of activities |
| `motion/so-far` | Halfway through the second of two 10 km runs: 15 km; at the end 20 km | the running one left out |
| `motion/sampled` | 1,000 activities give at most 250, the first and last in, no gap over twice the mean; 250 stay as they are | the first 249 and the last |
| `motion/ending` | 1,000 km against a city at 1,099: named; at 1,101: not; 25,000 km: 0.6 times around | the 10 % left out |
| `api_test` | No activities: `[200 {}]`; `from=soon` and `from` after `to`: 400; without `from` the answer begins with the first activity | the check left out |

`wiki_test` changes on purpose: its fixed list of entries gets `animations` and its count of 64 becomes 65. The entry
has no `:src`, so the count of 59 stays. No other existing test changes.

## Done when
1. `make lint` has 0 warnings; `make test` passes; `make build` has no warnings.
2. Made-up data of one week, one year with 180 and one with 600 activities, and twelve years with about 2,900: size
   and time of the answer, and every animation at 30 frames a second or more in Chromium, the endings included.
3. Pictures at 390 × 844 and on a desktop, in three languages; with reduced motion the finished drawing shows at once.
4. The user has watched all four on the page and in the story, on a phone too.

## Risks
- **A phone is slower than the trial:** lower Layers' limit from 250 or the resolution. Judged at the look.
- **Many years take long to answer:** measured in "Done when" 2; above 1 s, tell the user before building a cache.
- **The German and French city names** were not read by a native speaker: a known limit.
- **The story gets long** (22 cards at most): judged at the look; the user may keep some on the page only.

## Out of scope
- Saving an animation as a video file or picture: the next step, S19, by the user's choice (2026-12-29).
- Sound, a choice of sports or colours, player cards with levels, photo backgrounds, the Map tab, the summary's
  picture.

## Addition: Place by place
Asked for by the user on 2026-12-29, with a reel as the idea ("Don't copy it exactly. Keep the same visual style as you had
with the other four animations"): the place with the most activities first, all its routes starting at the same moment; once
all are drawn it goes on to the place with the second most, until every place was shown. The dark map was Claude's
recommendation, easily taken out again.

- **Places** (`coach.animation/places`): starts within 5 km (`place-km`; 50 until the user's look) of the one with the most that near, then the
  same with the rest. Starts are first put into cells of 1 km, as each is compared with every other. A place is called after
  the town most of its activities began in (Garmin's `locationName`), and has no name where Garmin sent none. That field was
  not checked on real data.
- **Its own answer,** `/api/animation/places?from=&to=`, the only one with coordinates, fetched only for this animation and
  the year's story. Points nearer to each other than 10 m are left out.
- **Timing** (`coach.motion/timetable`): 7 s for the first place, less for the others by the root of their number, at least
  1.2 s; then 0.5 s pause and 2 s flight. Places that don't fit into 90 s (at most 23 do) come only in the ending: 4 s with
  all connected.
- **Flight** (`coach.motion/flight-view`): after the user's look ("no shape for the map", "like you would fly there"), the round
  map and the cut between pictures went. The camera rises, crosses and lands along van Wijk and Nuij's smooth path. For that
  the tiles are drawn on our own canvas instead of Leaflet's; under way only every second level is asked for.
- **Pace** (`way-at`): all routes go equally fast, and faster and faster, or short runs would be over at once beside a ride.
  The camera rises with them (below).
- **From the reel:** the flight along a line and the connected places at the end. Not taken: the ring of
  months, the colours, the portrait, the table.
- **Measured on made-up data:** a year (203 routes, 13 places) 0.10 s and 41 kB, 59 s long, every frame 17 ms; twelve years in one
  place (2,473 routes at once) 0.37 s and 489 kB, a frame 17 ms in the median, 67 ms for the slowest twentieth.

## Execute notes
- `motion/sampled` became `track/evenly`, which `shape` uses too. `motion/running` adds the totals up once, so that no
  frame goes through all activities.
- A time frame never begins before 1 January of the first activity's year and never ends after today: a mistyped date
  would give centuries of empty groups.
- The page's address has `p=` for the ready time frames; `from` and `to` only stand in it for own dates.
- The last lines fade during the ending. `state` returns exactly 1 at the end: the seconds don't add up exactly, and One
  way names its city only there.
- Added after seeing the pictures of one week: `motion/few` makes the lines stronger when there are few, and the globe comes up
  to ten times nearer for a short distance, with the start city's name beside the line.
- Measured on made-up data: twelve years (2,859 activities) 0.65 to 0.83 s and 209 kB gzipped, one year 0.07 s, 615 in a
  year 0.18 to 0.28 s, one week 0.01 s. Frames in Chromium at 390 x 844: median 17 ms for all four, at most 50 ms.
- Each new rule was broken once in memory; the tests caught all of them. The full suite passed (553 tests).

- **After the user's look on his own data** ("have it map to the globe. So you have a real sense of how far it is",
  "place-by-place is too zoomed out"):
  - One way draws a real map on the globe (`motion_globe.cljs`): Natural Earth's countries with their names instead of the
    dots, from a file of ours, so it needs no map service. The camera comes down from the whole globe to the start, follows
    the line, which names large cities it passes, and rises until the line is seen whole (`motion/globe-size`).
  - Place by place, second and third look ("its still zoomed out to much. Lets split regions", "The zoom is not right. Some
    tracks go off the screen"): places are 5 km around instead of 50. The camera begins at the streets around the start and
    rises as the routes grow, so that all of them are always in the picture (`motion/foreseen`). The pace depends on the
    place's usual route (`motion/haste`), so one long ride doesn't send the camera up at once. `lines` is drawn anew
    every quarter of a zoom level. With many places at most 23 fit into the 90 s; the others come in the ending.
  - Measured on made-up data: no line touches the picture's edge in any frame of a place (three data sets). A year's frames
    17 ms; 2,473 routes in one place 17 ms in the median, 100 ms for the slowest twentieth.

- **Final review** (the reviewer and Codex, 2026-12-29), fixed: the map asked for the tiles of the whole animation ahead, which
  OpenStreetMap's tile policy forbids: now only for the next second; failed tiles wait 30 s; the routes are let go when the
  page is left. The counters round as the year in review. `areas` took cubic time. "Last 12 months" on 29 February; 29 February
  2025 as own date. The last map shows all routes whole. A GPS gap takes no time. A finished sync no longer starts a running
  animation again. Left as a limit: places across the 180th meridian.

**Where it stopped (2026-12-29):** the user approved the look ("good I like it") and both reviews are worked in. Still to do: the
test from a clean checkout; his approval of the merge.
