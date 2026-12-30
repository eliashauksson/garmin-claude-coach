(ns coach.explored
  "Where the athlete has been, for the route builder's \"New places\": the roads and paths the engine should avoid
  (`hurdles`), and how much of a way is new (`new-share`).

  Been to is what the heatmap's tracks (coach.track) pass, whatever the sport and however long ago; virtual rides don't
  count. Everything stays on this machine: the engine is asked here."
  (:require [clojure.data.json :as json]
            [coach.context :as context]
            [coach.db :as db]
            [coach.sport :as sport]
            [coach.track :as track]))

(def ^:private piece-m "Tracks are cut into pieces of about this length: the engine passes over far ones at once." 1000)
(def ^:private shortest-m "A shorter piece that no other track covers is only the GPS's error." 40)
(def ^:private again-m "Further back a track may pass the same road again: more than a bend is wide." 160)
(def ^:private side-m "How far a hurdle reaches to each side of a track." 35)
(def ^:private hurdle-m "How far apart the hurdles are along a track." 200)
(def hurdle-cost "What crossing one costs the engine, in metres of ordinary way: a known way counts some 10 times." 2000)
(def most-hurdles "Lines of hurdles: with more the engine takes too long." 300)
(def known-m "A piece of way this near to a track is known: the GPS's error and the other side of the road." 40)
(def ^:private sample-m "Ways are compared at points about this far apart." 20)

(def ^:private deg-m "Metres in a degree of latitude." 111195.0)
(defn- lon-m [lat] (* deg-m (Math/cos (Math/toRadians lat))))

(defn between
  "The places along the [lon lat] line, at most `gap` metres apart, its own points among them."
  [line gap]
  (cons (vec (take 2 (first line)))
        (mapcat (fn [[[x1 y1] [x2 y2]]]
                  (let [m (Math/hypot (* (lon-m y1) (- x2 x1)) (* deg-m (- y2 y1)))
                        n (max 1 (long (Math/ceil (/ m gap))))]
                    (for [i (range 1 (inc n)) :let [u (/ i (double n))]]
                      [(+ x1 (* u (- x2 x1))) (+ y1 (* u (- y2 y1)))])))
                (partition 2 1 line))))

(defn- apart "Metres between two places near each other." [[x1 y1] [x2 y2]]
  (Math/hypot (* (lon-m y1) (- x2 x1)) (* deg-m (- y2 y1))))

(defn evenly
  "The places along the [lon lat] line every `step` metres, with its last point: as many as the line is long, however
  many points it has."
  [line step]
  (let [places (map #(vec (take 2 %)) line)]
    (loop [out [(first places)] [[x1 y1 :as a] & [[x2 y2 :as b] :as more]] places left (double step)]
      (if (nil? b)
        (cond-> out (not= (peek out) a) (conj a))
        (let [m  (apart a b)
              ds (take-while #(<= % m) (iterate #(+ % step) left))]
          (recur (into out (map #(let [u (/ % m)] [(+ x1 (* u (- x2 x1))) (+ y1 (* u (- y2 y1)))])) ds)
                 more
                 (- (+ left (* step (count ds))) m)))))))

(defn- cell-of
  "The square of `size` metres a place is in; `k`: metres in a degree of longitude."
  [size k [lon lat]]
  [(long (Math/floor (/ (* k lon) size))) (long (Math/floor (/ (* deg-m lat) size)))])

(defn- to-leg
  "Metres from a place to the straight line between two others."
  [[lon lat] [[x1 y1] [x2 y2]]]
  (let [k  (lon-m lat)
        ax (* k (- x1 lon)) ay (* deg-m (- y1 lat)) dx (* k (- x2 x1)) dy (* deg-m (- y2 y1))
        l2 (+ (* dx dx) (* dy dy))
        u  (if (zero? l2) 0.0 (-> (/ (- (+ (* ax dx) (* ay dy))) l2) (max 0.0) (min 1.0)))]
    (Math/hypot (+ ax (* u dx)) (+ ay (* u dy)))))

(defn- squares-around [[x y]] (for [i [-1 0 1] j [-1 0 1]] [(+ x i) (+ y j)]))

(defn pieces-of
  "The `tracks` ([lon lat] lines) as pieces of at most `piece-m`, each road once however often it was taken: what runs
  within `side-m` of a piece that is there already, or of the same track more than `again-m` before, is left out."
  [tracks]
  (let [;; squares as wide as the next full degree asks for, so that they are nowhere too narrow
        cell   (fn [[_ y :as p]] (cell-of side-m (lon-m (min 85.0 (Math/ceil (abs y)))) p))
        there? (fn [seen p] (some (fn [c] (some #(<= (apart p %) side-m) (seen c))) (squares-around (cell p))))
        add    (fn [seen p] (update seen (cell p) conj p))
        ;; which of a track's places are known, by the tracks before it and by itself
        known  (fn [seen spots]
                 (loop [i 0 seen seen out []]
                   (if (= i (count spots))
                     out
                     (let [before (- i (quot again-m sample-m))
                           seen   (if (and (nat-int? before) (not (out before))) (add seen (spots before)) seen)]
                       (recur (inc i) seen (conj out (boolean (there? seen (spots i)))))))))
        most   (quot piece-m sample-m)
        fewest (inc (quot shortest-m sample-m))]
    (first
     (reduce (fn [[out seen] track]
               (let [spots (evenly track sample-m)
                     kept  (->> (map vector (known seen spots) spots)
                                (partition-by first)
                                (remove ffirst)
                                (mapcat #(partition most (dec most) nil (map second %)))
                                (filterv #(>= (count %) fewest)))]
                 [(into out kept) (reduce add seen (apply concat kept))]))
             [[] {}] tracks))))

(defn zigzag
  "A line from one side of the piece to the other and back, all along it: any way that follows the piece crosses it
  every `hurdle-m`."
  [piece]
  (let [[_ lat] (first piece)
        k     (lon-m lat)
        every (quot hurdle-m sample-m)
        spots (vec (concat (take-nth every piece) (when-not (zero? (mod (dec (count piece)) every)) [(last piece)])))
        last-i (dec (count spots))]
    (vec (map-indexed
          (fn [i [lon lat]]
            (let [[x1 y1] (spots (max 0 (dec i))) [x2 y2] (spots (min last-i (inc i)))
                  dx (* k (- x2 x1)) dy (* deg-m (- y2 y1))
                  n  (max 1e-9 (Math/hypot dx dy))
                  side (if (even? i) side-m (- side-m))]
              [(- lon (/ (* side (/ dy n)) k)) (+ lat (/ (* side (/ dx n)) deg-m))]))
          spots))))

(defn- nearest-lines
  "Of too many lines those nearest to the straight lines between the stops."
  [lines stops]
  (if (<= (count lines) most-hurdles)
    lines
    (let [legs (partition 2 1 stops)]
      (take most-hurdles (sort-by (fn [l] (reduce min (map #(to-leg (nth l (quot (count l) 2)) %) legs))) lines)))))

(defn share-of
  "The share of the `line` that is further than `known-m` from all of the `tracks`, 0 to 1."
  [tracks line]
  (let [k      (lon-m (second (first line)))
        spots  (vec (rest (evenly line sample-m)))
        by     (persistent! (reduce (fn [out i]
                                      (reduce (fn [out c] (assoc! out c (conj (get out c []) i)))
                                              out (squares-around (cell-of known-m k (spots i)))))
                                    (transient {}) (range (count spots))))
        known? (boolean-array (count spots))]
    (doseq [t tracks p (between t sample-m) i (by (cell-of known-m k p)) :when (not (aget known? (int i)))]
      (when (<= (apart p (spots i)) known-m) (aset known? (int i) true)))
    (if (empty? spots) 1.0 (/ (count (remove true? known?)) (double (count spots))))))

;; ---------------------------------------------------------------------------
;; The athlete's tracks

(defonce ^:private tracks (context/per-athlete-atom {})) 
;; {:version :segments [{:box [west south east north] :text}] :hurdles (a delay) [{:box :line}]}

(defn version
  "Whose tracks these are and which: another value once there are other ones, or an activity has become a virtual one."
  [ds]
  [(context/athlete)
   (first (db/query ds ["SELECT count(*) AS n, max(m.activity_id) AS last, sum(length(m.track)) AS size,
                                max(m.computed_at) AS computed, sum(length(a.sport)) AS sports
                         FROM activity_metrics m JOIN activities a ON a.id = m.activity_id
                         WHERE m.track IS NOT NULL"]))])

(defn- box-of [line]
  [(reduce min (map first line)) (reduce min (map second line))
   (reduce max (map first line)) (reduce max (map second line))])

(defn- decoded [text] (mapv (fn [[lat lon]] [lon lat]) (track/decode text)))

(def ^:private all-at-once (Object.))

(defn- all-tracks
  "Every segment with its box, still encoded: years of tracks as numbers would take much memory. And the hurdles on all
  of them, worked out once, when they are first needed: some seconds for years of tracks."
  [ds]
  (locking all-at-once ; two questions at the same time would work it out twice
    (let [v (version ds)]
      (when (not= v (:version @tracks))
        (let [segments (vec (for [{:keys [track sport]}
                                  (db/query ds ["SELECT m.track, a.sport FROM activity_metrics m
                                                 JOIN activities a ON a.id = m.activity_id
                                                 WHERE m.track IS NOT NULL AND m.track <> '[]'"])
                                  :when (sport/real-place? sport)
                                  text (json/read-str track)
                                  :let [line (decoded text)]
                                  :when (> (count line) 1)]
                              {:box (box-of line) :text text}))]
          (reset! tracks {:version  v
                          :segments segments
                          :hurdles  (delay (vec (for [piece (pieces-of (map (comp decoded :text) segments))]
                                                  {:box (box-of piece) :line (zigzag piece)})))})))
      @tracks)))

(defn prepare!
  "Works out the hurdles in the background, for the first loop to new places."
  [ds]
  (future (try @(:hurdles (all-tracks ds))
               (catch Throwable e (println "Looking through the known ways failed:" (ex-message e))))))

(defn- near-box
  "Those of the `things` whose :box comes within `m` metres of the box around the `places`."
  [things places m]
  (let [[w s e n] (box-of places)
        dy (/ m deg-m) dx (/ m (lon-m (min 85.0 (+ dy (max (abs s) (abs n))))))]
    (filter (fn [{[w2 s2 e2 n2] :box}]
              (and (<= w2 (+ e dx)) (>= e2 (- w dx)) (<= s2 (+ n dy)) (>= n2 (- s dy))))
            things)))

(defn hurdles
  "What the engine should avoid on a way through the `stops`: lines across the known ways around the straight lines
  between them."
  [ds stops]
  (let [longest (reduce max (map (fn [[a b]] (to-leg a [b b])) (partition 2 1 stops)))]
    (vec (nearest-lines (map :line (near-box @(:hurdles (all-tracks ds)) stops (max 1000 (* 0.35 longest)))) stops))))

(defn new-share
  "The share of the line the athlete hasn't been on, 0 to 1."
  [ds line]
  (share-of (map (comp decoded :text) (near-box (:segments (all-tracks ds)) line known-m)) line))
