---
name: buffer-step
description: Runs a buffer step or check-up, the review without new features that ends a milestone. Use when the step to do is a buffer step.
---

Load the `step` skill too: a buffer step runs as that says, with a plan the user approves, and with these additions.

# Buffer steps

A buffer step ends every milestone. It reviews what was built and adds no features.

## Planning

Do what is done by reading, and sort the Not-yet-checked entries of `STATUS.md` into those the user must try and those you check.

- **Complexity.** Review the largest files and functions, duplication and dead code; propose refactors for the user to approve.
- **Rules that exist twice.** Can a copy go, or can a test check that the copies match?
- **Conventions.** Remove stale entries, merge overlaps, shorten test-enforced rules to a pointer to the test.
- **Plan drift.** Compare what was built with `PLAN.md`'s decision log and raise drift.
- **Learn from the findings.** For each finding that held up and each fix needed after a merge since the last buffer step, ask what would have caught it: a test, a check, a plan item or a rule. Add that, and remove a rule it makes unnecessary.

## Building

The `executor` does the approved refactors (bit for bit: behaviour must not change). You check the entries with the user, run checks 1 to 8 with `/simplify` and `/code-review high`, and do the rest:

- **Not yet checked.** Check every entry (the user tries what must be seen, in as few sittings as possible, you the rest), move it to Known limits with a reason, or delete it. None carries over unexamined. Report what closed and what remains.
- **Smoke test.** If the project has the skill `smoke-test`, run it in full once the refactors are in. Fix what the refactors broke; the other findings go to the user with the entries above.
- **Later fixes.** Fill in "Fixes needed after merge" in `HISTORY.md` for every step since the last buffer step, from `git log` and the later entries: none, or which step fixed what.
- Open questions lists what was left long on purpose.

## At the end

The user reviews the whole milestone, `main` is tagged, and the next milestone is drafted (documents only).
