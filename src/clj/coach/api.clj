(ns coach.api
  "Local JSON API for the dashboard. Binds to 127.0.0.1 only."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [coach.ai-settings :as ai]
            [coach.analysis :as analysis]
            [coach.animation-data :as animation-data]
            [coach.api.http :as http :refer [athlete-tr body guarded iso-date! json-response ok ok-tr wrap-errors
                                                     wrap-gzip year!]]
            [coach.api.jobs :as jobs]
            [coach.api.security :as security
             :refer [admin-only coros-callback-url same-origin-fetch? token-guard wrap-local-only]]
            [coach.app :as coach-app]
            [coach.athlete :as athlete]
            [coach.athlete-chat :as athlete-chat]
            [coach.auth :as auth]
            [coach.backup :as backup]
            [coach.claude :as claude]
            [coach.coach-chat :as coach-chat]
            [coach.context :as context]
            [coach.coros-auth :as coros-auth]
            [coach.costs :as costs]
            [coach.cycle-data :as cycle-data]
            [coach.db :as db]
            [coach.debrief :as debrief]
            [coach.deleted :as deleted]
            [coach.eating-data :as eating-data]
            [coach.fuel-data :as fuel-data]
            [coach.gear-data :as gear-data]
            [coach.i18n :as i18n]
            [coach.interview :as interview]
            [coach.layout-data :as layout-data]
            [coach.looking-back :as looking-back]
            [coach.models :as models]
            [coach.overview :as overview]
            [coach.paths :as paths]
            [coach.peaks :as peaks]
            [coach.plan :as plan]
            [coach.planner :as planner]
            [coach.push :as push]
            [coach.readiness :as readiness]
            [coach.readiness-estimate :as readiness-estimate]
            [coach.routes :as planned]
            [coach.routing :as routing]
            [coach.season :as season]
            [coach.season-plan :as season-plan]
            [coach.setup-data :as setup-data]
            [coach.share-site :as share-site]
            [coach.strength-data :as strength-data]
            [coach.strength-plan :as strength-plan]
            [coach.stretching-data :as stretching-data]
            [coach.sync :as sync]
            [coach.token :as token]
            [coach.translate :as translate]
            [coach.year-data :as year-data]
            [coach.year-review :as year-review]
            [reitit.ring :as ring]
            [ring.adapter.jetty :as jetty]
            [ring.middleware.not-modified :refer [wrap-not-modified]]
            [ring.middleware.params :refer [wrap-params]]))

(declare claude-check!)

(defn- map-keys [] {:tracestrack (:tracestrack-key (paths/read-config))})

(defn- save-map-keys!
  "Saves the Tracestrack key (blank removes it)."
  [{:keys [tracestrack]}]
  (let [k (str/trim (str tracestrack))]
    (when-not (or (empty? k) (re-matches #"[A-Za-z0-9_\-]{8,200}" k))
      (throw (ex-info (i18n/t "That doesn't look like a Tracestrack key. Copy it from console.tracestrack.com.") {})))
    (paths/update-config! assoc :tracestrack-key (not-empty k))
    (map-keys)))

(defn- claude-key-saved!
  "Saves `k`, then checks it with one tiny request. A key the API rejects is
  taken out again (the previous one, if any, comes back)."
  [ds k]
  (let [prev (try (slurp claude/*key-file*) (catch Exception _ nil))]
    (claude/save-key! k)
    (let [{:keys [ok error] :as r} (claude-check! ds)]
      (if (and (not ok) (claude/key-rejected? error))
        (do (if prev (spit claude/*key-file* prev) (claude/remove-key!))
            {:ok false :error (i18n/t "Claude didn't accept that key. Check that you copied all of it, and that it isn't deleted in the Claude Console.")
             :key (claude/key-status)})
        (assoc r :key (claude/key-status))))))

(defn- days-ago [n] (season/add-days (season/today) (- n)))

(defn- date-range
  "from/to query params with a default window ending today."
  [params default-days]
  [(get params "from" (days-ago default-days)) (get params "to" (season/today))])

(defn- auth-status [ds] (auth/status ds))

(defn- claude-status
  "For the banner on every page: are the Claude credits out, or this athlete's spending limit reached?"
  [ds]
  (if-let [out (costs/credits-out ds)]
    (assoc out :credits_out true :billing_url claude/billing-url :message (claude/no-credits-message))
    (when-let [hit (costs/limit-reached ds)]
      {:limit_hit hit :message (claude/limit-message hit)})))

(defn- claude-check!
  "After the athlete adds funds: one tiny request on the cheapest model
  (about $0.00003) to see whether Claude answers again."
  [ds]
  (try
    (claude/request {:system "You test an API connection. Answer briefly."
                      :messages [[:user "Reply with the word ok."]]
                      :schema {"type" "object" "properties" {"reply" {"type" "string"}}
                               "required" ["reply"] "additionalProperties" false}
                      :model (models/current "haiku") :effort "low"
                      :task :test :ref "credits check"})
    {:ok true :claude (claude-status ds)}
    (catch Throwable e
      {:ok false :error (ex-message e) :claude (claude-status ds)})))

(defn readiness-today
  "Readiness check (principles: Monitoring) for today's planned workouts."
  [ds]
  (let [t    (season/today)
        days (analysis/wellness-with-limits ds (season/add-days t -1) t)
        ;; no score from Garmin this morning: the app's estimate stands in
        est  (when (and (seq days) (nil? (:readiness (last days)))) (readiness-estimate/for-date ds t))
        days (cond-> (vec days)
               est (update (dec (count days)) assoc :readiness (:score est) :readiness_estimated true))
        ws   (filter #(= "planned" (:status %)) (plan/workouts ds t t))]
    (assoc (readiness/check days ws (athlete/settings) (cycle-data/readiness-input ds t) (athlete/sport))
           :date t :workouts ws)))

(defn- with-training-time
  "`acts` for a mountain athlete, a swimmer or a triathlete with :training_s, the time that counts in the plan
  (`analysis/training-secs`), so the pages show the same time as the plan. Others see moving time as ever."
  [acts]
  (let [main (athlete/sport)]
    (cond->> acts (analysis/whole-time-kind main) (mapv #(assoc % :training_s (analysis/training-secs main %))))))

(defn plan-routes [ds]
  ["/plan"
   ["" {:get (fn [{:keys [query-params]}]
               (let [[from to] (date-range query-params 0)]
                 (ok-tr ds {:weeks (plan/weeks ds from to)
                      :workouts (strength-data/with-letters ds (plan/workouts ds from to) (season/today))
                      :stretches (plan/stretches ds from to)
                      :extra (with-training-time (plan/extras ds from to))
                      :season (plan/week-info ds (season/today))
                      :block_ending (season-plan/next-block? ds (season/today))})))}]
   ["/readiness" {:get (fn [_] (ok-tr ds (readiness-today ds)))}]
   ["/season"
    ["" {:get    (fn [_] (ok-tr ds (season-plan/overview ds (season/today))))
         :post   (guarded (fn [_]
                            (claude/api-key) ; fail fast with a clear message
                            (claude/principles)
                            (season-plan/target!)
                            (setup-data/plan-asked-elsewhere! ds)
                            (json-response 202 {:id (season-plan/draft! ds)})))
         :delete (guarded (fn [_]
                            (season-plan/delete! ds (season/today))
                            (ok-tr ds (season-plan/overview ds (season/today)))))}]
    ["/restore" {:post (guarded (fn [req]
                                  (season-plan/restore! ds (:id (body req)))
                                  (ok-tr ds (season-plan/overview ds (season/today)))))}]]
   ["/signals"   {:get (fn [_] (ok (planner/open-signals ds (season/today))))}]
   ["/adjust"    {:post (guarded (fn [req]
                                   (claude/api-key)
                                   (claude/principles) ; fails without athlete info
                                   (json-response 202 {:id (planner/replan! ds (not-empty (:note (body req))))})))}]
   ["/open"      {:get (fn [_] (ok (plan/open-proposals ds)))}]
   ["/proposals"
    ["" {:get  (fn [{:keys [query-params]}]
                 (ok-tr ds (plan/latest-proposal ds (season/monday (get query-params "monday" (season/today)))
                                           (get query-params "kind" "week"))))
         :post (guarded (fn [req]
                          (claude/api-key) ; fail fast with a clear message
                          (claude/principles)
                          (json-response 202 {:id (planner/propose! ds (:monday (body req)))})))}]
    ["/:id" {:get (fn [{:keys [path-params]}]
                    (if-let [p (plan/proposal ds (parse-long (:id path-params)))]
                      (ok p)
                      (json-response 404 {:error "not found"})))}]
    ["/:id/items/:idx" {:post (guarded (fn [{:keys [path-params] :as req}]
                                         (let [{:keys [decision edits]} (body req)
                                               id (parse-long (:id path-params))]
                                           (plan/decide-item! ds id (parse-long (:idx path-params)) decision edits)
                                           (ok-tr ds (plan/proposal ds id)))))}]
    ["/:id/accept-all" {:post (guarded (fn [{:keys [path-params] :as req}]
                                         (let [id (parse-long (:id path-params))]
                                           (let [{:keys [replace days]} (body req)]
                                             (plan/accept-all! ds id (boolean replace) days))
                                           (ok-tr ds (plan/proposal ds id)))))}]]
   ;; a session of the athlete's own; the answer names the suggestion it started, if any
   ["/workouts" {:post (guarded (fn [req]
                                  (let [w  (plan/own-workout (athlete/sport) (body req) (season/today))
                                        id (plan/add-workout! ds w)]
                                    (json-response 201 {:id id :proposal (planner/suggest-around! ds id)}))))}]
   ["/workouts/:id/own" {:put (guarded (fn [{:keys [path-params] :as req}]
                                         (let [id (parse-long (:id path-params))
                                               w  (plan/own-workout (athlete/sport) (body req) (season/today))
                                               was (plan/workout ds id)]
                                           (when-not (:own was)
                                             (throw (ex-info (i18n/t "Workout not found.") {})))
                                           (plan/update-own! ds id w)
                                           (ok {:id id :proposal (planner/suggest-around! ds id nil was)}))))}]
   ["/workouts/:id/send/garmin" {:post (guarded (fn [{:keys [path-params]}]
                                                  (let [w (push/garmin! ds (parse-long (:id path-params)))]
                                                    (ok-tr ds (assoc w :send (push/info w))))))}]
   ["/workouts/:id/send/coros" {:post (guarded (fn [{:keys [path-params]}]
                                                 (let [w (push/coros! ds (parse-long (:id path-params)))]
                                                   (ok-tr ds (assoc w :send (push/info w))))))}]
   ["/workouts/:id" {:get    (fn [{:keys [path-params]}]
                               (if-let [w (plan/workout ds (parse-long (:id path-params)))]
                                 (ok-tr ds (-> (first (strength-data/with-letters ds [w] (season/today)))
                                               (assoc :send (push/info w))))
                                 (json-response 404 {:error "not found"})))
                     :patch  (guarded (fn [{:keys [path-params] :as req}]
                                        (let [id (parse-long (:id path-params))
                                              changes (body req)
                                              {was :status :as w} (plan/workout ds id)]
                                          (plan/update-workout! ds id changes)
                                          (when (:own w)
                                            (case [was (:status changes)]
                                              ["planned" "skipped"] (planner/suggest-around! ds id w)
                                              ["skipped" "planned"] (planner/suggest-around! ds id)
                                              nil))
                                          (ok {:ok true}))))
                     :delete (guarded (fn [{:keys [path-params]}]
                                        (let [id (parse-long (:id path-params))
                                              {:keys [status] :as w} (plan/workout ds id)]
                                          (plan/delete-workout! ds id)
                                          (when (and (:own w) (= "planned" status)) (planner/suggest-around! ds id w))
                                          (ok {:ok true}))))}]])

(defn- athlete-page
  "The Athlete page's data: the file, its overview and how the athlete eats."
  [ds status]
  (assoc (athlete-tr ds status) :eats (eating-data/how)))

(defn athlete-routes [ds]
  ["/athlete"
   ["" {:get    (fn [_] (ok (athlete-page ds (merge (athlete/status)
                                                    (when (claude/api-key?) (athlete-chat/ensure-summary!))))))
        :put    (guarded (fn [req]
                           (let [{:keys [content summary source]} (body req)]
                             (athlete/save! content summary source)
                             (when summary
                               (claude/translate-soon! (translate/overview-texts summary))) ; the chat's new overview
                             (ok (athlete-page ds (athlete/status))))))
        :delete (guarded (fn [_] (athlete/delete!) (ok (athlete/status))))}]
   ["/chat"    {:post (guarded (fn [req]
                                 (claude/api-key)
                                 (try (ok (let [{:keys [messages draft]} (body req)]
                                            (if (athlete/content)
                                              (athlete-chat/chat messages)
                                              (interview/chat ds messages draft))))
                                      (catch clojure.lang.ExceptionInfo e (throw e))
                                      (catch Exception e
                                        (json-response 502
                                                       {:error (str "Claude request failed: " (ex-message e))})))))}]
   ["/summary" {:post (guarded (fn [_]
                                 (claude/api-key)
                                 (swap! athlete-chat/summary-job assoc :failed nil) ; manual retry
                                 (athlete-chat/summarise!)
                                 (ok (athlete/status))))}]
   ["/restore" {:post (guarded (fn [req]
                                 (athlete/restore! (:id (body req)))
                                 (ok (athlete/status))))}]])

(declare stop!)
(defonce started-at (str (java.time.Instant/now)))
(defonce current-port (context/per-athlete-atom 8080))
(defonce syncing? (context/per-athlete-atom true)) ; false with --no-sync; kept on a restart

(defonce ^{:doc "The athletes this app started (nil: the first), for stop! and when-idle."} started-athletes
  (atom []))

(defn- syncing-now?
  "Whether a sync or history load runs for any athlete of this app."
  []
  (boolean (some #(context/with-athlete % (fn [] (:running @jobs/sync-state)))
                 (conj @started-athletes (context/athlete))))) ; the current one too: not started with start! (tests)

(defn- sync-first []
  (json-response 409 {:error (i18n/t "Wait until the sync has finished, then try again.")}))

(defn- when-idle
  "Wraps what restores or moves the data: it restarts the app for everyone, so it waits for every athlete's sync."
  [handler]
  (fn [req]
    (if (syncing-now?) (sync-first) (handler req))))

(defn- restart-soon!
  "Answers first, then restarts (the page shows \"Restarting…\" and reconnects)."
  []
  (future (Thread/sleep 500)
          (coach-app/restart! @current-port (when-not @syncing? ["--no-sync"]) stop!)))

(defn- restart-with!
  "Restarts; the next start does what `pending` says (coach.app/apply-pending!)."
  [pending]
  (coach-app/set-pending! pending)
  (restart-soon!)
  (ok {:restarting true}))

(defn- quit-soon!
  "Answers first, then stops the app."
  []
  (future (Thread/sleep 300)
          (println "Stopped from the dashboard.")
          (shutdown-agents)
          (System/exit 0)))

(defn- app-status []
  {:version          (coach-app/version)
   :installed        (paths/installed?)
   :windows          (paths/windows?)
   :data_dir         (str (paths/data-dir))
   :default_data_dir (str (paths/default-data-dir))
   :data_dir_env     (boolean (paths/env-data-dir))
   :autostart        (coach-app/autostart?)
   :server           (paths/server?)
   :instance         (paths/instance)
   :instance_label   (paths/instance-label)
   :admin            (nil? (paths/instance))
   :admin_name       (paths/main-name)
   :update           (coach-app/update-status)
   :notice           (coach-app/notice-message)})

(defn app-routes []
  ["/app"
   ["" {:get (fn [_] (ok (app-status)))}]
   ["/notice" {:delete (fn [_] (reset! coach-app/notice nil) (ok (app-status)))}]
   ["/autostart" {:put (admin-only
                        (guarded (fn [req]
                                   (coach-app/set-autostart! (boolean (:on (body req))) @current-port)
                                   (ok (app-status)))))}]
   ["/update" {:post (admin-only (guarded (token-guard (fn [_] (ok (coach-app/start-update! @current-port))))))}]
   ;; {:path "…"} moves the data there; {:path "…" :use_existing true} switches
   ;; to the coach data already in that folder. Both restart the app.
   ["/data-dir" {:post (admin-only
                        (when-idle
                         (fn [req]
                           (let [{:keys [path use_existing]} (body req)
                                 {:keys [existing to error] :as r} (coach-app/check-data-dir path)]
                             (cond
                               error (json-response 400 {:error error})
                               (and existing (not use_existing)) (ok r)
                               :else (restart-with! (if existing {:use-data to} {:move-data to})))))))}]])

(def activities-default-limit "How many activities /api/activities lists without a date range or limit." 200)
(def activities-max-limit "The most /api/activities ever lists in one answer." 1000)

(defn activities-limit
  "Pure: how many activities /api/activities lists for these query params
  (the newest ones). The whole history in one answer grows with every
  activity, so without a date range it is the newest `activities-default-limit`,
  and never more than `activities-max-limit`."
  [{:strs [limit from to]}]
  (let [n (some-> limit parse-long)]
    (min activities-max-limit
         (cond (and n (pos? n)) n
               (or from to) activities-max-limit
               :else activities-default-limit))))

(defn- time-frame!
  "[from to] of a request's `from` and `to`; `from` may be missing (nil), and nothing is after today."
  [{:keys [query-params]}]
  (let [from (some-> (get query-params "from") not-empty iso-date!)
        to   (first (sort [(iso-date! (get query-params "to" (season/today))) (season/today)]))]
    (when (and from (pos? (compare from to)))
      (throw (ex-info (i18n/t "The first date is after the last.") {})))
    [from to]))

(defn- day-routes
  "A day, the start page and the year in review."
  [ds]
  [["/day/:date"   {:get (guarded
                          (fn [{:keys [path-params]}]
                            (let [date (iso-date! (:date path-params))]
                              (ok-tr ds (cond-> (assoc (-> (analysis/day-summary ds date)
                                                             (update :activities with-training-time))
                                                 :season (plan/week-info ds date)
                                                 :planned (strength-data/with-letters ds (plan/workouts ds date date)
                                                                                      (season/today))
                                                 :stretches (plan/stretches ds date date)
                                                 :extra (mapv :id (plan/extras ds date date))
                                                 ;; the app's own score when Garmin has none
                                                 :readiness_estimate (readiness-estimate/for-date ds date))
                                    ;; suggestions for today's sessions, from this morning's readiness
                                    (= date (season/today)) (assoc :readiness_check (readiness-today ds))
                                    (cycle-data/tracking? ds)
                                    (assoc :cycle (cycle-data/overview ds (season/today) date)))))))}]
   ;; the dashboard's coach overview (coach-dashboard-spec.md)
   ["/overview"    {:get (guarded
                          (fn [{:keys [query-params]}]
                            ;; the goal time and race legs come from the athlete summary:
                            ;; an older summary without them is rewritten in the background
                            (let [date (iso-date! (get query-params "date" (season/today)))
                                  job  (when (claude/api-key?)
                                         (athlete-chat/ensure-summary! (when (eating-data/on? ds) :eating)))]
                              (ok (cond-> (update (overview/overview ds date) :recent with-training-time)
                                    (:summarising job) (assoc :summarising true)
                                    (cycle-data/tracking? ds) (assoc :cycle (cycle-data/overview ds date))
                                    (eating-data/on? ds) (assoc :eating (eating-data/today-card ds date)))))))}]
   ;; the year in review
   ["/year/:year"  {:get (guarded
                          (fn [{:keys [path-params]}]
                            (ok (year-review/with-review
                                 ds (year-data/summary ds (year! (:year path-params)) (season/today))))))}]
   ["/year/:year/tracks" {:get (guarded
                                (fn [{:keys [path-params]}]
                                  (ok (year-data/tracks ds (year! (:year path-params)) (season/today)))))}]
   ;; the animations, of any time frame
   ["/animation"        {:get (guarded #(ok (apply animation-data/animation ds (time-frame! %))))}]
   ;; the routes where they were, for the animation on the map: apart, as they are large
   ["/animation/places" {:get (guarded #(ok (apply animation-data/places ds (time-frame! %))))}]
   ;; Claude's review of the year, on request; the page polls the year
   ["/year/:year/review" {:post (guarded
                                 (fn [{:keys [path-params]}]
                                   (claude/api-key)
                                   (let [year   (year! (:year path-params))
                                         answer (year-data/summary ds year (season/today))]
                                     (when-not (:totals answer)
                                       (throw (ex-info (i18n/t "No activities in {0}." year) {:year year})))
                                     (year-review/write-soon! ds year answer)
                                     (ok (select-keys (year-review/with-review ds answer) [:review])))))}]])

(defn- login-routes
  "The logins: Garmin, Coros, and the token of the page itself."
  [ds]
  [["/auth"        {:get (fn [_] (ok (auth-status ds)))}]
   ;; the loopback token, handed only to a same-origin fetch from the page
   ["/token"       {:get (fn [req] (if (same-origin-fetch? req)
                                     (ok {:token (token/ensure!)})
                                     (json-response 403 {:error "forbidden"})))}]
   ;; logging in to Garmin from the page: email and password, then the
   ;; two-step code if Garmin sends one. A new login starts a sync.
   ["/garmin/login" {:post   (fn [req]
                               (let [{:keys [email password]} (body req)
                                     r (auth/start-login! ds email password)]
                                 (when (= "ok" (:status r)) (jobs/run-sync! ds))
                                 (ok r)))
                     :delete (fn [_] (auth/cancel-login!) (ok {:status "cancelled"}))}]
   ["/garmin/code"  {:post (fn [req]
                             (let [r (auth/submit-code! ds (:code (body req)))]
                               (when (= "ok" (:status r)) (jobs/run-sync! ds))
                               (ok r)))}]
   ;; Coros: sign in on Coros's own page, which sends the browser back to
   ;; /coros/callback; a new login starts a sync
   ["/coros/login"    {:post   (fn [req]
                                 (ok (coros-auth/start-login! (coros-callback-url req))))
                       :delete (fn [_] (ok (coros-auth/disconnect!)))}]
   ["/coros/sync"     {:post (fn [_] (json-response 202 (jobs/run-coros-sync! ds true)))}]
   ["/coros/callback" {:get (fn [{:keys [query-params]}]
                              (try (coros-auth/finish-login! (update-keys query-params keyword))
                                   (when @syncing? (jobs/run-sync! ds))
                                   (catch clojure.lang.ExceptionInfo e
                                     (println "Coros login failed:" (ex-message e))))
                              ;; not a redirect: the browser would still count the next page as
                              ;; coming from Coros (wrap-local-only); a page of our own moving on is ours
                              (let [to (if (= "open" (setup-data/status ds)) "/#/setup?step=watch" "/#/settings")]
                                {:status 200 :headers {"Content-Type" "text/html; charset=utf-8"}
                                 :body (str "<!DOCTYPE html><meta charset=\"utf-8\">"
                                            "<meta http-equiv=\"refresh\" content=\"0;url=" to "\">"
                                            "<a href=\"" to "\">Garmin Coach</a>")}))}]])

(defn- activity-routes
  "The activities, what the athlete and the coach say about them, and the coach's chat."
  [ds]
  [["/activities"  {:get (fn [{:keys [query-params]}]
                           (let [{:strs [sport from to]} query-params]
                             (ok (with-training-time
                                  (analysis/activities ds {:sport sport :from from :to to
                                                           :limit (activities-limit query-params)})))))}]
   ;; every GPS track, for the Map tab's heatmap
   ["/heatmap"     {:get (fn [_] (ok (analysis/heatmap ds)))}]
   ;; Ask the coach: answers from the athlete's data; a plan change is only offered (adjust_note)
   ["/coach/chat"
    {:post (guarded (fn [req]
                      (claude/api-key)
                      (try (ok (coach-chat/chat ds (:messages (body req))))
                           (catch clojure.lang.ExceptionInfo e (throw e))
                           (catch Exception e
                             (json-response 502 {:error (str "Claude request failed: " (ex-message e))})))))}]
   ;; the newest coach's note from the last two days, for Today
   ["/debrief/latest"
    {:get (fn [_] (ok (debrief/latest ds (season/today) 2)))}]
   ;; recent activities waiting for "How did it go?"
   ["/feedback/due"
    {:get (fn [{:keys [query-params]}] (->> (analysis/feedback-due ds (get query-params "date" (season/today)))
                                                (gear-data/with-gear ds)
                                                (mapv #(fuel-data/with-choices ds (season/today) %))
                                                with-training-time
                                                ok))}]
   ["/activities/:id/feedback"
    {:put (guarded (fn [{:keys [path-params] :as req}]
                     (analysis/save-feedback! ds (parse-long (:id path-params)) (body req))
                     (ok (analysis/activity ds (parse-long (:id path-params))))))}]
   ;; the coach's note on request (also the retry of a failed one); the page polls the activity
   ["/activities/:id/debrief"
    {:post (guarded (fn [{:keys [path-params]}]
                      (claude/api-key)
                      (let [id (parse-long (:id path-params))]
                        (if-let [a (analysis/activity ds id)]
                          (do (debrief/write-soon! ds a)
                              (ok {:debrief (debrief/shown ds id)}))
                          (json-response 404 {:error "not found"})))))}]
   ;; the athlete says what it was: a planned session of its day ({:workout_id 3}), or an extra one ({:workout_id nil})
   ["/activities/:id/plan" {:put (guarded (fn [{:keys [path-params] :as req}]
                                            (plan/link-activity! ds (parse-long (:id path-params))
                                                                 (:workout_id (body req)))
                                            (ok {:ok true})))}]
   ;; activities the athlete deleted, only in this app, and one of them brought back (coach.deleted)
   ["/deleted-activities" {:get (fn [_] (ok (deleted/all ds)))}]
   ["/deleted-activities/:id/restore"
    {:post (guarded (fn [{:keys [path-params]}]
                      (if (deleted/restore! ds (parse-long (:id path-params)))
                        (do (jobs/assign-gear! ds)
                            (jobs/peaks-soon! ds)
                            (jobs/looking-back-soon! ds)
                            (planned/learn-soon! ds)
                            (ok {:ok true}))
                        (json-response 404 {:error "not found"}))))}]
   ["/activities/:id"
    {:delete (guarded (fn [{:keys [path-params]}]
                        (if (deleted/delete! ds (parse-long (:id path-params)))
                          (do (planned/learn-soon! ds) (ok {:ok true}))
                          (json-response 404 {:error "not found"}))))
     :get (fn [{:keys [path-params query-params]}]
            (let [id (parse-long (:id path-params))]
              (if-let [a (analysis/activity ds id)]
                (ok (cond-> (fuel-data/with-choices ds (season/today) (first (gear-data/with-gear ds [a])))
                      ;; with the watch's all-day heart rate where the activity has none
                      (= "true" (get query-params "streams")) (assoc :streams (first (analysis/stream-with-hr ds a)))
                      ;; the peaks its track passed
                      true (assoc :summits (peaks/activity-summits ds id))
                      ;; the sets the athlete wrote down for it
                      true (assoc :strength_log (get (strength-data/logs-of-activities ds [a]) id))
                      ;; the coach's note after it (coach.debrief)
                      true (assoc :debrief (debrief/shown ds id))
                      ;; the planned session it fulfilled, in the current language
                      true (assoc :planned (some->> (plan/planned-for-activity ds a)
                                                    (translate/localize ds @i18n/lang))
                                   ;; whether it was extra, and what else it could have been
                                   :plan_match (plan/activity-match ds a))))
                (json-response 404 {:error "not found"}))))}]])

(defn- peak-routes
  "Peak bagging: the peaks to draw, the Peaks page, manual bags."
  [ds]
  [;; the world view, or with ?bbox=south,west,north,east&zoom=z what that part of the map draws
   ["/peaks"       {:get (fn [{:keys [query-params]}]
                           (let [bbox (some->> (get query-params "bbox") (re-seq #"-?[\d.]+") (mapv parse-double))
                                 zoom (some-> (get query-params "zoom") parse-long)
                                 cell (some-> (get query-params "cell") parse-double)]
                             (ok (peaks/map-peaks ds (if (and zoom (= 4 (count bbox)))
                                                       {:zoom zoom :bbox bbox :cell cell}
                                                       {:zoom 0 :cell 2.0})))))}]
   ["/peaks/summary" {:get (fn [_] (ok (peaks/summary ds)))}]
   ["/peaks/squares" {:get (fn [_] (ok (peaks/squares-status ds)))
                      :post (guarded (fn [req]
                                       (peaks/add-squares! (:squares (body req)))
                                       (jobs/peaks-soon! ds)
                                       (ok (peaks/squares-status ds))))}]
   ;; the whole world's dataset (about 1.5 GB in the shared peaks database): the main athlete's choice
   ["/peaks/world" {:post   (admin-only (guarded (fn [_]
                                                   (peaks/request-world!)
                                                   (jobs/peaks-soon! ds)
                                                   (ok (peaks/squares-status ds)))))
                    :delete (admin-only (guarded (fn [_]
                                                   (peaks/stop-world!)
                                                   (ok (peaks/squares-status ds)))))}]
   ["/peaks/squares/:square" {:delete (guarded (fn [{:keys [path-params]}]
                                                 (peaks/cancel-square! (:square path-params))
                                                 (ok (peaks/squares-status ds))))}]
   ["/peaks/search" {:get (fn [{:keys [query-params]}]
                            (let [q (some-> (get query-params "q") str/trim)]
                              (when (str/blank? q) (throw (ex-info (i18n/t "Type a place to search for.") {})))
                              (ok (peaks/search-areas q @i18n/lang))))}]
   ["/peak-bags" {:post (guarded (fn [req]
                                     (let [{:keys [peak date]} (body req)]
                                       (peaks/bag! ds peak date)
                                       (ok (peaks/summary ds)))))}]
   ["/peak-bags/:id" {:delete (guarded (fn [{:keys [path-params]}]
                                          (peaks/unbag! ds (parse-long (:id path-params)))
                                          (ok (peaks/summary ds))))}]])

(defn- planned-route-routes
  "The route builder: finding a way, round trips, the athlete's saved routes, the roads to download."
  [ds]
  (let [or-404 (fn [r] (if r (ok r) (json-response 404 {:error "not found"})))
        id     #(parse-long (get-in % [:path-params :id]))]
    [["/routes" {:get  (fn [_] (ok (planned/overview ds)))
                 :post (guarded (fn [req] (ok (planned/save! ds (body req)))))}]
     ["/routes/find" {:post (guarded (fn [req] (ok (planned/find! ds (body req)))))}]
     ["/routes/section" {:post (guarded (fn [req] (ok (planned/section! ds (body req)))))}]
     ["/routes/loop" {:post (guarded (fn [req] (ok (planned/find-loop! ds (body req)))))}]
     ["/routes/peak" {:post (guarded (fn [req] (ok (planned/add-peak ds (body req)))))}]
     ;; the roads are shared by every athlete here, as the peaks are; each may load what they need
     ["/routes/squares" {:get  (fn [_] (ok (routing/squares)))
                         :post (guarded (fn [req]
                                          (routing/load-squares! (:squares (body req)))
                                          (ok (routing/squares))))}]
     ["/routes/saved/:id" {:get    (fn [req] (or-404 (planned/open ds (id req))))
                           :put    (guarded (fn [req] (or-404 (planned/update! ds (id req) (body req)))))
                           :patch  (guarded (fn [req] (or-404 (planned/rename! ds (id req) (:name (body req))))))
                           :delete (fn [req] (or-404 (planned/delete! ds (id req))))}]
     ["/routes/saved/:id/send/garmin"
      {:post (guarded (fn [req] (or-404 (planned/send! ds (id req) "garmin" (:device (body req))))))}]
     ["/routes/saved/:id/send/coros" {:post (guarded (fn [req] (or-404 (planned/send! ds (id req) "coros" nil))))}]
     ["/routes/saved/:id/share" {:post   (guarded (fn [req] (or-404 (planned/share! ds (id req) (body req)))))
                                 :put    (guarded (fn [req] (or-404 (planned/new-pictures! ds (id req) (body req)))))
                                 :delete (fn [req] (or-404 (planned/stop-sharing! ds (id req))))}]]))

(defn- looking-back-routes
  "Past activities compared: under one activity, and the tabs of More › Looking back."
  [ds]
  (let [id     #(parse-long (get-in % [:path-params %2]))
        number #(some-> (get %1 %2) not-empty parse-double)]
    [;; asked for on its own, so that the activity page doesn't wait for it
     ["/activities/:id/compare"
      {:get (fn [req] (if-let [r (looking-back/compared ds (id req :id))]
                        (ok r)
                        (json-response 404 {:error "not found"})))}]
     ["/looking-back/activities"
      {:get (guarded (fn [{:keys [query-params]}]
                       (let [text #(not-empty (get query-params %))]
                         (ok (looking-back/search
                              ds {:q      (text "q") :family (text "family") :sort (text "sort")
                                  :from   (some-> (text "from") iso-date!) :to (some-> (text "to") iso-date!)
                                  :min_km (number query-params "km") :min_up (number query-params "up")
                                  :n      (some-> (text "n") parse-long)}
                              (season/today))))))}]
     ["/looking-back/places" {:get (fn [_] (ok (looking-back/places ds)))}]
     ["/looking-back/places/:id"
      {:get   (fn [req] (if-let [p (looking-back/place ds (id req :id) (season/today))]
                          (ok p)
                          (json-response 404 {:error "not found"})))
       :patch (guarded (fn [req]
                         (looking-back/change-place! ds (id req :id) (select-keys (body req) [:name :hidden]))
                         (ok (looking-back/place ds (id req :id) (season/today)))))}]
     ["/looking-back/records"
      {:get (fn [{:keys [query-params]}]
              (ok (looking-back/records ds (get query-params "family")
                                        (some-> (get query-params "year") parse-long))))}]
     ["/looking-back/records/:record/:id"
      {:put    (guarded (fn [{:keys [path-params] :as req}]
                          (looking-back/leave-out! ds (id req :id) (:record path-params) false)
                          (ok {:ok true})))
       :delete (guarded (fn [{:keys [path-params] :as req}]
                          (looking-back/leave-out! ds (id req :id) (:record path-params) true)
                          (ok {:ok true})))}]
     ["/looking-back/settings" {:put (guarded (fn [req] (ok (looking-back/save-settings! ds (body req)))))}]
     ["/looking-back/years" {:get (fn [_] (ok (looking-back/years ds)))}]]))

(defn- stretching-routes
  "The athlete's choices for the stretching routines (coach.stretching), and the main sport they are offered for."
  [ds]
  (let [answer (fn [] (ok {:sport (athlete/sport) :prefs (stretching-data/prefs ds)}))]
    [["/stretching" {:get (fn [_] (answer))
                     :put (guarded (fn [req] (stretching-data/change! ds (body req)) (answer)))}]]))

(defn- gear-routes
  "Bikes, shoes, other things and their parts (coach.gear-data). Each change answers with the whole list."
  [ds]
  (let [answer  (fn [_] (ok (gear-data/overview ds (season/today))))
        by-id   (fn [req] (parse-long (get-in req [:path-params :id])))
        changes (fn [f] (guarded (fn [req] (f req) (answer req))))]
    [["/gear" {:get  answer
               :post (changes #(gear-data/add! ds (body %)))}]
     ["/gear/:id" {:put    (changes #(gear-data/change! ds (by-id %) (body %)))
                   :delete (changes #(gear-data/delete! ds (by-id %)))}]
     ["/gear/:id/parts" {:post (changes #(gear-data/add-part! ds (by-id %) (body %)))}]
     ["/gear-parts/:id" {:put    (changes #(gear-data/change-part! ds (by-id %) (body %)))
                         :delete (changes #(gear-data/delete-part! ds (by-id %)))}]
     ;; still good: the next check comes later
     ["/gear-parts/:id/check" {:post (changes #(gear-data/check! ds (by-id %)))}]
     ;; a part replaced, a job done: the count starts again
     ["/gear-parts/:id/replace" {:post (changes #(gear-data/replace! ds (by-id %) (body %)))}]
     ["/activities/:id/gear" {:put (changes (fn [req]
                                                (let [{:keys [gear_id used]} (body req)]
                                                  (gear-data/choose! ds (by-id req) gear_id used))))}]]))

(defn- strength-routes
  "The strength program, the proposal for it and the logs (coach.strength-data). Each change answers with the page."
  [ds]
  (let [answer  (fn [_] (ok-tr ds (strength-data/overview ds (season/today))))
        by-id   (fn [req] (parse-long (get-in req [:path-params :id])))
        changes (fn [f] (guarded (fn [req] (f req) (answer req))))]
    [["/strength" {:get answer}]
     ["/strength/day/:date" {:get (guarded #(ok-tr ds (strength-data/day-sessions
                                                       ds (get-in % [:path-params :date]))))}]
     ;; Claude's proposal, or its change of the running program; `suggested`: the app's own suggestion, without Claude
     ["/strength/proposals" {:post (changes (fn [req]
                                              (let [{:keys [equipment suggested] :as m} (body req)]
                                                (if suggested
                                                  (strength-data/suggest! ds equipment)
                                                  (do (claude/api-key)
                                                      (claude/principles)
                                                      (strength-plan/ask! ds (assoc m :change? (:change m))
                                                                          (season/today)))))))}]
     ["/strength/programs/:id" {:put    (changes #(strength-data/save-sessions! ds (by-id %) (body %)))
                                :delete (changes #(strength-data/drop! ds (by-id %)))}]
     ["/strength/programs/:id/accept" {:post (changes #(strength-data/accept! ds (by-id %) (season/today)))}]
     ;; the weeks fitted to a goal that moved, or the next weeks after the last one
     ["/strength/programs/:id/weeks" {:post (changes #(strength-data/refit! ds (by-id %) (season/today)))}]
     ["/strength/logs/:id" {:put    (changes #(strength-data/save-log! ds (get-in % [:path-params :id]) (body %)
                                                                       (season/today)))
                            :delete (changes #(strength-data/delete-log! ds (get-in % [:path-params :id])))}]]))

(defn- eating-routes
  "The eating suggestions, their switches, and what the athlete says about recipes."
  [ds]
  [["/eating" {:get (fn [_]
                      ;; an overview from before it said how the athlete eats is rewritten once they switch this on
                      (let [job (when (and (eating-data/on? ds) (claude/api-key?))
                                  (athlete-chat/ensure-summary! :eating))]
                        (ok-tr ds (cond-> (eating-data/page ds (season/today))
                                    (eating-data/on? ds) (assoc :fuel (fuel-data/page ds (season/today)))
                                    (:summarising job) (assoc :summarising true)))))
               :put (guarded (fn [req] (ok (eating-data/save-settings! ds (body req)))))}]
   ["/recipes" {:put (guarded (fn [req] (ok (eating-data/save-recipe-settings! ds (body req)))))}]])

(defn- fuel-routes
  "The fuel and drink plan of one planned session, and what the athlete tells about their own fuelling."
  [ds]
  ["/fuel" {:get (guarded (fn [{:keys [query-params]}]
                            (ok {:plan (fuel-data/session-plan ds (season/today)
                                                               (parse-long (get query-params "session" "0")))})))
            :put (guarded (fn [req]
                            (fuel-data/save! ds (season/today) (body req))
                            (ok {:ok true})))}])

(defn- cycle-routes
  "Sex and cycle tracking (Settings): the choices, the phases per day, the athlete's own log."
  [ds]
  [["/profile"     {:get (fn [_] (ok (cycle-data/profile ds)))
                    :put (guarded (fn [req] (ok (cycle-data/save-profile! ds (body req)))))}]
   ["/cycle"
    ["" {:get    (fn [{:keys [query-params]}]
                   (let [[from to] (date-range query-params 90)]
                     (ok {:enabled (cycle-data/tracking? ds)
                          :days    (cycle-data/days ds (iso-date! from) (iso-date! to))})))
         :delete (guarded (fn [_] (ok (cycle-data/delete-data! ds))))}]
    ["/summary" {:get (fn [_] (ok (cycle-data/summary ds (season/today))))}]
    ["/log" {:get (fn [{:keys [query-params]}]
                    (let [[from to] (date-range query-params 90)]
                      (ok (if (cycle-data/tracking? ds)
                            (cycle-data/log-rows ds (iso-date! from) (iso-date! to))
                            []))))}]
    ["/log/:date" {:put (guarded (fn [{:keys [path-params] :as req}]
                                   (when-not (cycle-data/tracking? ds)
                                     (throw (ex-info (i18n/t "Cycle tracking is off. Turn it on in Settings.") {})))
                                   (ok {:log (cycle-data/save-log! ds (:date path-params) (body req))
                                        :cycle (cycle-data/overview ds (season/today))})))}]]])

(defn- trend-routes
  "What Trends draws: a range of days per answer."
  [ds]
  [["/wellness"    {:get (fn [{:keys [query-params]}]
                           (let [[from to] (date-range query-params 90)]
                             (ok (analysis/wellness ds from to))))}]
   ["/trend"       {:get (guarded
                          (fn [{:keys [query-params]}]
                            (let [ks   (->> (str/split (get query-params "metrics" "") #",")
                                            (remove str/blank?) (mapv keyword))
                                  [from to] (date-range query-params 90)]
                              (ok (analysis/vital-trend ds ks from to)))))}]
   ["/load"        {:get (fn [{:keys [query-params]}]
                           (let [[from to] (date-range query-params 180)]
                             (ok (analysis/pmc ds from to))))}]
   ["/forecast"    {:get (fn [_]
                           (let [today (season/today)
                                 season (plan/current-season ds)]
                             (ok {:race_date (:race_date season)
                                  :state     (some-> (analysis/form-state ds today) name)
                                  :forecast  (analysis/forecast ds today season)})))}]
   ["/volume"      {:get (fn [{:keys [query-params]}]
                           (let [[from to] (date-range query-params 180)]
                             (ok (analysis/volume ds from to))))}]
   ;; wrapped, so "no ride with power" (nil) isn't mistaken for "not loaded yet"
   ["/cycling-power" {:get (fn [_] (ok {:power (analysis/cycling-power ds (season/today))}))}]
   ["/thresholds"  {:get (fn [_] (ok (db/thresholds ds)))}]])

(defn- claude-routes
  "Claude: models, costs, limits and the key."
  [ds]
  [["/ai-settings"
    ["" {:get    (fn [_] (ok (ai/overview ds)))
         :delete (admin-only (fn [_] (ai/reset-all! ds) (ok (ai/overview ds))))}]
    ["/:task" {:put (admin-only
                     (guarded (fn [{:keys [path-params] :as req}]
                                (ai/save! ds (:task path-params) (body req))
                                (ok (ai/overview ds)))))}]]
   ["/costs"       {:get (admin-only (fn [{:keys [query-params]}]
                                       (ok (costs/overview ds (get query-params "from")))))}]
   ["/claude/limits" {:put (admin-only
                            (guarded
                             (fn [req]
                               (costs/save-limits! (:limits (body req)))
                               (ok (costs/limits-overview ds)))))}]
   ;; {:on true}: the key's organization gets the monthly credit of a Claude Max plan
   ["/claude/credit" {:put (admin-only
                            (guarded
                             (fn [req]
                               (costs/save-credit! (:on (body req)))
                               (ok (ai/overview ds)))))}]
   ["/claude/check" {:post (fn [_] (ok (claude-check! ds)))}]
   ;; the Claude API key: saved in ~/.config/coach/anthropic-key, never sent back
   ["/claude/key"   {:get    (fn [_] (ok (claude/key-status)))
                     :put    (admin-only (guarded (fn [req] (ok (claude-key-saved! ds (:key (body req)))))))
                     :delete (admin-only (fn [_] (ok (claude/remove-key!))))}]
   ["/claude/test"  {:post (fn [_] (ok (assoc (claude-check! ds) :key (claude/key-status))))}]])

(defn- system-routes
  "The Tracestrack key, the history load, the language and the sync."
  [ds]
  [;; the Tracestrack key of the Map tab's topo layer: in this athlete's config.edn, sent to their browser
   ["/map-keys"     {:get (fn [_] (ok (map-keys)))
                     :put (guarded (fn [req] (ok (save-map-keys! (body req)))))}]
   ;; everything before the first sync, in the background
   ["/history"      {:post (fn [_] (json-response 202 (jobs/run-history! ds)))}]
   ;; the language of the dashboard, the server's messages and what Claude writes
   ["/lang"        {:get (fn [_] (ok {:lang @i18n/lang :languages i18n/languages
                                         :instance (paths/instance-label)}))
                    :put (guarded (fn [req]
                                    (let [lang (:lang (body req))]
                                      (when-not (i18n/language-ids lang)
                                        (throw (ex-info (str "Unknown language: " lang) {})))
                                      (db/set-state! ds :lang lang)
                                      (reset! i18n/lang lang)
                                      ;; with "selected language only", fill in the new language
                                      (claude/translate-soon!)
                                      (ok {:lang lang}))))}]
   ;; which pages the menu shows and which cards Today shows; a `choice` of null is back to the default
   ["/layout"      {:get (fn [_] (ok (layout-data/current ds)))
                    :put (guarded (fn [req] (ok (layout-data/save! ds (body req)))))}]
   ;; the guided setup: one answer of the athlete, or the wish for the season plan ({:plan "wait" or "now"})
   ["/setup"       {:put (guarded (fn [req]
                                    (let [{:keys [plan] :as change} (body req)]
                                      (if plan
                                        (setup-data/request-plan! ds (= "now" plan))
                                        (setup-data/change! ds change))
                                      ;; what was synced before the setup was opened, or a load that had failed
                                      (when (and (or plan (:status change))
                                                 (db/get-state ds :synced_through) (setup-data/load-history? ds))
                                        (jobs/run-history! ds))
                                      (ok (setup-data/overview ds)))))}]
   ["/sync"        {:get  (fn [_] (ok (assoc @jobs/sync-state :auth (auth-status ds) :claude (claude-status ds)
                                         :coros (jobs/coros-status ds)
                                         :admin (nil? (paths/instance)) :admin_name (paths/main-name)
                                         :started_at started-at ; the page notices a restart by this
                                         :update (coach-app/update-status)
                                         :translating (translate/running?)
                                         :setup (setup-data/overview ds) :history (sync/history-status ds))))
                    :post (fn [_] (json-response 202 (assoc (jobs/run-sync! ds) :auth (auth-status ds))))}]])

(def restore-upload-max-bytes
  "The largest backup /api/backup/restore-upload takes; a backup of many years is far smaller."
  (* 1024 1024 1024))

(defn- restore!
  "Restores one of the backups in the backup folder."
  [req]
  (let [n (:name (body req))]
    (if-let [{:keys [path]} (some #(when (= n (:name %)) %) (backup/backups))]
      (restart-with! {:restore (str (.getAbsoluteFile (io/file path)))})
      (json-response 404 {:error (i18n/t "That backup doesn't exist any more.")}))))

(defn- restore-upload!
  "Restores a backup kept elsewhere, sent as the request body."
  [req]
  (let [f (io/file (paths/data-file "restore-upload.zip"))]
    (cond
      (not (http/save-body! req f restore-upload-max-bytes))
      (json-response 413 {:error (i18n/t "That file is too large for a backup (over {0} MB)."
                                         (quot restore-upload-max-bytes 1048576))})

      (not (backup/backup-file? f))
      (do (.delete f)
          (json-response 400 {:error (i18n/t "That file isn't a Garmin Coach backup.")}))

      ;; a big file takes a while to arrive: a sync may have started since
      (syncing-now?)
      (do (.delete f) (sync-first))

      :else
      (restart-with! {:restore (str f) :delete-after true}))))

(defn- backup-routes
  "Backups. Restoring one replaces the data folder's files, so it happens on a restart."
  [ds]
  ["/backup"
   ["" {:get  (fn [_] (ok (backup/status)))
        :post (fn [_] (backup/create! ds) (ok (backup/status)))}]
   ["/restore" {:post (token-guard (when-idle restore!))}]
   ["/restore-upload" {:post (token-guard (when-idle restore-upload!))}]
   ["/download" {:get (token-guard
                       (fn [_]
                         ;; a fresh backup, kept in data/backups like the others
                         (let [{:keys [name path]} (backup/create! ds)]
                           {:status  200
                            :headers {"Content-Type" "application/zip"
                                      "Content-Disposition" (str "attachment; filename=\"" name "\"")}
                            :body    (io/file path)})))}]])

(defn routes
  "Every route of the API. One that changes something is `admin-only` or on the list of `coach.api-routes-test`."
  [ds]
  [["/api"
    (day-routes ds)
    (plan-routes ds)
    (athlete-routes ds)
    (app-routes)
    (login-routes ds)
    ;; the app runs in the background; Settings can stop it. No token: the installers stop it this way
    ["/quit" {:post (admin-only (fn [_] (quit-soon!) (ok {:ok true})))}]
    (activity-routes ds)
    (peak-routes ds)
    (planned-route-routes ds)
    (looking-back-routes ds)
    (gear-routes ds)
    (strength-routes ds)
    (eating-routes ds)
    (fuel-routes ds)
    (stretching-routes ds)
    (cycle-routes ds)
    (trend-routes ds)
    (claude-routes ds)
    (system-routes ds)
    (backup-routes ds)]])

(defn- index
  "The page, with the app version on its script and stylesheet addresses: a
  browser that kept an older version's files fetches the new ones after an
  update."
  [_]
  (if-let [r (io/resource "public/index.html")]
    (let [v (java.net.URLEncoder/encode (coach-app/version) "UTF-8")]
      {:status 200 :headers {"Content-Type" "text/html; charset=utf-8"}
       :body (-> (slurp r)
                 (str/replace "\"/js/main.js\"" (str "\"/js/main.js?v=" v "\""))
                 (str/replace "\"/css/app.css\"" (str "\"/css/app.css?v=" v "\"")))})
    {:status 404 :body "index.html missing"}))

(defn- wrap-revalidate
  "The page and its files are checked with the server on every load (a 304
  when unchanged), so an updated app is never shown with yesterday's JS."
  [handler]
  (fn [req]
    (let [r (handler req)]
      (cond-> r
        (and r (not (str/starts-with? (:uri req "") "/api/")))
        (assoc-in [:headers "Cache-Control"] "no-cache")))))

(defn- wrap-athlete
  "Everything a request does is done for the athlete this server belongs to
  (one app can serve several athletes, each on its own port)."
  [handler]
  (let [athlete (context/athlete)]
    (fn [req] (context/with-athlete athlete #(handler req)))))

(defn app [ds]
  (-> (ring/ring-handler
       (ring/router (conj (routes ds) ["/" {:get index}]))
       (ring/routes
        (ring/create-resource-handler {:path "/" :root "public"})
        (ring/create-default-handler
         {:not-found (constantly (json-response 404 {:error "not found"}))})))
      wrap-not-modified
      wrap-revalidate
      wrap-gzip
      wrap-errors
      wrap-params
      wrap-local-only
      wrap-athlete))

(defonce server (context/per-athlete-atom nil))
(defonce scheduler (context/per-athlete-atom nil))
(defonce batch-poller (context/per-athlete-atom nil))

(defn- start-batch-poller!
  "Collects half-price batch results every minute (and right away, for
  results that came in while the dashboard was off)."
  [ds]
  (let [ex (java.util.concurrent.Executors/newSingleThreadScheduledExecutor)]
    (.scheduleWithFixedDelay ex (context/athlete-fn
                                 #(try (let [n (claude/poll-batches! ds)]
                                         (when (pos? n) (println "Collected" n "batch result(s)")))
                                       (catch Throwable e (println "Batch check failed:" (ex-message e)))))
                             0 60 java.util.concurrent.TimeUnit/SECONDS)
    (reset! batch-poller ex)))

(defonce update-checker (atom nil))

(declare log-stream log-to-file!)

(defn- start-update-checker!
  "Twice a day: the installed app looks for a newer release, and a log file
  is trimmed."
  []
  (let [ex (java.util.concurrent.Executors/newSingleThreadScheduledExecutor)]
    (.scheduleAtFixedRate ex #(coach-app/check-for-update!) 0 12
                          java.util.concurrent.TimeUnit/HOURS) ; installed app only
    ;; app.log stays open while the app runs: reopen it, trimmed
    (.scheduleAtFixedRate ex #(when @log-stream (try (log-to-file!) (catch Throwable _)))
                          12 12 java.util.concurrent.TimeUnit/HOURS)
    (reset! update-checker ex)))

(defonce model-checker (atom nil))

(defn- check-models!
  "Is there a newer Claude model in any line (models/check!)? Not asked without an API key. Never throws."
  []
  (try (when (claude/api-key?) (models/check! claude/list-models claude/request))
       (catch Throwable e (println "Checking for new Claude models failed:" (ex-message e)))))

(defn- start-model-checker!
  "check-models! shortly after the start and then once a day."
  []
  (let [ex (java.util.concurrent.Executors/newSingleThreadScheduledExecutor)]
    (.scheduleAtFixedRate ex (context/athlete-fn check-models!)
                          5 (* 24 60) java.util.concurrent.TimeUnit/MINUTES)
    (reset! model-checker ex)))

(def sync-every-hours 2)

(defn- due-for-sync? []
  (let [hour (.getHour (java.time.LocalTime/now))
        last (some-> (:finished_at @jobs/sync-state) java.time.Instant/parse)]
    (and (<= 6 hour 21)
         (not (:running @jobs/sync-state))
         (or (nil? last)
             (.isBefore last (.minus (java.time.Instant/now) (java.time.Duration/ofHours sync-every-hours)))))))

(defn- start-background-sync!
  "Checks every 15 minutes; syncs when the last sync is over 2 h old (06-22 h)."
  [ds]
  (let [ex (java.util.concurrent.Executors/newSingleThreadScheduledExecutor)]
    (.scheduleAtFixedRate ex (context/athlete-fn #(try (when (due-for-sync?) (jobs/run-sync! ds)) (catch Throwable _)))
                          15 15 java.util.concurrent.TimeUnit/MINUTES)
    (reset! scheduler ex)))

(defn start!
  "Starts the API on 127.0.0.1:`port`. With :sync? true (the default) an
  incremental sync runs in the background on startup."
  ([] (start! {}))
  ([{:keys [port sync?] :or {port 8080 sync? true}}]
   (reset! current-port port)
   (reset! syncing? sync?)
   (let [ds (doto (db/datasource) db/migrate!)]
     (token/ensure!) ; the loopback token exists before the first page load
     (reset! server (jetty/run-jetty (app ds) {:port port :host "127.0.0.1" :join? false :max-threads 16}))
     (println (str "Dashboard on http://127.0.0.1:" port "/"))
     (println (auth/describe (auth/status ds)))
     (jobs/load-sync-state! ds)
     (costs/use-db! ds)
     (ai/use-db! ds)
     (translate/use-db! ds)
     (let [lang (db/get-state ds :lang)]
       (reset! i18n/lang (if (i18n/language-ids lang) lang "en")))
     ;; Claude's older texts, and any translation that failed, in every language
     (when (claude/api-key?)
       (claude/translate-soon!)
       ;; blocks for sessions planned before sessions had them (once)
       (planner/structure-once! ds))
     (let [n (costs/import-earlier! ds)]
       (when (pos? n) (println "Imported" n "earlier Claude requests into the cost log")))
     ;; heatmap tracks for activities synced before the Map tab existed (once)
     (future (try (let [n (analysis/ensure-tracks! ds)]
                    (when (pos? n) (println "Heatmap tracks computed for" n "activities")))
                  (catch Throwable e (println "Heatmap tracks failed:" (ex-message e)))))
     ;; peaks for activities from before peak bagging existed (and any tiles still missing)
     (jobs/peaks-soon! ds)
     ;; climbs, routes and best efforts of activities from before they were looked for
     (jobs/looking-back-soon! ds)
     (start-batch-poller! ds)
     (when-not @update-checker (start-update-checker!)) ; once, however many athletes
     (swap! started-athletes #(vec (distinct (conj % (context/athlete)))))
     (share-site/start! ds #(deref started-athletes)) ; one for all athletes, only where sharing is set up
     (when sync?
       (jobs/run-sync! ds)
       (start-background-sync! ds)
       ;; the models are shared by all athletes: one check, as the main athlete
       (when-not (or (context/athlete) @model-checker) (start-model-checker!)))
     @server)))

(defn- stop-athlete! []
  (when-let [ex @scheduler] (.shutdownNow ex) (reset! scheduler nil))
  (when-let [ex @batch-poller] (.shutdownNow ex) (reset! batch-poller nil))
  (when-let [s @server] (.stop s) (reset! server nil)))

(defn stop!
  "Stops the dashboard of every athlete this app started."
  []
  (when-let [ex @update-checker] (.shutdownNow ex) (reset! update-checker nil))
  (when-let [ex @model-checker] (.shutdownNow ex) (reset! model-checker nil))
  (doseq [a @started-athletes] (context/with-athlete a stop-athlete!))
  (stop-athlete!) ; started without start! (tests)
  (reset! started-athletes [])
  (share-site/stop!)
  (routing/stop!))

(defn- open-browser!
  "Opens `url` in the default browser."
  [url]
  (try
    (.start (ProcessBuilder. ^java.util.List
                             (cond (paths/windows?) ["rundll32" "url.dll,FileProtocolHandler" url]
                                   (str/includes? (str/lower-case (System/getProperty "os.name")) "mac") ["open" url]
                                   :else ["xdg-open" url])))
    (catch Exception e (println "Couldn't open the browser:" (ex-message e) "- open" url))))

(defn- running?
  "Whether the dashboard already answers on `port`."
  [port]
  (try
    (let [url (java.net.URL. (str "http://127.0.0.1:" port "/api/lang"))
          c   (doto ^java.net.HttpURLConnection (.openConnection url)
                (.setConnectTimeout 1000) (.setReadTimeout 3000))]
      (= 200 (.getResponseCode c)))
    (catch Exception _ false)))

(defonce ^:private log-stream (atom nil))

(defn- log-to-file!
  "Started from a shortcut there is no terminal: output goes to app.log in
  the data folder. Called again when the data folder changes."
  []
  (when-let [old @log-stream] (.close ^java.io.PrintStream old)) ; closed first: Windows can't trim an open file
  (let [f  (io/file (paths/data-file "app.log"))
        _  (io/make-parents f)
        _  (paths/trim-log! f)
        ps (java.io.PrintStream. (java.io.FileOutputStream. f true) true "UTF-8")
        ;; a server with several athletes logs in one file: their lines say whose they are
        w  (java.io.PrintWriter.
            (context/prefixing-writer (java.io.OutputStreamWriter. ps java.nio.charset.StandardCharsets/UTF_8))
            true)]
    (System/setOut ps)
    (System/setErr ps)
    (alter-var-root #'*out* (constantly w))
    (alter-var-root #'*err* (constantly w))
    (reset! log-stream ps)
    (println (str "\n--- " (java.time.LocalDateTime/now) " " (coach-app/version) " ---"))))

(defn- start-app!
  "Takes the data folder (one app per folder), does what the last run left
  pending (restore, move the data), then starts the dashboard."
  [opts log?]
  (when-not (paths/lock-data-dir! 30000)
    (throw (ex-info (str "The data folder " (paths/data-dir) " is in use by another Garmin Coach. Quit that one first.")
                    {})))
  (coach-app/apply-pending! (fn [f] (backup/restore! (doto (db/datasource) db/migrate!) f))
                            {:after-switch (when log? log-to-file!)})
  (paths/private-at-start!) ; the folder a pending action may have switched to
  (start! opts))

(defn- start-athletes!
  "One app for all the athletes of athletes.edn (coach.paths/server-athletes):
  each gets its own port, data folder, database and jobs. An athlete that
  can't start is reported and the others go on. Returns how many started."
  [athletes opts]
  (count (filter true?
                 (for [{:keys [name port]} athletes]
                   (context/with-athlete
                     name
                     #(try (start-app! (assoc opts :port port) (nil? name))
                           true
                           (catch Throwable e
                             (println "Couldn't start" (or name "the first athlete") "-" (ex-message e))
                             false)))))))

(defn -main
  "clojure -M -m coach.api [port] [--no-sync] [--open | --background | --server]

  --open is what the app shortcut runs: it starts the dashboard unless it is
  already running, logs to app.log in the data folder and opens it in the
  browser. --background does the same without the browser (starting with
  the computer, restarts). --server (or COACH_SERVER=1) is the server
  install under systemd (docs/server.md): logs to app.log, and exits on a
  failed start or a restart, for systemd to start it again. With an
  athletes.edn in the app folder (and no $COACH_INSTANCE) it serves all
  those athletes, each on their own port, from this one process."
  [& args]
  (when (some #{"--server"} args) (paths/use-server-mode! true))
  (let [port (or (some parse-long args) 8080)
        url  (str "http://127.0.0.1:" port "/")
        bg?  (some #{"--background"} args)
        shortcut? (or bg? (some #{"--open"} args))
        open! #(when-not bg? (open-browser! url))
        opts {:port port :sync? (not (some #{"--no-sync"} args))}]
    (cond
      (paths/server?)
      (do (log-to-file!)
          (println "Server mode; allowed hosts:" (str/join ", " (sort (paths/allowed-hosts))))
          (try (if-let [athletes (and (nil? (paths/instance)) (paths/server-athletes))]
                 (when (zero? (start-athletes! athletes opts))
                   (throw (ex-info "No athlete could start." {})))
                 (start-app! opts true))
               (catch Throwable e
                 (println "Couldn't start:" (ex-message e))
                 (System/exit 1))))

      (not shortcut?)
      (start-app! opts false)

      :else
      (if (running? port)
        (do (open!) (System/exit 0))
        (do (log-to-file!)
            (try (start-app! opts true)
                 (catch Throwable e
                   ;; e.g. a second click while the first is still starting
                   (println "Couldn't start:" (ex-message e))
                   (if (some (fn [_] (Thread/sleep 1000) (running? port)) (range 60))
                     (do (open!) (System/exit 0))
                     (System/exit 1))))
            (open!))))))
