# S24 plan: Wear of bikes and shoes

Planned by: Opus 5.6, 2026-12-29. Approved by the user: 2026-12-29. S18 to S20 belong to other branches; S21 to S23 are left free for plans under way elsewhere.

## Goal
A page **Gear** under More. The athlete adds bikes and shoes. Every new ride or run counts towards one of them by itself. A bike
has parts (chain, front tyre, rear tyre …) and jobs (wax or oil the chain, top up the sealant …). A new bike has none: the athlete picks from
a list or types a name. A part has a **range** instead of a limit. From its start, a dotted line on the bar, the app asks for a check, and
the longer the part is used, the closer together the checks come. The ranges learn from what wore out before.

Asked for by the user (2026-12-29): km per chain, tyre and shoe, and service reminders. The range, the checks, the learning and the
free choice of parts and jobs are the user's own ideas from the same day.

## Choices for the user
1. **Where the list lives:** in the app only. *Recommended.* Garmin's list has bikes and shoes but no parts, COROS gave no gear for the
   ride tried, and writing to Garmin would break the app's promise.
2. **Which bike or shoes an activity belongs to:** *decided by the user, 2026-12-29.* The athlete sets one default bike and one default
   pair of shoes on the Gear page. A new activity gets the default, and the athlete can change it: in "How did it go?" on Today, where the
   default is already chosen, and later on the activity's page. The app guesses nothing, from the type of ride or otherwise.
3. **Where a reminder shows:** on Gear always, on Today only when a check or a job is due. *Recommended.* Phone notifications are on hold.
4. **The look:** as in the drawing shown with this plan.

## Approach
**What the trial showed** (read only, on real accounts): recordings from a bike computer all carried one type, whatever the bike,
and a watch may record plain "cycling". So the type can't tell road from gravel. The pinned Garmin server
has `get_gear`, but it isn't needed.

- **`src/cljc/coach/gear.cljc`,** new, pure: `(used activities part)` → km, hours and days since the part's start; `(next-check range
  last-check)`; `(state …)`; `(learned published past)`; `(gear-for activity gears)` → the gear a new activity gets.
- **States:** `:ok` (green) before the range, `:check` (amber) in it, `:past` (red) beyond it. The bar ends at the range's upper end.
- **Checks:** the first at the lower end. After "Still good" the next comes after a third of what is left to the upper end, but at least
  5% of the upper end; beyond the range every 5%. A chain of 3000 to 5000 km: 3000, 3667, 4111, 4407, 4657, 4907. A late check
  counts from the km at which it was made.
- **Learning:** "Replaced" asks "Was it worn out?". Only a yes teaches, so a lost shoe or a cut tyre doesn't. The expected life is a
  weighted mean: the middle of the published range counts 1, each worn-out item of the **same model** 2, each of **another model** 1/2,
  and only items with the same use (road, gravel, trail, hiking …, chosen when adding). Both ends of the range are scaled by it. Shoes of
  600 to 800 km after two pairs of the same model that lasted 560 and 520 km: (700 + 2 · 560 + 2 · 520) / 5 = 572, so 490 to 654 km. The
  page says why the range has moved. The weights are the app's own choice, not from a study.
- **Without a published range** (tyres, cassette …) the first worn-out one gives the range: its life minus and plus 20%.
- **Same model** is the same typed name, ignoring case and spaces; the names used before are offered for picking.
- **Jobs** have a range too, or none: then they are only noted, with the date and km. They don't learn.
- **`src/clj/coach/gear_data.clj`,** new: its DB glue, and `assign-new!`, run after each sync.
- **Tables** (new ones only, no change to old ones; the backup copies the whole database): `gear` (kind, name, start km, counts from, new
  activities of, model, use, range, retired), `gear_parts` (gear, name, model, part or job, range in km or days, started, start km, last check, ended,
  worn out or not),
  `activity_gear` (activity, gear or none, by hand or not). The gear is stored per activity, so changing the default bike never
  changes old rides.
- **Adding a bike** asks for its name, its km so far, and "count recorded rides from" a date. Rides from then on without a bike are
  given to it. Km before that date are typed in.
- **Which activities:** rides for bikes, runs and hikes for shoes. Indoor and virtual rides get no bike by themselves, as they wear a
  chain but no tyres; the athlete can choose one. E-bikes get none either.
- **`relink-stored!`** gives an activity a new id: its gear moves along, like the feedback.
- **Starting ranges,** all editable:

| | Range | From |
|---|---|---|
| Chain | 3000 to 5000 km, "measure it" | Cycling Weekly: every 3000 to 5000 km. BikeRadar: measure, distance is not exact |
| Wax the chain | 300 to 400 km | Silca: 200 to 250 miles (320 to 400 km) in good conditions |
| Tyre sealant | 90 to 180 days | BikeRadar: every 3 to 6 months |
| Shoes | 600 to 800 km | the app's own rule |
| Oil, tyres, cassette, brake pads, others | none | no good source found: noted and counted only |

- **Routes:** `GET /api/gear`, `POST`/`PUT`/`DELETE` for gear and parts, `PUT /api/activities/:id/gear`; those that change something go on
  the list of `api_routes_test`. Deleting asks first; "Retired" keeps the figures.
- **Pages:** `views/gear.cljs`, a row in `views/more.cljs`, a card on Today, the choice of gear in "How did it go?" (`views/feedback.cljs`) and on the activity page. S18 also adds a row to `more.cljs`:
  whichever is merged second adapts.
- Nothing goes to Garmin, COROS or Claude, and nothing new leaves the machine. Texts in three languages, a wiki entry for the count.

## Tests
| Test | Expected value from | Broken on purpose |
|---|---|---|
| `used`: km, hours, days | three hand-written rides, added by hand | the ride on the first day left out |
| `used` after "Replaced" | only the rides after it; the old count stays | counting from the bike's start |
| `next-check`, chain and shoes | the series above, by hand | a fixed distance between checks |
| `next-check` after a late check, and beyond the range | 3150 → 3767; then every 250 km | counted from the planned check |
| `state` just below, at and above both ends | by hand | `>` for `>=` |
| `learned`: none, one, two pairs; another model; another use | 700; 607; 572; 653; 700 (by hand) | equal weights; use ignored |
| `learned`: replaced but not worn out | the range stays | every end teaches |
| `learned` without a published range | 4000 km worn out → 3200 to 4800 | no range |
| `gear-for`: ride, run, hike, e-bike, virtual, no default set | the rules above | the kind ignored |
| Another pair chosen for a run | its km move from the default to that pair, the default stays | the default changes with it |
| Changing the default bike | old rides keep theirs | the gear worked out on reading |
| A choice by hand, then a sync | it stays | `assign-new!` overwrites |
| A COROS ride also on Garmin | counts once | assigned by source row |
| An older database opens | tables are there, activities unchanged | |

## Done when
1. `make lint` 0 warnings, `make test` passes, `make build` without warnings.
2. With made-up data in the browser: add two bikes and shoes, correct a ride, answer a check with "Still good" and with "Replaced", note an oiled chain, see a new
   pair of the same shoe start with the learned range, in both
   themes, at phone width and in three languages.
3. The user has looked at the page.

Estimated time: one to two hours to build and test, then the user's look and the reviews.

## Out of scope
Phone notifications, gear from or to Garmin, moving a part or wheels from one bike to another, prices, wear by weather or
power, learning from other athletes, the coach taking gear into account.

## Added on the user's wish (2026-12-29)
Gear that is not on the list, and parts of anything. The kind "other" (skis, a backpack, a heart rate strap) has a name, a unit (km, hours or
days) and the activities it goes with. An activity has one bike or pair, but any number of other things, so these have a table of their own
(`activity_things`). Each counts new activities by itself until that is switched off. Any gear can have parts and jobs with names of the user's;
the ready list stays for bikes. Other things have no published range: one is learned from the first that wears out, or the user sets one, and
two different things teach each other only when they are the same model.

Deleted gear's activities stay without gear; before, the next sync gave them to the default. Gear added later whose "count from" day covers them
gets them, chosen by hand or not: so gear deleted by mistake can be added again. Only a "None of these" stays.

Other things don't count walks and indoor rides by themselves unless they go with all activities; one for strength counts the gym, not yoga, cardio or HIIT. The athlete can
still choose them.

## Changed after the reviews (2026-12-29)
- Learned ranges are rounded: to tens from 100 on, to ones below (hours, days).
- A default given up and set again on the same day keeps its start. After longer, a ride synced late from its first period gets no gear.
- Parts of two different things teach each other only when they are the same model.
- "Remove" asks first. A job shows the use at each time it was done, also from before its unit was changed. Another unit
  empties the range, as km say nothing about days.
- Things counted in days don't age once they are retired.

## Where it stands (2026-12-29)
Built, reviewed by Codex and the `reviewer`, findings fixed, texts, README and user guide written. Left: the user's look at what changed since
their first one (gear of any kind, wording, the fixes above), `HISTORY.md` and `STATUS.md`, and the merge.

Changed while building: `gear.cljc` is shared, so that the page offers the same items and works out the same checks. Walks get no shoes by
themselves, as they are done in any shoes. A pair of shoes is one part of its gear. A bike or pair can be renamed or deleted.
