---
name: write-docs
description: Writes or updates the README, guides, research and study texts and interface text with Codex. Use whenever one of these is written or changed, also inside a step. Not for typos and other corrections of a word or two: make those directly.
---

# Writing with Codex

Codex writes the README, guides, `docs/research/`, `docs/studies/`, the texts around pictures and interface text, in its own style. You write everything else (`CLAUDE.md` lists it). If "Without Codex" in `CLAUDE.md` applies, or the script stops, write these texts yourself and say so. The script also stops when much of Codex's limit is used, to keep the rest for reviews. Never bypass the fence.

**One run for each step.** Everything Codex writes for a step goes into one run, once the code is final but for the interface text. If there is interface text, the run comes before the reviews; if not, beside `/code-review` and Codex's review.

## The task file

It lies in `out/<step>/codex/` and says:

- each file, its reader and its added-word limit
- every fact, with figures and exceptions. Codex writes from the task and doesn't look facts up in the code. You know them from the plan, the diff and the `executor`'s report
- for interface texts, the present text of each key
- decisions, results, times and open questions, where they belong in the text.

OpenAI receives this file. Leave out names of people, private data, server addresses and logins.

## The run

`tools/codex-write.sh <step> <task-file> [<document>...]`

```bash
tools/codex-write.sh s12 out/s12/codex/readme.md README.md docs/user-guide.html
tools/codex-write.sh s12 out/s12/codex/texts.md
```

Only named documents return from the fenced copy. Omit documents for interface text. The script refuses code, rules for models, plans, records, conventions, model cards and the workflow's own files: those are not Codex's to write.

## Checking the result

1. Read the patch, `out/s12/codex/readme.patch`, independently of the answer. Never apply it wholesale: it includes discarded edits too.
2. Check coverage and word limits. Check every statement against the code or the task, as Codex doesn't prove them.
3. Restore deleted facts unless they are obsolete or preserved elsewhere, and undo unrelated edits.
4. Correct facts minimally. Leave style alone. For larger problems list them for at most one rerun and recheck.
5. Insert Codex's answer for interface text verbatim by key, in every language the project has.
6. Count the statements you corrected, for the "Written" line in `HISTORY.md`.
