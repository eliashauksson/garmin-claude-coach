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
