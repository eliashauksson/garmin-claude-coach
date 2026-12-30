(ns coach.analysis
  "Glue between the DB and coach.metrics: per-activity metric computation
  and the queries behind the API."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.db :as db]
            [coach.epoc :as epoc]
            [coach.i18n :as i18n]
            [coach.main-sport :as main-sport]
            [coach.metrics :as m]
            [coach.season :as season]
            [coach.sport :as sport]
            [coach.track :as track]
            [coach.workout :as workout]
            [next.jdbc]))

;; ---------------------------------------------------------------------------
;; Thresholds

(def ^:private threshold-keys
  {["all" "lthr"]            :lthr
   ["all" "max_hr"]          :max_hr
   ["run" "threshold_speed"] :threshold_speed
   ["run" "ftp"]             :run_ftp
   ["bike" "ftp"]            :ftp
   ["swim" "css"]            :css})

(defn estimate-lthr
  "LTHR for athletes whose Garmin has detected none: the middle of heart-rate
  zone 4 (zone 4 and 5 floors), else 85% of max HR. nil without either."
  [{:keys [hr_zones max_hr]}]
  (let [[z4 z5] (drop 3 hr_zones)]
    (cond
      (and z4 z5) (/ (+ z4 z5) 2.0)
      max_hr      (* 0.85 max_hr))))

(defn lthr-from-peaks
  "LTHR from the athlete's own hard efforts: the best 60 min average HR, else
  95% of the best 20 min average HR (Friel's field test, see training-principles.md).
  `peaks` are {:p20 :p60} of running/cycling activities of the last year; efforts
  below 75% (60 min) / 80% (20 min) of `max_hr` are not hard enough to say anything.
  Clamped to 75-97% of `max_hr`. nil when nothing qualifies."
  [peaks max_hr]
  (when max_hr
    (let [best (fn [k lo]
                 (let [xs (filter #(>= % (* lo max_hr)) (keep k peaks))]
                   (when (seq xs) (apply max xs))))
          est  (or (best :p60 0.75) (some-> (best :p20 0.8) (* 0.95)))]
      (when est (max (* 0.75 max_hr) (min (* 0.97 max_hr) est))))))

(defn thresholds-at
  "Thresholds valid on `date`: per (sport, kind) the latest row with
  valid_from <= date, or the earliest one if all are later. Without a Garmin
  LTHR, an estimate (:lthr_source \"estimate\"): `lthr-est` (from the athlete's
  own efforts, `estimated-lthr`) or else `estimate-lthr`, so hrTSS works."
  ([rows date] (thresholds-at rows date nil))
  ([rows date lthr-est]
  (let [row  (fn [rs]
               (let [rs (sort-by :valid_from rs)]
                 (or (last (filter #(<= (compare (:valid_from %) date) 0) rs))
                     (first rs))))
        pick (comp :value row)
        by   (group-by (juxt :sport :kind) rows)
        zones (keep #(pick (by ["all" (str "hr_z" %)])) (range 1 6))
        ftp  (row (by ["bike" "ftp"]))]
    (as-> (cond-> (into {} (for [[k rs] by :let [key (threshold-keys k)] :when key] [key (pick rs)]))
            (= 5 (count zones)) (assoc :hr_zones (vec zones))
            ftp                 (assoc :ftp_source (:source ftp)))
          th
      (if-let [est (and (not (:lthr th)) (or lthr-est (estimate-lthr th)))]
        (assoc th :lthr est :lthr_source "estimate")
        th)))))

(defn estimated-lthr
  "`lthr-from-peaks` over the last year's running and cycling activities as of
  `today`; nil without peaks (a first sync) or when Garmin has its own LTHR."
  [ds rows today]
  (let [th (thresholds-at rows today)]
    (when (= "estimate" (:lthr_source th))
      (let [from  (str (.minusDays (java.time.LocalDate/parse today) 365))
            peaks (for [r (db/query ds ["SELECT a.sport, json_extract(m.peaks, '$.hr.\"1200\"') AS p20,
                                                json_extract(m.peaks, '$.hr.\"3600\"') AS p60
                                         FROM activities a JOIN activity_metrics m ON m.activity_id = a.id
                                         WHERE a.date >= ? AND m.peaks IS NOT NULL" from])
                        :when (#{"run" "bike"} (sport/family (:sport r)))] ; e-bikes too: the heart is the athlete's
                    r)]
        (lthr-from-peaks peaks (:max_hr th))))))

;; ---------------------------------------------------------------------------
;; Heatmap tracks

(defn heat-track
  "The heatmap's track: encoded polyline segments (coach.track); [] without GPS."
  [{:keys [lat lon]}]
  (mapv track/encode (track/segments (map vector lat lon))))

(defn ensure-tracks!
  "Fills activity_metrics.track for activities computed before it existed,
  one stream at a time. Returns how many were filled."
  [ds]
  (let [ids (map :activity_id (db/query ds ["SELECT activity_id FROM activity_metrics WHERE track IS NULL"]))]
    (doseq [id ids]
      (db/query ds ["UPDATE activity_metrics SET track = ? WHERE activity_id = ?"
                    (json/write-str (heat-track (db/load-stream ds id))) id]))
    (count ids)))

(defn heatmap
  "Every activity with a GPS track: [{:id :date :sport :name :distance_m :duration_s :track [encoded …]}],
  oldest first."
  [ds]
  (mapv #(update % :track json/read-str)
        (db/query ds ["SELECT a.id, a.date, a.sport, a.name, a.distance_m, a.duration_s, m.track FROM activities a
                       JOIN activity_metrics m ON m.activity_id = a.id
                       WHERE m.track IS NOT NULL AND m.track <> '[]' ORDER BY a.date"])))

;; ---------------------------------------------------------------------------
;; Per-activity metrics

(defn- rest-hr-lookup
  "date -> resting HR, falling back to the median over all days."
  [ds]
  (let [rows   (db/query ds ["SELECT date, rhr FROM daily_wellness WHERE rhr IS NOT NULL"])
        by     (into {} (map (juxt :date :rhr)) rows)
        median (let [v (vec (sort (vals by)))] (when (seq v) (v (quot (count v) 2))))]
    (fn [date] (or (by date) median 50))))

(defn load-params
  "coach.epoc constants: the last fit (coach.load-model), else the defaults."
  [ds]
  (merge epoc/defaults (db/state-json ds :load_params)))

(defn power-cal
  "coach.epoc power calibration [a b], nil until enough rides have both."
  [ds]
  (db/state-json ds :power_cal))

(defn stream-with-hr
  "The activity's stream, and where its heart rate comes from: \"watch\"
  when the activity has none of its own (a ride recorded without a strap)
  and the watch's all-day heart rate covers it (coach.metrics/watch-hr).
  [stream source-or-nil]."
  [ds {:keys [id date start_time_local]}]
  (let [stream (db/load-stream ds id)]
    (if (or (nil? stream) (m/has-hr? stream) (not (string? start_time_local)) (< (count start_time_local) 19))
      [stream nil]
      (let [next-day (season/add-days date 1)
            filled   (m/watch-hr stream start_time_local
                                 [(:hr (db/load-intraday ds date)) (:hr (db/load-intraday ds next-day))])]
        (if filled [filled "watch"] [stream nil])))))

(def scoring-rules
  "Raise it when a rule changes how activities are scored: each database then scores all of them once more.
  2: coach.sport (no load from power for e-bikes; cyclocross, virtual and obstacle runs by their family)."
  2)

(defn compute-metrics!
  "Computes and stores metrics. `ids` limits it to those activities;
  without it, every activity is (re)computed, as it is once after an update with new `scoring-rules`."
  ([ds] (compute-metrics! ds nil))
  ([ds ids]
   (let [ids     (when (= (str scoring-rules) (db/get-state ds :scoring_rules)) ids)
         rows    (db/thresholds ds)
         lthr-est (estimated-lthr ds rows (season/today))
         sex     (db/get-state ds :sex)
         rest-hr (rest-hr-lookup ds)
         lp      (load-params ds)
         cal     (power-cal ds)
         acts    (if ids
                   (db/query ds (into [(str "SELECT * FROM activities WHERE id IN ("
                                            (str/join "," (repeat (count ids) "?")) ")")]
                                      ids))
                   (db/query ds ["SELECT * FROM activities"]))]
     (doseq [batch (partition-all 50 acts)]
       (db/upsert-metrics!
        ds
        (for [a batch]
          (let [th     (assoc (thresholds-at rows (:date a) lthr-est) :rest_hr (rest-hr (:date a)) :sex sex)
                [stream hr-src] (stream-with-hr ds a)
                load   (when stream (epoc/activity-load lp cal th (sport/unassisted-ride? (:sport a)) stream))]
            (merge (m/activity-metrics a stream th)
                   (cond-> load
                     (and hr-src (= "hr" (:load_method load))) (assoc :load_method "hr-watch"))
                   {:activity_id (:id a)
                    :inputs (cond-> th hr-src (assoc :hr_source hr-src))
                    :track (heat-track stream)})))))
     (when-not ids (db/set-state! ds :scoring_rules scoring-rules))
     (count acts))))

;; ---------------------------------------------------------------------------
;; Cycling power: eFTP and the power curve

(defn- bike-power-rides
  "[{:id :date :power {duration watts}}] for the bike activities with power
  (ids as stored; durations as numbers), oldest first."
  [ds]
  (->> (db/query ds ["SELECT a.id, a.date, a.sport, json_extract(m.peaks, '$.power') AS power
                      FROM activities a JOIN activity_metrics m ON m.activity_id = a.id
                      WHERE json_extract(m.peaks, '$.power') IS NOT NULL ORDER BY a.date"])
       (filter (comp sport/unassisted-ride? :sport))
       (keep (fn [r]
               (let [p (json/read-str (:power r))]
                 (when (seq p)
                   {:id (:id r) :date (:date r)
                    :power (into {} (map (fn [[k v]] [(parse-long (str k)) v])) p)}))))
       vec))

(defn sync-eftp!
  "Stores the eFTP history (coach.metrics/eftp-history) as bike FTP rows with
  source \"estimate\": new and changed values are written, ones no longer
  in the history removed. Returns the earliest date that changed, or nil."
  [ds]
  (let [hist  (m/eftp-history (bike-power-rides ds))
        want  (into {} (map (juxt :date :value)) hist)
        have  (into {} (map (juxt :valid_from :value))
                    (filter #(and (= "bike" (:sport %)) (= "ftp" (:kind %)) (= "estimate" (:source %)))
                            (db/thresholds ds)))
        stale (remove want (keys have))
        fresh (remove #(= (want %) (have %)) (keys want))]
    (doseq [d stale]
      (next.jdbc/execute! ds ["DELETE FROM thresholds WHERE sport = 'bike' AND kind = 'ftp'
                               AND source = 'estimate' AND valid_from = ?" d]))
    (doseq [d fresh]
      (db/add-threshold! ds {:sport "bike" :kind "ftp" :valid_from d :value (want d) :source "estimate"}))
    (first (sort (concat stale fresh)))))

(defn rescore-bikes-from!
  "Scores the bike activities from `date` on again (after the FTP changed)."
  [ds date]
  (let [ids (->> (db/query ds ["SELECT id, sport FROM activities WHERE date >= ?" date])
                 (filter (comp sport/unassisted-ride? :sport))
                 (map :id))]
    (when (seq ids) (compute-metrics! ds ids))))

(defn update-eftp!
  "sync-eftp!, then rescoring of the rides it affects. For the sync jobs,
  after new activities are scored."
  [ds]
  (when-let [from (sync-eftp! ds)]
    (rescore-bikes-from! ds from)))

(defn- curve-of [rides]
  (vec (for [[d {:keys [watts date]}] (m/best-curve rides)]
         {:s d :watts watts :date date})))

(def weigh-in-max-days "A weigh-in older than this no longer says what the athlete weighs." 30)

(defn current-weight
  "The weight to work with on `today`: {:kg :date} from the last weigh-in of the past `weigh-in-max-days`
  days, else {:kg} from the Garmin profile; nil with neither."
  [ds today]
  (if-let [w (first (db/query ds ["SELECT date, weight_kg FROM weigh_ins WHERE date BETWEEN ? AND ?
                                   ORDER BY date DESC LIMIT 1"
                                  (season/add-days today (- weigh-in-max-days)) today]))]
    {:kg (:weight_kg w) :date (:date w)}
    (when-let [kg (some-> (db/get-state ds :weight_kg) parse-double)]
      {:kg kg})))

(defn cycling-power
  "The Cycling power section: power curves (90 days, the 90 before, all
  time), the bike FTP now and where it comes from, W/kg and the VO2 max
  estimate from the best 5 minutes of the last 90 days. nil when no ride has power."
  [ds today]
  (let [rides (bike-power-rides ds)]
    (when (seq rides)
      (let [day    (fn [n] (season/add-days today (- n)))
            within (fn [from to] (filter #(<= (compare from (:date %)) 0 (compare to (:date %))) rides))
            recent (within (day (dec m/eftp-window-days)) today)
            th     (thresholds-at (db/thresholds ds) today)
            ftp    (:ftp th)
            {weight :kg weighed :date} (current-weight ds today)
            p5     (get (update-vals (m/best-curve recent) :watts) 300)]
        {:curve_90d      (curve-of recent)
         :curve_prev_90d (curve-of (within (day (dec (* 2 m/eftp-window-days))) (day m/eftp-window-days)))
         :curve_all      (curve-of rides)
         :ftp            ftp
         :ftp_source     (when ftp (:ftp_source th))
         :weight_kg      weight
         ;; the day of the weigh-in; nil: the Garmin profile's weight
         :weight_date    weighed
         :wkg            (when (and ftp weight) (/ (Math/round (* 100.0 (/ ftp weight))) 100.0))
         :vo2max_est     (m/cycling-vo2max p5 weight)
         :eftp_history   (vec (for [r (db/thresholds ds)
                                    :when (and (= "bike" (:sport r)) (= "ftp" (:kind r)) (= "estimate" (:source r)))]
                                {:date (:valid_from r) :value (:value r)}))}))))

;; ---------------------------------------------------------------------------
;; Athlete feedback

(declare activities)

(defn save-feedback!
  "RPE 1-10, pain (bool) with location, and a note for one activity; for a long one also what was eaten during it
  (`fuel_items`, ids of coach.fuel) and `stomach` (\"good\", \"so-so\" or \"bad\").
  `skipped` true records that the athlete dismissed the question."
  [ds activity-id {:keys [rpe pain pain_location note fuel_items stomach skipped]}]
  (when (and rpe (not (<= 1 rpe 10)))
    (throw (ex-info "RPE must be 1-10" {:rpe rpe})))
  (when-not (and (contains? #{nil "good" "so-so" "bad"} stomach)
                 (every? #(and (string? %) (<= (count %) 100)) fuel_items) (<= (count fuel_items) 20))
    (throw (ex-info "Not something that was eaten" {})))
  (let [note (some-> note str/trim not-empty)
        loc  (when pain (some-> pain_location str/trim not-empty))]
    (next.jdbc/execute! ds
                        ["INSERT INTO activity_feedback
                            (activity_id, rpe, pain, pain_location, note, fuel_items, stomach, skipped, updated_at)
                          VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                          ON CONFLICT(activity_id) DO UPDATE SET rpe = excluded.rpe, pain = excluded.pain,
                            pain_location = excluded.pain_location, note = excluded.note,
                            fuel_items = excluded.fuel_items, stomach = excluded.stomach,
                            skipped = excluded.skipped, updated_at = excluded.updated_at"
                            activity-id rpe (if pain 1 0) loc note
                            (some-> (seq fuel_items) vec json/write-str) stomach (if skipped 1 0)
                            (str (java.time.Instant/now))])))

(def feedback-days "Activities from this many days back are asked about." 7)

(defn feedback-due
  "Activities from the last `feedback-days` days (today included) with no
  feedback yet and not skipped, newest first: the \"How did it go?\" list."
  [ds today]
  (->> (activities ds {:from (season/add-days today (- (dec feedback-days))) :to today})
       (filter #(nil? (:feedback_at %)))
       (mapv #(select-keys % [:id :date :start_time_local :sport :name :distance_m :duration_s :moving_s
                              :avg_hr :tss :garmin_rpe]))))

(defn effective-rpe
  "The athlete's in-app RPE, else the RPE entered on the watch."
  [a]
  (or (:rpe a) (:garmin_rpe a)))

;; ---------------------------------------------------------------------------
;; Queries

(defn- parse-json-cols [row cols]
  (reduce (fn [r c] (update r c #(some-> % (json/read-str :key-fn keyword)))) row cols))

(def ^:private activity-select
  "SELECT a.id, a.date, a.start_time_local, a.sport, a.name, a.distance_m, a.duration_s,
          a.moving_s, a.elev_gain_m, a.avg_hr, a.max_hr, a.calories,
          a.training_load AS garmin_load, a.aerobic_te, m.load_est, m.load_method,
          m.tss, m.tss_method, m.intensity, m.tss_per_hour, m.np, m.ngp_mps, m.vi, m.ef,
          m.decoupling, m.kj, m.hr_zones_s, m.peaks,
          json_extract(a.raw, '$.detail.workout_rpe') / 10.0 AS garmin_rpe,
          json_extract(a.raw, '$.detail.anaerobic_training_effect') AS anaerobic_te,
          json_extract(a.raw, '$.detail.training_effect_label') AS te_label,
          json_extract(a.raw, '$.detail.recovery_hr_bpm') AS recovery_hr,
          json_extract(a.raw, '$.detail.body_battery_impact') AS bb_impact,
          json_extract(a.raw, '$.detail.avg_ground_contact_time_ms') AS gct_ms,
          json_extract(a.raw, '$.detail.avg_vertical_oscillation_cm') AS vert_osc_cm,
          json_extract(a.raw, '$.detail.avg_stride_length_cm') AS stride_cm,
          f.rpe, f.pain, f.pain_location, f.note, f.fuel_items, f.stomach, f.updated_at AS feedback_at
   FROM activities a
   LEFT JOIN activity_metrics m ON m.activity_id = a.id
   LEFT JOIN activity_feedback f ON f.activity_id = a.id")

(defn active-secs
  "An activity's moving time in seconds (its duration when unknown, else 0)."
  [a]
  (or (:moving_s a) (:duration_s a) 0))

(defn whole-time-kind
  "The kind of activity that counts with its whole recorded time for `sport` (a main sport, or the kind of a session),
  or nil: hikes and ski tours, and swims, also those of a triathlete."
  [sport]
  (some #{:mountain :swim} (get-in main-sport/sports [sport :volume-kinds] [sport])))

(defn training-secs
  "The time of activity `a` that is compared with the plan. For `sport` :mountain (the main sport, or the kind of a
  session) a mountain activity counts with its whole recorded time, short breaks included: watches miss slow climbs in
  the moving time. For :swimming and :triathlon, or a session's :swim, so does a swim, with its rests at the
  wall. Everything else counts with its moving time (`active-secs`)."
  [sport a]
  (let [whole (whole-time-kind sport)]
    (if (and whole (sport/trains? whole (:sport a)))
      (or (:duration_s a) (:moving_s a) 0)
      (active-secs a))))

(defn swim-pace
  "A swim's pace per 100 m (\"1:49\") for an athlete whose main sport `main` is swum in sets (:sets?), from its moving
  time: with the rests at the wall it would look too slow. Nil for others, other activities and without a distance or a
  moving time."
  [main {:keys [distance_m moving_s] :as a}]
  (when (and (:sets? (main-sport/of main)) (sport/trains? :swim (:sport a)) moving_s distance_m (pos? distance_m))
    (workout/pace-str (/ (* 100.0 moving_s) distance_m))))

(defn activities
  "Activities with metrics, newest first. Filters: :sport :from :to."
  [ds {:keys [sport from to limit]}]
  (let [where (cond-> []
                sport (conj ["a.sport = ?" sport])
                from  (conj ["a.date >= ?" from])
                to    (conj ["a.date <= ?" to]))
        sql   (str activity-select
                   (when (seq where) (str " WHERE " (str/join " AND " (map first where))))
                   " ORDER BY a.start_time_local DESC"
                   (when limit (str " LIMIT " (long limit))))]
    (mapv #(parse-json-cols % [:hr_zones_s :peaks :fuel_items])
          (db/query ds (into [sql] (map second where))))))

(declare exercises)

(defn activity [ds id]
  (when-let [a (first (db/query ds [(str activity-select " WHERE a.id = ?") id]))]
    (let [th (some-> (:inputs (first (db/query ds ["SELECT inputs FROM activity_metrics WHERE activity_id = ?" id])))
                     (json/read-str :key-fn keyword))]
      (cond-> (assoc (parse-json-cols a [:hr_zones_s :peaks :fuel_items]) :thresholds th
                     :exercises (get (exercises ds [id]) id))
        ;; heart rate borrowed from the watch: shown like the activity's own
        (= "watch" (:hr_source th))
        (merge (let [[s src] (stream-with-hr ds a)
                     hr (when src (filter number? (:hr s)))]
                 (when (seq hr)
                   {:hr_source "watch"
                    :avg_hr (Math/round (/ (reduce + 0.0 hr) (count hr)))
                    :max_hr (apply max hr)})))))))


(defn- daily-tss-by-date [ds]
  (m/daily-tss (db/query ds ["SELECT a.date, m.tss FROM activities a
                              JOIN activity_metrics m ON m.activity_id = a.id"])))

(defn pmc
  "CTL/ATL/TSB for [from, to]. Always computed from the first activity so
  the values are correct regardless of the window; `from` \"all\" means
  from there."
  [ds from to]
  (let [daily (daily-tss-by-date ds)
        start (or (first (sort (keys daily))) to)
        from  (if (= "all" from) start from)]
    (filterv #(>= (compare (:date %) from) 0) (m/pmc daily start to))))

(defn form-state
  "Today's state in a word (coach.metrics/form-state), or nil without load data."
  [ds today]
  (m/form-state (last (pmc ds today today))))

(defn forecast
  "The PMC from tomorrow to race day (to the last Sunday of a plan without a race) if the season
  plan (coach.plan/current-season) is trained as planned, or nil without a plan or after its end."
  [ds today {:keys [race_date weeks] :as season}]
  (when (seq weeks)
    (m/forecast (daily-tss-by-date ds) weeks today
                (or race_date (season/add-days (season/last-monday season) 6)) race_date)))

(defn volume
  "Weekly volume for [from, to]; `from` \"all\" means from the first activity."
  [ds from to]
  (m/weekly-volume (activities ds {:from (when-not (= "all" from) from) :to to})))

(def wellness-cols
  "SELECT w.date, w.rhr, w.hrv_avg, w.hrv_weekly_avg, w.hrv_status, w.sleep_score, w.sleep_s,
          w.deep_sleep_s, w.rem_sleep_s, w.readiness, w.readiness_level, w.avg_stress,
          w.body_battery_high, w.body_battery_low, w.steps, w.resp_sleep, w.spo2_avg, w.spo2_low,
          v.value AS vo2max
   FROM daily_wellness w LEFT JOIN vo2max v ON v.date = w.date AND v.sport = 'running'")

(defn wellness [ds from to]
  (db/query ds [(str wellness-cols " WHERE w.date BETWEEN ? AND ? ORDER BY w.date") from to]))

(def vital-gap-days "The nights being judged and the ones just before them stay out of the normal." 3)

(defn wellness-with-limits
  "`wellness` for [from, to], each row with :resp_limit and :spo2_floor, the athlete's normal from the
  coach.metrics/baseline-days before it (absent with too few nights)."
  [ds from to]
  (let [rows (wellness ds (season/add-days from (- m/baseline-days)) to)]
    (vec
     (for [r rows :when (>= (compare (:date r) from) 0)
           :let [lo (season/add-days (:date r) (- m/baseline-days))
                 hi (season/add-days (:date r) (- vital-gap-days))
                 normal (filter #(<= (compare lo (:date %)) 0 (compare hi (:date %))) rows)
                 limit (m/breathing-limit (map :resp_sleep normal))
                 floor (m/spo2-floor (map :spo2_avg normal))]]
       (cond-> r
         limit (assoc :resp_limit limit)
         floor (assoc :spo2_floor floor))))))

(def available-days "How far back a metric counts as one the athlete's devices measure." 180)

(defn available
  "The metrics with any data in the `available-days` up to `today`, as a sorted vector of names. A page hides
  what isn't in it: the watch can't measure it, or nothing was entered. A metric that is in it and missing on
  one day is a gap, and shown as one. nil (show everything) while there is no health data at all yet."
  [ds today]
  (let [from  (season/add-days today (- available-days))
        row   (first (db/query ds ["SELECT count(*) AS days, count(rhr) AS rhr, count(hrv_avg) AS hrv,
                                           count(sleep_s) + count(sleep_score) AS sleep,
                                           count(readiness) AS readiness, count(avg_stress) AS stress,
                                           count(body_battery_high) AS body_battery, count(steps) AS steps,
                                           count(resp_sleep) AS respiration, count(spo2_avg) AS spo2
                                    FROM daily_wellness WHERE date >= ?" from]))
        table (fn [t] (:n (first (db/query ds [(str "SELECT count(*) AS n FROM " t " WHERE date >= ?") from]))))]
    (when (pos? (:days row))
      (vec
       (sort
        (concat
         (for [[k n] (dissoc row :days) :when (pos? n)] (name k))
         (for [[k t] [["vo2max" "vo2max"] ["endurance" "endurance_score"] ["race_predictions" "race_predictions"]
                      ["training_status" "training_status"]]
               :when (pos? (table t))]
           k)))))))

(def acclimation-max-days "Acclimation fades: an older reading says nothing." 14)

(defn acclimation
  "The latest heat and altitude acclimation on or before `today` ({:date :heat_pct :altitude_m}, only the values
  above zero), nil without a recent one."
  [ds today]
  (when-let [r (first (db/query ds ["SELECT date, heat_pct, altitude_m FROM acclimation
                                     WHERE date BETWEEN ? AND ? ORDER BY date DESC LIMIT 1"
                                    (season/add-days today (- acclimation-max-days)) today]))]
    (let [out (into {:date (:date r)} (filter (fn [[_ v]] (and v (pos? v))))
                    (select-keys r [:heat_pct :altitude_m]))]
      (when (> (count out) 1) out))))

(defn weigh-ins
  "Weigh-ins in [from, to], oldest first."
  [ds from to]
  (db/query ds ["SELECT date, weight_kg, body_fat, muscle_kg FROM weigh_ins
                 WHERE date BETWEEN ? AND ? ORDER BY date" from to]))

(defn body
  "What the coach is told about weight: the last weigh-in of the past 90 days, its change over about 4 weeks and
  the body fat, where there is any. nil without a weigh-in."
  [ds today]
  (let [rows (weigh-ins ds (season/add-days today -90) today)]
    (when-let [now (last rows)]
      (let [before (last (filter #(<= (compare (:date %) (season/add-days (:date now) -21)) 0) rows))]
        (into {} (remove (comp nil? val))
              {:weight_kg (:weight_kg now) :weighed (:date now) :body_fat_pct (:body_fat now)
               :change_kg (when before (/ (Math/round (* 10.0 (- (:weight_kg now) (:weight_kg before)))) 10.0))
               :change_since (:date before)})))))

(defn exercises
  "The exercises of the activities `ids` that have any: id -> summary (coach.garmin-mcp/exercise-summary)."
  [ds ids]
  (if (empty? ids)
    {}
    (into {}
          (for [r (db/query ds (into [(str "SELECT activity_id, summary FROM exercise_sets WHERE activity_id IN ("
                                           (str/join "," (repeat (count ids) "?")) ")")]
                                     ids))
                :let [s (json/read-str (:summary r) :key-fn keyword)]
                :when (seq s)]
            [(:activity_id r) s]))))

(def trend-keys [:rhr :hrv_avg :sleep_score :sleep_s :readiness :avg_stress :vo2max :resp_sleep :spo2_avg])

(defn trends
  "Rolling averages and baselines per wellness metric. Rows before `from`
  are included in the calculation so the first days have full windows."
  [ds from to]
  (let [lead (season/add-days from (- m/baseline-days))
        rows (wellness ds lead to)]
    (into {}
          (for [k trend-keys]
            [k (filterv #(>= (compare (:date %) from) 0) (m/trend rows k))]))))


(def vital-keys
  "The wellness metrics the dashboard's detail card can chart."
  #{:rhr :hrv_avg :sleep_score :sleep_s :readiness :body_battery_high :avg_stress :resp_sleep :spo2_avg})

(defn vital-trend
  "History of the wellness metrics `ks` (see vital-keys) for [from, to] as
  {key [rows from coach.metrics/trend]}; `from` \"all\" means every day on
  record. The 60 days before `from` feed the baselines."
  [ds ks from to]
  (when-let [bad (seq (remove vital-keys ks))]
    (throw (ex-info (i18n/t "Unknown metric: {0}" (str/join ", " (map name bad))) {:metrics bad})))
  (let [from (if (= "all" from) "2000-01-01" from)
        rows (wellness ds (season/add-days from (- m/baseline-days)) to)]
    (into {} (for [k ks]
               [k (filterv #(>= (compare (:date %) from) 0) (m/trend rows k))]))))

(defn- num-or-nil [x] (when (number? x) x))

(defn day-extras
  "Daily extras for the Today page from a daily_wellness raw map. Days
  without data hold message strings, so every lookup tolerates that."
  [raw]
  (let [st (let [x (:stats raw)] (if (map? x) x {}))
        hv (let [x (:hrv raw)] (if (map? x) x {}))
        sl (let [x (:sleep raw)] (if (map? x) x {}))]
    (update-vals
     {:hr_min        (:min_heart_rate_bpm st)
      :hr_max        (:max_heart_rate_bpm st)
      :rhr_7d        (:last_7_days_avg_resting_hr st)
      :bb_charged    (:body_battery_charged st)
      :bb_drained    (:body_battery_drained st)
      :bb_current    (:body_battery_current st)
      :stress_max    (:max_stress_level st)
      :step_goal     (:daily_step_goal st)
      :distance_m    (:distance_meters st)
      :floors        (:floors_ascended st)
      :hrv_low       (:baseline_balanced_low_ms hv)
      :hrv_high      (:baseline_balanced_upper_ms hv)
      :sleep_light_s (:light_sleep_seconds sl)
      :sleep_awake_s (:awake_seconds sl)}
     num-or-nil)))

(defn nights
  "The 7 nights ending `date`, oldest first."
  [ds date]
  (let [from (season/add-days date -6)]
    (mapv (fn [r]
            (let [x (day-extras (db/read-json (:raw r)))]
              (merge {:date (:date r) :sleep_score (:sleep_score r) :sleep_s (:sleep_s r)
                      :hrv_avg (:hrv_avg r) :hrv_low (:hrv_low x) :hrv_high (:hrv_high x)}
                     (into {} (remove (comp nil? val)) (select-keys r [:resp_sleep :spo2_avg])))))
          (db/query ds ["SELECT date, sleep_score, sleep_s, hrv_avg, resp_sleep, spo2_avg, raw FROM daily_wellness
                         WHERE date BETWEEN ? AND ? ORDER BY date" from date]))))

(defn day-summary
  "One day's health data, as the day page shows it: the day's wellness, its
  extras and intraday series (kept for the last week only), the 7 nights up
  to it, the load and the day's activities."
  [ds date]
  (let [well (wellness ds date date)
        tr   (trends ds date date)
        raw  (db/read-json (:raw (first (db/query ds ["SELECT raw FROM daily_wellness WHERE date = ?" date]))))]
    {:date       date
     :today      (season/today)
     :has        (available ds (season/today))
     :wellness   (first well)
     :baselines  (into {} (for [[k v] tr] [k (dissoc (first v) :date :value)]))
     :load       (last (pmc ds date date))
     :activities (vec (sort-by :start_time_local (activities ds {:from date :to date})))
     :day        (day-extras raw)
     :nights     (nights ds date)
     :intraday   (some-> (db/load-intraday ds date) (dissoc :date))
     ;; whether the day's detail was ever fetched (stored empty when Garmin had none)
     :intraday_saved (boolean (seq (db/query ds ["SELECT 1 FROM daily_intraday WHERE date = ?" date])))
     :intraday_window_start ((requiring-resolve 'coach.sync/intraday-window-start) (season/today))}))
