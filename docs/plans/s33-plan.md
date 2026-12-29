**Approved by the user 2026-12-29** ("Build it in three steps").

# S33 plan: Eating suggestions

Planned by: Opus 5.6, 2026-12-29. S31 is the strength page; S32 is left free for stretching.

## Goal

The coach says each day how much and what to eat, worked out from the training, and it fits how the athlete eats. It needs no logging.

Asked for by the user (2026-12-29): more food when a lot is going on, for every way of eating, with the nutrients and supplements that matter, a fuel
and drink plan for long sessions and races, and recipes with quantities. They chose "Eating suggestions first"; notes of what was eaten come later.
Research with sources: the proposal "Eating for your training"; its findings go into `docs/research/` with this step.

**What the user will see**

- **On Today**, a card: "Eat a lot more today", why, and one line on what that means. A light day before a very long one says "Eat a bit more, for tomorrow".
- **A page "Eating"**, under More: the week, the day's plate, example meals with portions, the amount during a session, the nutrients to look after, and supplements.
- **How you eat**, told to the coach in the athlete chat or the first interview: way of eating, what is avoided or not tolerated, supplements taken.
- **In Settings**, two switches: eating suggestions (off for every athlete until they turn it on) and amounts in grams.

## Choices for the user

1. **What the first step holds.** *Recommended:* the daily suggestion with the ways of eating, as above. Then S34, fuel and drink for long sessions and
   races; then S35, recipes. Each can be used on its own. Or: all in one step, which is seen and merged later.
2. **Ways of eating:** everything, mostly plants, fish but no meat, vegetarian, vegan, lower carb, keto, as in the prototype. *Recommended.*

## Approach

**What the trial showed** (`out/s33/trial.clj`; made-up weeks of five sports, then every session of the library and every own one from 0 to 12 h, each
compared with the energy of the day). The prototype's rules asked for too much on some days: a hard session of 90 min got 8–10 g carbohydrate per kg,
up to 89% of all the energy of that day, and the day before a very long one up to 89% too. Nobody can eat that beside protein and fat. With
the table below the highest is 78%, and a rest day has 33–56%. The day's energy is itself an estimate (1.5 × basal rate + MET × time), so this only
finds what can't be right.

| Training of the day | Carbohydrate, g/kg |
|---|---|
| Under 50 min (hard: under 40) | 3–5; 5–6 before a day over 3.5 h (d) |
| Up to 90 min; only strength or a gentle sport, however long (d) | 5–7 |
| 1.5 to 3.5 h | 6–8; hard and over 3 h 8–10 (d) |
| 3.5 to 6 h | 8–10 (d) |
| Over 6 h | 8–12 |

Protein 1.8 g/kg, 2.0 on rest days. During a session: the amounts already in `training-principles.md`, per sport. (d) = the app's own choice.

**`coach.eating`** (new, pure, `.cljc`): the band of a day, the amount during a session, meals and portions per way of eating, what is left out for gluten, lactose,
soy and nuts, the nutrients and supplements to name. Fixed rules and fixed texts: no request to Claude, no cost.

**The day's training:** planned sessions with `plan/with-done`; once recorded, the recorded time. Extra sessions count, skipped ones don't, stretching doesn't.

**Weight:** `analysis/current-weight`. Without one, the page speaks of portions and shows no grams.

**How the athlete eats:** in athlete.md, in the athlete's words. The summary Claude makes of it gets `eating`: `way` (one of the seven), `avoid`, `supplements`,
`words_only`. Without an entry: everything. The interview asks once, and says that the answer is optional.

**Safety.** No calorie target, no weight goal, no "too much", no red. `words_only` when the file names an age under 18, pregnancy, an eating disorder, or
diabetes or kidney disease: no grams, and a line to ask a doctor or dietitian. Iron only after a blood test; no brands. Keto: the coach names the
cost for hard and long sessions once and never marks carbohydrate as missing. For an allergy, the page says to check the label.

**Claude in the chat** gets the day's suggestion as the app shows it, so that it names the same numbers, and the safety rules above.

**Routes.** New: `GET /api/eating`, always from today. The overview gets the Today card's lines. No new table; two `state` keys for the switches.

## Tests

| Test | Expected value from |
|---|---|
| Each row of the table, at, below and above its limit | the table, by hand |
| Carbohydrate stays under 80% of the day's energy, for every library and own session, 0 to 12 h | the trial's energy formula, as a second definition |
| Amounts during a session per sport | `training-principles.md`, by hand |
| No meal has a food the way of eating or `avoid` rules out | a hand-written list of what each food is, over all combinations |
| The meals of a day add up to its band, within 10% | the Swiss Food Composition Database's values |
| Day before, recorded instead of planned, skipped, extra | hand-written days |
| No weight, `words_only` and switched off: no grams, or nothing at all | the rules above |
| Ask the coach's requests with the switch off are unchanged (the athlete chat and overview ask everyone how they eat) | the request on `main` |
| A summary without `eating` still works | one stored before this step |

## Done when

- `echo '{}' | .claude/hooks/test-on-stop.sh --always` passes, `make build` has no warnings.
- The page check runs on made-up data in three languages, on a phone's width too, and the user has looked at it.
- README, user guide, conventions, architecture and the Privacy table: how the athlete eats goes to Claude as part of athlete.md, nothing else is new.

## Out of scope

- Fuel and drink plan with sweat test (S34), recipes (S35), notes and photos of meals, Garmin's food log. Other diets, such as intermittent fasting.

## Changed after the look

- "How you eat" stands on the Athlete page. Supplements: only those that fit the coming training, each with its source.
- After research on nutrition apps, approved by the user: each meal has a label for its carbohydrate, two or three ideas
  to swap (another one first each day), and the nutrients are folded. Meals follow the time of day of the training.

## Changed after the reviews

- While Claude hasn't read the current athlete file, the last known way of eating and allergies hold, and no amounts are shown;
  a button has Claude read it. An answer of Claude for a file that was edited meanwhile is dropped.
- Very long days of light athletes stay under 80% of the day's energy; a gentle sport beside another counts as an hour at most.
- A second protein food when the first one's portion isn't enough. Hard rides get 60 to 90 g/h from 2.5 hours (d).
- With `words_only` no dose stands anywhere, and what to eat during a session is for the doctor or dietitian.
