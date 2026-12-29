# S19 plan: Save an animation as a video

Planned by: Opus 5.6, 2026-12-29
Approved by user: 2026-12-29 ("Build it, hide starts by default")

## Goal
A button **Save video** on the Animations page. It makes an MP4 of the animation and time frame that is on the screen, to download
or, on a phone, to share. The film shows what the page shows: title and dates, the drawing, the counters.

Asked for by the user (2026-12-29): "Approve, video file as next step", on S18's plan.

## Choices for the user
1. **Home, in Place by place:** all routes of a place begin at one spot, often the front door. A switch "Hide the area around the
   starts", on by default, as for the flyover: around each place's start and each route's end, a circle of about 400 m stays empty, with its middle
   moved by a random distance, so that the middle of the gap isn't the door. *Recommended.* Or: show everything.
   The other four animations show no place, so they need nothing.

Taken without asking, easy to change after the look: upright only (720 x 1280), as the animations are drawn upright; the film is as long as
on the page (16 s, Place by place up to 95 s); no sound.

## Approach
**What the trial showed** (`out/s19/trial.mjs`, made-up year, Chromium): the page darkens the map with CSS, which a film doesn't get. The same
look, worked out per pixel on one canvas with the fading and the routes, matches the page by eye. The browser accepts that canvas as a film frame, as
OpenStreetMap allows its tiles to be read (`Access-Control-Allow-Origin: *`). Darkening the whole picture took 67 ms; once per tile is enough.

- **`src/cljs/coach/motion_film.cljs`,** new: a stage of 360 x 640 outside the view, at twice the pixels, on which the existing scenes play. After
  each frame it is put together on one canvas: background, title, drawing, counters, credit. Lines break and shrink as in `coach.canvas-text`.
- **`coach.video/record!`** and `supported?` as they are, and Download and Share from `coach.files`, as in the flyover. Where the browser can't
  save, the page says so. Progress and Cancel; leaving the page cancels. A finished sync doesn't disturb it (`kept-urls`).
- **`motion_canvas`, `motion_map`:** a scene can be moved to second `s` and drawn without `play!`; its counters can be read instead of put on the page.
  Tiles are asked for with `crossOrigin`, darkened once each, and the CSS filter goes, so page and film have one look.
- **Map tiles:** a frame waits until its tiles are there; one that fails is asked for three times, then saving stops with a message. The film is
  shown while it is made and asks for no tiles beyond the picture and the next second, as the tile policy demands. Tiles seen before come from the
  browser's cache. "© OpenStreetMap contributors" stands in every frame.
- **The hidden area** is worked out in the browser, before anything is drawn: pure `motion/hide`, which cuts the lines. The camera, the dots and the
  flights use the moved middle, not the start. The kilometres stay the real ones.
- No new route, table or migration; nothing is uploaded, or sent to Claude, Garmin or COROS. Texts in three languages.

### Alternatives dropped
- Recording the screen while it plays: slow tiles and a slow phone would end up in the film.
- The flyover's rule (200 m of each route): with many routes from one door, their beginnings would form a ring around it.

## Tests
| Test | Expected value from | Broken on purpose |
|---|---|---|
| `hide`: no point within the circle | distance on the sphere, `track/metres-between` | only the first point removed |
| `hide`: a route that passes the area again is cut in two | a hand-written line along a meridian (1° = 111.19 km) | joined across the gap |
| `middle`: how far starts are from their circle's middle | a square's half diagonal and mean distance, over 1,000 starts | the start itself as the middle |
| `dark`: the map's colours | the CSS filter's matrices, by hand for white, black, red | a wrong order |

The same circle each time matters: several films with different ones would give the door away.
`make test` can't reach the drawing and the saving: checked in Chromium, the file with `ffprobe`.

## Done when
1. `make lint` 0 warnings, `make test` passes, `make build` without warnings.
2. All five animations of a made-up year save; `ffprobe` gives their length, 30 frames a second and 720 x 1280. Frames beside the page's look the same.
   Cancel and leaving the page end it. A failing tile gives the message.
3. The user has looked at a film of his own and saved it on his computer, with the time and the size noted.

## Risks
- **Time and size:** a flyover of 25 s took 42 s to save on the user's computer. These drawings are lighter, but Place by place is up to 95 s long and, at
  the same quality, up to 95 MB. Measured first; a lower bitrate if needed.
- **The tile policy** forbids asking for tiles nobody looks at. Making a film that is being watched should be within it; that is our reading,
  not OpenStreetMap's word.

## Out of scope
Saving from the year in review's cards (a past year can be picked as own dates), wide or square films, music, pictures, choosing the length.

## Execute notes
- The empty circles come from a fixed grid of 300 m (`coach.hidden`), not from the starts moved by a random distance: with GPS a few metres apart, starts from one
  door would get several circles, and their overlap would point at it. The start is at least 150 m from the circle's edge, and all routes stay
  out of it, also those that only pass. One limit: a door up to 100 m from the border of two cells can get either circle in films of different time frames.
- The film ends with 1.5 s of its last picture, so 17.7 s for the four and 60 s for Place by place in a made-up year.
- Measured in Chromium with software graphics, the map's tiles from the disk: 6 to 15 s to save a short film (15 MB), 43 s for Place by place (46 MB).
- `motion_map` keeps at most 300 darkened tiles, before 1,500 images: they are pixels in memory now.

- **Final review** (the reviewer and Codex, 2026-12-29), fixed: a tile that failed wasn't asked for again, and the film stopped after 30 s; a film
  ended by another start city began again by itself; the empty areas didn't reach across the 180th meridian; new activities from a sync left
  only the old film to download; a browser without an encoder for this size says so. Missing tests for a second start in a place. The
  guide promised more than 150 m around a start.

**Where it stopped (2026-12-29):** built and tried on made-up data; the user on his own data: "the animations look good". README, user guide and conventions
are written. Reviewed. Still to do: the test from a clean checkout and his approval of the merge.
