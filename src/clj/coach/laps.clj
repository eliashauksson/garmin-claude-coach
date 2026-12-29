(ns coach.laps
  "Pure. The laps of a watch: read into one shape (`from-garmin`, `from-fit`), which of them were the fast ones of an
  interval session (`session`), and whether two sessions are the same one (`same?`).

  A lap is {:start :sec :span :m :hr :power :up :kind :step}: its start in seconds of the recording, its time on the
  timer and by the clock, metres, average heart rate and watts, metres up, what the watch says it was (\"warmup\",
  \"work\", \"rest\", \"cooldown\", nil without a workout) and the workout's step. Only what was measured is there."
  (:require [clojure.string :as str])
  (:import (java.time LocalDateTime ZoneOffset)))

;; ---------------------------------------------------------------------------
;; Reading them

(def ^:private kinds
  "Garmin's names and the numbers of a FIT file. ACTIVE (0) alone says nothing: laps outside a workout have it too.
  INTERVAL is what Garmin calls many ordinary laps; the fast ones of a workout are ACTIVE (`named`)."
  {"WARMUP" "warmup" "INTERVAL" "work" "RECOVERY" "rest" "REST" "rest" "COOLDOWN" "cooldown"
   5 "work" 4 "rest" 1 "rest" 2 "warmup" 3 "cooldown"})

(defn- some-num [x] (when (and (number? x) (pos? x)) (double x)))
(defn- metres "0 is a lap standing still." [x] (when (and (number? x) (not (neg? x))) (double x)))
(defn- compact [lap] (into {} (remove (comp nil? val)) lap))

(defn- unix [iso] (.toEpochSecond (LocalDateTime/parse (subs iso 0 19)) ZoneOffset/UTC))

(defn- in-order "Laps without a start of their own begin where the one before ended." [laps]
  (vec (rest (reductions (fn [before l] (update l :start #(or % (Math/round (+ (:start before) (:span before 0.0))))))
                         {:start 0} laps))))

(defn from-garmin
  "The laps in garmin_mcp's get_activity_splits, `start-gmt` the activity's start (ISO, UTC). Empty without any."
  [res start-gmt]
  (let [rows (filter #(some-num (:duration_seconds %)) (:laps (when (map? res) res)))
        ats  (map #(some-> (:start_time_gmt %) (str/replace " " "T") unix) rows)
        zero (or (some-> start-gmt (str/replace " " "T") unix) (first ats))]
    (in-order
     (map (fn [{:keys [duration_seconds elapsed_duration_seconds distance_meters avg_hr_bpm avg_power_watts
                       elevation_gain_meters intensity_type workout_step_index]} at]
            (compact {:start (when (and at zero) (max 0 (- at zero))) :sec (some-num duration_seconds)
                      :span  (or (some-num elapsed_duration_seconds) (some-num duration_seconds))
                      :m     (metres distance_meters) :hr (some-num avg_hr_bpm) :power (some-num avg_power_watts)
                      :up    (some-num elevation_gain_meters) :kind (kinds intensity_type) :step workout_step_index}))
          rows ats))))

(defn from-fit
  "The laps of a decoded FIT file (coach.fit/decode), counted from its first record as the stream is."
  [msgs]
  (let [zero (or (some->> (get msgs "record") (keep #(get % "timestamp")) seq (apply min))
                 (some-> (first (get msgs "session")) (get "start_time")))]
    (in-order
     (for [l (get msgs "lap")
           :let [at (get l "start_time") sec (some-num (get l "total_timer_time"))]
           :when sec]
       (compact {:start (when (and zero (number? at)) (max 0 (- (long at) (long zero)))) :sec sec
                 :span  (or (some-num (get l "total_elapsed_time")) sec)
                 :m     (metres (get l "total_distance")) :hr (some-num (get l "avg_heart_rate"))
                 :power (some-num (get l "avg_power")) :up (some-num (get l "total_ascent"))
                 :kind  (some-> (get l "intensity") long kinds) :step (get l "wkt_step_index")})))))

;; ---------------------------------------------------------------------------
;; Fast laps

(def ^:private quicker "A lap the athlete pressed is a fast one when this much quicker than those beside it." 1.12)
(def ^:private alike "How much equally long laps, and the laps of the same session, may differ in length." 0.08)
(def ^:private auto-alike "Automatic laps are as long as each other to this much." 0.01)
(def ^:private by-watch "Laps that the watch ends by itself are as long as each other to this much." 0.002)
(def ^:private skipped-s "Shorter laps come from skipping steps of a workout or pressing twice." 5)
(def ^:private fewest "Fewer fast laps are no interval session." 3)

(defn- median [xs] (nth (sort xs) (quot (count xs) 2)))
(defn- near? "Whether the longer is at most `tolerance` longer, the limit itself included." [a b tolerance]
  (<= (/ (max a b) (double (min a b))) (+ 1 tolerance 1e-9)))

(defn- lengths
  "In what the laps are equally long: {:m {:size :off} :sec {...}}, the middle one and how far the others are off."
  [laps tolerance]
  (into {} (for [k     [:m :sec]
                 :let  [xs (keep k laps)]
                 :when (and (seq xs) (= (count xs) (count laps)) (every? pos? xs))
                 :let  [mid (median xs)
                        off (apply max (map #(abs (dec (/ % (double mid)))) xs))]
                 :when (<= off (+ tolerance 1e-9))]
             [k {:size mid :off off}])))

(defn- told-by
  "Whether a session is told in metres or in seconds. Metres, unless the times are equal as only the watch ends them
  and the metres aren't, or the metres vary by more than a stretch measured by GPS does and clearly more than the
  times."
  [{:keys [m sec]}]
  (cond (nil? m) (when sec :sec)
        (and sec (or (<= (:off sec) by-watch (:off m))
                     (> (:off m) (max 0.01 (* 2 (:off sec)))))) :sec
        :else :m))

(defn automatic?
  "Whether the watch made the laps by itself, every kilometre say: all equally long, and the last no longer. Two laps
  pressed by hand, the second one shorter, can't be told from that."
  [laps]
  (and (not-any? (comp #{"rest" "warmup" "cooldown"} :kind) laps)
       (or (< (count laps) 2)
           (boolean (some (fn [[k {:keys [size]}]] (<= (k (last laps) 0) (* size (+ 1 auto-alike))))
                          (lengths (butlast laps) auto-alike))))))

(defn- joined
  "Laps of one step of a workout in a row as one: automatic laps cut a long repeat into pieces."
  [laps]
  (let [sum (fn [k a b] (when (or (k a) (k b)) (+ (or (k a) 0) (or (k b) 0))))
        avg (fn [k a b]
              (if (and (k a) (k b)) (/ (+ (* (k a) (:sec a)) (* (k b) (:sec b))) (+ (:sec a) (:sec b))) (k a)))]
    (reduce (fn [out l]
              (let [p (peek out)]
                (if (and p (:step l) (= (:step p) (:step l)) (= (:kind p) (:kind l)))
                  (conj (pop out) (compact (assoc p :sec (sum :sec p l) :span (sum :span p l)
                                                  :m (when (and (:m p) (:m l)) (sum :m p l))
                                                  :up (sum :up p l) :hr (avg :hr p l) :power (avg :power p l))))
                  (conj out l))))
            [] laps)))

(defn- pressed
  "The fast laps among those of the lap button: every second one, each quicker than its neighbours."
  [laps]
  (let [v     (mapv #(when (:m %) (/ (:m %) (:sec %))) laps)
        fast? (fn [i] (let [[a b c] (map #(get v %) [(dec i) i (inc i)])]
                        (and a b c (>= (/ b (max a c 1e-9)) (- quicker 1e-9)))))
        runs  (reduce (fn [out i] (if (= i (some-> (peek (peek out)) (+ 2)))
                                    (conj (pop out) (conj (peek out) i))
                                    (conj out [i])))
                      [] (filter fast? (range (count laps))))]
    (when (seq runs)
      (let [best (apply max-key count (reverse runs))
            all  (map laps (range (first best) (inc (peek best))))]
        ;; automatic laps up and down a hill: the slow ones are as many metres long as the fast ones
        (when-not (:m (lengths all 0.03)) (mapv laps best))))))

(defn- named
  "The fast laps of a workout by the watch's own words. With rests these are the laps it calls work, else those without
  a kind beside the ones that have one. Without rests there must be a warm-up or cool-down and a step of its own for
  each, as outside a workout Garmin can call every lap work."
  [laps]
  (let [kind   (set (map :kind laps))
        laps   (joined laps)
        work   (filterv (comp #{"work"} :kind) laps)
        beside (vec (keep (fn [[a b c]] (when (and b (nil? (:kind b)) (or (:kind a) (:kind c))) b))
                          (partition 3 1 (concat [nil] laps [nil]))))
        steps  (map :step work)]
    (cond (and (kind "rest") (seq work)) work
          (kind "rest")                  beside
          (and (seq work) (or (kind "warmup") (kind "cooldown")) (every? some? steps) (apply distinct? steps)) work)))

(defn fast
  "The fast laps of an interval session, at least three, or nil. The watch's own word counts where it had a workout."
  [laps]
  (let [long?  #(>= (:sec %) skipped-s)
        laps   (vec laps)
        found  (if-let [work (seq (named laps))]
                 (filterv long? work)
                 (when-not (automatic? laps) (pressed (filterv long? laps))))]
    (when (>= (count found) fewest) found)))

(defn marked
  "The laps with :fast on those that `fast` finds, or pieces of them."
  [laps]
  (let [spans (map (juxt :start #(+ (:start %) (:span % (:sec %)))) (fast laps))]
    (mapv (fn [{:keys [start sec span] :as l}]
            ;; by its middle: starts are rounded to seconds
            (let [middle (+ start (/ (or span sec) 2))]
              (cond-> l (some (fn [[a b]] (< a middle b)) spans) (assoc :fast true))))
          laps)))

(defn session
  "The interval session in `laps`: {:n :lengths :by :size :m :sec :hr :power :slowest :fastest}, how many fast laps,
  how long (`lengths`; :by and :size the one to show, nil when they weren't equally long), their metres and seconds
  in all, their average heart rate and watts, and the m/s of the slowest and the fastest. No metres and speeds unless
  every one has a distance. Nil when there were none."
  [laps]
  (when-let [fast (fast laps)]
    (let [sum    (fn [k] (reduce + (map k fast)))
          sec    (sum :sec)
          mean   (fn [k] (when (every? k fast) (/ (reduce + (map #(* (k %) (:sec %)) fast)) sec)))
          speeds (when (every? #(pos? (:m % 0)) fast) (map #(/ (:m %) (:sec %)) fast))
          ls     (lengths fast alike)
          by     (told-by ls)]
      {:n (count fast) :lengths (update-vals ls :size) :by by :size (get-in ls [by :size])
       :m (when speeds (sum :m)) :sec sec :hr (mean :hr) :power (mean :power)
       :slowest (when speeds (apply min speeds)) :fastest (when speeds (apply max speeds))})))

(defn same?
  "Whether two sessions of one sport are the same one: fast laps equally long, and at most one more or less of them.
  Compared in seconds when both are told in seconds, or one has no even metres; 5 × 3 km isn't 5 × 2 km, though both
  may take 6 minutes."
  [a b]
  (let [k     (if (or (= :sec (:by a) (:by b)) (not-every? (comp :m :lengths) [a b])) :sec :m)
        [x y] (map (comp k :lengths) [a b])]
    (boolean (and x y (near? x y alike) (<= (abs (- (:n a) (:n b))) 1)))))
