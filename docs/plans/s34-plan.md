# S34 plan: Fuel and drink for long sessions and races

Planned by: Opus 5.6, 2026-12-29. Approved by the user: 2026-12-29. Second of three eating steps (S33 daily suggestions, merged; S35 recipes).

## Goal
For a long session or the goal race the athlete sees what to eat and drink before, each hour and afterwards, and what to pack.
Asked for by the user (2026-12-29): fueling during long training and the race, "but also hydration and everything like that".

What the athlete sees, once "Eating" is switched on:
- **On a planned session's page:** a card "Fuel and drink", when the session is long enough to need it (the same limits as S33, about
  90 minutes to 2 hours by sport). Before, each hour, afterwards, and a packing list such as "4 bottles, 3 of them sports drink, and 3 bars".
- **On the Eating page:** the next long session, and from two weeks before the goal race its plan, with the two days before.
  Triathlon by part: nothing in the swim, most on the bike, less on the run.
- **Your own fuels** (asked for by the user on seeing the first draft). A new athlete gets suggestions, and the card asks "What do you
  like to eat and drink before, during and after?". That opens the talk with the coach, which asks back: what sits well, what doesn't,
  sweet or salty, which products and how much carbohydrate the package gives. From then on the plan and the packing list use those.
- **It learns:** after a long session "How did it go?" also asks what the athlete had (a tap on each) and how the stomach was: good, so-so,
  bad. What went well comes first next time. What went badly drops out, and the card says why and offers it back.
  The race plan uses what went well in training, and names what is still untried.
- **What you are used to:** the grams an hour the athlete eats now. The plan starts there and goes up 15 g every two weeks.
- **Sweat test:** weight before and after a session and what was drunk. The drink amounts then fit the athlete.

## Choices for the user
1. **Weather:** the athlete taps cool, mild or hot. *Recommended.* A forecast would send the place to an outside service.
2. **Days before a race over 90 minutes:** 8 to 10 g carbohydrate per kg a day for two days. *Recommended*, over the 10 to 12 g of the
   guidelines: 12 g alone is more energy than an easy day uses (trial), and 12 g is a great deal of food.
3. **Without a sweat test:** a range as a starting point, and thirst decides. *Recommended*, over asking for the test first.
4. **Telling your preferences:** by talking with the coach on the Athlete page, where the athlete accepts the change as always.
   *Recommended*, over a form: it can ask back, and own products fit in. It costs a few cents per talk like today's chat. Taps after a
   session cost nothing.
5. **Keto:** drink and salt as for everyone, carbohydrate as an offer for races only. *Recommended.*

## Approach
- **`src/cljc/coach/fuel.cljc`,** new, pure: `plan` (before, hours, after), `fluid`, `sweat-rate`, `pack`, `next-step`. Carbohydrate comes
  from `eating/during-band`, so it isn't defined twice. Allergies, words instead of grams, and "file not read yet" work as in S33.
- **Preferences** live in the athlete file: `eating` in its overview gets `fuels` (name, before / during / after, sport if named, grams a
  piece if given) and `fuel_avoid`. `athlete-chat` and `interview` learn to ask about them. Grams the athlete doesn't know use the typical
  value for that kind, marked "about". Own favourites fill the plan first, and suggestions fill what is missing for the hour's amount.
- **What was eaten:** new columns in `activity_feedback` (items, stomach). `fuel/rank`, pure, orders the fuels from it: a bad stomach counts
  against all that was eaten then, a good one later clears it. The next training plan and the coach's chat see it too.
- **Drink:** without a test 400 to 500 ml an hour when cool, 400 to 650 mild, 500 to 800 hot. With one: enough to lose no more than 2% of
  body weight, never more than the athlete sweats, at most 800 ml. Salt from 2 hours: 300 to 600 mg sodium an hour.
- **Always there:** a warning not to drink more than you sweat, and what to do with signs of too little sodium.
- **Stored** in the athlete's own database: sweat tests, the usual grams, and the weather tapped per session. Routes: more fields on
  `/api/eating` and on the feedback, and `/api/fuel`, `guarded`, in the list of `api_routes_test`.
- **The plan itself is fixed rules, no request to Claude.** Only the talk about preferences is one.
- **The trial** (`out/s34/trial.clj`, 3,654 made-up sessions): whole gels, bars and bottles meet the carbohydrate within 10% in 98% of them,
  the worst is 21% off (`pack` then says so by changing the last piece to half). The drink range alone is wrong for some: over 4 hours at
  70 kg, 800 ml an hour makes someone who sweats 400 ml gain 2.3%, and someone who sweats 2.5 l still loses 9.7%. Hence the
  test, the upper limit and the warning. A scale that is 0.1 kg off each time moves a one-hour test by 0.2 l an hour, so the app
  asks for an hour or more, and averages tests in the same weather.
- **Documents:** sources into `docs/research/eating.md`, the pairs into "Kept in step by hand", README, user guide, architecture.

## Tests
- Sweat rate and 2% limit: the published formula (weight before − after + drunk − urine, by hours), worked by hand.
- Over all sports, lengths, weights and weathers: the packing list adds up to the plan within 10%, and nobody with a test is told to drink
  more than they sweat.
- Favourites come before suggestions; one that went badly is gone, and back after a good time or a tap; the race names untried ones.
- Allergies win over favourites. Preferences change only when the athlete accepts. An old athlete file without them still works.
- Each amount lies in the range of the source. No food the athlete avoids. No fuel plan for short sessions. Nothing when switched off.
- Routes: one athlete never sees another's tests; impossible values are refused.

## Done when
Tests, lint and build pass, the user has looked at it in the three languages, both reviews are through, and the documents are written.

## Out of scope
Reminders on the watch, a weather forecast, a database of brands, the food an organiser hands out, logging everyday meals, recipes (S35).

## Execute notes
- Built 2026-12-29 on `step/s34-fuel`, all tests pass. Open: the user's look, a real talk with Claude, then documents, both reviews and the merge.
- Changed from the plan: a step of 15 g an hour also needs a long session that went well behind it, as time alone is no practice. The
  packing list may be off by up to half a piece on short sessions. The coach's chat also gets the plan in short.
- 2026-12-30: the user agreed to the look. Documents written. First review (reviewer subagent): 15 findings, fixed with tests. Those a user
  notices: in a race of several sports of up to 4 hours the carbohydrate is all on the bike; the drinking warning also shows on the
  Eating page; own food without carbohydrate stands apart; the weather tapped belongs to one race date.
- 2026-12-30, on the user's computer: Codex found 10 things, all of them held and are fixed with tests. The main ones: a day's meals and the
  fuel plan name the same g an hour; no step up without two weeks since the last one; the least to drink keeps the 2% and a swim
  counts as time without drinking; own fuels follow the way of eating; no gluten in the advice before a race; what was eaten goes to
  Claude only while the suggestions are on. One real talk (made-up athlete, 3 requests, 0.07 USD) worked; porridge before a race was
  missing from the overview, so the prompt now names such meals. That change wasn't tried with real requests.
- **Where it stopped:** only the user's yes to the merge is open.
