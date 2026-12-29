(ns coach.efforts
  "Pure. What one activity did best and how it stands against the others: its splits, the fastest distances and climbs
  inside it (`best`), the records and how they improved (`history`), its place on its day (`standing`), and similar
  activities (`similar`).

  Times are by the clock, stops included: nobody gets a record by pausing the watch. Only the
  longest time leaves them out, as the list of activities does. Stretches a runner or a rider
  can't have done (GPS jumps, lifts) never count."
  (:require [coach.repeats :as repeats]
            [coach.sport :as sport]))

(set! *warn-on-reflection* true)

;; ---------------------------------------------------------------------------
;; The records there are

(def kinds
  "The records of each `sport/family`, in the order shown. :id is stored and in the address, never change one.
  :metres fastest over a distance, :climb fastest over so many metres up, :watts best mean power over so many seconds,
  :field the largest value of the activity itself."
  (let [largest [{:id "far" :field :distance_m} {:id "long" :field :duration_s} {:id "up" :field :elev_gain_m}]]
    {"run"  (into [{:id "d1000" :metres 1000} {:id "d5000" :metres 5000} {:id "d10000" :metres 10000}
                   {:id "d21097" :metres 21097.5} {:id "c400" :climb 400}] largest)
     "bike" (into [{:id "p300" :watts 300} {:id "p1200" :watts 1200} {:id "p3600" :watts 3600} {:id "c500" :climb 500}]
                  largest)
     "hike" (into [{:id "c500" :climb 500} {:id "c1000" :climb 1000}] largest)
     "ski"  (into [{:id "c500" :climb 500} {:id "c1000" :climb 1000}] largest)
     "swim" (vec (butlast largest))}))

(def ^:private world-records
  "Seconds of the fastest runs ever over a distance, as of 2026: faster is a GPS error."
  {1000 131.0, 5000 755.0, 10000 1571.0, 21097.5 3390.0})

(def ^:private sprint-m 100.0)
(def ^:private sprint-s "The fastest 100 m ever run, in seconds: faster over that distance is a jump of the GPS." 9.58)

;; ---------------------------------------------------------------------------
;; Inside one activity

(defn- counted
  "The stream's points with a distance, as {:t :d}: distances never go back."
  [{:keys [t dist]}]
  (let [is (filterv #(get dist %) (range (count t)))]
    (when (> (count is) 1)
      {:t (mapv t is) :d (vec (reductions max (map #(double (dist %)) is)))})))

(defn- marks-before
  "How many of the points before each index are marked, one entry more than points."
  ^longs [marked n]
  (long-array (reductions + 0 (map #(if (marked %) 1 0) (range n)))))

(defn- windows
  "For each start i the first j with d[j] − d[i] ≥ `metres`: a map of i to j."
  [^doubles d metres]
  (let [n (alength d) metres (double metres)]
    (loop [i 0 j 0 out (transient {})]
      (let [j (long (loop [j (max i j)] (if (and (< j n) (< (- (aget d j) (aget d i)) metres)) (recur (inc j)) j)))]
        (if (or (>= i n) (>= j n))
          (persistent! out)
          (recur (inc i) j (assoc! out i j)))))))

(defn fastest
  "The fastest `metres` of a run: {:sec :start}, nil when it was shorter or all of it was a GPS error."
  [stream metres]
  (when-let [{:keys [t d]} (counted stream)]
    (let [ts   (double-array t)
          ds   (double-array d)
          n    (alength ds)
          ;; faster than anyone ever was, over 100 m or a shorter record distance inside this one
          jump (into #{} (mapcat (fn [[m sec]]
                                   (mapcat (fn [[i j]]
                                             ;; judged by its speed: a gap in the recording makes one long step
                                             (when (< (- (aget ts j) (aget ts i))
                                                      (* (double sec) (/ (- (aget ds j) (aget ds i)) (double m))))
                                               (range i j)))
                                           (windows ds m))))
                     (cons [sprint-m sprint-s] (filter #(< (key %) metres) world-records)))
          bad  (marks-before jump n)
          ;; a point early and a point late, the distance reached in between in a straight line
          exact (fn [i j] (let [i (long i) j (long j)
                                over (- (- (aget ds j) (aget ds i)) (double metres))
                                step (- (aget ds j) (aget ds (dec j)))
                                back (if (pos? step) (* (- (aget ts j) (aget ts (dec j))) (min 1.0 (/ over step))) 0.0)]
                            (- (aget ts j) back (aget ts i))))]
      (reduce (fn [best [i j]]
                (let [sec (exact i j)]
                  (if (and (= (aget bad i) (aget bad (long j)))
                           (>= sec (get world-records metres 0.0))
                           (or (nil? best) (< sec (:sec best))))
                    {:sec sec :start (aget ts i)}
                    best)))
              nil (windows ds metres)))))

(defn- steepest
  "For each point j the last one before it that is at least `metres` lower: [[i j] …]."
  [^doubles h metres]
  (let [n     (alength h)
        stack (int-array n)] ; points in order, each lower than those after it: only they can be the last lower one
    (loop [j 0 size 0 out []]
      (if (= j n)
        out
        (let [limit (- (aget h j) (double metres))
              k     (long (loop [lo -1 hi (dec size)] ; the last entry at or below the limit
                            (if (= lo hi)
                              lo
                              (let [mid (- hi (quot (- hi lo 1) 2))]
                                (if (<= (aget h (aget stack mid)) limit) (recur mid hi) (recur lo (dec mid)))))))
              out   (if (neg? k) out (conj out [(aget stack k) j]))
              size  (long (loop [s size]
                            (if (and (pos? s) (>= (aget h (aget stack (dec s))) (aget h j))) (recur (dec s)) s)))]
          (aset stack size (int j))
          (recur (inc j) (inc size) out))))))

(defn fastest-climb
  "The fastest `metres` up: {:sec :start}, nil when it never went up that much. Flat and down in between take their time."
  [{:keys [t alt]} metres]
  (when-let [h (some-> (not-empty alt) repeats/filled (repeats/smoothed 2) double-array)]
    (let [ts   (double-array t)
          n    (alength ^doubles h)
          sec  (fn [[i j]] (- (aget ts (long j)) (aget ts (long i))))
          lift (reduce (fn [s [i j :as w]] 
                         (if (repeats/climbable? repeats/min-gain-m (max 1.0 (double (sec w))))
                           s
                           (into s (range i j))))
                       #{} (steepest h repeats/min-gain-m))
          bad  (marks-before lift n)]
      (when-let [w (->> (steepest h metres)
                        (filter (fn [[i j]] (= (aget bad (long i)) (aget bad (long j)))))
                        (reduce (fn [a b] (if (and a (<= (double (sec a)) (double (sec b)))) a b)) nil))]
        {:sec (sec w) :start (aget ts (long (first w)))}))))

(defn- indoors? [sport] (boolean (re-find #"virtual|indoor|treadmill" (str sport))))

(defn best
  "The fastest distances and climbs inside an activity of `sport`: {id {:sec :start}}. Only outside: a treadmill and a
  virtual hill are something else."
  [sport stream]
  (when-let [family (repeats/family sport)]
    (into {} (for [{:keys [id metres climb]} (kinds family)
                   :let [e (cond metres (fastest stream metres) climb (fastest-climb stream climb))]
                   :when e]
               [id e]))))

(defn splits
  "The splits of an activity, every `metres`, the last one shorter: [{:from :to :start :sec :up :down :hr}], :from
  and :to in metres, :start in seconds. A last one below 5 % of a split goes into the one before."
  [stream metres]
  (when-let [{:keys [t d]} (counted stream)]
    (let [far   (peek d)
          is    (filterv #(get (:dist stream) %) (range (count (:t stream))))
          along (fn [xs k] (when-let [ys (and xs (repeats/filled (mapv #(get xs %) is)))]
                                 (if k (repeats/smoothed ys k) ys)))
          h     (along (not-empty (:alt stream)) 3)
          hr    (along (not-empty (:hr stream)) nil)
          edges (let [e (vec (take-while #(< % far) (iterate #(+ % metres) 0.0)))]
                  (if (and (> (count e) 1) (< (- far (peek e)) (* 0.05 metres)))
                    (assoc e (dec (count e)) far)
                    (conj e far)))
          whole (repeats/at-distances d t edges)
          ts    (assoc whole 0 (double (first t)) (dec (count whole)) (double (peek t)))
          time-hr (when hr
                    (vec (reductions + 0.0 (map (fn [a b h1 h2] (* (- b a) (/ (+ h1 h2) 2.0)))
                                                t (rest t) hr (rest hr)))))
          at-hr (when hr (repeats/at-distances t time-hr ts))
          grid  (when h (vec (range 0.0 far 20.0)))
          hs    (when h (repeats/at-distances d h grid))
          rise  (when h (mapv - (rest hs) hs))]
      (when (pos? far)
        (vec (for [k (range (dec (count edges)))
                   :let [a (edges k) b (edges (inc k)) sec (- (ts (inc k)) (ts k))
                         steps (when rise (keep-indexed (fn [i r] (when (and (<= a (grid i)) (< (grid i) b)) r)) rise))]
                   :when (> b a)]
               (cond-> {:from a :to b :start (ts k) :sec sec}
                 steps (assoc :up (reduce + 0.0 (filter pos? steps)) :down (- (reduce + 0.0 (filter neg? steps))))
                 (and hr (pos? sec)) (assoc :hr (/ (- (at-hr (inc k)) (at-hr k)) sec)))))))))

;; ---------------------------------------------------------------------------
;; Records. An activity is {:id :date :sport :distance_m :moving_s :duration_s :elev_gain_m :efforts :power},
;; :efforts from `best` and :power {"300" watts}

(defn lower-is-better? [{:keys [metres climb]}] (boolean (or metres climb)))

(defn- moving-secs "Without breaks, as the list of activities shows it." [{:keys [moving_s duration_s]}]
  (or moving_s duration_s))

(defn value
  "What an activity reached for a record of its family (`kinds`), nil for nothing."
  [{:keys [id field watts]} {:keys [sport efforts power] :as activity}]
  (cond
    watts (when (sport/unassisted-ride? sport) (get power (str watts)))
    field (let [v (if (= :duration_s field) (moving-secs activity) (get activity field))]
            (when (and v (pos? v) (not (re-find #"^e_" (str sport)))
                       (or (= :duration_s field) (not (indoors? sport))))
              v))
    :else (:sec (get efforts id))))

(defn- gain
  "By how much `a` beats `b` as shown: in whole seconds, watts and metres, a distance in steps of 10 m. Below 0 when it
  doesn't."
  [kind a b]
  (let [step  (if (= :distance_m (:field kind)) 10 1)
        shown #(* step (Math/round (/ (double %) step)))]
    (* (if (lower-is-better? kind) -1 1) (- (shown a) (shown b)))))

(defn- better? [kind a b] (pos? (gain kind a b)))

(defn- candidates
  "The activities that count for a record, oldest first: [{:activity :value}]. `left-out`: #{[activity-id record-id]}."
  [kind activities left-out]
  (for [a activities
        :let [v (value kind a)]
        :when (and v (not (left-out [(:id a) (:id kind)])))]
    {:activity a :value v}))

(defn history
  "How a record improved, oldest first: [{:activity :value :by}], the last one is today's, :by the gain on the one
  before. `activities` of one family, oldest first."
  [kind activities left-out]
  (reduce (fn [out {:keys [value] :as c}]
            (let [by (when (seq out) (gain kind value (:value (peek out))))]
              (cond (nil? by) (conj out c) (pos? by) (conj out (assoc c :by by)) :else out)))
          [] (candidates kind activities left-out)))

(def ^:private enough-before "An activity gets a place among the best only after this many others." 5)

(defn standing
  "What `activity` reached on its day: its first, second and third places among the activities before it, the best
  first, four at most: [{:id :value :rank :by :beaten}]. :by is the distance to the best before it, :beaten the first
  activity that beat it later, only for a record. `activities` of its family, oldest first."
  [activity activities left-out]
  (let [[before [_ & after]] (split-with #(not= (:id activity) (:id %)) activities)]
    (->> (kinds (sport/family (:sport activity)))
         (keep (fn [kind]
                 (when-let [v (:value (first (candidates kind [activity] left-out)))]
                   (let [olds (map :value (candidates kind before left-out))
                         rank (inc (count (filter #(not (better? kind v %)) olds)))]
                     (when (and (>= (count olds) enough-before) (<= rank 3))
                       (let [top (apply (if (lower-is-better? kind) min max) olds)]
                         (cond-> {:id (:id kind) :value v :rank rank :by (abs (gain kind v top))}
                           (= 1 rank) (assoc :beaten (first (filter #(better? kind (:value %) v)
                                                                    (candidates kind after left-out)))))))))))
         (sort-by :rank)
         (take 4)
         vec)))

;; ---------------------------------------------------------------------------
;; Similar activities

(def ^:private similar-length "How much a similar activity may differ in length." 0.25)
(def ^:private enough-similar 4)

(defn- median [xs] (let [s (vec (sort xs))] (when (seq s) (nth s (quot (count s) 2)))))
(defn- climb-per-km [{:keys [elev_gain_m distance_m]}] (/ (or elev_gain_m 0) (/ distance_m 1000.0)))
(defn- pace [{:keys [distance_m] :as activity}] (/ (moving-secs activity) (/ distance_m 1000.0)))

(defn similar
  "The activity against those like it in the 12 months before (`since` … its day): the same family, a length within
  25 % and a climbing per km within 8 m or 35 %. {:count :pace :usual_pace :hr :usual_hr :percent}, paces in moving
  seconds per km, or nil with fewer than four. :percent: how much faster than usual allowing for heart rate
  (pace × (heart rate − resting)), nil without heart rates."
  [activity activities since resting]
  (let [comparable? (fn [a] (and (repeats/family (:sport a)) (:distance_m a) (> (:distance_m a) 500)
                                 (moving-secs a)))]
    (when (comparable? activity)
      (let [g    (climb-per-km activity)
            like (filterv (fn [a]
                            (and (comparable? a)
                                 (= (repeats/family (:sport a)) (repeats/family (:sport activity)))
                                 (<= (compare since (:date a)) 0) (neg? (compare (:date a) (:date activity)))
                                 (< (abs (dec (/ (:distance_m a) (double (:distance_m activity))))) similar-length)
                                 (< (abs (- (climb-per-km a) g)) (max 8 (* 0.35 g)))))
                          activities)
            cost (fn [a] (when (and resting (:avg_hr a) (> (:avg_hr a) resting)) (* (pace a) (- (:avg_hr a) resting))))
            usual (when (>= (count (keep cost like)) enough-similar) (median (keep cost like)))]
        (when (>= (count like) enough-similar)
          {:count      (count like)
           :pace       (pace activity)
           :usual_pace (median (map pace like))
           :hr         (:avg_hr activity)
           :usual_hr   (when (>= (count (keep :avg_hr like)) enough-similar) (median (keep :avg_hr like)))
           :percent    (when (and usual (cost activity)) (* 100.0 (- 1 (/ (cost activity) usual))))})))))
