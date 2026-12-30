(ns coach.mobility-test
  "The week 2027-02-01 (a Monday) to 2027-02-07, counted by hand."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.mobility :as mobility]))

(defn- gym [id day status & [more]]
  (merge {:id id :date (str "2027-02-0" day) :session_id "GYM_LOWER" :status status} more))
(defn- routine [day status] {:date (str "2027-02-" day) :session_id "STRETCH_LEGS" :status status})

(defn- goal [plan & [logs]]
  (let [{:keys [strength stretching]} (mobility/week-goal plan logs "2027-02-01" "2027-02-07")]
    [((juxt :done :total) strength) ((juxt :done :total) stretching)]))

(deftest the-goal-of-the-week
  (is (= [[1 2] [2 3]]
         (goal {:workouts  [(gym 1 1 "done") (gym 2 5 "planned")
                            {:id 3 :date "2027-02-02" :session_id "RUN_EASY" :status "done"}]
                :stretches [(routine "01" "done") (routine "03" "done") (routine "06" "planned")
                            (routine "08" "done")]}))
      "only strength counts as strength, and only this week")
  (is (= [[0 0] [0 0]] (goal {}) (goal nil)))
  (testing "missed stays in the goal, skipped doesn't"
    (is (= [[0 1] [0 1]] (goal {:workouts [(gym 1 1 "missed") (gym 2 2 "skipped")]
                                :stretches [(routine "01" "planned") (routine "02" "skipped")]}))))
  (testing "strength without a planned session counts, once a day"
    (is (= [2 2] (first (goal {:workouts [(gym 1 1 "done")] :extra [{:date "2027-02-04" :sport "strength_training"}
                                                                    {:date "2027-02-05" :sport "yoga"}]}
                              [{:date "2027-02-04" :workout_id nil} {:date "2027-01-30" :workout_id nil}])))
        "its log and its recording are one")
    (is (= [1 1] (first (goal {:workouts [(gym 1 1 "done")]} [{:date "2027-02-01" :workout_id 1}])))
        "the log that ticked off the planned one isn't another")
    (is (= [1 1] (first (goal {:workouts [(gym 1 1 "done")]} [{:date "2027-02-01" :workout_id nil}])))
        "nor is one on that day that the watch had ticked off first")
    (is (= [1 2] (first (goal {:workouts [(gym 1 3 "planned") (gym 2 5 "planned" )]} [{:date "2027-02-02"}]))))
    (is (= [1 1] (first (goal {:workouts [(gym 9 2 "done" {:session_id "OWN_GYM" :own true})]
                               :extra [{:date "2027-02-02" :sport "strength_training" :workout_id 9}]})))
        "the athlete's own session is what was done, not what the plan wants")))

(deftest the-next-routine
  (is (= "2027-02-03" (:date (mobility/next-stretch {:stretches [(routine "06" "planned") (routine "01" "planned")
                                                                 (routine "02" "done") (routine "03" "planned")]}
                                                    "2027-02-02"))))
  (is (nil? (mobility/next-stretch {} "2027-02-02"))))

(deftest it-only-counts
  (testing "nothing on the server reads the goal, so no load, rule or warning can depend on it"
    (is (= [] (for [f (file-seq (io/file "src/clj")) :when (and (.isFile f) (str/includes? (slurp f) "coach.mobility"))]
                (str f))))))
