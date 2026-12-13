# S2 plan: The story and its first cards

Planned by: Fable, effort high, 2026-12-13
Approved by user: 2026-12-13

## Goal
The page `#/year`: the athlete's year as a full-screen story of seven cards (opening, totals, sports, months,
weekdays, biggest days, streaks), with a progress bar, tap, swipe, arrow keys, Escape and a year picker. Entries on
More and, from 1 December to 31 January, on Today. Step S2 in [IMPLEMENTATION.md](../../IMPLEMENTATION.md).

Decided by the user:
- **Name:** "Year in review", German "Jahresrückblick", French "Rétrospective de l'année".
- **Card in the URL:** `#/year?y=2026&c=months`. The whole story is one history entry: reload keeps the card, back
  leaves the story, and back from an opened activity returns to the biggest-days card.
- **Look:** its own dark ground in both themes, a colour per chapter: totals and sports blue, rhythm (months,
  weekdays) purple, biggest days and streaks amber.
- **Motion:** the new card fades in (0.2 s, CSS only), not at all with `prefers-reduced-motion`. Cards never advance
  by themselves.
- **Months and weekdays** are two cards.
- **Today:** a slim row under today's session card. December: this year. January: the year before.
- **Year before:** `:previous` is left out when the athlete's records begin inside the compared span.
- **Checking:** on a desktop and in its phone mode, first with a made-up database, then with the user's own data
  folder. The real phone is checked after the next release.

## Conventions touched
- *Interface:* the story shows a card per section the server sends and never uses `:has`. English is the key, with
  Swiss German and French. Every shown metric has an entry in `views/metrics.cljs`. Stacked bars through
  `charts/stacked`, no table toggle.
- *Code:* lint (line length, sorted requires, no local named `t`).
- *Kept in step by hand:* shown metric ↔ metrics entry. Sport families: `ui/families` is used, no new copy.
- New, written by this step: the two rules under "Docs" below.

## Approach
- **One namespace, `views/year.cljs`.** `app.cljs` (767 lines) gets six lines: the require, the route, the URL, one
  action and two entries in `view`.
- **The cards are data.** `cards` is a vector of `{:id :accent :shown? :view}`. The story shows those whose
  `:shown?` holds for the answer, in order. S3 to S7 add entries.
- **Navigation is three real buttons** (`.story-prev`, `.story-next`, `.story-close`) with ordinary actions. Keys and
  swipes click these buttons, so "next" has one definition and the listeners need no state. Previous and next cover
  the left 30 % and right 70 % of the screen under the card. The card ignores the pointer except for its links.
- **No history entries inside the story.** Previous, next and the year picker call a new action `:replace-hash`
  (`location.replace`), which still fires `hashchange`. Close is the existing `:back`. Links to an activity or to
  Metrics are plain links and do push.
- **Dark in both themes.** The dark token block of `app.css` also applies to `.story`. ECharts reads tokens from the
  root element today, so `charts/css-var` reads them from the chart's own node while its option is built
  (`*tokens*`). Dropped: setting `data-theme` on the root while the story is open (a side effect on the whole page)
  and hand-drawn bars (the rule says `charts/stacked`).
- **Charts are not interactive** in the story (tooltip off, series silent): a tap always means previous or next.
- Dropped: the card's index in the URL. The id stays right when a year has fewer cards and when later steps add some.

## Changes

### Server
- **`src/clj/coach/year_data.clj`:** `(recorded-before? ds date)`: whether any activity is older than `date`
  (`SELECT 1 FROM activities WHERE date < ? LIMIT 1`). `summary` passes `[]` as the year before unless
  `(recorded-before? ds (:from (year/span-before span)))`. The rule goes into `summary`'s docstring.
  `coach.year` does not change.

### Frontend
- **`src/cljs/coach/app.cljs`** (only these):
  - require `[coach.views.year :as year]`
  - `parse-route`: `"year" {:page :year :params params}`
  - `urls`: `:year [(year/url route)]`
  - `actions`: `:replace-hash (fn [[h]] (.replace js/location h))`
  - `view`: `:year` joins the pages under `:more`, and `:year (year/view s)` in the page `case`
- **`src/cljs/coach/charts.cljs`:**
  - `(def ^:dynamic *tokens* nil)`: the element `css-var` reads from, else the root. Its docstring holds the rule.
  - `echart` builds the option as `(binding [*tokens* node] (clj->js (option-fn)))`, so lazy sequences are realised
    inside the binding.
- **`src/cljs/coach/ui.cljs`:** `(family-by-id id)`, moved from the private `fam` of
  `views/dashboard/training.cljs`, which now calls it.
- **`src/cljs/coach/views/more.cljs`:** `row` becomes public. A row "Year in review" after Peaks: `#/year`, icon
  `:nav-calendar`, accent `--pink`, tint `--chip-ski-bg`.
- **`src/cljs/coach/views/today.cljs`:** `(year/today-card today)` after `week/today-card`.
- **`src/cljs/coach/views/metrics.cljs`:** one entry `year-review` in the group `training`, `:src :app`: what the
  year's numbers are, how they are counted (hours are start to stop as on Today, an active day has an activity, a
  streak week is Monday to Sunday with an activity, load is Garmin's or the app's estimate) and how to read the
  change (the same dates of the year before, left out when the records begin inside them).
- **`src/cljs/coach/views/year.cljs`** (new, about 320 lines, no function over 60):
  - `(default-year today)`: this year, in January the year before.
  - `(year-of route)`: `?y=` when it matches `[12]\d{3}`, else `default-year`. `(url route)`: `/api/year/<year>`.
  - `(hash-for year card-id)`: `#/year?y=…`, with `&c=…` when there is a card id.
  - `(change now before)`: the whole percent, nil when `before` is missing or 0. Shown as "+12 %".
  - `(hours-chart key rows labels)`: `c/echart`, class `h230`, `c/base` on a category axis from 0, tooltip off; one
    `c/bars` series per family of `ui/families` that occurs, `:stack "hours"`, `:silent true`, through
    `(c/stacked 5 …)`. Used by months and weekdays. The keys of `:families` arrive as keywords (`:run`).
  - The seven card functions, each `[d]` → hiccup (table below), and `cards`.
  - `(story-hook hook)`, the `:replicant/on-render` of the story's root. On mount: a `keydown` listener on `window`
    (ArrowRight clicks `.story-next`, ArrowLeft `.story-prev`, Escape `.story-close`; ignored when the target is
    the `select`), and `touchstart`/`touchend` on the node (at least 48 px sideways and 1.5 times more than
    vertical: left is next, right is previous). On unmount: the window listener is removed. No Space key: a focused
    button already takes it.
  - `(view s)`: the root `div.story` (constant key, the class of the card's chapter colour), the top bar (one
    progress segment per shown card, the year as a `select` whose option values are `(hash-for y nil)` with
    `:on {:change [[:replace-hash :event/target-value]]}` or as text when there is one year, `(ui/info
    "year-review")`, the close button), the two zones (no previous on the first card, no next on the last) and the
    card, keyed by year and id so it is mounted anew and its charts are disposed. Also: loading, "Could not load:
    {0}", and for a year without activities "No activities in {0}." with the picker.
  - `(today-card today)`: from 1 December to 31 January a `more/row` to `(hash-for (default-year today) nil)`,
    "Your {0} in review".

| Card | Shown when | Colour | Headline | Below |
|---|---|---|---|---|
| `opening` | `:totals` | blue | the year | "Year in review"; in progress "So far, to {date}"; how to move |
| `totals` | `:totals` | blue | hours | sessions, active days, km, climb, load: each when present, each with its change when there is `:previous`; then "Compared with {year}." or "Compared with the same dates of {year}." |
| `sports` | `:sports` | blue | the first family, its share of the hours | a row per family: icon, name, hours, sessions, km, and a bar as long as its hours in the family's colour |
| `months` | `:months` | purple | the month with the most hours, and those hours | `hours-chart` per month, legend of the families |
| `weekdays` | `:weekdays` | purple | the weekday with the most hours | `hours-chart` Monday to Sunday, "{0} h in {1} sessions" |
| `biggest` | `:biggest` not empty | amber | "Biggest days" | a row per activity, linked to `#/activities/<id>`: the measures it won (Longest, Farthest, Most climb, Highest load) with their values, name, date. An activity that won several is one row |
| `streaks` | `:streaks` | amber | "{0} days in a row" | its dates; "{0} weeks in a row" and its dates |

  Totals come from `:hours`; the stacks are drawn from `:families`. A difference of 0.1 h between the two cannot be
  seen, so that open question closes. Singular texts as elsewhere: `(if (= 1 n) (t "1 day in a row") (t "{0} days in
  a row" n))`. Server weekday 1 to 7 is `ui/long-weekdays` index `(mod weekday 7)`.

- **`resources/public/css/app.css`** (find the places with grep, don't read the file):
  - The dark block's selector becomes `:root[data-theme="dark"], .story`.
  - `.story` sets again the family tokens that the light block defines with `var()`: `--fam-run`, `--fam-bike`,
    `--fam-hike`, `--fam-ski`, `--fam-strength`. A token defined with `var()` on the root is worked out there and
    would keep the light theme's colour inside the story.
  - A block at the end, about 45 lines: `.story` (fixed, `inset: 0`, `z-index: 1300` above the tab bar and the
    modal, padding of the four `env(safe-area-inset-*)`, `touch-action: pan-y`, a glow of `--story-accent` at the
    top on `var(--page)`); `.story.blue`, `.purple`, `.amber` set `--story-accent`; the top bar, the progress
    segments, the two zones, `.story-card` (at most 460 × 820 px and centred on a desktop, the whole screen on a
    phone, `pointer-events: none` except links, `animation: story-in .2s`), the headline (`clamp(56px, 18vw, 96px)`,
    800, in the accent), tiles and rows.
  - `@media (prefers-reduced-motion: reduce) { .story-card { animation: none; } }`
  - `main.loading:has(.story) { opacity: 1; }`: with an opacity `main` would hold the story under the tab bar.
- **`src/cljc/coach/i18n_de.cljc`, `i18n_fr.cljc`:** every new text, about 45. Grep for a key before adding it
  ("Close", "Could not load: {0}" exist). Swiss German with "du" and "ss", Swiss French with "tu".

### Docs
- `docs/architecture.md`: `views/year` in the views line; `*tokens*` in the charts entry.
- `docs/conventions.md`, Interface: (1) inside the year story colours are the dark tokens: charts read them from
  their own node, see `charts/*tokens*`; (2) a comparison with the year before is left out when the records begin
  inside it, see `year-data/summary`.
- `README.md` and `docs/user-guide.html`: the feature and its two entries. Privacy table: not affected, nothing
  leaves the machine. Say which pictures in `docs/img/` no longer match (the More tab, if it is pictured).
- On approval, `STATUS.md`: delete the two S2 open questions (`:previous`, hours per family).

## Correctness
- `coach.year`, `overview`, `analysis`, `metrics` and every formula stay as they are: check 2 is not affected.
- No migration and no write: the build can run on a real data folder.
- Existing charts must look as before: outside `.story` a chart's node inherits the root's tokens, so `css-var`
  returns the same values. Look at Trends and Today in both themes once.
- The story never adds a history entry by itself: after any number of cards and year changes, one "back" leaves it.

## Tests
- `test/coach/year_test.clj`, `year-data-test`: its activities begin on 2025-12-13, so under the new rule 2026 loses
  `:previous`. Add one activity on 2024-06-01. Then: 2026 has `:previous` with 1 session (records begin before
  2025); 2025 has none although 2024 has an activity (records begin inside 2024); `:years` is `[2026 2025 2024]`;
  the year without sections becomes 2023.
- `i18n_test` (existing) fails until every new text has both translations.
- No other existing test changes. The frontend has no tests: what is seen is listed under "Done when".

## Done when
1. `echo '{}' | .claude/hooks/test-on-stop.sh` passes; show the end of `target/claude-stop-hook.log`.
2. `make build` without warnings.
3. A made-up database on port 8090, by a scratchpad script as in S1 (`db/migrate!`, `db/upsert-activities!`,
   `(jetty/run-jetty (api/app ds) {:port 8090 :host "127.0.0.1"})`, not committed): one activity on 2024-06-01,
   about 150 generated activities in 2025 and in 2026 up to today, in at least four families, some without distance
   or climb. Show: `curl -s 127.0.0.1:8090/api/year/2026 | jq '.totals | has("previous")'` is `true`, and `false`
   for 2025.
4. The user looks, on a desktop and in its phone mode:
   - all seven cards for 2026 and 2025; the progress bar; tap left and right; arrow keys; swipe (phone mode)
   - Escape and × lead back to where the story was opened; one "back" leaves it after several cards
   - reload stays on the card; a biggest day opens its activity and "back" returns to that card
   - the year picker starts the other year at its opening card; 2025 shows no changes, 2026 does
   - 2024 (one activity) and `#/year?y=2019` (none)
   - the light and the dark theme look the same; German and French fit; no fade with reduced motion
   - the More row, and the Today row (visible now, in December)
5. The user's own data: installed app quit, `COACH_DATA_DIR=<its data folder> make offline`, two years tapped
   through. Show `time curl -s -o /dev/null 127.0.0.1:8090/api/year/<year>`. This closes S1's entry in Not yet
   checked; over a second is written into Execute notes, without adding a cache.

Reviews: `/code-review medium` (nothing on the `high` list changes). `/simplify` when the diff is over 500 lines,
which the dictionaries make likely.

Entries for Not yet checked on approval: the story on a real phone (safe areas of the home-screen app, swipe, the
picker); the Today row in January (last year) and its end on 1 February; anything of point 4 the user did not see.

## Risks
- **A swipe that is also a tap:** if a browser sends a click after a sideways swipe, the story moves two cards. Then
  ignore a click that follows a swipe within 300 ms, in `story-hook`.
- **A chart drawn before its card has a size:** `echart` already resizes through its `ResizeObserver`. If the first
  draw is empty in a browser, write it into Execute notes.
- **Chart colours in the light theme** are the main reason for `*tokens*`: if a story chart shows light-theme text
  or family colours, a `css-var` call runs outside the binding (a formatter called later) or a `var()` token is
  not set again on `.story`.
- **`year.cljs` grows over 600 lines:** not expected. If it does, stop and say so; S3 will add to it.
- **`:back` with no history** (the story opened by a typed address) goes to Today, as everywhere in the app.

## Out of scope
- Cards that advance by themselves, slides, closing by swiping down.
- Map, peaks, fitness, recovery and plan cards, Claude's review, saving a picture (S3 to S7).
- The three copies of the sport families (S8). `ui/family-by-id` only moves one existing function.
- More than the six lines in `app.cljs`. Frontend tests.
- A release, and putting the build on the server.

## Execute notes

Built to the plan's design. Where it differs, or the plan left it open:
- Text headlines (sport, month, weekday, "Biggest days", streaks) have a smaller size than number headlines
  (`.story-head.word`): at the planned size "Donnerstag" or "Randonnée/marche" does not fit a phone.
- Their first letter is a capital by CSS, as French months are lower case in the dictionary.
- The legend of the families is also under the weekdays headline, as its bars use the same colours.
- The weekday's line reads "63 h · 32 sessions", so one session needs no third text.
- Arrow keys with Alt, Ctrl, Shift or Meta are left to the browser (Alt and left is its "back").
- A card higher than the screen (a phone held sideways) scrolls inside the story.
- Checked in Chromium with Playwright on the made-up database, before the user looked: taps, swipes by touch events
  (one card each, no extra click), keys, reload, back, the picker, 2024 and 2019, chart colours in the light theme,
  the three languages at 390, 360 and 740 px wide, reduced motion.
- `recorded-before?` is not a function of its own: `summary` already loads the years, and "a year older than the year
  before" is the same rule without another query (`/simplify`).
- The tokens made with `var()` moved into one `:root, .story` rule instead of a second copy on `.story` (`/simplify`).
- From `/code-review`: a new card starts scrolled to its top, the picker gives up the focus after a choice, and it stays
  when another year loads or fails.
- `/code-review` also found a case the rule for `:previous` does not cover: the first COROS sync reaches back to 2015, the
  first Garmin sync only four weeks. With old COROS rides and the Garmin history not loaded, the year before looks
  recorded but is mostly missing. Not changed, as the rule was the user's decision.
