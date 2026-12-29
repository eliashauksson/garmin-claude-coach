(ns coach.flyover
  "Pure. The flight over an activity's route, as a function of the film's time: `route` prepares the GPS stream once,
  `at` says for any second where the camera is and how far the athlete has come. The drawing is coach.flyover-map's.

  The route is resampled to `samples` points at even distances, so breaks take no time, and the camera follows a
  smoothed copy of it, so switchbacks don't shake it."
  (:require [coach.track :as track]))

(def hidden-m "How much of the start and the finish is left out, as they are often at home." 200.0)
(def shortest-m "A shorter route has no flyover." 100.0)
(def ^:private samples 4000)
(def ^:private apart-m "Fixes nearer than this to the last one kept go: a watch that stands still draws a tangle." 5.0)

(def ^:private intro "Seconds of coming down to the start." 2.5)
(def ^:private outro "Seconds of rising until the whole route is in view." 3.5)

(defn seconds
  "The film's length for a route of `km`: 20 s and half a second for each km, at most a minute."
  [km]
  (min 60.0 (+ 20.0 (* 0.5 km))))

(defn- mix [a b k] (+ a (* k (- b a))))
(defn- clamp [x] (max 0.0 (min 1.0 x)))
(defn- smooth-step [x] (let [x (clamp x)] (* x x (- 3.0 (* 2.0 x)))))
(def ^:private degree "One degree in radians." (/ #?(:clj Math/PI :cljs js/Math.PI) 180.0))
(def ^:private degree-m "One degree of latitude in metres." (* 6371000.0 degree))

;; ---------------------------------------------------------------------------
;; The route

(defn- filled
  "The heights with each missing one replaced by the last known, the first ones by the next; nil without any."
  [alts]
  (when-let [first-known (some #(when (number? %) %) alts)]
    (vec (rest (reductions (fn [before a] (if (number? a) a before)) first-known alts)))))

(defn- fixes
  "The stream's fixes as [lat lon height], without those that are missing or too near the one before."
  [{:keys [lat lon alt]}]
  (let [alts (or (filled alt) (repeat nil))
        pts  (for [[la lo a] (map vector lat lon alts) :when (and (number? la) (number? lo))] [la lo a])]
    (reduce (fn [kept p]
              (if (and (seq kept) (< (track/metres-between (peek kept) p) apart-m)) kept (conj kept p)))
            [] pts)))

(defn- distances "Metres from the start to each point." [pts]
  (vec (reductions + 0.0 (map track/metres-between pts (rest pts)))))

(defn- resampled
  "`n` points at even distances between `from` and `to` metres along the points `pts`, which are `dist` metres from
  the start."
  [pts dist from to n]
  (loop [i 0 j 1 out []]
    (if (= i n)
      out
      (let [d (mix from to (/ (double i) (dec n)))]
        (if (and (< (dist j) d) (< j (dec (count pts))))
          (recur i (inc j) out)
          (let [a (dist (dec j)) b (dist j)
                k (if (> b a) (clamp (/ (- d a) (- b a))) 0.0)]
            (recur (inc i) j
                   (conj out (mapv #(when %1 (mix %1 %2 k)) (pts (dec j)) (pts j))))))))))

(defn- averaged
  "Each value as the mean of those up to `w` places away, twice over; beyond the ends the end's value goes on."
  [xs w]
  (let [once (fn [xs]
               (let [n    (count xs)
                     sums (vec (reductions + 0.0 (concat (repeat w (first xs)) xs (repeat w (peek xs)))))]
                 (mapv #(/ (- (sums (+ % w w 1)) (sums %)) (+ w w 1.0)) (range n))))]
    (if (pos? w) (once (once xs)) xs)))

(defn- turn "The way from direction `a` to `b` in degrees, -180 to 180: the shorter one." [a b]
  (let [d (- b a)] (- d (* 360.0 (Math/floor (/ (+ d 180.0) 360.0))))))

(defn- directions
  "The direction of travel at each point in degrees from north, over `w` places both ways. It goes on past 360, so that
  neighbours are always near each other. Where the route goes round on the spot, the direction before stays."
  [lats lons w step-m]
  (let [n      (count lats)
        shrink (Math/cos (* degree (lats 0)))
        along  (fn [i]
                 (let [a (max 0 (- i w)) b (min (dec n) (+ i w))
                       north (* degree-m (- (lats b) (lats a)))
                       east  (* degree-m shrink (- (lons b) (lons a)))]
                   (when (> (Math/sqrt (+ (* north north) (* east east))) (* 0.15 step-m (- b a)))
                     (/ (Math/atan2 east north) degree))))
        ways   (mapv along (range n))
        start  (or (some identity ways) 0.0)]
    (vec (rest (reductions (fn [before d] (if d (+ before (turn before d)) before)) start ways)))))

(defn route
  "The flight over a GPS stream {:lat :lon :alt} (a value each second, some missing), `hide-m` of it left out at each
  end, but at most a fifth. Nil when the route is too short:
  {:points [[lat lon height] …]  at even distances, height nil without any
   :length-m of all of it, :seconds the film's length, and what `at` needs}"
  [stream hide-m]
  (let [pts  (fixes stream)
        dist (distances pts)
        all  (peek dist)]
    (when (and (next pts) (>= all shortest-m))
      (let [hide   (min hide-m (/ all 5.0))
            line   (resampled pts dist hide (- all hide) samples)
            secs   (seconds (/ all 1000.0))
            flight (- secs intro outro)
            shown  (- all hide hide)
            window (fn [s] (long (* samples (/ s flight))))
            lats   (averaged (mapv first line) (window 0.8))
            lons   (averaged (mapv second line) (window 0.8))
            alts   (when (some-> line first peek) (mapv peek line))
            calm   (some-> alts (averaged 5))
            climb  (when calm (vec (reductions + 0.0 (map #(max 0.0 (- %2 %1)) calm (rest calm)))))
            [s n]  (apply (juxt min max) (map first line))
            [w e]  (apply (juxt min max) (map second line))]
        {:points   line
         :length-m all
         :seconds  secs
         :flight   flight
         :climb    climb
         :camera   {:lats lats :lons lons
                    :alts (some-> alts (averaged (window 1.5)))
                    :ways (averaged (directions lats lons (window 1.0) (/ shown samples)) (window 1.2))}
         ;; as much ground as the flight covers in six seconds
         :width-m  (max 900.0 (min 25000.0 (* 6.0 (/ shown flight))))
         :whole    {:lat (/ (+ s n) 2) :lon (/ (+ w e) 2)
                    :alt (when alts (/ (reduce + alts) samples))
                    :width-m (* 1.25 (track/metres-between [s w] [n e]))}}))))

;; ---------------------------------------------------------------------------
;; The flight

(defn- between "The value of `xs` at the share `p` of the way." [xs p]
  (let [x (* p (dec (count xs)))
        i (min (long x) (- (count xs) 2))]
    (mix (xs i) (xs (inc i)) (- x i))))

(defn at
  "Second `s` of the film over a `route`:
  {:progress  the share of the route done, :climbed the share of its climbing (nil without heights)
   :here [lat lon height]  the athlete
   :lat :lon :alt  what the camera looks at, :width-m of ground there across the picture's shorter side
   :pitch :bearing  in degrees}"
  [{:keys [flight points climb camera width-m whole]} s]
  (let [u    (clamp (/ (- s intro) flight))
        p    (clamp (mix u (smooth-step u) 0.25))
        in   (smooth-step (/ s intro))
        out  (smooth-step (/ (- s intro flight) outro))
        cam  (fn [k] (some-> (k camera) (between p)))
        axis (fn [i] (between (mapv #(nth % i) (let [j (min (long (* p (dec samples))) (- samples 2))]
                                                 [(points j) (points (inc j))]))
                              (let [x (* p (dec samples))] (- x (min (long x) (- samples 2))))))
        far  (max width-m (:width-m whole))]
    {:progress p
     :climbed  (when climb (if (pos? (peek climb)) (/ (between climb p) (peek climb)) p))
     :here     [(axis 0) (axis 1) (when (:alts camera) (axis 2))]
     :lat      (mix (cam :lats) (:lat whole) out)
     :lon      (mix (cam :lons) (:lon whole) out)
     :alt      (when (:alts camera) (mix (cam :alts) (:alt whole) out))
     :width-m  (mix (mix (* 2.2 width-m) width-m in) far out)
     :pitch    (mix (mix 35.0 60.0 in) 45.0 out)
     :bearing  (cam :ways)}))
