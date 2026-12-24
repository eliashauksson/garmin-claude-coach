(ns coach.plan-rules
  "Checks a proposed or planned week against training-principles.md (Load &
  recovery, Intensity distribution, ADS, Strength / ME, Running: Progression,
  Cycling: Replaces in GENERAL, Plan procedure step 7) and the athlete's overrides in athlete.md. Pure;
  returns warnings, it never rejects - the athlete decides. What differs between
  main sports comes from coach.main-sport."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t tk]]
            [coach.main-sport :as main-sport]
            [coach.season :as season]))

(def sessions
  "Session library (principles: Running › Sessions, Cycling › Sessions, Strength / ME, Testing,
  Cross-training). Which of them an athlete is offered: `main-sport/sports`.
  id -> {:label :kind (:run :strength :hike :ride) and flags}:
  :hard?   a quality session; counts toward the weekly hard-session limit
  :z3?     Z3-Z5 work, not allowed with ADS
  :long?   a long session (next day easy, spacing and long-session checks)
  :key?    needs fresh legs although not hard (tests)
  :b2b?    the second day of a back-to-back; may follow a long day
  :race-sim? exempt from the run-length check
  :test?   a test; exempt from the ADS check
  :heavy-legs? max strength / ME for the legs: not within 48 h before a key
           session, not in the final 10 days
  :easy?   easy effort (Rec-Z2)
  :rest?   so easy that a day with nothing else counts as a rest day"
  {"REC"         {:label "Recovery run" :kind :run :easy? true :rest? true}
   "EASY"        {:label "Easy run" :kind :run :easy? true}
   "EASY_ST"     {:label "Easy run + strides" :kind :run :easy? true}
   "HILL_SPRINT" {:label "Easy run + hill sprints" :kind :run :easy? true}
   "DOWNHILL"    {:label "Downhill conditioning" :kind :run :easy? true}
   "LONG"        {:label "Long run" :kind :run :long? true :easy? true}
   "B2B"         {:label "Back-to-back run (day after a long run)" :kind :run :long? true :b2b? true :easy? true}
   "LONG_RP"     {:label "Long run with race-pace blocks" :kind :run :long? true :hard? true}
   "RACE_PACE"   {:label "Race-pace intervals" :kind :run :hard? true}
   "TEMPO"       {:label "Tempo (Z3)" :kind :run :hard? true :z3? true}
   "THR"         {:label "Threshold (Z4)" :kind :run :hard? true :z3? true}
   "VO2"         {:label "VO2max intervals (Z5)" :kind :run :hard? true :z3? true}
   "HILL_REP"    {:label "Hill repeats / uphill ME" :kind :run :hard? true :z3? true}
   "RACE_SIM"    {:label "Race simulation (several runs with breaks)" :kind :run :long? true :race-sim? true}
   "AET_TEST"    {:label "AeT drift test" :kind :run :key? true :test? true}
   "LT_TEST"     {:label "LT test (30 min time trial)" :kind :run :hard? true :z3? true :test? true}
   "HIKE"        {:label "Hike / time on feet" :kind :hike :easy? true}
   "RIDE"        {:label "Easy ride" :kind :ride :easy? true}
   "RIDE_REC"    {:label "Recovery ride (Rec-Z1)" :kind :ride :easy? true :rest? true}
   "RIDE_LONG"   {:label "Long ride (Z1-Z2)" :kind :ride :long? true :easy? true}
   "RIDE_LONG_RP" {:label "Long ride with race-pace blocks" :kind :ride :long? true :hard? true}
   "RIDE_TEMPO"  {:label "Tempo ride (Z3)" :kind :ride :hard? true :z3? true}
   "RIDE_THR"    {:label "Threshold intervals on the bike (Z4)" :kind :ride :hard? true :z3? true}
   "RIDE_VO2"    {:label "VO2max intervals or sprints on the bike (Z5)" :kind :ride :hard? true :z3? true}
   "RIDE_AET_TEST" {:label "AeT drift test on the bike" :kind :ride :key? true :test? true}
   "RIDE_FTP_TEST" {:label "FTP / LT test on the bike (20 min all-out)" :kind :ride :hard? true :z3? true :test? true}
   "GYM_LOWER"   {:label "Gym: lower body (max strength / ME)" :kind :strength :heavy-legs? true}
   "GYM_UPPER"   {:label "Gym: upper body + core" :kind :strength}
   "GYM_MAINT"   {:label "Gym: short maintenance" :kind :strength}})

(defn session-ids
  "The IDs Claude may use for an athlete of main sport `sport`, sorted."
  [sport]
  (sort (:sessions (main-sport/of sport))))

(defn- flag [w k] (get-in sessions [(:session_id w) k]))

(defn kind [w] (flag w :kind))
(defn hard? [w] (boolean (flag w :hard?)))
(defn long? [w] (boolean (flag w :long?)))

(defn key-session?
  "Hard, long or test sessions: they need fresh legs and are followed by an
  easy day (Load & recovery)."
  [w]
  (boolean (or (hard? w) (long? w) (flag w :key?))))

(defn session-guide
  "The session IDs of `sport`, for Claude's prompts."
  [sport]
  (str/join "\n" (for [id (session-ids sport)] (str "- " id ": " (:label (sessions id))))))

(defn minutes [ws] (reduce + 0 (keep :duration_min ws)))

(defn lengths
  "The sessions of kind `k` among `ws` that have a duration, as [{:date :min}], none already done (what was recorded
  counts instead). A race simulation is marked :race-sim?: it counts in the week's time, not in the length check."
  [k ws]
  (for [{:keys [date duration_min status] :as w} ws
        :when (and (= k (kind w)) (not= "done" status) duration_min (pos? duration_min))]
    (cond-> {:date date :min duration_min}
      (flag w :race-sim?) (assoc :race-sim? true))))

(defn longest-before
  "Minutes of the longest of `before` [{:date :min}] on the 1 to 30 days before `date`, without race simulations, or nil."
  [before date]
  (some->> before
           (remove :race-sim?)
           (filter #(<= 1 (season/days-between (:date %) date) 30))
           (map :min) seq (apply max)))

(defn- run-length-limit
  "The longest a run may be, in minutes, after a longest of `longest`: +10%, at least +5 and at most +30 min (d)."
  [longest]
  (min (+ longest 30) (max (+ longest 5) (* 11/10 longest))))

(def ^:private length-checks
  "Kind of session -> :before, where `check-week` is given the earlier ones; :limit, from the longest of the 30 days
  before to the longest allowed; :text, the warning."
  {:run  {:before :runs
          :limit  run-length-limit
          :text   (tk "The run on {0} is {1} min, over the limit of {2} min: the longest run of the 30 days before is {3} min (Running: Progression).")}
   :ride {:before :rides
          :limit  #(+ 20 %)
          :text   (tk "The ride on {0} is {1} min, over the limit of {2} min: the longest ride of the 30 days before is {3} min (Cycling: Replaces in GENERAL).")}})

(defn before-week
  "What a week is checked against, for `check-week` and `too-long`: {:sport :runs}, for a cyclist :rides too.
  `earlier` gives the sessions of a kind before the week, [{:date :min}]."
  [sport earlier]
  (into {:sport sport} (for [k (main-sport/kinds sport)]
                         [(get-in length-checks [k :before]) (earlier k)])))

(defn week-before-min
  "Minutes of the main sport in `before` (`before-week`) on the seven days before `monday`, rounded once: a recorded
  session has its :secs, so the sum is that of `planner/week-summary`."
  [before monday]
  (let [k (:kind (main-sport/of (:sport before)))]
    (->> (get before (get-in length-checks [k :before]))
         (filter #(<= 1 (season/days-between (:date %) monday) 7))
         (map #(or (:secs %) (* 60 (:min %))))
         (reduce + 0)
         (#(Math/round (/ % 60.0))))))

(defn add-lengths
  "`before` (`before-week`) with the sessions `ws` that come before the week too."
  [before ws]
  (reduce (fn [m k] (update m (get-in length-checks [k :before]) concat (lengths k ws)))
          before (main-sport/kinds (:sport before))))

(defn too-long
  "The sessions of `workouts` that are too long for the 30 days before them (`before-week`, and the week's own):
  runs, and for a cyclist rides, as [{:kind :date :min :limit :longest}].
  Easy ones count too; one without any before it isn't checked, nor is one on the day of the race."
  [workouts before race-date]
  (let [checked (remove #(and race-date (= race-date (:date %))) workouts)
        all     (add-lengths before checked)]
    (for [k (main-sport/kinds (:sport before))
          :let [{:keys [limit] earlier :before} (length-checks k)]
          {:keys [date] mins :min} (sort-by :date (remove :race-sim? (lengths k checked)))
          :let [longest (longest-before (earlier all) date)
                most    (some-> longest limit)]
          :when (and most (> mins most))]
      {:kind k :date date :min mins :limit (long most) :longest (long longest)})))

(defn length-warning [{:keys [date limit longest] mins :min k :kind}]
  (t (get-in length-checks [k :text]) date mins limit longest))

(defn- volume-warnings
  "The main sport's time against last week's (after a recovery week, the last normal one's), and its longest long session against the athlete's cap and the week."
  [workouts {:keys [sport prev settings]}]
  (let [{:keys [total long-limit texts] main :kind} (main-sport/of sport)
        {:keys [run_increase_pct long_run_max_min]} settings
        ours      (filter #(= main (kind %)) workouts)
        mins      (minutes ours)
        base      (get prev (keyword total))
        endurance (minutes (filter #(#{:run :hike :ride} (kind %)) workouts))
        longest   (apply max 0 (keep :duration_min (filter #(and (long? %) (not (flag % :race-sim?))) ours)))
        most      (long-limit endurance)
        ;; back up to a level already held: +20%; above it the athlete's limit, else 10% (d)
        cap       (if (<= mins (or (:peak_min prev) 0)) 20 (or run_increase_pct 10))]
    [(when (and base (pos? base) (> mins (* (+ 1 (/ cap 100.0)) base)))
       (t ((if (:before-recovery? prev) :volume-build :volume) texts) mins cap (long base)))
     (when (and long_run_max_min (> longest long_run_max_min))
       (t (:cap texts) longest (long long_run_max_min)))
     (when (and (pos? longest) (> longest most))
       (t (:share texts) longest endurance (long most)))]))

(defn check-week
  "Warnings for `workouts` planned in the week starting `monday`.
  `sport` is the athlete's main sport (nil: running); a runner's rides get no
  checks of their own. `prev` is {:run_min :peak_min} ({:ride_min :peak_min}
  for a cyclist): the main sport's time in the week before `monday`, recorded or
  still planned (`week-before-min`), and the highest recorded weekly time of the
  recent weeks; :before-recovery? says the time is that of the last week before
  a recovery week. `runs` (and for a cyclist `rides`) are those before the
  week's sessions, [{:date :min}]: recorded, or planned before this week.
  `phase` and `race-date` come from the season plan, `settings` from athlete.md (coach.athlete/settings). `full-week?`
  says the workouts are the whole week (not just the days from today).
  Checks without their values are skipped, except that an aerobic threshold
  (AeT) not known to be tested counts as untested: then the AeT-LT gap says
  nothing and one hard session a week is the limit, or the athlete's own if
  lower."
  [monday workouts {:keys [sport phase race-date settings full-week?] :as opts}]
  (let [{:keys [lt_hr easy_hr_max aet_tested quality_max]} settings
        sunday    (season/add-days monday 6)
        by-date   (group-by :date workouts)
        dates     (map #(season/add-days monday %) (range 7))
        hard      (filter hard? workouts)
        q-max     (if aet_tested (or quality_max 2) (min 1 (or quality_max 1)))
        gap       (when (and aet_tested lt_hr easy_hr_max) (/ (- lt_hr easy_hr_max) (double lt_hr)))
        key-day?  (fn [d] (some key-session? (by-date d)))]
    (vec
     (remove nil?
             (concat
              [(when (some #(or (neg? (compare (:date %) monday)) (pos? (compare (:date %) sunday))) workouts)
                 (t "Some sessions fall outside this week."))]
              (volume-warnings workouts opts)
              [(when (> (count hard) q-max)
                 (if aet_tested
                   (t "{0} hard sessions; the limit is {1} a week (Intensity distribution)." (count hard) (long q-max))
                   (t "{0} hard sessions; the limit is {1} a week until the aerobic threshold (AeT) is tested (ADS)."
                      (count hard) (long q-max))))
               (when (and gap (> gap 0.10) (some #(and (flag % :z3?) (not (flag % :test?))) workouts))
                 (t "AeT-LT gap is {0}% (ADS): no Z3-Z5 sessions, only strides, hill sprints and strength (ADS)."
                    (format "%.0f" (* 100 gap))))
               (when (and (= "Transition" phase) (some #(and (hard? %) (not (flag % :test?))) workouts))
                 (t "No hard sessions in Transition: easy, unstructured training (Periodization)."))
               (when (some #(and (key-day? %)
                                 (some (fn [w] (and (key-session? w) (not (flag w :b2b?))))
                                       (by-date (season/add-days % 1))))
                           dates)
                 (t "Hard or long sessions on consecutive days: the day after is easy (Load & recovery)."))
               (when (and full-week?
                          (not-any? (fn [d] (every? #(flag % :rest?) (by-date d))) dates))
                 (t (get-in (main-sport/of sport) [:texts :rest-day])))
               (when (and full-week? (not= "Race week" phase)
                          (not-any? #(= :strength (flag % :kind)) workouts))
                 (t "No strength session: never below maintenance, 1 a week (Core)."))
               (when (and race-date (some #(and (flag % :heavy-legs?)
                                                (<= 0 (season/days-between (:date %) race-date) 10))
                                          workouts))
                 (t "No lower-body max strength or ME in the final 10 days before the race (Strength / ME)."))]
              (map length-warning (too-long workouts opts race-date))
              (for [k   (filter key-session? workouts)
                    gym (filter #(flag % :heavy-legs?) workouts)
                    :let [gap-d (season/days-between (:date gym) (:date k))
                          hrs   (- (* 24 gap-d) (if (= "PM" (:slot gym)) 10 0))]
                    :when (<= 0 hrs 47)]
                (t "{0} on {1} is less than 48 h before {2} on {3} (Strength / ME)."
                   (:session_id gym) (:date gym) (:session_id k) (:date k))))))))
