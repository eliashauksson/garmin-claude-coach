# Development workflow

How a project is built with Claude Code in small, reviewed steps. Claude writes the code, Codex writes the documents and the user reviews it. Each step is planned and approved first, then built by one subagent and reviewed by another that sees only the plan and the change. This file is the whole workflow. Places to adapt are written `<like this>`.

**The workflow on one page**

1. The project is split into milestones, and the next milestone into steps of one to two hours of review each (section 4).
2. For each step the main session reads the records and the code, tries the plan's riskiest claim on real data, settles the open choices with the user one at a time, and drafts a plan for Codex to rewrite (sections 5 and 7).
3. **The user approves the plan.** Nothing is built before that. The approved plan is committed as a file.
4. The `executor` subagent builds the approved plan, with tests, and stops if the plan does not fit the code.
5. The user looks at anything visible, as early as possible.
6. Claude cleans up and checks the documents Codex writes, then gives the `reviewer` subagent and OpenAI's Codex only the plan and the full diff, fixes those findings that hold up and belong to the step, shows the user all of them and runs the other checks (section 8).
7. **The user reviews and approves the step.** Codex then writes the records and commit message. Claude checks them, commits, merges and pushes (sections 5 and 10).
8. A buffer step ends every milestone: no new features, everything unchecked gets checked (section 9).

Small fixes and documents skip 2 to 4 and the reviewer. Claude handles them directly with Codex as writer, on a branch, and the user still approves before the merge.

## 1. Setting it up in a new project

1. Copy this file to the root of the new repository as `development-workflow.md`.
2. Start Claude Code there and say: "Set up the workflow in `development-workflow.md`."
3. Claude then:
   - creates the files of section 3 from the templates in section 13 and fills in the places marked `<like this>`, asking one question at a time where it cannot know the answer
   - looks for the `executor` and `reviewer` agents in `~/.claude/agents/`. If they are missing, it creates them from section 13, in the project's `.claude/agents/`, or in `~/.claude/agents/` if the user wants them in every project
   - reads `~/.claude/CLAUDE.md`, if there is one, and tells the user where it contradicts this file, before writing the project's `CLAUDE.md`
   - makes the hook executable (`chmod +x .claude/hooks/test-on-stop.sh`) and checks that `jq` is installed
   - adds `out/` and `.claude/` to `.gitignore`
   - saves the working habits of section 12 to its memory
   - lists the settings outside the repository (below) and offers to set them, one at a time, each with the user's approval
   - commits all of it on a branch `chore/workflow` and asks the user to review it.

**A project with no code yet** has no build or test commands, presets or second implementations to fill in. Then Claude:

- leaves those places marked (`<like this>` in `CLAUDE.md`, `ADAPT` in the hook), and makes the hook's build and test command `true` for now, so that it passes and does not block every stop
- writes in `STATUS.md`, under Next action, that the workflow's setup is not finished, and what is left
- puts "finish the workflow's setup" into the first step that builds code (S1 in `IMPLEMENTATION.md`): the hook's commands and fingerprint paths, the build presets, checks 1, 2 and 4 of `CLAUDE.md`, and the review's `high` parts once they exist. That step's "done when" includes the hook running the real build and tests, and a search that finds no `<...>` placeholder or `ADAPT` left unfilled in `CLAUDE.md` and the hook.

**Settings outside the repository.** Setup writes only files in the repository. These live in the user's own Claude Code settings, so the user sets them, or approves Claude setting them:

- the main session's model and saved effort: `/model opus`, then `/effort <level>` (section 6)
- the two agents and the short global `CLAUDE.md` of section 13, if the workflow should hold in every project
- in auto mode, rules that let the build and test commands run in this project without a prompt, so that checks can run in the background: in `~/.claude/settings.json`, `autoMode.allow`, for example `"Bash(ctest:*) in <project path>"` and `"Bash(cmake --build:*) in <project path>"`
- the programs the workflow needs: `jq` for the hook, `gdbus` for `run_beside.py`, and the build tools
- access to the models the workflow names. Fable is optional (section 6): without it, open-ended planning runs on Opus too.
- for Codex (optional, see “Without Codex” in section 5), which reviews and writes the documents: the files `tools/codex-*` of this project, Codex, installed with `npm install -g --prefix ~/.local @openai/codex` and signed in with `codex login`, and `bwrap`. Ubuntu 24.04 also needs the AppArmor profile `bwrap-userns-restrict` from the package `apparmor-profiles`. `tools/codex-review.sh --check <step> <plan>` tests the export and the fence without starting Codex; it needs a login, but doesn't check that it still works.

What must be adapted per project:

- the build and test commands (the stop hook and check 1), and the build presets checked beside the stop hook's (for example release, and a ThreadSanitizer build)
- the paths the build and tests read (the stop hook's fingerprint)
- the test framework, and how many builds the machine can run at once (section 8, "Order")
- which checks apply: independent second implementations (check 2), rules that exist more than once (check 3), config files and model cards (check 7), pictures in the README (check 8)
- when a review runs at `high` (check 5): the parts of the code where a mistake is hard to see
- the paths that count towards the `/simplify` limit (check 4): program code, not tests and documents
- whether the program opens a window (the early look, `run_beside.py`)
- the remote, and whether `main` is pushed to it.

A new project with no code yet starts with a session that writes `PLAN.md` (the architecture, the decisions and the milestones), then one that writes `IMPLEMENTATION.md` (the first milestones split into steps, starting with a Step 0 for one-time setup). Both are documents only, so the main session handles them itself, with Codex as writer (section 5, "Which way a piece of work goes"). The first is open-ended planning, so it is a good place for Fable (section 6).

## 2. Principles

- **Claude and Codex write, the user reviews.** Nothing is merged into `main` until all tests pass and the user has approved the review.
- **One step, one branch, one review.** `main` always builds and passes.
- **Plan, then build.** Anything that is not a small fix gets a written plan, and the user approves it before any code changes. The `executor` builds from the plan file without planning again.
- **Fresh eyes review.** The `reviewer` gets the plan and the full diff and nothing else: not the conversation, and not what Claude thinks of the change. It cannot edit. Codex, a model of another company, gets the same, because planner, builder and `reviewer` are one model and can share a blind spot.
- **Try before deciding.** The claim a plan depends on most, and is least sure of, is tried on real data before the plan is approved.
- **Say what was not checked.** Every summary names what was not checked and why. Unchecked things go into `STATUS.md` and a buffer step closes them.
- **The user sees what Claude cannot.** Claude can't see a window. The user confirms anything visual, and is asked for the look as early as possible.
- **Reports are for the user.** They start with the result and what the user has to decide, in plain sentences, with charts where figures are compared and a rough time for what comes next. Details go into the records.
- **One question at a time.** Decisions are put to the user singly, each with a recommendation.
- **Build only what is asked.** No options or extension points for later, and no abstraction without a second user now. Findings outside the step's scope go into `STATUS.md` Open questions, not into the code.
- **Every code change has tests.** A step that changes code adds or changes the tests that prove what it does, and each new test is seen to fail when the rule it checks is broken on purpose. Only a step that changes no code (documents, settings) has none.
- **A test beats a written rule.** A rule lives next to its code and is pointed to from elsewhere.
- **Clean up, then review, and run the rest side by side.** `/simplify` comes before `/code-review`, so the review sees the code that will be merged. The other checks don't wait for each other (section 8).
- **Judge against reality.** Results are compared with published formulas, real data or an independent implementation, not only with themselves.

## 3. The files

| File | Holds | Who changes it |
|---|---|---|
| `PLAN.md` | The decided architecture: a decision log at the top (authoritative), the reasoning below, the milestones and their checks, the risks | Codex, when the user makes a decision |
| `IMPLEMENTATION.md` | Every near milestone split into steps of one session each (format in section 4), later milestones in outline, and a table of how each milestone is confirmed | Codex, when a milestone is drafted |
| `STATUS.md` | Where the project stands. Read first after a break (section 10) | Codex, at the end of every step |
| `HISTORY.md` | The full record of every step, added at the end (section 10). Never rewritten, except for the "Fixes needed after merge" lines | Codex, when a step is approved; buffer steps fill in later fixes |
| `CLAUDE.md` | The rules every session must follow: how a step runs, checks before review, buffer steps. Loaded automatically, so kept under about 60 lines | Rarely, on a branch of its own |
| `development-workflow.md` | This file: how steps run, models, the plan file, records, templates | Rarely, together with `CLAUDE.md` |
| `docs/conventions.md` | Rules later steps depend on, grouped by area so that a session reads only the groups its step touches | Check 7; tidied in buffer steps |
| `docs/plans/sNN-plan.md` | The plan of one step, handed to the `executor` and later to the `reviewer` (template in section 7) | Claude drafts, Codex rewrites before approval; Claude adds "Execute notes" while the step is built |
| `docs/models/<process>.md` | A model card per process or algorithm: purpose, the exact steps, parameters and units, limits, how it is checked | Check 7, when the process changes |
| `docs/studies/<name>.md` | Measurements that a decision rests on: resolution and time-step studies, comparisons with real data, tuned values | The step that measures |
| `docs/research/<topic>.md` | What the literature says on a question, written from saved notes and sources, with what it means for the project | Codex during research |
| `docs/images/` and its `README.md` | The README's pictures and exactly how to retake each (settings, camera, capture, output format) | Check 8 |
| `README.md` | What the project does and how to use it, for a reader who knows nothing of the steps: features, usage, limits, roadmap | Check 8 |
| `executor.md`, `reviewer.md` in `~/.claude/agents/` or `.claude/agents/` | The two subagents, with their model and effort (section 13) | Rarely |
| `tools/codex-write.sh`, `tools/codex-writer.md`, `tools/codex-write-test.sh` | Document writer (section 5) | Rarely |
| `tools/codex-fence.sh`, `tools/codex-test-setup.sh` | The fence and the test setup that both Codex scripts need | Rarely |
| `tools/codex-review.sh`, `tools/codex-review-relay.js` and their test `tools/codex-review-test.sh` | The Codex review: copies the files git knows, puts Codex behind a fence, tests the fence, runs the review (section 8, check 5) | Rarely |
| `.claude/settings.json`, `.claude/hooks/test-on-stop.sh` | The default model and effort, and the hook that builds and tests before Claude stops | Rarely |
| `out/` (gitignored) | Throwaway scripts, runs, pictures, worktrees and downloaded sources of plans and studies, and the diff given to the reviewer, one folder per step (`out/s12/`, `out/<topic>/`) | Any session; Claude cleans it up at the end of every step |

## 4. Milestones and steps

- **A milestone** is something usable when done, with a check that can be measured. `PLAN.md` lists them. Each ends with a buffer step and a git tag (`m0`, `m1`, ...).
- **A step** (S1, S2, ...) is sized so that the user can review and check it in one session of one to two hours.
- **Only the next milestone is split into steps.** Later ones stay in outline under "Later milestones" in `IMPLEMENTATION.md` until the one before is done.
- **A buffer step ends every milestone**: a review of what was built, with no new features (section 9). A short buffer step ("check-up") can close the built part of a milestone that is paused.
- **A step added between two others** gets a name instead of a number: "Speed step (between S11 and S12)", "Speed 2a". A step split in two keeps its number with a letter (S12a, S12b).
- **A step can be postponed** with a start condition that says when it comes back ("waits until the import handles large files"), and **a milestone can be paused**: its steps keep their names and drafts. Both are decisions of the user, recorded in `PLAN.md`'s decision log.

Every step in `IMPLEMENTATION.md` is a task specification:

```markdown
### SNN: <name>
- **Tasks:** what is built.
- **Decide at the start:** choices the user makes before any code, each with a recommendation.
- **Watch out for:** pitfalls Claude must handle and the review should check.
- **Tests:** the new tests and what each proves.
- **Done when:** an exact check, which Claude runs and shows.
```

A milestone draft holds: what the user sees today and why it falls short; the milestone's check, in numbers where possible; the steps; what is kept from earlier milestones (rules that still hold); a buffer step last; and what comes back afterwards (postponed steps). It also names the frozen definitions and pinned results each step changes, and the cost of each step where speed matters.

`IMPLEMENTATION.md` ends with a table that says, for each milestone, what confirms it and which step delivers that:

```markdown
## Verification: how each milestone is confirmed

| Milestone | PLAN.md check | Confirmed by |
|---|---|---|
| M0 | Clean build from scratch; one test; `STATUS.md` | S1: fresh-clone build. S2: `ctest` passes. |
```

## 5. How every step runs

One session on Opus takes a step from plan to merge. The **main session** plans, talks to the user, runs the checks and checks the records. The **`executor`** builds. The **`reviewer`** and **Codex** review.

**Which way a piece of work goes**

| Work | How |
|---|---|
| A small fix, a rename, the README, other documents | Directly on a branch. Codex writes documents. No plan, `executor` or `reviewer` |
| A numbered step, or anything else that is not trivial | The whole process below |
| A milestone draft or a `PLAN.md` decision | Discussed and approved like a plan, then written by Codex. No code changes |
| A buffer step | The whole process, with the additions of section 9 |

All of them start from a `main` that builds and passes its tests, run on a branch of their own (`step/...`, `fix/...`, `docs/...`, `chore/...`, `plan/...`) and end with the user's review. If a small fix turns out not to be small, Claude stops and starts planning.

**Writing with Codex**

Codex writes all reader-facing text in its own style, including new documents, `docs/`, guides and workflow files. Claude handles program and model inputs, prompts, comments, docstrings, terminal replies and isolated version, date or count updates.

In a task file under `out/<step>/codex/` name the plan and list each file, its reader, its added-word limit and facts unavailable from code (decisions, results, times, open questions). OpenAI receives this task file. Exclude names of people, health or training data, server addresses and logins.

`tools/codex-write.sh <step> <task-file> [<document>...]`

```bash
tools/codex-write.sh s12 out/s12/codex/readme.md README.md docs/user-guide.html
tools/codex-write.sh s12 out/s12/codex/texts.md
```

Only named documents return from the fenced copy. The script refuses `CLAUDE.md`, `.claude/`, `tools/codex-writer.md`, `src/`, `resources/`, `training-principles.md` and `cycle-science.md`: rules for models and code are not Codex's to write. Read `out/s12/codex/readme.patch` independently of the answer. Never apply it wholesale. It includes discarded edits too. Omit documents for interface text. Claude checks and inserts Codex’s answer verbatim by key in every language (here English, German and French).

Claude checks coverage and word limits, verifies additions against code or task, restores deleted facts unless obsolete or preserved elsewhere and undoes unrelated edits. Correct facts minimally. Leave style alone. For larger problems list them for one rerun and recheck. On script failure or exhausted quota Claude writes and says so. Never bypass the fence.

**Without Codex**

This overrides all Codex instructions here and in `CLAUDE.md`. Claude runs `codex login status` once when starting each step, small fix or document (0 logged in, 1 logged out, 127 missing).

On failure skip Codex throughout. No task files, `tools/codex-write.sh` or `tools/codex-review.sh`. Don’t stop, ask, wait, install Codex or log in.

Claude’s main session writes everything (plan, documents, interface text in every language, pictures’ surrounding and alt text, records and commit message). The `executor` skips documents. Keep the usual reviews (`reviewer` and `/code-review`) without replacing Codex.

Explain the skip in one summary sentence. In `HISTORY.md`, “Written” credits Claude and “Reviews” says Codex didn’t run.

The check sees only the stored login. If expiry or exhausted quota later causes either script to fail, continue without Codex and report it.

**Plan**
1. Start `claude` in the project and say which step to do: "do S12".
2. Claude reads `STATUS.md`, the step in `IMPLEMENTATION.md`, the groups of `docs/conventions.md` it touches and the code it changes. Its first message names the conventions it touches: frozen definitions, rules that exist twice, config keys, file format versions, second definitions.
3. The step's "Decide at the start" choices are made, one question at a time, each with Claude's recommendation.
4. Claude tries the claim the plan depends on most, and is least sure of, with a throwaway script or program on real data, in `out/<step>/`. It is measured on what the user will see (the real map, the real view), not on a toy. The plan gives the result under Approach, "What was tried". If the trial needs a changed program, Claude builds it in a worktree of its own (`git worktree add --detach out/<step>/wt main`) and keeps the change as a patch (`out/<step>/<name>.patch`). It removes the worktree afterwards.
5. A trial can show that the step should not be built as drafted. Then the user chooses how to go on (postpone, split, change the step), and Codex records that decision in place of a plan.
6. Claude decides the content and drafts the plan (section 7), naming the documents to change. Codex rewrites it in `docs/plans/sNN-plan.md`, not committed yet, as it can't see `out/`. Claude checks that nothing was lost, shows the user that version and waits. **It changes no code before the user approves.** After approval it creates the branch `step/sNN-name` from `main`, commits that version there.

The plan must stand on its own. The `executor` and the `reviewer` have not seen the conversation, so whatever was agreed in it and matters has to be in the file.

**Build**
1. Claude checks that the branch builds and all tests pass, then starts the `executor` with the path of the plan and the name of the branch. It does not pass a model or an effort, as the agent's file sets both.
2. The `executor` works through the plan in order, writes the code and the tests, and runs the tests. It leaves documents to Codex and uses simple interface text until the final wording arrives. It adds nothing the plan does not ask for, does not commit, and reports the steps done, the files changed, the test results and every deviation. It cannot ask the user anything, so an open question in the plan comes back as a stop.
3. While it works, the main session does not edit the same files. It can prepare writing tasks. The stop hook of section 13 waits until the `executor` is done, so it does not test half-written code.
4. Claude reads the report and `git status`, and writes deviations into the plan's "Execute notes". It does not take "done" on trust: the checks of section 8 run the tests again.

**If the plan proves wrong** (a test can't pass as planned, a file turns out different, a number is off), the `executor` stops and reports instead of improvising. Claude writes what was found under "Execute notes", commits the work so far on the step branch and tells the user. Claude drafts and Codex rewrites a second round of the plan, which says what of the existing work stays. The user approves that round like the first, and the `executor` goes on from there.

**Look, clean up, review**
1. If there is something to see (a window, a picture), Claude asks the user for a look as soon as the change works and the tests that cover it pass. It names what to open and what to look for. Pictures to judge or versions to choose between go on one look page (`CLAUDE.md`, section 13).
2. `/simplify` runs if the step is large enough (section 8, check 4). Finish checks 7 and 8 before reviews.
3. Claude writes the full diff to a file, new files included, and gives the `reviewer` the paths of the plan and of that diff, and nothing else:

   ```bash
   mkdir -p out/sNN
   git add -N .     # new files count too; check git status for strays first
   git diff --merge-base main -- . ':(exclude)docs/plans' > out/sNN/step.diff
   ```

   At the same moment it starts Codex on the same plan and diff, in the background: `tools/codex-review.sh sNN docs/plans/sNN-plan.md`. Until all reviews are back, nobody edits the code.

4. Claude checks every finding against the code, reproduces it where it can, and fixes those that hold up and belong to the step, without asking in between: anything the plan asks for, and any bug the step introduced, also if the plan doesn't mention it. Any other finding goes into `STATUS.md` Open questions; one that changes the design goes back to the plan and the user. If the fixes change behaviour, Codex runs once more on the final diff; one extra round, not a loop. The user then sees one list: each finding, who found it, whether it held up and why, and whether it is fixed.
5. The remaining checks of section 8 run, and Claude writes the summary (section 8).

**The user reviews**
- Claude summarises the change and says what most deserves close reading, and what was not checked and why.
- The user reads the diff (`git diff main`), runs the program, asks questions and requests changes. Each round of changes is one more "review round" in the record.
- When the user approves, Claude cleans up `out/` and the top folder by itself (`CLAUDE.md` in section 13, "Clean-up"), and then does all of this without asking again:
  1. has Codex update `STATUS.md` and add the step's full record to the end of `HISTORY.md` (section 10), then checks the records and commit message
  2. commits on the step branch
  3. merges into `main` with a merge commit (`git merge --no-ff`, message "Merge <step>: <what it did>")
  4. pushes `main` to `<the remote>`, plus the new tag if the step ends a milestone. Step branches stay local.

**Planning in a session of its own.** Some plans need long research, or Fable (section 6). Then the planning session ends after committing the approved plan on the step branch, and a fresh Opus session starts at "Build". That session rebases the step branch if `main` has moved, and says if a file the plan names has changed. It follows the plan and does not plan again.

**If a step doesn't finish:** the step branch stays unmerged, and `STATUS.md` on that branch says where it stopped. `main` always builds and passes.

**If planning pauses** (research done, trials not run): Claude commits what exists on the `plan/...` branch and has Codex write a "Next action" in `STATUS.md` that a fresh session can continue from alone. It says what is done, which documents to read first, which scripts, patches, worktrees and runs exist in `out/` and how they were made, what each remaining trial runs and measures, what counts as success, and the order of what is left.

**After a break:** ask Claude "what's the next step?". Claude reads `STATUS.md` (Current step, Next action) and `git log`, lists the branches not merged into `main` (a planned step has its plan file on one) and the worktrees, and says where the next step stands: to be planned, approved and ready to build, or waiting for review.

**Commits:** the subject names the step and what it did ("S12: the import handles large files too"), with a body of short bullets and the attribution lines. Claude commits only on a branch, and merges only after approval.

## 6. Models, effort and usage

| Work | Who | Model | Effort |
|---|---|---|---|
| Planning, decisions with the user, checks, small fixes | Main session | Opus 5.6 | the saved level |
| Building an approved plan | `executor` | Opus 5.6 | `medium`, set in its file |
| Reviewing the change against the plan | `reviewer` | Opus 5.6 | `high`, set in its file |
| Documents and interface text | Codex, `tools/codex-write.sh` | Codex default | `medium` |
| A second review of the change against the plan | Codex, `tools/codex-review.sh` | OpenAI's newest default | `high`, set in the script |
| Vague, open-ended planning; a second opinion on a major architecture decision | A session of its own | Fable, if the user agrees | the saved level |

- **Claude runs on Opus 5.6.** Claude suggests Fable only for the two cases in the last row, says why, and the user decides. An ordinary step is not one of them.
- **Don't pass a model or an effort** when starting the `executor` or the `reviewer`. Their files set both, so a change is made in one place.
- **Building needs less effort than planning,** because the plan has already settled the design. If the `executor` often stops or deviates, look at the plans before raising its effort.
- **Never `max` effort:** it overthinks and uses up the limit.
- **Effort is saved per model,** so set it once: `/model opus`, then `/effort <level>`. Press `s` in the `/effort` slider to change it for one session only, without changing the saved level.
- **One model per session.** Don't switch with `/model` in the middle of a session: the next reply rereads the whole history without the cache. Work for another model goes through the plan file into a new session.
- **Usage limits.** Everything shares one pool, and Fable uses it up faster than Opus. Check `/usage` after each session until the pattern is known. Codex counts against the ChatGPT plan instead.
- **Other subagents** do broad reading and research (papers, other projects' methods) in parallel. They save their notes to `out/<topic>/notes/` and the texts they read to `out/<topic>/sources/`. Codex writes the research document using Claude’s account of these materials, and the record says if the sources were not read again by the main session or a human.
- **Checks run side by side** (section 8, "Order"): long builds and test runs as background commands, reviews by subagents, while Claude goes on with the next check. Writing took 2 to 5 minutes per run in trials. Allow 5 to 10 extra minutes per step.

## 7. The plan file

Path: `docs/plans/sNN-plan.md`. It is committed on the step branch once the user has approved it, so it merges with the step and plans stay comparable later. After that only "Execute notes" changes, and a second round if one is needed.

It has two readers who know nothing but what it says: the `executor`, who builds from it, and the `reviewer`, who looks for what the plan asks and the diff lacks, and for what the diff does beyond the plan. A requirement that is not in the plan can't be found missing.

```markdown
# SNN plan: <name>

Planned by: <model>, effort <level>, <date>
Estimated time: building <time>, checks <time>
Approved by user: <date>

## Goal
What the step delivers, in two or three sentences. Link the step in IMPLEMENTATION.md.

## Conventions touched
Frozen definitions, rules that exist twice, config keys, file format version, second definitions.

## Approach
The design, and why.

### What was tried
The claim the plan depends on most, the throwaway script or patch that tried it (path in out/), what was measured, and the result.

### Alternatives dropped
What else was considered, and why it was dropped.

## Steps
In the order they are built, each small enough to test on its own. File by file: what is added or changed. New functions with their signature and purpose. Name the documents Codex will change.

## Correctness
<In a numerical project, "Numerics":> units, what is conserved, stability, what must stay bit for bit the same, what the second definitions must reach.

## Tests
New tests and what each proves, and how each is broken on purpose to see it fail. Which existing tests must not change. A step that changes code has at least one new or changed test.

## Done when
The exact commands and the expected output.

## Risks
What is most likely to go wrong, and what to do if it does.

## Out of scope
What the step must not do, even if tempting.

## Execute notes
Filled in while the step is built: where reality differed from the plan. A second round of the plan, if one was needed, goes below it, dated, with the user's approval.
```

## 8. Checks before the user reviews

They are in `CLAUDE.md` (template in section 13), because every session loads it. In short:

- **Tests come with the code.** Every step that changes code adds or changes the tests that prove its new behaviour: unit tests in the project's test framework, or check scripts the test run starts. Each new test is seen to fail once: the `executor`, or Claude in a small fix, breaks the rule it checks on purpose (a changed constant, a skipped branch, the old rule back), runs the test, sees it fail, and restores the code. A test that passes with the rule broken proves nothing. What only the screen shows also gets a check the program runs itself where one can see it (for example a test scene whose picture it checks, or a check in a smoke run). The record says which rules were broken and that each was caught. A step that changes no code (documents, settings) has no new tests and says so.
- **The look first.** If the step changes what the program shows, ask for the user's look as soon as it works and the tests that cover it pass. Name what to open and what to look for, on a look page if there are pictures to judge.
- Then the summary. Checks that passed or don't apply share one line; one that failed, was skipped or surprised gets its own explanation. `HISTORY.md` gets every check with its result:
  1. **Build and tests**: the stop hook run by hand, the other build presets (for example release, and ThreadSanitizer where threads are touched), and the step's "done when" commands, with their output. Programs that open a window are started beside the terminal (`run_beside.py`, section 13), not where the user is working.
  2. **Second definitions**: an independent implementation that must agree with the main one, run by the tests, and by hand where the tests do not reach the change.
  3. **Rules that exist twice**: every copy changed, and said so.
  4. **Simplify**: `/simplify` only in a buffer step or above 500 changed lines of program code, and always before the reviews; always remove debug output, dead code, unused parameters and duplication the step added. Its changes must not change results: outputs are compared before and after.
  5. **Review**: three reviews, after the simplify changes are in. The `reviewer` gets only the plan and the full diff and asks whether the change does what the plan says, no less and no more (section 5). `/code-review medium` looks for bugs in the diff without the plan; `high` in buffer steps and where mistakes are hard to see. Codex gets the same as the `reviewer`, from `tools/codex-review.sh`. That script sends OpenAI only the files git knows, the plan and the diff: it runs Codex behind a fence in which the project folder, its data and the rest of the home folder don't exist and only OpenAI's servers can be reached, and tests the fence before every review. Codex's own permission settings are not used for this, because it runs without them if they are missing or a wrong option is given. If the script stops, the step goes on without Codex, the summary says why, and nobody works around the fence. Claude fixes the findings that hold up and belong to the step (what the plan asks for, and any bug the step introduced), and the user is shown all of them. The fixes are tested again; they are reviewed again, or the record says they were not.
  6. **Size**: functions over 60 lines and source files over 600 lines, named with reasons; existing ones are listed for the next buffer step, not refactored now.
  7. **Docs**: conventions, every older statement of a changed rule, config files, model cards.
  8. **README** covers features, usage, limits and roadmap. Check that pictures show every new visible feature and reflect other changes to the views shown.
- Then: what most deserves close reading, and what wasn't checked and why.

**Order, and what runs side by side.** The checks are numbered for the summary, not as a queue. Only a few depend on each other:

1. **The look**, if the step changes what the program shows. The tests that cover the change pass first.
2. **`/simplify`**, if it runs. It changes code, so the reviews and the final builds wait for it. Meanwhile prepare writing tasks. Small changes here rarely affect the documents. Finish the interface text. Once code is final, Codex writes the documents and README, including surrounding text and alt text for pictures (checks 7 and 8). Claude checks the patch, then takes the pictures for review (check 8). Show them to the user before step approval.
3. **Once code and documents are ready for review**, start together:
   - the `reviewer`, with the plan and a diff written now, not before `/simplify` (check 5)
   - `/code-review` (check 5)
   - Codex, as a background command (check 5)
   - the other presets' builds and tests, as background commands, each in its own build folder
   - the "done when" commands, and the second definitions by hand (check 2)
   - size (check 6) and rules that exist twice (check 3): Claude, or a subagent, reads the diff.
4. **After the fixes from the reviews:** the stop hook again; Codex once more if the fixes change behaviour; the other presets and the hand checks again where the fixes touch what they run; then the summary.

Never at the same time: `/simplify` or any other edit and a review (a review must see the code that is merged); the `executor` and anything else that edits code (they overwrite each other); timings and anything else, since a build beside them makes their numbers wrong; more heavy jobs than the machine holds (one where possible, if a test run already uses all cores).

## 9. Buffer steps

A buffer step ends every milestone. It runs like any other step, with a plan the user approves:

- **Planning**: Claude does what is done by reading, and sorts the Not-yet-checked entries into those the user must try and those Claude checks.
  - **Complexity**: the largest files and functions, duplication and dead code; it proposes refactors for the user to approve.
  - **Rules that exist twice**: can a copy go, or can a test check that the copies match?
  - **Conventions**: stale entries, overlaps, and test-enforced rules that can shrink to a pointer to the test.
  - **Plan drift**: what was built, compared with `PLAN.md`'s decision log.
- **Building**: the `executor` does the approved refactors (bit for bit: behaviour must not change). The main session checks the entries with the user, runs checks 1 to 8 with `/simplify` and `/code-review high`, and does the rest:
  - **Not yet checked**: every entry is checked (the user tries what must be seen, in as few sittings as possible), moved to Known limits with a reason, or deleted. None carries over unexamined. Report what closed and what remains.
  - **Later fixes**: has Codex fill in "Fixes needed after merge" in `HISTORY.md` for every step since the last buffer step, from `git log` and the later entries: none, or which step fixed what.
  - Open questions lists what was left long on purpose.
- At the end: the user reviews the whole milestone, `main` is tagged, and the next milestone is drafted (documents only, section 5).

## 10. Records

Codex edits records from Claude’s facts and returns the commit message in the same run.

**`STATUS.md`** is read first after a break. Its sections:

- **Current step**: a paragraph per recent step, newest first: what it did, where the rules now live (named sections of headers, documents), and what the user decided. A new decision that overrides older paragraphs says so.
- **Done**: one line a step: `- SNN: what it did. N tests. Approved <date>.`
- **Not yet checked**: what a step could not check (by eye, at other sizes, other inputs), with the step's name. A buffer step empties it.
- **Known limits**: what is accepted as it is, each with its reason and where it was measured.
- **Conventions**: a pointer to `docs/conventions.md`.
- **Next action**: exactly what the next session does, what to read first, and which model, if it is not Opus (section 5).
- **Open questions**: findings outside a step's scope, ideas a review left, measurements for later.

**`HISTORY.md`** gets one entry per step, added at the end and not changed later, except for "Fixes needed after merge":

```markdown
- SNN (<name>): approved <date>. <N> tests, passing in <preset>. <Whether behaviour, config or file formats changed.>
  - **Asked** (user): what the user asked for, if the step was not a drafted one.
  - **Built:** what exists now, and where.
  - **Decided** (user, <date>): the choices made, with the values, and the options that were not chosen.
  - **Measured** / **Found:** numbers and surprises, with the command, script or document they come from.
  - **Written:** documents changed, branch, who wrote them and how many statements Claude corrected.
  - **By eye** (user, <date>): what the user looked at, and what they found.
  - **Checks:** the presets that passed, the programs started (smoke, shading, timings), the rules broken on purpose and whether each was caught, outputs before and after a refactor or `/simplify`; what was run beyond the tests.
  - **Reviews:** `reviewer`, <n> findings, <how many held up and were fixed>. `/code-review <level>`, <n> findings, <how many fixed and what was left>. Codex (<model>), <n> findings, <how many held up, and how many of those only Codex found; or why it didn't run>. `/simplify` <ran or skipped, and why>. <Whether the changes made after the review were reviewed again.>
  - **Size:** long functions and files, with reasons.
  - Models: plan <model>/<effort>, executor <model>/<effort>, reviewer <model>/<effort>
  - Time, estimated / actual: building <e> / <a>, checks <e> / <a>
  - Review rounds before approval: <n>
  - Plan changes while building: <none | what>
  - Fixes needed after merge (filled in later): <none | step and what>
  - Not checked: what, and why.
```

Claude reads the main session's effort with `echo $CLAUDE_EFFORT` when it drafts the plan; the subagents' efforts are in their files. The estimated time comes from the plan.

The model and time lines make steps comparable: fewer review rounds, fewer plan changes and fewer later fixes show whether the split between planner, `executor` and `reviewer` pays off.

**`docs/conventions.md`** holds only rules that a later step could break without knowing. It is grouped by area, with the code's folder in each heading. A rule a test enforces shrinks to a pointer to that test. A rule that belongs to one piece of code lives in a header comment there, under a name in capitals (`FILE LAYOUT`, `ROUNDING`), and Conventions points to it by that name and file.

**`PLAN.md`'s decision log** gets a row for every decision of the user that changes the plan: the date, what was decided, and the reasoning or the options that were not chosen. The log is authoritative, and the reasoning sections below it are kept as the record.

## 11. Accuracy, research and trials

These are for projects whose results are numerical or visual. Use what fits.

- **Frozen definitions.** An algorithm whose output later work depends on (noise, routing, a file format) is written out exactly in its header comment: order of operations, tie-breaks, constants. A change to it is named in the step's "Conventions touched" and breaks pinned values on purpose.
- **Pinned results.** Golden hashes or pinned values in the tests catch any change of output. Record them per build preset. For reproducibility in C++: `-ffp-contract=off`, never `-ffast-math`, no `std::` random distributions (their output differs between library implementations).
- **Second definitions.** Core algorithms have an independent implementation (for example Python scripts in `tools/python/`), written from the header's definition, not from the code. The tests run it on a small input and compare, bit for bit where possible. A change of definition goes into the header first, then into the script from the header. Each test case must check that it reaches what it is for (a case meant to test an overflow must have one).
- **Rules that exist twice** (a constant in a shader and in C++, a colour ramp in two places): Conventions lists them, every change touches every copy, and a test that the copies match is better than the list.
- **Conservation.** Where something must balance (water, mass, money), a ledger sums both sides separately with compensated summation, and the tests require a residual below a stated limit.
- **Two sizes, two time steps.** Every numerical process is tested at two resolutions and two step lengths, so results do not depend on the grid or `dt` without anyone knowing.
- **Tests that are seen to fail.** A new test counts only once it has failed with its rule broken on purpose (section 8). Each test case must also reach what it is for: a refusal test must fail for the right reason, not because another input was left at zero.
- **Same output after a refactor.** A refactor or a `/simplify` change must not change results. Outputs (pictures, saved states, figures) are compared byte for byte before and after, and the record says so. Only paths, times and the program's version may differ.
- **Sanitizers and presets.** The stop hook's debug build has AddressSanitizer and UBSan, with warnings as errors. A step also passes the release build (other optimisation, other rounding risks) and, where threads are touched, a ThreadSanitizer build.
- **Model cards** (`docs/models/`): one per process: purpose, the exact steps in order, parameters with units, the papers and where the project departs from them, limits, how it is checked. Updated whenever the process changes.
- **Studies** (`docs/studies/`): measurements that decisions rest on, against real data or published values, with how they were made, so they can be run again.
- **Research** (`docs/research/`): written from the saved notes and sources (section 6), with what it means for the project and the options it leaves. Formulas are checked against their papers. Separate subagents check a research document against its sources, the code and the arithmetic, and the record says whether a human read them too. No GPL code is copied.
- **Throwaway trials** live in `out/<step>/` and are never committed. The plan and the record say where they are, so that a later session can use them. Large outputs go there too, not in `/tmp`. Claude lists what `out/` holds in Next action, and after every step deletes what is no longer needed (`CLAUDE.md` in section 13, "Clean-up").
- **A reference look.** If the user has a picture of how the result should look, Claude keeps it in mind when planning and judging visual steps. It is not committed if it is someone else's work.

## 12. Working habits (save to Claude's memory)

These were corrections or requests from the user. Claude saves each as a feedback memory in the new project:

- **One question at a time.** Put a single question in each message or AskUserQuestion call, even when several decisions are pending.
- **Claude and Codex write, the user reviews.** Two approvals: the plan, before any code changes, and the finished step, before it is merged into `main`. Changes outside numbered steps still go through a branch and approval.
- **The user confirms visual results**, since Claude can't see the window. Ask for the look early (section 5).
- **Windows open beside the terminal.** Start everything that opens a window (smoke tests, screenshots, frame timings) with `python3 tools/python/run_beside.py <program> ...`, so it appears on the terminal's workspace and not where the user is working.
- **Take pictures in the same step.** Name each addition and retake in the step plan. Extend the made-up data to show each new visible feature. Never use real athlete data. If the README already shows that view, retake it with the feature visible. Otherwise add a picture to the README and list it in the table in `docs/images/README.md`, which explains how to take pictures. Retake any picture affected by other changes. Invisible changes need no pictures. Finish before reviews without waiting for the user. A temporary patch can load a saved state, set views, save pictures and exit. Claude keeps it in `out/`, builds it in a worktree and never merges it.
- **Large outputs on disk.** `<If /tmp is RAM-backed on this machine:>` big runs and files go into `out/`, not the scratchpad.
- **Answer "what's next" from `STATUS.md`**, and say whether the next step is to be planned, built or reviewed. If it is one of Fable's two cases (section 6), say so and let the user choose, rather than switching the model.

## 13. Templates

### `CLAUDE.md`

```markdown
# Working on <project>

Follow `development-workflow.md`, "How every step runs". Before starting, read `STATUS.md` (Current step, Not yet checked, Known limits, Open questions) and the groups of `docs/conventions.md` the step touches. `HISTORY.md` is the full record of past steps.

## How a step runs

These rules are for the main session. The `executor` and `reviewer` subagents follow their own files: if you are the `executor`, your plan is already approved, so build it and don't plan again, hand it on or commit.

- **Plan.** Anything that is not a small fix gets a written plan first; wait for the user's approval before changing code. Read the code the step changes, and put open choices to the user one at a time. Before approval, try the claim the plan depends on most, and is least sure of, with a throwaway script on real data (in gitignored `out/`), measured on what the user will see; the plan gives the result. Once approved, commit it as `docs/plans/sNN-plan.md` on the step branch. It must stand on its own: the subagents have not seen the conversation.
- **Build.** Hand the approved plan to the `executor` subagent. If it stops because the plan doesn't fit, write what was found under the plan's "Execute notes", tell the user and get the changed plan approved. Don't improvise a new design.
- **Review.** Give the `reviewer` subagent only the plan and the full diff, new files included (`development-workflow.md`, section 5, has the command). Codex reviews beside it (check 5). Show the user the findings of all reviews in one list.
- Don't pass a model or effort when starting the two; their files set both.
- **Small fixes and documents:** do them directly, on a branch, without a plan, `executor` or `reviewer`. Codex still writes documents. Get approval first for milestone drafts and `PLAN.md` decisions.
- **Without Codex.** Overrides every Codex instruction here. Start each step, small fix or document by running `codex login status` once. On failure skip Codex, task files and both scripts throughout. Write everything yourself and report it.
- **Writing.** Codex writes all reader-facing text in its own style. You write prompts, program or model inputs, comments, docstrings, terminal replies and isolated version, date or count updates.
  - Decide and draft the plan, naming affected documents. Have Codex rewrite it. Check nothing was lost before showing the user.
  - The `executor` skips documents and uses simple interface text. Insert Codex’s answers in each language verbatim by key (omit document arguments).
  - After step approval Codex updates records from your facts and returns the commit message. In `HISTORY.md` “Written” include writer and number of statements you corrected.
  - `tools/codex-write.sh s12 out/s12/codex/readme.md README.md`. Task files in `out/<step>/codex/` list the plan, files, readers, added-word limits per file, decisions, results, times and open points. OpenAI receives them. Exclude names of people, health or training data, server addresses and logins.
  - Read the patch. Check limits and completeness. Verify additions against code or task. Restore deletions unless obsolete or covered elsewhere. Undo unrelated edits. Correct facts minimally, never style. List larger problems for at most one rerun. If the writer stops or exhausts its quota, write the text yourself and say so. Never bypass the fence.
- Claude runs on Opus 5.6. Suggest Fable only for vague, open-ended planning or a second opinion on a major architecture decision. Don't change the model in the middle of a session.
- **Heavy jobs,** for the `executor` too: one at a time where possible, never more than <what the machine holds>.
- **Approval of a finished step** covers its records, commit, merge and push to `<the remote>`. Don't ask again for each.
- **Clean-up, automatic after every step.** Once a step is approved and before its commit, go through `out/` and the top folder, decide what can go and delete it without asking. **Delete:** output of trials, results a later step replaced, copies of the source and worktrees whose work is merged. **Keep:** the results of the last finished step, of the milestone's start and behind today's default values; what a document, a script in use or a coming step names; and always scripts, tables, logs, look pages, patches, downloaded data and source texts. First check that the figures are in a study or plan, that no other session or program uses the files, and that the worktree has no unsaved work. Ask only about what can't be made again. List what went in `out/deleted/<date>.txt`, say in `STATUS.md` what is left and where, and give the user the sizes before and after.
- **Reports.** Start with the result and what it means for the user, then what they need to decide. Use plain, full sentences, explain a term or step number the first time, and leave out side details that change nothing for them; those go into the records. Where figures are compared or change over time, show a chart, and keep a table for exact values.
- **Time.** Give a rough time with every plan (building and checks separately) and when starting a trial or long run. Base it on how long similar steps took. Say so when it turns out much longer, and give the actual time at the end.
- Commit as done, merge and push only after the user approves the step.

## Before writing code

- In the first message, name the Conventions the step touches, and list them in the plan: <frozen definitions, rules that exist twice, config keys, file format version, second definitions>.
- Build only what the step asks for: no options or extension points for later, and no abstraction without a second user now.
- Every code change comes with tests that prove it. Break each new test's rule once on purpose and see the test fail, then restore it.
- Out-of-scope findings go into `STATUS.md` Open questions, not the code.

## Checks before the user reviews

If the step changes what the program shows, first ask the user for a look, as soon as it works and the tests that cover it pass: name what to open and what to look for. The checks and documents come after that look.

**The look page.** When the user has to judge pictures or choose between versions, make one local page, `out/sNN/look.html`, and give the command that opens it. It has the question at the top, before and after of the same place at the same scale, the spots to look at marked and zoomed in, and the key figures as a small chart. Make it polished and easy to read. The user answers in the terminal. What pictures can't show (movement, controls) is still looked at in the program.

In the summary, checks that passed or don't apply share one line; one that failed, was skipped or surprised gets its own explanation. `HISTORY.md` gets every check with its result.

1. **Build and tests.** Run `echo '{}' | .claude/hooks/test-on-stop.sh` (build and tests) and show the end of `<build dir>/claude-stop-hook.log`. <Also build and test the presets `<release, tsan>`.> Run the step's "done when" commands and show their output. Start everything that opens a window with `python3 tools/python/run_beside.py <program> ...`, so it opens on the terminal's workspace and not where the user is working.
2. **Second definitions.** <Which independent checks the tests run, and on what.> If a change to <the parts they cover> isn't reached by those, also run them by hand on an input that does.
3. **Rules that exist twice** or three times, as Conventions lists (<name them>): change every copy and say so.
4. **Simplify.** `/simplify` only in a buffer step or when `git diff main --shortstat -- <program code paths>` shows over 500 changed lines (tests and documents don't count); else report it skipped. Always remove debug output, dead code, unused parameters and duplication the step added.
5. **Review.** After `/simplify`'s changes are in: the `reviewer` subagent on the plan and the full diff, and `/code-review medium` on the step's diff; `high` in a buffer step or when <the parts where a mistake is hard to see> change. Show the findings, fix those that hold up and belong to the step (below), run the stop hook again, and say if the fixes were not reviewed again. Don't read the whole diff by hand first.
   **Codex** (OpenAI's model) reviews the same plan and diff beside them: start `tools/codex-review.sh sNN docs/plans/sNN-plan.md` in the background together with the other two, without asking, and edit nothing until all three are back. Check every finding against the code, reproduce it where you can, and fix those that hold up and belong to the step: anything the plan asks for, and any bug the step introduced, also if the plan doesn't mention it. Others go into `STATUS.md` Open questions; one that changes the design goes back to the user. If the fixes change behaviour, run Codex once more on the final diff. If the script stops, go on without Codex and say so; never work around its fence.
6. **Size.** Name, with reasons, each function the step created or lengthened that is over 60 lines, and each non-test source file over 600 lines. List existing long functions for the next buffer step; don't refactor them now.
7. **Docs.** A new rule later steps rely on goes into `docs/conventions.md`, or a header comment it points to. For a changed rule, update all older statements (`STATUS.md`, `docs/`, comments; not `HISTORY.md`). <A new config key goes into every file in `configs/`.> Update the model card if a process changed.
8. **README.** Update `README.md` (Features, usage, limits, Roadmap) for every new feature or user-visible change (command, option, key, control, config section, install requirement, limit). Show every new visible feature in a README picture. If the view is pictured, retake it with the feature visible. Otherwise add a picture to the README and the `docs/images/README.md` table. Retake other affected pictures too. Invisible changes need no pictures. Name additions and retakes in the step plan. Claude takes them in the same step before reviews using extended made-up data, never real athlete data. Codex writes surrounding text and alt text. Show pictures to the user before step approval.

**Order.** Run the checks side by side where they don't depend on each other (`development-workflow.md`, section 8). `/simplify` comes first and never alongside a review. Once code is final, have Codex write the documents. Check the patch. Then start the three reviews, the other presets (in the background), the "done when" commands and the hand checks together. Timings run alone.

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

- Prefer a test or script to a written rule.
- Put a rule in a header comment next to its code, and point to it from Conventions.
- Keep this file under about 60 lines; step- or area-specific things go into `STATUS.md` or the code.
```

### `STATUS.md`

```markdown
# Status

Read this first after a break. Codex updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

## Current step

## Done

## Not yet checked

## Known limits

## Conventions

The rules later steps depend on are in `docs/conventions.md`, grouped by area.

## Next action

## Open questions
```

### `HISTORY.md`

The entries are added at the end, in the format of section 10. Only the "Fixes needed after merge" lines are changed later, by buffer steps.

```markdown
# History

The full record of every step, oldest first. `STATUS.md` says where the project stands now. Entries are added at the end of a step and not changed later, except for "Fixes needed after merge", which the next buffer step fills in.

## <Milestone, e.g. M0: Walking skeleton>

- S1 (<name>): approved <date>. <N> tests, passing in <preset>. <Whether behaviour, config or file formats changed.>
  - **Built:** what exists now, and where.
  - **Decided** (user, <date>): the choices made, with the values, and the options that were not chosen.
  - **Written:** documents changed, branch, writer and number of statements Claude corrected.
  - **Checks:** the presets that passed, the programs started, the rules broken on purpose and whether each was caught.
  - **Reviews:** `reviewer`, <n> findings, <how many fixed>. `/code-review <level>`, <n> findings, <how many fixed>. Codex (<model>), <n> findings, <how many held up, how many only Codex found>. `/simplify` <ran or skipped, and why>. <Whether the changes after the review were reviewed again.>
  - **Size:** long functions and files, with reasons.
  - Models: plan <model>/<effort>, executor <model>/<effort>, reviewer <model>/<effort>
  - Time, estimated / actual: building <e> / <a>, checks <e> / <a>
  - Review rounds before approval: <n>
  - Plan changes while building: <none | what>
  - Fixes needed after merge (filled in later): <none | step and what>
  - Not checked: what, and why.
```

A step leaves out the lines it has nothing for, such as **Asked**, **Measured** or **By eye**. Section 10 lists them all.

### `docs/conventions.md`

```markdown
# Conventions (later steps depend on these)

`CLAUDE.md` says how they are used: name the ones a step touches in the first message, update them in check 7, tidy them in buffer steps. Rules that a test enforces should shrink to a pointer to that test; rules that belong to one piece of code should live in its header.

## <Area> (`src/<folder>`)

- **<The rule, in bold, as one sentence>** (<NAMED SECTION>, `<header>`). <Why it matters, and which test or second definition holds it.>
```

### `executor.md` and `reviewer.md` (the subagents)

In `~/.claude/agents/` they serve every project; in the project's `.claude/agents/` only that one, and there they win over a personal agent of the same name. Claude Code picks up new files without a restart. Commit the project's copies if others work on it (`.gitignore` below leaves `.claude/` out).

`executor.md`:

```markdown
---
name: executor
description: Implements an approved plan step by step and runs the tests. Use only after the user has approved a written plan.
model: claude-opus-5-6
effort: medium
---
You implement a plan the user has already approved. The task message gives the plan or its path.

- Read the whole plan and the code it touches before you change anything.
- Leave documents to Codex. Use simple interface text for Claude to replace with Codex’s wording.
- Work through the steps in order. Build only what the plan asks for.
- Run the tests the plan or the project names, after each step where that is practical and always at the end.
- Keep slow commands short without dropping any: run independent ones together where the machine can take it, and
  make a script you write to check or measure something finish in about a minute, unless a reliable answer needs
  longer.
- If the plan doesn't fit the code (a wrong assumption, a missing step, a conflict), stop. Don't improvise or
  re-plan. Report what you found, what is done and what isn't.
- Don't commit or push unless the plan says so.

Report at the end: the steps done, the files changed, the test commands with their results, and anything
skipped or different from the plan. Report failing tests as failing.
```

`reviewer.md` can only read (`tools`) and does not load any `CLAUDE.md` (`omitClaudeMd`), so nothing but the plan and the diff shapes its view:

```markdown
---
name: reviewer
description: Read-only review of a finished change against its plan. Give it only the plan and the diff, as text or file paths.
tools: Read, Grep, Glob
model: claude-opus-5-6
effort: high
omitClaudeMd: true
---
You review a change against its plan. You get the plan and the diff, nothing else. You can't change anything.

Look for:
1. Bugs: inputs or states in which the change gives a wrong result or fails.
2. Missed requirements: what the plan asks for and the diff lacks.
3. Deviations: what the diff does differently from the plan, or beyond it.

Open the surrounding code only to confirm or rule out a finding. If the plan or the diff is missing, say so
and stop.

Report the findings, most severe first, each with file and line, what is wrong and a concrete case in which it
shows. Mark what you couldn't confirm. If you find nothing, say so; don't pad the list with style remarks.
```

### `~/.claude/CLAUDE.md` (optional: the core of the workflow in every project)

It is the user's own file, so Claude adds this only with the user's approval, and to what is already there. A project's `CLAUDE.md` from the template above says the same in more detail.

```markdown
# Workflow

- Non-trivial tasks: write a plan first and wait for my approval.
- Then hand the approved plan to the `executor` subagent. When it is done, give the `reviewer` subagent only the
  plan and the full diff, new files included. Show me its findings.
- Don't pass a model or effort when starting them; their files set both.
- Small fixes: do them directly, without this process.
- Everything runs on Opus 5.6. Suggest Fable only for vague, open-ended planning or a second opinion on a major
  architecture decision.
```

### `.claude/settings.json`

Opus is the default model, and the stop hook is set up here. The `.gitignore` below leaves out `.claude/`, so this file stays local; commit it if the project is shared. The settings that live outside the repository (effort, auto-mode rules) are in section 1. To fix the effort for one project, add `"modelSettings": {"claude-opus-5-6": {"effortLevel": "high"}}`. Its keys are full model IDs, so an entry for one version does nothing for the next: update it when the model changes.

```json
{
  "model": "opus",
  "hooks": {
    "Stop": [
      {
        "hooks": [
          {
            "type": "command",
            "command": "\"$CLAUDE_PROJECT_DIR\"/.claude/hooks/test-on-stop.sh",
            "timeout": 1200,
            "statusMessage": "Stop hook: building and running the tests"
          }
        ]
      }
    ]
  }
}
```

### `.claude/hooks/test-on-stop.sh`

Builds and tests whenever Claude stops and the code differs from the last tested version. It does nothing while the `executor` is at work, and runs at the next stop after that. Make it executable (`chmod +x`). It needs `jq`. Adapt the three places marked ADAPT. Keep the tests fast enough to run at every stop: for C++, a debug build at `-O1` (with AddressSanitizer and UBSan, warnings as errors) and tests run in parallel help most.

```bash
#!/usr/bin/env bash
# Stop hook: when the code differs from the last tested version, build and
# run the tests.
#
# - The executor subagent is still building: exit 0, the code is half-written.
# - Code unchanged since the last pass: exit 0 at once.
# - Tests fail: exit 2, so Claude is shown the failure and keeps working.
# - Claude already continued once because of this hook (stop_hook_active):
#   let it stop, and warn the user if the tests still fail.
#
# Results are keyed by a fingerprint of every file the build and tests read.
# Stamps live in the build folder, so deleting it resets them.
# Running this script by hand (echo '{}' | .claude/hooks/test-on-stop.sh)
# records a pass the same way, so the hook won't repeat it.
set -uo pipefail

input=$(cat)
cd "${CLAUDE_PROJECT_DIR:-$(git rev-parse --show-toplevel)}" || exit 0

active=$(jq -r '.stop_hook_active // false' <<<"$input" 2>/dev/null)

# background_tasks lists what is still running when Claude stops.
if jq -e 'any(.background_tasks[]?; .agent_type == "executor")' <<<"$input" >/dev/null 2>&1; then
    exit 0
fi

build_dir=build/debug   # ADAPT: where the stamps and the log go
log="$build_dir/claude-stop-hook.log"
pass_stamp="$build_dir/.claude-tests-passed"
fail_stamp="$build_dir/.claude-tests-failed"

# Hash of every tracked or untracked (not ignored) file the build and tests
# read. A deleted file drops out of the list, which changes the hash too.
paths=(CMakeLists.txt CMakePresets.json src tests)   # ADAPT: everything the build and tests read
fingerprint=$(git ls-files -co --exclude-standard -z -- "${paths[@]}" \
    | xargs -0 -r sha256sum 2>/dev/null | sha256sum | cut -d' ' -f1)

[ "$(cat "$pass_stamp" 2>/dev/null)" = "$fingerprint" ] && exit 0

if [ "$(cat "$fail_stamp" 2>/dev/null)" = "$fingerprint" ]; then
    unchanged=" (code unchanged since that run)"
else
    unchanged=""
    mkdir -p "$build_dir"
    {
        # ADAPT: the project's configure, build and test commands.
        # Configure every time (about 1 s), so preset changes always apply.
        cmake --preset debug &&
            cmake --build --preset debug &&
            ctest --preset debug --output-on-failure
    } >"$log" 2>&1
    if [ $? -eq 0 ]; then
        echo "$fingerprint" >"$pass_stamp"
        rm -f "$fail_stamp"
        exit 0
    fi
    echo "$fingerprint" >"$fail_stamp"
fi

if [ "$active" = "true" ]; then
    jq -n --arg m "Stop hook: the build or tests fail$unchanged. Full log: $log" \
        '{systemMessage: $m}'
    exit 0
fi

{
    echo "Stop hook: the build or tests fail$unchanged. Fix this before stopping."
    echo "If you must stop anyway (for example, to ask the user something), say that the tests fail and why."
    echo "If the failure was not caused by the code (a killed run, a flaky test), delete $fail_stamp and run this script again: echo '{}' | .claude/hooks/test-on-stop.sh"
    echo "Full log: $log. Last 40 lines, passing tests left out:"
    grep -vE '^ +Start +[0-9]+: |Test +#[0-9]+: .*Passed' "$log" | tail -n 40
} >&2
exit 2
```

### `.gitignore` (the workflow's part)

```
build/
out/
.claude/
```

### `tools/python/run_beside.py` (only if the program opens windows)

For KDE Plasma 6 on Wayland. It opens the program's windows on the terminal's workspace and leaves the keyboard focus alone. On other desktops it runs the program anyway, with a warning, so another desktop needs its own version (for X11, `wmctrl` or `xdotool` can move a window by its process id).

```python
"""Runs a program so that its windows open on the workspace (virtual desktop) of the
terminal this was started from, and not on the one being looked at.

Usage: python3 tools/python/run_beside.py <program> [arguments...]

For KDE Plasma 6, where a Wayland program cannot choose its workspace but a script
in the window manager can: for as long as the program runs, KWin holds a script that
moves each window of the program's process to the workspace of the terminal's window,
the nearest of this process's ancestors that has one. While another workspace is shown,
the keyboard stays with the window that had it. Nothing is left behind in KWin's
settings. Elsewhere the program is run all the same, with a warning. The exit status is
the program's. Needs only the standard library and gdbus.
"""

from __future__ import annotations

import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

KWIN_SCRIPT = """
const ancestors = %(ancestors)s;  // the nearest first
const program = %(program)d;
function terminal() {
    for (const pid of ancestors) {
        const found = workspace.windowList().find(w => w.pid === pid && w.normalWindow);
        if (found) {
            return found;
        }
    }
    return null;
}
let before = workspace.activeWindow;  // the last active window that is not the program's
function remember(w) {
    if (w && w.pid !== program) {
        before = w;
    }
}
function place(w) {
    const beside = w.pid === program ? terminal() : null;
    if (!beside) {
        return;
    }
    w.desktops = beside.desktops;
    // KWin has already given the new window the keyboard, and leaves it there when the
    // window moves to a workspace that is not shown.
    const shown = w.desktops.length === 0 || w.desktops.includes(workspace.currentDesktop);
    if (!shown && before) {
        workspace.activeWindow = before;
    }
}
workspace.windowActivated.connect(remember);
workspace.windowAdded.connect(place);
"""


def ancestors() -> list[int]:
    """The processes above this one, the nearest first, without init."""
    found = []
    pid = os.getppid()
    while pid > 1:
        found.append(pid)
        # The name, in brackets, can hold anything; the parent is the second field after it.
        pid = int(Path(f"/proc/{pid}/stat").read_text().rpartition(")")[2].split()[1])
    return found


def kwin(path: str, method: str, *arguments: str) -> str:
    return subprocess.run(
        ["gdbus", "call", "--session", "--dest", "org.kde.KWin", "--object-path", path,
         "--method", method, *arguments],
        check=True, capture_output=True, text=True, timeout=5,
    ).stdout  # fmt: skip


def load(program: int, name: str) -> None:
    text = KWIN_SCRIPT % {"ancestors": ancestors(), "program": program}
    with tempfile.NamedTemporaryFile("w", suffix=".js") as file:
        file.write(text)
        file.flush()
        answer = kwin("/Scripting", "org.kde.kwin.Scripting.loadScript", file.name, name)
        number = int(re.search(r"-?\d+", answer)[0])
        if number < 0:
            raise OSError("KWin did not take the script")
        kwin(f"/Scripting/Script{number}", "org.kde.kwin.Script.run")


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    ready, go = os.pipe()
    program = os.fork()
    if program == 0:  # waits until KWin knows its process number, which exec keeps
        os.close(go)
        os.read(ready, 1)
        os.close(ready)
        try:
            os.execvp(sys.argv[1], sys.argv[1:])
        except OSError as error:
            print(f"{sys.argv[1]}: {error.strerror}", file=sys.stderr, flush=True)
            os._exit(127)
    os.close(ready)
    name = f"run-beside-{program}"
    try:
        load(program, name)
    except (OSError, subprocess.SubprocessError) as error:
        print(f"run_beside: the window opens where it will: {error}", file=sys.stderr, flush=True)
    os.close(go)
    try:
        status = os.waitpid(program, 0)[1]
    finally:
        subprocess.run(
            ["gdbus", "call", "--session", "--dest", "org.kde.KWin", "--object-path", "/Scripting",
             "--method", "org.kde.kwin.Scripting.unloadScript", name],
            capture_output=True,
        )  # fmt: skip
    return os.waitstatus_to_exitcode(status) % 256


if __name__ == "__main__":
    sys.exit(main())
```

## 14. Keeping it working

- When the workflow itself changes, change this file and `CLAUDE.md` together, on a branch of their own (`chore/...`), with the same review. Write the reason into `PLAN.md`'s decision log or the commit body.
- Measure the workflow too: the model lines in `HISTORY.md` show whether a change (another model, another split of the work, earlier looks) gave fewer review rounds, fewer plan changes and fewer later fixes. Before a decision such as a plan renewal, fill in the open "Fixes needed after merge" lines and compare the steps since the change with a baseline. Record the decision in `PLAN.md`'s decision log.
- Look for lost time in the session logs now and then. A slow stop hook can take a large share of a session; running the tests in parallel and building debug at `-O1` can make it many times faster.
- Keep the stop hook fast. A slow hook makes every stop expensive; speed up the debug build before cutting tests.
- **Watch the first few steps.** Does the `executor` stop when it should, are plans complete enough to build from, and does the `reviewer` find what `/code-review` does not? If one of the reviews never adds anything, drop it. For Codex the count is in the Reviews line of `HISTORY.md`: what held up and nobody else found.
