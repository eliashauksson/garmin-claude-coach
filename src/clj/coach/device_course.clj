(ns coach.device-course
  "Pure. A planned route (coach.route: a line of [lon lat height kind]) as the course Garmin Connect saves, and as the
  file and type COROS takes."
  (:require [clojure.string :as str]
            [coach.route :as route]))

(def garmin-types
  "Garmin Connect's activity types for the builder's sports."
  {"road" 10 "gravel" 143 "hike" 3 "trail" 6})

(def coros-types
  "COROS knows two kinds of route: cycling and on foot."
  {"road" 1 "gravel" 1 "hike" 2 "trail" 2})

(def ^:private max-off-m "How far the thinned line may be from the drawn one." 3.0)
(def ^:private max-off-height-m 2.0)

(defn- flat-line
  "The line in metres around its first point, with the way done and the height: [x y along h]. Good for the few
  kilometres between two points that stay."
  [line]
  (let [[lon0 _] (first line)
        k  111195.0]
    (mapv (fn [[lon lat h] along] [(* k (Math/cos (Math/toRadians lat)) (- lon lon0)) (* k lat) along h])
          line (route/distances line))))

(defn- off
  "How far the point is from the piece `a`-`b`, and its height from the one the piece has there, in shares of what is
  allowed: over 1 it has to stay."
  [[ax ay aa ah] [bx by ba bh] [x y along h]]
  (let [dx (- bx ax) dy (- by ay) len2 (+ (* dx dx) (* dy dy))
        t  (if (pos? len2) (-> (/ (+ (* (- x ax) dx) (* (- y ay) dy)) len2) (max 0.0) (min 1.0)) 0.0)
        s  (if (> ba aa) (/ (- along aa) (- ba aa)) 0.0)]
    (max (/ (Math/hypot (- x (+ ax (* t dx))) (- y (+ ay (* t dy)))) max-off-m)
         (/ (abs (- h (+ ah (* s (- bh ah))))) max-off-height-m))))

(defn- far-along
  "How far the point is along the straight line from `a` towards `b`, in metres."
  [[ax ay] [bx by] [x y]]
  (let [dx (- bx ax) dy (- by ay) len (Math/hypot dx dy)]
    (if (pos? len) (/ (+ (* (- x ax) dx) (* (- y ay) dy)) len) 0.0)))

(defn- turn-back
  "Where the line between points `a` and `b` turns back on itself by more than it may: the index of the turn, or nil.
  On a straight road such a stretch lies on the piece from `a` to `b`, so `off` doesn't see it."
  [ps a b]
  (loop [i (inc a) far 0.0 turn nil]
    (when (<= i b)
      (let [d (far-along (ps a) (ps b) (ps i))]
        (cond (and turn (> (- far d) max-off-m)) turn
              (> d far)                          (recur (inc i) d i)
              :else                              (recur (inc i) far turn))))))

(defn thin
  "Fewer points: those a watch needs for the same line within 3 m and the same heights within 2 m (Douglas-Peucker).
  The first, the last, the highest, the lowest and where it turns back on itself stay."
  [line]
  (let [ps      (flat-line line)
        n       (count ps)
        height  #(nth (nth line %) 2)
        corners (sort (distinct [0 (apply max-key height (range n)) (apply min-key height (range n)) (dec n)]))]
    (loop [todo (vec (partition 2 1 corners)) stay (set corners)]
      (if-let [[a b] (peek todo)]
        (let [[_ i] (reduce (fn [[w _ :as best] i]
                                  (let [o (off (ps a) (ps b) (ps i))] (if (> o w) [o i] best)))
                                [1.0 nil] (range (inc a) b))
              i         (or i (turn-back ps a b))]
          (if i
            (recur (conj (pop todo) [a i] [i b]) (conj stay i))
            (recur (pop todo) stay)))
        (mapv line (sort stay))))))

(defn garmin-course
  "What Garmin Connect's course service saves, private. Its own import of a GPX file drops the heights, so the course
  is made here. `figures`: `route/measure`'s, for the climbing, which Garmin takes as sent."
  [{:keys [sport line figures] route-name :name}]
  (let [line  (thin line)
        point (fn [[lon lat h] along] {:latitude lat :longitude lon :elevation h :distance along :timestamp nil})
        ps    (mapv point line (route/distances line))
        lats  (map :latitude ps) lons (map :longitude ps)
        [south north west east] [(reduce min lats) (reduce max lats) (reduce min lons) (reduce max lons)]]
    {:courseName route-name :description nil
     :activityTypePk (garmin-types sport)
     :rulePK 2 ; private
     :sourceTypeId 3 ; a file
     :openStreetMap false :matchedToSegments false :includeLaps false
     :hasShareableEvent false :hasTurnDetectionDisabled false
     :userProfilePk nil :userGroupPk nil :geoRoutePk nil :sourcePk nil :virtualPartnerId nil :elapsedSeconds nil
     :distanceMeter (:distance (peek ps))
     :elevationGainMeter (:up figures) :elevationLossMeter (:down figures)
     :startPoint (assoc (first ps) :distance nil)
     :coursePoints []
     :boundingBox {:center     {:latitude (/ (+ south north) 2) :longitude (/ (+ west east) 2)}
                   :lowerLeft  {:latitude south :longitude west}
                   :upperRight {:latitude north :longitude east}
                   :lowerLeftLatIsSet true :lowerLeftLongIsSet true :upperRightLatIsSet true :upperRightLongIsSet true}
     :geoPoints ps}))

(defn coros-file
  "The arguments of COROS's uploadRouteFile."
  [{:keys [sport line] route-name :name}]
  (let [short-name (subs route-name 0 (min 95 (count route-name)))] ; COROS cuts longer ones
    {"fileName"    (str (str/trim (str/replace short-name #"[\\/:*?\"<>|\u0000-\u001f]+" "-")) ".gpx")
     "fileContent" (route/gpx route-name (thin line))
     "routeName"   short-name
     "routeType"   (coros-types sport)}))

(defn coros-refusal
  "Why COROS didn't take the file, from its answer: :known when it has it already, :refused, :unsure when it says
  nothing, or nil when it took it."
  [answer]
  (let [none #"(?i)\"?\w*(duplicate|fail|error)\w*\"?\s*[:=]?\s*\"?(0|false|null|nil)\b" ; "failed": 0
        s    (str/replace (str answer) none "")]
    (cond (or (nil? answer) (and (coll? answer) (empty? answer)) (str/blank? (str answer))) :unsure
          (re-find #"(?i)already (been )?(imported|exist|upload|process|being)|still being processed|duplicate" s) :known
          (re-find #"(?i)\b(reject|refus|fail|invalid|unsupported|error|too large|not (be )?accepted|could ?n.t|can ?not|could not)|\b(success|accepted|ok)\w*\"?\s*[:=]?\s*\"?false" s) :refused)))
