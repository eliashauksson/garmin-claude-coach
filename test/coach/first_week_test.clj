(ns coach.first-week-test
  "What next week's time and climbing are compared with when this week was never planned, as after a season plan that
  starts in the middle of it (coach.planner/unplanned-now?, compared-week), from a made-up database through
  coach.planner/finish-week!."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.db :as db]
            [coach.main-sport :as main-sport]
            [coach.plan :as plan]
            [coach.planner :as planner]
            [coach.season :as season]))

(def older "2026-12-28")
(def newer "2027-01-04")
(def this-week "2027-01-11")
(def next-week "2027-01-18")
(def thursday "2027-01-14")

(defn- session [date id mins & [ascent]]
  {:date date :slot "AM" :session_id id :title "t" :duration_min mins :distance_km 0 :intensity "Z2" :description "d"
   :reason "r" :goal "g" :blocks [] :ascent_m (or ascent 0)})

(defn- database
  "A new database with `activities`, [[date sport minutes climbing-metres]]."
  [& activities]
  (let [f  (doto (java.io.File/createTempFile "coach-first-week" ".db") .deleteOnExit)
        ds (doto (db/datasource (str f)) db/migrate!)]
    (db/upsert-activities! ds (map-indexed (fn [i [date sport mins ascent]]
                                             {:id (inc i) :date date :start_time_local (str date " 08:00:00")
                                              :sport sport :name "x" :moving_s (* 60 mins) :duration_s (* 60 mins)
                                              :elev_gain_m (some-> ascent double) :raw "{}" :fetched_at "x"})
                                           activities))
    ds))

(defn- answer [sport sessions]
  (let [{:keys [total longest climbing?]} (main-sport/of sport)]
    {:summary "s" :warnings [] :workouts (vec sessions)
     :targets (cond-> {(keyword total) 1 (keyword longest) "" :quality ""} climbing? (assoc :ascent_m 1))}))

(defn- propose! [ds monday & sessions]
  (let [id (plan/create-proposal! ds monday "test")]
    (plan/finish-proposal! ds id {:context {} :warnings [] :usage {} :response (answer :running sessions)})
    id))

(defn- season!
  "A season plan from this week on; `cutback?` marks this week as a recovery week."
  [ds cutback?]
  (let [id (plan/create-season-plan! ds "2027-04-25" this-week "m")]
    (plan/finish-season-plan! ds id {:response {:summary "s" :warnings []
                                                :weeks (for [i (range 6)]
                                                         {:monday (season/add-days this-week (* 7 i)) :phase "Base"
                                                          :tss 300 :focus "x" :cutback (and cutback? (zero? i))})}})))

(defn- warnings
  "The warnings stored with the proposal of `sessions`. Options: :today, :sport, the :monday of the proposed week,
  athlete.md's :settings and the request's :weeks (:last_6_weeks)."
  [ds {:keys [today sport monday settings weeks] :or {today thursday sport :running monday next-week}} & sessions]
  (with-redefs [plan/today             (constantly today)
                season/today           (constantly today)
                athlete/settings       (constantly (or settings {}))
                athlete/sport          (constantly sport)
                claude/translate-soon! (constantly nil)]
    (let [id (plan/create-proposal! ds monday "test")]
      (#'planner/finish-week! ds id monday (main-sport/in-context {:last_6_weeks weeks} sport)
                              (answer sport sessions) {})
      (:warnings (plan/proposal ds id)))))

(defn- compared
  "The first of `warnings` that `pattern` finds, as [the week it names, its numbers in their order], or nil."
  [pattern warnings]
  (when-let [text (first (filter #(re-find pattern %) warnings))]
    (into [(condp #(str/includes? %2 %1) text
             "last two full weeks"       :full
             "last week before recovery" :normal
             "last week's"               :last)]
          (map parse-long (re-seq #"\d+" text)))))

(defn- time-of [warnings] (compared #"^(Running|Riding|Swimming) time|min on foot and skis are more" warnings))
(defn- climb-of [warnings] (compared #"^Planned ascent" warnings))

(defn- running
  "The warning about `mins` of running next week, see `warnings` and `compared`."
  [ds mins & [opts]]
  (time-of (warnings ds opts (session (season/add-days (:monday opts next-week) 1) "EASY" mins))))

(deftest season-plan-in-the-middle-of-a-week-test
  (doseq [today [this-week thursday "2027-01-17"]
          :let [runs (for [monday [older newer this-week] [day mins] [[1 45] [3 40] [6 75]]
                           :let [date (season/add-days monday day)] :when (neg? (compare date today))]
                       [date "running" mins])
                ds   (doto (apply database runs) (season! false))]]
    (testing (str "160 min every week, planned from " today)
      (is (nil? (running ds 168 {:today today})) "+5%")
      (is (= [:full 260 10 160] (running ds 260 {:today today})) "+63%"))))

(deftest higher-full-week-test
  (testing "the higher of the two full weeks, whichever it is"
    (doseq [[a b] [[160 60] [60 160]]
            :let [ds (database [older "running" a] [newer "running" b] [this-week "running" 50])]]
      (is (nil? (running ds 176)) "+10%")
      (is (= [:full 177 10 160] (running ds 177)))))
  (testing "the limits stay: the athlete's own, and 20% back to a time held before"
    (let [ds (database [older "running" 160] [newer "running" 60])]
      (is (nil? (running ds 184 {:settings {:run_increase_pct 15}})))
      (is (= [:full 185 15 160] (running ds 185 {:settings {:run_increase_pct 15}})))
      (is (nil? (running ds 192 {:weeks [{:run_min 300}]})))
      (is (= [:full 193 20 160] (running ds 193 {:weeks [{:run_min 300}]}))))
    (testing "exactly at the limit is within it, whatever the numbers"
      (doseq [mins (range 100 400 20)
              :let [ds (database [older "running" mins])]]
        (is (nil? (running ds (quot (* 23 mins) 20) {:settings {:run_increase_pct 15}})) mins))))
  (testing "this week once it has more than both"
    (let [ds (database [older "running" 160] [newer "running" 60] [this-week "running" 200])]
      (is (nil? (running ds 220)))
      (is (= [:last 221 10 200] (running ds 221)))))
  (testing "but not when it has just as much"
    (is (= [:full 177 10 160] (running (database [older "running" 160] [this-week "running" 160]) 177)))))

(deftest nothing-in-the-full-weeks-test
  (let [ds (database [older "cycling" 200] [newer "cycling" 200] [this-week "running" 60])
        ws (apply warnings ds {} (map #(session (season/add-days next-week %1) %2 %3)
                                      (range 7) ["EASY" "THR" "EASY" "THR" "EASY" "EASY" "LONG"]
                                      [40 40 40 40 40 40 200]))]
    (is (nil? (time-of ws)) "a few days say too little, rides are no running time")
    (testing "the other checks stay"
      (doseq [s ["The run on 2027-01-24 is 200 min" "2 hard sessions" "No rest day"]]
        (is (some #(str/includes? % s) ws) s))))
  (testing "climbing isn't compared either"
    (is (= [nil nil] ((juxt time-of climb-of)
                      (warnings (database [this-week "hiking" 60 100]) {:sport :mountain}
                                (session "2027-01-19" "MTN_EASY" 300 3000)))))))

(deftest planned-week-test
  (let [recorded #(database [older "running" 160] [newer "running" 160] ["2027-01-12" "running" 45])
        saturday "2027-01-16"]
    (testing "a session still to come"
      (is (= [:last 168 10 125] (running (doto (recorded) (plan/add-workout! (session saturday "EASY" 80))) 168))))
    (testing "one done, one to come"
      (is (= [:last 168 10 125] (running (doto (recorded)
                                           (plan/add-workout! (session "2027-01-12" "EASY" 45))
                                           (plan/add-workout! (session saturday "EASY" 80))) 168))))
    (testing "only a missed or a skipped one"
      (is (= [:last 168 10 45] (running (doto (recorded) (plan/add-workout! (session "2027-01-13" "EASY" 80))) 168)))
      (is (= [:last 168 10 45]
             (running (doto (recorded)
                        (as-> ds (plan/update-workout! ds (plan/add-workout! ds (session saturday "EASY" 80))
                                                       {:status "skipped"}))) 168))))
    (testing "an open proposal, also when its day has passed"
      (is (= [:last 168 10 125] (running (doto (recorded) (propose! this-week (session saturday "EASY" 80))) 168)))
      (is (= [:last 168 10 45]
             (running (doto (recorded) (propose! this-week (session this-week "GYM_UPPER" 40))) 168))))
    (testing "a rejected proposal or a cancelled session is no plan"
      (let [ds (recorded)]
        (plan/decide-item! ds (propose! ds this-week (session saturday "EASY" 80)) 0 "rejected" nil)
        (is (nil? (running ds 168)))
        (is (= [:full 260 10 160] (running ds 260))))
      (let [ds (recorded)]
        (plan/update-workout! ds (plan/add-workout! ds (session saturday "EASY" 80)) {:status "cancelled"})
        (is (= [:full 260 10 160] (running ds 260)))))))

(deftest other-weeks-test
  (let [ds (database [older "running" 160] [newer "running" 60] ["2027-01-12" "running" 45])]
    (testing "the week after next: nothing to compare with until next week is planned"
      (is (nil? (running ds 500 {:monday "2027-01-25"})))
      (plan/add-workout! ds (session "2027-01-19" "EASY" 100))
      (is (= [:last 500 10 100] (running ds 500 {:monday "2027-01-25"}))))
    (testing "this week against the last one, which is over"
      (is (= [:last 100 10 60] (running ds 100 {:monday this-week}))))))

(deftest unplanned-recovery-week-test
  (let [ds (doto (database [older "running" 160] [newer "running" 100] ["2027-01-12" "running" 45]) (season! true))]
    (is (nil? (running ds 176)) "not against the last week before it")
    (is (= [:full 177 10 160] (running ds 177)))
    (testing "once it is planned, the last normal week counts again"
      (plan/add-workout! ds (session "2027-01-15" "GYM_UPPER" 40))
      (is (= [:normal 177 10 100] (running ds 177))))))

(deftest every-sport-test
  (doseq [[sport activity id start section] [[:running "running" "EASY" "Running time 177" "(Running: "]
                                             [:cycling "road_biking" "RIDE" "Riding time 177" "(Cycling: "]
                                             [:mountain "hiking" "MTN_EASY" "Your 177 min on foot" "(Mountain sports: "]
                                             [:swimming "lap_swimming" "SWIM_EASY" "Swimming time 177" "(Swimming: "]]
          :let [ds (database [older activity 160] [newer activity 60] ["2027-01-12" activity 45])
                ws #(warnings ds {:sport sport} (session "2027-01-19" id %))]]
    (testing (name sport)
      (is (nil? (time-of (ws 176))))
      (is (= [:full 177 10 160] (time-of (ws 177))))
      (is (some #(and (str/starts-with? % start) (str/includes? % section)) (ws 177)) "its own text")))
  (testing "a swimmer gets no 20% back to a time held before"
    (is (= [:full 177 10 160] (time-of (warnings (database [older "lap_swimming" 160])
                                                 {:sport :swimming :weeks [{:swim_min 400}]}
                                                 (session "2027-01-19" "SWIM_EASY" 177)))))))

(deftest climbing-of-the-same-week-test
  (let [climb (fn [ds mins ascent]
                (climb-of (warnings ds {:sport :mountain} (session "2027-01-19" "MTN_EASY" mins ascent))))
        weeks [[older "hiking" 200 800] [newer "hiking" 100 2000]]
        ds    (apply database (conj weeks ["2027-01-12" "hiking" 50 100]))]
    (testing "that of the week with more time, not the one with more climbing"
      (is (nil? (climb ds 200 1100)))
      (is (= [:full 1101 1100 20 300 800] (climb ds 200 1101))))
    (testing "time rises too"
      (is (nil? (climb ds 215 900)))
      (is (= [:full 901 900 5 100 800] (climb ds 215 901))))
    (testing "this week's once its time is above both"
      (let [ds (apply database (conj weeks ["2027-01-12" "hiking" 250 1500]))]
        (is (nil? (climb ds 250 1800)))
        (is (= [:last 1801 1800 20 300 1500] (climb ds 250 1801)))))
    (testing "not compared when that week's climbing isn't known"
      (is (nil? (climb (database [older "hiking" 200] [newer "hiking" 100 500]) 200 5000))))))
