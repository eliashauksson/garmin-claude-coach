(ns coach.year-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.analysis :as analysis]
            [coach.db :as db]
            [coach.metrics :as m]
            [coach.overview :as overview]
            [coach.peaks :as peaks]
            [coach.plan :as plan]
            [coach.season :as season]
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

;; ---------------------------------------------------------------------------
;; Fitness and records

(defn- pmc [& pairs] (for [[date ctl] (partition 2 pairs)] {:date date :ctl ctl}))
(defn- values [& pairs] (for [[date value] (partition 2 pairs)] {:date date :value value}))

(deftest fitness-test
  (let [span   (y/span 2026 "2026-01-04")
        before (y/span-before span)
        rows   (pmc "2025-01-01" 30.0 "2025-01-04" 32.5 "2025-01-05" 70.0 "2025-12-31" 41.0
                    "2026-01-01" 41.2 "2026-01-02" 43.0 "2026-01-03" 43.0 "2026-01-04" 42.1)
        f      (y/fitness span before rows [])]
    (is (= {:start 41.2 :end 42.1 :peak {:value 43.0 :date "2026-01-02"} :previous {:peak 32.5}}
           (dissoc f :series))
        "the earlier day on a tie; a higher CTL after the same dates of the year before is not counted")
    (is (= [["2026-01-01" 41.2] ["2026-01-02" 43.0] ["2026-01-03" 43.0] ["2026-01-04" 42.1]] (:series f)))
    (is (not (contains? (y/fitness span nil rows []) :previous)) "no year to compare with")
    (testing "the records begin inside the year"
      (is (= {:end 2.0 :peak {:value 2.0 :date "2026-01-04"}}
             (dissoc (y/fitness span nil (pmc "2026-01-03" 1.0 "2026-01-04" 2.0) []) :series))))
    (is (nil? (y/fitness span before (pmc "2025-01-01" 30.0 "2026-01-01" 0.0 "2026-01-02" 0.0) [])))
    (is (nil? (y/fitness span before [] [])))))

(deftest hardest-week-test
  (let [week (fn [& acts] (:hardest_week (y/fitness this-year nil (pmc "2026-01-01" 1.0) acts)))]
    (is (= {:from "2026-03-02" :to "2026-03-08" :tss 201 :hours 2.5 :sessions 3}
           (week (act "2026-03-02" :tss 100.3) (act "2026-03-08" :tss 100.4 :duration_s 1800)
                 (act "2026-03-04" :tss nil) (act "2026-03-09" :tss 150) (act "2026-03-01" :tss 150)))
        "an activity without TSS is a session with hours")
    (is (= {:from "2026-01-01" :to "2026-01-04"}
           (select-keys (week (act "2026-06-10" :tss 80) (act "2026-01-01" :tss 80)) [:from :to]))
        "the earlier on a tie, cut at the year's start")
    (is (nil? (week (act "2026-03-02"))))))

(deftest power-test
  (let [ride (fn [date power & more] (apply act date :family "bike" :sport "cycling" :name "Ride" :power power more))
        acts [(ride "2026-06-02" {5 700.0 60 400.0 300 300.0} :id "long")
              (ride "2026-05-01" {5 800.0 60 400.0} :id "evening" :start "2026-05-01T18:00:00")
              (ride "2026-05-01" {5 750.0 60 400.0} :id "morning")
              (act "2026-05-03" :power {5 900.0 1200 350.0})
              (ride "2026-05-05" {5 950.0 1200 320.0} :sport "e_bike_mountain")
              (ride "2026-05-04" nil)]
        old  [(ride "2025-05-01" {5 780.0 60 390.0}) (ride "2025-06-01" {5 600.0 60 395.0})
              (act "2025-07-01" :power {5 999.0})]
        p    (y/power this-year acts old [])]
    (is (= [[5 800.0 "evening" 780.0] [60 400.0 "morning" 395.0] [300 300.0 "long" nil]]
           (map (juxt :s :watts :id :previous) (:bests p)))
        "each duration its own ride, the earlier on a tie; a run or an e-bike counts nowhere; a duration no ride has is left out")
    (is (= {:s 300 :watts 300.0 :id "long" :name "Ride" :sport "cycling" :date "2026-06-02"}
           (peek (:bests p))))
    (is (= (update-vals (m/best-curve (filter (comp #{"cycling"} :sport) acts)) :watts)
           (into {} (map (juxt :s :watts)) (:bests p)))
        "the power curve's numbers")
    (is (not-any? :previous (:bests (y/power this-year acts [] []))))
    (is (not (contains? p :ftp)))
    (is (nil? (y/power this-year [(act "2026-05-03" :power {5 900.0}) (ride "2026-05-04" nil)] old
                       (values "2026-05-01" 250.0)))
        "no power from a bike ride")
    (testing "the FTP at the year's start and end"
      (let [ftp (fn [& pairs] (:ftp (y/power this-year acts [] (apply values pairs))))]
        (is (= {:end 251.0 :start 230.0 :since "2026-01-01"}
               (ftp "2025-03-01" 210.0 "2025-11-01" 230.0 "2026-04-01" 240.0 "2026-08-01" 251.0))
            "in force on 1 January")
        (is (= {:end 251.0 :start 240.0 :since "2026-04-01"} (ftp "2026-04-01" 240.0 "2026-08-01" 251.0))
            "the year begins without one: its first")
        (is (= {:end 230.0} (ftp "2025-11-01" 230.0)) "nothing changed")
        (is (= {:end 240.0} (ftp "2026-04-01" 240.0)) "the only one")
        (is (nil? (ftp "2026-12-14" 240.0)) "not yet in force")))))

(deftest running-test
  (testing "VO2 max"
    (is (= {:vo2max {:end 52.0 :start 50.0 :since "2026-01-01"}}
           (y/running this-year (values "2025-06-01" 49.0 "2025-12-20" 50.0 "2026-02-01" 51.0 "2026-11-01" 52.0) []))
        "the start is the last measurement before the year")
    (is (nil? (y/running this-year (values "2025-12-20" 50.0) [])) "not measured in the year"))
  (testing "race predictions"
    (let [row (fn [date t5k] {:date date :t5k t5k :t10k nil :thalf nil :tmar nil})]
      (is (= {:predictions {:end {:date "2026-11-01" :t5k 1190.0} :start {:date "2026-10-02" :t5k 1230.0}}}
             (y/running this-year [] [(row "2026-10-01" nil) (row "2026-10-02" 1230.0) (row "2026-10-20" 1200.0)
                                      (row "2026-11-01" 1190.0) (row "2026-11-02" nil)]))
          "the first and the last day with a time")
      (is (= {:predictions {:end {:date "2026-10-02" :t5k 1230.0}}}
             (y/running this-year [] [(row "2026-10-02" 1230.0)])))
      (is (nil? (y/running this-year [] [(row "2026-10-01" nil)])))))
  (is (nil? (y/running this-year [] []))))

(deftest zones-test
  (let [zoned (fn [date zones] (act date :zones_s zones))
        acts  [(zoned "2026-05-01" [5000 100 200 50 40 10]) (zoned "2026-05-02" [0 300 210 50 40 0])
               (act "2026-05-03")]]
    (is (= {:seconds [400 410 100 80 10] :low_share 81 :activities 2} (y/zones acts []))
        "without the time below Z1")
    (is (= {:low_share 50} (:previous (y/zones acts [(zoned "2025-05-01" [900 10 40 50 0 0])]))))
    (is (not (contains? (y/zones acts [(act "2025-05-01")]) :previous)))
    (is (nil? (y/zones [(act "2026-05-03") (zoned "2026-05-04" [60 0 0 0 0 0])] acts)))))

;; ---------------------------------------------------------------------------
;; Recovery, plan and coach

(defn- days
  "`n` days from `from` with the values `kv`."
  [from n & {:as kv}]
  (for [i (range n)] (assoc kv :date (season/add-days from i))))

(deftest recovery-test
  (testing "a day without a value, or with 0, is a gap"
    (let [measured (concat (days "2026-03-01" 2 :sleep_s 27000 :rhr 50) (days "2026-03-03" 1 :sleep_s 25000 :rhr 47))
          r        (y/recovery this-year measured [])]
      (is (= {:sleep_s {:avg 26333.3 :days 3} :rhr {:avg 49.0 :days 3}} r) "a metric never measured is absent")
      (is (= r (y/recovery this-year (concat measured (days "2026-04-01" 30 :sleep_s nil :rhr 0 :hrv_avg nil)) [])))))
  (is (nil? (y/recovery this-year [] (days "2025-03-01" 5 :rhr 50))))
  (is (nil? (y/recovery this-year (days "2026-03-01" 5 :rhr nil :steps 0) [])))
  (testing "today's steps are still being counted"
    (let [rows (fn [year] [{:date (str year "-12-12") :steps 10000} {:date (str year "-12-13") :steps 500}])]
      (is (= {:steps {:avg 10000.0 :days 1}} (y/recovery this-year (rows 2026) [])))
      (is (= {:steps {:avg 5250.0 :days 2}} (y/recovery (y/span 2025 today) (rows 2025) [])) "a past year is over")))
  (testing "the lowest and the highest month"
    (let [heart #(select-keys (:rhr (y/recovery this-year % [])) [:lowest :highest])
          jan   (days "2026-01-01" 10 :rhr 50)
          feb   (days "2026-02-01" 12 :rhr 48)
          mar   (days "2026-03-01" 2 :rhr 40)
          apr   (days "2026-04-01" 9 :rhr 70)]
      (is (= {:lowest {:month 2 :avg 48.0} :highest {:month 1 :avg 50.0}} (heart (concat jan feb mar apr)))
          "a month of two nights, or of nine, is neither")
      (is (= {:lowest {:month 2 :avg 48.0} :highest {:month 1 :avg 50.0}}
             (heart (concat jan feb (days "2026-05-01" 10 :rhr 48) (days "2026-06-01" 10 :rhr 50))))
          "the earlier on a tie")
      (is (= {} (heart (concat jan mar))) "one month that counts has nothing to compare with")
      (is (= {} (heart (concat jan (days "2026-02-01" 10 :rhr 50)))) "all the same: none is lowest or highest")
      (is (= {:lowest {:month 2 :avg 61.5} :highest {:month 1 :avg 70.0}}
             (select-keys (:hrv (y/recovery this-year (concat (days "2026-01-01" 10 :hrv_avg 70.0)
                                                              (days "2026-02-01" 10 :hrv_avg 61.5)) []))
                          [:lowest :highest])))))
  (testing "the year before needs half as many measured days"
    (let [previous (fn [n before]
                     (get-in (y/recovery this-year (days "2026-01-01" n :rhr 50) before) [:rhr :previous]))]
      (is (= 52.0 (previous 20 (days "2025-01-01" 10 :rhr 52))))
      (is (nil? (previous 20 (concat (days "2025-01-01" 9 :rhr 52) (days "2025-02-01" 9 :rhr nil)))) "gaps don't count")
      (is (nil? (previous 21 (days "2025-01-01" 10 :rhr 52))))
      (is (nil? (previous 1 [])) "not compared"))))

(deftest coach-test
  (let [planned (fn [date session & {:as kv}]
                  (merge {:id date :date date :slot "am" :session_id session :duration_min 60 :status "planned"} kv))
        run     (fn [date] {:id (str "run " date) :date date :sport "running" :duration_s 3600})
        resolve-all (fn [& workouts]
                      (plan/with-done workouts [(run "2026-12-01") (run "2026-12-04") (run today)] today))
        none    {:adjustments 0 :notes 0}]
    (is (= {:sessions {:done 3 :skipped 1 :missed 2 :share 50 :since "2026-11-30"}}
           (y/coach (resolve-all (planned "2026-12-01" "EASY") (planned "2026-11-30" "GYM_LOWER")
                                 (planned "2026-12-02" "GYM_UPPER" :status "done")
                                 (planned "2026-12-03" "LONG" :status "skipped")
                                 (planned "2026-12-04" "RIDE") (planned today "EASY") (planned today "RIDE" :slot "pm"))
                    [] none))
        "done by an activity of its kind or by hand; a run is no ride; today's ride is still open")
    (is (nil? (y/coach (resolve-all (planned today "RIDE")) [] none)) "none has passed yet")
    (is (= {:done 0 :skipped 0 :missed 1 :share 0 :since "2026-12-02"}
           (:sessions (y/coach (resolve-all (planned "2026-12-02" "RIDE")) [] none)))
        "zeros are kept")
    (is (= {:rpe {:avg 5.3 :sessions 3} :notes 2}
           (y/coach [] [(act "2026-05-01" :rpe 5) (act "2026-05-02" :rpe 7) (act "2026-05-03" :rpe 4.0)
                        (act "2026-05-04" :rpe nil) (act "2026-05-05" :rpe 0.0)]
                    {:adjustments 0 :notes 2}))
        "the average of those that have one; no adjustment is left out")
    (is (= {:adjustments 1} (y/coach [] [] {:adjustments 1 :notes 0})))
    (is (nil? (y/coach [] [(act "2026-05-01")] none)))))

(defn- add-coach-data!
  "Health days, planned sessions, an RPE, adjustments and coach's notes for `year-data-test`."
  [ds]
  (db/upsert-wellness! ds (for [[date sleep rhr steps] [["2025-01-02" 25200 52 8000] ["2025-12-20" 10000 80 100]
                                                        ["2026-01-01" 27000 50 9000] ["2026-01-02" nil 48 11000]
                                                        [today 28800 nil 300]]]
                            {:date date :sleep_s sleep :rhr rhr :steps steps :raw {} :fetched_at ""}))
  (doseq [[date session status] [["2026-01-02" "RIDE" nil] ["2026-01-03" "EASY" "skipped"] ["2026-01-04" "EASY" nil]
                                 ["2026-01-05" "EASY" "cancelled"] [today "EASY" nil]]
          :let [id (plan/add-workout! ds {:date date :slot "am" :session_id session :duration_min 60})]]
    (when status (plan/update-workout! ds id {:status status})))
  (analysis/save-feedback! ds 5 {:rpe 6})
  (doseq [[id kind created decisions] [[1 "adjust" "2026-01-03T08:00:00Z" ["rejected" "accepted"]]
                                       [2 "adjust" "2026-01-04T08:00:00Z" ["rejected"]]
                                       [3 "adjust" "2025-12-31T08:00:00Z" ["edited"]]
                                       [4 "week" "2026-01-04T08:00:00Z" ["accepted"]]]]
    (jdbc/execute! ds ["INSERT INTO plan_proposals (id, monday, status, kind, created_at, updated_at)
                        VALUES (?, '2025-12-29', 'ready', ?, ?, '')" id kind created])
    (doseq [[idx decision] (map-indexed vector decisions)]
      (jdbc/execute! ds ["INSERT INTO proposal_items (proposal_id, idx, date, slot, session_id, decision)
                          VALUES (?, ?, '2026-01-04', 'am', 'EASY', ?)" id idx decision])))
  (doseq [[activity status] [[5 "done"] [4 "failed"] [3 "done"]]]
    (jdbc/execute! ds ["INSERT INTO activity_debriefs (activity_id, status, updated_at) VALUES (?, ?, '')"
                     activity status])))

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
    (db/upsert-metrics! ds [{:activity_id 5 :load_est 70 :track track :tss 60.0 :hr_zones_s [9 10 20 30 40 0]
                             :peaks {:hr {5 170.0} :power {5 800.0 60 400.0}}}
                            {:activity_id 4 :track track :tss 40.0 :hr_zones_s [0 50 0 0 0 0] :peaks {:power {5 700.0}}}
                            {:activity_id 3 :track [] :tss 30.0 :peaks {:hr {5 160.0}}}
                            {:activity_id 1 :tss 20.0 :hr_zones_s [0 0 0 10 0 0] :peaks {:power {5 750.0}}}])
    (doseq [[date value source] [["2025-11-01" 230.0 "estimate"] ["2026-02-01" 240.0 "estimate"]
                                 ["2026-03-01" 300.0 "garmin"]]]
      (db/add-threshold! ds {:sport "bike" :kind "ftp" :valid_from date :value value :source source}))
    (db/upsert-vo2max! ds [{:date "2026-02-01" :sport "running" :value 50.0 :carried_forward false}
                           {:date "2026-02-02" :sport "running" :value 51.0 :carried_forward true}])
    (db/upsert-race-predictions! ds [{:date "2026-10-01" :t5k 1230.0 :raw {} :fetched_at ""}
                                     {:date "2026-11-01" :t5k 1200.0 :raw {} :fetched_at ""}])
    (doseq [[id name ele prominence] [[1 "Big" 3000.0 400.0] [2 "Small" 900.0 40.0] [3 "Bump" 950.0 20.0]]]
      (jdbc/execute! shared ["INSERT INTO peaks (id, lat, lon, name, ele, prominence) VALUES (?, 47.0, 8.0, ?, ?, ?)"
                           id name ele prominence]))
    (doseq [[peak activity date source] [[1 4 "2026-01-01" "gps"] [2 nil "2026-01-02" "manual"]
                                         [1 5 "2026-01-02" "dismissed"] [3 5 "2026-01-02" "gps"]]]
      (jdbc/execute! ds ["INSERT INTO summits (peak_id, activity_id, date, source, created_at) VALUES (?, ?, ?, ?, '')"
                       peak activity date source]))
    (add-coach-data! ds)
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
      (is (= ["Big" "Small"] (map :name (get-in s [:peaks :new]))))
      (testing "fitness and records"
        (let [pmc  (analysis/pmc ds "2025-01-01" today)
              peak (apply max (map :ctl (filter #(<= (compare "2026-01-01" (:date %)) 0) pmc)))]
          (is (= {:from "2026-01-01" :to "2026-01-04" :tss 100 :hours 2.0 :sessions 2}
                 (get-in s [:fitness :hardest_week])))
          (is (= peak (get-in s [:fitness :peak :value])))
          (is (= (:ctl (first (filter (comp #{"2025-12-13"} :date) pmc))) (get-in s [:fitness :previous :peak]))
              "the first TSS is on the last day compared")
          (is (= 347 (count (get-in s [:fitness :series]))) "a point per day of the year so far"))
        (is (= {:bests [{:s 5 :watts 800.0 :id "5" :name "Ride" :sport "cycling" :date "2026-01-02" :previous 750.0}
                        {:s 60 :watts 400.0 :id "5" :name "Ride" :sport "cycling" :date "2026-01-02"}]
                :ftp   {:end 240.0 :start 230.0 :since "2026-01-01"}}
               (:power s))
            "Garmin's FTP is not in the estimate's history")
        (is (= {:vo2max      {:end 50.0}
                :predictions {:end {:date "2026-11-01" :t5k 1200.0} :start {:date "2026-10-01" :t5k 1230.0}}}
               (:running s))
            "a carried-forward day is no measurement")
        (is (= {:seconds [60 20 30 40 0] :low_share 53 :activities 2 :previous {:low_share 0}} (:zones s))))
      (testing "recovery, plan and coach"
        (is (= {:sleep_s {:avg 27900.0 :days 2 :previous 25200.0}
                :steps   {:avg 10000.0 :days 2 :previous 8000.0}
                :rhr     {:avg 49.0 :days 2 :previous 52.0}}
               (:recovery s))
            "nothing after the same date of the year before")
        (is (= {:sessions {:done 1 :skipped 1 :missed 1 :share 33 :since "2026-01-02"}
                :rpe      {:avg 6.0 :sessions 1} :adjustments 1 :notes 1}
               (:coach s))
            "the session on the pinned today is open, not missed; only accepted adjustments and finished notes")))
    (testing "a past year has its own days, to its end"
      (let [s (year-data/summary ds 2025 today)]
        (is (= {:avg 66.0 :days 2} (get-in s [:recovery :rhr])) "not compared: the records begin the year before")
        (is (= {:adjustments 1 :notes 1} (:coach s)))))
    (is (= {:shown 2 :elsewhere 0 :lines {"bike" [(first track) (first track)]}}
           (select-keys (year-data/tracks ds 2026 today) [:shown :elsewhere :lines])))
    (is (= {} (year-data/tracks ds 2025 today)) "only an activity without GPS")
    (with-redefs [peaks/shared #(throw (ex-info "a year without visits asks for no peaks" {}))]
      (is (not-any? (year-data/summary ds 2025 today) [:tracks :peaks])))
    (is (not-any? (year-data/summary ds 2024 today) [:fitness :power :running :zones :recovery :coach])
        "an activity without metrics, before any FTP, VO2 max, health day or plan")
    (is (not (contains? (:totals (year-data/summary ds 2025 today)) :previous))
        "2024 has an activity, but the records begin in it")
    (is (= {:year 2023 :from "2023-01-01" :to "2023-12-31" :in_progress false :years [2026 2025 2024]}
           (year-data/summary ds 2023 today))
        "a year without activities has no sections")))
