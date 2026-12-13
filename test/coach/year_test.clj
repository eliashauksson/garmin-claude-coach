(ns coach.year-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.db :as db]
            [coach.overview :as overview]
            [coach.year :as y]
            [coach.year-data :as year-data]))

(def today "2026-12-13")
(def this-year (y/span 2026 today))

(defn- act [date & {:as kv}]
  (merge {:id date :date date :start (str date "T07:00:00") :sport "running" :family "run" :name "Run"
          :duration_s 3600 :distance_m 10000 :climb_m 100 :load 50}
         kv))

(deftest span-test
  (is (= {:year 2025 :from "2025-01-01" :to "2025-12-31" :in_progress false} (y/span 2025 today)))
  (is (= {:year 2026 :from "2026-01-01" :to today :in_progress true} this-year))
  (testing "the same dates of the year before"
    (is (= {:from "2025-01-01" :to "2025-12-13"} (y/span-before this-year)))
    (is (= {:from "2025-01-01" :to "2025-12-31"} (y/span-before (y/span 2026 "2026-12-31"))))
    (is (= {:from "2024-01-01" :to "2024-12-31"} (y/span-before (y/span 2025 today)))))
  (testing "leap years"
    (is (= "2027-02-28" (:to (y/span-before (y/span 2028 "2028-02-29")))))
    (is (= "2028-02-28" (:to (y/span-before (y/span 2029 "2029-02-28")))))))

(deftest totals-test
  (is (= {:sessions 3 :active_days 2 :hours 3.5 :km 21 :climb_m 301 :load 150}
         (y/totals [(act "2026-03-01" :duration_s 5500 :distance_m 10400 :climb_m 100.4 :load 49.6)
                    (act "2026-03-01" :distance_m 10400 :climb_m 100.4 :load 49.6)
                    (act "2026-03-02" :distance_m nil :climb_m 100.4 :load 50.4)]))
      "two activities on a day are one active day; summed first, rounded last")
  (testing "what no activity has is left out, not zero"
    (is (= {:sessions 1 :active_days 1 :hours 1.0}
           (y/totals [(act "2026-03-01" :distance_m 0.0 :climb_m nil :load nil)])))))

(deftest agrees-with-overview-test
  ;; the hours, km and load formula exists in both namespaces
  (let [acts [(act "2026-12-01" :duration_s 4321 :distance_m 12345.6 :load 81.4)
              (act "2026-12-05" :duration_s 22500 :distance_m 40404 :load 120.3)
              (act today :duration_s 999 :distance_m nil :load nil)]
        ks   [:hours :km :load :sessions]]
    (is (= (select-keys (overview/period acts today) ks) (select-keys (y/totals acts) ks)))))

(deftest sections-add-up-test
  (let [acts [(act "2026-01-05") (act "2026-03-01" :family "bike" :duration_s 9000) (act "2026-03-07" :family "bike")
              (act "2026-12-13" :family "swim")]
        s    (y/summary this-year acts [])]
    (is (= ["bike" "run" "swim"] (map :family (:sports s))) "most hours first, then by name")
    (doseq [k [:sports :months :weekdays]]
      (is (= 4 (get-in s [:totals :sessions]) (reduce + (map :sessions (k s)))) (name k)))))

(deftest months-and-weekdays-test
  (let [acts [(act "2026-01-05") (act "2026-03-01" :duration_s 5400) (act "2026-03-02" :family "bike")]
        ms   (y/months acts (y/span 2026 "2026-04-10"))]
    (is (= [[1 1] [2 0] [3 2] [4 0]] (map (juxt :month :sessions) ms))
        "a month without activity is there, the months after today are not")
    (is (= {:month 2 :sessions 0 :active_days 0 :hours 0.0 :families {}} (second ms)))
    (is (= {"run" 1.5 "bike" 1.0} (:families (nth ms 2))))
    (is (= [2 0 0 0 0 0 1] (map :sessions (y/weekdays acts))) "Monday first")))

(deftest streaks-test
  (testing "across the end of February and a Sunday"
    (is (= {:days  {:length 3 :from "2026-02-28" :to "2026-03-02"}
            :weeks {:length 2 :from "2026-02-23" :to "2026-03-08"}}
           (y/streaks [(act "2026-03-02") (act "2026-01-05") (act "2026-03-01") (act "2026-02-28") (act "2026-03-01")]
                      this-year))))
  (testing "the earliest of two equal ones; its week is cut at the year's start"
    (is (= {:days  {:length 1 :from "2026-01-01" :to "2026-01-01"}
            :weeks {:length 1 :from "2026-01-01" :to "2026-01-04"}}
           (y/streaks [(act "2026-06-10") (act "2026-01-01")] this-year))))
  (testing "a week still running ends today"
    (is (= "2026-12-09" (get-in (y/streaks [(act "2026-12-08")] (y/span 2026 "2026-12-09")) [:weeks :to])))))

(deftest biggest-test
  (let [b (y/biggest [(act "2026-05-02" :id "late" :duration_s 7200 :load 90)
                      (act "2026-05-01" :id "evening" :duration_s 7200 :start "2026-05-01T18:00:00" :climb_m nil)
                      (act "2026-05-01" :id "morning" :duration_s 7200 :distance_m nil :climb_m nil)])]
    (is (= "morning" (get-in b [:duration_s :id])) "a tie goes to the earlier start")
    (is (= "evening" (get-in b [:distance_m :id])) "an activity without distance never wins")
    (is (= ["late" 90] ((juxt :id :load) (:load b)))))
  (is (= [:duration_s] (keys (y/biggest [(act "2026-05-01" :distance_m 0 :climb_m nil :load nil)])))
      "a measure nothing has is left out"))

(deftest year-data-test
  (let [f  (doto (java.io.File/createTempFile "coach-year" ".db") .deleteOnExit)
        ds (doto (db/datasource (str f)) db/migrate!)]
    (db/upsert-activities!
     ds (map-indexed (fn [i [date load]]
                       {:id (inc i) :date date :start_time_local (str date "T07:00:00") :sport "cycling" :name "Ride"
                        :duration_s 3600 :distance_m 20000 :elev_gain_m 300 :training_load load :raw {}})
                     [["2025-12-13" 40] ["2025-12-14" 40] ["2025-12-31" 40] ["2026-01-01" 50] ["2026-01-02" nil]
                      ["2024-06-01" 30]]))
    (db/upsert-metrics! ds [{:activity_id 5 :load_est 70}])
    (let [s (year-data/summary ds 2026 today)]
      (is (= [2026 2025 2024] (:years s)))
      (is (= {:sessions 2 :active_days 2 :hours 2.0 :km 40 :climb_m 600 :load 120} (dissoc (:totals s) :previous))
          "our load where Garmin has none")
      (is (= 1 (get-in s [:totals :previous :sessions])) "nothing after the same date of the year before")
      (is (= {:length 2 :from "2026-01-01" :to "2026-01-02"} (get-in s [:streaks :days])) "not across the year's end"))
    (is (not (contains? (:totals (year-data/summary ds 2025 today)) :previous))
        "2024 has an activity, but the records begin in it")
    (is (= {:year 2023 :from "2023-01-01" :to "2023-12-31" :in_progress false :years [2026 2025 2024]}
           (year-data/summary ds 2023 today))
        "a year without activities has no sections")))
