# Checks before the user reviews

The numbers are for the summary, not a queue: "Order" below says what waits for what. The presets, paths and parts of this project are in `CLAUDE.md`, under "This project". An entry that is missing there doesn't apply.

1. **Build and tests.** Run the stop hook by hand (`echo '{}' | .claude/hooks/test-on-stop.sh`: build and tests) and show the end of its log. Also build and test the other presets that `CLAUDE.md` names. Run the plan's "done when" commands and show their output. Programs that open a window are started as `CLAUDE.md` says.
   - What only the screen shows also gets a check the program runs itself where one can see it (for example a test scene whose picture it checks, or a check in a smoke run).
   - The record says which rules were broken on purpose and that each was caught. A change without code (documents, settings) has no new tests and says so.
2. **Second definitions.** The tests run the independent implementations that `CLAUDE.md` names. If a change to the parts they cover isn't reached by the tests, also run them by hand on an input that does.
3. **Rules that exist twice** or three times, as `CLAUDE.md` and Conventions list them: change every copy and say so.
4. **Simplify.** `/simplify` only in a buffer step or when `git diff main --shortstat -- <the program code paths of CLAUDE.md>` shows over 500 changed lines (tests and documents don't count), and always before the reviews; else report it skipped. Always remove debug output, dead code, unused parameters and duplication the step added. These changes must not change results: compare outputs before and after.
5. **Review.** Three reviews, after the simplify changes are in. Don't read the whole diff by hand first. Check `git status` for strays, then keep the state that the reviews see and write the full diff to a file, new files included:

   ```bash
   mkdir -p out/sNN
   git add -A
   git write-tree > out/sNN/reviewed-tree
   git diff --merge-base main -- . ':(exclude)docs/plans' > out/sNN/step.diff
   ```

   Start all three together, without asking:
   - The **`reviewer`** subagent gets the paths of the plan and of that diff, and nothing else. It asks whether the change does what the plan says, no less and no more.
   - **`/code-review medium`** looks for bugs in the step's diff, without the plan; `high` in a buffer step or when a part changes that `CLAUDE.md` names as reviewed at `high`.
   - **Codex** (OpenAI's model), in the background: `tools/codex-review.sh sNN docs/plans/sNN-plan.md`. It gets the plan and the part of the diff that is program code or tests. It reviews numbered steps and buffer steps; a bounded change only as `CLAUDE.md` says, and then the plan is saved in `docs/plans/` first, as the script needs a file, and committed with the change. If the script stops, go on without Codex and say why; never work around its fence.

   When all are back:
   - Check every finding against the code, reproduce it where you can, and fix those that hold up and belong to the step, without asking in between: anything the plan asks for, and any bug the step introduced, also if the plan doesn't mention it.
   - Any other finding goes into `STATUS.md` Open questions; one that changes the design goes back to the plan and the user.
   - Run the stop hook again after the fixes. If they change behaviour, the `reviewer`, not Codex, gets the plan and only the fixes, once; one extra round, not a loop. Otherwise say that the fixes were not reviewed again.

     ```bash
     git add -N .     # so that new files show
     git diff "$(cat out/sNN/reviewed-tree)" -- . ':(exclude)docs/plans' > out/sNN/fixes.diff
     ```

   - Show the user one list: each finding, who found it, whether it held up and why, and whether it is fixed.
6. **Size.** Name, with reasons, each function the step created or lengthened that is over 60 lines, and each non-test source file over 600 lines. List existing long functions for the next buffer step; don't refactor them now.
7. **Docs.** A new rule later steps rely on goes into `docs/conventions.md`, or a header comment it points to. For a changed rule, update all older statements (`STATUS.md`, `docs/`, comments; not `HISTORY.md`). A new config key goes into every config file that `CLAUDE.md` names. Update the model card if a process changed. Then run `python3 tools/python/check_docs.py`, which finds names of files that don't exist.
8. **README.** Update `README.md` (Features, usage, limits, Roadmap) for every new feature or user-visible change (command, option, key, control, config section, install requirement, limit).
   - Show every new visible feature in a README picture. If the view is pictured, retake it with the feature visible. Otherwise add a picture to the README and list it in the table in `docs/images/README.md`, which explains how to take pictures. Retake other affected pictures too. Invisible changes need no pictures.
   - Take them yourself in the same step, before the reviews and without waiting for the user, with extended made-up data, never real people's data. A temporary patch can load a saved state, set views, save pictures and exit. Keep it in `out/`, build it in a worktree and never merge it.
   - Codex writes the surrounding text and alt text. Show the pictures to the user before step approval.

## Order

Run the checks side by side where they don't depend on each other. Only a few do:

1. **The look**, if the step changes what the program shows. The tests that cover the change pass first.
2. **`/simplify`**, if it runs. It changes code, so the reviews and the final builds wait for it. Meanwhile prepare the writing task. Once the code is final, Codex writes the interface text, the documents and the README, with the texts around pictures, in one run (checks 7 and 8). Check it, then take the pictures.
3. **Once code and documents are ready for review**, start together:
   - the three reviews, with a diff written now, not before `/simplify` (check 5)
   - the other presets' builds and tests, as background commands, each in its own build folder
   - the "done when" commands, and the second definitions by hand (check 2)
   - size (check 6) and rules that exist twice (check 3): you, or a subagent, read the diff.
4. **After the fixes from the reviews:** the stop hook again; the `reviewer` on the fixes if they change behaviour; the other presets and the hand checks again where the fixes touch what they run; then the summary.

Never at the same time: `/simplify` or any other edit and a review (a review must see the code that is merged); the `executor` and anything else that edits code (they overwrite each other); timings and anything else, since a build beside them makes their numbers wrong; more heavy jobs than `CLAUDE.md` allows.

## The summary

- Checks that passed or don't apply share one line. One that failed, was skipped or surprised gets its own explanation. `HISTORY.md` gets every check with its result.
- Then say what most deserves close reading, and what wasn't checked and why.
