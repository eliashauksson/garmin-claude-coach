# S10 plan: rules for the new sports (text only) and for 5K

Planned by: Opus 5.6, 2026-12-24
Approved by user: 2026-12-24, with the five points under Decided

**Goal.** Five research drafts become part of `training-principles.md`: cycling (road, gravel, mountain bike), mountain sports
(mountaineering, ski touring, trekking), swimming (pool, open water), triathlon and duathlon; running starts at 5K. The coach doesn't use the
new sports yet: that comes with their sessions and checks, cycling first. **The 5K rules apply at once.**

**Material** (gitignored, on this machine): `out/sport-principles/<cycling|mountain|swimming|triathlon|run5k>/draft.md` (the rules) and
`notes.md` (findings, conflicts with GENERAL, gaps, numbered sources). Grades: [A] reviews or several trials, [B] single trials,
observational or consensus, [C] coaching practice; (d) = the app's own default.

**Conventions touched:** Claude (what is sent), Code. No change to the interface, the database or sync.

## What was tried
The drafts were combined in memory. The file grows from about 10,700 to 30,800 characters; with the four sections cut out again the text equals
today's exactly. Sent along they would cost about 3 cents more per weekly plan, for nothing. `### ROAD` would exist twice.

## Decided (user)
Earlier, 2026-12-23:
- The long ride may take up to 50% of the week's endurance time: easy, growing by 15-20 min a week at most, an easy or rest day after it. The
  limit in hours never drops when someone trains more. Running keeps its own limits.
- Long ride and long run are never on consecutive days; the long run goes midweek. A short easy run (10-20 min) straight off the ride is fine and
  is part of that session (a brick).
- Swimming, cycling and running all count as a triathlete's own sport (duathlon: running and cycling); any other sport stays
  cross-training. The weekly increase is limited per sport, not only on the total.

With this plan, 2026-12-24:
1. Long ride: up to 50% of the week but at most 4 h; 35% once that gives more (from about 11.5 h/wk). 6 h -> 3 h, 8 h -> 4 h, 10 h -> 4 h,
   14 h -> 4.9 h. The 4 h are the app's default, not from research.
2. Triathletes and duathletes keep GENERAL's 30-35%, for the long ride and the long run each. The 50% is for athletes who train for cycling only.
3. Swimming has no test for the AeT. The CSS test (400 m and 200 m all-out) takes its place: before it at most 1 hard swim a week, after it the
   normal limits. ADS found in running or cycling doesn't block hard swims.
4. Several sports: an untested sport gets at most 1 hard session a week, all sports together at most 2.
5. The research record is public (`docs/`). Literature only.

Before the merge, 2026-12-24 (they add to 2 and to the weekly increase per sport):

6. Triathletes' long run: up to 50% of the week's running time, at most 90 min (sprint, Olympic) or 2 h (half, full), instead of ROAD's 30%; 30% once
   that is more. The limit for a single run (+10%) and the easy day after stay. Duathlon by its race time.
7. Triathletes' weekly increase: swimming and cycling up to 10% or 20 min, whichever is more; running and the total 10%.
8. Athletes who only swim: the longest swim takes up to 50% of the week, at most 90 min; 35% once that is more. It grows by 10-15 min a week at most,
   in the pool too. With one swim a week no share counts.

## Steps

### 1. `training-principles.md`: 5K
Apply `run5k/draft.md` items 1 to 7 to RUNNING and ROAD, except the 10% rule in item 4, which stands under Progression since S9. The weekly VO2max
and threshold sessions of a 5K stay inside the limits that exist: ADS none, untested AeT at most 1. Say so in the 5K line, briefly.

### 2. `training-principles.md`: four new sections
`## CYCLING`, `## MOUNTAIN SPORTS`, `## SWIMMING`, `## TRIATHLON / DUATHLON`, in this order, between RUNNING and PLAN PROCEDURE, in the terse style of
the file. Everything outside them and the 5K lines stays word for word, GENERAL above all.
- Cycling's `### ROAD` becomes `### ROAD CYCLING`; adjust what points to it. No other subsection that names a discipline may exist twice.
- Each section says near its top which of GENERAL's limits it replaces and with what:
  - CYCLING: the long session, as Decided 1, plus the growth and the easy day after it. The session and discipline lines with longer
    rides stay, but this limit wins. "Two long days in a row" (ROAD, little time) goes, it breaks the easy day after; back-to-back days
    stay only for goals that last several days themselves, easy, with an easy or rest day after the block.
  - SWIMMING: AeT test and ADS, as Decided 3.
  - TRIATHLON / DUATHLON: cross-training (own sports), the weekly increase per sport, the hard sessions as Decided 4, the long sessions as
    Decided 2 and the days between them. ADS is per sport: in running or cycling it withholds Z3-Z5 in that sport.
  - MOUNTAIN SPORTS: what its draft and `notes.md` section 5 say (one increase at a time, ME 1x/wk, raised HR at altitude isn't a fatigue flag).
- Fix the known mistakes of the drafts, with what the notes say:
  - Mountain: uphill ME with weight counts as a loaded (pack) session, for the limits of both.
  - Swimming zones: 98-100% of CSS has no zone for steady swims. Above about 98% a swim can't be held steady, so it is for reps with rest only; say
    that, without a hole between Z4 and Z5.
  - Swimming: asthma is a weaker risk for breathing trouble (SIPE) than the other conditions (OR 1.7, not significant in the second model).
- Every rule ends with a grade or carries (d). Eight swimming lines have neither: take the grade from the notes, else (d).
- Each section names `docs/research/sport-training.md` as its evidence, once.

### 3. `docs/research/sport-training.md` (new)
Per sport (cycling, mountain, swimming, triathlon and duathlon, 5K): the findings behind the rules with grade and source number, where studies
disagree with each other or with coaching, where the app's rule is deliberately stricter or looser, what wasn't found, and the sources (authors,
year, title, journal, DOI or link, and whether the full text or only the abstract was read). An introduction explains the grades and that this isn't
medical advice. Shortened from the notes in our own words, no copied passages; about 60 to 100 lines a sport plus sources. Only sources that a
finding uses. No sentence about the app's athletes, the user or this conversation. Source numbers start again in each sport.

### 4. `coach.claude`
- `unsent-sections`: the headings of the four new sections, with a docstring: they aren't sent until the app has their sessions and checks; a
  step that adds a sport takes its heading off the list.
- `general-text` leaves these `## ` sections out (heading to the next `## `). A pure function does the cutting. Nothing else about the request
  changes. A heading on the list that isn't in the file is caught by a test, not at run time.

### 5. Documents
- `docs/conventions.md`, Claude: one entry for `unsent-sections`, and that a new rule for a new sport needs a grade or (d) and a source in the record.
- `docs/architecture.md`: the `claude` line and the research record. Correct older statements about the rules file if they no longer hold.
- `PLAN.md`, `STATUS.md` and `HISTORY.md` are the main session's.

## Not included
Sessions, plan checks and the choice of sport for the new sports; the weekly increase per sport as a check; README and user guide (nothing new can
be used); a tidy-up of GENERAL.

## Tests
- In a test namespace for `coach.claude`: `knowledge` contains none of the new headings nor a line that only they have, and still contains GENERAL,
  RUNNING with the 5K line, PLAN PROCEDURE and athlete.md; every heading on the list exists in the file exactly once; the cutting function on
  small made-up texts (section in the middle, at the end, `###` inside it, a heading that only starts the same).
- Break each rule once on purpose, see its test fail, restore it.
- `out/s10/check.py`: the file without the four sections equals `main`'s plus the 5K lines (print that diff); every rule has a grade or (d); every rule
  graded [A] or [B] has a finding with a source in the record; every source number used exists and every source is used; no `### ` heading for a
  discipline twice.

## Done when
- `echo '{}' | .claude/hooks/test-on-stop.sh` (with `COACH_SHARED_DIR=$(mktemp -d)`) passes with 0 warnings; `python3 out/s10/check.py` reports nothing.
- `make app` builds and the jar holds the new rules file (main session).
- Main session: the safety rules (altitude, cold and warm water, breathing trouble, heart) compared with their sources line by line; a rule that
  can't be confirmed is marked or left out. One real weekly plan by Opus for a made-up 5K runner (about 20 cents).

**Time:** building about 25 minutes, checks and reviews 30.

## Execute notes
- Replaced limits stand in a `### Replaces in GENERAL` block at the top of each section. The sections say themselves that they win there, as the
  triathlon draft's "the more conservative rule wins" would have undone the decisions.
- Long ride: race-pace blocks stay allowed in the specific period and count as a hard session, as the cycling draft has them; else it is easy.
- Mountain also takes over the other points of `notes.md` section 5: no fixed share for the long day, the multi-day goal exempt from the rest-day rules,
  steep hiking with poles and roller skiing as ski-specific work without snow.
- Draft rules whose numbers the notes don't support were changed: cycling heart rate 4-15 bpm lower (was 4-14); strength from ~11RM in 3-4 sets
  (10RM, 3 sets), without the named exercises; VO2max 3-6 x 4-5 min (4-6), its short sets and the sprint dose marked (d); cross-country race time left out; 10 km swim
  pace 93% of CSS (92%); full distance 13-15 h a week (13-14); the swim decides least "except among Olympic-distance professionals" (draft-legal racing).
- Now (d) instead of [B], as the notes have no source: the swimming VO2max sets, strokes per length, what to do about shoulder pain. The concussion rule
  too: the consensus paper was read only in the abstract, which has no such rule.
- The 5K lines explain [B] and [C] once, as RUNNING is sent and has no key to the grades.
- Source titles, and whether each DOI exists, were looked up at Crossref (DOIs only): the notes shorten some titles. All 246 exist. `docs/development.md` got half
  a sentence about the sections left out.
- A sport with few hours could hardly grow by 10% a week, though the triathlon section wants a block for the weakest sport: settled by decision 7.
- Safety rules compared with CDC, UIAA, RLSS, Swim Wales, World Aquatics, USMS and 17 abstracts (main session): none was wrong. Added: the first night at
  altitude, few open-water swims in the season as a risk, short swims below 15 °C even in a wetsuit, no hot shower after a cold swim, the event's
  own water rules first.
- After the reviews: a retracted meta-analysis was taken out of the cycling record (the rule rests on the other two), and all other DOIs were checked
  for retractions (`out/s10/retracted.py`, none). In the triathlon section the hard-session limit names the AeT.
- After decisions 6 to 8 a second review: the 20 min replace SWIMMING's 10% too; the triathlon section names the longest swim (GENERAL's 30-35% of all
  sports, as before); ROAD's 5K long run doesn't limit a triathlete; a duathlon of up to about 4 h counts as SHORT (d).
