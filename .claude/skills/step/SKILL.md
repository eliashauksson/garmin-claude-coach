---
name: step
description: Runs a numbered step (S12) or another large change, from plan to merge, and the buffer step that ends a milestone. Use when the user says "do S12" or "finish S12", asks to plan, build or go on with a step, or approves a step's plan. Not for small fixes, clear changes or documents.
---

# How a step runs

## Plan

1. Open `step/sNN-name`. Read the step, the conventions it touches and the code.
2. Try the claim the plan depends on most on real or made-up data, in `out/sNN/`. If it fails, tell the user before planning further.
3. Write `docs/plans/sNN-plan.md`, about a page:
   - **Goal**, and what the user will see
   - **Choices for the user**, each with a recommendation
   - **Approach**, with what the trial showed, and the conventions, routes, tables or formulas that change
   - **Tests**, with where each expected value comes from
   - **Done when**: commands and expected output
   - **Out of scope**
4. Show it and wait for approval. Commit it before that only with "**Draft, not approved.**" as its first line.

## Build

Build it yourself, with the tests, and commit each working stage. Settle details yourself and note under "## Execute notes" where you left the plan. Go back to the user only if the goal, one of their choices or the design no longer holds. If you stop before the end, write there where the step stands and what comes next, commit, and in a cloud session push.

If something visible changed, ask the user for a look as soon as it works and its tests pass, before the reviews. Name the page, the data and what to look for.

## Finish

1. Bring the local `main` up to date (`git fetch origin main:main`; if git refuses because another folder has it checked out, use `origin/main` below, for Codex with `REVIEW_BASE=origin/main`). Merge it in. Read your own diff once: remove dead code, debug output and doubles.
2. Interface text, if any, comes from Codex now (`write-docs`), as it is code. Then the tests and `make build` pass. Commit, so that the diff has the new files too.
3. **Two reviews**, side by side, with the code left alone meanwhile:
   - **Codex:** `tools/codex-review.sh sNN docs/plans/sNN-plan.md`
   - **The `reviewer` subagent**, with the paths of the plan and of the diff (`git diff --merge-base main -- . ':(exclude)docs/plans' > out/sNN/step.diff`), and nothing else.

   Meanwhile Codex writes the documents, and you take new pictures for the README if something visible changed (`docs/img/README.md`).

   Read the finished documents and look at the pictures yourself, against the code and for personal data: the reviews may not have seen them.

   In a cloud session Codex is missing. Then ask the user whether to finish the step on their computer, with Codex (recommended), or here, with `/code-review high` in its place.
4. Check each finding against the code. Fix what holds up and belongs to the step; put the rest into `docs/open-questions.md`. No second round, unless a fix changes a risky part (`CLAUDE.md`): then the `reviewer` sees that fix.
5. Update conventions, `docs/architecture.md` and older statements that no longer hold. Run `python3 tools/python/check_docs.py`.
6. Commit, then test that commit from a clean checkout, which also finds files that were never added: `git worktree add --detach out/sNN/clean HEAD`, and there `echo '{}' | .claude/hooks/test-on-stop.sh --always`, and `npm ci` and `make build` if the frontend changed. Remove the worktree.
7. **Summary for the user:** what changed, the findings that mattered, what deserves close reading (file and line), what wasn't checked. Then ask for the merge. If a fix changed what they had looked at, they look again first.

## Merge

After approval: the records, then the merge (`git merge --no-ff`, "Merge sNN: ..."), the push of `main`, and the clean-up. The work isn't finished before the clean-up is:

1. `git branch -d <branch>`. Never `-D`.
2. On GitHub, under the name it was pushed as: `git push origin --delete <branch>`. A cloud session is refused this (403, seen 2026-12-31): then do it in a session on the user's computer, or give the user the name and the link to the repository's branches page.
3. `git fetch --prune origin`, then `git branch -r --merged origin/main`: only `origin/main` should be left. Delete other leftovers too, unless a session still works on them.


- `HISTORY.md`, at the end, about ten lines: what was built, what the user decided, the figures that matter, what the reviews found, what wasn't checked.
- `STATUS.md`: rewritten, not added to. What a later step must know goes into conventions, a header comment or `docs/step-notes.md`.
- `PLAN.md`'s decision log, if the user decided something that changes the plan.
- `out/`: delete trial output that a script can make again. Keep scripts, tables, downloads and what `docs/out-folder.md` names; update that file.

## Buffer step

It ends a milestone and adds no features. Plan it like any step. It has:

- every entry of "Not yet checked": check it, let the user try it, or make it a known limit with a reason
- the full smoke test (skill `smoke-test`)
- `/simplify` over what the milestone built, long functions, and copies of rules that can go; behaviour stays the same
- one reading of `docs/open-questions.md`, `docs/known-limits.md`, `docs/step-notes.md`, conventions and `PLAN.md`'s decisions: remove what no longer holds
- what the reviews found since the last one, and which test would have caught it
- `/code-review high` beside the two reviews, then the tag, and a draft of the next milestone.
