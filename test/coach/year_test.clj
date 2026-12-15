(ns coach.year-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.db :as db]
            [coach.overview :as overview]
            [coach.peaks :as peaks]
            [coach.track :as track]
            [coach.year :as y]
            [coach.year-data :as year-data]
            [next.jdbc :as jdbc]))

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

(defn- visits [& pairs] (for [[id date] (partition 2 pairs)] {:peak_id id :date date}))
(defn- shown [& pairs]
  (into {} (for [[id ele] (partition 2 pairs)] [id {:id id :name (str "P" id) :ele ele :lat 1.0}])))

(deftest peaks-test
  (let [before (y/span-before this-year)
        p      (y/peaks this-year before
                        (visits 1 "2024-07-01" 1 "2026-07-01" 2 "2026-07-02" 2 "2026-08-02" 2 "2026-09-02"
                                3 "2026-07-03" 9 "2026-07-04" 3 "2025-12-01" 4 "2025-12-12" 4 "2025-12-31")
                        (shown 1 3000.0 2 2000.0 3 1000.0 4 4000.0))]
    (is (= {:visits 5 :peaks 3 :first_time 1} (select-keys p [:visits :peaks :first_time]))
        "three visits of one peak are one peak; a visit of a peak that isn't shown counts nowhere")
    (is (= {:id 1 :name "P1" :ele 3000.0} (:highest p)) "only what is shown of a peak")
    (is (= [2 3] ((juxt :id :visits) (:most_visited p))))
    (is (= [[2 "2026-07-02"]] (map (juxt :id :date) (:new p))) "reached in 2024 or 2025: not new in 2026")
    (is (= {:visits 2 :peaks 2} (:previous p)) "nothing after the same date of the year before"))
  (testing "ties"
    (let [p (y/peaks this-year nil
                     (visits 1 "2026-07-05" 1 "2026-07-06" 2 "2026-07-03" 2 "2026-07-07" 3 "2026-07-01" 3 "2026-07-02")
                     (shown 1 2000.0 2 2000.0 3 1500.0))]
      (is (= 2 (get-in p [:highest :id])) "equally high: the one reached first")
      (is (= 2 (get-in p [:most_visited :id])) "equally often: the higher, then the one reached first")
      (is (not (contains? p :previous)) "no year to compare with")))
  (testing "five of seven new ones, the highest first; one without a height is last"
    (let [p (y/peaks this-year nil (apply visits (mapcat #(vector % "2026-07-01") (range 1 8)))
                     (shown 1 100.0 2 700.0 3 nil 4 400.0 5 500.0 6 600.0 7 300.0))]
      (is (= 7 (:first_time p)))
      (is (= [2 6 5 4 7] (map :id (:new p))))
      (is (not (contains? p :most_visited)) "every peak has one visit")))
  (is (not (contains? (y/peaks this-year nil (visits 1 "2026-07-01") (shown 1 nil)) :highest)) "no height, no highest")
  (is (= {:visits 0 :peaks 0} (:previous (y/peaks this-year (y/span-before this-year) (visits 1 "2026-07-01")
                                                  (shown 1 1.0))))
      "a year before without peaks is kept as zeros")
  (is (nil? (y/peaks this-year (y/span-before this-year) (visits 1 "2025-07-01") (shown 1 1.0)))))

(deftest drawing-test
  (let [line  (fn [lat lon] (vec (for [i (range 200)] [(+ lat (* i 1e-4)) (+ lon (* 1e-3 (Math/sin (/ i 20))))])))
        home  (fn [family i] {:family family :segments [(line (+ 47.0 (* i 0.01)) 8.0)]})
        split {:family "bike" :segments [(line 47.1 8.1) (line 47.2 8.1)]}
        d     (y/drawing [(home "run" 0) {:family "ski" :segments [(line 46.0 10.5)]} (home "run" 1) split])
        [s w n e] (:bbox d)
        pts   (mapcat track/decode (mapcat val (:lines d)))]
    (is (= {:shown 3 :elsewhere 1 :area_km 50} (select-keys d [:shown :elsewhere :area_km])))
    (is (= {"run" 2 "bike" 2} (update-vals (:lines d) count)) "a line per segment, only of the area shown")
    (is (and (< 46.99 s 47.01) (< 7.99 w 8.0) (< 47.2 n 47.23) (< 8.1 e 8.11)))
    (is (every? (fn [[la lo]] (and (<= (- s 1e-5) la (+ n 1e-5)) (<= (- w 1e-5) lo (+ e 1e-5)))) pts))
    (testing "thinned, and no point is lost farther than the tolerance (a thousandth of about 24 km)"
      (let [drawn (track/decode (first (get-in d [:lines "run"])))]
        (is (< (count drawn) 100))
        (is (every? (fn [p] (some #(< (track/metres-between p %) 27) drawn)) (line 47.0 8.0))))))
  (is (nil? (y/drawing []))))

(deftest year-data-test
  (let [temp-db (fn [migrate!]
                  (doto (db/datasource (str (doto (java.io.File/createTempFile "coach-year" ".db") .deleteOnExit)))
                    migrate!))
        ds      (temp-db db/migrate!)
        shared  (temp-db db/migrate-peaks!)
        track   [(track/encode [[47.0 8.0] [47.01 8.01]])]]
    (peaks/use-shared! shared)
    (db/upsert-activities!
     ds (map-indexed (fn [i [date load]]
                       {:id (inc i) :date date :start_time_local (str date "T07:00:00") :sport "cycling" :name "Ride"
                        :duration_s 3600 :distance_m 20000 :elev_gain_m 300 :training_load load :raw {}})
                     [["2025-12-13" 40] ["2025-12-14" 40] ["2025-12-31" 40] ["2026-01-01" 50] ["2026-01-02" nil]
                      ["2024-06-01" 30]]))
    (db/upsert-metrics! ds [{:activity_id 5 :load_est 70 :track track} {:activity_id 4 :track track}
                            {:activity_id 3 :track []}])
    (doseq [[id name ele prominence] [[1 "Big" 3000.0 400.0] [2 "Small" 900.0 40.0] [3 "Bump" 950.0 20.0]]]
      (jdbc/execute! shared ["INSERT INTO peaks (id, lat, lon, name, ele, prominence) VALUES (?, 47.0, 8.0, ?, ?, ?)"
                           id name ele prominence]))
    (doseq [[peak activity date source] [[1 4 "2026-01-01" "gps"] [2 nil "2026-01-02" "manual"]
                                         [1 5 "2026-01-02" "dismissed"] [3 5 "2026-01-02" "gps"]]]
      (jdbc/execute! ds ["INSERT INTO summits (peak_id, activity_id, date, source, created_at) VALUES (?, ?, ?, ?, '')"
                       peak activity date source]))
    (let [s (year-data/summary ds 2026 today)]
      (is (= [2026 2025 2024] (:years s)))
      (is (= {:sessions 2 :active_days 2 :hours 2.0 :km 40 :climb_m 600 :load 120} (dissoc (:totals s) :previous))
          "our load where Garmin has none")
      (is (= 1 (get-in s [:totals :previous :sessions])) "nothing after the same date of the year before")
      (is (= {:length 2 :from "2026-01-01" :to "2026-01-02"} (get-in s [:streaks :days])) "not across the year's end")
      (is (= {:activities 2} (:tracks s)) "one without GPS has an empty track")
      (is (= {:visits 2 :peaks 2 :first_time 2 :previous {:visits 0 :peaks 0}}
             (select-keys (:peaks s) [:visits :peaks :first_time :most_visited :previous]))
          "by GPS and by hand; not the dismissed visit, nor the peak under the smallest prominence shown")
      (is (= ["Big" "Small"] (map :name (get-in s [:peaks :new])))))
    (is (= {:shown 2 :elsewhere 0 :lines {"bike" [(first track) (first track)]}}
           (select-keys (year-data/tracks ds 2026 today) [:shown :elsewhere :lines])))
    (is (= {} (year-data/tracks ds 2025 today)) "only an activity without GPS")
    (with-redefs [peaks/shared #(throw (ex-info "a year without visits asks for no peaks" {}))]
      (is (not-any? (year-data/summary ds 2025 today) [:tracks :peaks])))
    (is (not (contains? (:totals (year-data/summary ds 2025 today)) :previous))
        "2024 has an activity, but the records begin in it")
    (is (= {:year 2023 :from "2023-01-01" :to "2023-12-31" :in_progress false :years [2026 2025 2024]}
           (year-data/summary ds 2023 today))
        "a year without activities has no sections")))
