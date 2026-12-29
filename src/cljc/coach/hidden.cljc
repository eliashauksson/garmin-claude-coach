(ns coach.hidden
  "Pure. The areas around starts and finishes that stay empty in a saved film of Place by place, as the film would else
  show where the athlete lives.

  The circles come from a fixed grid, not from the starts: whoever sees one learns in which cell somebody started, but
  not where in it. A circle around each start itself, or one moved by chance, would give the spot away as soon as
  several starts from the same door lie on each other."
  (:require [coach.track :as track]))

(def radius-m "How far around its middle an area stays empty." 400.0)
(def ^:private cell-m "A start is at most 0.71 of this from the middle of its cell." 300.0)
(def ^:private covered-m "A start this near to an area's middle needs none of its own." 250.0)

(def ^:private degree-m "Metres in a degree of latitude, as coach.track has it." 111194.93)
(defn- rad [deg] (* deg (/ #?(:clj Math/PI :cljs js/Math.PI) 180)))
(defn- shrink "How much shorter a degree of longitude is at `lat`." [lat] (max 0.01 (Math/cos (rad lat))))

(defn- turn "A difference of longitudes the short way round." [d]
  (cond (> d 180) (- d 360) (< d -180) (+ d 360) :else d))

(defn middle "The middle [lat lon] of the cell the point lies in." [[lat lon]]
  (let [centre (fn [x step] (* step (+ 0.5 (Math/floor (/ x step)))))
        lat*   (centre lat (/ cell-m degree-m))]
    [lat* (centre lon (/ cell-m degree-m (shrink lat*)))]))

;; The areas by the squares of 0.01° they touch, so that a point is only compared with those near it

(defn- squares "The squares the box touches; those beyond the 180th meridian are the ones on its other side." [lat0 lat1 lon0 lon1]
  (let [square (fn [x] (long (Math/floor (* 100 x))))]
    (for [i (range (square lat0) (inc (square lat1))) j (range (square lon0) (inc (square lon1)))] [i (mod j 36000)])))

(defn- add-area [index [lat lon :as area]]
  (let [dlat (/ radius-m degree-m) dlon (/ dlat (shrink lat))]
    (reduce #(update %1 %2 (fnil conj #{}) area) index
            (squares (- lat dlat) (+ lat dlat) (- lon dlon) (+ lon dlon)))))

(defn- areas-near [index [la1 lo1] [la2 lo2]]
  (into #{} (mapcat index) (squares (min la1 la2) (max la1 la2) (min lo1 lo2) (max lo1 lo2))))

(defn- area-of "The middle of the area that covers the point; nil without one." [index p]
  (when-let [near (seq (areas-near index p p))]
    (let [far  (fn [[lat lon]] (track/metres-between p [lat (- (second p) (turn (- (second p) lon)))]))
          best (apply min-key far near)]
      (when (<= (far best) covered-m) best))))

(defn- inside
  "The part [from to] of the way from `a` to `b` that is in the area; nil without one."
  [[la1 lo1] [la2 lo2] [lat lon]]
  (let [k  (shrink lat)
        x  (fn [lo] (* degree-m k (+ (turn (- lo1 lon)) (- lo lo1)))) y (fn [la] (* degree-m (- la lat)))
        x1 (x lo1) y1 (y la1) dx (- (x lo2) x1) dy (- (y la2) y1)
        ;; |a + t (b - a)| = radius
        a  (+ (* dx dx) (* dy dy)) b (+ (* x1 dx) (* y1 dy)) c (- (+ (* x1 x1) (* y1 y1)) (* radius-m radius-m))
        d  (- (* b b) (* a c))]
    (cond
      (zero? a) (when (neg? c) [0.0 1.0])
      (pos? d)  (let [root (Math/sqrt d) t0 (max 0.0 (/ (- (- b) root) a)) t1 (min 1.0 (/ (- root b) a))]
                  (when (< t0 t1) [t0 t1])))))

(defn- outside "The parts of the way from `a` to `b` that are in none of the areas." [a b areas]
  (reduce (fn [parts [from to]]
            (mapcat (fn [[p q]] (filter (fn [[p q]] (< p q)) [[p (min q from)] [(max p to) q]])) parts))
          [[0.0 1.0]] (keep #(inside a b %) areas)))

(defn- cut-line "The pieces of a line that are in no area." [index line]
  (loop [[a b :as line] line pieces [] open? false]
    (if (nil? b)
      pieces
      (let [areas  (areas-near index a b)
            parts  (if (empty? areas) [[0.0 1.0]] (outside a b areas))
            at     (fn [t] (case t 0.0 a 1.0 b (mapv #(+ %1 (* t (- %2 %1))) a b)))
            pieces (reduce (fn [pieces [p q]]
                             (if (and open? (= 0.0 p))
                               (conj (pop pieces) (conj (peek pieces) (at q)))
                               (conj pieces [(at p) (at q)])))
                           pieces parts)]
        (recur (rest line) pieces (= 1.0 (second (last parts))))))))

(defn hide
  "`places` of an `/api/animation/places` answer without what lies in the area of any start or finish. The routes'
  `:lines` become points; one of which nothing is left goes. A place's `:start` is then the middle of its area.
  The totals stay."
  [places]
  (let [;; in one piece across the 180th meridian, as the map draws them
        points (fn [[_ lon] line]
                 (mapv (fn [[la lo]] [la (+ lo (- (turn (- lo lon)) (- lo lon)))]) (track/decode line)))
        places (mapv (fn [{:keys [start] :as place}]
                       (let [decoded (fn [route] (update route :lines (partial mapv #(points start %))))]
                         (update place :routes (partial mapv decoded))))
                     places)
        lines  (map :lines (mapcat :routes places))
        ends   (concat (map :start places) (map ffirst lines) (map (comp peek peek) lines))
        index  (reduce (fn [index p] (if (area-of index p) index (add-area index (middle p)))) {} ends)]
    (mapv (fn [place]
            (let [cut (fn [route] (update route :lines #(into [] (mapcat (partial cut-line index)) %)))]
              (-> (update place :start #(area-of index %))
                  (update :routes #(into [] (comp (map cut) (filter (comp seq :lines))) %)))))
          places)))
