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
- Found by the `executor` and confirmed: the fence as planned hides files but shares the computer's network, so a running dashboard and the user's
  own server could be reached from inside. That breaks the goal. Closed by round 2, before any real review; tried with made-up files (`out/codex-reviewer/net/`):
  Codex answers normally, and only `chatgpt.com` was needed.
- The export and the diff come from one temporary git index, so they can't disagree. `timeout` runs inside the fence. Only an npm-installed Codex is accepted.

### Round 2: no network but OpenAI (`executor`)
- The fence gets `--unshare-net`, so nothing is reachable directly. `/run/systemd/resolve` is no longer mounted, as no names are looked up inside.
- `tools/codex-review-relay.js` (node, no packages), in two roles. Outside the fence it listens on a unix socket in the script's temporary folder and accepts
  only `CONNECT` to `chatgpt.com:443`, `api.openai.com:443` and `auth.openai.com:443`, exact match; everything else gets 403. It logs each target as allowed or
  refused. Inside the fence it listens on 127.0.0.1, passes connections to that socket, starts the command and returns its exit status. `HTTPS_PROXY` and
  `https_proxy` point to it. The socket's folder and the relay file are mounted read-only.
- The script starts the outer relay, waits for its socket, stops if it doesn't come, and ends it in the trap on every exit.
- The fence test before every review also checks, inside the fence: a listener the script opens on the computer's 127.0.0.1 for this test can't be reached directly,
  and the relay refuses it. If either works, Codex is not started.
- The test script gets the same for the relay: the three hosts are the only ones allowed (a similar name such as `chatgpt.com.example.org`, another port and a plain
  request are refused), checked without network; with the computer's network shared on purpose, or a relay that allows everything, the script stops.
- Header comment, `--check` and the relay's log (`out/<step>/codex/relay.log`) to match. What stays open: commands Codex runs can read `~/.codex`, but can
  send it nowhere except OpenAI.
- Round 2 as built: if the relay dies, Codex ends at its next connection. `relay.log` holds only what Codex asked for. node must be in `/usr/bin`. A script ended with
  `kill -9` leaves its relay running, still limited to the three hosts (known, not handled).

### Round 3: fixes from the three reviews (`executor`)
Inside the approved plan: they close gaps in "nothing private can reach OpenAI" and in the checks. Tried first: over a connection to `chatgpt.com:443`,
TLS with the name `discord.com` reaches discord.com; with the right TLS name but another `Host` inside, the answer is 403.
1. **A Codex home of its own** (`reviewer`, `/code-review`). The fence no longer gets the real `~/.codex`, which also holds databases, memories and shell snapshots,
   and where a changed `config.toml` or skill would outlive the review. It gets a temporary folder with only a copy of `auth.json`, mounted writable as `~/.codex`.
   (Mounting the one file doesn't work: Codex saves its login by renaming, which fails with "Resource busy".) After Codex has ended, also after a failed
   run, a changed `auth.json` goes back into the real folder, atomically and with mode 600, if it is a valid JSON object and the real one hasn't changed in
   the meantime. No `auth.json`: stop with "run codex login". The fence test checks that `auth.json` is the only entry of `~/.codex` in there.
2. **The relay checks the TLS name** (`reviewer`). After its 200 it reads the first TLS record (ClientHello, at most 16 KB plus header, also when it arrives in
   pieces, within 10 s) and connects through only if its server name (SNI) is exactly the host of the `CONNECT`. No TLS, no name, another name or a broken
   record: refused, logged, and nothing reaches the other side.
3. **Reviewer instructions** (Codex): a project's `reviewer.md` is read from the checked export, not from the checkout, so a link can't bring in an ignored file.
4. **`/review` writable?** (Codex): the test uses a new name (`mktemp`), not a fixed one that a folder could have.
5. **Working-tree contents** (Codex): the export copies the files themselves, listed from the temporary index, so git's line-ending conversions don't apply.
6. **`step.diff` in the repository** (Codex): if the export already has something of that name, stop.
7. **The plan** (Codex) must be a file of the export: `../step.diff` or another path outside stops the script.
8. **Old results** (`reviewer`, `/code-review`) are deleted right after the arguments are checked, except with `--check`.
Header comment to match. A test for each, seen to fail once.
- Round 3 as built, beyond its wording: a renewed login is taken back only if nothing but its tokens and their date differ (so a review can't swap the account field; the tokens themselves are not checked), also
  when the script is killed; encrypted TLS names (ECH) are refused, as the readable name can then be a pretext; repositories inside this one are left out of the export.
  A refused TLS name closes the connection, with the reason in `relay.log`.
- Known and left: the relay reads the first TLS greeting only. OpenAI's own servers refuse another `Host` inside a right connection (403, tried).
- S9, S10 and S11 ended before this branch was merged, so S10 and S11 had no Codex review. The trial is S9 and the next two reviewed steps after the merge.

### Round 4: Codex's second review, of round 3 (main session)
Six findings. Fixed, each with a test that was seen to fail once:
1. The results folder `out/<step>/codex` must not lie behind a link: old results would be deleted, and new ones written, somewhere else.
2. A changed login is taken back only if it has the same tokens as before, each a text that isn't empty; one without tokens replaced the working login.
3. The test for a missing Codex runs without the system's own programs of that name, so it can't start a real one in `/usr/bin`.

Known and left:
- If another Codex renews the real login in the few milliseconds between the last comparison and the replacement, its renewal is lost, and Codex may ask for
  `codex login`. Codex takes no lock that the script could use.
- The export is copied right after the diff's index is made. A file that changes in between and changes back before the end gives no warning; one that stays changed does.
- The relay checks the name in a TLS greeting, not that the rest makes sense. A greeting with a flaw elsewhere, such as no ciphers, goes on to the host it names, which is one of OpenAI's.

### Round 5: the `reviewer` on the whole branch (main session)
Six findings, none that breaks a review. Fixed: the fence showed all of `/etc`, with the names of the user, the computer and perhaps servers. It now shows
only `/etc/ssl/certs`, `/etc/ld.so.cache` and `/etc/alternatives`, and the fence test stops on anything else. Three wordings corrected.

Codex on the same branch, five findings. Fixed: at first all of `/etc/ssl` was mounted, which can hold private keys; the computer's name showed through
`uname -n`; a token that is no text passed the login check; the workflow had pictures retaken during the reviews. Not reviewed again.

Known and left:
- A command in the fence can put useless tokens into the login; it is then taken back, and `codex login` is needed.
- After `kill -9` the temporary folder with a copy of the login (readable by the user only) and the canary in `out/` stay behind.
- A repository without a commit inside this one stops the script before Codex starts, as git can't add it.
- With a sparse checkout the script stops before Codex starts, as files are missing.
- A Codex that ignores the end after 10 minutes is killed 10 s later and reported as "failed with status 137".

