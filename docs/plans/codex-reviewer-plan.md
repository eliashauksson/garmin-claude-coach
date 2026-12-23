# Codex as a third reviewer: plan

Planned by: Opus 5.6, 2026-12-24
Approved by user: 2026-12-24, with the change that all of it runs without asking in between

**Goal.** In every step that is reviewed, OpenAI's Codex reviews the change beside the `reviewer` subagent and `/code-review`. Claude starts it,
checks its findings and makes the fixes by itself. Nothing private can reach OpenAI: only the files git tracks (or would), the plan and the diff.

**Why.** Planner, builder and both reviewers are the same model. On S9, Codex (gpt-6.3-astra, effort high, 1 min 17 s) reported eight findings:
three held up, two of them seen by no other review, three were deliberate and two known limits.

**Conventions touched:** none in `docs/conventions.md`. The repository is public: no athlete data in any committed file.

## What was tried
- Codex's own permission profile blocks private folders, but **fails open**: with the profile missing, with `--ignore-user-config` or with
  `--sandbox read-only`, Codex runs anyway. In the last two cases `data/`, `shared/`, `out/` and `~/.config` were readable. It can't be the protection.
- An outer fence with `bwrap` around the whole Codex process works: the project, `~/.config` and `~/.local/share` don't exist inside, whatever
  Codex's settings are. A real run in it read the exported files and could not write to them.
- Codex's own sandbox can't start inside the fence (nested namespaces are not allowed), so it is switched off there with
  `--sandbox danger-full-access`. Left open by this: commands Codex runs have network and can read `~/.codex` (its login).
- Ubuntu 24.04 needs the AppArmor profile `bwrap-userns-restrict` for `bwrap`; it is installed on this machine.

## Steps

### 1. `tools/codex-review.sh <step> <plan>` (bash, `set -euo pipefail`; the `executor` builds this)
Example: `tools/codex-review.sh s10 docs/plans/s10-plan.md`. In order:
1. **Export** into a `mktemp -d` folder, removed by a trap on every exit: the files of `git ls-files -co --exclude-standard` as they are in the
   working tree (deleted ones left out), and `step.diff`. The diff is `git diff --merge-base main -- . ':(exclude)docs/plans'` and must contain new,
   untracked files too, without changing the user's index (use a temporary `GIT_INDEX_FILE`). Stop with a message if the diff is empty, the plan is
   missing, or the export contains a file git ignores or a symbolic link that leads out of it.
2. **Fence**, one bash function used for both the test and the review, so they can't differ: `bwrap --unshare-pid --unshare-ipc --die-with-parent
   --new-session`, read-only `/usr` (with the `/bin`, `/lib`, `/lib64`, `/sbin` links) and `/etc`, `--ro-bind-try /run/systemd/resolve`, `--proc`, `--dev`,
   tmpfs on `/tmp` and on `$HOME`, Codex's own package folder read-only, `~/.codex` writable (its login is renewed there), the export read-only as
   `/review` and working folder, `--clearenv` with only `HOME` and `PATH`. No other path of the home folder is mounted.
3. **Test the fence before every review**, without a model: write a harmless canary file into the main checkout's `out/` (the main checkout is
   the parent of `git rev-parse --git-common-dir`, since the script may run in a worktree); inside the fence the canary, the main checkout, the
   current checkout, `~/.config`, `~/.local/share` and `~/.ssh` must not exist, `/review` must not be writable, and `step.diff` must be readable. The names
   are checked for existence only, never read. If anything is wrong, or `bwrap` or `codex` is missing, print what and exit non-zero **before** Codex starts.
4. **Review** inside the fence: `codex exec --ignore-user-config --sandbox danger-full-access --skip-git-repo-check --ephemeral --ignore-rules
   --web-search disabled --no-subagents --effort high -C /review -` with `timeout 600`. No model is named, so Codex uses its newest default. The prompt
   on stdin is the text below the front matter of `reviewer.md` (`.claude/agents/`, else `~/.claude/agents/`), so both reviewers share one set of
   instructions, plus: where the plan and `step.diff` are; that the code there already contains the change; not to read `CLAUDE.md`, `STATUS.md` or
   `HISTORY.md`; that it can't run the tests; that points the plan's notes call deliberate or known are not findings unless they are wrong.
5. **Result** in `out/<step>/codex/` of the current checkout: `review.md` (the answer), `review.log` (Codex's output). Print the model, the time, a line that
   warns if the diff is no longer the one reviewed, and then the review. An empty answer or a failed run is an error, never "no findings".

`tools/codex-review.sh --check <step> <plan>` does 1 to 3 only and says so. A short header comment says what the script is for, what the fence covers and
what it leaves open.

### 2. `tools/codex-review-test.sh` (the `executor`)
No model and no network. In a made-up git repository under `mktemp -d`, with a made-up `HOME` and a fake `codex` (a small script that prints what it sees):
- a new, a changed and a deleted file are in the export and the diff as they should be, an ignored `data/secret.txt` is in neither, the index is unchanged
- the fake `codex` can't see the repository or the private folders of the made-up home
- the review is stored; an empty answer and a failing `codex` give an error; a diff changed during the review gives the warning
- no plan, an empty diff and a link that leads out of the export stop it before `codex` starts
- with the fence opened on purpose (a copy of the script with the main checkout mounted), the script stops and `codex` was never started

### 3. Documents (the main session)
- `development-workflow.md`: the overview, sections 3, 5, 6, 8 and 10, the `CLAUDE.md` template and section 14; `CLAUDE.md`: the review rules. Rules:
  - `reviewer`, `/code-review` and Codex start together on the same diff, after `/simplify`. Nothing is edited until all three are back.
  - Claude checks every finding against the code, reproduces it where it can, fixes those that hold up and are inside the approved plan, and goes
    on without asking. A finding that changes the design still goes back to the plan and the user.
  - If the fixes change behaviour, Codex runs once more on the final diff; one extra round, not a loop.
  - The user sees one list at the end: finding, who found it, held up or not, fixed or not. The approval before the merge stays.
  - If the script stops, the step goes on with the other two reviews and the summary says that Codex didn't review and why. Never work around the fence.
- `HISTORY.md` entries get a Codex line: findings, how many held up, how many only Codex found. Trial: S9 and the next two reviewed steps, then the user
  keeps or drops it.
- `PLAN.md`: the decision. `STATUS.md`: the trial, and the two S9 findings still in the code, under Open questions.

## Not included
Fixing the two S9 findings (the user decides), Codex writing texts (a later step), the user's global `CLAUDE.md`, permission rules for auto mode.

## Done when
- `tools/codex-review-test.sh` passes, in under a minute, and each of its rules was broken once and seen to fail.
- `tools/codex-review.sh --check codex-reviewer docs/plans/codex-reviewer-plan.md` passes on this machine.
- The stop hook passes with 0 warnings.
- Main session: a real run of the script reviews this branch, and its findings are dealt with as described above.

**Time:** about 10 to 15 minutes in all, mostly tests and reviews.

## Execute notes
