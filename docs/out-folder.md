# What lies in `out/` on the user's computer

Scripts, made-up data and pictures of past steps. None of it is in git, and a cloud session doesn't have it. Moved out of `STATUS.md` on 2026-12-29.

`make offline` opens the project's own `data/`, which is empty; for a look at real pages use `out/s08/serve.sh 8192 $PWD new`.
`out/` holds `s08/` (`checks.mjs` drives every page in Chromium and Firefox, `same_api.py` compares the API of two versions,
`check_year.py` the year against the raw tables, `break.sh` breaks each rule once in copies, `pics.mjs` and `compose.mjs`
make `docs/img/year.jpg`), `pictures/` (the other pictures of `docs/img/`: `all.sh`, `serve.sh`, `shots.mjs`, `shrink.sh`),
`speed/` (`serve.sh` starts a version on a trial copy without logins, sync or downloads), `s07/`
and `s06/` (made-up databases, Playwright 1.48 in `s06/pw/`), `cycle-science/` (the notes of cycle-science.md) and `s13/` (`athletes.clj`: a cyclist and a hiker
without a race; `real.clj`, `next.clj` and `overview.clj` send real requests; `same.sh` runs `same.clj` on an exported copy of the code, for comparing two versions for athletes with
a race; `look/` has the database, server and pictures of the look), `s15/` (`trial.clj`, `real.clj` and `adjust.clj` send real requests for made-up swimmers; `same.sh` compares two versions for
the other sports; `brk.clj` breaks each rule once in a copy; `pic/` has the database, server and pictures of the look), `s14/` (`live.sh` runs live interviews with five made-up athletes, `season.clj` a season
plan for the file one of them left; `look/run.sh` clicks through the interview with a stand-in for Claude, `look/` has the database and server of the look). What the clean-up deleted is listed in `out/deleted/`.
`s30/` holds `paid.clj` with `run.sh` (the better models with live requests for a made-up cyclist, about $2) and their result, `real.txt`.
`preview-strength/` holds the strength page's preview (port 8099) until it is deleted.
`s32/` holds `real.clj` and its result `real.txt` (one real week with stretching for a made-up runner), and `review/`; `preview-stretching/` the preview (port 8097) until it is deleted.
`s37/` holds `codex/`, the final review; `preview-strength-mobility/` the preview (port 8099) until it is deleted.
`first-week/` holds `made.clj` (a made-up runner, all seven days), `real.py` (read-only comparison of yardsticks on stored real weeks), `break.clj`
and the prototype, `proto.patch`.
`release-v1.29.0/` holds its notes and `upgrade.sh` (v1.28.0's jar against the new one). `release-v1.28.0/` (and `release-v1.27.0/`) holds the notes, `upgrade.sh` (compares two versions on database copies), `pages.mjs` (visits every page of the packaged app),
`checks.mjs` (the smoke test's page checks in Chromium) and `look.mjs` (a picture of every page, the 2D map's clicks and a tooltip).
`installer-java/` holds `trial.sh` (checks a made-up archive) and logs from both GitHub runs.
`s16/` holds `trial.clj` (before approval), `real.clj` with `real.sh` (live requests for fictional athletes, results in `real/`),
`same.sh` (compares two versions for a runner, cyclist, mountaineer and swimmer), `breaks.clj` (breaks each rule once),
`all_tests.sh` (lint and all tests in two halves) and `pic/` (inspection database, server and pictures).
`s17/` holds the wiki's texts in three languages (`texts/`, `findings-*.txt`; the code is what counts since the merge), `check_texts.py` (rules against their source lines), `check_links.py` (every study
against Crossref), `garmin-facts.md` (what Garmin publishes, with links), `look2.mjs`, `sweep.mjs` and `fresh.mjs` (page checks in Chromium), `dump.mjs` (saves pages for comparing two builds) and `wiki-pic.mjs` (`docs/img/wiki.png`).
