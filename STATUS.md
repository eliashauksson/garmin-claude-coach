# Status

Read this first after a break. Rewritten at the end of every step, and kept to a page or two.

## Where it stands

The app is at v1.34.1, released and on the server since 2027-01-02, with links to planned routes switched on there. All steps up to S17, the wiki, are in v1.29.0. New in v1.30.0: the older training rules researched again, with new limits for the threshold gap and the long run; own sessions in the plan (S25); flyover videos of an activity (S20); animations of any time frame (S18); looking back at past activities, with repeated climbs and routes, records and a search (S28); a route builder for road, gravel, hiking and trail running (S26); wear of bikes, shoes and other gear (S24); better Claude models while the credit of a Max plan lasts (S30). New in v1.31.0, the same day: an animation saved as a video (S19), laps from the watch, with the same interval session before (S29), and sending a planned route to Garmin or COROS (S27). New in v1.32.0: eating suggestions (S33), off until an athlete switches them on; an own choice of the pages in the menu and the cards on Today (S36), the same as before until an athlete edits it; strength programs with moving figures and logging (S31), empty until an athlete starts one; fuel and drink plans for long sessions and races (S34), shown while the eating suggestions are on; stretching routines in the weekly suggestions (S32), now with strength on one page, Strength & mobility, with sounds, short versions, warm-up sets, changes for today only and a goal for the week (S37); round trips up to 300 km, to new places or over peaks, and three levels of climbing in the route builder (S39); recipes weighed for the day's training (S35), shown while the eating suggestions are on; links to planned routes, a public page for each, and the way to Strava and Komoot (S38), links only where a server has them switched on.

M1, the year in review (S1 to S8), is built and released. Its checks on the phone are open, so `m1` is not tagged yet. S9 to S17 came after it without a milestone of their own: training rules and plans for every main sport, the first interview, triathlon, the wiki. The next milestone is not drafted.

New in v1.33.0: the guided setup for new athletes (S40); the peaks switch on the map, hidden on an iPhone in Safari and under a long menu (confirmed on a real iPhone, 2027-01-01); the Peaks page around a map of the
bagged peaks, with the downloads at the bottom, and names on the map that can no longer run as HTML (not tried in Safari or on a real phone; the README's `peaks.png` needs retaking).

New in v1.34.0: editing saved routes (S41): a saved route can be updated, one section of a route redone, and a route cut to one section. Deleting an activity (S42): only in the app, with a way back in Settings.

New in v1.34.1, the same day: three older faults fixed (surfaces of some planned routes, a "?" after a search in Metrics, "Exactly as much" under Looking back). On a phone, a tap on the grey bar hides the route planner
(not tried on a real phone or in Safari).

Merged since and not released: suggested loops on a phone can be saved and opened while the planner is folded, and stand above the settings; "Can't reach the coach server" shows only after a second failed check.

## Next action

1. The checks below, on the server's v1.34.1. Then the user approves, and `m1` is tagged.
2. v1.34.1 is released and on the server (2027-01-02). Releases and server updates are asked for separately.
3. All sports chosen 2026-12-23 have plans. Once a real sample exists, split multisport watch recordings in a small separate step.
   Sending swims to Garmin is a small step of its own, after a session was sent once to a real account.
4. Draft the next milestone with the user (documents only, approved like a plan).

## Not yet checked

Installation on Linux and Windows ARM computers remains untested. The GitHub workflow runs on neither ARM platform.

v1.30.0 and v1.31.0: the smoke test ran in Chromium, not in Chrome (the user's choice); for v1.31.0 every page and the new features, not every button again. Not tried: a way or loop along real roads, the memory of the server while the route engine runs (about 1.3 GB is available, the engine needs about 320 MB).

v1.34.1: the smoke test in Chromium; the 3D map with stand-in tiles, as the internet was slow.

v1.34.0: the full smoke test and the update from v1.33.0 on made-up data, in Chromium. Not tried: names given to climbs across the update, French at phone width.

v1.33.0: the full smoke test before its last fixes, then a short one on the released commit, in Chromium. Not tried: the real search for a way to the nearest peak (the test copy has no roads).

v1.32.0: the full smoke test, also in Chromium. Not tried: loops along real roads (the test copy has none), the 3D map's pins, and the picture for a link, which the slow
test browser made only some of the time.

The user, on the phone (one sitting):

- The year in review in Safari, once someone has an iPhone at hand. On the user's phone it looks right (2026-12-22).
- Claude's review of two years, in two languages (a few cents each).
- Saving the picture from the home-screen app and from a desktop, and sharing it from the phone.
- The Map tab: does the heat show sooner, and does a pinch right after a drag look right?
- One coach's note: is the shorter form (since v1.21.1) good?
- "Send to device" for a workout, once to Garmin and once to COROS. It was never tried against real accounts; only the user presses it.
- A route to COROS, and the same route to Garmin a second time (the earlier course should go). The first one reached the user's Garmin watch (2026-12-29).

The other athlete:

- Their own year on their phone. M1 is not done without it. Their totals may have moved with the new sport rule.

Claude, after the release:

- S16: Check a real triathlete’s or duathlete’s first weeks, recorded bricks and a race. Only fictional athletes tested.
  Fixes after Codex’s second review passed tests without further review.
- Check real weeks after a season plan starts midweek. The trial used stored running weeks only. Real rides, mountain weeks and swims remain untested.
- S14: the interview of a real new athlete, above all right after the first sync and while the history loads. All was tried with made-up athletes only.
- S14 had no Codex review, and the fixes made after its other two reviews and the swimming part were tested but not reviewed again.
- S15: a real swimmer's first weeks, and a recorded open-water swim with GPS. All was tried with made-up swimmers only.
- S15 had no Codex review, and the fixes made after its other two reviews were tested but not reviewed again.
- S13: a real athlete's first block, a week inside it and the next block. All were tried with made-up athletes only.
- S12: Inspect a real mountain athlete’s first weeks. Check `MTN_DOWN`, `MTN_REC` and `MTN_LT_TEST` in real requests.
- The time and memory of peak matching in a sync with a new activity on the server: none was new in the first sync.
- Cycling: the limits on real rides (the stored copy has almost none), and a week by Opus with the last changes to a cyclist's instructions.
- Newest models: a real switch, the first time Anthropic releases a newer model. Until then it was seen only in tests and on
  made-up data. The first daily check on the server left no error in its log.
- Newest models: coach's notes and athlete chat at medium effort and the athlete summary at high, on real answers. They were
  chosen from the prompts and Anthropic's documentation, without a trial.
- S9: a real weekly plan and a real adjustment under the new rules.
- The rules of 2026-12-29 (threshold gap, long run, general and running rules): a real weekly plan under them.
- S20: playing and saving a flyover on a phone and in Safari, on the server (HTTPS); how long saving takes there.
- S19: saving an animation as a video on a phone, in Safari and Firefox; a sync that ends meanwhile.
- S18: Place by place and One way on a real phone and in Safari; a finished sync while an animation runs; the picture of the year in review
  (`docs/img/year.jpg`) lacks the five new cards and needs retaking on the user's computer.
- S25: a real answer from Claude after an own session was added, moved and removed, and after unplanned training; the form in Safari and on a
  phone. The README's plan pictures need retaking on the user's computer (`docs/img/README.md`).
- S24: a real sync with gear set up, from Garmin and from COROS, and a ride that both recorded; the page in Safari and Firefox.
- S28: the pages in Safari and on a real phone; naming after a real sync, as Overpass is often busy; the first run on the server's slower machine.
- S29: a real session made with the lap button alone; laps from a real COROS file, and of a ride that both recorded; the first syncs that load
  the old laps, 40 at a time; the page in Safari and on a real phone.
- S26: the route builder on a real phone, in Safari and on Windows; the engine's memory (about 320 MB) and the road downloads on the server; climbing
  and time against real rides.
- S30: the switch on the server, off until the user claimed the credit for the organization of the app's key: what a month with it costs, and
  the change back to the token-saving models at $90. Seen only in tests, on made-up data and in one paid trial.
- S33: a real overview that says how the athlete eats, and a real answer about food in the chat; the page with a real athlete's data, in Safari and
  on a phone.
- S34: a talk in which the athlete names a meal like porridge (the one real talk left it out, and the prompt was changed after it); the plans with a real athlete's data and before a real race; the pages in Safari
  and on a phone. The README has no picture of them.
- S35: the user cooks two or three of the recipes (the release didn't wait for it); the pages with a real athlete's data, in Safari and on a phone.
- S40: the setup with a real new athlete: how long the last 18 weeks take from Garmin, whether Garmin limits the requests, a real plan
  from them; on a real phone and in Safari; the German and French texts by a native speaker. All was tried with a made-up watch and coach.
- S40 had no Codex review (the user's choice, their computer was off), and the last small fixes were tested but not reviewed again.
- S36: the edit lists on a real phone and in Safari; the German and French texts by a native speaker. The README's pictures of Today
  (`today.png`, `phone.png`) lack the Edit button and `arrange.png` lacks Eating: retake them on the user's computer.
- S31: a real change of a program by Claude (a new one was tried once, by Claude, for a made-up runner); the gym view on a real phone and in Safari: the
  figures, the screen that stays on, a session without a connection; a session that the watch recorded too. The README has no picture of the page.
- S32: a real athlete's week with stretching routines (one for a made-up runner was good); the guided mode on a real phone and in Safari: the screen
  staying on; the notes by a physiotherapist.
- S37: the sounds on a real phone, also one set to silent; the pages in Safari; the figures' helping muscles by a physiotherapist.
- S39: the new choices of the route builder on a real phone and in Safari; the time a loop to new places takes on the server; a loop walked or ridden for real.
  The README's `route.jpg` lacks them and the send button: retake it on the user's computer.
- S42: a sync with a real Garmin or COROS account after deleting an activity, and the button on a real phone.
- S41: changing a section on a real phone and in Safari; sending an updated route to Garmin again (the earlier course should go) and to COROS; the new
  pictures of a link after an update, in a browser; the German and French texts on the screen.
- S38: the picture WhatsApp shows with a link; the shared page and the panel in Safari; a real upload to Strava and Komoot; `server-setup.sh --share` on a real
  server (links were switched on by hand there); the first link of a real route, opened on a phone.
- S10: a real plan for a 5K goal; tried once with a made-up runner only.
- Check the first real weekly plans two weeks ahead and after a recovery week, and Monday's signals.

## Elsewhere

- **Known limits:** `docs/known-limits.md`
- **Open questions:** `docs/open-questions.md`
- **What finished steps left for later ones:** `docs/step-notes.md`
- **What lies in `out/` on the user's computer:** `docs/out-folder.md`
- **Conventions:** `docs/conventions.md`
- **The record of every step:** `HISTORY.md`
