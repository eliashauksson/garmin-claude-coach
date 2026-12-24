(ns coach.season
  "Pure. Dates and the season position of a week. The season itself (race date,
  phases, week targets) is the athlete's own and lives in the season plan
  in the database (coach.plan/week-info); nothing about it is in the code."
  (:import (java.time DayOfWeek LocalDate)
           (java.time.temporal ChronoUnit TemporalAdjusters)))

(defn monday
  "The Monday on or before `date` (ISO string)."
  [date]
  (str (.with (LocalDate/parse date) (TemporalAdjusters/previousOrSame DayOfWeek/MONDAY))))

(defn today [] (str (LocalDate/now)))

(defn add-days [date n] (str (.plusDays (LocalDate/parse date) n)))

(defn days-between [a b] (.between ChronoUnit/DAYS (LocalDate/parse a) (LocalDate/parse b)))

(defn week-before-recovery
  "The Monday of the last normal week when the season plan {:weeks} marks the week before `monday` as a recovery week
  (:cutback), looking back four weeks; else nil."
  [monday {:keys [weeks]}]
  (let [recovery? (set (keep #(when (:cutback %) (:monday %)) weeks))
        before    (map #(add-days monday (* -7 %)) (range 1 5))]
    (when (recovery? (first before))
      (first (remove recovery? before)))))

(defn last-monday
  "The Monday of a season plan's last week: race week, or the end of a block without a race. Nil without a plan."
  [{:keys [race_date weeks]}]
  (if race_date (monday race_date) (:monday (last weeks))))

(defn block-ending?
  "Whether the week containing `date` is one of the last three of an ongoing season plan (without a race), or after it:
  time to plan the next block."
  [date {:keys [ongoing] :as season}]
  (let [end (when ongoing (last-monday season))]
    (boolean (and end (<= 0 (compare (monday date) (add-days end -14)))))))

(defn week-info
  "Position of the week containing `date` in a season plan
  {:race_date \"YYYY-MM-DD\" :weeks [{:monday :phase :tss} ...]} (:ongoing true
  in place of the race date without one), or only its dates when there is no plan."
  [date {:keys [race_date ongoing weeks]}]
  (let [m     (monday date)
        weeks (vec weeks)
        idx   (first (keep-indexed #(when (= m (:monday %2)) %1) weeks))
        w     (when idx (weeks idx))
        ;; the run of consecutive weeks with this week's phase
        same  #(= (:phase w) (:phase (get weeks %)))
        from  (when idx (loop [i idx] (if (and (pos? i) (same (dec i))) (recur (dec i)) i)))
        to    (when idx (loop [i idx] (if (and (< (inc i) (count weeks)) (same (inc i))) (recur (inc i)) i)))]
    (cond-> {:monday m :sunday (add-days m 6)}
      race_date (assoc :race_date race_date :days_to_race (days-between date race_date))
      w         (assoc :week (inc idx) :weeks_total (count weeks) :phase (:phase w) :tss_target (:tss w)
                       :phase_week (inc (- idx from)) :phase_weeks (inc (- to from)))
      (and (seq weeks) (nil? w))
      (assoc :phase (cond (neg? (compare m (:monday (first weeks)))) "Before the plan"
                          ongoing "After the block"
                          :else   "After the race")))))
