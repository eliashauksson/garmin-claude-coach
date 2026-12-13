# Working on garmin-claude-coach

Personal Garmin dashboard + AI training planner: syncs Garmin data (plus rides from a Coros bike computer) into local SQLite, computes TrainingPeaks-style metrics, and asks Claude to propose training the athlete accepts or rejects. Clojure 1.12 backend, ClojureScript + Replicant frontend, shared `.cljc`. Two rules hold everywhere: sync never writes to Garmin or COROS (the only write is a planned workout the athlete sends with "Send to device", `coach.push`), and Claude never changes anything by itself (proposals are applied only when the athlete accepts).

Follow `development-workflow.md`, "How every session runs". Before starting, read `STATUS.md` (Current step, Not yet checked, Known limits, Open questions), the groups of `docs/conventions.md` the step touches and the entries of `docs/architecture.md` (namespaces, data flow, where to look) for the code it changes. `HISTORY.md` is the full record of past steps.

**The repository is public.** No athlete names, health or training data, server addresses or logins in any committed file, plans and records included.

## Commands

- `make run`: dashboard on http://127.0.0.1:8081/, syncs on start and every 2 h (8080 is the installed app's port) · `make offline`: port 8090, no sync · `make watch` / `make build`: frontend
- `make lint` (keep it at 0 warnings) · `make test`; one namespace: `clojure -M:test -n coach.plan-test`. While a local app runs, prefix tests with `COACH_SHARED_DIR=$(mktemp -d)`, or they wait for its peak locks
- `make app`: target/garmin-coach.jar. All commands, the data folder and releases: `docs/development.md`

Don't read unless needed: i18n_de.cljc, i18n_fr.cljc, resources/public/css/app.css, docs/style.md, package-lock.json. Specs: training-principles.md (coaching rules), cycle-science.md (cycle evidence), coach-dashboard-spec.md.

## Two sessions per step

`development-workflow.md` has the models, effort levels, plan file template, advisor and usage limits.

- **Plan session** (Fable, plan mode, `/advisor off`): also read the code the step changes, agree the plan with the user, then leave plan mode, write only `docs/plans/sNN-plan.md` and commit it on the step branch. No code changes. A milestone draft or `PLAN.md` decision is the exception: write those documents, on their own branch.
- **Execute session** (Opus): also read `docs/plans/sNN-plan.md`. Follow it and don't plan again. If it proves wrong, stop, write what was found under its "Execute notes" and tell the user.
- Asked to build a numbered step that has no plan file: say so before writing code.
- Don't change the model in the middle of a session.

## Before writing code

- In the first message, name the Conventions the step touches (in an execute session, from the plan file).
- Build only what the step asks for: no options or extension points for later, and no abstraction without a second user now.
- Out-of-scope findings go into `STATUS.md` Open questions, not the code.

## Checks before the user reviews

The summary lists every check with its result, "not affected" where it doesn't apply.

1. **Build and tests.** Run `echo '{}' | .claude/hooks/test-on-stop.sh` (lint + tests) and show the end of `target/claude-stop-hook.log`. If `src/cljs` or `src/cljc` changed, also `make build`, without warnings. Run the step's "done when" commands and show their output.
2. **Second definitions.** Training load and readiness are checked against Garmin's own values: when `epoc`, `load-model`, `readiness-score` or `readiness-estimate` change, run `clojure -M -m coach.load-model compare` or `clojure -M -m coach.readiness-estimate compare` before and after. When summit snapping or matching changes, run `clojure -M:dev -m snap-check <coach.db> <square>`.
3. **Rules that exist twice**, as Conventions lists them ("Kept in step by hand"): change every copy and say so.
4. **Review.** `/code-review medium` on the step's diff; `high` in a buffer step or when one of these changes: writes to Garmin/COROS (`push`, `write-tools`), `api.security`, `context` and per-athlete state, `sync` and DB migrations, `backup`, the metric and load formulas, peak matching and snapping. Fix findings that hold up. Don't read the whole diff by hand first.
5. **Simplify.** `/simplify` only in a buffer step or when `git diff main --shortstat` shows over 500 changed lines; else report it skipped. Always remove debug output, dead code, unused parameters and duplication the step added.
6. **Size.** Name, with reasons, each function the step created or lengthened that is over 60 lines, and each non-test source file over 600 lines (dictionaries excepted). List existing long functions for the next buffer step; don't refactor them now.
7. **Docs.** A new rule later steps rely on goes into `docs/conventions.md`, or a docstring it points to; a new or changed namespace into `docs/architecture.md`. For a changed rule, update all older statements (`STATUS.md`, `docs/`, comments; not `HISTORY.md`).
8. **README.** Update `README.md` and `docs/user-guide.html` for every new feature or user-visible change, its Privacy table when something new leaves the machine. Say which pictures in `docs/img/` no longer match; retake them without real athlete data only when the user agrees.

Then say what most deserves close reading, and what wasn't checked and why.

## Buffer steps (milestone review)

- **Sessions.** The plan session does the reading below (complexity, rules that exist twice, Conventions, plan) and sorts the Not-yet-checked entries. The execute session checks those entries, does the approved refactors and runs checks 1 to 8.
- **Not yet checked.** Check every entry (the user tries what must be seen, Claude the rest), move it to Known limits with a reason, or delete it. None carries over unexamined. Report what closed and what remains.
- **Complexity.** Review the largest files and functions, duplication and dead code; propose refactors and do those the user approves. Open questions lists what was left long on purpose.
- **Rules that exist twice.** Can a copy go, or a test check that they match?
- **Conventions.** Remove stale entries, merge overlaps, shorten test-enforced ones to a pointer to the test.
- **Plan.** Compare what was built with `PLAN.md`'s decision log and raise drift.

## As the project grows

- Prefer a test or script to a written rule. Put a rule in a docstring next to its code, and point to it from Conventions.
- Keep this file short; step- or area-specific things go into `STATUS.md`, `docs/` or the code.
