# Pictures

All pictures here appear in `README.md`. The guided setup's gallery has its own small ones (720 × 450) in
`resources/public/img/features/`, under the same rules; they ship with the app. `docs/user-guide.html` also uses `year.jpg` and `animations.jpg`. The repository is public.
**Never use real athlete data.**
Extend the made-up data to show each new visible feature. If the README shows that view, retake it with the feature
visible. Otherwise add a picture with alt text to the README and list it below. Retake any other picture whose contents
change. Finish in the same step, before its merge.

- **Size:** 1600 × 1000; `phone.png` is 780 × 1688 (a 390 × 844 phone at twice the density). PNG with a reduced palette
  for pages, JPEG for maps and dark gradients. Aim for under 200 KB.
- **Data:** a script fills an empty database (`COACH_DATA_DIR` and `COACH_SHARED_DIR` point at new folders) through
  `coach.db`. Start the app on it without logins, sync or an API key, on a free port. The athlete is Robin Example, who
  trains in the Dolomites for the Example City Marathon: tours on public paths (routes by brouter.de, data © OpenStreetMap
  contributors), heart rate, nights and plan from a script. For `plan-cyclist.png`, use a second made-up athlete,
  Kim Example, a road cyclist with a power meter. Write the season plan and the week by hand.
  For `plan-mountain.png`, use a third fictional athlete, Noa Example, a mountaineer. For `plan-ongoing.png`, use a fourth,
  Lou Example, a gravel cyclist without a race. For `plan-swimmer.png` and `swim-session.png`, use a fifth, Sasha Example,
  who trains for a lake crossing. For `plan-triathlete.png`, use a sixth, Charlie Example, a triathlete training for the
  Sample Lake Triathlon. Scroll to week 9 so Sunday’s brick is visible.
  For `onboarding.png`, use Alex Example, a runner
  with twelve weeks of training and no athlete file. The coach's replies come from a live interview and are played back, so taking the
  picture sends nothing.
- **Taking them:** Playwright with Chromium, after `make build`. Scripts and databases stay in `out/<step>/`. 1440 × 900 at
  a density of 1.11 gives the size above. Hide the notices about the missing logins. The 3D map and the globe need the
  graphics chip (`--headless=new --use-angle=gl-egl`); without it they take minutes.

| Picture | Shows | Taken |
|---|---|---|
| `setup.png` | The guided setup at the strength step, with the first steps done | 2026-12-31 |
| `onboarding.png` | The first interview, after two answers | 2026-12-24 |
| `today.png`, `phone.png` | Today, on a desktop and a phone | 2026-12-24 |
| `plan-season.png`, `plan-week.png` | Plan: the season and one week | 2026-12-24 |
| `plan-cyclist.png` | Plan for a road cyclist, week 6 | 2026-12-24 |
| `plan-mountain.png` | Week 6 of a mountaineer's plan with ascent per session | 2026-12-24 |
| `plan-ongoing.png` | Season plan without a race, week 10 of 12, with the offer of the next 12 weeks | 2026-12-24 |
| `plan-swimmer.png` | Week 6 of a swimmer's plan with metres and pace per session | 2026-12-24 |
| `swim-session.png` | A threshold swim as sets, with metres, pace per 100 m and rests | 2026-12-24 |
| `plan-triathlete.png` | Week 9 of a triathlete’s plan with Sunday’s ride and brick run | 2026-12-25 |
| `wiki.png` | The wiki: "How a training is built", from the session to the mornings | 2026-12-25 |
| `trends.png` | Trends: fitness, fatigue and form | 2026-12-24 |
| `peaks.png`, `map-3d.jpg`, `globe.jpg` | the Peaks page, the 3D map and the globe | 2026-12-24 |
| `arrange.png` | Edit the menu: four pages in the menu, the rest under More, one hidden | 2026-12-29 |
| `gear.png` | Gear: two bikes, trail shoes and touring skis with their parts and jobs | 2026-12-29 |
| `looking-back.png` | Looking back: every time on one climb, two days side by side | 2026-12-29 |
| `flyover.jpg` | three moments of a flyover in portrait: the climb, the highest point, the whole route | S20 |
| `animations.jpg` | four animations of a year at phone size, side by side: Tangle, Layers, One way, Place by place | S18 |
| `year.jpg` | four cards of the year in review at phone size, side by side: totals, tracks, fitness, summary | S8 |
| `route.jpg` | The route builder: a gravel round trip drawn by hand near Belp, made-up points, roads © OpenStreetMap | 2026-12-29 |
| `stretching.png` | Three phone screens: a stretching routine, one stretch and the guided routine | 2026-12-30 |
