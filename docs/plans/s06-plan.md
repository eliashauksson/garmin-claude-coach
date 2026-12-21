# S6 plan: The summary card as a picture

Planned by: Fable, effort high, 2026-12-15
Approved by user: 2026-12-15

## Goal
A last card `summary` in the year story: the year on one picture of 1080 × 1920 pixels (the year, hours, totals, the
three top sports, peaks, and the track drawing once it is switched on). The card shows the picture itself; "Save
picture" downloads it as a PNG and "Share picture" opens the share sheet where the browser can share files. Step S6 in
[IMPLEMENTATION.md](../../IMPLEMENTATION.md).

Decided by the user (2026-12-15):
- **Size:** 1080 × 1920.
- **The card is the picture:** the canvas itself, scaled to the screen. No second layout in HTML.
- **On it:** the year (and "So far, to <date>" in a year in progress), the hours, the tiles sessions, active days,
  distance and elevation gain, the three sports with most hours, the number of different peaks and the highest by name.
- **Tracks:** a switch on the card, off at first, and off again after the app is opened anew.
- **No name** of the athlete. **No app name:** "Year in review" in the header is all (the app's name is also the
  name of a Garmin product).
- **Two buttons**, not the one of the draft: "Save picture" always downloads; "Share picture" is shown only where
  the browser can share files (on an iPhone it is the way into Photos; Android's share sheet has no "save", and
  desktop Chrome would share instead of downloading).

Set by this plan (say so at the review if another value is wanted):
- **Training load is not on the picture:** it means little to whoever gets it.
- **Each block only with its data**, as on the cards: a tile per total that is there, no peaks block without peaks,
  the switch only in a year with GPS tracks.
- **The tracks block gets what the other blocks leave, at least 520 px in height;** the other blocks then shrink by
  one common scale. Without the tracks they grow by one scale (at most 1.3) and stand centred.
- **Text that is too wide gets a smaller font** down to 60 % of its size, then it is cut with "…".
- **The file** is `year-in-review-<year>.png`, the same name in every language.
- **The chapter colour** is blue, as on the opening card. No sport icons on the picture: the bars carry the colours.
- **Numbers are formatted by the story's own helpers** (`ui/thousands`, `hours-text`, `axis-date`) in the browser, so
  the pure part holds raw numbers and is tested for what is on the picture and where, not for the formatting: a
  formatter in `.cljc` would be a second copy of `ui/thousands`.

## Conventions touched
- *Interface:* the server decides what is shown, the page shows what is there, never `:has`; inside `.story` the dark
  tokens, read from the canvas's own node (`charts/*tokens*`); every text in `t`, Swiss German and French; every shown
  metric has a metrics entry (`year-review`, which gets a sentence).
- *Peaks and maps:* GPS tracks never leave the machine; no map tiles. Nothing is uploaded, so the README's Privacy
  table is not affected. A new line: the picture is made in the browser, and the tracks are on it only once the
  athlete switches them on.
- *Code:* the new `.cljc` namespace says "Pure" and goes into the `pure` ns-group; lint; `!` for side effects.
- *Kept in step by hand:* pure namespaces ↔ the ns-group; shown metric ↔ metrics entry.
- Not touched: Claude, sync, writes to Garmin/COROS, athletes and the API, the database.

## Approach
- **Pure part, `coach.year-picture` (`.cljc`):** `blocks` says what is on the picture (from the year's answer, raw
  numbers), `layout` where each block stands on the 1080 × 1920 frame. At a fixed size the geometry needs no browser,
  so it is tested on the JVM for every combination of blocks, which nobody can look at one by one.
- **Browser part, `coach.views.year.summary` (`.cljs`):** turns the blocks into texts with the story's helpers, draws
  them, keeps the PNG ready and holds the card. The same texts are the canvas's `aria-label`.
- **The file is made right after every draw** (`toBlob`), not on the tap: Safari opens the share sheet only straight
  from a tap, so the tap's handler must call `navigator.share` at once.
- **Fonts:** `document.fonts.load` for each weight used (600, 700, 800), then draw. `document.fonts.ready` alone
  does not load a face the page has not used yet.
- **The switch is page state**, `[:ui :year-picture-tracks]` through the existing `:set-ui`, not a URL parameter: a
  link to the story must not carry "tracks on".
- **Redrawn only when something changed** (the layout, the language, the drawing), as `year-tracks/canvas` does: the
  app renders on every sync poll.
- Dropped: a card built like the others plus a hidden canvas (two layouts to keep in step); generic draw commands
  from the pure part (more code than the five block kinds need); a share that falls back to a download in one
  button (wrong on Android and desktop Chrome, see above).

## Changes

### Pure
- **`src/cljc/coach/year_picture.cljc`** (new, about 80 lines, "Pure" in the docstring):
  - `width` 1080, `height` 1920; private `margin` 72, `gap` 56, `min-tracks-height` 520, `max-scale` 1.3, and the
    blocks' heights at scale 1 (below). The execute session may change these numbers by eye; the rules stay.
  - `(blocks answer tracks?)`: the picture's blocks in order, nil without `:totals`. `tracks?` is true when the
    switch is on and the drawing has lines.
    - `{:block :header :year 2026 :to "2026-12-15"}`, `:to` only when `:in_progress`
    - `{:block :totals :hours 412.5 :tiles [[:sessions 312] [:active_days 240] [:km 5210] [:climb_m 81234]]}`, a
      tile only for a total that is there, in this order, never `:load`
    - `{:block :sports :sports [{:family "bike" :hours 210.3 :share 1.0} …]}`, the first three of `:sports`;
      `:share` is the hours against the first's, 0 when that has none
    - `{:block :peaks :peaks 34 :highest {:name … :near_name … :ele …}}` with a `:peaks` section, `:highest` when
      it has one
    - `{:block :tracks}` when `tracks?`
  - `(layout blocks)`: `{:scale s :blocks [… each with :rect [x y w h]]}`. Heights at scale 1: header 250 (306 with
    `:to`), totals 170 + 120 per row of two tiles, sports 100 per sport, peaks 120 (180 with `:highest`). All rects
    are as wide as the frame less the margins. Without a tracks block: `s` is what fills the height, at most
    `max-scale`, and the stack is centred. With one: `s` is at most 1 and leaves the tracks `min-tracks-height`; the
    tracks' rect runs from a gap under the stack to the bottom margin. Gaps scale with `s`.
- **`.clj-kondo/config.edn`:** `year-picture` into the pattern of the `pure` ns-group.

### Frontend
- **`src/cljs/coach/views/year/summary.cljs`** (new, about 170 lines; no function over 60):
  - `texts` (private): a block's strings from `t`, `ui/thousands`, `common/hours-text`, `axis-date`,
    `ui/peak-label`, `ui/family-by-id`. All texts exist: "Year in review", "So far, to {0}", "Time", "Sessions",
    "Active days", "Distance", "Elevation gain", "different peak(s) reached", "Highest".
  - `fit-text!` (private): draws a text at a size, smaller while it is wider than its room (the 60 % rule above).
  - one private draw function per block kind, each given the context, the block with its rect and the scale; the
    tracks block calls `year-tracks/draw!` with the family colours.
  - `draw!` `[node picture drawing]`: sets the canvas to `width` × `height`, paints the story's background (`--page`
    and the accent's glow from the top, as `.story` has it), then the blocks. It binds `charts/*tokens*` to the node
    itself, inside the function: it runs after the fonts' promise, where a binding around it is gone.
  - `picture-canvas` `[picture drawing label]`: `[:canvas.story-picture {:role "img" :aria-label label}]` with a
    `:replicant/on-render` hook that keeps `[picture language]` and the drawing on the node, and on a change loads
    the fonts, draws if that is still the newest, and stores the file in `(.-__file node)`.
  - `download!`, `share!`: take the file of `canvas.story-picture` (made first with `toBlob` when it is not there
    yet). `download!` clicks a temporary `a` with an object URL and `download`. `share!` calls
    `navigator.share #js {:files …}`; when the athlete closes the sheet (`AbortError`) nothing happens, any other
    failure downloads.
  - `can-share?` (private, a `delay`): `navigator.canShare` with an empty PNG file.
  - `summary-card` `[{:keys [tracks drawing drawing-error with-tracks?] :as d}]`: the canvas; with a `:tracks`
    section the switch "Show my tracks" (`button.story-switch`, `role="switch"`, built like
    `heatmap/peaks-switch`, `[:set-ui :year-picture-tracks <not on>]`) and under it the hint "The drawing shows
    where you start most often." (when switched on and the drawing failed: "Could not load: {0}"); the buttons
    "Save picture" (`[:year-picture-save]`) and, with `can-share?`, "Share picture" (`[:year-picture-share]`).
- **`src/cljs/coach/views/year.cljs`:** the last entry of `cards`,
  `{:id :summary :accent "blue" :shown? :totals :view summary/summary-card}`; `view` also takes `ui` and gives the
  card `:with-tracks? (:year-picture-tracks ui)`. The docstring of `cards` says the summary stays last (S7's card
  goes before it).
- **`src/cljs/coach/app.cljs`** (over 600 lines, three more): the require and the two actions,
  `:year-picture-save (fn [_] (summary/download!))` and `:year-picture-share (fn [_] (summary/share!))`.
- **`src/cljs/coach/views/metrics.cljs`:** `year-review`'s `:what` gets a last sentence: the last card puts the
  year on one picture to save or share, made in the browser, nothing is uploaded, and the GPS tracks are on it only
  when switched on. Its two translations get the new key.
- **`resources/public/css/app.css`** (grep for `.story-map` and `.map-switch`, don't read the file):
  `.story-picture` (9:16, as large as the card leaves room, a thin outline and rounded corners, so the picture's edge
  shows), `.story-switch` (the knob's rules of `.map-switch` get the new selector), a row for the buttons, and
  `pointer-events: auto` for the card's buttons, as its links have.
- **`src/cljc/coach/i18n_de.cljc`, `i18n_fr.cljc`:** "Save picture", "Share picture", "Show my tracks", "The drawing
  shows where you start most often." and the changed `:what`. "Share" alone exists and means a proportion
  ("Anteil"): don't use it for the button.

### Docs
- `docs/architecture.md`: `year-picture` (cljc), `views/` (year: summary), `year-tracks` (used by the picture too).
- `docs/conventions.md`, Peaks and maps: the new line named above.
- `README.md` (year in review: a bullet for the picture) and `docs/user-guide.html` (a sentence). Privacy table: not
  affected, say so. Say which pictures in `docs/img/` no longer match.

## Correctness
- No server code, route, query, migration or formula changes: `year_test`, `api_test` and all other existing tests
  pass unchanged, and check 2 (second definitions) is not affected. Say so in the summary.
- The sixteen earlier cards and the story's taps, swipes and keys are as before; the summary card is added after them.
- Every number on the picture is one the story's cards show for the same year, formatted by the same helpers.
- With the switch off the saved file holds no track; the switch is off after every start of the app.
- The canvas gets no map tile and no picture from another origin, so it can always be saved. Nothing is sent
  anywhere: no request is made by the card.
- `year-tracks/draw!` and the tracks card are not changed.

## Tests
`test/coach/year_picture_test.clj` (new, pure):
- `blocks-test`: a full answer with `tracks?` gives header, totals, sports, peaks, tracks in this order; `:to` only
  in a year in progress; tiles only for the totals that are there, in order, and never the load; the first three of
  five sports with `:share` 1.0 for the first and in proportion for the others; a single sport; a first sport without
  hours gives share 0; no peaks block without `:peaks`, no `:highest` without one; no tracks block when `tracks?` is
  false; nil without `:totals`.
- `layout-test`: for every combination (in progress or not, 2, 3 or 4 tiles, 1 to 3 sports, no peaks, peaks without
  and with a highest, tracks on and off): every rect lies inside the frame's margins; the blocks follow each other
  from top to bottom without touching; the scale is within its limits; with tracks their rect is at least
  `min-tracks-height` high and ends at the bottom margin; without, the space over the stack equals the space under
  it.
- `i18n_test` (existing) fails until the new texts have both translations. No existing test changes.

The picture itself is seen, not tested.

## Done when
1. `echo '{}' | .claude/hooks/test-on-stop.sh` passes; show the end of `target/claude-stop-hook.log`.
2. `make build` without warnings.
3. A made-up database on port 8090 by a scratchpad script as in S2 to S5 (not committed), with tracks, peaks and
   five sports in 2026, and a 2025 without peaks. Claude drives it in Chromium (Playwright, as before):
   - the summary card at 390 × 844, 360 × 640 and on a desktop, in the three languages, tracks off and on;
   - "Save picture" for 2026 in the three languages, off and on, and for 2025: `file` shows each PNG as
     1080 × 1920, and Claude shows the saved pictures themselves;
   - the left tap, a swipe and the arrow key leave the last card; the switch and the buttons don't move the story.
4. The user: saves the picture on the phone (home-screen app) and on a desktop, in two languages; shares it from
   the phone; switches the tracks on and off; finds the earlier cards as before.

Reviews: `/code-review medium` (nothing on the `high` list changes). `/simplify` only when `git diff main
--shortstat` is over 500 lines. Check 6: no new function over 60 lines; `app.cljs` grows by three lines.

Entries for Not yet checked on approval: each browser and phone the picture was not saved on (Firefox, Safari, the
other phone system); the share sheet where it was not tried; the picture on real data; anything of point 4 the user
did not see.

## Risks
- **The home-screen app on an iPhone opens the downloaded file in a viewer instead of saving it:** "Share picture"
  works there. If "Save picture" leaves the app stuck, write it into Execute notes and tell the user; don't hide the
  button by guessing the device.
- **The share sheet does not open in Safari:** something waits between the tap and `navigator.share`. Check that the
  file was there before the tap.
- **A wrong font in the saved file:** the draw ran before the fonts' promise; compare the picture with the card.
- **Light colours in the light theme:** a `css-var` call outside the `*tokens*` binding (see `draw!`).
- **The preview is small on a phone** (about 0.3 of the picture): it is a preview, judged by eye. Too small to make
  out: tell the user before changing the card's form.
- **Tracks of 520 px look cramped, or the other blocks too small with them:** change `min-tracks-height` and the
  heights by eye; the tests follow the constants.
- **German and French run wide** ("Dénivelé positif", a long peak name): `fit-text!` handles it; look at each block
  in the three languages.
- **Two draws cross** (the switch tapped twice quickly): the hook draws only for the newest key.

## Out of scope
- The athlete's name, the app's name, a logo, sport icons on the canvas, a legend for the tracks.
- Other sizes (square, landscape), a picture of any other card, copying to the clipboard, a title or text with the
  share.
- Any server change, a route, an upload, map tiles.
- Changing `ui/thousands`, `year-tracks/draw!` or the tracks card; the streak, biggest day, fitness or recovery
  numbers on the picture.
- Claude's review (S7), the speed step, the buffer step's findings. A release.

## Execute notes

The design held. Small differences:
- A block's texts are part of the picture (`:texts`), so the canvas is redrawn when the picture or the drawing changed;
  the language needs no key of its own.
- A tap before the file is there waits for the file being made, instead of calling `toBlob` itself: that could have
  saved the picture from before the switch, with the tracks on it.
- The canvas stands in a box, `.story-picture-box`: the box takes the room, the canvas keeps 9:16 inside it.
- From the review: while the tracks are switched on and still loading, the hint is "Loading…" and the buttons are off
  (the file would lack the tracks); a second tap on "Share picture" (`InvalidStateError`) saves nothing; no file when the
  browser can't make the PNG; the bars are thick lines, as Safari before 16 has no `roundRect`.
- The year is 200 px instead of the first 220: it touched the line over it.
- Second session (checks): `/simplify` gave a public `year-tracks/colours` (the map was in `fill!` and the summary),
  `year-picture/tiles-top`, `tile-row` and `sport-row` (the drawing had the heights as numbers of its own), `fit-text!`
  returning the width it drew (the peaks line read the context's font), `height-text` moved to `year/common`, and one
  CSS rule for a switch's knob, `[aria-checked="true"] > .map-switch::after`. Found in the browser: a font shrunk once by
  the measured ratio can still be a hair too wide, so a long highest peak lost its " m"; `fit-text!` now shrinks until it
  fits or reaches 60 %.
- `/code-review medium` (second session), 1 finding, fixed: "Share picture" tapped before the file was made shared
  after the tap's permission had passed, and Safari's NotAllowedError made it save instead. That error now does nothing
  when the share had to wait; the next tap shares.
- Tests seen to fail (the newer workflow, 2026-12-21): 17 rules broken one at a time in a running JVM, nothing changed
  on disk (`out/s06/mutate.clj`); each was caught. `blocks`: no load tile, a tile only for a total there, the date only
  in a year in progress, nil without totals, three sports, the share against the first and 0 when it has none, no peaks
  block without peaks, no highest without one, tracks only when asked for. `layout`: the tracks' least height, the
  largest scale, the centred stack, the gap, the tracks ending at the bottom margin, the blocks' width. `i18n_test`: a
  missing German "Save picture". The drawing (`summary.cljs`) has no tests: it was seen in Chromium.
