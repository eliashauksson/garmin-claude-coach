(ns coach.own
  "Pure. The athlete's own sessions as the page shows them: the choices of the form, and a week's time split into
  what the coach planned and what came on top. Their IDs and load: coach.plan-rules/own-sessions."
  (:require [clojure.string :as str]))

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

(defn form-values
  "What is sent for the form's text `fields`: numbers where numbers are meant, nil for what is empty or no number."
  [fields]
  (let [number (fn [s] (when-let [n (re-matches #"\d+(?:[.,]\d+)?" (str/trim (str s)))]
                         (parse-double (str/replace n "," "."))))]
    (reduce #(update %1 %2 number) fields [:duration_min :distance_km :ascent_m])))
