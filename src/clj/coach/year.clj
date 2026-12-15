(ns coach.year
  "Pure: a calendar year's numbers for the year in review (`coach.year-data` is
  the DB glue). Activities are rows as coach.overview/activity makes them, plus
  :climb_m, so the sport family and the load have their one definition there.

  Missing is not zero: distance, climb and load are left out where no activity
  has any, and a year without activities has no sections at all."
  (:require [coach.season :as season]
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
(defn- hours [acts] (/ (round (* 10 (/ (reduce + 0.0 (keep :duration_s acts)) 3600))) 10.0))
(defn- measured? [x] (and (number? x) (pos? x)))

(defn- sum
  "The rounded sum of `k` over `acts`, divided by `per`; nil when none has any."
  [k per acts]
  (when-let [xs (seq (filter measured? (map k acts)))]
    (round (/ (reduce + 0.0 xs) per))))

(defn- without-nils [m] (into {} (remove (comp nil? val)) m))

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

(defn streaks
  "The longest run of active days and of Monday weeks with an activity. A
  week's dates are clipped to the span."
  [acts {:keys [from to]}]
  (let [dates                      (map :date acts)
        [day-from day-to days]     (longest-run dates 1)
        [monday last-monday weeks] (longest-run (map season/monday dates) 7)
        sunday                     (season/add-days last-monday 6)]
    {:days  {:length days :from day-from :to day-to}
     :weeks {:length weeks
             :from   (if (neg? (compare monday from)) from monday)
             :to     (if (pos? (compare sunday to)) to sunday)}}))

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

(defn- visits-in [{:keys [from to]} visits]
  (filter (fn [{:keys [date]}] (<= (compare from date) 0 (compare to date))) visits))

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
        now     (visits-in span visits)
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
                        (let [earlier (visits-in before visits)]
                          {:visits (count earlier) :peaks (count (first-dates earlier))}))}))))
