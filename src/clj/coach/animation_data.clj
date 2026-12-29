(ns coach.animation-data
  "DB glue for the animations of a time frame (coach.animation)."
  (:require [clojure.data.json :as json]
            [coach.analysis :as analysis]
            [coach.animation :as animation]
            [coach.db :as db]
            [coach.overview :as overview]
            [coach.track :as track]))

(defn- tracks
  "The GPS tracks of a time frame, {activity-id {:segments :town}}; the town is where it began, by Garmin."
  [ds from to]
  (into {} (map (fn [{:keys [id track town]}]
                  [id {:segments (not-empty (mapv track/decode (json/read-str track))) :town town}]))
        (db/query ds ["SELECT a.id, m.track, json_extract(a.raw, '$.locationName') AS town
                       FROM activities a JOIN activity_metrics m ON m.activity_id = a.id
                       WHERE a.date BETWEEN ? AND ? AND m.track IS NOT NULL" from to])))

(defn- answer
  "What `f` makes of the time frame's activities. Without `from` it begins with the first activity.
  It never begins before that one's year, or a mistyped date would give centuries of empty groups."
  [f ds from to]
  (let [oldest (or (:date (first (db/query ds ["SELECT min(date) AS date FROM activities"]))) to)
        from   (if from (last (sort [from (str (subs oldest 0 4) "-01-01")])) oldest)
        gps    (tracks ds from to)]
    (f from to
       (map #(merge (overview/activity %) {:climb_m (:elev_gain_m %)} (gps (:id %)))
            (analysis/activities ds {:from from :to to})))))

(defn animation "What `/api/animation` answers; `from` may be nil." [ds from to] (answer animation/answer ds from to))
(defn places "What `/api/animation/places` answers; `from` may be nil." [ds from to]
  (answer animation/places ds from to))
