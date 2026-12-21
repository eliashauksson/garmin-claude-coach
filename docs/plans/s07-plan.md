# S7 plan: Claude's review of the year

Planned by: Fable, effort high, 2026-12-21
Approved by user: 2026-12-21 (the draft and the five decisions; the trial ran after that)

## Goal
A card `review` in the year story, before the summary: on the athlete's click Claude writes a short review of that
year from its numbers, three short paragraphs and one thing to build on. It is stored per year, translated like
Claude's other texts, and can be written again once the numbers have moved. A failed request leaves the story
whole. Step S7 in [IMPLEMENTATION.md](../../IMPLEMENTATION.md).

Decided by the user (2026-12-21):
- **Model and effort:** Opus 5.5 at medium by default; the athlete can change it in Settings like every task.
- **Written on the athlete's click,** never by itself and never through the batch.
- **Three short paragraphs and one thing for next year,** in the plain voice of the coach's notes, to "you".
- **Numbers only:** the takeaways of the coach's notes are not read.
- **The names of the summits reached go to Claude** with the numbers (the highest, the most visited, the first-time
  peaks). Activity names, ids and GPS tracks never do.

Set by this plan (say so at the review if another value is wanted):
- **The numbers are rounded as the cards print them,** so the review and the cards agree: whole numbers, except
  hours under 10 and the average RPE (one decimal). Sleep as "7 h 05 min", race times as "0:21:30".
- **Only the values, no ready-made changes.** Claude gets this year's and the year before's value and is told not to
  calculate. The trial showed it then writes both values or a word ("about half"). So the cards' percent rule gets
  no second copy.
- **The goal reaches Claude through `claude/knowledge`** (training principles and athlete.md), as in every task. A
  number from athlete.md (the race date) may appear in the review.
- **The review rides in `/api/year/:year`** as `:review`, so the server decides whether the card is shown: in a year
  with activities, when Claude is connected or a review is stored.
- **"Write again" is offered when the stored input differs from today's.** In a year in progress that is every day.
- **A rewrite that fails keeps the earlier text.**
- **A pending row older than 15 minutes reads as failed** (the app was stopped while Claude wrote), so the page
  doesn't poll for ever. A second click while one is fresh starts nothing.
- **The card's colour** is yellow, the chapter of the plan and the coach.
- **On the costs page** the task is "Year review", in the neutral grey of the test calls: it runs about once a year,
  and the seven task colours stay as they are.

## Conventions touched
- *Claude:* every call through `claude/request`; the task `year_review` in `ai-settings/tasks` and so in `defaults`;
  its model has a price (`claude-opus-5-5` is in `costs/prices`); personal values from the athlete document; Claude
  changes nothing by itself (the review is text only).
- *Athletes and the API:* the review is in the athlete's own database; the background work is a `future`, which
  carries the athlete; no new global atom.
- *Interface:* the server decides what the year shows; every text in `t`/`tk` with Swiss German and French; the
  metrics entry `year-review` gets a sentence; inside `.story` the dark tokens.
- *Sync and data:* a new table through `db/ddl` (`CREATE TABLE IF NOT EXISTS`): `/code-review high`.
- *Peaks and maps, Kept in step by hand:* Privacy. Something new leaves the machine (the year's numbers and summit
  names, to Claude): the README's table, the list at the top of docs/development.md and the Peaks privacy entry in
  docs/architecture.md are checked and changed together. "GPS tracks never leave the machine" still holds.
- *Code:* `coach.year-review` is not pure (database, Claude); its `context` is a pure function and tested without
  a database. `!` for side effects.
- Not touched: writes to Garmin/COROS, sync, the metric and load formulas, peak matching, cycle tracking.

## Approach
- **One new namespace, `coach.year-review`,** built like `coach.debrief`: what Claude sees, storage, asking.
  `coach.year-data` and `coach.year` don't change, so the namespace takes the answer of `year-data/summary` as an
  argument and no cycle arises.
- **`context` (pure)** turns that answer into Claude's input. It is the border the Privacy line rests on, so the
  test is on it: no id, no activity name, no track, no CTL line.
- **The input is stored with the text** (`numbers`). It shows later what the review was written from, and comparing
  it with today's input is the whole "numbers have moved" rule.
- **Writing runs in the background** (8 to 19 s in the trial). The row goes pending, the click's answer comes at
  once, and the page polls the year's answer every 4 s while `:review` is pending, as it does for a coach's note.
- **Translation as for the notes:** the texts go to `claude/translate-soon!` when written and are listed in
  `translate/current-texts`, so a language switched to later gets them; the API shows them through
  `translate/localize`. The paragraphs are stored one by one, so each is its own text to translate.
- **The prompt** (final wording below) forbids calculated numbers and praise by habit, asks for dates as the
  language writes them, and for "so far" in a year in progress.

### What was tried
The claim: from the year's numbers alone, Opus 5.5 at medium writes a review worth reading that states no number
missing from its input.

- `out/s07/trial.clj` (`dry`, `ask`, `translated`; how to run it is in its header) on `out/s07/data`, a copy of a
  real database and athlete.md. Texts, inputs and results are in
  `out/s07/reviews` and `out/s07/reviews2` (second round, after two prompt changes). Nothing is committed.
- Seven reviews: a whole year and a year so far, in English, German and French, six by Opus 5.5 at medium and one
  by Sonnet 5.5 at medium. The script looks up every number of each text in the input (also as an input number
  rounded to a whole; numbers up to 5 are not checked, numbers written as words not found).
- **Numbers:** 26 to 34 per review, none missing from the input in all seven. No review calculated a change: they
  give both values or a word.
- **Form:** three paragraphs every time, 151 to 194 words with the last sentence. The goal from athlete.md is used
  in that sentence.
- **Time and cost:** Opus 8 to 19 s and 0.054 to 0.077 USD a review (about 9,400 to 9,900 input tokens, of which
  the year's numbers are about 4,000 characters; 800 to 1,900 output tokens with thinking). Sonnet 6 s, 0.025 USD.
- **Found and changed:** the first German review wrote dates in the form 2026-03-05. With the prompt's line on
  dates the second round wrote them out in German and French. The paragraph limit went from 60 to 50 words.
- **Sonnet** kept the numbers too, but wrote dates without the German dot and stayed more general. Opus stays the
  default.
- **Translation:** the English review through `translate/translate-chunk!` into German and French in one request:
  four texts, none left in English, the numbers unchanged. It changed the spelling of a race's name (see Out of
  scope).
- **Not covered:** summit names and cycling power (the copy has neither peaks nor power), the card on a phone, and
  the rounding of this plan (the trial's input had one decimal).
- Eight requests, about 0.43 USD.

### Alternatives dropped
- **Ready-made percent changes in the input,** from one rule in `.cljc` that the cards use too: not needed, see
  above.
- **A check at run time that rejects a review with an unknown number:** athlete.md's numbers and words like "half"
  would need exceptions, and the trial found nothing to reject. The prompt and the stored input are enough.
- **The review at its own URL** (`/api/year/:year/review` as a GET): the story would need a second rule for
  whether the card is shown, and "numbers have moved" needs the year's answer anyway.
- **One `text` with blank lines between paragraphs:** a translation could merge them.
- **The half-price batch:** someone waits for it.

## Changes
- **`src/clj/coach/db.clj`**, in `ddl` after `activity_debriefs`:
  `year_reviews (year INTEGER PRIMARY KEY, status TEXT NOT NULL, paragraphs TEXT, next_year TEXT, numbers TEXT,
  model TEXT, error TEXT, written_at TEXT, updated_at TEXT NOT NULL)`. Status is pending, done or failed;
  `paragraphs` is a JSON list; `numbers` the input as JSON; `written_at` is when the text was written,
  `updated_at` the last change of status.
- **`src/clj/coach/year_review.clj`** (new, about 200 lines), `coach.year-review`:
  - `system-intro`, `schema` (`paragraphs`: a list of strings, `next_year`: a string, both required),
    `stuck-after-min` (15).
  - `context [answer]`, pure. Keys, each only when the answer has it:
    - `:year :from :to :in_progress`
    - `:totals`: sessions, active_days, hours, km, climb_m, load, and `:previous` with the same
    - `:sports`: family, sessions, hours, km, climb_m · `:months`: month, sessions, hours, `:hours_by_sport` ·
      `:weekdays`: weekday, sessions, hours · `:streaks` as it is
    - `:biggest`: `:longest` (sport, date, hours), `:farthest` (km), `:most_climb` (climb_m), `:highest_load` (load)
    - `:gps_tracks`: the number of activities with a track
    - `:peaks`: visits, peaks, first_time, previous, and `:highest`, `:most_visited`, `:first_time_peaks` with
      name, near_name, ele, visits, date
    - `:fitness`: ctl_first_day, ctl_last_day, ctl_peak (value, date), ctl_peak_previous, hardest_week
    - `:cycling_power`: `:best_watts` (seconds, watts, date, previous), `:ftp_estimate`
    - `:running`: vo2max (end, start, since), race_predictions (end and start, times as clock text)
    - `:heart_rate_zones`: hours_z1_to_z5, share_z1_z2_percent and that of the year before
    - `:recovery`: sleep (avg and previous as "7 h 05 min", days), sleep_score, steps, resting_heart_rate and
      hrv_ms (avg, previous, days, lowest and highest month)
    - `:plan_and_coach`: the `:coach` section
    Never: `:years`, any `:id`, an activity's `:name`, `:series`, a peak's `:id`. Rounded as "Set by this plan" says.
    `out/s07/trial.clj` has a working `context` to start from (without its `changes?`, with the rounding).
  - `user-message [ctx]`: "Write the review of this year." and the context as JSON.
  - `row [ds year]`; private `pending!` (status, error nil, `updated_at`; the text columns stay), `finish!`
    (done, the texts, `numbers`, model, `written_at`, then `claude/translate-soon!` with the texts), `fail!`
    (failed and the message; the text columns stay).
  - `shown [ds year ctx]`: what the API shows, in the current language. Without a row `{:status "none"}`. Else
    `:status` and `:error`, and with a text also `:paragraphs`, `:next_year`, `:written` (the date) and `:stale`
    (the stored `numbers`, read back, differ from `ctx` after a JSON round trip). A pending row older than
    `stuck-after-min` shows as failed with "The review took too long. Try again."
  - `with-review [ds answer]`: the answer with `:review (shown …)` when it has `:totals` and Claude is connected
    (`claude/api-key?`) or a row exists; else the answer unchanged.
  - `write! [ds year answer]`: pending, then `claude/request` with `:knowledge (claude/knowledge
    (athlete/content))`, `:system system-intro`, the user message, `:schema`, `:task :year_review`,
    `:ref "year <year>"`, no cache; `finish!` or, on any Throwable, `fail!`. Returns the row.
  - `write-soon! [ds year answer]`: nothing when a pending row younger than `stuck-after-min` exists; else pending
    and `write!` in a `future`. Returns the row.
- **`src/clj/coach/ai_settings.clj`:** a task after `debrief`: `"year_review"`, label "Year review", Opus 5.5,
  medium; about: "A short review of your year, written from its numbers when you ask for it."; why: "Read once a
  year, so the wording counts; it runs only on your click and costs a few cents." Not in `batchable`.
- **`src/clj/coach/translate.clj`:** `current-texts` also takes the paragraphs and `next_year` of every row of
  `year_reviews` that has a text. The ns docstring's list of texts gets the review.
- **`src/clj/coach/api.clj`** (over 600 lines, about ten more): `/year/:year` answers
  `(year-review/with-review ds (year-data/summary …))`; new `["/year/:year/review" {:post (guarded …)}]`:
  `(claude/api-key)` first, as the note's route; a year without `:totals` is a 400 with "No activities in {0}.";
  else `write-soon!` and `{:review (shown …)}`.
- **`src/cljs/coach/app.cljs`** (over 600 lines, one more): `fetch!` also checks again while
  `(= "pending" (get-in data [:review :status]))`; its comment names the review.
- **`src/cljs/coach/views/year/review.cljs`** (new): `review-card [{:keys [year review]}]`. A word headline "Your
  review". By status:
  - none: "Claude reads this year's numbers and writes a short review: what stood out and what to build on." and
    the button "Write my review" (`[:api "POST" "/api/year/<year>/review" nil]`).
  - pending: the inline spinner and "The coach is writing your review…".
  - with a text: the paragraphs (`p.story-text`), "To build on" with `next_year` (`.story-build`), the hint
    "Written on {0}." and, when `:stale`, "Your numbers have changed since." with the button "Write again".
  - failed: "The review could not be written: {0}" and "Try again"; an earlier text stays above it.
  The buttons stand in `.story-buttons`, as the summary's, so a tap on them doesn't move the story.
- **`src/cljs/coach/views/year.cljs`:** `{:id :review :accent "yellow" :shown? :review :view review/review-card}`
  before `:summary`; the ns docstring's sentence on what the story shows names the review.
- **`src/cljs/coach/views/costs.cljs`:** `{:id "year_review" :label (tk "Year review") :color "--fam-other"}`
  before the test calls.
- **`src/cljs/coach/views/metrics.cljs`:** `year-review`'s `:what` gets a sentence: on the card before the last,
  Claude writes a short review when asked, from the year's numbers and the names of the summits reached; the
  request is listed under the API costs. Its two translations get the new key.
- **`resources/public/css/app.css`** (grep for `.story-hint`, don't read the file): `.story-text` (the review's
  paragraphs: left-aligned, about 16 px, line height 1.5) and `.story-build` (the last sentence, set off by a bar
  in the chapter's colour and its small label).
- **`src/cljc/coach/i18n_de.cljc`, `i18n_fr.cljc`:** every new text (add entries, don't read the files).
- **Documents:** `docs/conventions.md` (Claude: the year's review is written from `year-review/context` only,
  numbers and summit names, with a pointer to its test), `docs/architecture.md` (the namespace, the card in
  views/year/, the Peaks privacy entry: summit names go to Claude with a review), `README.md` (the Privacy table's
  Claude row and the feature's lines), `docs/user-guide.html`, docs/development.md's list if it needs it. No
  picture in `docs/img/` changes.

### The prompt (`system-intro`)
```
You write the athlete's review of one calendar year, as their coach. The year's numbers are in the user
turn, as the app's year in review shows them: totals and sports, months and weekdays, biggest days and streaks,
summits, fitness (CTL), records, heart-rate zones, sleep and recovery, and how the plan and the coach were used.
`previous` is the same dates of the year before; where it is missing there is nothing to compare with. The
athlete's goal is in athlete.md.

How to write:
- `paragraphs`: three short paragraphs of at most three sentences each (under 50 words), plain words, to the
  athlete ("you"). First what stood out in the year, then what the training did (fitness, records, intensity),
  then how the body and the plan held up (sleep, recovery, planned sessions). Leave out what the data has
  nothing on.
- `next_year`: one sentence, the one thing to build on next year, in view of the athlete's goal.
- Use only numbers that are in the data, written as they are there. Never calculate one yourself: no
  differences, sums, percentages, averages or conversions. Say "more", "less" or "about half" in words.
- Never praise by habit, and never invent a cause: a drop can have reasons you don't know (illness, injury,
  work). Name it plainly without guessing why. No diagnosis.
- Dates as the language writes them, day and month without the year ("5 March", "5. März", "5 mars").
- `in_progress` true: the year isn't over. Write about the year so far.
- You change nothing in the plan.
```

## Correctness
- **What leaves the machine:** exactly `context`'s output and the knowledge block. The test walks the whole
  context for forbidden keys, on an answer that has every section.
- **One review per year and athlete** (the primary key, the athlete's own database). Two clicks give one request.
- **Stale** compares data, not text: both sides go through JSON, so keywords and number types can't differ by
  form. A change of `context` in a later step makes every stored review "Write again"; that is accepted.
- **The year before** is in the input only where `year-data/summary` compares (the records begin before it), so
  the review can't compare where the cards don't.
- **Cost:** every request is logged by `claude/request` under `year_review`; the spending limit and missing
  credits stop it there and end as a failed row with the message.
- **Must not change:** the answers of `/api/year/:year` for a year without activities and of `/tracks`
  (`api_test/year-test`), `year_test`, every other task's defaults.
- Second definitions (load, readiness, snapping): not affected.

## Tests
New `test/coach/year_review_test.clj` (Claude replaced with `with-redefs` as in `debrief_test`; today pinned),
each seen to fail once:
- `context-test`: an answer with every section, activity names, ids and a CTL line. The context has no `:id`,
  `:series`, `:years` or activity `:name` at any depth; summit names are there; sleep is "7 h 05 min", a race time
  a clock text, 212.4 hours are 212 and 6.4 hours stay. A section the answer lacks is absent. Broken by: keeping
  `:name` in `:biggest`; rounding nothing.
- `write-test`: the row is done with paragraphs, `next_year`, model, `numbers` and `written_at`; the request has
  `:task :year_review`, `:ref "year 2026"` and the context in its message, and the activity's name is not in it.
  Broken by: another task key.
- `failed-test`: a request that throws leaves a failed row with the message; a retry writes it; a rewrite that
  fails keeps the earlier paragraphs. Broken by: `pending!` clearing the text columns.
- `stale-test`: `shown` right after writing has `:stale false`, with one number changed `true`. Broken by: comparing
  the stored string with the map.
- `stuck-test`: a pending row 20 minutes old shows as failed and `write-soon!` starts a request; a fresh pending
  row shows as pending and `write-soon!` starts none. Broken by: `stuck-after-min` 0.
- `shown-test`: no row gives `{:status "none"}`; with stored translations `shown` is German when the language is.
  Broken by: leaving `localize` out.

Changed:
- `api_test`: a year with an activity has `:review {:status "none"}` with Claude connected and no `:review` without
  (`claude/api-key?` replaced); the POST answers pending and, for a year without activities, 400. The existing
  `year-test` stays as it is. Broken by: `with-review` ignoring the key.
- `ai_settings_test`: `year_review` is in `defaults` with Opus 5.5 and medium and never goes through the batch
  (`batch?` false for `:auto`). Broken by: adding it to `batchable`.
- `translate_test`: `current-texts` holds a stored review's paragraphs and last sentence. Broken by: leaving the
  query out.
- `i18n_test` (existing) fails until the new texts have both translations.

## Done when
1. `echo '{}' | .claude/hooks/test-on-stop.sh` passes; show the end of `target/claude-stop-hook.log`.
2. `COACH_SHARED_DIR=$(mktemp -d) clojure -M:test -n coach.year-review-test` passes; `make build` has no warnings.
3. The look, as soon as it works: a made-up database on port 8090 (`out/s06/seed.clj`, browser scripts in
   `out/s07/`, Playwright from `out/s06/pw`), `#/year?y=2026&c=review`. Claude drives it in Chromium at 390 × 844
   and on a desktop: the card before a review, the click, the spinner, the text in the three languages, "Write
   again" after an activity is added, a failure (a spending limit of 0) with "Try again", the story's taps and
   swipes around the buttons. Each real request costs about 0.06 USD.
4. The user: has a review written for two years on real data (`COACH_DATA_DIR=$PWD/out/s07/data make offline`
   is the copy of the trial, or `make run`), reads it in two languages and finds the requests on the costs page.

Reviews: `/code-review high` (a new table). `/simplify` only when `git diff main --shortstat -- src
resources/public/css` is over 500 lines. Check 6: no new function over 60 lines; `api.clj` and `app.cljs` are
over 600 lines and grow by about ten and one.

Entries for Not yet checked on approval: summit names and cycling power in a review on real data; the card on a
real phone and in Firefox; French read by someone who speaks it; a review while the spending limit or the credits
are out, if not seen; whatever of point 4 the user did not do.

## Risks
- **The text is long for a phone** (German ran to 190 words): the card scrolls. If it reads badly, lower the
  word limit in the prompt; don't shrink the font.
- **The page blinks to "Loading…" after the click:** `app/api!` drops the year's answer before it loads again, as
  after every write since S5. If it disturbs, tell the user; a change belongs to the Open question on reloading.
- **Polling loads the whole year's answer every 4 s** (40 to 73 ms on the server) for up to a minute: accepted.
- **Claude states a number that isn't in the input:** not seen in seven reviews. If the look shows one, tighten
  the prompt and write it into Execute notes; no checker.
- **A review differs from a card by rounding:** the context must round as the card prints (see the card's own
  code in `views/year/`), not as the trial did.
- **`api-key?` is true in tests where `ANTHROPIC_API_KEY` is set:** replace it in the tests that depend on it.
- **A late answer after 15 minutes** (the request retries up to six times): `finish!` still stores it, and the
  failed card turns into the text at the next load.

## Out of scope
- Writing by itself, the batch, the review on the picture, the coach's notes as input, a check of the text at run
  time, a button to delete a review, an eighth task colour.
- Changing `coach.year`, `coach.year-data`, the cards' formatting, `app/api!`'s reloading.
- A release; the speed step; the buffer step's findings.
- Found while planning, for `STATUS.md` Open questions at the step's end: the costs page has no label for the tasks
  `debrief` and `coach_chat` (`views/costs.cljs`, they show their ids in grey); the translation changed the
  spelling of a race's name, though its prompt says names stay; the average RPE on real data is close to 1, which
  looks like another scale (belongs to S5's check on real data).

## Execute notes
Built 2026-12-21 (Opus 5.6). No change in design. Small ones:
- **Longest and farthest activity** go to Claude as "5 h 03 min" and with one decimal (km), as their card prints them,
  not as whole numbers.
- **Weekdays by name,** not 1 to 7 (review): a number leaves open which day the week starts with.
- **One statement marks a review as pending,** so two clicks at once start one request. `write!` takes the row's
  `updated_at`, and `finish!` and `fail!` change only the row of their own request (review): a request given up after
  15 minutes would else replace, or mark as failed, a newer review. A late answer is still stored when nobody asked again.
- **A refused click shows its reason on the card** (review), from the app's `:flash`.
- **`.story-card` has `min-height: max-content`** (review): a card taller than its 820 px ran up over the year picker, seen
  with the German text. Measured at four sizes: the review starts 16 px under the bar, all other cards are unchanged.
- **Not tried for real:** a spending limit of 0. The limits file belongs to the whole installation, so a stand-in answer
  was used.
