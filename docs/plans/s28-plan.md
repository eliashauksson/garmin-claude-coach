**Approved by the user 2026-12-29.**

# S28 plan: Looking back at past activities

Planned by: Opus 5.6, 2026-12-29. S18 to S20 and S24 to S27 belong to other branches; S21 to S23 are left free. Laps from the
watch are a step of their own, S29, right after this one (choice 1).

## Goal

The app answers "how does this compare?" for every activity, and finds old ones again. Asked for by the user (2026-12-29), who
liked the clickable prototype and wanted its comparisons under every activity too.

**What the user will see**

- **"How it compares" on every activity page,** wherever it is opened from (calendar, Today, map, peaks): one line with the most
  interesting fact, then only the cards that apply. Best efforts in it, its rank on a route or climb with a chart of all times,
  pace and heart rate against similar activities, the year so far.
- **Splits** on the activity page: every kilometre (5 km on rides) and its climbs. A tapped line shows in the charts and on the map.
- **More › Looking back,** with four tabs. *Activities:* search names and own notes, filter by sport, date, distance and
  climbing, and what was done a year ago this week. *Repeats:* climbs and routes done three times or more, all times, two days
  side by side, times at the same heart rate. *Records:* best distances, climbs and cycling power, how each improved, and
  leaving out a false one. *Years:* this year against earlier ones.

## Choices for the user

1. **Laps from the watch, and the comparison with the last same interval session:** as S29. *Recommended.* The app doesn't store
   laps, so they need a new request to Garmin or COROS for every activity, old ones too. All the rest comes from recordings
   already stored. Or: all in one, larger step.
2. **Which time counts on a climb, a route or a distance:** the clock from start to end, with stops. *Recommended:* nobody gets a
   record by pausing the watch. Or: moving time only.
3. **What counts as a climb:** at least 80 m up at 3 % or more on average. *Recommended,* as in the trial. Lower finds more small
   hills in flat country, higher keeps the list short. The limit can be changed later; the climbs are then found again.

## Approach

**What the trial showed** (`match.py`, made-up roads and GPS errors; 12 climbs, each on two routes, with a turn-off halfway, a parallel
road 130 m away and the way down as traps; three runs each at 3, 6 and 10 m of GPS error, 192 outings a run):

| | Found | Wrong |
|---|---|---|
| Times on a climb | 959 of 1,080 (89 %) | 0 |
| Pairs of the same route | 2,505 of 2,592 (97 %) | 0 |

The time on a climb was typically 2 to 6 s off; in the worst 5 % of cases 7 to 62 s. Two findings shape the build. A climb kept as
the first recording had it missed most outings that came by another road (about one time in three lost), so it is **trimmed to the
stretch that all outings share**. And the track must be **smoothed** first: without it, a 10 m error lost almost 4 in 10 routes.

**Not tried: real recordings.** So the first stage of the build is the matcher alone, run read-only on the user's own data, on their
computer. If it misses clearly more there than here, or finds a wrong match, I come back before building the pages.

- **`coach.repeats`,** new, pure: smoothing, climbs in a height profile, "does this track follow that line", trimming, ranks. A climb
  counts per sport family and direction. E-bike rides, virtual and indoor sports are left out.
- **`coach.efforts`,** new, pure: splits, the fastest 1, 5, 10 and 21.1 km (runs), 400, 500 and 1,000 m of climbing, longest and highest.
  Power comes from the present power curve. A run's kilometre faster than the world record is a GPS error and is skipped.
- **`coach.looking-back`,** new: the database side and the answers. After a sync it looks at the new activities, as peak bagging does;
  the history once in the background. A version number, as in `coach.summits`, makes it look again when a rule changes.
- **Same heart rate:** time × (heart rate − resting) ÷ (usual heart rate there − resting). An estimate, and the page says so.
- **Similar activities:** same family, length within 25 %, climbing per km alike, the 12 months before, at least four.
- **Tables** (a migration, all in the athlete's own database, so backups hold them): `places` (climb or route, name, line), `place_efforts`
  (place, activity, start, end, heart rate), `record_exclusions`. `activity_metrics` gets `efforts` and `efforts_checked`. No present row changes.
- **Routes:** `/api/looking-back/activities`, `/places`, `/places/:id`, `/records`, `/years`, and `/api/activities/:id/compare`, asked for apart
  so that the activity page opens as fast as today. Changing: rename or hide a place, leave out a record and bring it back.
- **Pages:** `coach.views.looking-back` with one namespace per tab, and `coach.views.compare`. Look and words as in the prototype, with
  the app's charts and map. Metrics nobody measured show nothing. Three languages, wiki entries for the new numbers.
- **Privacy:** nothing new leaves the machine and nothing goes to Claude, so no costs.

## Order of the build

1. The matcher and the run on real data. 2. Splits, efforts and records. 3. "How it compares" and splits on the activity page: the
user's first look. 4. The four tabs: the second look. S20 and S25 also change the activity page, so whichever is merged first goes in first.

## Tests

| Test | Expected value from |
|---|---|
| Climb and route found again; turn-off, parallel road, way down not | tracks built from a known line, by hand |
| Time on a climb and at a constant speed | distance ÷ speed |
| Splits add up to the activity | its own total time and distance |
| Fastest 5 km in a run with one fast stretch | the stretch's length ÷ speed |
| Rides' records | the present power curve |
| A left-out record gives way to the one before, and comes back | hand-written activities |
| Same heart rate; similar activities at the limits | the formulas above, by hand |
| Looking twice changes nothing; a new version looks again | the tables before and after |
| Year totals | `/api/year` of the same made-up data |
| One athlete never sees another's places; each new route's access | `api_routes_test` |
| An old database opens, its activities unchanged | rows written before the migration |

## Done when

- `echo '{}' | .claude/hooks/test-on-stop.sh --always` passes and `make build` has no warnings.
- The matcher ran on the user's real recordings, and they checked its climbs and routes. No names or places from it get into git.
- 2,000 made-up activities: the history goes through in the background with the app usable, `/compare` answers within 0.3 s.
- The page check runs in three languages and on a phone's width, and the user has had both looks.
- README, user guide, wiki, conventions and architecture have the new pages.

## Out of scope

- Laps (S29). Comparing with other people. Drawing one's own segments. Weather on past activities. Splits for swims: a pool
  recording has no speed second by second. Swims and strength sessions are in the search and the years.

## Execute notes

- Built in full: matcher and efforts, activity page, the four tabs. It ran on the user's real recordings without errors, and the user approved what
  they saw.
- The user, after the first look: the comparison stands at the end of the activity page; climbs and routes get names by
  themselves and can be renamed at any time.
- Names (`naming`, `map-names`) come from OpenStreetMap through Overpass, which already gave the summits their names. It is asked
  for whole 0.25° tiles, but now by itself, for tiles the athlete trains on (against "Privacy" above; the user
  was told). Two places with one name also show their length.
- Two outings are one route if their lengths differ by 3 % at most. Nothing going up faster than 2,200 m an hour is a climb:
  it is a lift. A known climb gets shorter if later outings share only a part of it, and is then named again.
- 2,000 made-up activities: 34 s for the whole history, `/compare` within 0.13 s.
- Reviews (Codex and the `reviewer`, 2026-12-29): fixed are a sport corrected later, pages that kept a half-finished answer, old
  activities after "load history", Overpass answers cut short, a kilometre nobody could have run inside a longer record, ties, a
  climb done three times in one outing, the line of a climb whose last activity goes, a busy database, and the wiki's words on
  climbing records. Left as they are: a route's time runs from the first to the last GPS fix, so waiting for a fix isn't in it; a
  climb of exactly 400 m can miss the record by the smoothing of the height.
- Out of the plan: nothing. Not checked: Safari, a real phone.
