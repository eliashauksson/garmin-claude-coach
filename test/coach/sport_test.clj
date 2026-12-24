(ns coach.sport-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.metrics :as m]
            [coach.plan :as plan]
            [coach.sport :as sport]))

(def sports
  "[type key, family, whether its power counts, the planned session it fulfils]"
  [["running" "run" false "EASY"]
   ["trail_running" "run" false "EASY"]
   ["indoor_running" "run" false "EASY"]
   ["virtual_run" "run" false "EASY"]
   ["ultra_run" "run" false "EASY"]
   ["obstacle_run" "run" false "EASY"]
   ["cycling" "bike" true "RIDE"]
   ["road_biking" "bike" true "RIDE"]
   ["mountain_biking" "bike" true "RIDE"]
   ["gravel_cycling" "bike" true "RIDE"]
   ["indoor_cycling" "bike" true "RIDE"]
   ["cyclocross" "bike" true "RIDE"]
   ["virtual_ride" "bike" true "RIDE"]
   ["e_bike_fitness" "bike" false "RIDE"]
   ["e_bike_mountain" "bike" false "RIDE"]
   ["e_biking" "bike" false "RIDE"]
   ["e_mountain_biking" "bike" false "RIDE"]
   ["lap_swimming" "swim" false "SWIM_EASY"]
   ["open_water_swimming" "swim" false "SWIM_EASY"]
   ["triathlon" "other" false nil]
   ["multi_sport" "other" false nil]
   ["hiking" "hike" false "HIKE"]
   ["casual_walking" "hike" false "HIKE"]
   ["mountaineering" "hike" false nil]
   ["backcountry_skiing" "ski" false nil]
   ["resort_snowboarding" "ski" false nil]
   ["strength_training" "strength" false "GYM_UPPER"]
   ["indoor_cardio" "strength" false nil]
   ["hiit" "strength" false nil]
   ["yoga" "strength" false nil]
   ["bouldering" "other" false nil]
   ["elliptical" "other" false nil]
   [nil "other" false nil]])

(deftest family-test
  (doseq [[sport family] sports]
    (is (= family (sport/family sport)) sport))
  (is (= "bike" (sport/family "Road_Biking")) "whatever the case"))

(deftest unassisted-ride-test
  (doseq [[sport _ power?] sports]
    (is (= power? (sport/unassisted-ride? sport)) sport))
  (is (not (sport/unassisted-ride? "E_BIKE_FITNESS"))))

(deftest fulfilled-session-test
  (testing "the planned session each sport marks done"
    (doseq [[sport _ _ session] sports]
      (is (= (if session [session] [])
             (map :session_id
                  (filter :activity_id
                          (plan/with-done (for [s ["EASY" "RIDE" "HIKE" "GYM_UPPER" "SWIM_EASY"]]
                                            {:date "2026-11-02" :slot "AM" :session_id s :status "planned"})
                            [{:id 1 :date "2026-11-02" :sport sport}] "2026-11-02"))))
          sport))))

(deftest mountain-session-test
  (testing "what a mountain athlete's planned session is ticked off by, and what counts in their time"
    (doseq [[type-key mountain?] [["hiking" true] ["rucking" true] ["floor_climbing" true] ["casual_walking" true]
                                  ["walking" true] ["mountaineering" true]
                                  ["stair_climbing" true] ["backcountry_skiing" true]
                                  ["backcountry_skiing_snowboarding_ws" true] ["Hiking" true]
                                  ["resort_skiing" false] ["resort_snowboarding" false]
                                  ["resort_skiing_snowboarding_ws" false]
                                  ["cross_country_skiing" false] ["skate_skiing_ws" false] ["rock_climbing" false]
                                  ["indoor_climbing" false] ["bouldering" false] ["trail_running" false]
                                  ["cycling" false] [nil false]]]
      (is (= mountain? (sport/fulfils? :mountain type-key) (sport/trains? :mountain type-key)) (str type-key)))))

(defn- day
  "[status, activity] of each of the `sessions` [[slot id] ...] of a day with `activities` [type-key ...]."
  [sessions activities & [status]]
  (->> (plan/with-done (for [[slot id] sessions]
                         {:id id :date "2026-11-02" :slot slot :session_id id :status (or status "planned")})
         (map-indexed (fn [i s] {:id i :date "2026-11-02" :sport s}) activities)
         "2026-11-03")
       (map (juxt :session_id :status :activity_id))))

(deftest run-for-a-mountain-session-test
  (testing "a treadmill or hill run stands in on a day without a mountain activity"
    (is (= [["MTN_EASY" "done" 0]] (day [["AM" "MTN_EASY"]] ["treadmill_running"]))))
  (testing "not on a day with one"
    (is (= [["MTN_EASY" "done" 1]] (day [["AM" "MTN_EASY"]] ["running" "hiking"])))
    (is (= [["MTN_EASY" "done" 1] ["MTN_LONG" "missed" nil]]
           (day [["AM" "MTN_EASY"] ["PM" "MTN_LONG"]] ["running" "hiking"]))))
  (testing "a planned run comes first, also when it is the later session"
    (is (= [["MTN_EASY" "missed" nil] ["EASY" "done" 0]] (day [["AM" "MTN_EASY"] ["PM" "EASY"]] ["running"])))
    (is (= [["MTN_EASY" "done" 1] ["EASY" "done" 0]] (day [["AM" "MTN_EASY"] ["PM" "EASY"]] ["running" "running"]))))
  (testing "nothing else stands in, and nothing fills a skipped session"
    (is (= [["MTN_EASY" "missed" nil]] (day [["AM" "MTN_EASY"]] ["cycling" "resort_skiing"])))
    (is (= [["MTN_EASY" "skipped" nil]] (day [["AM" "MTN_EASY"]] ["running"] "skipped"))))
  (testing "a runner's hike as before: no tour, no climb, no run"
    (is (= [["HIKE" "missed" nil]] (day [["AM" "HIKE"]] ["mountaineering" "backcountry_skiing" "running"])))
    (is (= [["HIKE" "done" 0]] (day [["AM" "HIKE"]] ["hiking"])))))

(deftest closest-mountain-activity-test
  (let [done (fn [sessions activities]
               (->> (plan/with-done (for [[slot id mins] sessions]
                                      {:date "2026-11-02" :slot slot :session_id id :status "planned"
                                       :duration_min mins})
                      (for [[id sport mins moving] activities]
                        {:id id :date "2026-11-02" :sport sport :duration_s (* 60 mins)
                         :moving_s (* 60 (or moving mins))})
                      "2026-11-03")
                    (map (juxt :session_id :activity_id :deviation))))]
    (testing "a short walk doesn't take the place of the tour, whichever comes first; the whole time counts"
      (doseq [acts [[[:walk "walking" 15] [:tour "mountaineering" 360 15]]
                    [[:tour "mountaineering" 360 15] [:walk "walking" 15]]]]
        (is (= [["MTN_LONG" :tour nil]] (done [["AM" "MTN_LONG" 360]] acts)))
        (is (= [["MTN_REC" :walk nil] ["MTN_LONG" :tour nil]]
               (done [["AM" "MTN_REC" 16] ["PM" "MTN_LONG" 360]] acts)))))
    (testing "without a planned time, and for a runner's hike: the first"
      (doseq [id ["MTN_LONG" "HIKE"]]
        (is (= [[id :tour]] (map #(take 2 %) (done [["AM" id (if (= "HIKE" id) 15 0)]]
                                                   [[:tour "hiking" 360] [:walk "walking" 15]]))) id)))))

(deftest load-from-power-test
  (let [n      1200
        stream {:t (vec (range n)) :hr (vec (repeat n 140)) :power (vec (repeat n 200))}
        method #(:tss_method (m/activity-metrics {:sport % :moving_s n} stream
                                                 {:ftp 250 :lthr 170 :max_hr 190 :rest_hr 50}))]
    (is (= "TSS" (method "cyclocross")) "scored from power")
    (is (= "hrTSS" (method "e_bike_mountain")) "an e-bike's from heart rate")))

(deftest load-from-pace-test
  (let [n      1200
        stream {:t (vec (range n)) :hr (vec (repeat n 140)) :speed (vec (repeat n 3.0)) :alt (vec (repeat n 500.0))}
        method #(:tss_method (m/activity-metrics {:sport % :moving_s n} stream
                                                 {:threshold_speed 3.5 :lthr 170 :max_hr 190 :rest_hr 50}))]
    (doseq [sport ["running" "virtual_run" "ultra_run" "obstacle_run"]]
      (is (= "rTSS" (method sport)) (str sport " is scored from its pace")))
    (is (= "hrTSS" (method "hiking")) "a hike from heart rate")))

(deftest trains-test
  (testing "in the plan's checks a ride counts only without a motor, everything else as the session it fulfils"
    (is (= [[true false] [true false] [false false] [false true] [false false]]
           (for [s ["road_biking" "virtual_ride" "e_bike_fitness" "trail_running" "yoga"]]
             [(sport/trains? :ride s) (sport/trains? :run s)])))
    (is (sport/trains? :hike "hiking"))
    (is (not (sport/trains? :run nil)))))
