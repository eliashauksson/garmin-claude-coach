(ns coach.coros-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.analysis :as analysis]
            [coach.coros-auth :as auth]
            [coach.coros-mcp :as c]
            [coach.db :as db]
            [coach.fit :as fit]
            [coach.gear-data :as gear-data]
            [coach.mcp :as mcp]
            [coach.source :as source]
            [coach.sync :as sync]
            [coach.sync.sources :as sources]
            [next.jdbc :as jdbc])
  (:import (java.time Instant)))

(def records-text
  "Sport Records — 2025-01-01 to 2026-11-03 (2 records)
========================

1. Cycling — 2026-09-26
   Location: Brugg Road Bike
   Start Coordinates: 47.485001, 8.207000
   Time Window: startTimestamp=1790419085 | endTimestamp=1790423429
   Duration: 1:10:16 | Distance: 28.50 km
   Average Speed: 24.3 km/h | Calories: 748 kcal
   LabelId: 480613187119514001 | SportType: 200

2. Indoor Cycling — 2025-11-22
   Duration: 1:00:00 | Distance: 30.00 km
   LabelId: 473474028053496010 | SportType: 201")

(deftest parse-records
  (let [[a b :as rs] (c/parse-records records-text)]
    (is (= 2 (count rs)))
    (is (= {:id 480613187119514001 :label_id "480613187119514001" :sport_type 200
            :date "2026-09-26" :start_ts 1790419085 :name "Brugg Road Bike"}
           a))
    (is (= [473474028053496010 201 "2025-11-22" nil nil]
           ((juxt :id :sport_type :date :start_ts :name) b))))
  (testing "no rides is an empty list, an unreadable answer an error"
    (is (= [] (c/parse-records "No sport records found from 2026-10-01 to 2026-11-03.")))
    (is (thrown? clojure.lang.ExceptionInfo (c/parse-records "Something else entirely")))))

(deftest newest-first
  (is (= [3 2 4 1]
         (map :id (c/newest-first [{:id 1 :date "2025-03-05" :start_ts 100}
                                   {:id 2 :date "2026-09-26" :start_ts 300}
                                   {:id 3 :date "2026-09-26" :start_ts 400}
                                   {:id 4 :date "2025-11-22" :start_ts nil}])))))

(deftest fit-url-only-from-coros
  (is (= "https://s3eu.coros.com/fit/1/2.fit"
         (c/fit-url "Activity FIT file download URL(s):\n1. 2.fit\n   https://s3eu.coros.com/fit/1/2.fit")))
  (is (nil? (c/fit-url "https://example.com/2.fit")))
  (is (nil? (c/fit-url "http://s3eu.coros.com/fit/1/2.fit")))
  (is (nil? (c/fit-url "https://coros.com.example.com/2.fit"))))

(deftest read-only-allowlist
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Refusing"
                        (c/call nil "createScheduledWorkout" {}))))

(deftest write-allowlist
  (let [called (atom [])]
    (with-redefs [mcp/call-tool (fn [_ tool _] (swap! called conj tool) {})]
      (doseq [tool (into ["deleteScheduledWorkout" "createTrainingPlan" "saveWeight" "uploadActivityFile" "" nil]
                         c/read-tools)]
        (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Refusing" (c/call-write :client tool {})) tool))
      (is (empty? @called) "none of them reached Coros")
      (run! #(c/call-write :client % {}) ["createScheduledWorkout" "updateScheduledWorkout" "uploadRouteFile"])
      (is (= c/write-tools (set @called)) "a workout to the schedule and a route are all that is written"))))

(deftest error-kinds
  (is (= :rate-limit (c/error-kind "Daily FIT file download limit reached")))
  (is (= :auth (c/error-kind "MCP server answered HTTP 401")))
  (is (= :coros (c/error-kind "something odd"))))

(def t0 1159353485) ; FIT seconds: 2026-09-26T10:38:05Z

(deftest activity-row-from-fit
  (let [msgs {"session"  [{"start_time" t0 "total_distance" 28503.15 "total_elapsed_time" 4344.09
                           "total_timer_time" 4215.95 "total_ascent" 209 "total_calories" 748
                           "avg_heart_rate" 143 "max_heart_rate" 171}]
              "activity" [{"timestamp" (+ t0 4344) "local_timestamp" (+ t0 4344 7200)}]}
        row  (c/activity-row {:id 42 :sport_type 200 :name "Brugg Road Bike"} msgs)]
    (is (= {:id 42 :sport "road_biking" :name "Brugg Road Bike"
            :start_time_gmt "2026-09-26T10:38:05" :start_time_local "2026-09-26T12:38:05" :date "2026-09-26"
            :distance_m 28503.15 :duration_s 4344.09 :moving_s 4215.95 :elev_gain_m 209
            :avg_hr 143 :max_hr 171 :calories 748}
           (select-keys row [:id :sport :name :start_time_gmt :start_time_local :date :distance_m
                             :duration_s :moving_s :elev_gain_m :avg_hr :max_hr :calories])))
    (is (= "coros" (get-in row [:raw :source]))))
  (testing "a bike sport family, and a name when Coros has no location"
    (is (= "Indoor cycling" (:name (c/activity-row {:id 1 :sport_type 201} {"session" [{"start_time" t0}]}))))
    (is (= "other" (c/sport-name 12345)))))

(deftest records->stream
  (let [s (fit/records->stream [{"timestamp" (+ t0 1) "power" 0 "heart_rate" 120 "speed" 6.0
                               "position_lat" 566500000 "position_long" 97900000}
                              {"timestamp" t0 "power" 0 "heart_rate" 118 "speed" 5.0}
                              {"timestamp" (+ t0 2) "power" 0 "cadence" 0 "speed" 6.5}]
                               {:zero-means-none #{:power :cadence}})]
    (testing "sorted by time, t from the start"
      (is (= [0 1 2] (:t s)))
      (is (= [118 120 nil] (:hr s)))
      (is (= [5.0 6.0 6.5] (:speed s))))
    (testing "all-zero power and cadence mean no sensor"
      (is (not (contains? s :power)))
      (is (not (contains? s :cadence))))
    (testing "positions in degrees"
      (is (< 47.48 (second (:lat s)) 47.49))))
  (is (nil? (fit/records->stream []))))

(deftest fit-epoch
  (is (= 1790419085 (fit/unix-seconds t0))))

;; ---------------------------------------------------------------------------
;; MCP over HTTP, OAuth

(deftest sse-messages
  (is (= [{"jsonrpc" "2.0" "id" 1 "result" {"ok" true}}]
         (mcp/sse-messages (str "event: message\n"
                                "data: {\"jsonrpc\":\"2.0\",\"id\":1,\n"
                                "data: \"result\":{\"ok\":true}}\n\n"))))
  (is (= 2 (count (mcp/sse-messages "data: {\"id\":1}\r\n\r\ndata: {\"id\":2}\r\n\r\n")))))

(deftest http-status-kinds
  (is (= :auth (mcp/http-status-kind 401)))
  (is (= :rate-limit (mcp/http-status-kind 429)))
  (is (= :server-error (mcp/http-status-kind 502))))

(deftest pkce
  ;; RFC 7636, appendix B
  (is (= "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
         (auth/code-challenge "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))))

(deftest oauth-urls
  (is (= "https://mcp.coros.com/.well-known/oauth-protected-resource/mcp"
         (auth/well-known-url "https://mcp.coros.com/mcp")))
  (let [u (auth/authorize-url {:authorization_endpoint "https://a.example/oauth2/authorize"
                               :resource "https://r.example/mcp"}
                              {:client-id "abc" :redirect-uri "http://127.0.0.1:8081/api/coros/callback"
                               :state "s1" :verifier "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"})]
    (is (re-find #"^https://a\.example/oauth2/authorize\?response_type=code&client_id=abc&" u))
    (is (re-find #"redirect_uri=http%3A%2F%2F127\.0\.0\.1%3A8081%2Fapi%2Fcoros%2Fcallback" u))
    (is (re-find #"scope=openid\+mcp\.tools\+offline_access" u))
    (is (re-find #"code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256" u))))

(deftest token-expiry
  (let [now (Instant/parse "2026-11-03T12:00:00Z")]
    (is (auth/expiring? nil now))
    (is (auth/expiring? "2026-11-03T12:00:30Z" now))
    (is (not (auth/expiring? "2026-11-03T13:00:00Z" now)))))

(deftest connected-from-token-file
  (let [f (java.io.File/createTempFile "coros" ".json")]
    (.delete f)
    (binding [auth/*token-file* (str f)]
      (is (not (auth/connected?)))
      (spit f "{\"refresh_token\":\"r\",\"connected_at\":\"2026-11-03T12:00:00Z\"}")
      (is (auth/connected?))
      (is (= "2026-11-03T12:00:00Z" (:connected_at (auth/status))))
      (auth/disconnect!)
      (is (not (.exists f))))))

;; ---------------------------------------------------------------------------
;; Sync

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-test" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(def pressed-laps [{:start 0 :sec 300.0 :m 1000.0} {:start 300 :sec 700.0 :m 3000.0}])

(defn- fake-source [summaries fetched fail-on]
  (reify source/ActivitySource
    (list-activities [_ _ _] summaries)
    (fetch-full-activity [_ {:keys [id date time]}]
      (when (= id fail-on) (throw (ex-info "Daily FIT file limit reached" {:kind :rate-limit})))
      (swap! fetched conj id)
      (let [time (or time "10:00:00")]
        {:activity {:id id :date date :start_time_local (str date "T" time) :start_time_gmt (str date "T" time)
                    :sport "road_biking" :name "Ride" :moving_s 3600.0 :duration_s 3700.0 :raw {:source "coros"}}
         :stream   {:t [0 1 2] :hr [120 121 122]}
         :laps     {:laps pressed-laps :raw [{"total_distance" 1000.0}]}}))))

(defn- ids [ds] (map :id (db/query ds ["SELECT id FROM activities ORDER BY id"])))

(def big 470392722419646469) ; a real Coros id: too big for JavaScript

(deftest local-ids
  (is (= (+ sources/local-id-base 1790419085) (sources/local-id "2026-09-26T10:38:05")))
  (is (< (sources/local-id "2099-12-31T23:59:59") 9007199254740991) "the browser can still count it"))

(deftest activities-only-sync
  (let [ds      (temp-ds)
        fetched (atom [])
        rides   [{:id (+ big 1) :date "2026-10-01"} {:id (+ big 2) :date "2026-10-02"}]
        id1     (sources/local-id "2026-10-01T10:00:00")
        id2     (sources/local-id "2026-10-02T10:00:00")
        id3     (sources/local-id "2026-10-03T10:00:00")]
    (testing "new rides are stored under a browser-safe id, with their stream, and scored"
      (is (= [id1 id2]
             (sources/activities-only! (fake-source rides fetched nil) ds "coros" :coros_synced_through "2026-01-01")))
      (is (= [id1 id2] (ids ds)))
      (is (= [120 121 122] (:hr (db/load-stream ds id2))))
      (is (some? (first (db/query ds ["SELECT * FROM activity_metrics WHERE activity_id = ?" id2]))))
      (is (= pressed-laps (db/load-laps ds id2)))
      (is (some? (db/get-state ds :coros_synced_through))))
    (testing "rides already stored aren't fetched again"
      (reset! fetched [])
      (is (= [id3] (sources/activities-only! (fake-source (conj rides {:id (+ big 3) :date "2026-10-03"}) fetched nil)
                                          ds "coros" :coros_synced_through "2026-01-01")))
      (is (= [(+ big 3)] @fetched)))
    (testing "a failure halfway keeps what came before and doesn't move the sync date"
      (db/set-state! ds :coros_synced_through "2026-10-01")
      (is (thrown? clojure.lang.ExceptionInfo
                   (sources/activities-only! (fake-source (into rides
                                                             [{:id (+ big 4) :date "2026-10-04"}
                                                              {:id (+ big 5) :date "2026-10-05"}])
                                                       fetched (+ big 5))
                                          ds "coros" :coros_synced_through "2026-01-01")))
      (is (= 4 (count (ids ds))))
      (is (= "2026-10-01" (db/get-state ds :coros_synced_through))))
    (testing "the failure says how many new rides are still missing"
      (let [e (try
                (sources/activities-only! (fake-source [{:id (+ big 5) :date "2026-10-05"}
                                                     {:id (+ big 6) :date "2026-10-06"}]
                                                    fetched (+ big 5))
                                       ds "coros" :coros_synced_through "2026-01-01")
                (catch clojure.lang.ExceptionInfo e e))]
        (is (= {:kind :rate-limit :remaining 2} (ex-data e)))))))

(def garmin-copy
  {:id 19429741372 :date "2025-03-05" :start_time_local "2025-03-05T11:09:09" :start_time_gmt "2025-03-05T10:09:09"
   :sport "road_biking" :name "Renens Road Cycling" :moving_s 4163.0 :duration_s 4200.0 :avg_hr 136.0 :raw {}})

(deftest same-ride-counts-once
  (testing "a Coros ride that Garmin also has: the Garmin entry stays and gets the per-second data"
    (let [ds (temp-ds) fetched (atom [])]
      (db/upsert-activities! ds [garmin-copy])
      (db/save-stream! ds (:id garmin-copy) nil "no FIT file")
      (is (= [(:id garmin-copy)]
             (sources/activities-only! (fake-source [{:id big :date "2025-03-05" :time "10:10:30"}] fetched nil)
                                    ds "coros" :coros_synced_through "2025-01-01")))
      (is (= [(:id garmin-copy)] (ids ds)))
      (is (= [120 121 122] (:hr (db/load-stream ds (:id garmin-copy)))))
      (testing "and isn't downloaded again"
        (reset! fetched [])
        (sources/activities-only! (fake-source [{:id big :date "2025-03-05" :time "10:10:30"}] fetched nil)
                               ds "coros" :coros_synced_through "2025-01-01")
        (is (= [] @fetched)))
      (testing "and counts once for the gear"
        (db/upsert-activities! ds [(assoc garmin-copy :distance_m 60000.0)])
        (gear-data/add! ds {:kind "bike" :name "Red" :use "road" :from "2025-01-01"})
        (gear-data/add! ds {:kind "other" :name "Helmet" :use "bike" :from "2025-01-01"})
        (is (= [60.0 60.0] (map :km (:gear (gear-data/overview ds "2025-03-06"))))))))
  (testing "a Garmin activity that is a ride already stored from Coros isn't stored again"
    (let [ds (temp-ds)]
      (sources/activities-only! (fake-source [{:id big :date "2025-03-05" :time "10:10:30"}] (atom []) nil)
                             ds "coros" :coros_synced_through "2025-01-01")
      (is (sources/garmin-duplicate? ds garmin-copy))
      (is (not (sources/garmin-duplicate? ds (assoc garmin-copy :start_time_gmt "2025-03-05T16:00:00")))))))

(deftest laps-of-a-ride-on-both
  (let [asked (atom 0)
        sync! (fn [garmins-laps stream & [{:keys [time answer]}]]
                (let [ds (temp-ds) gid (:id garmin-copy)]
                  (db/upsert-activities! ds [garmin-copy])
                  (db/save-stream! ds gid stream nil)
                  (when garmins-laps (db/save-laps! ds gid {:laps garmins-laps :raw {}}))
                  (sources/activities-only! (fake-source [{:id big :date "2025-03-05" :time (or time "10:10:30")}]
                                                         (atom []) nil)
                                            ds "coros" :coros_synced_through "2025-01-01")
                  (when answer
                    (dotimes [_ 2]
                      (sync/sync-laps! (reify source/LapSource
                                         (fetch-laps [_ _] (swap! asked inc) {:laps answer :raw {}})) ds)))
                  (db/load-laps ds gid)))

        ;; the ride began at 10:09:09 on Garmin and at 10:10:30 on COROS
        shifted (mapv #(update % :start + 81) pressed-laps)]
    (testing "Garmin has none of its own: COROS's, counted from the start of the recording that is kept"
      (is (= shifted (sync! nil {:t [0 1]})))
      (is (= shifted (sync! [] {:t [0 1]})))
      (is (= shifted (sync! [{:start 0 :sec 9.0 :m 5000.0} {:start 9 :sec 9.0 :m 5000.0}] {:t [0 1]})) "automatic ones")
      (is (= pressed-laps (sync! nil nil)) "COROS's recording is the one kept"))
    (testing "automatic ones aren't worth it"
      (with-redefs [pressed-laps [{:start 0 :sec 300.0 :m 5000.0} {:start 300 :sec 301.0 :m 5000.0}]]
        (is (nil? (sync! nil {:t [0 1]})))))
    (testing "Garmin's own stay"
      (let [own [{:start 0 :sec 60.0 :m 500.0} {:start 60 :sec 600.0 :m 4000.0}]]
        (is (= own (sync! own {:t [0 1]})))
        (testing "also when Garmin is asked only afterwards, once"
          (is (= own (sync! nil {:t [0 1]} {:answer own})))
          (is (= 1 @asked)))))
    (testing "Garmin, asked afterwards, has only automatic ones: COROS's stay, and it isn't asked again"
      (reset! asked 0)
      (is (= shifted (sync! nil {:t [0 1]} {:answer []})))
      (is (= 1 @asked)))
    (testing "COROS began 9 s before Garmin's recording: that much of the first lap isn't on it"
      (is (= [{:start 0 :sec 300.0 :span 291.0 :m 1000.0} {:start 291 :sec 700.0 :m 3000.0}]
             (sync! nil {:t [0 1]} {:time "10:09:00"}))))))

(deftest relinking-keeps-the-athletes-choice-of-gear
  (let [ds   (temp-ds)
        gear (fn [] [(db/query ds ["SELECT * FROM activity_gear"])
                     (db/query ds ["SELECT * FROM activity_things ORDER BY gear_id"])])
        gid  (:id garmin-copy)
        run! (fn [old-by-hand new-by-hand]
               (doseq [t ["activity_gear" "activity_things"]] (jdbc/execute! ds [(str "DELETE FROM " t)]))
               (db/upsert-activities! ds [garmin-copy
                                          {:id big :date "2025-03-05" :start_time_local "2025-03-05T10:09:09"
                                           :start_time_gmt "2025-03-05T10:09:09" :sport "road_biking" :name "Road Bike"
                                           :raw {:source "coros"}}])
               (doseq [[id gear-id by-hand] [[gid 1 new-by-hand] [big 2 old-by-hand]]]
                 (jdbc/execute! ds ["INSERT INTO activity_gear (activity_id, gear_id, by_hand) VALUES (?, ?, ?)"
                                    id gear-id by-hand]))
               ;; 3: a no on the old one; 4: a no on the new one
               (doseq [[id gear-id used] [[gid 3 1] [big 3 0] [gid 4 0] [big 4 1]]]
                 (jdbc/execute! ds ["INSERT INTO activity_things (activity_id, gear_id, used) VALUES (?, ?, ?)"
                                    id gear-id used]))
               (sources/relink-stored! ds)
               (gear))
        nos  [{:activity_id gid :gear_id 3 :used 0} {:activity_id gid :gear_id 4 :used 0}]]
    (is (= [[{:activity_id gid :gear_id 2 :by_hand 1}] nos] (run! 1 0)) "the choice wins over the default")
    (is (= [[{:activity_id gid :gear_id 1 :by_hand 1}] nos] (run! 1 1)) "two choices: Garmin's entry keeps its own")
    (is (= [[{:activity_id gid :gear_id 1 :by_hand 0}] nos] (run! 0 0)))))

(deftest relink-rides-stored-under-coros-ids
  (let [ds    (temp-ds)
        coros (fn [id start] {:id id :date (subs start 0 10) :start_time_local start :start_time_gmt start
                              :sport "road_biking" :name "Road Bike" :raw {:source "coros"}})]
    (db/upsert-activities! ds [garmin-copy
                               (coros big "2025-03-05T10:09:09")
                               (coros (inc big) "2025-06-14T17:12:24")])
    (db/save-stream! ds (:id garmin-copy) nil "no FIT file")
    (db/save-stream! ds big {:t [0 1] :hr [130 131]} nil)
    (db/save-stream! ds (inc big) {:t [0 1] :hr [140 141]} nil)
    (analysis/save-feedback! ds (inc big) {:rpe 6})
    (jdbc/execute! ds ["INSERT INTO activity_gear (activity_id, gear_id, by_hand) VALUES (?, 7, 1)" (inc big)])
    (jdbc/execute! ds ["INSERT INTO activity_things (activity_id, gear_id) VALUES (?, 8)" (inc big)])
    (doseq [[id w] [[big 3] [(inc big) nil]]]
      (jdbc/execute! ds ["INSERT INTO activity_plan (activity_id, workout_id) VALUES (?, ?)" id w]))
    (let [new-id (sources/local-id "2025-06-14T17:12:24")]
      (is (= #{(:id garmin-copy) new-id} (set (sources/relink-stored! ds))))
      (is (= [(:id garmin-copy) new-id] (ids ds)) "the double is gone, the other renumbered")
      (is (= [130 131] (:hr (db/load-stream ds (:id garmin-copy)))))
      (is (= [140 141] (:hr (db/load-stream ds new-id))))
      (is (= {(:id garmin-copy) 3 new-id nil}
             (into {} (map (juxt :activity_id :workout_id)) (db/query ds ["SELECT * FROM activity_plan"])))
          "what the athlete said they were moves along")
      (is (= 6 (:rpe (first (db/query ds ["SELECT rpe FROM activity_feedback WHERE activity_id = ?" new-id])))))
      (is (= [{:activity_id new-id :gear_id 7 :by_hand 1}] (db/query ds ["SELECT * FROM activity_gear"])))
      (is (= [{:activity_id new-id :gear_id 8 :used 1}] (db/query ds ["SELECT * FROM activity_things"])))
      (is (empty? (db/query ds ["SELECT * FROM activity_streams WHERE activity_id > ?" 9007199254740991])))
      (is (= 2 (count (db/query ds ["SELECT * FROM source_activities WHERE source = 'coros'"])))))))
