(ns coach.planner
  "Asks Claude to propose one week of training from training-principles.md,
  athlete.md and the athlete's recent data. The proposal is stored for review; nothing
  enters the plan until the athlete accepts it."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.adapt :as adapt]
            [coach.ai-settings :as ai]
            [coach.analysis :as analysis]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.costs :as costs]
            [coach.cycle-data :as cycle-data]
            [coach.db :as db]
            [coach.debrief :as debrief]
            [coach.eating-data :as eating-data]
            [coach.fuel :as fuel]
            [coach.main-sport :as main-sport]
            [coach.plan :as plan]
            [coach.plan-rules :as rules]
            [coach.season :as season]
            [coach.sport :as sport]
            [coach.strength-data :as strength-data]
            [coach.stretching :as stretching]
            [coach.stretching-data :as stretching-data]
            [coach.translate :as translate]
            [coach.workout :as workout]
            [malli.core :as m]
            [malli.error :as me]
            [next.jdbc :as jdbc])
  (:import (java.time Duration Instant LocalDate)))

;; ---------------------------------------------------------------------------
;; Context (what the coach sees)

(defn- r1 [x] (when x (/ (Math/round (* 10.0 x)) 10.0)))
(defn- secs
  "The time of `acts` in the plan of an athlete of main sport `main` (`analysis/training-secs`)."
  [main acts]
  (reduce + 0 (map #(analysis/training-secs main %) acts)))
(defn- march? [main a] (and (= :hike (sport/session-kind (:sport a)))
                            (>= (analysis/training-secs main a) 5400)))
(defn- gym? [a] (= :strength (sport/session-kind (:sport a))))

(defn- easy-pct
  "The share of `acts`' time with an average HR at or below the top of the athlete's Easy zone in `part`, one of the
  `main-sport/parts` of `main` (athlete.md: Thresholds & zones); nil without that zone or without time."
  [main part settings acts]
  (let [easy-max (:easy_hr_max (main-sport/part-settings main part settings))
        total    (secs main acts)]
    (when (and easy-max (pos? total))
      (Math/round (* 100.0 (/ (secs main (filter #(and (:avg_hr %) (<= (:avg_hr %) easy-max)) acts)) total))))))

(defn week-summary
  "Weekly metrics from recorded activities, for an athlete of main sport `main`: the runs, and for a cyclist the rides
  too, for a mountain athlete the time, climbing and longest day of mountain activities and runs together, for a swimmer
  the swims, whose time includes the rests at the wall. For a sport made of several, the time of all together and the
  fields of each part. Easy (`easy-pct`) = the main sport's, or that of runs and that of rides, where it is known.
  Climbing nobody measured is left out."
  [main monday acts]
  (let [{:keys [volume-kinds climbing?]} (main-sport/of main)
        combined? (main-sport/combined? main)
        settings (athlete/settings)
        of-kind (fn [k] (filter #(sport/trains? k (:sport %)) acts))
        ours    (filter #(sport/trains-any? volume-kinds (:sport %)) acts)
        runs    (of-kind :run)
        rides   (of-kind :ride)
        swims   (of-kind :swim)
        longest (fn [as] (Math/round (/ (apply max 0 (map #(analysis/training-secs main %) as)) 60.0)))
        climbs  (keep :elev_gain_m ours)
        marches (filter #(march? main %) acts)
        mins    (fn [as] (Math/round (/ (secs main as) 60.0)))
        easy    (fn [part as] (easy-pct main part settings as))]
    (cond->
     {:monday       monday
      :run_km       (r1 (/ (reduce + 0 (keep :distance_m runs)) 1000.0))
      :run_hours    (r1 (/ (secs main runs) 3600.0))
      :run_min      (mins runs)
      :longest_min  (longest runs)
      :runs         (count runs)
      :longest_km   (r1 (/ (apply max 0 (keep :distance_m runs)) 1000.0))
      :marches      (count marches)
      :march_hours  (r1 (/ (secs main marches) 3600.0))
      :gym_sessions (count (filter gym? acts))
      :tss          (Math/round (double (reduce + 0 (keep :tss acts))))}
      (not combined?) (assoc :easy_pct (easy main ours))
      (volume-kinds :ride) (assoc :ride_min (mins rides)
                                  :rides (count rides)
                                  :longest_ride_min (longest rides))
      (= :mountain main) (assoc :mountain_min (mins ours)
                                :mountain_sessions (count (of-kind :mountain))
                                :longest_day_min (longest ours))
      (volume-kinds :swim) (assoc :swim_min (mins swims)
                                  :swims (count swims)
                                  :swim_km (r1 (/ (reduce + 0 (keep :distance_m swims)) 1000.0))
                                  :longest_swim_min (longest swims))
      combined? (-> (assoc :total_min (mins ours))
                    (into (remove (comp nil? val))
                          {:run_easy_pct (easy :running runs) :ride_easy_pct (easy :cycling rides)}))
      (and climbing? (or (empty? ours) (seq climbs)))
      (assoc :ascent_m (Math/round (double (reduce + 0 climbs)))))))

(defn session-fields
  "`fields` of a planned session, for a request of an athlete of main sport `main`: with its climbing metres where they
  are planned."
  [main fields]
  (cond-> fields (:climbing? (main-sport/of main)) (conj :ascent_m)))

(def own-rules
  "Added to a request whose plan has sessions of the athlete's own, or that answers extra training."
  "

Sessions marked `own` were added by the athlete (such as a ride with friends) and are fixed: never change, move, remove
or repeat them; plan around them. Extra training that was recorded is done and can't be taken back. For both:
- Count them in the week's load and hard sessions (`effort` EASY, MOD or HARD). Another sport gives aerobic load, but
  replaces no sport-specific work (Cross-training).
- Protect the key sessions and the easy day before and after hard or long ones: move a key session only if that
  spacing holds. Take easy volume away first.
- Never add training to make up for them, and leave alone what they don't touch.
- If the athlete's state calls for rest on the day of an own session, say so in the summary; the decision is theirs.")

(def strength-rules
  "Added to a request of an athlete with an accepted strength program."
  "

`strength_program` is the athlete's accepted strength program: two fixed sessions, A and B, in turn. For it:
- Plan `sessions_this_week` gym sessions in the target week, starting with `next_session`, never fewer than the
  principles ask for (Strength / ME). In a recovery week or with fatigue one is enough; say so in the reason.
- Use the ID in the session's `plan_as` and its `minutes`. The spacing rules hold: heavy legs on easy days, never within
  48 h before a key session or race, no GYM_LOWER from `no_heavy_legs_from` on.
- Never write exercises, sets, repetitions or weights: the app shows them. Title it \"Strength\"; say in the reason why
  this day.
- `logged_without_recording` are strength sessions done without a watch.")

(defn- with-own-rules
  "The request `text` with what only some athletes need: `own-rules` where `rows` of the plan or the ids of `signals`
  call for them, `strength-rules` with a strength program in `ctx`."
  [text ctx rows signals]
  (cond-> text
    (or (some :own rows) (some (comp #{:own-session :extra} keyword :id) signals)) (str own-rules)
    (:strength_program ctx) (str strength-rules)))

(defn proposed-week
  "Sessions still awaiting review in the latest proposal for the week of `monday`."
  [ds monday]
  (let [p (plan/latest-proposal ds monday)]
    (when (= "open" (:status p))
      (not-empty (vec (for [i (:items p) :when (and (= "pending" (:decision i)) (not (stretching/stretch? i)))]
                        (select-keys i [:date :slot :session_id :title :distance_km :duration_min :ascent_m])))))))

(defn- done-lengths
  "The sessions of kind `k` (:run, :ride, :mountain, :swim) done that a week starting `monday` is checked against
  (coach.plan-rules/check-week), as [{:date :min}]: the recorded ones (with their :id, exact :secs and :ascent_m),
  without e-bikes, and with their planned time and climbing those marked done by hand without a recording. Where the
  watch measured no climbing (a stair machine), that of the session it ticked off counts."
  [ds k monday]
  (let [from    (season/add-days monday -30)
        to      (plan/today)
        done    (filter #(= "done" (:status %)) (plan/workouts ds from to))
        planned (into {} (map (juxt :activity_id :ascent_m)) done)]
    (concat (for [a     (analysis/activities ds {:from from :to to})
                  :let  [secs (analysis/training-secs k a)
                         mins (Math/round (/ secs 60.0))]
                  :when (and (sport/trains? k (:sport a)) (pos? mins))]
              {:id (:id a) :date (:date a) :min mins :secs secs :ascent_m (or (:elev_gain_m a) (planned (:id a)))})
            (->> done
                 (remove :activity_id)
                 (map #(assoc % :status "planned"))
                 (rules/lengths k)))))

(defn- pending-sessions
  "The undecided sessions of the open proposal for the week of `monday` that can still take place: from today on, and
  those of kind `k` of today without the first ones, as many as `done` (`done-lengths`) has today beyond the accepted
  sessions that are done (a mountain session done as a run is one of the runs). On a day without a mountain activity the
  runs that no session took, not even an undecided one, stand in for mountain sessions, as in `plan/with-done`."
  [ds k monday done]
  (let [today  (plan/today)
        now?   (fn [k] #(and (= today (:date %)) (= k (rules/kind %))))
        ws     (remove #(neg? (compare (:date %) today)) (proposed-week ds monday))
        spare  (fn [k done]
                 (let [ids (set (keep :id done))]
                   (- (count (filter #(= today (:date %)) done))
                      (count (filter #(and (= "done" (:status %)) (or ((now? k) %) (ids (:activity_id %))))
                                     (plan/workouts ds today today))))))
        extra  (if (and (= :mountain k) (some (now? k) ws) (not-any? #(= today (:date %)) done))
                 (- (spare :run (done-lengths ds :run monday)) (count (filter (now? :run) ws)))
                 (spare k done))]
    (concat (drop extra (filter (now? k) ws))
            (remove (now? k) ws))))

(defn- sessions-to-come
  "The sessions planned from today on in the weeks before `monday`, for those of kind `k` (`done`: `done-lengths`). A
  week with an open proposal counts with its pending sessions and those already accepted from it, otherwise with its
  planned ones."
  [ds k monday done]
  (mapcat (fn [m]
            (let [planned (filter #(= "planned" (:status %)) (plan/workouts ds m (season/add-days m 6)))
                  pending (seq (pending-sessions ds k m done))]
              (if pending
                (let [id (:id (plan/latest-proposal ds m))]
                  (concat pending (filter #(or (= id (:proposal_id %)) (rules/own? %)) planned)))
                planned)))
          (take-while #(neg? (compare % monday)) (iterate #(season/add-days % 7) (season/monday (plan/today))))))

(defn lengths-before
  "`done-lengths` plus the sessions of kind `k` planned from today on in the weeks before `monday`, so weeks planned
  ahead can't add up."
  [ds k monday]
  (let [done (done-lengths ds k monday)]
    (into (vec done) (rules/lengths k (sessions-to-come ds k monday done)))))

(defn- done-loaded
  "The loaded sessions (`rules/loaded`) of the plan from `from` to `to` that are done. What was recorded doesn't say
  that a pack was heavy."
  [ds from to]
  (rules/loaded (filter #(= "done" (:status %)) (plan/workouts ds from to))))

(defn loaded-before
  "The loaded sessions of the week before `monday`, done or still to come, and those already done in its own week."
  [ds monday]
  (concat (done-loaded ds (season/add-days monday -7) (season/add-days monday 6))
          (rules/loaded (sessions-to-come ds :mountain monday (done-lengths ds :mountain monday)))))

(defn known-power
  "The cycling power Claude gets, only what is known; nil when no ride has power."
  [ds today]
  (when-let [p (analysis/cycling-power ds today)]
    (not-empty (into {} (remove (comp nil? val))
                     {:ftp_w (some-> (:ftp p) Math/round) :ftp_source (:ftp_source p)
                      :w_per_kg (:wkg p) :vo2max_estimate (:vo2max_est p)}))))

(defn known-lthr
  "The threshold heart rate Claude gets, with its source; nil when unknown."
  [ds today]
  (let [rows (db/thresholds ds)
        th   (analysis/thresholds-at rows today (analysis/estimated-lthr ds rows today))]
    (when-let [v (:lthr th)]
      {:bpm (Math/round (double v)) :source (or (:lthr_source th) "garmin")})))

(defn- last-css-test
  "The day of the last CSS test done in the 8 weeks before `today`, after which it is due again; or nil. Its result is
  in athlete.md only once the athlete writes it there."
  [ds today]
  (->> (plan/workouts ds (season/add-days today -56) today)
       (filter #(and (= "SWIM_CSS_TEST" (:session_id %)) (= "done" (:status %))))
       (map :date) sort last))

(defn context
  "Everything the planner needs for the week starting `monday`."
  [ds monday]
  (let [today   (str (LocalDate/now))
        main    (athlete/sport)
        {:keys [volume-kinds climbing?]} (main-sport/of main)
        cycle   (cycle-data/planner-context ds today monday (season/add-days monday 6))
        from    (season/add-days monday -42)
        acts    (analysis/activities ds {:from from :to today})
        by-week (group-by #(season/monday (:date %)) acts)
        weeks   (for [i (range 6 0 -1) :let [m (season/add-days monday (* -7 i))]]
                  (week-summary main m (by-week m)))
        pmc     (last (analysis/pmc ds today today))
        notes   (debrief/takeaways ds (season/add-days today -14))
        strength (strength-data/exercises ds (filter gym? acts))
        program  (strength-data/planner-context ds monday today)
        body    (analysis/body ds today)
        acclim  (analysis/acclimation ds today)
        lengths (into {} (for [k volume-kinds] [k (lengths-before ds k monday)]))
        ;; as the last day of the week sees it, so the limit holds on every day; else what its first day sees
        longest-of (fn [kinds]
                     (some #(rules/longest-before (mapcat lengths kinds) %) [(season/add-days monday 6) monday]))
        ;; of each part, and of the runs where they count
        longest (for [part (distinct (concat (main-sport/parts main) (when (volume-kinds :run) [:running])))
                      :let [{:keys [longest-before volume-kinds]} (main-sport/of part)]]
                  [longest-before (longest-of volume-kinds)])
        css     (when (volume-kinds :swim) (last-css-test ds today))
        eating? (eating-data/on? ds)
        fields  #(session-fields main %)]
    (cond->
     {:today            today
     :target_week      (plan/week-info ds monday)
     :last_6_weeks     weeks
     :recent_activities (vec (for [a (filter #(>= (compare (:date %) (season/add-days today -14)) 0) acts)]
                               (merge
                                {:date (:date a) :sport (:sport a) :name (:name a)
                                 :km (r1 (some-> (:distance_m a) (/ 1000.0)))
                                 :minutes (Math/round (/ (analysis/training-secs main a) 60.0))
                                 :avg_hr (some-> (:avg_hr a) Math/round) :tss (some-> (:tss a) Math/round)}
                                (when-let [up (and climbing? (:elev_gain_m a))]
                                  {:ascent_m (Math/round (double up))})
                                (when-let [pace (analysis/swim-pace main a)] {:pace_100m pace})
                                ;; how it went, in the athlete's words (coach.analysis/save-feedback!)
                                (when-let [r (analysis/effective-rpe a)] {:rpe (Math/round (double r))})
                                (when (pos? (or (:pain a) 0)) {:pain true :pain_location (:pain_location a)})
                                (when (:note a) {:note (:note a)})
                                ;; what they ate during a long one, and how the stomach was; only while the
                                ;; suggestions are on
                                (when (and eating? (:stomach a))
                                  {:stomach (:stomach a) :ate (fuel/spoken (:fuel_items a))})
                                ;; Garmin's training effect, only where the watch measured it
                                (into {} (remove (comp nil? val))
                                      {:aerobic_te (r1 (:aerobic_te a)) :anaerobic_te (r1 (:anaerobic_te a))
                                       :te_label (when-not (= "UNKNOWN" (:te_label a)) (:te_label a))})
                                (when-let [x (strength (:id a))] {:strength x})
                                ;; the coach's own short note on it (coach.debrief)
                                (when-let [n (notes (:id a))] {:coach_note n}))))
     :readiness_last_7_days (vec (for [w (analysis/wellness ds (season/add-days today -6) today)]
                                   (merge (select-keys w [:date :hrv_avg :hrv_status :rhr :sleep_s :sleep_score
                                                          :readiness :body_battery_high])
                                          ;; not every watch measures these
                                          (into {} (remove (comp nil? val))
                                                (select-keys w [:resp_sleep :spo2_avg])))))
     :load_today       (select-keys pmc [:ctl :atl :tsb])
     :cycling_power    (known-power ds today)
     :lthr             (known-lthr ds today)
     :season_plan_target (plan/season-target ds monday)
     :proposed_previous_week
     (some->> (proposed-week ds (season/add-days monday -7))
              (mapv #(select-keys % (fields [:date :slot :session_id :title :distance_km :duration_min]))))
     :planned_previous_and_target_weeks
     (plan/request-rows (plan/workouts ds (season/add-days monday -7) (season/add-days monday 6))
                (fields [:date :slot :session_id :title :distance_km :duration_min :status]))}
      ;; only for a female athlete who turned cycle tracking on (coach.cycle-data)
      cycle (assoc :menstrual_cycle cycle)
      ;; only with an accepted strength program (coach.strength-data)
      program (assoc :strength_program program)
      ;; only when the athlete wants no stretching routines in their weeks (coach.stretching)
      (:off (stretching-data/prefs ds)) (assoc :stretching_routines "off")
      ;; only where there is data: weigh-ins, sessions of the last 30 days, heat or altitude acclimation
      body   (assoc :body body)
      true   (into (filter second) longest)
      css     (assoc :last_css_test css)
      acclim (assoc :acclimation acclim)
      true   (main-sport/in-context main))))

;; ---------------------------------------------------------------------------
;; Prompt and response schema

(def structure-guide
  "How Claude writes a session's goal and blocks (coach.workout); shared by
  the week plan, adjustments and the one-time backfill. With the main sport's {placeholders} (`main-sport/fill`)."
  "- `goal`: 1-2 short sentences: what the session is for and what to focus on while doing it.
- `blocks`: the session's structure in order, the athlete's watch-free guide and what the
  recorded activity is compared with. A block has a `label` (a few words), `repeat` (1, or the
  number of repetitions) and `steps`, each with `kind` (warmup, steady, work, recovery,
  cooldown), `duration_s`, `target`, `from`, `to` and a short `note` (\"\" when nothing to add).
  The steps' durations times their repeats add up to `duration_min`. {targets} Gym sessions
  may have no blocks.")

(defn system-intro
  "The planner's instructions for an athlete of main sport `main`."
  [main]
  (main-sport/fill
   main
   (str
  "You are the {coach} for the athlete described in the two documents above: the general
training principles and athlete.md (the athlete's profile, goal and season plan). Refer to
sections by their heading. Rules in athlete.md override the principles' (d) defaults.
You plan one week at a time; the athlete reviews every session before it enters the plan.
The plan lives only in the athlete's dashboard - nothing is sent to the Garmin watch.

Follow the principles and their plan procedure. The checks in Plan procedure step 7 are never
broken; when rules conflict, use the Conflict priority. Remember that Garmin-recorded load
underestimates the athlete's real load (athlete.md: Constraints).
Availability isn't known in advance: plan the full week for the current phase (athlete.md:
Constraints, Overrides & specifics).
The recent activities show what the athlete actually did; a gap means time away (Load & recovery:
return after break; athlete.md: Constraints). Where the athlete said how an activity went, it has
`rpe` (effort 1-10), `pain` with `pain_location`, and/or a `note` in their own words. Take these
into account (Monitoring): an easy session that felt hard, pain, illness, poor sleep or stress
mean less; sessions that felt easy can mean more. Say in a session's `reason` when a note shaped it.
`season_plan_target`, when present, is the target week from the long-term season plan: its phase
and weekly TSS. Aim the week at it; when readiness or recent training say otherwise, the hard rules
and readiness win - say so in `warnings`.
`proposed_previous_week`, when present, lists sessions proposed for the week before that the
athlete hasn't reviewed yet; treat them as planned.
{longest-before}
`cycling_power`, when present, is from rides with a power meter (FTP estimated or from Garmin):
give ride intensities in watts as well.
{tests}

Plan load in time per zone: give every session its duration; {volume}{sections}
Use these session IDs ({strides}{unlisted}):
" (rules/session-guide main) "

Return only sessions (rest days have no entry). Dates must fall inside the target week. Two
sessions on one day use the AM and PM slots. Give every session an estimated duration; use
distance_km 0 when distance doesn't apply. Keep the text short - the athlete reads it on a phone:
- `title`: a few words.
- `intensity`: the zone with its HR range, or the load guidance for gym work.
- `description`: one line with the session's structure (e.g. {structure}).
" structure-guide "
- `reason`: one short line, at most about 12 words.
- `summary`: 2-3 sentences on the week's intent.
- `warnings`: only what the athlete must know (readiness concerns, rule tensions, missing information), one line each.

# Coaching documents

")))

(defn- sets? [main] (:sets? (main-sport/of main)))

(defn- target-types [main] (:target-types (main-sport/of main) workout/target-types))

(defn- step-schema [main]
  (cond-> {"type" "object" "additionalProperties" false
           "required" ["kind" "duration_s" "target" "from" "to" "note"]
           "properties" {"kind" {"type" "string" "enum" workout/kinds}
                         "duration_s" {"type" "integer"}
                         "target" {"type" "string" "enum" (target-types main)}
                         "from" {"type" "string"}
                         "to" {"type" "string"}
                         "note" {"type" "string"}}}
    (sets? main) (-> (update "required" conj "distance_m")
                     (assoc-in ["properties" "distance_m"] {"type" "integer"}))))

(defn- blocks-schema
  "A session's blocks in an answer, for an athlete of main sport `main`; `Blocks` checks the same."
  [main]
  {"type" "array"
   "items" {"type" "object" "additionalProperties" false
            "required" ["label" "repeat" "steps"]
            "properties" {"label" {"type" "string"}
                          "repeat" {"type" "integer"}
                          "steps" {"type" "array" "items" (step-schema main)}}}})

(defn- Blocks [main]
  [:vector [:map
            [:label :string]
            [:repeat int?]
            [:steps [:vector (cond-> [:map
                                      [:kind (into [:enum] workout/kinds)]
                                      [:duration_s int?]
                                      [:target (into [:enum] (target-types main))]
                                      [:from :string] [:to :string] [:note :string]]
                               (sets? main) (conj [:distance_m int?]))]]]])

(defn with-block-time
  "A session's duration_min from its blocks, when it has some: the rule
  checks then see the time actually planned. A swim's distance_km too, from the
  metres of its steps; in any other session steps have none, or it would be shown
  as a swim. Its climbing is never below 0 (metres down aren't planned)."
  [w]
  (let [swim? (= :swim (rules/kind w))
        s     (workout/total-s (:blocks w))
        m     (if swim? (workout/total-m (:blocks w)) 0)
        dry   (fn [step] (cond-> step (:distance_m step) (assoc :distance_m 0)))]
    (cond-> w
      (and (not swim?) (seq (:blocks w)))
      (update :blocks (partial mapv #(update % :steps (partial mapv dry))))
      (pos? s)      (assoc :duration_min (Math/round (/ s 60.0)))
      (pos? m)      (assoc :distance_km (/ m 1000.0))
      (:ascent_m w) (update :ascent_m max 0))))

(defn- session-properties
  "The fields of a session in an answer, for the JSON schemas; `session-entries` checks the same ones."
  [main]
  (cond-> {"date" {"type" "string" "format" "date"}
           "slot" {"type" "string" "enum" ["AM" "PM"]}
           "session_id" {"type" "string" "enum" (rules/session-ids main)}
           "title" {"type" "string"}
           "duration_min" {"type" "integer"}
           "distance_km" {"type" "number"}
           "intensity" {"type" "string"}
           "description" {"type" "string"}
           "reason" {"type" "string"}
           "goal" {"type" "string"}
           "blocks" (blocks-schema main)}
    (:climbing? (main-sport/of main)) (assoc "ascent_m" {"type" "integer"})))

(defn- target-minutes
  "The fields of an answer's `targets` that are minutes: the main sport's time, for one made of several the total and
  each part's."
  [main]
  (distinct (map #(:total (main-sport/of %)) (cons main (main-sport/parts main)))))

(defn response-schema
  "The answer's JSON schema for an athlete of main sport `main`."
  [main]
  (let [{:keys [longest climbing?]} (main-sport/of main)
        minutes  (target-minutes main)
        required #(cond-> % climbing? (conj "ascent_m"))]
    {"type" "object"
     "additionalProperties" false
     "required" ["summary" "targets" "workouts" "stretching" "warnings"]
     "properties"
     {"summary"  {"type" "string"}
      "targets"  {"type" "object" "additionalProperties" false
                  "required" (required (into (vec minutes) [longest "quality"]))
                  "properties" (cond-> (into (array-map) cat [(for [k minutes] [k {"type" "integer"}])
                                                              (for [k [longest "quality"]] [k {"type" "string"}])])
                                 climbing? (assoc "ascent_m" {"type" "integer"}))}
      "warnings" {"type" "array" "items" {"type" "string"}}
      "stretching" (stretching-data/schema main)
      "workouts" {"type" "array"
                  "items" {"type" "object" "additionalProperties" false
                           "required" (required ["date" "slot" "session_id" "title" "duration_min" "distance_km"
                                                 "intensity" "description" "reason" "goal" "blocks"])
                           "properties" (session-properties main)}}}}))

(defn- ascent-field
  "The answer's climbing metres, only for a sport that plans them."
  [main]
  (when (:climbing? (main-sport/of main)) [[:ascent_m int?]]))

(defn- session-entries
  "The fields of a session in an answer, for the checks of it."
  [main]
  (into [[:date [:re #"^\d{4}-\d{2}-\d{2}$"]]
         [:slot [:enum "AM" "PM"]]
         [:session_id (into [:enum] (rules/session-ids main))]
         [:title :string]
         [:duration_min int?]
         [:distance_km number?]
         [:intensity :string]
         [:description :string]
         [:reason :string]
         [:goal :string]
         [:blocks (Blocks main)]]
        (ascent-field main)))

(defn- Response [main]
  (let [{:keys [longest]} (main-sport/of main)]
    [:map
     [:summary :string]
     [:targets (-> [:map [(keyword longest) :string] [:quality :string]]
                   (into (for [k (target-minutes main)] [(keyword k) int?]))
                   (into (ascent-field main)))]
     [:warnings [:vector :string]]
     [:workouts [:vector (into [:map] (session-entries main))]]
     ;; missing in the answer to a batch sent before the app knew routines
     [:stretching {:optional true} [:vector [:map [:date :string] [:routine :string] [:reason :string]]]]]))

(defn user-message [ctx]
  (with-own-rules
   (str "Propose the sessions for the target week."
        (if (= "off" (:stretching_routines ctx))
          " The athlete wants no stretching routines: leave `stretching` empty."
          (stretching-data/guide (main-sport/of-request ctx)))
        "\n\nHere is the athlete's current data as JSON:\n\n"
        (json/write-str ctx))
   ctx (:planned_previous_and_target_weeks ctx) nil))

(def cycle-rules
  "Added to the instructions only when the data has a menstrual_cycle block (the athlete tracks her cycle).
  Evidence (cycle-science.md): McNulty 2020, Colenso-Semple 2023, Bangsbo 2025 (no benefit from phase-based
  training), HRV/RHR by phase
  (BMJ Open SEM 2021), IOC REDs consensus 2023."
  "

Menstrual cycle (heading \"Menstrual cycle\"): the data has `menstrual_cycle` because the athlete tracks her cycle.
- Phases are counted from her last period start, so ovulation and the luteal phase are estimates (`estimated`).
  `contraception` hormonal means no natural cycle: only bleeding days count, never infer ovulation or luteal effects.
- There is no evidence that training should be periodized by cycle phase: do not move hard or long sessions to
  a phase for its own sake, and plan the week as if she did not track. The phase is context.
- Adjust for symptoms she logged (`symptoms_last_7_days`, severity 1 mild, 2 moderate, 3 severe) and for how
  sessions felt, not for the phase alone: with moderate or severe symptoms around the period, soften or move
  the hardest session by a day or two and keep easy volume if she feels fine.
- In the luteal phase HRV tends to be a little lower and resting HR a little higher: do not read one of them
  alone as fatigue or overreaching. In heat, a note on hydration and pacing in the late luteal phase is enough.
- `flags`: missed_period, irregular, infrequent or short_cycles can be a sign of low energy availability
  (REDs): say so in the summary, suggest talking to a doctor, never diagnose, and do not raise load. prolonged and
  spotting: mention them to her doctor. heavy_bleeding: suggest a ferritin check with her doctor.
  `variability_days` is how much her cycle length varies: a next period is only roughly where it says.
- `personal_patterns` (when present) are her own numbers over `cycles` cycles: per phase her mean HRV and
  resting-HR difference from her average, days with moderate or severe symptoms among the `logged_days`, and her
  mean RPE. Trust them only with `cycles` >= 3 and a phase with at least 5 days. If they show a repeatable
  dip or hard-feeling phase for her, plan around it for her (keep key sessions off those days, say so in
  the reason); if not, ignore them and don't invent a pattern.
- Mention the cycle in a session's reason only when it changed the plan.")

(defn cycle-system
  "`cycle-rules` plus the evidence in cycle-science.md (claude/cycle-file)."
  []
  (str cycle-rules "\n\n# Menstrual cycle evidence (read-only)\n\n"
       (claude/doc-text claude/cycle-file)))

(defn claude-opts
  "The planner's request options for an athlete of main sport `main`: the shared knowledge, then the planner's
  instructions (plus `cycle-rules` and cycle-science.md when the data has a cycle block: a woman who tracks her
  cycle), then the data in one user turn."
  [main user-text schema & [log-opts]]
  (merge {:knowledge (claude/principles main)
          :system (cond-> (system-intro main)
                    (str/includes? user-text "\"menstrual_cycle\"") (str (cycle-system)))
          :messages [[:user user-text]] :schema schema}
         log-opts))

;; ---------------------------------------------------------------------------

(defn rule-opts
  "The season and athlete values coach.plan-rules/check-week needs, for a week
  whose season position is `info` (coach.plan/week-info)."
  [info]
  {:phase (:phase info) :race-date (:race_date info) :settings (athlete/settings)})

(defn- compared-week
  "The earlier week that the time of the week of `monday` is compared with, by the main sport's minutes in `before`
  (see `validate`): {:min :after :which}, :after the Monday following it and :which :last, :normal or :full. On a tie
  a full week, else last week. Nil when the full weeks are asked for and have no such training."
  [monday {:keys [normal-week full-weeks] :as before}]
  (let [week      (fn [which after] {:which which :after after :min (rules/week-before-min before after)})
        following #(season/add-days % 7)
        higher    (fn [a b] (if (> (:min b) (:min a)) b a))
        last-week (week :last monday)]
    (cond
      full-weeks  (let [full (reduce higher (map #(week :full (following %)) full-weeks))]
                    (when (pos? (:min full)) (higher full last-week)))
      normal-week (higher last-week (week :normal (following normal-week)))
      :else       last-week)))

(defn validate
  "Schema check plus the hard-rule checks. Returns the response with
  sessions outside the week dropped, and all warnings. `before` are the
  sessions before the week's (`rules/before-week`, :loaded the loaded ones),
  with the main sport the request was made for, and :normal-week, the Monday of the last normal week
  after a recovery week (`season/week-before-recovery`), and :own, the athlete's own sessions in the week, which the
  rules count too: the week's time is
  compared with that one's, as recovery weeks are lighter on purpose.
  :full-weeks, the Mondays of the last two full weeks, latest first, is there only when the week before was never
  planned and counts instead of :normal-week: the time is compared with the higher of the two, or with that of the week
  before once it exceeds both. Without main-sport training in either, time and climbing aren't compared. Of a sport
  made of several the total chooses the week, and each part's time is that of the same one."
  [monday response ctx {:keys [sport own] :as before}]
  (when-let [err (m/explain (Response sport) response)]
    (throw (ex-info (str "Invalid plan from the model: " (pr-str (me/humanize err))) {:response response})))
  (let [sunday (season/add-days monday 6)
        inside #(<= (compare monday (:date %)) 0 (compare sunday (:date %)))
        ws     (mapv with-block-time (filter inside (:workouts response)))
        weeks  (:last_6_weeks ctx)
        total  (keyword (:total (main-sport/of sport)))
        {:keys [which after] mins :min} (compared-week monday before)
        prev   (cond-> {total mins
                        :before-recovery? (= :normal which)
                        :last-full? (= :full which)
                        :peak_min (apply max 0 (keep total weeks))}
                 (and after (main-sport/combined? sport))
                 (assoc :by-kind (into {} (for [part (main-sport/parts sport)]
                                            [(:kind (main-sport/of part))
                                             (rules/week-before-min (assoc before :sport part) after)])))
                 (:climbing? (main-sport/of sport))
                 (assoc :ascent_m (when after (rules/week-before-ascent before after))
                        :peak_ascent (apply max 0 (keep :ascent_m weeks))))]
    {:response (-> (dissoc response :stretching)
                   ;; the rules below see the sessions only: a routine is none
                   (assoc :workouts (into ws (when (not= "off" (:stretching_routines ctx))
                                               (stretching-data/rows monday sport (:stretching response))))))
     :warnings (rules/check-week monday (into ws own) (merge (rule-opts (:target_week ctx)) before
                                                  {:prev prev :full-week? true}))}))

(defn- week-opts
  "The request for a week's sessions from its context, for the sport the context names."
  [ctx log-opts]
  (let [main (main-sport/of-request ctx)]
    (claude-opts main (user-message ctx) (response-schema main) log-opts)))

(defn- unplanned-now?
  "Whether the week before `monday` is the current one and was never planned: it has no planned sessions, whatever
  became of them (cancelled ones don't count), and no undecided ones. So far it has a few days of training at most."
  [ds monday]
  (let [before (season/add-days monday -7)]
    (and (= before (season/monday (plan/today)))
         (every? rules/own? (plan/workouts ds before (season/add-days before 6)))
         (empty? (proposed-week ds before)))))

(defn- finish-week!
  "Checks and stores the answer, for the sport its request was made for."
  [ds id monday ctx response usage]
  (let [main   (main-sport/of-request ctx)
        before (assoc (rules/before-week main #(lengths-before ds % monday))
                      ;; others are offered no loaded session
                      :loaded (when (= :mountain main) (loaded-before ds monday))
                      :own (filter #(and (rules/own? %) (= "planned" (:status %)))
                                   (plan/workouts ds monday (season/add-days monday 6)))
                      :normal-week (season/week-before-recovery monday (plan/current-season ds))
                      :full-weeks (when (unplanned-now? ds monday)
                                    (map #(season/add-days monday %) [-14 -21])))
        {:keys [response warnings]} (validate monday response ctx before)]
    (plan/finish-proposal! ds id {:context ctx :response response :warnings warnings :usage usage})
    (claude/translate-soon! (translate/proposal-texts ds id))))

(defn- run-proposal! [ds id monday & [cache?]]
  (try
    (let [ctx (context ds monday)
          {:keys [response usage]} (claude/request (week-opts ctx {:task :week_plan :ref (str "proposal " id)
                                                                   :cache? cache?}))]
      (finish-week! ds id monday ctx response usage))
    (catch Throwable e
      (plan/fail-proposal! ds id (or (ex-message e) (str (class e)))))))

(defn- submit-week!
  "Sends the week of `monday` (proposal `id`) as a batch request. `later` are
  the [id monday] weeks after it: each is sent once the one before it is
  back, because a week's context includes the previous week's proposal."
  [ds id monday later]
  (try
    (let [ctx (context ds monday)]
      (plan/set-delivery! ds id "batch")
      (claude/submit-batch! ds (week-opts ctx {:task :week_plan :ref (str "proposal " id)
                                               :data {:id id :monday monday :ctx ctx :later later}})))
    (catch Throwable e
      (plan/fail-proposal! ds id (or (ex-message e) (str (class e))))
      (when-let [[[nid nm] & more] (seq later)]
        (submit-week! ds nid nm more)))))

(defn- next-week! [ds {:keys [later]}]
  (when-let [[[nid nm] & more] (seq later)]
    (submit-week! ds nid nm more)))

(claude/register-batch-handler!
 :week_plan
 {:done (fn [ds {:keys [id monday ctx] :as data} response usage]
          (try
            (finish-week! ds id monday ctx response usage)
            (finally (next-week! ds data))))
  :fail (fn [ds {:keys [id] :as data} msg]
          (plan/fail-proposal! ds id msg)
          (next-week! ds data))})

(defn propose-weeks!
  "Proposals for several weeks, one after the other, so each week sees the
  one before it. `trigger` :auto (the app started it) or :manual (a click)
  decides, with the task's delivery setting, between the half-price batch and
  an instant request. Instant: every week but the last caches the knowledge
  block for the next one. Returns their ids."
  [ds mondays & [trigger]]
  (let [batch? (ai/batch? :week_plan (or trigger :manual))
        ids    (vec (map-indexed (fn [i m] (plan/create-proposal! ds m (claude/model-for :week_plan)
                                                                  {:delivery (when batch?
                                                                               (if (zero? i) "batch" "queued"))}))
                                 mondays))
        last   (dec (count ids))]
    (future
      (if batch?
        (submit-week! ds (first ids) (first mondays) (vec (rest (map vector ids mondays))))
        (doseq [[i id m] (map vector (range) ids mondays)]
          (run-proposal! ds id m (< i last)))))
    ids))

(defn propose!
  "Starts a proposal for the week of `monday` in the background and returns
  its id. Poll coach.plan/proposal for the result."
  [ds monday & [trigger]]
  (first (propose-weeks! ds [(season/monday monday)] (or trigger :manual))))

;; ---------------------------------------------------------------------------
;; Adapting the plan between weekly proposals

(defn adjust-schema
  "The answer's JSON schema for an athlete of main sport `main`."
  [main]
  {"type" "object"
   "additionalProperties" false
   "required" ["summary" "changes" "warnings"]
   "properties"
   {"summary"  {"type" "string"}
    "warnings" {"type" "array" "items" {"type" "string"}}
    "changes"  {"type" "array"
                "items" {"type" "object" "additionalProperties" false
                         "required" (into ["op" "workout_id"] (sort (keys (session-properties main))))
                         "properties" (merge {"op" {"type" "string" "enum" ["change" "remove" "add"]}
                                              "workout_id" {"type" "integer"}}
                                             (session-properties main))}}}})

(defn- Adjustment [main]
  [:map
   [:summary :string]
   [:warnings [:vector :string]]
   [:changes [:vector (into [:map [:op [:enum "change" "remove" "add"]] [:workout_id int?]] (session-entries main))]]])

(declare asked back-questions)

(defn adapt-inputs
  "What coach.adapt/signals needs, from the database."
  [ds today]
  (let [monday (season/monday today)
        load   (last (analysis/pmc ds today today))]
    {:today    today
     :acts     (reverse (analysis/activities ds {:from (season/add-days today -42) :to today}))
     :extra    (plan/extras ds (season/add-days today -1) today)
     :asked    (for [k (asked ds "extra:") id (str/split (subs k 6) #",")] (parse-long id))
     :back     (back-questions ds today)
     :ctl      (:ctl load)
     :wellness (analysis/wellness-with-limits ds (season/add-days today -2) today)
     :workouts (plan/workouts ds (season/add-days today -42) (season/add-days monday 13))
     :tsb      (:tsb load)
     :phase    (:phase (plan/week-info ds today))
     :settings (athlete/settings)
     :sport    (athlete/sport)
     :cycle    (cycle-data/adapt-input ds today)}))

(defn adjust-message [ctx today scope-end]
  (with-own-rules
   (str "Adjust the planned sessions from " today " to " scope-end " in response to the signals"
       " (and the athlete's note, if there is one). Change, remove or add sessions only as far as the"
       " signals and the principles justify; leave everything else alone and don't list it."
       " Don't touch sessions before today or ones already done. Never make up missed sessions (Monitoring)."
       " For op change and remove, use the workout_id from plan_in_scope and give the session's new"
       " fields (for remove, its current ones). For op add, use workout_id 0."
       " If nothing should change, return no changes and explain why in the summary.\n\n"
       (json/write-str ctx))
   ctx (concat (:plan_in_scope ctx) (:planned_previous_and_target_weeks ctx)) (:signals ctx)))

(defn- apply-changes
  "The planned sessions in scope as they'd be after accepting every change."
  [workouts changes]
  (let [by-id (into {} (map (juxt :id identity)) workouts)
        after (reduce (fn [m {:keys [op workout_id] :as c}]
                        (case op
                          "change" (update m workout_id merge (select-keys c plan/workout-cols))
                          "remove" (dissoc m workout_id)
                          "add"    (assoc m (keyword (str "new" (count m))) c)))
                      by-id changes)]
    (vals after)))

(defn validate-adjustment
  "Schema check; drops changes that target unknown, finished or the athlete's own sessions or
  fall outside the scope; rule-checks every affected week. A week without a
  change of its own only gets the warnings about lengths, loaded sessions and brick runs
  without their ride that the changes cause.
  `info-of` gives a week's season position (coach.plan/week-info) from its
  Monday, `before` (`rules/before-week`) are the sessions outside the plan in
  scope: done or still proposed."
  [today scope-end response in-scope info-of before]
  (when-let [err (m/explain (Adjustment (:sport before)) response)]
    (throw (ex-info (str "Invalid adjustment from the model: " (pr-str (me/humanize err))) {:response response})))
  (let [open-ids (set (keep #(when (and (= "planned" (:status %)) (not (rules/own? %))) (:id %)) in-scope))
        ok?      (fn [{:keys [op workout_id date]}]
                   (and (<= (compare today date) 0 (compare scope-end date))
                        (or (= op "add") (open-ids workout_id))))
        changes  (mapv with-block-time (filter ok? (:changes response)))
        current  (filter #(#{"planned" "done"} (:status %)) in-scope)
        after    (apply-changes current changes)
        monday   #(season/monday (:date %))
        weeks    (distinct (map monday changes))
        week     (fn [m sessions] (filter #(= m (monday %)) sessions))
        earlier  (fn [m sessions] (rules/add-lengths before (filter #(neg? (compare (:date %) m)) sessions)))
        check    (fn [m] (rules/check-week m (week m after) (merge (rule-opts (info-of m)) (earlier m after)
                                                                 ;; what is before today isn't in scope
                                                                 {:rest-of-week? (neg? (compare m today))})))
        caused   (fn [m]
                   (let [found    (fn [rule sessions]
                                    (rule (week m sessions) (earlier m sessions) (:race_date (info-of m))))
                         new-ones (fn [rule id]
                                    (remove (comp (set (map id (found rule current))) id) (found rule after)))]
                     (concat (map rules/length-warning (new-ones rules/too-long (juxt :kind :date :min)))
                             (map rules/loaded-warning (new-ones rules/too-soon-loaded (juxt :date :session_id)))
                             (map rules/lone-brick-warning
                                  (new-ones (fn [ws _ _] (rules/lone-bricks ws)) (juxt :date :slot))))))]
    {:response (assoc response :changes changes)
     :warnings (vec (distinct (concat (mapcat check weeks)
                                      (when (seq changes)
                                        (mapcat caused (remove (set weeks) (distinct (map monday after))))))))}))

(defn- finish-adjustment!
  "Checks and stores the answer against the plan as it is now: a batch can come back a day after it was sent."
  [ds id sent scope-end ctx response usage]
  (let [today  (last (sort [sent (plan/today)]))
        monday (season/monday sent)
        done    (memoize #(done-lengths ds % monday))
        pending (memoize (fn [k] (mapcat #(pending-sessions ds k % (done k)) [monday (season/add-days monday 7)])))
        before (assoc (rules/before-week (main-sport/of-request ctx) #(concat (done %) (rules/lengths % (pending %))))
                      ;; what is done today is in the plan's own sessions
                      :loaded (concat (done-loaded ds (season/add-days monday -7) (season/add-days today -1))
                                      (rules/loaded (pending :mountain))))
        {:keys [response warnings]} (validate-adjustment today scope-end response (plan/workouts ds today scope-end)
                                                         #(plan/week-info ds %) before)]
    (plan/finish-proposal! ds id {:context ctx :response response :warnings warnings :usage usage})
    (claude/translate-soon! (translate/proposal-texts ds id))))

(claude/register-batch-handler!
 :adjust
 {:done (fn [ds {:keys [id today scope_end ctx]} response usage]
          (finish-adjustment! ds id today scope_end ctx response usage))
  :fail (fn [ds {:keys [id]} msg] (plan/fail-proposal! ds id msg))})

(defn propose-adjustment!
  "Starts an adjustment proposal for today through the end of next week,
  triggered by `signals` (and/or an athlete `note`). Returns its id."
  [ds signals note & [trigger]]
  (let [today     (str (LocalDate/now))
        monday    (season/monday today)
        scope-end (season/add-days monday 13)
        batch?    (ai/batch? :adjust (or trigger :manual))
        id        (plan/create-proposal! ds monday (claude/model-for :adjust)
                                         {:kind "adjust" :scope-end scope-end :signals signals
                                   :delivery (when batch? "batch")})]
    ;; stored at once: another adjustment may take this one's place before the answer is there (`restart!`)
    (when note
      (jdbc/execute! ds ["UPDATE plan_proposals SET context = ? WHERE id = ?"
                         (json/write-str {:athlete_note note}) id]))
    (future
      (try
        (let [in-scope (plan/workouts ds today scope-end)
              fields   (session-fields (athlete/sport) [:id :date :slot :session_id :title :duration_min :distance_km
                                                        :intensity :status])
              ctx      (assoc (context ds monday)
                              :signals (mapv #(select-keys % [:id :severity :message :principle]) signals)
                              :athlete_note note
                              :plan_in_scope (plan/request-rows in-scope fields)
                              :recent_feedback
                              (vec (for [a (analysis/activities ds {:from (season/add-days today -14) :to today})
                                         :when (or (:rpe a) (:garmin_rpe a) (pos? (or (:pain a) 0)) (:note a))]
                                     (select-keys a [:date :name :rpe :garmin_rpe :pain :pain_location :note]))))
              main     (main-sport/of-request ctx)
              opts     (claude-opts main (adjust-message ctx today scope-end) (adjust-schema main)
                                    {:task :adjust :ref (str "proposal " id)})]
          (if batch?
            (claude/submit-batch! ds (assoc opts :data {:id id :today today :scope_end scope-end
                                                 :ctx ctx}))
            (let [{:keys [response usage]} (claude/request opts)]
              (finish-adjustment! ds id today scope-end ctx response usage))))
        (catch Throwable e
          (plan/fail-proposal! ds id (or (ex-message e) (str (class e)))))))
    id))

;; ---------------------------------------------------------------------------
;; Structure for sessions planned before sessions had blocks (once)

(defn- structure-schema [main]
  {"type" "object"
   "additionalProperties" false
   "required" ["workouts"]
   "properties"
   {"workouts" {"type" "array"
                "items" {"type" "object" "additionalProperties" false
                         "required" ["workout_id" "goal" "blocks"]
                         "properties" {"workout_id" {"type" "integer"}
                                       "goal" {"type" "string"}
                                       "blocks" (blocks-schema main)}}}}})

(defn- Structure [main]
  [:map [:workouts [:vector [:map [:workout_id int?] [:goal :string] [:blocks (Blocks main)]]]]])

(defn structure-message [main sessions]
  (str "These sessions are already in the athlete's plan, accepted with only a one-line description. "
       "Don't change them: for each, write its `goal` and `blocks` so they match its description, "
       "duration and intensity exactly, using the workout_id given.\n\n"
       (main-sport/fill main structure-guide) "\n\nSessions as JSON:\n\n" (json/write-str sessions)))

(defn unstructured
  "Planned sessions from `today` on that have no blocks yet."
  [ds today]
  (filterv #(and (= "planned" (:status %)) (nil? (:blocks %)))
           (plan/workouts ds today "9999-12-31")))

(defn structure!
  "Asks Claude for the goal and blocks of the planned sessions that have
  none (coach.workout). Only adds structure; the sessions stay as accepted.
  Returns the number of sessions given a structure."
  [ds today]
  (let [ws (unstructured ds today)]
    (if (empty? ws)
      0
      (let [main     (athlete/sport)
            sessions (mapv #(select-keys % [:id :date :session_id :title :duration_min
                                            :distance_km :intensity :description :reason])
                           ws)
            {:keys [response]} (claude/request (claude-opts main (structure-message main sessions)
                                                            (structure-schema main)
                                                            {:task :structure :ref "structure"}))]
        (when-let [err (m/explain (Structure main) response)]
          (throw (ex-info (str "Invalid structure from the model: " (pr-str (me/humanize err))) {:response response})))
        (let [ids (set (map :id ws))
              n   (count (for [{:keys [workout_id goal blocks]} (:workouts response)
                               :when (and (ids workout_id) (plan/set-structure! ds workout_id goal blocks))]
                           workout_id))]
          (claude/translate-soon! (mapcat (fn [{:keys [goal blocks]}]
                                     (cons goal (concat (map :label blocks) (map :note (mapcat :steps blocks)))))
                                   (:workouts response)))
          n)))))

(defn structure-once!
  "The one-time backfill at dashboard start, in the background; marked done
  in sync_state after it succeeds (a failure is retried at the next start)."
  [ds]
  (when-not (or (db/get-state ds :structure_backfill) (costs/credits-out ds) (costs/limit-reached ds))
    (future
      (try
        (let [n (structure! ds (str (LocalDate/now)))]
          (db/set-state! ds :structure_backfill (str (LocalDate/now)))
          (when (pos? n) (println "Added blocks to" n "planned sessions")))
        (catch Throwable e
          (println "Session structure backfill failed:" (or (ex-message e) (class e))))))))


(defn- seen? [ds k] (seq (db/query ds ["SELECT 1 FROM adapt_signals WHERE key = ?" k])))

(def horizon-weeks "Weeks after the current one that are kept planned." 2)

(defn- retry? [p]
  ;; a failed proposal is retried after a while, not on every sync
  (and (= "failed" (:status p))
       (.isBefore (java.time.Instant/parse (:updated_at p))
                  (.minus (java.time.Instant/now) (Duration/ofHours 6)))))

(defn- plan-again?
  "Whether a week with no sessions left gets a new proposal, given its latest
  proposal `p`: none yet, withdrawn, failed a while ago, or reviewed with
  something accepted whose sessions were cancelled since (a new season plan,
  an adjustment). Not while one is running or still has items to review, and
  not when the athlete turned the last one down (nothing accepted). Stretching
  routines don't count: they aren't sessions."
  [p]
  (let [decisions (map :decision (remove stretching/stretch? (:items p)))]
    (or (nil? p)
        (= "withdrawn" (:status p))
        (retry? p)
        (and (#{"open" "closed"} (:status p))
             (not-any? #{"pending"} decisions)
             (some #{"accepted" "edited"} decisions)))))

(defn weeks-to-plan
  "The next `horizon-weeks` weeks after the current one (up to race week,
  or to the end of a block without a race)
  with no sessions planned (the athlete's own don't count) and nothing proposed for them (see plan-again?)."
  [ds today]
  (let [m   (season/monday today)
        end (season/last-monday (plan/current-season ds))]
    (vec (for [i (range 1 (inc horizon-weeks))
               :let [mo (season/add-days m (* 7 i))
                     p  (plan/latest-proposal ds mo)]
               :when (and end (<= (compare mo end) 0)
                          (every? rules/own? (plan/workouts ds mo (season/add-days mo 6)))
                          (plan-again? p))]
           mo))))

(defn- asked
  "Keys of signals starting with `prefix` that had a suggestion. One whose request failed asks again."
  [ds prefix]
  (map :key (db/query ds ["SELECT s.key FROM adapt_signals s LEFT JOIN plan_proposals p ON p.id = s.proposal_id
                           WHERE substr(s.key, 1, ?) = ? AND s.proposal_id IS NOT NULL
                             AND coalesce(p.status, '') <> 'failed'"
                          (count prefix) prefix])))

(defn- back-questions
  "Own sessions that are off, lighter or moved after the days around them were fitted to them: [{:key :id :date}], from
  `today` on and without an answer yet. Kept in `adapt_signals` without a proposal, as the plan no longer shows them."
  [ds today]
  (for [{:keys [key]} (db/query ds ["SELECT s.key FROM adapt_signals s
                                     LEFT JOIN plan_proposals p ON p.id = s.proposal_id
                                     WHERE s.key LIKE 'back:%' AND (s.proposal_id IS NULL OR p.status = 'failed')"])
        :let [[_ id date] (str/split key #":")]
        :when (<= (compare today date) 0)]
    {:key key :id (parse-long id) :date date}))

(defn- mark-seen!
  "Remembers that proposal `proposal-id` answers `sigs`. Of an own session only its last version counts: changed back,
  it asks again."
  [ds sigs proposal-id today]
  (doseq [{:keys [key workout_id]} sigs]
    (when (str/starts-with? key "own:")
      (jdbc/execute! ds ["DELETE FROM adapt_signals WHERE key LIKE ? AND key <> ?" (str "own:" workout_id ":%") key]))
    (jdbc/execute! ds ["INSERT INTO adapt_signals (key, proposal_id, first_seen) VALUES (?, ?, ?)
                        ON CONFLICT(key) DO UPDATE SET proposal_id = excluded.proposal_id"
                       key proposal-id today])))

(defn- own-signal? [s] (= "own-session" (some-> (:id s) name)))

(defn- asks-once? [s] (or (own-signal? s) (= :extra (:id s))))

(defn- answered? [ds s] (some #{(:key s)} (asked ds (:key s))))

(defn open-signals
  "`adapt/signals` as shown and sent with a request. Extra training asks once: after its suggestion it is gone."
  [ds today]
  (remove #(and (asks-once? %) (answered? ds %)) (adapt/signals (adapt-inputs ds today))))

(defn replan!
  "The athlete asks for an adjustment, with a `note` or without: it answers every open signal. Returns its id."
  [ds note]
  (let [today (season/today)
        sigs  (filter :trigger? (open-signals ds today))
        id    (propose-adjustment! ds sigs note)]
    (mark-seen! ds (filter asks-once? sigs) id today)
    id))

(defn- open-adjustments [ds]
  (map #(plan/proposal ds (:id %)) (filter #(= "adjust" (:kind %)) (plan/open-proposals ds))))

(defn- restart!
  "One adjustment in place of those still open or being made: the page shows only the newest, and one left behind would
  hold up every automatic one. It answers what is open about own sessions and extra training now, and takes along the
  other signals and the note of the old ones of the last day, and the days after an own session done meanwhile.
  Returns its id, or nil when nothing is left to ask."
  [ds today]
  (let [olds  (vec (open-adjustments ds))
        since (season/add-days today -1)
        ;; "sick since yesterday" is over some day
        fresh (let [day-ago (str (.minus (Instant/now) (Duration/ofDays 1)))]
                (filter #(neg? (compare day-ago (:created_at %))) olds))
        done  (into #{} (comp (filter #(and (= "done" (:status %)) (<= (compare since (:date %)) 0))) (map :id))
                    (plan/workouts ds since today))
        note  (some #(:note (first (db/query ds ["SELECT json_extract(context, '$.athlete_note') AS note
                                                  FROM plan_proposals WHERE id = ?" (:id %)]))) fresh)
        along (distinct (remove #(and (own-signal? %) (not (done (:workout_id %)))) (mapcat :signals fresh)))]
    (doseq [{:keys [id]} olds]
      (plan/withdraw-proposal! ds id)
      (jdbc/execute! ds ["DELETE FROM adapt_signals WHERE proposal_id = ? AND key LIKE 'own:%'" id])
      (jdbc/execute! ds ["UPDATE adapt_signals SET proposal_id = NULL WHERE proposal_id = ? AND key LIKE 'back:%'" id]))
    (let [sigs (filter asks-once? (open-signals ds today))]
      (when (or (seq sigs) (seq along) note)
        (let [new (propose-adjustment! ds (into (vec sigs) along) note)]
          (mark-seen! ds sigs new today)
          (doseq [{:keys [id]} olds]
            (jdbc/execute! ds ["UPDATE adapt_signals SET proposal_id = ? WHERE proposal_id = ?" new id]))
          new)))))

(defn- own-date
  "The date in an `own:` key, nil for any other."
  [k]
  (when (some-> k (str/starts-with? "own:")) (nth (str/split k #":") 2)))

(defn- fitted-to
  "[key proposal-id]: the version of own session `id` that the days around it were last fitted to, by its signal in the
  newest adjustment of which the athlete accepted something. A `back:` key means that they went back to normal."
  [ds id]
  (->> (db/query ds ["SELECT id FROM plan_proposals WHERE kind = 'adjust' AND signals LIKE '%own-session%'
                      ORDER BY id DESC"])
       (map #(plan/proposal ds (:id %)))
       (filter (fn [p] (some #(#{"accepted" "edited"} (:decision %)) (:items p))))
       (some (fn [p] (let [ks (map :key (filter #(= id (:workout_id %)) (:signals p)))]
                       (when-let [k (or (some #(when (str/starts-with? % "own:") %) ks) (first ks))]
                         [k (:id p)]))))))

(defn suggest-around!
  "After the athlete added, changed, skipped or removed own session `id`: starts the adjustment of the days around it if
  it is heavy enough (`adapt/signals`) and they aren't fitted to it already. `removed` is the session as it was when it
  is gone, `was` when it was changed. Where it is gone, lighter or on another day, an undecided suggestion for it is
  taken back; how its old days go back is asked only if they had been fitted to it: some of a suggestion was accepted,
  or the coach had planned with it. Returns the proposal's id, or nil."
  [ds id & [removed was]]
  (let [today (season/today)
        w     (when-not removed (plan/workout ds id))]
    (when (and (claude/api-key?) (athlete/content)
               (not (and w was (= (adapt/own-key w) (adapt/own-key was)))))
      (let [inputs  (adapt-inputs ds today)
            signal? (fn [in] (boolean (some #(and (= id (:workout_id %)) (str/starts-with? (:key %) "own:"))
                                            (adapt/signals in))))
            heavy?  (and w (signal? inputs))
            key     (when w (adapt/own-key w))
            old     (or removed was)
            left?   (and old (or removed (not= (:date old) (:date w)) (not heavy?)))
            ;; the old version was heavy, whenever the coach planned
            weighed? (and left? (signal? (update inputs :workouts
                                                 #(conj (vec (remove (comp #{id} :id) %))
                                                        (assoc old :updated_at "9999")))))
            around? (and weighed? (some #(and (not (rules/own? %)) (= "planned" (:status %)) (adapt/near? old %)
                                              (pos? (compare (str (:created_at %)) (str (:updated_at old)))))
                                        (:workouts inputs)))
            [fitted fitted-by] (fitted-to ds id)
            back?   (and weighed? (or around? (= (:date old) (own-date fitted))))]
        (when-not (and w (some #{key} (asked ds key)))
          (jdbc/execute! ds ["DELETE FROM adapt_signals WHERE key LIKE ?" (str "own:" id ":%")])
          (when heavy?
            (jdbc/execute! ds ["DELETE FROM adapt_signals WHERE key = ?" (str "back:" id ":" (:date w))])
            (when (= key fitted) ; changed back to what the days are fitted to
              (jdbc/execute! ds ["INSERT INTO adapt_signals (key, proposal_id, first_seen) VALUES (?, ?, ?)"
                                 key fitted-by today])))
          (when back?
            (jdbc/execute! ds ["INSERT INTO adapt_signals (key, proposal_id, first_seen) VALUES (?, NULL, ?)
                                ON CONFLICT(key) DO UPDATE SET proposal_id = NULL"
                               (str "back:" id ":" (:date old)) today]))
          (when (or back? (and heavy? (not= key fitted))
                    (some #(= id (:workout_id %)) (remove #(and (not heavy?) (str/starts-with? (str (:key %)) "back:"))
                                                          (mapcat :signals (open-adjustments ds)))))
            (restart! ds today)))))))

(defonce ^:private plan-ahead-lock (Object.))

(defn plan-ahead!
  "Keeps the weeks after the current one proposed, once a season plan exists:
  the next two weeks at first, then each Monday the new second week. Returns
  the ids of the proposals it started."
  [ds]
  (locking plan-ahead-lock
    (let [ms (when (and (claude/api-key?) (athlete/content) (plan/latest-season-plan ds "ready"))
               (weeks-to-plan ds (str (LocalDate/now))))]
      (if (seq ms) (propose-weeks! ds ms :auto) []))))

(defn check!
  "Runs after each sync. New triggering signals start one adjustment proposal
  (at most one a day, and not while another adjustment awaits review). Then
  the weeks ahead are proposed (plan-ahead!)."
  [ds]
  (let [today   (str (LocalDate/now))
        sigs    (adapt/signals (adapt-inputs ds today))
        new     (filter #(and (:trigger? %) (not (if (asks-once? %) (answered? ds %) (seen? ds (:key %))))) sigs)
        open    (plan/open-proposals ds)
        adjust-today? (seq (db/query ds
                                     ["SELECT 1 FROM plan_proposals WHERE kind = 'adjust' AND substr(created_at, 1, 10) = ?" today]))
        proposed (atom [])]
    (when (and (seq new) (claude/api-key?) (athlete/content) (not adjust-today?)
               (not-any? #(= "adjust" (:kind %)) open))
      (let [id (propose-adjustment! ds new nil :auto)]
        (mark-seen! ds new id today)
        (swap! proposed conj id)))
    (swap! proposed into (plan-ahead! ds))
    {:signals sigs :proposed @proposed}))
