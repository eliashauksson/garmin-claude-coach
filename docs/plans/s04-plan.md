# S4 plan: Fitness and records

Planned by: Fable, effort high, 2026-12-15
Approved by user: 2026-12-15

## Goal
Four new cards in the story: **fitness** (peak CTL, the year's CTL as a line, start and end, the hardest week),
**cycling power** (FTP estimate with its change, the year's best power for five durations, each with its ride),
**running** (VO2 max with its change, Garmin's four race predictions with their change) and **zones** (the share of
heart-rate time in Z1 and Z2, the split over Z1 to Z5). `views/year.cljs` is split into a folder by chapter.
Step S4 in [IMPLEMENTATION.md](../../IMPLEMENTATION.md).

The year in review (`#/year`, M1) has nine cards from S1 to S3: totals, sports, rhythm, biggest days, streaks, tracks
and peaks. S4 adds the chapter "fitness and records": what the training did to the athlete, not only how much there
was. All of it is already stored (CTL from TSS, the eFTP history, Garmin's VO2 max and race predictions, best power
and heart-rate zones per activity), so the step only reads. `views/year.cljs` (375 lines) would pass 600 lines around
S5, so this step also splits the cards from the story, as `STATUS.md` asks.

Decided by the user (2026-12-15):
- **Records:** only what is stored: best cycling power and the race predictions. Garmin's personal records are not
  synced and stay out.
- **Cards:** four (fitness, cycling power, running, zones), not the three of the draft, so each has one headline
  number. Without a power meter there is no power card, without running data no running card.
- **Hardest week:** the Monday week (cut at the year's ends, as the streak weeks) with the most TSS, shown with its
  hours and sessions on the fitness card.
- **Zones headline:** the share of the time in Z1 and Z2, in percent.
- **Year before:** peak fitness ("+5"), each best power ("+12 W") and the Z1-Z2 share ("+4 points") are compared
  with the same dates of the year before, under the totals card's rule (left out when the records begin inside the
  year before). FTP, VO2 max and the predictions show their own change from the year's start to its end.
- **FTP:** the app's estimate only (`thresholds` rows with source "estimate"), labelled "FTP (estimate)".
- **Durations:** five: 5 s, 1 min, 5 min, 20 min, 1 h (`metrics/peak-durations`).
- **File split:** a folder by chapter, as `views/dashboard/`.
- **Checking:** made-up data, as in S2 and S3. Real data goes into Not yet checked.

## Conventions touched
- *Interface:* the server leaves out every section and number the year has no data for, the page shows what is
  there, never `:has`; every shown metric has a metrics entry; inside `.story` the dark tokens, a chart reads its
  colours from its own node; segments of the zone bar touch; Swiss German and French texts.
- *Code:* `coach.year` stays pure (it may require `coach.metrics`, also pure); lint; tests pin today.
- *Athletes and the API:* nothing new; both routes stay as they are, read only.
- *Kept in step by hand:* shown metric ↔ metrics entry. Sport families: the row's `:family` from `overview/family`,
  no new copy.

## Approach
- **Four sections in `/api/year/:year`**, one per card: `:fitness`, `:power`, `:running`, `:zones`. Each is made by a
  pure function in `coach.year` from plain rows and is nil without data; `year-data/summary` does the queries and
  adds what is not nil, only in a year with activities. No new route: the answer grows by the CTL line (one number
  per day, about 7 KB before gzip).
- **One rule for "start and end"** (FTP and VO2 max), a private `start-end` in `coach.year`: the end is the value in
  force on the span's last day (the last row on or before it). The start is the value in force on the span's first
  day; with none, the first row inside the span, and `:since` is its date. The start is left out when it is the same
  row as the end (nothing changed, or the only value of the year). This is not `analysis/thresholds-at`, which falls
  back to a later row.
- **CTL through `analysis/pmc`**, asked once from the earlier span's start to the span's end. It starts at the first
  activity, so a year the records begin in has no start value.
- **Best power uses `metrics/best-curve`** for the value, so the number is the power curve's; the year only finds
  the ride that holds it (the earliest on a tie). `metrics.clj` is not changed. Dropped: giving `best-curve` an
  `:id` (it would change a formula namespace for one caller).
- **Only measured VO2 max**: the query leaves out `carried_forward` rows, and the number is shown only when a
  measurement lies inside the span.
- **Race predictions are the first and the last row inside the span.** They exist only since the app syncs, so the
  card says from when to when.
- **The cards move into `views/year/`**, the story stays in `views/year.cljs`. The move changes no behaviour and is
  its own commit, before the new cards, so the review can tell the two apart.
- **The "?" of the story follows the card:** a card may name its metrics entry (`:info`), else it is "year-review".

## Changes

### Server
- **`src/clj/coach/year.clj`** (pure, 203 lines → about 330; requires `coach.metrics`). New, each with a docstring
  that states its rule:
  - `(fitness span before pmc acts)`: `pmc` are `{:date :ctl}` rows that cover the span (and `before`, when given)
    as far as they exist. Nil when no day of the span has a CTL above 0, else
    `{:end 55.0 :start 41.2 :peak {:value 63.1 :date "…"} :series [["2026-01-01" 41.2] …]
    :hardest_week {:from :to :tss :hours :sessions} :previous {:peak 58.0}}`.
    - `:start`: the CTL of the span's first day, left out when the rows begin later. `:end`: of its last day.
    - `:peak`: the highest, the earlier day on a tie. `:series`: one pair per day of the span.
    - `:previous`: the highest CTL within `before`; only when `before` is given.
    - `:hardest_week`: activities grouped by `season/monday`, the week with the highest TSS sum (rounded), the
      earlier on a tie; `:from` and `:to` clipped to the span as in `streaks`; hours as `hours` counts them. Left
      out when no activity has TSS.
  - `(power span acts acts-before eftp)`: the rides are the activities of family "bike" with `:power`
    (`{seconds watts}`, number keys). Nil without any, else `{:bests […] :ftp {…}}`.
    - `:bests`: for each of `m/peak-durations` some ride has: `{:s 1200 :watts 287.0 :id :name :sport :date
      :previous 275.0}`, watts from `m/best-curve`, the ride the earliest (date, start) with that value;
      `:previous` is the same duration's best of the bike rides in `acts-before`, left out without one.
    - `:ftp`: `start-end` over `eftp` (`{:date :value}`): `{:end 251.0 :start 230.0 :since "…"}`; left out when no
      row is in force at the span's end.
  - `(running span vo2 predictions)`: `vo2` are measured rows `{:date :value}` up to the span's end; `predictions`
    are the rows `{:date :t5k :t10k :thalf :tmar}` inside the span, oldest first. Nil without both, else
    - `:vo2max`: `start-end`, only when a measurement lies inside the span.
    - `:predictions {:end {:date … :t5k …} :start {…}}`: the last and the first row that hold a time, without
      their nils; `:start` only when it is another row.
  - `(zones acts acts-before)`: sums `:zones_s` over the activities that have it, Z1 to Z5 only (the time below
    Z1 is left out, as in `overview/zones`). Nil when the sum is 0, else
    `{:seconds [z1 … z5] :low_share 81 :activities n :previous {:low_share 77}}`; `:low_share` is Z1 + Z2 in whole
    percent of Z1 to Z5; `:previous` only when `acts-before` has zone time.
  - `summary` and everything else there is unchanged.
- **`src/clj/coach/year_data.clj`** (71 → about 115):
  - `activities` also gives each row `:tss` and `:power` (the row's `[:peaks :power]` with its keys parsed to
    numbers, nil without). `:zones_s` is already there through `overview/activity`.
  - three private queries: `eftp` (`SELECT valid_from AS date, value FROM thresholds WHERE sport = 'bike' AND kind
    = 'ftp' AND source = 'estimate' AND valid_from <= ? ORDER BY valid_from`), `vo2` (`… FROM vo2max WHERE sport =
    'running' AND carried_forward = 0 AND date <= ? ORDER BY date`), `predictions` (`SELECT date, t5k, t10k, thalf,
    tmar FROM race_predictions WHERE date BETWEEN ? AND ? ORDER BY date`).
  - `summary`: binds the span's activities and those before once, and adds the four sections where they are not
    nil, next to `:tracks` and `:peaks`: `(analysis/pmc ds (:from (or before span)) (:to span))` for `fitness`.
    The docstring names them.
- No change to `api.clj`, `analysis.clj`, `metrics.clj`, `overview.clj`, `db.clj`.

### Frontend
First commit, the move (no behaviour change; `git diff --color-moved` shows only moved lines and new `ns` forms):
- **`src/cljs/coach/views/year.cljs`** (375 → about 190): keeps "Which year, which card", the `cards` list, the
  story (`story-hook`, the picker, `view`) and `today-card`. `app.cljs` and `today.cljs` keep their requires.
- **`src/cljs/coach/views/year/common.cljs`** (new, ns `coach.views.year.common`, about 75 lines): `change`,
  `count-change`, `hours-text`, `sessions-text`, `dates-text`, `headline`, `tile`, `compared-hint`,
  `family-legend`, now public.
- **`src/cljs/coach/views/year/activities.cljs`** (new, about 200 lines): `hours-chart`, `most-hours`, `measures`
  and the nine cards of S1 to S3, the cards public.

Second commit, the new cards:
- **`src/cljs/coach/views/year/fitness.cljs`** (new, about 150 lines, no function over 60): the four cards below.
  A private `signed-time` ("−0:40", "+1:05" from seconds, through `ui/hms`).
- **`views/year.cljs`:** four entries in `cards` after `:peaks`, accent "pink", each with `:info`; the tools show
  `(ui/info (:info card "year-review"))`.

| Card | Shown when | Headline | Below | `:info` |
|---|---|---|---|---|
| `fitness` | `:fitness` | over "Peak fitness (CTL)"; the peak, rounded; under: its date, and the change from `:previous` as a count | the line of `:series` (`c/echart`, `c/line` with `c/area-wash`, colour "--pink", y from 0, the peak as a dot, no tooltip, nothing reacts); tiles labelled with the span's first and last date (`:start`, `:end`); a row "Hardest week": its dates, "{0} TSS", hours and sessions; `compared-hint` with `:previous` | "ctl" |
| `power` | `:power` | with `:ftp`: over "FTP (estimate)", "251 W", under "+21 W since {date}" when there is a `:start` that differs; without `:ftp`: the word "Best power" | a list "Best power": one `a.story-line` per best to `#/activities/<id>`: the duration ("5 s", "1 min", "5 min", "20 min", "1 h"), the ride's date, the watts, and "+12 W" with `:previous`; `compared-hint` when any best has one | "ftp" |
| `running` | `:running` | with `:vo2max`: over "VO₂ max (running)", the value in whole numbers as Garmin shows it, under the change "since {date}"; without: the word "Race predictions" | a list "Garmin's race predictions": per leg of `race/leg-key`, named by `race/leg-short`, the last time (`ui/hms`) and its change (`signed-time`); with `:start` the hint "From {0} to {1}." | "vo2max" |
| `zones` | `:zones` | "81 %", under "of your heart-rate time in zones 1 and 2", and the change in points with `:previous` | the bar and legend of Today's zones card (`.zone-bar`, `.zone-legend`, `training/zone-colors`): hours and percent per zone; the hint "From {0} activities with heart rate."; `compared-hint` with `:previous` | "zones-28d" |

- **`src/cljs/coach/views/metrics.cljs`:** a new entry `year-fitness` ("Year in review: fitness, power and zones")
  after `year-review`, `:src :app`. `:what`: the four cards. `:how`: the hardest week is the Monday week with the
  most TSS; best power is over the year's bike rides; the FTP is the app's estimate; VO2 max counts only days
  Garmin measured it; a value "at the start" is the one in force on 1 January, else the first of the year; the zone
  share is Z1 + Z2 of the time in Z1 to Z5. `:read`: what is compared with the same dates of the year before and
  what with the year's own start. `:see ["ctl" "tss" "ftp" "power-curve" "vo2max" "race-predictions" "zones-28d"
  "year-review"]`. The entries `ctl`, `ftp`, `vo2max`, `zones-28d` and `year-review` get "year-fitness" in `:see`,
  `ftp` also "power-curve" and `vo2max` also "race-predictions". No existing text changes.
- **`resources/public/css/app.css`** (grep for the story block, don't read the file), about 5 lines:
  `.story.pink { --story-accent: var(--pink); }` and what the zone legend and the list lines need inside a card.
- **`src/cljc/coach/i18n_de.cljc`, `i18n_fr.cljc`:** about 30 new texts. Grep before adding: "Fitness (CTL)",
  "Time in heart-rate zones", "Race predictions", "VO₂ max (running)", "Half", "Marathon" and "{0} sessions" exist.

### Docs
- `docs/architecture.md`: `year` and `year-data` (the four sections and their inputs), `views/` (the folder
  `views/year/`: common, activities, fitness; `cards` and `:info` in `views/year.cljs`).
- `docs/conventions.md`: no new entry. The start-and-end rule lives in `start-end`'s docstring; the Interface entry
  on the year in review already covers the sections.
- `README.md` and `docs/user-guide.html`: the four cards. Privacy table: not affected, say so. Say which pictures
  in `docs/img/` no longer match.
- On approval of the step, `STATUS.md`: the Open question on splitting `views/year.cljs` goes; the entries below
  come into Not yet checked.

## Correctness
- No formula changes: `metrics`, `analysis`, `epoc`, `load-model` and the readiness code are not touched, so check 2
  (second definitions) is not affected. Say so in the summary.
- The year's best power for a duration equals `m/best-curve` over the same rides (a test holds it).
- The peak CTL, its date and the line equal `analysis/pmc`'s rows for those days: by hand on the made-up data, the
  fitness card's end value equals the Fitness tile on Trends for the current year.
- A carried-forward VO2 max row never counts as a measurement; a Garmin FTP row never enters the estimate's history.
- The split changes nothing seen: the nine cards, their order, the URLs (`#/year?y=…&c=…`), keys, swipes and the
  Today row are as before. The progress bar has up to thirteen segments.
- The year without activities still has no sections; `api_test`'s `year-test` passes unchanged. No migration, no
  write.

## Tests
`test/coach/year_test.clj`, all pure except the last:
- `fitness-test`: the peak and its date, the earlier day on a tie; `:start` is the first day's CTL and is absent
  when the rows begin inside the year; `:end` is the last day's (a year in progress ends today); `:series` holds
  only the span's days; `:previous` is the peak of the same dates of the year before (a higher CTL after them is
  not counted) and absent without `before`; nil when every CTL is 0.
- `hardest-week-test`: the week with the most TSS wins, the earlier on a tie; the week of 1 January 2026 (a
  Thursday) runs from 2026-01-01 to 2026-01-04; an activity without TSS adds hours and a session but no TSS;
  absent when none has TSS.
- `power-test`: each duration names the ride that holds its best (two rides share the five); a run with power
  counts nowhere; a duration no ride has is left out; a tie goes to the earlier ride; `:previous` comes from the
  rides before and is absent without them; the watts equal `m/best-curve` over the same rides; nil without bike
  power. FTP: in force on 1 January; the year begins without one, so the first row of the year with `:since`; one
  row only gives no `:start`; no row up to the span's end gives no `:ftp`.
- `running-test`: only earlier measurements give no `:vo2max`; the start is the last measurement before the year;
  predictions take the first and last row with a time; one row gives no `:start`; nil without both.
- `zones-test`: the time below Z1 is not counted; `:low_share`; `:activities`; `:previous`; nil when no activity
  has zones.
- `year-data-test`, extended: metrics rows get `:tss`, `:peaks` with power and `:hr_zones_s`; `db/add-threshold!`
  an estimate and a Garmin FTP; `db/upsert-vo2max!` a measured and a carried-forward row;
  `db/upsert-race-predictions!` two rows. The 2026 answer has the four sections with the expected numbers (the
  Garmin FTP and the carried row are not in them); 2025 has none of the four.
- `i18n_test` (existing) fails until every new text has both translations. No other existing test changes.

## Done when
1. `echo '{}' | .claude/hooks/test-on-stop.sh` passes; show the end of `target/claude-stop-hook.log`.
2. `make build` without warnings.
3. A made-up database on port 8090 by a scratchpad script as in S2 and S3 (not committed): activities from mid-2024
   to today in at least four families, with TSS and heart-rate zones; bike rides with power in 2025 and 2026 and a
   run with power; estimate FTP rows in 2025 and 2026 and one Garmin FTP; VO2 max rows over both years, most carried
   forward; race predictions from October 2026 on. Show:
   - `curl -s 127.0.0.1:8090/api/year/2026 | jq '.fitness | del(.series), .power, .running, .zones'`, and the same
     for 2025 (no `previous`: the records begin in 2024) and 2024 (no `fitness.start`)
   - `curl -s 127.0.0.1:8090/api/year/2026 | jq '.fitness.series | length'`: the days of the span
   - `curl -s -o /dev/null -w '%{time_total} s, %{size_download} bytes\n' 127.0.0.1:8090/api/year/2026`
4. Claude drives it in Chromium (Playwright, as in S3) at 390 × 844 and on a desktop, in the three languages, and
   shows the pictures of the four cards. Then the user looks:
   - the four cards for 2026 (changes against 2025) and 2025 (none); each fits a phone without scrolling in English
   - a best-power line opens its ride, "back" returns to the card; the "?" opens the card's own metrics entry
   - the fitness card's end value equals Trends' Fitness tile; the line has its dot at the peak
   - the nine earlier cards are as before; tap, swipe and keys work on the new ones; 2024 shows only what it has

Reviews: `/code-review medium` (nothing on the `high` list changes). `/simplify` when `git diff main --shortstat`
is over 500 lines, which the move alone will reach: run it on the second commit's diff. Check 6: no new function
over 60 lines; no source file over 600 lines is lengthened.

Entries for Not yet checked on approval: the four cards on real data (CTL against Trends, best power against the
power curve, the FTP and VO2 max dates, the predictions' first date); the cards on a real phone and in Firefox;
anything of point 4 the user did not see.

## Risks
- **The move breaks a require or a private name:** `make build` without warnings and the Playwright run of the nine
  old cards catch it. Keep the move free of edits.
- **The fitness card is too tall for a phone** (headline, chart, two tiles, a row, a hint): use a lower chart
  class, or drop the hint's line break; judged by eye in point 4.
- **The pink of the chart is the light theme's:** a `css-var` call outside the `*tokens*` binding; read colours
  inside `option-fn`.
- **`overview/family` and `metrics/sport-family` differ on rare sport keys**, so the year's bike rides could differ
  from the power curve's: not handled; if a made-up key shows it, write it into Execute notes (the families are
  S8's).
- **A CTL of a year right after the records begin is low for its first weeks** (it starts at 0): the start value is
  left out only when there is none. Not handled further; the metrics entry for CTL says it is calculated from the
  first activity.
- **`year-data/summary` gets slower** by `pmc` (one query over all activities): shown by point 3; over 300 ms on
  the made-up data, write it into Execute notes for the speed step.

## Out of scope
- Garmin's personal records, running power, pace records, the cycling VO2 max estimate, W/kg, the endurance score.
- Changes to `metrics.clj`, `analysis.clj`, `overview.clj` or any formula; a new route; a migration.
- A tooltip or anything that reacts inside the chart; a link from a card to Trends.
- The three copies of the sport families (S8), splitting `coach.year` (S5's plan decides, at about 330 lines).
- Recovery, plan and coach cards, the picture, Claude's review (S5 to S7). A release.

## Execute notes

- The branch was rebased: `main` had one newer commit, `STATUS.md` only.
- `:since` is always sent with a `:start`. When the value was in force on the span's first day it is that day, because
  the cards say "since 1 Jan" in that case too.
- `year-data-test`: 2025 does have sections, because the `:previous` values of 2026 need its data. The year without any of
  the four is 2024 (an activity without metrics).
- Two small changes to code the plan calls unchanged, to avoid copies: `streaks` shares the cutting of a week at the
  year's ends with the hardest week (`week-dates`), and `visits-in` became `in-span`.
- From `/simplify`: the zone bar and legend are one component for Trends and the story (`ui/zone-split`, taken from
  `dashboard/training`), `dur-label` moved from `load` to `ui`, and `headline` takes a `:change`.
- The label "Best power" over the list is left out when the headline already says it (no FTP).
- "From {0} to {1}" has no full stop: French months end in one.
- The CSS rule for the list lines went from `a.story-line` to `.story-list .story-line`, so lines without a link are
  spaced the same.
- The risk about the sport families was real (found by the review): Garmin's e-bike keys (and a key like
  "cyclocross") are "bike" for `overview/family` but not for `metrics/sport-family`, so an e-bike ride could hold the year's best power while the power curve and the FTP on
  the same card leave it out. `power` now takes its rides by `metrics/sport-family`, against the plan's "the row's
  `:family`". The other cards still count those rides as bike. Making the rules one stays with S8.
- Made-up data (465 activities, 2.5 years): `/api/year/2026` takes about 0.1 s and 13 KB.
