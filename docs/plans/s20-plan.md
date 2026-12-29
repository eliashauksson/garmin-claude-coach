# S20 plan: Flyover of an activity

Planned by: Opus 5.6, 2026-12-29
Approved by user: 2026-12-29 ("Approve, hide start and finish")

## Goal
A button **Flyover** on the page of every activity with a GPS track. It opens a full-screen 3D view: the camera comes down to
the start, follows the route over the satellite map while the line grows, and at the end rises until the whole route is in
view. Over it stand the activity's name and date, distance, height, metres climbed, and a height profile that fills up.
**Save video** makes an MP4 of it, to download or, on a phone, to share.

Asked for by the user (2026-12-29): "The user can generate a video of an activity, similar to the one strava and komoot do."

## Choices for the user
1. **Start and finish:** a switch "Hide the first and last 200 m", on by default, as a shared video else shows where the
   athlete lives. *Recommended.* Or: show everything.
2. **Shape:** upright (720 x 1280, for stories) and wide (1280 x 720), chosen before saving; upright first. *Recommended.*
3. **Look:** as in the sample film. Satellite only, no other map.

## Approach
**What the trial showed** (`out/s20/`, made-up route of 10 km, Chromium without a graphics card): the app's own MapLibre 3D
map, satellite and terrain give a picture close to Strava's. Made frame by frame, each one waits until its map tiles are
there, so no frame has holes. 360 frames gave a 15 s H.264 film with none late and no error. A frame took about 1.4 s with
software graphics and four runs side by side. How fast a real graphics card or a phone is, is **not known**.

- **Everything in the browser.** The route is not uploaded. The map servers (Esri, Mapterhorn) see the area flown over, as on
  the Map tab in 3D. The README's Privacy table gets the words "or fly over".
- **`src/cljc/coach/flyover.cljc`,** new, pure: `(route stream hide-m)` → cleaned points with distance, height and climb;
  `(seconds km)` → the film's length; `(at route s)` → for a second of the film the camera (centre, height, zoom, tilt,
  direction), the distance done and the numbers. The camera follows a smoothed route, so switchbacks don't shake it. It moves
  by distance, so breaks take no time. Length: 20 s, plus 0.5 s for each km, at most 60 s.
- **`src/cljs/coach/flyover_map.cljs`,** new: draws second `s` on MapLibre and the texts on a canvas above it. Playing and
  saving use the same function, so the film is what was seen. `coach.heat` lends its map loader and the tile addresses.
- **`src/cljs/coach/video.cljs`,** new, **shared with S19** (saving the animations): it takes a canvas, a length and a function
  that draws second `s`, and returns the file, with progress and cancel. It knows nothing of maps. The animations of S18 are
  already drawn from a time `s`, so S19 only has to call it. S18's branch is not touched; whichever step is merged second
  adapts.
- **MP4 writing:** the browser's own encoder (WebCodecs) with the library `mediabunny` (MPL-2.0, 0.8 MB, from our own server,
  loaded at the first save like MapLibre). H.264, else VP9. Browsers with an encoder: Chrome 94, Safari 16.4, Firefox 130 on a
  computer. Without one the flyover still plays, and the page says that this browser can't save it. WebCodecs needs HTTPS or
  localhost: both ways the app is used have it.
- **Credits** for Esri and Mapterhorn stand in every frame. Esri's page on static maps allows personal use with credit and
  doesn't name videos; komoot's video tool uses the same imagery. Selling a film is not covered. This goes into known limits.
- **Reduced motion:** the view opens on the finished route and plays only when asked.
- Page `#/activities/:id/flyover`, from the existing answer with `streams=true`: no new route, table or migration, nothing
  sent to Claude, Garmin or COROS. Texts in three languages. Heart rate is left out of the film.

### Alternatives dropped
- Recording the screen while it plays (`MediaRecorder`): simpler, but slow tiles and a slow phone end up in the film.
- Making the film on the server: needs a browser and ffmpeg there, and the small server has no graphics card.

## Tests
| Test | Expected value from | Broken on purpose |
|---|---|---|
| `route`: distance along a meridian | 1° = 111.19 km (6,371 · π/180, by hand) | no cosine, on a parallel at 60° |
| `route`: 200 m hidden at each end | length minus 400 m; a route under 1 km hides a fifth at each end | only the start cut |
| `route`: missing heights, GPS gaps, a pause | a hand-written stream: gaps filled in a straight line, the pause adds nothing | samples dropped |
| `seconds` | 10 km 25 s; 200 km 60 s (by hand) | the limit left out |
| `at`: start, end, never backwards | 0 and the full length; rising in between | easing without its end |
| `at`: direction | due east 90° on a line east; from 350° to 10° it turns 20°, not 340° | plain subtraction |
| `at`: a zigzag of 30 m | direction stays within 10° of the line's | no smoothing |

`make test` can't reach the drawing and the saving: checked in Chromium, the file with `ffprobe` (length, size, frames).

## Done when
1. `make lint` 0 warnings, `make test` passes, `make build` without warnings.
2. With made-up data: a mountain run, a ride of 100 km and a flat run each play and save in both shapes; `ffprobe` gives the
   planned length and frame count. Cancel leaves nothing running.
3. The user has watched a flyover of an activity of his own and saved it on his computer and his phone, with the time noted.

## Risks
- **Saving is slow on a phone:** then 24 instead of 30 frames a second. Measured at the user's look.
- **The camera behind a ridge** in narrow valleys: raised where the terrain hides the marker, if it shows in the trials.
- **Tile use:** a 10 km film loaded about 200 to 320 satellite tiles in each quarter; a long ride far more. Zoom goes out
  with the length.

## Out of scope
Music, photos, summit names on the way, heart rate, flyovers of planned routes, several activities in one film, saving the
animations of S18 (S19).

## Execute notes
- The map is always as large as the film (720 x 1280 or 1280 x 720) and its picture is copied to the film's canvas, which the page
  shows scaled. So there is one drawing for playing and saving, and a phone needs only one map.
- `at` gives the width of the ground in the picture instead of a zoom. The marker's distance and climbing are shares of the
  activity's own totals, so the film ends on the numbers of the activity's page, though its ends are hidden.
- After saving, the page offers Download and Share as buttons: Safari opens the share sheet only straight from a tap.
- `coach.vendor`, `coach.files` and `coach.canvas-text` were taken out of `heat` and `views/year/summary`, unchanged but for the
  loader, which now asks again after a failure.
- Tested in Chromium on made-up data: the file (H.264, 30 frames a second), cancelling, leaving the page while saving, a track that is
  too short, no heights, a phone's size, German. Each of 12 rules of `coach.flyover` was broken once and caught.

- Saving on the user's computer (Intel Iris Xe): a 25 s upright film in 42 s in Chrome 159 and 54 s in Firefox 162, without page errors.

- **After the user's look (2026-12-29):** "Make it a bit more immersive: Zoom in a bit more, have it go faster. And also show highlights,
  like fastest speed, highest altitude (not always, but if sensible)". So this holds instead of the figures above:
  - Length 14 s and 0.3 s for each km, 45 s at most, and 1.5 s for each highlight (10 km: 17 s, before 25 s). The picture is as wide as 2.5 s of
    flight, before 6 s: 1.9 km instead of 3.2 km for a run of 10 km. The camera is tilted by 65 degrees, before 60.
  - Highlights: the flight slows to about half around them, a label shows, and again over the whole route at the end. Fastest: a ride's or
    ski tour's best 5 s, a run's best minute (the windows of "Peak values" on the activity's page), if a quarter faster than the
    average. Highest: 100 m between bottom and top and 50 m above the start. One in the hidden 200 m is left out, not replaced.
  - Closer up, ridges hid the route: `clear-view` tries 160 places against the terrain and lets the camera look down more steeply there, with room below its sight, so that
    the route just done stays visible.

- **The user on the second look (2026-12-29):** "Yes the flyover looks good".
- **Final review:** Codex (10 findings) and the `reviewer` (8 and gaps in the tests), both on ff5f050; all held up and are fixed:
  - A sync that ended while a film was being saved threw it away. The flyover's activity now stays (`kept-urls` in `app.cljs`).
  - A tile that failed counted as there, so a film could have holes. Such tiles are asked for again, three times a frame; then saving
    fails with its message.
  - 200 m are hidden on short routes too, before only a fifth of the route. With less than 100 m left there is no film until the
    switch is off.
  - Playing again after saving starts at the beginning, and Download stays. Choosing the shape that is chosen already does nothing.
  - The screen's wake lock when the library doesn't load, cancelling while the map is loading, browsers without a codec, an activity
    without a name, an old error that stayed.
  - Highlights: a few speeds between gaps are no fastest stretch, a summit within 5 m of the fix before counts. Routes over the
    180th meridian.
- Codex wrote the README and guide texts and went over the interface texts ("Portrait", "Landscape").
- Checked in Chromium on made-up data after the fixes: a sync while saving, tiles that fail once and for good, playing after saving, the
  same shape twice, no codec.

**Where it stopped (2026-12-29):** the test from a clean checkout, then the user's approval of the merge. Phones and Safari are untested.
