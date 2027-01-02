(ns coach.api-test
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.api :as api]
            [coach.api.jobs :as jobs]
            [coach.athlete :as athlete]
            [coach.auth :as auth]
            [coach.backup :as backup]
            [coach.claude :as claude]
            [coach.coros-auth :as coros-auth]
            [coach.costs :as costs]
            [coach.db :as db]
            [coach.gear-data :as gear-data]
            [coach.models :as models]
            [coach.paths :as paths]
            [coach.plan]
            [coach.season :as season]
            [coach.sync.sources :as sources]
            [coach.token :as token]
            [coach.year-review :as year-review]))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-api" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- get-json [app uri & [qs]]
  (let [r (app {:request-method :get :uri uri :query-string qs})]
    [(:status r) (json/read-str (:body r) :key-fn keyword)]))

(deftest api-test
  (let [ds  (temp-ds)
        app (api/app ds)]
    (auth/record-login! ds "2026-10-29")
    (db/upsert-activities! ds [{:id 1 :date "2026-10-13" :start_time_local "2026-10-13T05:01:57"
                                :sport "running" :name "Run" :moving_s 1800 :raw {}}])
    (db/upsert-metrics! ds [{:activity_id 1 :tss 50.0 :tss_method "rTSS" :peaks {:hr {:5 180}}}])
    (let [[s body] (get-json app "/api/activities")]
      (is (= 200 s))
      (is (= [1] (map :id body)))
      (is (= 50.0 (:tss (first body))))
      (is (= {:hr {:5 180}} (:peaks (first body)))))
    (is (= "running" (:sport (second (get-json app "/api/activities/1")))))
    (is (= 404 (first (get-json app "/api/activities/2"))))
    (is (= [] (second (get-json app "/api/activities" "sport=cycling"))))
    (let [[_ load] (get-json app "/api/load" "from=2026-10-13&to=2026-10-14")]
      (is (= ["2026-10-13" "2026-10-14"] (map :date load)))
      (is (= 50.0 (:tss (first load)))))
    (with-redefs [auth/connected? (constantly true)] ; a token file, wherever the tests run
      (is (= "2027-04-27" (:expires_on (second (get-json app "/api/auth")))) "180 days from login"))
    (testing "the day page: any date, with that day's activities"
      (db/upsert-wellness! ds [{:date "2026-10-13" :rhr 52 :sleep_score 75 :raw {}}])
      (let [[s d] (get-json app "/api/day/2026-10-13")]
        (is (= 200 s))
        (is (= "2026-10-13" (:date d)))
        (is (= 52 (get-in d [:wellness :rhr])))
        (is (= [1] (map :id (:activities d))))
        (is (not (contains? d :readiness_check)) "suggestions only for today"))
      (is (= 400 (first (get-json app "/api/day/yesterday")))))
    (is (= 404 (first (get-json app "/api/nope"))))))

(deftest delete-activity-test
  (with-redefs [jobs/peaks-soon! (constantly nil) jobs/looking-back-soon! (constantly nil)]
    (let [ds     (temp-ds)
          app    (api/app ds)
          status (fn [method uri & [headers]]
                   (:status (app {:request-method method :uri uri :headers (or headers {})})))
          listed #(map :id (second (get-json app %)))]
      (db/upsert-activities! ds [{:id 1 :date "2026-10-13" :sport "running" :name "Run" :raw {}}])
      (is (= 403 (status :delete "/api/activities/1" {"sec-fetch-site" "cross-site"})))
      (is (= [404 404 404] [(status :delete "/api/activities/2") (status :delete "/api/activities/x")
                            (status :post "/api/deleted-activities/1/restore")]))
      (is (= [1] (listed "/api/activities")))
      (testing "another athlete's activity with the same id stays"
        (let [other (temp-ds)]
          (db/upsert-activities! other [{:id 1 :date "2026-10-13" :sport "running" :name "Theirs" :raw {}}])
          (is (= 200 (status :delete "/api/activities/1")))
          (is (= [1] (map :id (second (get-json (api/app other) "/api/activities")))))
          (is (= [] (second (get-json (api/app other) "/api/deleted-activities"))))))
      (is (= [[] [1]] [(listed "/api/activities") (listed "/api/deleted-activities")]))
      (is (= 404 (first (get-json app "/api/activities/1"))))
      (is (= 200 (status :post "/api/deleted-activities/1/restore")))
      (testing "with the default shoes, when they became that while it was away"
        (let [today (season/today)]
          (db/upsert-activities! ds [{:id 2 :date today :start_time_local (str today "T08:00:00") :sport "running"
                                      :name "Run" :raw {}}])
          (status :delete "/api/activities/2")
          (gear-data/add! ds {:kind "shoes" :name "Blue" :use "road" :from today :default true})
          (status :post "/api/deleted-activities/2/restore")
          (is (= 1 (:gear_id (second (get-json app "/api/activities/2")))))
          (status :delete "/api/activities/2")))
      (is (= [[1] [2]] [(listed "/api/activities") (listed "/api/deleted-activities")])))))

(deftest year-test
  (let [ds  (temp-ds)
        app (api/app ds)]
    (db/upsert-activities! ds [{:id 1 :date "2026-10-13" :start_time_local "2026-10-13T05:01:57"
                                :sport "running" :name "Run" :duration_s 1800 :raw {}}])
    (testing "a year without data answers, with no sections"
      (is (= [200 {:year 2020 :from "2020-01-01" :to "2020-12-31" :in_progress false :years [2026]}]
             (get-json app "/api/year/2020"))))
    (is (= [400 {:error "Not a year: soon"}] (get-json app "/api/year/soon")))
    (is (= [200 {}] (get-json app "/api/year/2020/tracks")))
    (is (= [400 {:error "Not a year: soon"}] (get-json app "/api/year/soon/tracks")))))

(deftest animation-test
  (let [ds  (temp-ds)
        app (api/app ds)]
    (is (= [200 {}] (get-json app "/api/animation" "from=2020-01-01&to=2020-12-31") (get-json app "/api/animation")))
    (is (= [400 {:error "Not a date: soon"}] (get-json app "/api/animation" "from=soon&to=2020-12-31")))
    (is (= [400 {:error "Not a date: 2025-02-29"}] (get-json app "/api/animation" "from=2025-02-29&to=2025-12-31"))
        "no such day")
    (is (= [400 {:error "The first date is after the last."}]
           (get-json app "/api/animation" "from=2021-01-01&to=2020-12-31")))
    (db/upsert-activities! ds [{:id 1 :date "2020-03-01" :start_time_local "2020-03-01T07:00:00" :sport "running"
                                :duration_s 1800 :raw {}}])
    (is (= ["2020-03-01" "2020-12-31"] ((juxt :from :to) (second (get-json app "/api/animation" "to=2020-12-31"))))
        "without a first date it begins with the first activity")
    (is (= (season/today) (:to (second (get-json app "/api/animation" "to=9999-12-31")))) "nothing after today")
    (testing "the routes on the map: the same time frames, coordinates only here"
      (is (= [200 {}] (get-json app "/api/animation/places")) "an activity, but no track")
      (is (= [400 {:error "The first date is after the last."}]
             (get-json app "/api/animation/places" "from=2021-01-01&to=2020-12-31")))
      (db/upsert-metrics! ds [{:activity_id 1 :track ["_p~iF~ps|U_ulLnnqC"]}])
      (is (= ["2020-03-01" [[38.5 -120.2]]]
             ((juxt :from #(map :start (:places %))) (second (get-json app "/api/animation/places"))))
          "Google's own example of an encoded line"))))

(defn- send-json [app method uri body]
  (let [r (app {:request-method method :uri uri
                :body (java.io.ByteArrayInputStream. (.getBytes (json/write-str body) "UTF-8"))})]
    [(:status r) (json/read-str (:body r) :key-fn keyword)]))

(deftest year-review-test
  (let [ds      (temp-ds)
        app     (api/app ds)
        review  #(:review (second (get-json app "/api/year/2026")))
        written (promise)]
    (db/upsert-activities! ds [{:id 1 :date "2026-10-13" :start_time_local "2026-10-13T05:01:57"
                                :sport "running" :name "Run" :duration_s 1800 :raw {}}])
    (with-redefs [claude/api-key? (constantly false)]
      (is (nil? (review)) "no card without Claude"))
    (with-redefs [claude/api-key?    (constantly true)
                  claude/api-key     (constantly "sk-test")
                  year-review/write! (fn [_ year _ _] (deliver written year))]
      (is (= {:status "none"} (review)))
      (is (= [400 {:error "No activities in 2020."}] (send-json app :post "/api/year/2020/review" {})))
      (is (= [200 {:review {:status "pending" :error nil}}] (send-json app :post "/api/year/2026/review" {})))
      (is (= 2026 (deref written 5000 :never)))
      (is (= "pending" (:status (review)))))
    (with-redefs [claude/api-key? (constantly false)]
      (is (some? (review)) "a stored one stays without Claude"))))

(deftest plan-flow-test
  ;; the week of 2026-11-02, seen from the day before it starts: nothing missed yet
  (with-redefs [coach.plan/today (constantly "2026-11-01")]
  (let [ds  (temp-ds)
        app (api/app ds)
        pid (coach.plan/create-proposal! ds "2026-11-02" "test")]
    (coach.plan/finish-proposal!
     ds pid {:context {} :warnings ["w"] :usage {}
             :response {:summary "s" :targets {:run_min 180 :longest_run "60 min" :quality "strides"}
                        :warnings []
                        :workouts [{:date "2026-11-02" :slot "AM" :session_id "EASY" :title "Easy" :duration_min 45
                                    :distance_km 7 :intensity "E" :description "d" :reason "r"}
                                   {:date "2026-11-03" :slot "PM" :session_id "GYM_UPPER" :title "Upper"
                                    :duration_min 50
                                    :distance_km 0 :intensity "-" :description "d" :reason "r"}]}})
    (let [[_ p] (get-json app (str "/api/plan/proposals/" pid))]
      (is (= "open" (:status p)))
      (is (= ["pending" "pending"] (map :decision (:items p)))))
    (testing "accept one with an edit, reject the other"
      (send-json app :post (str "/api/plan/proposals/" pid "/items/0") {:decision "accepted" :edits {:duration_min 40}})
      (let [[_ p] (send-json app :post (str "/api/plan/proposals/" pid "/items/1") {:decision "rejected"})]
        (is (= ["edited" "rejected"] (map :decision (:items p))))))
    (let [[_ plan] (get-json app "/api/plan" "from=2026-11-02&to=2026-11-08")]
      (is (= [["EASY" 40 "planned"]] (map (juxt :session_id :duration_min :status) (:workouts plan))))
      (is (= "2026-11-02" (:monday (first (:weeks plan)))))
      (is (nil? (:week (first (:weeks plan))))) ; no season plan
      (let [sid (coach.plan/create-season-plan! ds "2026-12-20" "2026-11-02" "test")]
        (coach.plan/finish-season-plan! ds sid {:response {:summary "s" :warnings []
                                                            :weeks [{:monday "2026-11-02" :phase "Base" :tss 100
                                                                     :cutback false :focus "f"}]}})
        (is (= [1 "Base"]
               ((juxt :week
                      :phase) (first (:weeks (second (get-json app "/api/plan" "from=2026-11-02&to=2026-11-08")))))))))
    (testing "a block without a race: the offer of the next one in its last three weeks"
      (let [m     (season/monday (season/today))
            shown (fn [weeks-ago]
                    (let [start (season/add-days m (* -7 weeks-ago))
                          sid   (coach.plan/create-season-plan! ds nil start "test")]
                      (coach.plan/finish-season-plan!
                       ds sid {:response {:summary "s" :warnings []
                                          :weeks (vec (for [i (range 12)]
                                                        {:monday (season/add-days start (* 7 i)) :phase "Base" :tss 100
                                                         :cutback false :focus "f"}))}})
                      (let [[_ plan]   (get-json app "/api/plan")
                            [_ season] (get-json app "/api/plan/season")]
                        [(:block_ending plan) (:block_ending season) (:ongoing season)])))]
        (with-redefs [athlete/race (constantly {:date nil :ongoing true})]
          (is (= [false false true] (shown 8)))
          (is (= [true true true] (shown 9)))
          (is (nil? (:race_date (second (get-json app "/api/forecast"))))))))
    (testing "a run on that day marks the planned run done"
      (db/upsert-activities! ds [{:id 9 :date "2026-11-02" :start_time_local "2026-11-02T06:00:00"
                                  :sport "running" :name "Run" :raw {}}])
      (is (= ["done"]
             (map :status (:workouts (second (get-json app "/api/plan" "from=2026-11-02&to=2026-11-08"))))))))))

(deftest token-guard-test
  (let [dir (.toFile (java.nio.file.Files/createTempDirectory
                      "coach-tok" (make-array java.nio.file.attribute.FileAttribute 0)))]
    (binding [token/*token-file* (str dir "/coach/dashboard-token")]
      (token/reset-cache!)
      (let [ds   (temp-ds)
            app  (api/app ds)
            send (fn [uri headers & [qs]]
                   (app {:request-method :get :uri uri :headers headers :query-string qs}))]
        (testing "the token is handed only to a same-origin fetch from the page"
          (let [r (send "/api/token" {"host" "127.0.0.1:8080" "sec-fetch-site" "same-origin"})]
            (is (= 200 (:status r)))
            (is (= (token/ensure!) (:token (json/read-str (:body r) :key-fn keyword)))))
          (is (= 403 (:status (send "/api/token" {"host" "127.0.0.1:8080"})))
              "a header-less local client (curl) can't read the token"))
        (testing "the backup download needs the token"
          (is (= 403 (:status (send "/api/backup/download" {"host" "127.0.0.1:8080"})))
              "no token: refused before any backup is made")
          (with-redefs [backup/create! (fn [_] {:name "b.zip" :path (str dir "/b.zip")})]
            (spit (str dir "/b.zip") "zip")
            (let [r (send "/api/backup/download"
                          {"host" "127.0.0.1:8080"} (str "token=" (token/ensure!)))]
              (is (= 200 (:status r)))
              (is (= "application/zip" (get-in r [:headers "Content-Type"]))))
            (is (= 403 (:status (send "/api/backup/download"
                                      {"host" "127.0.0.1:8080"} "token=wrong")))))))
      (token/reset-cache!))))

(deftest parse-hosts-test
  (is (= #{"a.ts.net" "b"} (paths/parse-hosts " A.ts.net, b ,")))
  (is (= #{"a.ts.net"} (paths/parse-hosts ["a.ts.net" ""])))
  (is (= #{} (paths/parse-hosts nil))))

(deftest coros-sync-test
  (let [ds  (temp-ds)
        run (fn [] (#'jobs/run-coros-sync! ds))]
    (testing "without a Coros login nothing starts"
      (with-redefs [coros-auth/connected? (constantly false)]
        (reset! jobs/sync-state {:running false})
        (is (not (:running (run))))))
    (testing "a running sync isn't joined by another"
      (with-redefs [coros-auth/connected? (constantly true)]
        (reset! jobs/sync-state {:running true :job "sync"})
        (is (= "sync" (:job (run))))))
    (testing "without a Garmin login, the regular sync syncs Coros alone"
      (let [started (atom nil)]
        (with-redefs [auth/connected?       (constantly false)
                      coros-auth/connected? (constantly true)
                      jobs/run-coros-sync!   (fn [_] (reset! started :coros) {})]
          (#'jobs/run-sync! ds)
          (is (= :coros @started)))))
    (reset! jobs/sync-state {:running false})))

(deftest revalidate-test
  (let [app (api/app (temp-ds))]
    (testing "the page is checked with the server on every load, the API isn't marked"
      (is (= "no-cache" (get-in (app {:request-method :get :uri "/"}) [:headers "Cache-Control"])))
      (is (nil? (get-in (app {:request-method :get :uri "/api/nothing-here"}) [:headers "Cache-Control"]))))
    (testing "the script's address carries the version, so an update fetches the new one"
      (is (re-find #"/js/main\.js\?v=" (:body (app {:request-method :get :uri "/"})))))))

(deftest coros-daily-limit-test
  (let [ds    (temp-ds)
        calls (atom 0)
        run   (fn [& [opts]] (#'jobs/run-coros! ds opts))]
    (binding [*out* (java.io.StringWriter.)]
      (with-redefs [sources/coros! (fn [_] (swap! calls inc)
                                  (throw (ex-info "You have reached the daily limit of 50 activity FIT files."
                                                  {:kind :rate-limit :remaining 4})))]
        (testing "a daily-limit refusal says how many rides are missing and pauses until tomorrow"
          (let [r (run)]
            (is (= [false :rate-limit 4] [(:ok r) (:kind r) (:remaining r)]))
            (is (= (str (.plusDays (java.time.LocalDate/now) 1)) (:paused_until r)))))
        (testing "automatic syncs don't ask Coros again until then"
          (is (= "rate-limit" (:kind (run))))
          (is (= 1 @calls)))
        (testing "the Coros card's Sync now does"
          (run {:force true})
          (is (= 2 @calls)))))))

(deftest admin-only-test
  (let [ds  (temp-ds)
        app (api/app ds)]
    (testing "the main athlete"
      (is (= 200 (first (get-json app "/api/costs"))))
      (is (true? (:admin (second (get-json app "/api/sync")))))
      (is (string? (:admin_name (second (get-json app "/api/sync"))))))
    (testing "an extra athlete on a server"
      (with-redefs [paths/instance (constantly "anna")]
        (is (false? (:admin (second (get-json app "/api/sync")))))
        (let [[s body] (get-json app "/api/costs")]
          (is (= 403 s))
          (is (string? (:error body))))
        (is (= 200 (first (get-json app "/api/ai-settings"))) "reading the settings stays open")
        (is (= 200 (first (get-json app "/api/claude/key"))) "the key's status stays open")))))

(deftest activities-limit-test
  (is (= api/activities-default-limit (api/activities-limit {})) "the whole history isn't one answer")
  (is (= api/activities-max-limit (api/activities-limit {"from" "2026-10-01" "to" "2026-10-31"}))
      "a date range is as wide as asked, up to the maximum")
  (is (= 10 (api/activities-limit {"limit" "10"})))
  (is (= 10 (api/activities-limit {"limit" "10" "from" "2026-10-01"})))
  (is (= api/activities-max-limit (api/activities-limit {"limit" "5000"})) "never more than the maximum")
  (is (= api/activities-default-limit (api/activities-limit {"limit" "0"})))
  (is (= api/activities-default-limit (api/activities-limit {"limit" "many"}))))

(deftest check-models-test
  (let [checks (atom 0)]
    (with-redefs [models/check! (fn [_ _] (swap! checks inc) (throw (ex-info "no network" {})))]
      (with-redefs [claude/api-key? (constantly false)] (#'api/check-models!))
      (is (zero? @checks) "without a key nothing is asked")
      (with-redefs [claude/api-key? (constantly true)]
        (is (str/includes? (with-out-str (#'api/check-models!)) "no network") "a failed check only prints"))
      (is (= 1 @checks)))))

(deftest ai-settings-line-test
  (let [app (api/app (temp-ds))]
    (is (= "fable" (->> (second (send-json app :put "/api/ai-settings/week_plan" {:line "fable" :effort "high"}))
                        :tasks (some #(when (= "week_plan" (:id %)) (:line %))))))
    (is (= ["fable" "opus" "sonnet" "haiku"] (map :id (:lines (second (get-json app "/api/ai-settings"))))))
    (is (<= 400 (first (send-json app :put "/api/ai-settings/week_plan" {:line "gpt" :effort "high"}))))))

(deftest claude-credit-test
  (let [app  (api/app (temp-ds))
        file (java.io.File/createTempFile "coach-credit" ".edn")]
    (.delete file)
    (try
      (with-redefs [costs/credit-file (constantly file)]
        (with-redefs [paths/instance (constantly "anna")]
          (is (= 403 (first (send-json app :put "/api/claude/credit" {:on true}))) "only the main athlete switches it")
          (is (nil? (:credit (second (get-json app "/api/ai-settings"))))))
        (is (true? (:on (:credit (second (send-json app :put "/api/claude/credit" {:on true}))))))
        (is (<= 400 (first (send-json app :put "/api/claude/credit" {:on "yes"}))))
        (is (true? (:on (:credit (second (get-json app "/api/ai-settings")))))))
      (finally (.delete file)))))

(deftest strength-test
  (let [app    (api/app (temp-ds))
        send   (fn [method uri body] (second (send-json app method (str "/api/strength" uri) body)))
        page   #(second (get-json app "/api/strength"))]
    (is (nil? (:program (page))))
    (testing "the app's own suggestion needs no Claude and counts only once it is accepted"
      (let [{:keys [proposal program]} (send :post "/proposals" {:equipment "gym" :suggested true})]
        (is (= "proposed" (:status proposal)))
        (is (nil? program))
        (is (= (:id proposal) (:id (:program (send :post (str "/programs/" (:id proposal) "/accept") {})))))
        (is (nil? (:proposal (page))))))
    (let [{:keys [id sessions]} (:program (page))
          squat (first (:A sessions))
          log   {:date (str (java.time.LocalDate/now)) :session "A"
                 :exercises [{:exercise "squat" :plan {:sets 1 :reps 10 :kg 40} :sets [{:reps 10 :kg 40 :left 2}]}]}]
      (testing "an edit and a log answer with the page as it then is"
        (is (= [5] (->> {:sessions (assoc sessions :A [(assoc squat :sets 5)])}
                        (send :put (str "/programs/" id)) :program :sessions :A (map :sets))))
        (is (= [["log-one-1" "A"]] (map (juxt :id :session) (:logs (send :put "/logs/log-one-1" log)))))
        (is (= [["squat"] 200] (let [[status body] (get-json app (str "/api/strength/day/" (:date log)))]
                            [(map :exercise (:A body)) status])) "what a day asked for")
        (is (<= 400 (first (get-json app "/api/strength/day/yesterday")) 499))
        (is (= 1 (count (:logs (send :put "/logs/log-one-1" log)))) "sent twice after a lost answer, it is one log")
        (is (empty? (:logs (send :delete "/logs/log-one-1" nil)))))
      (testing "what makes no sense is refused with a sentence, and nothing changes"
        (let [[status body] (send-json app :put (str "/api/strength/programs/" id) {:sessions {:A [] :B []}})]
          (is (<= 400 status 499))
          (is (string? (:error body))))
        (is (= 1 (count (get-in (page) [:program :sessions :A])))))
      (is (nil? (:program (send :delete (str "/programs/" id) nil)))))))

(deftest guided-setup-test
  (let [ds   (temp-ds)
        app  (api/app ds)
        runs (atom 0)
        put  #(send-json app :put "/api/setup" %)]
    (with-redefs [auth/connected?     (constantly false)
                  claude/api-key?     (constantly false)
                  jobs/run-history!   (fn [_] (swap! runs inc))]
      (is (= [200 "open" {}] ((juxt first (comp :status second) (comp :marks second)) (put {:status "open"}))))
      (is (= 0 @runs) "nothing synced yet: nothing to go on with")
      (is (= {:gear "later"} (:marks (second (put {:step "gear" :mark "later"})))))
      (is (= {:gear "later"} (get-in (get-json app "/api/sync") [1 :setup :marks])) "and the page polls it from there")
      (is (= 400 (first (put {:step "watch" :mark "no"}))))
      (testing "a plan needs Claude, which is said at once"
        (with-redefs [claude/api-key #(throw (ex-info "no key" {}))]
          (is (= [400 {:error "no key"}] (put {:plan "wait"})))))
      (testing "what was synced before the setup was opened: the older weeks follow"
        (db/set-state! ds :synced_through (season/today))
        (put {:step "gear" :mark "no"})
        (is (= 0 @runs) "not with every answer")
        (put {:status "open"})
        (is (= 1 @runs))))))
