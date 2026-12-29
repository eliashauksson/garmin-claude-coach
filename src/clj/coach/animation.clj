(ns coach.animation
  "Pure: what the animations of a time frame are drawn from (`coach.animation-data` is the DB glue). Every activity,
  the oldest first, with its route's form but not its place; the only place in it is the listed city nearest to
  where most tracks start. The browser draws it (coach.motion, coach.motion-canvas)."
  (:require [coach.cities :as cities]
            [coach.season :as season]
            [coach.track :as track])
  (:import (java.time LocalDate)))

(def ^:private many "More activities than this get simpler shapes, or a slow phone couldn't keep up." 600)
(defn- shape-points [n] (if (> n many) 20 60))

(defn- without-nils [m] (into {} (remove (comp nil? val)) m))

;; ---------------------------------------------------------------------------
;; The groups of "Month by month"

(def ^:private units
  "The units of the groups, the finest first: the first day of the unit a date is in, the next one's, and the most
  units a time frame may touch."
  [["week" season/monday #(season/add-days % 7) 13]
   ["month" #(str (.withDayOfMonth (LocalDate/parse %) 1)) #(str (.plusMonths (LocalDate/parse %) 1)) 24]
   ["year" #(str (.withDayOfYear (LocalDate/parse %) 1)) #(str (.plusYears (LocalDate/parse %) 1)) nil]])

(defn groups
  "The calendar weeks, months or years that a time frame touches: {:unit \"week\" :groups [first days]}."
  [from to]
  (some (fn [[unit start-of next-start most]]
          (let [starts (take-while #(<= (compare % to) 0) (iterate next-start (start-of from)))]
            (when (or (nil? most) (<= (count (take (inc most) starts)) most))
              {:unit unit :groups (vec starts)})))
        units))

;; ---------------------------------------------------------------------------
;; The answer

(defn start-city
  "The id of the city that is the nearest one for most of the `starts` ([lat lon] each), the first such on a tie;
  nil without any."
  [starts]
  (let [ids (mapv (fn [[lat lon]] (:id (cities/nearest {:lat lat :lon lon}))) starts)
        n   (frequencies ids)]
    (first (sort-by (comp - n) (distinct ids)))))

(defn answer
  "The time frame's activities, drawn or not. `acts` are rows as in coach.year, with the track's :segments
  ([lat lon] points) where there is one. Kilometres, hours and climb stay unrounded: the page adds them up, and the
  sum has to be the one coach.year/totals gives. {} without activities; without a track there is no :start."
  [from to acts]
  (if (empty? acts)
    {}
    (let [acts   (sort-by (juxt :date :start) acts)
          points (shape-points (count acts))
          {:keys [unit groups]} (groups from to)
          group  (fn [date] (dec (count (take-while #(<= (compare % date) 0) groups))))]
      (without-nils
       {:from from :to to :unit unit :groups groups
        :start (start-city (keep (comp ffirst :segments) acts))
        :activities
        (mapv (fn [{:keys [date family distance_m duration_s climb_m segments]}]
                (without-nils {:date date :group (group date) :family family
                               :km (some-> distance_m (/ 1000.0)) :hours (some-> duration_s (/ 3600.0))
                               :climb_m climb_m :shape (track/shape segments points)}))
              acts)}))))
