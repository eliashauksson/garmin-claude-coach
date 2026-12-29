# S27 plan: Send a planned route to the watch or bike computer

Approved by user: 2026-12-29 ("Approve, with a test course": both choices as recommended)
Planned by: Opus 5.6, 2026-12-29. Follows S26 (route builder).

## Goal

A route drawn or saved in the app gets the button **Send to device**, with one row each for Garmin and COROS, as a planned workout has it.
One press on Garmin puts the course in Garmin Connect *and* in the queue of the chosen device, which gets it at its next sync. One press on
COROS puts it in the route library of the COROS app, where one more tap sends it to the device.

Asked for by the user (2026-12-29): "lets plan sending routes to watch".

## Choices for the user

1. **How far one press goes on Garmin.** *Recommended:* onto the device. Or only into Garmin Connect, where "Send to device" has to be tapped
   for each course: less to build and less that can break.
2. **One test course in the user's Garmin account.** *Recommended:* before anything else is built, Claude creates one made-up private course
   named "Test, please ignore", queues it for one device, reads it back and deletes it. The plan depends on it (below). The user looks whether
   it arrived. Or: Claude builds first and the user makes the first try.

## Approach

**What was tried and read**
- **Garmin:** the app's connector (garmin_mcp, pinned) has a tool for courses, `upload_course`, but it isn't enough. Garmin's import of a GPX
  answered a made-up track without its heights (every `elevation` null; only parsed, nothing saved), and the connector's code then fills in 0 m.
  Whether Garmin works the heights out itself when the course is saved is unknown; if not, the profile on the watch is flat. It also has no way to queue
  a course for a device, only a workout.
- **COROS:** its official connector has `uploadRouteFile` (GPX, a name, cycling or on foot). It refuses a file it already has, and has no tool to
  change or delete a route. From the library to the watch it takes "Sync with Your Device" in the COROS app; no tool does that.
- **Not known until the test:** that Garmin keeps our heights, and the exact message that queues a course. For a workout the connector
  shows it (`devicemessage/messages`); for a course it should differ only in its type and address.

**Garmin.** A small Python script of our own, `resources/garmin/courses.py`, run in the pinned connector's environment with the login it already has.
It can do exactly four things: list the devices, create a course, delete a course, queue a course for a device. The course itself is made in
Clojure (pure, tested): points with heights and distances, private, with the sport (road, gravel, hiking, trail running). `coach.garmin-courses` is its
only caller, `coach.push` the only one above it. If queueing fails the test, choice 1 falls back to "only into Garmin Connect". If our heights
aren't kept, we stop and talk.

**COROS.** `uploadRouteFile` joins `write-tools`. Road and gravel go as cycling, hiking and trail running as on foot.

**Sending again.** On Garmin the new course is created first, then the one sent before is deleted, so a failure loses nothing. Only courses the app made
itself are ever deleted, by the number Garmin gave them. On COROS the page says that the earlier copy must be removed in the COROS app first.
If the connection breaks while sending, the page says the route may have arrived, and doesn't try again by itself.

**Page.** The button stands beside GPX. An unsaved route is saved first, with the name form that exists. The Garmin row has a choice of device
when there is more than one; the last choice is remembered. Texts in three languages, also on Settings, where it says when something is written.

**Data.** New columns on `routes`: `garmin_course_id`, `garmin_sent_at`, `coros_sent_at`. New routes `GET /api/routes/saved/:id/send` and
`POST /api/routes/saved/:id/send/garmin` and `/coros`. The line is thinned to stay within 3 m of the drawn one, as older devices limit the number of points.

**The promise.** `CLAUDE.md`, `docs/conventions.md`, the README and the user guide say "a workout the athlete sends". That becomes "a workout or
route the athlete sends". Still only `coach.push`, only on a press, never during a sync. README's Privacy table: Garmin and COROS get the routes
you send them, with their start, which is often home.

### Alternatives dropped
- `upload_course` as it is: no safe heights, no queue. A newer garmin_mcp has neither (checked 2026-12-29).
- A FIT file copied over USB: works offline, but needs a cable and differs for each device.

## Tests

| Test | Expected value from |
|---|---|
| The course for Garmin: points, heights, distances | 1° of a meridian = 111.19 km, by hand; the shape from the test course read back |
| Thinning | a line drawn by hand: a bend of 2 m goes, one of 5 m stays; first, last and highest point stay |
| Sport to Garmin's and COROS's type | a table by hand from the connectors' own lists |
| Sending again on Garmin | recorded calls: create, then delete of the old number; a failed create deletes nothing |
| COROS's refusal of a file it has | its answer becomes our message, nothing is marked as sent |
| Refused during a sync, not connected, another athlete's route | as for workouts: a message, or 404 |
| The script refuses any fifth command; `call-write` is limited to `write-tools` | the lists written out in the test |

Each new test is seen to fail once with its rule broken. No test reaches a real account.

## Done when
1. `make lint` 0 warnings, `make test` passes, `make build` without warnings.
2. The page in Chromium with stand-ins for both services, on a computer's and a phone's size, in three languages.
3. The user has sent one route to Garmin and one to COROS, and it shows on the device with its height profile.

## Risks
- **Garmin's addresses are not official** and can change, as for the workouts. Then sending fails with a message; GPX still works.
- **This is the app's second kind of write to a real account.** Hence the four fixed commands, and deleting only what the app made.

## Out of scope
Turn-by-turn directions and warnings before climbs, linking a route to a planned workout, reading courses from Garmin or COROS, renaming or deleting
them there from the app (deleting a route in the app leaves the sent copy).

**Rough time:** about an hour for building and checks in this session, plus the user's two tries.

## Execute notes

Built 2026-12-29 in a cloud session, on `claude/project-thread-mszu9h` (locally `step/s27-send-routes`).

**The test course:** Garmin kept the heights sent with it and counted the distance itself, but took a climb of 0 m as sent, so the app sends its own.
It is deleted again. Queueing couldn't be tried: the login on the user's computer had run out. **The first real try is the user's, in the preview.**

**Different from the plan, and why**
- No `GET …/send`: the saved routes and the services come with the page's first answer, and with each answer after sending.
- The script takes several commands in one run, so one press logs in once.
- Thinning also keeps the heights within 2 m, and the highest and lowest point.
- With several devices nothing is made before the athlete picked one; "Other device" asks again.

**Checked:** in Chromium with stand-ins for both services: saved first, sent, sent again, a choice of device, refused by COROS, from the list; in German at a
phone's size. The rules broken on purpose, each caught.

**Stopped at:** waits for the user's look and one real try to each service; then texts, documents, reviews.

**The user's first try (2026-12-29)** failed before it reached Garmin: starting the script broke on a wrong type for its log file. The tests had
stood in for the start itself. Now one starts the script as a process and one goes from the button to Garmin's library.

**The user's second try, 2026-12-29:** "great it works now. I received it on my watch." The queue message is right. COROS and sending again
weren't tried for real.

**Finish, 2026-12-29:** Codex (10 findings), the `reviewer` (7) and a second look by it at the fixes (6): fixed. The ones that mattered: a
straight, flat stretch ridden there and back got lost when the line was thinned; a device that was gone, or changed in another tab, could send
the route to another one; COROS counted any unknown or empty answer as sent, and ran beside a sync; a lost connection didn't always say that
the route may have arrived. The choice of device and "is this the saved route" are now pure and tested (`coach.route-draft`).

**Stopped at:** ready to merge, waits for the user's yes.
