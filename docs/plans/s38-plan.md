# S38 plan: Share a planned route as a web page

Approved by the user: 2026-12-30 ("Let's do the one on the server": choice 1 as recommended).
Planned by: Opus 5.6, 2026-12-29, rewritten 2026-12-30 after the user chose a web page. Follows S26 (route builder) and S27 (send to device). S37 belongs to
strength and stretching.

## Goal
A route drawn or saved in the app gets the button **Share**. It makes a link and opens the phone's share sheet, so the link goes to WhatsApp or any other app
there. Whoever taps it sees the route in the browser, without an account or an app, and can download the GPX file.

Asked for by the user: "share it on different apps. WhatsApp, for example" (2026-12-29); "a web page so that they can click on it … but also include the GPX file" and
"can I send it to Garmin, Strava or Komoot?" (2026-12-30).

What they see:
- **The friend:** a page with the map, name, sport, distance, climbing, surfaces and height profile, and the button "Download GPX". WhatsApp shows a
  small picture of the route above the link.
- **The athlete:** a Share panel with "Share link", "Copy link", "Stop sharing", and a line that everybody with the link sees the start, often home.
- **For the athlete's own apps,** in the same panel: Garmin and COROS send directly, as today. Strava and Komoot save the GPX and open their import page.

## Choices for the user
1. **Where the page lives.**
   - *Recommended: on the user's own server, with a short link.* WhatsApp can show the route's picture, and "Stop sharing" really ends it. One
     separate door of the server becomes reachable from the internet, for shared routes only; today nothing is. It needs a Tailscale setting and a command, once.
     Works only for athletes with a server, and while it runs. The address shows the server's Tailscale name.
   - *Or: on a free public page at GitHub, with the route inside the link.* The server stays closed, and it works without one. But the link is long (about
     1,600 to 1,800 characters for a 70 km route, measured), WhatsApp shows no picture of the route, and a link can't be taken back.
2. **Strava and Komoot** (nothing to choose, a limit): neither offers other apps an official way to add a route. The Komoot connectors that exist go through
   unofficial addresses, which break easily, so the app doesn't use them.

## Approach (own server)
**What was tried and read**
- Link length, measured on two made-up routes on real roads (2026-12-30): road, 71 km, 1,580 characters when the line stays within 10 m; trail, 66 km, 1,774.
- Tailscale's *Funnel* makes one port public, on 443, 8443 or 10000, on every Tailscale plan; it is still a beta. The dashboard stays on 443, private. A port is either
  private or public, so the shared routes get 8443. **Not tried:** both at once on the user's server, and a link with `:8443` in WhatsApp. This is the first thing
  to do, with a made-up route, before the rest is built.
- WhatsApp's preview needs a title, a description and a picture under 600 KB in the page's head.
- Chrome refuses to share GPX files from a website, one more reason for the link.

**The public door.** A second listener in the app, on 127.0.0.1 with its own port, off until it is set up. It knows only `GET /r/<code>`, its picture and its GPX, and
the page's own script, style and fonts; everything else is 404. The code has 128 random bits. It never touches the dashboard's routes,
the token or other tables, sets no cookies, limits requests, and asks search engines to stay away. `api.security` stays as it is.

**Data.** Table `shared_routes`: code, route, what the page shows (a copy, so later edits don't change a link silently), the picture, when. A database migration.
"Stop sharing" deletes the row. Deleting the route stops its link too. Links last until then.

**The page.** A small build of its own with MapLibre, the height profile and the texts in English, German and French by the browser's language. The map
tiles come from OpenFreeMap, which so sees the friend's request. The preview picture is made in the athlete's browser when they share, as for the year's picture.

**Setup.** `installer/server-setup.sh` gets an option for it, `docs/server.md` a section with the setting, the command and how to close it again. It isn't on by default.

**Privacy.** README and `CLAUDE.md` say that the app listens only on 127.0.0.1 and that tracks never leave: both are made exact, and the Privacy table gets a row.

**Strava and Komoot.** The button saves the GPX and opens the import page in a new tab, with one line on what to do there.

## Tests
- The public listener: every address of the dashboard gives 404 there (from the list of all routes), as do a wrong code, a stopped one and every method but GET.
- The page holds only the fields listed by hand here: no athlete's name, no other route, no point of a recorded activity.
- Another athlete's route can't be shared or stopped. An edited route keeps its old link's content.
- The GPX from the page equals the one from the app. Names with `<`, `&` and quotes are escaped.
- In Chromium on made-up routes: the panel, the page at 390 and 1280 px, light and dark, three languages, map tiles missing.

## Done when
1. The hook's lint and tests pass, `make build` has no warnings.
2. The user sent one link through WhatsApp, and it opened on a phone without Tailscale, with its picture and the GPX.

## Out of scope
Comments or likes, following somebody live, sharing finished activities, a list of all shared routes for friends, importing a GPX that somebody sent, sending to Strava or Komoot
without the import page.

## Execute notes

Built 2026-12-30 in a cloud session, on `claude/project-thread-8dsfx4` (locally `step/s38-share-routes`). The user's computer was off, so the trial on the
server, planned first, comes after building.

**Different from the plan, and why**
- `shared_routes` holds only the code, the route's id and the picture: a saved route never changes but for its name, so there is nothing to copy. The name isn't
  on the picture, so renaming leaves nothing old behind.
- The link is made by its own press ("Create link"), then shared with a second one: nothing is public by accident, and Safari only shares right after a tap.
- The map's look and the height profile moved out of the route builder (`route-style`, `route-chart`), so that the public page stays small.
- `sharing.edn` in the app folder switches it on, for all athletes of a server.

**Checked:** 824 tests; in Chromium on a made-up route: link, copy, GPX and Strava's page from the panel, the friend's page at 390 and 1280 px, light and dark, English and
German. Four rules broken on purpose, each caught.

**Changed after a look at the user's server (2026-12-30):** the public port is 10000. 8443 is the private address of the first extra athlete (`installer/add-athlete.sh`),
so Funnel there would have replaced or opened that dashboard. 10000 is the only other port Funnel has; some company or guest networks may block it.

**Faster page (2026-12-30, the user found the first link slow):** the page's files went out unpacked (1.8 MB, now 0.5 MB gzipped), were asked for one after the other,
and the map box stayed empty meanwhile. Now they are asked for at once, a sketch of the route stands there until the map covers it, and the hills' shading comes last.
Measured on a line of 4 Mbit/s and 60 ms: map after 2.6 s, 6.0 s before.

**The map at once (2026-12-30, the user: "the background map still has a long time to load"):** with the link the page also stores a square picture of the map (`backdrop`,
some 150 KB, 1200 × 1200, light; dark by a CSS filter). It lies exactly below the live map and stays until that is complete or touched. On 4 Mbit/s it is there after
about 1 s, the live map after 3.4 s.

**Seen by the user (2026-12-30):** the page on their server, first from their laptop, then on the phone on mobile data without Tailscale: "its rather quick". The trial runs
as a service of its own there and has to go before the release (it holds the port).

**Reviews:** the `reviewer` found 7 points, Codex 10 (2 of them the same); all fixed or written down. The ones that mattered: a link made while "Stop sharing" ran could
come back (the page now knows that one is under way, also with the panel closed); without `sharing.edn` the pages stayed open until a restart (closed at once now);
a route straight to the north had no sketch; `COACH_SHARE=0` switched sharing on; "Send to device" couldn't be reached while the panel was open (it is in the panel now).
Kept and written down in the server guide: a restored backup brings back links stopped since. In Codex's texts two facts were put right (links don't expire; the README had
lost Strava and Komoot).

**Stopped at:** the last full check, then the user's yes for the merge. Open: whether WhatsApp shows the picture.
