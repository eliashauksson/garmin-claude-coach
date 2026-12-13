(ns coach.year-data
  "DB glue for the year in review (coach.year)."
  (:require [coach.analysis :as analysis]
            [coach.db :as db]
            [coach.overview :as overview]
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

(defn summary
  "Everything `/api/year/:year` answers: the year's numbers as of `today`, and
  the years there are.

  The year before is compared only when the athlete's records begin before it:
  a year they begin in is not whole, and any change from it would mislead."
  [ds year today]
  (let [span   (year/span year today)
        before (year/span-before span)
        all    (years ds)]
    (assoc (year/summary span (activities ds span)
                         (if (some #(< % (dec year)) all) (activities ds before) []))
           :years all)))
