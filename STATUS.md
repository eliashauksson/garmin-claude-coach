# Status

Read this first after a break. Claude updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

## Current step

S3, map and peaks: planned and approved 2026-12-15, not built yet. The plan is `docs/plans/s03-plan.md` on the
branch `step/s03-map-peaks`. M1 (year in review) is in progress: `IMPLEMENTATION.md`, steps S1 to S8. S1 and S2 are done.

## Done

Everything up to v1.23.1 was built before the workflow: see `git log` and the `v*` releases.

- M1 drafted: the year in review as a story of cards, eight steps. Approved 2026-12-13.
- S1: the year's numbers, `/api/year/:year` (`coach.year`, `coach.year-data`), no interface yet. 311 tests. Approved 2026-12-13.
- S2: the year in review as a full-screen story, `#/year`, with its first seven cards (`views/year.cljs`), opened from
  More and, in December and January, from Today. 311 tests. Approved 2026-12-13.

## Not yet checked

- S1: the year's numbers on a real database; only made-up activities were used.
- S1, **to check before S3 is built**: the speed of `/api/year/:year` on a real database, because S3 to S5 add to it.
  With `make offline` running, a few times, for the current year and a full one:
  `curl -s -o /dev/null -w '%{time_total}\n' 127.0.0.1:8090/api/year/<year>`. If it stays over a second, make it
  faster before S3: `analysis/activities` reads much that the year does not need. Else it waits for the speed step.
- S2: the story on a real phone (safe areas of the home-screen app, swipe, the picker), and in Firefox; Claude drove it
  in Chromium only.
- S2: the Today row in January (it opens last year) and its end on 1 February.
- S2: the charts of Trends and Today in both themes on real data, after `charts/css-var` and the colour tokens in
  `app.css` changed. The token values are the same as before; the made-up data drew hardly any charts there.

Carried over from before the workflow:

- "Send to device" has not been tried against real Garmin and COROS accounts (COROS tool access and its answer format, Garmin's walking and strength types).
- The parser for Garmin's menstrual calendar has not seen a real response.
- The Today card's history over long ranges was checked with made-up data only.
- The shorter coach's note (v1.21.1) was not looked at on real output.
- The 3D map with snapped summits and the snapping progress line were not checked in a browser.

## Known limits

- Peaks: an elevation tile that fails to decode fails its whole square on every retry.
- A Garmin login lasts about 180 days, an estimate: Garmin does not say when it ends.

## Next action

An execute session (`claude --model opus`): "do S3".

## Open questions

- Year in review: the first COROS sync reaches back to 2015, the first Garmin sync only four weeks. With old COROS rides
  and the Garmin history not loaded, the year before looks recorded but is mostly missing, and the changes mislead. Also
  require a loaded Garmin history (`sync/history-complete?`)? Left as it is for now (user, 2026-12-13).
- May the prominence dataset be redistributed? Its licence is not stated; ask the author.
- Buffer step: `coach.peak-density` is pure but not in the `pure` ns-group of `.clj-kondo/config.edn`.
- Buffer step: source files over 600 lines are `heat.cljs`, `peaks.clj`, `api.clj`, `app.cljs`, `planner.clj`, `db.clj`, `garmin_mcp.clj` and `analysis.clj`. Functions over 60 lines that are more than a table of data or routes: `heat/map-2d`, `load/section`, `costs/settings-card`, `metrics/activity-metrics`, `planner/context`.
- Buffer step: the sport families exist three times (`overview/family`, `metrics/sport-family`, `ui/families`) and are
  not in Conventions' "Kept in step by hand". Can two go, or a test hold them together?
- `reports/` and `research_notes/` (the sources of cycle-science.md) are not in git: commit or ignore them?
