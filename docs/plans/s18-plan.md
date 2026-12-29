**Draft, not approved.** Which cards are built is still the user's choice (asked 2026-12-29); this draft assumes three.

# S18 plan: The year as moving drawings

Planned by: Opus 5.6, 2026-12-29
Approved by user: not yet
Checked before approval: not yet

## Goal
Three new cards in the story `#/year`, each drawing the year's routes one after another while the totals count up:
**Tangle** (all routes in one circle), **Month by month** (twelve small drawings that merge into one) and **Layers** (a
turning 3D stack, January at the bottom, that folds flat). The user asked for graphics in the spirit of formetry.net.
That is a paid product without a licence for reuse on its site, so everything is drawn by our own code: none of its
code, texts, names, colours or pictures.

## Conventions touched
- *Peaks and maps:* GPS tracks never leave the machine. The new answer holds only shapes, without coordinates.
- *Interface:* the server decides which cards are shown; dark tokens inside `.story`, read from the canvas's own node
  (`charts/*tokens*`); texts in three languages; a shown metric has its entry.
- *Code:* `coach.year` and `coach.track` stay pure; tests pin today. The sport family comes from `coach.sport`.
- No migration, no writes, no second definition, nothing sent to Claude.

## Approach
- **A third answer,** `/api/year/:year/shapes`, fetched with the story like the tracks: every activity of the year in
  start order, also those without GPS, which count in the totals but draw no line. The story opens without waiting for it.
- **The server scales each route** into a circle of radius 100 around the middle of its frame, longitude shrunk by the
  cosine of the middle latitude, at most 64 points as whole numbers. A gap in the GPS is drawn as a straight line.
- **One player, three drawings.** One function turns the time into how many activities are drawn, how new each line is
  and how far the ending is. Each drawing is a function of that state, so the last frame can be drawn alone.
- **A tap still moves the story.** There is no replay button: opening the card again plays it again.
- **Reduced motion:** with `prefers-reduced-motion` the finished drawing shows at once.
- **Colours:** each line in its sport's colour, bright while new, then dim, with the story's usual legend.

### What was tried
A prototype on made-up data (181 activities, 60 to 73 points each) ran all four drawings at once at 60 frames a second
in Chromium on a server without a graphics card. Not tried: a phone, and a year with 500 or more activities.

### Alternatives dropped
- The existing tracks answer: it leaves out activities outside the busiest area and has neither dates nor totals.
- Scaling in the browser: it would send the coordinates of all areas to the page for nothing.
- A library for 3D: Layers is a rotation and a tilt, a few lines of code.

## Steps
1. `src/cljc/coach/track.cljc`: `(shape segments n)`, pure: the points of all segments, thinned evenly to at most `n`
   with the first and last kept, scaled as above, as a flat vector `[x y x y …]`, y up. Nil when all points are the same.
2. `src/clj/coach/year.clj`: `(shapes acts)`, pure: per activity `{:date :family :km :hours :climb_m :shape}` from the
   same fields that `totals` sums, a missing value left out.
3. `src/clj/coach/year_data.clj`: `(shapes ds year today)`: the span's activities with their tracks,
   `{:activities […]}`, `{}` without any. The route `/year/:year/shapes` stands next to `/year/:year/tracks`.
4. `src/cljc/coach/year_motion.cljc`, new and pure (add it to the `pure` lint group): `(state t n)` gives
   `{:at :ending}` for `t` seconds and `n` activities (14 s of drawing, 2.2 s of ending); `(freshness i at)`;
   `(so-far acts at)`, the totals and the date at that moment.
5. `src/cljs/coach/year_motion_canvas.cljs`, new: the three drawings and the canvas element with its animation loop.
   The loop stops at the end, when the card is left and while the page is hidden. The counters are written straight into
   their elements, not through the app's state, or the whole page would render on every frame.
6. `src/cljs/coach/views/year/motion.cljs`, new: the three cards. `views/year.cljs`: the third URL in `urls`, the
   answer for the cards, and `:tangle`, `:month-drawings`, `:layers` after `:tracks`, shown when `:tracks` is.
7. `app.css`: the canvas and the counters. `i18n_de.cljc`, `i18n_fr.cljc`: the new texts. The wiki's `year-review` entry.
8. Documents: `docs/architecture.md` (three namespaces, the route), `README.md` and `docs/user-guide.html` (the cards),
   `docs/img/year.jpg` retaken. The Privacy table doesn't change: nothing new leaves the machine.

## Correctness
- The last values of the counters equal the totals card's, for a whole year and for one in progress.
- The answer holds no latitude or longitude.
- The existing cards, their order and both existing answers stay the same.

## Tests
| Test | Input and expected value | Broken on purpose |
|---|---|---|
| `track/shape` | A square 0.01° of latitude high and as many metres wide at 60° N: its corners at ±71, by hand (100/√2, rounded) | without the cosine |
| `track/shape` | 200 points give at most 64, the first and last kept; one repeated point gives nil | the last point dropped |
| `year/shapes` | One activity without GPS is in the list without `:shape` | it is filtered out |
| `year-data/shapes` | Sums of km, hours and climb equal `:totals` of `summary` for the same made-up year | one activity skipped |
| `year-data/shapes` | No `lat`, `lon` or `bbox` key, and no number of a shape beyond ±100 | the raw points sent |
| `year-motion/state` | 0 activities at 0 s, all at 14 s, `:ending` 1 from 16.2 s, never falling in between | the ending starts early |
| `api_test` | `/api/year/2020/shapes` is `[200 {}]`, `/api/year/soon/shapes` is 400 | the route left out |

No existing test changes.

## Done when
1. `make lint` has 0 warnings; `make test` passes; `make build` has no warnings.
2. A made-up year of 180 and one of 600 activities: the size and time of `/shapes`, and the frame rate of each card.
3. Pictures at 390 × 844 and on a desktop, in three languages; with reduced motion the finished drawing shows at once.
4. The user has watched the three cards, on a phone too.

## Risks
- **A slow phone or a very full year:** draw the finished lines once on a second canvas and only the new ones on each
  frame. Built only if the 600-activity year falls under 30 frames a second. Layers can't use it while it turns.
- **The story gets long** (21 cards at most): the user may prefer the drawings on one card. Judged at the look.

## Out of scope
- Saving an animation as a video, sound, the globe ("One way"), player cards with levels, photo backgrounds.
- The Map tab, the existing tracks card and the picture of the summary.

## Execute notes
