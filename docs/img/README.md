# Pictures

What `README.md` and `docs/user-guide.html` show. They are retaken in the step that changes what they show, **always from
made-up data, never an athlete's**: the repository is public.

- **Size:** 1600 × 1000; `phone.png` is 780 × 1688 (a 390 × 844 phone at twice the density). PNG with a reduced palette
  for pages, JPEG for maps and dark gradients. Aim for under 200 KB.
- **Data:** a script fills an empty database (`COACH_DATA_DIR` and `COACH_SHARED_DIR` point at new folders) through
  `coach.db`. Start the app on it without logins, sync or an API key, on a free port.
- **Taking them:** Playwright with Chromium, after `make build`. Scripts and databases stay in `out/<step>/`.

| Picture | Shows | Taken |
|---|---|---|
| `today.png`, `phone.png` | Today, on a desktop and a phone | before the workflow |
| `plan-season.png`, `plan-week.png` | Plan: the season and one week | before the workflow |
| `trends.png` | Trends: fitness, fatigue and form | before the workflow |
| `peaks.png`, `map-3d.jpg`, `globe.jpg` | the Peaks page, the 3D map and the globe | before the workflow |
| `year.jpg` | four cards of the year in review at phone size, side by side: totals, tracks, fitness, summary | S8 |
