# Known limits

What is accepted as it is, each with its reason. Moved out of `STATUS.md` on 2026-12-29; older texts that say "`STATUS.md`, Known limits" mean this file.

- Single multisport recordings (bricks or races) count as Other, outside sport totals. Both brick sessions appear missed.
- Bricks take that day’s first run after any ride, risking mismatches after bike commutes or skipped brick runs.
- Most triathlon trials were small and mainly involved trained men. Duathlon evidence is scarce.
- Swims count with their whole recorded time, so talking at the wall counts too unless the watch is paused. COROS includes pauses as well.
- Wrist heart rate reads low in the water, so the load of swims comes out too low, lowering triathlon totals. Scoring by pace waits for more real swims.
- Most evidence behind the swimming rules comes from young, trained swimmers (`docs/research/sport-training.md`).
- The eating suggestions rest on studies read only as summaries, mostly with young, trained men; the limits between days are partly the app's own choice (`docs/research/eating.md`). Gluten-free and lactose-free foods take the values of their usual kind. The fuel and drink plans know the weather only as cool, mild or hot, guess the parts of a triathlon by fixed shares, and count typical packs (a gel 25 g, a bar 35 g) unless the athlete names their own. Foods an athlete leaves out beyond the fixed list are shown on the page, not taken out of the meals or the recipes.
- The recipes' amounts are calculated, and nobody has cooked them all. Cooking times and spices are the same for every amount. A plate can miss its carbohydrate by up to 25 g and its protein by up to 10 g; nutrients are those of the raw food.
- Swims can't be sent to a device: COROS takes no swim workouts, and Garmin needs the pool's length.
- Recorded flat walks count as mountain time. Long breaks count unless the watch is paused. COROS includes pauses too.
  Recorded runs without measured or planned ascent count as flat. Mountaineering and trekking rules rely on coaching practice
  without training trials.
- Rides without a power meter are scored with the one threshold heart rate the app knows (Garmin's comes from running), so a cyclist's load can come out
  a little low.
- When the main sport changes while a batch request is on its way, its week is checked with the new sport's thresholds.
- Peaks: an elevation tile that fails to decode fails its whole square on every retry.
- A Garmin login lasts about 180 days, an estimate: Garmin does not say when it ends.
- Speed: the first `/api/peaks/squares` after the app starts takes about 1.2 s on the server; only the Peaks page's
  download map waits for it. Keeping the counts in the database would need a migration.
- Speed: a very long activity takes up to about 0.4 s to answer on the server (usual ones 20 to 30 ms): its whole
  stream is sent, and thinning it would change the charts.
- The parser for Garmin's menstrual calendar has not seen a real response.
- The French texts were not read by a native speaker, and the wiki's German and French ones neither.
- The German and French city names of the animation One way were not read by a native speaker either.
- One way's pins stand up on the globe, so they hide behind the line where it runs due north or south.
- The borders on One way's globe are Natural Earth's, which show who controls an area, not who claims it.
- Place by place: starts on both sides of the 180th meridian are framed as if they were a world apart.
- A film of Place by place hides where in its 300 m cell a start is, not the cell. A door up to 100 m from a cell's border can get either circle in
  films of different time frames; both together narrow it down to a strip of about 200 x 400 m.
- Saving an animation as a video was tried in Chrome on a computer; a phone, Safari and Firefox were not.
- The animations ran smoothly in Chromium at a phone's size, on a computer. A real phone may be slower: `motion/max-layers` limits Layers;
  Place by place with 2,500 routes in one place drops to about 10 frames a second for moments.
- The wiki's research findings rest on `docs/research/sport-training.md`: most papers were read only as abstracts, and most trials are small, with young, trained men. The pages say so.
- One map of a dictionary can hold about 4,500 texts: then the jar build fails ("Method code too large"), while the app runs from source and the tests pass. So the dictionaries are split by area, and `i18n-test` stops at 3,700 per part.
- `wiki-test` compares figures, labels and links with the source line, not the meaning, and a wrong figure that stands elsewhere on the same line passes. A new or changed rule is read beside its source.
- Route builder: tried in Chromium only, with made-up rides: no real phone, Safari, Windows or small server (the engine needs about 320 MB while routes
  are drawn). Climbing and time were not compared with real rides.
- Sending a route was tried once for real, to one Garmin watch. Sending the same one again (the earlier course is deleted) and COROS were tried with
  stand-ins only. How a course gets into a device's queue isn't documented by Garmin: if they change it, the course is still in Garmin Connect.
- Shared routes: Strava and Komoot offer other apps no way to add a route, so the GPX file has to be uploaded there by hand. A link works only while the
  server runs, and restoring a backup brings back links ended since.
- Route builder: in deep valleys only some directions give a round trip. A surface OpenStreetMap doesn't name is assumed from the kind of way,
  and shown so. A straight line isn't checked for cliffs, water or private ground, and its time counts it as natural ground, a guess.
- Route builder, parts without a path: a suggestion from map data. It knows no crevasses, rockfall, snow, avalanches, fences or steps of rock narrower than
  a square of 10 m. Trees and bushes are only as good as OpenStreetMap. Swiss wildlife rest zones are avoided all year, also those that apply in
  winter only (their dates are shown); other countries' zones aren't known. The search reaches 6 km from a point and 120 map tiles.
  High glacier peaks (Eiger, Jungfrau, Mönch) got no line in the check, even with everything allowed. A search typically took 1 to 3 s on a fast
  connection, up to 20 s where none was found.
- Route builder, "New places": of a very dense heatmap only the 300 km of known ways nearest to the straight lines between the points are avoided.
  A gravel loop of 40 km from a start with very many tracks took 27 to 50 s for all directions, the first ones earlier. A way beside a known road, within 40 m, counts as known.
- Route builder, "Peaks": a good choice of summits, not always the best. A summit without a mapped way within 75 m is left out.
  Only the square of the start is checked for downloaded summits: beyond it a loop finds those that are there. "Add the nearest peak" tries one summit
  after the other for 20 s at most. With thousands of summits in reach (road loops of hundreds of km) a loop can take many seconds.
- Route builder, "Avoid climbs" and "Seek climbs": good loops, not the best there are. The terrain is read every 0.9 % of the length (20 km: 230 m), so a
  narrow gorge is missed on long loops. In a valley up to a quarter of a flat loop may be the same way back. "Seek climbs" may choose steeper and
  rougher ways than "Normal". Together with "New places" only the ways between the points are chosen so, not the points (each try takes seconds).
- Route builder, "Change a section": on a round trip, the side over the start can be kept but not redone in one go. Where the route passes a
  place twice, a mark takes the first time. The kept rest stays the line it was until the route is changed in another way (a point moved, other
  settings) or, for a route that isn't saved, the app is started again or many more sections are tried
  (200, or some 25 on a route of 300 km): then the engine is asked for all of it. A saved route keeps its
  line also when roads are downloaded again; on newer roads it is planned once something of it is changed.
- Route builder: a route across the date line (180° longitude, some islands of Fiji) is measured the wrong way round the earth.
- Restoring a backup needs a browser that sends `Sec-Fetch-Site` (Safari from 16.4, 2023): only such a page gets the token.
- The 3D map was checked without terrain tiles and with software graphics; how the snapped summits sit on the terrain was not.
- The year's best cycling power was compared with the activities on made-up data only: no stored ride has power, so the card
  doesn't show. Compare it with Trends' power curve once one does.
- A new Claude model's cost is an estimate from the price of the one before it until an app update brings the real price. If it
  is dearer, costs and spending limits read too low until then.
- The test of a new model shows that it answers in the app's format, not that its plans are as good.
- Owner-only permissions need a POSIX file system. On Windows the data folder keeps what the user's profile gives it.
- Flyover: saving needs a browser with a video encoder (WebCodecs, over HTTPS or on localhost); Firefox on Android has none. It was
  tried in Chrome and Firefox on Linux, not in Safari or on a phone.
- Flyover: Esri's terms for static maps allow personal use with the credit and don't mention videos. Selling one isn't covered.
- Own sessions: the load of one ahead is an estimate from minutes and effort (easy 0.65, moderate 0.78, hard 0.90 of the
  threshold, S25). A ski or "other" session counts in the load only once recorded, and in no limit on the week's time. A long own
  ride or hike isn't treated as a long key session by the plan checks.
- An activity on a day with a planned session of its sport counts as that session, until the athlete says "It was extra".
- If a request for a new suggestion fails, an older one it replaced (say, for pain) is gone. Its signal stays on the Plan page and
  goes along when the athlete asks again; a note has to be typed again.
- An extra activity that is synced later than the day after it starts no suggestion by itself.
