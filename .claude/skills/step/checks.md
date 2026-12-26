# Checks before the user reviews

The numbers are for the summary, not a queue: "Order" below says what waits for what. The presets, paths and parts of this project are in `CLAUDE.md`, under "This project". An entry that is missing there doesn't apply.

For a step on top of one that is not merged yet, that step's branch takes the place of `main` in every diff here and in `SKILL.md`: for `/code-review`, for the `reviewer`, for the size that decides on `/simplify`, and in what the user reads.

Before the first diff, bring the local `main` up to date with `git fetch origin main:main`. It lies behind if another session has merged since, and every diff against it would then show that session's work as part of this step. If git refuses because `main` is checked out in another folder, `origin/main` takes its place in the diffs, for Codex with `REVIEW_BASE=origin/main`. If it refuses because the local `main` has commits of its own, or there is no remote, the local `main` is right.

1. **Build and tests.** Run the stop hook by hand (`echo '{}' | .claude/hooks/test-on-stop.sh`: build and tests) and show the end of its log. Every full run of these tests goes through this script, also the `executor`'s and the clean checkout's: it records the pass for exactly this code, so that nobody repeats it. If it says that the code has passed, that is the result: show the line. Also build and test the other presets that `CLAUDE.md` names, as heavy jobs. A run by hand may have to wait for a timing or for another build in its build folder, so start it in the background, read its output, and if it waits, tell the user for what and about how long. Run the plan's "done when" commands and show their output. Programs that open a window are started as `CLAUDE.md` says.
   - What only the screen shows also gets a check the program runs itself where one can see it (for example a test scene whose picture it checks, or a check in a smoke run).
   - If the step changes what the program shows and the project has the skill `smoke-test`: its short page check. In a buffer step the full smoke test takes its place.
   - The record says which rules were broken on purpose and that each was caught. A change without code (documents, settings) has no new tests and says so.
2. **Second definitions.** The tests run the independent implementations that `CLAUDE.md` names. If a change to the parts they cover isn't reached by the tests, also run them by hand on an input that does.
3. **Rules that exist twice** or three times, as `CLAUDE.md` and Conventions list them: change every copy and say so.
4. **Simplify.** `/simplify` only in a buffer step or when `git diff --merge-base main --shortstat -- <the program code paths of CLAUDE.md>` shows over 500 changed lines (tests and documents don't count), and always before the reviews; else report it skipped. Always remove debug output, dead code, unused parameters and duplication the step added. These changes must not change results: compare outputs before and after.
5. **Review.** Three reviews, after the simplify changes are in, started without asking. Don't read the whole diff by hand first.

   **When the code is final** (interface text, comments and config files included), check `git status` and `git diff --merge-base main --stat` for strays, write the diff to a file, new files included, and start the two that look at the code:

   ```bash
   mkdir -p out/sNN
   git add -A
   git diff --merge-base main -- . ':(exclude)docs/plans' > out/sNN/code.diff
   ```

   - **`/code-review medium`**, told that `out/sNN/code.diff` is the diff to review, looks for bugs in it, without the plan; `high` in a buffer step or when a part changes that `CLAUDE.md` names as reviewed at `high`.
   - **Codex** (OpenAI's model), in the background: `tools/codex-review.sh sNN docs/plans/sNN-plan.md`. For a step on top of one that is not merged yet, put `REVIEW_BASE=<that step's branch>` in front. It gets the plan and the part of the diff that is program code or tests. It reviews numbered steps and buffer steps; a bounded change only as `CLAUDE.md` says, and then the plan is saved in `docs/plans/` first, as the script needs a file, and committed with the change. If the script stops, go on without Codex and say why; never work around its fence.

   **When the documents and pictures are done** (checks 7 and 8), start the third. If the first two are back by then, fix their findings first, so that it sees the fixes too; if not, don't wait for them. Keep the state it sees:

   ```bash
   git add -A
   git write-tree > out/sNN/reviewed-tree
   git diff --merge-base main -- . ':(exclude)docs/plans' > out/sNN/step.diff
   ```

   - The **`reviewer`** subagent gets the paths of the plan and of `step.diff`, and nothing else. It asks whether the change does what the plan says, no less and no more.

   With the findings, once no review is running:
   - Check every finding against the code, reproduce it where you can, and fix those that hold up and belong to the step, without asking in between: anything the plan asks for, and any bug the step introduced, also if the plan doesn't mention it.
   - Any other finding goes into `STATUS.md` Open questions; one that changes the design goes back to the plan and the user.
   - If a fix changes what a document says or a picture shows, correct that too.
   - Run the stop hook again after the fixes. If fixes that the `reviewer` has not seen change behaviour, it, not Codex, gets the plan and only those, once; one extra round, not a loop. Otherwise say that the fixes were not reviewed again.

     ```bash
     git add -N .     # so that new files show
     git diff "$(cat out/sNN/reviewed-tree)" -- . ':(exclude)docs/plans' > out/sNN/fixes.diff
     ```

   - Show the user one list: each finding, who found it, whether it held up and why, and whether it is fixed.
6. **Size.** Name, with reasons, each function the step created or lengthened that is over 60 lines, and each non-test source file over 600 lines. List existing long functions for the next buffer step; don't refactor them now.
7. **Docs.** What this check changes in code files, such as header comments and config files, is done before the code is final, the documents after. A new rule later steps rely on goes into `docs/conventions.md`, or a header comment it points to. For a changed rule, update all older statements (`STATUS.md`, `docs/`, comments; not `HISTORY.md`). A new config key goes into every config file that `CLAUDE.md` names. Update the model card if a process changed. Then run `python3 tools/python/check_docs.py`, which finds names of files that don't exist.
8. **README.** Update `README.md` (Features, usage, limits, Roadmap) for every new feature or user-visible change (command, option, key, control, config section, install requirement, limit).
   - Show every new visible feature in a README picture. If the view is pictured, retake it with the feature visible. Otherwise add a picture to the README and list it in the table in `docs/images/README.md`, which explains how to take pictures. Retake other affected pictures too. Invisible changes need no pictures.
   - Take them yourself in the same step, before the `reviewer` starts and without waiting for the user, with extended made-up data, never real people's data. A temporary patch can load a saved state, set views, save pictures and exit. Keep it in `out/`, build it in a worktree and never merge it.
   - Codex writes the surrounding text and alt text. Show the pictures to the user before step approval.

## Order

Run the checks side by side where they don't depend on each other. Only a few do:

1. **The look**, if the step changes what the program shows. The tests that cover the change pass first. Before you ask for it, start in the background what doesn't depend on the answer: the other presets' builds and tests, the "done when" commands, the second definitions by hand (check 2). The short page check (check 1) runs during the look too. Meanwhile do size (check 6) and rules that exist twice (check 3), and prepare the writing task. Don't edit code or rebuild the program that the user has open. If the user asks for changes, let these runs end or stop them before you edit, then run again what the changes touch.
2. **`/simplify`**, if it runs. It changes code, so the runs above end first, the reviews wait for it, and what it touches is run again.
3. **The rest of the code.** What check 7 changes in comments and config files comes now. Interface text is code too: if the step has any, Codex's one writing run (`write-docs`) comes now, and you insert the text. Then run the stop hook (check 1): the reviews start when it passes, the documents needn't wait.
4. **Once the code is final,** start together:
   - `/code-review` and Codex's review, with a diff written now (check 5)
   - what step 1 lists, as far as it hasn't run on this code, each preset in its own build folder
   - the documents and the README, with the texts around pictures (checks 7 and 8): Codex writes them now unless it did in 3, you check them and take the pictures. A long study that only the documents need runs here too and doesn't hold up the reviews.
5. **Once the documents and pictures are done,** the `reviewer` (check 5). If the step has none, it starts together with the other two.
6. **After the fixes from the reviews:** the stop hook again; the `reviewer` on the fixes it has not seen, if they change behaviour; the other presets and the hand checks again where the fixes touch what they run; then the summary.

Never at the same time: `/simplify` or any other edit of the code and a review (a review must see the code that is merged); an edit of the documents and the `reviewer`; an edit of the code and a build or test run in the same folder (it would test a mix of two versions); the `executor` and anything else that edits code (they overwrite each other); timings and anything else, since a build beside them makes their numbers wrong (`heavy.sh --timing` sees to it if every heavy job is started as `CLAUDE.md` says); two builds in the same build folder; a build and a study or check that runs the program it replaces. Other heavy jobs may run together. Several large worlds at once can fill the memory: look at what they need first. The stop hook's automatic run doesn't wait: it asks you to tell the user what the tests wait for and to start them by hand.

## The summary

- Checks that passed or don't apply share one line. One that failed, was skipped or surprised gets its own explanation. `HISTORY.md` gets every check with its result.
- Then say what most deserves close reading, and what wasn't checked and why.
