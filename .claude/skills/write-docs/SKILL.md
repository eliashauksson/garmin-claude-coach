---
name: write-docs
description: Writes or updates the README, guides, research and study texts and interface text with Codex. Use whenever one of these is written or changed, also inside a step. Not for corrections of a word or two.
---

# Writing with Codex

Codex writes these texts in its own style, from facts that you give it. Without Codex (`CLAUDE.md`), write them yourself and say so.

1. **Write the task** in `out/<step>/codex/`: each file with its reader and a limit of added words, and every fact with figures and exceptions. Codex doesn't look facts up in the code. For interface text, give the present text of each key. OpenAI receives the file, so leave out names of people, health and training data, server addresses and logins.
2. **Run it,** once for a step if possible. Omit the documents for interface text:

   ```bash
   tools/codex-write.sh s12 out/s12/codex/readme.md README.md docs/user-guide.html
   ```

   The script refuses code, plans, records and rules, and stops when much of Codex's limit is used, to keep the rest for reviews.
3. **Check the result.** Read the patch, `out/s12/codex/readme.patch`, but don't apply it: it includes discarded edits. Check every statement against the code or the task, and restore facts that were dropped. Correct facts and leave the style alone. Insert interface text word for word, in English, German and French.
