(ns coach.adapt
  "Signals that the plan should adapt (training-principles.md: Monitoring, Load & recovery),
  computed in code from recent activities, feedback, wellness and the plan.
  A triggering signal leads to an adjustment proposal; the athlete decides."
  (:require [clojure.string :as str]
            [coach.analysis :as analysis]
            [coach.cycle :as cycle]
            [coach.i18n :refer [t]]
            [coach.main-sport :as main-sport]
            [coach.metrics :as m]
            [coach.plan-rules :as rules]
            [coach.season :as season]
            [coach.sport :as sport]))

(def drift-max "HR drift of a long session (decoupling, %) above which the next one shouldn't grow (Monitoring)." 8)

(defn- longer?
  "Whether planned session `w` is longer than activity `a`: a run by distance, a ride by time. A ride is recorded
  without its stops, so only more than 10 min count (d)."
  [w a]
  (if (= :ride (rules/kind w))
    (> (* 60 (or (:duration_min w) 0)) (+ 600 (analysis/active-secs a)))
    (> (or (:distance_km w) 0) (/ (or (:distance_m a) 0) 1000.0))))

;; Menstrual cycle (planner/cycle-rules): symptoms soften a hard day; irregular cycles are a flag, not a diagnosis.
(defn- cycle-signals [today monday {:keys [log flags]} workouts]
  (let [recent (filter #(>= (compare (:date %) (season/add-days today -1)) 0) log)
        worst  (reduce max 0 (map cycle/severity recent))
        hard   (filter #(and (= "planned" (:status %)) (rules/key-session? %)
                             (<= 0 (compare (:date %) today)) (<= (compare (:date %) (season/add-days today 2)) 0))
                       workouts)]
    (concat
     (when (and (>= worst 2) (seq hard))
       [{:key (str "cycle-symptoms:" today) :id :cycle-symptoms :severity :info :trigger? true
         :principle "Menstrual cycle"
         :message (t "Moderate or severe cycle symptoms logged: soften or move the hard session in the next 2 days if you don't feel up to it")}])
     (when (some #{:missed-period :irregular :infrequent :short-cycles :prolonged} flags)
       [{:key (str "cycle-irregular:" monday) :id :cycle-irregular :severity :warn :trigger? false
         :principle "Menstrual cycle"
         :message (t "Your periods have been missing or irregular: low energy availability can be a cause (REDs), worth talking to a doctor")}])
     (when (some #{:heavy-bleeding} flags)
       [{:key (str "cycle-heavy:" monday) :id :cycle-heavy :severity :info :trigger? false
         :principle "Menstrual cycle"
         :message (t "Heavy bleeding in your recent periods: iron deficiency is common then, consider a ferritin check with your doctor")}]))))

(defn- part-signals
  "The signals about `part`, one of the main sport's `main-sport/parts`, with its own texts, limits and settings: lists
  under :too-hard, :drift, :high-rpe and :fitter. `ctx` as for `signals`, with :planned-by-act, activity id -> the
  workout it was, and :hard?, whether a workout was hard or part of a hard brick. In a sport made of several the key
  names the part, or one sport's signal would hide the other's."
  [part {:keys [today acts workouts settings planned-by-act hard?] main :sport}]
  (let [{:keys [long-from-min volume-kinds steady-kind]} (main-sport/of part)
        texts      (main-sport/part-texts main part)
        steady-hr  (:steady_hr (main-sport/part-settings main part settings))
        suffix     (when (main-sport/combined? main) (str ":" (name part)))
        long-s     (* 60 long-from-min)
        ours?      #(sport/trains-any? volume-kinds (:sport %))
        ;; drift and efficiency come from pace or power, which hikes, ski tours and swims don't have
        steady?    #(sport/trains? steady-kind (:sport %))
        secs       #(analysis/training-secs main %)
        monday     (season/monday today)
        week-ago   (season/add-days today -7)
        recent     (filter #(>= (compare (:date %) week-ago) 0) acts)
        session-of #(when-let [w (planned-by-act (:id %))] (or (rules/session w) {}))
        easy?      #(and (ours? %) (if-let [planned (session-of %)] (:easy? planned) (< (secs %) long-s)))
        long?      #(and (ours? %) (or (:long? (session-of %)) (>= (secs %) long-s)))
        too-hard   (filter #(and steady-hr (<= (compare monday (:date %)) 0) (easy? %)
                                 (:avg_hr %) (> (:avg_hr %) steady-hr)) acts)
        last-long  (last (filter #(and (long? %) (steady? %)) recent))
        upcoming-long (filter #(and (= "planned" (:status %)) (rules/long? %) (= steady-kind (rules/kind %))
                                    (>= (compare (:date %) today) 0))
                              workouts)
        high-rpe   (filter #(and (or (easy? %) (long? %)) (not (some-> (planned-by-act (:id %)) hard?))
                                 (some-> (analysis/effective-rpe %) (>= 8))) recent)
        ef-of      (fn [from to] (m/mean (keep #(when (and (easy? %) (steady? %) (<= (compare from (:date %)) 0)
                                                    (neg? (compare (:date %) to)))
                                                 (:ef %))
                                             acts)))
        ef-now     (ef-of (season/add-days today -21) (season/add-days today 1))
        ef-before  (ef-of (season/add-days today -42) (season/add-days today -21))]
    {:too-hard
     (when (seq too-hard)
       [{:key (str "easy-hard:" monday ":" (min 3 (count too-hard)) suffix) :id :easy-too-hard
         :severity (if (>= (count too-hard) 3) :warn :info) :trigger? (>= (count too-hard) 3)
         :principle "Monitoring"
         :message (if (= 1 (count too-hard))
                    (t (:too-hard-1 texts) steady-hr)
                    (t (:too-hard texts) (count too-hard) steady-hr))}])
     :drift
     (when (and last-long (:decoupling last-long) (> (:decoupling last-long) drift-max))
       [{:key (str "drift:" (:id last-long) suffix) :id :long-drift :severity :warn
         :trigger? (boolean (some #(longer? % last-long) upcoming-long))
         :principle "Monitoring"
         :message (t (:drift texts)
                     (:date last-long) (format "%.1f" (double (:decoupling last-long))))}])
     :high-rpe
     (for [a high-rpe]
       {:key (str "rpe-high:" (:id a) suffix) :id :rpe-high :severity :warn :trigger? true :principle "Monitoring"
        :message (t (:high-rpe texts)
                    (Math/round (double (analysis/effective-rpe a))) (:date a))})
     :fitter
     (when (and ef-now ef-before (> ef-now (* 1.05 ef-before)))
       [{:key (str "ef-up:" monday suffix) :id :fitter :severity :info :trigger? false :principle "Zones"
         :message (t (:fitter texts) (format "%.0f" (* 100 (- (/ ef-now ef-before) 1))))}])}))

(defn own-key
  "The key of own session `w`'s signal: a change of its day, half of the day, sport, effort or minutes is a new
  question."
  [w]
  (str "own:" (str/join ":" (map w [:id :date :slot :session_id :duration_min]))))

(defn near?
  "Whether planned session `w` lies where own session `own` matters: in its week or up to 3 days after it."
  [own w]
  (or (= (season/monday (:date own)) (season/monday (:date w)))
      (<= 0 (season/days-between (:date own) (:date w)) 3)))

(def extra-min-load "Load (TSS) an extra session has at least before the days around it are looked at again (d)." 30)

(defn- extra-signals
  "Extra training as heavy as the athlete's average day (`ctl`) or more, while the coach still has sessions planned to
  adapt: own sessions still ahead, with sessions in their week or the 3 days after that the coach planned before they
  were added, and what was recorded today or yesterday without a plan (`extra`, `plan/extra-of`), except the activities
  in `asked`, which have had their suggestion; and own sessions that are no longer what the days around them were fitted
  to (`back`, `planner/back-questions`). An own session that went about as planned isn't extra twice."
  [{:keys [today workouts extra asked back ctl]}]
  (let [limit  (max extra-min-load (or ctl 0))
        ahead  (filter #(and (= "planned" (:status %)) (>= (compare (:date %) today) 0)) workouts)
        coming (remove rules/own? ahead)
        older? (fn [w own] (neg? (compare (str (:created_at w)) (str (:updated_at own)))))]
    (when (seq coming)
      (concat
       (for [{:keys [key id date]} back]
         {:key key :id :own-session :workout_id id :severity :info :trigger? true :principle "Load & recovery"
          :message (t "Your own session on {0} is off, lighter or on another day now: see if the days around it can go back to normal"
                      date)})
       (for [[_ day] (sort-by key (group-by :date (filter rules/own? ahead)))
             :when (>= (reduce + (map rules/own-load day)) limit) ; a day's sessions count together
             w day
             :let [load (rules/own-load w)]
             :when (some #(and (near? w %) (older? % w)) coming)]
         {:key (own-key w) :id :own-session
          :workout_id (:id w) :severity :info :trigger? true :principle "Load & recovery"
          :message (t "You added a session of your own on {0} ({1} min, about {2} TSS): fit the days around it"
                      (:date w) (:duration_min w) (Math/round (double load)))})
       (for [[date as] (sort-by key (group-by :date (remove (comp (set asked) :id) extra)))
             :let [as-meant? #(and (:workout_id %) (not (#{:long :hard} (:deviation %))))
                   load      (reduce + 0 (keep :tss (remove as-meant? as)))]
             :when (and (<= (compare (season/add-days today -1) date) 0) (>= load limit))]
         {:key (str "extra:" (str/join "," (sort (map :id as)))) :id :extra :severity :info :trigger? true :principle "Load & recovery"
          :message (t "Extra training on {0} that wasn't planned ({1} TSS): fit the days after it"
                      date (Math/round (double load)))})))))

(defn signals
  "All current signals. Each is {:key :id :severity (:info :warn :high)
  :trigger? :message :principle}. `key` is stable per occurrence, so the same
  signal never triggers twice.
  `ctx`: {:today :acts (last 6 weeks, newest last, with metrics/feedback)
          :wellness (last 3 days, oldest first) :workouts (from 6 weeks back, like
          :acts, to the end of next week, with status) :tsb :phase (season plan, or nil)
          :ctl :extra (the activities of :acts that were extra, `plan/extra-of`) :asked (IDs)
          :settings (the athlete's thresholds: :steady_hr :rhr_high, athlete.md: Baselines; a
          signal without its threshold is skipped) :sport (the main sport, nil: running; easy, long and hard
          sessions and missed minutes are those of this sport, for a mountain athlete runs too, for a triathlete
          those of each part, `part-signals`, and the missed minutes of all together)
          :cycle {:log (the last days' cycle log rows) :flags (coach.cycle/flags)}, only when cycle tracking is on}"
  [{:keys [today acts wellness workouts tsb settings cycle] main :sport :as ctx}]
  (let [{:keys [texts volume-kinds]} (main-sport/of main)
        monday     (season/monday today)
        planned-by-act (into {} (keep #(when (:activity_id %) [(:activity_id %) %])) workouts)
        together   (rules/together workouts)
        ;; a hard ride that was skipped doesn't make the run after it hard
        hard?      (rules/part-of-hard (filter #(= "done" (:status %)) workouts))
        by-part    (mapv #(part-signals % (assoc ctx :planned-by-act planned-by-act :hard? hard?))
                         (main-sport/parts main))
        rated-keys (filter #(and (sport/trains-any? volume-kinds (:sport %))
                                 (some-> (planned-by-act (:id %)) hard?) (analysis/effective-rpe %)
                                 (>= (compare (:date %) (season/add-days today -14)) 0))
                           acts)
        ;; the ride and the run of a brick are one session
        rated-sessions (partition-by #(or (together (planned-by-act (:id %))) (:id %)) rated-keys)
        low-rpe    (filter (fn [as] (every? #(<= (analysis/effective-rpe %) 3) as)) (take-last 2 rated-sessions))
        pain       (filter #(and (pos? (or (:pain %) 0)) (>= (compare (:date %) (season/add-days today -3)) 0)) acts)
        last2      (take-last 2 wellness)
        hrv-bad    (and (= 2 (count last2))
                        (every? #(#{"UNBALANCED" "LOW"} (some-> (:hrv_status %) str/upper-case)) last2))
        rhr-high   (:rhr_high settings)
        rhr-bad    (and rhr-high (= 2 (count last2)) (every? #(some-> (:rhr %) (>= rhr-high)) last2))
        nights-over  (fn [value limit over?]
                       (and (= 2 (count last2))
                            (every? #(and (value %) (limit %) (over? (value %) (limit %))) last2)))
        resp-high    (nights-over :resp_sleep :resp_limit >=)
        spo2-low     (nights-over :spo2_avg :spo2_floor <=)
        this-week  (filter #(<= (compare monday (:date %)) 0 (compare (season/add-days monday 6) (:date %))) workouts)
        ;; an own session that was dropped is no hole in the coach's plan
        missed     (filter #(and (= "missed" (:status %)) (not (rules/own? %))) this-week)
        planned-min (fn [ws] (rules/minutes (filter #(volume-kinds (rules/kind %)) ws)))
        week-min   (planned-min (remove rules/own? this-week))
        missed-min (planned-min missed)]
    (vec
     (concat
      (mapcat :too-hard by-part)
      (mapcat :drift by-part)
      (mapcat :high-rpe by-part)
      (when (= 2 (count low-rpe))
        [{:key (str "rpe-low:" (str/join "," (map :id (apply concat low-rpe)))) :id :too-easy :severity :info
          :trigger? true :principle "Load & recovery"
          :message (t "The last two key sessions felt easy (RPE ≤ 3): room to progress within the rules")}])
      (for [a pain]
        {:key (str "pain:" (:id a)) :id :pain :severity :high :trigger? true :principle "Monitoring"
         :message (t "Pain reported after {0} ({1}){2} - stop what provokes it, use a pain-free low-impact substitute; see a professional if it lasts over a week"
                     (:name a) (:date a) (or (some->> (:pain_location a) (str ": ")) ""))})
      (when hrv-bad
        [{:key (str "hrv:" (:date (last last2))) :id :hrv-unbalanced :severity :warn :trigger? true
          :principle "Monitoring"
          :message (t "HRV unbalanced or low for 2 days: rest of the week as recovery, plan next week lower")}])
      (when rhr-bad
        [{:key (str "rhr:" (:date (last last2))) :id :rhr-high :severity :warn :trigger? true :principle "Monitoring"
          :message (t "Resting HR {0} or higher for 2 days: swap hard sessions for easy ones or rest" rhr-high)}])
      (when resp-high
        [{:key (str "resp:" (:date (last last2))) :id :resp-high :severity :warn :trigger? true
          :principle "Monitoring"
          :message (t "Breathing rate in your sleep has been above your normal for 2 nights: keep it easy and watch for illness")}])
      (when spo2-low
        [{:key (str "spo2:" (:date (last last2))) :id :spo2-low :severity :info :trigger? false
          :principle "Monitoring"
          :message (t "Blood oxygen in your sleep has been below your normal for 2 nights (altitude, illness or a loose watch can do this)")}])
      (for [w missed :when (rules/key-session? w)]
        {:key (str "missed:" (:id w)) :id :missed-key :severity :warn :trigger? true :principle "Monitoring"
         :message (t "Missed {0} ({1}) on {2}: move it only if the hard/easy spacing holds, or drop it - never make it up"
                     (:title w) (:session_id w) (:date w))})
      (when (and (pos? week-min) (> missed-min (* 0.3 week-min)))
        [{:key (str "missed-vol:" monday) :id :missed-volume :severity :warn :trigger? true :principle "Monitoring"
          :message (t (:missed texts) (long missed-min) (long week-min))}])
      (extra-signals ctx)
      (mapcat :fitter by-part)
      (cycle-signals today monday cycle workouts)
      (when (and tsb (< tsb -30))
        [{:key (str "tsb:" today) :id :deep-fatigue :severity :info :trigger? false :principle "trend"
          :message (t "Form (TSB) is {0}: recorded load is high" (Math/round (double tsb)))}])))))
