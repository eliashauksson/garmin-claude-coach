Approved by user: 2026-12-29 (Fable for plans, a paid trial of about $2).

# S30 plan: Better models while the Max credit lasts

Planned by: Opus 5.6, 2026-12-29. S18 to S29 belong to other branches or are left free for them.

## Goal

Settings › Claude & API costs gets one switch: **"I have Claude Max or better ($100 of API credit a month)"**. It is off at
first. On, every task uses a better model, with more effort where that helps, until $90 of the $100 is used. Then the app goes
back to today's token-saving models by itself. Below the switch: "Better models are on. $12 of $100 used in the last 31 days."

The switch is the main athlete's and counts for everyone on the server, because all share one API key and so one credit.

## Which task gets what

| Task | Today | With the switch on | Per request | Requests a month | Cost a month |
|---|---|---|---|---|---|
| Season plans | Opus, high | **Fable, high** | $0.18 → 0.46 | 1 | $0.20 → 0.50 |
| Week plans | Opus, medium | **Fable, high** | $0.13 → 0.60 | 9, 5 as batch | $0.80 → 3.90 |
| Plan adjustments | Opus, high | **Fable, high** | $0.15 → 0.36 | 8, 4 as batch | $0.90 → 2.50 |
| Ask the coach | Sonnet, medium | **Opus, high** | $0.05 → 0.08 | 30 | $1.60 → 2.50 |
| Coach's notes | Sonnet, medium | **Opus, medium** | $0.03 → 0.07 | 30, 25 as batch | $0.60 → 1.20 |
| Athlete chat, first interview | Sonnet, medium | **Opus, high** | $0.04 → 0.10 | 5 | $0.20 → 0.50 |
| Athlete summary | Haiku, high | **Sonnet, high** | $0.001 → 0.03 | 4 | $0.01 → 0.10 |
| Year review | Opus, medium | **Fable, high** | $0.05 → 0.11 | rare | under $0.05 |
| Session structure | Sonnet, medium | **Opus, medium** | $0.05 → 0.10 | once | under $0.05 |
| Translations | Sonnet, low | Sonnet, low | $0.04 | 40 | $1.60 |
| **Together, one active athlete** | | | | | **about $6 → $13** |

So $90 covers about seven active athletes, and the way back to the saving models is a safety net that should rarely be needed.

- **Corrected after the trial** (2026-12-29): approved with $11 a month. Season, week, adjustment, chat and summary are measured now, once or twice each.
- **Where the other figures come from:** prices from `costs/prices`; batch is half price. Tokens for plans, adjustments, summary,
  translations and year review are averages of the app's own log in the trial databases (1 to 8 requests each). Those for the
  chats, notes and structure are guesses, and so are all request counts. Effort is scaled with the page's own rough factors
  (medium 0.75, high 1). Fable may think more or less than Opus at the same effort. The real figure can well be half or double.
- **Why not higher than high:** Anthropic advises `high` as the start for Fable 5.2 and calls gains above it uneven. It also
  says most work is fine on Opus 5.6. Fable for the plans is therefore a judgement, not a measured gain.
- **Translations** stay: short texts don't need a bigger model.

## Choices for the user

1. **The models above,** Fable for plans. *Recommended,* since the credit easily pays for it. The other way: Opus at high effort
   for plans too, about $9 a month in place of $11.

## Approach

- **State:** one shared file in the app folder, `claude-credit.edn` (`{:max true}`), beside `claude-limits.edn` and like it in
  `.gitignore`. Read with `paths/read-edn-map`, written with `paths/replace-file!`. Missing or unreadable means off.
- **Counting:** the costs in every athlete's `api_calls` of the last 31 days, added up (`paths/athletes`, as `costs/by-athlete`).
  Anthropic renews the credit on the subscription's billing day, which the app can't read. No billing month is longer than 31
  days, so this sum is never less than what the app used since the renewal, and nobody has to enter a date. After
  a month that used up the credit, the better models come back a little late.
- **If an athlete's database can't be read,** the sum is unknown: token-saving models. (Limits do the opposite; they must not stop
  the coach.)
- **Choosing:** `ai-settings/tasks` gets `:credit {:line :effort}` per task. `ai-settings/for-task`, which every request already
  asks, returns it while the credit counts. A task whose model or effort the athlete changed by hand keeps that choice; a stored
  choice equal to the recommended one doesn't count as changed.
- **The $90 line** leaves room for requests under way and for batches, which are counted only when they come back.
- **Page:** the switch and its sentence above the model table; the table shows the model in use now, marked "with credit". Two new
  sentences: the credit must be claimed once on claude.ai for the organization the key belongs to, and the app can't see
  credit used elsewhere. English, German, French.
- **Route:** `PUT /api/claude/credit`, main athlete only, like `/claude/limits`.
- **Unchanged:** the limits per athlete. In dollars they are reached about twice as fast with the better models, and the page says so.
- **Conventions and documents:** Claude and Athletes groups, `docs/architecture.md`, `docs/server.md`, README, user guide. Nothing
  new leaves the machine.

## Risks

- **Time:** Fable at high effort may take longer. Two season plans already ran into the time limit in S14. The paid trial measures
  time and output against the limits of 10 minutes and 32,000 tokens.
- **Refusals:** in a batch there is no fallback model. The trial sends made-up athletes with pain and illness notes.
- **Empty credit:** if it is used up outside the app and no credit was bought, every model stops, the saving ones too. Today's
  message and link appear then.
- **Terms:** Anthropic's credit terms let only the account holder use credits. Whether other athletes on the server are covered is
  not stated.

## Tests

- Off, missing and unreadable file: every task's model and effort as today (the present defaults).
- On: each task gets its row of the table above, instant and batch.
- $89.99 and $90.00 in made-up logs, spread over two athletes: better, then saving. A request 32 days old doesn't count.
- An unreadable second database: saving models.
- A choice made by hand stays; one stored equal to the default doesn't block the switch.
- Another athlete can't change it (403). The limits still stop requests.

Each new rule is broken once to see its test fail.

## Done when

- `echo '{}' | .claude/hooks/test-on-stop.sh` passes, `make build` has 0 warnings, `check_docs.py` passes.
- A paid trial on made-up athletes, about $2: one season plan, two weeks, two adjustments and one chat answer on the new models,
  each valid, with time and cost noted. The table's guesses are corrected from it.
- The user has looked at Settings › Claude & API costs on made-up data: off, on, and used up.

## Out of scope

Reading the plan or the credit from Anthropic (no such way is documented), other amounts (Ultra has $200: it works, but the app stops at
$90), Pro plans, buying credit, turning a reached limit into cheaper models.

## Execute notes

- The page says which field was changed (`:field`). A changed delivery is no choice of a model, also on a page that is out of date. A
  choice made in place of the credit's model is marked `own`; choosing the credit's model again takes it back.
- `GET /api/ai-settings` gives the credit's sum to the main athlete only.
- When a task runs on the credit's model, its row says "With the Max credit. Afterwards: Opus 5.6 · medium."
- Codex is missing in this cloud session: Claude wrote the interface text and the documents.
- The user approved the look (off, on, used up, phone) on 2026-12-29.
- The `reviewer` found four things, all fixed: the out-of-date page, the sum visible to other athletes, a choice that couldn't be taken
  back, and a missing test for batches.
- **The paid trial** (`out/s30/real.txt` on the user's computer; a made-up cyclist, commit f453cfb, before the review's fixes): 7 of 7 answers valid, no
  warning from the app's checks, 2.09 USD. Fable at high effort wrote 5,700 to 12,100 tokens (limit 32,000) and an instant answer took 57 to 128 s (limit
  600 s). No refusal, also not for fever and knee pain in a batch. A week plan costs over four times as much as on Opus at medium, as Fable
  writes three times as many tokens; the estimate had assumed a third more.
- **Codex's review** (a3b3054): 8 findings, all fixed. An athlete whose own settings put the data elsewhere, or whose folder can't be read,
  was left out of the sum (`paths/athletes`, `paths/unreadable-folder`); tokens without a known price counted as free; 1 + 63.01 + 25.99 came to less than
  90; a choice on a page from before the credit ran out was lost (the page now sends `with_credit`); two saves at once shared a temporary file; no
  test asked from the second athlete; the card said "every task" although own choices stay.
- **The `reviewer` on those fixes**, as they touch per-athlete state: with one process per athlete, another athlete's folder was remembered and not read anew after a
  move; a folder named in the settings but missing (a disk not mounted) didn't count as unreadable; the tests left out both and the first athlete's folder. Fixed.
