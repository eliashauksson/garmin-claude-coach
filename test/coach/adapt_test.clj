(ns coach.adapt-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.adapt :as adapt]
            [coach.analysis :as analysis]
            [coach.athlete :as athlete]
            [coach.db :as db]
            [coach.plan :as plan]
            [coach.planner :as planner]))

(def today "2027-01-14") ; a Thursday

(defn- run [id date mins & {:as m}]
  (merge {:id id :date date :sport "running" :moving_s (* 60 mins) :distance_m (* 160 mins)} m))

(defn- ids [sigs] (set (map :id sigs)))
(defn- by [sigs id] (first (filter #(= id (:id %)) sigs)))

(def calm {:today today :acts [] :wellness [] :workouts [] :tsb 0 :phase "Base"
           :settings {:steady_hr 150 :rhr_high 57}})

(deftest signals-test
  (is (= [] (adapt/signals calm)))
  (testing "one easy run too hard is noted, three trigger"
    (let [one   (adapt/signals (assoc calm :acts [(run 1 "2027-01-11" 45 :avg_hr 158)]))
          three (adapt/signals (assoc calm :acts
                                      (for [[i d] (map-indexed vector ["2027-01-11" "2027-01-12" "2027-01-13"])]
                                        (run i d 45 :avg_hr 155))))]
      (is (= [:info false] ((juxt :severity :trigger?) (by one :easy-too-hard))))
      (is (= [:warn true] ((juxt :severity :trigger?) (by three :easy-too-hard))))
      (is (not= (:key (by one :easy-too-hard)) (:key (by three :easy-too-hard))))))
  (testing "long-run drift triggers only if a longer long run is planned"
    (let [base (assoc calm :acts [(run 7 "2027-01-09" 120 :decoupling 11.2 :distance_m 22000)])]
      (is (false? (:trigger? (by (adapt/signals base) :long-drift))))
      (is (true? (:trigger? (by (adapt/signals (assoc base :workouts [{:id 1 :date "2027-01-16" :session_id "LONG"
                                                                         :status "planned" :distance_km 24}]))
                                :long-drift))))))
  (testing "RPE: watch value or in-app; pain"
    (is (contains? (ids (adapt/signals (assoc calm :acts [(run 3 "2027-01-13" 40 :garmin_rpe 8.0)]))) :rpe-high))
    (is (contains? (ids (adapt/signals (assoc calm :acts [(run 3 "2027-01-13" 40 :rpe 9)]))) :rpe-high))
    (testing "not after a session planned to be hard, however long"
      (let [high? (fn [session-id mins]
                    (contains? (ids (adapt/signals
                                     (assoc calm :acts [(run 3 "2027-01-13" mins :rpe 9)]
                                            :workouts [{:id 1 :date "2027-01-13" :session_id session-id :status "done"
                                                        :activity_id 3}])))
                               :rpe-high))]
        (is (= [false false false] [(high? "TEMPO" 60) (high? "TEMPO" 80) (high? "LONG_RP" 150)]))
        (is (= [true true] [(high? "EASY" 80) (high? "LONG" 150)]))))
    (is (= :high
           (:severity (by (adapt/signals (assoc calm :acts [(run 3 "2027-01-13" 40 :pain 1 :pain_location "Achilles")]))
                          :pain)))))
  (testing "wellness two days in a row"
    (is (contains? (ids (adapt/signals (assoc calm :wellness [{:date "2027-01-13" :hrv_status "UNBALANCED"}
                                                              {:date "2027-01-14" :hrv_status "LOW"}])))
                   :hrv-unbalanced))
    (is (not (contains? (ids (adapt/signals (assoc calm :wellness
                                                   [{:date "2027-01-13" :rhr 52} {:date "2027-01-14" :rhr 58}])))
                        :rhr-high))))
  (testing "missed long run and missed volume"
    (let [ws [{:id 1 :date "2027-01-11" :session_id "EASY" :status "missed" :duration_min 45}
              {:id 2 :date "2027-01-13" :session_id "THR" :status "missed" :duration_min 60}
              {:id 3 :date "2027-01-16" :session_id "LONG" :status "planned" :duration_min 120}]
          s  (adapt/signals (assoc calm :workouts ws))]
      (is (= ["missed:2"] (map :key (filter #(= :missed-key (:id %)) s))))
      (is (contains? (ids s) :missed-volume))))
  (testing "fitter: easy-run efficiency up, never triggers a proposal"
    (let [s (adapt/signals (assoc calm :acts (concat (for [i (range 3)] (run i (str "2026-12-0" (+ 3 i)) 40 :ef 1.20))
                                                     (for [i (range 3)]
                                                       (run (+ 10 i) (str "2027-01-0" (+ 5 i)) 40 :ef 1.30)))))]
      (is (= [:info false] ((juxt :severity :trigger?) (by s :fitter)))))))

(defn- ride [id date mins & {:as m}] (merge (run id date mins) {:sport "road_biking"} m))

(deftest cycling-signals-test
  (let [calm    (assoc calm :sport :cycling)
        signals (fn [m] (adapt/signals (merge calm m)))
        message (fn [m id] (:message (by (signals m) id)))]
    (testing "easy rides too hard"
      (is (= "1 easy ride this week averaged above 150 bpm (that's steady, not easy)"
             (message {:acts [(ride 1 "2027-01-11" 100 :avg_hr 158)]} :easy-too-hard)))
      (is (= "3 easy rides this week averaged above 150 bpm (that's steady, not easy)"
             (message {:acts (for [i [1 2 3]] (ride i (str "2027-01-1" i) 60 :avg_hr 155))} :easy-too-hard))))
    (testing "a ride without a plan is long from 150 min on"
      (is (nil? (message {:acts [(ride 1 "2027-01-11" 149 :decoupling 11.0)]} :long-drift)))
      (is (= "Long ride on 2027-01-11 drifted 11.0% in the second half: don't lengthen the next long ride"
             (message {:acts [(ride 1 "2027-01-11" 150 :decoupling 11.0)]} :long-drift)))
      (is (nil? (message {:acts [(ride 1 "2027-01-11" 150 :avg_hr 158)]} :easy-too-hard)) "and then not an easy one"))
    (testing "the next long ride is compared by time"
      (let [trigger? (fn [mins]
                       (:trigger? (by (signals {:acts [(ride 7 "2027-01-09" 180 :decoupling 11.0 :distance_m 70000)]
                                                :workouts [{:id 1 :date "2027-01-16" :session_id "RIDE_LONG"
                                                            :status "planned" :duration_min mins :distance_km 0}]})
                                      :long-drift)))]
        (is (= [false false true] (map trigger? [180 190 191])) "with 10 min to spare: stops aren't recorded")))
    (testing "effort"
      (is (= "RPE 9 on an easy/long ride (2027-01-13): fatigue signal"
             (message {:acts [(ride 3 "2027-01-13" 60 :rpe 9)]} :rpe-high)))
      (is (some? (message {:acts [(ride 1 "2027-01-11" 60 :rpe 3) (ride 2 "2027-01-13" 60 :rpe 2)]
                           :workouts [{:id 1 :date "2027-01-11" :session_id "RIDE_THR" :status "done" :activity_id 1}
                                      {:id 2 :date "2027-01-13" :session_id "RIDE_VO2" :status "done" :activity_id 2}]}
                          :too-easy))))
    (testing "the last two rated key sessions, not the last two easy ones"
      (let [easy? (fn [& rpes]
                    (some? (message {:acts (map-indexed #(ride %1 (str "2027-01-0" (+ 5 %1)) 60 :rpe %2) rpes)
                                     :workouts (map (fn [i] {:id i :date (str "2027-01-0" (+ 5 i)) :status "done"
                                                             :session_id "RIDE_THR" :activity_id i})
                                                    (range (count rpes)))}
                                    :too-easy)))]
        (is (= [false true true] [(easy? 2 9 3) (easy? 9 2 3) (easy? 2 3 nil)]))))
    (testing "missed riding minutes; a missed run isn't among them"
      (let [ws [{:id 1 :date "2027-01-11" :session_id "RIDE" :status "missed" :duration_min 60}
                {:id 2 :date "2027-01-12" :session_id "EASY" :status "missed" :duration_min 40}
                {:id 3 :date "2027-01-16" :session_id "RIDE_LONG" :status "planned" :duration_min 120}]]
        (is (= "60 of 180 planned riding minutes missed this week (> 30%): don't raise volume next week"
               (message {:workouts ws} :missed-volume)))))
    (testing "better efficiency"
      (is (= "Efficiency on easy rides is up 8% vs the 3 weeks before: power targets may need recalibrating"
             (message {:acts [(ride 1 "2026-12-05" 60 :ef 1.2) (ride 2 "2027-01-06" 60 :ef 1.3)]} :fitter))))
    (testing "runs and e-bike rides say nothing about a cyclist"
      (doseq [act [(run 1 "2027-01-13" 60 :avg_hr 170 :rpe 9) (ride 1 "2027-01-13" 200 :sport "e_bike_fitness" :rpe 9
                                                                   :decoupling 12.0)]]
        (is (= [] (signals {:acts [act]})))))
    (testing "and a runner's rides nothing about a runner"
      (is (= [] (signals {:sport :running :acts [(ride 1 "2027-01-13" 200 :avg_hr 170 :rpe 9 :decoupling 12.0)]}))))))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-adapt" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(def base-w {:slot "AM" :title "t" :duration_min 40 :distance_km 8 :intensity "E" :description "d" :reason "r"
             :goal "g" :blocks []})

(deftest adjustment-flow-test
  (let [ds  (temp-ds)
        w1  (plan/add-workout! ds (assoc base-w :date "2027-01-15" :session_id "THR"))
        w2  (plan/add-workout! ds (assoc base-w :date "2027-01-16" :session_id "LONG" :distance_km 24))
        pid (plan/create-proposal! ds "2027-01-11" "test"
                                   {:kind "adjust" :scope-end "2027-01-24" :signals [{:id "x"}]})]
    (plan/finish-proposal! ds pid {:context {} :warnings [] :usage {}
                                   :response {:summary "s" :warnings []
                                              :changes [(assoc base-w :op "change" :workout_id w1 :date "2027-01-15"
                                                               :session_id "EASY")
                                                        (assoc base-w :op "remove" :workout_id w2 :date "2027-01-16"
                                                               :session_id "LONG")
                                                        (assoc base-w :op "add" :workout_id 0 :date "2027-01-17"
                                                               :session_id "REC")]}})
    (is (= ["change" "remove" "add"] (map :op (:items (plan/proposal ds pid)))))
    (is (= "THR" (get-in (plan/proposal ds pid) [:items 0 :current :session_id])) "shows what it changes")
    (doseq [i [0 1 2]] (plan/decide-item! ds pid i "accepted" nil))
    (let [ws (plan/workouts ds "2027-01-11" "2027-01-24")]
      (is (= [["2027-01-15" "EASY"] ["2027-01-17" "REC"]] (map (juxt :date :session_id) ws)) "LONG cancelled"))
    (testing "rejecting accepted items undoes them"
      (doseq [i [0 1 2]] (plan/decide-item! ds pid i "rejected" nil))
      (is (= [["2027-01-15" "THR"] ["2027-01-16" "LONG"]]
             (map (juxt :date :session_id) (plan/workouts ds "2027-01-11" "2027-01-24")))))))

(deftest accept-all-adjustment-test
  (let [ds  (temp-ds)
        w1  (plan/add-workout! ds (assoc base-w :date "2027-01-15" :session_id "THR"))
        w2  (plan/add-workout! ds (assoc base-w :date "2027-01-16" :session_id "LONG" :distance_km 24))
        _   (plan/add-workout! ds (assoc base-w :date "2027-01-12" :session_id "EASY"))
        pid (plan/create-proposal! ds "2027-01-11" "test"
                                   {:kind "adjust" :scope-end "2027-01-24" :signals [{:id "x"}]})]
    (plan/finish-proposal! ds pid {:context {} :warnings [] :usage {}
                                   :response {:summary "s" :warnings []
                                              :changes [(assoc base-w :op "change" :workout_id w1 :date "2027-01-15"
                                                               :session_id "EASY")
                                                        (assoc base-w :op "remove" :workout_id w2 :date "2027-01-16"
                                                               :session_id "LONG")
                                                        (assoc base-w :op "add" :workout_id 0 :date "2027-01-17"
                                                               :session_id "REC")]}})
    (plan/accept-all! ds pid true)
    (is (= [["2027-01-12" "EASY"] ["2027-01-15" "EASY"] ["2027-01-17" "REC"]]
           (map (juxt :date :session_id) (plan/workouts ds "2027-01-11" "2027-01-24")))
        "every change applied; replace is ignored, so untouched sessions stay")
    (is (every? #{"accepted"} (map :decision (:items (plan/proposal ds pid)))))))

(deftest plan-behind-the-signals-test
  (let [monday "2027-01-18"
        ds     (temp-ds)
        act    (fn [id date mins & {:as m}]
                 (merge {:id id :date date :start_time_local (str date " 08:00:00") :sport "running" :name "Run"
                         :moving_s (* 60 mins) :distance_m 9000.0 :raw "{}" :fetched_at "x"} m))
        plan!  (fn [date session mins]
                 (plan/add-workout! ds (assoc base-w :date date :session_id session :duration_min mins)))
        on     (fn [date]
                 (with-redefs [plan/today (constantly date)]
                   (adapt/signals (planner/adapt-inputs ds date))))]
    (with-redefs [athlete/settings (constantly {:steady_hr 150})
                  athlete/sport    (constantly :running)]
      (db/upsert-activities! ds [(act 1 "2027-01-14" 60) (act 2 "2027-01-16" 45)])
      (plan! "2027-01-14" "TEMPO" 60)
      (plan! "2027-01-16" "EASY" 45)
      (doseq [id [1 2]] (analysis/save-feedback! ds id {:rpe 9}))
      (testing "last week's hard session is still one on Monday, an easy run at RPE 9 a signal"
        (is (= ["rpe-high:2"] (map :key (on "2027-01-17"))))
        (is (= ["rpe-high:2"] (map :key (on monday)))))
      (testing "the plan reaches back as far as the activities, and on to the end of next week"
        (doseq [date ["2026-12-06" "2026-12-07" "2027-01-31" "2027-02-01"]] (plan! date "GYM_UPPER" 30))
        (with-redefs [plan/today (constantly monday)]
          (is (= ["2026-12-07" "2027-01-14" "2027-01-16" "2027-01-31"]
                 (map :date (:workouts (planner/adapt-inputs ds monday)))))))
      (testing "only this week's missed sessions and minutes count"
        (plan! "2027-01-15" "THR" 60)
        (plan! "2027-01-17" "LONG" 120)
        (is (= #{:rpe-high} (ids (on monday))) "missed last week")
        (plan! monday "THR" 60)
        (plan! "2027-01-23" "EASY" 60)
        (let [sigs (on "2027-01-19")]
          (is (= [(str "missed:" (:id (first (plan/workouts ds monday monday))))]
                 (map :key (filter #(= :missed-key (:id %)) sigs))))
          (is (= "60 of 120 planned running minutes missed this week (> 30%): don't raise volume next week"
                 (:message (by sigs :missed-volume)))))))))

(deftest upcoming-long-run-test
  (testing "only a long run from today on can be the next one, whatever the plan behind it holds"
    (let [trigger? (fn [date]
                     (:trigger? (by (adapt/signals
                                     (assoc calm :acts [(run 7 "2027-01-09" 120 :decoupling 11.2)]
                                            :workouts [{:id 1 :date date :session_id "LONG" :status "planned"
                                                        :distance_km 24}]))
                                    :long-drift)))]
      (is (= [false true] (map trigger? ["2027-01-13" today]))))))

(deftest missed-and-done-test
  (let [past [{:id 1 :date "2020-01-01" :slot "AM" :session_id "EASY" :status "planned"}
              {:id 2 :date "2020-01-01" :slot "PM" :session_id "GYM_UPPER" :status "done"}
              {:id 3 :date "2020-01-02" :slot "AM" :session_id "EASY" :status "planned"}]
        res  (plan/with-done past [{:id 9 :date "2020-01-02" :sport "running"}] "2020-01-05")]
    (is (= ["missed" "done" "done"] (map :status res)))))

(deftest validate-adjustment-test
  (let [in-scope [{:id 1 :date "2027-01-15" :slot "AM" :session_id "THR" :status "planned" :distance_km 10}
                  {:id 2 :date "2027-01-13" :slot "AM" :session_id "EASY" :status "done" :distance_km 8}]
        ch       (fn [op id date s] (assoc base-w :op op :workout_id id :date date :session_id s))
        {:keys [response]} (planner/validate-adjustment
                            today "2027-01-24"
                            {:summary "s" :warnings []
                             :changes [(ch "change" 1 "2027-01-15" "EASY")   ; ok
                                       (ch "change" 2 "2027-01-13" "REC")    ; done session: dropped
                                       (ch "remove" 99 "2027-01-15" "EASY")  ; unknown id: dropped
                                       (ch "add" 0 "2027-01-12" "EASY")      ; before today: dropped
                                       (ch "add" 0 "2027-01-18" "EASY")]}    ; ok
                            in-scope (constantly {}) {})]
    (is (= [["change" 1] ["add" 0]] (map (juxt :op :workout_id) (:changes response))))))

(deftest adjustment-run-length-test
  (let [in-scope [{:id 1 :date "2027-01-14" :slot "AM" :session_id "EASY" :status "done" :duration_min 90}
                  {:id 2 :date "2027-01-15" :slot "AM" :session_id "EASY" :status "planned" :duration_min 66}
                  {:id 3 :date "2027-01-20" :slot "AM" :session_id "EASY" :status "planned" :duration_min 60}]
        ch       (fn [op id date mins]
                   (assoc base-w :op op :workout_id id :date date :session_id "EASY" :duration_min mins))
        warnings (fn [& changes]
                   (:warnings (planner/validate-adjustment
                               today "2027-01-24" {:summary "s" :warnings [] :changes (vec changes)}
                               in-scope (constantly {}) {:runs [{:date "2027-01-14" :min 60}]})))]
    (testing "against the recorded runs; what a done session had planned doesn't count"
      (is (= [] (warnings (ch "change" 2 "2027-01-15" 66))))
      (is (re-find #"2027-01-15 is 67 min, over the limit of 66 min" (str (warnings (ch "change" 2 "2027-01-15" 67))))))
    (testing "next week is checked against this week's sessions as they'd be after the changes"
      (is (= [] (warnings (ch "change" 3 "2027-01-20" 72))) "66 min stays planned: up to 72")
      (is (re-find #"2027-01-20 is 72 min, over the limit of 66 min"
                   (str (warnings (ch "change" 3 "2027-01-20" 72) (ch "remove" 2 "2027-01-15" 66)))))))
  (testing "a change this week also shows when it puts next week's unchanged run over its limit"
    (let [in-scope [{:id 1 :date "2027-01-15" :slot "AM" :session_id "EASY" :status "planned" :duration_min 66}
                    {:id 2 :date "2027-01-20" :slot "AM" :session_id "EASY" :status "planned" :duration_min 72}
                    {:id 3 :date "2027-01-23" :slot "AM" :session_id "EASY" :status "planned" :duration_min 100}]
          warnings (fn [op mins]
                     (filter #(re-find #"The run on 2027-01-2" %)
                             (:warnings (planner/validate-adjustment
                                         today "2027-01-24"
                                         {:summary "s" :warnings []
                                          :changes [(assoc base-w :op op :workout_id 1 :date "2027-01-15"
                                                           :session_id "EASY" :duration_min mins)]}
                                         in-scope (constantly {}) {:runs [{:date "2027-01-13" :min 60}]}))))]
      (is (= 1 (count (warnings "remove" 66))))
      (is (re-find #"2027-01-20 is 72 min, over the limit of 66 min" (str (vec (warnings "remove" 66)))))
      (is (= [] (warnings "change" 66)) "one that was over before isn't the change's doing")
      (is (= [] (warnings "change" 75)) "nor when the change only moves its limit"))))

(deftest adjustment-cycling-test
  (let [in-scope [{:id 1 :date "2027-01-15" :slot "AM" :session_id "RIDE" :status "planned" :duration_min 120}
                  {:id 2 :date "2027-01-20" :slot "AM" :session_id "RIDE" :status "planned" :duration_min 140}]
        adjust   (fn [sport & changes]
                   (planner/validate-adjustment
                    today "2027-01-24" {:summary "s" :warnings [] :changes (vec changes)}
                    in-scope (constantly {}) {:sport sport :rides [{:date "2027-01-13" :min 110}]}))
        ch       (fn [op id mins & [session]]
                   (assoc base-w :op op :workout_id id :date "2027-01-15" :session_id (or session "RIDE")
                          :duration_min mins))]
    (testing "rides against the rides before, next week's unchanged one too"
      (is (= [] (:warnings (adjust :cycling (ch "change" 1 130)))))
      (is (= ["The ride on 2027-01-15 is 131 min, over the limit of 130 min: the longest ride of the 30 days before is 110 min (Cycling: Replaces in GENERAL)."]
             (:warnings (adjust :cycling (ch "change" 1 131)))))
      (is (re-find #"2027-01-20 is 140 min, over the limit of 130"
                   (str (:warnings (adjust :cycling (ch "remove" 1 120))))))
      (is (= [] (:warnings (adjust :running (ch "change" 1 200)))) "a runner's aren't checked"))
    (testing "the answer may use the sessions its request offered, no others"
      (is (some? (adjust :cycling (ch "change" 1 60 "RIDE_THR"))))
      (is (thrown? Exception (adjust :cycling (ch "change" 1 60 "THR"))))
      (is (thrown? Exception (adjust :running (ch "change" 1 60 "RIDE_THR")))))))

(deftest breathing-signal-test
  (let [night (fn [date resp spo2] {:date date :resp_sleep resp :resp_limit 13.0 :spo2_avg spo2 :spo2_floor 93.0})
        sigs  #(adapt/signals (assoc calm :wellness %))]
    (testing "two nights over the athlete's normal"
      (is (= #{:resp-high :spo2-low}
             (ids (sigs [(night "2027-01-13" 14.0 92.0) (night "2027-01-14" 13.0 93.0)])))))
    (testing "one night, or no normal yet, says nothing"
      (is (empty? (sigs [(night "2027-01-13" 11.0 96.0) (night "2027-01-14" 14.0 92.0)])))
      (is (empty? (sigs [{:date "2027-01-13" :resp_sleep 20.0} {:date "2027-01-14" :resp_sleep 20.0}]))))))
