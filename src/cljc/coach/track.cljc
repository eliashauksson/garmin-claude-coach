(ns coach.track
  "Pure. GPS tracks for the heatmap: split at gaps, simplified (Douglas–Peucker)
  and stored as Google encoded polylines (precision 5, ~1 m).")

(def gap-m "A jump longer than this between two fixes starts a new segment (lost GPS, tunnel)." 500.0)
(def tolerance-m "Douglas–Peucker tolerance: points closer than this to the simplified line go." 8.0)
(def area-km "Tracks that start within this distance of the busiest start are one area (`busiest-area`)." 50.0)

(defn- xy
  "Metres on a local equirectangular projection around `lat0`."
  [lat0 [la lo]]
  (let [r 6371000.0
        k (/ #?(:clj Math/PI :cljs js/Math.PI) 180.0)]
    [(* r k lo (Math/cos (* k lat0))) (* r k la)]))

(defn- dist [[ax ay] [bx by]]
  (Math/sqrt (+ (* (- bx ax) (- bx ax)) (* (- by ay) (- by ay)))))

(defn metres-between
  "Metres between two [lat lon] points, on a projection around their mean latitude."
  [[la1 :as a] [la2 :as b]]
  (let [lat0 (/ (+ la1 la2) 2)]
    (dist (xy lat0 a) (xy lat0 b))))

(defn- seg-dist
  "Distance from p to the segment a-b."
  [p a b]
  (let [[px py] p [ax ay] a [bx by] b
        dx (- bx ax) dy (- by ay)
        l2 (+ (* dx dx) (* dy dy))]
    (if (zero? l2)
      (dist p a)
      (let [u (max 0.0 (min 1.0 (/ (+ (* (- px ax) dx) (* (- py ay) dy)) l2)))]
        (dist p [(+ ax (* u dx)) (+ ay (* u dy))])))))

(defn- dp
  "Indices kept by Douglas–Peucker over the projected points `ps` (iterative, no deep recursion)."
  [ps tol]
  (let [n (count ps)]
    (loop [stack [[0 (dec n)]] keep #{0 (dec n)}]
      (if-let [[i j] (peek stack)]
        (let [stack (pop stack)
              [far d] (reduce (fn [[bi bd] k]
                                (let [d (seg-dist (ps k) (ps i) (ps j))]
                                  (if (> d bd) [k d] [bi bd])))
                              [nil 0.0] (range (inc i) j))]
          (if (and far (> d tol))
            (recur (conj stack [i far] [far j]) (conj keep far))
            (recur stack keep)))
        (sort keep)))))

(defn segments
  "[lat lon] pairs (nils dropped) split where consecutive fixes are more than
  `gap-m` apart, each simplified to `tolerance-m`. Segments with fewer than two points are dropped."
  ([pts] (segments pts gap-m tolerance-m))
  ([pts gap tol]
   (let [pts (filterv (fn [[la lo]] (and (number? la) (number? lo))) pts)]
     (when (>= (count pts) 2)
       (let [lat0 (first (first pts))
             ps   (mapv #(xy lat0 %) pts)
             cuts (concat [0] (filter #(> (dist (ps (dec %)) (ps %)) gap) (range 1 (count ps))) [(count ps)])]
         (vec (for [[a b] (partition 2 1 cuts)
                    :when (>= (- b a) 2)
                    :let [sub (subvec ps a b)]]
                (mapv #(pts (+ a %)) (dp sub tol)))))))))

;; ---------------------------------------------------------------------------
;; The year in review's drawing

(defn busiest-area
  "The indices, ascending, of the `starts` ([lat lon] each) within `area-km` of the one that has the
  most starts that near, the first such start on a tie."
  [starts]
  (let [starts (vec starts)
        near   (fn [a] (filterv #(<= (metres-between a (starts %)) (* 1000 area-km)) (range (count starts))))]
    (reduce (fn [best a]
              (let [area (near a)]
                (if (> (count area) (count best)) area best)))
            [] starts)))

(defn thin
  "The first point of two or more, every point farther than `tol-m` from the last one kept, and the last."
  [pts tol-m]
  (conj (reduce (fn [kept p] (if (> (metres-between (peek kept) p) tol-m) (conj kept p) kept))
                [(first pts)] (butlast (rest pts)))
        (last pts)))

;; ---------------------------------------------------------------------------
;; For the animations: a route's shape

(defn evenly
  "At most `n` of `xs`, evenly chosen, the first and the last among them."
  [xs n]
  (let [xs (vec xs)
        c  (count xs)]
    (if (<= c n) xs (mapv #(xs (quot (* % (dec c)) (dec n))) (range n)))))

(defn shape
  "Only the form of a route, without the place: the points of all its `segments`, at most `n`, as [x y x y ...] in
  whole numbers around the middle of the route's frame, the farthest 100 away, north up. A gap becomes a straight
  line. Nil when all points are the same."
  [segments n]
  (let [pts (evenly (apply concat segments) n)]
    (when (seq pts)
      (let [lats  (map first pts)
            lat0  (/ (+ (apply min lats) (apply max lats)) 2)
            ps    (map #(xy lat0 %) pts)
            mid   (fn [vs] (/ (+ (apply min vs) (apply max vs)) 2))
            c     [(mid (map first ps)) (mid (map second ps))]
            r     (apply max (map #(dist c %) ps))
            whole (fn [v] (long (Math/round (double (* 100 (/ v r))))))]
        (when (pos? r)
          (into [] (mapcat (fn [[x y]] [(whole (- x (c 0))) (whole (- y (c 1)))])) ps))))))

;; ---------------------------------------------------------------------------
;; Encoded polyline (https://developers.google.com/maps/documentation/utilities/polylinealgorithm)

(defn- round5 [x] (long (Math/round (* (double x) 1e5))))

(defn- encode-value [v]
  (let [v (if (neg? v) (bit-not (bit-shift-left v 1)) (bit-shift-left v 1))]
    (loop [v v out []]
      (if (>= v 0x20)
        (recur (unsigned-bit-shift-right v 5) (conj out (char (+ 63 (bit-or 0x20 (bit-and v 0x1f))))))
        (apply str (conj out (char (+ 63 v))))))))

(defn encode
  "[lat lon] pairs as an encoded polyline string."
  [pts]
  (loop [[[la lo] & more :as pts] pts plat 0 plon 0 out []]
    (if (empty? pts)
      (apply str out)
      (let [la (round5 la) lo (round5 lo)]
        (recur more la lo (conj out (encode-value (- la plat)) (encode-value (- lo plon))))))))

(defn decode
  "An encoded polyline string back into [lat lon] pairs."
  [s]
  (let [n (count s)
        code (fn [i] #?(:clj (int (.charAt ^String s i)) :cljs (.charCodeAt s i)))
        value (fn [i]
                (loop [i i shift 0 acc 0]
                  (let [b (- (code i) 63)
                        acc (bit-or acc (bit-shift-left (bit-and b 0x1f) shift))]
                    (if (>= b 0x20)
                      (recur (inc i) (+ shift 5) acc)
                      [(inc i) (if (odd? acc) (bit-not (unsigned-bit-shift-right acc 1))
                                   (unsigned-bit-shift-right acc 1))]))))]
    (loop [i 0 la 0 lo 0 out []]
      (if (>= i n)
        out
        (let [[i dla] (value i)
              [i dlo] (value i)
              la (+ la dla) lo (+ lo dlo)]
          (recur i la lo (conj out [(/ la 1e5) (/ lo 1e5)])))))))

(defn- mean-of [ps k]
  (/ (transduce (map #(get-in % k)) + ps) (count ps)))

(defn cluster
  "Groups points for the map's pins so no two groups end up closer than `gap` px on screen: a point
  joins the first group whose centre is within `gap`, then groups that came too close are merged until
  none are. `points`: [{:px [x y] :ll [lat lng] :v anything}]. Returns [{:ll [lat lng] :vs [v …]}],
  :ll the mean position of the group."
  [points gap]
  (let [lim    (* gap gap)
        near?  (fn [[ax ay] [bx by]] (< (+ (* (- ax bx) (- ax bx)) (* (- ay by) (- ay by))) lim))
        group  (fn [ps] {:ps ps :px [(mean-of ps [:px 0]) (mean-of ps [:px 1])]})
        add    (fn [gs p]
                 (if-let [i (first (keep-indexed (fn [i g] (when (near? (:px p) (:px g)) i)) gs))]
                   (update gs i #(group (conj (:ps %) p)))
                   (conj gs (group [p]))))
        merge1 (fn [gs]
                 (first (for [i (range (count gs)) j (range (inc i) (count gs))
                              :when (near? (:px (gs i)) (:px (gs j)))]
                          (-> (into (subvec gs 0 j) (subvec gs (inc j)))
                              (assoc i (group (into (:ps (gs i)) (:ps (gs j)))))))))
        groups (loop [gs (reduce add [] points)]
                 (if-let [merged (merge1 gs)] (recur merged) gs))]
    (mapv (fn [{:keys [ps]}]
            {:ll [(mean-of ps [:ll 0]) (mean-of ps [:ll 1])] :vs (mapv :v ps)})
          groups)))
