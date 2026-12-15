# S3 plan: Map and peaks

Planned by: Fable, effort high, 2026-12-15
Approved by user: 2026-12-15

## Goal
Two new cards in the story `#/year`: **tracks** (the year's GPS tracks as a drawing on a canvas, coloured by sport)
and **peaks** (different peaks, visits, first-time peaks, the highest, the most visited, against the year before).
Step S3 in [IMPLEMENTATION.md](../../IMPLEMENTATION.md).

Decided by the user (2026-12-15):
- **Tracks card:** a drawing on a canvas, no base map, nothing reacts to a tap.
- **Area:** the tracks that start within 50 km of the start with the most starts around it, drawn whole; below it
  "N activities are elsewhere". The 50 km is one constant (`track/area-km`).
- **Colour:** each track in its sport family's colour, with the legend of the months card.
- **Peaks list:** up to five peaks reached for the first time, highest first, then "and N more"; each opens that peak
  on the Peaks page.
- **Year before:** peaks and visits get their change as a count ("+4"), by the totals card's rule (same dates, left
  out when the records begin inside the year before).
- **Map tab:** unchanged, no past-year range, no link from the card.
- **Checking:** made-up data, as in S2. Real data stays in Not yet checked until after the next release.

## Conventions touched
- *Peaks and maps:* never the whole `peaks` table (only the year's peak ids); tracks never leave the machine (the
  drawing goes from the own server to the own browser, no outside service).
- *Athletes and the API:* `summits` (athlete) and `peaks` (shared) are merged in Clojure, no SQL join across them.
- *Interface:* a card per section the server sends, never `:has`; dark tokens inside `.story`, colours read from the
  canvas's own node (`charts/*tokens*`); every shown metric has a metrics entry; Swiss German and French texts.
- *Code:* pure namespaces (`coach.year`, `coach.track` stay pure), lint, tests pin today.
- *Kept in step by hand:* shown metric ↔ metrics entry. Sport families: `overview/family` on the server,
  `ui/families` in the browser, no new copy.

## Approach
- **Two answers.** `/api/year/:year` gets two small sections: `:tracks {:activities n}` and `:peaks {…}`. They decide
  whether the cards are shown. The drawing itself is a second URL, `/api/year/:year/tracks`, fetched with the story
  (`year/urls`), so the story opens as fast as before and the main answer stays small. Dropped: the lines inside the
  main answer (every story open would wait for decoding a year of tracks).
- **The area is chosen on the server, pure** (`track/busiest-area`), so it is tested. The lines are thinned for the
  frame (`track/thin`, a thousandth of the frame's longer side, at least the stored 8 m) and sent encoded, grouped by
  family. Dropped: sending the stored polylines as they are (five to ten times the bytes for a phone).
- **The drawing is its own small namespace**, `coach.year-tracks` (cljs): `draw!` takes a 2D context and a rectangle,
  so S6 can call it for the picture; `canvas` is the card's element. `views/year.cljs` only gets the two cards.
- **Both sections exist only in a year with activities**, as "a year without activities has no sections" says. A
  year without summit visits never opens the shared peaks database (existing tests rely on that).
- **The comparison is a count**, not a percentage: small numbers mislead in percent.

## Changes

### Server
- **`src/cljc/coach/track.cljc`** (pure, 127 lines → about 170):
  - `(def area-km 50.0)`: starts within this distance of the busiest start are one area.
  - `(busiest-area starts)`: `starts` are `[lat lon]`; returns the indices (ascending) of those within `area-km` of
    the start that has the most starts within `area-km` of it, the first such start on a tie; `[]` for none.
    Distance: equirectangular around the two points' mean latitude (a private `km-between`). Plain n², no grid.
  - `(thin pts tol-m)`: keeps the first point, every point farther than `tol-m` from the last kept one, and the last.
- **`src/clj/coach/year.clj`** (pure, 129 → about 190; requires `coach.track`):
  - `(drawing tracks)`: `tracks` are `[{:family "run" :segments [[[lat lon] …] …]}]` in start order. Area by
    `track/busiest-area` over each track's first point. Returns nil for none, else
    `{:shown n :elsewhere n :area_km 50 :bbox [s w n e] :lines {"run" ["<encoded>" …] "bike" […]}}`: the bbox of the
    shown tracks' points, every segment thinned and `track/encode`d.
  - `(peaks span before visits shown)`: `visits` are every visit that counts, of any year (`{:peak_id :date}`);
    `shown` is `{id {:id :name :near_name :ele}}`, the visible peaks; `before` is the span of the year before or nil.
    Only visits of shown peaks count. Nil when the span has none, else
    `{:visits n :peaks n :first_time n :highest {:id :name :near_name :ele} :most_visited {… :visits n}
    :new [{:id :name :near_name :ele :date} …] :previous {:visits n :peaks n}}`.
    - first time: the peak's earliest visit of all years lies in the span.
    - `:highest`: by `:ele`, on a tie the one reached first; left out when no peak has a height.
    - `:most_visited`: only when a peak has two or more visits in the span; on a tie the higher, then the first reached.
    - `:new`: at most five first-time peaks, highest first, `:date` their first visit.
    - `:previous`: only when `before` is given; zeros are kept (a year before without peaks is information).
  - `summary` is unchanged.
- **`src/clj/coach/peaks.clj`:** `peaks-by-ids` becomes public (no other change, the file does not grow).
- **`src/clj/coach/year_data.clj`** (47 → about 90; requires `clojure.data.json`, `coach.peaks`, `coach.track`):
  - a private `gps-where` (`m.track IS NOT NULL AND m.track <> '[]'`) used by the two queries below.
  - `summary`: when the answer has `:totals`, adds `:tracks {:activities n}` (a `count(*)` over the span, left out
    at 0) and `:peaks` from `(year/peaks span before visits shown)`. `visits`:
    `SELECT peak_id, date FROM summits WHERE source <> 'dismissed' AND date <= ?` (the span's end). `shown`:
    `(peaks/peaks-by-ids ids peaks/min-prominence)` for the peak ids visited since the earlier span's start, as a map
    by id. `before` is passed only under the existing rule (`(some #(< % (dec year)) all)`). The docstring says both.
  - `(tracks ds year today)`: the span's activities with a track, `ORDER BY a.start_time_local, a.id`, each as
    `{:family (overview/family sport) :segments (mapv track/decode (json/read-str track))}`, through
    `year/drawing`; `{}` without any.
- **`src/clj/coach/api.clj`** (834 lines, +4): `["/year/:year/tracks" {:get (guarded …)}]` next to the year route,
  calling `year-data/tracks` with `year!` and `(season/today)`.

### Frontend
- **`src/cljs/coach/app.cljs`:** one line, `:year (year/urls route)`.
- **`src/cljs/coach/year_tracks.cljs`** (new, about 60 lines, ns `coach.year-tracks`):
  - `(draw! ctx [x y w h] drawing colours width)`: fits `:bbox` into the rectangle with one scale (longitude times
    the cosine of the middle latitude, a bbox side of at least 0.005°), centred. Per family in `ui/families` order:
    stroke colour `(colours id)`, `globalCompositeOperation` "lighter", alpha 0.7, round joins; every line decoded
    with `track/decode`.
  - `(canvas drawing)`: `[:canvas.story-map]` with `:replicant/on-render`: sizes the canvas to its box times
    `devicePixelRatio`, reads the family colours with `c/css-var` under `(binding [c/*tokens* node] …)`, calls
    `draw!` with a 12 px margin and 1.6 px lines; `c/observe-resize!` once so a resize draws again; disconnects on
    unmount.
- **`src/cljs/coach/views/year.cljs`** (291 → about 380, no function over 60):
  - `(tracks-url route)` (`<url>/tracks`) and `(urls route)` (both).
  - `view` gives a card the year's answer plus `:drawing` and `:drawing-error` (data and error of `tracks-url`).
  - `(count-change now before)`: `(ui/signed (- now before))`, nil without `before`.
  - `tracks-card`, `peaks-card` (table below), and their entries in `cards` after `:streaks`, accent "green".
  - The ns docstring gets the rule: a card that needs more than the year's answer has its own URL in `urls`; the
    section in `/api/year/:year` still decides whether it is shown.

| Card | Shown when | Headline | Below |
|---|---|---|---|
| `tracks` | `:tracks` | the number of activities with a GPS track, under it "activities with a GPS track" (singular for 1) | legend of the families in `:lines`; the canvas (while loading "Loading…", on failure "Could not load: {0}"); when `:elsewhere` is over 0: "Where you start most often, and up to {0} km around it." and "{0} activities are elsewhere." (singular for 1) |
| `peaks` | `:peaks` | the number of different peaks, under it "different peaks reached" (singular for 1) and its change | tiles "Summit visits" (with its change) and "For the first time"; rows "Highest" (name, height) and "Most visited" (name, "{0} visits"), each a link to `#/peaks?peak=<id>`; "New in {year}": one compact line per new peak (name, height), linked the same way, then "and {0} more"; with `:previous` the existing "Compared with {0}." or "Compared with the same dates of {0}." |

  Names through `ui/peak-label`. Rows are links, as on the biggest-days card, so "back" from the Peaks page returns to
  the card.
- **`src/cljs/coach/views/metrics.cljs`:** the entry `year-review` is extended: `:what` names the tracks and summits;
  `:how` says which tracks are drawn (those that start within 50 km of where most start) and that a peak is new when
  no earlier visit is recorded in any year; `:read` says peaks are compared as a count; `:see` gets "peaks-bagged".
- **`resources/public/css/app.css`** (grep for the story block, don't read the file), about 8 lines:
  `.story.green { --story-accent: var(--green); }`, `.story-map` (`flex: 1`, `min-height: 220px`, `width: 100%`), and
  the compact lines of the new-peaks list if `.story-line` alone does not do.
- **`src/cljc/coach/i18n_de.cljc`, `i18n_fr.cljc`:** about 16 new texts and the three changed ones of the metrics
  entry (their old keys go). Grep before adding: "Summit visits", "Highest", "1 visit", "{0} visits", "Loading…",
  "Could not load: {0}" exist.

### Docs
- `docs/architecture.md`: `year` (drawing, peaks), `year-data` (the second route), `track` (`busiest-area`, `thin`),
  the new `year-tracks`, and `views/year` (two answers).
- `docs/conventions.md`: no new entry; the two-answers rule lives in `views/year.cljs`'s docstring, named in the
  architecture entry.
- `README.md` and `docs/user-guide.html`: the two cards. Privacy table: not affected (nothing new leaves the
  machine), say so. Say which pictures in `docs/img/` no longer match.
- On approval, `STATUS.md`: Not yet checked gets the entries below; Open questions gets "`views/year.cljs` passes 600
  lines around S5: S4's plan splits the cards from the story".

## Correctness
- `coach.year`'s existing functions, `overview`, `analysis`, `metrics`, `summits` and every formula stay as they are:
  check 2 (second definitions) is not affected. Detection, matching and snapping are not touched.
- No migration and no write: both routes only read.
- A year without summit visits must not call `peaks/shared` (empty ids make no query): `api_test` and the existing
  `year-data-test` run without a shared database.
- "Visible" has one definition (`peaks-by-ids` with `min-prominence`). `source <> 'dismissed'` is repeated in SQL, as
  in `coach.peaks`: by hand, on the made-up data, the card's "For the first time" for the current year equals the
  Peaks page's "This year".
- `shown + elsewhere` equals the main answer's `:tracks :activities`.
- The existing seven cards and their order do not change; the progress bar has up to nine segments.

## Tests
- `test/coach/track_test.clj`:
  - `busiest-area`: all starts within 50 km give every index; 30 starts in one region and 5 in another 150 km away
    give the 30; a tie gives the first start's region; two starts 40 km east and west of the centre are both in
    (distance to the centre, not to each other); none gives `[]`.
  - `thin`: the first and last point stay; points closer than the tolerance go; points farther apart all stay.
- `test/coach/year_test.clj`:
  - `peaks-test` (pure): a peak first reached in an earlier year is not new; two visits of one peak are one peak;
    `:most_visited` is absent when every peak has one visit; the ties of `:highest` and `:most_visited`; a visit of a
    peak not in `shown` counts nowhere; `:new` holds five of seven, highest first; `:previous` over the same dates
    (a visit after them is not counted), kept at zero, absent without `before`; nil for a span without visits.
  - `drawing-test` (pure): two regions give `:shown`, `:elsewhere` and a bbox around the shown tracks only; lines are
    grouped by family and decode back to within the tolerance; nil for no tracks.
  - `year-data-test`, extended (a temporary shared database through `peaks/use-shared!`, as `peaks_test` does): two
    activities get a track, peaks get rows (one under 30 m prominence), summits get a gps, a manual and a dismissed
    visit. `:tracks {:activities 2}`; `:peaks` counts the gps and manual visit, not the dismissed one nor the low
    peak; `year-data/tracks` answers both tracks; the year without activities still has no sections.
- `test/coach/api_test.clj`, `year-test`: `/api/year/2020/tracks` is `[200 {}]`, `/api/year/soon/tracks` is 400.
- `i18n_test` (existing) fails until every new text has both translations. No other existing test changes.

## Done when
1. `echo '{}' | .claude/hooks/test-on-stop.sh` passes; show the end of `target/claude-stop-hook.log`.
2. `make build` without warnings.
3. A made-up database on port 8090 by a scratchpad script as in S2 (not committed), with a temporary shared peaks
   database (`peaks/use-shared!`): one activity without a track in 2024; in 2025 about 120 activities with generated
   tracks, all within 30 km of one place; in 2026 about 120 there, 15 around a place 150 km away and 3 far abroad,
   in at least four families, some without GPS. About 12 peaks; visits in 2024, 2025 and 2026, one dismissed, one
   by hand, one peak three times in 2026. Show:
   - `curl -s 127.0.0.1:8090/api/year/2026 | jq '.tracks, .peaks'`, and the same for 2025
   - `curl -s 127.0.0.1:8090/api/year/2026/tracks | jq '{shown, elsewhere, area_km, bbox, families: (.lines | keys)}'`:
     `elsewhere` is 18; for 2025 it is 0
   - `curl -s -o /dev/null -w '%{time_total} s, %{size_download} bytes\n' 127.0.0.1:8090/api/year/2026/tracks`
4. Claude drives it in Chromium (Playwright, as in S2) at 390 × 844 and on a desktop, in the three languages and both
   themes, and shows the pictures of both cards. Then the user looks:
   - the tracks card for 2026 (the "elsewhere" lines) and 2025 (none); colours match the legend; the drawing is sharp
     and is drawn again after the window is resized
   - the peaks card for 2026 and 2025: changes for 2026, none for 2025 (the records begin in 2024); five new peaks
     fit a phone without scrolling in English
   - a peak row opens that peak on the Peaks page, "back" returns to the card; "This year" there equals "For the
     first time"
   - 2024 has neither card; the other seven cards are as before; tap, swipe and keys still work on the new cards

Reviews: `/code-review medium` (nothing on the `high` list changes: `peaks.clj` only makes a function public).
`/simplify` when `git diff main --shortstat` is over 500 lines. Check 6 names `api.clj` (+4) as a lengthened file
over 600 lines.

Entries for Not yet checked on approval: the area and the drawing on real tracks (is 50 km right, is one long tour
shrinking the rest); the time and size of `/api/year/:year/tracks` on a real year; the peaks numbers against the
Peaks page on real data; the canvas on a real phone; anything of point 4 the user did not see.

## Risks
- **The tracks answer is slow or large:** shown by point 3. Over 0.5 s on the made-up year: count starts once per
  position rounded to 0.01° in `busiest-area`. No cache.
- **One long tour makes the frame huge** and the home tracks small: not handled. If the user sees it, write it into
  Execute notes; the fix (clip the frame around the centre) is the user's decision.
- **Overlapping tracks turn white** under "lighter" and lose their sport colour: lower the alpha, or draw with
  "source-over". Judged by eye in point 4.
- **Light-theme colours on the canvas:** a `css-var` call outside the `*tokens*` binding.
- **An empty canvas on the first draw** (the card has no size yet): the resize observer fires after layout and draws.
- **`year-data-test` leaves its shared database set:** as `peaks_test` does; every test that needs one sets its own.

## Out of scope
- A base map, tiles, Leaflet or anything interactive inside the story; a link to the Map tab; a past year as the
  Map tab's time range. `heat.cljs` is not touched.
- More than one area, names for areas, tracks across the 180° meridian.
- Changes to detection, matching, snapping, or the Peaks page.
- Splitting `views/year.cljs` (S4's plan), the three copies of the sport families (S8).
- Fitness, recovery and plan cards, the picture, Claude's review (S4 to S7). A release.

## Execute notes

- The drawing uses "source-over" at alpha 0.65, not "lighter" at 0.7: with routes repeated many times (a second made-up
  database) "lighter" turned exactly the favourite routes white. Now they grow to the full colour of their sport. One of
  the two ways out the plan names under Risks.
- "Done when" 3 asks for a summit visit in 2024 and 4 says 2024 has neither card. A visit by hand in a year with an
  activity gives that year the peaks card, as the Approach says; the made-up 2024 shows it.
- `totals-card`'s tile and its "Compared with …" line became functions (`tile`, `compared-hint`), as both cards use them.
- `main` had moved (the speed step's plan): rebased before the first change; no file the plan names had changed.
- `app.cljs` changed in more than the one line planned, after `/code-review`: `load-route!` doesn't ask again for what is
  under way (each card is a route of its own, so tapping on sent the slow tracks request once per card), a finished sync
  and a restart load with `:force`, and adding or removing a summit visit drops the loaded years (`year/without-years`),
  or the peaks card showed the old count on "back".
- The canvas draws only for a new drawing or a new size, not on every render: the app renders on each sync poll.
