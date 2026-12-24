# S11 plan: plans for cyclists

Planned by: Opus 5.6, 2026-12-24
Approved by user: 2026-12-24, with the four points under Decided

**Goal.** An athlete whose main sport is cycling gets weekly plans, adjustments and a season plan for cycling: ride sessions, the CYCLING rules of
`training-principles.md` and checks that fit rides. For runners nothing changes: same sessions, same checks, and the planner, season-plan and
coach requests stay the same, byte for byte. (The athlete chat's instructions change for everyone, by the new field.)

**Conventions touched:** Claude (personal values come from the document; `unsent-sections`; requests go through `claude/request`), Code (`plan-rules`,
`readiness` and `adapt` stay pure; tests pin today), Interface (`t`/`tk`, German and French), Athletes (per-athlete state).

## What was tried
`out/s11/trial.clj` (gitignored; its prompt, session list and schema are the model for steps 2 and 4) let Opus plan one week for two made-up
riders: road, power meter, tested threshold; and mountain bike with neither. 24 cents. Both weeks kept every limit under step 3. The first had one
tempo ride with watt targets and a long ride 15 min longer than the last; the second no hard ride but the drift test on the bike. The laptop's data has
almost no rides, so the limits weren't tried on real ones.

## Decided (user, 2026-12-24)
1. The main sport comes from the athlete document ("Main sport: cycling"). Without such a line the goal race decides; if that says nothing, running.
   The Athlete page shows it. No switch in Settings.
2. One main sport at a time. A cyclist may still get easy runs, a runner easy rides. Two sports at once come with triathlon.
3. Rides on an e-bike don't count towards riding time or the longest ride (`sport/unassisted-ride?`). They still tick off a planned ride, as today.
4. Long rides for goals over several days aren't built: two long days in a row warn, as for everyone.

## Steps

### 1. The main sport (`athlete-chat`, `athlete`)
- New field `sport` in the overview (schema enum "running", "cycling") and its instructions: what the file names as the main sport, else the
  sport of the goal race; "running" for anything else (triathlon and hiking too). `easy_hr_max`, `steady_hr`, `aet_tested`, `lt_hr`, `run_increase_pct` and
  `long_run_max_min` are those of the main sport (a test that names no sport counts as one in the main sport; `long_run_max_min` is the cap on a
  single long ride for a cyclist, `run_increase_pct` the growth of the weekly riding time). For a runner their meaning doesn't change.
- `athlete/sport` returns :running or :cycling. A document saved without an overview deletes the stored one until Claude has written the new one: the
  last known sport must hold in that time, or a cyclist's week could be planned for a runner. Never known: :running.
- `ensure-summary!` also rewrites an overview without `sport`, once, as for `aet_tested`.
- The Athlete page shows the sport in the overview ("Running", "Cycling").

### 2. Ride sessions (`plan-rules/sessions`, `ui.cljs`)
- `RIDE_REC` recovery ride (Rec-Z1, easy), `RIDE` as today, `RIDE_LONG` (long, easy), `RIDE_LONG_RP` with race-pace blocks (long, hard), `RIDE_TEMPO` (Z3),
  `RIDE_THR` (Z4), `RIDE_VO2` VO2max intervals or sprints (Z5), each hard and :z3?; `RIDE_AET_TEST` drift test (key, test), `RIDE_FTP_TEST` FTP / LT test, 20 min
  all-out (hard, z3, test). All of kind :ride, so matching and "Send to device" work as they are.
- Which IDs an athlete is offered depends on the sport (prompt and schema enum): runners exactly today's list; cyclists all rides, `REC`, `EASY`, `HIKE` and the
  three gym sessions. The answer is checked against the list that was sent.
- Names in `ui/session-names-en`, German and French; `ui/planned-family` knows every `RIDE…` as bike.

### 3. Checks (`plan-rules/check-week`), for cyclists
- Riding time (unassisted rides) against last week's, with the same +20% / own limit / +10% rule as running time today. Not running time.
- Longest ride with :long?: more than max(min(50% of the week's endurance time, 240 min), 35%) warns; so does more than the athlete's own cap.
- Every ride against the longest ride of the 1 to 30 days before (recorded, planned before, and the week's own): more than +20 min warns. Race day is
  exempt, a test is not; without a ride before there is no check. Built on what `too-long-runs` and `planner/runs-before` do, not copied.
- The single-run check stays for a cyclist's runs. Hard sessions, ADS, consecutive days, Transition, strength and gym spacing work through the flags. A
  day with only `RIDE_REC` counts as a rest day, as `REC` does.
- New warnings name the section as it stands in the rules file: "(Cycling: Replaces in GENERAL)" or the heading that fits.
- For a runner every warning is the same as before; a runner's rides get none of the new checks.

### 4. What Claude gets (`claude`, `planner`, `season-plan`)
- "## CYCLING" is sent to cyclists only: `claude/unsent-sections` becomes a function of the main sport, or gets a companion that is one; the other three
  stay out for everyone. RUNNING stays in for cyclists. Every request with `knowledge` follows it (chat, notes, year review too).
- The planner's instructions for a cyclist, as in the trial: cycling coach; `longest_ride_last_30_days_min`; `RIDE_FTP_TEST` and `RIDE_AET_TEST`; `targets` with
  `ride_min`, `longest_ride`, `quality`; which sections apply. The season plan's likewise (what the TSS of rides comes from; Cycling: By period).
  One text with the sport's words filled in, not two copies of the long prompt.
- `week-summary` for a cyclist also has the riding time, number of rides and longest ride, and `easy_pct` over the rides.
- `context` for a cyclist names the main sport. When an answer comes back (a batch may take a day), the sport of its request decides the schema and the checks.
- Sport-dependent words, field names and offered sessions live in one place, so a later sport is one more entry. `planner.clj` has 779 lines already: put them
  into a small namespace of their own if that is cleaner.
- `translate/response-texts` also takes `longest_ride`.

### 5. During the week (`readiness`, `adapt`), for cyclists
- `readiness`: a key ride becomes `RIDE`, an easy one `RIDE_REC` with low HRV, both rest when both vitals are bad; bad sleep moves a morning ride to the
  evening too (its text says sessions instead of runs). A cyclist's runs as today. A runner's `RIDE` is left alone, as today.
- `adapt`: easy sessions ridden too hard, long-session drift, high and low effort, missed minutes and better efficiency look at the main sport's
  sessions. An unplanned ride counts as long from 150 min (d; runs from 75). The next long ride is compared by time, not distance. Texts say rides.

### 6. Plan page
- The proposal's pills show the riding time and the longest ride for a cyclist's proposal, by the fields it has.

### 7. Documents
- `README.md` and `docs/user-guide.html` (that the coach plans for running or cycling, and how to say which), `docs/conventions.md` (the entry on `unsent-sections`;
  where a sport's words and sessions live), `docs/architecture.md`. If a picture in `docs/img/` shows the athlete overview, report it.
- `PLAN.md`, `STATUS.md` and `HISTORY.md` are the main session's.

## Not included
Triathlon, swimming, mountain sports; a threshold heart rate per sport in the training load (rides without power are scored with the one LTHR);
stage races; checks of a runner's rides.

## Tests
- Sport: running, cycling, missing; an overview without it is rewritten once; the last known one holds while a new overview is missing; deleting
  the document forgets it.
- Sessions: a runner's list is today's 21 IDs, written out in the test; every ID in `plan-rules/sessions` has a name in `ui.cljs` (read as text, as `conventions_test` does).
- Checks at the limit and just above it: riding time +10%, back to a level held before +20%; share at 50%, at 240 min, above 35% of a big week; +20 min; ride 30
  and 31 days before; race day; e-bike rides in both; no ride before; `RIDE_REC` as rest day; two key rides in a row; a hard ride before the threshold test.
- Requests: knowledge for both sports; a cyclist's prompt says nothing about running time or `LT_TEST`; a batch answer is checked by its own sport.
- `readiness` and `adapt` for rides, and unchanged for a runner's rides.
- Break each new rule once on purpose, see its test fail, restore it.

## Done when
- `echo '{}' | .claude/hooks/test-on-stop.sh` (with `COACH_SHARED_DIR=$(mktemp -d)`) and `make build` pass with 0 warnings.
- `out/s11/same.clj`: a made-up runner's requests (week, adjustment, season plan, coach chat) and warnings are the same on `main` and on the branch.
- Main session: Haiku reads the sport from six made-up documents (3 cents); a real week, adjustment and season plan for a made-up cyclist (40 cents); the
  user's look at the Plan and Athlete pages on port 8090.

**Time:** building about 30 minutes, checks and reviews 40.

## Execute notes

Small choices the plan left open, made while building:

- **Where the sport's things live:** a new pure namespace, `coach.main-sport`: one entry per sport with its sessions, the words of the
  prompts, the field names, limits and texts. The long prompts are one text with `{placeholders}`.
- **The sport of a request** is its context's `main_sport`, left out for a runner, so their request doesn't change and a batch sent before this
  step counts as running.
- **The last known sport** is that of the overview in `athlete-summary.json`, which now stays there when the text changes (its hash no longer
  matches, so nothing else reads it). Restoring a deleted document starts from running until its new overview is there: deleting forgets the sport.
- **`RIDE`** keeps its label "Easy ride" in the prompt (the trial had "Endurance ride (Z1-Z2)"): the runner's list must stay the same.
- **Race day** is exempt from the +20 min check only, as the plan says. The share and cap checks look at a long ride on race day too, as they do for a run.
- **No rest day** has its own text for a cyclist (a recovery ride counts too). The ADS warning still names strides and hill sprints, as in GENERAL.
- **Several checks for a cyclist's runs:** only the single-run check; the request doesn't give Claude the longest run of the 30 days.
- **Signals** (`adapt`) leave e-bike rides out as well, except pain, which counts from any activity.
- **The Athlete page** shows the sport as the chip activities have, next to the focus line.
- **A session of the other sport** still planned after a change of sport stays; an adjustment can remove it or change it to an offered one.

After the build (main session): the paid checks and the user's look (2026-12-24, "pages look right"), then `/simplify`: the sport stored once instead of
twice, one rule for the sessions that are checked and eased (`main-sport/kinds`), a sum written three times, one helper for waiting in tests.

Fixes after the reviews (`reviewer` 5 findings, `/code-review medium` 3, one of them the same):

- Before the app plans by itself after a sync, it waits for a missing overview (`athlete-chat/await-summary!`), so a new main sport counts; when
  Claude fails, the last known sport holds.
- A cyclist's hard rides are steered by power or heart rate, not by pace, also in the structure guide.
- Garmin finds a threshold heart rate only in runs, so a cyclist's estimate would never end: a tested one in `athlete.md` ends the FTP tests.
- The next long ride counts as longer from 10 min over the recorded time (d), as stops aren't recorded.
- Not changed: a batch answer that comes back after a change of sport is checked with the new sport's thresholds. That week is for the sport the
  athlete has left, and its warnings no longer matter. Last week's sessions count as unplanned in Monday's signals, for runs too, as before this
  step: an open question.
- No picture in `docs/img/` shows the athlete overview or a cyclist's plan.
