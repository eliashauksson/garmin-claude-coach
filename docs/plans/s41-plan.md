# S41 plan: Update a saved route, redo a section, cut a route shorter

Approved by user: 2027-01-01 ("Approve")
Planned by: Opus 5.6, 2027-01-01. Follows S26 (route builder) and S39 (loops).

## Goal

Changing a route the athlete already has, without drawing it again. Chosen by the user on 2027-01-01 from a comparison with other apps.

- **Update.** Whoever opens a saved route and changes it gets **Update route** and **Save as new**. Today saving always makes a second route.
- **Redo a section.** A new map button, **Edit a section**: tap two places on the route and the part between them lights up. **Redo this section**
  lets the athlete tap where it should go instead. The new way shows dashed, with what it adds in distance and climbing, until **Apply** or **Cancel**.
- **Cut.** The same two taps, then **Keep only this section**.

All of it can be undone, as every change can now.

## Choices for the user

1. **A route with a link, when it is updated.** *Recommended:* the link shows the new route, with new pictures, so friends have the current one. Or: the
   link is ended and has to be made again.
2. **One button for redo and cut.** *Recommended:* yes, both start with the same two taps. Or: cut in the menu of a point, **Start here** and **End
   here**, which only works where there is a point.

Decided by Claude, easy to change later: in a round trip the lit part is the one without the start, and **Other side** swaps it. Keeping only a section
of a round trip makes it a one-way route. An updated route keeps its name. Nothing is sent to Garmin or COROS by an update; the send panel says
"Changed since you sent it".

## Approach

**What the trial showed** (real engine and roads; 45 cases on round trips of 12 to 50 km from three Swiss towns, all four sports)

| Share of the route outside the section that changed | Median | Most | Cases over 2 % |
| --- | --- | --- | --- |
| One point added, as today | 3 % | 24 % | 24 of 45 |
| A point at each end of the section, the whole route asked again | 0 % | 21 % | 13 of 45 |

- **Fixing both ends isn't enough.** Even the same points asked again gave another way in 17 of 45 cases, up to 18 %: suggested loops are
  shown without their dead ends, which come back. So the kept parts must be kept as lines, not asked for again.
- **Joining works.** The engine's new piece began and ended exactly at the two marks in all 45 cases (gap 0 m).

**Redo and cut.** `coach.route-section` (new, pure, cljc): the two marks on the line, which points lie between them, the line joined from what is kept and
the new piece. `POST /api/routes/section` takes the draft, its line, the marks and the new points, and asks the engine only for the new piece. The
result is kept like a suggested loop's line is now (`keep-shown!`), so that undo, redo and saving give the same way. Opening a saved route keeps its line
there too. The line the page sends is checked like points are, and limited in length. At most 50 points, as now, the two marks included.

**Update.** `PUT /api/routes/saved/:id` replaces settings, points, line and figures in one transaction. Name, link and the Garmin course number stay, so
that the next send replaces the earlier course as it does today. New column `routes.changed_at`, empty for existing routes. The draft already remembers
which saved route it came from (`:as`); **Clear the route** and picking a suggested loop forget it.

**Unchanged:** what the engine is asked and its profiles, dragging points and the line, what leaves the computer.

## Tests

- Joining and cutting: made-up straight lines on which every length and the points between the marks can be worked out by hand; open routes, round trips,
  marks in either order, the other side, both marks on one leg, straight parts.
- What is kept is the same line, point for point, before and after a redo (compared with the old line).
- Update: one route afterwards, same id, name, link code and course number; another athlete's id is refused; sending isn't called.
- The draft: undo after a redo gives the old points and way; update is only offered for a route that still exists.
- With the real engine, by script, not in the test run: the 45 cases again; outside the section 0 % may change.

## Done when

- `make lint`, `make test` and `make build` pass without warnings, and the script's 45 cases change 0 % outside the section.
- English, German and French; the page looked at on a computer and at a phone's width; README, user guide and `docs/architecture.md`.
- The user has had a look, on a saved route of their own.

## Risks

- The kept lines are in memory, 40 at most. After a restart of the app an unsaved drawing is asked for again and may differ, as suggested loops do today.
- Two taps on a thin line with a finger: the line's hit area is wide already, but no real phone has been tried.

## Out of scope

Opening GPX files, a button for the same way back, areas to avoid, drawing with the finger, earlier versions of a saved route.

## Execute notes

- The button is called **Change a section**. The line is sent along with the marks, in metres, and the server puts a point of its own at each mark.
- The line before a change is kept too, so that undo gives exactly the way that was there. That replaced keeping every opened route, which would have
  stopped the app from looking again for heights it couldn't load.
- The side of a round trip over the start can be kept but not redone: the start would have had to move. The card says so.
- Checked with the real engine (`out/s41/check.clj`): 48 loops from three towns, and in all of them both kept parts are the same point for point, and
  asking again for the new route gives the same way.
- An update removes the link's old pictures at once, and the page then makes new ones. If it can't, the link shows the route without a picture.
- After the two reviews: a way that isn't simply the engine's has a name, `:edit` in the draft, so that it is told from others through the same
  points, found again with other roads, and for a saved route also after a restart (it is read from the saved one). Saving and updating send the
  line the map shows. A route remembers its `changed_at`, so the way before an update no longer passes for the saved one. New pictures only go to
  a link that is still there (`PUT /api/routes/saved/:id/share`). "Sent" counts from the beginning of a send (`coach.push`). A way along paths
  that doesn't reach its mark is joined with a straight line.
