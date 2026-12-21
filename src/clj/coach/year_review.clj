(ns coach.year-review
  "Claude's short review of a calendar year: three paragraphs and one thing to build on, written from the year in
  review's numbers when the athlete asks for it, stored in year_reviews and shown as a card of the story. Claude
  gets `context` and nothing else of the year: numbers and the names of the summits reached, never an activity's
  name, an id or a GPS track. The input is stored with the text, so the page can say when the numbers have moved."
  (:require [clojure.data.json :as json]
            [clojure.walk :as walk]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.db :as db]
            [coach.i18n :as i18n]
            [coach.translate :as translate])
  (:import (java.time Duration Instant LocalDate ZoneId)))

(def system-intro
  "You write the athlete's review of one calendar year, as their coach. The year's numbers are in the user
turn, as the app's year in review shows them: totals and sports, months and weekdays, biggest days and streaks,
summits, fitness (CTL), records, heart-rate zones, sleep and recovery, and how the plan and the coach were used.
`previous` is the same dates of the year before; where it is missing there is nothing to compare with. The
athlete's goal is in athlete.md.

How to write:
- `paragraphs`: three short paragraphs of at most three sentences each (under 50 words), plain words, to the
  athlete (\"you\"). First what stood out in the year, then what the training did (fitness, records, intensity),
  then how the body and the plan held up (sleep, recovery, planned sessions). Leave out what the data has
  nothing on.
- `next_year`: one sentence, the one thing to build on next year, in view of the athlete's goal.
- Use only numbers that are in the data, written as they are there. Never calculate one yourself: no
  differences, sums, percentages, averages or conversions. Say \"more\", \"less\" or \"about half\" in words.
- Never praise by habit, and never invent a cause: a drop can have reasons you don't know (illness, injury,
  work). Name it plainly without guessing why. No diagnosis.
- Dates as the language writes them, day and month without the year (\"5 March\", \"5. März\", \"5 mars\").
- `in_progress` true: the year isn't over. Write about the year so far.
- You change nothing in the plan.")

(def schema
  {"type" "object"
   "additionalProperties" false
   "required" ["paragraphs" "next_year"]
   "properties" {"paragraphs" {"type" "array" "items" {"type" "string"}}
                 "next_year"  {"type" "string"}}})

(def stuck-after-min "A review pending for longer than this was cut off: the app stopped while Claude wrote." 15)

;; ---------------------------------------------------------------------------
;; What Claude sees. Numbers are rounded as the cards of views/year/ print them, so the review and the cards agree.

(defn- r0 [x] (when (number? x) (Math/round (double x))))
(defn- r1 [x] (when (number? x) (/ (Math/round (* 10.0 x)) 10.0)))
(defn- r-hours [h] (when (number? h) (if (< h 10) (r1 h) (r0 h))))

(defn- h-min
  "Seconds -> \"7 h 05 min\"."
  [s]
  (when (number? s)
    (let [m (r0 (/ s 60.0))] (format "%d h %02d min" (quot m 60) (mod m 60)))))

(defn- clock
  "Seconds -> \"0:21:30\"."
  [s]
  (when (number? s)
    (let [s (r0 s)] (format "%d:%02d:%02d" (quot s 3600) (quot (mod s 3600) 60) (mod s 60)))))

(defn- update-some
  "`m` with `f` applied to those of `ks` it has."
  [m ks f]
  (reduce (fn [m k] (cond-> m (some? (get m k)) (update k f))) m ks))

(defn- total-row
  "One of coach.year's totals without what isn't named here."
  [row]
  (-> (select-keys row [:family :month :weekday :sessions :active_days :hours :km :climb_m :load])
      (update-some [:hours] r-hours)))

(defn- average
  "One of coach.year/recovery's averages, its values through `f`."
  [m f]
  (some-> m
          (select-keys [:avg :previous :days :lowest :highest])
          (update-some [:avg :previous] f)
          (update-some [:lowest :highest] #(update % :avg f))))

(def ^:private weekday-names
  "Named, as a number leaves open which day a week starts with."
  ["Monday" "Tuesday" "Wednesday" "Thursday" "Friday" "Saturday" "Sunday"])

(defn- biggest-day [{:keys [sport date] :as activity} k shown-as value]
  (when activity {:sport sport :date date shown-as (value (k activity))}))

(defn- peaks-context [p]
  (let [peak #(some-> % (select-keys [:name :near_name :ele :visits :date]) (update-some [:ele] r0))]
    (-> (select-keys p [:visits :peaks :first_time :previous])
        (assoc :highest (peak (:highest p)) :most_visited (peak (:most_visited p))
               :first_time_peaks (mapv peak (:new p))))))

(defn- training-context
  "The sections about what the training did."
  [{:keys [fitness power running zones]}]
  {:fitness (when fitness
              {:ctl_first_day     (r0 (:start fitness))
               :ctl_last_day      (r0 (:end fitness))
               :ctl_peak          (update (:peak fitness) :value r0)
               :ctl_peak_previous (r0 (get-in fitness [:previous :peak]))
               :hardest_week      (some-> (:hardest_week fitness) (update-some [:hours] r-hours))})
   :cycling_power (when power
                    {:best_watts   (mapv #(-> (select-keys % [:watts :date :previous])
                                              (assoc :seconds (:s %))
                                              (update-some [:watts :previous] r0))
                                         (:bests power))
                     :ftp_estimate (some-> (:ftp power) (update-some [:start :end] r0))})
   :running (when running
              {:vo2max (some-> (:vo2max running) (update-some [:start :end] r0))
               :race_predictions (some-> (:predictions running)
                                         (update-vals #(update-some % [:t5k :t10k :thalf :tmar] clock)))})
   :heart_rate_zones (when zones
                       {:hours_z1_to_z5 (mapv #(r-hours (/ % 3600.0)) (:seconds zones))
                        :share_z1_z2_percent (:low_share zones)
                        :share_z1_z2_percent_previous (get-in zones [:previous :low_share])})})

(defn context
  "What Claude gets of a year, from `answer` (`year-data/summary`'s): only what is named here, so nothing new in
  the answer leaves the machine by itself. A section the answer lacks is left out."
  [{:keys [totals biggest recovery coach] :as answer}]
  (walk/postwalk
   #(if (map? %) (into {} (remove (comp nil? val)) %) %)
   (merge
    (select-keys answer [:year :from :to :in_progress :streaks])
    {:totals   (some-> totals total-row (assoc :previous (some-> (:previous totals) total-row)))
     :sports   (some->> (:sports answer) (mapv total-row))
     :months   (some->> (:months answer)
                        (mapv #(assoc (total-row %) :hours_by_sport (update-vals (:families %) r-hours))))
     :weekdays (some->> (:weekdays answer) (mapv #(-> (select-keys (total-row %) [:weekday :sessions :hours])
                                    (update :weekday (comp weekday-names dec)))))
     :biggest  (when biggest
                 {:longest      (biggest-day (:duration_s biggest) :duration_s :time h-min)
                  :farthest     (biggest-day (:distance_m biggest) :distance_m :km #(r1 (/ % 1000.0)))
                  :most_climb   (biggest-day (:climb_m biggest) :climb_m :climb_m r0)
                  :highest_load (biggest-day (:load biggest) :load :load r0)})
     :gps_tracks (get-in answer [:tracks :activities])
     :peaks      (some-> (:peaks answer) peaks-context)
     :recovery   (when recovery
                   {:sleep              (average (:sleep_s recovery) h-min)
                    :sleep_score        (average (:sleep_score recovery) r0)
                    :steps              (average (:steps recovery) r0)
                    :resting_heart_rate (average (:rhr recovery) r0)
                    :hrv_ms             (average (:hrv recovery) r0)})
     :plan_and_coach (some-> coach
                             (select-keys [:sessions :rpe :adjustments :notes])
                             (update-some [:rpe] #(update % :avg r1)))}
    (training-context answer))))

(defn user-message [ctx]
  (str "Write the review of this year.\n\n" (json/write-str ctx)))

;; ---------------------------------------------------------------------------
;; Storage

(defn row
  "The stored review of `year` ({:year :status :paragraphs :next_year :numbers :model :error :written_at
  :updated_at}, the paragraphs and numbers as JSON), or nil."
  [ds year]
  (first (db/query ds ["SELECT * FROM year_reviews WHERE year = ?" year])))

(defn- stuck-before
  "A row pending since before this instant is stuck."
  []
  (str (.minus (Instant/now) (Duration/ofMinutes stuck-after-min))))

(defn- pending!
  "Marks the review of `year` as being written, an earlier text stays. Returns the row's :updated_at, by which
  `finish!` and `fail!` know their request; nil, changing nothing, when one is being written already: one
  statement, so two clicks at once can't both start one."
  [ds year]
  (:updated_at
   (first (db/query ds ["INSERT INTO year_reviews (year, status, updated_at) VALUES (?, 'pending', ?)
                       ON CONFLICT(year) DO UPDATE SET status = 'pending', error = NULL,
                         updated_at = excluded.updated_at
                         WHERE year_reviews.status <> 'pending' OR year_reviews.updated_at < ?
                       RETURNING updated_at"
                      year (str (Instant/now)) (stuck-before)]))))

(defn- finish!
  "Stores the text of the request that began at `started`. One that was given up (`stuck-after-min`) and asked for
  again changes nothing, or a late answer would replace the newer one."
  [ds year started ctx {:keys [paragraphs next_year]} model]
  (let [now (str (Instant/now))]
    (when (seq (db/query ds ["UPDATE year_reviews SET status = 'done', paragraphs = ?, next_year = ?, numbers = ?,
                                model = ?, error = NULL, written_at = ?, updated_at = ?
                              WHERE year = ? AND updated_at = ? RETURNING year"
                             (json/write-str paragraphs) next_year (json/write-str ctx) model now now year started]))
      (claude/translate-soon! (conj (vec paragraphs) next_year)))))

(defn- fail!
  "Records why the request that began at `started` wrote no review, unless a newer one has begun. An earlier text
  stays."
  [ds year started msg]
  (db/query ds ["UPDATE year_reviews SET status = 'failed', error = ?, updated_at = ?
                 WHERE year = ? AND updated_at = ? RETURNING year"
                msg (str (Instant/now)) year started]))

;; ---------------------------------------------------------------------------
;; Showing it

(defn- moved?
  "Whether the numbers a review was written from (`stored`, JSON) differ from today's `ctx`. Both as read from
  JSON, or keywords and strings would differ."
  [stored ctx]
  (not= (json/read-str stored) (json/read-str (json/write-str ctx))))

(defn shown
  "The review of `year` as the API shows it, in the current language: {:status \"none\"} without one, else :status
  and :error, and with a text also :paragraphs, :next_year, :written (its date) and :stale (`ctx`, today's
  numbers, aren't those it was written from)."
  [ds year ctx]
  (if-let [{:keys [status error paragraphs next_year numbers written_at updated_at]} (row ds year)]
    (let [stuck? (and (= "pending" status) (neg? (compare updated_at (stuck-before))))]
      (cond-> (if stuck?
                {:status "failed" :error (i18n/t "The review took too long. Try again.")}
                {:status status :error error})
        paragraphs (merge (translate/localize ds @i18n/lang {:paragraphs (json/read-str paragraphs)
                                                             :next_year  next_year})
                          {:written (str (LocalDate/ofInstant (Instant/parse written_at) (ZoneId/systemDefault)))
                           :stale   (moved? numbers ctx)})))
    {:status "none"}))

(defn with-review
  "`answer` (`year-data/summary`'s) with its :review, which decides whether the story has the card: in a year with
  activities, when Claude is connected or a review is stored."
  [ds {:keys [year totals] :as answer}]
  (cond-> answer
    (and totals (or (claude/api-key?) (row ds year))) (assoc :review (shown ds year (context answer)))))

;; ---------------------------------------------------------------------------
;; Asking Claude

(defn write!
  "Writes the review of `year` from `answer` now, for the row pending since `started` (`pending!`). A failure is
  kept on the row, not thrown. Returns the row."
  [ds year answer started]
  (try
    (let [ctx (context answer)
          {:keys [response usage]}
          (claude/request {:knowledge (claude/knowledge (athlete/content))
                           :system    system-intro
                           :messages  [[:user (user-message ctx)]]
                           :schema    schema
                           :task      :year_review
                           :ref       (str "year " year)})]
      (finish! ds year started ctx response (:model usage)))
    (catch Throwable e
      (fail! ds year started (or (ex-message e) (str (class e))))))
  (row ds year))

(defn write-soon!
  "The review on the athlete's click, in the background: the row is pending when this returns. Nothing starts while
  one is being written. Returns the row."
  [ds year answer]
  (when-let [started (pending! ds year)]
    (future (try (write! ds year answer started)
                 (catch Throwable e (println "The year's review failed:" (ex-message e))))))
  (row ds year))
