(ns coach.hill-loops
  "Pure. Where a round trip should lead that climbs as little, or as much, as it can: the terrain as a square of `side`
  by `side` places, on which the flattest (or hilliest) ways are looked for without knowing any road. That gives the
  three points the engine (coach.routing) then joins along real ones."
  (:import (java.util Comparator PriorityQueue)))

(set! *warn-on-reflection* true)

(def ^:const ^:private side 80)
(def ^:private deg-m 111195.0)
(def ^:private per-climb "So many metres of detour a metre of climbing is worth where climbs are avoided." 60.0)
(def ^:private level "So much longer level ground feels where climbs are sought, as in the engine's profiles." 5.0)
(def ^:private steep
  "The slope from which a climb is as good as it gets, as in the profiles." {"road" 0.08 "gravel" 0.08 "hike" 0.15 "trail" 0.15})

(def ^:private middle (quot side 2))
(def ^:private centre (+ middle (* side middle)))

(defn places
  "The square's places [lon lat] around the `start`, row by row from the south-west, for a round trip of `goal` metres."
  [[lon lat] goal]
  (let [cell (/ (* 0.9 goal) (dec side))
        k    (* deg-m (Math/cos (Math/toRadians lat)))]
    (vec (for [y (range side) x (range side)]
           [(+ lon (/ (* cell (- x middle)) k)) (+ lat (/ (* cell (- y middle)) deg-m))]))))

(defn- water
  "The places that lie on a lake: as high as their neighbours on all sides, to 30 cm."
  [^doubles hs]
  (let [lake (boolean-array (* side side))]
    (doseq [y (range 1 (dec side)) x (range 1 (dec side))
            :let [n (+ x (* side y)) h (aget hs n)]
            :when (every? #(< (Math/abs (- h (aget hs (+ n (long %))))) 0.3) [1 -1 side (- side)])]
      (aset lake n true))
    lake))

(defn- ways-from
  "The best way over the terrain from place number `from` to every other: {:length :up}, metres by place. The climbing
  is half of all ups and downs, as a round trip goes down what it goes up."
  [{:keys [^doubles hs ^booleans lake cell steep]} from]
  (let [n     (* side side)
        cell  (double cell)
        diag  (* cell (Math/sqrt 2.0))
        steep (double (or steep 0.0)) ; 0: climbs are avoided
        from  (long from)
        cost  (double-array n Double/POSITIVE_INFINITY)
        len   (double-array n Double/POSITIVE_INFINITY)
        up    (double-array n Double/POSITIVE_INFINITY)
        queue (PriorityQueue. 4096 (reify Comparator
                                     (compare [_ a b] (Double/compare (aget ^doubles a 0) (aget ^doubles b 0)))))]
    (doseq [^doubles a [cost len up]] (aset a from 0.0))
    (.add queue (double-array [0.0 from]))
    (loop []
      (when-let [^doubles e (.poll queue)]
        (let [u (long (aget e 1)) x (rem u side) y (quot u side)]
          (when (<= (aget e 0) (aget cost u))
            (dotimes [i 9]
              (let [dx (dec (rem i 3)) dy (dec (quot i 3)) x2 (+ x dx) y2 (+ y dy)]
                (when (and (not= i 4) (< -1 x2 side) (< -1 y2 side))
                  (let [v (+ x2 (* side y2))]
                    (when-not (aget lake v)
                      (let [d  (if (or (zero? dx) (zero? dy)) cell diag)
                            dh (Math/abs (- (aget hs v) (aget hs u)))
                            c  (+ (aget cost u)
                                  (if (pos? steep)
                                    (* d (- level (* (- level 1.0) (Math/min 1.0 (/ dh (* d steep))))))
                                    (+ d (* 0.5 per-climb dh))))]
                        (when (< c (aget cost v)) ; never where a height is missing (NaN)
                          (aset cost v c)
                          (aset len v (+ (aget len u) d))
                          (aset up v (+ (aget up u) (* 0.5 dh)))
                          (.add queue (double-array [c v])))))))))))
        (recur)))
    {:length len :up up}))

(defn terrain
  "What `choose` needs: the `heights` (nil: unknown) of the `places` of a round trip of `goal` metres; `seek` is the
  sport when climbs are sought, nil when they are avoided."
  [places heights goal seek]
  (let [hs (double-array (map #(double (or % Double/NaN)) heights))
        t  {:places places :hs hs :lake (water hs) :cell (/ (* 0.9 goal) (dec side)) :steep (steep seek)}]
    (assoc t :from-start (ways-from t centre))))

(defn- turned-from
  "How far place `n` lies off the `direction` from the start, -180 to 180 degrees."
  [n direction]
  (let [x (- (rem n side) middle) y (- (quot n side) middle)]
    (- (mod (+ 180 (- (Math/toDegrees (Math/atan2 x y)) direction)) 360) 180)))

(def ^:private most-far "Places tried as the far end of the round trip." 10)

(defn- far-ends
  "Where a round trip of `length` could turn: one place for each distance and bearing, the best to reach."
  [{:keys [^booleans lake from-start]} length direction rank]
  (let [^doubles len (:length from-start)
        best (fn [n] (rank (aget ^doubles (:up from-start) (int n))))]
    (->> (range (* side side))
         (filter #(and (not (aget lake (int %))) (<= (* 0.25 length) (aget len (int %)) (* 0.47 length))
                       (<= (abs (turned-from % direction)) 30)))
         (group-by (fn [n] [(long (/ (aget len (int n)) 0.075 length))
                            (long (Math/floor (/ (turned-from n direction) 15.0)))]))
         vals
         (map (fn [ns] (apply min-key best ns)))
         (sort-by best)
         (take most-far))))

(defn- through
  "The best round trip of `length` over the far end `b`, out on one side of the straight line there and back on the
  other, at least the share `apart` of its length beside it: [climbing [a b c]], or nil."
  [{:keys [places ^booleans lake from-start] :as t} length apart rank b]
  (let [back  (ways-from t b)
        ^doubles l1 (:length from-start) ^doubles l2 (:length back)
        ^doubles u1 (:up from-start)     ^doubles u2 (:up back)
        bx    (- (rem b side) middle) by (- (quot b side) middle)
        far   (Math/hypot bx by)
        least (max 1.5 (* apart far))
        ;; for each side and length the best place on the way
        best  (reduce (fn [m n]
                        (let [x      (- (rem n side) middle) y (- (quot n side) middle)
                              beside (/ (- (* x by) (* y bx)) far)
                              l      (+ (aget l1 (int n)) (aget l2 (int n)))]
                          (if (or (aget lake (int n)) (< (abs beside) least) (> l length))
                            m
                            (let [k  [(pos? beside) (long (/ l length 0.04))]
                                  up (+ (aget u1 (int n)) (aget u2 (int n)))]
                              (if (or (nil? (m k)) (< (rank up) (rank (first (m k))))) (assoc m k [up l n]) m)))))
                      {} (range (* side side)))
        found (for [[[right? _] [up-a la a]] best :when right?
                    [[right? _] [up-c lc c]] best :when (and (not right?) (< 0.95 (/ (+ la lc) length) 1.05))]
                [(+ up-a up-c) [a b c]])]
    (when (seq found)
      (update (apply min-key (comp rank first) found) 1 #(mapv places %)))))

(defn choose
  "Round trips of `length` metres over the terrain towards `direction` (degrees), those that climb the least (or the
  most) first, each as the three places it leads through."
  [{:keys [steep] :as t} length direction apart]
  (let [rank (if steep - +)]
    (->> (far-ends t length direction rank)
         (keep #(through t length apart rank %))
         (sort-by (comp rank first))
         (map second))))
