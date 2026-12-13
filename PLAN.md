# Plan

The decided architecture. A plan session changes this file when a decision is made. How the parts work today is in
[docs/architecture.md](docs/architecture.md).

## Decision log

Decisions up to v1.23.1 were made before this workflow and are collected here from the project's earlier documents.
Newest last. A decision that is replaced stays, with a note.

| Date | Decision | Why |
|---|---|---|
| 2026-10-29 | Runs on the athlete's own machine, SQLite, bound to 127.0.0.1 | Health data stays private |
| 2026-10-29 | Clojure backend, ClojureScript + Replicant frontend | One language, `.cljc` shared by both sides |
| 2026-10-29 | Garmin through a local MCP server (Taxuspt/garmin_mcp) behind the `DataSource` protocol | The API is unofficial and can break; the source can be swapped |
| 2026-10-29 | Claude proposes, the athlete accepts or rejects | The athlete stays responsible for the plan |
| 2026-10-29 | Nothing is ever written to Garmin. *Replaced 2026-11-22* | |
| 2026-11 | COROS as a second, activity-only source, through its official MCP server | Rides the watch never saw |
| 2026-11-04 | The app can run on an always-on server, reached through Tailscale | Syncs and works on the phone with the laptop off |
| 2026-11-04 | Readiness, and on 2026-11-05 training load, rebuilt from raw data and fitted to Garmin's | Values for mornings and rides Garmin has none for |
| 2026-11-21 | One app serves all athletes of a server | Memory of a small server |
| 2026-11-22 | The one write: a planned workout, on the athlete's "Send to device" | Workouts on the watch, still nothing automatic |
| 2026-11-22 | Peaks come from a published prominence dataset, no height calculation of our own | Own code was slow and no better |
| 2026-11-23 | Cycle tracking is opt-in and never periodizes by phase | The evidence does not support it (cycle-science.md) |
| 2026-11-25 | Summit positions are moved to the top of Mapterhorn's terrain, at most 150 m | The dataset is often tens of metres off, so climbed peaks were missed |
| 2026-11-26 | Metrics the device never measures are hidden | Empty cards say nothing |
| 2026-12-13 | Development follows `development-workflow.md`: planned and built in separate sessions, its records public without personal data | Small, reviewed steps |

## Reasoning

- **Everything is cached locally**, raw JSON included, so a broken connector or a new formula costs no data.
- **Pure code and glue are separate namespaces.** Formulas are tested without a database; lint guards the border.
- **One place talks to Claude**, so cost, limits and delivery (instant or half-price batch) apply to every task.

## Milestones

A milestone is something usable when done, with a "done when" that can be checked. It ends with a buffer step and a
tag (`m1`, `m2`, …). Releases to athletes keep their own `v*` tags.

- **Baseline:** v1.23.1 and the documentation after it, built before this workflow.
- **M1:** not decided. A plan session drafts it.

## Risks

- Garmin's API is unofficial: it can change or lock a login out. The cache, the `DataSource` border and the sync's error
  kinds limit the damage.
- The licence of the prominence dataset is not stated; its author has to be asked.
- Map tiles, Overpass, Nominatim and Mapterhorn are free services with usage limits.
- Claude's prices and models change: `costs/prices` and the defaults in `ai-settings` need to follow.
