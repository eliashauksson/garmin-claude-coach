# S17 plan: the wiki

Planned by: Opus 5.6, 2026-12-25
Estimated time: building about 50 min (half of it texts in three languages), checks about 1 h
Approved by user: 2026-12-25
Checked before approval: 17 points, 17 changed the plan
Based on: `main` at 9e4923a

## Goal

A wiki inside the app, in English, German and French, with three parts:

1. **Metrics**, the present page, with much more detail for each of its 64 entries.
2. **How a training is built**: from the goal to the season, the week, the single session and the morning check.
3. **Training principles** for every sport the app plans, one page each, plus a page with what they share.

Asked for by the user on 2026-12-25, in this order. Like S9 to S16 it has no entry in `IMPLEMENTATION.md`.

## Conventions touched

- **Interface:** `t`/`tk` with both translations; every shown metric has an entry. The entries move, so this rule's path changes.
- **Kept in step by hand:** "a shown metric ↔ its entry" becomes a test. New: `training-principles.md` ↔ the wiki's principles, held by a test.
- **Claude:** `training-principles.md` is only read here. It and every request to Claude stay byte for byte the same.
- Not touched: metric and load formulas, plan rules, database, API, file formats. Nothing new leaves the machine, so the Privacy table stays.

## Approach

**In the app, not on the website.** The "?" links beside the numbers already open the Metrics page, the app has three languages, and it works offline.

**Texts are data, apart from the views.** They go into `src/cljc/coach/wiki/`, so that the JVM tests can read them. They are marked with `tk` and translated
in the two dictionaries like all interface text. These namespaces hold data only; don't write "Pure" in their docstrings (`conventions_test` would ask
for an entry in `.clj-kondo/config.edn`).

**Pages by main sport, chapters by discipline.** Rules are shared within a main sport, so a page per discipline would repeat most of its text. The wiki's
start page names every discipline and links to its chapter:

| Page (`:id`) | `main-sport/sports` it covers | Chapters for disciplines | Sections of `training-principles.md` |
|---|---|---|---|
| Shared basics (`basics`) | all | none | GENERAL |
| Running (`running`) | `:running` | Road 5K to marathon, Trail and mountain, Ultra, Several races | RUNNING |
| Cycling (`cycling`) | `:cycling` | Road, Gravel, Mountain bike | CYCLING |
| Mountain sports (`mountain`) | `:mountain` | Mountaineering, Ski touring and skimo, Trekking | MOUNTAIN SPORTS |
| Swimming (`swimming`) | `:swimming` | Pool, Open water | SWIMMING |
| Triathlon and duathlon (`triathlon`) | `:triathlon`, `:duathlon` | Short, Long, Duathlon | TRIATHLON / DUATHLON |

**The source of every rule** is `training-principles.md`; reasons and figures behind it come from `docs/research/sport-training.md`. Nothing else is claimed.
The pages are written for athletes in full sentences and don't copy the book named at the top of `training-principles.md`.

**How sure a rule is** shows as a small label where the source has a grade: [A] "Strong evidence", [B] "Some evidence", [C] "Coaching practice". A value marked
only (d) gets "The app's default". A rule with neither has no label (most of GENERAL and RUNNING): the page's introduction says that these rest on the book
*Training for the Uphill Athlete*. A source line with several grades (13 lines) becomes one item per grade; where a grade is mixed ("[B/C]"), the weaker one shows.

**Every rule names its source line.** An item and a table row have `:src`, the beginning of its line in `training-principles.md`, long enough to be found once in the page's
sections (40 characters are enough for all 286 lines but one pair). Figures from the research document have their line in `:also`. Neither is shown. The tests use them for the
figures, the grades and the safety rules.

### What was tried

Scripts in `out/s17/` (gitignored).

- **Size** (`trial.py`, `wiki-size.patch`): a release build with 13,000 made-up English words and their translations. `main.js` grows from 2.26 to 2.71 MB, compressed
  from 691 to 879 KB (+188 KB, 27%). Parsing takes 153 instead of 144 ms (Node, laptop). The file is checked with the server on each load and downloaded
  again only after an update. The made-up words are shuffled, so real texts compress better. Loading the texts separately isn't worth its code.
- **The example** (`example.clj`): the made-up runner's week, session and mornings below went through `plan-rules/check-week`, `workout/total-s` and
  `readiness/check`. The first week had one hard session, although the principles give a half marathon two; the week below has two and gets no warning.
- **The figure test** (`lines.py`): each whole number in the five sport sections was changed by −1, +1, +5, +10 and ×2. Compared with the whole section, as first planned, 82 to 94% of
  the wrong figures would pass. Compared with the rule's own source line, 11 to 22% do, mostly the other figures of the same line. So the test compares by line, and Claude still reads every figure.
- **CTL and ATL from 50** (`lead.clj`): `metrics/pmc` starts at 0, so the test leads in with 1,000 days of 50 TSS. It gives 51.2 and 48.8, 57.1 and 42.9, as by hand.

### Alternatives dropped

- **Web pages beside the user guide:** no app code, but English only, and the "?" links wouldn't lead there.
- **Showing `training-principles.md` itself:** it is shorthand for Claude, in English only.
- **Texts in files of their own, loaded when opened:** see Size.

## Steps

The `executor` builds steps 1 to 5 with short provisional texts in all three languages (`i18n_test` needs them), and the tests that need no final texts. It stops there, green. Claude writes the
sample's texts for step 6, also in three languages. After step 7 the `executor` adds the tests marked "texts" below.

1. **Move the entries.** `groups` leaves `views/metrics.cljs` for `coach.wiki.metrics-daily` (basics, today, load, race, recovery) and
   `coach.wiki.metrics-training` (the other groups). The page joins them in the present order. No text changes in this step.
2. **More detail per metric.** An entry can have `:more`, a map of texts, shown in this order under a closed `[:details]` "More detail":
   `:formula` ("The formula"), `:known` ("What Garmin says about it"), `:worked` ("Worked example"), `:moves` ("What moves it"), `:limits` ("Where it misleads"),
   `:used` ("How the coach uses it"), and `:links`, a vector of [label url]. No entry needs all of them. The short text stays as it is. The search covers `:more` too, and while there is a search the
   details of the entries found are open. Links open in a new tab with `rel="noopener"`.
3. **The frame.** `views/wiki.cljs`: `#/wiki` lists the three parts and, per sport, its disciplines. `#/wiki?p=<id>` shows a page, `&s=<section>` scrolls to a section
   when the page opens, as `#/metrics?m=` does. Links between the wiki's pages also run `[:scroll-top]`, links within a page `[:scroll-to id]`; otherwise a page opens part-way down. In `app.cljs` add the route, the view and `:wiki` to the pages that light up More. On More the row "Metrics explained" becomes "Wiki".
   `ui/back-link` takes an optional target and label: Metrics and the wiki's pages go back to the wiki, the wiki to More. `#/metrics` and its links stay.
4. **The article view.** One renderer for all principles pages. A page is `{:id :title :intro :sports :sections}`, a section `{:id :title :discipline? :intro :items :table}`, an item
   `{:text :grade :src :also}` with `:grade` `:a`, `:b`, `:c`, `:d` or none. `:table` is for the key sessions: `{:head [...] :rows [{:cells [...] :grade :src}]}` (session, how long, zone, what for; the
   grade's label stands in the last cell). On a phone it becomes one block per row, never wider than the screen. A discipline's chapter has `:from`, the text of its `###` heading in the principles. A list of the sections stands at the top.
   Each page has, where its source does: what decides, zones and how to steer, the week, key sessions, how fast to grow, the periods to the goal, strength, tests, warning signs, then the
   disciplines, and "How sure is this" with a link to `docs/research/sport-training.md` on GitHub.
5. **"How a training is built"** (`coach.wiki.training`, page `training`). The example below, in six sections:
   1. *From goal to session:* athlete file → season plan → week → session, and who does what. Claude proposes, the app checks and warns but never rejects, the athlete accepts.
      Nothing goes to a watch unless the athlete sends it.
   2. *The season:* the example's 16 weeks, numbered, as plain bars in HTML like `structure/profile` (height by TSS, phase as colour, recovery weeks marked, touching). Not the season page's chart, which is
      private and needs dates. Then how each phase differs. Without a race: blocks of 12 weeks without taper.
   3. *The week:* the seven days and why each is where it is, then the rules the app checks. Say that the long run aims at 30% of the week while the app warns from 35%.
   4. *The session:* the example drawn with `structure/profile` and `structure/block-list` (which prints labels as they come, so translate them first), then what warm-up, work, recovery and cool-down are for, and when a step's target is
      heart rate, pace, power or open.
   5. *The morning:* the four mornings below as a table.
   6. *Afterwards:* planned against actual, which signals start an adjustment (`coach.adapt/signals`, at most one proposal a day), and that the next two weeks stay planned.
   A last paragraph says what differs for the other sports and links to their pages.
6. **A look at a sample** (user), before most texts are written: the frame, "How a training is built", the Running page and three metrics in full (Fitness, Overnight HRV, Training
   readiness), in English. Shape, depth and tone are settled here.
7. **The texts.** Codex writes them in English, German and French from task files. About 13,000 English words: 60 to 120 per metric, 900 to 1,100 per principles page, 900 for "How a training is built".
   This is too much for one run, so it takes three: metrics; "How a training is built" with the shared basics; the five sports. If Codex's limit stops a run, Claude writes the rest.
   For Garmin's own values the task has only what Garmin or Firstbeat publish, looked up on the web beforehand, each with its link, and says what isn't published.
8. **Documents.** `README.md` (a feature and the picture), `docs/user-guide.html` (a sentence), `docs/conventions.md`, `docs/architecture.md`, `docs/img/README.md`, `.claude/skills/smoke-test/sweep.js`
   (the wiki's pages), `STATUS.md`, `HISTORY.md`. New picture `docs/img/wiki.png`: "How a training is built", with the session.

## The example

A made-up runner, half marathon in 16 weeks, tested aerobic threshold, easy up to 150 bpm, threshold 166 bpm. No name.

**Season, TSS per week:** Base 200, 220, 240, *150*, 240, 264, 290, *180*; Specific 290, 310, 330, *210*, 330, 340; Taper 300; Race week 270 with the race (about 130). Weeks in italics are recovery weeks.
The app labels whole weeks; the taper itself is the last 7 to 10 days.

**Week 10** (Specific; 275 min the week before, longest run 85 min):

| Mon | Tue | Wed | Thu | Fri | Sat | Sun |
|---|---|---|---|---|---|---|
| rest | `THR` 60 | `EASY` 45 | `VO2` 55 | `GYM_LOWER` 45 | `EASY` 50 | `LONG` 90 |

**Tuesday's session:** warm-up 15 min at 125–145 bpm; 5 × (6 min at 4:40–4:50 /km, 90 s easy at 120–145 bpm); cool-down 7:30 min at 120–140 bpm.

**Four mornings before it** (HRV limit 45 ms, resting heart rate limit 56): all normal, HRV 41, HRV 41 and resting heart rate 58, 5 h 17 min of sleep.

## Correctness

- **Worked examples** are computed by the app's functions in a test, and by hand here:

| Entry | Example | By hand |
|---|---|---|
| `tss` | 1 h at IF 0.80 | 1 × 0.8² × 100 = 64 |
| `ctl` | from 50, a day with 100 TSS; a rest day | 50 + 50/42 = 51.2; 50 − 50/42 = 48.8 |
| `atl` | the same two days | 50 + 50/7 = 57.1; 50 − 50/7 = 42.9 |
| `ftp` | best 20 min at 260 W, no longer effort | 0.95 × 260 = 247 W |
| `vo2max-cycling` | best 5 min at 300 W, 70 kg | 10.8 × 300/70 + 7 = 53.3 |

- **Safety rules must all be there**, with the same strictness: fever and illness below the neck; pain that lasts over a week; low energy intake and missed periods; palpitations, fainting, chest pain; blow to the
  head; heart disease, high cholesterol, diabetes or little recent activity before mountain days; the first 48 hours at altitude, altitude sickness and its emergencies, who sees a doctor before altitude; avalanche
  conditions; never swim alone, cold and warm water limits, warming up after a cold swim, no open water with an airway infection, who sees a doctor before open water, breathing trouble in the water; bone pain and
  missed periods in triathletes; chest symptoms or a first race after 40 with heart risk factors. In `training-principles.md` these are lines 40, 65, 191, 192, 214, 259–262, 266, 285, 355–357, 359–362, 425 and 426.
  The pages say that they are not medical advice.
- **An athlete's own file wins** over the pages; each page's introduction says so.
- **All texts are general.** No page shows or uses the athlete's data.

## Tests

`test/coach/wiki_test.clj`, unless named otherwise. Each is seen to fail once.

| Test | Expected, and where from | Broken by |
|---|---|---|
| Entries survive the move | exactly the 64 ids of `main`, written out in the test. Many links pass their id by position, where no scan finds them | renaming `ngp` |
| Links lead somewhere | every id in `:info "…"`, `(ui/info "…")` and `#/metrics?m=…` under `src/cljs`, and in `:see` under `src/cljc`, has an entry; none missing | a wrong id in `:see` |
| Every sport has a page | the `:sports` of the pages are the keys of `main-sport/sports` | removing a page |
| Every discipline has a chapter | the `:from` of the chapters are the 15 `###` headings of the five sport sections without a lower-case letter before their bracket | removing a chapter |
| Example week | 300 min of running; `check-week` gives no warning. With `VO2` on Wednesday exactly one, on consecutive days (`training-principles.md`, Load & recovery) | moving a session |
| Example season | no week over 110% of the last normal week, recovery weeks 50–70% of it (Load & recovery) | raising a week |
| Example session | 3,600 s in all, 1,800 s of work (4–6 × 5–8 min, 20–40 min in Running › Sessions) | changing a step |
| Four mornings | unchanged; `EASY`; `REST`; evening (the rules in `readiness-test`, `plan_test.clj`) | swapping two rows |
| Principles changed, wiki not | SHA-256 of each `##` section used, computed with `sha256sum`; the message names the wiki page to check | editing a line of the principles |
| Each metric has its detail (texts) | all 59 outside "The basics" have `:more` with `:limits`; `:app` ones `:formula`, except `prominence`, which the app doesn't calculate; `:garmin` ones `:known`, and a link unless the test lists them as not described by Garmin | removing one |
| Worked examples (texts) | the table above, by hand, from the app's functions; the result also stands in the entry's text | changing `ctl-days`; changing the text |
| Figures are the source's (texts) | each number in an item or row occurs in the line its `:src` or `:also` names, which is found exactly once; exceptions stand in the test with their reason | "≤10%" to "≤20%" in Cycling |
| Labels are the source's (texts) | the `:grade` is on the `:src` line, the weaker one where it is mixed | a [C] rule as `:a` |
| Safety rules are there (texts) | each of the lines listed under Correctness is the `:src` of an item | removing one |
| Figures of "How a training is built" (texts) | 12 weeks (`season-plan/block-weeks`), 2 weeks (`planner/horizon-weeks`), 35% (`:long-limit` of running), 30% (Road, long run) stand in the text | changing one |
| Translations keep the figures (texts) | in each new wiki text the numbers in German and French are those in English, decimal comma and thousands separator aside. Not for the present texts: French writes "4th root" in words | changing a German figure |

`i18n_test` stays as it is and covers the missing translations. No existing test changes what it expects.

## Done when

- `make lint` has 0 warnings; `make test`, `make build` and `make app` pass, the build without warnings.
- `git diff main -- training-principles.md src/clj` is empty.
- `smoke.pages()` reports nothing for `#/wiki`, its seven pages and `#/metrics`, at desktop and phone width, in three languages.
- A search on Metrics for a word that stands only in "More detail" finds its entry, opened.
- The user has looked at the sample (step 6) and at the finished pages.

## Risks

- **A wrong statement in much text.** The tests hold most figures, not meaning, and not the pages' introductions. Claude checks each statement against the source before the reviews; the `reviewer` gets the safety list above.
- **French and German coaching terms.** No native speaker has read the French texts (a known limit in `STATUS.md`). Terms follow the present dictionary.
- **The figure test is too strict or too loose.** If the list of exceptions passes 20, stop and rethink it rather than adding more.
- **The German dictionary gets too large.** The jar build fails at about 4,500 entries ("Method code too large"; measured by the plan's check: 3,975 pass, 4,575 fail). It has 1,975, and this step
  adds roughly 1,100. If it passes 3,700, split the dictionary by area first. `make app` runs once before the reviews.
- **Garmin's pages change or say little.** Then the entry says that Garmin doesn't publish it.

## Out of scope

- New metrics, other formulas or planning rules, changes to `training-principles.md`, sports the app doesn't plan (rowing, cross-country skiing), a page on the menstrual cycle beyond its metrics entry.
- The athlete's own values in the pages, a link to the wiki from other pages, a search across the whole wiki, a copy on the website.

## Execute notes

**Round 1, steps 1 to 5 (2026-12-25).** Built as planned by the `executor`, with these differences:

- "Your own athlete file wins" and "not medical advice" stand once, as a note that the view shows under the introduction of every principles page, not in each introduction.
- A section can also have `:links` (the research document, the other sports' pages) and `:figure` (the example's drawings). The link test covers links to wiki pages too.
- "Metrics explained" is no longer used and left both dictionaries.
- Sections without a source line are left out: strength and tests (Running), tests (Mountain sports), what decides (Cycling, it stands only under Road), key sessions (Shared basics).
- Headings of the source without a section in the planned order, for the texts of step 7 to place: Indoor (Cycling), Altitude (Mountain sports), Race, Counting and Splitting the week (Triathlon).

**The sample, step 6.** Claude wrote the texts in three languages in `out/s17/texts/`; `out/s17/generate.py` writes them into the page data and the dictionaries, and `out/s17/check_src.py`
compares figures and labels with the source line (44 rules of Running, none wrong at the end). Two things for step 7: Garmin's manuals say more than its product pages, so they are the
source for `:known`; an item under "How sure is this" has only `:also`, no `:src`.

**Round 2, the tests marked "(texts)" (decided 2026-12-25, before it was built).**

- Labels: `[A]`, `[B]` and `[C]` also count inside longer brackets, such as "[A, low certainty]", "[B/C]", "[C for hikers]" or "[B demands, C sessions]". Where a line has several, an item may carry any of them that fits its own part; a table row or item for the whole line carries the weaker one.
- A line with "(d)" may have several items. At least one of them is labelled `:d`; the others may stand without a label.
- Items with only `:also` are checked against `docs/research/sport-training.md`, where the phrase is found exactly once.

**The texts, step 7 (2026-12-25).**

- Codex wrote the five remaining principles pages and Garmin's own values, in three runs. A fourth, for the app's own values, was stopped after 10 minutes without an answer, so Claude wrote those
  105 texts in three languages, as the project's rule for a failed run says.
- Every item was read beside its source line. Claude corrected statements on each page, mostly missing limits, a default without its label or a label for only half of a line.
- The pages are longer than planned: 1,280 to 1,750 English words instead of 900 to 1,100, as each source line kept its figures. The metrics' details have at most 211 words. Leaving rules out would cost more
  than the length does; the chapter links at the top make up for it.
- Two present texts contradicted the facts and were corrected in three languages: Body Battery runs from 5 to 100, not from 0, and W/kg uses the last weigh-in of the past 30 days before Garmin's profile.
- The dictionaries now have 2,657 entries each, below the 3,700 at which they would have to be split.
- The figure test needs no exceptions: `out/s17/check_texts.py` checks 322 rules the same way and finds nothing.

**The tests of the texts, round 2 (2026-12-25).**

- Built by the `executor` as planned, each seen to fail; one was strengthened (41 instead of 42 days gave the same rounded example, so the formula must name the constant). They found one gap: the AeT drift test
  every 4–8 weeks has a default of 6 weeks, "(d 6)", which the page left out. It is now an item of its own.
- `:d` is required only where a line's value is marked (d) and has no letter grade, as "Approach" says. Read literally, the note above would have asked it of about 45 lines that also have a grade.

**Research findings at the end of each page (asked for by the user, 2026-12-25).**

- A last section "Research findings" on the seven pages: 83 findings in one to three sentences, each with its label and links to its studies (author and year), and a link to the whole research document. Six of
  them stand on two or more pages. Nothing is new research: every finding comes from a line of `docs/research/sport-training.md`, whose numbered sources give the links.
- An item can have `:links`. In a finding, `:also` names its line in the research document, and its label is the one given there.
- Two findings under "How sure is this" (Running) got their study's link too, instead of being repeated.
- The Shared basics and "How a training is built" rest on the book and the app's rules; their findings come from the sports' studies on the same questions, and the pages say so.
- Tests: the figures (without the source numbers) and labels are the line's, every link is a source that the line names, with its author and year, and every page ends with the section. Seven broken rules were caught.
- All 245 DOIs of the research document were compared with Crossref on that day: title, first author and year fit (`out/s17/check_links.py`).
- The Metrics page has no such list. Its Garmin entries link to Garmin's own pages.

**After the look (approved by the user 2026-12-25, "Yes, like this").**

- `/simplify`, four reviewers: findings that stand on several pages are now written once (`coach.wiki.findings`), the Metrics page's groups are listed in `coach.wiki.pages`, `:discipline?` is
  gone (`:from` says it), and `ui/jump-pills`, `ui/scroll-on-mount` and `season/phase-legend` replace copies. The Metrics search no longer sends plain letters through `norm-char`: the longer texts had
  made each key slow (several letters: 80–170 ms before, 30–60 ms now, in Chromium). 57 saved pages compared before and after: the same.
- A link to a section landed up to 100 px off on a fresh load, because the fonts still moved the text; the page now waits for them.
- `/code-review medium`: the stop hook didn't test again when only `docs/research/sport-training.md` changed. The file is in its list now, and `conventions-test` holds every file that a test reads to it.
- Codex's review didn't run: its writing run had failed in this step, and `CLAUDE.md` then says to go on without it.
- `reviewer`: no code bug. Seven findings, all right: the load ratio's level table contradicted Garmin's manual and the new details (an older text; now 0.8–1.4, 1.5–1.9, from 2.0), the race predictions
  don't reach the coach when it plans, the Running page left out that tempo, threshold and the 5K's hard sessions need the usual limits, the README promised a label on every rule, `coach.wiki.findings` was
  missing in the architecture, and the usual cycle length is the median of the last 6. All fixed in three languages; `STATUS.md` and `HISTORY.md` are written after the approval, on purpose. The test of
  "How a training is built" also holds 50–70% and 10% now, seen to fail with other figures.
