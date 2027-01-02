(ns coach.year-data
  "DB glue for the year in review (coach.year)."
  (:require [clojure.data.json :as json]
            [coach.analysis :as analysis]
            [coach.db :as db]
            [coach.deleted :as deleted]
            [coach.overview :as overview]
            [coach.peaks :as peaks]
            [coach.plan :as plan]
            [coach.sport :as sport]
            [coach.track :as track]
            [coach.year :as year]))

(defn years
  "The years with activities, newest first."
  [ds]
  (mapv (comp parse-long :year)
        (db/query ds ["SELECT DISTINCT substr(date, 1, 4) AS year FROM activities
                       WHERE date IS NOT NULL ORDER BY year DESC"])))

(defn- activities
  "The activities of a span as the overview uses them, with their climb, TSS, RPE and best
  power ({seconds watts}, nil without)."
  [ds {:keys [from to]}]
  (mapv #(assoc (overview/activity %)
                :climb_m (:elev_gain_m %)
                :tss     (:tss %)
                :rpe     (analysis/effective-rpe %)
                :power   (some-> (get-in % [:peaks :power]) not-empty (update-keys (comp parse-long name))))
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
           {:family (sport/family sport) :segments (mapv track/decode (json/read-str track))}))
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
  (let [visits (db/query ds [(str "SELECT peak_id, date FROM summits WHERE source <> 'dismissed' AND date <= ? AND "
                                  (deleted/kept "summits.activity_id")) (:to span)])
        since  (:from (or before span))
        ids    (distinct (map :peak_id (remove #(neg? (compare (:date %) since)) visits)))]
    (year/peaks span before visits
                (into {} (map (juxt :id identity)) (peaks/peaks-by-ids ids peaks/min-prominence)))))

(defn- eftp
  "The app's FTP estimates up to the span's end. An FTP from Garmin isn't one."
  [ds {:keys [to]}]
  (db/query ds ["SELECT valid_from AS date, value FROM thresholds
                 WHERE sport = 'bike' AND kind = 'ftp' AND source = 'estimate' AND valid_from <= ?
                 ORDER BY valid_from" to]))

(defn- vo2
  "The running VO2 max of the days it was measured, up to the span's end: a carried-forward row only repeats one."
  [ds {:keys [to]}]
  (db/query ds ["SELECT date, value FROM vo2max
                 WHERE sport = 'running' AND carried_forward = 0 AND date <= ? ORDER BY date" to]))

(defn- predictions [ds {:keys [from to]}]
  (db/query ds ["SELECT date, t5k, t10k, thalf, tmar FROM race_predictions
                 WHERE date BETWEEN ? AND ? ORDER BY date" from to]))

(defn- wellness [ds {:keys [from to]}]
  (db/query ds ["SELECT date, sleep_s, sleep_score, rhr, hrv_avg, steps FROM daily_wellness
                 WHERE date BETWEEN ? AND ? ORDER BY date" from to]))

(defn- coach-counts
  "How many plan adjustments made in the span had a change accepted, and how many of its activities have a
  coach's note."
  [ds {:keys [from to]}]
  (let [n (fn [sql] (:n (first (db/query ds [sql from to]))))]
    {:adjustments (n "SELECT count(*) AS n FROM plan_proposals p
                      WHERE p.kind = 'adjust' AND substr(p.created_at, 1, 10) BETWEEN ? AND ?
                        AND EXISTS (SELECT 1 FROM proposal_items i
                                    WHERE i.proposal_id = p.id AND i.decision IN ('accepted', 'edited'))")
     :notes       (n "SELECT count(*) AS n FROM activity_debriefs d JOIN activities a ON a.id = d.activity_id
                      WHERE d.status = 'done' AND a.date BETWEEN ? AND ?")}))

(defn summary
  "Everything `/api/year/:year` answers: the year's numbers as of `today`, and
  the years there are. A year with activities also gets, where it has any, the
  number of its GPS tracks (the lines are in `tracks`), its peaks, its
  fitness, cycling power, running and heart-rate zones (`year/fitness`,
  `year/power`, `year/running`, `year/zones`), how the body recovered
  (`year/recovery`) and how the plan and the coach were used (`year/coach`).

  The year before is compared only when the athlete's records begin before it:
  a year they begin in is not whole, and any change from it would mislead."
  [ds year today]
  (let [span        (year/span year today)
        all         (years ds)
        before      (when (some #(< % (dec year)) all) (year/span-before span))
        acts        (activities ds span)
        acts-before (if before (activities ds before) [])
        answer      (year/summary span acts acts-before)]
    (into (assoc answer :years all)
          (when (:totals answer)
            (remove (comp nil? val)
                    {:tracks   (track-count ds span)
                     :peaks    (summits ds span before)
                     :fitness  (year/fitness span before (analysis/pmc ds (:from (or before span)) (:to span)) acts)
                     :power    (year/power span acts acts-before (eftp ds span))
                     :running  (year/running span (vo2 ds span) (predictions ds span))
                     :zones    (year/zones acts acts-before)
                     :recovery (year/recovery span (wellness ds span) (if before (wellness ds before) []))
                     :coach    (year/coach (remove :own (plan/workouts ds (:from span) (:to span) today)) acts
                                           (coach-counts ds span))})))))
