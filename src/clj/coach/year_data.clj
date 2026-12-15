(ns coach.year-data
  "DB glue for the year in review (coach.year)."
  (:require [clojure.data.json :as json]
            [coach.analysis :as analysis]
            [coach.db :as db]
            [coach.overview :as overview]
            [coach.peaks :as peaks]
            [coach.track :as track]
            [coach.year :as year]))

(defn years
  "The years with activities, newest first."
  [ds]
  (mapv (comp parse-long :year)
        (db/query ds ["SELECT DISTINCT substr(date, 1, 4) AS year FROM activities
                       WHERE date IS NOT NULL ORDER BY year DESC"])))

(defn- activities
  "The activities of a span as the overview uses them, with their climb."
  [ds {:keys [from to]}]
  (mapv #(assoc (overview/activity %) :climb_m (:elev_gain_m %))
        (analysis/activities ds {:from from :to to})))

(def ^:private gps-sql
  "The activities of a span (two parameters) with a GPS track."
  "FROM activities a JOIN activity_metrics m ON m.activity_id = a.id
   WHERE a.date BETWEEN ? AND ? AND m.track IS NOT NULL AND m.track <> '[]'")

(defn tracks
  "What `/api/year/:year/tracks` answers: the year's GPS tracks as a drawing (`year/drawing`), {} without any."
  [ds year today]
  (let [{:keys [from to]} (year/span year today)]
    (or (year/drawing
         (for [{:keys [sport track]} (db/query ds [(str "SELECT a.sport, m.track " gps-sql
                                                        " ORDER BY a.start_time_local, a.id") from to])]
           {:family (overview/family sport) :segments (mapv track/decode (json/read-str track))}))
        {})))

(defn- track-count
  "{:activities n} with a GPS track in the span, nil for none."
  [ds {:keys [from to]}]
  (let [n (:n (first (db/query ds [(str "SELECT count(*) AS n " gps-sql) from to])))]
    (when (pos? n) {:activities n})))

(defn- summits
  "The year's peaks (`year/peaks`): visible ones, as on the Peaks page. Only the peaks visited in the span
  or in `before` are asked for; the shared database isn't opened when there are none."
  [ds span before]
  (let [visits (db/query ds ["SELECT peak_id, date FROM summits WHERE source <> 'dismissed' AND date <= ?" (:to span)])
        since  (:from (or before span))
        ids    (distinct (map :peak_id (remove #(neg? (compare (:date %) since)) visits)))]
    (year/peaks span before visits
                (into {} (map (juxt :id identity)) (peaks/peaks-by-ids ids peaks/min-prominence)))))

(defn summary
  "Everything `/api/year/:year` answers: the year's numbers as of `today`, and
  the years there are. A year with activities also gets the number of its GPS
  tracks (the lines are in `tracks`) and its peaks, where it has any.

  The year before is compared only when the athlete's records begin before it:
  a year they begin in is not whole, and any change from it would mislead."
  [ds year today]
  (let [span    (year/span year today)
        all     (years ds)
        before  (when (some #(< % (dec year)) all) (year/span-before span))
        answer  (year/summary span (activities ds span) (if before (activities ds before) []))
        gps     (when (:totals answer) (track-count ds span))
        reached (when (:totals answer) (summits ds span before))]
    (cond-> (assoc answer :years all)
      gps     (assoc :tracks gps)
      reached (assoc :peaks reached))))
