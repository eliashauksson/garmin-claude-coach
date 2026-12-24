# S13 plan: training without a race day

Planned by: Opus 5.6, 2026-12-24
Estimated time: building about 25 min, checks about 40 min
Approved by user: 2026-12-24
Based on: `main` at 7b6cc4b, with the mountain plans (S12)

## Goal

Today `season-plan/race-date!` throws an error if the athlete file gives no race date. Give athletes without a race or still waiting for a date
a 12-week season plan. Offer the next block with three weeks left. One click starts it. S14 (the first interview) builds on S13. Ship both together.

## Decided (user, 2026-12-24)

1. Provide ongoing planning. The user ruled out requiring a race or agreeing on a fictional target date.
2. Wait for the athlete to click. The user rejected automatic drafts for review and adding a week every Monday. Weekly extensions would cost
   money each week and change the season plan without the athlete's acceptance.

### Decisions in this plan

3. Count the current week as week 1 of 12. Allow only Transition, Base and Specific. Exclude Taper and Race week.
4. A race date always takes precedence over `ongoing`.
5. Athletes waiting for a race date train ongoing until they add the date to the file. Then they redraft the season plan as usual.

## Conventions touched

Follow Code, Claude, Athletes and the API, and Interface (English, German and French, hide missing data). Nothing under Kept in step by hand changes.

## What was tried

Opus at high effort used fictional athletes in `out/s13/trial.clj` and `out/s13/trial2.clj` (both gitignored). Use their prompt changes in step 3.

- A cyclist without a race, training about 2 h 15 min weekly, got 12 valid Base weeks. TSS rose from 140 to 190, with two build weeks
  per recovery week.
- Requesting the next block in week 10 took 24 s. All 12 weeks were valid. The three remaining weeks kept their phase, TSS and cutback.
  Subsequent weeks rose from 195 to 220 TSS.
- For a runner targeting a 10K “in summer” without a date, the overview gave neither a race date nor ongoing training. This prompted decision 5.

The trials ran on the code before S12. They didn't cover a weekly plan inside a block or a mountain athlete.

## Steps

1. **Athlete overview** (`athlete-chat`, `athlete`). Require boolean `ongoing` in `schema` and `system-intro`. Set it true only when the file gives
   no race date and says the athlete trains without one or until one is set. Return `:ongoing` from `athlete/race`, false with a date.
   For older overviews missing this field, have `ensure-summary!` request a rewrite only if there's no race date. Keep its other reasons for a
   rewrite, such as `athlete/sport-choice-current?`.
2. **Storage** (`plan`). Keep `season_plans.race_date` `NOT NULL` without migration. Store `""` for ongoing plans. Read it as nil everywhere
   via `nullif` in `season-cols`. Add `:ongoing true` in `current-season` for these plans.
3. **Drafting** (`season-plan`). Replace `race-date!` with `target!`, including in `api.clj`. Return `{:race-date d}` or `{:ongoing true}`.
   Otherwise throw an error explaining both options. For ongoing drafts, give `context` 12 Mondays in `weeks_to_plan` and replace
   `race_date` and `days_to_race` with `ongoing`. Only if the current plan is ongoing with weeks remaining, include those weeks from this
   week onward as `current_block` (`monday`, `phase`, `tss`, `cutback`). Use the trial wording in `system-intro` and instruct Claude to preserve
   those weeks. Limit `response-schema` to the three allowed phases and reject others in `validate`.
4. **Dates**. Keep pure functions pure. In `season`, have `week-info` report “After the block” in place of “After the race” for ongoing plans.
   Add `season/block-ending?`, true from Monday of week 10 through week 12 and thereafter. Stop `planner/weeks-to-plan` at the block's last week.
5. **Forecast**. Separate `end` and `race-date` in `metrics/forecast`. Have `analysis/forecast` end blocks on their final Sunday.
   Spread the full final week's TSS across training. Reserve half (`race-share`) only for an actual race.
6. **API**. Return `block_ending` from both `/api/plan` and `/api/plan/season`. Also return `ongoing` from the latter. Add no route.
7. **Pages**. Translate every change into all three languages.
   - Season card shows “ongoing training” in place of the countdown. When `block_ending`, make “Plan the next 12 weeks” the primary button.
     Explain that remaining weeks stay unchanged.
   - Today shows the same offer on a card linking to Plan › Season. Remove it once the new block exists.
   - For ongoing athletes, show “Ongoing training” in the Athlete card's race slot, omit race day from the Load forecast title and footer,
     and hide the Trends goal race card.
   - For everyone, change the Ask the coach starter “Am I on track for race day?” to “Am I on track for my goal?”
8. **Documents** (Codex). Update `README.md`, `docs/user-guide.html`, `docs/architecture.md`, `docs/conventions.md` (define `ongoing` under Claude),
   `docs/img/README.md`, `PLAN.md` (decisions 1 and 2), `STATUS.md` and `HISTORY.md`. Add `docs/img/plan-ongoing.png` showing a fourth fictional
   athlete's season card with the next block offer.

## Correctness

Follow S11 (`out/s11/same.sh`, `out/s11/same.clj`). Use the same fictional athletes with a race date on `main` and the branch,
one each for running, cycling and mountain sports.
Require byte-identical season and week requests, unchanged answers and forecast, and identical pages except the starter.
Only `athlete-chat` requests change, adding `ongoing`.

## Tests

Break each test deliberately once. Keep existing race tests unchanged except for changed arguments.

- `target!` handles date alone, ongoing alone, both (date wins) and neither (error).
- `ensure-summary!` makes zero requests for an otherwise current overview with a date but no `ongoing`, one for the same overview without a date.
- Store, read, archive and restore an ongoing plan. Check for nil race date throughout.
- Check 12 Mondays in ongoing `context` and `current_block` only for ongoing plans with weeks left.
- `validate` rejects Taper and Race week in blocks and accepts both in race plans.
- Check `weeks-to-plan` in weeks 9–12 and afterwards. Verify `block-ending?` is false in week 9 and for race plans, true in weeks 10 and 12
  and afterwards. Check `week-info` after the block.
- Verify full final-week TSS distribution in blocks and unchanged race-week distribution.

## Done when

- `make lint` reports 0 warnings, `make test` and `make build` pass, and the race comparison finds no differences.
- Real requests produce a valid block and one valid weekly plan within it for a fictional cyclist and a fictional hiker (about 0.80 USD).
- The user has viewed Season and Today with a fictional database on port 8090.

## Risks

Weekly checks were written with a race in mind. If the weekly trial mentions racing, change only ongoing wording. Preserve race wording.
Older versions cannot read undated season plans. This affects downgrades only.

## Out of scope

Leave the interview to S14. Exclude other block lengths and starts without a click. Keep ongoing rules out of `training-principles.md`
because they would enter every athlete's requests.

## Execute notes

- **Change approved by the user on 2026-12-24.** Step 3 sent the remaining weeks of the current block with every ongoing draft. A redraft in week 3,
  after an injury for example, would have changed almost nothing. `current_block` is now sent only in the last three weeks of a block
  (`season/block-ending?`), when the next one is due. Before that a redraft plans 12 new weeks from the current one, like a redraft before a race.
- `block_ending` is false once the athlete file has a race date, as the click would then draft a plan to that race (decisions 4 and 5).
- “Plan the next 12 weeks” takes the place of “Redraft season plan” while a block is ending. It starts without the confirmation.
- Trends keeps Garmin's race predictions for an ongoing athlete, if the watch gives any, under the heading “Race predictions”.
- `/api/overview` gives `ongoing` inside `race`, which Trends needs.
- Four more texts named race day for everyone: the empty season card, the error for missing weeks, the help on form and the season plan's description
  in the AI settings. They now hold for ongoing athletes too.
- Codex wrote the interface texts, then ran out of quota. Claude wrote the documents (step 8).
- After the reviews: the next block is offered only while the athlete information says `ongoing`, so not while its overview is being rewritten. The weeks left
  of a block are put back as they were planned when the draft is stored (`season-plan/keep-block`), as the instruction alone can't promise it. The overview's instructions leave out a race that is
  over, and `athlete-chat/summary-request` names `ongoing`: before, one overview in two missed it for a file that says so. Afterwards 28 of 28 were right (seven made-up files, four times each).
