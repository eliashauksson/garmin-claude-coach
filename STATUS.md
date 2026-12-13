# Status

Read this first after a break. Claude updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

## Current step

None. The development workflow is set up; no milestone is drafted.

## Done

Everything up to v1.23.1 was built before the workflow: see `git log` and the `v*` releases.

## Not yet checked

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

A plan session (`claude --model fable`, plan mode): decide M1 and draft its steps.

## Open questions

- May the prominence dataset be redistributed? Its licence is not stated; ask the author.
- Buffer step: `coach.peak-density` is pure but not in the `pure` ns-group of `.clj-kondo/config.edn`.
- Buffer step: source files over 600 lines are `heat.cljs`, `peaks.clj`, `api.clj`, `app.cljs`, `planner.clj`, `db.clj`, `garmin_mcp.clj` and `analysis.clj`. Functions over 60 lines that are more than a table of data or routes: `heat/map-2d`, `load/section`, `costs/settings-card`, `metrics/activity-metrics`, `planner/context`.
- `reports/` and `research_notes/` (the sources of cycle-science.md) are not in git: commit or ignore them?
