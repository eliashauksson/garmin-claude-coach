<div align="center">

<img src="installer/icon.png" width="96" alt="">

# Garmin Coach

**A self-hosted training dashboard for your Garmin data, with Claude as your coach.**<br>
TrainingPeaks-style metrics, a season plan with or without a race, a 3D heatmap of everywhere you've been,
and every summit you've ever stood on. It runs on your own machine.

[![Latest release](https://img.shields.io/github/v/release/eliashauksson/garmin-claude-coach?style=flat-square&color=2577d9)](https://github.com/eliashauksson/garmin-claude-coach/releases/latest)
![Windows | Linux](https://img.shields.io/badge/runs%20on-Windows%20%7C%20Linux%20%7C%20your%20server-16181d?style=flat-square)
![Clojure](https://img.shields.io/badge/Clojure-1.12-5881d8?style=flat-square&logo=clojure&logoColor=white)
![Claude](https://img.shields.io/badge/coach-Claude-d97757?style=flat-square&logo=anthropic&logoColor=white)
![Languages](https://img.shields.io/badge/i18n-EN%20%C2%B7%20DE%20%C2%B7%20FR-46c37b?style=flat-square)
[![MIT license](https://img.shields.io/badge/license-MIT-a3aab7?style=flat-square)](LICENSE)

[Features](#features) · [Install](#install) · [User guide](https://eliashauksson.github.io/garmin-claude-coach/user-guide.html) · [Server setup](docs/server.md) · [Development](docs/development.md)

<br>

<img src="docs/img/today.png" width="74%" alt="The Today page: training readiness, sleep, HRV, resting heart rate, Body Battery and today's planned session (made-up data)">&nbsp;
<img src="docs/img/phone.png" width="23%" alt="The same page on a phone">

</div>

## Why

- 🧠 **A coach that thinks, and asks first.** Claude drafts your season, plans your weeks and
  adapts them to how you slept, how you felt and what you actually did. Nothing changes until you
  press *Accept*.
- 🔒 **Your data, on your disk.** Garmin data syncs into a local SQLite database. Sync only reads:
  nothing goes back to Garmin until you press *Send to device*.
- ⚡ **One-line install.** No dev tools, no admin rights. Windows, Linux, or a
  small rented server you open from your phone.

## Features

### 🤖 An AI coach that plans your season

<img src="docs/img/onboarding.png" alt="The first interview: the coach asks what a new runner trains for, their age and experience,
then how much time they have, with answers to tap (made-up data)">

- **It starts with a conversation.** The coach asks about your goal, experience, time, preferences and
  injuries, about five answers in all. It already knows what your watch recorded. Then it writes your athlete
  file for you to check. Nothing is saved until you use it.

<img src="docs/img/plan-season.png" alt="The season plan: 23 weeks of weekly TSS bars from base to taper and race week (made-up data)">

- **Season plan to race day.** Claude lays out base, specific, taper and race week with weekly
  load targets, cutback weeks and test weeks, and explains why.
- **No race? No problem.** Tell the coach that you train without a race date, or
  until one is set. Claude then plans 12 weeks at a time and offers the next 12 three weeks before
  they end. They start only when you click.
- **For runners, cyclists, swimmers, mountain athletes, triathletes and duathletes.** Sessions, rules and checks
  match your main sport. In your athlete information, say *"Main sport: running"*, *"Main sport: cycling"*,
  *"Main sport: swimming"*, *"Main sport: mountaineering"*, *"Main sport: triathlon"* or *"Main sport: duathlon"*.
  Ski touring (including skimo), trekking and hiking count as mountain sports. Trail running counts as running.
  If you omit your main sport, your goal decides.
  A mountain plan counts the full recorded time for hikes and ski tours, including short breaks.
  For runs, it uses your moving time.
- **Swims you can swim from.** Pool and open-water sessions come as sets: metres, pace per 100 m and rests at the
  wall. The paces follow your critical swim speed (CSS). Until you have tested it, you swim by feel and the coach
  plans the test. A swim counts with its rests.
- **Triathlon and duathlon.** Season plans, weeks and revisions cover all your race sports plus gym work.
  Duathletes get no swims. A brick pairs a ride with a run straight off the bike.
- **Always two weeks ahead.** Every Monday the coach plans a new week from your training so far.
  Workouts come with heart-rate, pace or power targets and a block structure.
- **It adapts.** Poor sleep, a niggle, a missed session, *"sick since yesterday"*: the coach
  signals when the plan should change and proposes a re-plan. You accept or reject it.
- **Add your own sessions.** Planning a ride with a friend? The coach plans around it
  and never changes it. Planned and extra time appear separately. Both count toward
  training load once completed. In weeks with coach sessions, sync automatically marks
  unmatched activities as extra. Only adjustment suggestions require a Claude API key.
  You accept or reject each suggestion.
- **Guard rails in code.** Every week is checked against
  [training principles](training-principles.md): load and recovery, intensity distribution,
  hard-session spacing, long-run, long-ride and longest-swim limits, weekly ascent for mountain athletes and heavy leg days
  before key sessions. Anything off shows up as a warning next to the plan.
- **Send to device.** One button puts a planned workout on your Garmin watch or COROS schedule,
  steps and targets included. Swims can't be sent yet.
- **Cost you can see.** Every Claude request is logged with tokens and cost. Background work
  goes through the half-price Batches API, and you pick model and effort per task.
- **Always the newest Claude.** You pick a line (Fable, Opus, Sonnet or Haiku), and the app moves to its newest
  model by itself after a short test. The cost of a brand-new model is an estimate until the next app update.
- **More from Claude Max.** Claude Max includes $100 of API credit a month. Tell the app that you have it, and the coach
  uses better models until $90 are used, then the token-saving ones again.

<img src="docs/img/plan-week.png" alt="A planned week: runs, gym sessions and a hike with heart-rate targets (made-up data)">

Here’s week 6 of a cyclist’s 28-week plan for Sample Granfondo.

<img src="docs/img/plan-cyclist.png" alt="Leg day at the gym and two endurance rides are done. A tempo ride, a recovery
ride, a 200-minute long ride and a short easy run remain. Rides show heart-rate and wattage targets (made-up data)">

Week 6 of a mountaineer’s 27-week plan for the Sample Traverse.

<img src="docs/img/plan-mountain.png" alt="An easy hike (80 min, 600 m ascent) and an easy run are done. Still ahead
are heavy legs in the gym, a hill hike with a 7 kg pack, a recovery walk and a long mountain day
(255 min, 1050 m ascent) (made-up data)">

Week 6 of a swimmer’s 27-week plan for the Sample Lake Crossing, and the sets of one of its swims.

<img src="docs/img/plan-swimmer.png" alt="A technique swim (1500 m), a threshold swim (2200 m) and a gym session are done.
An aerobic swim (2200 m) and a long swim (2600 m) remain, each with minutes, metres and pace per 100 m (made-up data)">

<img src="docs/img/swim-session.png" alt="A threshold swim as sets: 200 m warm-up, 4 × 50 m, 8 × 200 m at 1:49 to 1:53 per 100 m
with 45 s rest, 200 m cool-down (made-up data)">

Week 9 of an 18-week plan for the Sample Lake Triathlon (Olympic distance).

<img src="docs/img/plan-triathlete.png" alt="A threshold swim (1900 m), an easy ride, a long run, an aerobic
swim (1900 m) and an easy run are done. A short gym session and an easy run with strides remain before Sunday’s
brick. A 140-minute long ride with race-effort blocks leads straight into a 20-minute easy run (made-up data)">

Week 10 of 12 for a gravel cyclist without a race.

<img src="docs/img/plan-ongoing.png" alt="Season plan without a race: 12 bars of weekly TSS, lighter every fourth week, a line
of the training done and the button Plan the next 12 weeks (made-up data)">

### 💚 Know if you're ready, every morning

- Training readiness, sleep, overnight HRV, resting heart rate and Body Battery on one page, each
  with its history a tap away.
- When Garmin doesn't give a readiness score, the app **rebuilds it from the raw data**: six
  factors, fitted to your own Garmin scores.
- A morning check that turns it into one line: *"Ready for quality work today"* or
  *"move the run to the evening"*.

### 🧩 As little or as much as you want

<img src="docs/img/arrange.png" alt="Edit the menu: Plan, Trends, Peaks and Gear are in the menu, the other pages under More, and each page has arrows and the choice Menu, More or Hidden (made-up data)">

- **Your own menu.** Under **More › Edit** you choose which pages are in the menu, which are under More and which are
  hidden, and in what order.
- **Your own Today page.** **Edit** on Today switches each card on or off and moves it up or down. You can also add your
  goal race and your fitness and form.
- The choice holds on all your devices, and one button brings the default back. A hidden card changes nothing in your plan.

### 📈 The numbers serious athletes want

<img src="docs/img/trends.png" alt="Trends: fitness (CTL), fatigue (ATL) and form (TSB) over 180 days (made-up data)">

- **Fitness, fatigue and form** (CTL / ATL / TSB), ramp rate and a form forecast to the end of your plan.
- **TSS, NP and IF** for every activity: power where you have it, heart rate or pace where you don't.
- **Power curve, eFTP and cycling VO₂ max** from your rides.
- **Training load the Garmin way.** A peak-EPOC model fitted to Garmin's own numbers, so rides
  Garmin never saw (from a COROS bike computer) still count.
- Race predictions, endurance score and recovery trends, with every metric explained in the app.

### ⏱️ How does this one compare?

<img src="docs/img/looking-back.png" alt="One climb under Looking back: best and last time, climbing rate, all 21 times as dots over
three years, and two days chosen to compare (made-up data)">

- **At the end of every activity**: your best efforts in it, how it ranks on a route or climb you have done before, and your
  pace and heart rate against similar activities. Splits per kilometre and per climb open in the charts and on the map.
- **Your intervals, lap by lap.** The laps from your watch show how even the fast ones were, and how they compare with the
  last times you did the same session.
- **Your climbs and routes, found by themselves.** Do one three times and it gets its own page: every time, two days
  side by side, and your times at the same heart rate. The app names it after the map, such as the pass or place at the top or
  the village at the start. You can rename or hide it at any time.
- **Records** for distances, climbs and cycling power, with how each improved. A false one can be left out.
- **Find any old activity** by name, your own notes, sport, date, distance or climbing, and compare this year with
  earlier ones. It's all under More › Looking back.

### 📖 A wiki that shows its reasoning

<img src="docs/img/wiki.png" alt="The wiki page How a training is built: a threshold session as blocks (warm-up, 5 × 6 minutes with short
recoveries, cool-down) with its targets, and four mornings with what the app suggests, from Train as planned to Rest (made-up data)">

- **Every number in depth**: how it's calculated or what Garmin says about it, what moves it, where it misleads and
  how the coach uses it. The key formulas come with a worked example.
- **How a training is built**: one runner's plan from the goal to 16 weeks, one week, one session, and what a bad
  night changes in the morning.
- **The training principles, a page for each sport**: running, cycling, mountain sports, swimming, triathlon and
  duathlon, after the basics they share. Labels show how well a rule is supported: strong evidence, some evidence,
  coaching practice or the app's own default. Rules without a label come from the book behind the method.
- **Research findings at the end of each page**, with links to the studies. It's all under More › Wiki, in three languages.

### 🗺️ Everywhere you've been, in 3D

<img src="docs/img/map-3d.jpg" alt="A 3D satellite view of the Dolomites with activity tracks and bagged summits (made-up data)">

- A **heatmap of every GPS activity**, filtered by time and sport, in five colour schemes.
- **Real 3D terrain** you can tilt and fly through, on satellite, topo or street maps
  (OpenStreetMap, Esri, Tracestrack, OpenTopoMap, CyclOSM, swisstopo and more).
- **Flyover** takes you along any GPS track over 3D satellite terrain. A 10 km run
  takes about 18 seconds, a very long activity at most about 50 seconds.
  Save a silent MP4 on your device. Your browser uploads no video and fetches
  only satellite images from Esri and terrain from Mapterhorn for the area flown over.

  <img src="docs/img/flyover.jpg" alt="Three moments of a flyover video of a mountain run: the climb, the highest point and the whole route (made-up data)">

- Zoom all the way out and the map becomes a **globe floating in the real night sky**: stars,
  the Milky Way, the sun and the moon where they are right now.

<img src="docs/img/globe.jpg" alt="The satellite globe in space with the sun, stars and the Milky Way">

### 🧭 Plan your next ride, hike or run

<img src="docs/img/route.jpg" alt="The route builder: a 35 km gravel round trip with its surfaces, climbing, time and height profile (made-up route)">

- Tap anywhere worldwide under **Routes** on the **Map** tab. Follow real roads and paths, mixing in straight
  lines where there’s no path. Or choose length and direction for up to three suggested round trips.
- **Where no path leads,** on a hike or trail run, the app can look for the easiest line over the terrain. It takes paths
  as far as they help, then avoids steep ground, lakes, glaciers and Swiss wildlife rest zones unless you allow them.
  Off until you switch it on. Such a line is a suggestion from map data, so check it yourself before you go.
- Explore new places on a loop that favours roads and paths off your heatmap, or fit in as many peaks as the
  distance allows. When you draw your own route, you can favour new roads and paths and add nearby peaks one at
  a time, each shown on the map before you accept it. Show or hide the peaks while you plan.
- Choose traffic levels for road cycling, gravel content for gravel, signed trails for hiking or mostly trails
  for trail running. In any sport, avoid climbs or seek them for as much up and down as possible.
- Reroute just one section and preview how the distance and climbing change, or keep only that section
  for a shorter one-way trip. Update a saved route so everyone with its link sees the changes, or save
  a separate copy.
- Explore 3D, satellite and swisstopo maps. See distance, climbing, surfaces, elevation profile and estimated
  time. General estimates become personal once you’ve recorded 5 activities
  longer than 3 km in that sport within the past year.
- **Share a route:** send a link via WhatsApp or another app. Friends see the map and height profile and download
  the GPX file in their browser without an account. No app or Tailscale needed. Links require
  [server sharing](docs/server.md#12-links-to-planned-routes-optional). Stop sharing anytime. For Strava and Komoot,
  the app saves the GPX file and opens their upload page.

### ⛰️ Peak bagging for the whole planet

<img src="docs/img/peaks.png" alt="The Peaks page: 14 peaks bagged, highest Piz Boè 3152 m (made-up data)">

- **11.9 million summits**: every peak on Earth with at least 30 m prominence, from the
  Kirmse / de Ferranti world prominence dataset.
- Your GPS tracks are checked automatically: pass within 75 m of a top and it's **bagged**,
  shown in crimson on the map. The Peaks page opens with a map of all the peaks you've bagged. In downloaded areas the summits are moved to the top of the 3D terrain.
- Names from swisstopo and OpenStreetMap. Every summit with at least 30 m of prominence counts.

### 🎉 Your year in review

<img src="docs/img/year.jpg" alt="Four cards of the year in review: hours and distance, the GPS tracks as a drawing, peak fitness, and the year as one picture (made-up data)">

- Your calendar year as a **full-screen story** to tap through: hours, distance and climb, your sports, biggest
  month and weekday, biggest days and longest streaks, for any year with activities.
- **Your GPS tracks as a drawing**, coloured by sport, and the **summits** you reached: how many, which for the
  first time, the highest and the most visited.
- **What the training did**: your peak fitness and hardest week, your FTP and best cycling power, your VO₂ max with
  Garmin's race predictions, and how much of your time was in the easy heart-rate zones.
- **How you recovered**: your average sleep and steps, your resting heart rate and HRV with their lowest and highest
  months. And **how the plan went**: sessions done, skipped and missed, your average RPE and the coach's adjustments.
- **A short review by Claude**, when you ask for it: what stood out, what the training did and one thing to build on.
- **The year as one picture** to save or share, with or without your GPS tracks. It's made in your browser and
  uploaded nowhere.
- Totals, peak fitness, best power, sleep and resting heart rate with their change from the same dates of the year
  before. It's on the More tab, and on Today in December and January.

### 🎬 Your routes in motion

<img src="docs/img/animations.jpg" alt="Four animations: every route in one circle, the routes as a stack by date, the year's distance as a line across the globe, and the routes of a place on the map (made-up data)">

- **Five animations** of any time frame: this year, the last 12 months, everything or your own dates. They're under
  More › Animations, and the year in review has all five for its year.
- **Tangle** draws every route in one circle, **Month by month** gives each month its own small drawing, and
  **Layers** stacks your routes by date.
- **One way** lays all your kilometres end to end across the globe, from the large city nearest to most of your starts,
  or one you pick. You see the countries and cities you'd have passed.
- **Place by place** starts all routes of your most frequent place at once, on the map. The camera pulls back as they
  grow, then flies to the next place.
- **Save video** makes an upright MP4 (720 × 1280) of any of them, in your browser and without uploading it. In Place by
  place, the areas around your starts and finishes stay empty until you switch that off.

### 🏋️ Strength training with moving figures

- **More › Strength & mobility** shows your goal for the week, such as 1 of 2 strength sessions and 2 of 3 stretching
  routines, and what comes next. **Strength** gives you two sessions, A and B. Until your goal, only repetitions and weight change. Your week
  plan shows when each is due.
- **Choose a starting point.** Claude builds a program around your sport, goal, equipment and wishes. Or use the app's
  suggestion without Claude. Nothing counts until you accept.
- **Make it yours.** Add, swap or remove exercises, set weights or mark exercises as always in. You can also tell Claude
  what to change in your own words.
- **Explore 25 exercises.** Turn each moving figure to see how to move, with the main muscles in red and the helping ones
  in orange. Read what to do, what to feel and which mistakes are common. Tap a mistake to see it.
- **Log on your phone** after each set with a rest timer or all at once afterwards. For offline logging, open the page
  before losing your connection. The app uses your log to calculate your next weight and show your progress.
- **Short of time?** The short version keeps the first two exercises with all their sets. What you leave out keeps its
  weight.
- **In the gym**, the app shows warm-up sets for the first heavy exercise and sounds when a rest is over. Swap or skip an
  exercise only for today; your program stays as it is.
- Exercises aren't sent to Garmin or COROS.

### 🧘 Stretching

<img src="docs/img/stretching.png" alt="Three phone screens: the routine Legs with its five stretches, the half-kneeling hip flexor stretch as a figure with how to do it and what to feel, and the guided routine counting down (made-up data)">

- **Short routines in your week.** With each weekly plan, the coach suggests about four: three in the evening
  (about 15 minutes) and one in the morning (about 7), or two to three in weeks with two strength sessions. You accept, move or skip each one.
- **Every stretch is shown** by a moving figure you can turn, with what it stretches in colour, how to do it, what you should feel, common
  mistakes and an easier version. A guided mode counts the seconds and sounds when you change sides, so you needn't
  watch the phone. Choose 5 to 20 seconds to change, or a short version with one round.
- **Made for your sport**, and yours to change: add or remove stretches, always include one, or mark where you feel
  stiff. The page links the studies and says where a choice rests on coaching practice alone.
- Routines add no training load and are never marked as missed. They aren't sent to your watch. No physiotherapist
  has checked them.

### 🔧 Gear

<img src="docs/img/gear.png" alt="The Gear page: bikes, shoes and skis with their parts and jobs, each with a bar up to the end of its range and a dotted line where the checks start (made-up data)">

- Track bikes, shoes and anything else in **More › Gear**. Count skis, backpacks or heart rate straps
  in km, hours or days. Add parts and jobs to any item.
- New rides count for your default bike, new runs and hikes for your default shoes. You can choose
  other gear for any activity.
- Adjust the check ranges for chains (3000 to 5000 km), shoes (600 to 800 km), waxing (300 to 400 km)
  and tyre sealant (90 to 180 days). Everything else starts with a counter alone.
- Wear shifts future ranges for similar use, especially the same model. Parts get a range after
  first wearing out. Distance ignores weather, dirt, weight and power.
- Your list stays in the app. No reading or writing Garmin or COROS gear lists, sharing with Claude
  or phone notifications.

### 🍽️ Eating

- Switch on the eating suggestions in **Settings**, and **Today** says how much to eat for the day's training: a normal
  day, a bit more or a lot more. **More › Eating** shows today and the next six days, with example meals and what to eat
  during a session. Meals follow the time of your training, a label says how much carbohydrate each one has, and
  **Another idea** swaps one you don't like.
- They fit how you eat (everything, mostly plants, fish, vegetarian, vegan, lower carb or keto) and leave out what you
  avoid, such as gluten or lactose. Tell the coach under **Athlete**.
- **Fuel and drink:** a session of about 1.5 hours or more (rides from 2 hours) gets a plan on its page: what to eat before,
  how much to eat and drink each hour, what to pack, and what to do afterwards. From two weeks before your goal race there is one
  for the race too, with the two days before. A triathlon gets one for each part.
- **Tell the coach what you like** to eat and drink, in a short chat, and your plans are packed with that. After a long session,
  tap what you had and how your stomach was: what went well comes first next time, what went badly drops out.
- **Recipes:** 36 simple ones, of which 8 (keto) to 28 (everything) fit how you eat. Under each meal, one is weighed for your day's training, for one to six people.
  Mark it as a favourite or as not for you, or browse and search them all under **More › Wiki › Recipes**. You can switch them off.
- A **sweat test** with your own scale makes the amount to drink fit you.
- See the nutrients your way of eating makes easier to miss, the foods that bring them, and the few
  supplements that research supports for your training of the next seven days, each with its source.
- You don't log your meals. There is no calorie target and no weight goal, and you can hide the grams.
- This is general advice from [research](docs/research/eating.md), not medical advice. Food values: Swiss Food Composition Database.

### And also

- 🚴 **COROS rides** merged in next to your Garmin activities, deduplicated.
- 🗑️ **Delete an activity** from the app, such as a false start. It stays away after the next sync, Garmin Connect and
  COROS keep it, and Settings brings it back.
- 📱 **Installable on your phone** as a web app, over [Tailscale](https://tailscale.com) from your own server.
- 👥 **Several athletes on one server**, each with their own data, logins and dashboard.
- 🌍 **English, German and French** (Swiss style), including everything Claude writes.
- 💾 **Daily backups** and one-click restore.
- 📝 **An athlete document** about you, your goals and your race that you edit by chatting with Claude.

## Install

The installer fetches everything the app needs into one folder, adds a **Garmin Coach** shortcut
and starts it.

**Windows:** download `install-windows.cmd` from the
[latest release](https://github.com/eliashauksson/garmin-claude-coach/releases/latest) and
double-click it (if Windows says it protected your PC: **More info › Run anyway**). Or press Win+R
and paste:
```
powershell -ExecutionPolicy Bypass -c "irm https://raw.githubusercontent.com/eliashauksson/garmin-claude-coach/main/installer/install.ps1 | iex"
```

**Linux:** open a terminal and paste:
```sh
curl -fsSL https://raw.githubusercontent.com/eliashauksson/garmin-claude-coach/main/installer/install.sh | bash
```

The first time you open it, a **guided setup** takes you through everything, one step at a time: your watch, a
[Claude API key](https://platform.claude.com/) for the coach, you and your goal, strength, stretching, eating, your training plan,
your bikes and shoes, and your Today page. At the end it shows what else the app can do. You can leave any step for later, and
**Today** keeps a short list of what is still open. Your last 18 weeks load first, so that the plan can start from them; older
years follow by themselves.

<img src="docs/img/setup.png" alt="The guided setup at the strength step: a list of all steps on the left, what you can train with to tap,
and two suggested sessions with figures that show each exercise (made-up data)">

New to all this? The [step-by-step user guide](https://eliashauksson.github.io/garmin-claude-coach/user-guide.html) covers installing, costs and
backups. Day-to-day use, file locations and fixes for common problems are in
[docs/troubleshooting.md](docs/troubleshooting.md).

### 📱 On your phone, always on

Run it on a small always-on server (a rented one for roughly €5–10 a month, or a Raspberry Pi) and it syncs every two hours
whether your laptop is on or not. One script sets everything up. The app is never on the open
internet: [Tailscale](https://tailscale.com) gives your own devices a private HTTPS address you can
add to your home screen.

**First time? Follow the [server guide](docs/server.md)** from the start: you need a server, a way to
log in to it and a free Tailscale account. Once you are logged in **on the server** (not on your own
computer), this is the setup command. It asks for your time zone.
```sh
curl -fsSL https://raw.githubusercontent.com/eliashauksson/garmin-claude-coach/main/installer/server-setup.sh | sudo bash
```
The guide also covers more athletes on one server.

## Privacy

| Goes out | Why |
|---|---|
| Garmin Connect / COROS | reading your data, and sending a workout or a whole planned route (start and finish included, so often your home) only when you press *Send* |
| Everyone with a link you made | until you stop sharing: that route's name, sport, map, height profile, start (often home), finish, figures and GPX file. No athlete names, times or activities. OpenFreeMap and Mapterhorn receive viewers' map requests |
| Claude API | the coach: training summaries, what you write in a chat, your athlete document and plans, including names you give your own sessions, your strength program, its goal and equipment, what you lifted and your requests to build or change the program; in a chat, while the eating suggestions are on, also those, with how you eat, what you avoid and your plans for long sessions, what you ate in long sessions and how your stomach was (the weekly plan gets these last two as well); for a year's review, when you ask for one, the year's numbers and the names of the summits you reached. Once a day also a look at the list of Claude models and, when there is a new one or the API rejects one, a made-up test request: no personal data |
| Map tile servers (including OpenFreeMap) | the map area you look at or fly over, including views in the route builder, and the places of your recorded tracks in the animation Place by place (OpenStreetMap) |
| GitHub | one download of the routing program BRouter on your first route |
| brouter.de | which 5° square of roads you need. The app requests its download size first and downloads the square only after you approve that size |
| GitHub, Overpass, Nominatim | the peak dataset blocks, summit names and place search. To name the climbs and routes you repeat, Overpass is also asked, by itself, for the names of places on whole map tiles of about 20 × 28 km; it learns roughly which area you train in, never your tracks |
| GitHub, by the installed app only | whether there is a newer version |
| OpenFreeMap, asked by the app itself | only if you allow parts without a path: the map tiles (about 2 km wide) around those parts |
| swisstopo | only if you allow parts without a path and avoid wildlife rest zones: the areas in Switzerland (about 7 km wide) around those parts |
| Mapterhorn | the elevation tiles of downloaded peak squares, to put summits on the top of the terrain, and terrain for the map area you look at in 3D or fly over, plus elevation tiles roughly 7 km wide crossed by straight route segments, those around parts without a path if you allow such parts, and elevation tiles for the area around the start when you ask for a loop that avoids or seeks climbs |

Your GPS tracks, health data and plans **never leave your machine** except as summaries sent to
Claude. Only link holders and the service you choose with *Send* receive your planned route.
Claude never gets it.
The app listens only on `127.0.0.1`. Enabling server sharing makes only linked route pages
public through Tailscale.

## Built with

[Clojure](https://clojure.org) 1.12 (reitit, ring, next.jdbc, malli) · [SQLite](https://sqlite.org) ·
[ClojureScript](https://clojurescript.org) with shadow-cljs and [Replicant](https://github.com/cjohansen/replicant) ·
[ECharts](https://echarts.apache.org) · [Leaflet](https://leafletjs.com) · [MapLibre GL](https://maplibre.org) · [Mediabunny](https://mediabunny.dev) ·
[anthropic-java](https://github.com/anthropics/anthropic-sdk-java) · [garmin_mcp](https://github.com/Taxuspt/garmin_mcp) ·
COROS's official MCP server · the Garmin FIT SDK

To hack on it: `npm install && npm run release && make run`. See
[docs/development.md](docs/development.md) for the commands, how the data and planning work, and
how to make a release.

## Credits

Summits from Andrew Kirmse and Jonathan de Ferranti's world prominence dataset; names from
[swisstopo](https://www.swisstopo.admin.ch) swissNAMES3D and [OpenStreetMap](https://www.openstreetmap.org)
contributors. Routing by [BRouter](https://github.com/abrensch/brouter) (MIT), roads © OpenStreetMap contributors,
wildlife rest zones from the Swiss Federal Office for the Environment,
map by [OpenFreeMap](https://openfreemap.org) and [OpenMapTiles](https://openmaptiles.org).
Terrain by [Mapterhorn](https://mapterhorn.com), satellite imagery by Esri, stars from the
Yale Bright Star Catalogue, Milky Way by ESO/S. Brunier. Garmin and COROS are trademarks of their
owners; this project is not affiliated with either.

## License

The code is [MIT](LICENSE). Map tiles, the summit dataset and place names keep their own licences
and terms.
