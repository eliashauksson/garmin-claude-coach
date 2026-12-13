# S1 plan: The year's numbers

Planned by: Opus 5.5 (in place of Fable), effort high, 2026-12-13
Approved by user: 2026-12-13

## Goal
`/api/year/:year` answers with a calendar year's numbers from the stored activities: totals with the year before,
sports, months, weekdays, streaks and biggest activities. No interface yet (S2). Step S1 in
[IMPLEMENTATION.md](../../IMPLEMENTATION.md).

Decided by the user:
- **Hours** are elapsed time (`duration_s`), as on the Today card. Trends' volume chart and the activity page use
  moving time, so their hours differ from the year's.
- **Active day:** any stored activity. **Streak weeks:** Monday weeks with an activity. Both are cut at the year's ends.
- **Check data:** a made-up database, not an athlete's.

## Conventions touched
- *Code:* pure namespace in the docstring and in the `pure` lint group; errors through `i18n/t`; tests pin today.
- *Athletes and the API:* no state, so nothing per athlete. The route is open to every athlete for their own data.
- *Interface:* data the device never measured is hidden, here judged over the year (new line, see Changes). One new
  error text in German and French.

## Approach
- `coach.year` is pure and takes rows as `overview/activity` makes them, plus `:climb_m`. So the sport family and
  "Garmin's load or ours" keep their one definition in `overview`. `coach.year` must not require `coach.overview`,
  which is glue; `coach.year-data` does the mapping.
- `coach.year-data` reads through `analysis/activities`. Dropped: a query of its own, which would define the join and
  the load columns a second time.
- One function, `totals`, makes the numbers of the year, of each sport, each month and each weekday.
- **Missing is not zero.** `km`, `climb_m` and `load` are left out when no activity in the group has a value above 0.
  `sessions`, `active_days` and `hours` are always there.
- **Absent sections.** A year without activities has none of the sections. `:previous` is left out when the year
  before has no activities in the span.
- "Biggest days" are single activities, because S2 opens the activity from the card.

### The answer
```
{:year 2026 :from "2026-01-01" :to "2026-12-13" :in_progress true :years [2026 2025]
 :totals   {:sessions :active_days :hours :km :climb_m :load :previous {the same six}}
 :sports   [{:family "run" + totals}]                                 most hours first
 :months   [{:month 1 + totals :families {"run" 12.5}}]               hours per family
 :weekdays [{:weekday 1 + totals :families {…}}]                      1 = Monday, always seven
 :streaks  {:days {:length :from :to} :weeks {:length :from :to}}
 :biggest  {:duration_s act :distance_m act :climb_m act :load act}}
```
`act` is `{:id :date :name :sport :family :duration_s :distance_m :climb_m :load}`. `months` runs from January to
the month of `:to`, with months without activity in between as 0 sessions and 0 hours.

## Changes
- **`src/clj/coach/year.clj`** (new, pure, about 130 lines; requires only `coach.season` and `java.time`):
  - `(span year today)` → `{:year :from :to :in_progress}`. `:to` is today in the current year, else 31 December.
  - `(span-before span)` → `{:from :to}`, both ends `.minusYears 1`: 29 February becomes 28 February, and a whole year
    stays whole.
  - `(totals acts)`: hours to one decimal, the rest to whole numbers, summed first and rounded last.
  - `(sports acts)`, `(months acts span)`, `(weekdays acts)`.
  - `(streaks acts span)`: the longest run of active days and of Monday weeks; on a tie the earliest. A week's dates
    are clipped to the span.
  - `(biggest acts)`: per measure the activity with the highest value above 0; on a tie the earliest start. A
    measure without a value is left out.
  - `(summary span acts acts-before)`: the sections above.
- **`src/clj/coach/year_data.clj`** (new, glue, about 35 lines):
  - `(years ds)`: the years with activities as integers, newest first.
  - `(summary ds year today)`: `year/summary` on both spans, plus `:years`.
- **`src/clj/coach/api/http.clj`:** `(year! s)` next to `iso-date!`: the integer for `[12]\d{3}`, else an ex-info
  "Not a year: {0}" (400 through `guarded`).
- **`src/clj/coach/api.clj`:** the route after `/overview`:
  `["/year/:year" {:get (guarded (fn [{:keys [path-params]}] (ok (year-data/summary ds (year! (:year path-params)) (season/today)))))}]`.
  `ok`, not `ok-tr`: there is no text by Claude in it.
- **`src/cljc/coach/i18n_de.cljc`, `i18n_fr.cljc`:** next to "Not a date: {0}": "Keine Jahreszahl: {0}",
  "Pas une année : {0}". Find the place with grep, don't read the files.
- **`.clj-kondo/config.edn`:** `year` in the `pure` pattern.
- **`docs/architecture.md`:** one entry for `year` and `year-data`. **`docs/conventions.md`**, Interface: in the year in
  review the server leaves out what that year has no data for, instead of `:has`.

## Correctness
- `overview.clj`, `analysis.clj` and `metrics.clj` do not change, nor does any stored value. No load or readiness
  formula is touched: check 2 is not affected.
- Conserved: the sessions of `sports`, of `months` and of `weekdays` each add up to those of `totals`.
- Hours, km and load are computed in `year/totals` and in `overview/totals` (private). A test holds them together.

## Tests
`test/coach/year_test.clj`:
- `span-test`: past year, current year, 31 December; 29 February 2028 against 28 February 2027; 2029 against leap year 2028.
- `totals-test`: values and rounding; two activities on a day are one active day; a distance of 0 and a missing climb
  leave the key out; the sums over sports, months and weekdays match.
- `agrees-with-overview-test`: the same rows through `overview/period` give the same hours, km, load and sessions.
- `previous-test`: in a year in progress an activity after the same date of the year before is not counted; no
  `:previous` without activities.
- `months-test`: a gap month is there with 0, months after today are not; hours per family.
- `streaks-test`: across the end of February and across a Sunday; not across 31 December (rows from both years,
  through `year-data`); the earliest of two equal streaks; the week dates are clipped.
- `biggest-test`: a tie goes to the earlier start; an activity without distance never wins; no `:climb_m` entry when
  nothing has climb.
- `year-data-test` on a temporary database: our load is used where Garmin has none; `years`; a year without activities
  has no sections.

`test/coach/api_test.clj`: `/api/year/2020` on a database without that year answers 200 with `:years` and no sections;
`/api/year/soon` answers 400.

Existing tests must not change.

## Done when
1. `echo '{}' | .claude/hooks/test-on-stop.sh` passes; show the end of `target/claude-stop-hook.log`.
2. `make build` without warnings (`src/cljc` changes).
3. `curl` on a made-up database shows every section for a full year and the current one. **Not with `make offline`:** the
   project's `data/coach.db` has no activities, and a start on an empty folder also starts the peaks worker, which
   downloads Switzerland. Instead a script in the scratchpad (not committed) makes a temporary database with
   `db/migrate!`, `db/upsert-activities!` and `db/upsert-metrics!`, and serves
   `(jetty/run-jetty (api/app ds) {:port 8090 :host "127.0.0.1"})`. Stop it afterwards.

| Date | Sport | Duration s | Distance m | Climb m | Garmin's load | Ours |
|---|---|---|---|---|---|---|
| 2025-01-01 | running | 3600 | 10000 | 100 | 80 | |
| 2025-03-31 | hiking | 18000 | 15000 | 1200 | 150 | |
| 2025-04-01 | running | 1800 | 5000 | | 40 | |
| 2025-12-31 | road_biking | 7200 | 60000 | 600 | | 110 |
| 2026-01-01 | running | 3600 | 12000 | 50 | 90 | |
| 2026-02-28 | strength_training | 2700 | 0 | | 30 | |
| 2026-03-01 | running | 5400 | 15000 | 200 | 120 | |
| 2026-03-02 | cycling | 10800 | 80000 | 900 | | 160 |

Expected, when run before 31 December 2026 (later, move all dates on by whole years and work the weekdays out again):

| | `/api/year/2025` | `/api/year/2026` |
|---|---|---|
| totals | 4 sessions, 4 days, 8.5 h, 90 km, 1900 m, load 380 | 4 sessions, 4 days, 6.3 h, 107 km, 1150 m, load 400 |
| previous | absent | 3 sessions, 3 days, 6.5 h, 30 km, 1300 m, load 270 |
| longest days | 2, from 2025-03-31 | 3, from 2026-02-28 |
| longest weeks | 1, 2025-01-01 to 2025-01-05 | 2, 2026-02-23 to 2026-03-08 |
| biggest | hike (duration, climb, load), ride (distance) | ride (all four) |

Reviews: `/code-review medium` (nothing on the `high` list changes). `/simplify` only above 500 changed lines. README,
user guide and pictures: not affected, nothing is visible yet.

## Risks
- **Elapsed time:** a watch left running makes that activity the "longest" and adds to the hours. Accepted with the
  choice of elapsed time. If it shows on real data, it is a decision for S2, not a filter here.
- **Speed:** `analysis/activities` parses the raw JSON of two years. If the answer takes over a second on a real
  database, say so in Execute notes and don't add a cache.
- **Rounding:** 6.25 h gives 6.3 because the rounding is `Math/round`, as in `overview`. `format` would round otherwise.

## Out of scope
- Any interface, and the entry points on Today and More (S2).
- Map, peaks, fitness, recovery, plan numbers (S3 to S5), and fields prepared for them.
- The three sport families (S8).
- A comparison with a year in which the athlete's history only begins is misleading. Goes into `STATUS.md` Open
  questions, to be decided at the start of S2.

## Execute notes

- Built 2026-12-13 as planned, in the same session as the plan (the user's choice), Opus 5.5.
- The expected numbers of "Done when" all came out as in the table.
- Not measured: the speed on a real database (Risks).
- Hours per family are rounded one by one, so a month's `:families` can differ from its `:hours` by 0.1 or so.
