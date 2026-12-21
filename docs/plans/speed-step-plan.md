# Speed step plan: the Map tab and the Peaks page's download map

Planned by: Opus 5.6, effort xhigh, 2026-12-21
Approved by user: 2026-12-21 (the plan with its two fixes; the limits and the way of measuring: 2026-12-21)

## Goal
Make faster only what is measurably slow. Two things are: the Map tab draws the heat twice and shows it after 2.3 s,
and `/api/peaks/squares` takes 1.2 s when it has not been asked for in a while. Everything else is under the limits and
stays as it is. The speed step in [IMPLEMENTATION.md](../../IMPLEMENTATION.md).

Decided by the user (2026-12-21): slow is an API answer over 300 ms on the server, or a page over 2 s until its content
shows on the phone.

## Conventions touched
- *Code:* `!` for side effects; tests in `peaks_test.clj`.
- *Athletes and the API:* the new counts belong to the shared peaks database, not to an athlete, so a plain atom is
  right, not `per-athlete-atom`.
- *Peaks and maps:* never read the whole `peaks` table. No id, position, name or match changes.
- *Interface:* nothing looks different, so no text, metric or picture changes.
- Not touched: writes to Garmin/COROS, Claude, sync, migrations, the metric, load and readiness formulas (no `compare`
  runs), peak matching and snapping (no `snap-check`), Privacy.

## Approach

### What was measured
Scripts and results are in `out/speed/` (gitignored). Times are medians.

**API, on the server** (`api_times.py`, 10 requests each, all dashboards, only GETs): nearly every answer takes 1 to
110 ms. Today's six requests, sent at once, are answered within 40 to 90 ms. The highest:

| Request | Median | Slowest | |
|---|---|---|---|
| `/api/peaks/squares` | 227 to 237 ms | **1240 ms** | the slowest is the first request, before the data is in memory |
| `/api/activities/:id?streams=true`, the longest activity | 34 to **355 ms** | 400 ms | over the newest 40 of each athlete: median 18 to 32 ms, slowest 160 ms |
| `/api/volume?from=all` | 13 to 180 ms | 285 ms | grows with the years |
| `/api/trend…&from=all` | 10 to 110 ms | 185 ms | |
| `/js/main.js` | 83 ms | 143 ms | compressed again on every download |

**Pages, until their content shows** (`load.mjs`: Chromium at phone size, CPU slowed 2×, 30 Mbit/s, 60 ms delay, a copy
of a real database, the server on the laptop):

| Page | Empty cache | Full cache |
|---|---|---|
| **Map** | **2.3 s** | **2.1 s** |
| An activity: the longest / a usual one | 2.0 / 1.7 s | 1.8 / 1.5 s |
| Day | 1.4 s | 1.2 s |
| Today, Trends | 1.2 s | 1.0 s |
| Plan, Peaks, Year in review | 1.0 s | 0.8 s |
| Calendar, Settings | 0.9 s | 0.7 s |

On a slower phone and network (4×, 8 Mbit/s, 100 ms) Today takes 2.4 s with an empty cache, which happens after an
update, and 1.7 s otherwise.

**Sync, on the server** (`sync_watch.py`, two scheduled ones): 38 and 34 s. The app and its Garmin helper together took
at most 342 MB, swap did not grow. Nothing to fix.

### What was tried
- **The claim that splitting the map code off `main.js` speeds up the first load: wrong.** A build without any map code
  (`nomap.patch`, the most a split can gain) is 602 instead of 671 KB compressed. Today showed 0.04 to 0.11 s sooner at
  2×, 0.1 to 0.2 s at 4×.
- **The Map tab** (`map.patch`, `maptime.mjs`). After the answers arrive, the page draws every track, starts the zoom to
  the athlete's area, hides the heat and draws every track again. Three causes, three small changes:
  1. Decoding the tracks goes through `clj->js`, about 200 of the 400 ms of drawing (unslowed).
  2. The first zoom to the tracks is animated, so the first drawing is thrown away.
  3. A resize fires `resize` and `moveend`, each a full drawing. The map does resize while it opens, by a few pixels.

  All three together: **2.3 → 1.8 s** with an empty cache, **2.1 → 1.6 s** with a full one. The first two alone left it
  at 2.1 and 1.9 s.
- **The map's picture stays the same** (`same.mjs`): the canvas is identical to today's after opening, dragging and
  zooming in, as are the pins. That was with all activities in view, so few pixels were coloured.
- **The squares** (`squares_query.py`, `peaks.db` opened read-only): the query takes 200 ms of the 230. It walks a whole
  band of latitude around the world (108,000 summits for 46 to 47°) to count a few squares, and fetches the prominence
  from the table. Counting in the index alone takes 126 ms and gives other counts, so it is no replacement.

### The design
- **Map:** the three changes of `map.patch`.
- **Squares:** remember each loaded square's count while the app runs. It can't change: a block's summits are stored in
  one transaction with the mark that it is loaded, `INSERT OR IGNORE`, and their position and prominence are never
  updated. So only squares not counted yet are asked for. This also helps while names are loading, when the page asks
  every 4 s.

### Alternatives dropped
- **Splitting `main.js`:** see above. It also needs lazy loading and the version in a second address.
- **Leaner activity rows, `analysis/pmc` from a later start, one kept SQLite connection:** no page is over a limit
  because of them. `pmc` over all years takes 17 ms, a connection 0.65 ms (laptop).
- **Compressing `main.js` once and letting browsers keep it:** 83 ms per download and one short round trip per visit.
- **The counts in a column of `peak_squares`:** saves the 1.2 s after a restart too, but needs a migration and a
  backfill of a shared database, for one map on a page that shows its other content without waiting.
- **Thinning the longest activity's stream:** changes the answer, for a few activities 55 ms over the limit.

## Changes
- **`src/cljs/coach/heat.cljs`**
  - `decoded-track`: build the JS arrays directly (`into-array`, `#js [la lo]`) instead of `clj->js`.
  - `heat-layer`: a local `soon` that asks for one `redraw` in the next animation frame, however often it is called;
    used by `onAdd`, `moveend` and `resize`. `(.-redraw layer)` stays immediate, for changed settings.
  - `map-2d`: `fit!` takes whether to animate; the two calls while opening (at mount, and once the map has its size)
    don't, the "Show all activities" button still does. Name the argument for what it means; the patch's
    `(not (false? animate?))` is trial code.
- **`src/clj/coach/peaks.clj`**
  - `shown-counts`: `(defonce ^:private shown-counts (atom {}))`, {square n}, beside `shared-ds`; `use-shared!` empties it.
  - `shown-per-square`: queries only the squares not in it and adds them, 0 for a square without summits. Its docstring
    says why a count can't go stale. `squares-status` already passes loaded squares only.

## Correctness
- `/api/peaks/squares` answers the same as before, byte for byte, on the first and on a later request.
- The heat canvas and the pins are the same as before after opening, dragging and zooming.
- The heat is redrawn after a pan, a zoom, a resize, a change of filter or colours, and on coming back to the tab.

## Tests
- `peaks_test.clj`, new `squares-are-counted-once`: a second `squares-status` gives the same answer without the counting
  query; a square whose block loads later gets its real count, not 0; after `use-shared!` nothing is remembered.
  Break on purpose: count every time; pass the unloaded squares too; leave out the reset.
- `squares-count-only-their-own-peaks` and the other peaks tests must pass unchanged.
- The map code has no unit tests (ClojureScript only). Its check is the browser: `maptime.mjs` counts the drawings,
  `same.mjs` compares the picture. Run both against `main` first, where `maptime.mjs` must show the drawing that is
  thrown away. Extend `same.mjs` by a view zoomed into the busiest area, where many pixels are coloured.

## Done when
1. `echo '{}' | .claude/hooks/test-on-stop.sh` passes with 0 lint warnings; `make build` has no warnings.
2. `load.mjs <base> 5 2 good map`, run alone on `main` and on the branch in turn: the branch is under 2 s with both
   caches and at least 0.3 s faster. Both tables are shown.
3. `maptime.mjs`: no drawing is thrown away while opening. `same.mjs`: every picture identical.
4. `/api/peaks/squares` before and after, compared with `cmp`: the same.
5. The user's look, as soon as the map works: the Map tab on `make run`, in 2D: open it, drag, zoom, turn the phone or
   resize the window, change a filter, "Show all activities".
6. `STATUS.md`: Known limits gets the first `/api/peaks/squares` after a start (1.2 s) and very long activities
   (355 ms), each with its reason. Open questions gets, for S8: nothing draws the `route` that every activity row is
   parsed with, and `/api/volume?from=all` nears the limit as the years add up; the old speed-step entry goes.
7. `docs/architecture.md`, Peaks: the counts are remembered while the app runs.

`/simplify` is skipped (under 500 lines); `/code-review medium`.

## How it is built
A fresh session on this branch hands this file to the `executor` subagent, then gives `reviewer` only this file and the
full diff, and runs the checks of `CLAUDE.md`. The scripts expect today's version on one port and the branch on another:
`out/speed/serve.sh <port> <folder>` starts one on the trial copy, without logins, sync or downloads. `out/speed/wt` is
the trial's worktree; it can serve `main` and is removed at the end. The copy's last day was moved to 2026-12-21
(`shift.clj` moves it again).

## Risks
- **Drawing one frame later flickers after a pan.** The canvas moves with the map until it is redrawn, so it should not.
  If it does, draw at once on `moveend` and keep `soon` for `resize`.
- **The phone is not like the emulation.** 2× is a guess. The look on the phone decides; if the map still feels slow
  there, record it before changing more.

## Not measured
- A real phone, Safari and Firefox; the 3D map; the map with peaks switched on.
- Peak matching: whether the watched syncs brought a new activity was not checked.
- Answers right after an app start: the server was not restarted.
- The new `/api/peaks/squares` on the server: only after the next release.

## Out of scope
- The dropped alternatives above, the pins' clustering, `heat.cljs`'s size (S8), and any change of the map's look.

## Execute notes

2026-12-21, built by `executor` as planned; the user's look at the map was fine.

- **Two side effects the plan and its checks missed,** both found by the reviews and fixed. `out/speed/behaviour.mjs`
  failed on both before the fixes and passes on `main` and after them.
  1. The first zoom to the tracks now ends at once, before the listener was there that remembers the view. 3D and coming
     back to the tab then lost the place. The listener is now added before that zoom.
  2. A drawing asked for just before a zoom starts showed the heat again in the middle of the zoom. Hiding the heat now
     cancels it.
- `shown-per-square` lost its parameter: the remembered counts hold for one minimum prominence only.
- "Show all activities" passes no `animate` option, unlike the trial, which would have animated where today's map jumps.
- **Before and after** (2x, 30 Mbit/s, 60 ms, five runs in turn): the heat shows after 2.3 and 1.8 s with an empty cache,
  2.1 to 2.4 and 1.6 s with a full one. Full drawings while opening: 4 and 2.
