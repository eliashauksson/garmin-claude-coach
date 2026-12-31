(ns coach.sync-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.analysis :as analysis]
            [coach.db :as db]
            [coach.garmin-mcp :as gm]
            [coach.mcp :as mcp]
            [coach.season :as season]
            [coach.source :as source]
            [coach.sync :as sync]
            [coach.sync.sources :as sources]
            [next.jdbc]))

(deftest chunks-test
  (is (= [["2026-10-02" "2026-10-29"] ["2026-09-04" "2026-10-01"]]
         (sync/chunks "2026-09-04" "2026-10-29" 28)))
  (is (= [["2026-10-20" "2026-10-29"] ["2026-10-10" "2026-10-19"] ["2026-10-08" "2026-10-09"]]
         (sync/chunks "2026-10-08" "2026-10-29" 10)))
  (is (= [["2026-10-29" "2026-10-29"]] (sync/chunks "2026-10-29" "2026-10-29" 28)))
  (is (= [] (sync/chunks "2026-10-29" "2026-10-28" 28))))

;; Fake source: one activity on every 10th day, a wellness row every day.
(defrecord FakeSource [calls]
  source/DataSource
  (fetch-activities [_ start end]
    (swap! calls conj [:activities start end])
    (for [date (gm/dates start end)
          :when (zero? (mod (.getDayOfYear (java.time.LocalDate/parse date)) 10))]
      {:id (parse-long (str/replace date "-" "")) :date date :sport "running"
       :raw {:date date}}))
  (fetch-activity [_ id] {:id id})
  (fetch-wellness [_ start end]
    (swap! calls conj [:wellness start end])
    (for [date (gm/dates start end)] {:date date :rhr 50 :raw {}})))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-test" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(deftest backfill-test
  (let [ds    (temp-ds)
        calls (atom [])
        src   (->FakeSource calls)]
    (with-redefs [sync/epoch "2026-07-01"]
      (binding [*out* (java.io.StringWriter.)]
        (db/set-state! ds :synced_through "2026-10-29")
        (db/set-state! ds :backfill_before "2026-10-02")
        (testing "max-chunks pauses and saves progress"
          (is (= :paused (sync/backfill! src ds {:max-chunks 1})))
          (is (= "2026-09-04" (db/get-state ds :backfill_before))))
        (testing "resumes to the epoch and stops there"
          (is (= :complete (sync/backfill! src ds)))
          (is (= "2026-07-01" (db/get-state ds :backfill_before)))
          (is (= ["2026-07-01" "2026-07-09"] (drop 1 (last @calls)))))
        (let [{:keys [wellness_days first_day last_day]} (sync/status ds)]
          (is (= 93 wellness_days))
          (is (= ["2026-07-01" "2026-10-01"] [first_day last_day])))
        (testing "re-running a range adds nothing"
          (let [before (sync/status ds)]
            (sync/sync-range! src ds "2026-07-01" "2026-10-01")
            (is (= before (sync/status ds)))))))))

;; ---------------------------------------------------------------------------
;; Failures

(defn- garmin-error [kind] (ex-info (str "Error: " (name kind)) {:tool "t" :kind kind}))

(defrecord FailingSource [kind]
  source/DataSource
  (fetch-activities [_ _ _] [])
  (fetch-activity [_ id] {:id id})
  (fetch-wellness [_ start end] (for [date (gm/dates start end)] {:date date :raw {}}))
  (fetch-streams [_ _] (throw (garmin-error kind)))
  (fetch-intraday [_ _] (throw (garmin-error kind))))

(deftest keep-stored-test
  (let [rows [{:date "2026-10-30"} {:date "2026-10-31" :rhr 55} {:date "2026-11-01"}]]
    (is (= ["2026-10-31" "2026-11-01"]
           (map :date (sync/keep-stored rows sync/empty-wellness? #{"2026-10-30" "2026-10-31"})))
        "an empty day doesn't replace a stored day; a day with data does; new days go in")))

(deftest empty-days-never-overwrite-test
  (let [ds (temp-ds)]
    (binding [*out* (java.io.StringWriter.)]
      (db/upsert-wellness! ds [{:date "2026-10-30" :rhr 52 :sleep_score 75 :raw {}}])
      (db/save-intraday! ds {:date "2026-10-30" :hr [[0 50]] :stress [] :body_battery [] :steps []})
      (testing "wellness"
        (sync/sync-range! (->FailingSource :other) ds "2026-10-30" "2026-10-31")
        (is (= [52 nil] (map :rhr (db/query ds ["SELECT rhr FROM daily_wellness ORDER BY date"])))))
      (testing "intraday"
        (let [empty-src (reify source/DataSource
                          (fetch-intraday [_ date] {:date date :hr [] :stress [] :body_battery [] :steps []}))]
          (sync/sync-intraday! empty-src ds "2026-10-30" "2026-10-30")
          (is (= [[0 50]] (:hr (db/load-intraday ds "2026-10-30")))))))))

(deftest fatal-and-transient-errors-test
  (let [ds (temp-ds)]
    (binding [*out* (java.io.StringWriter.)]
      (db/upsert-activities! ds [{:id 7 :date "2026-10-30" :sport "running" :raw {}}])
      (testing "an expired login stops the sync"
        (is (= :auth (:kind (ex-data (is (thrown? clojure.lang.ExceptionInfo
                                                  (sync/sync-streams! (->FailingSource :auth) ds)))))))
        (is (thrown? clojure.lang.ExceptionInfo
                     (sync/sync-intraday! (->FailingSource :rate-limit) ds "2026-10-30" "2026-10-30")))
        (is (empty? (db/query ds ["SELECT * FROM activity_streams"]))))
      (testing "a transient error skips the item without marking it missing"
        (sync/sync-streams! (->FailingSource :timeout) ds)
        (is (empty? (db/query ds ["SELECT * FROM activity_streams"]))))
      (testing "any other per-activity error is recorded so it isn't retried forever"
        (sync/sync-streams! (->FailingSource :other) ds)
        (is (= [{:samples 0 :error "Error: other"}]
               (db/query ds ["SELECT samples, error FROM activity_streams"])))))))

(deftest record-result-test
  (let [ds (temp-ds)]
    (sync/record-result! ds {:ok false :kind :auth :message "x" :finished_at "2026-11-01T10:00:00Z"})
    (is (= :auth (:kind (sync/last-result ds))))
    (is (nil? (db/get-state ds :last_ok_sync)))
    (sync/record-result! ds {:ok true :finished_at "2026-11-01T12:00:00Z"})
    (is (= "2026-11-01T12:00:00Z" (db/get-state ds :last_ok_sync)))
    (is (= {:kind :unreachable :message "Garmin Connect request failed"}
           (sync/failure (ex-info "Garmin Connect request failed" {}))))
    (is (= {:kind :auth :message "Error retrieving stats: Garmin login failed."}
           (sync/failure (ex-info "Error retrieving stats: Garmin login failed. Run 'garmin-mcp-auth' to authenticate, then restart the server." {}))))))

(deftest intraday-dates-test
  (let [today "2026-11-01"]
    (is (= "2026-07-01" (sync/intraday-window-start today)) "Garmin's window: 4 months")
    (testing "first run: every day in the window"
      (let [ds (sync/intraday-dates today #{})]
        (is (= ["2026-07-01" "2026-11-01"] [(first ds) (last ds)]))
        (is (= 124 (count ds)))))
    (testing "afterwards: the last week plus any gap"
      (let [stored (disj (set (sync/intraday-dates today #{})) "2026-08-15")]
        (is (= ["2026-08-15" "2026-10-26" "2026-10-27" "2026-10-28" "2026-10-29" "2026-10-30" "2026-10-31" "2026-11-01"]
               (sync/intraday-dates today stored)))))))

;; ---------------------------------------------------------------------------
;; Coach overview: training status, race predictions, endurance, sleep need

(defn- overview-source
  "Answers for today; `empty?` makes every answer come back without data."
  [calls empty?]
  (reify source/DataSource
    (fetch-training-status [_ date]
      (swap! calls conj [:status date])
      (when-not empty? {:date date :raw {:status {:training_status_feedback "DETRAINING"}}}))
    (fetch-race-predictions [_]
      (swap! calls conj [:predictions])
      (when-not empty? {:date "2026-11-01" :t5k 1351 :t10k 2913 :thalf 6467 :tmar 14595 :raw {}}))
    (fetch-endurance [_ date]
      (swap! calls conj [:endurance date])
      (when-not empty? {:date date :score 6093 :raw {}}))
    (fetch-sleep-need [_ date]
      (swap! calls conj [:sleep-need date])
      (when-not empty? {:date date :need_min 480 :raw {}}))))

(deftest sleep-need-dates-test
  (testing "first run: the last 30 nights"
    (let [ds (sync/sleep-need-dates "2026-11-01" #{})]
      (is (= ["2026-10-03" "2026-11-01"] [(first ds) (last ds)]))
      (is (= 30 (count ds)))))
  (testing "afterwards: the last 3 nights plus any gap"
    (let [stored (disj (set (sync/sleep-need-dates "2026-11-01" #{})) "2026-10-10")]
      (is (= ["2026-10-10" "2026-10-30" "2026-10-31" "2026-11-01"]
             (sync/sleep-need-dates "2026-11-01" stored))))))

(deftest sync-overview-test
  (let [ds    (temp-ds)
        calls (atom [])]
    (binding [*out* (java.io.StringWriter.)]
      (sync/sync-overview! (overview-source calls false) ds "2026-11-01")
      (testing "today's training status, predictions and endurance are stored"
        (is (= 1 (count (db/query ds ["SELECT * FROM training_status WHERE date = '2026-11-01'"]))))
        (is (= [{:date "2026-11-01" :t10k 2913.0 :tmar 14595.0}]
               (db/query ds ["SELECT date, t10k, tmar FROM race_predictions"])))
        (is (= [6093.0] (map :score (db/query ds ["SELECT score FROM endurance_score"])))))
      (testing "sleep need for the last 30 nights"
        (is (= 30 (count (db/query ds ["SELECT * FROM sleep_need"])))))
      (testing "an answer without data never replaces a stored day"
        (reset! calls [])
        (sync/sync-overview! (overview-source calls true) ds "2026-11-01")
        (is (= 3 (count (filter #(= :sleep-need (first %)) @calls))) "only the recent nights are asked again")
        (is (= [6093.0] (map :score (db/query ds ["SELECT score FROM endurance_score"]))))
        (is (= [480.0] (distinct (map :need_min (db/query ds ["SELECT need_min FROM sleep_need"]))))))))
  (testing "a failed login stops the sync; any other error skips the step"
    (let [ds  (temp-ds)
          src (fn [kind] (reify source/DataSource
                           (fetch-training-status [_ _] (throw (garmin-error kind)))
                           (fetch-race-predictions [_] {:date "2026-11-01" :t10k 2913 :raw {}})
                           (fetch-endurance [_ _] nil)
                           (fetch-sleep-need [_ _] nil)))]
      (binding [*out* (java.io.StringWriter.)]
        (is (thrown? clojure.lang.ExceptionInfo (sync/sync-overview! (src :auth) ds "2026-11-01")))
        (sync/sync-overview! (src :garmin) ds "2026-11-01")
        (is (= 1 (count (db/query ds ["SELECT * FROM race_predictions"]))))))))

;; ---------------------------------------------------------------------------
;; Loading the full history

(defrecord HistorySource [first-day]
  ;; data on every day from `first-day` on, nothing before
  source/DataSource
  (fetch-activities [_ start end]
    (for [date (gm/dates start end) :when (>= (compare date first-day) 0)
          :when (zero? (mod (.getDayOfYear (java.time.LocalDate/parse date)) 7))]
      {:id (parse-long (str/replace date "-" "")) :date date :sport "running" :raw {}}))
  (fetch-activity [_ id] {:id id})
  (fetch-wellness [_ start end]
    (for [date (gm/dates start end)]
      (cond-> {:date date :raw {}} (>= (compare date first-day) 0) (assoc :rhr 50)))))

(deftest backfill-finds-the-start-test
  (let [ds (temp-ds)]
    (binding [*out* (java.io.StringWriter.)]
      (db/set-state! ds :synced_through "2026-10-29")
      (db/set-state! ds :backfill_before "2026-10-02")
      (is (false? (sync/history-complete? ds)))
      (is (= :paused (sync/backfill! (->HistorySource "2025-06-01") ds {:max-chunks 2})))
      (is (= "false" (db/get-state ds :history_complete)) "a running backfill records that it isn't done")
      (is (= :complete (sync/backfill! (->HistorySource "2025-06-01") ds)))
      (testing "it stops after half a year of nothing, not at the floor"
        (let [before (db/get-state ds :backfill_before)]
          (is (neg? (compare before "2025-06-01")))
          (is (pos? (compare before "2024-11-01")))))
      (is (true? (sync/history-complete? ds)))
      (is (= "2025-06-01" (sync/earliest-date ds))))))

(deftest legacy-history-test
  (let [ds (temp-ds)]
    (db/set-state! ds :backfill_before "2021-03-26")
    (is (true? (sync/history-complete? ds)) "an install that reached the old fixed start is complete")
    (db/set-state! ds :history_complete "false")
    (is (false? (sync/history-complete? ds)) "unless a backfill says it is still going")))

(deftest thresholds-ignore-estimates-test
  (let [ds  (temp-ds)
        src (reify source/DataSource
              (fetch-thresholds [_]
                {:thresholds [{:sport "bike" :kind "ftp" :value 240.0}] :sex "MALE" :weight_kg 75.0}))]
    (is (true? (sync/sync-thresholds! src ds)) "the first time it is new")
    (db/add-threshold! ds {:sport "bike" :kind "ftp" :valid_from "2030-01-01" :value 260.0 :source "estimate"})
    (testing "a newer estimate doesn't make Garmin's unchanged value look new"
      (is (false? (sync/sync-thresholds! src ds)))
      (is (= 2 (count (db/thresholds ds)))))
    (is (= "75.0" (db/get-state ds :weight_kg)))))

(deftest health-extras-test
  (let [ds  (temp-ds)
        src (reify source/HealthSource
              (fetch-sleep-respiration [_ _ _] {"2030-04-30" 11.0})
              (fetch-weigh-ins [_ _ _] [{:date "2030-05-01" :weight_kg 70.0 :raw {}}])
              (fetch-acclimation [_ _] nil)
              (fetch-exercise-sets [_ _] {:summary [] :raw {}}))]
    (db/upsert-activities! ds [{:id 1 :date "2030-05-01" :sport "strength_training" :raw {}}
                               {:id 2 :date "2030-05-01" :sport "running" :raw {}}])
    (sync/sync-weigh-ins! src ds "2030-04-01" "2030-05-02")
    (sync/sync-exercise-sets! src ds)
    (is (= [70.0] (map :weight_kg (db/query ds ["SELECT weight_kg FROM weigh_ins"]))))
    (testing "only strength activities are asked, and an empty answer is remembered"
      (is (= [{:activity_id 1 :summary "[]"}]
             (db/query ds ["SELECT activity_id, summary FROM exercise_sets"]))))
    (testing "breathing history is filled in once"
      (db/upsert-wellness! ds [{:date "2030-04-30" :rhr 49 :raw {}}])
      (sync/catch-up-respiration! src ds "2030-05-02")
      (is (= [11.0] (map :resp_sleep (db/query ds ["SELECT resp_sleep FROM daily_wellness"]))))
      (next.jdbc/execute! ds ["DELETE FROM daily_wellness"]))
    (testing "a failed respiration fetch keeps the stored value"
      (db/upsert-wellness! ds [{:date "2030-05-01" :resp_sleep 12.0 :rhr 50 :raw {}}])
      (db/upsert-wellness! ds [{:date "2030-05-01" :rhr 52 :raw {}}])
      (is (= [{:resp_sleep 12.0 :rhr 52}]
             (db/query ds ["SELECT resp_sleep, rhr FROM daily_wellness"]))))))

(deftest a-sync-loads-the-laps
  (let [ds    (temp-ds)
        calls (atom [])]
    (db/upsert-activities! ds [{:id 7 :date "2030-05-01" :start_time_local "2030-05-01 10:00:00"
                                :start_time_gmt "2030-05-01 08:00:00" :sport "running" :raw {}}])
    (with-redefs [mcp/call-tool (fn [_ tool args]
                                  (if (= "get_activity_splits" tool)
                                    (do (swap! calls conj args)
                                        {:laps [{:start_time_gmt "2030-05-01T08:00:05.0" :duration_seconds 300
                                                 :distance_meters 1000}]})
                                    "No data found"))]
      (sync/incremental! (gm/->GarminMcpSource :client 0) ds))
    (is (= [{"activity_id" 7}] @calls))
    (is (= [{:start 5 :sec 300.0 :span 300.0 :m 1000.0}] (db/load-laps ds 7)))))

(deftest laps-test
  (let [ds    (temp-ds)
        asked (atom [])
        src   (fn [answer] (reify source/LapSource
                             (fetch-laps [_ {:keys [id]}] (swap! asked conj id) (answer id))))
        lap   [{:start 0 :sec 300.0 :m 1000.0}]
        read* (fn [answer] (fn [id] {:laps (answer id) :raw {:laps [{:intensity_type "ACTIVE"}]}}))
        run!* (fn [answer] (reset! asked []) (sync/sync-laps! (src (read* answer)) ds) @asked)]
    (db/upsert-activities! ds (concat (for [i (range 1 51)]
                                        {:id i :date "2030-05-01" :start_time_local (format "2030-05-01 10:%02d:00" i)
                                         :sport "running" :raw {}})
                                      [{:id 60 :date "2030-05-02" :start_time_local "2030-05-02 10:00:00"
                                        :sport "strength_training" :raw {}}
                                       {:id sources/local-id-base :date "2030-05-02" :sport "cycling"
                                        :start_time_local "2030-05-02 11:00:00" :raw {}}]))
    (testing "40 a sync, the newest first; neither gym nor what came from COROS"
      (is (= (range 50 10 -1) (run!* (constantly lap)))))
    (testing "one activity's failure is tried again, and the others go on"
      (is (= (range 10 0 -1) (run!* #(if (= 9 %) (throw (ex-info "odd answer" {:kind :garmin})) []))))
      (is (= lap (db/load-laps ds 50)))
      (is (= [] (db/load-laps ds 10)) "none, and not asked for again")
      (is (= {:laps [{:intensity_type "ACTIVE"}]}
             (db/read-json (:raw (first (db/query ds ["SELECT raw FROM activity_laps WHERE activity_id = 50"])))))
          "Garmin's answer is kept")
      (is (nil? (db/load-laps ds 9)))
      (is (= [9] (run!* (constantly lap)))))
    (testing "a limit stops the laps, not the sync"
      (next.jdbc/execute! ds ["DELETE FROM activity_laps"])
      (is (= [50] (run!* (fn [_] (throw (ex-info "429" {:kind :rate-limit})))))))
    (testing "a dropped activity takes its laps along"
      (db/save-laps! ds 1 {:laps lap :raw {}})
      (sources/drop-activity! ds 1)
      (is (nil? (db/load-laps ds 1))))))

;; ---------------------------------------------------------------------------
;; A new athlete's first load: the weeks a plan builds on come first

;; an hour's run every 7th day and a resting heart rate, from `first-day` on
(defrecord WholeSource [first-day]
  source/DataSource
  (fetch-activities [_ start end]
    (for [a (source/fetch-activities (->HistorySource first-day) start end)]
      (assoc a :avg_hr 140 :max_hr 160 :duration_s 3600 :moving_s 3600 :distance_m 10000)))
  (fetch-activity [_ id] {:id id})
  (fetch-wellness [_ start end] (source/fetch-wellness (->HistorySource first-day) start end))
  (fetch-streams [_ _] {:t (vec (range 0 3601 5)) :hr (vec (repeat 721 140))})
  (fetch-thresholds [_]
    {:thresholds [{:sport "all" :kind "lthr" :value 170 :measured_on "2020-01-01"}
                  {:sport "all" :kind "max_hr" :value 190 :measured_on "2020-01-01"}] :sex "MALE"})
  (fetch-intraday [_ date] {:date date :raw {}})
  (fetch-vo2max [_ _ _] [])
  (fetch-load-trend [_ _ _] [])
  (fetch-training-status [_ _] nil)
  (fetch-race-predictions [_] nil)
  (fetch-endurance [_ _] nil)
  (fetch-sleep-need [_ _] nil))

(defn- load-in-steps!
  "Loads a history of 40 weeks with (load! source ds); returns [ds stages]: what was there each time `on-plan-weeks` was
  called."
  [load!]
  (let [ds     (temp-ds)
        today  (season/today)
        src    (->WholeSource (season/add-days today (* -7 40)))
        stages (atom [])]
    (binding [*out* (java.io.StringWriter.)]
      (sync/incremental! src ds)
      (load! src ds #(swap! stages conj {:from    (db/get-state ds :backfill_before)
                                         :ready   (sync/plan-weeks-loaded? ds)
                                         :without-seconds
                                         (count (db/query ds ["SELECT id FROM activities WHERE id NOT IN
                                                               (SELECT activity_id FROM activity_streams)"]))
                                         :history (sync/history-complete? ds)})))
    [ds @stages]))

(defn- what-is-stored [ds]
  [(db/query ds ["SELECT id, date FROM activities ORDER BY id"])
   (db/query ds ["SELECT activity_id, tss FROM activity_metrics ORDER BY activity_id"])
   (db/query ds ["SELECT date FROM daily_wellness WHERE rhr = 50 ORDER BY date"])])

(deftest the-weeks-a-plan-builds-on-come-first
  (is (= 0.95 (/ (Math/round (* 100 (- 1 (Math/exp (/ (* -7.0 sync/plan-weeks) 42))))) 100.0))
      "today's fitness is at 95 % of its value")
  (let [today        (season/today)
        load!        (fn [src ds f] (sync/load-history! src ds {:on-plan-weeks f}))
        [ds stages]  (load-in-steps! load!)
        [{:keys [from ready history without-seconds]}] stages]
    (is (= 1 (count stages)))
    (is (true? ready) "loaded and scored")
    (is (= 0 without-seconds) "from their per-second data")
    (is (false? history) "the older years are still to come")
    (is (<= 126 (season/days-between from today) (+ 126 28)) "18 weeks, and no more than one piece of 28 days on top")
    (is (= (season/add-days today -280) (sync/earliest-date ds)) "then all 40")
    (is (true? (sync/history-loaded? ds)))
    (testing "Garmin refuses after the last activity: not at its end, though every activity is there"
      (let [stopped (temp-ds)
            src     (->WholeSource (season/add-days today -30))]
        (binding [*out* (java.io.StringWriter.)]
          (sync/incremental! src stopped)
          (with-redefs [sync/sync-vo2max! (fn [& _] (throw (ex-info "too many requests" {})))]
            (is (thrown? clojure.lang.ExceptionInfo (sync/load-history! src stopped))))
          (is (= [true false] [(sync/history-complete? stopped) (sync/history-loaded? stopped)])))))
    (testing "the same in the end as loading everything first and scoring it after"
      (let [[whole] (load-in-steps! (fn [src ds _]
                                      (sync/backfill! src ds)
                                      (sync/sync-streams! src ds)
                                      (analysis/compute-metrics! ds)))]
        (is (= (what-is-stored whole) (what-is-stored ds)))))
    (testing "stopped in between and resumed: the same in the end"
      (let [[resumed stages] (load-in-steps! (fn [src ds f]
                                               (sync/backfill! src ds {:max-chunks 2})
                                               (is (false? (sync/plan-weeks-loaded? ds)))
                                               (is (thrown? clojure.lang.ExceptionInfo
                                                            (sync/load-history! src ds {:on-plan-weeks
                                                                                        #(throw (ex-info "stop" {}))})))
                                               (load! src ds f)))]
        (is (= 1 (count stages)))
        (is (= 40 (count (second (what-is-stored ds)))) "one run a week, each scored")
        (is (every? :tss (second (what-is-stored ds))))
        (is (= (what-is-stored ds) (what-is-stored resumed)))))))

(deftest a-week-without-scores-is-not-ready
  (let [ds (temp-ds)
        t  (season/today)]
    (db/set-state! ds :history_complete "true")
    (is (true? (sync/plan-weeks-loaded? ds)))
    (db/upsert-activities! ds [{:id 1 :date (season/add-days t -127) :sport "running" :raw {}}])
    (is (true? (sync/plan-weeks-loaded? ds)) "older than the 126 days")
    (db/upsert-activities! ds [{:id 2 :date (season/add-days t -126) :sport "running" :raw {}}])
    (is (false? (sync/plan-weeks-loaded? ds)))))
