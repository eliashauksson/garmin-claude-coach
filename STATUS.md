# Status

Read this first after a break. Claude updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

## Current step

S2, the story and its first cards: planned and approved 2026-12-13, not built yet. The plan is
`docs/plans/s02-plan.md` on the branch `step/s02-year-story`. M1 (year in review) is in progress: `IMPLEMENTATION.md`,
steps S1 to S8. S1 is done.

## Done

Everything up to v1.23.1 was built before the workflow: see `git log` and the `v*` releases.

- M1 drafted: the year in review as a story of cards, eight steps. Approved 2026-12-13.
- S1: the year's numbers, `/api/year/:year` (`coach.year`, `coach.year-data`), no interface yet. 311 tests. Approved 2026-12-13.

## Not yet checked

- S1: the year's numbers and the speed of `/api/year/:year` on a real database; only made-up activities were used.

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

An execute session (`claude --model opus`): "do S2".

## Open questions

- S2, at its start: a comparison with a year in which the athlete's history only begins is misleading. Leave `:previous`
  out then, or say so on the card?
- S2: hours per family are rounded one by one, so a month's stacked bar can differ from its `:hours` by 0.1 or so.
- May the prominence dataset be redistributed? Its licence is not stated; ask the author.
- Buffer step: `coach.peak-density` is pure but not in the `pure` ns-group of `.clj-kondo/config.edn`.
- Buffer step: source files over 600 lines are `heat.cljs`, `peaks.clj`, `api.clj`, `app.cljs`, `planner.clj`, `db.clj`, `garmin_mcp.clj` and `analysis.clj`. Functions over 60 lines that are more than a table of data or routes: `heat/map-2d`, `load/section`, `costs/settings-card`, `metrics/activity-metrics`, `planner/context`.
- Buffer step: the sport families exist three times (`overview/family`, `metrics/sport-family`, `ui/families`) and are
  not in Conventions' "Kept in step by hand". Can two go, or a test hold them together?
- `reports/` and `research_notes/` (the sources of cycle-science.md) are not in git: commit or ignore them?
