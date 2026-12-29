# Development

## Requirements
- Clojure CLI and Java 21
- Node 18 or newer, for the ClojureScript build
- `uv`/`uvx`, which runs the Garmin MCP server

The page makes no outside requests except for map tiles: OpenStreetMap, OpenFreeMap (the route builder's map), the other grounds you choose on the
Map tab (`extra-grounds` in `heat.cljs`), Esri satellite imagery and Mapterhorn terrain for the 3D map, an activity's flyover
and the route builder
(`npm install` copies the font, Leaflet's CSS, MapLibre and mediabunny into `resources/public/`). The server talks to Garmin, COROS
and Claude (once a day also for the list of its models); for the peaks to GitHub (dataset blocks), Overpass (names; also those of places near repeated climbs and routes, by itself after a sync), Nominatim (place search) and
Mapterhorn (elevation tiles, also for the straight parts of a planned route); for the route builder once to GitHub (the program BRouter,
refused unless its checksum matches) and to brouter.de (the roads of a 5° square: its size first, the file once the athlete agreed), never with a route; and, in the installed app only, to GitHub for the update check.

## Setup
```sh
npm install
npm run release                       # builds resources/public/js/main.js
make run                              # http://127.0.0.1:8081/
```
The Dashboard then shows a **Getting started** checklist until everything is set up:
1. **Connect Garmin**: log in with your Garmin email and password (and the code, with two-step
   verification) in Settings › General. In a terminal: `clojure -M -m coach.auth login`.
2. **First sync**: loads the last 4 weeks (starts by itself after logging in).
3. **Claude**: paste your API key in Settings › General. It's saved in
   `~/.config/coach/anthropic-key`, readable only by you; `ANTHROPIC_API_KEY` works too.
4. **Load full history**: everything before the first sync, then the per-second data of each
   activity (an hour or two, in the background; resumes after a restart). It stops where Garmin
   has nothing older. In a terminal: `clojure -M -m coach.sync history`.
5. **Athlete information** on the Athlete page (under More), then the **season plan** (Plan › Season).

## Run
| Command | What it does |
|---|---|
| `make run` (or `make start`) | Dashboard on http://127.0.0.1:8081/ (8080 is the installed app's); syncs on start and every 2 h (06–22 h) |
| `make offline` | Dashboard on port 8090, no syncing |
| `make watch` | Rebuilds the frontend on every change (reload the page) |
| `make build` | Release build of the frontend |
| `make sync` | Incremental sync, like the Sync now button |
| `make status` | Row counts and sync progress |
| `make test` | Runs the tests; one namespace: `clojure -M:test -n coach.plan-test` |
| `make lint` | clj-kondo over src and test (keep it at 0 warnings); `make hooks` switches on the git hooks: no commits on `main`, and this lint when Clojure files are staged |
| `make app` | Builds the installable `target/garmin-coach.jar` (frontend included). |
| `make backup` / `make backups` | Makes a backup / lists them |
| `make restore FILE=…` | Restores a backup (dashboard stopped) |

The data is in `data/`; `COACH_DATA_DIR=… make run` uses another folder, e.g. the installed app's
(`~/.local/share/garmin-coach/data`). Only one app runs on a data folder at a time (a lock file
in it): quit the installed app first.

Single sync steps: `clojure -M -m coach.sync <step>`, where the step is `intraday [days]`,
`history` (everything before the first sync), `thresholds` (LTHR, threshold pace, FTP, HR zones),
`overview` (training status, predictions, endurance, sleep need) or `metrics` (recomputes TSS and
the other metrics). `clojure -M -m coach.auth` shows the Garmin login countdown.

Run before and after a change to these parts. The first two compare with Garmin's own values; the third shows what snapping
does to an athlete's bags and the names, and writes nothing.

| Command | For changes to |
|---|---|
| `clojure -M -m coach.load-model compare` | `epoc`, `load-model` |
| `clojure -M -m coach.readiness-estimate compare` | `readiness-score`, `readiness-estimate` |
| `clojure -M:dev -m snap-check <coach.db> <square>` | the snapping and matching of summits |

## How it works
**Data.** Every sync stores activities, daily health and per-second activity data in
`data/coach.db` (SQLite), with the raw source JSON kept on every row. Garmin keeps intraday detail
only about 4 months, so each sync saves every day in that window not stored yet; saved days are
kept for good. Training status, race predictions and endurance score are only available for today,
so each sync stores that day's, and their trends fill in over time.

**Planning.** The planner reads `training-principles.md` (the general method; the sections for
sports the app can't plan yet are left out) and the athlete
document (the athlete, goal race and season outline, edited with Claude on the Athlete page).
Claude drafts the season plan to race day; the coach then keeps the next two weeks planned. Rule
checks in code guard every plan.

**Personal data stays local.** Only the general principles are in git. The athlete document, plans
and all Garmin data live in `data/`, which git ignores. Personal values (heart-rate thresholds,
limits, race date and goal time) are read from the athlete document, never hard-coded.

**Languages.** English, German (Swiss Standard German) and French (as written in Switzerland). The
language is a server setting, so the coach's signals and warnings follow it. Texts Claude writes are
translated once when they come back and stored, so switching is instant. To save cost, the
Translations task can be set to translate into the selected language only; switching then takes
about a minute.

**Claude costs.** Settings › Claude & API costs lists every request with its tokens and cost
(at list prices), per day, task and model. Per task you choose the model, the effort and, for plans
and adjustments, the delivery:
- **Batch when automatic** (default): requests nobody waits for, like proposals after a sync, go
  through the half-price Batches API (answers usually within an hour); your own clicks stay instant.
- **Always batch** / **Always instant**.

The model is a line (Fable, Opus, Sonnet or Haiku), and the app uses the newest model of each by itself. Once a day it looks at
Anthropic's model list; a newer model is taken over after it has answered a small made-up test request correctly. If the API rejects a
request on it later, the app sends that request once more on the model before and goes back if that one answers. After a rejected
batch request it sends the new model the test request again (at most once a day) and goes back if it fails. Settings says when a
line changed. The app only knows the prices of the models it was released with:
until the next app update, a newer model's cost is an estimate from the price of the one before (marked "≈", as is every sum
with one in it), also for the spending limits. Costs already logged stay as they are. An answer that was cut off is logged as
failed, with its cost. The state is in `claude-models.edn` in the app folder.

**Claude Max credit.** The API tells neither the plan nor the credit left, so the main athlete switches it on (`claude-credit.edn` in the
app folder). While all athletes together spent less than $90 in the last 31 days, tasks without a choice of their own use the better
models of `ai-settings/credit-defaults`. 31 days because the billing day isn't known and no billing month is longer.

The namespaces and the data flow are described in [architecture.md](architecture.md), the rules of the
code in [conventions.md](conventions.md). The first specification is [coach-dashboard-spec.md](../coach-dashboard-spec.md).

### The animations' globe
The land, borders and names on the globe of the animation One way are `resources/public/world.json`, made from Natural Earth's
1:50 m countries (public domain). Making it again needs three npm packages the app doesn't use, so do it in an empty folder:
```
curl -fO https://raw.githubusercontent.com/nvkelso/natural-earth-vector/v5.1.2/geojson/ne_50m_admin_0_countries.geojson
npm install topojson-server topojson-client topojson-simplify
node <this repository>/dev/world_data.mjs ne_50m_admin_0_countries.geojson <this repository>/resources/public/world.json
```

## How it is developed
In small steps with Claude Code. Each is planned and approved first, built with its tests, reviewed by OpenAI's Codex and by a
subagent that sees only the plan and the change, and merged only after approval. The rules are in
[CLAUDE.md](../CLAUDE.md) and `.claude/skills/`. Where things stand is in [STATUS.md](../STATUS.md), the
decisions are in [PLAN.md](../PLAN.md).

## Making a release
Releases are separate from the workflow's milestone tags (`m1`, `m2`, …), which publish nothing.
First run the full smoke test on the code to be released (the skill `smoke-test`: Claude goes through the
dashboard in Chrome on made-up data), and decide with the user which findings to fix before the release.
Push a version tag (`git tag v1.0.0 && git push origin v1.0.0`): the Release workflow runs the
tests, builds `garmin-coach.jar` and publishes it with the installers. To try an installer with a
local build, run `make app` and then `bash installer/install.sh` (or `installer\install-windows.cmd`)
from the repository: it installs `target/garmin-coach.jar` instead of the release.

`installer/install.sh` and `installer/install.ps1` pin Adoptium’s GitHub release and SHA-256
per platform, rejecting mismatched Java downloads. After each Adoptium Java 21
update (roughly quarterly), change versions, filenames and checksums in both before our next
release. `installers_test` checks versions, filenames, checksum format and uniqueness.

Add a checksum only when GitHub’s digest for that file matches an independent source.
For Linux, check `pkgs/development/compilers/temurin-bin/sources.json` in nixpkgs.
For Windows, check `bucket/temurin21-jre.json` in ScoopInstaller/Java. Neither ARM archive
had independent confirmation on 2026-12-24.

`gh workflow run release.yml --ref <branch>` tests both installers on fresh Windows and Linux
machines without publishing. Pushes to `main` immediately reach new installations that
fetch the scripts there, without a release.
