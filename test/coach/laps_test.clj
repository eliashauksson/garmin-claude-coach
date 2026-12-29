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
  (testing "every name for a kind"
    (let [names ["WARMUP" "INTERVAL" "RECOVERY" "REST" "COOLDOWN" "ACTIVE"]
          kinds ["warmup" "work" "rest" "rest" "cooldown" nil]]
      (is (= kinds (map :kind (laps/from-garmin {:laps (for [n names] {:duration_seconds 60 :intensity_type n})} nil))))
      (is (= kinds (map :kind (laps/from-fit {"lap" (for [n [2 5 4 1 3 0]] {"total_timer_time" 60 "intensity" n})}))))))
  (testing "a lap without a start begins where the one before ended; one standing still has 0 m"
    (is (= [{:start 0 :sec 60.0 :span 60.0 :m 200.0} {:start 60 :sec 30.0 :span 40.0 :m 0.0}
            {:start 100 :sec 60.0 :span 60.0}]
           (laps/from-garmin {:laps [{:start_time_gmt "2030-05-01T08:00:00.0" :duration_seconds 60 :distance_meters 200}
                                     {:duration_seconds 30 :elapsed_duration_seconds 40 :distance_meters 0}
                                     {:start_time_gmt "2030-05-01T08:01:40.0" :duration_seconds 60}]}
                             "2030-05-01 08:00:00"))))
  (is (= [] (laps/from-garmin "No splits found for activity with ID 1" "2030-05-01 08:00:00")))
  (is (= [] (laps/from-fit {"record" [{"timestamp" 1}]}))))

(def ^:private with-workout
  (concat [(lap 2000 700 "warmup" 0)]
          (mapcat (fn [sec] [(lap 1000 sec "work" 1) (lap 400 180 "rest" 2)]) [240 236 232 240])
          [(lap 1500 520 "cooldown" 4)]))
(def ^:private by-button (map #(dissoc % :kind :step) with-workout))

(deftest an-interval-session
  (doseq [laps [with-workout by-button]]
    (let [{:keys [n by m sec slowest fastest size]} (laps/session laps)]
      (is (= [4 :m 1000.0] [n by size]))
      (is (= [4000.0 948.0] [m sec]))
      (is (= [(/ 1000.0 240) (/ 1000.0 232)] [slowest fastest]))))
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

(deftest what-the-watch-calls-work
  (let [reps (fn [rest-kind] (mapcat (fn [i] [(lap 1000 240 "work" (* 2 i)) (lap 400 180 rest-kind (inc (* 2 i)))])
                                       (range 4)))
        n    (comp :n laps/session)]
    (testing "a warm-up and steps of their own will do, without rests"
      (is (= 3 (n [(lap 2000 700 "warmup" 0)
                   (lap 1000 250 "work" 1) (lap 1000 240 "work" 2) (lap 1000 230 "work" 3)]))))
    (testing "but not work alone: Garmin calls ordinary laps that too"
      (is (nil? (n [(lap 1100 300 "work" 1) (lap 1000 290 "work" 2) (lap 1200 330 "work" 3) (lap 1000 280 "work" 4)])))
      (is (nil? (n (cons (lap 2000 700 "warmup") (repeat 5 (lap 1000 300 "work")))))))
    (testing "rests, and the fast laps without a name: by the pace"
      (is (= 4 (n (concat [(lap 2000 700)] (map #(if (= "work" (:kind %)) (dissoc % :kind) %) (reps "rest")))))))
    (is (= 4 (n (reps "rest"))))))

(deftest workouts-as-garmin-sends-them
  ;; shapes seen on a real account, the numbers made up: the fast laps are ACTIVE, the breaks RECOVERY
  (let [read (fn [& rows]
               (laps/session (laps/from-garmin {:laps (for [[kind sec m step] rows]
                                                        {:intensity_type kind :duration_seconds sec :distance_meters m
                                                         :workout_step_index step})} nil)))
        told (juxt :n :by :size)
        warm ["WARMUP" 600 1600 0]
        cool ["COOLDOWN" 600 1500 4]
        reps (fn [n fast rest*] (apply concat (repeat n [fast rest*])))]
    (testing "breaks as long as the fast laps, in seconds"
      (is (= [6 :sec 120.0] (told (apply read (concat [warm] (map (fn [[k s m i] d] [k s (+ m d) i])
                                                                  (reps 6 ["ACTIVE" 120 500 1] ["RECOVERY" 120 150 2])
                                                                  (cycle [0 0 9 0])) [cool]))))))
    (testing "breaks run nearly as fast: the names count, not the pace"
      (is (= [5 :m 1000.0]
             (told (apply read (concat [warm] (reps 5 ["ACTIVE" 240 1000 1] ["RECOVERY" 105 400 2]) [cool]))))))
    (testing "the rest of the workout skipped: laps of a second or two"
      (is (= [4 :m 400.0]
             (told (apply read (concat [warm] (reps 3 ["ACTIVE" 100 400 1] ["RECOVERY" 110 200 2])
                                       [["ACTIVE" 100 400 1] ["RECOVERY" 70 90 2]]
                                       (reps 2 ["ACTIVE" 1 2 4] ["RECOVERY" 1 1 5]) [["COOLDOWN" 60 100 7]]))))))
    (testing "planned in minutes, though the metres are nearly the same too"
      (is (= [4 :sec 240.0]
             (told (apply read (concat [warm] (mapcat (fn [m] [["ACTIVE" 240 m 1] ["RECOVERY" 180 350 2]])
                                                      [1000 1004 997 1002]) [cool]))))))
    (testing "planned in metres"
      (is (= [4 :m 1000.0]
             (told (apply read (concat [warm] (mapcat (fn [s] [["ACTIVE" s 1000 1] ["RECOVERY" 180 350 2]])
                                                      [240 240.3 239.8 240.1]) [cool]))))))))

(deftest the-lap-button
  (let [n     (comp :n laps/session)
        ;; slow laps at 300 s per km, the fast ones `by` times as fast
        times (fn [by] (concat [(lap 2000 600)] (mapcat (fn [_] [(lap 1000 (/ 300 by)) (lap 400 120)]) (range 3))))]
    (is (= 3 (n (times 1.12))) "12 % quicker is enough")
    (is (nil? (n (times 1.115))))
    (is (= 6 (n (cons (lap 200 240) (mapcat (fn [_] [(lap 0 20) (lap 100 95)]) (range 7)))))
        "standing at the wall between")
    (testing "the button pressed twice by mistake"
      (is (= 4 (n (concat [(lap 2000 700)] (interleave (repeat 2 (lap 1000 240)) (repeat (lap 400 180))) [(lap 4 1)]
                          (interleave (repeat 2 (lap 1000 240)) (repeat (lap 400 180))))))))
    (testing "breaks that take as long as the fast laps"
      (is (= 5 (n (cons (lap 2000 700) (mapcat (fn [_] [(lap 500 120) (lap 150 120)]) (range 5)))))))
    (testing "a hill up and down again in laps of about a kilometre"
      (is (nil? (n (map lap (cycle [1000 1020 990]) [360 270 360 270 360 270 360])))))))

(deftest without-a-distance
  (let [rest* (lap 200 90 "rest")
        s     (laps/session [(lap 1000 240 "work") rest* (lap 1000 240 "work") rest*
                             (dissoc (lap 1000 240 "work") :m)])]
    (is (= [3 720.0 nil nil :sec] ((juxt :n :sec :m :fastest :by) s)) "one distance missing: no pace")))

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
      (is (laps/automatic? [(lap 1000 300) (lap 400 125)]))
      (is (not (laps/automatic? [(lap 3000 900) (lap 7000 2100)])) "two laps pressed")
      (is (not (laps/automatic? by-button)))
      (is (not (laps/automatic? (concat (kms 300 302) [(lap 400 200 "rest") (lap 1000 250)])))))))

(deftest the-same-session
  (let [s (fn [n m & [sec]] {:n n :by (cond m :m sec :sec) :lengths (cond-> {} m (assoc :m m) sec (assoc :sec sec))})]
    (is (laps/same? (s 5 1000) (s 6 1000)))
    (is (not (laps/same? (s 5 1000) (s 7 1000))))
    (is (laps/same? (s 5 1000) (s 5 1080)) "8 % itself still counts")
    (is (laps/same? (s 5 1080) (s 5 1000)))
    (is (not (laps/same? (s 5 1000) (s 5 1090))))
    (is (not (laps/same? (s 5 180) (s 5 nil 180))) "metres aren't seconds")
    (is (not (laps/same? (s 5 nil) (s 5 nil))) "two pyramids")
    (is (not (laps/same? (s 5 3000 360) (s 5 2000 360))) "as long in minutes, but not in metres")
    (is (laps/same? (assoc (s 5 1000 240) :by :sec) (assoc (s 5 880 240) :by :sec)) "4 minutes, one day slower")
    (is (laps/same? (s 5 1000 240) (s 5 nil 240)) "one of them without even metres"))
  (testing "GPS and times vary: the same kilometres whichever was steadier on the day"
    (let [day  (fn [ms secs] (laps/session (cons (lap 2000 700)
                                                  (mapcat (fn [m sec] [(lap m sec) (lap 400 180)]) ms secs))))
          days [(day [1000 1008 995 1000] [240 241 240 240]) (day [1000 1003 998 1001] [236 240 243 238])
                (day [999 1000 1001 1000] [240 240 240 240])]]
      (is (= [:m :m :m] (map :by days)))
      (is (every? true? (for [a days b days] (laps/same? a b)))))))
