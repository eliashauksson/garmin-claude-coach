(ns coach.laps-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.laps :as laps]))

(defn- near? [a b tolerance] (<= (Math/abs (double (- a b))) tolerance))
(defn- lap [m sec & [kind step]]
  (cond-> {:m (double m) :sec (double sec)} kind (assoc :kind kind) step (assoc :step step)))

(deftest both-watches-read-alike
  ;; 2 km warm-up in 10 min, then a kilometre in 4 min with 5 s of standing in it
  (let [laps [{:start 0 :sec 600.0 :span 600.0 :m 2000.0 :hr 130.0 :up 10.0 :kind "warmup" :step 0}
              {:start 600 :sec 240.0 :span 245.0 :m 1000.0 :hr 165.0 :power 300.0 :kind "work" :step 1}]]
    (is (= laps (laps/from-garmin
                 {:laps [{:start_time_gmt "2030-05-01T08:00:00.0" :duration_seconds 600.0 :distance_meters 2000.0
                          :avg_hr_bpm 130.0 :elevation_gain_meters 10.0 :intensity_type "WARMUP" :workout_step_index 0}
                         {:start_time_gmt "2030-05-01T08:10:00.0" :duration_seconds 240.0
                          :elapsed_duration_seconds 245.0 :distance_meters 1000.0 :avg_hr_bpm 165.0
                           :avg_power_watts 300.0 :elevation_gain_meters 0.0
                          :intensity_type "INTERVAL" :workout_step_index 1}]}
                 "2030-05-01 08:00:00")))
    (is (= laps (laps/from-fit
                 {"record"  [{"timestamp" 1000000000} {"timestamp" 1000000001}]
                  "lap" [{"start_time" 1000000000 "total_timer_time" 600.0 "total_elapsed_time" 600.0
                          "total_distance" 2000.0 "avg_heart_rate" 130 "total_ascent" 10 "intensity" 2
                          "wkt_step_index" 0}
                         {"start_time" 1000000600 "total_timer_time" 240.0 "total_elapsed_time" 245.0
                          "total_distance" 1000.0 "avg_heart_rate" 165 "avg_power" 300 "intensity" 5
                          "wkt_step_index" 1}]}))))
  (is (= [] (laps/from-garmin "No splits found for activity with ID 1" "2030-05-01 08:00:00")))
  (is (= [] (laps/from-fit {"record" [{"timestamp" 1}]}))))

(def ^:private with-workout
  (concat [(lap 2000 700 "warmup" 0)]
          (mapcat (fn [sec] [(lap 1000 sec "work" 1) (lap 400 180 "rest" 2)]) [240 236 232 240])
          [(lap 1500 520 "cooldown" 4)]))
(def ^:private by-button (map #(dissoc % :kind :step) with-workout))

(deftest an-interval-session
  (doseq [laps [with-workout by-button]]
    (let [{:keys [n by m sec spread size]} (laps/session laps)]
      (is (= [4 :m 1000.0] [n by size]))
      (is (= [4000.0 948.0] [m sec]))
      (is (near? spread 8 1e-9) "240 against 232 s per km")))
  (testing "heart rate by time"
    (let [work (fn [sec hr] (assoc (lap 1000 sec "work") :hr hr)) rest* (assoc (lap 100 90 "rest") :hr 120)]
      (is (near? 153 (:hr (laps/session [(work 100 150) rest* (work 100 150) rest* (work 200 156)])) 1e-9))))
  (testing "minutes instead of metres"
    (is (= [3 :sec 180.0]
           ((juxt :n :by :size) (laps/session (interleave [(lap 800 180) (lap 860 180) (lap 760 180) (lap 850 181)]
                                                          [(lap 200 90) (lap 180 90) (lap 210 90) (lap 200 95)]))))
        "the first lap has no slower one before it, so three are left"))
  (testing "a long repeat the watch cut every kilometre"
    (is (= [3 2000.0] ((juxt :n :size) (laps/session (mapcat (fn [_] [(lap 1000 240 "work" 1) (lap 1000 244 "work" 1)
                                                                      (lap 400 200 "rest" 2)]) (range 3)))))))
  (testing "a pyramid has fast laps, but no length"
    (let [s (laps/session [(lap 200 40 "work") (lap 100 60 "rest") (lap 800 170 "work") (lap 100 60 "rest")
                           (lap 400 80 "work")])]
      (is (= [3 nil] ((juxt :n :by) s))))))

(deftest the-fast-laps-are-marked
  ;; starts in whole seconds, as Garmin gives them, up to half a second before the lap before has ended
  (let [timed (fn [laps] (map (fn [l at] (assoc l :start (Math/round (double at)) :span (:sec l)))
                              laps (reductions + 0 (map :sec laps))))
        laps  (timed (mapcat (fn [_] [(lap 1000 240.4 "work" 1) (lap 400 180.4 "rest" 2)]) (range 4)))
        cut   (timed (mapcat (fn [_] [(lap 1000 240 "work" 1) (lap 1000 244 "work" 1) (lap 400 200 "rest" 2)])
                             (range 3)))]
    (is (= [true nil true nil true nil true nil] (map :fast (laps/marked laps))))
    (is (= [true true nil true true nil true true nil] (map :fast (laps/marked cut))))
    (is (every? (comp nil? :fast) (laps/marked (timed [(lap 1000 300) (lap 1000 301)]))))))

(deftest no-interval-session
  (let [kms (fn [& secs] (map #(lap 1000 %) secs))]
    (is (nil? (laps/session (kms 300 302 298 301 299))) "steady")
    (is (nil? (laps/session (kms 360 270 360 270 360 270 360))) "a hill every other kilometre")
    (is (nil? (laps/session [(lap 2000 700) (lap 1000 240) (lap 400 180) (lap 1000 240) (lap 1500 520)])) "two")
    (is (nil? (laps/session [])))
    (testing "automatic laps"
      (is (laps/automatic? (kms 300 302 298)))
      (is (laps/automatic? (concat (kms 300 302) [(lap 420 130)])))
      (is (laps/automatic? [(lap 9000 3000)]))
      (is (not (laps/automatic? by-button)))
      (is (not (laps/automatic? (concat (kms 300 302) [(lap 400 200 "rest") (lap 1000 250)])))))))

(deftest the-same-session
  (let [s (fn [n m & [by]] {:n n :by (or by :m) :size m})]
    (is (laps/same? (s 5 1000) (s 6 1000)))
    (is (not (laps/same? (s 5 1000) (s 7 1000))))
    (is (laps/same? (s 5 1000) (s 5 1070)))
    (is (not (laps/same? (s 5 1000) (s 5 1090))))
    (is (not (laps/same? (s 5 180) (s 5 180 :sec))))
    (is (not (laps/same? {:n 5} {:n 5})) "two pyramids")))
