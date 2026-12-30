**Approved by the user 2026-12-30** ("Approve, 36 fixed recipes": a fixed collection, no shopping list).

# S35 plan: Recipes

Planned by: Opus 5.6, 2026-12-30. Third of three eating steps (S33 daily suggestions and S34 fuel and drink, both merged).

## Goal

The coach suggests what to cook, with quantities worked out from the athlete's weight and the day's training, so that a recipe brings what the
Eating page asks for that meal. Asked for by the user (2026-12-29): recipes that fit the way of eating and hold the nutrients they need, how much to
eat, and a switch to turn them on or off.

**What the user will see**

- **On the Eating page,** under a day's breakfast, lunch and dinner: "Cook this" with one fitting recipe and "Another recipe". It opens to
  ingredients with amounts, the time it takes, three to five steps, and which nutrients it is good for.
- **For how many people:** 1 to 6. The athlete's own portion follows the training; the others count as a usual portion, and the page says so.
- **Favourites and "Not for me":** a favourite comes first when it fits, the other never comes back until it is brought back in Settings.
- **In Settings,** a switch "Recipes", beside the two of the eating suggestions.

## Choices for the user

1. **Where the recipes come from.** *Recommended:* a fixed collection of 36 in the app, written by Claude once and checked by rules. It is free, works
   at once, and allergies are ruled out by a rule, not by an AI's care. Or: Claude writes a new one on request, which has more variety, costs a few cents
   each, and can overlook an allergy.
2. **A shopping list** for the days one picks. *Recommended:* leave it out now and add it once the recipes prove useful.

## Approach

**What the trial showed** (`out/s35/trial.py`: 11 of the prototype's 14 recipes, those with a starchy food, for five weights, six ways of eating, eight combinations of things
avoided and five kinds of days). At lunch and dinner the amounts meet the carbohydrate of the meal within 10% in 78 to 96% of the cases, depending
on the day; for big athletes on long days up to 48 g is missing. Breakfast is harder: 61 to 81%, up to 66 g missing, as a bowl has a limit, and on rest days a fixed
banana is too much. So a recipe also gets a side (bread, juice, fruit) when it falls short, as the example meals have, and its fruit can be left out. The
heaviest plate was 1.1 kg: the limits per food have to come down, and the side takes the rest. Vegans, and all who avoid eggs, had only two breakfasts, so the collection needs at
least four recipes for each meal and each way of eating, also with one thing avoided.

- **`coach.recipes`** (new, pure, `.cljc`): the collection as data (name, meal, time, starch, protein food, fixed ingredients, steps) and `portion`, which
  solves the amounts of the starch and the protein food for a meal's g of carbohydrate and protein, within limits, rounded to what a kitchen can weigh.
- **Foods:** raw and dry weights with carbohydrate, protein, iron, calcium and B12 from the Swiss Food Composition Database, beside `eating/foods`,
  with the same tags for what is avoided. Special kinds (gluten-free, lactose-free, plant drinks) stand in where that works in the pan.
- **The target** of a meal is that of its example meals (`eating/day`), so that swapping one for the other changes nothing in the day.
- **Nutrients** a recipe is good for: at least 15% of the reference value (EFSA) in one portion. The way of eating decides which are named first.
- **Keto** gets its own recipes without a starch. `words_only` and amounts off: ingredients without g, "a bigger portion today" in words.
- **State keys,** per athlete: `eating_recipes` (the switch), `recipe_people`, `recipe_marks` (favourites, not for me). Route: `PUT /api/recipes`.
  No new table, no library, no request to Claude, nothing leaves the machine.
- **Texts** in English, German and French. Swiss names of food ("Rüebli"); no brands, no copied recipes, no pictures.
- **Safety:** what is avoided is ruled out by the tags; what the app doesn't know (`other`) is named above the recipe with the line to check it. No calories, no weight goal.

## Tests

- Over all recipes, weights, ways of eating, things avoided and days: carbohydrate within 10% of the meal's target with the side, protein within 10 g, no
  plate above 900 g. The sums are worked out again from the database's values, typed in by hand.
- No recipe holds a food the athlete avoids; at least four for each meal, way of eating and one thing avoided.
- Twice the people is twice the usual portion beside the athlete's own. Nothing without the switch. One athlete never sees another's marks.
- Every ingredient occurs in the steps, and every food in the steps is an ingredient, in all three languages.

## Done when

Tests, lint and build pass, the user has looked at it in the three languages, both reviews are through, and the documents are written.

## Not checked by this step

Nobody has cooked the recipes. Claude writes them from common dishes; the user is asked to cook two or three before a release.

## Out of scope

Shopping list (unless chosen), own recipes, pictures, snacks, logging, prices, import from websites.

## Execute notes

- Built 2026-12-30. The page picks and weighs the recipes itself (`coach.recipes` is `.cljc`): the server sends each meal's `:target` and `:recipes` (people,
  marks, way of eating, what is avoided). So a favourite or another number of people shows at once, and the answer stays small.
- The recipes switch is in `PUT /api/eating` with the other two; `PUT /api/recipes` saves people and marks.
- A side also brings protein when a recipe can't hold enough (quark, tofu or pea protein); soy and coconut yoghurt get pea protein stirred in.
- Measured over about 28,000 portions (test `a-recipe-brings-what-the-meal-asks-for`): carbohydrate within 10%, or 10 g of a small meal, in over 98%, never
  more than 25 g off; protein at most 10 g short, up to 25 g more; no plate above 900 g. The plan had asked for 10% in every case.
- While Claude hasn't read the athlete's current file there are no recipes, as nobody knows of a new allergy.
- All food values were compared with the database's Excel file (7.1). Pea protein powder isn't in it: 78 g protein per 100 g, as in S33.
- **Asked for after the first look (2026-12-30):** a page with all recipes (`#/recipes`, from the Wiki, the Eating page and Settings): search by name or
  ingredient, by meal, favourites, "Not for me"; both marks can be changed there. It takes the place of the list of hidden recipes in Settings. Its
  amounts are usual portions. Recipes that hold something the athlete leaves out are only counted, not listed.
- **Where it stopped:** approved after the second look (2026-12-30); documents and both reviews done, 942 tests pass from a clean checkout. Waits for the approval of the merge.
- **Reviews (2026-12-30).** The reviewer's findings, all fixed: the two days before a race weren't in the measured portions, and a 90 kg athlete missed up to 47 g
  at breakfast (dates now fill the rest, and beans and lentils come last on those days); a search didn't find the banana that only comes on days with much training; berries had
  two values; with the amounts off nothing said that a day asks for a bigger portion; "Good for" and the minerals had weak tests (now from the database's file and EFSA's values).
  Codex's ten, on the laptop: two the same; fixed: steps now name what really goes in ("[milk=milk|plant drink]", also "nuts", "cheese"), where they had said
  "nuts or seeds" to someone without nuts; for several people the pan gets enough of the protein food, as the athlete's part by carbohydrate had left up to 15 g of
  protein missing (now at most 8 g); marks saved at the same moment no longer undo each other, and a refused request saves nothing; "Good for" counts the portion shown;
  pea protein is found by the search; millet and polenta porridge get less water. Left as they are: seven quick recipes have two steps, not three.
