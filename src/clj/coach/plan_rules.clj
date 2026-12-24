(ns coach.plan-rules
  "Checks a proposed or planned week against training-principles.md (Load &
  recovery, Intensity distribution, ADS, Strength / ME, Running: Progression,
  Swimming: Progression, Cycling, Mountain sports and Swimming: Replaces in GENERAL,
  Plan procedure step 7) and the athlete's overrides in athlete.md.
  Pure; returns warnings, it never rejects - the athlete decides. What differs between
  main sports comes from coach.main-sport."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t tk]]
            [coach.main-sport :as main-sport]
            [coach.season :as season]))

(def sessions
  "Session library (principles: Running › Sessions, Cycling › Sessions, Mountain sports › Sessions, Swimming › Sessions,
  Strength / ME, Testing, Cross-training). Which of them an athlete is offered: `main-sport/sports`.
  id -> {:label :kind (:run :strength :hike :ride :mountain :swim) and flags}:
  :hard?   a quality session; counts toward the weekly hard-session limit
  :z3?     Z3-Z5 work, not allowed with ADS
  :long?   a long session (next day easy, spacing and long-session checks)
  :key?    needs fresh legs although not hard (tests)
  :b2b?    the second day of a back-to-back; may follow a long day
  :race-sim? exempt from the run-length check
  :long-rest? long because of its rest: exempt from the limits on the longest session, not from the athlete's own cap
  :test?   a test; exempt from the ADS check
  :heavy-legs? max strength / ME for the legs: not within 48 h before a key
           session, not in the final 10 days
  :loaded? done with a heavy pack: at least 7 days between two, not in the final 10 days
  :three-easy-after? the three days after it are easy
  :daylight? stays in the morning after a bad night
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
   "MTN_REC"     {:label "Recovery walk (Rec-Z1)" :kind :mountain :easy? true :rest? true}
   "MTN_EASY"    {:label "Easy uphill hike, skin or stairs (Z1-Z2)" :kind :mountain :easy? true}
   "MTN_LONG"    {:label "Long mountain day: hike, climb or ski tour (Z1-Z2)" :kind :mountain :long? true :easy? true
                  :daylight? true}
   "MTN_B2B"     {:label "Back-to-back mountain day (day after a long one)" :kind :mountain :long? true :b2b? true
                  :easy? true :daylight? true}
   "MTN_PACK"    {:label "Loaded hike (at or below AeT)" :kind :mountain :easy? true :loaded? true}
   "MTN_DOWN"    {:label "Downhill conditioning (Z1-Z2)" :kind :mountain :easy? true}
   "MTN_ME"      {:label "Uphill muscular endurance with weight" :kind :mountain :hard? true :z3? true :loaded? true
                  :heavy-legs? true :three-easy-after? true}
   "MTN_THR"     {:label "Uphill threshold intervals, on foot or skis (Z4)" :kind :mountain :hard? true :z3? true}
   "MTN_VO2"     {:label "Uphill VO2max or sprint repeats, on foot or skis (Z5)" :kind :mountain :hard? true :z3? true}
   "MTN_AET_TEST" {:label "Uphill AeT drift test" :kind :mountain :key? true :test? true}
   "MTN_LT_TEST" {:label "LT test (30 min all-out uphill)" :kind :mountain :hard? true :z3? true :test? true}
   "SWIM_REC"    {:label "Technique or recovery swim (Rec-Z1)" :kind :swim :easy? true :rest? true}
   "SWIM_EASY"   {:label "Aerobic swim (Z1-Z2)" :kind :swim :easy? true}
   "SWIM_LONG"   {:label "Long aerobic swim, pool or open water (Z1-Z2)" :kind :swim :long? true :easy? true}
   "SWIM_THR"    {:label "Threshold repeats in the water (Z4)" :kind :swim :hard? true :z3? true}
   "SWIM_VO2"    {:label "VO2max repeats or sprints in the water (Z5)" :kind :swim :hard? true :z3? true}
   "SWIM_CSS_TEST" {:label "CSS test (400 m and 200 m all-out)" :kind :swim :hard? true :z3? true :test? true
                    :long-rest? true}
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
(defn daylight? [w] (boolean (flag w :daylight?)))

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
  counts instead), with their :ascent_m where climbing is planned. A race simulation, and a session with a long rest, is
  marked :race-sim?: it counts in the week's time, not in the length check."
  [k ws]
  (for [{:keys [date duration_min ascent_m status] :as w} ws
        :when (and (= k (kind w)) (not= "done" status) duration_min (pos? duration_min))]
    (cond-> {:date date :min duration_min}
      ascent_m (assoc :ascent_m ascent_m)
      (or (flag w :race-sim?) (flag w :long-rest?)) (assoc :race-sim? true))))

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
          :text   (tk "The ride on {0} is {1} min, over the limit of {2} min: the longest ride of the 30 days before is {3} min (Cycling: Replaces in GENERAL).")}
   :mountain {:before :mountain
              :limit  #(+ 30 %)
              :text   (tk "The mountain session on {0} lasts {1} min, above the {2} min limit. The longest hike, ski tour, climb or run in the 30 days before is {3} min (TRAIL / MOUNTAIN, Long sessions).")}
   :swim {:before :swims
          :limit  #(+ 15 %)
          :text   (tk "The swim on {0} is {1} min, over the limit of {2} min: the longest swim of the 30 days before is {3} min (Swimming: Replaces in GENERAL).")}})

(defn- earlier-of [before kinds] (mapcat #(get before (get-in length-checks [% :before])) kinds))

(defn before-week
  "What a week is checked against, for `check-week` and `too-long`: {:sport :runs}, for a cyclist :rides too, for a
  mountain athlete :mountain, for a swimmer :swims. `earlier` gives the sessions of a kind before the
  week, [{:date :min}]."
  [sport earlier]
  (into {:sport sport} (for [k (main-sport/kinds sport)]
                         [(get-in length-checks [k :before]) (earlier k)])))

(defn- week-before
  "The main sport's sessions in `before` (`before-week`) on the seven days before `monday`."
  [before monday]
  (filter #(<= 1 (season/days-between (:date %) monday) 7)
          (earlier-of before (:volume-kinds (main-sport/of (:sport before))))))

(defn week-before-min
  "Minutes of the main sport in the week before `monday`, rounded once: a recorded session has its :secs, so the sum is
  that of `planner/week-summary`."
  [before monday]
  (->> (week-before before monday)
       (map #(or (:secs %) (* 60 (:min %))))
       (reduce + 0)
       (#(Math/round (/ % 60.0)))))

(defn week-before-ascent
  "Climbing metres of the main sport in the week before `monday`, rounded once. Nil when none is known, or not that of
  every session: the week would look flatter than it was. Only a recorded run may lack it (a treadmill)."
  [before monday]
  (let [mountain (set (:mountain before))
        ws       (week-before before monday)]
    (when-not (some #(and (nil? (:ascent_m %)) (or (mountain %) (nil? (:secs %)))) ws)
      (some->> ws (keep :ascent_m) seq (reduce +) double Math/round))))

(defn loaded
  "The loaded sessions among `ws`, as [{:date :session_id}]: what `too-soon-loaded` needs of the ones before a week."
  [ws]
  (for [w ws :when (flag w :loaded?)] (select-keys w [:date :session_id])))

(defn add-lengths
  "`before` (`before-week`) with the sessions `ws` that come before the week too."
  [before ws]
  (reduce (fn [m k] (update m (get-in length-checks [k :before]) concat (lengths k ws)))
          (update before :loaded concat (loaded ws)) (main-sport/kinds (:sport before))))

(def goal-days "How many days a mountain goal can take, its first one included (d); after them the checks apply again." 14)

(defn- goal-day?
  "A mountain session on one of the `goal-days` from `race-date` on: it is the goal, which can take several days."
  [race-date w]
  (boolean (and race-date (= :mountain (kind w)) (< -1 (season/days-between race-date (:date w)) goal-days))))

(defn too-long
  "The sessions of `workouts` that are too long for the 30 days before them (`before-week`, and the week's own):
  runs, and those of the main sport, as [{:kind :date :min :limit :longest}].
  Those of the main sport are compared with all that counts in its time (:volume-kinds), others with their own kind.
  Easy ones count too; one without any before it isn't checked, nor is one on the day of the race or a mountain goal's
  later days."
  [workouts before race-date]
  (let [{:keys [volume-kinds] main :kind} (main-sport/of (:sport before))
        checked (remove #(or (and race-date (= race-date (:date %))) (goal-day? race-date %)) workouts)
        all     (add-lengths before checked)]
    (for [k (main-sport/kinds (:sport before))
          :let [limit   (get-in length-checks [k :limit])
                against (if (= k main) volume-kinds [k])]
          {:keys [date] mins :min} (sort-by :date (remove :race-sim? (lengths k checked)))
          :let [longest (longest-before (earlier-of all against) date)
                most    (some-> longest limit)]
          :when (and most (> mins most))]
      {:kind k :date date :min mins :limit (long most) :longest (long longest)})))

(defn length-warning [{:keys [date limit longest] mins :min k :kind}]
  (t (get-in length-checks [k :text]) date mins limit longest))

(defn too-soon-loaded
  "The loaded sessions less than 7 days after another one, of `workouts` and `before`'s :loaded (`loaded`), at least one
  of the two of `workouts`, as [{:date :session_id :other}], :other the nearest one before it. :loaded can have later
  ones too (still undecided), and one that `workouts` repeats. Goal days are left out."
  [workouts before race-date]
  (let [ws   (loaded (remove #(goal-day? race-date %) workouts))
        all  (vec (sort-by :date (concat (remove #(or ((set ws) %) (goal-day? race-date %)) (:loaded before))
                                          (map #(assoc % :own? true) ws))))]
    (for [[i w] (map-indexed vector all)
          :let [other (when (pos? i) (all (dec i)))]
          :when (and other (or (:own? w) (:own? other)) (<= (season/days-between (:date other) (:date w)) 6))]
      {:date (:date w) :session_id (:session_id w) :other (dissoc other :own?)})))

(defn loaded-warning [{:keys [date session_id other]}]
  (t "{0} on {1} comes {2} days after {3} on {4}. Leave at least 7 days between sessions with added weight (Mountain sports: Progression)."
     session_id date (season/days-between (:date other) date) (:session_id other) (:date other)))

(defn- after-me-warnings
  "Hard, long and test sessions in the three days after uphill ME with weight, within the week from `monday`: that of
  `workouts` or one of `loaded` (`loaded`), already done or still undecided."
  [monday workouts loaded]
  (for [me (distinct (map #(select-keys % [:date :session_id])
                          (concat workouts (remove #(neg? (compare (:date %) monday)) loaded))))
        :when (flag me :three-easy-after?)
        w  workouts :when (and (key-session? w) (<= 1 (season/days-between (:date me) (:date w)) 3))]
    (t "{0} on {1} falls in the 3 days after MTN_ME on {2}. Keep all 3 days easy (Mountain sports: Sessions)."
       (:session_id w) (:date w) (:date me))))

(defn- compared-with
  "Which wording names the week that `prev` (see `check-week`) is of: the key of a main sport's :texts."
  [{:keys [last-full? before-recovery?]}]
  (cond last-full? :volume-full before-recovery? :volume-build :else :volume))

(defn- climbing-warning
  "The week's climbing against that of the week its time is compared with (`prev`, see `check-week`), skipped when that
  one's isn't known. When time rises by more than 5%, 5% more climbing and at least 100 m is allowed; else 20% and at
  least 300 m, also when neither is above the most of the recent weeks. All of these numbers are (d)."
  [ascent mins base {:keys [ascent_m peak_min peak_ascent] :as prev}]
  (when ascent_m
    (let [held?   (and (<= mins (or peak_min 0)) (<= ascent (or peak_ascent 0)))
          rising? (and (> (* 100 mins) (* 105 base)) (not held?))
          most    (if rising?
                    (max (* 105/100 ascent_m) (+ ascent_m 100))
                    (max (* 120/100 ascent_m) (+ ascent_m 300)))]
      (when (> ascent most)
        (t (case [rising? (compared-with prev)]
             [true :volume]        (tk "Planned ascent of {0} m exceeds the {1} m limit. Time also increases, so add at most 5% or 100 m to last week's {2} m, whichever is greater (Mountain sports: Replaces in GENERAL).")
             [true :volume-build]  (tk "Planned ascent of {0} m exceeds the {1} m limit. Time also increases, so add at most 5% or 100 m to the {2} m of the last week before recovery, whichever is greater (Mountain sports: Replaces in GENERAL).")
             [true :volume-full]   (tk "Planned ascent of {0} m exceeds the {1} m limit. Time also increases, so add at most 5% or 100 m to the {2} m of the longer of your last two full weeks, whichever is greater (Mountain sports: Replaces in GENERAL).")
             [false :volume]       (tk "Planned ascent of {0} m exceeds the {1} m limit. Add at most 20% or 300 m to last week's {2} m, whichever is greater (Mountain sports: Replaces in GENERAL).")
             [false :volume-build] (tk "Planned ascent of {0} m exceeds the {1} m limit. Add at most 20% or 300 m to the {2} m of the last week before recovery, whichever is greater (Mountain sports: Replaces in GENERAL).")
             [false :volume-full]  (tk "Planned ascent of {0} m exceeds the {1} m limit. Add at most 20% or 300 m to the {2} m of the longer of your last two full weeks, whichever is greater (Mountain sports: Replaces in GENERAL)."))
           ascent (long most) ascent_m)))))

(defn- volume-warnings
  "The main sport's time (and climbing) against that of the week it is compared with (`prev`, see `check-week`), and its
  longest long session (:cap-every?: its longest of any) against the athlete's cap and the week."
  [workouts {:keys [sport prev settings]}]
  (let [{:keys [total long-limit cap-every? strict-growth? texts volume-kinds] main :kind} (main-sport/of sport)
        {:keys [run_increase_pct long_run_max_min]} settings
        ours      (filter #(volume-kinds (kind %)) workouts)
        mins      (minutes ours)
        base      (get prev (keyword total))
        endurance (minutes (filter #(#{:run :hike :ride :swim} (kind %)) workouts))
        capped?   #(and (= main (kind %)) (or (long? %) cap-every?) (not (flag % :race-sim?)))
        longest   (apply max 0 (keep :duration_min (filter capped? workouts)))
        shared    (apply max 0 (keep :duration_min (filter #(and (capped? %) (not (flag % :long-rest?))) workouts)))
        most      (when long-limit (long-limit endurance (count ours)))
        ;; back up to a level already held: +20%; above it the athlete's limit, else 10% (d)
        cap       (if (and (not strict-growth?) (<= mins (or (:peak_min prev) 0))) 20 (or run_increase_pct 10))]
    [(when (and base (pos? base) (> (* 100 mins) (* (+ 100 cap) base))) ; whole numbers: 1.15 x 100 < 115 in floats
       (t ((compared-with prev) texts) mins cap (long base)))
     (climbing-warning (reduce + 0 (keep :ascent_m ours)) mins (or base 0) prev)
     (when (and long_run_max_min (> longest long_run_max_min))
       (t (:cap texts) longest (long long_run_max_min)))
     (when (and most (pos? shared) (> shared most))
       (t (:share texts) shared endurance (long most)))]))

(defn check-week
  "Warnings for `workouts` planned in the week starting `monday`.
  `sport` is the athlete's main sport (nil: running); a runner's rides get no
  checks of their own. `prev` is {:run_min :peak_min} ({:ride_min :peak_min}
  for a cyclist, {:swim_min :peak_min} for a swimmer): the main sport's time in the week before `monday`, recorded or
  still planned (`week-before-min`), and the highest recorded weekly time of the
  recent weeks; :before-recovery? says the time is that of the last week before
  a recovery week, :last-full? that it is that of the higher of the last two full
  weeks, because the week before `monday` was never planned (`planner/validate`).
  A mountain athlete's `prev` ({:mountain_min …}) also has :ascent_m, the
  climbing of the same week, and :peak_ascent. `runs` (and for
  a cyclist `rides`, for a mountain athlete `mountain`, for a swimmer `swims`) are those before the
  week's sessions, [{:date :min}]: recorded, or planned before this week;
  `loaded` are the loaded sessions before it (`loaded`).
  `phase` and `race-date` come from the season plan, `settings` from athlete.md (coach.athlete/settings). `full-week?`
  says the workouts are the whole week (not just the days from today).
  Checks without their values are skipped, except that an aerobic threshold
  (AeT) not known to be tested counts as untested: then the AeT-LT gap says
  nothing and one hard session a week is the limit, or the athlete's own if
  lower. A swimmer has no AeT test: `aet_tested` says the critical swim speed
  (CSS) is, and the gap is never looked at."
  [monday workouts {:keys [sport phase race-date settings full-week?] :as opts}]
  (let [{:keys [no-ads? texts]} (main-sport/of sport)
        {:keys [lt_hr easy_hr_max aet_tested quality_max]} settings
        sunday    (season/add-days monday 6)
        training  (remove #(goal-day? race-date %) workouts)
        by-date   (group-by :date training)
        dates     (map #(season/add-days monday %) (range 7))
        hard      (filter hard? workouts)
        q-max     (if aet_tested (or quality_max 2) (min 1 (or quality_max 1)))
        gap       (when (and (not no-ads?) aet_tested lt_hr easy_hr_max) (/ (- lt_hr easy_hr_max) (double lt_hr)))
        key-day?  (fn [d] (some key-session? (by-date d)))
        final?    #(<= 0 (season/days-between (:date %) race-date) 10)]
    (vec
     (remove nil?
             (concat
              [(when (some #(or (neg? (compare (:date %) monday)) (pos? (compare (:date %) sunday))) workouts)
                 (t "Some sessions fall outside this week."))]
              (volume-warnings training opts)
              [(when (> (count hard) q-max)
                 (if aet_tested
                   (t "{0} hard sessions; the limit is {1} a week (Intensity distribution)." (count hard) (long q-max))
                   (t (:untested texts) (count hard) (long q-max))))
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
                 (t (:rest-day texts)))
               (when (and full-week? (not= "Race week" phase)
                          (not-any? #(= :strength (flag % :kind)) workouts))
                 (t "No strength session: never below maintenance, 1 a week (Core)."))
               (when (and race-date (some #(and (flag % :heavy-legs?) (not (flag % :loaded?)) (final? %)) training))
                 (t "No lower-body max strength or ME in the final 10 days before the race (Strength / ME)."))
               (when (and race-date (some #(and (flag % :loaded?) (final? %)) training))
                 (t "Avoid heavy packs and weighted uphill ME in the last 10 days before your goal (Mountain sports: By period)."))]
              (map length-warning (too-long workouts opts race-date))
              (map loaded-warning (too-soon-loaded workouts opts race-date))
              (after-me-warnings monday training (:loaded opts))
              (for [k   (filter key-session? workouts)
                    gym (filter #(flag % :heavy-legs?) training)
                    :let [gap-d (season/days-between (:date gym) (:date k))
                          hrs   (- (* 24 gap-d) (if (= "PM" (:slot gym)) 10 0))]
                    :when (and (not (identical? k gym)) (<= 0 hrs 47))]
                (t "{0} on {1} is less than 48 h before {2} on {3} (Strength / ME)."
                   (:session_id gym) (:date gym) (:session_id k) (:date k))))))))
