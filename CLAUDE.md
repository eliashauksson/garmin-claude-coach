# Working on garmin-claude-coach

Personal Garmin dashboard + AI training planner: syncs Garmin data (plus rides from a Coros bike computer) into local SQLite, computes TrainingPeaks-style metrics, and asks Claude to propose training the athlete accepts or rejects. Clojure 1.12 backend, ClojureScript + Replicant frontend, shared `.cljc`. Two rules hold everywhere: sync never writes to Garmin or COROS (the only write is a planned workout the athlete sends with "Send to device", `coach.push`), and Claude never changes anything by itself (proposals are applied only when the athlete accepts).

Follow `development-workflow.md`, "How every step runs". Before starting, read `STATUS.md` (Current step, Not yet checked, Known limits, Open questions), the groups of `docs/conventions.md` the step touches and the entries of `docs/architecture.md` (namespaces, data flow, where to look) for the code it changes. `HISTORY.md` is the full record of past steps.

**The repository is public.** No athlete names, health or training data, server addresses or logins in any committed file, plans and records included.

## Commands

- `make run`: dashboard on http://127.0.0.1:8081/, syncs on start and every 2 h (8080 is the installed app's port) · `make offline`: port 8090, no sync · `make watch` / `make build`: frontend
- `make lint` (keep it at 0 warnings) · `make test`; one namespace: `clojure -M:test -n coach.plan-test`. While a local app runs, prefix tests with `COACH_SHARED_DIR=$(mktemp -d)`, or they wait for its peak locks
- `make app`: target/garmin-coach.jar. All commands, the data folder and releases: `docs/development.md`

Don't read unless needed: i18n_de.cljc, i18n_fr.cljc, resources/public/css/app.css, docs/style.md, package-lock.json. Specs: training-principles.md (coaching rules), cycle-science.md (cycle evidence), coach-dashboard-spec.md.

## How a step runs

These rules are for the main session. The `executor` and `reviewer` subagents (`~/.claude/agents/`) follow their own files: if you are the `executor`, your plan is already approved, so build it and don't plan again, hand it on or commit. Leave documents to Codex and use simple interface text.

- **Plan.** Anything that is not a small fix gets a written plan first; wait for the user's approval before changing code. Read the code the step changes, and put open choices to the user one at a time. Before approval, try the claim the plan depends on most, and is least sure of, with a throwaway script on real data (in gitignored `out/<step>/`), measured on what the athlete will see; the plan gives the result. Once approved, commit it as `docs/plans/sNN-plan.md` on the step branch. It must stand on its own: the subagents have not seen the conversation.
- **Build.** Hand the approved plan to the `executor` subagent. If it stops because the plan doesn't fit, write what was found under the plan's "Execute notes", tell the user and get the changed plan approved. Don't improvise a new design.
- **Review.** Give the `reviewer` subagent only the plan and the full diff, new files included (`development-workflow.md`, section 5, has the command). Codex reviews beside it (check 5). Show the user the findings of all reviews in one list.
- Don't pass a model or effort when starting the two; their files set both.
- **Small fixes and documents:** do them directly, on a branch, without a plan, `executor` or `reviewer`. Codex still writes documents. Get approval first for milestone drafts and `PLAN.md` decisions.
- **Without Codex.** Overrides every Codex instruction here. Start each step, small fix or document by running `codex login status` once. On failure skip Codex, task files and both scripts throughout. Write everything yourself and report it.
- **Writing.** Codex writes all reader-facing text in its own style. You write prompts, program or model inputs (`CLAUDE.md`, `tools/codex-writer.md`, `training-principles.md`, `cycle-science.md`), comments, docstrings, terminal replies and isolated version, date or count updates.
  - Decide and draft the plan, naming affected documents. Have Codex rewrite it in `docs/plans/`, not committed. Check nothing was lost before showing the user.
  - The `executor` skips documents and uses simple interface text. Insert Codex’s English, German and French answers verbatim by key (omit document arguments).
  - After step approval Codex updates records from your facts and returns the commit message. In `HISTORY.md` “Written” include writer and number of statements you corrected.
  - `tools/codex-write.sh s12 out/s12/codex/readme.md README.md`. Task files in `out/<step>/codex/` list the plan, files, readers, added-word limits per file, decisions, results, times and open points. OpenAI receives them. Exclude names of people, health or training data, server addresses and logins.
  - Read the patch. Check limits and completeness. Verify additions against code or task. Restore deletions unless obsolete or covered elsewhere. Undo unrelated edits. Correct facts minimally, never style. List larger problems for at most one rerun. If the writer stops or exhausts its quota, write the text yourself and say so. Never bypass the fence.
- Claude runs on Opus 5.6. Suggest Fable only for vague, open-ended planning or a second opinion on a major architecture decision. Don't change the model in the middle of a session.
- **Heavy jobs** (`make test`, `make build`, `make app`, browser runs), for the `executor` too: one at a time where possible, never more than two.
- **Approval of a finished step** covers its records, commit, merge and push of `main` to `origin`. Don't ask again for each. A release (a `v*` tag) and anything on the server are asked for separately.
- **Clean-up, automatic after every step.** Once a step is approved and before its commit, go through `out/` and the top folder, decide what can go and delete it without asking. **Delete:** output of trials, results a later step replaced, copies of the source and worktrees whose work is merged. **Keep:** the results of the last finished step, of the milestone's start and behind today's default values; what a document, a script in use or a coming step names; and always scripts, tables, logs, look pages, patches, downloaded data and source texts. First check that the figures are in a study or plan, that no other session or program uses the files, and that the worktree has no unsaved work. Ask only about what can't be made again. List what went in `out/deleted/<date>.txt`, say in `STATUS.md` what is left and where, and give the user the sizes before and after.
- **Reports.** Start with the result and what it means for the user, then what they need to decide. Use plain, full sentences, explain a term or step number the first time, and leave out side details that change nothing for them; those go into the records. Where figures are compared or change over time, show a chart, and keep a table for exact values.
- **Time.** Give a rough time with every plan (building and checks separately) and when starting a trial or long run. Base it on how long similar steps took. Say so when it turns out much longer, and give the actual time at the end.
- Commit as done, merge and push only after the user approves the step.

## Before writing code

- In the first message, name the Conventions the step touches, and list them in the plan.
- Build only what the step asks for: no options or extension points for later, and no abstraction without a second user now.
- Every code change comes with tests that prove it. Break each new test's rule once on purpose and see the test fail, then restore it.
- Out-of-scope findings go into `STATUS.md` Open questions, not the code.

## Checks before the user reviews

If the step changes what the dashboard shows, first ask the user for a look, as soon as it works and the tests that cover it pass: name the page, the data (a made-up database on port 8090, or `make run`) and what to look for. The checks and documents come after that look.

**The look page.** When the user has to judge pictures or choose between versions, make one local page, `out/sNN/look.html`, and give the command that opens it. It has the question at the top, before and after of the same place at the same scale, the spots to look at marked and zoomed in, and the key figures as a small chart. Make it polished and easy to read. The user answers in the terminal. What pictures can't show (movement, touch) is still looked at in the dashboard.

In the summary, checks that passed or don't apply share one line; one that failed, was skipped or surprised gets its own explanation. `HISTORY.md` gets every check with its result.

1. **Build and tests.** Run `echo '{}' | .claude/hooks/test-on-stop.sh` (lint + tests) and show the end of `target/claude-stop-hook.log`. If `src/cljs` or `src/cljc` changed, also `make build`, without warnings. Run the step's "done when" commands and show their output. Browser runs (Playwright on a made-up database) and their scripts go into `out/<step>/`.
2. **Second definitions.** Training load and readiness are checked against Garmin's own values: when `epoc`, `load-model`, `readiness-score` or `readiness-estimate` change, run `clojure -M -m coach.load-model compare` or `clojure -M -m coach.readiness-estimate compare` before and after. When summit snapping or matching changes, run `clojure -M:dev -m snap-check <coach.db> <square>`.
3. **Rules that exist twice**, as Conventions lists them ("Kept in step by hand"): change every copy and say so.
4. **Simplify.** `/simplify` only in a buffer step or when `git diff main --shortstat -- src resources/public/css` shows over 500 changed lines (tests and documents don't count); else report it skipped. Always remove debug output, dead code, unused parameters and duplication the step added.
5. **Review.** After `/simplify`'s changes are in: the `reviewer` subagent on the plan and the full diff, and `/code-review medium` on the step's diff; `high` in a buffer step or when one of these changes: writes to Garmin/COROS (`push`, `write-tools`), `api.security`, `context` and per-athlete state, `sync` and DB migrations, `backup`, the metric and load formulas, peak matching and snapping. Show the findings, fix those that hold up and belong to the step (below), run the stop hook again, and say if the fixes were not reviewed again. Don't read the whole diff by hand first.
   **Codex** (OpenAI's model) reviews the same plan and diff beside them: start `tools/codex-review.sh sNN docs/plans/sNN-plan.md` in the background together with the other two, without asking, and edit nothing until all three are back. Check every finding against the code, reproduce it where you can, and fix those that hold up and belong to the step: anything the plan asks for, and any bug the step introduced, also if the plan doesn't mention it. Others go into `STATUS.md` Open questions; one that changes the design goes back to the user. If the fixes change behaviour, run Codex once more on the final diff. If the script stops, go on without Codex and say so; never work around its fence. The summary lists each finding with who found it, whether it held up and whether it is fixed.
6. **Size.** Name, with reasons, each function the step created or lengthened that is over 60 lines, and each non-test source file over 600 lines (dictionaries excepted). List existing long functions for the next buffer step; don't refactor them now.
7. **Docs.** A new rule later steps rely on goes into `docs/conventions.md`, or a docstring it points to; a new or changed namespace into `docs/architecture.md`. For a changed rule, update all older statements (`STATUS.md`, `docs/`, comments; not `HISTORY.md`).
8. **README.** Update `README.md` and `docs/user-guide.html` for every new feature or user-visible change, and the README's Privacy table when something new leaves the machine. Show every new visible feature in a README picture. If the README shows that view, retake it with the feature visible. Otherwise add a picture to the README and the `docs/img/README.md` table. Retake any picture affected by other changes. Invisible changes need no pictures. Name additions and retakes in the step plan. Claude extends the made-up database to show the feature, never uses real athlete data, and takes the pictures in that step before reviews (see `docs/img/README.md`). Codex writes the surrounding text and alt text. Show the pictures to the user before step approval.

**Order.** Run the checks side by side where they don't depend on each other (`development-workflow.md`, section 8). `/simplify` comes first and never alongside a review. Once code is final, have Codex write the documents. Check the patch. Then start the three reviews, `make build` (in the background), the "done when" commands and the hand checks together. Speed measurements run alone.

Then say what most deserves close reading, and what wasn't checked and why.

## Buffer steps (milestone review)

- **Order.** The plan comes from the reading below (complexity, rules that exist twice, Conventions, plan) and sorts the Not-yet-checked entries. After approval the `executor` does the refactors; the main session checks the entries and runs checks 1 to 8.
- **Not yet checked.** Check every entry (the user tries what must be seen, Claude the rest), move it to Known limits with a reason, or delete it. None carries over unexamined. Report what closed and what remains.
- **Complexity.** Review the largest files and functions, duplication and dead code; propose refactors and do those the user approves. Open questions lists what was left long on purpose.
- **Rules that exist twice.** Can a copy go, or a test check that they match?
- **Conventions.** Remove stale entries, merge overlaps, shorten test-enforced ones to a pointer to the test.
- **Plan.** Compare what was built with `PLAN.md`'s decision log and raise drift.
- **Later fixes.** Have Codex fill in "Fixes needed after merge" in `HISTORY.md` for every step since the last buffer step, from `git log` and the later entries: none, or which step fixed what.

## As the project grows

- Prefer a test or script to a written rule. Put a rule in a docstring next to its code, and point to it from Conventions.
- Keep this file short; step- or area-specific things go into `STATUS.md`, `docs/` or the code.
