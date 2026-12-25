---
name: smoke-test
description: Goes through the whole dashboard in the user's Chrome on made-up data and reports what is broken. Use when the user asks for a smoke test, to click through the app or website, or to check everything in the browser; before every release; in every buffer step; and, only its short page check, when a step or bounded change alters what the dashboard shows.
---

# Smoke test in Chrome

Claude opens every page in the user's Chrome, clicks through the main actions and looks at the result. It finds what the unit tests can't: script
errors, broken maps, layout. It changes no code.

| When | What | Time |
|---|---|---|
| Before a release, in a buffer step, when the user asks | Everything below | about 15 minutes |
| A step or bounded change alters what the dashboard shows (check 1 of the skill `step`) | The short page check | about 3 minutes |
| Other work | Nothing | |

**Only made-up data, never the user's own app or server.** `serve.sh` starts the app without logins, sync, Claude or downloads, on a copy that each start
makes anew, so everything in it may be clicked. Map tiles are the only thing loaded from outside.

## The short page check

Only this, after `make build` on the step's code, and again if the interface changes afterwards: load `chrome-browser`, start `serve.sh robin` (run `seed` first if `out/pictures/data-smoke` is missing or
not from today), paste `sweep.js`, run `smoke.agree()` first, then `smoke.pages()`, `smoke.phone()` and `smoke.map3d()`, search the log for exceptions, then stop the app and close the
tab. If Chrome isn't connected, don't wait: go on and say in the summary that it didn't run. It finds pages that break and the few contradictions that `smoke.agree()` knows, not wrong numbers.

## Start

1. Load the skill `chrome-browser`. If Chrome isn't connected, ask the user to open it. Don't switch to another browser without asking.
2. `make build`, so that Chrome shows the present code.
3. `.claude/skills/smoke-test/serve.sh seed` if `out/pictures/data-smoke` is missing or not from today (Today is empty otherwise). It needs the scripts in
   `out/pictures/`, which exist only on the user's computer. Without them, run only the empty app and say so.
4. In the background: `serve.sh robin` (port 8190) and `serve.sh empty` (port 8191).

## Every page

Paste `sweep.js` into the page with `javascript_tool`, again after each load. It opens every page and reports script errors, failed requests, broken text,
content that is too wide, empty pages, and notices under the menu. `smoke.agree()` compares places that show the same thing (tiles and their details, the last activity,
Today after a change in Plan, texts after a change of language) and changes a planned session; it needs English and a page that was just loaded.

| App | Run |
|---|---|
| 8190 | `smoke.agree()`, `smoke.pages()`, `smoke.phone()`, `smoke.map3d()` |
| 8190, after clicking Deutsch, then Français in Settings | `smoke.pages()` |
| 8191 | `smoke.pages()`, `smoke.phone()` |

Then look at a screenshot of each page (scale 0.6; long pages in parts), and of Today, Trends and Plan in the dark theme and at phone width. The script doesn't see
overlaps, cut text, wrong colours or numbers that contradict each other, on one page or between two.

## Main actions

Use `smoke.button(text)` or real clicks, and check the result each time:

- **Today:** each of the five tiles opens its detail, Escape closes it. "How did it go?": Save works only with an entry; Save and Skip bring the next activity.
- **Trends:** every range, Hours, Distance and TSS, the chart's tooltip, a "?" opens the right entry in Metrics.
- **Plan:** Mark done, Undo, Remove. **Then open Today without reloading: it must show the change.** Calendar: another month, Today. A session, an activity, the
  day before and after.
- **Map:** the filters, Peaks, a pin's popup. In 3D too, and closing the popup must remove the highlighted track.
- **Year in review:** all cards with the arrow keys, to the picture.
- **More:** search in Metrics with and without a hit. Athlete: Edit file, Cancel.
- **Server gone:** stop the app on 8190. The page must say so, and recover by itself after the next start.

Don't click "Disconnect Coros" or "Restore" (their dialogs block Chrome), "Send to device", or the logins.

## End

- Check each finding in the code before reporting it, and look it up in `STATUS.md` (Known limits, Open questions): is it new?
- Search the logs of both apps for exceptions.
- Set the language back to English and the theme to "Like the system", close the tabs you opened, and stop the two apps you started, by their process ids.
- Report the findings, worst first: what the user sees, where, and the cause. Then say what was not checked. Don't fix anything without asking.
