(ns coach.own
  "Pure. The athlete's own sessions as the page shows them: the choices of the form, and a week's time split into
  what the coach planned and what came on top. Their IDs and load: coach.plan-rules/own-sessions."
  (:require [clojure.string :as str]
            [coach.sport :as sport]))

(def sports "The sports to choose from, in order: [name in the ID, sport family (coach.sport/family)]."
  [["RUN" "run"] ["RIDE" "bike"] ["SWIM" "swim"] ["HIKE" "hike"] ["SKI" "ski"] ["GYM" "strength"] ["OTHER" "other"]])

(defn parts
  "{:sport :effort} of an own session's ID (a mountain athlete's MTN is a hike), nil for one of the coach's."
  [session-id]
  (when-let [[_ sport effort] (re-matches #"OWN_([A-Z]+)_([A-Z]+)" (str session-id))]
    {:sport (if (= "MTN" sport) "HIKE" sport) :effort effort}))

(defn family
  "The sport family of an own session's ID, nil for one of the coach's."
  [session-id]
  (when-let [{:keys [sport]} (parts session-id)] (some (fn [[id fam]] (when (= id sport) fam)) sports)))

(defn planned-min
  "Minutes the coach planned among `workouts`, those the athlete skipped left out."
  [workouts]
  (reduce + 0 (keep :duration_min (remove #(or (:own %) (#{"skipped" "cancelled"} (:status %))) workouts))))

(defn extra-min
  "Minutes that come on top: the recorded time of the extra activities `extra` (the server's :extra), as `secs` takes it
  of one, and the planned time of own sessions that are still ahead or were marked done by hand."
  [workouts extra secs]
  (+ (/ (reduce + 0 (keep secs extra)) 60)
     (reduce + 0 (keep :duration_min (filter #(and (:own %) (not (:activity_id %)) (#{"planned" "done"} (:status %)))
                                             workouts)))))

(defn plan-hours
  "Hours done of a week without the `extra` activities, from its rows `rows` per sport ({:family :hours}, rounded to
  0.1 h). The rest is taken and rounded per sport, or a few short extras would leave the rounding of theirs behind."
  [rows extra]
  (let [secs (reduce (fn [m a] (update m (sport/family (:sport a)) (fnil + 0) (or (:duration_s a) 0))) {} extra)]
    (reduce + 0 (for [{:keys [family hours]} rows
                      :let [left (- (or hours 0) (/ (get secs family 0) 3600.0))]]
                  (max 0 (/ (#?(:clj Math/round :cljs js/Math.round) (* 10.0 left)) 10.0))))))

(defn form-values
  "What is sent for the form's text `fields`: numbers where numbers are meant, nil for what is empty or no number."
  [fields]
  (let [number (fn [s] (when-let [n (re-matches #"\d+(?:[.,]\d+)?" (str/trim (str s)))]
                         (parse-double (str/replace n "," "."))))]
    (reduce #(update %1 %2 number) fields [:duration_min :distance_km :ascent_m])))
