# Development workflow

How a project is built with Claude Code in small, reviewed steps. Claude writes the code and the user reviews it. Each step is planned in one session, on one model, and built in another session, on another model. This file is the whole workflow, taken from the landmotun project (a C++ terrain simulator, December 2026) and made general. Places to adapt are written `<like this>`.

## 1. Setting it up in a new project

1. Copy this file to the root of the new repository as `development-workflow.md`.
2. Start Claude Code there and say: "Set up the workflow in `development-workflow.md`."
3. Claude then:
   - creates the files of section 3 from the templates in section 13 and fills in the places marked `<like this>`, asking one question at a time where it cannot know the answer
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

- the saved effort per model: `/model fable`, then `/effort high`; `/model opus`, then `/effort high` (section 6)
- in auto mode, rules that let the build and test commands run in this project without a prompt, so that checks can run in the background: in `~/.claude/settings.json`, `autoMode.allow`, for example `"Bash(ctest:*) in <project path>"` and `"Bash(cmake --build:*) in <project path>"`
- the programs the workflow needs: `jq` for the hook, `gdbus` for `run_beside.py`, and the build tools
- access to the models the workflow names. If the user's plan has no Fable, plan sessions run on Opus `high` and the model lines in `HISTORY.md` say so.

What must be adapted per project:

- the build and test commands (the stop hook and check 1), and the build presets checked beside the stop hook's (landmotun: release, and a ThreadSanitizer build)
- the paths the build and tests read (the stop hook's fingerprint)
- the test framework, and how many builds the machine can run at once (section 8, "Order")
- which checks apply: independent second implementations (check 2), rules that exist more than once (check 3), config files and model cards (check 7), pictures in the README (check 8)
- when a review runs at `high` (check 5): the parts of the code where a mistake is hard to see
- the paths that count towards the `/simplify` limit (check 4): program code, not tests and documents
- whether the program opens a window (the early look, `run_beside.py`)
- the remote, and whether `main` is pushed to it.

A new project with no code yet starts with a plan session that writes `PLAN.md` (the architecture, the decisions and the milestones), then one that writes `IMPLEMENTATION.md` (the first milestones split into steps, starting with a Step 0 for one-time setup). Both are documents only, so each plan session writes them itself (section 5, "One session is enough").

## 2. Principles

- **Claude writes, the user reviews.** Nothing is merged into `main` until all tests pass and the user has approved the review.
- **One step, one branch, one review.** `main` always builds and passes.
- **Plan, then build.** A strong model plans in plan mode and writes the plan to a file. Another model builds from that file without planning again.
- **Try before deciding.** The claim a plan depends on most, and is least sure of, is tried on real data before the plan is approved.
- **Say what was not checked.** Every summary names what was not checked and why. Unchecked things go into `STATUS.md` and a buffer step closes them.
- **The user sees what Claude cannot.** Claude can't see a window. The user confirms anything visual, and is asked for the look as early as possible.
- **One question at a time.** Decisions are put to the user singly, each with a recommendation.
- **Build only what is asked.** No options or extension points for later, and no abstraction without a second user now. Findings outside the step's scope go into `STATUS.md` Open questions, not into the code.
- **Every code change has tests.** A step that changes code adds or changes the tests that prove what it does, and each new test is seen to fail when the rule it checks is broken on purpose. Only a step that changes no code (documents, settings) has none.
- **A test beats a written rule.** A rule lives next to its code and is pointed to from elsewhere.
- **Clean up, then review, and run the rest side by side.** `/simplify` comes before `/code-review`, so the review sees the code that will be merged. The other checks don't wait for each other (section 8).
- **Judge against reality.** Results are compared with published formulas, real data or an independent implementation, not only with themselves.

## 3. The files

| File | Holds | Who changes it |
|---|---|---|
| `PLAN.md` | The decided architecture: a decision log at the top (authoritative), the reasoning below, the milestones and their checks, the risks | A plan session, when a decision is made |
| `IMPLEMENTATION.md` | Every near milestone split into steps of one session each (format in section 4), later milestones in outline, and a table of how each milestone is confirmed | A plan session, when a milestone is drafted |
| `STATUS.md` | Where the project stands. Read first after a break (section 10) | Claude, at the end of every step |
| `HISTORY.md` | The full record of every step, added at the end (section 10). Never rewritten, except for the "Fixes needed after merge" lines | Claude, when a step is approved; buffer steps fill in later fixes |
| `CLAUDE.md` | The rules every session must follow: sessions, checks before review, buffer steps. Loaded automatically, so kept under about 60 lines | Rarely, on a branch of its own |
| `development-workflow.md` | This file: how sessions run, models, the plan file, records, templates | Rarely, together with `CLAUDE.md` |
| `docs/conventions.md` | Rules later steps depend on, grouped by area so that a session reads only the groups its step touches | Check 7; tidied in buffer steps |
| `docs/plans/sNN-plan.md` | The plan of one step, handed from the plan session to the execute session (template in section 7) | The plan session; "Execute notes" by the execute session |
| `docs/models/<process>.md` | A model card per process or algorithm: purpose, the exact steps, parameters and units, limits, how it is checked | Check 7, when the process changes |
| `docs/studies/<name>.md` | Measurements that a decision rests on: resolution and time-step studies, comparisons with real data, tuned values | The step that measures |
| `docs/research/<topic>.md` | What the literature says on a question, written from saved notes and sources, with what it means for the project | A plan session that researches |
| `docs/images/` and its `README.md` | The README's pictures and exactly how to retake each (settings, camera, capture, output format) | Check 8 |
| `README.md` | What the project does and how to use it, for a reader who knows nothing of the steps: features, usage, limits, roadmap | Check 8 |
| `.claude/settings.json`, `.claude/hooks/test-on-stop.sh` | The default model and effort, and the hook that builds and tests before Claude stops | Rarely |
| `out/` (gitignored) | Throwaway scripts, runs, pictures, worktrees and downloaded sources of the plan sessions and studies, one folder per step (`out/s47a/`, `out/valley/`) | Any session; the user decides when it goes |

## 4. Milestones and steps

- **A milestone** is something usable when done, with a check that can be measured. `PLAN.md` lists them. Each ends with a buffer step and a git tag (`m0`, `m1`, ...).
- **A step** (S1, S2, ...) is sized so that the user can review and check it in one session of one to two hours.
- **Only the next milestone is split into steps.** Later ones stay in outline under "Later milestones" in `IMPLEMENTATION.md` until the one before is done.
- **A buffer step ends every milestone**: a review of what was built, with no new features (section 9). A short buffer step ("check-up") can close the built part of a milestone that is paused.
- **A step added between two others** gets a name instead of a number: "Speed step (between S28 and S29)", "AF1", "Speed 2a". A step split in two keeps its number with a letter (S47, S47a).
- **A step can be postponed** with a start condition that says when it comes back ("waits until the simulation makes gravel valley floors"), and **a milestone can be paused**: its steps keep their names and drafts. Both are decisions of the user, recorded in `PLAN.md`'s decision log.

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

## 5. How every session runs

A step takes two sessions, each on one model: a plan session, then an execute session.

**Plan session**
1. Start `claude --model fable`, enter plan mode and tell Claude which step to plan: "plan S12".
2. Claude reads `STATUS.md`, the step in `IMPLEMENTATION.md`, the groups of `docs/conventions.md` it touches and the code it changes. Its first message names the conventions it touches: frozen definitions, rules that exist twice, config keys, file format versions, second definitions.
3. You discuss the plan until you approve it. The step's "Decide at the start" choices are made here, one question at a time, each with Claude's recommendation.
4. Before you approve, Claude tries the claim the plan depends on most, and is least sure of, with a throwaway script or program on real data, in `out/<step>/`. It is measured on what the user will see (the real map, the real view), not on a toy. The plan gives the result under Approach, "What was tried". If the trial needs a changed program, Claude builds it in a worktree of its own (`git worktree add --detach out/<step>/wt main`) and keeps the change as a patch (`out/<step>/<name>.patch`). It removes the worktree afterwards.
5. A trial can show that the step should not be built as drafted. Then the user chooses how to go on (postpone, split, change the step), and the session writes that decision into the documents instead of a plan file.
6. Claude leaves plan mode, creates the branch `step/sNN-name` from `main`, writes the plan to `docs/plans/sNN-plan.md` and commits it on that branch. It changes no code.

**Execute session**
1. Start a fresh `claude` (the project settings choose Opus) and say which step to do: "do S12".
2. Claude reads `CLAUDE.md`, `STATUS.md` and the plan file, and names the conventions the plan file lists. If `main` has moved since the plan was written, it rebases the step branch onto `main` and tells you if a file the plan names has changed. It checks that the branch builds and all tests pass before it changes anything.
3. Claude implements the plan without planning again:
   - It writes the code and tests for that step only, with no unrequested extras. Every new or changed behaviour gets a test, as the plan's Tests section lists, and each new test is seen to fail once with its rule broken on purpose (section 8).
   - Where there is something to look at (a window, a picture), it asks you for a look as soon as the change works and the tests that cover it pass: it names what to open and what to look for. The long checks and the documents come after that look.
   - It runs the checks of `CLAUDE.md` (section 8) and reports each with its result.
4. If the plan proves wrong (a test can't pass as planned, a file turns out different, a number is off), Claude stops. It writes what it found under "Execute notes" in the plan file, commits the work so far on the step branch and tells you. A short plan session reads the notes and `git diff main`, adds a second round to the plan file and says which of that work stays. A fresh execute session continues from there. Claude does not improvise a new design.

**You review**
- Claude summarises the change and says what most deserves close reading, and what was not checked and why.
- You read the diff (`git diff main`), run the program, ask questions and request changes. Each round of changes is one more "review round" in the record.
- When you approve, Claude:
  1. updates `STATUS.md` and adds the step's full record to the end of `HISTORY.md` (section 10)
  2. commits on the step branch
  3. merges into `main` with a merge commit (`git merge --no-ff`, message "Merge <step>: <what it did>")
  4. pushes `main` to `<the remote>`, plus the new tag if the step ends a milestone. Step branches stay local.

**One session is enough** for work that needs no plan file:
- documents, the README, small fixes and renames, in an execute session (Opus, `medium`)
- a milestone draft or a `PLAN.md` decision, in a plan session, which then writes those documents itself.

Such a session first checks that `main` builds and all tests pass. It works on its own branch (`docs/...`, `chore/...`, `plan/...`, `fix/...`) and ends with the same review, commit and merge.

**A buffer step has both sessions** (section 9).

**If a step doesn't finish:** the step branch stays unmerged, and `STATUS.md` on that branch says where it stopped. `main` always builds and passes.

**If a plan session pauses** (research done, trials not run): Claude commits what exists on the `plan/...` branch and writes a "Next action" in `STATUS.md` that a fresh session can continue from alone. It says what is done, which documents to read first, which scripts, patches, worktrees and runs exist in `out/` and how they were made, what each remaining trial runs and measures, what counts as success, and the order of what is left.

**After a break:** ask Claude "what's the next step?". Claude reads `STATUS.md` (Current step, Next action) and `git log`, lists the branches not merged into `main` (a planned step has its plan file on one) and the worktrees, and says which model and session kind the next step needs.

**Commits:** the subject names the step and what it did ("S47c: the ground follows the flow on large cells too"), with a body of short bullets and the attribution lines. Claude commits only on a branch, and merges only after approval.

## 6. Models, effort and usage

| Work | Model | Effort | Session |
|---|---|---|---|
| Planning a step (approach, files, risks, tests, "done when") | Fable | `high` | Plan |
| Milestone drafts, buffer-step reviews, `PLAN.md` decisions | Fable | `high`, `xhigh` if the design is open | Plan |
| Hard open problems | Fable | `xhigh` | Plan |
| Implementing a step, tests, the checks of `CLAUDE.md` | Opus | `high` | Execute |
| Docs only, README, small fixes, renames | Opus | `medium` | Execute |
| A bug that two Opus attempts did not fix | Fable | `high` | Plan (diagnosis only) |

- **Never `max` effort:** it overthinks and uses up the limit.
- **Effort is saved per model,** so set it once: `/model fable`, then `/effort high`; `/model opus`, then `/effort high`. Press `s` in the `/effort` slider to change it for one session only (`medium` for a docs-only session) without changing the saved level.
- **One model per session.** Don't switch with `/model` in the middle of a session: the next reply rereads the whole history without the cache. The plan goes from the Fable session to the Opus session through the plan file instead.
- **Advisor off.** landmotun tried Fable as an advisor to Opus in execute sessions and turned it off; steps built without it were no worse. To try it, put `"advisorModel": "fable"` in `.claude/settings.json`.
- **Usage limits.** Fable uses the weekly limit faster than Opus, and everything shares one pool. Let Fable take at most half of it. Check `/usage` after each session until the pattern is known. When Fable's half runs out, plan sessions wait or run on Opus `high` (say so in the model lines). Don't buy usage credits for routine planning.
- **Subagents** do broad reading and research (papers, other projects' methods) in parallel. They save their notes to `out/<topic>/notes/` and the texts they read to `out/<topic>/sources/`. The planner writes the research document from those, and the record says if the sources were not read again by the planner or a human.
- **Checks run side by side** in execute sessions (section 8, "Order"): long builds and test runs as background commands, reading checks by subagents, while Claude goes on with the next check or the documents. `/simplify` and `/code-review` each start several reviewers of their own.

## 7. The plan file

Path: `docs/plans/sNN-plan.md`. The plan session commits it on the step branch, so it merges with the step and plans stay comparable later. The execute session follows it and changes only "Execute notes".

```markdown
# SNN plan: <name>

Planned by: Fable, effort <level>, <date>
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

## Changes
File by file: what is added or changed. New functions with their signature and purpose.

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
Filled in by the execute session only: where reality differed from the plan. A second round of the plan, if one was needed, goes below it, dated.
```

## 8. Checks before the user reviews

They are in `CLAUDE.md` (template in section 13), because every session loads it. In short:

- **Tests come with the code.** Every step that changes code adds or changes the tests that prove its new behaviour: unit tests (landmotun: Catch2), or check scripts the test run starts. Each new test is seen to fail once: Claude breaks the rule it checks on purpose (a changed constant, a skipped branch, the old rule back), runs the test, sees it fail, and restores the code. A test that passes with the rule broken proves nothing. What only the screen shows also gets a check the program runs itself where one can see it (landmotun: a scene in `--check-shading`, a check in `--smoke`). The record says which rules were broken and that each was caught. A step that changes no code (documents, settings) has no new tests and says so.
- **The look first.** If the step changes what the program shows, ask for the user's look as soon as it works and the tests that cover it pass. Name what to open and what to look for.
- Then the summary lists every check with its result, and "not affected" where it does not apply:
  1. **Build and tests**: the stop hook run by hand, the other build presets (landmotun: release, and tsan where threads are touched), and the step's "done when" commands, with their output. Programs that open a window are started beside the terminal (`run_beside.py`, section 13), not where the user is working.
  2. **Second definitions**: an independent implementation that must agree with the main one, run by the tests, and by hand where the tests do not reach the change.
  3. **Rules that exist twice**: every copy changed, and said so.
  4. **Simplify**: `/simplify` only in a buffer step or above 500 changed lines of program code, and always before the review; always remove debug output, dead code, unused parameters and duplication the step added. Its changes must not change results: outputs are compared before and after.
  5. **Review**: `/code-review medium` after the simplify changes are in; `high` in buffer steps and where mistakes are hard to see. Fix findings that hold up. The fixes are tested again; they are reviewed again, or the record says they were not.
  6. **Size**: functions over 60 lines and source files over 600 lines, named with reasons; existing ones are listed for the next buffer step, not refactored now.
  7. **Docs**: conventions, every older statement of a changed rule, config files, model cards.
  8. **README**: features, usage, limits, roadmap; pictures retaken in the same step when what they show changes.
- Then: what most deserves close reading, and what wasn't checked and why.

**Order, and what runs side by side.** The checks are numbered for the summary, not as a queue. Only a few depend on each other:

1. **The look**, if the step changes what the program shows. The tests that cover the change pass first.
2. **`/simplify`**, if it runs. It changes code, so the review and the final builds wait for it. Meanwhile Claude drafts the documents and the README (checks 7 and 8), which its small changes rarely touch.
3. **Once the code is final for review** (after `/simplify`, or at once if it is skipped), start together:
   - `/code-review` (check 5)
   - the other presets' builds and tests, as background commands, each in its own build folder
   - the "done when" commands, and the second definitions by hand (check 2)
   - size (check 6) and rules that exist twice (check 3): Claude, or a subagent, reads the diff
   - the pictures (check 8), if what they show changed.
4. **After the review's fixes:** the stop hook again; the other presets and the hand checks again where the fixes touch what they run; then the summary.

Never at the same time: `/simplify` and `/code-review` (the review must see the code that is merged, and two tools editing the same files overwrite each other); timings (landmotun: `--frame-times`, `speed_compare.py`) and anything else, since a build beside them makes their numbers wrong; more builds than the machine holds (landmotun: two on 8 cores and 32 GB, as each test run already uses all 8 cores).

## 9. Buffer steps

A buffer step ends every milestone. It has both sessions:

- **Plan session** (Fable): does what is done by reading, and sorts the Not-yet-checked entries into those the user must try and those Claude checks.
  - **Complexity**: the largest files and functions, duplication and dead code; it proposes refactors for the user to approve.
  - **Rules that exist twice**: can a copy go, or can a test check that the copies match?
  - **Conventions**: stale entries, overlaps, and test-enforced rules that can shrink to a pointer to the test.
  - **Plan drift**: what was built, compared with `PLAN.md`'s decision log.
- **Execute session** (Opus): checks the entries, does the approved refactors (bit for bit: behaviour must not change), runs checks 1 to 8 with `/simplify` and `/code-review high`, and:
  - **Not yet checked**: every entry is checked (the user tries what must be seen, in as few sittings as possible), moved to Known limits with a reason, or deleted. None carries over unexamined. Report what closed and what remains.
  - **Later fixes**: fills in "Fixes needed after merge" in `HISTORY.md` for every step since the last buffer step, from `git log` and the later entries: none, or which step fixed what.
  - Open questions lists what was left long on purpose.
- At the end: the user reviews the whole milestone, `main` is tagged, and the next milestone is drafted (a plan session).

## 10. Records

**`STATUS.md`** is read first after a break. Its sections:

- **Current step**: a paragraph per recent step, newest first: what it did, where the rules now live (named sections of headers, documents), and what the user decided. A new decision that overrides older paragraphs says so.
- **Done**: one line a step: `- SNN: what it did. N tests. Approved <date>.`
- **Not yet checked**: what a step could not check (by eye, at other sizes, other inputs), with the step's name. A buffer step empties it.
- **Known limits**: what is accepted as it is, each with its reason and where it was measured.
- **Conventions**: a pointer to `docs/conventions.md`.
- **Next action**: exactly what the next session does, with which model and effort, and what to read first (section 5).
- **Open questions**: findings outside a step's scope, ideas a review left, measurements for later.

**`HISTORY.md`** gets one entry per step, added at the end and not changed later, except for "Fixes needed after merge":

```markdown
- SNN (<name>): approved <date>. <N> tests, passing in <preset>. <Whether behaviour, config or file formats changed.>
  - **Asked** (user): what the user asked for, if the step was not a drafted one.
  - **Built:** what exists now, and where.
  - **Decided** (user, <date>): the choices made, with the values, and the options that were not chosen.
  - **Measured** / **Found:** numbers and surprises, with the command, script or document they come from.
  - **Written:** the documents changed, on which branch.
  - **By eye** (user, <date>): what the user looked at, and what they found.
  - **Checks:** the presets that passed, the programs started (smoke, shading, timings), the rules broken on purpose and whether each was caught, outputs before and after a refactor or `/simplify`; what was run beyond the tests.
  - **Reviews:** `/code-review <level>`, <n> findings, <how many fixed and what was left>. `/simplify` <ran or skipped, and why>. <Whether the changes made after the review were reviewed again.>
  - **Size:** long functions and files, with reasons.
  - Models: plan Fable/<effort>, execute Opus/<effort>, advisor <off|on>
  - Review rounds before approval: <n>
  - Plan changes during execute: <none | what>
  - Fixes needed after merge (filled in later): <none | step and what>
  - Not checked: what, and why.
```

The four model lines make steps comparable: fewer review rounds, fewer plan changes and fewer later fixes show whether the split between models pays off.

**`docs/conventions.md`** holds only rules that a later step could break without knowing. It is grouped by area, with the code's folder in each heading. A rule a test enforces shrinks to a pointer to that test. A rule that belongs to one piece of code lives in a header comment there, under a name in capitals (`THE FLOW FACETS`, `ROUNDING`), and Conventions points to it by that name and file.

**`PLAN.md`'s decision log** gets a row for every decision of the user that changes the plan: the date, what was decided, and the reasoning or the options that were not chosen. The log is authoritative, and the reasoning sections below it are kept as the record.

## 11. Accuracy, research and trials

These grew in landmotun because its results are numerical and visual. Use what fits.

- **Frozen definitions.** An algorithm whose output later work depends on (noise, routing, a file format) is written out exactly in its header comment: order of operations, tie-breaks, constants. A change to it is named in the step's "Conventions touched" and breaks pinned values on purpose.
- **Pinned results.** Golden hashes or pinned values in the tests catch any change of output. Record them per build preset. For reproducibility in C++: `-ffp-contract=off`, never `-ffast-math`, no `std::` random distributions (their output differs between library implementations).
- **Second definitions.** Core algorithms have an independent implementation (landmotun: Python scripts in `tools/python/`), written from the header's definition, not from the code. The tests run it on a small input and compare, bit for bit where possible. A change of definition goes into the header first, then into the script from the header. Each test case must check that it reaches what it is for (a case meant to test lakes must have lakes).
- **Rules that exist twice** (a constant in a shader and in C++, a colour ramp in two places): Conventions lists them, every change touches every copy, and a test that the copies match is better than the list.
- **Conservation.** Where something must balance (water, mass, money), a ledger sums both sides separately with compensated summation, and the tests require a residual below a stated limit.
- **Two sizes, two time steps.** Every numerical process is tested at two resolutions and two step lengths, so results do not depend on the grid or `dt` without anyone knowing.
- **Tests that are seen to fail.** A new test counts only once it has failed with its rule broken on purpose (section 8). Each test case must also reach what it is for: a refusal test must fail for the right reason, not because another input was left at zero.
- **Same output after a refactor.** A refactor or a `/simplify` change must not change results. Outputs (pictures, saved states, figures) are compared byte for byte before and after, and the record says so. Only paths, times and the program's version may differ.
- **Sanitizers and presets.** The stop hook's debug build has AddressSanitizer and UBSan, with warnings as errors. A step also passes the release build (other optimisation, other rounding risks) and, where threads are touched, a ThreadSanitizer build.
- **Model cards** (`docs/models/`): one per process: purpose, the exact steps in order, parameters with units, the papers and where the project departs from them, limits, how it is checked. Updated whenever the process changes.
- **Studies** (`docs/studies/`): measurements that decisions rest on, against real data or published values, with how they were made, so they can be run again.
- **Research** (`docs/research/`): written from the saved notes and sources (section 6), with what it means for the project and the options it leaves. Formulas are checked against their papers. Separate subagents check a research document against its sources, the code and the arithmetic, and the record says whether a human read them too. No GPL code is copied.
- **Throwaway trials** live in `out/<step>/` and are never committed. The plan and the record say where they are, so that a later session can use them. Large outputs go there too, not in `/tmp`. Claude lists what `out/` holds in Next action and asks the user before deleting old runs.
- **A reference look.** If the user has a picture of how the result should look, Claude keeps it in mind when planning and judging visual steps. It is not committed if it is someone else's work.

## 12. Working habits (save to Claude's memory)

These were corrections or requests from the user. Claude saves each as a feedback memory in the new project:

- **One question at a time.** Put a single question in each message or AskUserQuestion call, even when several decisions are pending.
- **Claude writes, the user reviews.** Commit and merge into `main` only after the user approves. Changes outside numbered steps still go through a branch and approval.
- **The user confirms visual results**, since Claude can't see the window. Ask for the look early (section 5).
- **Windows open beside the terminal.** Start everything that opens a window (smoke tests, screenshots, frame timings) with `python3 tools/python/run_beside.py <program> ...`, so it appears on the terminal's workspace and not where the user is working.
- **Retake pictures in the same step.** When a change alters what a picture in `docs/images/` shows, retake it before the review. Don't leave it "to be retaken with the user". `docs/images/README.md` says how. A temporary patch that loads a saved state, sets the views, saves the pictures and exits lets Claude retake them alone. It is kept in `out/`, built in a worktree, and never merged.
- **Large outputs on disk.** `<If /tmp is RAM-backed on this machine:>` big runs and files go into `out/`, not the scratchpad.
- **Answer "what's next" from `STATUS.md`**, and say which model and session kind the next step needs. A session on the wrong model says so rather than switching.

## 13. Templates

### `CLAUDE.md`

```markdown
# Working on <project>

Follow `development-workflow.md`, "How every session runs". Before starting, read `STATUS.md` (Current step, Not yet checked, Known limits, Open questions) and the groups of `docs/conventions.md` the step touches. `HISTORY.md` is the full record of past steps.

## Two sessions per step

A step is planned in one session and built in another. `development-workflow.md` has the models, effort levels, plan file template and usage limits.

- **Plan session** (Fable, plan mode): also read the code the step changes and agree the plan with the user. Before it is approved, try the claim it depends on most, and is least sure of, with a throwaway script on real data (in gitignored `out/`), measured on what the user will see; the plan gives the result. Then leave plan mode, write only `docs/plans/sNN-plan.md` and commit it on the step branch. No code changes. A milestone draft or `PLAN.md` decision is the exception: write those documents, on their own branch.
- **Execute session** (Opus): also read `docs/plans/sNN-plan.md`. Follow it and don't plan again. If it proves wrong, stop, write what was found under its "Execute notes" and tell the user.
- Asked to build a numbered step that has no plan file: say so before writing code.
- Don't change the model in the middle of a session.

## Before writing code

- In the first message, name the Conventions the step touches (in an execute session, from the plan file): <frozen definitions, rules that exist twice, config keys, file format version, second definitions>.
- Build only what the step asks for: no options or extension points for later, and no abstraction without a second user now.
- Every code change comes with tests that prove it. Break each new test's rule once on purpose and see the test fail, then restore it.
- Out-of-scope findings go into `STATUS.md` Open questions, not the code.

## Checks before the user reviews

If the step changes what the program shows, first ask the user for a look, as soon as it works and the tests that cover it pass: name what to open and what to look for. The checks and documents come after that look.

The summary lists every check with its result, "not affected" where it doesn't apply.

1. **Build and tests.** Run `echo '{}' | .claude/hooks/test-on-stop.sh` (build and tests) and show the end of `<build dir>/claude-stop-hook.log`. <Also build and test the presets `<release, tsan>`.> Run the step's "done when" commands and show their output. Start everything that opens a window with `python3 tools/python/run_beside.py <program> ...`, so it opens on the terminal's workspace and not where the user is working.
2. **Second definitions.** <Which independent checks the tests run, and on what.> If a change to <the parts they cover> isn't reached by those, also run them by hand on an input that does.
3. **Rules that exist twice** or three times, as Conventions lists (<name them>): change every copy and say so.
4. **Simplify.** `/simplify` only in a buffer step or when `git diff main --shortstat -- <program code paths>` shows over 500 changed lines (tests and documents don't count); else report it skipped. Always remove debug output, dead code, unused parameters and duplication the step added.
5. **Review.** `/code-review medium` on the step's diff, after `/simplify`'s changes are in; `high` in a buffer step or when <the parts where a mistake is hard to see> change. Fix findings that hold up, run the stop hook again, and say if the fixes were not reviewed again. Don't read the whole diff by hand first.
6. **Size.** Name, with reasons, each function the step created or lengthened that is over 60 lines, and each non-test source file over 600 lines. List existing long functions for the next buffer step; don't refactor them now.
7. **Docs.** A new rule later steps rely on goes into `docs/conventions.md`, or a header comment it points to. For a changed rule, update all older statements (`STATUS.md`, `docs/`, comments; not `HISTORY.md`). <A new config key goes into every file in `configs/`.> Update the model card if a process changed.
8. **README.** Update `README.md` (Features, usage, limits, Roadmap) for every new feature or user-visible change (command, option, key, control, config section, install requirement, limit). Whenever what a picture in `docs/images/` shows changes, retake it in the same step, before the review (`docs/images/README.md`).

**Order.** Run the checks side by side where they don't depend on each other (`development-workflow.md`, section 8). `/simplify` comes first and never alongside `/code-review`; draft the docs while it runs. Then start the review, the other presets (in the background), the "done when" commands and the hand checks together. Timings run alone.

Then say what most deserves close reading, and what wasn't checked and why.

## Buffer steps (milestone review)

- **Sessions.** The plan session does the reading below (complexity, rules that exist twice, Conventions, plan) and sorts the Not-yet-checked entries. The execute session checks those entries, does the approved refactors and runs checks 1 to 8.
- **Not yet checked.** Check every entry (the user tries what must be seen, Claude the rest), move it to Known limits with a reason, or delete it. None carries over unexamined. Report what closed and what remains.
- **Complexity.** Review the largest files and functions, duplication and dead code; propose refactors and do those the user approves. Open questions lists what was left long on purpose.
- **Rules that exist twice.** Can a copy go, or a test check that they match?
- **Conventions.** Remove stale entries, merge overlaps, shorten test-enforced ones to a pointer to the test.
- **Plan.** Compare what was built with `PLAN.md`'s decision log and raise drift.
- **Later fixes.** Fill in "Fixes needed after merge" in `HISTORY.md` for every step since the last buffer step, from `git log` and the later entries: none, or which step fixed what.

## As the project grows

- Prefer a test or script to a written rule.
- Put a rule in a header comment next to its code, and point to it from Conventions.
- Keep this file under about 60 lines; step- or area-specific things go into `STATUS.md` or the code.
```

### `STATUS.md`

```markdown
# Status

Read this first after a break. Claude updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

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
  - **Checks:** the presets that passed, the programs started, the rules broken on purpose and whether each was caught.
  - **Reviews:** `/code-review <level>`, <n> findings, <how many fixed>. `/simplify` <ran or skipped, and why>. <Whether the changes after the review were reviewed again.>
  - **Size:** long functions and files, with reasons.
  - Models: plan <model>/<effort>, execute <model>/<effort>, advisor <off|on>
  - Review rounds before approval: <n>
  - Plan changes during execute: <none | what>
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

### `.claude/settings.json`

Execute sessions are the common case, so Opus is the default, and a plan session is started with `claude --model fable`. `.claude/` is gitignored in landmotun, so this file stays local; commit it if the project is shared. The settings that live outside the repository (effort, auto-mode rules) are in section 1.

```json
{
  "model": "opus",
  "modelSettings": {
    "claude-opus-5-5": { "effortLevel": "high" },
    "claude-sonnet-5-5": { "effortLevel": "medium" },
    "claude-fable-5-2": { "effortLevel": "high" }
  },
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

Builds and tests whenever Claude stops and the code differs from the last tested version. Make it executable (`chmod +x`). It needs `jq`. Adapt the three places marked ADAPT. Keep the tests fast enough to run at every stop: landmotun builds its debug preset (with AddressSanitizer and UBSan, warnings as errors) at `-O1` and runs the tests in parallel, about 80 s for 650 tests.

```bash
#!/usr/bin/env bash
# Stop hook: when the code differs from the last tested version, build and
# run the tests.
#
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
- Measure the workflow too: the model lines in `HISTORY.md` show whether a change (another model, an advisor, earlier looks) gave fewer review rounds, fewer plan changes and fewer later fixes. Before a decision such as a plan renewal, fill in the open "Fixes needed after merge" lines and compare the steps since the change with a baseline (landmotun: S45 onward, Fable plans and Opus builds, against S29 to S44 on one model). Record the decision in `PLAN.md`'s decision log.
- Look for lost time in the session logs now and then. In landmotun the stop hook once took 9 of 54 hours; running tests 8 at a time and building debug at `-O1` cut the suite from 861 s to 77 s.
- Keep the stop hook fast. A slow hook makes every stop expensive; speed up the debug build before cutting tests.
- In landmotun the session rules sat in `IMPLEMENTATION.md` ("How every session runs") and the models in `model-workflow.md`. Here both are in this one file, so a new project needs only `CLAUDE.md` and `development-workflow.md`.
