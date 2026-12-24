# Pictures

What `README.md` and `docs/user-guide.html` show. They are retaken in the step that changes what they show, **always from
made-up data, never an athlete's**: the repository is public.

- **Size:** 1600 × 1000; `phone.png` is 780 × 1688 (a 390 × 844 phone at twice the density). PNG with a reduced palette
  for pages, JPEG for maps and dark gradients. Aim for under 200 KB.
- **Data:** a script fills an empty database (`COACH_DATA_DIR` and `COACH_SHARED_DIR` point at new folders) through
  `coach.db`. Start the app on it without logins, sync or an API key, on a free port. The athlete is Robin Example, who
  trains in the Dolomites for the Example City Marathon: tours on public paths (routes by brouter.de, data © OpenStreetMap
  contributors), heart rate, nights and plan from a script.
- **Taking them:** Playwright with Chromium, after `make build`. Scripts and databases stay in `out/<step>/`. 1440 × 900 at
  a density of 1.11 gives the size above. Hide the notices about the missing logins. The 3D map and the globe need the
  graphics chip (`--headless=new --use-angle=gl-egl`); without it they take minutes.

| Picture | Shows | Taken |
|---|---|---|
| `today.png`, `phone.png` | Today, on a desktop and a phone | 2026-12-24 |
| `plan-season.png`, `plan-week.png` | Plan: the season and one week | 2026-12-24 |
| `trends.png` | Trends: fitness, fatigue and form | 2026-12-24 |
| `peaks.png`, `map-3d.jpg`, `globe.jpg` | the Peaks page, the 3D map and the globe | 2026-12-24 |
| `year.jpg` | four cards of the year in review at phone size, side by side: totals, tracks, fitness, summary | S8 |
