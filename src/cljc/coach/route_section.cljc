(ns coach.route-section
  "Pure. Working on one section of a planned route: two marks on its line, and either another way between them or
  only what lies between them. What is kept stays the line it was, point for point: asked for again, the engine may
  find another way, as a suggested loop is shown without its dead ends.

  A mark is metres along the line (coach.route). `place`, what the other functions work with, is the line with both
  marks as points of it, {:line :i :j}, i < j."
  (:require [coach.route :as route]
            [coach.route-draft :as draft]))

(defn along
  "How far along the line the place on it nearest to [lon lat] is, in metres: the first one where the line passes
  twice."
  [line [lon lat]]
  (let [k #?(:clj (Math/cos (Math/toRadians lat)) :cljs (js/Math.cos (/ (* lat js/Math.PI) 180)))]
    (first
     (reduce (fn [[_ best d :as acc] [[x1 y1 :as a] [x2 y2 :as b]]]
               (let [[x y] [(* k (- x2 x1)) (- y2 y1)]
                     [u v] [(* k (- lon x1)) (- lat y1)]
                     long2 (+ (* x x) (* y y))
                     f     (if (pos? long2) (-> (/ (+ (* u x) (* v y)) long2) (max 0) (min 1)) 0)
                     [p q] [(- u (* f x)) (- v (* f y))]
                     off   (+ (* p p) (* q q))
                     m     (route/metres a b)]
                 ;; a hair nearer isn't nearer: both ways of a piece gone twice are as near but for rounding
                 (if (< off (- best 1e-14)) [(+ d (* f m)) off (+ d m)] (assoc acc 2 (+ d m)))))
             [0.0 1000.0 0.0]
             (partition 2 1 line)))))

(def ^:private near-m "A mark this near to a point of the line is that point." 5)

(defn- six "Rounded as the engine takes places." [x]
  #?(:clj (/ (Math/round (* x 1e6)) 1e6) :cljs (/ (js/Math.round (* x 1e6)) 1e6)))

(defn- with-point
  "[line index]: the line with a point `m` metres along it."
  [line m]
  (let [ds (route/distances line)
        k  (min (dec (count line)) (max 1 (count (take-while #(< % m) ds))))
        [d1 d2] [(ds (dec k)) (ds k)]]
    (cond
      (and (<= (- m d1) near-m) (<= (- m d1) (- d2 m))) [line (dec k)]
      (<= (- d2 m) near-m)                              [line k]
      :else
      (let [[a b] [(line (dec k)) (line k)]
            f     (/ (- m d1) (- d2 d1))
            [x y h] (map (fn [u v] (+ u (* f (- v u)))) (take 3 a) (take 3 b))]
        [(into (conj (subvec line 0 k) [(six x) (six y) h (nth b 3)]) (subvec line k)) k]))))

(defn place
  "The marks as points of the line; nil when there is nothing between them."
  [line m1 m2]
  (let [line     (vec line)
        [lo hi]  (sort [m1 m2])
        [l2 j]   (with-point line hi)
        [l1 i]   (with-point l2 lo)
        j        (+ j (- (count l1) (count l2)))]
    (when (< i j) {:line l1 :i i :j j})))

(defn marked
  "The marks with a new one at `m`: with two there already it takes the place of the nearer one."
  [marks m]
  (if (< (count marks) 2)
    (conj marks m)
    (let [[a b] marks] (if (< (abs (- a m)) (abs (- b m))) [m b] [a m]))))

(defn part
  "The line between the marks; with `other?` the rest of a round trip, over its start."
  [{:keys [line i j]} other?]
  (if other?
    (into (subvec line j) (subvec line 1 (inc i)))
    (subvec line i (inc j))))

(defn- spot [line i] (vec (take 2 (line i))))
(defn place-of "[lon lat] of a mark." [line m] (let [[line i] (with-point (vec line) m)] (spot line i)))

(defn- flag
  "The point, reached in a straight line or not."
  [p straight?]
  (cond-> (vec (take 2 p)) straight? (conj true)))

(defn- leg-straight?
  "Whether the line is on a straight leg just before its point `i`."
  [{:keys [closed points]} vias i]
  (let [after (first (keep-indexed (fn [k v] (when (and (pos? k) (>= v i)) k)) vias))]
    (boolean (cond after (draft/straight? (points after)) closed (draft/straight? (first points))))))

(defn redo
  "The draft (:points :closed) with the section going through `new` points instead, which may be reached in a straight
  line, and so may the second mark (`straight?`)."
  [{:keys [points closed] :as draft} {:keys [line i j]} new straight?]
  (let [vias    (route/via-indices line points)
        pairs   (map vector points vias)
        before  (vec (take-while #(<= (second %) i) pairs))
        after   (vec (drop-while #(< (second %) j) (drop (count before) pairs)))
        home?   (and closed (= j (dec (count line)))) ; the second mark is the start, come back to
        points1 (cond-> (mapv first before)
                  (not= i (second (peek before))) (conj (flag (spot line i) (leg-straight? draft vias (inc i)))))
        points2 (cond
                  (= j (second (first after))) (update (mapv first after) 0 flag straight?)
                  home?                        (mapv first after)
                  :else                        (into [(flag (spot line j) straight?)] (map first after)))
        all     (-> points1 (into new) (into points2))]
    (assoc draft :points (cond-> all home? (update 0 flag straight?)))))

(defn keep-only
  "The draft as a one-way route of what `part` gives."
  [{:keys [points] :as draft} {:keys [line i j]} other?]
  (let [vias     (route/via-indices line points)
        from     (if other? j i)
        to       (if other? i j)
        pairs    (map vector points vias)
        between  (fn [a b] (map first (filter #(< a (second %) b) pairs)))
        straight (fn [i] (leg-straight? draft vias i))
        last-i   (dec (count line))
        inner    (if other?
                   (concat (between j last-i)
                           (when (and (pos? i) (< j last-i)) [(first points)])
                           (between 0 i))
                   (between i j))
        ;; over the start of a round trip whose first mark is the start itself, the way ends there
        end      (if (and other? (zero? i)) [last-i (draft/straight? (first points))] [to (straight to)])]
    (assoc draft :closed false
           :points (vec (concat [(spot line from)] inner [(flag (spot line (first end)) (second end))])))))
