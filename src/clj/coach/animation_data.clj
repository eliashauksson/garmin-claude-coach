(ns coach.animation-data
  "DB glue for the animations of a time frame (coach.animation)."
  (:require [clojure.data.json :as json]
            [coach.analysis :as analysis]
            [coach.animation :as animation]
            [coach.db :as db]
            [coach.overview :as overview]
            [coach.track :as track]))

(defn- tracks
  "The GPS tracks of a time frame, {activity-id segments}."
  [ds from to]
  (into {} (map (fn [{:keys [id track]}] [id (not-empty (mapv track/decode (json/read-str track)))]))
        (db/query ds ["SELECT a.id, m.track FROM activities a JOIN activity_metrics m ON m.activity_id = a.id
                       WHERE a.date BETWEEN ? AND ? AND m.track IS NOT NULL" from to])))

(defn animation
  "What `/api/animation` answers (`animation/answer`). Without `from` the time frame begins with the first activity.
  It never begins before that one's year, or a mistyped date would give centuries of empty groups."
  [ds from to]
  (let [oldest (or (:date (first (db/query ds ["SELECT min(date) AS date FROM activities"]))) to)
        from   (if from (last (sort [from (str (subs oldest 0 4) "-01-01")])) oldest)
        gps    (tracks ds from to)]
    (animation/answer from to
                      (map #(assoc (overview/activity %) :climb_m (:elev_gain_m %) :segments (gps (:id %)))
                           (analysis/activities ds {:from from :to to})))))
