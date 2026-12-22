# S8 plan: the buffer step that ends M1

Planned by: Opus 5.6, 2026-12-21
Approved by user: 2026-12-21, all six decisions as recommended

**Goal:** close every open check of M1, fix what the security read found, remove rules that exist twice, tag `m1`. No new features.

**Conventions touched:** Athletes and the API, Writing to Garmin and COROS, Peaks and maps, Kept in step by hand.

## What was tried
- **Routes, called as an extra athlete** (harmless stand-ins): `quit`, `app/update`, `app/autostart` and both restore routes answer 200. Each of `quit`, update and restore restarts the app for everyone. A restore waits only for the athlete's own sync, not for another's.
- **Coverage** (cloverage, without touching `deps.edn`): works. All 334 tests pass, 78 % of lines, 3 min. No test reaches 197 functions.
- **Sport families:** there are four copies, not three. They disagree on e-bikes and cyclocross, and a planned ride done as `virtual_ride` is not marked done. On a copy of a real database the change moves nothing.
- **Read and found fine:** SQL columns and file names from requests are whitelisted, popups and tooltips escape names, the Garmin password is never stored, the COROS login checks its state.

## Decided by the user (2026-12-21)
1. **App-wide actions:** `quit`, update and autostart for the main athlete only, and "Update now" hidden for the others. Restoring your own backup stays open to all, but waits for every athlete's sync. This prevents accidents: every dashboard stays open to anyone in the tailnet, as `docs/server.md` says.
2. **Names:** replace the athletes' first names in `docs/server.md`, `add-athlete.sh`, comments and tests with made-up ones. The public git history keeps the old ones; rewriting it is not worth it.
3. **E-bikes:** count as bike in totals, colours and plan matching, never for power, FTP or training load from power. Cyclocross and virtual rides are bike everywhere.
4. **Tests to add:** the five under Tests. The rest of the 197 is listed in Open questions.
5. **Long files:** split only `api/routes` (292 lines) into groups. Leave `heat.cljs` (1395) and `peaks.clj` (1219): the map has no unit tests and was just changed and compared.
6. **Release:** after the code is final and before the user's phone checks, so what is tested is what gets tagged. Claude asks again before publishing.

## Changes, in this order
1. **Security:** decision 1 in `api.clj` and `settings.cljs`. Both restore routes and `quit` also need the dashboard token; `restore-upload` gets a size limit. The data folder and `config.edn` become readable by their owner only (today 775 and 664 for the database).
2. **One sport rule:** new pure `coach.sport` (`.cljc`), used by `overview`, `metrics`, `ui` and `plan`; the four copies go.
3. **Duplicates and dead code:** `summits/dist-m` uses `terrain/distance-m`; `activity/peak-labels` becomes `ui/dur-label` ("60 min" reads "1 h"); `route-thumb` and reading `route` go, as nothing draws it. The column stays, so no migration.
4. **Routes:** `api/routes` split into groups like `plan-routes`, same answers.
5. **Conventions:** a test holds the pure namespaces to the lint list (`peak-density` is missing there), another holds the files read from the repository root to `build.clj` and the hook. Both entries shrink to a pointer.
6. **Docs:** the README's Privacy table gains the update check at GitHub; user guide and pictures for the year in review, from made-up data; "Fixes needed after merge" for S1 to the speed step; drift against `PLAN.md`.

## Tests (each seen to fail once)
- Every changing route is either on a list "open to all athletes" or answers 403 to an extra one, so a new route can't be forgotten.
- `call-write` refuses every tool outside `write-tools`, for Garmin and COROS. These are the app's only writes, and no test reaches either today.
- `apply-pending!`: moving the data copies everything before it deletes the old folder; a failed move or restore loses nothing.
- `finish-login!` refuses a wrong or missing state; `run-job!` never runs two jobs for one athlete.
- `coach.sport`: a list of sports with family and power rule, e-bikes, cyclocross and virtual rides among them.

## Not yet checked (27 entries)
- **Claude:** the year's numbers against Trends, Plan and Peaks on the real copy; Firefox and WebKit; the edge states of S5 to S7; the Today row in January; chart colours before and after S2; the page reloads of S3; the 3D map; peak matching in a sync and `/api/peaks/squares` after the release.
- **You, one sitting on the phone:** the year in review for this year and a past one, a review in two languages, saving and sharing the picture, the Map tab. Then one "Send to device" each to Garmin and COROS, which only you press.
- **The other athlete:** their own year on their phone. M1 is not done without it.
- **Known limits, unless you object:** the parser for Garmin's menstrual calendar (needs a real response), French read by a native speaker.

## Done when
1. Stop hook with 0 warnings, `make build` clean, coverage before and after shown. Slow runs are split into parts that run side by side.
2. API answers on the real copy are identical before and after, except `route` and the sports of decision 3. `load-model compare` and `readiness-estimate compare` run before and after.
3. `/simplify`, then `/code-review high`; checks 1 to 8 reported.
4. Not yet checked is empty, every finding is listed with what was done, and after your approval `m1` is tagged.

## Risks
- The change moves nothing on the real copy, but the other athletes' data was not looked at: their totals could move. The release notes say so.
- Owner-only folders could lock out a setup where another user reads the data. Only new permissions, easy to undo.
- It is a lot for one session. If it runs long, stop after change 4 and do the rest as S8b.

## How it is built
The scripts and results of the trials are in `out/s08/` (gitignored): `routes.clj`, `fam.clj`, `fnsize.py`,
`untested.py`, `cov-before/`. `executor` makes changes 1 to 5 with their tests; `reviewer` gets only this file and the
diff; then the checks of `CLAUDE.md`. `out/s08/wt` is a worktree of `main` for the "before" answers, removed at the end.

## Out of scope
- `heat.cljs`, `peaks.clj` and the other functions over 60 lines; a login of the app's own; tests for the rest of the
  untested functions; rewriting the git history.

## Execute notes

2026-12-21:

- **`quit` gets no token**, against change 1: both installers and the uninstallers already installed stop the app with a
  plain `POST /api/quit`, so a token would break updates. It is for the main athlete only, as decided. The restore routes
  do need the token; `installer/smoke-test.ps1` calls one and has to send it.

2026-12-22:

- **More than the plan, found by its checks and reviews:** maps were removed twice on the first change from Map to Peaks
  (`charts/once-gone!`, two lines in `heat.cljs` although it was to be left alone); a backup's database copy lay readable in `/tmp`;
  `planner` and `adapt` held the sport rule too; activities already stored kept their old score, so every database scores all of them once.
- **`/api/app/data-dir` waits for every athlete's sync** as well: it restarts the app for everyone like a restore.
- **The "new version" banner** on Today is hidden for the extra athletes, like the button.
- **Runs:** with one rule, virtual, ultra and obstacle runs are scored by pace and count for the estimated threshold heart rate,
  which "Done when" 2 did not list. None is in the real copy. The user kept it and decided that any run fulfils a planned run
  (2026-12-22); it then counts in the coach's running totals and long-run checks too.
- **The real copy holds no summits and no rides with power,** so the peaks and best-power cards were compared on made-up data
  only. Both moved to the user's sitting on the phone.
- **WebKit** does not run on this computer (it closes at the first page); Safari is checked on the phone.
