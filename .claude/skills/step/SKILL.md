---
name: step
description: Runs a numbered step (S12) or any other change that needs the whole process, from plan to merge. Use when the user says "do S12", asks to plan, build or go on with a step, or approves a step's plan. Not for small fixes, bounded changes or documents.
---

# How a step runs

You are the main session: you plan, talk to the user, run the checks and write the records. The `executor` builds. The `reviewer` and Codex review. `sNN` stands for the step, such as `s12`; `CLAUDE.md` has what differs between projects, under "This project".

## Always

- No code change before the user approves the plan.
- The plan stands on its own. The `executor` and the `reviewer` have not seen the conversation, so whatever was agreed in it and matters has to be in the file.
- The reviewers get only the plan and the diff: not the conversation, and not what you think of the change.
- Nobody edits the code, its comments or the config files while a review runs, until all that are running are back. Documents and pictures may change while only `/code-review` and Codex run, not while the `reviewer` does.
- Merge into `main` and push `main` only after the user approves the step. The step's own branch is committed all along, and pushed too if the project has `post-commit`.
- If the plan doesn't fit, stop and go back to the user. Don't improvise a new design.

**`.claude/skills/step/checks.md`** has the checks before the user reviews, their order and the form of the summary. Read it when the `executor` is done, before you clean up, and again if the conversation was compacted since.

Go on where the step stands: an approved plan starts at "Build", finished code at "Look, clean up, review".

## Plan

1. Open the branch `step/sNN-name` from an up-to-date `main` before anything else (`CLAUDE.md`, "Branch first"): `git fetch origin && git switch --no-track -c step/sNN-name origin/main`, or `git switch --no-track -c step/sNN-name main` if there is no remote, or if the local `main` has commits that `origin/main` lacks (`git log origin/main..main`). Then read `STATUS.md`, the step in `IMPLEMENTATION.md`, the groups of `docs/conventions.md` it touches and the code it changes. Your first message names the conventions it touches: frozen definitions, rules that exist twice, config keys, file format versions, second definitions. The plan lists them too.
2. Put the step's "Decide at the start" choices to the user, each with your recommendation.
3. Try the claim the plan depends on most, and is least sure of, with a throwaway script or program on real data, in `out/sNN/`. It is measured on what the user will see (the real map, the real view), not on a toy. The plan gives the result under Approach, "What was tried". If the trial needs a changed program, build it in a worktree of its own (`git worktree add --detach out/sNN/wt HEAD`) and keep the change as a patch (`out/sNN/<name>.patch`). Remove the worktree afterwards.
4. A trial can show that the step should not be built as drafted. Then the user chooses how to go on (postpone, split, change the step), and you record that decision on the branch in place of a plan.
5. Write the plan in `docs/plans/sNN-plan.md`, with the template of `development-workflow.md`, section 7. It names the documents to change and the pictures to add or retake. Don't commit it yet. Only before a pause it is committed as a draft, with "**Draft, not approved.**" as its first line, so that no session builds from it.
6. **A fresh reader checks it.** When the draft is ready, start one general-purpose subagent with only the path of the plan and this task: "You will build this plan and know nothing but it and the code. Change nothing. List, most important first: what you would still have to ask; what contradicts the code, with file and line, or another part of the plan; the claim most likely wrong and how to try it; tests whose expected value has no source or that would pass with their rule broken. Don't rewrite the plan or remark on its style. At most 600 words." Check each point against the code, answer or fix what holds up, and take open choices to the user. One pass, no second round. The user sees the plan with one line on what the check changed.
7. Show the user the plan and wait. Commit it after approval, without the draft line if it had one. From here on, commit every working stage (`CLAUDE.md`).

## Build

1. Check that the branch builds and all tests pass, with the hook's script (check 1; it ends at once if this code has passed before). Then start the `executor` with the path of the plan and the name of the branch.
2. The `executor` works through the plan in order, writes the code and the tests, and runs the tests. It leaves all documents to you and uses simple interface text until the final wording arrives. It adds nothing the plan does not ask for, does not commit, and reports the steps done, the files changed, the test results and every deviation. It cannot ask the user anything, so an open question in the plan comes back as a stop.
3. While it works, don't edit the same files. You can prepare the writing task. The stop hook waits until the `executor` is done, so it does not test half-written code. The `executor` can't tell the user that it waits for a timing, so look when it takes long, and tell them: `~/.claude/tools/heavy.sh --now true` prints the timing and about how long it still takes, or nothing if there is none.
4. Read the report and `git status`, and write deviations into the plan's "Execute notes". Don't take "done" on trust: a test run counts only if the hook's script recorded the pass for this code (check 1). Then commit, before anything else is changed.

**A separate tester, on trial.** For the parts that `CLAUDE.md` names as reviewed at `high`, offer to have a general-purpose subagent write the plan's tests before the `executor` starts, from the plan and the existing headers only. It writes them to `out/sNN/tests/`, where they don't break the build; the `executor` moves them into the test folder first and may not change what they expect. Try it on two or three steps and note in `HISTORY.md` what these tests caught.

## If the plan proves wrong

If a test can't pass as planned, a file turns out different or a number is off, the `executor` stops and reports instead of improvising. Write what was found under "Execute notes", commit the work so far on the step branch and tell the user. Then write a second round of the plan, which says what of the existing work stays. The user approves that round like the first, and the `executor` goes on from there.

## Look, clean up, review

1. If there is something to see (a window, a picture), ask the user for a look as soon as the change works and the tests that cover it pass. Name what to open and what to look for. Pictures to judge or versions to choose between go on one look page (below). Before you ask, start in the background what doesn't depend on the answer ("Order" in `checks.md`). `/simplify`, the reviews and the documents come after that look. Commit what the look changed.
2. Read `checks.md`. `/simplify` runs if the step is large enough (check 4). What Codex writes comes from the `write-docs` skill, in one run once the code is final, or before that if the step has interface text ("Order").
3. As soon as the code is final, start `/code-review`, Codex and what can run beside them ("Order"), and do the documents and pictures of checks 7 and 8 meanwhile. The `reviewer` starts when those are done. Deal with the findings as check 5 says, and commit the fixes.
4. Run the remaining checks and write the summary.

### The look page

When the user has to judge pictures or choose between versions, make one local page, `out/sNN/look.html`, and give the command that opens it. It has the question at the top, before and after of the same place at the same scale, the spots to look at marked and zoomed in, and the key figures as a small chart. Make it polished and easy to read. The user answers in the terminal. What pictures can't show (movement, controls) is still looked at in the program.

## The user reviews

- Give the summary in the form that `checks.md` has at its end. It names the riskiest parts to read, with file and line, before the list of findings, and suggests reading those first. Above 400 changed lines of program code it suggests more than one sitting.
- The user reads the diff (`git diff --merge-base main`), runs the program, asks questions and requests changes. Each round of changes is one more "review round" in the record.

## Merge

When the user approves the step, do all of this without asking again:

1. Clean up (below).
2. Update `STATUS.md` and add the step's full record to the end of `HISTORY.md` (`development-workflow.md`, section 10).
3. Commit on the step branch.
4. Build and test the commit from a clean checkout, in the background while you prepare the merge message: `git worktree add --detach out/sNN/clean HEAD`, then in that folder `echo '{}' | .claude/hooks/test-on-stop.sh --always` and those build commands of `CLAUDE.md` that the script doesn't run, all from scratch. Never without `--always`: the check finds files that were never added, and a pass from the working folder would hide them. If tests need data that git ignores, link that folder into the checkout and say so. If it fails, don't merge: fix it on the branch and tell the user what was missing. Afterwards delete that link, as git refuses to remove a worktree that has it, and remove the worktree (`git worktree remove`).
5. Merge into `main` as `CLAUDE.md` says, with the message "Merge <step>: <what it did>".
6. Push `main`, plus the new tag if the step ends a milestone, unless `CLAUDE.md` says that it isn't pushed.
7. Delete the merged branch, and the `claude/...` branch the app opened for this session: first `git switch main`, or in a worktree `git fetch origin && git switch --detach origin/main` (the local `main` may lack the merge there), or `git switch --detach main` if there is no remote or `main` isn't pushed. Then `git branch -d <branch>`. Never `-D`: a refusal means that something is not merged. If the step's branch was pushed, delete it on GitHub too once it is gone here: `git push origin --delete <branch>`. The app's branch is normally not there. The next work starts with a new branch.

### Clean-up

Automatic after every step. Once a step is approved and before its commit, go through `out/` and the top folder, decide what can go and delete it without asking.

- **Delete:** output of trials, results a later step replaced, copies of the source and worktrees whose work is merged.
- **Keep:** the results of the last finished step, of the milestone's start and behind today's default values; what a document, a script in use or a coming step names; and always scripts, tables, logs, look pages, patches, downloaded data and source texts.
- First check that the figures are in a study or plan, that no other session or program uses the files, and that the worktree has no unsaved work. Ask only about what can't be made again.
- List what went in `out/deleted/<date>.txt`, say in `STATUS.md` what is left and where, and give the user the sizes before and after.

## Planning in a session of its own

Some plans need long research, or Fable. Then the planning session ends after committing the approved plan on the step branch, and a fresh Opus session starts at "Build". That session merges `main` into the step branch if `main` has moved, and says if a file the plan names has changed. It follows the plan and does not plan again.

## If a step doesn't finish

The step branch stays unmerged, and `STATUS.md` on that branch says where it stopped. `main` always builds and passes.

## If planning pauses

If the research is done but the trials have not run, commit what exists on its branch and write a "Next action" in `STATUS.md` that a fresh session can continue from alone. It says what is done, which documents to read first, which scripts, patches, worktrees and runs exist in `out/` and how they were made, what each remaining trial runs and measures, what counts as success, and the order of what is left.

## Commits

The subject names the step and what it did ("S12: the import handles large files too"). The rest of the form is in `CLAUDE.md`.
