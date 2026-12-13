# History

The full record of every step, newest at the end, never rewritten. The format is in `development-workflow.md`, section 9.
What was built before the workflow (up to v1.23.1) is in `git log` and the `v*` releases.

- S1 (the year's numbers): approved 2026-12-13. 311 tests (302 before), passing with `make test`. A new read-only route; no
  change to existing behaviour, config or the database.
  - **Built:** `coach.year` (pure): span, totals, sports, months, weekdays, streaks, biggest activities. `coach.year-data`:
    its DB glue. Route `/api/year/:year`, `year!` in `coach.api.http`. Plan: `docs/plans/s01-plan.md`.
  - **Decided** (user): hours are elapsed time, as on Today; any activity makes a day active; streak weeks are Monday weeks,
    cut at the year's ends; checked on made-up data.
  - **Found:** the app counts hours in two ways, elapsed on Today and moving on Trends and the activity page. The project's
    own `data/coach.db` has no activities, so the check used a temporary database and not `make offline`.
  - **Reviews:** `/code-review medium`, 0 findings. `/simplify` skipped, 439 changed lines.
  - **Runs:** `curl` on the made-up database for a full year, the current one, one without data and a bad year; the numbers
    matched the plan's table. The answer was also looked at in Firefox.
  - Models: plan Opus/high (in place of Fable), execute Opus/high, advisor off; both in one session
  - Review rounds before approval: 1
  - Plan changes during execute: none
  - Fixes needed after merge (filled in later):
  - Not checked: the numbers and the speed on a real database.
- S2 (the story and its first cards): approved 2026-12-13. 311 tests (311 before; `year-data-test` extended), passing with
  `make test`. A new page and one changed rule in `/api/year/:year`; no change to config or the database.
  - **Built:** `views/year.cljs`: the page `#/year?y=…&c=<card>`, a full-screen story with a progress bar, taps, swipes,
    arrow keys, Escape and a year picker. Cards: opening, totals, sports, months, weekdays, biggest days, streaks, kept as
    data in `cards`. Rows on More and, in December and January, on Today. `charts/*tokens*`, `ui/family-by-id`, the action
    `:replace-hash`, the metrics entry `year-review`. Plan: `docs/plans/s02-plan.md`.
  - **Decided** (user): the name in three languages; the card in the URL and the story as one history entry; dark in both
    themes with a colour per chapter; a 0.2 s fade, none with reduced motion; months and weekdays as two cards; no
    comparison when the records begin inside the year before. That rule stays as it is although COROS rides can hide a
    Garmin history that was never loaded (Open questions).
  - **Found:** a `var()` token is worked out where it is defined, so a part of the page with its own base tokens needs the
    derived ones again. They are now in one rule, `:root, .story`; all 72 tokens have the same values as before in both
    themes.
  - **Reviews:** `/code-review medium`, 4 findings, 3 fixed (a new card kept the scroll position, the picker kept the
    focus, the picker vanished while a year loaded or failed), 1 left to Open questions. `/simplify` ran (541 changed lines
    without the plan): one query, a copied animation and a copied token list removed. The advisor was asked twice.
  - **Runs:** the story driven in Chromium with Playwright on a made-up database: taps, swipes, keys, back, reload, the
    picker, a year with one activity and one with none, three languages at three sizes, the light theme, reduced motion.
    The user looked at the same database.
  - Models: plan Fable/high, execute Opus/high, advisor fable
  - Review rounds before approval: 1
  - Plan changes during execute: none in design; `recorded-before?` replaced by the years already loaded, the derived
    tokens in one shared rule instead of set again on `.story`
  - Fixes needed after merge (filled in later):
  - Not checked: real data and its speed, a real phone, Firefox, the Today row in January and on 1 February, the charts of
    Trends and Today on real data.
