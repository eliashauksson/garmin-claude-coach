# Plan

The decided architecture. This file changes when the user makes a decision. How the parts work today is in
[docs/architecture.md](docs/architecture.md).

## Decision log

Decisions up to v1.23.1 were made before this workflow and are collected here from the project's earlier documents.
Newest last. A decision that is replaced stays, with a note.

| Date | Decision | Why |
|---|---|---|
| 2026-10-29 | Runs on the athlete's own machine, SQLite, bound to 127.0.0.1 | Health data stays private |
| 2026-10-29 | Clojure backend, ClojureScript + Replicant frontend | One language, `.cljc` shared by both sides |
| 2026-10-29 | Garmin through a local MCP server (Taxuspt/garmin_mcp) behind the `DataSource` protocol | The API is unofficial and can break; the source can be swapped |
| 2026-10-29 | Claude proposes, the athlete accepts or rejects | The athlete stays responsible for the plan |
| 2026-10-29 | Nothing is ever written to Garmin. *Replaced 2026-11-22* | |
| 2026-11 | COROS as a second, activity-only source, through its official MCP server | Rides the watch never saw |
| 2026-11-04 | The app can run on an always-on server, reached through Tailscale | Syncs and works on the phone with the laptop off |
| 2026-11-04 | Readiness, and on 2026-11-05 training load, rebuilt from raw data and fitted to Garmin's | Values for mornings and rides Garmin has none for |
| 2026-11-21 | One app serves all athletes of a server | Memory of a small server |
| 2026-11-22 | The one write: a planned workout, on the athlete's "Send to device" | Workouts on the watch, still nothing automatic |
| 2026-11-22 | Peaks come from a published prominence dataset, no height calculation of our own | Own code was slow and no better |
| 2026-11-23 | Cycle tracking is opt-in and never periodizes by phase | The evidence does not support it (cycle-science.md) |
| 2026-11-25 | Summit positions are moved to the top of Mapterhorn's terrain, at most 150 m | The dataset is often tens of metres off, so climbed peaks were missed |
| 2026-11-26 | Metrics the device never measures are hidden | Empty cards say nothing |
| 2026-12-13 | Development follows `development-workflow.md`: planned and built in separate sessions, its records public without personal data. *The separate sessions replaced 2026-12-23* | Small, reviewed steps |
| 2026-12-13 | M1 is the year in review: a story of full-screen cards for any calendar year, the current one as "so far" | The form athletes know from other apps; one headline number per card reads well on a phone |
| 2026-12-13 | The app computes the year's numbers; Claude writes only a short review from them, on the athlete's request | Numbers must be testable and free; the story works without Claude |
| 2026-12-13 | Only the summary card can be saved as a picture, drawn in the browser, without map tiles | Sharing stays the athlete's own act; nothing is uploaded |
| 2026-12-13 | The server leaves out what a year has no data for; the story shows a card per section present | The rule can be tested, and no card is empty |
| 2026-12-21 | Claude's review of a year is written only when the athlete asks, from rounded numbers and summit names | No cost for a story nobody opens; tracks and activity names stay on the machine |
| 2026-12-21 | Slow is an API answer over 300 ms on the server or a page over 2 s on the phone; only that is made faster | Speed work needs a limit, or it never ends |
| 2026-12-21 | On a server with several athletes, quitting, updating and starting with the computer are the main athlete's; restoring one's own backup is everyone's and waits for all syncs | They restart the app for everybody. It prevents accidents and is no login: whoever is in the tailnet can open every dashboard |
| 2026-12-21 | One rule for sport families (`coach.sport`). An e-bike is a bike in totals and in the plan, never for power, FTP or load from power | Its power is partly the motor's; there were four rules that disagreed |
| 2026-12-22 | The app moves to the newest Claude model of each line by itself, major versions too. It tests the model first, goes back if the API rejects it, and estimates its price from the one before. Settings chooses a line, not a version | Before, every new model needed an app update. A test shows only that the format is right; the athlete reviews every plan anyway |
| 2026-12-23 | A step runs in one session: the user approves the plan, the `executor` subagent builds it, and the `reviewer` subagent, which sees only the plan and the diff, reviews it beside `/code-review` | The plan file already carries everything a builder needs, and a reviewer that has not seen the conversation judges the change with fresh eyes |
| 2026-12-23 | Only a tested aerobic threshold can lead to ADS (no hard sessions), per sport. Until the test, the coach plans one soon and allows one hard session a week. `athlete.md` still overrides this | The assumed value alone made every untested athlete deficient, and the trials with recreational athletes don't support holding them back. Not chosen: keep the rule, or drop the block |
| 2026-12-23 | No run is more than 10% longer than the longest of the last 30 days (at least 5, at most 30 minutes more), for all runners and also for easy runs; races and race simulations are exempt | The largest cohort links injuries to a single long run, not to the weekly change. Not chosen: only for 5K. Long runs build up more slowly |
| 2026-12-23 | Triathlon: swimming, cycling and running all count as the athlete's own sport (duathlon: running and cycling), and the weekly increase is limited per sport. Long ride and long run are never on consecutive days, the long run goes midweek; a short easy run straight off the ride is part of it | A stable total can hide a jump in running, where most injuries happen. Not chosen: both long sessions at the weekend |
| 2026-12-24 | Cyclists: the long ride takes up to 50% of the week but at most 4 hours, or 35% once that is more. Triathletes keep 30-35% for the long ride and the long run each | Riding tires less than running, and with few hours 35% is too short. The 4 hours are a default, so the limit never drops when someone trains more |
| 2026-12-24 | Swimming: the CSS test takes the place of the aerobic threshold test, and ADS in another sport doesn't block hard swims. An untested sport gets one hard session a week, all sports together two | The drift test can't be done in the water, and nothing shows that a gap found on land carries over |
| 2026-12-24 | Triathletes: the long run takes up to 50% of the running time, at most 90 minutes (sprint, Olympic) or 2 hours (half, full), or 30% once that is more. Swimming and cycling may grow by 20 minutes a week even where that is more than 10%, as long as the total grows by 10% at most; running stays at 10% | They run two or three times a week, so 30% would be under an hour; the limit of 10% over the longest run stays. Not chosen: 30% or 40%; the same allowance for running, where most injuries happen |
| 2026-12-24 | Athletes who only swim: the longest swim takes up to 50% of the week, at most 90 minutes, or 35% once that is more | With two swims a week 35% can't be kept. Not chosen: no share at all |
| 2026-12-24 | The rules for new sports stay out of Claude's requests until the app has their sessions and checks, and their evidence is public in `docs/research/` | Rules nobody can use would cost about 3 cents a plan |
| 2026-12-24 | The main sport comes from the athlete document ("Main sport: cycling"), else from the goal race, else it is running; the Athlete page shows it, with no switch in Settings. One main sport at a time; the other sport stays extra training. *Mountain exception below.* | All personal values come from the document. Two sports at once come with triathlon |
| 2026-12-24 | For cyclists, rides on an e-bike don't count towards riding time or the longest ride, but tick off a planned ride. Two long rides in a row warn also when the goal takes several days | The motor does part of the work. Stage races can come later |
| 2026-12-24 | OpenAI's Codex reviews every reviewed step beside the `reviewer` and `/code-review`, on trial for S9 and the next two such steps after S11 (trial over, now permanent: see the later entry of this date). Claude starts it, checks the findings and makes the fixes without asking; the approval before the merge stays | Planner, builder and reviewers were one model. On S9 Codex found two problems the other reviews had missed. It runs behind a fence of its own, as its permission settings fail open. Not chosen: Codex as builder |
| 2026-12-24 | Codex writes everything people read in this project in its own style, including step plans, interface text, records and commit messages. Claude decides the content and checks the facts. | The user compared both styles side by side and preferred Codex’s. Accuracy and a second opinion played no part in the choice. The user ruled out leaving step plans to Claude and limiting Codex to the README and `docs/`. |
| 2026-12-24 | The user made Codex a permanent reviewer alongside `reviewer` and `/code-review`. Claude starts Codex, checks findings and makes fixes. The user still approves before merge. | On S9, 3 of 8 findings held up, 2 unique to Codex. On Codex writer, all 8 from its first review held up, 6 unique. Its second review of Wrong warnings raised two open questions and caught a bug that was fixed. The user rejected extending the trial by two reviewed steps or keeping Codex only as a writer. |
| 2026-12-24 | Mountain plans combine hikes, mountaineering, ski tours and runs. Rides stay extra. | Roughly ⅓ of real weeks complied without runs, 85% with them. |
| 2026-12-24 | Plan, display and check ascent (metres). Pack weight stays text. | Watches record ascent but omit weight. |
| 2026-12-24 | Hikes and tours use total recorded time, short breaks included. | Moving time missed slow climbs (>20% short on roughly half the ski tours). |
| 2026-12-24 | Exempt mountain sessions from mountain checks for 14 days from the goal’s start. | Rejected the following Monday or a new season plan. |
| 2026-12-24 | Athletes without a race, or without a date yet, get real ongoing plans: blocks of 12 weeks without taper or race week. | The app could plan only towards a race. Not chosen: agreeing on a made-up target day; requiring a race |
| 2026-12-24 | The next block starts only when the athlete clicks, offered from three weeks before the end. The weeks left stay as they are. | No cost nobody asked for, and the plan never changes by itself. Not chosen: an automatic draft to review; adding a week every Monday |
| 2026-12-24 | A redraft earlier in a block may change all of its weeks. | After an injury, for example, the old weeks no longer fit |
| 2026-12-24 | A swim counts with its whole recorded time, rests at the wall included. | As for hikes and tours; it is what the watch shows and what the swimmer plans for. Not chosen: moving time only |
| 2026-12-24 | Swims are not sent to devices yet. | COROS takes no swim workouts, Garmin needs the pool's length, and sending was never tried with a real account. A small step of its own later |
| 2026-12-24 | The load of swims stays scored by heart rate, although it reads low in the water. | Scoring by pace against the CSS can be checked only once there are more real swims |
| 2026-12-24 | Swimmers: weekly swim time grows by 10% at most, also after a break, and no swim is more than 15 minutes longer than the longest of the last 30 days. The limit of half a week applies only from three swims a week. The CSS test is exempt from the 15 minutes and from the week's share. | With one or two swims half of the week can't be kept. The test takes about an hour, mostly rest, and a beginner would be warned about the test the plan asks for |
| 2026-12-24 | If this week was never planned, compare next week with the higher main-sport time of the last two full weeks. | A few days tell too little. On real running weeks, two weeks gave the fewest false warnings while still catching jumps after a break. The last full week alone warned too often. The best of four missed every rebound. |
| 2026-12-24 | The user chose two linked sessions in the same half-day for a brick, a ride immediately followed by a run. Each has its own duration, recording and workout to send. Together they count once, hard if either is hard. | A single workout would need a sport per step and two recordings per match. It couldn’t be sent to a device. |
| 2026-12-24 | The user deferred splitting multisport recordings to a small separate step. Until then, record the ride and run as two activities. | No real sample is available for testing. |
| 2026-12-25 | The user chose a fixed Java version per platform from Adoptium’s GitHub releases. Both installers check the download against an embedded checksum. | Users must know if the server supplies an altered file or none at all. This replaces taking the latest Java from Adoptium’s server unchecked. |
| 2026-12-25 | New workflow: Claude writes step plans, records and commit messages. Codex writes the README, guides, research, the texts around pictures and interface text, in one run for each step, and reviews a step once. A change of known behaviour under about 200 lines gets a short plan and two reviews. | Codex used up its limit too fast: plans and records took more than half of what it spent on writing, and the reviews are worth more. This replaces the entry of 2026-12-24 in which the user ruled out leaving step plans to Claude; the user confirmed it with that entry in view. |
| 2026-12-25 | The full smoke test in Chrome runs before every release and in buffer steps. A step or bounded change that alters what the dashboard shows gets only its short page check. | Its first run found six problems, five of them only by clicking and comparing, but it takes about 15 minutes. Not chosen: the full run in every step; only before releases |
| 2026-12-29 | **A smaller workflow,** the one that landmotun got the same day. Two sizes of work, direct or a step. Claude builds a step itself from a plan of about a page. A step gets two reviews, Codex and the `reviewer`; `/simplify` and `/code-review high` run in buffer steps, and `/code-review` still checks direct changes of behaviour. Codex keeps the review at the end and the texts for readers. The user approves plan and merge and looks at what is visible. | Asked for by the user. The rules had grown so long that reading them took a large part of each session, and several reviews overlapped. This replaces the `executor` (2026-12-23) and the bounded change (2026-12-25). The old files are in `git show b8de317:development-workflow.md`. |
| 2026-12-29 | A gap between the thresholds of 10–15% allows one hard session a week in that sport; no Z3–Z5 only above 15% (until now above 10%). From three runs a week on, the long run takes up to half the endurance time, at most 3 hours, or 35% once that is more | The older rules, researched again with a newer model; `docs/research/sport-training.md` |
| 2026-12-29 | Athletes add their own sessions to the plan. The coach never changes them; from the athlete's average day and 30 TSS on it suggests by itself how to change the days around, and nothing changes without a yes | A plan has to survive a ride with a friend, and the athlete keeps the last word |
| 2026-12-29 | A switch says that there is a Claude Max plan with its $100 of API credit a month. While all athletes together spent less than $90 in 31 days, plans use Fable and chats Opus at high effort; after that the token-saving models. A choice made by hand always wins | Better plans at no extra cost. The API tells neither the plan nor the credit left, so the app counts by itself |
| 2026-12-29 | The app names the climbs and routes an athlete repeats after the map, by itself, and asks Overpass for whole map tiles to do so; a name the athlete gives always wins | A list of names is read faster than a list of lengths. Overpass was already used for summit names and learns only the rough area |

## Reasoning

- **Everything is cached locally**, raw JSON included, so a broken connector or a new formula costs no data.
- **Pure code and glue are separate namespaces.** Formulas are tested without a database; lint guards the border.
- **One place talks to Claude**, so cost, limits and delivery (instant or half-price batch) apply to every task.

## Milestones

A milestone is something usable when done, with a "done when" that can be checked. It ends with a buffer step and a
tag (`m1`, `m2`, …). Releases to athletes keep their own `v*` tags.

- **Baseline:** v1.23.1 and the documentation after it, built before this workflow.
- **M1: Year in review.** The athlete's year as a story of cards: totals and sports, map and peaks, fitness and
  records, recovery, plan and coach, a review by Claude, and a summary card saved as a picture. Done when both
  athletes of the server have gone through their own year on the phone. Steps S1 to S8 in
  [IMPLEMENTATION.md](IMPLEMENTATION.md).

## Risks

- Garmin's API is unofficial: it can change or lock a login out. The cache, the `DataSource` border and the sync's error
  kinds limit the damage.
- The licence of the prominence dataset is not stated; its author has to be asked.
- Map tiles, Overpass, Nominatim and Mapterhorn are free services with usage limits.
- Claude's prices and models change. The app follows new models by itself (`coach.models`); `costs/prices` needs an app update.
