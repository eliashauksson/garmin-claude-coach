(ns coach.deleted-test
  "An activity the athlete deleted. The second definition of what the app then shows is a database that never had it."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.analysis :as analysis]
            [coach.athlete :as athlete]
            [coach.db :as db]
            [coach.deleted :as deleted]
            [coach.explored :as explored]
            [coach.gear-data :as gear-data]
            [coach.looking-back :as looking-back]
            [coach.peaks :as peaks]
            [coach.plan :as plan]
            [coach.source :as source]
            [coach.sync :as sync]
            [coach.sync.sources :as sources]
            [coach.test-tracks :as tracks]
            [coach.translate :as translate]
            [coach.year-data :as year-data]
            [next.jdbc :as jdbc]))

(def ^:private today "2026-06-30")

(defn- temp-ds [migrate!]
  (let [f (java.io.File/createTempFile "coach-deleted" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) migrate!)))

(defn- columns [ds table] (map :name (db/query ds [(str "PRAGMA table_info(" table ")")])))

(deftest the-table-holds-a-whole-activity
  (let [ds (temp-ds db/migrate!)]
    (is (= (concat (columns ds "activities") ["deleted_at"]) (columns ds "deleted_activities")))))

(deftest every-table-of-an-activity-is-considered
  (let [ds (temp-ds db/migrate!)]
    (is (= #{;; read only together with `activities`
             "activity_streams" "activity_metrics" "activity_laps" "activity_feedback" "activity_debriefs" "activity_plan"
             "activity_gear" "activity_things" "exercise_sets" "place_efforts" "record_exclusions"
             ;; read on their own: with deleted/kept
             "summits" "activity_lines"
             ;; what the source has is known, deleted or not
             "source_activities"}
           (set (for [{t :name} (db/query ds ["SELECT name FROM sqlite_master WHERE type = 'table'"])
                      :when (some #{"activity_id"} (columns ds t))]
                  t)))
        "a new table with an activity_id: is it read without `activities`? Then its queries need deleted/kept")))

;; ---------------------------------------------------------------------------
;; What is shown, with and without

(defn- add-run! [ds id date]
  (let [stream (tracks/recording tracks/over-the-hill {:seed id :speed (+ 3 (/ id 10)) :noise 3 :hr 150})]
    (db/upsert-activities! ds [{:id id :date date :start_time_local (str date " 08:00:00") :sport "running"
                                :name (str "Run " id) :distance_m (tracks/length tracks/over-the-hill)
                                :duration_s (peek (:t stream)) :moving_s (peek (:t stream)) :elev_gain_m 200
                                :avg_hr 150 :raw {}}])
    (db/save-stream! ds id stream nil)))

(defn- add-ride! [ds id date watts & [seconds]]
  (let [n (or seconds 2400)]
    (db/upsert-activities! ds [{:id id :date date :start_time_local (str date " 08:00:00") :sport "cycling"
                                :name (str "Ride " id) :distance_m 20000.0 :duration_s n :moving_s n
                                :avg_hr 140 :raw {}}])
    (db/save-stream! ds id {:t (vec (range n)) :hr (vec (repeat n 140)) :power (vec (repeat n watts))} nil)))

(def ^:private peak {:id 9001 :lat 46.5 :lon 8.0 :ele 2000.0 :prominence 400.0 :name "Made-up Peak"})

(defn- athlete
  "A made-up athlete; `all?` with the run 4 and the ride 12, which the other one never did."
  [all?]
  (let [ds (temp-ds db/migrate!)]
    (gear-data/add! ds {:kind "shoes" :name "Blue" :use "road" :from "2026-01-01"})
    (gear-data/add! ds {:kind "bike" :name "Red" :use "road" :from "2026-01-01"})
    (add-run! ds 1 "2026-05-10") (add-run! ds 2 "2026-05-20") (add-run! ds 3 "2026-06-10")
    (add-ride! ds 11 "2026-06-01" 200)
    (when all? (add-run! ds 4 "2026-06-26") (add-ride! ds 12 "2026-06-27" 260))
    (jdbc/execute! ds ["INSERT INTO planned_workouts (date, slot, session_id, status, created_at, updated_at)
                        VALUES ('2026-06-26', 'AM', 'EASY', 'planned', 'x', 'x')"])
    (peaks/bag! ds (:id peak) "2026-04-01")
    (doseq [[id date] (cond-> [[1 "2026-05-10"]] all? (conj [4 "2026-06-26"]))]
      (jdbc/execute! ds ["INSERT INTO summits (peak_id, activity_id, date, source, created_at) VALUES (?, ?, ?, 'gps', 'x')"
                         (:id peak) id date]))
    (when all?
      (analysis/save-feedback! ds 4 {:rpe 7 :note "Hot"})
      (jdbc/execute! ds ["INSERT INTO activity_debriefs (activity_id, status, text, updated_at)
                          VALUES (4, 'done', 'A steady run.', 'x')"])
      (db/save-laps! ds 4 {:laps [{:start 0 :sec 60.0 :m 500.0}] :raw {}}))
    (analysis/compute-metrics! ds)
    (analysis/update-eftp! ds)
    (doseq [[id gear] (cond-> [[1 1] [2 1] [3 1] [11 2]] all? (conj [4 1] [12 2]))]
      (gear-data/choose! ds id gear []))
    (looking-back/update! ds)
    ds))

(defn- shown
  "What the pages show, by page. The ids of places are left out: they are only counted up."
  [ds]
  {:activities (analysis/activities ds {})
   :load       (analysis/pmc ds "all" today)
   :thresholds (map #(select-keys % [:sport :kind :value :valid_from]) (db/thresholds ds))
   :power      (analysis/cycling-power ds today)
   :heatmap    (analysis/heatmap ds)
   :known-ways (explored/version ds)
   :due        (analysis/feedback-due ds today)
   :gear       (gear-data/overview ds today)
   :peaks      (peaks/summary ds)
   :places     (map #(dissoc % :id) (:places (looking-back/places ds)))
   :records    (map #(looking-back/records ds % nil) ["run" "bike"])
   :search     (looking-back/search ds {} today)
   :years      (looking-back/years ds)
   :year       (year-data/summary ds 2026 today)
   :status     (select-keys (sync/status ds) [:activities :streams :scored :total_tss])
   :translated (with-redefs [athlete/summary (constantly nil)] (set (translate/current-texts ds)))
   :plan       (plan/workouts ds "2026-06-26" "2026-06-26" today)})

(defmacro ^:private with-peaks [& body]
  `(let [before# (peaks/shared)]
     (peaks/use-shared! (temp-ds db/migrate-peaks!))
     (jdbc/execute! (peaks/shared) ["INSERT INTO peaks (id, lat, lon, ele, prominence, name) VALUES (?, ?, ?, ?, ?, ?)"
                                    (:id peak) (:lat peak) (:lon peak) (:ele peak) (:prominence peak) (:name peak)])
     (try ~@body (finally (peaks/use-shared! before#)))))

(deftest a-deleted-activity-was-never-there-and-comes-back-whole
  (with-peaks
   (let [ds      (athlete true)
         before  (shown ds)
         without (shown (athlete false))]
     (testing "the two athletes differ on every page, or the comparison would show nothing"
       (is (empty? (for [k (keys before) :when (= (before k) (without k))] k))))
     (is (true? (deleted/delete! ds 4)))
     (is (true? (deleted/delete! ds 12)))
     (let [after (shown ds)]
       (doseq [k (keys without)] (is (= (without k) (after k)) k)))
     (is (nil? (analysis/activity ds 4)))
     (is (= [12 4] (map :id (deleted/all ds))) "the last one first")
     (is (false? (deleted/delete! ds 4)) "once")
     (is (false? (deleted/restore! ds 1)) "only a deleted one")
     (is (true? (deleted/restore! ds 4)))
     (is (true? (deleted/restore! ds 12)))
     (looking-back/update! ds)
     (let [after (shown ds)]
       (doseq [k (keys before)] (is (= (before k) (after k)) k)))
     (is (= [] (deleted/all ds)))
     (testing "scored with today's thresholds, also when they changed meanwhile"
       (deleted/delete! ds 4)
       (db/add-threshold! ds {:sport "all" :kind "lthr" :valid_from "2026-01-01" :value 155.0 :source "garmin"})
       (deleted/restore! ds 4)
       (is (== 155 (get-in (analysis/activity ds 4) [:thresholds :lthr]))))
     (is (= 1 (count (db/load-laps ds 4)))))))

(deftest the-first-ftp-estimate-goes-with-its-ride
  (let [athlete (fn [all?]
                  (let [ds (temp-ds db/migrate!)]
                    ;; too short for an estimate of its own: scored with the first one after it
                    (add-ride! ds 1 "2026-05-01" 200 600)
                    (when all? (add-ride! ds 2 "2026-05-10" 300))
                    (add-ride! ds 3 "2026-06-01" 220)
                    (analysis/compute-metrics! ds) (analysis/update-eftp! ds) (analysis/compute-metrics! ds)
                    ds))
        scores  (fn [ds] (map (juxt :id :tss) (analysis/activities ds {})))
        ds      (athlete true)
        before  (scores ds)]
    (deleted/delete! ds 2)
    (is (not= (last before) (last (scores ds))))
    (is (= (scores (athlete false)) (scores ds)))
    (deleted/restore! ds 2)
    (is (= before (scores ds)))))

(deftest what-came-meanwhile-finds-it-again
  (let [look  (fn [ds] (analysis/compute-metrics! ds) (looking-back/update! ds))
        found (fn [ds] (for [p (:places (looking-back/places ds))]
                         [(:kind p) (:count p) (:activity_id (:best p))
                          (sort (map :activity_id (:efforts (looking-back/place ds (:id p) today))))]))
        both  (temp-ds db/migrate!)
        ds    (temp-ds db/migrate!)]
    (doseq [[id date] [[1 "2026-05-10"] [2 "2026-05-20"] [3 "2026-06-10"]]] (add-run! both id date))
    (look both)
    (add-run! ds 1 "2026-05-10")
    (look ds)
    (deleted/delete! ds 1)
    (add-run! ds 2 "2026-05-20")
    (add-run! ds 3 "2026-06-10")
    (look ds)
    (is (= [] (found ds)) "twice isn't a place yet")
    (deleted/restore! ds 1)
    (looking-back/update! ds)
    (is (= #{["climb" 3 3 [1 2 3]] ["route" 3 3 [1 2 3]]} (set (found both)) (set (found ds))))))

(deftest a-new-activity-isnt-matched-with-a-deleted-one
  (let [ds (temp-ds db/migrate!)]
    (add-run! ds 1 "2026-05-10")
    (analysis/compute-metrics! ds)
    (looking-back/update! ds)
    (deleted/delete! ds 1)
    (add-run! ds 2 "2026-05-20")
    (analysis/compute-metrics! ds)
    (looking-back/update! ds)
    (is (= [] (db/query ds ["SELECT * FROM place_efforts"])))))

;; ---------------------------------------------------------------------------
;; The sync

(defn- activity [id time]
  {:id id :date "2026-06-01" :start_time_local (str "2026-06-01T" time) :start_time_gmt (str "2026-06-01T" time)
   :sport "road_biking" :name "Ride" :moving_s 3600.0 :duration_s 3600.0 :raw {}})

(defrecord Garmin [activities]
  source/DataSource
  (fetch-activities [_ _ _] activities)
  (fetch-wellness [_ _ _] []))

(defn- garmin! [ds & activities]
  (with-out-str (sync/sync-range! (->Garmin activities) ds "2026-06-01" "2026-06-02")))

(defn- coros! [ds source-id time]
  (sources/store-source-activity! ds "coros" source-id
                                  {:activity (activity source-id time)
                                   :stream   {:t [0 1] :hr [120 121]}
                                   :laps     {:laps [{:start 0 :sec 60.0 :m 400.0} {:start 60 :sec 300.0 :m 1900.0}]
                                              :raw {}}}))

(defn- ids [ds] (map :id (db/query ds ["SELECT id FROM activities ORDER BY id"])))

(deftest the-sync-leaves-it-deleted
  (testing "from Garmin, and its copy from COROS that comes later"
    (let [ds (temp-ds db/migrate!)]
      (garmin! ds (activity 1 "08:00:00") (activity 2 "12:00:00"))
      (db/save-stream! ds 1 {:t [0 1] :hr [130 131]} nil)
      (deleted/delete! ds 1)
      (dotimes [_ 2] (garmin! ds (activity 1 "08:00:00") (activity 2 "12:00:00")))
      (is (= [2] (ids ds)))
      (is (= 1 (coros! ds 77 "08:01:30")))
      (is (= [2] (ids ds)))
      (deleted/restore! ds 1)
      (is (= [1 2] (ids ds)))
      (is (= [90 150] (map :start (db/load-laps ds 1)))
          "with the laps from COROS, counted from the start of Garmin's recording, 90 s earlier")))
  (testing "from COROS, and its copy from Garmin that comes later"
    (let [ds (temp-ds db/migrate!)
          id (coros! ds 77 "08:00:00")]
      (deleted/delete! ds id)
      (is (= id (sources/store-source-activity! ds "coros" 78 {:activity (activity 78 "08:00:00")
                                                               :stream   {:t [0 1] :hr [90 91]}})))
      (is (= [120 121] (:hr (db/load-stream ds id))) "its recording stays its own")
      (garmin! ds (activity 1 "08:01:30"))
      (is (= [] (ids ds)))))
  (testing "deleted while the sync is storing it"
    (let [ds (temp-ds db/migrate!)]
      (garmin! ds (activity 1 "08:00:00"))
      (with-redefs [sources/garmin-skip? (fn [ds a] (deleted/delete! ds (:id a)) false)]
        (garmin! ds (activity 1 "08:00:00")))
      (is (= [[] [1]] [(ids ds) (map :id (deleted/all ds))])))
    (let [ds     (temp-ds db/migrate!)
          upsert db/upsert-activities!]
      (with-redefs [db/upsert-activities! (fn [ds rows] (upsert ds rows)
                                            (deleted/delete! ds (:id (first rows))) (upsert ds rows))]
        (coros! ds 77 "08:00:00"))
      (is (= [] (ids ds)))))
  (testing "a false start: the real ride that began three minutes later on the other device comes in"
    (let [short-one #(assoc (activity % "08:00:00") :duration_s 90.0 :moving_s 90.0)
          ds        (temp-ds db/migrate!)]
      (garmin! ds (short-one 1))
      (deleted/delete! ds 1)
      (let [id (coros! ds 77 "08:03:00")]
        (is (= [id] (ids ds)))
        (is (not= 1 id))))
    (let [ds (temp-ds db/migrate!)
          id (sources/store-source-activity! ds "coros" 77
                                             {:activity (assoc (activity 77 "08:00:00")
                                                               :duration_s 90.0 :moving_s 90.0)})]
      (deleted/delete! ds id)
      (garmin! ds (activity 1 "08:03:00"))
      (is (= [1] (ids ds)))))
  (testing "the false start and the real ride both deleted: the copy of the real one stays away"
    (let [ds (temp-ds db/migrate!)]
      (garmin! ds (assoc (activity 1 "08:00:00") :duration_s 90.0 :moving_s 90.0) (activity 2 "08:03:00"))
      (run! #(deleted/delete! ds %) [1 2])
      (is (= 2 (coros! ds 77 "08:03:00")))
      (is (= [] (ids ds)))))
  (testing "a long stop: COROS's whole time counts it, Garmin's doesn't"
    (let [ds (temp-ds db/migrate!)]
      (garmin! ds (assoc (activity 1 "08:00:00") :duration_s 7200.0 :moving_s 7000.0))
      (deleted/delete! ds 1)
      (is (= 1 (sources/store-source-activity!
                ds "coros" 77 {:activity (assoc (activity 77 "08:00:10") :duration_s 16200.0 :moving_s 7100.0)})))
      (is (= [] (ids ds)))))
  (testing "one of two recordings of a ride on Garmin: the other stays and is still kept up to date"
    (let [ds (temp-ds db/migrate!)]
      (garmin! ds (activity 1 "08:00:00") (activity 2 "08:00:20"))
      (deleted/delete! ds 1)
      (garmin! ds (activity 1 "08:00:00") (assoc (activity 2 "08:00:20") :name "Renamed"))
      (is (= [{:id 2 :name "Renamed"}] (db/query ds ["SELECT id, name FROM activities"])))
      (is (= 2 (coros! ds 77 "08:00:10")) "and takes the one from COROS"))))
