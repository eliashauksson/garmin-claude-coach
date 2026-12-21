# Implementation

Every milestone of [PLAN.md](PLAN.md), split into steps of one session each. Only the next milestone is split; the
format of a step is in [development-workflow.md](development-workflow.md), section 3. Steps are numbered from S1 and
the numbers run on across milestones.

## M1: Year in review

The athlete's year as a story: full-screen cards to tap through, one headline number each, for any calendar year
with data (the current one as "so far"). Chapters: totals and sports, rhythm, biggest days and streaks, map and peaks,
fitness and records, sleep and recovery, plan and coach, each against the year before. The app computes every number;
Claude only writes a short review from them. The last card can be saved as a picture. Decided 2026-12-13
([PLAN.md](PLAN.md)).

Two rules hold for every step:

- **The server decides what is shown.** `/api/year/:year` leaves out a section the year has no data for, and the story
  shows one card per section present. So the rule is tested on the server (there are no frontend tests), and "data the
  device never measured is hidden" is judged over that year, not over the last 180 days as `analysis/available` does.
- **A year in progress is compared with the same dates of the year before**, never with the whole year.

### S1: The year's numbers
- **Tasks:** `coach.year` (pure): from activity rows, the year's totals (sessions, active days, hours, km, climb,
  load), the same for the year before over the same span, per sport family, per month, by weekday, the longest streaks
  (days, weeks) and the biggest days (longest, farthest, most climb, highest load). `coach.year-data`: the queries,
  `years` (those with activities) and `summary`. Route `/api/year/:year`. No interface yet.
- **Decide at the start:** moving or elapsed time for "hours" (recommended: as the Today card counts them, so the
  numbers agree); what counts as an active day (recommended: any stored activity); whether streak weeks are Monday
  weeks cut at the year's ends (recommended: yes).
- **Watch out for:** sport families exist three times (`overview/family`, `metrics/sport-family`, `ui/families`): use
  `overview/family`, no fourth. `analysis.clj` is over 600 lines, so the glue is its own namespace. Load is Garmin's or
  ours (`load_est`), as in `overview/activity`. Missing distance and climb are not zeros in a "biggest" ranking. Leap
  years. Tests pin today. `coach.year` goes into the `pure` lint group.
- **Tests:** `year_test`: totals; same-span comparison for a year in progress; streaks across a month end and not
  across the year's end; a year without activities; ties in the biggest days. `api` test: the route answers for a
  year without data.
- **Done when:** the tests pass, and with `make offline` running `curl -s 127.0.0.1:8090/api/year/<year>` shows
  every section for a full year and for the current one.

### S2: The story and its first cards
- **Tasks:** the page `#/year` (`views/year.cljs`): a full-screen story with a progress bar, tap, swipe, arrow keys
  and Escape, and a year picker. Cards: opening, totals with the change from the year before, sports, months and
  weekdays, biggest days (each opens its activity), streaks. Entry: a row on the More tab, and a card on Today from
  1 December to 31 January. German and French texts.
- **Decide at the start:** the feature's name in the three languages (recommended: "Year in review"; "Year in Sport"
  and "Wrapped" are other products' names); card number in the URL, so reload and the back button work (recommended)
  or in memory; the story's look (recommended: its own dark ground in both themes, a colour per chapter from the
  existing palette); motion (recommended: a fade, none with `prefers-reduced-motion`).
- **Watch out for:** phone first, with the safe areas of a home-screen app. `app.cljs` is over 600 lines: only the
  route goes there. Stacked bars through `charts/stacked`, no table toggle. A year with a single activity. Charts
  must be unmounted when a card leaves. The cards are a list built from the sections present, because S3 to S7 each
  add to it.
- **Tests:** `i18n_test` (existing) for the new texts. The rest is seen, not tested: entries for Not yet checked.
- **Done when:** `make build` has no warnings, and the user has tapped through two years on a phone and on a desktop.

### S3: Map and peaks
- **Tasks:** numbers: activities with GPS, summits reached in the year (visits, different peaks, peaks reached for
  the first time, the highest, the most visited). Cards: the year's tracks, the year's peaks.
- **Decide at the start:** the tracks card as a drawing on a canvas without a base map (recommended: no tile server
  is asked, no Leaflet inside the story, and S6 reuses the drawing) or as a live map; which area it shows when the
  year's tracks are far apart (recommended: the area with the most activities, the rest counted as "and N elsewhere");
  whether the Map tab gets a past year as time range (recommended: no, out of scope).
- **Watch out for:** `summits` and `peaks` are in two databases: merge in Clojure, by the year's peak ids, never the
  whole `peaks` table. Only visible peaks (prominence, not dismissed), named as the Peaks page names them. "First
  time" needs the visits of all earlier years. `heat.cljs` (1381 lines) must not grow. An athlete without peaks or
  without GPS activities gets no such card.
- **Tests:** the summit numbers (first-time, most visited, a dismissed visit); the choice of area (pure, in
  `coach.track` or next to it).
- **Done when:** the tests pass, `curl` shows the two sections, and the user has seen both cards for a year with
  tracks in more than one region.

### S4: Fitness and records
- **Tasks:** numbers: fitness (CTL) at its peak with the date and at the year's start and end; eFTP and VO2 max at
  start and end; the year's best power over the stored durations, with the ride; the change in Garmin's race
  predictions; time in heart-rate zones; the hardest week. Cards: fitness over the year, records, zones.
- **Decide at the start:** which records count (recommended: only what is stored, so best power and the race
  predictions; Garmin's personal records are not synced and stay out).
- **Watch out for:** CTL through `analysis/pmc`, which starts at the first activity, not on 1 January. Thresholds by
  `valid_from`; `vo2max` rows that are carried forward are not new measurements. No formula changes, so check 2
  (second definitions) is not affected: say so. Each number shown links to its entry in `views/metrics.cljs`; new
  ones get an entry. An athlete without a power meter has no power records.
- **Tests:** peak CTL and its date; start and end values when the year begins without one; best power picks the
  right ride; the section is absent without data.
- **Done when:** the tests pass, `curl` shows the sections, the user has seen the cards.

### S5: Recovery, plan and coach
- **Tasks:** numbers: nights measured, average sleep and sleep score, resting heart rate and HRV (year average, best
  and worst month), steps; planned sessions done, skipped and missed, average RPE, accepted plan adjustments, coach's
  notes written. Cards: recovery, plan and coach.
- **Decide at the start:** cycle data stays out (recommended: it is sensitive and S6 makes a picture); pain reports
  in or out (recommended: out).
- **Watch out for:** a night without data is a gap, not a zero. Whether a planned session was done is decided by
  `coach.plan` (`with-done`): use it, don't define it again. The plan chapter covers only the months the planner was
  used: say from when. Per metric, hidden when the year has no value.
- **Tests:** averages with gaps; best and worst month with a month of two nights; plan counts from made-up weeks;
  absent sections.
- **Done when:** the tests pass, `curl` shows the sections, the user has seen the cards.

### S6: The summary card as a picture
- **Tasks:** the last card: the year in one view (totals, top sports, peaks, the track drawing). "Save picture" draws
  it on a canvas at a fixed size and saves a PNG: the share sheet where the browser has one for files, a download
  elsewhere.
- **Decide at the start:** the size (recommended: 1080 × 1920, the story format); what is on it, with a switch for
  the track drawing, which shows where the athlete lives (recommended: off until switched on); the athlete's name on
  it or not; the app's name in the footer.
- **Watch out for:** no map tiles on the canvas (it could not be saved, and tiles need attribution). Wait for the
  font (`document.fonts.ready`). German and French texts must fit. Saving a file differs between a phone's
  home-screen app and a desktop browser: try both. Nothing is uploaded: the README's Privacy table is not affected, say so.
- **Tests:** the layout's pure part (which lines, their order, numbers formatted per language), if it is in `.cljc`.
  The picture itself is seen: an entry for Not yet checked per browser not tried.
- **Done when:** `make build` has no warnings and the user has saved a picture on the phone and on a desktop, in two
  languages.

### S7: Claude's review
- **Tasks:** `coach.year-review`: Claude gets the year's numbers (S1 to S5) and the athlete's goal and writes a short
  review: what stood out, what to build on. A task `year_review` in `ai-settings`, a table `year_reviews` (year,
  status, text, model, when, the numbers it was written from), translation through `coach.translate`, a card in the
  story with "Write my review" and, once the numbers have moved, "Write again".
- **Decide at the start:** the default model and effort (recommended: Opus 5.5 at medium, as it runs once a year);
  written on the athlete's click (recommended: no cost for a story nobody opens) or by itself in December; length
  and tone (recommended: three short paragraphs and one thing for next year, in the coach's voice of the notes);
  whether it also reads the coach's notes' takeaways (recommended: no, numbers only).
- **Watch out for:** every call through `claude/request`, the task in `tasks` and `defaults`, a price for its model.
  Goal and thresholds from the athlete document, never hard-coded. The review may state no number that is not in its
  input: say so in the prompt and keep the numbers next to the text. A new table is a migration: `/code-review high`.
  Per athlete. The README's Privacy table: the year's numbers go to Claude. A failed request leaves the story whole.
- **Tests:** the context holds numbers only (no track, no activity names); a review is stored, returned and
  translated; a failed request is recorded and can be retried; the task is in `ai-settings`.
- **Done when:** the tests pass, the user has had a review written for two years, read it in two languages and
  found the request on the costs page.

### Speed step (between S7 and S8)
- **Tasks:** measure first, then make faster only what is measurably slow. The plan session (Opus 5.6) times, on a real
  database and without changing code: every page's API requests, the first load on a phone, and a sync with peak
  matching, with its memory, on the server. The plan file lists the timings and the fixes worth their code; the
  execute session (Opus) makes them and times again. No new features; refactors that don't make anything faster
  belong to S8.
- **Look at first** (from reading, not measured): `analysis/activities` runs eight `json_extract` over the raw JSON and
  parses zones, peaks and the route for every row, also for callers that use none of them; `analysis/pmc` starts at
  the first activity on every call; the frontend is one `main.js` (2.1 MB, about 650 KB gzipped), so Today loads the
  map's code too.
- **Decide at the start:** the limits that count as slow (recommended: an API answer over 300 ms on the server, a page
  over 2 s until its content shows on the phone; anything faster stays as it is); which fixes are worth their code.
- **Watch out for:** results must not change: compare the API answers before and after. If `load-model` or the
  readiness code changes, check 2 applies. A cache needs a rule for when it is stale (sync, feedback, new thresholds)
  and is per athlete: prefer a query that reads less. Memory of the small server counts as much as time. Splitting
  `main.js` changes what the home-screen app loads: try it there. Committed files hold timings only, no athlete data
  or server address.
- **Tests:** for each changed query or function, that it answers as before; for a cache, that it is renewed after a
  sync. No tests of time: they depend on the machine.
- **Done when:** the tests pass, a table of timings before and after is shown for everything changed, and what stays
  over the limits is in Known limits with its reason.

### S8: Buffer step
- **Tasks:** as `CLAUDE.md` says: every Not-yet-checked entry (those of S2 to the speed step and the five
  carried over from before the workflow), the largest files and functions, the rules that exist twice (the three sport
  families among them), Conventions, the plan against `PLAN.md`. README and `docs/user-guide.html` describe the
  feature; its pictures are made without real athlete data.
- **Security** (whole app, not a diff; the plan session at `high`): `api.security` (the token, same-origin), every
  route and what it accepts, `push` and `write-tools` (the only writes to Garmin and COROS), per-athlete separation
  (`context`), the logins and tokens in the data folder and in backups, and what leaves the machine (Claude,
  translation) against the README's Privacy table. Small fixes are made in S8, with tests; larger ones go into Open
  questions.
- **Missing tests:** a coverage run of the backend tests (for example cloverage, run from `out/s08/`, not added to
  `deps.edn`) lists the namespaces and public functions no test reaches, and the frontend logic that could move into
  `.cljc` to be tested. Tests are written for what the user picks, each seen to fail once.
- **Done when:** checks 1 to 8 are reported, Not yet checked holds nothing unexamined, the security findings and the
  untested code are listed with what was done about each, and `m1` is tagged.

## How each milestone is confirmed

| Milestone | Confirmed by | Delivered in |
|---|---|---|
| M1 | Both athletes of the server open their year on the phone, for the current year and a past one: every chapter shows their own numbers, Claude's review reads in their language, and the summary card is saved as a picture | S2 to S7 (seen), S8 (the open checks) |
