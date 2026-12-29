(ns coach.naming
  "Pure. What to call a climb or a route the athlete repeats, from the named places on the map around it
  (`coach.map-names`): the pass, summit or hut at the top, the village at the start. The result is {:form …} with
  names, which the interface puts into words in its language (coach.views.looking-back.parts/place-name)."
  (:require [coach.track :as track]))

(def version "Bump when the names would come out differently: every climb and route is named again." 2)

(def ^:private spots
  "The kinds of place that name the spot itself, and how near (m) one has to be."
  {"pass" 400 "hut" 250 "peak" 150 "view" 150})

(def ^:private settlements #{"city" "town" "village" "suburb" "quarter" "hamlet"})
(def ^:private fields "Names of a spot nobody lives at, or one farm: they name a top that has no other name."
  #{"locality" "isolated_dwelling" "farm"})
(def ^:private field-m "How near one of `fields` has to be." 400)
(def ^:private peak-above-m "A summit this much higher than the track was only passed by." 60)
(def ^:private in-village-m "A climb ending this near a village ends in it." 600)
(def ^:private start-m "The village an outing starts from is at most this far." 3000)
(def ^:private around-m "With no name at the top or the start, a village this near says where it is." 6000)

(defn- nearest
  "The nearest of `places` ({:kind :name :lat :lon :ele}) to the point within `limit` m (a function of the place), or nil."
  [places point limit]
  (when (first point)
    (->> places
         (keep (fn [p] (let [d (track/metres-between point [(:lat p) (:lon p)])]
                         (when (<= d (limit p)) (assoc p :away d)))))
         (sort-by (juxt :away :name))
         first)))

(defn- village [places point limit] (nearest (filter (comp settlements :kind) places) point (constantly limit)))

(defn- spot
  "The pass, hut, summit or viewpoint at the point, whose height is `alt` (or nil)."
  [places point alt]
  (nearest (filter (comp spots :kind) places) point
           (fn [{:keys [kind ele]}]
             (if (and (= "peak" kind) ele alt (> (- ele alt) peak-above-m)) -1 (spots kind)))))

(defn- other-than [{:keys [name]} place] (when (not= name (:name place)) (:name place)))

(defn climb
  "A climb by where it leads and where it starts; nil when the map has nothing near. `line`: {:lat :lon :alt}."
  [{:keys [lat lon alt]} places]
  (let [end    (dec (count lat))
        at     (fn [i] [(nth lat i) (nth lon i)])
        top    (or (spot places (at end) (get alt end)) (village places (at end) in-village-m)
                   (nearest (filter (comp fields :kind) places) (at end) (constantly field-m)))
        from   (village places (at 0) start-m)
        around (when-not (or top from) (village places (at (quot end 2)) around-m))]
    (cond
      (and top (other-than top from)) {:form "climb-from" :to (:name top) :from (:name from)}
      top                             {:form "climb-to" :to (:name top)}
      (or from around)                {:form "climb-near" :near (:name (or from around))})))

(defn- shape
  "\"loop\", \"back\" (out and back the same way) or \"way\"."
  [at end]
  (let [near? (fn [i j m] (< (track/metres-between (at i) (at j)) m))]
    (cond (not (near? 0 end 300)) "way"
          ;; the way home against the way out, whose ends always lie together
          (let [ks (range (quot end 10) (quot (* 9 end) 20) (max 1 (quot end 40)))]
            (> (count (filter (fn [k] (some #(near? k % 60) (range (max 0 (- end k (quot end 20)))
                                                                    (min (inc end) (+ (- end k) (quot end 20))))))
                              ks))
               (* 0.7 (count ks)))) "back"
          :else "loop")))

(defn route
  "A route by its start, the most notable place on it (the highest pass, hut or summit, else the village at the farthest
  point) and its shape; nil when the map has nothing near."
  [{:keys [lat lon alt]} places]
  (let [end   (dec (count lat))
        at    (fn [i] [(nth lat i) (nth lon i)])
        shape (shape at end)
        start (village places (at 0) start-m)
        goal  (when (= "way" shape) (village places (at end) start-m))
        far   (apply max-key #(track/metres-between (at 0) (at %)) (range 0 (inc end) (max 1 (quot end 100))))
        high  (->> (range 0 (inc end) 5)
                   (keep (fn [i] (some-> (spot places (at i) (get alt i)) (assoc :height (or (get alt i) 0)))))
                   (sort-by (juxt (comp - :height) :away))
                   first)
        via   (some #(when (and % (not (contains? (into #{} (map :name) [start goal]) (:name %)))) %)
                    [high (village places (at far) 1500)])]
    (cond
      (and start via)            {:form shape :from (:name start) :via (:name via)
                                  :to (when goal (other-than start goal))}
      (and start goal (other-than start goal)) {:form "way" :from (:name start) :to (:name goal)}
      (or start via)             {:form (str shape "-from") :from (:name (or start via))})))
