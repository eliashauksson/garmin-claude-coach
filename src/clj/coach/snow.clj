(ns coach.snow
  "Pure. A day on skis or a snowboard cut into its ways up and down, from the recorded height: `parts`."
  (:require [coach.repeats :as repeats]
            [coach.sport :as sport]))

(set! *warn-on-reflection* true)

(def ^:private turn-m
  "Going this much the other way starts a new part. Less is a hollow in a run, a mid-station, or noise." 30.0)
(def ^:private edge-m
  "A way up begins and ends within this much of its lowest and highest point, so that queueing and resting at the top
  belong to the run."
  4.0)
(def ^:private pause-s
  "Longer without a fix, in seconds, and the watch had been paused: recording sparsely it leaves out up to half a
  minute."
  60)

(def ^:private jump-mps "Metres up or down a second that no lift and no skier reaches." 15.0)

(defn- rises
  "The ways up in the heights `h`, as pairs of indices [lowest highest]: each at least `turn-m`, and no less down
  between two of them."
  [h]
  (let [n (count h)]
    (loop [i 1 up? false lo 0 hi 0 out []]
      (if (= i n)
        (cond-> out up? (conj [lo hi]))
        (let [x (double (h i))]
          (if up?
            (cond (> x (double (h hi)))              (recur (inc i) true lo i out)
                  (>= (- (double (h hi)) x) turn-m)  (recur (inc i) false i i (conj out [lo hi]))
                  :else                              (recur (inc i) true lo hi out))
            (cond (<= x (double (h lo)))             (recur (inc i) false i i out)
                  (>= (- x (double (h lo))) turn-m)  (recur (inc i) true lo i out)
                  :else                              (recur (inc i) false lo hi out))))))))

(defn- trimmed
  "A way up without the standing about at both its ends. A dip in it that is no run of its own stays inside."
  [h [lo hi]]
  (let [low    (h lo)
        high   (h hi)
        within (fn [a b pred] (filter #(pred (h %)) (range a (inc b))))
        end    (first (within (last (within lo hi #(<= % (- high turn-m)))) hi #(>= % (- high edge-m))))
        risen  (first (within lo hi #(>= % (+ low turn-m))))]
    [(last (within lo (min risen (dec end)) #(<= % (+ low edge-m)))) end]))

(defn- levelled
  "Heights `h` at the seconds `ts` without the steps of an altimeter that corrects itself."
  [ts h]
  (vec (reductions + (first h)
                   (map (fn [t0 t1 a b] (let [step (- b a) most (* jump-mps (max 1 (- t1 t0)))]
                                          (if (> (abs step) most) 0.0 step)))
                        ts (rest ts) h (rest h)))))

(defn- recorded
  "For each of the seconds `t` how long the watch had been recording."
  [t]
  (vec (reductions + 0 (map (fn [a b] (if (> (- b a) pause-s) 0 (- b a))) t (rest t)))))

(defn parts
  "The ways up and down of a recording in order, without a gap: [{:kind :start :sec :span :m :up :down :hr}], :kind
  `sport/up-by` or \"run\", :start and :span by the clock, :sec without the pauses of the watch, all in seconds,
  the rest in metres. Nil for other sports, without heights or distances, and when it never went up or down."
  [sport {:keys [t alt dist hr]}]
  (when-let [by (sport/up-by sport)]
    (let [is (filterv #(get dist %) (range (count t)))
          ts (mapv t is)
          h  (when-let [h (when (and (> (count is) 1) (seq alt)) (repeats/filled (mapv #(get alt %) is)))]
               (repeats/smoothed (levelled ts h) 3))]
      (when h
        (let [on    (mapv (recorded t) is)
              d     (vec (reductions max (map #(double (dist %)) is)))
              hr    (mapv #(get hr %) is)
              end   (dec (count is))
              ups   (mapv #(trimmed h %) (rises h))
              ;; what lies before, between and after the ways up; standing about there belongs to the way up beside it
              flat? (fn [a b] (< (- (h a) (h b)) turn-m))
              ups   (if (and (seq ups) (flat? 0 (ffirst ups))) (assoc-in ups [0 0] 0) ups)
              ups   (if (and (seq ups) (flat? (second (peek ups)) end)) (conj (pop ups) [(first (peek ups)) end]) ups)
              cuts  (distinct (concat [0] (flatten ups) [end]))
              part  (fn [[a b]]
                      (let [up?   (boolean (some #{[a b]} ups))
                            rise  (map - (subvec h (inc a) (inc b)) (subvec h a b))
                            beats (keep hr (range a (inc b)))]
                        (cond-> {:kind  (if up? by "run")
                                 :start (ts a) :span (- (ts b) (ts a))
                                 :sec   (- (on b) (on a))
                                 :m     (- (d b) (d a))
                                 :up    (reduce + 0.0 (filter pos? rise))
                                 :down  (- (reduce + 0.0 (filter neg? rise)))}
                          (seq beats) (assoc :hr (/ (reduce + beats) (double (count beats)))))))]
          (when (or (seq ups) (not (flat? 0 end)))
            (mapv part (partition 2 1 cuts))))))))
