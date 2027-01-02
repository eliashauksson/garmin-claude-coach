(ns coach.push
  "Sends one planned workout or one planned route to the athlete's watch
  (Garmin) or bike computer (COROS). The only place the app writes to either:
  only when the athlete presses the button, never during a sync. The workout
  lands in the Garmin Connect calendar / the COROS schedule and reaches the
  device at its next sync. What was sent is kept on the planned workout, so
  sending again replaces it instead of piling up copies.

  A route becomes a private course in Garmin Connect, queued for the device,
  or lands in the COROS app's route library. COROS can neither replace nor
  delete one through its connector."
  (:require [clojure.data.json :as json]
            [coach.api.jobs :as jobs]
            [coach.auth :as auth]
            [coach.coros-auth :as coros-auth]
            [coach.coros-mcp :as coros]
            [coach.db :as db]
            [coach.device-course :as course]
            [coach.device-workout :as dw]
            [coach.garmin-courses :as courses]
            [coach.garmin-mcp :as garmin]
            [coach.i18n :refer [t]]
            [coach.plan :as plan]
            [coach.plan-rules :as rules]
            [coach.season :as season])
  (:import (java.time Instant)))

(defn- kind [w] (get-in rules/sessions [(:session_id w) :kind]))

(defn- loaded
  "Workout `id` with its :kind, or an error."
  [ds id]
  (let [w (plan/workout ds id)]
    (when-not w (throw (ex-info (t "Workout not found.") {})))
    (assoc w :kind (kind w))))

(defn- reason-message [reason service]
  (let [device (if (= :garmin service) "Garmin" "Coros")]
    (case reason
      :not-planned (t "Only planned sessions can be sent.")
      :past        (t "This session's day has passed.")
      :unsupported (t "{0} can't receive this kind of session." device)
      :too-far     (t "Coros takes workouts up to {0} days ahead." dw/coros-max-days)
      (t "Not sent."))))

(defn- check! [w service]
  (when-let [reason (dw/sendable w service (season/today))]
    (throw (ex-info (reason-message reason service) {:reason reason}))))

(defn info
  "For the workout's page: per device, why it can't be sent (:reason, or nil)
  and what was sent (:sent_at, :changed after an edit; COROS also :date)."
  [w]
  (let [w (assoc w :kind (kind w))
        sent (fn [at] (when at {:sent_at at :changed (pos? (compare (str (:updated_at w)) at))}))]
    {:garmin (merge {:reason (or (dw/sendable w :garmin (season/today))
                                 (when-not (auth/connected?) :not-connected))}
                    (sent (:garmin_sent_at w)))
     :coros  (merge {:reason (or (dw/sendable w :coros (season/today))
                                 (when-not (coros-auth/connected?) :not-connected))
                     :date   (:coros_date w)}
                    (sent (:coros_sent_at w)))}))

(defn- now [] (str (Instant/now)))

(defn- exclusive
  "Runs `f` as the athlete's one Garmin session, or sends a route to COROS:
  refused while a sync runs, and a sync can't start meanwhile."
  [f]
  (let [[old _] (swap-vals! jobs/sync-state #(if (:running %) % (assoc % :running true :job "push")))]
    (when (:running old)
      (throw (ex-info (t "A sync is running. Try again when it is done.") {:kind :busy})))
    (try (f)
         (finally (swap! jobs/sync-state assoc :running false :job nil)))))

(defn garmin!
  "Sends workout `id` to Garmin Connect (a library workout, scheduled on its
  date). A workout sent before is deleted first. Returns the workout."
  [ds id]
  (let [w (loaded ds id)]
    (check! w :garmin)
    (when-not (auth/connected?) (throw (ex-info (t "Garmin isn't connected. Connect it in Settings.") {:kind :auth})))
    (exclusive
     (fn []
       (let [client (garmin/start-writer!)]
         (try
           (when-let [old (:garmin_workout_id w)]
             (try (garmin/call-write client "delete_workout" {"workout_id" old "confirm" true})
                  (catch Throwable e (println "Garmin: old workout" old "not deleted:" (ex-message e)))))
           (let [up (garmin/call-write client "upload_workout" {"workout_data" (dw/garmin-workout w)})
                 wid (some-> (:workout_id up) long)]
             (when-not wid
               (throw (ex-info (t "Garmin didn't say which workout it made.") {:kind :garmin})))
             (garmin/call-write client "schedule_workout" {"workout_id" wid "calendar_date" (:date w)})
             (plan/mark-sent! ds id {:garmin_workout_id wid :garmin_sent_at (now)}))
           (finally (garmin/stop! {:client client}))))))
    (plan/workout ds id)))

(defn coros!
  "Sends workout `id` to the COROS schedule on its date. Sent before on the
  same date: that one is updated. Sent before on another date: COROS can't
  move or delete it through the connector, so a new one is made and :old_left
  names the date of the old one. Returns the workout (with :old_left)."
  [ds id]
  (let [w (loaded ds id)]
    (check! w :coros)
    (let [client  (coros/connect!)
          course  (dw/coros-course w (get-in rules/sessions [(:session_id w) :label]))
          date    (dw/coros-date (:date w))
          old-id  (:coros_id_in_plan w)
          same?   (and old-id (= (:coros_date w) (:date w)))]
      (try
        (let [answer (if same?
                       (coros/call-write client "updateScheduledWorkout"
                                         {"date" date "idInPlan" old-id "course" course})
                       (coros/call-write client "createScheduledWorkout" {"date" date "course" course}))
              new-id (or (coros/id-in-plan answer) (when same? old-id))]
          (plan/mark-sent! ds id {:coros_id_in_plan new-id :coros_date (:date w) :coros_sent_at (now)})
          (cond-> (plan/workout ds id)
            (and old-id (not same?)) (assoc :old_left (:coros_date w))))
        (finally (coros/stop! {:client client}))))))

;; ---------------------------------------------------------------------------
;; Planned routes (coach.routes)

(defn route-services
  "For the route builder: per service, why nothing can be sent (:reason, or nil), and the Garmin device courses go to."
  [ds]
  {:garmin {:reason (when-not (auth/connected?) :not-connected) :device (db/state-json ds :course-device)}
   :coros  {:reason (when-not (coros-auth/connected?) :not-connected)}})

(defn- pick-device!
  "The device a course goes to: the one asked for, the one chosen before, or the only one there is. {:choose devices}
  when the athlete has to say (`device-id` 0: wants to; or the one asked for is gone), none of them when no device takes
  courses any more; {} when none does and none was asked for."
  [ds client device-id]
  (let [devices (filterv :courses (:devices (courses/call! client "devices" {})))
        chosen  (or device-id (:id (db/state-json ds :course-device)))
        device  (or (first (filter #(= chosen (:id %)) devices))
                    (when (and (nil? device-id) (= 1 (count devices))) (first devices)))]
    (cond device        (let [d (assoc (select-keys device [:id :name]) :others (< 1 (count devices)))]
                          (db/set-state! ds :course-device (json/write-str d))
                          {:device d})
          (seq devices) {:choose (mapv #(select-keys % [:id :name]) devices)}
          device-id     (do (db/set-state! ds :course-device nil) {:choose []})
          :else         {})))

(defn- garmin-unsure
  "An error while the course was made, for the athlete: unless Garmin said no, it may have the course all the same."
  [e]
  (if (or (#{:auth :rate-limit} (:kind (ex-data e))) (re-find #"(API Error|HTTP) 4\d\d" (str (ex-message e))))
    e
    (ex-info (t "Connection lost. The route may already be in Garmin Connect. Check there before sending it again.")
             (ex-data e) e)))

(defn- coros-unsure
  "The same for COROS, whose connector tells a broken connection (its error is the cause) from a refusal."
  [e]
  (if (some #{:timeout :unreachable :server-error} [(:kind (ex-data e)) (:kind (ex-data (ex-cause e)))])
    (ex-info (t "Connection lost. The route may already be in the Coros app. Check there before sending it again.")
             (ex-data e) e)
    e))

(defn- quietly
  "What `f` returns, or nil when it fails, which is only logged."
  [what f]
  (try (f) (catch Throwable e (println "Garmin:" what "failed:" (ex-message e)))))

(defn garmin-route!
  "Sends the saved `route` to Garmin Connect as a private course and queues it for a device (`device-id`, or see
  `pick-device!`). The course sent before is deleted once the new one is there. Returns {:choose devices} when nothing
  was sent because the athlete has to pick one, else {:device :queued :old_left}: not queued, it waits in Garmin
  Connect."
  [ds {:keys [id garmin_course_id] :as route} device-id]
  (when-not (auth/connected?) (throw (ex-info (t "Garmin isn't connected. Connect it in Settings.") {:kind :auth})))
  (let [began (now)] ; the route may be changed while it is sent
    (exclusive
     (fn []
       (let [client (courses/start!)]
         (try
           (let [{:keys [device choose]} (pick-device! ds client device-id)]
             (if choose
               {:choose choose}
               (let [new-id (:course_id (try (courses/call! client "create" {:course (course/garmin-course route)})
                                             (catch clojure.lang.ExceptionInfo e (throw (garmin-unsure e)))))]
                 (when-not new-id
                   (throw (ex-info (t "Garmin didn't identify the course. Check Garmin Connect before sending the route again.")
                                   {:kind :garmin})))
                 (db/mark-route-sent! ds id {:garmin_course_id new-id :garmin_sent_at began})
                 (let [queued?  (when device
                                  (quietly "queueing a course"
                                           #(:queued (courses/call! client "queue"
                                                                    {:course_id new-id :device_id (:id device)
                                                                     :name (:name route)}))))
                       deleted? (when garmin_course_id
                                  (quietly "deleting the earlier course"
                                           #(:deleted (courses/call! client "delete" {:course_id garmin_course_id}))))]
                   {:device device :queued (boolean queued?)
                    :old_left (boolean (and garmin_course_id (not deleted?)))}))))
           (finally (courses/stop! client))))))))

(defn coros-route!
  "Sends the saved `route` to the route library of the COROS app. A copy sent before may still be there (:old_left):
  only the athlete can delete one."
  [ds {:keys [id coros_sent_at] :as route}]
  (let [began (now)] ; the route may be changed while it is sent
    (exclusive
     (fn []
       (let [client  (coros/connect!)
             refuse! (fn [why e]
                       (throw (case why
                                :known   (ex-info (t "Coros already has this route. Delete it in the Coros app to send it again.")
                                                  {:kind :known} e)
                                :refused (ex-info (t "Coros didn't accept the route.") {:kind :coros} e)
                                :unsure  (coros-unsure (ex-info "COROS sent no answer" {:kind :server-error})))))]
         (try
           (let [answer (try (coros/call-write client "uploadRouteFile" (course/coros-file route))
                             (catch clojure.lang.ExceptionInfo e
                               (when (= :known (course/coros-refusal (ex-message e))) (refuse! :known e))
                               (throw (coros-unsure e)))
                             (catch Exception _ nil))] ; an answer that broke off can't be read
             (when-let [why (course/coros-refusal answer)] (refuse! why nil))
             (db/mark-route-sent! ds id {:coros_sent_at began})
             {:old_left (some? coros_sent_at)})
           (finally (coros/stop! {:client client}))))))))
