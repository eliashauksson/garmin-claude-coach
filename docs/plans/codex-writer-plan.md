# Codex writes the documents: plan

Planned by: Opus 5.6, 2026-12-24
Approved by user: 2026-12-24

**Goal.** Every text people read in this project is written by OpenAI's Codex, because the user likes its style better. Claude gives it the task and
the facts and checks every statement. It corrects facts, not wording. Codex works behind the same fence as the reviewer (`docs/plans/codex-reviewer-plan.md`), so nothing private reaches OpenAI.

**Conventions touched:** none in `docs/conventions.md`. The repository is public: no personal data in any committed file, nor in a task for Codex.

## Who writes what

| Text | How |
|---|---|
| `README.md`, `docs/user-guide.html`, everything in `docs/`, `CLAUDE.md`, `development-workflow.md`, new documents | Codex writes in the file |
| The records: `STATUS.md`, `HISTORY.md`, `PLAN.md`, `IMPLEMENTATION.md` | Codex writes in the file, from facts Claude lists. The same run gives the text of the commit message in its answer |
| Plans (`docs/plans/`) | Claude decides what is in them and writes a draft. Codex rewrites it, Claude checks that nothing is lost, and the user reads Codex's version |
| Texts of the interface, in English, German and French | The `executor` builds with simple texts. Codex gives the final ones in its answer, key by key, and Claude puts them into the code word for word |

**Stays with Claude:** what only a program or a model reads (prompts, `training-principles.md` and `cycle-science.md`, which the app sends to Claude, comments and
docstrings); a changed version, date or count in a text that is otherwise right; answers in the terminal.

## What was tried
Two finished steps, their documents reset to the state before and written again by Codex (gpt-6.3-astra) from a task and the code, in the fence
(`out/codex-reviewer/writer/`): the newest models (README, user guide, three files in `docs/`) and S9 (records, coaching rules).

- **Time:** 2 to 4 minutes a run, 5 for a whole README. Two runs side by side worked. Low effort was hardly faster than medium (2:00 and 2:40).
- **Correct:** the dozen statements checked against the code were right; the others were not checked. Codex found facts the merged documents lack: test requests still run when a
  spending limit is reached, and `docs/server.md` wrongly says that only the Claude key is shared.
- **Weak in round 1:** right lines reworded, a still open point dropped from `STATUS.md`, the "Decided" line missing in `HISTORY.md`, one decision of
  the user missing in the coaching rules. Tighter instructions fixed all but one reworded line.
- **Weak in round 2:** too long (377 added words in `docs/conventions.md`, 142 in the merged version). With a limit of words per file in
  the task it was 158, and the five files stayed within 10% of their limits.

- **In its own style** (round 4, and the whole README written anew): every link, picture, command and Privacy row was kept. It dropped the names in
  the credits, because the instructions forbade names of people. They now forbid names of athletes only. The user compared the styles side
  by side and chose Codex's own (2026-12-24).
- **Not tried:** writing in the fence as it is since the last review (without most of `/etc`). A short request to Codex worked in it.

So the facts can be trusted to a check, but length, dropped lines and reworded lines need a limit and a look at the difference every time.

## Steps

### 1. `tools/codex-fence.sh`: the shared part (`executor`)
`codex-review.sh` is split: export, checks of the export, login, relay, fence, fence test and clean-up move unchanged into a file that both scripts
source. That includes the rules from the reviews: no results behind a link, only three entries of `/etc`, a neutral computer name, the checks before a renewed
login is taken back. The review behaves as before. The only new choice is whether `/review` can be written to; the fence test checks for what was chosen.

### 2. `tools/codex-write.sh <step> <task file> <document>...` (`executor`)
Example: `tools/codex-write.sh s12 out/s12/codex/readme.md README.md docs/user-guide.html`. In order:
1. **Check the arguments.** A document is `.md` or `.html`, inside the repository, not ignored by git, no link, and not in `.claude/`
   or `src/`, nor `training-principles.md` or `cycle-science.md`. It may be new. No document at all is allowed: then only the answer counts (interface texts). Anything else stops the script.
2. **Export** as for a review, with `step.diff` against main. Here the diff may be empty, because a task can be about documents only.
3. **Fence and its test** as for a review, with a writable `/review`, which is a copy.
4. **Write:** the same `codex exec` call as the review, with `--effort medium`. The prompt is `tools/codex-writer.md` plus the task file.
5. **Take back** only the named documents, after the fence has ended. Each must be a regular file whose path has no link in it (Codex could
   leave a link to a private file, which would be followed out here), not empty, and unchanged in the checkout since the export. If one fails,
   none is taken back. Changes to other files are ignored and named in a warning.
6. **Result:** `out/<step>/codex/<name of the task file>.patch` (exactly what Codex changed), `.answer.md` and `.log`. The script prints the model, the time, the
   added and removed words per document, and the answer. The patch is there also when nothing was taken back.

Two runs at the same time with different tasks must not disturb each other: each deletes and writes only its own three files. They share one login: if both
renew it, the first one's stays and the second gives the warning that exists already. `--check` works as in the review script.

### 3. `tools/codex-writer.md`: the instructions (main session, from the trial: `out/codex-reviewer/writer/codex-writer-own.md`)
Correct (every statement checked in the code), complete (what the task lists, exceptions included; no true statement dropped), small (only the
passages the task is about, within the limit of words the task gives per file), public (no personal data). The style is
Codex's own: it is told not to imitate the documents as they are, and may rewrite the whole paragraph or list entry the task is about. The answer lists each statement with its place in the code, and older statements elsewhere that are now wrong.

### 4. Tests (`executor`)
`tools/codex-review-test.sh` keeps passing with its checks unchanged, except where it copies the script to break it. `tools/codex-write-test.sh`, with the same
made-up repository and fake `codex` (shared setup in one file): a changed and a new document are taken back; a change to code or to a document that wasn't named
is not, and gives the warning; a link, a link in the path, an empty file and a document changed in the meantime are not; each refused argument stops it before
Codex starts; the fence opened on purpose stops it; a failed run changes nothing; two runs side by side. Each rule broken once and seen to fail.

### 5. Rules (Codex writes them, as its first real task)
In `CLAUDE.md` and `development-workflow.md` (overview, sections 3, 5, 6, 8, 10, templates), `PLAN.md` (decision), `STATUS.md`:
- Who writes what, as in the table above. A plan names the documents a step changes; the `executor` doesn't write them.
- **The task** names each file, its reader, its limit of added words, and the facts the code doesn't show: decisions, results, times, what is left open. It
  goes to OpenAI, so it has no names, health or training data, server addresses or logins.
- **When:** the documents once the code is final, before the reviews, so that the reviews see them too. The records after the user's approval.
- **Claude's check:** read the patch, not the answer. Every new statement against the code or the task; every removed statement (is it wrong now, or said
  elsewhere?); passages the task wasn't about are undone. Claude corrects a wrong fact in as few words as possible and never rewords for style.
  If more is wrong, Codex gets one second run with the list; not a loop.
- If the script stops or Codex's limit is used up, Claude writes the text and says so. Never work around the fence.
- `HISTORY.md`, line "Written": who wrote the documents and how many statements Claude had to correct.

## Not included
Rewriting documents that exist (they change when a step touches them), pictures, the two statements in `docs/server.md` found in
the trial (go into Open questions), the user's global `CLAUDE.md`.

## Done when
- Both test scripts pass, each in under a minute, and the stop hook passes with 0 warnings.
- `tools/codex-write.sh --check` passes on this machine.
- Main session: step 5 is written with the new script, and the three reviews ran, Codex's with the split script. It is the first of the two trial reviews left.

**Time:** building about 20 minutes; documents, reviews and fixes about 40. The reviewer was estimated at 10 to 15 in all and took much longer, because its
reviews led to four more rounds of fixes; most of what they found is in the shared part now. Later, each step takes 5 to 10 minutes more: a run for the plan, one for the
documents and one for the records, 2 to 5 minutes each, partly beside other checks.

## Execute notes
- `codex-fence.sh` also has the call of Codex and the check of its result, as both scripts need them. The test setup is in `tools/codex-test-setup.sh`.
- Beyond the plan's wording: `resources/` is refused too (`index.html` there is the app); task files can't be called `review` or `relay`, whose names the review's
  results have; a named document that Codex didn't create counts as failed. After the run the script works on a private copy of what Codex left.
- The patch has everything Codex changed, also in files that weren't named, so it is for reading and not for applying whole.
- Known and left: commands in the fence can read Codex's login, so it could end up in a document. Reading the patch before the commit is the protection. If the
  disk fills up while the documents are taken back, those already written stay; the script says so.
- Step 5, the first real run: 2 min 44 s, all four files within their limits, every fact right. Claude corrected 7 rules: "anything that is not a small fix gets a
  plan" had become code only; small fixes skip the `reviewer` too; Claude writes a plan's Execute notes itself, as a run for each note would cost minutes; and four older
  statements outside the passages, which Codex had reported. Its change to the template of the user's global `CLAUDE.md` was undone (not included).

### Fixes from the three reviews (main session)
`/code-review` 1 finding, Codex 8, `reviewer` 8, two of them the same. All fixed, except a remaining gap in 2:
1. **Writer's instructions.** They told Codex to leave out what isn't in the code, so a step plan would have lost its content. A plan is now named as the exception, and a
   task names its plan. Tried with a made-up plan (1 min 2 s): every point kept, and a wrong statement about today's code found. Drafts are in `docs/plans/`, not committed.
2. **Taking back.** Every new version is made ready beside its document, all are looked at a second time, and then each is moved into place. So an edit in the meantime, a
   read-only document or a full disk stops it before the first change, and a hard link's other name keeps its text. Left: an edit within the last milliseconds.
3. **Links** are looked for in each part of a path. A link whose target differed by a line break only had passed.
4. **Task files** end in `.md` and not in `.answer.md`, so that no task deletes or shares another's files.
5. **Login.** Runs of these scripts take turns when they save a renewed one.
6. **Rules.** No names of people in a task, not only of athletes; `CLAUDE.md` tells the `executor` to leave documents alone; buffer steps and the file table; the two
   statements in `docs/server.md` are in Open questions. The user's own `executor.md` is outside the repository and unchanged.

### Codex on the final diff (main session)
Six findings, five fixed: a document's name can't have a line break; a task file must be in `out/<step>/codex/` and no link, which could have led to a private file;
a login isn't saved when the lock fails; the workflow's setup names the tools. Left: a document that belongs to another user in a shared folder can still fail after others
were replaced; the script says so. These fixes were tested, not reviewed again.
