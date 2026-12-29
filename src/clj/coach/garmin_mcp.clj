(ns coach.garmin-mcp
  "DataSource backed by a local Taxuspt/garmin_mcp server over stdio.
  Read-only is enforced twice: the server only registers the tools in
  `read-tools` (GARMIN_ENABLED_TOOLS), and `call` refuses anything else.
  The one exception is a planned workout the athlete sends to the watch:
  `call-write` and a separate server for `write-tools` (coach.push). Planned
  routes go through coach.garmin-courses, in the same pinned environment."
  (:require [clojure.string :as str]
            [coach.fit :as fit]
            [coach.laps :as laps]
            [coach.mcp :as mcp]
            [coach.paths :as paths]
            [coach.source :as source])
  (:import (java.time LocalDate LocalDateTime ZoneOffset)))

(def server-ref
  "Pinned so a server update can't silently change tool names or shapes. A
  source archive rather than git+https, so it installs without git (Windows)."
  "garmin-mcp @ https://github.com/Taxuspt/garmin_mcp/archive/a2ca5fcac34524b83814fe2fcf3d479f8a75983f.zip")

(def read-tools
  #{"count_activities" "get_activities" "get_activities_by_date" "get_activity"
    "get_activity_splits" "get_activity_hr_in_timezones" "get_activity_fit_messages"
    "get_user_profile"
    "get_stats" "get_rhr_day" "get_hrv_data" "get_sleep_data" "get_sleep_summary_range"
    "get_training_readiness" "get_morning_training_readiness" "get_body_battery"
    "get_stress_data" "get_training_status" "get_training_load_trend" "get_vo2max_trend"
    "get_lactate_threshold" "get_heart_rate_zones" "get_cycling_ftp"
    "get_heart_rates" "get_steps_data"
    ;; the dashboard's coach overview (coach.overview)
    "get_training_load_balance" "get_race_predictions" "get_endurance_score"
    ;; metrics not every watch or athlete has: hidden where there is nothing
    "get_respiration_trend" "get_weigh_ins" "get_acclimation" "get_activity_exercise_sets"
    ;; cycle tracking, only called when the athlete turned it on (coach.cycle)
    "get_menstrual_calendar_data"})

(defn- uvx-path
  "The uvx the installer put next to the app (runtime/uv), else the one uv's
  own installer puts in ~/.local/bin, else whatever is on the PATH."
  []
  (let [exe (if (str/starts-with? (str/lower-case (System/getProperty "os.name")) "windows") "uvx.exe" "uvx")]
    (or (some #(let [f (java.io.File. ^String %)] (when (.isFile f) (.getAbsolutePath f)))
              [(str (paths/app-file "runtime" "uv" exe))
               (str (System/getProperty "user.home") "/.local/bin/" exe)])
        "uvx")))

(defn python-env
  "Python's console encoding on Windows can't print garmin_mcp's ✓ and ✗
  into a pipe; UTF-8 everywhere. Unbuffered, so prompts arrive at once.
  Plus this athlete's Garmin token folder (coach.paths/garmin-token-env)."
  []
  (merge {"PYTHONUTF8" "1" "PYTHONIOENCODING" "utf-8" "PYTHONUNBUFFERED" "1"}
         (paths/garmin-token-env)))

(defn server-cmd
  "Command line for one of the pinned server's executables
  (\"garmin-mcp\", \"garmin-mcp-auth\", or \"python\" with its packages)."
  [exe & args]
  (into [(uvx-path) "--python" "3.12" "--from" server-ref exe] args))

;; ---------------------------------------------------------------------------
;; Errors
;;
;; The server's tools catch their own exceptions and *return* the message as
;; plain text ("Error retrieving stats: Garmin login failed. …") with
;; isError false, which reads just like a "No data for …" day. Left alone, an
;; expired login would "sync" empty days over good ones. So any text result
;; starting with "Error " is turned into an exception with a :kind.

(def ^:private error-kinds
  "First match wins. Phrases come from garmin_mcp's own messages."
  [[:server      #"(?i)MCP server exited|Cannot run program|uvx"]
   [:auth        #"(?i)garmin login failed|garmin authentication failed|garmin login did not finish|garmin-mcp-auth|HTTP 401"]
   [:rate-limit  #"(?i)rate limit|HTTP 429|too many requests"]
   [:unreachable #"(?i)garmin connect request failed|unreachable|connection (refused|reset|error)|name or service not known|network"]
   [:timeout     #"(?i)did not return within|timed out|timeout"]
   [:garmin      #"(?i)server error|HTTP 5\d\d|rejected the request|HTTP 4\d\d"]])

(defn error-kind
  "Pure: classifies a Garmin error message. :other when nothing matches."
  [msg]
  (or (some (fn [[k re]] (when (re-find re (str msg)) k)) error-kinds) :other))

(defn error-text?
  "Pure: true for a tool's text result that reports a failure."
  [res]
  (and (string? res) (str/starts-with? res "Error ")))

(defn call
  "Calls a Garmin MCP tool, refusing anything outside the read-only allowlist.
  Throws ex-info with :tool and :kind when the tool reports an error."
  ([client tool] (call client tool {}))
  ([client tool args]
   (when-not (read-tools tool)
     (throw (ex-info (str "Refusing non-read-only Garmin tool: " tool) {:tool tool})))
   (let [res (try (mcp/call-tool client tool args)
                  (catch clojure.lang.ExceptionInfo e
                    (throw (ex-info (ex-message e)
                                    (assoc (ex-data e) :tool tool :kind (error-kind (ex-message e)))
                                    e))))]
     (if (error-text? res)
       (throw (ex-info res {:tool tool :args args :kind (error-kind res)}))
       res))))

;; ---------------------------------------------------------------------------
;; Writing: only a planned workout the athlete sends (coach.push). Its own
;; allowlist and its own short-lived server, so the sync's server can't write.

(def write-tools #{"upload_workout" "schedule_workout" "delete_workout"})

(defn start-writer!
  "A server that registers only `write-tools`. Stop it with `stop!`."
  []
  (let [stderr-file (paths/data-file "mcp-server.log")]
    (mcp/start! {:cmd (server-cmd "garmin-mcp")
                 :env (assoc (python-env) "GARMIN_ENABLED_TOOLS" (str/join "," (sort write-tools)))
                 :stderr-file stderr-file})))

(defn call-write
  "Calls one of `write-tools`. Throws ex-info with :tool and :kind when the
  tool reports an error, as text or as JSON {\"status\": \"failed\"}."
  [client tool args]
  (when-not (write-tools tool)
    (throw (ex-info (str "Refusing Garmin tool: " tool) {:tool tool})))
  (let [res (try (mcp/call-tool client tool args)
                 (catch clojure.lang.ExceptionInfo e
                   (throw (ex-info (ex-message e)
                                   (assoc (ex-data e) :tool tool :kind (error-kind (ex-message e)))
                                   e))))
        failed? (and (map? res) (some-> (:status res) str str/lower-case (not= "success")))]
    (cond
      (error-text? res) (throw (ex-info res {:tool tool :kind (error-kind res)}))
      failed?           (throw (ex-info (or (:message res) (str "Garmin: " tool " failed"))
                                        {:tool tool :kind :garmin :result res}))
      :else             res)))

;; ---------------------------------------------------------------------------
;; Normalisation (pure)
;;
;; Days without data come back as a plain message string ("No HRV data found
;; for ..."), not an error, so every accessor tolerates non-map input.

(defn- m [x] (when (map? x) x))

(defn profile-weight-kg
  "Body weight in kg from get_user_profile (Garmin gives grams). nil if unset."
  [profile]
  (let [g (get-in (m profile) [:userData :weight])]
    (when (and (number? g) (pos? g))
      (/ (Math/round (/ (double g) 100.0)) 10.0))))

(defn- trim-ts
  "\"2026-10-19T04:37:08.0\" -> \"2026-10-19T04:37:08\""
  [s]
  (when (string? s) (str/replace s #"\.\d+$" "")))

(defn activity-row
  "Normalised activity from the list `summary` and the `get_activity` `detail`."
  [summary detail]
  (let [d     (or (m detail) {})
        s     (or (m summary) {})
        local (or (trim-ts (:start_time_local d))
                  (some-> (:start_time s) (str/replace " " "T")))]
    {:id               (or (:id d) (:id s))
     :start_time_local local
     :start_time_gmt   (trim-ts (:start_time_gmt d))
     :date             (some-> local (subs 0 10))
     :sport            (or (:type d) (:type s))
     :name             (or (:name d) (:name s))
     :distance_m       (or (:distance_meters d) (:distance_meters s))
     :duration_s       (or (:duration_seconds d) (:duration_seconds s))
     :moving_s         (:moving_duration_seconds d)
     :elev_gain_m      (or (:elevation_gain_meters d) (:elevation_gain_meters s))
     :avg_hr           (or (:avg_hr_bpm d) (:avg_hr_bpm s))
     :max_hr           (or (:max_hr_bpm d) (:max_hr_bpm s))
     :calories         (or (:calories d) (:calories s))
     :training_load    (:training_load d)
     :aerobic_te       (:training_effect d)
     :raw              {:summary summary :detail detail}}))

(defn morning-readiness
  "Garmin returns several readiness snapshots a day; the morning value is the
  one taken after waking. Falls back to the earliest snapshot."
  [readiness]
  (let [snaps (filter map? (if (sequential? readiness) readiness [readiness]))]
    (or (first (filter #(= "AFTER_WAKEUP_RESET" (:context %)) snaps))
        (first (sort-by :timestamp snaps)))))

(defn respiration-by-date
  "From get_respiration_trend: date -> that night's entry. A message (no data) gives nothing."
  [res]
  (into {} (for [e (:trend (m res)) :when (string? (:date e))] [(:date e) e])))

(defn wellness-row
  "Normalised wellness for one day from the raw tool responses."
  [{:keys [date stats hrv readiness sleep respiration] :as raw}]
  (let [st (or (m stats) {})
        hv (or (m hrv) {})
        sl (or (m sleep) {})
        rd (morning-readiness readiness)]
    {:date              date
     :rhr               (or (:resting_heart_rate_bpm st) (:resting_heart_rate_bpm sl))
     :hrv_avg           (or (:last_night_avg_hrv_ms hv) (:avg_overnight_hrv sl))
     :hrv_weekly_avg    (:weekly_avg_hrv_ms hv)
     :hrv_status        (:status hv)
     :sleep_score       (:sleep_score sl)
     :sleep_s           (:sleep_seconds sl)
     :deep_sleep_s      (:deep_sleep_seconds sl)
     :rem_sleep_s       (:rem_sleep_seconds sl)
     :readiness         (:score rd)
     :readiness_level   (:level rd)
     :avg_stress        (let [v (:avg_stress_level st)] (when (and (number? v) (>= v 0)) v))
     :body_battery_high (:body_battery_highest st)
     :body_battery_low  (:body_battery_lowest st)
     :steps             (:total_steps st)
     :resp_sleep        (:avg_sleep_breaths_per_min (m respiration))
     :spo2_avg          (:avg_spo2_percent sl)
     :spo2_low          (:lowest_spo2_percent sl)
     :raw               (dissoc raw :date)}))

(defn dates
  "ISO dates from start to end, inclusive."
  [start end]
  (let [e (LocalDate/parse end)]
    (->> (iterate #(.plusDays ^LocalDate % 1) (LocalDate/parse start))
         (take-while #(not (.isAfter ^LocalDate % e)))
         (map str))))

;; Streams: FIT "record" messages -> columnar map

(defn- epoch-s [ts]
  (when (string? ts)
    (.toEpochSecond (LocalDateTime/parse ts) ZoneOffset/UTC)))

(defn records->stream
  "Columnar stream from garmin_mcp's FIT record messages ({:fields [{:name :value}]}),
  see coach.fit/records->stream."
  [messages]
  (fit/records->stream (map (fn [msg] (into {} (map (juxt :name :value)) (:fields msg))) messages)
                       {:ts #(epoch-s (get % "timestamp"))}))

(defn thresholds-from
  "Threshold rows from get_lactate_threshold and get_heart_rate_zones."
  [lt zones ftp]
  (let [lt    (or (m lt) {})
        z     (or (some #(when (= "DEFAULT" (:sport %)) %) (filter map? (if (sequential? zones) zones [zones])))
                  (first (filter map? (if (sequential? zones) zones [zones]))))
        on    (fn [ts] (some-> ts (subs 0 10)))
        row   (fn [sport kind value measured]
                (when (number? value)
                  {:sport sport :kind kind :value (double value) :measured_on measured}))]
    (vec
     (keep identity
           (concat
            [(row "all" "lthr" (or (:lactate_threshold_heart_rate_bpm lt) (:lactateThresholdHeartRateUsed z))
                  (on (:speed_hr_date lt)))
             (row "all" "max_hr" (:maxHeartRateUsed z) nil)
             (row "run" "threshold_speed" (:lactate_threshold_speed_mps lt) (on (:speed_hr_date lt)))
             (row "run" "ftp" (:functional_threshold_power_watts lt) (on (:power_date lt)))
             (row "bike" "ftp" (or (:functional_threshold_power_watts (m ftp)) (:ftp (m ftp))) nil)]
            (map-indexed (fn [i k] (row "all" (str "hr_z" (inc i)) (get z k) nil))
                         [:zone1Floor :zone2Floor :zone3Floor :zone4Floor :zone5Floor]))))))

;; Intraday series (heart rate, stress, body battery, steps per hour)

(defn- ts-ms
  "\"2026-10-28T23:00:00.0\" (no zone) -> epoch millis, read as UTC."
  [s]
  (when (string? s)
    (* 1000 (.toEpochSecond (LocalDateTime/parse s) ZoneOffset/UTC))))

(defn- local-midnight-gmt-ms
  "Epoch millis of local midnight on `date`, using the UTC offset that the
  payload itself reports (local start − GMT start), so DST days and travel
  stay right regardless of the JVM's zone."
  [date payload]
  (let [local (ts-ms (:startTimestampLocal (m payload)))
        gmt   (ts-ms (:startTimestampGMT (m payload)))]
    (when (and local gmt)
      (- (ts-ms (str date "T00:00:00")) (- local gmt)))))

(defn- minute-of-day [midnight ms] (quot (- ms midnight) 60000))

(defn intraday-row
  "Normalised intraday series for one local day from the raw tool responses.
  Days without data (message strings, nil arrays) give empty vectors."
  [{:keys [date hr stress steps] :as raw}]
  (let [hr-mid     (local-midnight-gmt-ms date hr)
        stress-mid (local-midnight-gmt-ms date stress)
        series     (fn [mid rows f]
                     (if mid (into [] (keep #(f mid %)) rows) []))]
    {:date date
     :hr (series hr-mid (:heartRateValues (m hr))
                 (fn [mid [ms bpm]] (when (and ms bpm) [(minute-of-day mid ms) bpm])))
     :stress (series stress-mid (:stressValuesArray (m stress))
                     (fn [mid [ms lvl]] (when (and ms lvl) [(minute-of-day mid ms) (if (neg? lvl) -1 lvl)])))
     :body_battery (series stress-mid (:bodyBatteryValuesArray (m stress))
                           (fn [mid [ms _ lvl]] (when (and ms (number? lvl)) [(minute-of-day mid ms) lvl])))
     :steps (let [mid (or hr-mid stress-mid)]
              (if (and mid (sequential? steps))
                (reduce (fn [acc {:keys [startGMT] :as iv}]
                          (let [ms (ts-ms startGMT)
                                h  (when ms (quot (minute-of-day mid ms) 60))]
                            (if (and h (<= 0 h 23)) (update acc h + (or (:steps iv) 0)) acc)))
                        (vec (repeat 24 0))
                        steps)
                []))
     :raw (dissoc raw :date)}))

(defn load-trend-rows
  "From get_training_load_trend: one row per day with Garmin's acute (atl)
  and chronic (ctl) load. Days without an acute load are left out."
  [res]
  (vec (for [p (:trend (m res)) :when (and (map? p) (string? (:date p)) (number? (:atl p)))]
         {:date (:date p) :acute (:atl p) :chronic (when (number? (:ctl p)) (:ctl p)) :raw p})))

;; Coach overview: training status, race predictions, endurance, sleep need.
;; Each returns nil for an answer without data, so nothing empty is stored.

(defn training-status-row
  "From get_training_status and get_training_load_balance for `date`."
  [date status balance]
  (let [st (m status) bl (m balance)]
    (when (or (:training_status_feedback st) (number? (:chronic_load st)) (:aerobic_low bl))
      {:date date :raw {:status st :balance bl}})))

(defn race-prediction-row
  "From get_race_predictions: {:prediction_date :predictions {:10K {:time_seconds}}}."
  [res]
  (let [r  (m res)
        p  (m (:predictions r))
        ts (fn [k] (let [v (get-in p [k :time_seconds])] (when (and (number? v) (pos? v)) v)))
        row {:date (:prediction_date r) :t5k (ts :5K) :t10k (ts :10K)
             :thalf (ts :half_marathon) :tmar (ts :marathon) :raw r}]
    (when (and (string? (:date row)) (some row [:t5k :t10k :thalf :tmar]))
      row)))

(defn endurance-row
  "From get_endurance_score for a one-day range."
  [date res]
  (let [r (m res)]
    (when (number? (:current_score r))
      {:date (or (:current_date r) date) :score (:current_score r)
       :raw (dissoc r :weekly_breakdown)})))

(defn sleep-need-row
  "From get_sleep_data (Garmin's full sleep record, ~250 KB): only the sleep need is kept."
  [date res]
  (let [need (m (get-in (m res) [:dailySleepDTO :sleepNeed]))]
    (when (number? (:actual need))
      {:date date :need_min (:actual need) :raw need})))

;; Weight, acclimation and strength sets: only some athletes and watches have them.

(defn weigh-in-rows
  "From get_weigh_ins: one row per day that has a weight, the day's last measurement."
  [res]
  (let [kg (fn [grams] (when (and (number? grams) (pos? grams)) (/ grams 1000.0)))]
    (->> (:measurements (m res))
         (filter #(and (string? (:date %)) (number? (:weight_kg %)) (pos? (:weight_kg %))))
         (group-by :date)
         (map (fn [[date ms]]
                (let [w (last (sort-by #(or (:timestamp_gmt %) 0) ms))]
                  {:date date :weight_kg (:weight_kg w) :body_fat (:body_fat_percent w)
                   :muscle_kg (kg (:muscle_mass_grams w)) :water_pct (:body_water_percent w)
                   :bone_kg (kg (:bone_mass_grams w)) :bmi (:bmi w) :raw w})))
         (sort-by :date)
         vec)))

(defn acclimation-row
  "From get_acclimation for `date`; nil without a heat or altitude value."
  [date res]
  (let [r (m res)]
    (when (some number? [(:heat_acclimation_percent r) (:altitude_acclimation_meters r)])
      {:date (or (:date r) date) :heat_pct (:heat_acclimation_percent r)
       :altitude_m (:altitude_acclimation_meters r) :raw r})))

(defn exercise-summary
  "From get_activity_exercise_sets: the working sets per exercise, in the order first done: [{:exercise
  \"BARBELL_BENCH_PRESS\" :sets 3 :reps 24 :max_kg 60.0}]. Rests and exercises the watch couldn't name are
  left out; :reps and :max_kg are nil when not recorded (weights come in grams, -1 for none)."
  [res]
  (let [named (for [s (:exerciseSets (m res))
                    :when (= "ACTIVE" (:setType s))
                    :let [{:keys [category] :as ex} (first (sort-by #(- (or (:probability %) 0)) (:exercises s)))
                          nm (or (:name ex) category)]
                    :when (and nm (not= "UNKNOWN" nm))]
                [nm s])]
    (vec (for [nm (distinct (map first named))
               :let [sets (for [[n s] named :when (= n nm)] s)
                     reps (keep :repetitionCount sets)
                     kgs  (for [{:keys [weight]} sets :when (and (number? weight) (pos? weight))]
                            (/ weight 1000.0))]]
           {:exercise nm :sets (count sets)
            :reps (when (seq reps) (reduce + reps))
            :max_kg (when (seq kgs) (apply max kgs))}))))

(def ^:private stop-kinds
  "Errors that make every further call pointless (coach.sync/fatal-kinds)."
  #{:auth :rate-limit :unreachable :server})

(def respiration-chunk-days "get_respiration_trend accepts at most 30 days." 30)

(defn- fetch-respiration
  "Sleep breathing rates for `days` (ISO dates). Not every watch measures them, and a failure must not take the
  day's other health data with it, so anything but a stopping error only prints."
  [client delay-ms days]
  (into {}
        (for [chunk (partition-all respiration-chunk-days days)
              :let [res (try (Thread/sleep (long delay-ms))
                             (call client "get_respiration_trend" {"start_date" (first chunk)
                                                                   "end_date" (last chunk)})
                             (catch clojure.lang.ExceptionInfo e
                               (if (stop-kinds (:kind (ex-data e)))
                                 (throw e)
                                 (println "  respiration skipped:" (ex-message e)))))]
              entry (respiration-by-date res)]
          entry)))

;; ---------------------------------------------------------------------------

(defn- activity-page
  "Tool results may be a bare list or wrapped in a map; normalise to a seq."
  [res]
  (cond
    (sequential? res) res
    (map? res) (or (:activities res) (:result res) [])
    :else []))

;; ---------------------------------------------------------------------------
;; Cycle days. The shape of get_menstrual_calendar_data is not documented, so this reads what it can: any map with a
;; calendar date and a cycle day or phase. The athlete's own log (coach.cycle) works without it.

(defn- first-of [row ks] (some #(let [v (get row %)] (when (some? v) v)) ks))

(defn- phase-word [v]
  (when (string? v)
    (let [s (str/lower-case v)]
      (cond (re-find #"menstru|period" s) "menstrual"
            (re-find #"follic" s)         "follicular"
            (re-find #"ovulat|fertile" s) "ovulation"
            (re-find #"luteal" s)         "luteal"))))

(defn cycle-rows
  "Normalised cycle days from a get_menstrual_calendar_data answer ([{:date :cycle_day :phase :period :predicted
  :raw}], one per date, empty when there are none)."
  [res]
  (let [found (atom {})
        walk  (fn walk [x]
                (cond
                  (map? x) (let [date (first-of x [:calendarDate :date])]
                             (when (and (string? date) (re-matches #"\d{4}-\d{2}-\d{2}.*" date)
                                        (first-of x [:dayInCycle :cycleDay :currentPhaseType :phaseType :phase
                                                     :currentPhase :isPeriod :periodDay]))
                               (let [d     (subs date 0 10)
                                     phase (phase-word (first-of x [:phase :currentPhase :phaseName :phaseType]))
                                     day   (first-of x [:dayInCycle :cycleDay])
                                     bleed (or (= "menstrual" phase)
                                               (true? (first-of x [:isPeriod :periodDay :isPeriodDay])))]
                                 (swap! found assoc d
                                        {:date d :cycle_day (when (number? day) (long day)) :phase phase
                                         :period (if bleed 1 0)
                                         :predicted (if (true? (first-of x [:isPredicted :predicted :isPredictedCycle
                                                                            :isPredictedDay]))
                                                      1 0)
                                         :raw x})))
                             (doseq [v (vals x)] (walk v)))
                  (sequential? x) (doseq [v x] (walk v))))]
    (walk res)
    (vec (sort-by :date (vals @found)))))

(defrecord GarminMcpSource [client delay-ms]
  source/HealthSource
  (fetch-sleep-respiration [_ start-date end-date]
    (into {} (for [[date e] (fetch-respiration client delay-ms (dates start-date end-date))
                   :when (:avg_sleep_breaths_per_min e)]
               [date (:avg_sleep_breaths_per_min e)])))

  (fetch-weigh-ins [_ start-date end-date]
    (Thread/sleep (long delay-ms))
    (weigh-in-rows (call client "get_weigh_ins" {"start_date" start-date "end_date" end-date})))

  (fetch-acclimation [_ date]
    (Thread/sleep (long delay-ms))
    (acclimation-row date (call client "get_acclimation" {"date" date})))

  (fetch-exercise-sets [_ activity-id]
    (Thread/sleep (long delay-ms))
    (let [res (call client "get_activity_exercise_sets" {"activity_id" activity-id})]
      {:summary (exercise-summary res) :raw res}))

  source/LapSource
  (fetch-laps [_ {:keys [id start_time_gmt]}]
    (Thread/sleep (long delay-ms))
    (let [res (call client "get_activity_splits" {"activity_id" id})]
      {:laps (laps/from-garmin res start_time_gmt) :raw res}))

  source/CycleSource
  (fetch-cycle [_ start-date end-date]
    (Thread/sleep (long delay-ms))
    ;; "No menstrual calendar data found" comes back as plain text: no data, not an error
    (try (cycle-rows (call client "get_menstrual_calendar_data" {"start_date" start-date "end_date" end-date}))
         (catch clojure.lang.ExceptionInfo e
           (if (re-find #"(?i)no menstrual" (str (ex-message e))) [] (throw e)))))

  source/DataSource
  (fetch-activities [this start-date end-date]
    (let [page-size 100
          summaries (loop [page 0 acc []]
                      (Thread/sleep (long delay-ms))
                      (let [items (activity-page
                                   (call client "get_activities_by_date"
                                         {"start_date" start-date "end_date" end-date
                                          "page" page "page_size" page-size}))
                            acc   (into acc items)]
                        (if (< (count items) page-size) acc (recur (inc page) acc))))]
      (mapv (fn [s] (activity-row s (source/fetch-activity this (:id s))))
            summaries)))

  (fetch-activity [_ activity-id]
    (Thread/sleep (long delay-ms))
    (call client "get_activity" {"activity_id" activity-id}))

  (fetch-wellness [_ start-date end-date]
    (let [nights (->> (call client "get_sleep_summary_range"
                            {"start_date" start-date "end_date" end-date})
                      :nights
                      (into {} (map (juxt :date identity))))
          day    (fn [tool date]
                   (Thread/sleep (long delay-ms))
                   (call client tool {"date" date}))
          days    (vec (dates start-date end-date))
          resp    (fetch-respiration client delay-ms days)]
      (mapv (fn [date]
              (wellness-row {:date      date
                             :respiration (resp date)
                             :stats     (day "get_stats" date)
                             :hrv       (day "get_hrv_data" date)
                             :readiness (day "get_training_readiness" date)
                             :sleep     (get nights date)}))
            days)))

  (fetch-streams [_ activity-id]
    (let [limit 2000]
      (loop [offset 0 msgs []]
        (Thread/sleep (long delay-ms))
        (let [r     (call client "get_activity_fit_messages"
                          {"activity_id" activity-id "include_records" true
                           "message_types" ["record"]
                           "message_offset" offset "message_limit" limit})
              page  (:messages r)
              msgs  (into msgs page)
              total (get-in r [:pagination :total_eligible_count] 0)]
          (if (and (seq page) (< (+ offset (count page)) total))
            (recur (+ offset (count page)) msgs)
            (records->stream msgs))))))

  (fetch-thresholds [_]
    (let [lt      (call client "get_lactate_threshold" {})
          zones   (call client "get_heart_rate_zones" {})
          ftp     (call client "get_cycling_ftp" {})
          profile (call client "get_user_profile" {})]
      {:thresholds (thresholds-from lt zones ftp)
       :sex        (get-in profile [:userData :gender])
       :weight_kg  (profile-weight-kg profile)}))

  (fetch-intraday [_ date]
    (let [day (fn [tool]
                (Thread/sleep (long delay-ms))
                (call client tool {"date" date}))]
      (intraday-row {:date   date
                     :hr     (day "get_heart_rates")
                     :stress (day "get_stress_data")
                     :steps  (day "get_steps_data")})))

  (fetch-vo2max [_ start-date end-date]
    (Thread/sleep (long delay-ms))
    (let [r (call client "get_vo2max_trend" {"start_date" start-date "end_date" end-date})]
      (vec (for [p (:trend (m r)) :when (:vo2_max p)]
             {:date (:date p) :sport (:sport r) :value (:vo2_max p)
              :carried_forward (boolean (:carried_forward p))}))))

  (fetch-load-trend [_ start-date end-date]
    (Thread/sleep (long delay-ms))
    (load-trend-rows (call client "get_training_load_trend" {"start_date" start-date "end_date" end-date})))

  (fetch-training-status [_ date]
    (Thread/sleep (long delay-ms))
    (let [status (call client "get_training_status" {"date" date})]
      (Thread/sleep (long delay-ms))
      (training-status-row date status (call client "get_training_load_balance" {"date" date}))))

  (fetch-race-predictions [_]
    (Thread/sleep (long delay-ms))
    (race-prediction-row (call client "get_race_predictions" {})))

  (fetch-endurance [_ date]
    (Thread/sleep (long delay-ms))
    (endurance-row date (call client "get_endurance_score" {"start_date" date "end_date" date})))

  (fetch-sleep-need [_ date]
    (Thread/sleep (long delay-ms))
    (sleep-need-row date (call client "get_sleep_data" {"date" date}))))

(defn start!
  "Starts the MCP server and returns a GarminMcpSource. Tokens are read from
  ~/.garminconnect (or GARMINTOKENS), written there by garmin-mcp-auth.
  `delay-ms` throttles calls to Garmin's (unofficial) API."
  ([] (start! {}))
  ([{:keys [stderr-file delay-ms] :or {delay-ms 250}}]
   (let [stderr-file (or stderr-file (paths/data-file "mcp-server.log"))]
     (.mkdirs (.getParentFile (.getAbsoluteFile (java.io.File. ^String stderr-file))))
     (paths/trim-log! stderr-file) ; appended to on every sync, for months
     (->GarminMcpSource
      (mcp/start! {:cmd (server-cmd "garmin-mcp")
                   :env (assoc (python-env) "GARMIN_ENABLED_TOOLS" (str/join "," (sort read-tools)))
                   :stderr-file stderr-file})
      delay-ms))))

(defn stop! [{:keys [client]}]
  (mcp/stop! client))

(defn -main
  "clojure -M -m coach.garmin-mcp prepare

  Downloads Python and the pinned Garmin server ahead of time (the installer
  runs this), so the first login doesn't wait for them."
  [& [cmd]]
  (when-not (= "prepare" cmd)
    (println "Usage: clojure -M -m coach.garmin-mcp prepare")
    (System/exit 2))
  (let [pb (doto (ProcessBuilder. ^java.util.List (server-cmd "garmin-mcp-auth" "--help"))
             (.redirectError java.lang.ProcessBuilder$Redirect/INHERIT)
             (.redirectOutput java.lang.ProcessBuilder$Redirect/DISCARD))
        _  (.putAll (.environment pb) ^java.util.Map (python-env))
        exit (.waitFor (.start pb))]
    (println (if (zero? exit) "Garmin connector ready." (str "Preparing the Garmin connector failed (exit " exit ").")))
    (System/exit exit)))
