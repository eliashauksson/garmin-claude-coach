(ns coach.pathless
  "Pure. The easiest way on foot over ground without a path: the terrain as squares of some 10 m, each with its height,
  steepness and ground (coach.ground-tiles makes them from map tiles), and the cheapest way over them. It leads between
  a place off the paths and the places around it where the paths can be left; coach.off-paths joins it to the engine's
  way along paths.

  The squares come in blocks, one for each elevation tile of zoom 15, and a block is asked for when the search first
  gets there. A block holds, row by row from its north-west corner:
    :h      height (m), NaN where unknown
    :steep  the steepness (degrees) that decides what is allowed
    :real   the steepness the athlete is told, nearer the steepest spot of the square
    :ground 0 open, 1 scree, 2 rock, 3 glacier, 4 forest, 5 bushes, 6 swamp, 7 water, 8 buildings
    :flags  1 a stream, 2 a railway or motorway, 4 a path or road, 8 a wildlife rest zone

  What the athlete allows is `coach.route/allowed-at-first` or a change of it. The costs are seconds of walking, times
  how hard the ground is, times `paths-first`. They were tried near Wengen: docs/plans/s43-plan.md."
  (:require [coach.route :as route]
            [coach.terrain :as terrain])
  (:import (java.util Comparator PriorityQueue)))

(set! *warn-on-reflection* true)

(def zoom "Of the elevation tiles whose borders are the blocks' borders." 15)
(def ^:private square-m "About how wide a square is." 10.0)
(def reach-m "How far from the place off the paths is looked at most." 6000)

;; ---------------------------------------------------------------------------
;; The squares on the earth

(defn per-block
  "How many squares a block has along its side at this latitude."
  [lat]
  (max 1 (Math/round (/ (* terrain/tile-size (terrain/m-per-px zoom lat)) square-m))))

(defn area
  "The squares around a place [lon lat] up to `reach` metres away: {:n squares along a block, :wide blocks along the
  area, :west :north its first block, :cell metres}."
  [[lon lat] reach]
  (let [tile-m (* terrain/tile-size (terrain/m-per-px zoom lat))
        n      (per-block lat)
        ring   (long (Math/ceil (/ reach tile-m)))
        [x y]  (terrain/tile-at zoom lat lon)]
    {:n n :wide (inc (* 2 ring)) :west (- x ring) :north (- y ring) :cell (/ tile-m n)}))

(defn square-at
  "The number of the square a place [lon lat] is in, nil outside the area."
  [{:keys [n wide west north]} [lon lat]]
  (let [[x y] (terrain/world-px zoom lat lon)
        side  (* n wide)
        at    (fn [p from] (long (Math/floor (* n (- (/ (double p) terrain/tile-size) from)))))
        a     (at x west) b (at y north)]
    (when (and (< -1 a side) (< -1 b side)) (+ a (* side b)))))

(defn- place-at
  "[lon lat] of a position in the area, counted in squares."
  [{:keys [n west north]} x y]
  (let [px        (fn [v from] (* terrain/tile-size (+ from (/ (double v) n))))
        [lat lon] (terrain/lat-lon zoom (px x west) (px y north))]
    [lon lat]))

(defn place-of "[lon lat] of the middle of a square." [{:keys [n wide] :as area} square]
  (let [side (* n wide)] (place-at area (+ 0.5 (rem square side)) (+ 0.5 (quot square side)))))

;; ---------------------------------------------------------------------------
;; What a square costs

(def grounds [:open :scree :rock :glacier :forest :bush :swamp :water :built])
(def ^:private harder "How much longer each ground takes than a path." [1.25 1.7 1.6 1.6 1.5 3.5 2.0 1.0 1.0])
(def ^:private paths-first "A metre without a path counts as much as so many on one: paths are followed first." 3.0)
(def ^:private rock-limit "The steepest rock (degrees) without climbing, scrambling, climbing." [0 50 65])
(def ^:private ice-limit "The same for glaciers that may be crossed." [0 45 55])

(def reasons
  "Why a square is closed, by its number less one."
  [:unknown :water :built :rail :zone :glacier :bush :scree :steep :rock])
(def ^:private reason-number (zipmap reasons (range 1 100)))

(defn- closed
  "The number of the reason why a square is closed to the athlete, 0 when it is open."
  [{:keys [slope climb glacier scree bush zones]} ground flags steep]
  (let [ground (grounds ground)
        flag?  #(pos? (bit-and (long flags) (long %)))
        why    (cond
                 (and (= :water ground) (not (flag? 4)))  :water
                 (and (= :built ground) (not (flag? 4)))  :built
                 (and (flag? 2) (not (flag? 4)))          :rail
                 (and zones (flag? 8))                    :zone
                 (and (= :glacier ground) (not glacier))  :glacier
                 (and (= :bush ground) (not bush))        :bush
                 (and (= :scree ground) (not scree))      :scree
                 (<= steep slope)                         nil
                 (= :rock ground)                         (when (> steep (rock-limit climb)) :rock)
                 (and (= :glacier ground)
                      (<= steep (ice-limit climb)))       nil
                 :else                                    :steep)]
    (reason-number why 0)))

(def ^:private on-path-ground
  "The same for ground a path crosses. More than `detour`: where the engine knows the path, it is the one to follow it;
  this is for paths it may not use."
  1.5)

(defn- factor
  "What a second on a square counts."
  [{:keys [slope]} ground flags steep]
  (let [g (grounds ground)]
    (* (if (pos? (bit-and (long flags) 4)) on-path-ground (* paths-first (harder ground)))
       (if (> steep 20) (+ 1 (* 0.8 (Math/pow (/ (- steep 20) 10.0) 2))) 1)
       (if (and (= :rock g) (> steep slope)) (if (> steep 50) 3 1.7) 1)
       (if (and (= :glacier g) (> steep 20)) 1.5 1)
       (if (pos? (bit-and (long flags) 1)) 1.5 1))))

(defn- closed-factor
  "What a second on a closed square counts where the search only asks what is in the way: it goes through as little as
  it can, and through what can't be allowed last."
  [why steep]
  (if (#{:unknown :water :built :rail} (reasons (dec why)))
    900.0
    (+ 60.0 (* 3 (Math/pow (max 0.0 (- steep 30)) 1.6)))))

(defn walk
  "Seconds for `d` metres that climb `dz`, where a metre of height takes `up` or `down` seconds: the larger of the two
  times and half the smaller, as on signposts."
  ^double [^double d ^double dz ^double up ^double down]
  (let [a (* 0.9 d) b (if (pos? dz) (* dz up) (* (- dz) down))]
    (if (> a b) (+ a (* 0.5 b)) (+ b (* 0.5 a)))))

(def ^:const path-up "Seconds a metre up takes on a path." 9.0)
(def ^:const path-down 6.0)
(def ^:private ^:const off-up 12.0)
(def ^:private ^:const off-down 7.2)
(def ^:private detour "A way along paths is about this much longer than straight there." 1.4)

;; ---------------------------------------------------------------------------
;; The search

;; Sixteen directions: the eight neighbours, then the moves of a chess knight
(def ^:private dxs (int-array [1 1 0 -1 -1 -1 0 1 2 1 -1 -2 -2 -1 1 2]))
(def ^:private dys (int-array [0 1 1 1 0 -1 -1 -1 1 2 2 1 -1 -2 -2 -1]))

(defn- grid
  "The area's arrays, and `:load!`, which fills in the block of a square and those next to it once they are needed."
  [{:keys [n wide west north]} block allowed relaxed?]
  (let [n (long n) wide (long wide) side (* n wide) size (* side side)
        h    (float-array size Float/NaN) mul (float-array size) why (byte-array size)
        real (float-array size) limit (float-array size) ground (byte-array size) flags (byte-array size)
        here (boolean-array (* wide wide))
        fill! (fn [^long bx ^long by]
                (aset here (+ bx (* wide by)) true)
                (when-let [b (block [(+ west bx) (+ north by)])]
                  (let [^floats bh (:h b) ^floats bs (:steep b) ^floats br (:real b)
                        ^bytes bg (:ground b) ^bytes bf (:flags b)]
                    (dotimes [i (* n n)]
                      (let [s (+ (* n bx) (rem i n) (* side (+ (* n by) (quot i n))))
                            steep (double (aget bs i)) g (long (aget bg i)) f (long (aget bf i))
                            w (long (if (Float/isNaN (aget bh i))
                                      (reason-number :unknown)
                                      (closed allowed g f steep)))]
                        (aset h s (aget bh i)) (aset real s (aget br i)) (aset limit s (aget bs i))
                        (aset ground s (byte g)) (aset flags s (byte f)) (aset why s (byte w))
                        (aset mul s (float (cond (zero? w)                     (factor allowed g f steep)
                                                 (= w (reason-number :unknown)) 0.0
                                                 relaxed?                      (closed-factor w steep)
                                                 :else                         0.0))))))))]
    {:side side :h h :mul mul :why why :real real :limit limit :ground ground :flags flags
     :load! (fn [^long x ^long y]
              (let [x1 (quot (max 0 (- x 2)) n) x2 (quot (min (dec side) (+ x 2)) n)
                    y1 (quot (max 0 (- y 2)) n) y2 (quot (min (dec side) (+ y 2)) n)]
                (loop [by y1]
                  (when (<= by y2)
                    (loop [bx x1]
                      (when (<= bx x2)
                        (when-not (aget here (+ bx (* wide by))) (fill! bx by))
                        (recur (inc bx))))
                    (recur (inc by))))))}))

(defn- first-squares
  "The open squares nearest to where the search begins: the place's own, or one within 40 m of it."
  [{:keys [^floats mul side load!]} cell start]
  (let [side (long side) x (rem start side) y (quot start side) r (long (Math/ceil (/ 40 cell)))]
    (->> (for [dy (range (- r) (inc r)) dx (range (- r) (inc r))
               :let [a (+ x dx) b (+ y dy)]
               :when (and (< -1 a side) (< -1 b side) (<= (* cell (Math/hypot dx dy)) 40))]
           [(Math/hypot dx dy) a b])
         (sort-by first)
         (some (fn [[_ a b]] (load! a b) (let [s (+ a (* side b))] (when (pos? (aget mul s)) s)))))))

(def ^:private dead-m "Paths this near to a place without a way to the others are taken to belong to it." 400)

(defn explore
  "The cheapest ways over the ground between the place `start` and the squares around it, as far as they can matter for
  a way to or from the place `aim` [lon lat height]. `:arrive?`: they lead to `start`, else away from it. `:direct?`:
  the aim is off the paths too, and the way may go straight there. `block`: a function of [x y] to the block of that
  tile, or nil. `:relaxed?`: closed squares can be crossed too, at a high price. `:dead`: places [lon lat] whose paths,
  `dead-m` around them, lead nowhere.
  Returns what `exits`, `cost-at` and `way` read; nil when there is nowhere to stand at the start."
  [area block start aim allowed {:keys [arrive? relaxed? direct? dead]}]
  (let [cell (double (:cell area))
        {:keys [^long side ^floats h ^floats mul ^bytes flags load!] :as g} (grid area block allowed relaxed?)
        size (* side side)
        ^ints dxs dxs ^ints dys dys
        first-square (some->> (square-at area start) (first-squares g cell))]
    (when first-square
      (let [cost (float-array size Float/POSITIVE_INFINITY) from (int-array size -1) done (boolean-array size)
            n    (double (:n area))
            [px py] (terrain/world-px zoom (second aim) (first aim))
            ax   (* n (- (/ (double px) terrain/tile-size) (long (:west area))))
            ay   (* n (- (/ (double py) terrain/tile-size) (long (:north area))))
            ah   (double (nth aim 2))
            goal (long (or (when direct? (some->> (square-at area aim) (first-squares g cell))) -1))
            sign (if arrive? 1.0 -1.0)
            dead (keep #(square-at area %) dead)
            dead? (fn [^long s]
                    (some (fn [^long q]
                            (< (* cell (Math/hypot (- (rem s side) (rem q side)) (- (quot s side) (quot q side))))
                               (double dead-m)))
                          dead))
            ;; seconds along the best imaginable path between a square and the aim
            rest-of (fn ^double [^long s]
                      (let [d (* cell (Math/hypot (- (+ 0.5 (rem s side)) ax) (- (+ 0.5 (quot s side)) ay)))]
                        (walk d (* sign (- (aget h s) ah)) path-up path-down)))
            queue (PriorityQueue. 4096 (reify Comparator
                                         (compare [_ a b] (Double/compare (aget ^doubles a 0) (aget ^doubles b 0)))))
            add!  (fn [^long s] (.add queue (double-array [(+ (aget cost s) (* 0.999 (double (rest-of s)))) s])))]
        (aset cost (int first-square) (float 0))
        (add! first-square)
        (loop [best Double/POSITIVE_INFINITY ways (transient [])]
          (let [^doubles e (.poll queue)]
            (if (or (nil? e) (> (aget e 0) best))
              (assoc g :area area :arrive? arrive? :cost cost :from from :done done :ways (persistent! ways) :goal goal)
              (let [s (long (aget e 1))]
                (if (aget done s)
                  (recur best ways)
                  (let [x (rem s side) y (quot s side) c (double (aget cost s)) z (double (aget h s))
                        way?  (and (pos? (bit-and (aget flags s) 4)) (not (dead? s)))
                        total (cond (= s goal) c
                                    way?       (+ c (* detour (double (rest-of s))))
                                    :else      Double/POSITIVE_INFINITY)
                        m     (double (aget mul s))]
                    (aset done s true)
                    (load! x y)
                    ;; a path can be reached where the ground around it is closed, but not followed through that
                    (when (or (pos? m) (= s (long first-square)))
                      (dotimes [k 16]
                        (let [dx (aget dxs k) dy (aget dys k) a (+ x dx) b (+ y dy)]
                          (when (and (< -1 a side) (< -1 b side))
                            (let [t (+ a (* side b)) mt (double (aget mul t))
                                  path? (and (pos? (bit-and (aget flags t) 4)) (not (Float/isNaN (aget h t))))]
                              (when (and (not (aget done t)) (or (pos? mt) path?))
                                (let [mt (if (pos? mt) mt 3.0)
                                      ;; the squares a slanted move also touches
                                      u  (if (> k 7)
                                           (+ x (bit-shift-right dx 1) (* side (+ y (bit-shift-right dy 1))))
                                           (+ x (* side b)))
                                      v  (if (> k 7)
                                           (+ x (bit-shift-right (inc dx) 1)
                                              (* side (+ y (bit-shift-right (inc dy) 1))))
                                           (+ a (* side y)))
                                      mu (double (aget mul u)) mv (double (aget mul v))
                                      hard (cond (> k 7) (if (and (pos? mu) (pos? mv)) (* 0.25 (+ m mt mu mv)) 0.0)
                                                 (odd? k) (if (or (pos? mu) (pos? mv)) (* 0.5 (+ m mt)) 0.0)
                                                 :else (* 0.5 (+ m mt)))]
                                  (when (pos? hard)
                                    (let [d  (* cell (cond (> k 7) 2.23607 (odd? k) 1.41421 :else 1.0))
                                          dz (* sign (- z (aget h t)))
                                          c2 (+ c (* hard (walk d dz off-up off-down)))]
                                      (when (< c2 (aget cost t))
                                        (aset cost t (float c2))
                                        (aset from t (int s))
                                        (add! t)))))))))))
                    (recur (if (and direct? (not= s goal)) best (min best (* 1.2 total)))
                           (if (or way? (= s goal)) (conj! ways [total s]) ways))))))))))))

(def ^:private most-exits "So many places to leave the paths are tried with the engine." 3)
(def ^:private apart-m "Two of them are at least this far from each other." 150)

(defn exits
  "The places on paths where the way over the ground can begin or end, the most promising first: [square …]."
  [{:keys [ways area goal]}]
  (let [cell (:cell area) side (* (:n area) (:wide area))
        near? (fn [a b] (< (* cell (Math/hypot (- (rem a side) (rem b side)) (- (quot a side) (quot b side)))) apart-m))
        best (ffirst (sort-by first ways))]
    (reduce (fn [out [total s]]
              (cond (or (= most-exits (count out)) (> total (* 1.5 best))) (reduced out)
                    (or (= s goal) (some #(near? s %) out))                out
                    :else                                                  (conj out s)))
            [] (sort-by first ways))))

(defn goal
  "The place where a `:direct?` search got to its aim, nil when it didn't."
  [{:keys [area goal ^booleans done]}]
  (when (and (nat-int? goal) (aget done (int goal))) (place-of area goal)))

(defn cost-at
  "What the way over the ground between the start and a place costs, nil where the search found none."
  [{:keys [area ^booleans done ^floats cost]} place]
  (when-let [s (square-at area place)]
    (when (aget done s) (double (aget cost s)))))

(defn- squares-to [{:keys [^ints from]} square]
  (vec (take-while nat-int? (iterate #(if (nat-int? %) (aget from (int %)) -1) square))))

(defn- smoothed
  "Positions [x y] without the corners the squares give them; the ends stay."
  [xys]
  (let [once (fn [ps]
               (into [(first ps)]
                     (concat (map (fn [a b c] (mapv #(/ (+ %1 (* 2 %2) %3) 4) a b c)) ps (rest ps) (drop 2 ps))
                             (when (next ps) [(peek ps)]))))]
    (once (vec (once xys)))))

(defn way
  "The way over the ground between the start and a place the search reached, in the direction it is walked: a line of
  [lon lat height kind] (coach.route), whose ends are the middles of squares."
  [{:keys [area arrive? side ^floats h ^floats real ^bytes ground] :as found} place]
  (let [squares (squares-to found (square-at area place))
        squares (if arrive? squares (vec (rseq squares)))
        xys     (smoothed (mapv (fn [s] [(+ 0.5 (rem s side)) (+ 0.5 (quot s side))]) squares))]
    (mapv (fn [s [x y]]
            (conj (place-at area x y) (double (aget h s))
                  (route/off-path-kind (grounds (long (aget ground s))) (aget real s))))
          squares xys)))

(defn in-the-way
  "What the cheapest way of a `:relaxed?` search goes through although it is closed, the longest first: [{:why :metres
  :steepest :needs :place}]: `:steepest` what the athlete is told and `:needs` what would have to be allowed, in
  degrees, `:place` one of its squares; empty when the ground is no reason."
  [{:keys [area side ^bytes why ^floats real ^floats limit ways] :as found}]
  (when (seq ways)
    (let [cell    (:cell area) side (long side)
          squares (squares-to found (second (apply min-key first ways)))
          between (fn [[a b]] ; of a slanted move, the squares it touches
                    (let [x (rem a side) y (quot a side) dx (- (rem b side) x) dy (- (quot b side) y)
                          at (fn [i j] (+ x i (* side (+ y j))))]
                      (cond (= 3 (+ (abs dx) (abs dy))) [(at (bit-shift-right dx 1) (bit-shift-right dy 1))
                                                         (at (bit-shift-right (inc dx) 1) (bit-shift-right (inc dy) 1))]
                            (and (not (zero? dx)) (not (zero? dy))) (let [both [(at dx 0) (at 0 dy)]]
                                                                      (when (every? #(pos? (aget why (int %))) both)
                                                                        both)))))
          number  #(aget why (int %))
          most    (fn [^floats degrees ss] (reduce max 0.0 (map #(double (aget degrees (int %))) ss)))]
      (->> (concat squares (mapcat between (partition 2 1 squares)))
           distinct
           (filter #(pos? (number %)))
           (group-by number)
           (map (fn [[w ss]] {:why (reasons (dec w)) :metres (* cell (count ss))
                              :steepest (most real ss) :needs (most limit ss)
                              :place (place-of area (first ss))}))
           (sort-by (comp - :metres))
           vec))))
