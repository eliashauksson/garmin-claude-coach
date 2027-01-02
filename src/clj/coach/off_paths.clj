(ns coach.off-paths
  "Joins ways over ground without a path (coach.pathless) to the engine's ways along paths, for the route builder
  (coach.routes). A point further than `coach.route/far-off-m` from the way along paths is off the paths. From there the
  ground is searched towards the next point; the most promising places to leave the paths are tried with the engine, and
  along each of its ways the place is taken where the seconds on paths and the cost over the ground add up to the
  least."
  (:require [coach.ground-tiles :as ground-tiles]
            [coach.pathless :as pathless]
            [coach.route :as route]))

(def ^:private more-m "So much further than the next point is looked around a point off the paths." 500)
(def ^:private most-tries "How many pairs of places the engine is asked for on each leg." 3)

(defn- place [p] (vec (take 2 p)))

;; ---------------------------------------------------------------------------
;; What is around a point

(defn- here
  "The ground around `p`, for a leg to or from `q`."
  [p q {:keys [zones]}]
  (let [area (pathless/area p (min pathless/reach-m (+ more-m (route/metres p q))))
        full (atom false)]
    {:area area :full full :block (ground-tiles/blocks (:n area) zones #(reset! full true))}))

(defn- spot
  "[height kind] of the square a place is in; nil where the ground isn't known finely enough."
  [{:keys [block area]} p]
  (let [{:keys [n wide west north]} area
        side (* n wide)
        s    (pathless/square-at area p) x (rem s side) y (quot s side)]
    (when-let [{:keys [h real ground]} (block [(+ west (quot x n)) (+ north (quot y n))])]
      (let [i (+ (rem x n) (* n (rem y n)))]
        [(double (nth h i)) (route/off-path-kind (pathless/grounds (long (nth ground i))) (nth real i))]))))

(defn- height [p settings] (first (spot (here p p (assoc settings :zones false)) p)))

(defn- near-path?
  "Whether the map has a path within `far-off-m`, for points the engine has no answer for."
  [p settings]
  (let [{:keys [area block]} (here p p settings)
        {:keys [n wide west north cell]} area
        side (* n wide) s (pathless/square-at area p) r (long (Math/ceil (/ route/far-off-m cell)))]
    (boolean (some (fn [[dx dy]]
                     (let [x (+ (rem s side) dx) y (+ (quot s side) dy)
                           flags (:flags (block [(+ west (quot x n)) (+ north (quot y n))]))]
                       (and flags (pos? (bit-and 4 (long (nth flags (+ (rem x n) (* n (rem y n))))))))))
                   (for [dy (range (- r) (inc r)) dx (range (- r) (inc r))
                         :when (<= (* cell (Math/hypot dx dy)) route/far-off-m)]
                     [dx dy])))))

;; ---------------------------------------------------------------------------
;; One leg

(defn- seconds-along
  "Seconds of walking from the start at every point of a way along paths."
  [line]
  (vec (reductions + 0.0 (map (fn [a b] (pathless/walk (route/metres a b) (- (double (nth b 2)) (double (nth a 2)))
                                                       pathless/path-up pathless/path-down))
                              line (rest line)))))

(defn cheapest
  "[total i j]: where to begin and to end on a way along paths, `leave` and `arrive` being what the ground costs to and
  from each of its points (nil: not reached) and `seconds` those along it; nil when nothing fits."
  [seconds leave arrive]
  (first
   (reduce (fn [[best start] j]
             (let [s     (seconds j)
                   start (if-let [c (leave j)] (if (or (nil? start) (< (- c s) (first start))) [(- c s) j] start) start)
                   c     (arrive j)
                   total (when (and c start) (+ c s (first start)))]
               [(if (and total (or (nil? best) (< total (first best)))) [total (second start) j] best) start]))
           [nil nil] (range (count seconds)))))

(defn- over-ground
  "The way over the ground between a point `p` off the paths and the place `q` [lon lat height], in the direction it is
  walked. Its heights are those of the terrain at `p` and, little by little, those of the path's at `q`."
  [{{:keys [arrive?] :as found} :found :as around} p q]
  (let [line  (pathless/way found (place q))
        [h k] (spot around p)
        line  (if arrive?
                (conj (into [(assoc (first line) 0 (q 0) 1 (q 1))] (rest line)) [(p 0) (p 1) h k])
                (conj (into [[(p 0) (p 1) h 16]] (pop line)) (assoc (peek line) 0 (q 0) 1 (q 1))))
        hs    (mapv #(nth % 2) line)
        hs    (if arrive? (route/leveled hs (nth q 2) h) (route/leveled hs h (nth q 2)))]
    (mapv #(assoc %1 2 %2) line hs)))

(defn- search
  "The ways between a point off the paths and those around it, nil for a point on them."
  [p q settings off? opts]
  (when off?
    (let [around (here p q settings)]
      (assoc around :found (pathless/explore (:area around) (:block around) p q settings opts)))))

(defn- exits [{:keys [found] :as searched} p]
  (if searched (map #(pathless/place-of (:area found) %) (some-> found pathless/exits)) [p]))

(defn- why-not
  "Why there is no way between a point off the paths and the paths: {:place :why}."
  [p q settings opts]
  (let [{:keys [area block full] :as around} (here p q settings)]
    {:place (place p)
     :why   (cond
              (nil? (spot around p)) [{:why :unknown}]
              :else (let [why (some-> (pathless/explore area block p q settings (assoc opts :relaxed? true))
                                      pathless/in-the-way)]
                      (cond (seq why) (mapv (fn [{:keys [why] at :place :as w}]
                                              (cond-> (dissoc w :place)
                                                (= :zone why) (assoc :periods (ground-tiles/rest-periods at))))
                                            why)
                            @full     [{:why :far}]
                            :else     [{:why :no-path}])))}))

(def ^:private near-m "Between places nearer than this the engine isn't asked: it may find nothing so short." 30)

(defn- between
  "The ways between two points of which one or both are off the paths, but not over the paths around the places `dead`:
  `:direct` over the ground alone and the `:best` with paths, each with what it costs first, and what was tried."
  [engine settings a b off-a? off-b? dead]
  (let [from-a (search a b settings off-a? {:dead dead :direct? (and off-a? off-b?)})
        from-b (search b a settings off-b? {:dead dead :arrive? true})
        direct (when-let [g (some-> from-a :found pathless/goal)] [(pathless/cost-at (:found from-a) g) g])
        ground (fn [searched p] (some-> (:found searched) (pathless/cost-at (place p))))
        crow   (fn [p q] (pathless/walk (* 1.4 (route/metres p q)) 0.0 pathless/path-up pathless/path-down))
        pairs  (->> (for [s (exits from-a a) e (exits from-b b)]
                      [(+ (or (ground from-a s) 0) (crow s e) (or (ground from-b e) 0)) (place s) (place e)])
                    (sort-by first)
                    (take-while #(or (nil? direct) (< (first %) (first direct))))
                    (take most-tries))
        found  (for [[_ s e] pairs
                     :let [line (cond
                                  (> (route/metres s e) near-m) (engine [s e])
                                  ;; the paths are left right at the point on them
                                  (not from-a)                  [(conj e (nth a 2) 2)]
                                  (not from-b)                  [(conj s (nth b 2) 2)])]
                     :when line
                     :let [end         (dec (count line))
                           [total i j] (cheapest (seconds-along line)
                                                 #(if from-a (ground from-a (line %)) (when (zero? %) 0.0))
                                                 #(if from-b (ground from-b (line %)) (when (= end %) 0.0)))]
                     :when total]
                 [total (subvec line i (inc j))])]
    {:direct direct :best (when (seq found) (apply min-key first found)) :from-a from-a :from-b from-b :pairs pairs}))

(def ^:private most-rounds "How often the paths nearest to a point may turn out to lead nowhere." 4)
(def ^:private patience-ms "After this time no further round begins." 12000)

(defn- leg
  "The way from `a` to `b` [lon lat height], of which one or both are off the paths: {:line}, or {:blocked}."
  [engine settings a b off-a? off-b?]
  (loop [n 1 dead [] until (+ (System/currentTimeMillis) (long patience-ms))]
    (let [{:keys [direct from-a from-b pairs] [total line] :best} (between engine settings a b off-a? off-b? dead)]
      (cond
        (and direct (or (nil? total) (<= (first direct) total)))
        {:line (let [line (over-ground from-a a (conj (second direct) (nth b 2)))]
                 (conj line (assoc (peek line) 0 (b 0) 1 (b 1))))}
        line
        {:line (route/end-to-end [(when from-a (over-ground from-a a (first line)))
                                  line
                                  (when from-b (over-ground from-b b (peek line)))])}
        ;; a hut or a pass whose paths aren't joined to the others: look further
        (and (seq pairs) (< n most-rounds) (< (System/currentTimeMillis) until))
        (recur (inc n) (into dead (mapcat (fn [[_ s e]] (remove nil? [(when from-a s) (when from-b e)]))) pairs) until)
        :else
        {:blocked (let [lost (remove nil? [(when (and from-a (empty? (exits from-a a))) [a b {}])
                                           (when (and from-b (empty? (exits from-b b))) [b a {:arrive? true}])])]
                    (if (seq lost)
                      (mapv (fn [[p q opts]] (why-not p q settings (assoc opts :dead dead))) lost)
                      [{:place (place (if off-b? b a)) :why [{:why :no-path}]}]))}))))

;; ---------------------------------------------------------------------------
;; A way through points

(defn- off-the-line
  "Which of the points the way along paths stays away from."
  [line points]
  (mapv (fn [p via] (> (route/metres p (line via)) route/far-off-m)) points (route/via-indices line points)))

(defn way
  "The way through the `points` [lon lat], along paths as far as it can be: {:line}, with `:blocked` [{:place :why}]
  where the ground the athlete allows (`settings`, see coach.route/allowed-at-first) leads to no path. The line then
  goes only as near as paths do, or is missing when they don't either. `engine`: a function of points to the way along
  paths, or a keyword for why there is none."
  [engine points settings]
  (let [points (vec points)
        whole  (engine points)
        off    (if (vector? whole) (off-the-line whole points) (mapv #(not (near-path? % settings)) points))]
    (if (and (vector? whole) (not-any? true? off))
      {:line whole}
      (let [engine  (comp #(when (vector? %) %) engine)
            high    (mapv #(conj (place %) (or (height % settings) 0.0)) points)
            runs    (reduce (fn [out i] ; legs along paths that follow each other are one way
                              (let [paths? (not (or (off i) (off (inc i))))]
                                (if (and paths? (:paths? (peek out)))
                                  (update-in out [(dec (count out)) :to] inc)
                                  (conj out {:paths? paths? :from i :to (inc i)}))))
                            [] (range (dec (count points))))
            parts   (mapv (fn [{:keys [paths? from to]}]
                            (let [ps (subvec points from (inc to))
                                  a  (high from) b (high to)]
                              (or (when paths? (when-let [line (engine ps)] {:line line}))
                                  (let [new (leg engine settings a b (or paths? (off from)) (or paths? (off to)))]
                                    (if (:line new) new (assoc new :line (engine [(place a) (place b)])))))))
                          runs)
            blocked (into [] (comp (mapcat :blocked) (distinct)) parts)]
        (cond-> {:line (when (every? :line parts) (route/end-to-end (map :line parts)))}
          (seq blocked) (assoc :blocked blocked))))))
