# S5 plan: Recovery, plan and coach

Planned by: Fable, effort high, 2026-12-15
Approved by user: 2026-12-15

## Goal
Three new cards: **sleep** (average sleep, nights measured, sleep score, steps per day), **heart at rest** (average
resting heart rate and HRV, the lowest and highest month of each) and **plan and coach** (share of planned sessions
done; done, skipped, missed; average RPE; accepted adjustments; coach's notes). Two new sections in
`/api/year/:year`: `:recovery` and `:coach`. Step S5 in [IMPLEMENTATION.md](../../IMPLEMENTATION.md).

The year in review (`#/year`, M1) has thirteen cards from S1 to S4: what the athlete did and what it did to their
fitness. S5 adds the last two chapters of numbers before the picture (S6) and Claude's review (S7): how the body
recovered (sleep, resting heart rate, HRV, steps) and how the plan and the coach were used (planned sessions done,
skipped and missed, RPE, accepted adjustments, coach's notes). Everything is already stored, so the step only reads.

Decided by the user (2026-12-15):
- **Cycle data:** stays out. Nothing about the cycle is in `/api/year/:year`.
- **Pain reports:** out.
- **Cards:** three (sleep, heart at rest, plan and coach), not the two of the draft, so each has one headline number.
- **Year before:** a health number is compared with the same dates of the year before only when that span has at
  least half as many measured days as this one (and, as everywhere, only when the records begin before it).

Set by this plan (say so at the review if another value is wanted):
- **A measured day** is a number above 0: a night without data, or one stored as 0, is a gap, not a zero.
- **Lowest and highest month** (resting heart rate and HRV only): of the months with at least 10 measured days, the
  earlier month on a tie; left out when fewer than two months qualify. Labelled "Lowest month" and "Highest month",
  not "best" and "worst": the app doesn't judge them.
- **Steps:** the daily average; in a year in progress today is left out, as its steps are still being counted.
- **Sessions counted:** done, skipped and missed, as `plan/with-done` resolves them. Cancelled sessions and today's
  still open ones are not counted. The headline is done in percent of the three.
- **RPE:** `analysis/effective-rpe` (the app's, else the watch's), averaged over the year's activities that have one.
- **An accepted adjustment:** a proposal of kind "adjust" created in the span with at least one item accepted or
  edited. **A coach's note:** an `activity_debriefs` row with status "done" for an activity of the span.
- **No comparison with the year before for plan and coach:** the planner is younger than a year.
- **Colours:** `red` for the two recovery cards, `yellow` for plan and coach, the two palette colours not yet used.
- **`coach.year` is not split:** about 390 lines after this step, and S6 and S7 add nothing to it.

## Conventions touched
- *Interface:* the server leaves out every section and number the year has no data for, the page shows what is
  there, never `:has`; every shown metric has a metrics entry; inside `.story` the dark tokens; Swiss German and
  French texts. The entry "compares with the year before only when the records begin before it" gets a half
  sentence: health numbers also need the year before at least half as well measured (`year/recovery`).
- *Cycle tracking:* nothing of it enters the year in review.
- *Claude:* not touched. No request is made; notes and adjustments are only counted.
- *Code:* `coach.year` stays pure (no new require); lint; tests pin today.
- *Athletes and the API:* nothing new; the route stays as it is, read only.
- *Kept in step by hand:* shown metric ↔ metrics entry.

## Approach
- **Two sections, three cards.** `:recovery` holds one map per metric (`:sleep_s`, `:sleep_score`, `:steps`, `:rhr`,
  `:hrv`), each absent without a value. The sleep card is shown with `:sleep_s`, the heart card with `:rhr` or
  `:hrv`. Sleep score and steps are tiles of the sleep card. `:coach` is the third card.
- **Both are pure functions in `coach.year`** from plain rows, nil without data; `year-data/summary` does the
  queries and adds what is not nil, only in a year with activities (as the other sections).
- **Done, skipped, missed come from `plan/workouts`**, which runs `with-done`. It reads today from `plan/today`;
  the year's answer has its own `today`, so `plan/workouts` gets a fourth argument for it (the three-argument call
  stays and passes `(today)`). Dropped: calling `with-done` from `year-data` with its own two queries (a second copy
  of `plan/workouts`' SQL); relying on `plan/today` (two sources of today in one answer).
- **Counts that need no rule are SQL counts** in `year-data` (adjustments, notes). An adjustment's day is
  `substr(created_at, 1, 10)`, as `planner.clj` already takes it.
- **The coverage rule for the year before lives in `year/recovery`'s docstring**, with a pointer from Conventions.

## Changes

### Server
- **`src/clj/coach/year.clj`** (pure, 302 lines → about 390). A new part "Recovery, plan and coach":
  - `min-month-days` (10), private, with its reason as docstring.
  - `(recovery span days days-before)`: `days` are `{:date :sleep_s :sleep_score :rhr :hrv_avg :steps}` rows of the
    span, `days-before` those of the same dates of the year before (empty when not compared). Nil when no metric has
    a measured value, else only the metrics that have one:
    `{:sleep_s {:avg 26640.0 :days 340 :previous 25900.0} :sleep_score {:avg 78.2 :days 338}
    :steps {:avg 9512.0 :days 345} :rhr {:avg 48.3 :days 350 :previous 50.1 :lowest {:month 3 :avg 46.9}
    :highest {:month 8 :avg 51.2}} :hrv {…as :rhr…}}`.
    - `:avg`: the mean of the measured values (`measured?`), to one decimal; `:days`: how many.
    - `:steps`: when `(:in_progress span)`, the span's last day is left out.
    - `:previous`: the same mean over `days-before`, only when it has at least half as many measured days.
    - `:lowest`, `:highest` (`:rhr` and `:hrv` only): as set above.
  - `(coach span workouts acts counts)`: `workouts` as `plan/workouts` gives them for the span; `acts` the year's
    rows, now with `:rpe`; `counts` is `{:adjustments n :notes n}`. Nil when nothing is left, else
    `{:sessions {:done 40 :skipped 3 :missed 5 :share 83 :since "2026-09-07"} :rpe {:avg 5.4 :sessions 120}
    :adjustments 4 :notes 96}`.
    - `:sessions`: the counts by status (zeros kept), `:share` is done in whole percent of the three, `:since` the
      earliest date among them; left out when none is counted.
    - `:rpe`: left out without any; `:adjustments`, `:notes`: left out when 0.
  - Nothing else there changes.
- **`src/clj/coach/year_data.clj`** (100 → about 135; requires `coach.plan`):
  - `activities` also gives each row `:rpe (analysis/effective-rpe %)`.
  - `wellness` (private): `SELECT date, sleep_s, sleep_score, rhr, hrv_avg, steps FROM daily_wellness WHERE date
    BETWEEN ? AND ? ORDER BY date`.
  - `coach-counts` (private): `{:adjustments :notes}` from
    `SELECT count(*) FROM plan_proposals p WHERE p.kind = 'adjust' AND substr(p.created_at, 1, 10) BETWEEN ? AND ?
    AND EXISTS (SELECT 1 FROM proposal_items i WHERE i.proposal_id = p.id AND i.decision IN ('accepted', 'edited'))`
    and `SELECT count(*) FROM activity_debriefs d JOIN activities a ON a.id = d.activity_id WHERE d.status = 'done'
    AND a.date BETWEEN ? AND ?`.
  - `summary`: adds `:recovery (year/recovery span (wellness ds span) (if before (wellness ds before) []))` and
    `:coach (year/coach span (plan/workouts ds (:from span) (:to span) today) acts (coach-counts ds span))` next to
    the other sections. The docstring names them.
- **`src/clj/coach/plan.clj`:** `workouts` becomes `([ds from to] (workouts ds from to (today)))` and
  `([ds from to today] …)` with the body as it is. No caller changes.
- No change to `api.clj`, `analysis.clj`, `metrics.clj`, `overview.clj`, `db.clj`, `debrief.clj`, `planner.clj`.

### Frontend
- **`src/cljs/coach/views/year/recovery.cljs`** (new, about 80 lines): `sleep-card`, `heart-card`.
- **`src/cljs/coach/views/year/coach.cljs`** (new, about 50 lines): `coach-card`.
- **`src/cljs/coach/views/year/common.cljs`:** `whole-change` moves here from `fitness.cljs` (it gets a second user).
- **`src/cljs/coach/views/year.cljs`:** three entries in `cards` after `:zones`:
  `{:id :sleep :accent "red" :shown? (comp :sleep_s :recovery) :view recovery/sleep-card :info "sleep"}`,
  `{:id :heart :accent "red" :shown? (comp (some-fn :rhr :hrv) :recovery) :view recovery/heart-card :info "rhr"}`,
  `{:id :coach :accent "yellow" :shown? :coach :view coach/coach-card :info "year-recovery"}`.

| Card | Headline | Below |
|---|---|---|
| `sleep` | over "Average sleep"; `ui/hm` of `:sleep_s` ("7h 24m"); under "from {0} nights" (`:days`); change in whole minutes ("+12 min") with `:previous` | tiles: "Sleep score" (whole, change as a count), "Steps per day" (`ui/thousands`, change in percent by `change`), each only when there; `compared-hint` when any number has `:previous` |
| `heart` | over "Resting heart rate"; "48 bpm"; under "average of {0} days"; change ("−2 bpm") with `:previous`. Without `:rhr` the same from `:hrv` ("Overnight HRV", "62 ms") | a `.story-list` for resting heart rate: "Lowest month" and "Highest month", each the month's name (`ui/months`) and its value; a second list "Overnight HRV": the average with its change, then the same two lines (not repeated when HRV is the headline); `compared-hint` when any number has `:previous` |
| `coach` | with `:sessions`: "83 %", under "of {0} planned sessions done" (the three added up). Without: the words "Your coach" | tiles "Done", "Skipped", "Missed"; a `.story-list`: "Average RPE" (one decimal, meta "from {0} sessions"), "Plan adjustments accepted", "Coach's notes", each only when there; with `:sessions` the hint "Planned sessions from {0} on." (`:since`) |

- **`src/cljs/coach/views/metrics.cljs`:** a new entry `year-recovery` ("Year in review: recovery, plan and coach")
  after `year-fitness`, `:src :app`. `:what`: the three cards. `:how`: averages are over the days measured, a night
  without data is left out; steps leave out today; a month needs 10 measured days to be named lowest or highest; a
  planned session is done when an activity of its kind was recorded that day or it was marked done, skipped when
  marked so, missed when its day passed, and cancelled or today's open sessions aren't counted; RPE is the app's,
  else the watch's; an adjustment counts when at least one of its changes was accepted. `:read`: compared with the
  same dates of the year before only when that year has at least half as many measured days; resting heart rate
  and HRV are only to be compared with your own. `:see ["sleep" "rhr" "hrv" "year-review" "year-fitness"]`. The
  entries `sleep`, `rhr`, `hrv`, `year-review` and `year-fitness` get "year-recovery" in `:see`. No existing text
  changes.
- **`resources/public/css/app.css`** (grep for `.story.pink`, don't read the file): `.story.red` and
  `.story.yellow`, and only what the new lists need.
- **`src/cljc/coach/i18n_de.cljc`, `i18n_fr.cljc`:** about 25 new texts. Grep before adding: "Sleep score",
  "Resting heart rate", "Overnight HRV", "Coach's notes", "Done", "{0} sessions" exist.

### Docs
- `docs/architecture.md`: `year` and `year-data` (the two sections and their inputs), `views/` (recovery, coach).
- `docs/conventions.md`: the half sentence named under Conventions touched.
- `README.md` and `docs/user-guide.html`: the three cards. Privacy table: not affected, say so. Say which pictures
  in `docs/img/` no longer match.

## Correctness
- No formula changes: `metrics`, `analysis`, `epoc`, `load-model` and the readiness code are not touched, so check 2
  (second definitions) is not affected. Say so in the summary.
- `plan/with-done` is not changed and not copied: for any dates, `plan/workouts ds from to` answers as before
  (`plan_test` passes unchanged), and the year's counts are counts of its statuses.
- A gap never lowers an average: adding days without values to `recovery`'s input changes nothing in its answer.
- Nothing about the cycle, pain, notes' texts or feedback notes is in the answer: counts and averages only.
- The year without activities still has no sections; `api_test`'s `year-test` and the existing assertions of
  `year-data-test` pass unchanged. No migration, no write, no request to Claude.

## Tests
`test/coach/year_test.clj`, pure except the last:
- `recovery-test`: averages over measured days only (nil and 0 are gaps, `:days` counts the rest); a metric without
  any value is absent, and the answer is nil without all; steps leave out the last day of a year in progress and
  not of a past year; a month of two nights is neither lowest nor highest though its average is the extreme; the
  earlier month wins a tie; no `:lowest`/`:highest` with one qualifying month; `:previous` at exactly half the
  days, absent one day below, absent with no `days-before`.
- `coach-test`: made-up weeks resolved by `plan/with-done` with today pinned: done by an activity of the kind, done
  by hand, skipped, missed, today's open one not counted; `:share` and `:since`; no `:sessions` when none is
  counted; the RPE average and its count; zero adjustments and notes left out; nil when nothing is left.
- `year-data-test`, extended: `db/upsert-wellness!` rows in 2026 (with a gap) and 2025; planned workouts by
  `plan/add-workout!` (one matched by ride 4 or 5 through a session of kind `:ride`, one set to skipped, one missed,
  one cancelled, one on the pinned today), `analysis/save-feedback!` an RPE; adjust proposals and their items by
  SQL with `created_at` set (`create-proposal!` stamps the real now): one accepted in 2026, one only rejected, one
  accepted in 2025; debrief rows by SQL, one "done" and one "failed". The 2026 answer has `:recovery` and `:coach`
  with the expected numbers; the session on the pinned today is not counted (it would be "missed" by the real
  date); 2024 has neither section.
- `i18n_test` (existing) fails until every new text has both translations. No other existing test changes.

## Done when
1. `echo '{}' | .claude/hooks/test-on-stop.sh` passes; show the end of `target/claude-stop-hook.log`.
2. `make build` without warnings.
3. A made-up database on port 8090 by a scratchpad script as in S2 to S4 (not committed): the S4 data, plus daily
   health rows from mid-2025 to today with one month of two nights, one month without any and a 2025 too thin to
   compare for HRV; planned sessions from September 2026 with all three outcomes; RPE on some activities; three
   adjustments (two accepted); coach's notes. Show:
   - `curl -s 127.0.0.1:8090/api/year/2026 | jq '.recovery, .coach'`, and the same for 2025 (no `previous`, no
     `coach`) and 2024 (neither)
   - `curl -s -o /dev/null -w '%{time_total} s, %{size_download} bytes\n' 127.0.0.1:8090/api/year/2026`
4. Claude drives it in Chromium (Playwright, as in S3 and S4) at 390 × 844 and on a desktop, in the three
   languages, and shows the pictures of the three cards. Then the user looks:
   - the three cards for 2026 and what 2025 shows; each fits a phone without scrolling in English
   - red and yellow as chapter colours; the "?" opens the card's entry
   - the thirteen earlier cards are as before; tap, swipe and keys work on the new ones

Reviews: `/code-review medium` (nothing on the `high` list changes). `/simplify` only when `git diff main
--shortstat` is over 500 lines. Check 6: no new function over 60 lines; no source file over 600 lines is lengthened.

Entries for Not yet checked on approval: the three cards on real data (the averages against Trends, the sessions
against the Plan page, the notes and adjustments against Settings' Claude tab); the cards on a real phone and in
Firefox; anything of point 4 the user did not see.

## Risks
- **The year before is thin in another way than the rule sees** (many days, but all in two months): the change is
  shown and misleads a little. Not handled; write it into `STATUS.md` Open questions if the made-up data shows it.
- **An adjustment made around midnight on 31 December** lands in the other year: `created_at` is UTC. Not handled.
- **Red reads as a warning on the sleep card:** judged by eye in point 4; purple is the fallback.
- **The heart card is too tall for a phone** with both lists: drop the HRV average's own line into the list's
  label; judged by eye.
- **`plan/workouts` over a whole year is slow** (it parses every session's blocks): shown by point 3; over 300 ms
  on the made-up data, write it into Execute notes for the speed step.
- **An athlete with steps but no sleep** (watch off at night) sees no steps: accepted, steps are a tile of the
  sleep card.

## Out of scope
- Cycle data, pain reports, the texts of notes or feedback.
- Body Battery, stress, readiness, breathing, SpO2, weight; monthly charts; deviations (long, short, hard, easy).
- Changes to `with-done`, `analysis`, `metrics` or any formula; a new route; a migration.
- A comparison with the year before for plan and coach; a link from a card to Trends or the Plan page.
- The three copies of the sport families (S8); the picture and Claude's review (S6, S7). A release.

## Execute notes
The design held. Differences from the plan:
- `year/coach` takes no `span`: `plan/workouts` is already asked for the span's dates only, so it would be unused.
- `year/hours` now uses the new `round1`, the same calculation, instead of a second copy of the rounding.
- The coach card's three tiles stand in one row (`.story-tiles.three`): in two columns "Missed" stood alone below.
- The hint "Planned sessions from {0} on" has no full stop: French months end in one ("7 sept.").
- Singular texts added for 1 night, 1 day and 1 session.
- From the review: no lowest and highest month when all months have the same average; and `app/api!` drops the year's
  loaded answer after every write, not only after a peak visit (one line of `app.cljs`, not in the plan), as the coach
  card else kept its old counts after a session was skipped or an adjustment accepted.

Measured on the made-up database (689 activities, 517 health days, 59 planned sessions): `/api/year/2026` took 0.07 to
0.11 s, 13 KB, so `plan/workouts` over a whole year is no concern. The heart card fits 390 × 844 and 360 × 640 without
scrolling in the three languages.
