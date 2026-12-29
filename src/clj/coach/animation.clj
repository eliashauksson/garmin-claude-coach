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

(def ^:private place-km "Starts within this distance of the one with the most around it are one place." 10.0)

(defn- areas
  "The indices of the `starts` ([lat lon] each) in groups, the largest first: the starts within `place-km` of the
  one with the most that near, then the same with what is left. Starts in one cell of 0.01° (1 km) are looked at as
  one, as every cell is compared with every other."
  [starts]
  (loop [cells  (vals (reduce-kv (fn [m i [lat lon]]
                                   (update m [(Math/round (* 100.0 lat)) (Math/round (* 100.0 lon))] (fnil conj []) i))
                                 (array-map) starts))
         groups []]
    (if (empty? cells)
      groups
      (let [cells (sort-by first cells)
            at    (comp starts first)
            near  (fn [cell] (filterv #(<= (track/metres-between (at cell) (at %)) (* 1000 place-km)) cells))
            size  (fn [cells] (reduce + (map count cells)))
            best  (reduce (fn [best area] (if (> (size area) (size best)) area best)) (map near cells))]
        (recur (remove (set best) cells) (conj groups (vec (sort (apply concat best)))))))))

(def ^:private off-view
  "The share of a place's ways that may lie beyond each edge of its picture, when it has many." 0.2)
(def ^:private picture-km "No picture of a place shows more than this from edge to edge." 15.0)

(defn- spread
  "21 points of a route (segments of [lat lon]) at even distances along its way, the first and the last among them."
  [segments]
  (let [pts  (vec (apply concat segments))
        ways (vec (reductions + 0.0 (map track/metres-between pts (rest pts))))]
    (loop [i 0 k 0 out []]
      (cond
        (> i 20) out
        ;; `k` is the last point before the wanted way, but never the last of all
        (and (< k (- (count pts) 2)) (< (ways (inc k)) (* i 0.05 (peek ways)))) (recur i (inc k) out)
        :else
        (let [side (- (ways (inc k)) (ways k))
              part (if (pos? side) (min 1.0 (/ (- (* i 0.05 (peek ways)) (ways k)) side)) 0.0)]
          (recur (inc i) k (conj out (mapv #(+ %1 (* part (- %2 %1))) (pts k) (pts (inc k))))))))))

(defn- box
  "The part of the map to show for `routes` (segments each): [south west north east]. It is where most of the way of the
  routes lies, each counted the same: a few long rides would make the many usual ones tiny. The fewer routes, the less
  is left out, and one alone would be seen whole."
  [routes]
  (let [pts  (mapcat spread routes)
        skip (long (* off-view (- 1 (/ 1.0 (count routes))) (count pts)))
        side (fn [k order] (nth (sort order (map k pts)) skip))]
    [(side first <) (side second <) (side first >) (side second >)]))

(defn- closer
  "The part of `box` that is at most `picture-km` high and wide, with `start` as near to its middle as `box` allows."
  [[south west north east] [lat lon]]
  (let [cut (fn [low high middle degree-km]
              (let [size (/ picture-km degree-km)]
                (if (<= (- high low) size)
                  [low high]
                  (let [low (max low (min (- high size) (- middle (/ size 2))))] [low (+ low size)]))))
        degree-km (/ (track/metres-between [0.0 0.0] [1.0 0.0]) 1000)
        [south north] (cut south north lat degree-km)
        [west east]   (cut west east lon (* degree-km (Math/cos (Math/toRadians lat))))]
    [south west north east]))

(defn- busiest "The start most activities have, to 1 km; the first such on a tie."
  [starts]
  (let [cell (fn [[lat lon]] [(Math/round (* 100.0 lat)) (Math/round (* 100.0 lon))])
        n    (frequencies (map cell starts))]
    (first (sort-by (comp - n cell) starts))))

(defn- place [acts]
  (let [start (busiest (map (comp ffirst :segments) acts))
        [south west north east :as view] (closer (box (map :segments acts)) start)
        ;; finer than a pixel of a phone is nothing one could see
        tolerance (/ (track/metres-between [south west] [north east]) 500)
        total     (fn [k by] (reduce + 0.0 (map #(/ (or (k %) 0) by) acts)))]
    (without-nils
     {:start start :box view :sessions (count acts)
      ;; the town most of them began in, the first such on a tie
      :name (let [towns (keep :town acts) n (frequencies towns)] (first (sort-by (comp - n) (distinct towns))))
      :km (total :distance_m 1000.0) :hours (total :duration_s 3600.0) :climb_m (total :climb_m 1)
      :routes (mapv (fn [{:keys [family segments]}]
                      {:family family :lines (mapv #(track/encode (track/thin % tolerance)) segments)})
                    acts)})))

(defn places
  "Where the time frame's activities (rows as for `answer`) were, the place with the most first: its totals, the part of
  the map to show and its routes as encoded lines. `:without` counts the activities without a track, which are nowhere.
  {} without a track."
  [from to acts]
  (let [tracked (vec (filter :segments (sort-by (juxt :date :start) acts)))]
    (if (empty? tracked)
      {}
      {:from from :to to :without (- (count acts) (count tracked))
       :places (mapv #(place (mapv tracked %)) (areas (mapv (comp ffirst :segments) tracked)))})))
