(ns coach.test-tracks
  "Made-up recordings along made-up roads, for the tests of what compares recordings. Nothing real in it.")

(def ^:private m-per-deg 111194.9)
(def ^:private lat0 46.0)

(defn- along
  "[x y height] at `d` metres along the road (its corners [x y height], in metres)."
  [road d]
  (loop [[[ax ay az] & [[bx by bz] :as more]] road d d]
    (let [len (Math/hypot (- bx ax) (- by ay))]
      (if (and (> d len) (next more))
        (recur more (- d len))
        (let [u (min 1.0 (/ d len))]
          [(+ ax (* u (- bx ax))) (+ ay (* u (- by ay))) (+ az (* u (- bz az)))])))))

(defn length [road]
  (reduce + (map (fn [[ax ay] [bx by]] (Math/hypot (- bx ax) (- by ay))) road (rest road))))

(defn recording
  "The stream of moving along `road` at `:speed` m/s, or at the speed (:speed-at metres) gives, a fix a second.
  `:noise`: metres of GPS error (one standard deviation), the same for the same :seed. :hr is constant."
  [road {:keys [speed speed-at noise seed hr] :or {noise 0 seed 1 hr 140}}]
  (let [rnd  (java.util.Random. seed)
        end  (length road)
        ds   (loop [d 0.0 out [0.0]]
               (let [d (+ d (if speed-at (speed-at d) speed))]
                 (if (>= d end) (conj out end) (recur d (conj out d)))))
        pts  (mapv #(along road %) ds)
        ;; the error of a GPS drifts: it changes little from one second to the next
        drift (fn [] (vec (rest (reductions (fn [e _] (+ (* 0.95 e) (* noise 0.312 (.nextGaussian rnd)))) 0.0 ds))))
        ex   (drift)
        ey   (drift)]
    {:t    (vec (range (count ds)))
     :dist ds
     :alt  (mapv peek pts)
     :hr   (vec (repeat (count ds) hr))
     :lat  (mapv (fn [[_ y] e] (+ lat0 (/ (+ y e) m-per-deg))) pts ey)
     :lon  (mapv (fn [[x] e] (+ 8.0 (/ (+ x e) (* m-per-deg (Math/cos (Math/toRadians lat0)))))) pts ex)}))

(def hill
  "A climb of 2 km and 160 m up (8 %) with a bend, from [1000 0]."
  [[1000 0 500] [2000 0 580] [2000 1000 660]])

(def over-the-hill "2 km flat from the west, the climb, 1 km down on the other side."
  (concat [[-1000 0 500]] hill [[2000 2000 560]]))

(def from-the-south "The same climb from another road and on to another one."
  (concat [[1000 -1500 500]] hill [[3500 1000 640]]))
