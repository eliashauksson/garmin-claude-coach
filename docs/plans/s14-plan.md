# S14 plan: the first interview

Planned by: Opus 5.6, 2026-12-24
Estimated time: building about 25 min, checks about 40 min
Approved by user: 2026-12-24, updated the same day after S13 was merged (changes under Execute notes)
Based on: `main` at 4c9d640, with S12 (mountain plans) and S13 (training without a race day)

## Goal

The coach opens the conversation, uses watch records to guide the questions, drafts an athlete file for review and then offers a season plan.
S14 uses S13 (training without a race day, merged). Release them together.

## Decided

On 2026-12-24 the user chose a Claude chat for onboarding. Ask first about the athlete's goal, experience, available time and preferences,
in that order.

1. Show a fixed opening question immediately, at no cost. Claude takes over with the first answer.
2. Cover one topic per message. Offer 2 to 4 short answers to tap and always allow typing.
3. Ask for age to set the recovery rhythm. Always ask about injuries, pain and illness before drafting the file.
4. Use recorded training to ask for confirmation. For example, “About 3 runs a week lately, is that normal for you?”
5. For a race without a date, specify ongoing training in the file until the athlete sets a date (S13, decision 5).
6. Save nothing until the athlete applies the file. Start the season plan only on a separate click.

## Conventions touched

Code, Claude, Athletes and the API, Interface, and Kept in step by hand (Privacy if the README table changes).

## What was tried

Use the `interview` text and schema in the gitignored `out/s13/trial.clj` and `out/s13/trial2.clj` as models for step 1.
Sonnet led at medium effort. A second model played three fictional athletes.

- A runner with a race, a cyclist without one and a German-speaking runner with an undated race each got every heading after 5 answers.
  Interviews and plans across both trials cost 0.69 USD total.
- Only direct questions revealed the cyclist's sore knee and the third athlete's chest tightness. The latter received instructions to see
  a doctor before hard training, also recorded in the file.
- Both first-trial files produced valid season plans, 18 weeks to the race and a 12-week block.
- Sending the proposal back as the current file let Claude handle “the 5 hours include strength, no Saturdays” by changing just two places.

Chat displays Markdown like `**` literally. Request plain text. Claude never asked for name or age, so explicitly require age.
For the undated race, follow decision 5. The trials ran on the code before S12 and S13. French, a mountain athlete and a new athlete's real data remain untried.

## Steps

1. Add `coach.interview` with instructions, schema, `recorded` and `chat`. Remove the missing-`athlete.md` sentence from
   `athlete-chat/system-intro` and append interview instructions only for interviews. Require plain chat replies without Markdown or lists.
   Extend the chat schema with `suggestions`. `ongoing` and its rules are in the chat's schema and instructions since S13, so the interview only has to write the
   file so that it says which one holds: a race date, or “Ongoing training, no race date” (for a race without a date: until the date is set). Keep `:athlete_chat` for existing model, effort and cost handling.
   Use the English headings Profile, Goal, Constraints, Preferences, Thresholds & zones, Baselines, Overrides & specifics and Proposed macro,
   in that order. Under Profile keep the main sport line in English: `Main sport: running`, `Main sport: cycling` or the mountain sport,
   such as `Main sport: mountaineering` (also ski touring, trekking or hiking). The trial's text knows only the first two. Use the dashboard language elsewhere.
   Keep the offered main sports in one place in `coach.interview`, so that swimming (S15, built at the same time) is one more entry.
2. Build `recorded` from `analysis` and `planner/week-summary`. Include 12 weeks of recent runs, rides and mountain activities, with their time and
   ascent. The main sport isn't known yet, so use the fields for `:cycling` and `:mountain` together, without `easy_pct`. Add today's load,
   threshold heart rate and its source, and cycling power if available. Include resting heart rate and HRV range only with at least 14 of the last 28 nights.
   Omit missing values, activity names, places and tracks. Without a sync return empty data and let Claude ask.
   Leave out the weeks before the app has data: start with the first whole week from the earliest stored activity or night on, and give that date as
   `recorded_since`. The first sync loads four weeks only, and eight empty ones would make Claude think that the athlete has just begun. The instructions say that nothing is
   known about the time before `recorded_since`.
3. Reuse `POST /api/athlete/chat`. Without a file, run the interview. Have the page return its proposal as `draft`, limited to
   `athlete/max-chars`. Apply Claude's edits to that draft without saving it. Once a file exists, ignore `draft` and use the existing chat.
4. Put the first question and its answers into one shared `.cljc` namespace: the page shows them, and the server puts the question before the athlete's first message, after
   `recorded`. Without a file, open Athlete with the question and “A running race”, “A cycling event”, “A mountain tour”,
   “Fitter, without a race”.
   Without a Claude key, link to Settings instead. Keep “Write file” and “Upload file”. Before the first sync, explain that syncing
   will tell the coach more.
5. In or beside `ui/chat-thread`, show suggestions only under the last message. Hide them while Claude replies. Send taps like typed text.
6. Show the whole proposed new file, including any text after character 600. On apply, save its overview without another request.
7. After applying, show “Your file is ready” with “Create season plan” (`POST /api/plan/season`, then Plan › Season).
   Until full history loads, explain that planning just after the first sync would use only four weeks. Offer “Load full history” first.
8. In Today › Getting started, describe the athlete step as a chat with a few questions.
9. Codex updates `README.md` (check Privacy too), `docs/user-guide.html`, `docs/architecture.md`, `docs/conventions.md` if introducing a rule,
   `docs/img/README.md`, `STATUS.md` and `HISTORY.md`. Add `docs/img/onboarding.png` showing a fictional athlete's chat.

## Correctness

For existing files preserve chat behavior and instructions except for the removed sentence. Claude cannot make changes on its own.

## Tests

Deliberately break each test once.

- Verify both routing branches and that an existing file makes the server ignore drafts.
- Confirm edits use the draft and leave it unsaved.
- Check `recorded` for 12 weeks of runs, rides and mountain activities with ascent, only the loaded weeks and `recorded_since` after a first sync, HRV starting at 14 nights, no names and empty output without data.
- In every language, verify the request starts with recorded data and the fixed question.
- Expect suggestions, at most 4.
- Check German and French for every new string (`i18n_test`).

## Done when

- `make lint` passes with 0 warnings. `make test` and `make build` pass.
- Run four live interviews with fictional athletes, two in English and one each in German and French (about 0.60 USD). Make one a mountaineer. Each must produce every file heading
  and a valid season plan. Give one athlete an undated race and require `ongoing` to be true.
- The user completes one interview on a fictional database on port 8090. That server needs the user's own Claude key (a few cents), unlike the other looks.

## Risks

Reloading clears the conversation, as in other chats. Expect about five answers. If phones often lose the chat
during the user's trial, make chat storage a separate step.

The app treats “no hard sessions” like an unspecified limit (`STATUS.md`, Open questions). While awaiting a doctor's response,
only Claude's reading of the file protects the athlete. The athlete still reviews the proposal.

## Out of scope

Reinterviewing existing athletes, main sports beyond running, cycling and mountain sports (swimming comes with S15; whichever step is merged second adds it here), voice, chat storage and medical advice beyond “see a doctor”.

## Execute notes

- **Updated on 2026-12-24 before building,** after S13 was merged. The user chose to build S14 with the plan brought up to date. Changed: what S13 already has (`ongoing`), only the
  loaded weeks in `recorded`, one shared place for the first question and one for the main sports, the key for the user's look. The design is as approved.
- S15 (plans for swimmers) is built at the same time on `step/s15-swimming`, from `main` before S13. It changes the overview's rules in `athlete-chat/system-intro`; S14 changes only the sentence
  about a missing athlete.md there.
- Codex's quota was used up when the plan was updated, so Claude made these changes.
- `recorded_since` is the first stored activity or night. Until Garmin's history is loaded it is not before the days loaded from Garmin: COROS rides can reach back years, and the weeks between would
  look like weeks without running.
- An answer that arrives after a chat was closed is dropped, in both chats. It used to reopen the chat, and in the interview a file saved meanwhile made that more likely.
- If a season plan exists already (the athlete deleted the file and started again), the box after saving links to it. "Create season plan" would replace it without asking.
- "Cancel" in "Write file" closes only the editor, so that an interview under way isn't lost.
- Live interviews: four made-up athletes, all with a complete file and a valid season plan after 5 or 6 answers (1.10 USD with the plans, 0.60 estimated).
- Codex's quota was used up. The user first wanted to wait for it, then decided to go on without: Claude wrote the texts and documents, and Codex doesn't review.
- After the reviews: a load not worked out yet is left out of `recorded` (a history load scores its activities at the very end); the box after saving asks to wait while the history loads; restoring a backup ends an
  open interview or chat; and the interview gets the training principles of every main sport (`claude/unsent-sections` `:any`), as the athlete's own isn't known yet.
- S15 (plans for swimmers) was merged before S14, so S14 took it in: swimming as a main sport, a fifth answer to the first question, the swims in the recorded weeks, and the question about pool length and CSS.
