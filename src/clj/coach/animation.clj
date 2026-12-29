(ns coach.animation
  "Pure: what the animations of a time frame are drawn from (`coach.animation-data` is the DB glue). `answer` has every
  activity, the oldest first, with its route's form but not its place; the only place in it is the listed city nearest
  to where most tracks start. `places` is for Place by place, the one animation on a map, and holds the real routes.
  The browser draws them (coach.motion, coach.motion-canvas, coach.motion-map)."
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

;; ---------------------------------------------------------------------------
;; Place by place

(def ^:private place-km "Starts within this distance of the one with the most around it are one place." 5.0)

(defn- areas
  "The indices of the `starts` ([lat lon] each) in groups, the largest first: the starts within `place-km` of the
  one with the most that near, then the same with what is left. Starts in one cell of 0.001° (110 m) are looked at
  as one, as every cell is compared with every other."
  [starts]
  (let [cells (->> (range (count starts))
                   (group-by (fn [i] (mapv #(Math/round (* 1000.0 (double %))) (starts i))))
                   vals (sort-by first) vec)
        at    (mapv (comp starts first) cells)
        ;; a degree of latitude is at least 110 km: most cells need no more than this look
        near? (fn [[lat :as a] [other :as b]]
                (and (< (abs (- (double lat) (double other))) (/ place-km 110.0))
                     (<= (track/metres-between a b) (* 1000 place-km))))
        near  (mapv (fn [a] (filterv #(near? a (at %)) (range (count cells)))) at)
        size  (comp count cells)]
    ;; `many`: how many starts that are left each cell has near it
    (loop [left (into (sorted-set) (range (count cells)))
           many (mapv #(transduce (map size) + (near %)) (range (count cells)))
           groups []]
      (if (empty? left)
        groups
        (let [best  (reduce (fn [a b] (if (> (many b) (many a)) b a)) left)
              group (filterv left (near best))]
          (recur (reduce disj left group)
                 (reduce (fn [many [c n]] (update many c - n)) many (for [c group n (near c)] [n (size c)]))
                 (conj groups (vec (sort (mapcat cells group))))))))))

(def ^:private detail-m "Points nearer to each other are left out: 3 pixels where the camera is nearest." 10.0)

(defn- busiest "The start most activities have, to 1 km; the first such on a tie."
  [starts]
  (let [cell (fn [[lat lon]] [(Math/round (* 100.0 lat)) (Math/round (* 100.0 lon))])
        n    (frequencies (map cell starts))]
    (first (sort-by (comp - n cell) starts))))

(defn- place [acts]
  (let [start (busiest (map (comp ffirst :segments) acts))
        total (fn [k by] (reduce + 0.0 (map #(/ (or (k %) 0) by) acts)))]
    (without-nils
     {:start start :sessions (count acts)
      ;; the town most of them began in, the first such on a tie
      :name (let [towns (keep :town acts) n (frequencies towns)] (first (sort-by (comp - n) (distinct towns))))
      :km (total :distance_m 1000.0) :hours (total :duration_s 3600.0) :climb_m (total :climb_m 1)
      :routes (mapv (fn [{:keys [family segments]}]
                      {:family family :lines (mapv #(track/encode (track/thin % detail-m)) segments)})
                    acts)})))

(defn places
  "Where the time frame's activities (rows as for `answer`) were, the place with the most first: its totals and
  its routes as encoded lines. `:without` counts the activities without a track, which are nowhere.
  {} without a track."
  [from to acts]
  (let [tracked (vec (filter :segments (sort-by (juxt :date :start) acts)))]
    (if (empty? tracked)
      {}
      {:from from :to to :without (- (count acts) (count tracked))
       :places (mapv #(place (mapv tracked %)) (areas (mapv (comp ffirst :segments) tracked)))})))
