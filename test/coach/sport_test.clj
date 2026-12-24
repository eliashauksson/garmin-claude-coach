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
   ["lap_swimming" "swim" false nil]
   ["open_water_swimming" "swim" false nil]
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
                          (plan/with-done (for [s ["EASY" "RIDE" "HIKE" "GYM_UPPER"]]
                                            {:date "2026-11-02" :slot "AM" :session_id s :status "planned"})
                            [{:id 1 :date "2026-11-02" :sport sport}] "2026-11-02"))))
          sport))))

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
