(ns coach.peak-loops
  "Pure. Which summits a round trip can take in (the route builder's \"Peaks\"): as many as fit into its length, by the
  straight lines between them. The engine then finds the real way (coach.routes).

  A summit is a map with its place `:at` [lon lat]."
  (:require [coach.route :as route]))

(def most "A route has no more points than this, with its start (coach.route-draft)." 45)
(def ^:private half-angle "A loop towards a direction takes summits up to this many degrees beside it." 75)
(def ^:private first-ones "With how many different first summits the choice is tried." 8)

(defn length "Metres along the straight lines through the places." [places]
  (reduce + 0.0 (map route/metres places (rest places))))

(defn- detour [a p b] (- (+ (route/metres a p) (route/metres p b)) (route/metres a b)))

(defn- insert
  "The round trip `tour` with `p` where that costs least."
  [tour p]
  (let [i (apply min-key #(detour (tour (dec %)) p (tour %)) (range 1 (count tour)))]
    (into (conj (subvec tour 0 i) p) (subvec tour i))))

(defn- untangled
  "The round trip with pieces turned around for as long as that makes it shorter (2-opt)."
  [tour]
  (let [n (count tour)]
    (loop [tour tour]
      (if-let [better (first (for [i (range 1 (- n 2)) j (range (inc i) (dec n))
                                   :let [[a b c d] (map tour [(dec i) i j (inc j)])]
                                   :when (< (+ (route/metres a c) (route/metres b d))
                                            (- (+ (route/metres a b) (route/metres c d)) 1))]
                               (-> (subvec tour 0 i) (into (rseq (subvec tour i (inc j))))
                                   (into (subvec tour (inc j))))))]
        (recur better)
        tour))))

(defn round
  "A short round trip from `start` through all the `places`: [start … start]."
  [start places]
  (untangled (reduce insert [start start] places)))

(defn widened
  "The round trip `extra` metres longer, by a place beside its longest piece, on the `side` 1 (right) or -1 (left)."
  [tour extra side]
  (let [i             (apply max-key #(route/metres (tour (dec %)) (tour %)) (range 1 (count tour)))
        [x1 y1 :as a] (tour (dec i))
        [x2 y2 :as b] (tour i)
        half          (/ (route/metres a b) 2)
        wide          (/ (+ half half extra) 2)
        away          (* side (Math/sqrt (- (* wide wide) (* half half))))
        k             (Math/cos (Math/toRadians (/ (+ y1 y2) 2)))
        dx            (* k (- x2 x1)) dy (- y2 y1) n (max 1e-12 (Math/hypot dx dy))
        beside        [(+ (/ (+ x1 x2) 2) (/ (* away (/ dy n)) k 111195))
                       (- (/ (+ y1 y2) 2) (/ (* away (/ dx n)) 111195))]]
    (into (conj (subvec tour 0 i) beside) (subvec tour i))))

(defn- pieces [tour] (map vector tour (rest tour)))

(defn- cheapest
  "[metres piece]: the least detour over `s` on one of the `pieces` of a round trip."
  [s pieces]
  (reduce (fn [best [a b :as piece]]
            (let [m (detour a (:at s) b)] (if (or (nil? best) (< m (best 0))) [m piece] best)))
          nil pieces))

(defn- fill
  "From the summit `one` on, always the one that costs the least detour, while the round trip stays within `limit`.
  Only the detours over pieces that have changed are worked out again: there can be thousands of summits."
  [start summits limit one]
  (let [tour [start (:at one) start]]
    (loop [tour tour in #{one} left (for [s summits :when (not= s one)] [s (cheapest s (pieces tour))])]
      (let [[next]  (when (and (seq left) (< (count in) most)) (apply min-key (comp first second) left))
            wider   (when next (untangled (insert tour (:at next))))]
        (if (and wider (<= (length wider) limit))
          (let [before (set (pieces tour)) now (set (pieces wider)) new (remove before now)]
            (recur wider (conj in next)
                   (doall (for [[s [_ piece :as cost]] left :when (not= s next)]
                            [s (if (now piece)
                                 (let [other (cheapest s new)]
                                   (if (and other (< (other 0) (cost 0))) other cost))
                                 (cheapest s now))]))))
          {:tour tour :summits in})))))

(defn- bearing [[lon lat] [lon2 lat2]]
  (mod (Math/toDegrees (Math/atan2 (* (- lon2 lon) (Math/cos (Math/toRadians lat))) (- lat2 lat))) 360))

(defn towards
  "The summits that lie towards `direction` (degrees) from the start."
  [start direction summits]
  (filter #(<= (abs (- (mod (+ 180 (- (bearing start (:at %)) direction)) 360) 180)) half-angle) summits))

(defn choose
  "The round trip with the most summits within `limit` metres of straight lines, the shortest of those:
  {:tour [start … start] :summits #{…}}; nil when not one fits. It tries the nearest and the most prominent ones first."
  [start summits limit]
  (let [near    #(route/metres start (:at %))
        summits (filter #(<= (* 2 (near %)) limit) summits)
        firsts  (distinct (concat (take (quot first-ones 2) (sort-by near summits))
                                  (take (quot first-ones 2) (sort-by (comp - #(or % 0) :prominence) summits))))]
    (when (seq firsts)
      (->> firsts
           (map #(fill start summits limit %))
           (sort-by (juxt (comp - count :summits) (comp length :tour)))
           first))))
