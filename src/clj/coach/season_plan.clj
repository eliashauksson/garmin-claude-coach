(ns coach.season-plan
  "The long-term plan: Claude lays out every week from the current one to
  race week, each with its phase (training-principles.md: Periodization; athlete.md: Proposed macro)
  and a target weekly TSS. For an athlete without a race date (`ongoing`) it is a block of 12 weeks;
  the athlete starts the next one with a click. The newest finished draft is the season plan;
  weekly proposals aim at its target for their week (coach.planner/context).
  Once it exists, the coach keeps the next two weeks proposed (coach.planner/plan-ahead!)."
  (:require [clojure.data.json :as json]
            [coach.ai-settings :as ai]
            [coach.analysis :as analysis]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.i18n :as i18n]
            [coach.main-sport :as main-sport]
            [coach.plan :as plan]
            [coach.planner :as planner]
            [coach.season :as season]
            [coach.translate :as translate]
            [malli.core :as m]
            [malli.error :as me])
  (:import (java.time LocalDate)))

(def phases
  "Periodization in training-principles.md, plus the race week itself."
  ["Transition" "Base" "Specific" "Taper" "Race week"])

(def block-phases
  "The phases of a block without a race."
  ["Transition" "Base" "Specific"])

(def block-weeks "The weeks of a block without a race, the current one included." 12)

(defn mondays
  "Every Monday from `start` (a Monday) to the week of `end`, inclusive."
  [start end]
  (let [last-monday (season/monday end)]
    (vec (take-while #(<= (compare % last-monday) 0) (iterate #(season/add-days % 7) start)))))

(defn weekly-tss
  "Monday -> recorded TSS of that week."
  [acts]
  (update-vals (group-by #(season/monday (:date %)) acts)
               #(Math/round (double (reduce + 0 (keep :tss %))))))

;; ---------------------------------------------------------------------------
;; Context and prompt

(defn target!
  "What the athlete information says the plan leads to: {:race-date d}, or {:ongoing true} when the athlete trains
  without a race date. Otherwise an error naming both options."
  []
  (let [{:keys [date ongoing]} (athlete/race)]
    (cond date    {:race-date date}
          ongoing {:ongoing true}
          :else   (throw (ex-info (i18n/t "Your profile has no race date. Add your goal race date or say you're training without one, even if you're still waiting for a date.")
                                  {:type :no-target})))))

(defn- current-block
  "What the next block keeps of the current one: its weeks from `start` on, once it ends (`season/block-ending?`).
  Nil before that, when the athlete redrafts the block itself, and for a plan to a race."
  [ds start]
  (let [{:keys [weeks] :as current} (plan/current-season ds)]
    (when (season/block-ending? start current)
      (not-empty (into [] (comp (filter #(<= (compare start (:monday %)) 0))
                                (map #(select-keys % [:monday :phase :tss :cutback])))
                       weeks)))))

(defn context
  "What Claude gets for a plan that leads to the `target!`."
  [ds today {:keys [race-date]}]
  (let [main  (athlete/sport)
        start (season/monday today)
        from  (season/add-days start -84)
        acts  (analysis/activities ds {:from from :to today})
        by-wk (group-by #(season/monday (:date %)) acts)
        week  #(planner/week-summary main % (by-wk %))
        pmc   (last (analysis/pmc ds today today))
        r     #(some-> % Math/round)]
    (main-sport/in-context
     (merge
      (if race-date
        {:today          today
         :race_date      race-date
         :days_to_race   (season/days-between today race-date)
         :weeks_to_plan  (mondays start race-date)}
        (let [block (current-block ds start)]
          (cond-> {:today         today
                   :ongoing       true
                   :weeks_to_plan (mondays start (season/add-days start (* 7 (dec block-weeks))))}
            block (assoc :current_block block))))
      {:load_today     {:ctl (r (:ctl pmc)) :atl (r (:atl pmc)) :tsb (r (:tsb pmc))}
       :last_12_weeks  (vec (for [i (range 12 0 -1)] (week (season/add-days start (* -7 i)))))
       :this_week_so_far (week start)})
     main)))

(defn system-intro
  "The instructions for an athlete of main sport `main`; `ongoing?` for a block without a race."
  [main & [ongoing?]]
  (main-sport/fill
   main
   (str
  "You are the {coach} for the athlete described in the two documents above: the general
training principles and athlete.md (the athlete's profile, goal and season plan). Refer to
sections by their heading. Rules in athlete.md override the principles' (d) defaults.{sections}

"
  (if ongoing?
    "Draft the next block of 12 weeks, from the current week, each with its phase and a target weekly TSS.
The athlete trains without a race date: there is no taper and no race week, and the block should leave them fitter and
ready to go on with another one."
    "Draft the long-term plan: every week from the current week to race week, with its phase and a
target weekly TSS.")
  " Weekly sessions are planned later, one week at a time, aiming at these targets.

- Follow the Periodization and the athlete's season plan (athlete.md: Proposed macro): its phases,
  dates, peak, cutback and test weeks. If today's date or the athlete's current fitness no longer fits it,
  adapt it and say what you changed in `warnings`.
- TSS is all recorded training as this dashboard computes it: {tss}
  sessions. Remember that Garmin-recorded load underestimates the athlete's real load (athlete.md: Constraints).
- Start from what the athlete has actually done (`last_12_weeks`, `load_today`), not from the
  macro's numbers alone. Progress within Load & recovery: no week more than about +10% over the last
  normal week, a recovery week per the build:recovery rhythm, a taper per Periodization and
  {by-period}.
"
  (when-not ongoing?
    "- The last week is `Race week`; its target includes the race itself.
")
  "- Return exactly one entry per Monday in `weeks_to_plan`, in order.
"
  (when ongoing?
    "- `current_block`, when present, is what is left of the block they are in; its sessions may be planned already.
  Keep those weeks' phase, TSS and cutback as they are and plan on from them.
")
  "- `focus`: a few words on the week's key work (e.g. \"{focus}\").
- `cutback`: true for cutback, absorb and test weeks with reduced load.
- `summary`: 2-3 sentences on the season's shape.
- `warnings`: only what the athlete must know (changes to the macro, risks, missing information), one line each.

# Coaching documents

")))

(defn- phases-of [ongoing?] (if ongoing? block-phases phases))

(defn response-schema
  "The answer's JSON schema; `ongoing?` for a block without a race."
  [ongoing?]
  {"type" "object"
   "additionalProperties" false
   "required" ["summary" "weeks" "warnings"]
   "properties"
   {"summary"  {"type" "string"}
    "warnings" {"type" "array" "items" {"type" "string"}}
    "weeks"    {"type" "array"
                "items" {"type" "object" "additionalProperties" false
                         "required" ["monday" "phase" "tss" "cutback" "focus"]
                         "properties" {"monday"  {"type" "string" "format" "date"}
                                       "phase"   {"type" "string" "enum" (phases-of ongoing?)}
                                       "tss"     {"type" "integer"}
                                       "cutback" {"type" "boolean"}
                                       "focus"   {"type" "string"}}}}}})

(defn- Response [ongoing?]
  [:map
   [:summary :string]
   [:warnings [:vector :string]]
   [:weeks [:vector [:map
                     [:monday [:re #"^\d{4}-\d{2}-\d{2}$"]]
                     [:phase (into [:enum] (phases-of ongoing?))]
                     [:tss [:int {:min 0}]]
                     [:cutback :boolean]
                     [:focus :string]]]]])

(defn validate
  "Schema check (with the phases the plan can have), and one entry per week to plan, in order."
  [response ctx]
  (when-let [err (m/explain (Response (:ongoing ctx)) response)]
    (throw (ex-info (i18n/t "Invalid season plan from the model: {0}" (pr-str (me/humanize err)))
                    {:response response})))
  (when (not= (:weeks_to_plan ctx) (mapv :monday (:weeks response)))
    (throw (ex-info (i18n/t "The model's season plan skips or repeats a week.")
                    {:expected (:weeks_to_plan ctx) :got (mapv :monday (:weeks response))})))
  response)

;; ---------------------------------------------------------------------------

(defn keep-block
  "`response` with the weeks left of the current block (`current_block` in the request's context) as they were planned:
  their sessions may be accepted already, and the page says that they stay."
  [response {:keys [current_block]}]
  (let [kept (into {} (map (juxt :monday #(select-keys % [:phase :tss :cutback]))) current_block)]
    (update response :weeks (partial mapv #(merge % (kept (:monday %)))))))

(defn- finish! [ds id ctx response usage]
  (plan/finish-season-plan! ds id {:context ctx :response (keep-block (validate response ctx) ctx)
                                   :warnings [] :usage usage})
  (claude/translate-soon! (translate/response-texts response))
  (planner/plan-ahead! ds))

(claude/register-batch-handler!
 :season_plan
 {:done (fn [ds {:keys [id ctx]} response usage] (finish! ds id ctx response usage))
  :fail (fn [ds {:keys [id]} msg] (plan/fail-season-plan! ds id msg))})

(defn draft!
  "Starts drafting a season plan in the background and returns its id. A draft
  already running is reused."
  [ds & [trigger]]
  (let [running (plan/latest-season-plan ds "running")]
    (if running
      (:id running)
      (let [today  (str (LocalDate/now))
            target (target!)
            batch? (ai/batch? :season_plan (or trigger :manual))
            id     (plan/create-season-plan! ds (:race-date target) (season/monday today)
                                             (claude/model-for :season_plan) (when batch? "batch"))]
        (future
          (try
            (let [ctx  (context ds today target)
                  main (main-sport/of-request ctx)
                  opts {:knowledge (claude/principles main)
                        :system    (system-intro main (:ongoing target))
                        :messages  [[:user (str "Draft the season plan. The athlete's data as JSON:\n\n"
                                                (json/write-str ctx))]]
                        :schema    (response-schema (:ongoing target))
                        :task      :season_plan
                        :ref       (str "season plan " id)}]
              (if batch?
                (claude/submit-batch! ds (assoc opts :data {:id id :ctx ctx}))
                (let [{:keys [response usage]} (claude/request opts)]
                  (finish! ds id ctx response usage))))
            (catch Throwable e
              (plan/fail-season-plan! ds id (or (ex-message e) (str (class e)))))))
        id))))

(defn delete!
  "Removes the current plan (kept as a backup) and, with it, the upcoming
  planned sessions and open proposals (coach.plan/clear-upcoming!). The coach
  stops planning weeks ahead until there is a plan again."
  [ds today]
  (plan/delete-season-plan! ds)
  (plan/clear-upcoming! ds today))

(defn restore!
  "Brings back backup `id` as the current plan, then fills the weeks ahead."
  [ds id]
  (plan/restore-season-plan! ds id)
  (planner/plan-ahead! ds))

(defn next-block?
  "Whether to offer the athlete the next block: the current one ends (`season/block-ending?`) and the athlete
  information says that they go on without a race date. Not while that is unknown, as after an edit until Claude has
  written the overview: `target!` would refuse the click."
  [ds today]
  (and (season/block-ending? today (plan/current-season ds))
       (true? (:ongoing (athlete/race)))))

(defn overview
  "What the Plan page shows: whether a draft is running or the last one
  failed, the current plan with the TSS recorded in its weeks so far, whether
  it is (or, without a plan, would be) one without a race, and the backups."
  [ds today]
  (let [running (plan/latest-season-plan ds "running")
        current (plan/latest-season-plan ds "ready")
        newest  (plan/latest-season-plan ds)
        failed  (when (and (= "failed" (:status newest)) (> (:id newest) (or (:id current) 0))) newest)
        weeks   (get-in current [:response :weeks])
        goal    (athlete/race)
        race    (:race_date current (:date goal))
        actual  (when (seq weeks)
                  (weekly-tss (analysis/activities ds {:from (:monday (first weeks)) :to today})))]
    {:status         (cond running "running" failed "failed" current "ready" :else "none")
     :delivery       (:delivery running)
     :error          (:error failed)
     :plan           (when current
                       (assoc-in current [:response :weeks]
                                 (mapv #(cond-> % (actual (:monday %)) (assoc :actual_tss (actual (:monday %))))
                                       weeks)))
     :backups        (plan/season-backups ds)
     :current_monday (season/monday today)
     :race           (:name goal)
     :race_date      race
     :days_to_race   (some->> race (season/days-between today))
     :ongoing        (if current (nil? race) (true? (:ongoing goal)))
     :block_ending   (next-block? ds today)}))
