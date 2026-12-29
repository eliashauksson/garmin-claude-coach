(ns coach.animation-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.animation :as animation]
            [coach.animation-data :as animation-data]
            [coach.db :as db]
            [coach.track :as track]
            [coach.year :as year]))

(def ^:private near-bern [[[46.95 7.45] [46.96 7.46]]])
(def ^:private near-paris [[[48.85 2.35] [48.86 2.36]]])

(defn- act [date & [m]]
  (merge {:date date :start (str date "T07:00:00") :family "run" :distance_m 10000 :duration_s 3600 :climb_m 100} m))

(deftest groups-test
  (testing "calendar weeks up to 13, months up to 24, then years: every first day by the calendar"
    (is (= {:unit "week" :groups ["2026-01-05" "2026-01-12"]} (animation/groups "2026-01-07" "2026-01-12")))
    (is (= ["week" 13] ((juxt :unit (comp count :groups)) (animation/groups "2026-01-05" "2026-04-05")))
        "91 days from a Monday")
    (is (= {:unit "month" :groups ["2026-01-01" "2026-02-01" "2026-03-01" "2026-04-01"]}
           (animation/groups "2026-01-05" "2026-04-06")) "a day more touches a 14th week")
    (is (= ["month" 24] ((juxt :unit (comp count :groups)) (animation/groups "2025-01-01" "2026-12-31"))))
    (is (= {:unit "year" :groups ["2025-01-01" "2026-01-01" "2027-01-01"]}
           (animation/groups "2025-01-01" "2027-01-01")))))

(deftest answer-test
  (testing "nothing to draw"
    (is (= {} (animation/answer "2026-01-01" "2026-12-31" []))))
  (testing "the oldest first; without GPS an activity counts but has no shape, and what is missing is left out"
    (let [a (animation/answer "2026-01-01" "2026-12-31"
                              [(act "2026-03-02") (act "2026-03-01" {:start "2026-03-01T18:00:00" :distance_m nil})
                               (act "2026-03-01" {:segments near-bern})])]
      (is (= ["2026-03-01" "2026-03-01" "2026-03-02"] (map :date (:activities a))))
      (is (= [true false false] (map #(contains? % :shape) (:activities a))))
      (is (= {:date "2026-03-01" :group 2 :family "run" :hours 1.0 :climb_m 100} (second (:activities a))))
      (is (= "bern" (:start a)))))
  (testing "it starts where most tracks start, not where the first one does"
    (is (= "bern" (:start (animation/answer "2026-01-01" "2026-12-31"
                                            [(act "2026-01-01" {:segments near-paris})
                                             (act "2026-01-02" {:segments near-bern})
                                             (act "2026-01-03" {:segments near-bern})]))))
    (is (not (contains? (animation/answer "2026-01-01" "2026-12-31" [(act "2026-01-01")]) :start))))
  (testing "600 activities keep 60 points, one more has 20 (two numbers each)"
    (let [line   [(mapv #(vector (+ 47 (* 0.001 %)) 8.0) (range 200))]
          acts   (fn [n] (repeat n (act "2026-01-01" {:segments line})))
          widest (fn [n] (apply max (map (comp count :shape)
                                         (:activities (animation/answer "2026-01-01" "2026-12-31" (acts n))))))]
      (is (= [120 40] [(widest 600) (widest 601)])))))

(defn- from-to "An activity from one [lat lon] to another." [a b & [m]]
  (act "2026-01-01" (merge {:segments [[a b]]} m)))

(deftest places-test
  (let [places (fn [acts] (animation/places "2026-01-01" "2026-12-31" acts))]
    (testing "without a track there is no place"
      (is (= {} (places []) (places [(act "2026-01-01")]))))
    (testing "the whole answer of one place, by hand"
      (is (= {:from "2026-01-01" :to "2026-12-31" :without 1
              :places [{:start [47.0 8.0] :sessions 2 :km 15.0 :hours 1.5 :climb_m 100.0
                        :routes [{:family "run" :lines [(track/encode [[47.0 8.0] [47.1 8.1]])]}
                                 {:family "bike" :lines [(track/encode [[47.0 8.0] [47.2 8.0]])]}]}]}
             (update-in
              (places [(act "2026-01-03")
                       (act "2026-01-02" {:segments [[[47.0 8.0] [47.2 8.0]]] :family "bike" :distance_m 5000
                                          :duration_s 1800 :climb_m nil})
                       (from-to [47.0 8.0] [47.1 8.1])])
              [:places 0] dissoc :box))))
    (testing "a place is called after the town most of its activities began in"
      (let [town (fn [& towns]
                   (:name (first (:places (places (map #(from-to [47.0 8.0] [47.1 8.1] {:town %}) towns))))))]
        (is (= ["B" "A" nil] [(town "A" "B" nil "B" nil nil) (town "A" "B") (town nil)]))))
    (testing "a place is where most of its activities began, not the first"
      (is (= [47.05 8.0] (:start (first (:places (places (map #(from-to [% 8.0] [47.1 8.1]) [47.0 47.05 47.05]))))))))
    (testing "10 km around the start with the most others make a place; a degree of latitude is 111.2 km"
      (let [sizes (fn [& lats] (map :sessions (:places (places (map #(from-to [% 8.0] [(+ % 0.01) 8.0]) lats)))))]
        (is (= [3] (sizes 47.0 47.0 47.08)) "8.9 km")
        (is (= [2 1] (sizes 47.0 47.0 47.1)) "11.1 km")
        (is (= [3 2 1] (sizes 10.0 20.0 20.0 30.0 30.0 30.0)) "the place with the most first, each start in one")
        (is (= [3 1] (sizes 47.0 47.08 47.16 47.24)) "around 47.08, not from one start to the next")))
    (let [box (fn [& acts] (mapv #(/ (Math/round (* 1000 %)) 1000.0) (get-in (places acts) [:places 0 :box])))
          east (fn [deg] (from-to [0.0 8.0] [0.0 (+ 8.0 deg)]))]
      (testing "the picture of one route has it whole"
        (is (= [0.0 8.0 0.04 8.04]
               (box (act "2026-01-01" {:segments [[[0.0 8.0] [0.0 8.04] [0.04 8.04]]]})))))
      (testing "of two routes 0.2 · 1/2 of their 42 points, 4, go at each edge: here every 0.0025° and every 0.005°"
        (is (= [47.005 8.0 47.08 8.04] (box (from-to [47.0 8.0] [47.05 8.05]) (from-to [47.0 8.0] [47.1 8.0])))))
      (testing "one long ride beside many short ones leaves the picture"
        ;; 0.2 · 19/20 of the 420 points are 79. East of 8.1 are 18 of the ride's, at 8.1 one of its and 19 others,
        ;; at 8.095 and 8.09 19 each: 76. The 80th is at 8.085
        (is (= 8.085 (peek (apply box (east 1.0) (repeat 19 (east 0.1)))))))
      (testing "never more than 15 km, 0.135° of the equator, around the start or beside it when the way ends there"
        (is (= [8.0 8.135] ((juxt second peek) (box (east 1.0)))))
        (is (= [8.433 8.567] ((juxt second peek)
                              (box (act "2026-01-01" {:segments [[[0.0 8.5] [0.0 8.0] [0.0 9.0]]]})))))
        (is (= [60.0 8.0 60.1 8.27] (box (from-to [60.0 8.0] [60.1 9.0]))) "at 60° north a degree is half as wide"))
      (testing "where the points of the track lie does not count, only its way"
        (is (= (box (east 0.1) (east 0.1))
               (box (east 0.1)
                    (act "2026-01-01" {:segments [[[0.0 8.0] [0.0 8.01] [0.0 8.02] [0.0 8.03] [0.0 8.1]]]}))))))
    (testing "points nearer than a 500th of the picture's diagonal go"
      (let [line (mapv #(vector (+ 47 (/ % 10000.0)) 8.0) (range 1010))] ; 11.22 km, a point every 11.12 m
        ;; 11.22 km / 500 = 22.4 m: every third point (33.4 m), 0 to 1008, and the last
        (is (= 338 (count (track/decode (get-in (places [(act "2026-01-01" {:segments [line]})])
                                                [:places 0 :routes 0 :lines 0])))))))))

(deftest animation-data-test
  (let [ds     (doto (db/datasource (str (doto (java.io.File/createTempFile "coach-animation" ".db") .deleteOnExit)))
                 db/migrate!)
        ;; 0.01° of latitude high and as many metres wide at 60° north, where a degree of longitude is half as long
        square [[60.0 150.0] [60.01 150.0] [60.01 150.02] [60.0 150.02] [60.0 150.0]]
        rows   (map-indexed (fn [i date]
                              {:id (inc i) :date date :start_time_local (str date "T07:00:00") :sport "running"
                               :duration_s 1234 :distance_m 5432.1 :elev_gain_m 33.3 :raw {:locationName "Somewhere"}})
                            ["2025-12-30" "2026-01-02" "2026-01-05" "2026-01-06"])]
    (is (= {} (animation-data/animation ds nil "2026-01-31")) "nothing recorded yet")
    (db/upsert-activities! ds rows)
    (db/upsert-metrics! ds [{:activity_id 2 :track [(track/encode square)]} {:activity_id 3 :track []}])
    (testing "the whole answer, by hand: a place or a raw point in it would fail"
      (is (= {:from "2026-01-01" :to "2026-01-02" :unit "week" :groups ["2025-12-29"] :start "tokyo"
              :activities [{:date "2026-01-02" :group 0 :family "run" :km 5.4321 :hours (/ 1234 3600.0) :climb_m 33.3
                            ;; the corners of a square whose half diagonal is 100: 100/√2 = 70.7
                            :shape [-71 -71, -71 71, 71 71, 71 -71, -71 -71]}]}
             (animation-data/animation ds "2026-01-01" "2026-01-02"))))
    (testing "the same activities where they were, for the map"
      (is (= {:from "2026-01-01" :to "2026-01-06" :without 2
              :places [{:start [60.0 150.0] :name "Somewhere" :box [60.0 150.0 60.01 150.02]
                        :sessions 1 :km 5.4321 :hours (/ 1234 3600.0)
                        :climb_m 33.3 :routes [{:family "run" :lines [(track/encode square)]}]}]}
             (animation-data/places ds "2026-01-01" "2026-01-06"))))
    (testing "without a first date it begins with the first activity"
      (is (= ["2025-12-30" 4] ((juxt :from (comp count :activities)) (animation-data/animation ds nil "2026-01-31")))))
    (is (= "2025-01-01" (:from (animation-data/animation ds "0202-01-01" "2026-01-31")))
        "never before the year of the first activity")
    (testing "added up and rounded it is what the year in review shows (coach.year/totals)"
      (let [acts (:activities (animation-data/animation ds nil "2026-01-31"))
            sum  (fn [k] (reduce + 0.0 (map k acts)))]
        (is (= (select-keys (year/totals (map (fn [r] {:date (:date r) :duration_s (:duration_s r)
                                                       :distance_m (:distance_m r) :climb_m (:elev_gain_m r)}) rows))
                            [:sessions :hours :km :climb_m])
               {:sessions (count acts) :hours (/ (Math/round (* 10 (sum :hours))) 10.0)
                :km (Math/round (sum :km)) :climb_m (Math/round (sum :climb_m))}))))))
