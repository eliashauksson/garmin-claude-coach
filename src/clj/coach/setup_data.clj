(ns coach.setup-data
  "The DB glue of coach.setup: what is set up already, the athlete's answers (JSON in their `state`), and a season plan
  that waits until the weeks it builds on are loaded."
  (:require [clojure.data.json :as json]
            [coach.athlete :as athlete]
            [coach.athlete-chat :as athlete-chat]
            [coach.auth :as auth]
            [coach.claude :as claude]
            [coach.coros-auth :as coros-auth]
            [coach.cycle-data :as cycle-data]
            [coach.db :as db]
            [coach.eating-data :as eating-data]
            [coach.i18n :refer [t]]
            [coach.paths :as paths]
            [coach.plan :as plan]
            [coach.season-plan :as season-plan]
            [coach.setup :as setup]
            [coach.strength-data :as strength-data]
            [coach.stretching-data :as stretching-data]
            [coach.sync :as sync]))

(defonce ^:private change-lock (Object.))

(defn- kept [ds] (db/state-json ds :setup))
(defn- keep! [ds m] (db/set-state! ds :setup (json/write-str m)))

(defn status "nil while the athlete never saw the setup." [ds] (:status (kept ds)))

(defn- weeks-loaded?
  "Whether the weeks a season plan builds on are there. Without Garmin nothing more will come."
  [ds]
  (or (not (auth/connected?)) (sync/plan-weeks-loaded? ds)))

(defn overview
  "The :setup of /api/sync: what exists already and what the athlete answered (coach.setup)."
  [ds]
  (let [{:keys [status marks hidden plan plan_error]} (kept ds)
        {:keys [sex cycle_tracking]} (cycle-data/profile ds)]
    {:garmin  (auth/connected?)
     :coros   (coros-auth/connected?)
     :claude  (claude/api-key?)
     :admin   (nil? (paths/instance))
     :synced  (some? (db/get-state ds :synced_through))
     :history (sync/history-complete? ds)
     :weeks   (weeks-loaded? ds)
     :athlete (some? (athlete/content))
     :season  (some? (plan/latest-season-plan ds "ready"))
     :season_running (some? (plan/latest-season-plan ds "running"))
     :plan_waits (= "waits" plan)
     :plan_error plan_error
     :strength (some? (strength-data/active ds))
     :eating  (eating-data/on? ds)
     :woman   (= "FEMALE" sex)
     :cycle   (boolean cycle_tracking)
     :no_stretching (boolean (:off (stretching-data/prefs ds)))
     :gear    (some? (first (db/query ds ["SELECT 1 AS x FROM gear LIMIT 1"])))
     :status status :marks (or marks {}) :hidden (boolean hidden)}))

(defn change!
  "One answer of the page (`setup/after`). Declining stretching also keeps routines out of the planned weeks. Wanting
  them, or taking the refusal back, lets them in again; \"later\" leaves what was chosen on the Stretching page."
  [ds {:keys [step mark] :as change}]
  (locking change-lock
    (let [before (kept ds)
          after  (or (setup/after before change) (throw (ex-info (t "Unknown answer.") {:change change})))]
      (when (and (= "stretching" step) (or (#{"no" "done"} mark) (= "no" (setup/mark before step))))
        (stretching-data/change! ds {:change "off" :on (= "no" mark)}))
      (keep! ds after)))
  (overview ds))

(defn- planned? "Whether there is a season plan, or one is being drafted."
  [ds]
  (some #(plan/latest-season-plan ds %) ["ready" "running"]))

(defn request-plan!
  "The athlete wants the season plan: drafted now if the weeks it builds on are loaded or they don't want to wait
  (`now?`), else by `weeks-arrived!`. What would keep Claude from drafting is said at once. A plan that exists stays:
  the setup offers none then, so the page that asked was out of date, and a second one would cost money."
  [ds now?]
  (claude/api-key)
  (claude/principles)
  ;; the goal of a file that was just uploaded or written is in its overview, which Claude may still be writing
  (athlete-chat/await-summary!)
  (season-plan/target!)
  (locking change-lock
    (if (or now? (planned? ds) (weeks-loaded? ds))
      (do (keep! ds (dissoc (kept ds) :plan :plan_error))
          (when-not (planned? ds) (season-plan/draft! ds)))
      (keep! ds (-> (kept ds) (dissoc :plan_error) (assoc :plan "waits")))))
  (overview ds))

(defn- waits? [ds] (= "waits" (:plan (kept ds))))

(defn plan-asked-elsewhere!
  "The athlete has a season plan drafted on another page: nothing waits any more, and an earlier refusal is past."
  [ds]
  (locking change-lock
    (when (some (kept ds) [:plan :plan_error]) (keep! ds (dissoc (kept ds) :plan :plan_error)))))

(defn weeks-arrived!
  "Called by the history load and after a sync: drafts the season plan that waits, once the weeks of `sync/plan-weeks`
  are there. The wish stays until then, also over a restart; what keeps the plan from being made is kept for the page.
  A plan that exists by then stays, and the wish ends."
  [ds]
  (when (and (waits? ds) (weeks-loaded? ds))
    (try (athlete-chat/await-summary!)
         (locking change-lock
           ;; without Claude's overview the goal isn't known, though the file may name it: again after the next sync
           (when (and (waits? ds) (or (athlete/summary) (not (athlete/content))))
             (when-not (planned? ds)
               (season-plan/target!)
               (season-plan/draft! ds))
             (keep! ds (dissoc (kept ds) :plan))))
         (catch clojure.lang.ExceptionInfo e ; the file or the goal in it was removed meanwhile
           (locking change-lock
             (keep! ds (-> (kept ds) (dissoc :plan) (assoc :plan_error (ex-message e)))))))))

(defn load-history?
  "Whether to go on with the history after a sync, without a click: for whoever came through the guided setup, or whose
  season plan waits for it."
  [ds]
  (and (or (status ds) (waits? ds)) (not (sync/history-loaded? ds))))
