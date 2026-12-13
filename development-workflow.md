# Development workflow

How a project is built with Claude Code in small, reviewed steps: Claude writes, the user reviews, and every step is planned in one session and built in another. This file is the whole workflow. It was taken from the landmotun project and made general; places to adapt are written `<like this>`.

It is set up in this repository: sections 1 and 10 are only needed for another project. Here `CLAUDE.md`, `STATUS.md`, `.claude/settings.json` and the hook are the versions that count, not their templates in section 10.

## 1. Setting it up in a new project

1. Copy this file to the root of the repository as `development-workflow.md`.
2. Start Claude Code there and say: "Set up the workflow in `development-workflow.md`."
3. Claude creates the files of section 2 from the templates in section 10 and fills in the places marked `<like this>`. It asks where it cannot know the answer.

What must be adapted per project:

- the build and test commands (the stop hook and check 1)
- the list of paths the build and tests read (the stop hook)
- which checks apply: independent second implementations (check 2), rules that exist more than once (check 3), config files and per-process documents (check 7), pictures in the README (check 8)
- when a review runs at `high` (check 4): name the parts of the code where a mistake is hard to see
- the remote: whether `main` is pushed, and where

## 2. The files

| File | Holds | Who changes it |
|---|---|---|
| `PLAN.md` | The decided architecture: a decision log at the top, the reasoning below, the milestones and the risks | A plan session, when a decision is made |
| `IMPLEMENTATION.md` | Every milestone split into steps of one session each (format in section 3), and how each milestone is confirmed | A plan session, when a milestone is drafted |
| `STATUS.md` | Where the project stands. Read first after a break (skeleton in section 10) | Claude, when a step is approved |
| `HISTORY.md` | The full record of every step, added at the end (format in section 9). Never rewritten | Claude, when a step is approved |
| `docs/conventions.md` | Rules that later steps depend on, grouped by area so a session reads only the groups its step touches | Check 7; tidied in buffer steps |
| `docs/plans/sNN-plan.md` | The plan of one step, handed from the plan session to the execute session (template in section 6) | The plan session; "Execute notes" by the execute session |
| `docs/architecture.md` | The namespaces, the data flow and where to look; a session reads the entries its step touches | Check 7 |
| `CLAUDE.md` | The rules every session must follow: sessions, checks before review, buffer steps. Loaded automatically, so kept under about 60 lines | Rarely |
| `development-workflow.md` | This file | Rarely |
| `.claude/settings.json`, `.claude/hooks/test-on-stop.sh` | The default model and effort, and the hook that builds and tests before Claude stops | Rarely |
| `README.md` | What the project does and how to use it, for a reader who knows nothing of the steps | Check 8 |

## 3. Milestones, steps and buffer steps

- **A milestone** is something usable when done, with a "done when" that can be checked. `PLAN.md` lists them. Each ends with a git tag (`m0`, `m1`, ...).
- **A step** (S1, S2, ...) is sized so that the user can review and check it in one session of one to two hours. Only the next milestone is split into steps; later ones stay coarse until they are close.
- **A buffer step** ends every milestone: a review of what was built, with no new features (section 8).
- **A step added between two others** gets a name instead of a number, e.g. "Speed step (between S28 and S29)".

Every step in `IMPLEMENTATION.md` is a task specification:

```markdown
### SNN: <name>
- **Tasks:** what is built.
- **Decide at the start:** choices the user makes before any code, each with a recommendation.
- **Watch out for:** pitfalls Claude must handle and the review should check.
- **Tests:** the new tests and what each proves.
- **Done when:** an exact check, which Claude runs and shows.
```

`IMPLEMENTATION.md` ends with a table that says, per milestone, what confirms it and which step delivers that.

## 4. How every session runs

A step takes two sessions, each on one model: a plan session, then an execute session.

**Plan session**
1. Start `claude --model fable`, turn the advisor off (`/advisor off`; the project's default is on, for execute sessions), enter plan mode and tell Claude which step to plan, e.g. "plan S12".
2. Claude reads `STATUS.md`, the step in `IMPLEMENTATION.md`, the groups of `docs/conventions.md` it touches and the code it changes, and names those conventions in its first message.
3. You discuss the plan until you approve it. The step's "Decide at the start" choices are made here.
4. Claude leaves plan mode, creates the branch `step/sNN-name` from `main`, writes the plan to `docs/plans/sNN-plan.md` and commits it on that branch. It changes no code.

**Execute session**
1. Start a fresh `claude --model opus` and tell Claude which step to do, e.g. "do S12".
2. Claude reads `CLAUDE.md`, `STATUS.md` and the plan file. If `main` has moved since the plan was written, it rebases the step branch onto `main` and tells you if a file the plan names has changed. It checks that the branch builds and all tests pass before it changes anything.
3. Claude implements the plan without planning again:
   - Writes the code and tests for that step only, with no unrequested extras.
   - Runs the build, the tests and the step's "done when" commands, and shows you the output.
   - Where there is something to look at (a window, a picture), you run it and confirm by eye. Claude can't see the window.
   - Runs the checks of `CLAUDE.md` and reports each with its result.
4. If the plan proves wrong (a test can't pass as planned, a file turns out different), Claude stops, writes what it found under "Execute notes" in the plan file, commits the work so far on the step branch and tells you. A short plan session reads the notes and `git diff main`, corrects the plan file and says which of that work stays. A fresh execute session continues from there. Claude does not improvise a new design.

**You review**
- Claude summarises the change, and says what most deserves close reading and what was not checked and why.
- You read the diff (`git diff main`), run the program, ask questions and request changes.
- When you approve, Claude:
  1. updates `STATUS.md` and adds the step's full record to the end of `HISTORY.md`, with the model lines of section 9
  2. commits on the step branch
  3. merges into `main`
  4. pushes `main` to `origin` (a public GitHub repository), plus the new `m*` tag if the step ends a milestone. Step branches stay local. A release (a `v*` tag, which publishes the app) is separate and only made when you ask.

**One session is enough** for work that needs no plan file: documents, the README, small fixes and renames in an execute session; a milestone draft or a `PLAN.md` decision in a plan session, which then writes those documents itself. Such a session first checks that `main` builds and all tests pass, works on its own branch (`docs/...`, `chore/...`, `plan/...`) and ends with the same review, commit and merge.

**A buffer step has both sessions.** The plan session does what is done by reading (section 8) and sorts the Not-yet-checked entries. The checks of those entries, the refactors you approve and the document changes go into the plan file for the execute session.

**If a step doesn't finish:** the step branch stays unmerged, and `STATUS.md` on that branch says where it stopped. `main` always builds and passes.

**After a break:** ask Claude where things stand. Claude reads `STATUS.md` and `git log`, lists the branches not merged into `main` (a planned step has its plan file on one) and runs the tests.

Throughout: nothing is merged into `main` until all tests pass and you have approved the review.

## 5. Models and effort

| Work | Model | Effort | Session |
|---|---|---|---|
| Planning a step (approach, files, risks, tests, "done when") | Fable | `high` | Plan |
| Milestone drafts, buffer-step reviews, `PLAN.md` decisions | Fable | `high`, `xhigh` if the design is open | Plan |
| Hard open problems | Fable | `xhigh` | Plan |
| Implementing a step, tests, the checks of `CLAUDE.md` | Opus | `high` | Execute |
| Docs only, README, small fixes, renames | Opus | `medium` | Execute |
| A bug that two Opus attempts did not fix | Fable | `high` | Plan (diagnosis only) |

Never `max` effort: it overthinks and uses up the limit. Effort is saved per model, so set it once:

```
/model fable   then   /effort high
/model opus    then   /effort high
```

**One model per session.** Don't switch with `/model` in the middle of a session: the next reply rereads the whole history without the cache. The plan goes from the Fable session to the Opus session through the plan file instead.

**Advisor (Fable advising Opus).** Only in execute sessions: `/advisor fable`, or `/advisor off`. It is consulted at decision points (before an approach, on a recurring error, before calling a step done). Each call rereads the whole session at Fable rates, so keep one step per execute session. Toggling `/advisor` keeps the prompt cache, unlike `/model`.

**Usage limits.**
- Fable uses the weekly limit faster than Opus, and everything shares one pool. Let Fable take at most half of it.
- Check `/usage` after each session until the pattern is known.
- When Fable's half runs out: plan sessions wait or run on Opus `high` (say so in the model lines), and the advisor goes off.

## 6. The plan file

Path: `docs/plans/sNN-plan.md`. The plan session commits it on the step branch, so it merges with the step and plans stay comparable later. The execute session follows it and changes only "Execute notes".

```markdown
# SNN plan: <name>

Planned by: Fable, effort <level>, <date>
Approved by user: <date>

## Goal
What the step delivers, in two or three sentences. Link the step in IMPLEMENTATION.md.

## Conventions touched
The rules of docs/conventions.md the step depends on or changes.

## Approach
The design, and why. Alternatives considered and why they were dropped.

## Changes
File by file: what is added or changed. New functions with their signature and purpose.

## Correctness
What must stay exactly as it is, what must be conserved or stay stable, and what the independent checks must reach.

## Tests
New tests and what each proves. Which existing tests must not change.

## Done when
The exact commands and the expected output.

## Risks
What is most likely to go wrong, and what to do if it does.

## Out of scope
What the step must not do, even if tempting.

## Execute notes
Filled in by the execute session only: where reality differed from the plan.
```

## 7. Checks before the user reviews

They are in `CLAUDE.md` (template in section 10), because every session loads it. The summary of a step lists every check with its result, and "not affected" where it does not apply:

1. build and tests, and the step's "done when" commands
2. second definitions (an independent implementation that must agree)
3. rules that exist twice: every copy changed
4. `/code-review` on the step's diff
5. `/simplify`, only for large diffs and buffer steps
6. size of new functions and files
7. docs: conventions, older statements of a changed rule
8. README

## 8. Buffer steps

Also in `CLAUDE.md`. A buffer step:

- examines every entry of "Not yet checked" in `STATUS.md`: it is checked, moved to Known limits with a reason, or deleted
- reviews the largest files and functions, duplication and dead code, and does the refactors the user approves
- asks of every rule that exists twice whether a copy can go or a test can hold the copies together
- tidies `docs/conventions.md`
- compares what was built with `PLAN.md`'s decision log and raises drift
- drafts the steps of the next milestone

## 9. Records

**`STATUS.md`** is short and current. When a step is approved: one line in Done (`- SNN: what it did. N tests. Approved <date>.`), new entries in Not yet checked and Known limits, the Next action, and Open questions. Findings outside a step's scope go into Open questions, not into the code.

**`HISTORY.md`** gets one entry per step, added at the end and not changed later:

```markdown
- SNN (<name>): approved <date>. <N> tests, passing in <preset>. <Whether behaviour, config or file formats changed.>
  - **Built:** what exists now, and where.
  - **Decided** (user): the choices made, with the values.
  - **Measured** / **Found:** numbers and surprises, with the command or document they come from.
  - **Reviews:** `/code-review <level>`, <n> findings, <how many fixed and what was left>. `/simplify` <ran or skipped, why>.
  - **Runs:** what else was run beyond the tests.
  - Models: plan Fable/<effort>, execute Opus/<effort>, advisor <off|fable>
  - Review rounds before approval: <n>
  - Plan changes during execute: <none | what>
  - Fixes needed after merge (filled in later): <none | step and what>
  - Not checked: what, and why.
```

The four model lines make steps comparable: fewer review rounds, fewer plan changes and fewer later fixes show whether the split between models pays off.

**`docs/conventions.md`** holds only rules that a later step could break without knowing. A rule a test enforces shrinks to a pointer to that test. A rule that belongs to one piece of code lives in a header comment there, with a pointer from Conventions.

## 10. Templates

### `CLAUDE.md`

```markdown
# Working on <project>

Follow `development-workflow.md`, "How every session runs". Before starting, read `STATUS.md` (Current step, Not yet checked, Known limits, Open questions) and the groups of `docs/conventions.md` the step touches. `HISTORY.md` is the full record of past steps.

## Two sessions per step

A step is planned in one session and built in another. `development-workflow.md` has the models, effort levels, plan file template, advisor and usage limits.

- **Plan session** (Fable, plan mode): also read the code the step changes, agree the plan with the user, then leave plan mode, write only `docs/plans/sNN-plan.md` and commit it on the step branch. No code changes. A milestone draft or `PLAN.md` decision is the exception: write those documents, on their own branch.
- **Execute session** (Opus): also read `docs/plans/sNN-plan.md`. Follow it and don't plan again. If it proves wrong, stop, write what was found under its "Execute notes" and tell the user.
- Asked to build a numbered step that has no plan file: say so before writing code.
- Don't change the model in the middle of a session.

## Before writing code

- In the first message, name the Conventions the step touches (in an execute session, from the plan file).
- Build only what the step asks for: no options or extension points for later, and no abstraction without a second user now.
- Out-of-scope findings go into `STATUS.md` Open questions, not the code.

## Checks before the user reviews

The summary lists every check with its result, "not affected" where it doesn't apply.

1. **Build and tests.** Run `echo '{}' | .claude/hooks/test-on-stop.sh` and show the end of `<build dir>/claude-stop-hook.log`. Run the step's "done when" commands and show their output.
2. **Second definitions.** <Which independent checks the tests run. If a change isn't reached by those, also run them by hand on an input that does.>
3. **Rules that exist twice** or three times, as Conventions lists <name them>: change every copy and say so.
4. **Review.** `/code-review medium` on the step's diff; `high` in a buffer step or when <the parts where a mistake is hard to see> change. Fix findings that hold up. Don't read the whole diff by hand first.
5. **Simplify.** `/simplify` only in a buffer step or when `git diff main --shortstat` shows over 500 changed lines; else report it skipped. Always remove debug output, dead code, unused parameters and duplication the step added.
6. **Size.** Name, with reasons, each function the step created or lengthened that is over 60 lines, and each non-test source file over 600 lines. List existing long functions for the next buffer step; don't refactor them now.
7. **Docs.** A new rule later steps rely on goes into `docs/conventions.md`, or a header comment it points to. For a changed rule, update all older statements (`STATUS.md`, `docs/`, comments; not `HISTORY.md`). <A new config key goes into every config file.>
8. **README.** Update `README.md` (features, usage, limits, roadmap) for every new feature or user-visible change. <Retake its pictures if the look changed.>

Then say what most deserves close reading, and what wasn't checked and why.

## Buffer steps (milestone review)

- **Sessions.** The plan session does the reading below (complexity, rules that exist twice, Conventions, plan) and sorts the Not-yet-checked entries. The execute session checks those entries, does the approved refactors and runs checks 1 to 8.
- **Not yet checked.** Check every entry (the user tries what must be seen, Claude the rest), move it to Known limits with a reason, or delete it. None carries over unexamined. Report what closed and what remains.
- **Complexity.** Review the largest files and functions, duplication and dead code; propose refactors and do those the user approves. Open questions lists what was left long on purpose.
- **Rules that exist twice.** Can a copy go, or a test check that they match?
- **Conventions.** Remove stale entries, merge overlaps, shorten test-enforced ones to a pointer to the test.
- **Plan.** Compare what was built with `PLAN.md`'s decision log and raise drift.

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

## Next action

## Open questions
```

### `.claude/settings.json`

Execute sessions are the common case, so Opus is the default and a plan session is started with `claude --model fable`.

```json
{
  "model": "opus",
  "modelSettings": {
    "claude-opus-5-5": { "effortLevel": "high" },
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

Builds and tests whenever Claude stops and the code differs from the last tested version. Make it executable (`chmod +x`). It needs `jq`. Adapt the three places marked ADAPT.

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
paths=(CMakeLists.txt src tests)   # ADAPT: everything the build and tests read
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
    echo "Full log: $log. Last 40 lines:"
    tail -n 40 "$log"
} >&2
exit 2
```

## 11. Keeping it working

- One step, one branch, one review. `main` always builds and passes.
- Claude says what it did not check. An unchecked thing is written into `STATUS.md`, and a buffer step closes it.
- A rule is written once, next to what it governs, and pointed to from elsewhere. A test is better than a rule.
- When the workflow itself changes, change this file and `CLAUDE.md` together, on a branch of their own, with the same review.
