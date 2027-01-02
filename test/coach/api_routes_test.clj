(ns coach.api-routes-test
  "Who may call the routes that change something. Nothing here restarts, quits, updates or writes outside a temporary
  folder: the app folder, the data folder and the token are temporary, what stops the app is only noted."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.set :as set]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.api :as api]
            [coach.api.jobs :as jobs]
            [coach.app :as coach-app]
            [coach.backup :as backup]
            [coach.claude :as claude]
            [coach.context :as context]
            [coach.db :as db]
            [coach.paths :as paths]
            [coach.peaks :as peaks]
            [coach.token :as token]
            [reitit.core :as reitit]
            [reitit.ring :as ring]))

(def open-to-all-athletes
  "The changing routes every athlete may call: they change only the caller's own data, logins and plan, or, as the
  peaks to load and restoring one's own backup, were left to everyone on purpose. A new route goes here or is
  `admin-only`."
  #{[:post "/api/year/:year/review"]
    [:post "/api/plan/season"] [:delete "/api/plan/season"] [:post "/api/plan/season/restore"]
    [:post "/api/plan/adjust"] [:post "/api/plan/proposals"]
    [:post "/api/plan/proposals/:id/items/:idx"] [:post "/api/plan/proposals/:id/accept-all"]
    [:post "/api/plan/workouts/:id/send/garmin"] [:post "/api/plan/workouts/:id/send/coros"]
    [:post "/api/plan/workouts"] [:put "/api/plan/workouts/:id/own"] [:put "/api/activities/:id/plan"]
    [:patch "/api/plan/workouts/:id"] [:delete "/api/plan/workouts/:id"]
    [:put "/api/athlete"] [:delete "/api/athlete"] [:post "/api/athlete/chat"] [:post "/api/athlete/summary"]
    [:post "/api/athlete/restore"]
    [:delete "/api/app/notice"]
    [:post "/api/garmin/login"] [:delete "/api/garmin/login"] [:post "/api/garmin/code"]
    [:post "/api/coros/login"] [:delete "/api/coros/login"] [:post "/api/coros/sync"]
    [:post "/api/coach/chat"] [:put "/api/activities/:id/feedback"] [:post "/api/activities/:id/debrief"]
    [:delete "/api/activities/:id"] [:post "/api/deleted-activities/:id/restore"]
    [:post "/api/peaks/squares"] [:delete "/api/peaks/squares/:square"]
    [:post "/api/peak-bags"] [:delete "/api/peak-bags/:id"]
    [:post "/api/routes"] [:post "/api/routes/find"] [:post "/api/routes/loop"] [:post "/api/routes/peak"]
    [:post "/api/routes/section"] [:post "/api/routes/squares"] [:put "/api/routes/saved/:id"]
    [:patch "/api/routes/saved/:id"] [:delete "/api/routes/saved/:id"]
    [:post "/api/routes/saved/:id/send/garmin"] [:post "/api/routes/saved/:id/send/coros"]
    [:post "/api/routes/saved/:id/share"] [:put "/api/routes/saved/:id/share"] [:delete "/api/routes/saved/:id/share"]
    [:patch "/api/looking-back/places/:id"] [:put "/api/looking-back/settings"]
    [:put "/api/looking-back/records/:record/:id"] [:delete "/api/looking-back/records/:record/:id"]
    [:post "/api/gear"] [:put "/api/gear/:id"] [:delete "/api/gear/:id"] [:post "/api/gear/:id/parts"]
    [:put "/api/gear-parts/:id"] [:delete "/api/gear-parts/:id"] [:post "/api/gear-parts/:id/check"]
    [:post "/api/gear-parts/:id/replace"] [:put "/api/activities/:id/gear"]
    [:post "/api/strength/proposals"] [:put "/api/strength/programs/:id"] [:delete "/api/strength/programs/:id"]
    [:post "/api/strength/programs/:id/accept"] [:post "/api/strength/programs/:id/weeks"]
    [:put "/api/strength/logs/:id"] [:delete "/api/strength/logs/:id"]
    [:put "/api/eating"] [:put "/api/recipes"] [:put "/api/fuel"] [:put "/api/profile"]
    [:delete "/api/cycle"] [:put "/api/cycle/log/:date"] [:put "/api/stretching"]
    [:post "/api/claude/check"] [:post "/api/claude/test"]
    [:put "/api/map-keys"] [:put "/api/lang"] [:put "/api/layout"] [:put "/api/setup"]
    [:post "/api/history"] [:post "/api/sync"]
    [:post "/api/backup"] [:post "/api/backup/restore"] [:post "/api/backup/restore-upload"]})

(defn- temp-dir []
  (.toFile (java.nio.file.Files/createTempDirectory
            "coach-routes" (make-array java.nio.file.attribute.FileAttribute 0))))

(defn- changing-routes
  "[method path] of every route that isn't only read, from the router itself."
  []
  (set (for [[path data] (reitit/routes (ring/router (api/routes nil)))
             method      (keys data)
             :when       (not (#{:get :head :options} method))
             :when       (:handler (get data method))]
         [method path])))

(defn- with-harmless-app
  "Calls (f send seen): `send` is (send athlete method uri options) → [status body], to an app of that athlete (nil:
  the main one), with the athlete's token unless :token? is false; `seen` an atom of what would have been done to the
  app. `athletes`: those the app started."
  [athletes f]
  (let [dir  (temp-dir)
        ds   (doto (db/datasource (str (io/file dir "test.db"))) db/migrate!)
        seen (atom [])
        note (fn [k] (fn [& _] (swap! seen conj k) nil))
        app  (memoize (fn [athlete] (context/with-athlete athlete #(api/app ds)))) ; building the router is slow
        send (fn [athlete method uri & [{:keys [body token?] :or {body "{}" token? true}}]]
               (context/with-athlete athlete
                 (fn []
                   (let [r ((app athlete)
                            {:request-method method :uri uri
                             :headers (cond-> {"host" "127.0.0.1:8080"} token? (assoc "x-coach-token" (token/ensure!)))
                             :body    (if (string? body) (io/input-stream (.getBytes ^String body "UTF-8")) body)})]
                     [(:status r) (json/read-str (:body r) :key-fn keyword)]))))
        before @api/started-athletes]
    (binding [token/*token-file* (str (io/file dir "token"))
              claude/*key-file*  (str (io/file dir "key"))]
      (try
        (run! #(context/with-athlete % token/reset-cache!) (conj athletes nil))
        (reset! api/started-athletes athletes)
        (with-redefs-fn {#'paths/app-dir             (constantly dir)
                         #'paths/data-dir            #(doto (io/file dir "data" (or (paths/instance) "main")) .mkdirs)
                         #'api/quit-soon!            (note :quit)
                         #'api/restart-soon!         (note :restart)
                         #'coach-app/start-update!   (note :update)
                         #'coach-app/set-autostart!  (note :autostart)
                         #'coach-app/set-pending!    #(swap! seen conj %)
                         #'peaks/request-world!      (note :world)
                         #'peaks/stop-world!         (note :stop-world)
                         #'jobs/peaks-soon!          (note :peaks)
                         #'jobs/looking-back-soon!   (note :looking-back)}
          #(f send seen))
        (finally (reset! api/started-athletes before)
                 (run! #(context/with-athlete % token/reset-cache!) (conj athletes nil)))))))

(deftest every-changing-route-is-decided
  (let [routes (changing-routes)]
    (is (> (count routes) 40) "the router gives them")
    (is (empty? (set/difference open-to-all-athletes routes)) "no route on the list that is gone")
    (with-harmless-app [nil "anna"]
      (fn [send seen]
        (doseq [[method path :as route] (sort-by str (set/difference routes open-to-all-athletes))
                :let [[status body] (send "anna" method (str/replace path #":[a-z]+" "1"))]]
          (is (= [403 {:error "Only the main athlete can do this."}] [status body])
              (str route " is neither on the list nor admin-only")))
        (is (empty? @seen) "and none of them did anything")))))

(deftest what-stops-the-app-is-the-main-athletes
  (with-harmless-app [nil "anna"]
    (fn [send seen]
      (doseq [[method uri] [[:post "/api/quit"] [:post "/api/app/update"] [:put "/api/app/autostart"]]]
        (is (= 403 (first (send "anna" method uri))) uri)
        (is (= 200 (first (send nil method uri))) uri))
      (is (= [:quit :update :autostart] @seen) "done for the main athlete only")
      (is (= 200 (first (send nil :post "/api/quit" {:token? false}))) "the installers have no token")
      (is (= 403 (first (send nil :post "/api/app/update" {:token? false})))))))

(deftest restoring-needs-the-token
  (with-harmless-app [nil "anna"]
    (fn [send seen]
      (with-redefs [backup/backups      (constantly [{:name "b.zip" :path "/backups/b.zip"}])
                    backup/backup-file? (constantly true)]
        (doseq [uri ["/api/backup/restore" "/api/backup/restore-upload"]
                athlete [nil "anna"]
                :let [body {:body "{\"name\":\"b.zip\"}"}]]
          (is (= 403 (first (send athlete :post uri (assoc body :token? false)))) uri)
          (is (empty? @seen))
          (is (= [200 {:restarting true}] (send athlete :post uri body)) (str uri " is open to each athlete"))
          (is (= [:restore :restart] [(ffirst (first @seen)) (second @seen)]))
          (reset! seen []))))))

(deftest a-restart-waits-for-every-athletes-sync
  (let [running! (fn [athlete on?] (context/with-athlete athlete #(swap! jobs/sync-state assoc :running on?)))
        calls    [["/api/backup/restore" "{\"name\":\"b.zip\"}"]
                  ["/api/backup/restore-upload" "zip"]
                  ["/api/app/data-dir" "{\"path\":\"/tmp/elsewhere\"}"]]]
    (with-harmless-app [nil "anna"]
      (fn [send seen]
        (with-redefs [backup/backups           (constantly [{:name "b.zip" :path "/backups/b.zip"}])
                      backup/backup-file?      (constantly true)
                      coach-app/check-data-dir (constantly {:ok true :to "/tmp/elsewhere"})]
          (doseq [[what started syncing caller] [["another athlete's" [nil "anna"] "anna" nil]
                                                 ["another athlete's" [nil "anna"] nil "anna"]
                                                 ["one's own" [nil "anna"] "anna" "anna"]
                                                 ["one's own in an app that was started without start!" [] nil nil]]
                  [uri body] calls
                  :when (or (nil? caller) (not= uri "/api/app/data-dir"))]
            (testing (str what ", " uri)
              (reset! api/started-athletes started)
              (try
                (running! syncing true)
                (is (= 409 (first (send caller :post uri {:body body}))))
                (is (empty? @seen))
                (finally (running! syncing false)))
              (is (= 200 (first (send caller :post uri {:body body}))) "once it has finished")
              (reset! seen []))))))))

(defn- endless-upload
  "A body without end; `sent` counts what was read of it."
  [sent]
  (proxy [java.io.InputStream] []
    (read
      ([] (swap! sent inc) 1)
      ([b] (swap! sent + (alength ^bytes b)) (alength ^bytes b))
      ([_ _ len] (swap! sent + len) len))))

(deftest an-upload-has-a-size-limit
  (with-harmless-app [nil]
    (fn [send seen]
      (let [file   #(io/file (paths/data-file "restore-upload.zip"))
            upload #(send nil :post "/api/backup/restore-upload" {:body %})
            sent   (atom 0)]
        (with-redefs [api/restore-upload-max-bytes (* 2 1048576)
                      backup/backup-file?          (constantly true)]
          (is (= [413 {:error "That file is too large for a backup (over 2 MB)."}] (upload (endless-upload sent))))
          (is (< @sent (* 3 1048576)) "stopped while it streamed")
          (is (not (.exists (file))) "the partial file is gone")
          (is (empty? @seen))
          (is (= 200 (first (upload (apply str (repeat (* 2 1048576) "x"))))) "exactly the limit")
          (is (= (* 2 1048576) (.length (file)))))
        (testing "a sync that starts while the file arrives is waited for"
          (reset! seen [])
          (with-redefs [backup/backup-file? (constantly true)]
            (try
              (is (= 409 (first (upload (proxy [java.io.InputStream] []
                                          (read ([] -1)
                                            ([_] (swap! jobs/sync-state assoc :running true) -1)
                                            ([_ _ _] (swap! jobs/sync-state assoc :running true) -1)))))))
              (finally (swap! jobs/sync-state assoc :running false))))
          (is (empty? @seen))
          (is (not (.exists (file)))))
        (testing "a connection that breaks leaves nothing behind"
          (is (= 500 (first (upload (proxy [java.io.InputStream] []
                                      (read ([] (throw (java.io.IOException. "gone")))
                                        ([_] (throw (java.io.IOException. "gone")))
                                        ([_ _ _] (throw (java.io.IOException. "gone")))))))))
          (is (not (.exists (file)))))))))
