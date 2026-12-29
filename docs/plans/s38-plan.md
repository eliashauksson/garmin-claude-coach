**Draft, not approved.**

# S38 plan: Share a planned route

Planned by: Opus 5.6, 2026-12-29. Follows S26 (route builder) and S27 (send to device). S37 belongs to strength and stretching.

## Goal
A route drawn or saved in the app gets the button **Share**. It opens the phone's own share sheet, so the route goes to WhatsApp, Signal, mail or any
other app installed there. The app needs no connection to any of them.

Asked for by the user (2026-12-29): "when I created a route, I want to be able to share it on different apps. WhatsApp, for example."

What the athlete sees: Share opens a small panel with the route's picture (map, name, distance, climbing, surfaces, height profile) and two choices:
- **Share picture:** the share sheet opens; pick the app and the person.
- **GPX file:** what the other person needs to ride or run it on their own device.

## Choices for the user
1. **What arrives in the chat.** *Recommended:* a picture, plus the GPX file as a second choice. Nothing is put online, and it uses what the app already has.
   Or: a link that shows the route on a map in the browser. It is nicer to receive, but needs a public web page that must keep working for as long as
   the links should. As the app's server can only be reached privately (Tailscale), the route would have to be inside the link itself: about 2,000
   characters for 35 km (an estimate, not measured). It could follow later as its own step.
2. **Start and finish.** *Recommended:* shown as they are, with one line in the panel saying that the start is often home. Cutting off the ends would make the
   GPX useless for a friend who starts there too.

## Approach
**What was read**
- Chrome and other Chromium browsers let a website share only files on a fixed list. Pictures, videos and PDFs are on it, **GPX isn't**
  (`share_service_impl.cc` in Chromium, read 2026-12-29). So on an Android phone the GPX can't go straight into WhatsApp: the app saves it, says
  so, and the athlete attaches it in WhatsApp as a document. Other browsers are asked first, and share it if they can.
- Whether an app keeps a text sent along with a picture is up to that app. So the name and all figures are in the picture itself.
- The share sheet needs HTTPS or localhost, which the server has. Where a browser has none, as often on Linux, the button saves the picture.

**Build**
- `coach.route-picture`, new: a canvas of 1080 × 1350 with the map as the page shows it, the line, name, figures and height profile, and the sources
  the maps must name. It takes the map's picture as the flyover does (S20) and shares code with it and the year's picture where that is simple.
- `coach.files/share!` and `can-share?` do the sharing, as for the year's picture. The file is made when the panel opens, as Safari only
  shares right after a tap.
- The panel stands where "Send to device" opens, for the route on the map. A saved route is opened first. The GPX button moves into it.
- No new route in the API, no table, no library, nothing stored. Interface texts in three languages.

**Privacy.** Nothing leaves by itself: the browser gives the file to the app the athlete picks. README's Privacy section gets one sentence.

## Tests
- What the picture says (name, km, climbing, surfaces, sources): expected texts written by hand, in three languages.
- The GPX goes to the share sheet only where the browser takes it, otherwise it is saved: with stand-ins for each kind of browser.
- Closing the share sheet saves nothing; a route changed while the panel is open makes a new picture.
- In Chromium on made-up routes, 390 and 1280 px, light and dark, long names, map tiles missing.

## Done when
1. The hook's lint and tests pass, `make build` has no warnings.
2. The user has shared one picture to WhatsApp from their phone.

## Out of scope
A public link, posting to an app directly without the share sheet, sharing finished activities, importing a GPX that somebody sent.
