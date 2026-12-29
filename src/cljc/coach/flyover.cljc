(ns coach.flyover
  "Pure. The flight over an activity's route, as a function of the film's time: `route` prepares the GPS stream once,
  `at` says for any second where the camera is and how far the athlete has come. The drawing is coach.flyover-map's.

  The route is resampled to `samples` points at even distances, so breaks take no time, and the camera follows a
  smoothed copy of it, so switchbacks don't shake it. Where the route has a highlight, its fastest stretch or its
  highest point, the flight slows down for a moment and `at` says how strongly its label shows."
  (:require [coach.track :as track]))

(def hidden-m "How much of the start and the finish is left out, as they are often at home." 200.0)
(def shortest-m "A shorter route has no flyover." 100.0)
(def ^:private samples 4000)
(def ^:private apart-m "Fixes nearer than this to the last one kept go: a watch that stands still draws a tangle." 5.0)

(def ^:private intro "Seconds of coming down to the start." 2.0)
(def ^:private outro "Seconds of rising until the whole route is in view." 3.5)
(def ^:private pause "Seconds a highlight adds to the flight." 1.5)

(defn seconds
  "The film's length for a route of `km` with `n` highlights: 14 s, 0.3 s for each km (45 s together at most), and what
  the highlights add."
  [km n]
  (+ (min 45.0 (+ 14.0 (* 0.3 km))) (* pause n)))

(defn- mix [a b k] (+ a (* k (- b a))))
(defn- clamp [x] (max 0.0 (min 1.0 x)))
(defn- smooth-step [x] (let [x (clamp x)] (* x x (- 3.0 (* 2.0 x)))))
(defn- turn "The way from direction `a` to `b` in degrees, -180 to 180: the shorter one." [a b]
  (let [d (- b a)] (- d (* 360.0 (Math/floor (/ (+ d 180.0) 360.0))))))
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
  "The stream's fixes as [lat lon height place in the stream], without those that are missing or too near the one
  before. Over the 180th meridian the longitudes go on, to 181 or -181."
  [{:keys [lat lon alt]}]
  (let [alts (or (filled alt) (repeat nil))
        pts  (for [[la lo a i] (map vector lat lon alts (range)) :when (and (number? la) (number? lo))] [la lo a i])]
    (reduce (fn [kept p]
              (if-let [[_ before :as last-kept] (peek kept)]
                (let [p (update p 1 #(if (> (abs (- % before)) 180) (+ before (turn before %)) %))]
                  (if (< (track/metres-between last-kept p) apart-m) kept (conj kept p)))
                [p]))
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

;; ---------------------------------------------------------------------------
;; Highlights

(def ^:private fastest-over
  "Seconds over which the fastest stretch is measured for a sport family, as under \"Peak values\" on the activity's page, and
  the m/s above which a value is a GPS error. The other families have no fastest stretch."
  {:run {:over 60 :most 10.0} :bike {:over 5 :most 35.0} :ski {:over 5 :most 45.0}})

(defn- fastest
  "The fastest stretch of `over` seconds, {:value m/s :i its middle's place in the stream}; nil without speeds, or when
  it is less than a quarter faster than the average while moving."
  [{:keys [t speed]} {:keys [over most]}]
  (let [ok?    (fn [v] (and (number? v) (<= 0.0 v most)))
        n      (min (count t) (count speed))
        t      (vec t)
        speed  (vec speed)
        sums   (vec (reductions + 0.0 (map #(if (ok? %) % 0.0) speed)))
        bad    (vec (reductions + 0 (map #(if (ok? %) 0 1) speed)))
        ;; how often the recording stopped up to each value: a few values can't stand for the whole time
        stops  (vec (reductions + 0 (map #(if (> (- %2 %1) (max 2 (/ over 6))) 1 0) t (rest t))))
        moving (filter #(and (ok? %) (> % 0.5)) speed)
        best   (loop [i 0 j 0 best nil]
                 (cond
                   (or (= i n) (= j n)) best
                   (< (- (t j) (t i)) (dec over)) (recur i (inc j) best)
                   :else (let [mean (/ (- (sums (inc j)) (sums i)) (- (inc j) i))]
                           (recur (inc i) (max j (inc i))
                                  ;; without gaps in the recording or in the speeds
                                  (if (and (= (stops i) (stops j)) (= (bad i) (bad (inc j)))
                                           (> mean (:value best 0.0)))
                                    {:value mean :i (quot (+ i j) 2)}
                                    best)))))]
    (when (and best (>= (:value best) (* 1.25 (/ (reduce + moving) (count moving))))) best)))

(defn- highlights
  "The route's highlights in the order the flight meets them, [{:kind :fastest or :highest, :value m/s or m, :progress
  the share of the route}]. A part of the route that is hidden has none, and none is shown in its place, as it
  wouldn't be the fastest or highest. The highest point counts on a route with 100 m between bottom and top, 50 m above
  the start."
  [stream family pts dist hide]
  (let [all      (peek dist)
        progress (fn [d] (/ (- d hide) (- all hide hide)))
        place    (fn [i] (progress (dist (max 0 (dec (count (take-while #(<= (nth % 3) i) pts)))))))
        fast     (some->> (fastest-over family) (fastest stream))
        ;; of all fixes: a summit may be too near the one before to be in `pts`
        alts     (keep (fn [[la lo a i]] (when (every? number? [la lo a]) [a i]))
                       (map vector (:lat stream) (:lon stream) (:alt stream) (range)))
        [top at] (when (seq alts) (reduce #(if (> (first %2) (first %1)) %2 %1) alts))
        low      (when top (apply min (map first alts)))]
    (->> [(when fast {:kind :fastest :value (:value fast) :progress (place (:i fast))})
          (when (and top (>= (- top low) 100) (>= (- top (ffirst alts)) 50))
            {:kind :highest :value top :progress (place at)})]
         (filter #(and % (<= 0.0 (:progress %) 1.0)))
         (sort-by :progress)
         vec)))

(def ^:private steps "Entries of the flight's schedule." 1000)

(defn- schedule
  "How far the flight is at even steps of its time, for the flight's `base` seconds without highlights: even, but slower
  around each of the `places` (shares of the route), which adds up to `pause` seconds each."
  [base places]
  (let [seconds-at (fn [p]
                     (reduce (fn [secs place] (+ secs (* pause (smooth-step (/ (+ 1.0 (* base (- p place))) 2.0)))))
                             (* base p) places))
        from       (seconds-at 0.0)
        until      (seconds-at 1.0)
        times      (mapv #(/ (- (seconds-at (/ % (double steps))) from) (- until from)) (range (inc steps)))]
    (loop [i 0 j 1 out []]
      (if (> i steps)
        out
        (let [u (/ i (double steps))]
          (if (and (< (times j) u) (< j steps))
            (recur i (inc j) out)
            (let [a (times (dec j)) b (times j)]
              (recur (inc i) j (conj out (/ (+ (dec j) (clamp (/ (- u a) (- b a)))) steps))))))))))

(defn route
  "The flight over a GPS stream {:t :lat :lon :alt :speed} (a value each second, some missing) of an activity of a sport
  `family` (coach.sport), `hide-m` of it left out at each end. Nil when what is left is too short:
  {:points [[lat lon height] …]  at even distances, height nil without any
   :length-m of all of it, :seconds the film's length, :highlights, and what `at` needs}"
  [stream family hide-m]
  (let [pts  (fixes stream)
        dist (distances pts)
        all  (peek dist)
        hide hide-m]
    (when (and (next pts) (>= (- all hide hide) shortest-m))
      (let [line   (resampled (mapv pop pts) dist hide (- all hide) samples)
            lights (highlights stream family pts dist hide)
            secs   (seconds (/ all 1000.0) (count lights))
            flight (- secs intro outro)
            base   (- flight (* pause (count lights)))
            shown  (- all hide hide)
            window (fn [s] (long (* samples (/ s base))))
            lats   (averaged (mapv first line) (window 0.5))
            lons   (averaged (mapv second line) (window 0.5))
            alts   (when (some-> line first peek) (mapv peek line))
            calm   (some-> alts (averaged 5))
            climb  (when calm (vec (reductions + 0.0 (map #(max 0.0 (- %2 %1)) calm (rest calm)))))
            [s n]  (apply (juxt min max) (map first line))
            [w e]  (apply (juxt min max) (map second line))]
        {:points     line
         :length-m   all
         :seconds    secs
         :flight     flight
         :schedule   (schedule base (map :progress lights))
         :highlights (mapv (fn [{:keys [progress] :as light}]
                             (assoc light :at (line (long (* progress (dec samples))))))
                           lights)
         :label-over (/ 1.0 base)
         :climb      climb
         :camera     {:lats lats :lons lons
                      :alts (some-> alts (averaged (window 1.2)))
                      :ways (averaged (directions lats lons (window 1.0) (/ shown samples)) (window 1.2))}
         ;; as much ground as the flight covers in two and a half seconds
         :width-m    (max 600.0 (min 15000.0 (* 2.5 (/ shown base))))
         :whole      {:lat (/ (+ s n) 2) :lon (/ (+ w e) 2)
                      :alt (when alts (/ (reduce + alts) samples))
                      :width-m (* 1.25 (track/metres-between [s w] [n e]))}}))))

;; ---------------------------------------------------------------------------
;; The flight

(defn- between "The value of `xs` at the share `p` of the way." [xs p]
  (let [x (* p (dec (count xs)))
        i (min (long x) (- (count xs) 2))]
    (mix (xs i) (xs (inc i)) (- x i))))

(def ^:private tilt "How far the camera looks up from straight down during the flight, in degrees." 65.0)
(def ^:private looks "Places along the route at which `clear-view` looks for mountains in between." 160)
(def ^:private clearance
  "How far above the ground the line of sight passes, for each metre away from the athlete: with room below it, so that
  the route just done is in sight too, and no near summit fills the picture."
  0.15)

(defn clear-view
  "The `route` with a camera that looks down more steeply where a mountain would stand between it and the athlete.
  `height-at` gives the ground's height at [lat lon], nil where it isn't known; the camera is `reach` times `:width-m`
  away from what it looks at."
  [{:keys [camera width-m] :as route} height-at reach]
  (if-not (:alts camera)
    route
    (let [away   (* reach width-m)
          clear? (fn [lat lon alt back pitch]
                   (let [low (* away (Math/sin (* degree pitch))) high (* away (Math/cos (* degree pitch)))]
                     (every? (fn [k]
                               (let [m      (* k low)
                                     ground (height-at (+ lat (/ (* m (Math/cos back)) degree-m))
                                                       (+ lon (/ (* m (Math/sin back))
                                                                 (* degree-m (Math/cos (* degree lat))))))]
                                 (or (nil? ground) (> (+ alt (* k high)) (+ ground 5.0 (* clearance m))))))
                             (map #(/ % 24.0) (range 1 25)))))
          best   (mapv (fn [i]
                         (let [p (/ i (dec looks) 1.0)
                               [lat lon alt way] (map #(between (% camera) p) [:lats :lons :alts :ways])
                               ;; from the athlete, not from the smoothed height of the camera's path
                               here (max alt (or (height-at lat lon) alt))]
                           (or (some #(when (clear? lat lon here (* degree (+ way 180.0)) %) %)
                                     (range tilt 20.0 -5.0))
                               20.0)))
                       (range looks))
          near   (fn [i] (subvec best (max 0 (- i 6)) (min looks (+ i 7))))]
      ;; steep in time: the steepest of the neighbours, then smoothed over the same stretch
      (assoc-in route [:camera :tilts] (averaged (mapv #(apply min (near %)) (range looks)) 3)))))

(defn at
  "Second `s` of the film over a `route`:
  {:progress  the share of the route done, :climbed the share of its climbing (nil without heights)
   :here [lat lon height]  the athlete
   :lat :lon :alt  what the camera looks at, :width-m of ground there across the picture's shorter side
   :pitch :bearing  in degrees
   :labels    how strongly each highlight's label shows, 0 to 1: while the athlete passes and again at the end}"
  [{:keys [flight schedule points highlights label-over climb camera width-m whole]} s]
  (let [u    (clamp (/ (- s intro) flight))
        p    (between schedule (clamp (mix u (smooth-step u) 0.25)))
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
     :width-m  (mix (mix (* 3.0 width-m) width-m in) far out)
     :pitch    (mix (mix 35.0 (or (cam :tilts) tilt) in) 45.0 out)
     :bearing  (cam :ways)
     :labels   (mapv (fn [{:keys [progress]}]
                       ;; from half a second of flight before the place to one after it
                       (let [away (/ (- p progress) label-over)]
                         (max out (* (smooth-step (/ (+ away 0.6) 0.4)) (- 1.0 (smooth-step (/ (- away 1.0) 0.4)))))))
                     highlights)}))
