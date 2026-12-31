# Working on garmin-claude-coach

Garmin dashboard and AI training planner: Clojure 1.12, SQLite, ClojureScript + Replicant, shared `.cljc`.

Read `STATUS.md` first. Look up the rest when the work touches it: the groups of `docs/conventions.md`, the entries of `docs/architecture.md` for the code you change, `docs/step-notes.md`, `docs/known-limits.md`, `docs/open-questions.md`. `HISTORY.md` is the archive.

**Two promises of the app.** Sync never writes to Garmin or COROS; only `coach.push` does, for a workout or a planned route the athlete sends. The app's Claude changes nothing until the athlete accepts it.

**The repository is public.** No athlete names, health or training data, server addresses or logins in any committed file or Codex task.

## What the user decides

1. **What to build,** and choices of taste or direction. For a step: a short plan, approved before any code.
2. **How it looks,** for anything visible. Claude can't judge that for them.
3. **The merge into `main`,** always. Approval covers the records, `git merge --no-ff`, the push of `main` and the clean-up. Releases (`v*` tags) and work on the server only when asked.

Claude decides the rest and says what it chose. Ask one question at a time, with a recommendation.

## Two sizes of work

- **Direct:** fixes, documents, and behaviour changes that are clear from what was asked. No plan. If program behaviour changes: tests, then `/code-review medium`. The record is one line in `HISTORY.md`; `STATUS.md` only if it no longer holds.
- **A step:** a numbered step, or anything that leaves a real design choice open or touches a risky part:
  - writes to Garmin or COROS (`push`, `write-tools`), `api.security`, `context` and per-athlete state
  - `sync`, database migrations, `backup`
  - metric and load formulas, plan checks, peak matching and snapping.

  Use the skill `step`, also for the review that ends a milestone. If direct work turns out to be this, stop and plan. A correction that restores what such a part was meant to do stays direct, with `/code-review high`.

## Codex

OpenAI's Codex **reviews every step at the end** and **writes the texts for readers**: README, guides, research, texts around pictures, interface text (skill `write-docs`). Claude writes plans, records, conventions, comments, prompts and the model inputs `training-principles.md` and `cycle-science.md`.

It runs only on the user's computer (`codex login status`). If it fails there or its limit is used up, go on without it: `/code-review high` takes the review's place, Claude writes the texts, and the summary says so. In a cloud session, where it is always missing, the same holds for texts; for a step's review the user chooses first (skill `step`, "Finish"). Never work around its fence.

## Always

- **Branch first,** from an up-to-date `main`: `step/`, `fix/`, `docs/`, `chore/` or `plan/`. A hook refuses edits on `main` and `claude/...`. Another session's unsaved work: use a worktree. Commit each working stage. Before starting or resuming a step, look for its branch, here and on GitHub: an unfinished step says at the end of its plan where it stopped. Only `main` is pushed; a cloud session also pushes its branch, or the work is lost with it.
- **Branch names say what the work is,** on GitHub too: `step/s41-race-calendar`, `fix/share-pin`. The user allows cloud sessions to push under that name instead of the assigned `claude/...` one; only if GitHub refuses it, the assigned name.
- **A merged branch is deleted at once,** here and on GitHub (skill `step`, "Merge", also for direct work). An unmerged one stays until the user says otherwise.
- **Every code change has tests.** Expected values come from a formula, a second definition or real data, never from the new code's own output. See each new test fail once with its rule broken.
- **Build only what is asked.** Other findings go into `docs/open-questions.md`.
- **Report the result first,** in plain sentences, then what the user has to decide and what was not checked. Give a rough time with a plan or a long run.
- Never delete downloaded data, databases or unmerged work that can't be made again without asking.

## This project

- **Lint and test:** `echo '{}' | .claude/hooks/test-on-stop.sh` (log in `out/stop-hook/claude-stop-hook.log`). It runs by itself when Claude stops, and skips code that has passed. Where Clojure is missing nothing is tested: install it, or say so. By hand: `make lint` (0 warnings) and `make test`; while a local app runs, with `COACH_SHARED_DIR=$(mktemp -d)` in front (peak locks).
- **Frontend:** if `src/cljs` or `src/cljc` changed, also `make build`, without warnings.
- **Second definitions:** Garmin's own values for `epoc`, `load-model`, `readiness-score` and `readiness-estimate`. When these, or summit snapping or matching, change, run the command in `docs/development.md`, "Run", before and after.
- **Rules that exist twice:** change every copy. Conventions has the list, "Kept in step by hand".
- **Interface text** is in English, German and French.
- **A look:** name the page and the data: `COACH_DATA_DIR=<made-up data> make offline`, or `make run`. If a change alters what the dashboard shows, also the short page check of the skill `smoke-test`.
- **Documents:** new or changed namespaces go into `docs/architecture.md`. What a user notices goes into the README and `docs/user-guide.html`, and into the README's Privacy table if something new leaves the machine.
- **Heavy jobs** on the user's computer (`make test`, `make build`, `make app`, browser runs): start them with `~/.claude/tools/heavy.sh` (timings with `--timing`), so that sessions don't spoil each other's timings.
- **`out/`** holds trials and made-up data, isn't in git and never travels. `docs/out-folder.md` says what is there.
