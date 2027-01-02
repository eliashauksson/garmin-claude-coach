# S42 plan: Delete an activity

Planned by: Opus 5.6, 2027-01-01. Approved by the user: 2027-01-01.

## Goal
The athlete can delete an activity from the app, and it stays away. Asked for by the user (2027-01-01), who chose the same day: only in this
app, not in Garmin Connect or COROS.

What the athlete sees:
- At the bottom of an activity's page: **Delete activity**. It asks once, and says that Garmin Connect and COROS keep the activity.
- Afterwards the activity is gone from every list, map, chart, record and total. The planned session it had fulfilled is open again.
- In Settings: **Deleted activities**, shown once there is one, with **Bring back** for each.

## Choices for the user
1. **How long it can be brought back.** *Recommended:* without a limit. It costs little space, and the app has to remember the activity
   anyway, or the next sync would fetch it again.
2. **What the app can't change.** Training readiness, training status, VO2 max and the other values that Garmin works out itself still
   count the activity. *Recommended:* leave them, and say so in the question before deleting.

## Approach
**Tried** (`out/s42/trial.clj`, a made-up source): an activity whose rows are simply deleted is back after the next sync. With its row moved
to a table of its own, and the sync looking there too, it stays away, and moving the row back restores it. One trap: if the same ride
comes from COROS later, it is stored as a new activity, unless that path looks there too.

- **New table `deleted_activities`:** the columns of `activities`, and `deleted_at`. Deleting moves the row there in one transaction. Nearly all
  figures join `activities`, so they leave it out without a change. Recording, laps, feedback, gear and plan link stay, for bringing it back.
- **Sync:** `sync-range!` and `store-source-activity!` skip an activity that is in the table, by id or by a start within `same-ride-s`.
  A later sync never updates or restores it. Sync still writes nothing to Garmin or COROS.
- **Read without `activities`, so changed by hand:** `summits` (`peaks`, `year-data`) leave out visits of a deleted activity. `activity_lines` and
  `place_efforts` go, and are worked out again after bringing it back. A climb that the athlete named or hid stays.
- **Worked out again** after both: the estimated FTP, gear totals, and what is cached per athlete.
- **New namespace `coach.deleted`**, routes `DELETE /api/activities/:id`, `GET /api/deleted-activities` and
  `POST /api/deleted-activities/:id/restore`, guarded like the other changes.
- **Claude** gets no such action: only the athlete deletes.

Risky parts touched: `sync` and a migration (one new table, nothing existing changes).

## Tests
- Sync twice after deleting: it stays away. The same for a COROS ride, for a ride on both, and for the copy that arrives later.
- **Second definition:** after deleting, training load, year, records, gear, peaks and looking back equal those of a database that never
  had the activity. After bringing it back, they equal those from before.
- A test goes through the tables with an `activity_id`, so that a table added later has to be considered.
- Routes: unknown id, a request from elsewhere, another athlete's activity.
- In Chromium on made-up data, phone and computer: delete, sync, bring back.

## Done when
- `echo '{}' | .claude/hooks/test-on-stop.sh` passes, `make build` has no warnings.
- README, `docs/user-guide.html`, `docs/architecture.md` and conventions describe it, interface text in three languages.

## Out of scope
- Deleting in Garmin Connect or COROS, and following what is deleted there.
- Deleting several activities at once.

## Execute notes
- Built on `step/s42-delete-activity`, 2027-01-01, in a cloud session without Codex: Claude wrote the interface text and the guide.
- **Other than planned:** `activity_lines` and `place_efforts` stay, like everything else that belongs to the activity, and are left out by
  `deleted/kept` or the join. After bringing it back `looking-back/update!` looks at it again, for climbs and routes found meanwhile.
- **From the review:** a deleted activity keeps out its copy from the other source only if both are about as long (the shorter one at least
  half the longer, in motion or in all), or deleting a false start would keep out the real ride.
- Of two recordings of one ride on Garmin, one can be deleted: the sync tells those apart by id, not by start.
- Bringing back scores the activity again, as thresholds may have changed meanwhile.
- As after any sync, a heart-rate threshold the app estimates itself isn't worked out again for older scores.
- A climb whose line came from a deleted activity keeps that line.
- **From Codex's review:** the sync takes out what was deleted while it was storing; COROS can't replace a deleted ride's recording; rides from before the
  first FTP estimate are scored again when that one changes; a restored activity gets the default gear. What stays is in `docs/open-questions.md`.
