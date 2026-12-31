# S40 plan: A guided setup for every new user

Approved by user: 2026-12-31 ("the rest is actually good. I like it"), without the three pictures on the welcome page.
Planned by: Opus 5.6, 2026-12-30. Follows S14 (first interview), S36 (own menu and Today).

## Goal

A new athlete is led through the setup, one thing at a time, and gets to know every feature. Each step can be left for later, and the optional ones can be
declined. Asked for by the user (2026-12-30): guide every new user through the athlete page, the training plan, nutrition, strength and the rest, "and also
show every feature", with the possibility "to skip each thing", and look at how newer training apps with AI do it.

**Now:** a list of six links on Today. It leads to pages full of "No data yet", and never mentions strength, stretching, eating, gear, the cycle, maps or videos.

**Then:** a page of its own, `#/setup`, that opens by itself for a new athlete:
Welcome and language · Watch · Claude (main athlete only) · You and your goal (the S14 interview) · Strength · Stretching · Eating · Cycle (women only) ·
Training plan · Bikes and shoes · Today page · Everything else (a gallery of all features, with pictures).

- "Do it later" on each step, also "Not for me" on the optional ones, and "Finish later" at any time.
- Today then shows only what was left for later, until it is set up or the card is hidden. More always has "Setup and features", for every athlete.
- Athletes who have an athlete file see no change, apart from the new row under More.

## What other apps do

- **Runna** asks one question per screen, offers strength ("Add strength" or "Maybe later") *before* it builds the plan, and shows the plan at the end.
- **Google Health Coach** starts with a talk that can be skipped and taken up again later. **TrainerRoad** takes the training history first and lets the
  athlete check the plan before it counts.
- **Freeletics** asks which equipment there is. **WHOOP** (beta) lets the user see what the coach keeps in mind and switch entries off.
- A test with 70 people (Nielsen Norman Group) found that slides explaining an app before use didn't help: 91 % solved the task with them, 94 % without,
  and it felt harder with them. So features are shown where they are set up, and the gallery comes last, is optional and stays reachable.
- A collection of 1,460 onboarding flows (Mobbin) names what good long ones share: a progress bar, personal questions, the answers shown
  back, a try of the product, a plan made from the answers. It counts what apps do, not what works.

## Choices for the user

1. **The order: strength, stretching and eating before the plan?** *Recommended:* yes, as Runna does. The weeks are planned right after the season plan, and only an
   accepted strength program gets into them. The other way round, the first two weeks would lack it.

Decided by Claude, easy to change later: the interview stays a talk; the free usual strength program is offered first and Claude's on request; the setup opens by
itself only until it is finished or left once; "Not for me" for stretching also keeps routines out of the weekly suggestions.

## Approach

**What the trial showed** (the real app with an empty folder and a made-up athlete)
- A strength program can be chosen and accepted without Garmin, Claude or a season plan, and the next week's request then contains it. So the order works.
- The season plan reads the last 12 weeks and today's fitness only, not the whole history. But the first sync loads 4 weeks, and the full history takes an hour or two. So
  today a new athlete waits, or gets a plan built on 4 weeks.
- Stretching can't be switched off yet: every weekly request asks for routines.

**Loading in a better order** (`sync`, a risky part). `load-history!` gets a first stage: back to 18 weeks, with streams and scores, then the
older years as now. 18 weeks because fitness is an average with a time constant of 42 days: 12 weeks give 86 % of its final value, 18 weeks 95 %. The setup
starts it by itself after the first sync. "Create my plan" waits for this stage and then starts by itself. It stays resumable.

**State.** `coach.setup` (new, pure, cljc): the steps, who sees which, and what is left, from the facts that exist already (`api/setup`, active
program, eating on, gear, cycle) plus the athlete's own marks "later", "no" and "left", kept as JSON in their `state` (`setup-data`, like `layout-data`).
Done is always worked out from the facts, never stored. No new table. One route, `/api/setup` (GET, PUT), on the list of `api_routes_test`.

**Pages.** `views/setup.cljs` holds the frame and the gallery. The steps reuse the cards that exist: Garmin and COROS login, Claude key, interview, strength
proposal, eating switches, profile, season plan, gear, Today's list. Where a card is private to its page it is made public, not copied. `today/setup-card` becomes "Still to set up".

**Gallery.** Every page of `coach.layout/pages` must be in it, held by a test, so that a new page can't be forgotten. Pictures: about 20 small ones, made
from the made-up data, in the app itself.

**Unchanged:** nothing is written to Garmin or COROS. Claude's proposals still wait for the athlete's yes. Nothing new leaves the machine.

## Tests

- `coach.setup`: which steps a man, a woman, the main and an extra athlete see; what is left after each mix of facts and marks, worked out by hand.
- An athlete with a file is never led into the setup; another athlete's marks don't count.
- The first loading stage: a made-up source with 40 weeks; after it exactly 18 weeks are there and scored; stopped half-way it goes on; the end result equals today's.
- 95 % from the formula 1 − e^(−126/42).
- "Not for me": the weekly request has no stretching. Without it, the request is letter by letter as before.
- Gallery against `layout/pages`; all texts in three languages.

## Done when

- `make lint`, `make test`, `make build` pass without warnings.
- In the browser, on a computer and at a phone's width: the whole way through; everything left for later; stopped, reloaded and taken up again; without Claude; as a second athlete.
- The time the setup takes is measured; the welcome page says what was found (the draft's "about 10 minutes" is a guess).
- README and user guide ("First start") describe it. The user has had a look.

## Risks

- A long first loading stage: its time against real Garmin is unknown. The setup goes on meanwhile, and the plan can be left waiting.
- Garmin may limit requests. Then the setup says so and goes on; the plan can be made from what is there.

## Out of scope

Notifications, a tour with arrows over the pages, changes to the interview's questions, a setup for athletes who are already there beyond the row under More.

## Execute notes

- Three steps can't be read from facts and keep a mark once gone through: stretching, the Today page and the gallery.
- When Garmin doesn't say whether the athlete is a man or a woman, "You and your goal" asks, so that the cycle step can appear.
- "Create my plan" right after a file was saved waits for Claude's short overview of it, as the plan reads the race date there.
- Athletes from before the setup are not led into it. Today shows them only what the app can't do without: watch, Claude, file, plan.
- The welcome page names no duration: how long the setup takes against real Garmin and Claude is not measured.
- Pictures of the gallery: copies, made smaller, of pictures of made-up data taken for earlier steps.
- The hint "only the last 4 weeks are loaded" on the Athlete page now goes once the 18 weeks are there.
- `/api/setup` has only PUT: the page reads the setup from `/api/sync`, which it polls anyway.
- A season plan made on another page while one waits ends the wish: no second plan replaces it.
- The older years count as loaded only at the end of `load-history!` (`history-loaded?`), not after the backfill, so that a refusal by Garmin in
  between is made up for after the next sync.
- An athlete from before the setup may look through it without getting a status: only that switches on the optional steps on Today and the history load.
