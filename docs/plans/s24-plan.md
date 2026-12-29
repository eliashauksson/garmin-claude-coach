**Draft, not approved.**

# S24 plan: Wear of bikes and shoes

Planned by: Opus 5.6, 2026-12-29. S18 to S20 belong to other branches; S21 to S23 are left free for plans under way elsewhere.

## Goal
A page **Gear** under More. The athlete adds bikes and shoes. Every new ride or run counts towards one of them by itself. A bike
has parts (chain, tyres …) and jobs that come round again (wax the chain, top up the sealant), each with a limit in km or days.
"Replaced" or "Done" starts the count again and keeps the old one as history. What is due stands on Today.

Asked for by the user (2026-12-29): km per chain, tyre and shoe, and service reminders.

## Choices for the user
1. **Where the list lives:** in the app only. *Recommended.* Garmin's list has bikes and shoes but no parts, COROS gave no gear for the
   ride tried, and writing to Garmin would break the app's promise.
2. **Which bike a ride belongs to:** one bike gets all new rides, and a ride on another is corrected on its page. *Recommended*,
   see the trial. A bike can also be tied to a type of ride, such as gravel, where the recording names it.
3. **Where a reminder shows:** on Gear from 90% of the limit, on Today once it is due. *Recommended.* Phone notifications are on hold.
4. **The look:** as in the drawing shown with this plan.

## Approach
**What the trial showed** (read only, on real accounts): recordings from a bike computer all carried one type, whatever the bike,
and a watch may record plain "cycling". So the type can't tell road from gravel. The pinned Garmin server
has `get_gear`, but it isn't needed.

- **`src/clj/coach/gear.clj`,** new, pure: `(used activities part)` → km, hours and days since the part's start; `(state used
  limit)` → `:ok`, `:soon` from 90%, `:due` from 100%, by whichever of km and days is further; `(gear-for activity gears)` → the gear a new
  activity gets.
- **`src/clj/coach/gear_data.clj`,** new: its DB glue, and `assign-new!`, run after each sync.
- **Tables** (new ones only, no change to old ones; the backup copies the whole database): `gear` (kind, name, start km, counts from, new
  activities of, limit, retired), `gear_parts` (gear, name, part or job, limit km, limit days, started, start km, ended),
  `activity_gear` (activity, gear or none, by hand or not). The gear is stored per activity, so changing the default bike never
  changes old rides.
- **Adding a bike** asks for its name, its km so far, and "count recorded rides from" a date. Rides from then on without a bike are
  given to it. Km before that date are typed in.
- **Which activities:** rides for bikes, runs and hikes for shoes. Indoor and virtual rides get no bike by themselves, as they wear a
  chain but no tyres; the athlete can choose one. E-bikes get none either.
- **`relink-stored!`** gives an activity a new id: its gear moves along, like the feedback.
- **Starting limits,** all editable:

| | Limit | From |
|---|---|---|
| Chain | 3000 km, "measure it" | Cycling Weekly: every 3000 to 5000 km. BikeRadar: distance is no exact measure, so the text says measure, not replace |
| Wax the chain | 300 km | Silca: 200 to 250 miles (320 to 400 km) in good conditions |
| Top up the sealant | 90 days | BikeRadar: every 3 to 6 months |
| Shoes | 700 km | the app's own rule, 600 to 800 km |
| Tyres, cassette, brake pads, others | none until typed in | no source good enough found; they count without a reminder |

- **Routes:** `GET /api/gear`, `POST`/`PUT`/`DELETE` for gear and parts, `PUT /api/activities/:id/gear`; those that change something go on
  the list of `api_routes_test`. Deleting asks first; "Retired" keeps the figures.
- **Pages:** `views/gear.cljs`, a row in `views/more.cljs`, a card on Today, a selector on the activity page. S18 also adds a row to `more.cljs`:
  whichever is merged second adapts.
- Nothing goes to Garmin, COROS or Claude, and nothing new leaves the machine. Texts in three languages, a wiki entry for the count.

## Tests
| Test | Expected value from | Broken on purpose |
|---|---|---|
| `used`: km, hours, days | three hand-written rides, added by hand | the ride on the first day left out |
| `used` after "Replaced" | only the rides after it; the old count stays | counting from the bike's start |
| `state` at 89, 90, 99.9 and 100% | by hand | `>` for `>=` |
| `state` with km and days | the further one decides | km only |
| `gear-for`: road, gravel tied by type, e-bike, virtual, run | the rules above | type ignored |
| Changing the default bike | old rides keep theirs | the gear worked out on reading |
| A choice by hand, then a sync | it stays | `assign-new!` overwrites |
| A COROS ride also on Garmin | counts once | assigned by source row |
| An older database opens | tables are there, activities unchanged | |

## Done when
1. `make lint` 0 warnings, `make test` passes, `make build` without warnings.
2. With made-up data in the browser: add two bikes and shoes, correct a ride, replace a chain, see and clear a reminder on Today, in both
   themes, at phone width and in three languages.
3. The user has looked at the page.

Estimated time: about an hour to build and test, then the user's look and the reviews.

## Out of scope
Phone notifications, gear from or to Garmin, moving a part or wheels from one bike to another, prices, wear by weather or
power, the coach taking gear into account.
