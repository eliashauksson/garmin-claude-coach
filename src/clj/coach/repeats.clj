(ns coach.repeats
  "Pure. The same climb or route done again: recordings laid on each other.

  A recording becomes a line: its GPS track, lightly smoothed, as points `step-m` apart with height, time and heart
  rate. On lines this finds the climbs (`climbs`), where another recording follows a known climb from its start to its
  end (`passes`), the stretch two recordings share (`shared`) and whether two of them are the same route
  (`same-route?`). All of it holds for one direction only: the way down a road never counts as the way up.

  A line is {:lat :lon :alt :hr :t}, vectors of the same length; :alt and :hr are nil where not recorded, :t is the
  clock in seconds from the start, stops included. A stretch [i j] is a pair of its indices, both included.

  Tried on made-up tracks and on real recordings (docs/plans/s28-plan.md)."
  (:require [coach.sport :as sport]))

(set! *warn-on-reflection* true)

(def version
  "Goes up with every change that finds other climbs, routes or efforts: every activity is then looked at again."
  2)

(def step-m "Metres between two points of a line." 20.0)
(def near-m "A track this near to another is on the same road: GPS is off by up to 10 m or so on each of the two." 45.0)
(def min-gain-m "A climb goes up at least this much…" 80.0)
(def min-grade "…at this grade or more on average." 0.03)
(def max-climb-rate
  "Metres up per second (2,200 m an hour). Nobody keeps that up for `min-gain-m`: it is a lift or a jump in the height."
  (/ 2200 3600.0))

(def ^:private dip-m "Losing this much height ends a climb." 20.0)
(def ^:private min-fixes 30)
(def ^:private min-length-m 800.0)
(def ^:private metres-per-degree 111194.9)
(def ^:private follows "This share of the points has to be near, so that a short bad stretch doesn't matter." 0.92)
(def ^:private kept "A climb is trimmed to what other recordings share, but never below this share of it." 0.8)

(defn family
  "The `sport/family` whose climbs and routes the activity belongs to, nil for what isn't compared: e-bikes, virtual and
  indoor sports, and skiing with lifts."
  [sport]
  (let [f (sport/family sport)]
    (cond
      (re-find #"virtual|indoor|treadmill" (str sport)) nil
      (= "bike" f) (when (sport/unassisted-ride? sport) f)
      (= "ski" f)  (when (re-find #"backcountry" (str sport)) f)
      (#{"run" "hike"} f) f)))

;; ---------------------------------------------------------------------------
;; From a recording to a line

(defn smoothed
  "The mean of each value and the `k` before and after it; at the ends the first and last value count again."
  [xs k]
  (let [v (double-array xs)
        n (alength v)
        k (long k)]
    (mapv (fn [^long i]
            (loop [o (- k) sum 0.0]
              (if (> o k)
                (/ sum (inc (* 2 k)))
                (recur (inc o) (+ sum (aget v (max 0 (min (dec n) (+ i o)))))))))
          (range n))))

(defn- smoothed-over
  "The mean of the values recorded within `sec` seconds of each one, so that a fix a second and one every three come out
  alike."
  [ts xs sec]
  (let [t   (double-array ts)
        n   (alength t)
        sum (double-array (reductions + 0.0 xs))
        sec (double sec)]
    (loop [i 0 a 0 b 0 out (transient [])]
      (if (= i n)
        (persistent! out)
        (let [a (long (loop [a a] (if (< (aget t a) (- (aget t i) sec)) (recur (inc a)) a)))
              b (long (loop [b b] (if (and (< b n) (<= (aget t b) (+ (aget t i) sec))) (recur (inc b)) b)))]
          (recur (inc i) a b (conj! out (/ (- (aget sum b) (aget sum a)) (- b a)))))))))

(defn filled
  "`xs` with its gaps (nils) bridged in a straight line, nil when half of them or more are missing."
  [xs]
  (let [xs    (vec xs)
        known (filterv #(some? (xs %)) (range (count xs)))]
    (when (> (count known) (/ (count xs) 2))
      (loop [i 0 k 0 out (transient [])]
        (if (= i (count xs))
          (persistent! out)
          (let [k (if (and (< (inc k) (count known)) (>= i (known (inc k)))) (inc k) k)
                a (known k)
                b (get known (inc k))]
            (recur (inc i) k
                   (conj! out (if (or (<= i a) (nil? b))
                                (double (xs a))
                                (+ (xs a) (* (- (xs b) (xs a)) (/ (double (- i a)) (- b a)))))))))))))

(defn at-distances
  "The values `ys` at the distances `ds` along `xs` (ascending), in between in a straight line."
  [xs ys ds]
  (let [x (double-array xs) y (double-array ys) n (alength x)]
    (loop [ds (seq ds) i 0 out (transient [])]
      (if-not ds
        (persistent! out)
        (let [d (double (first ds))
              i (long (loop [i (long i)] (if (and (< i (- n 2)) (< (aget x (inc i)) d)) (recur (inc i)) i)))
              a (aget x i) b (aget x (inc i))
              u (if (> b a) (max 0.0 (min 1.0 (/ (- d a) (- b a)))) 0.0)]
          (recur (next ds) i (conj! out (+ (aget y i) (* u (- (aget y (inc i)) (aget y i)))))))))))

(defn- lengths
  "How far along each point is, in metres."
  [lat lon]
  (let [k (* metres-per-degree (Math/cos (Math/toRadians (first lat))))]
    (vec (reductions + 0.0 (map (fn [[a b] [c d]] (Math/hypot (* k (- d c)) (* metres-per-degree (- b a))))
                                (partition 2 1 lat) (partition 2 1 lon))))))

(defn- apart
  "The indices of points at least `metres` from the one before, and the last: jitter while standing or walking slowly
  adds no way."
  [lat lon metres]
  (let [k (* metres-per-degree (Math/cos (Math/toRadians (first lat))))
        n (count lat)]
    (loop [i 1 out [0]]
      (cond
        (>= i n) (if (= (peek out) (dec n)) out (conj out (dec n)))
        (>= (Math/hypot (* k (- (lon i) (lon (peek out)))) (* metres-per-degree (- (lat i) (lat (peek out))))) metres)
        (recur (inc i) (conj out i))
        :else (recur (inc i) out)))))

(defn line
  "A stream (`coach.metrics`) as a line, nil without enough GPS for one."
  [{:keys [t lat lon alt hr]}]
  (let [fixes (filterv #(and (get lat %) (get lon %)) (range (count t)))]
    (when (>= (count fixes) min-fixes)
      (let [pick (fn [xs] (mapv #(get xs %) fixes))
            ts   (pick t)
            la   (smoothed-over ts (pick lat) 6)
            lo   (smoothed-over ts (pick lon) 6)
            kept (apart la lo 10.0)
            keep-them #(mapv % kept)
            d    (lengths (keep-them la) (keep-them lo))
            far  (peek d)]
        (when (>= far min-length-m)
          (let [n  (Math/round (double (/ far step-m))) ; even steps to the very end, so that its time counts whole
                ds (mapv #(* far (/ % (double n))) (range (inc n)))
                on (fn [xs] (some-> xs keep-them (as-> ys (at-distances d ys ds))))]
            {:lat (on la) :lon (on lo)
             :alt (some-> alt pick filled (as-> hs (smoothed-over ts hs 6)) on)
             :hr  (some-> hr pick filled on)
             :t   (on ts)}))))))

(defn box
  "What the line covers: [south north west east]."
  [{:keys [lat lon]}]
  [(reduce min lat) (reduce max lat) (reduce min lon) (reduce max lon)])

(defn boxes-meet?
  "Whether two boxes come within about `near-m` of each other."
  [[s1 n1 w1 e1] [s2 n2 w2 e2]]
  (let [m 0.0006 k (* m 1.6)]
    (and (<= s1 (+ n2 m)) (<= s2 (+ n1 m)) (<= w1 (+ e2 k)) (<= w2 (+ e1 k)))))

(defn part
  "The stretch [i j] of a line as a line of its own."
  [line [i j]]
  (update-vals line #(some-> % (subvec i (inc j)))))

(defn effort
  "What happened on the stretch [i j] of a line: {:start :sec :hr}, :hr the mean over time, nil without a heart rate."
  [{:keys [t hr]} [i j]]
  (let [sec (- (t j) (t i))]
    {:start (t i)
     :sec   sec
     :hr    (when (and hr (pos? sec))
              (/ (reduce + (map (fn [k] (* (/ (+ (hr k) (hr (inc k))) 2) (- (t (inc k)) (t k)))) (range i j))) sec))}))

(defn gain
  "Metres from the lower to the upper end of a stretch, nil without heights."
  [{:keys [alt]} [i j]]
  (when alt (- (alt j) (alt i))))

(defn climbable?
  "Whether legs can have gone up `metres` in `sec`."
  [metres sec]
  (and (pos? sec) (<= (/ metres (double sec)) max-climb-rate)))

;; ---------------------------------------------------------------------------
;; Climbs

(defn- trim-flats
  "[lo hi] without the first and last 100 m stretches that go up less than 3 m."
  [h lo hi]
  (let [lo (loop [lo lo] (if (and (> (- hi lo) 5) (< (- (h (+ lo 5)) (h lo)) 3)) (recur (inc lo)) lo))
        hi (loop [hi hi] (if (and (> (- hi lo) 5) (< (- (h hi) (h (- hi 5))) 3)) (recur (dec hi)) hi))]
    [lo hi]))

(defn- climb? [h [lo hi]]
  (let [up (- (h hi) (h lo))]
    (and (> hi lo) (>= up min-gain-m) (>= (/ up (* step-m (- hi lo))) min-grade))))

(defn climbs
  "The climbs of a line, as stretches: up by `min-gain-m` or more, at `min-grade` or more on average, without losing
  `dip-m` on the way, and in a time legs can do."
  [{:keys [alt t]}]
  (when alt
    (let [h     (smoothed alt 3)
          close (fn [out lo hi]
                  (let [c (trim-flats h lo hi)]
                    (if (climb? h c) (conj out c) out)))
          n     (count h)
          found (loop [i 1 lo 0 hi 0 out []]
                  (cond
                    (>= i n) (if (> hi lo) (close out lo hi) out)
                    (>= (h i) (h hi)) (recur (inc i) lo i out)
                    (or (= hi lo) (> (- (h hi) (h i)) dip-m)) (recur (inc i) i i (if (> hi lo) (close out lo hi) out))
                    :else (recur (inc i) lo hi out)))]
      (filterv (fn [[lo hi]] (climbable? (- (h hi) (h lo)) (- (t hi) (t lo)))) found))))

;; ---------------------------------------------------------------------------
;; One line on another. Points are metres on a flat map around the reference's start

(defn- scaled ^doubles [degrees k]
  (let [a (double-array degrees) k (double k)]
    (dotimes [i (alength a)] (aset a i (* k (aget a i))))
    a))

(defn- on-plane [{:keys [lat lon]} lat0]
  {:x (scaled lon (* metres-per-degree (Math/cos (Math/toRadians lat0))))
   :y (scaled lat metres-per-degree)
   :n (count lat)})

(defn- distances
  "Metres from each point of the plane line to the point [px py]."
  ^doubles [{:keys [x y n]} px py]
  (let [^doubles x x ^doubles y y px (double px) py (double py) n (long n)
        out (double-array n)]
    (dotimes [i n] (aset out i (Math/hypot (- (aget x i) px) (- (aget y i) py))))
    out))

(defn- groups
  "Ascending indices in runs whose neighbours are at most `gap` apart."
  [is gap]
  (reduce (fn [gs i]
            (if (and (seq gs) (<= (- i (peek (peek gs))) gap))
              (conj (pop gs) (conj (peek gs) i))
              (conj gs [i])))
          [] is))

(defn- nearest [^doubles d is] (reduce (fn [a b] (if (< (aget d b) (aget d a)) b a)) is))

(defn- near-share
  "The share of the reference's points (every `every`-th) that lie near the other line, when both are walked at the same
  even pace: point k of the reference against `index` of k and up to `w` points before and after it."
  [{rx :x ry :y rn :n} {px :x py :y} index w every]
  (let [^doubles rx rx ^doubles ry ry ^doubles px px ^doubles py py rn (long rn) w (long w) every (long every)]
    (loop [k 0 hits 0 of 0]
      (if (>= k rn)
        (/ (double hits) (max 1 of))
        (let [near? (loop [o (- w)]
                      (if (> o w)
                        false
                        (let [i (int (index k o))]
                          (if (< (Math/hypot (- (aget px i) (aget rx k)) (- (aget py i) (aget ry k))) near-m)
                            true
                            (recur (inc o))))))]
          (recur (+ k every) (if near? (inc hits) hits) (inc of)))))))

(defn passes
  "Every time a line goes along `ref` from its start to its end, as stretches: more than one for hill repeats."
  [ref line]
  (let [lat0 (first (:lat ref))
        r    (on-plane ref lat0)
        p    (on-plane line lat0)
        n    (long (:n r))
        ends (fn [i] (distances p (aget ^doubles (:x r) i) (aget ^doubles (:y r) i)))
        ds   ^doubles (ends 0)
        de   ^doubles (ends (dec n))
        near (fn [^doubles d] (filterv #(< (aget d %) near-m) (range (:n p))))
        stop (near de)
        w    (max 3 (long (* 0.04 n)))
        slack (max 5.0 (* 0.08 n))]
    (loop [starts (when (seq stop) (groups (near ds) 3)) free 0 out []]
      (if (empty? starts)
        out
        (let [i0 (long (nearest ds (first starts)))
              c  (when (>= i0 free) (filterv #(and (> % i0) (<= (Math/abs (double (- % i0 (dec n)))) slack)) stop))]
          (if (empty? c)
            (recur (rest starts) free out)
            (let [i1    (long (nearest de c))
                  pace  (/ (double (- i1 i0)) (max 1 (dec n)))
                  index (fn [k o] (max i0 (min i1 (+ i0 (Math/round (* pace (double (+ (long k) (long o)))))))))]
              (if (>= (near-share r p index w 2) follows)
                (recur (rest starts) i1 (conj out [i0 i1]))
                (recur (rest starts) free out)))))))))

(def ^:private probes 8)

(defn- may-share?
  "A quick look before the exact one: whether the line comes near enough of a few points spread along the reference."
  [{rx :x ry :y rn :n} {px :x py :y pn :n}]
  (let [^doubles rx rx ^doubles ry ry ^doubles px px ^doubles py py rn (long rn) pn (long pn)
        n (long probes) enough (long (Math/floor (* 0.75 kept n)))]
    (loop [k 0 hits 0]
      (cond (>= hits enough)             true
            (< (+ hits (- n k)) enough)  false
            :else
            (let [j (quot (* (inc (* 2 k)) rn) (* 2 n)) x (aget rx j) y (aget ry j)]
              (recur (inc k)
                     (long (loop [i 0]
                             (cond (>= i pn) hits
                                   (< (Math/hypot (- (aget px i) x) (- (aget py i) y)) near-m) (inc hits)
                                   :else (recur (inc i)))))))))))

(defn shared
  "The longest stretch of `ref` that the line follows too, in the same direction; nil when that is less than `kept` of it."
  [ref line]
  (let [lat0 (first (:lat ref))
        r    (on-plane ref lat0)
        p    (on-plane line lat0)
        n    (long (:n r))
        rx   ^doubles (:x r) ry ^doubles (:y r) px ^doubles (:x p) py ^doubles (:y p)
        m    near-m
        x0   (- (double (areduce rx i a Double/MAX_VALUE (min a (aget rx i)))) m)
        x1   (+ (double (areduce rx i a (- Double/MAX_VALUE) (max a (aget rx i)))) m)
        y0   (- (double (areduce ry i a Double/MAX_VALUE (min a (aget ry i)))) m)
        y1   (+ (double (areduce ry i a (- Double/MAX_VALUE) (max a (aget ry i)))) m)
        in   (delay (filterv #(and (<= x0 (aget px %) x1) (<= y0 (aget py %) y1)) (range (:n p))))
        try-group
        (fn [g]
          (when (>= (count g) (* 0.5 n))
            (let [lo (long (first g)) hi (long (peek g))
                  at (int-array n) d (double-array n)]
              (dotimes [k n]
                (loop [i lo best Double/MAX_VALUE bi lo]
                  (if (> i hi)
                    (do (aset d k best) (aset at k (int bi)))
                    (let [e (Math/hypot (- (aget px i) (aget rx k)) (- (aget py i) (aget ry k)))]
                      (if (< e best) (recur (inc i) e i) (recur (inc i) best bi))))))
              (let [ks (filterv #(< (aget d %) m) (range n))]
                (when (>= (count ks) (* kept n))
                  (let [i (first ks) j (peek ks)
                        moved (- (aget at j) (aget at i))]
                    (when (and (>= (/ (double (count ks)) (inc (- j i))) follows)
                               (<= (* 0.85 (- j i)) moved (* 1.2 (- j i))))
                      [i j])))))))]
    (->> (when (may-share? r p) (groups @in 25))
         (keep try-group)
         (reduce (fn [a b] (if (and a (>= (- (peek a) (first a)) (- (peek b) (first b)))) a b)) nil))))

(defn trimmed
  "The stretch of the climb `ref` that the recordings sharing it (`stretches`, from `shared`) have in common, so that
  one arriving by another road counts too: never below `kept` of it nor below `min-gain-m`."
  [ref stretches]
  (let [n (count (:lat ref))]
    (reduce (fn [[i j] [a b]]
              (let [c [(max i a) (min j b)]]
                (if (and (>= (inc (- (peek c) (first c))) (* kept n))
                         (>= (or (gain ref c) 0) min-gain-m))
                  c [i j])))
            [0 (dec n)]
            (sort-by (fn [[a b]] (- a b)) stretches))))

(defn covers?
  "Whether two climbs are the same one: the stretch they share is most of both."
  [a b]
  (let [[i j] (shared a b)]
    (boolean (and i (>= (inc (- j i)) (* kept (max (count (:lat a)) (count (:lat b)))))))))

;; ---------------------------------------------------------------------------
;; Routes

(def ^:private same-length "Two recordings of a route differ in length by at most this share." 0.03)
(def ^:private loop-m "A route is a loop when its end is this near its start." 300.0)

(defn- loop? [{:keys [x y n]}]
  (let [^doubles x x ^doubles y y e (dec (long n))]
    (< (Math/hypot (- (aget x 0) (aget x e)) (- (aget y 0) (aget y e))) loop-m)))

(defn- along?
  "Whether `b` follows `a` from start to end. On a loop it may start somewhere else."
  [a b]
  (let [n    (long (:n a))
        m    (long (:n b))
        pace (/ (double (dec m)) (dec n))
        w    (max 5 (long (* 0.08 n)))
        ;; where on b the points p of a are: as many ways round as b passes there
        turns (when (and (loop? a) (loop? b))
                (for [p [0 (quot n 3)]
                      :let [d (distances b (aget ^doubles (:x a) p) (aget ^doubles (:y a) p))]
                      g (groups (filterv #(< (aget ^doubles d %) (* 2 near-m)) (range m)) 3)]
                  (mod (- (Math/round (/ (nearest d g) pace)) p) n)))]
    (boolean
     (some (fn [turn]
             (let [index (if (zero? turn)
                           (fn [k o] (Math/round (* pace (double (max 0 (min (dec n) (+ (long k) (long o))))))))
                           (fn [k o] (Math/round (* pace (double (mod (+ (long k) (long o) (long turn)) n))))))]
               ;; a quick look at few points first: most pairs are nothing alike
               (and (>= (near-share a b index w (max 3 (quot n 20))) 0.7)
                    (>= (near-share a b index w 3) 0.9))))
           (distinct (cons 0 turns))))))

(defn same-length?
  "Whether two lines of `a` and `b` points can be the same route."
  [a b]
  (<= (Math/abs (double (- a b))) (* same-length (max a b))))

(defn same-route?
  "Whether two lines are the same way in the same direction, wherever a loop was started."
  [a b]
  (let [lat0 (first (:lat a))
        pa   (on-plane a lat0)
        pb   (on-plane b lat0)]
    (and (same-length? (:n pa) (:n pb))
         (along? pa pb)
         (along? pb pa))))

;; ---------------------------------------------------------------------------
;; Comparing the times

(defn at-usual-heart-rate
  "Each effort's :sec as if the heart had beaten as usual on this place (the median of their :hr): time × (heart rate −
  resting) ÷ (usual − resting). An estimate. Efforts without a heart rate get no :fair."
  [efforts resting]
  (let [hrs   (sort (keep :hr efforts))
        usual (when (seq hrs) (nth hrs (quot (count hrs) 2)))]
    (if (and usual resting (> usual resting))
      {:usual usual
       :efforts (mapv #(cond-> %
                         (and (:hr %) (> (:hr %) resting))
                         (assoc :fair (/ (* (:sec %) (- (:hr %) resting)) (double (- usual resting)))))
                      efforts)}
      {:efforts (vec efforts)})))
