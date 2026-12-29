(ns coach.route
  "Pure. A planned route (the route builder, coach.routes): what BRouter's answer means and what follows from it: the
  ground under the wheels, climbing, time, round trips, GPX.

  A route's line is a vector of [lon lat height kind]; `kind` belongs to the piece that ends at the point: the ground
  (0 paved, 1 gravel, 2 natural), +4 when that is assumed because the map doesn't say, +8 on a main road."
  (:require [clojure.string :as str]
            [coach.track :as track]))

(def sports
  "What the builder plans for. `:setting` is the hundreds of the profile's `setting` (resources/brouter/*.brf);
  `:km` the shortest, longest and first proposed round trip; `:types` the recorded activities its time learns from;
  `:ground` the ground those are taken to be on."
  {"road"   {:profile "bike" :setting 0   :km [15 100 50] :types #{"road_biking" "cycling"} :ground [0]}
   "gravel" {:profile "bike" :setting 100 :km [10 80 35]  :types #{"gravel_cycling"}        :ground [0 1]}
   "hike"   {:profile "foot" :setting 0   :km [4 30 12]   :types #{"hiking"}                :ground [2]}
   "trail"  {:profile "foot" :setting 100 :km [4 40 14]   :types #{"trail_running"}         :ground [2]}})

(defn setting
  "The number a profile gets for its three settings: sport, preference (0 to 2) and \"avoid climbs\"."
  [sport pref flat?]
  (+ (:setting (sports sport)) (* 10 pref) (if flat? 1 0)))

;; ---------------------------------------------------------------------------
;; Ground, from OpenStreetMap's tags. The profiles hold the same rules (`ground`), as they choose by them.

(def ^:private paved
  #{"asphalt" "paved" "concrete" "paving_stones" "sett" "cobblestone" "metal" "wood" "grass_paver"})
(def ^:private gravel #{"gravel" "fine_gravel" "compacted" "pebblestone" "unpaved"})

(defn tags
  "\"highway=track surface=gravel\" as a map."
  [s]
  (into {} (keep (fn [kv] (let [[k v] (str/split kv #"=" 2)] (when v [k v]))))
        (str/split (or s "") #"\s+")))

(defn ground
  "[ground assumed?] of a way: from `surface`, else from the track's grade, else assumed from the kind of way. An
  ordinary road without a surface is paved, and that is safe to say."
  [{:strs [surface tracktype highway]}]
  (cond
    surface   [(cond (paved surface) 0 (gravel surface) 1 :else 2) false]
    tracktype [(case tracktype "grade1" 0 ("grade2" "grade3") 1 2) false]
    :else     [(case highway "track" 1 ("path" "bridleway") 2 0)
               (contains? #{"track" "path" "bridleway" "service" "footway" "pedestrian"} highway)]))

(defn kind
  "The kind of a way (see the namespace) from its tags."
  [{:strs [highway] :as ts}]
  (let [[g assumed?] (ground ts)]
    (+ g
       (if assumed? 4 0)
       (if (#{"secondary" "secondary_link" "primary" "primary_link" "trunk" "trunk_link"} highway) 8 0))))

(defn ground-of [kind] (bit-and kind 3))
(defn assumed? [kind] (bit-test kind 2))
(defn main-road? [kind] (bit-test kind 3))

(defn line
  "The line of BRouter's GeoJSON answer (keys as strings). Its `messages` are the pieces between two changes of the
  tags, each with the point it ends at (in millionths of a degree), in the order of the coordinates."
  [answer]
  (let [{:strs [geometry properties]} (get-in answer ["features" 0])
        [head & rows] (get properties "messages")
        col   (zipmap head (range))
        micro (fn [x] #?(:clj (Math/round (* 1e6 (double x))) :cljs (js/Math.round (* 1e6 x))))
        num   (fn [s] #?(:clj (parse-long (str s)) :cljs (js/parseInt s 10)))
        ends  (mapv (fn [row] [(num (nth row (col "Longitude"))) (num (nth row (col "Latitude")))
                               (kind (tags (nth row (col "WayTags"))))])
                    rows)]
    (loop [[[lon lat h :as p] & more] (get geometry "coordinates") i 0 last-h nil out (transient [])]
      (if-not p
        (persistent! out)
        (let [h        (or h last-h 0)
              [x y k]  (get ends (min i (dec (count ends))) [nil nil 4])
              end?     (and (< i (dec (count ends))) (= x (micro lon)) (= y (micro lat))
                            (pos? (count out)))]
          (recur more (if end? (inc i) i) h (conj! out [lon lat h k])))))))

;; ---------------------------------------------------------------------------
;; Distance, heights, time

(defn metres [[lon1 lat1] [lon2 lat2]] (track/metres-between [lat1 lon1] [lat2 lon2]))

(defn distances
  "Metres from the start at every point of the line."
  [line]
  (vec (reductions + 0.0 (map metres line (rest line)))))

(def ^:private step-m "Heights are read about this far apart." 20)
(def ^:private around "How many of them on each side a height is the mean with." 3)
(def ^:private hysteresis-m "A rise or fall counts once it is more than this." 5)

(defn samples
  "Heights read every `:step` metres along the way and smoothed: {:step :h :i}, `:i` the point of the line each piece
  up to a sample ends at. `d`: metres from the start per point, `heights`: per point."
  [d heights]
  (let [total (peek d)
        n     (max 2 (inc (int (+ 0.5 (/ total step-m)))))
        top   (- (count d) 1)
        [raw at] (loop [i 0 k 1 raw (transient []) at (transient [])]
                   (if (= i n)
                     [(persistent! raw) (persistent! at)]
                     (let [m  (/ (* total i) (dec n))
                           k  (loop [k k] (if (and (< k top) (< (d k) m)) (recur (inc k)) k))
                           a  (d (dec k))
                           u  (if (> (d k) a) (min 1.0 (/ (- m a) (- (d k) a))) 1.0)
                           h0 (heights (dec k))]
                       (recur (inc i) k (conj! raw (+ h0 (* u (- (heights k) h0)))) (conj! at k)))))
        smooth (mapv (fn [i]
                       (let [from (max 0 (- i around)) to (min n (+ i around 1))]
                         (/ (reduce + (subvec raw from to)) (double (- to from)))))
                     (range n))]
    {:step (/ total (dec n)) :h smooth :i at}))

(defn climbing
  "[up down] in metres over smoothed heights: small wobbles don't add up."
  [h]
  (let [[up down] (reduce (fn [[up down ref :as acc] x]
                            (let [q (- x ref)]
                              (cond (> q hysteresis-m)     [(+ up q) down x]
                                    (< q (- hysteresis-m)) [up (- down q) x]
                                    :else                  acc)))
                          [0.0 0.0 (first h)] h)]
    [up down]))

(defn speed
  "Metres per second at the slope `g` (rise over run) on this ground: a general model, not the athlete's own."
  [sport g ground]
  (case (:profile (sports sport))
    "bike" (let [flat (* (/ (if (= sport "road") 27 25) 3.6) ([1 0.82 0.6] ground))]
             (if (pos? g)
               (* (min flat (/ 0.22 g)) (if (> g 0.02) 0.97 1))
               (min ([13 9 5] ground) (* flat (- 1 (* 7 g))))))
    "foot" (let [[kmh lift] (if (= sport "hike") [4.8 9] [9.5 7])]
             (/ kmh 3.6 (+ 1 (* lift (max 0 g)) (* 5 (max 0 (- (- g) 0.1))))))))

(defn seconds
  "How long the model takes over smoothed heights `step` metres apart; `grounds`: the ground of each piece."
  [sport step h grounds]
  (if (pos? step)
    (reduce + 0.0 (map (fn [a b g] (/ step (speed sport (/ (- b a) step) g))) h (rest h) grounds))
    0.0))

(defn measure
  "The figures of a line: metres (`:distance`, `:up`, `:down`, `:assumed`, `:main_roads`, and `:ground` per kind of
  ground), the highest point `:high` and the model's `:seconds`."
  [sport line]
  (let [d      (distances line)
        {:keys [step h i]} (samples d (mapv #(nth % 2) line))
        kinds  (mapv #(nth (line %) 3) (rest i))
        [up down] (climbing h)
        length (fn [f] (* step (count (filter f kinds))))]
    {:distance (peek d) :up up :down down :high (reduce max h)
     :ground     (mapv (fn [g] (length #(= g (ground-of %)))) (range 3))
     :assumed    (length assumed?)
     :main_roads (length main-road?)
     :seconds    (seconds sport step h (map ground-of kinds))}))

(def min-activities "From this many recorded activities on, the time is the athlete's own." 5)

(defn own-factor
  "The athlete's factor on the model: the median of recorded over modelled time of their activities ([recorded
  modelled] each), {:factor :activities}; 1 while there are too few."
  [pairs]
  (let [ratios (vec (sort (for [[recorded modelled] pairs :when (and recorded modelled (pos? modelled))]
                            (/ recorded (double modelled)))))
        n      (count ratios)]
    {:activities n
     :factor     (if (< n min-activities)
                   1.0
                   (/ (+ (ratios (quot (dec n) 2)) (ratios (quot n 2))) 2))}))

;; ---------------------------------------------------------------------------
;; Round trips: points on a circle through the start, joined by BRouter, then judged

(def directions "Where a round trip can lead, in degrees." (vec (range 0 360 45)))
(def ^:private max-off "A loop may miss the asked length by this share." 0.15)
(def ^:private max-twice "This share of a loop may be ridden twice." 0.15)

(defn circle
  "The start and three points of a circle of radius `r` metres that leads towards `direction` (degrees from north)."
  [[lon lat] r direction]
  (let [rad  (/ #?(:clj Math/PI :cljs js/Math.PI) 180)
        a    (* rad direction)
        put  (fn [ahead side]
               [(+ lon (/ (* r (+ (* ahead (Math/sin a)) (* side (Math/cos a)))) (* 111195 (Math/cos (* rad lat)))))
                (+ lat (/ (* r (- (* ahead (Math/cos a)) (* side (Math/sin a)))) 111195))])]
    [[lon lat] (put 1 -1) (put 2 0) (put 1 1)]))

(defn cut-spurs
  "The line without its dead ends: wherever it goes back over the piece it just came by, both are left out."
  [line]
  (let [same? (fn [a b] (and (= (first a) (first b)) (= (second a) (second b))))]
    (reduce (fn [out p]
              (let [n (count out)]
                (cond (and (pos? n) (same? p (peek out)))           out
                      (and (> n 1) (same? p (nth out (- n 2))))     (pop out)
                      :else                                         (conj out p))))
            [] line)))

(defn twice
  "The metres of a line that go over a piece it has been on before, either way."
  [line]
  (first (reduce (fn [[sum seen] [a b]]
                   (let [k #{(subvec a 0 2) (subvec b 0 2)}]
                     (if (seen k) [(+ sum (metres a b)) seen] [sum (conj seen k)])))
                 [0.0 #{}] (partition 2 1 line))))

(defn nearest
  "The index of the line's point nearest to [lon lat]."
  [line p]
  (first (reduce (fn [[_ best :as acc] [i q]] (let [d (metres p q)] (if (< d best) [i d] acc)))
                 [0 #?(:clj Double/MAX_VALUE :cljs js/Infinity)] (map-indexed vector line))))

(defn fits?
  "Whether a loop is worth showing: near the asked length, and hardly the same way twice."
  [goal-m distance twice-m]
  (and (pos? distance)
       (<= (abs (- distance goal-m)) (* max-off goal-m))
       (<= twice-m (* max-twice distance))))

(defn via-indices
  "Where on the line each of the route's points lies, in their order: the first place not before the one of the
  point before that is as near as any (to a metre)."
  [line points]
  (let [n (count line)]
    (loop [[p & more] points from 0 out []]
      (if-not p
        out
        (let [ds   (mapv #(metres p (line %)) (range from n))
              best (reduce min ds)
              i    (+ from (first (keep-indexed (fn [i x] (when (<= x (inc best)) i)) ds)))]
          (recur more i (conj out i)))))))

(defn- shared-with
  "The share of `a`'s points that `b` has too."
  [a b]
  (let [points #(set (map (fn [[x y]] [x y]) %)) pa (points a) pb (points b)]
    (/ (count (filter pb pa)) (max 1.0 (count pa)))))

(defn pick-loops
  "Up to three of the `loops` ({:line :off :twice :distance :main_roads}), the best first and each unlike those
  before it."
  [loops]
  (let [score (fn [{:keys [off twice distance main_roads]}]
                (+ (* 2.5 off) (/ (+ (* 2 twice) main_roads) distance)))]
    (reduce (fn [picked l]
              (if (and (< (count picked) 3) (every? #(< (shared-with (:line l) (:line %)) 0.6) picked))
                (conj picked l)
                picked))
            [] (sort-by score loops))))

(defn towards
  "The directions a round trip is looked for in: all of them, or around the `wanted` one (degrees)."
  [wanted]
  (if wanted (mapv #(mod (+ wanted %) 360) [0 -20 20 -40 40 60 -60 180]) directions))

;; ---------------------------------------------------------------------------
;; For the page: the pieces of the line on the map, the height profile

(defn runs
  "Neighbours of the same `[from to value]`: the kinds [0 0 1] are [[0 2 0] [2 3 1]]."
  [values]
  (reduce (fn [out [i v]]
            (if (= v (nth (peek out) 2 ::none)) (conj (pop out) (assoc (peek out) 1 (inc i))) (conj out [i (inc i) v])))
          [] (map-indexed vector values)))

(defn pieces
  "The line cut where the ground, or knowing it, changes: [{:ground :assumed :points}], each piece starting where the
  one before it ends."
  [line]
  (mapv (fn [[from to [g a]]] {:ground g :assumed a :points (subvec line from (inc to))})
        (runs (mapv (fn [[_ _ _ k]] [(ground-of k) (assumed? k)]) (rest line)))))

(defn profile
  "What the height profile draws: {:step :h :kinds :points}, for each sample its height, the kind of the piece up to it
  and the index of the line's point it lies before."
  [line]
  (let [{:keys [step h i]} (samples (distances line) (mapv #(nth % 2) line))]
    {:step step :h h :points i :kinds (mapv #(nth (line %) 3) i)}))

(defn slope
  "The slope in percent around sample `i` of a profile, over some 160 m."
  [{:keys [step h]} i]
  (let [from (max 0 (- i 4)) to (min (dec (count h)) (+ i 4))]
    (if (and (pos? step) (> to from)) (/ (* 100 (- (h to) (h from))) (* step (- to from))) 0)))

;; ---------------------------------------------------------------------------
;; The squares of 5° BRouter's roads come in

(defn square
  "The name of the square a place is in, by its south-west corner: [7.5 46.9] is in \"E5_N45\"."
  [[lon lat]]
  (let [corner (fn [x] (* 5 (int (Math/floor (/ x 5.0)))))
        x      (corner lon) y (corner lat)]
    (str (if (neg? x) "W" "E") (abs x) "_" (if (neg? y) "S" "N") (abs y))))

(defn squares
  "The squares the points and the straight lines between them are in, in their order."
  [points]
  (let [between (fn [[x1 y1] [x2 y2]] (for [i (range 51)] [(+ x1 (* i 0.02 (- x2 x1))) (+ y1 (* i 0.02 (- y2 y1)))]))]
    (vec (distinct (map square (cons (first points) (mapcat between points (rest points))))))))

;; ---------------------------------------------------------------------------
;; GPX

(defn- xml [s] (str/escape (str s) {\& "&amp;" \< "&lt;" \> "&gt;" \" "&quot;" \' "&apos;"}))

(defn fixed
  "`x` with that many digits after the point, a point in every language."
  [x digits]
  #?(:clj (String/format java.util.Locale/ROOT (str "%." digits "f") (object-array [(double x)]))
     :cljs (.toFixed x digits)))

(defn gpx
  "A track with heights, for a watch or another app. The roads are OpenStreetMap's, whose licence wants to be named."
  [name line]
  (str "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
       "<gpx version=\"1.1\" creator=\"Garmin Coach\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n"
       "<metadata><name>" (xml name) "</name><copyright author=\"OpenStreetMap contributors\">"
       "<license>https://www.openstreetmap.org/copyright</license></copyright></metadata>\n"
       "<trk><name>" (xml name) "</name><trkseg>\n"
       (str/join (for [[lon lat h] line]
                   (str "<trkpt lat=\"" (fixed lat 6) "\" lon=\"" (fixed lon 6) "\"><ele>" (fixed h 1)
                        "</ele></trkpt>\n")))
       "</trkseg></trk>\n</gpx>\n"))
