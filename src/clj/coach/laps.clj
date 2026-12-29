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
  "Garmin's names and the numbers of a FIT file. ACTIVE (0) says nothing: every lap outside a workout has it."
  {"WARMUP" "warmup" "INTERVAL" "work" "RECOVERY" "rest" "REST" "rest" "COOLDOWN" "cooldown"
   5 "work" 4 "rest" 1 "rest" 2 "warmup" 3 "cooldown"})

(defn- some-num [x] (when (and (number? x) (pos? x)) (double x)))
(defn- compact [lap] (into {} (remove (comp nil? val)) lap))

(defn- unix [iso] (.toEpochSecond (LocalDateTime/parse (subs iso 0 19)) ZoneOffset/UTC))

(defn from-garmin
  "The laps in garmin_mcp's get_activity_splits, `start-gmt` the activity's start (ISO, UTC). Empty without any."
  [res start-gmt]
  (let [rows (filter #(some-num (:duration_seconds %)) (:laps (when (map? res) res)))
        ats  (mapv #(some-> (:start_time_gmt %) (str/replace " " "T") unix) rows)
        zero (or (some-> start-gmt (str/replace " " "T") unix) (first ats))]
    (if (some nil? ats)
      []
      (mapv (fn [{:keys [duration_seconds elapsed_duration_seconds distance_meters avg_hr_bpm avg_power_watts
                         elevation_gain_meters intensity_type workout_step_index]} at]
              (compact {:start (max 0 (- at zero)) :sec (some-num duration_seconds)
                        :span  (or (some-num elapsed_duration_seconds) (some-num duration_seconds))
                        :m     (some-num distance_meters) :hr (some-num avg_hr_bpm) :power (some-num avg_power_watts)
                        :up    (some-num elevation_gain_meters) :kind (kinds intensity_type) :step workout_step_index}))
            rows ats))))

(defn from-fit
  "The laps of a decoded FIT file (coach.fit/decode), counted from its first record as the stream is."
  [msgs]
  (let [zero (or (some->> (get msgs "record") (keep #(get % "timestamp")) seq (apply min))
                 (some-> (first (get msgs "session")) (get "start_time")))]
    (vec (for [l (get msgs "lap")
               :let [at (get l "start_time") sec (some-num (get l "total_timer_time"))]
               :when (and zero (number? at) sec)]
           (compact {:start (max 0 (- (long at) (long zero))) :sec sec
                     :span  (or (some-num (get l "total_elapsed_time")) sec)
                     :m     (some-num (get l "total_distance")) :hr (some-num (get l "avg_heart_rate"))
                     :power (some-num (get l "avg_power")) :up (some-num (get l "total_ascent"))
                     :kind  (some-> (get l "intensity") long kinds) :step (get l "wkt_step_index")})))))

;; ---------------------------------------------------------------------------
;; Fast laps

(def ^:private quicker "A lap the athlete pressed is a fast one when this much quicker than those beside it." 1.12)
(def ^:private alike "How much equally long laps, and the laps of the same session, may differ in length." 0.08)
(def ^:private auto-alike "Automatic laps are as long as each other to this much." 0.01)
(def ^:private fewest "Fewer fast laps are no interval session." 3)

(defn- median [xs] (nth (sort xs) (quot (count xs) 2)))
(defn- near? [a b tolerance] (<= (abs (dec (/ a (double b)))) tolerance))

(defn- even-length
  "Whether the laps are equally long: [:m metres] or [:sec seconds], whichever they agree on better, or nil."
  [laps tolerance]
  (->> (for [k [:m :sec] :let [xs (keep k laps)] :when (= (count xs) (count laps))]
         (let [mid (median xs)] {:by k :size mid :off (apply max (map #(abs (dec (/ % (double mid)))) xs))}))
       (filter #(<= (:off %) tolerance))
       (sort-by :off)
       first))

(defn automatic?
  "Whether the watch made the laps by itself, every kilometre say: all equally long, but for the last."
  [laps]
  (and (not-any? (comp #{"rest" "warmup" "cooldown"} :kind) laps)
       (boolean (or (< (count laps) 2) (even-length (butlast laps) auto-alike)))
       (or (< (count laps) 3) (<= (:sec (last laps)) (* 1.5 (:sec (first laps)))))))

(defn- joined
  "Laps of one step of a workout in a row as one: automatic laps cut a long repeat into pieces."
  [laps]
  (let [sum (fn [k a b] (when (or (k a) (k b)) (+ (or (k a) 0) (or (k b) 0))))
        avg (fn [k a b]
              (if (and (k a) (k b)) (/ (+ (* (k a) (:sec a)) (* (k b) (:sec b))) (+ (:sec a) (:sec b))) (k a)))]
    (reduce (fn [out l]
              (let [p (peek out)]
                (if (and p (:step l) (= (:step p) (:step l)) (= (:kind p) (:kind l)))
                  (conj (pop out) (compact (assoc p :sec (sum :sec p l) :span (sum :span p l) :m (sum :m p l)
                                                  :up (sum :up p l) :hr (avg :hr p l) :power (avg :power p l))))
                  (conj out l))))
            [] laps)))

(defn- pressed
  "The fast laps among those of the lap button: every second one, each quicker than its neighbours."
  [laps]
  (let [v     (mapv #(when (:m %) (/ (:m %) (:sec %))) laps)
        fast? (fn [i] (let [[a b c] (map #(get v %) [(dec i) i (inc i)])]
                        (and a b c (> b (* quicker (max a c))))))
        runs  (reduce (fn [out i] (if (= i (some-> (peek (peek out)) (+ 2)))
                                    (conj (pop out) (conj (peek out) i))
                                    (conj out [i])))
                      [] (filter fast? (range (count laps))))]
    (when (seq runs)
      (let [best (apply max-key count (reverse runs))
            all  (map laps (range (first best) (inc (peek best))))]
        ;; automatic laps up and down a hill: the slow ones are as long as the fast ones
        (when-not (even-length all 0.03) (mapv laps best))))))

(defn fast
  "The fast laps of an interval session, at least three, or nil. The watch's own word counts where it had a workout."
  [laps]
  (let [laps  (vec laps)
        found (if (some (comp #{"rest"} :kind) laps)
                (filterv (comp #{"work"} :kind) (joined laps))
                (when-not (automatic? laps) (pressed laps)))]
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
  "The interval session in `laps`: {:n :by :size :m :sec :hr :power :spread}, how many fast laps, equally long by :m
  or :sec and how long, their metres and seconds in all, their average heart rate and watts, and the seconds per km
  between the fastest and the slowest. Nil when there were none; :by nil when they weren't equally long."
  [laps]
  (when-let [fast (fast laps)]
    (let [sum  (fn [k] (reduce + (keep k fast)))
          sec  (sum :sec)
          mean (fn [k] (when (every? k fast) (/ (reduce + (map #(* (k %) (:sec %)) fast)) sec)))
          pace (when (every? :m fast) (map #(/ (:sec %) (/ (:m %) 1000)) fast))]
      (merge {:n (count fast) :sec sec :m (sum :m) :hr (mean :hr) :power (mean :power)
              :spread (when pace (- (apply max pace) (apply min pace)))}
             (select-keys (even-length fast alike) [:by :size])))))

(defn same?
  "Whether two sessions of one sport are the same one: fast laps equally long, and at most one more or less of them."
  [a b]
  (boolean (and (:by a) (= (:by a) (:by b))
                (near? (:size b) (:size a) alike)
                (<= (abs (- (:n a) (:n b))) 1))))
