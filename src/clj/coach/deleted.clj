(ns coach.deleted
  "Activities the athlete deleted: only here, never in Garmin Connect or COROS. The row moves from `activities` to
  `deleted_activities`, so whatever joins `activities` leaves it out. What belongs to it (recording, laps, feedback,
  gear, plan link, climbs, summits) stays under its id, for bringing it back; a query that reads such a table without
  `activities` adds `kept`. The sync looks here too (coach.sync.sources) and doesn't store it again."
  (:require [clojure.string :as str]
            [coach.analysis :as analysis]
            [coach.db :as db]
            [next.jdbc :as jdbc]))

(defn kept
  "SQL: the row's `column` isn't a deleted activity (a null one isn't either)."
  [column]
  (str "NOT EXISTS (SELECT 1 FROM deleted_activities WHERE id = " column ")"))

(def ^:private columns (str/join ", " (map name db/activity-cols)))

(defn- move!
  "Moves the row of activity `id` from one table to the other. Whether there was one."
  [ds id from to more]
  (jdbc/with-transaction [tx ds]
    (let [there? (boolean (seq (db/query tx [(str "SELECT 1 AS x FROM " from " WHERE id = ?") id])))]
      (when there?
        (jdbc/execute! tx (into [(str "INSERT OR REPLACE INTO " to " (" (str/join ", " (cons columns (keys more))) ") "
                                      "SELECT " (str/join ", " (cons columns (repeat (count more) "?")))
                                      " FROM " from " WHERE id = ?")]
                                (concat (vals more) [id])))
        (jdbc/execute! tx [(str "DELETE FROM " from " WHERE id = ?") id]))
      there?)))

(defn delete!
  "Takes activity `id` out of the app. False when there is none."
  [ds id]
  (let [done? (move! ds id "activities" "deleted_activities" {"deleted_at" (str (java.time.Instant/now))})]
    ;; the estimated FTP may have come from it
    (when done? (analysis/update-eftp! ds))
    done?))

(defn restore!
  "Brings activity `id` back, with everything that belongs to it; `looking-back/update!` is still to run. False when it
  isn't a deleted one."
  [ds id]
  (let [done? (move! ds id "deleted_activities" "activities" {})]
    (when done?
      ;; thresholds or scoring rules may have changed meanwhile
      (analysis/compute-metrics! ds [id])
      ;; climbs and routes found meanwhile don't have it: coach.looking-back looks at it again
      (jdbc/execute! ds ["UPDATE activity_metrics SET efforts_checked = NULL WHERE activity_id = ?" id])
      (analysis/update-eftp! ds))
    done?))

(defn all
  "The deleted activities, the last one deleted first."
  [ds]
  (db/query ds ["SELECT id, date, name, sport, distance_m, duration_s, deleted_at FROM deleted_activities
                 ORDER BY deleted_at DESC, id DESC"]))
