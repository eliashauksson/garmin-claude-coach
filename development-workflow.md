# Development workflow

How a project is built with Claude Code in small, reviewed steps. Claude writes the code, the plans and the records, Codex writes the texts for readers, and the user reviews it. Each step is planned and approved first, then built by one subagent and reviewed by another that sees only the plan and the change. This file has the reasons, the plan template and the record formats. The rules that every session needs are in the project's `CLAUDE.md` and the procedures are in `.claude/skills/`. Places to fill in are written `<like this>`.

Sections 1, 12 and 13 (setting up a new project, working habits, templates) are only in the general version, outside this repository.

**The workflow on one page**

1. The project is split into milestones, and the next milestone into steps of one to two hours of review each (section 4).
2. For each step the main session reads the records and the code, tries the plan's riskiest claim on real data, settles the open choices with the user, and writes a plan, which a fresh subagent checks (sections 5 and 7).
3. **The user approves the plan.** Nothing is built before that. The approved plan is committed as a file.
4. The `executor` subagent builds the approved plan, with tests, and stops if the plan does not fit the code.
5. The user looks at anything visible, as early as possible.
6. Claude cleans up. `/code-review` and OpenAI's Codex, which gets the plan and the changed code, then review the code while the documents are written and checked, and the `reviewer` subagent gets only the plan and the full diff, documents included. Claude fixes those findings that hold up and belong to the step, shows the user all of them and runs the other checks (section 8).
7. **The user reviews and approves the step.** Claude then writes the records, commits, builds the commit from a clean checkout, merges and pushes `main` (sections 5 and 10).
8. A buffer step ends every milestone: no new features, everything unchecked gets checked (section 9).

A bounded change, whose behaviour changes in a known way, has a short process of its own: a plan of half a page in the terminal, built by the main session, with two reviews. Small fixes and documents need no plan and no reviewer. All of them run on a branch, and the user still approves before the merge. The table in `CLAUDE.md` says which way a piece of work goes.

## 2. Principles

- **Claude and Codex write, the user reviews.** Nothing is merged into `main` until all tests pass and the user has approved the review.
- **One step, one branch, one review.** The branch is opened before the first edit, so that a plan and its notes never lie uncommitted on `main` or on another step's branch. `main` always builds and passes.
- **Commit each working stage.** Work that lies uncommitted is lost with the computer, and one commit at the end of a step puts hours of work at risk. So each stage that works is committed. The commits stay on this computer until the merge, like `out/`: the repository is public, so only `main` is pushed.
- **Plan, then build.** Anything that is not a small fix gets a plan, and the user approves it before any code changes. The `executor` builds from the plan file without planning again.
- **Fresh eyes review.** The `reviewer` gets the plan and the full diff and nothing else: not the conversation, and not what Claude thinks of the change. It cannot edit. Codex, a model of another company, gets the plan and the changed code, because planner, builder and `reviewer` are one model and can share a blind spot.
- **Try before deciding.** The claim a plan depends on most, and is least sure of, is tried on real data before the plan is approved.
- **Say what was not checked.** Every summary names what was not checked and why. Unchecked things go into `STATUS.md` and a buffer step closes them.
- **The user sees what Claude cannot.** Claude can't see a window. The user confirms anything visual, and is asked for the look as early as possible.
- **Reports are for the user.** They start with the result and what the user has to decide, in plain sentences, with charts where figures are compared and a rough time for what comes next. Details go into the records.
- **One question at a time.** Decisions are put to the user singly, each with a recommendation.
- **Build only what is asked.** No options or extension points for later, and no abstraction without a second user now. Findings outside the step's scope go into `STATUS.md` Open questions, not into the code.
- **Every code change has tests.** A step that changes code adds or changes the tests that prove what it does, and each new test is seen to fail when the rule it checks is broken on purpose. Only a step that changes no code (documents, settings) has none.
- **A test beats a written rule.** A rule lives next to its code and is pointed to from elsewhere.
- **Clean up, then review, and run the rest side by side.** `/simplify` comes before `/code-review`, so the review sees the code that will be merged. The other checks don't wait for each other (`checks.md`).
- **Judge against reality.** Results are compared with published formulas, real data or an independent implementation, not only with themselves.

## 3. The files

| File | Holds | Who changes it |
|---|---|---|
| `PLAN.md` | The decided architecture: a decision log at the top (authoritative), the reasoning below, the milestones and their checks, the risks | Claude, when the user makes a decision |
| `IMPLEMENTATION.md` | Every near milestone split into steps of one session each (format in section 4), later milestones in outline, and a table of how each milestone is confirmed | Claude, when a milestone is drafted |
| `STATUS.md` | Where the project stands. Read first after a break (section 10) | Claude, at the end of every step |
| `HISTORY.md` | The full record of every step, added at the end (section 10). Never rewritten, except for the "Fixes needed after merge" lines | Claude, when a step is approved; buffer steps fill in later fixes |
| `CLAUDE.md` | What every session must know: which way a piece of work goes, approvals, tests, and the project's own commands and facts. Loaded automatically, so kept short: its last section has the limit | Rarely, on a branch of its own |
| `.claude/skills/step/` | `SKILL.md`: how a step runs, from plan to merge. `checks.md`: the checks before the user reviews, and their order | Rarely; the same in every project |
| `.claude/skills/buffer-step/SKILL.md`, `.claude/skills/write-docs/SKILL.md` | What a buffer step adds; how Codex writes texts for readers | Rarely; the same in every project |
| `.claude/skills/smoke-test/` | How Claude goes through the program in the user's browser: in full before a release and in a buffer step, a short page check when a step changes what the program shows | When pages or main actions change; this project's own |
| `development-workflow.md` | This file: reasons, milestones, models, the plan file, records | Rarely, together with `CLAUDE.md` and the skills |
| `docs/conventions.md` | Rules later steps depend on, grouped by area so that a session reads only the groups its step touches | Check 7; tidied in buffer steps |
| `docs/plans/sNN-plan.md` | The plan of one step, handed to the `executor` and later to the `reviewer` (template in section 7) | Claude, before approval; it adds "Execute notes" while the step is built |
| `docs/models/<process>.md` | A model card per process or algorithm: purpose, the exact steps, parameters and units, limits, how it is checked | Check 7, when the process changes |
| `docs/studies/<name>.md` | Measurements that a decision rests on: resolution and time-step studies, comparisons with real data, tuned values | The step that measures; Codex writes the text |
| `docs/research/<topic>.md` | What the literature says on a question, written from saved notes and sources, with what it means for the project | Codex during research |
| `docs/images/` and its `README.md` | The README's pictures and exactly how to retake each (settings, camera, capture, output format) | Check 8; Claude writes the `README.md` there |
| `README.md` | What the project does and how to use it, for a reader who knows nothing of the steps: features, usage, limits, roadmap | Check 8; Codex writes the text |
| `executor.md`, `reviewer.md` in `~/.claude/agents/` or `.claude/agents/` | The two subagents, with their model and effort | Rarely |
| `tools/codex-write.sh`, `tools/codex-writer.md`, `tools/codex-write-test.sh` | The writer of texts for readers (`write-docs` skill) | Rarely |
| `tools/codex-fence.sh`, `tools/codex-test-setup.sh` | The fence, the settings (models, efforts, limits) and the test setup that both Codex scripts need | Rarely |
| `tools/codex-review.sh`, `tools/codex-review-relay.js` and their test `tools/codex-review-test.sh` | The Codex review: copies the files git knows, puts Codex behind a fence, tests the fence, runs the review (check 5 in `checks.md`) | Rarely |
| `tools/python/check_docs.py` and its test `tools/python/test_check_docs.py` | Finds names of files in the documents that don't exist (check 7) | Rarely |
| `.claude/settings.json`, `.claude/hooks/test-on-stop.sh` and its test `tools/stop-hook-test.sh` | The default model and effort, and the hook that builds and tests before Claude stops, in the folder the session works in; for the app's worktree sessions that needs a main folder whose branch has this version. The settings also start the branch guard | Rarely |
| `.claude/hooks/branch-guard.sh`, `.githooks/pre-commit` and their test `tools/branch-guard-test.sh` | Refuses Claude's edits and ordinary commits on `main`, on `claude/...` and on a detached checkout; trials under `out/` may be edited. It can't tell whether another branch is the right one, and git doesn't ask it about merges, cherry-picks and reverts that run without a conflict. The commit half is switched on once per clone with `make hooks`; the same git hook then runs `make lint` when Clojure files are staged. Neither half works on a branch cut before the guard was merged until `main` is merged into it, and the edit half needs that in the main folder too, whose copy the app's worktree sessions run | Rarely; the guard is the same in every project |
| `~/.claude/tools/heavy.sh`, and `heavy-names.sh` beside it | Runs heavy jobs side by side, whichever session, project or folder starts them, and gives a timing the whole computer to itself. Whoever has to wait is told for what and about how long. The hook uses it too. The second file has the names of this computer's own heavy programs and timings. The script and its test are in `dot-claude/tools/` of the workflow's repository | Rarely; one copy for all projects |
| `out/` (gitignored) | Throwaway scripts, runs, pictures, worktrees and downloaded sources of plans and studies, and the diff given to the reviewer, one folder per step (`out/s12/`, `out/<topic>/`) | Any session; Claude cleans it up at the end of every step |

## 4. Milestones and steps

- **A milestone** is something usable when done, with a check that can be measured. `PLAN.md` lists them. Each ends with a buffer step and a git tag (`m0`, `m1`, ...).
- **A step** (S1, S2, ...) is sized so that the user can review and check it in one session of one to two hours.
- **Cut a step as a thin slice** that works end to end, so that it can be run and looked at. Avoid steps that build one layer and only work with the next one.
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

The procedure is in the skill `step` (`.claude/skills/step/SKILL.md`): plan, build, look, clean up, review, merge, and what happens when a plan proves wrong, a step doesn't finish or planning pauses. `CLAUDE.md` says which work gets it and what holds for work of every size. The skill `write-docs` says how Codex writes. "do S12" starts a step. The reasons:

- **One session on Opus takes a step from plan to merge.** The **main session** plans, talks to the user, runs the checks and writes the records. The **`executor`** builds. The **`reviewer`** and **Codex** review.
- **Three sizes of work.** A small fix needs no plan. A bounded change changes the behaviour in a known way, so a plan in the terminal and two reviews are enough. Everything larger, and everything that touches what later work depends on, gets the whole process.
- **The branch comes first,** also before planning. Opened only after the plan's approval, it comes too late: by then the work lies on whatever branch was open. A written rule alone did not hold, so a script refuses work on `main`, on the app's own branches and on a detached checkout. Whether that work belongs to the branch it is on is still for Claude to see.
- **The plan must stand on its own,** because the `executor` and the `reviewer` have not seen the conversation.
- **A fresh subagent checks the plan** before the user sees it. It knows nothing but the plan and the code, like the `executor` later, so it finds the questions that the `executor` could only answer by stopping.
- **Claude writes the plans and records, Codex the texts for readers.** Plans and records cost Codex more than half of its tokens before, and its limit is better spent on reviews, where it has found bugs that no other review saw.
- **Codex writes from facts, not from the code.** Most of its cost was reading. Claude knows the facts already, and checks every statement afterwards in any case.
- **The tester is separate, on trial,** so that the tests come from the plan and not from the code they check.
- **The commit is built from a clean checkout** before the merge, because a file that was never added is still there in the working folder, and all tests pass.
- **Without Codex** the workflow runs on unchanged, with Claude as the only writer and one review less (`CLAUDE.md`, "Without Codex").

## 6. Models, effort and usage

| Work | Who | Model | Effort |
|---|---|---|---|
| Planning, decisions with the user, checks, records, small fixes and bounded changes | Main session | Opus 5.6 | the saved level |
| Checking a plan before approval | A general-purpose subagent | the session's | the session's |
| Building an approved plan | `executor` | Opus 5.6 | `medium`, set in its file |
| Reviewing the change against the plan | `reviewer` | Opus 5.6 | `high`, set in its file |
| Texts for readers and interface text | Codex, `tools/codex-write.sh` | `write_model` in `tools/codex-fence.sh` | `write_effort`, there |
| A second review of the change against the plan | Codex, `tools/codex-review.sh` | `review_model` there; empty is OpenAI's newest default | `review_effort`, there |
| Vague, open-ended planning; a second opinion on a major architecture decision | A session of its own | Fable, if the user agrees | the saved level |

- **Fable is for the two cases in the last row only.** `CLAUDE.md` says how it is suggested.
- **The agents' files set their model and effort,** so a change is made in one place.
- **Building needs less effort than planning,** because the plan has already settled the design. If the `executor` often stops or deviates, look at the plans before raising its effort.
- **Never `max` effort:** it overthinks and uses up the limit.
- **Effort is saved per model,** so set it once: `/model opus`, then `/effort <level>`. Press `s` in the `/effort` slider to change it for one session only, without changing the saved level.
- **One model per session,** because after a change the next reply rereads the whole history without the cache. Work for another model goes through the plan file into a new session.
- **Usage limits.** Everything shares one pool, and Fable uses it up faster than Opus. Check `/usage` after each session until the pattern is known. Codex counts against the ChatGPT plan instead. Both scripts print the tokens used and the shares of its two limits. Above the shares set in `tools/codex-fence.sh` Codex stops writing, so that the rest is left for reviews.
- **Other subagents** do broad reading and research (papers, other projects' methods) in parallel. They save their notes to `out/<topic>/notes/` and the texts they read to `out/<topic>/sources/`. Codex writes the research document using Claude’s account of these materials, and the record says if the sources were not read again by the main session or a human.
- Writing took 2 to 5 minutes per run in trials. Allow 5 to 10 extra minutes per step.

## 7. The plan file

Path: `docs/plans/sNN-plan.md`. It is committed on the step branch once the user has approved it (before that only as a draft that says so in its first line, if a session pauses), so it merges with the step and plans stay comparable later. After that only "Execute notes" changes, and a second round if one is needed.

It has two readers who know nothing but what it says: the `executor`, who builds from it, and the `reviewer`, who looks for what the plan asks and the diff lacks, and for what the diff does beyond the plan. A requirement that is not in the plan can't be found missing.

```markdown
# SNN plan: <name>

Planned by: <model>, effort <level>, <date>
Estimated time: building <time>, checks <time>
Approved by user: <date>
Checked before approval: <n> points, <n> changed the plan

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
In the order they are built, each small enough to test on its own. File by file: what is added or changed. New functions with their signature and purpose. Name the documents to change and the pictures to add or retake.

## Correctness
<In a numerical project, "Numerics":> units, what is conserved, stability, what must stay bit for bit the same, what the second definitions must reach.

## Tests
New tests and what each proves, and how each is broken on purpose to see it fail. Which existing tests must not change. A step that changes code has at least one new or changed test.

For each test: the input, the expected value, and where that value comes from (a published formula, a second definition, a hand calculation, real data). Never the output of the new code. A pinned result that changes on purpose is named here with the reason.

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

The checks, their order and the form of the summary are in `.claude/skills/step/checks.md`. `CLAUDE.md` has the rule on tests, as it holds for every session. The reasons:

- **A test that passes with its rule broken proves nothing.** That is why each new test is seen to fail once.
- **The checks are in a file of their own,** beside the `step` skill, because Claude Code keeps only the beginning of a skill after it compacts a conversation. Claude reads them when they are needed.
- **Three reviews, because each sees something else.** The `reviewer` asks whether the change does what the plan says. `/code-review` looks for bugs without the plan. Codex is another company's model.
- **Codex runs behind a fence.** `tools/codex-review.sh` sends OpenAI only the files git knows, the plan and the diff: in the fence the project folder, its data and the rest of the home folder don't exist and only OpenAI's servers can be reached. The fence is tested before every review. Codex's own permission settings are not used for this, because it runs without them if they are missing or a wrong option is given.
- **Codex gets no second round.** After the fixes the `reviewer` gets only what the fixes changed, which is cheaper and leaves Codex's limit for the next step.
- **One pass counts everywhere.** Every full test run goes through the stop hook's script, which records the pass for exactly this code. Before, a run by hand didn't count for the hook, which then repeated minutes of tests on the same code. The clean checkout runs them in any case, as it looks for what the working folder hides.
- **The code is reviewed before the documents are done.** `/code-review` and Codex don't judge the documents, so they need not wait for them, and if they are back by the time the documents are done, the `reviewer` sees the change with their findings fixed.
- **The full smoke test is not part of every step.** In its first run the automatic page check found one of six problems, and clicking and comparing the other five. That takes about 15 minutes and the user's Chrome, so it runs before a release, when it matters most, and in buffer steps. The page check takes about three minutes and finds a page that a step broke.
- **The checks run side by side** where they can, because long builds and reviews would otherwise add up. Timings are the exception: a build beside them makes their numbers wrong.
- **Only a timing has the computer to itself.** For a day every heavy job ran alone, and a long study held up every test. Now they run side by side. Two test runs at once each take longer, as one can use every core, but a short job no longer waits behind a long one. A timing beside another job would be wrong, no session can see the jobs of another, and a rule on paper leaves it to each session to remember. So `~/.claude/tools/heavy.sh` sees to it, for all projects and for work outside them. A timing waits until every job has ended, also those started without the script, which it knows by name. New jobs wait from the moment it asks, or with several sessions at work it might never get its turn. The user is told for which job something waits and about how long: the script keeps the times of earlier runs, and the hook hands back to Claude at once instead of waiting in silence. Not limited: how many jobs run at once, and their memory together. The hook waits for whatever else builds in its build folder, as two builds there would spoil each other; for builds by hand that is a rule in `checks.md`.

## 9. Buffer steps

A buffer step ends every milestone. It runs like any other step, with the additions in the skill `buffer-step` (`.claude/skills/buffer-step/SKILL.md`). The reasons: unchecked things pile up otherwise, refactors are safer when no feature is built beside them, and a look back at the findings and later fixes shows which test, check or rule was missing.

## 10. Records

Claude's main session writes the records and the commit message.

**`STATUS.md`** is read first after a break. Its sections:

- **Current step**: a paragraph per recent step, newest first: what it did, where the rules now live (named sections of headers, documents), and what the user decided. A new decision replaces the older text it overrides; `HISTORY.md` keeps the old one.
- **Done**: one line a step: `- SNN: what it did. N tests. Approved <date>.`
- **Not yet checked**: what a step could not check (by eye, at other sizes, other inputs), with the step's name. A buffer step empties it.
- **Known limits**: what is accepted as it is, each with its reason and where it was measured.
- **Conventions**: a pointer to `docs/conventions.md`.
- **Next action**: exactly what the next session does, what to read first, and which model, if it is not Opus (section 6).
- **Open questions**: findings outside a step's scope, ideas a review left, measurements for later.

**`HISTORY.md`** gets one entry per step, added at the end and not changed later, except for "Fixes needed after merge":

```markdown
- SNN (<name>): approved <date>. <N> tests, passing in <preset>. <Whether behaviour, config or file formats changed.>
  - **Asked** (user): what the user asked for, if the step was not a drafted one.
  - **Built:** what exists now, and where.
  - **Decided** (user, <date>): the choices made, with the values, and the options that were not chosen.
  - **Measured** / **Found:** numbers and surprises, with the command, script or document they come from.
  - **Written:** documents changed, branch, who wrote them, how many statements Claude corrected, and Codex's tokens.
  - **By eye** (user, <date>): what the user looked at, and what they found.
  - **Checks:** the presets that passed, the programs started (smoke, shading, timings), the rules broken on purpose and whether each was caught, outputs before and after a refactor or `/simplify`; what was run beyond the tests.
  - **Reviews:** `reviewer`, <n> findings, <n> held up, <n> of those only it found. `/code-review <level>`, <n> findings, <n> held up, <n> of those only it found. Codex (<model>, <n> tokens), <n> findings, <n> held up, <n> of those only it found; or why it didn't run. <What was left unfixed.> `/simplify` <ran or skipped, and why>. <Whether the changes made after the review were reviewed again.>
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
- **Tests that are seen to fail.** A new test counts only once it has failed with its rule broken on purpose (`CLAUDE.md`). Each test case must also reach what it is for: a refusal test must fail for the right reason, not because another input was left at zero.
- **Same output after a refactor.** A refactor or a `/simplify` change must not change results. Outputs (pictures, saved states, figures) are compared byte for byte before and after, and the record says so. Only paths, times and the program's version may differ.
- **Sanitizers and presets.** The stop hook's debug build has AddressSanitizer and UBSan, with warnings as errors. A step also passes the release build (other optimisation, other rounding risks) and, where threads are touched, a ThreadSanitizer build.
- **Model cards** (`docs/models/`): one per process: purpose, the exact steps in order, parameters with units, the papers and where the project departs from them, limits, how it is checked. Updated whenever the process changes.
- **Studies** (`docs/studies/`): measurements that decisions rest on, against real data or published values, with how they were made, so they can be run again.
- **Research** (`docs/research/`): written from the saved notes and sources (section 6), with what it means for the project and the options it leaves. Formulas are checked against their papers. Separate subagents check a research document against its sources, the code and the arithmetic, and the record says whether a human read them too. No GPL code is copied.
- **Throwaway trials** live in `out/<step>/` and are never committed. The plan and the record say where they are, so that a later session can use them. Large outputs go there too, not in `/tmp`. Claude lists what `out/` holds in Next action, and after every step deletes what is no longer needed (`step` skill, "Clean-up").
- **A reference look.** If the user has a picture of how the result should look, Claude keeps it in mind when planning and judging visual steps. It is not committed if it is someone else's work.

## 14. Keeping it working

- When the workflow itself changes, change this file, `CLAUDE.md` and the skills together, on a branch of their own (`chore/...`), with the same review. After a change to a script in `tools/` or a hook, run its own test (`branch-guard-test.sh`, `stop-hook-test.sh`, `codex-review-test.sh`, `codex-write-test.sh`, `test_check_docs.py`), as the project's test run doesn't. Write the reason into `PLAN.md`'s decision log or the commit body.
- Measure the workflow too: the model lines in `HISTORY.md` show whether a change (another model, another split of the work, earlier looks) gave fewer review rounds, fewer plan changes and fewer later fixes. Before a decision such as a plan renewal, fill in the open "Fixes needed after merge" lines and compare the steps since the change with a baseline. Record the decision in `PLAN.md`'s decision log.
- Look for lost time in the session logs now and then. A slow stop hook can take a large share of a session; running the tests in parallel and building debug at `-O1` can make it many times faster.
- Keep the stop hook fast. A slow hook makes every stop expensive; speed up the debug build before cutting tests.
- **Watch the first few steps.** Does the `executor` stop when it should, are plans complete enough to build from, and does the `reviewer` find what `/code-review` does not? After ten steps with all three reviews, count the Reviews lines of `HISTORY.md`. A review that found nothing valid on its own is dropped, with the user's approval. For Codex, weigh its tokens in the Reviews and Written lines against what only Codex found.
- **When a new model arrives,** set the effort again (a level saved for one version may not carry over) and test the workflow again: leave out one part for a few steps and compare the `HISTORY.md` lines.
