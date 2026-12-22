# Plan: always the newest Claude model of each line

Planned by: Opus 5.6, 2026-12-22
Approved by user: 2026-12-22 (the seven points under Goal)

## Goal
When Anthropic releases a new Fable, Opus, Sonnet or Haiku (5.7, 6.1, …), the app moves to it by itself. As approved:

1. **Check daily** which model is the newest active one in each line, major versions too. No athlete data is sent.
2. **Choose a line, not a version:** Settings shows "Opus (newest, now 5.6)"; saved choices are converted.
3. **Test before switching:** a tiny made-up request in the app's own format. If it fails, stay and try again the next day.
4. **Go back if needed:** if the API later rejects the new model, return to the last one that worked.
5. **Estimate the price** of a model without a known one from the previous model of its line, marked as an estimate, so
   costs and spending limits keep working.
6. **Treat unknown endings as errors:** only an answer that finished normally is used.
7. **Tell the athlete:** Settings shows when a line changed, and from which version.

Effort levels stay as they are. Not part of this: choosing an older version by hand, judging whether answers are better.

## What was tried
`GET /v1/models` with the app's own client (SDK 3.3.0, `out/newest-models/list.clj`; free, no tokens): every model has
`line` (haiku, sonnet, opus, fable, mythos), `lifecycle` (active, deprecated, retired), `createdAt` and `displayName`. The
newest active one of each line was `claude-fable-5-2`, `claude-opus-5-6`, `claude-sonnet-5-6` and `claude-haiku-5-5`, what
the app uses today. The list has no prices. Older models have dated ids (`claude-haiku-4-5-20251001`). IDs since 4.6 are
`claude-{line}-{major}[-{minor}]`, each a fixed version; there is no "latest" id.

## Conventions touched
- *Claude:* every call through `claude/request`, logged with its cost. The entry about a new model changes (step 7).
- *Code:* `!` for side effects; background jobs catch Throwable, `println` it and record the result; `i18n/t` for texts.
- *Interface:* every new text in German and French. *Athletes:* the state is shared by all athletes, like
  `claude-limits.edn`, so it is one file and not a per-athlete atom. *Privacy:* see step 7.
- Not touched: writes to Garmin/COROS, sync, migrations (no new column), formulas, peaks.

## Steps

### 1. `coach.models` (new, `src/clj/coach/models.clj`): lines, versions and the shared state
- `lines`: Fable, Opus, Sonnet, Haiku, most capable first: `:id` ("opus"), `:label` ("Opus"), `:bundled` (the id this
  release was made with: the four above), `:fallback?` (false for Haiku). It replaces `ai-settings/models`, `model-ids`
  and `replaced`. Mythos is not offered.
- Pure `parse`: `claude-{line}-{major}[-{minor}]` → line and version, else nil. A dated id or a variant with a suffix is
  nil for choosing. Pure `newer?` compares versions as numbers (5.10 is newer than 5.9, 6 newer than 5.9).
- Pure `candidate`: from the listed models, the newest **active** one of a line that is newer than the current one and not
  blocked, else nil. It never goes down.
- State in one shared file, `(paths/app-file "claude-models.edn")`, read and written like `costs/read-limits` and
  `save-limits!` (atomic move; an unreadable file counts as empty, printed). Per line: the current id, the previous id, the
  day of the change, blocked ids with the day. Changes happen under one lock.
- `current`: the newer of `:bundled` and the file's id for a line. An app update with a newer bundled model wins, and
  a block doesn't affect a bundled model.
- The namespace must not require `coach.claude`, `coach.costs` or `coach.ai-settings` (they require it).
- Add `claude-models.edn` wherever `claude-limits.edn` is named (`.gitignore`, and check installers and docs).

### 2. Choices are lines (`coach.ai-settings`)
- `tasks` name `:line "opus"` in place of `:model`. A saved choice stores `"line"`. An older one with `"model"` is converted
  on read by the line its id parses to (dated ids and old versions too); an unknown one falls back to the default.
- `for-task` keeps returning `:model` (the current id) and `:effort`, so callers don't change. The default for an unknown
  task is Opus. `save!` takes `:line` and refuses an unknown one.
- `overview` gives the lines with the current id and version, and each line's last change (step 6).
- `fallback?` takes a model id and answers by its line; false for an id it can't parse.
- "Medium is Opus 5.6's own default" becomes "Medium is Opus's own default" (three languages). `api/claude-check!` uses
  the current Haiku. The docstring of `coach.translate` names Sonnet without a version.

### 3. Only a finished answer is used (`coach.claude`)
- Replace `unusable-stops` by one rule: usable only when the stop reason is `end_turn`. Anything else, nil and unknown
  ones included, is never parsed and is an error, instant and in batches. The existing messages for `refusal` and
  `max_tokens` stay; every other reason in a batch gets the existing "didn't have the expected form" text.

### 4. Prices (`coach.costs`)
- `price-of` a model id: its own entry in `prices`, else the entry of the newest priced version of its line that is older than
  it, marked `:estimated true`, else nil. `line-cost` uses it, so logged costs and spending limits count it. A model of an
  unknown line still has no price.
- A priced line made from an estimate carries `:estimated true` in the stored `lines` JSON (no migration). The overview
  answer marks such requests, and its `:prices` include the current models, marked when estimated.
- Stored costs are never recomputed, as today.

### 5. The daily check
- `claude/list-models`: the SDK's model list as plain maps (id, line, lifecycle, created, name). It isn't a request with
  tokens, so it isn't logged.
- `models/check!` gets the list function and `claude/request` passed in (as `coach.translate` does) and, for each line with
  a candidate, sends one test through `claude/request`: task `:test`, `:ref` naming the model, the candidate as `:model`,
  effort low, a short made-up knowledge block and instructions, and a schema with a list whose items end in a text (at
  least three items asked for). It passes only if the answer has the asked number of items with the asked values.
- Pass → switch, printed. Fail → stay; try again at the next daily check. No credits, a rejected key or no network is not a
  failed model: nothing is recorded.
- One test per candidate and day, however often the app restarts: the day of the last failed test is in the file.
- Scheduled once per app, beside the update checker in `api/start!`: first a few minutes after the start, then every 24 h,
  as the main athlete. Not when the app runs without sync (`make offline`), and not without an API key.

### 6. Going back
- Applies only to a line whose current model is newer than its bundled one.
- **Instant** (`claude/request`): when the API answers 400 invalid_request or 404 not_found (not credits, not the key),
  send the same request once more on the previous model. If that works, go back to it, block the new id and return the
  answer. If it fails too, the model wasn't the cause: change nothing and throw the first error. Both attempts are logged.
  A test request, or one with an explicit `:model`, is never retried.
- **Batch:** an errored result of the same two kinds goes back and blocks the id at once; the job fails with the existing
  message, and the next try uses the previous model.
- A blocked id stays blocked until a release bundles it or a newer version appears.

### 7. Settings page and documents
- `views/costs.cljs`: the model menu lists lines: "Opus (newest, now 5.6)". "Recommended" and the estimate use the line and
  its current model. `app/ai-setting!` sends `:line`. The price table shows the current models from the answer in place of the
  list of ids written in the view, and used ones as today; estimated prices and costs get "≈" and one sentence saying why.
- Below the table, one line per changed line: "Opus 5.7 since 3 January 2027, before that 5.6."; for a blocked one: "Opus 5.8
  was turned down on …; staying on 5.7." Nothing when nothing changed. Dates as the page writes them elsewhere.
- `docs/conventions.md` (Claude): a new line or price needs an entry in `models/lines` and `costs/prices`; a release
  bundles the newest tested models. `docs/architecture.md`: the new namespace and the daily check. `docs/development.md` (Claude
  costs), `README.md` (the cost feature) and `docs/user-guide.html` (What Claude costs): the app uses the newest model of
  each line by itself, tests it first, and a new model's cost is an estimate until the next app update. The README's
  Privacy table: the daily look at the model list and the made-up test, no personal data.
- Don't edit `STATUS.md` or `HISTORY.md`: they are done at the merge.

## Tests
In `models_test.clj`, and the existing tests of ai-settings, claude (batch, credits), costs, spending limits and the API.
No test calls the API or writes outside a temporary folder. At least:
- versions: 5.10 > 5.9, 6 > 5.9, dated ids and suffixes ignored, never down, deprecated and retired ignored, blocked ignored;
- the file: unreadable, missing, a bundled model newer than the file's, a bundled one that was blocked;
- old saved choices (`claude-opus-5-5`, `claude-sonnet-5-6`, an unknown id) become lines; `scope` and `delivery` stay;
- the check: switches after a passed test; stays after a short list, a wrong value, a 400; records nothing without credits or
  network; not twice on one day; no key, no call;
- going back: 400 on new and fine on old goes back and returns the answer; 400 on both changes nothing; a bundled model
  is never left; a test request isn't retried; a batch error of the two kinds goes back, others don't;
- stop reasons: `end_turn` only; nil, `pause_turn` and an invented one are errors, instant and batch;
- prices: a newer unknown version gets the previous one's price, marked; the spending limit is reached with it; an unknown line
  has none.

Break each new rule once in a copy and see its test fail. Then `echo '{}' | .claude/hooks/test-on-stop.sh` (with
`COACH_SHARED_DIR=$(mktemp -d)`) and `make build` without warnings.

## Done when
- All tests pass, lint and build have 0 warnings.
- On a made-up database on port 8090, with a made-up `claude-models.edn` in which Opus is on 5.7 since a day and 5.8 is blocked,
  Settings shows the menu, the two sentences and the estimated price. The scripts go into `out/newest-models/`.
- No request with tokens is sent while building; a real switch can only be seen when Anthropic releases a model.

## Risks
- A test can pass and the coach's answers still get worse. The athlete reviews every plan.
- A dearer new model makes costs and limits read too low until the next app update.
- A 400 from a fault of our own costs one extra request on the previous model, only while a line runs on a model newer than
  its bundled one.

## Execute notes
