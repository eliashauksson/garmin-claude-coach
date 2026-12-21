(ns coach.year-review-test
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.db :as db]
            [coach.i18n :as i18n]
            [coach.translate :as translate]
            [coach.year-review :as review]
            [next.jdbc :as jdbc])
  (:import (java.time Instant)))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-year-review" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(def ^:private ride
  {:id 77 :date "2026-06-14" :name "Secret ride" :sport "road_biking" :family "bike"
   :duration_s 23520 :distance_m 142340.0 :climb_m 2100 :load 310})

(def ^:private answer
  "A year's answer with every section, as `year-data/summary` makes them."
  {:year 2026 :from "2026-01-01" :to "2026-12-20" :in_progress true :years [2026 2025]
   :totals   {:sessions 200 :active_days 170 :hours 212.4 :km 3000 :climb_m 40000 :load 9000
              :previous {:sessions 150 :active_days 140 :hours 180.6 :km 2500}}
   :sports   [{:family "bike" :sessions 60 :active_days 60 :hours 6.4 :km 1500 :climb_m 20000}]
   :months   [{:month 1 :sessions 10 :active_days 9 :hours 12.6 :families {"bike" 6.4 "run" 12.6}}]
   :weekdays [{:weekday 1 :sessions 20 :active_days 20 :hours 30.2 :families {"bike" 30.2}}]
   :streaks  {:days {:length 9 :from "2026-05-01" :to "2026-05-09"}
              :weeks {:length 20 :from "2026-02-02" :to "2026-06-21"}}
   :biggest  {:duration_s ride :distance_m ride :climb_m ride :load ride}
   :tracks   {:activities 120}
   :peaks    {:visits 9 :peaks 7 :first_time 5 :previous {:visits 2 :peaks 2}
              :highest {:id 5011 :name "Testhorn" :ele 2867.4}
              :most_visited {:id 5003 :name nil :near_name "Testalp" :ele 2091.0 :visits 3}
              :new [{:id 5011 :name "Testhorn" :ele 2867.4 :date "2026-07-04"}]}
   :fitness  {:start 40.4 :end 52.6 :peak {:value 71.5 :date "2026-08-02"} :series [["2026-01-01" 40.4]]
             
              :hardest_week {:from "2026-07-06" :to "2026-07-12" :tss 700 :hours 14.4 :sessions 8}
              :previous {:peak 60.2}}
   :power    {:bests [{:id 77 :name "Secret ride" :sport "road_biking" :date "2026-06-14"
                       :s 300 :watts 281.6 :previous 270.2}]
              :ftp {:end 240.7 :start 228.1 :since "2026-01-01"}}
   :running  {:vo2max {:end 51.6 :start 49.2 :since "2026-01-01"}
              :predictions {:end {:date "2026-12-19" :t5k 1290.2 :thalf 6005}}}
   :zones    {:seconds [360000 180000 23040 3600 0] :low_share 95 :activities 150 :previous {:low_share 90}}
   :recovery {:sleep_s {:avg 25512.3 :previous 26000.0 :days 300} :steps {:avg 9120.6 :days 340}
              :rhr {:avg 48.6 :days 340 :lowest {:month 7 :avg 46.6} :highest {:month 1 :avg 51.2}}}
   :coach    {:sessions {:done 40 :skipped 5 :missed 5 :share 80 :since "2026-03-02"}
              :rpe {:avg 4.6 :sessions 30} :notes 12}})

(defn- all-keys [x] (set (mapcat #(when (map? %) (keys %)) (tree-seq coll? seq x))))

(deftest context-test
  (let [ctx (review/context answer)]
    (testing "what leaves the machine: numbers and summit names, no activity's name, no id, no line"
      (is (not-any? (all-keys ctx) [:id :series :years :families]))
      (is (not (str/includes? (json/write-str ctx) "Secret")))
      (is (= "Testhorn" (get-in ctx [:peaks :highest :name]) (get-in ctx [:peaks :first_time_peaks 0 :name])))
      (is (= {:near_name "Testalp" :ele 2091 :visits 3} (get-in ctx [:peaks :most_visited]))))
    (is (= "Monday" (get-in ctx [:weekdays 0 :weekday])) "named: 1 could mean Sunday")
    (testing "rounded as the cards print it"
      (is (= [212 181] [(get-in ctx [:totals :hours]) (get-in ctx [:totals :previous :hours])]))
      (is (= 6.4 (get-in ctx [:sports 0 :hours])) "hours under 10 keep a decimal")
      (is (= {"bike" 6.4 "run" 13} (get-in ctx [:months 0 :hours_by_sport])))
      (is (= {:avg "7 h 05 min" :previous "7 h 13 min" :days 300} (get-in ctx [:recovery :sleep])))
      (is (= {:avg 49 :days 340 :lowest {:month 7 :avg 47} :highest {:month 1 :avg 51}}
             (get-in ctx [:recovery :resting_heart_rate])))
      (is (= {:sport "road_biking" :date "2026-06-14" :time "6 h 32 min"} (get-in ctx [:biggest :longest])))
      (is (= 142.3 (get-in ctx [:biggest :farthest :km])))
      (is (= {:date "2026-12-19" :t5k "0:21:30" :thalf "1:40:05"} (get-in ctx [:running :race_predictions :end])))
      (is (= [{:seconds 300 :watts 282 :date "2026-06-14" :previous 270}] (get-in ctx [:cycling_power :best_watts])))
      (is (= [40 53 72 60] ((juxt :ctl_first_day :ctl_last_day (comp :value :ctl_peak) :ctl_peak_previous)
                            (:fitness ctx))))
      (is (= [100 50 6.4 1.0 0.0] (get-in ctx [:heart_rate_zones :hours_z1_to_z5])))
      (is (= 4.6 (get-in ctx [:plan_and_coach :rpe :avg]))))
    (testing "a section the answer lacks is left out"
      (is (= #{:year :from :to :in_progress :totals}
             (set (keys (review/context (select-keys answer [:year :from :to :in_progress :totals])))))))))

(def ^:private text {:paragraphs ["You rode a lot." "Your fitness rose."] :next_year "Sleep a little more."})

(defn- with-claude
  "Calls `f` with Claude answering through `respond` (given the request)."
  [respond f]
  (with-redefs [claude/request         (fn [opts] {:response (respond opts) :usage {:model "claude-opus-5-5"}})
                claude/translate-soon! (fn [& _])
                athlete/content        (constantly "# Athlete")]
    (f)))

(defn- write! [ds respond] (with-claude respond #(review/write! ds 2026 answer (#'review/pending! ds 2026))))
(defn- no-credits [_] (throw (ex-info "out of credits" {})))

(deftest write-test
  (let [ds (temp-ds) seen (atom nil)
        r  (write! ds (fn [opts] (reset! seen opts) text))]
    (is (= ["done" "claude-opus-5-5" "Sleep a little more."] ((juxt :status :model :next_year) r)))
    (is (= (:paragraphs text) (json/read-str (:paragraphs r))))
    (is (= 2026 (get (json/read-str (:numbers r)) "year")))
    (is (some? (:written_at r)))
    (is (= [:year_review "year 2026"] ((juxt :task :ref) @seen)))
    (let [message (second (first (:messages @seen)))]
      (is (str/includes? message (json/write-str (review/context answer))))
      (is (not (str/includes? message "Secret"))))))

(deftest failed-test
  (let [ds (temp-ds)]
    (is (= ["failed" "out of credits"] ((juxt :status :error) (write! ds no-credits))))
    (is (= ["done" nil] ((juxt :status :error) (write! ds (constantly text)))) "a retry writes it")
    (testing "a rewrite that fails keeps the earlier text"
      (with-claude no-credits
        #(do (review/write-soon! ds 2026 answer)
             (loop [n 0]
               (when (and (< n 100) (= "pending" (:status (review/row ds 2026))))
                 (Thread/sleep 20)
                 (recur (inc n))))))
      (is (= {:status "failed" :error "out of credits" :paragraphs (:paragraphs text)}
             (select-keys (review/shown ds 2026 (review/context answer)) [:status :error :paragraphs]))))))

(deftest stale-test
  (let [ds (temp-ds)]
    (write! ds (constantly text))
    (is (false? (:stale (review/shown ds 2026 (review/context answer)))))
    (is (true? (:stale (review/shown ds 2026 (review/context (update-in answer [:totals :sessions] inc))))))))

(defn- pending-since! [ds minutes]
  (jdbc/execute! ds ["INSERT OR REPLACE INTO year_reviews (year, status, updated_at) VALUES (2026, 'pending', ?)"
                     (str (.minusSeconds (Instant/now) (* 60 minutes)))]))

(deftest stuck-test
  (let [ds      (temp-ds)
        asked   (atom 0)
        started (fn []
                  (reset! asked 0)
                  (with-redefs [review/write! (fn [& _] (swap! asked inc))]
                    (review/write-soon! ds 2026 answer)
                    (Thread/sleep 100))
                  @asked)
        status  #(:status (review/shown ds 2026 {}))]
    (pending-since! ds 1)
    (is (= "pending" (status)))
    (is (zero? (started)) "one is being written")
    (pending-since! ds 20)
    (is (= "failed" (status)) "the app was stopped while Claude wrote")
    (is (= 1 (started)))
    (is (= "pending" (status)))))

(deftest late-answer-test
  (doseq [late [no-credits (constantly {:paragraphs ["Late."] :next_year "Late."})]]
    (let [ds (temp-ds)]
      (pending-since! ds 20)
      (let [given-up (:updated_at (review/row ds 2026))]
        (write! ds (constantly text))
        (with-claude late #(review/write! ds 2026 answer given-up))
        (is (= ["done" "Sleep a little more."] ((juxt :status :next_year) (review/row ds 2026)))
            "a request that was given up doesn't touch the newer review")))))

(deftest shown-test
  (let [ds (temp-ds)]
    (is (= {:status "none"} (review/shown ds 2026 {})))
    (write! ds (constantly text))
    (translate/store! ds "de" [["You rode a lot." "Du bist viel gefahren."]
                              ["Sleep a little more." "Schlaf etwas mehr."]])
    (try
      (reset! i18n/lang "de")
      (is (= {:paragraphs ["Du bist viel gefahren." "Your fitness rose."] :next_year "Schlaf etwas mehr."}
             (select-keys (review/shown ds 2026 {}) [:paragraphs :next_year])))
      (finally (reset! i18n/lang "en")))))
