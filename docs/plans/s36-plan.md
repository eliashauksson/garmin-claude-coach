# S36 plan: Your own menu and Today page

Planned by: Opus 5.6, 2026-12-29. Approved by the user: 2026-12-29. S31 to S35 belong to other branches (strength, stretching, eating).

## Goal
More grows with every step. The athlete decides which pages are in the menu, which are under More and which are hidden, and which cards
Today shows and in what order. Without a change everything looks as it does now, and one button brings that default back.

Asked for by the user (2026-12-29).

What the athlete sees:
- **More** gets "Edit". Each page has a choice of Menu, More or Hidden, and arrows for its place.
- **Today** gets "Edit". Each card has a switch and arrows. The four morning values (sleep, HRV, resting heart rate, Body Battery) are
  cards of their own.
- Two cards are new to Today and off at first: Goal race, and Fitness and form.

## Choices for the user
1. **Fixed places.** Today is always first and More always last. *Recommended:* the app needs a start page and a way back to the
   hidden pages. Settings can't be hidden.
2. **More than three pages in the menu.** A computer shows them all. A phone has room for three between Today and More, so the rest stand
   at the top of More. *Recommended*, over a limit of three everywhere.
3. **One choice for all devices** of an athlete, kept on the server. *Recommended*, over one per device. Each athlete has their own.
4. **What can't be switched off:** the offer of the next training block, the steps of a new install, errors, and the notices about sync and logins.
5. **The look:** as in the clickable draft shown with this plan.

## Approach
- **`src/cljc/coach/layout.cljc`,** new, pure: the ids of the pages and cards in their default order, and `(arrange known saved)`. It
  drops ids that are gone and repeated ones. A page or card that the saved choice doesn't know goes to its default group, after its
  nearest default neighbour before it. So a new page is under More and a new card is on Today for everyone, including those who edited.
- **Stored** as JSON in the athlete's own database: `db/set-state!` under `:layout_pages` and `:layout_cards`, no new table. A part (the menu
  or Today) that was never edited isn't kept and follows later defaults.
- **Route** `/api/layout`, GET and PUT, `guarded` like `/api/lang`, and in the list of `api_routes_test`. Unknown ids are refused.
- **No jump on load:** the browser keeps a copy in localStorage and draws from it, as it does for the language. The server's wins.
- **Menu:** `app.cljs`'s `nav-items` and `more.cljs`'s rows come from one list of pages (title, line, icon, link). A page that is in the
  menu is marked there as active, otherwise More is. Links to a hidden page still work.
- **Today:** `today.cljs` draws the cards in the chosen order. Neighbours among readiness and the four values share a grid, as now.
  A card without data stays away (`ui/has?`), and one that shows only at times (year in review, gear, "How did it go?", cycle) says so in the
  edit list. Metrics the device never measured aren't listed.
- **The new cards** need no new request: the goal race is in `/api/overview`, fitness and form in the training load that Today
  already loads. `race/race-hero` is used as it is; the row of values in `load/section` becomes a function of its own.
- **Moving** is by arrows, not by dragging: it works with a thumb, a mouse and a keyboard.
- **Unchanged:** what the coach knows. A hidden card changes no plan and no calculation. "How did it go?" says in the edit list that its
  answers go to the coach.

**Order of the merges.** Strength, stretching and eating wait on their own branches, and each adds a row to More or a card to Today. S36 merges `main`
in again before it finishes; whichever comes later adds its page to the one list.

## Tests
- `layout_test`: expected orders written by hand from the rules above: nothing saved, a gone id, a repeated id, a new page and a new card
  after an edit, everything hidden. Property: every known id comes out exactly once, whatever was saved.
- API: save and read back, an unknown id and a request from elsewhere refused, two athletes with different choices.
- A test that every page in the list has a route and a title in three languages.
- In Chromium on made-up data, 390 and 1280 px wide, light and dark: edit, reload, reset, a hidden page by its link.

## Done when
- `echo '{}' | .claude/hooks/test-on-stop.sh` passes, `make build` has no warnings.
- An athlete who changed nothing sees the same menu, More and Today as before, except for the two Edit buttons (pictures before and after).
- README, `docs/user-guide.html` and `docs/architecture.md` describe it.

## Out of scope
Another start page than Today, several saved layouts, dragging, editing Trends or the Plan page, more new cards.

## Execute notes
- Built on 2026-12-29: `coach.layout`, `coach.layout-data`, `/api/layout`, `coach.views.arrange`. All tests pass (785); More and Today have the same cards,
  places and sizes as before for an athlete who arranged nothing (compared with `main` in Chromium, 390 and 1280 px).
- The edit lists are pages of their own address (`#/more?edit=1`, `#/?edit=1`), so that "back" and a reload work.
- Fitness and form also shows the ramp rate, as on Trends.
- The look was approved on 2026-12-29. The reviews (Codex 10 findings, the `reviewer` 9) led to: the server's choice is loaded before a tap counts, each
  part is stored on its own, readiness keeps its place among the four values, "← More" goes away on a page in the menu, tests of the route.
- Kept as it is: before there is any health data, the edit list offers the four values, as Today shows them then too (`ui/has?`).
- **Where it stands:** reviewed. Next: merge `main` in (strength, stretching and eating may be there; their pages and
  cards go into `coach.layout`), README, user guide, architecture, new pictures, the review, a clean checkout.
