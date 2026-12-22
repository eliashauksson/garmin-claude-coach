(ns coach.year
  "Pure: a calendar year's numbers for the year in review (`coach.year-data` is
  the DB glue). Activities are rows as coach.overview/activity makes them, plus
  :climb_m, so the sport family and the load have their one definition there.

  Missing is not zero: distance, climb and load are left out where no activity
  has any, and a year without activities has no sections at all."
  (:require [coach.metrics :as m]
            [coach.season :as season]
            [coach.sport :as sport]
            [coach.track :as track])
  (:import (java.time LocalDate)))

(defn span
  "The dates of `year` as {:year :from :to :in_progress}; the current year ends `today`."
  [year today]
  (let [current? (= year (.getYear (LocalDate/parse today)))]
    {:year        year
     :from        (str (LocalDate/of (int year) 1 1))
     :to          (if current? today (str (LocalDate/of (int year) 12 31)))
     :in_progress current?}))

(defn span-before
  "The same dates of the year before (29 February becomes 28 February)."
  [{:keys [from to]}]
  (let [back #(str (.minusYears (LocalDate/parse %) 1))]
    {:from (back from) :to (back to)}))

;; ---------------------------------------------------------------------------
;; Totals

(defn- round [x] (Math/round (double x)))
(defn- round1 [x] (/ (round (* 10 x)) 10.0))
(defn- hours [acts] (round1 (/ (reduce + 0.0 (keep :duration_s acts)) 3600)))
(defn- measured? [x] (and (number? x) (pos? x)))

(defn- sum
  "The rounded sum of `k` over `acts`, divided by `per`; nil when none has any."
  [k per acts]
  (when-let [xs (seq (filter measured? (map k acts)))]
    (round (/ (reduce + 0.0 xs) per))))

(defn- without-nils [m] (into {} (remove (comp nil? val)) m))
(defn- in-span [{:keys [from to]} rows]
  (filter (fn [{:keys [date]}] (<= (compare from date) 0 (compare to date))) rows))

(defn totals
  "Sessions, active days, hours, and km, climb and load where there are any."
  [acts]
  (without-nils
   {:sessions    (count acts)
    :active_days (count (distinct (map :date acts)))
    :hours       (hours acts)
    :km          (sum :distance_m 1000 acts)
    :climb_m     (sum :climb_m 1 acts)
    :load        (sum :load 1 acts)}))

(defn sports
  "Totals per sport family, most hours first."
  [acts]
  (->> (group-by :family acts)
       (map (fn [[family xs]] (assoc (totals xs) :family family)))
       (sort-by (juxt (comp - :hours) :family))
       vec))

(defn- totals-by
  "Totals for each of `ids` (what `id-of` gives for an activity's date), with
  the hours per sport family."
  [k id-of ids acts]
  (let [by-id (group-by #(id-of (LocalDate/parse (:date %))) acts)]
    (vec (for [id ids :let [xs (get by-id id)]]
           (assoc (totals xs) k id :families (update-vals (group-by :family xs) hours))))))

(defn months
  "Totals per month, from January to the month the span ends in."
  [acts {:keys [to]}]
  (totals-by :month #(.getMonthValue ^LocalDate %) (range 1 (inc (.getMonthValue (LocalDate/parse to)))) acts))

(defn weekdays
  "Totals per weekday, 1 (Monday) to 7."
  [acts]
  (totals-by :weekday #(.getValue (.getDayOfWeek ^LocalDate %)) (range 1 8) acts))

;; ---------------------------------------------------------------------------
;; Streaks and biggest activities

(defn- longest-run
  "The longest run of `dates` that are `step` days apart, the earliest on a
  tie, as [first last length]."
  [dates step]
  (->> (sort (distinct dates))
       (reduce (fn [runs d]
                 (let [[from to n] (peek runs)]
                   (if (and to (= d (season/add-days to step)))
                     (conj (pop runs) [from d (inc n)])
                     (conj runs [d d 1]))))
               [])
       (reduce (fn [best run] (if (> (peek run) (peek best)) run best)))))

(defn- week-dates
  "{:from :to} of the weeks from `monday` to `last-monday`, cut at the span's ends."
  [monday last-monday {:keys [from to]}]
  (let [sunday (season/add-days last-monday 6)]
    {:from (if (neg? (compare monday from)) from monday)
     :to   (if (pos? (compare sunday to)) to sunday)}))

(defn streaks
  "The longest run of active days and of Monday weeks with an activity. A
  week's dates are clipped to the span."
  [acts span]
  (let [dates                      (map :date acts)
        [day-from day-to days]     (longest-run dates 1)
        [monday last-monday weeks] (longest-run (map season/monday dates) 7)]
    {:days  {:length days :from day-from :to day-to}
     :weeks (assoc (week-dates monday last-monday span) :length weeks)}))

(defn biggest
  "The activity with the highest duration, distance, climb and load, the
  earlier one on a tie. A measure no activity has is left out."
  [acts]
  (without-nils
   (into {}
         (for [k [:duration_s :distance_m :climb_m :load]]
           [k (some-> (first (sort-by (juxt (comp - k) :date :start) (filter (comp measured? k) acts)))
                      (select-keys [:id :date :name :sport :family :duration_s :distance_m :climb_m :load]))]))))

(defn summary
  "The year's sections from its activities and those of the same dates of the
  year before. Only what there is data for."
  [span acts acts-before]
  (cond-> span
    (seq acts)
    (assoc :totals   (cond-> (totals acts)
                       (seq acts-before) (assoc :previous (totals acts-before)))
           :sports   (sports acts)
           :months   (months acts span)
           :weekdays (weekdays acts)
           :streaks  (streaks acts span)
           :biggest  (biggest acts))))

;; ---------------------------------------------------------------------------
;; Tracks

(defn- bbox
  "[south west north east] around [lat lon] points."
  [pts]
  (let [lats (map first pts) lons (map second pts)]
    [(apply min lats) (apply min lons) (apply max lats) (apply max lons)]))

(defn- longer-side-m [[s w n e]]
  (let [mid (/ (+ s n) 2)]
    (max (track/metres-between [s w] [n w]) (track/metres-between [mid w] [mid e]))))

(defn drawing
  "The tracks of the busiest area (`track/busiest-area`) to draw, whole: encoded lines per sport family,
  thinned to a thousandth of the frame's longer side, and how many tracks start elsewhere. `tracks` are
  {:family :segments} in start order; nil for none."
  [tracks]
  (when (seq tracks)
    (let [tracks (vec tracks)
          shown  (mapv tracks (track/busiest-area (map (comp ffirst :segments) tracks)))
          frame  (bbox (mapcat (comp #(apply concat %) :segments) shown))
          tol    (max track/tolerance-m (/ (longer-side-m frame) 1000))]
      {:shown     (count shown)
       :elsewhere (- (count tracks) (count shown))
       :area_km   (round track/area-km)
       :bbox      frame
       :lines     (update-vals (group-by :family shown)
                               (fn [xs] (vec (for [x xs segment (:segments x)]
                                               (track/encode (track/thin segment tol))))))})))

;; ---------------------------------------------------------------------------
;; Peaks

(defn- first-dates
  "The earliest date per peak id."
  [visits]
  (update-vals (group-by :peak_id visits) #(first (sort (map :date %)))))

(def ^:private max-new "The most first-time peaks the story lists." 5)

(defn peaks
  "The summits reached in the span; nil when there are none. `visits` ({:peak_id :date}) are those of all
  years, so that a first time is one; `shown` ({id peak}) are the visible peaks, and a visit of any other
  counts nowhere. `before` is the span to compare with, or nil: its zeros are kept, as a year before
  without peaks says something."
  [span before visits shown]
  (let [visits  (filter (comp shown :peak_id) visits)
        now     (in-span span visits)
        ever    (first-dates visits)
        reached (first-dates now)
        counts  (frequencies (map :peak_id now))
        lowness #(- (or (:ele (shown %)) ##-Inf)) ; a peak without a height comes last
        ranked  (sort-by (juxt lowness reached identity) (keys reached)) ; the highest, then the first reached
        top     (first ranked)
        most    (first (sort-by (comp - counts) ranked))
        new     (filter #(= (ever %) (reached %)) ranked)
        peak    #(select-keys (shown %) [:id :name :near_name :ele])]
    (when (seq now)
      (without-nils
       {:visits       (count now)
        :peaks        (count reached)
        :first_time   (count new)
        :highest      (when (:ele (shown top)) (peak top))
        :most_visited (when (> (counts most) 1) (assoc (peak most) :visits (counts most)))
        :new          (mapv #(assoc (peak %) :date (reached %)) (take max-new new))
        :previous     (when before
                        (let [earlier (in-span before visits)]
                          {:visits (count earlier) :peaks (count (first-dates earlier))}))}))))

;; ---------------------------------------------------------------------------
;; Fitness and records

(defn- start-end
  "How a value that holds until the next one changed over the span, from `rows` ({:date :value}, oldest first):
  {:end :start :since}. The end is the value in force on the span's last day, the last row up to it; nil
  without one. The start is the value in force on the first day (`:since` is that day); with none, the first
  row inside the span (`:since` is its date). No start when it is the same row as the end: nothing changed.
  Unlike `analysis/thresholds-at`, a value never counts before its date."
  [{:keys [from to]} rows]
  (let [in-force (fn [day] (last (take-while #(<= (compare (:date %) day) 0) rows)))
        end      (in-force to)
        before   (in-force from)
        start    (or before (first rows))]
    (when end
      (cond-> {:end (:value end)}
        (not= start end) (assoc :start (:value start) :since (if before from (:date start)))))))

(defn- hardest-week
  "The Monday week with the most TSS, the earlier on a tie, cut at the span's ends; nil when no activity has
  TSS. Hours and sessions count all its activities."
  [span acts]
  (let [tss           #(reduce + 0.0 (keep :tss %))
        [monday week] (->> (group-by (comp season/monday :date) acts)
                           (sort-by (fn [[monday xs]] [(- (tss xs)) monday]))
                           first)]
    (when (pos? (tss week))
      (assoc (week-dates monday monday span) :tss (round (tss week)) :hours (hours week) :sessions (count week)))))

(defn fitness
  "The year's CTL from `pmc` rows ({:date :ctl}, oldest first, over the span and `before` as far as they exist):
  its peak (the earlier day on a tie), the last day's, the first day's (left out when the rows begin later), the
  line, the hardest week, and the peak of `before`, the span to compare with or nil. Nil without a CTL above 0."
  [span before pmc acts]
  (let [rows    (in-span span pmc)
        highest (fn [rows] (first (sort-by (juxt (comp - :ctl) :date) rows)))
        peak    (highest rows)
        earlier (when before (highest (in-span before pmc)))]
    (when (and peak (pos? (:ctl peak)))
      (without-nils
       {:end          (:ctl (last rows))
        :start        (when (= (:from span) (:date (first rows))) (:ctl (first rows)))
        :peak         {:value (:ctl peak) :date (:date peak)}
        :series       (mapv (juxt :date :ctl) rows)
        :hardest_week (hardest-week span acts)
        :previous     (when earlier {:peak (:ctl earlier)})}))))

(defn power
  "The best power of the year's bike rides for each of `metrics/peak-durations`, with the ride that holds it (the
  earlier on a tie) and the best of the rides in `acts-before`; and the estimated FTP's `start-end` from `eftp`
  ({:date :value}, oldest first). Nil without power from a bike ride. The watts are `metrics/best-curve`'s,
  and a bike ride is what the power curve and the eFTP take for one (`sport/unassisted-ride?`, not :family): no e-bike."
  [span acts acts-before eftp]
  (let [rides    (fn [acts] (->> acts
                                 (filter #(and (:power %) (sport/unassisted-ride? (:sport %))))
                                 (sort-by (juxt :date :start))))
        now      (rides acts)
        best     (m/best-curve now)
        previous (m/best-curve (rides acts-before))
        bests    (vec (for [s     m/peak-durations
                            :let  [watts (:watts (best s))
                                   ride  (first (filter #(= watts (get-in % [:power s])) now))]
                            :when watts]
                        (without-nils (assoc (select-keys ride [:id :name :sport :date])
                                             :s s :watts watts :previous (:watts (previous s))))))]
    (when (seq bests)
      (without-nils {:bests bests :ftp (start-end span eftp)}))))

(defn running
  "The VO2 max's `start-end` from `vo2`, the days Garmin measured it ({:date :value}, oldest first), only when one
  lies in the span; and Garmin's last and first race predictions of the span ({:date :t5k :t10k :thalf :tmar},
  oldest first), without the times they lack. Nil without both."
  [span vo2 predictions]
  (let [rows  (filter next (map without-nils predictions)) ; more than the date
        end   (last rows)
        start (first rows)]
    (not-empty
     (without-nils
      {:vo2max      (when (seq (in-span span vo2)) (start-end span vo2))
       :predictions (when end (cond-> {:end end} (not= start end) (assoc :start start)))}))))

(defn zones
  "The heart-rate time in Z1 to Z5 in seconds and the share of Z1 and Z2 in whole percent, also that of
  `acts-before`. The time below Z1 is left out, as in `overview/zones`. Nil without any."
  [acts acts-before]
  (let [seconds (fn [acts] (mapv (fn [z] (reduce + 0 (keep #(get (:zones_s %) z) acts))) (range 1 6)))
        share   (fn [[z1 z2 :as zs]]
                  (let [total (reduce + zs)]
                    (when (pos? total) (round (* 100 (/ (+ z1 z2) total))))))
        now     (seconds acts)
        earlier (share (seconds acts-before))]
    (when-let [low (share now)]
      (cond-> {:seconds now :low_share low :activities (count (filter :zones_s acts))}
        earlier (assoc :previous {:low_share earlier})))))

;; ---------------------------------------------------------------------------
;; Recovery, plan and coach

(def ^:private min-month-days
  "The measured days a month needs to be the lowest or the highest: the average of a few nights says little about it."
  10)

(defn- mean [k rows] (round1 (/ (reduce + 0.0 (map k rows)) (count rows))))

(defn- extreme-months
  "The months with the lowest and the highest average of `k`, the earlier on a tie, as {:lowest :highest}, each
  {:month :avg}. Only months with `min-month-days` rows count; nil when their averages don't differ."
  [k rows]
  (let [months (->> (group-by #(.getMonthValue (LocalDate/parse (:date %))) rows)
                    (filter #(>= (count (val %)) min-month-days))
                    (map (fn [[month xs]] {:month month :avg (mean k xs)})))]
    (when (next (distinct (map :avg months)))
      {:lowest  (first (sort-by (juxt :avg :month) months))
       :highest (first (sort-by (juxt (comp - :avg) :month) months))})))

(defn recovery
  "The year's averages of sleep, sleep score, steps, resting heart rate and overnight HRV, from the `days` of the
  span ({:date :sleep_s :sleep_score :steps :rhr :hrv_avg}): per metric :avg over the days it was measured and how
  many (:days), for the heart also its lowest and highest month. A day without a value, or with 0, is a gap.
  Today's steps are left out, as the day isn't over. Only the metrics measured; nil without any.

  :previous is the average of `days-before`, the same dates of the year before (empty when not compared), and only
  there when they have at least half as many measured days: a watch worn for a few weeks is no year to compare with."
  [span days days-before]
  (let [whole-days (if (:in_progress span) (remove #(= (:to span) (:date %)) days) days)
        with       (fn [k rows] (filter (comp measured? k) rows))
        average    (fn [k rows]
                     (let [now     (with k rows)
                           earlier (with k days-before)]
                       (when (seq now)
                         (cond-> {:avg (mean k now) :days (count now)}
                           (<= (count now) (* 2 (count earlier))) (assoc :previous (mean k earlier))))))
        heart      (fn [k] (some-> (average k days) (merge (extreme-months k (with k days)))))]
    (not-empty
     (without-nils
      {:sleep_s     (average :sleep_s days)
       :sleep_score (average :sleep_score days)
       :steps       (average :steps whole-days)
       :rhr         (heart :rhr)
       :hrv         (heart :hrv_avg)}))))

(defn coach
  "How the plan and the coach were used: the planned sessions done, skipped and missed, with the share done in
  whole percent and the first one's date; the average RPE; and from `counts` ({:adjustments :notes}) the accepted
  adjustments and the coach's notes. `workouts` are `plan/workouts`' of the span: one still open isn't counted.
  Only what there is; nil without anything."
  [workouts acts {:keys [adjustments notes]}]
  (let [counted (filter (comp #{"done" "skipped" "missed"} :status) workouts)
        by      (frequencies (map :status counted))
        done    (by "done" 0)
        rated   (filter (comp measured? :rpe) acts)]
    (not-empty
     (without-nils
      {:sessions    (when (seq counted)
                      {:done    done
                       :skipped (by "skipped" 0)
                       :missed  (by "missed" 0)
                       :share   (round (* 100 (/ done (count counted))))
                       :since   (first (sort (map :date counted)))})
       :rpe         (when (seq rated) {:avg (mean :rpe rated) :sessions (count rated)})
       :adjustments (when (pos? adjustments) adjustments)
       :notes       (when (pos? notes) notes)}))))
