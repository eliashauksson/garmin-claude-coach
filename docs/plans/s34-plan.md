**Draft, not approved.**

# S34 plan: Fuel and drink for long sessions and races

Planned by: Opus 5.6, 2026-12-29. Second of three eating steps (S33 daily suggestions, merged; S35 recipes).

## Goal
For a long session or the goal race the athlete sees what to eat and drink before, each hour and afterwards, and what to pack.
Asked for by the user (2026-12-29): fueling during long training and the race, "but also hydration and everything like that".

What the athlete sees, once "Eating" is switched on:
- **On a planned session's page:** a card "Fuel and drink", when the session is long enough to need it (the same limits as S33, about
  90 minutes to 2 hours by sport). Before, each hour, afterwards, and a packing list such as "4 bottles, 3 of them sports drink, and 3 bars".
- **On the Eating page:** the next long session, and from two weeks before the goal race its plan, with the two days before.
  Triathlon by part: nothing in the swim, most on the bike, less on the run.
- **What you are used to:** the grams an hour the athlete eats now. The plan starts there and goes up 15 g every two weeks.
- **Sweat test:** weight before and after a session and what was drunk. The drink amounts then fit the athlete.

## Choices for the user
1. **Weather:** the athlete taps cool, mild or hot. *Recommended.* A forecast would send the place to an outside service.
2. **Days before a race over 90 minutes:** 8 to 10 g carbohydrate per kg a day for two days. *Recommended*, over the 10 to 12 g of the
   guidelines: 12 g alone is more energy than an easy day uses (trial), and 12 g is a great deal of food.
3. **Without a sweat test:** a range as a starting point, and thirst decides. *Recommended*, over asking for the test first.
4. **Keto:** drink and salt as for everyone, carbohydrate as an offer for races only. *Recommended.*

## Approach
- **`src/cljc/coach/fuel.cljc`,** new, pure: `plan` (before, hours, after), `fluid`, `sweat-rate`, `pack`, `next-step`. Carbohydrate comes
  from `eating/during-band`, so it isn't defined twice. Allergies, words instead of grams, and "file not read yet" work as in S33.
- **Drink:** without a test 400 to 500 ml an hour when cool, 400 to 650 mild, 500 to 800 hot. With one: enough to lose no more than 2% of
  body weight, never more than the athlete sweats, at most 800 ml. Salt from 2 hours: 300 to 600 mg sodium an hour.
- **Always there:** a warning not to drink more than you sweat, and what to do with signs of too little sodium.
- **Stored** in the athlete's own database: sweat tests, the usual grams, and the weather tapped per session. Routes: more fields on
  `/api/eating`, and `/api/fuel`, `guarded`, in the list of `api_routes_test`.
- **Fixed rules, no request to Claude.** The chat gets the plan as context, so the athlete can ask about it.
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
- Each amount lies in the range of the source. No food the athlete avoids. No fuel plan for short sessions. Nothing when switched off.
- Routes: one athlete never sees another's tests; impossible values are refused.

## Done when
Tests, lint and build pass, the user has looked at it in the three languages, both reviews are through, and the documents are written.

## Out of scope
Reminders on the watch, a weather forecast, products by brand, the food an organiser hands out, logging what was eaten, recipes (S35).
