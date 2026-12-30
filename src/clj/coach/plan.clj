(ns coach.plan
  "Storage for the training plan: weeks, AI proposals and the planned
  workouts the athlete accepted. Plans live only here; nothing goes to Garmin."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.analysis :as analysis]
            [coach.db :as db]
            [coach.i18n :as i18n]
            [coach.plan-rules :as rules]
            [coach.season :as season]
            [coach.sport :as sport]
            [coach.stretching :as stretching]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import (java.time Instant LocalDate)))

(defn- now [] (str (Instant/now)))

(defn- exec! [ds sqlvec]
  (jdbc/execute-one! ds sqlvec {:builder-fn rs/as-unqualified-lower-maps}))

;; ---------------------------------------------------------------------------
;; Weeks

(declare latest-season-plan)

(defn current-season
  "The current season plan as {:race_date :weeks}, or nil. One without a race date has :ongoing true."
  [ds]
  (when-let [{:keys [race_date] :as p} (latest-season-plan ds "ready")]
    (cond-> {:race_date race_date :weeks (get-in p [:response :weeks])}
      (nil? race_date) (assoc :ongoing true))))

(defn week-info
  "Season position of the week containing `date` (coach.season/week-info)."
  [ds date]
  (season/week-info date (current-season ds)))

(defn weeks
  "Plan weeks (with season position) for every Monday in [from, to]."
  [ds from to]
  (let [s (current-season ds)]
    (for [m (take-while #(<= (compare % to) 0) (iterate #(season/add-days % 7) (season/monday from)))]
      (season/week-info m s))))

;; ---------------------------------------------------------------------------
;; Planned workouts

(defn today
  "Today's date (ISO): what has passed shows as missed. A function so tests
  can pin it."
  []
  (str (LocalDate/now)))

(defn deviation
  "How a done activity `a` departed from its planned workout `w`: :long / :short (time more than 20% off),
  :hard (an easy session ridden at tempo effort) or :easy (a hard one that wasn't), else nil."
  [w a]
  (let [plan-s (* 60 (or (:duration_min w) 0))
        act-s  (when (or (:moving_s a) (:duration_s a))
                 (analysis/training-secs (rules/kind w) a))
        ratio  (when (and (pos? plan-s) (number? act-s)) (/ act-s plan-s))
        sess   (rules/session w)
        i      (:intensity a)]
    (cond
      (and ratio (> ratio 1.2)) :long
      (and ratio (< ratio 0.8)) :short
      (and (:easy? sess) (number? i) (> i 0.85)) :hard
      (and (:hard? sess) (number? i) (< i 0.7)) :easy)))

(defn- closest
  "Of the activities `as` that match planned session `w` the one it is ticked off by: the first, for a mountain session
  the one closest to its planned time, so that a short walk doesn't take the place of the tour."
  [w as]
  (let [plan-s (* 60 (or (:duration_min w) 0))]
    (if (and (= :mountain (rules/kind w)) (pos? plan-s))
      (first (sort-by #(abs (- plan-s (analysis/training-secs :mountain %))) as))
      (first as))))

(defn- after-a-ride
  "The activities of a day, in the order they started, that started after its first ride."
  [as]
  (drop-while #(not (sport/fulfils? :ride (:sport %))) as))

(defn- own-fulfils?
  "Whether activity `a` can be the athlete's own session `w`: of the same family, as the athlete chose the sport."
  [w a]
  (let [fam (sport/family (:sport a))]
    (case (:sport (rules/session w))
      "RUN" (= "run" fam) "RIDE" (= "bike" fam) "SWIM" (= "swim" fam) "HIKE" (= "hike" fam) "GYM" (= "strength" fam)
      "SKI" (= "ski" fam) "MTN" (or (= "hike" fam) (sport/fulfils? :mountain (:sport a)))
      (= "other" fam))))

(defn- matches? [w a] (if (rules/own? w) (own-fulfils? w a) (sport/fulfils? (rules/kind w) (:sport a))))

(defn- corrected
  "{workout-id activity} from the athlete's corrections `links` ({activity-id workout-id, nil: an extra one})."
  [workouts activities links]
  (let [by-id (into {} (map (juxt :id identity)) workouts)]
    (into {} (for [a activities
                   :let [w (some-> (get links (:id a)) by-id)]
                   :when (and w (= (:date w) (:date a)) (#{"planned" "done"} (:status w)))]
               [(:id w) a]))))

(defn- own-matches
  "{workout-id activity}: on a day with an own session its activities go to the sessions they fit by the closest time,
  the coach's sessions of that sport included. On a day with a planned brick run only what the own ones got is
  returned: the order in time decides about the rest (`with-done`)."
  [workouts activities]
  (let [open (filter #(#{"planned" "done"} (:status %)) workouts)
        days (into #{} (comp (filter rules/own?) (map :date)) open)
        brick? (into #{} (comp (filter rules/brick?) (map :date)) open)
        gap  (fn [w a] (abs (- (* 60 (or (:duration_min w) 0)) (or (analysis/training-secs (rules/kind w) a) 0))))
        pairs (sort-by (fn [[w a]] [(gap w a) (:id w)])
                       (for [w open :when (days (:date w))
                             a activities :when (and (= (:date w) (:date a)) (matches? w a))]
                         [w a]))]
    (->> pairs
         (reduce (fn [{:keys [ws as] :as m} [w a]]
                   (if (or (ws (:id w)) (as (:id a)))
                     m
                     (-> m (update :ws conj (:id w)) (update :as conj (:id a))
                         (cond-> (or (rules/own? w) (not (brick? (:date w)))) (assoc-in [:got (:id w)] a)))))
                 {:ws #{} :as #{} :got {}})
         :got)))

(defn with-done
  "Status as seen by the athlete: a planned workout is done when an activity
  of the same kind exists that day (each activity matches one workout), and
  missed when its day has passed without one. A workout marked done by hand
  stays done. On a day without a mountain activity a run that no planned run
  took (a treadmill, a hill nearby) stands in for a mountain session. On a day with a planned brick run the
  activities are matched in the order they started, and the first run after a ride is the brick's; without one it gets
  the run that no other session took.
  First of all come `links`, the athlete's corrections ({activity-id workout-id, nil: it was an extra one}), then the
  own sessions (`own-matches`)."
  [workouts activities today & [links]]
  (let [fixed    (corrected workouts activities links)
        taken    (into #{} (map :id) (vals fixed))
        free     (remove #(or (taken (:id %)) (and (contains? links (:id %)) (nil? (links (:id %))))) activities)
        fixed    (merge fixed (own-matches (remove (comp fixed :id) workouts) free))
        taken    (into #{} (map :id) (vals fixed))
        activities (remove (comp taken :id) free)
        workouts (map #(if-let [a (fixed (:id %))]
                         (assoc % :status "done" :activity_id (:id a) :deviation (deviation % a))
                         %)
                      workouts)
        ;; an own session is matched above only, whatever is left
        open?    #(and (#{"planned" "done"} (:status %)) (not (:activity_id %)) (not (rules/own? %)))
        by-start (fn [by-date date] (update by-date date (partial sort-by :start_time_local)))
        left     (atom (reduce by-start (group-by :date activities)
                               (into #{} (comp (filter rules/brick?) (filter open?) (map :date)) workouts)))
        mountain-days (into #{} (comp (filter #(sport/fulfils? :mountain (:sport %))) (map :date)) activities)
        take-one (fn [{:keys [date] :as w} k & [among]]
                   (let [a (when (open? w)
                             (closest w (filter #(sport/fulfils? k (:sport %)) ((or among identity) (@left date)))))]
                     (if a
                       (do (swap! left update date (partial remove #(identical? a %)))
                           (assoc w :status "done" :activity_id (:id a) :deviation (deviation w a)))
                       w)))]
    (->> (sort-by (juxt :date :slot rules/brick?) workouts)
         (mapv #(if (rules/brick? %) (take-one % :run after-a-ride) %))
         (mapv #(if (rules/brick? %) % (take-one % (rules/kind %))))
         (mapv #(if (and (rules/brick? %) (not (:activity_id %))) (take-one % :run) %))
         (mapv #(if (and (= :mountain (rules/kind %)) (not (:activity_id %)) (not (mountain-days (:date %))))
                  (take-one % :run)
                  %))
         (mapv #(if (and (= "planned" (:status %)) (neg? (compare (:date %) today)))
                  (assoc % :status "missed")
                  %)))))

(defn parse-blocks
  "A stored row with its JSON blocks (coach.workout) as data."
  [row]
  (cond-> row
    (string? (:blocks row)) (update :blocks #(try (json/read-str % :key-fn keyword) (catch Exception _ nil)))))

(defn- encode-blocks
  "A workout as stored: blocks as JSON."
  [w]
  (cond-> w (coll? (:blocks w)) (update :blocks json/write-str)))

(defn links
  "The athlete's corrections of activities in [from, to]: {activity-id workout-id}, nil for one that was extra."
  [ds from to]
  (into {} (map (juxt :activity_id :workout_id))
        (db/query ds ["SELECT l.activity_id, l.workout_id FROM activity_plan l JOIN activities a ON a.id = l.activity_id
                       WHERE a.date BETWEEN ? AND ?" from to])))

(defn- recorded [ds from to]
  (db/query ds ["SELECT a.id, a.date, a.start_time_local, a.sport, a.name, a.duration_s, a.moving_s, m.intensity, m.tss
                 FROM activities a
                 LEFT JOIN activity_metrics m ON m.activity_id = a.id WHERE a.date BETWEEN ? AND ?" from to]))

(defn- resolve-done [ds from to today activities]
  (mapv parse-blocks
        (with-done (remove stretching/stretch?
                           (db/query ds ["SELECT * FROM planned_workouts WHERE date BETWEEN ? AND ?
                                          AND status <> 'cancelled' ORDER BY date, slot" from to]))
          activities today (links ds from to))))

(defn workouts
  "Planned workouts in [from, to] with done/missed resolved as of `today`.
  Cancelled ones (removed by an accepted adjustment) and stretching routines (`stretches`) are left out. The athlete's
  own sessions have :own and their estimated load, :load_est."
  ([ds from to] (workouts ds from to (today)))
  ([ds from to today]
   (mapv #(cond-> % (rules/own? %) (assoc :own true :load_est (Math/round (double (rules/own-load %)))))
         (resolve-done ds from to today (recorded ds from to)))))

(defn stretches
  "The stretching routines (coach.stretching) planned in [from, to]. They are no sessions: no recording ticks one off
  and none is ever missed, so each has the status it was given."
  [ds from to]
  (vec (for [w (db/query ds ["SELECT id, date, slot, session_id, reason, status FROM planned_workouts
                              WHERE date BETWEEN ? AND ? AND status <> 'cancelled' ORDER BY date, slot, id" from to])
             :when (stretching/stretch? w)]
         w)))

(defn extra-of
  "The activities among `activities` that are extra: those that were one of the athlete's own sessions in `ws`, with its
  :workout_id and :deviation, and, in a week that has sessions of the coach's, those that no session explains."
  [ws activities]
  (let [weeks  (into #{} (comp (remove rules/own?) (map #(season/monday (:date %)))) ws)
        by-act (into {} (keep #(when (:activity_id %) [(:activity_id %) %])) ws)]
    (vec (for [a activities
               :let [w (by-act (:id a))]
               :when (if w (rules/own? w) (weeks (season/monday (:date a))))]
           (cond-> a w (assoc :workout_id (:id w) :deviation (:deviation w)))))))

(defn extras
  "`extra-of` the activities recorded in [from, to]. Whole weeks are looked at, so a day alone knows its week."
  [ds from to]
  (let [a (season/monday from)
        b (season/add-days (season/monday to) 6)]
    (filterv #(<= (compare from (:date %)) 0 (compare to (:date %)))
             (extra-of (workouts ds a b) (sort-by :start_time_local (recorded ds a b))))))

(defn link-activity!
  "The athlete says what activity `id` was: planned workout `workout-id` of the same day, or an extra one (nil)."
  [ds id workout-id]
  (let [date (:date (first (db/query ds ["SELECT date FROM activities WHERE id = ?" id])))]
    (when-not date (throw (ex-info "Unknown activity" {:id id})))
    (when (and workout-id
               (empty? (db/query ds ["SELECT 1 FROM planned_workouts WHERE id = ? AND date = ? AND status IN ('planned', 'done')"
                                     workout-id date])))
      (throw (ex-info (i18n/t "This session is scheduled for a different day than the activity.")
                      {:workout workout-id})))
    (jdbc/with-transaction [tx ds]
      ;; a session is explained by one activity
      (when workout-id (jdbc/execute! tx ["DELETE FROM activity_plan WHERE workout_id = ?" workout-id]))
      (jdbc/execute! tx ["INSERT INTO activity_plan (activity_id, workout_id) VALUES (?, ?)
                          ON CONFLICT(activity_id) DO UPDATE SET workout_id = excluded.workout_id" id workout-id]))))

(defn request-rows
  "Planned `workouts` for a request to Claude with the keys `ks`. The athlete's own are marked `own`, with their sport
  and effort in place of an ID that the session library doesn't have."
  [workouts ks]
  (vec (for [w workouts]
         (cond-> (select-keys w ks)
           (rules/own? w) (-> (dissoc :session_id)
                              (merge {:own true} (select-keys (rules/session w) [:sport :effort])))))))

(defn activity-match
  "For the activity's page: {:extra :workout_id :choices}, :choices the sessions of its day it could have been. Nil in a
  week without any session."
  [ds {:keys [id date]}]
  (when date
    (let [monday (season/monday date)
          ws     (workouts ds monday (season/add-days monday 6))
          w      (some #(when (= id (:activity_id %)) %) ws)]
      (when (seq ws)
        {:extra      (if w (rules/own? w) (boolean (some (complement rules/own?) ws)))
         :workout_id (:id w)
         :choices    (mapv #(select-keys % [:id :session_id :title :own :activity_id])
                           (filter #(and (= date (:date %)) (not= "skipped" (:status %))) ws))}))))

(defn workout
  "One planned workout with done/missed resolved (and the matched
  :activity_id), or nil."
  [ds id]
  (when-let [date (:date (first (db/query ds ["SELECT date FROM planned_workouts WHERE id = ?" id])))]
    (or (some #(when (= id (:id %)) %) (workouts ds date date))
        ;; a cancelled one isn't in the day's list
        (parse-blocks (first (db/query ds ["SELECT * FROM planned_workouts WHERE id = ?" id]))))))

(defn planned-for-activity
  "The planned workout an activity fulfilled (coach.plan/with-done), or nil."
  [ds {:keys [id date]}]
  (when date
    (some #(when (= id (:activity_id %)) %) (workouts ds date date))))

(def statuses #{"planned" "skipped" "done" "cancelled"})

(def workout-cols [:date :slot :session_id :title :duration_min :distance_km :intensity :description :reason
                   :goal :blocks :ascent_m])

(defn add-workout! [ds w & [proposal-id]]
  (let [w (encode-blocks w)]
    (:id (exec! ds (into ["INSERT INTO planned_workouts (date, slot, session_id, title, duration_min, distance_km,
                             intensity, description, reason, goal, blocks, ascent_m, proposal_id, created_at,
                             updated_at)
                           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id"]
                         (concat (map w workout-cols) [proposal-id (now) (now)]))))))

(defn set-structure!
  "Adds goal and blocks to a workout that has no blocks yet (the one-time
  backfill, coach.planner/structure!). Returns whether it was set."
  [ds id goal blocks]
  (pos? (:next.jdbc/update-count
         (jdbc/execute-one! ds ["UPDATE planned_workouts SET goal = ?, blocks = ?, updated_at = ?
                                 WHERE id = ? AND blocks IS NULL"
                                goal (json/write-str (vec blocks)) (now) id]))))

(defn update-workout!
  "Edits a planned workout; :status may be planned/skipped/done/cancelled."
  [ds id changes]
  (when (and (:status changes) (not (statuses (:status changes))))
    (throw (ex-info "Unknown status" {:status (:status changes)})))
  (let [changes (encode-blocks changes)
        cols    (filter #(contains? changes %) (conj workout-cols :status))]
    (when (seq cols)
      (jdbc/execute! ds (into [(str "UPDATE planned_workouts SET "
                                    (str/join ", " (map #(str (name %) " = ?") cols))
                                    ", updated_at = ? WHERE id = ?")]
                              (concat (map changes cols) [(now) id]))))))

(defn mark-sent!
  "Records that workout `id` went to a device (coach.push). `fields` are the
  garmin_*/coros_* columns; updated_at stays, so a later edit shows as
  \"changed since sent\"."
  [ds id fields]
  (let [cols (filter #{:garmin_workout_id :garmin_sent_at :coros_id_in_plan :coros_date :coros_sent_at}
                     (keys fields))]
    (when (seq cols)
      (jdbc/execute! ds (into [(str "UPDATE planned_workouts SET "
                                    (str/join ", " (map #(str (name %) " = ?") cols))
                                    " WHERE id = ?")]
                              (concat (map fields cols) [id]))))))

(defn delete-workout! [ds id]
  (jdbc/execute! ds ["DELETE FROM planned_workouts WHERE id = ?" id]))

;; ---------------------------------------------------------------------------
;; The athlete's own sessions

(defn own-workout
  "The fields of an own session from the form's `{:date :slot :sport :effort :title :duration_min :distance_km
  :ascent_m}`, for an athlete of main sport `main`. Throws where one is missing or makes no sense."
  [main {:keys [date slot sport effort title duration_min distance_km ascent_m]} today]
  (let [id    (rules/own-id main sport effort)
        fail  #(throw (ex-info % {}))
        whole #(when (and (number? %) (pos? %)) (Math/round (double %)))]
    (when-not id (fail (i18n/t "Choose a sport and an effort level.")))
    (when-not (and (string? date) (try (LocalDate/parse date) (catch Exception _ nil)))
      (fail (i18n/t "Choose a day.")))
    (when (neg? (compare date today))
      (fail (i18n/t "This day has already passed. Activities you recorded appear automatically.")))
    (when-not (and (number? duration_min) (<= 1 duration_min 1440))
      (fail (i18n/t "Enter the session length in minutes.")))
    {:date date :slot (if (= "PM" slot) "PM" "AM") :session_id id
     :title (let [s (str/trim (str title))] (subs s 0 (min 80 (count s))))
     :duration_min (whole duration_min)
     :distance_km (if (and (number? distance_km) (pos? distance_km)) distance_km 0)
     :ascent_m (whole ascent_m) :intensity "" :description "" :reason "" :goal "" :blocks []}))

(defn update-own!
  "Stores the form's fields `w` for own session `id`. A change of only its name, distance or ascent isn't a new time of
  change: the coach's plan already knows the session (`adapt/own-key`)."
  [ds id w]
  (let [before (first (db/query ds ["SELECT * FROM planned_workouts WHERE id = ?" id]))
        what   (juxt :date :slot :session_id :duration_min)
        same?  (= (what before) (what w))]
    (update-workout! ds id w)
    (when same?
      (jdbc/execute! ds ["UPDATE planned_workouts SET updated_at = ? WHERE id = ?" (:updated_at before) id]))))

;; ---------------------------------------------------------------------------
;; Proposals

(defn- parse [row & ks]
  (reduce (fn [r k] (update r k #(some-> % (json/read-str :key-fn keyword)))) row ks))

(defn create-proposal!
  "A week proposal (kind \"week\") or an adjustment of planned sessions up to
  `scope-end` (kind \"adjust\", with the signals that triggered it)."
  ([ds monday model] (create-proposal! ds monday model {}))
  ([ds monday model {:keys [kind scope-end signals delivery] :or {kind "week"}}]
   (:id (exec! ds
               ["INSERT INTO plan_proposals
                   (monday, status, model, kind, scope_end, signals, delivery, created_at, updated_at)
                 VALUES (?, 'running', ?, ?, ?, ?, ?, ?, ?) RETURNING id"
                monday model kind scope-end (some-> signals json/write-str) delivery (now) (now)]))))

(defn set-delivery!
  "\"batch\" (sent to the half-price batch), \"queued\" (waits for the previous
  week's batch result) or nil (instant)."
  [ds id delivery]
  (jdbc/execute! ds ["UPDATE plan_proposals SET delivery = ?, updated_at = ? WHERE id = ?" delivery (now) id]))

(defn fail-proposal! [ds id error]
  (jdbc/execute! ds ["UPDATE plan_proposals SET status = 'failed', error = ?, updated_at = ? WHERE id = ? AND status = 'running'"
                     error (now) id]))

(defn finish-proposal!
  "Stores the model's week and its sessions as pending items, and the model that answered: after a switch or a
  fallback it isn't the one the row was created with."
  [ds id {:keys [context response warnings usage]}]
  (jdbc/with-transaction [tx ds]
    ;; only a running proposal: one withdrawn meanwhile (season plan deleted) stays withdrawn
    (when (pos? (:next.jdbc/update-count
                 (jdbc/execute-one! tx
                                    ["UPDATE plan_proposals
                                        SET status = 'open', context = ?, response = ?, warnings = ?, usage = ?,
                                            model = coalesce(?, model), updated_at = ?
                                      WHERE id = ? AND status = 'running'"
                                     (json/write-str context) (json/write-str (dissoc response :workouts))
                                     (json/write-str warnings) (json/write-str usage) (:model usage) (now) id])))
    (doseq [[i w] (map-indexed vector (or (:changes response) (:workouts response)))]
      (jdbc/execute! tx (into ["INSERT INTO proposal_items
                                  (proposal_id, idx, date, slot, session_id, title, duration_min, distance_km,
                                   intensity, description, reason, goal, blocks, ascent_m, op, target_id)
                                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"]
                              (concat [id i] (map (encode-blocks w) workout-cols)
                                      [(or (:op w) "add") (when (pos? (or (:workout_id w) 0)) (:workout_id w))])))))))

(defn proposal [ds id]
  (when-let [p (first (db/query ds ["SELECT id, monday, status, model, kind, scope_end, signals, response, warnings,
                                            error, usage, delivery, created_at, updated_at
                                       FROM plan_proposals WHERE id = ?" id]))]
    (let [items   (db/query ds ["SELECT * FROM proposal_items WHERE proposal_id = ? ORDER BY date, slot, idx" id])
          targets (into {} (for [t (keep :target_id items)]
                             [t (first (db/query ds ["SELECT * FROM planned_workouts WHERE id = ?" t]))]))]
      (assoc (parse p :response :warnings :usage :signals)
             :items (mapv #(cond-> (parse-blocks (parse % :prev))
                             (:target_id %) (assoc :current (parse-blocks (targets (:target_id %)))))
                          items)))))

(defn withdraw-proposal!
  "Proposal `id` is overtaken: what is still undecided in it is turned down, what was accepted stays."
  [ds id]
  (jdbc/with-transaction [tx ds]
    (jdbc/execute! tx ["UPDATE proposal_items SET decision = 'rejected' WHERE decision = 'pending' AND proposal_id = ?" id])
    (jdbc/execute! tx ["UPDATE plan_proposals SET status = 'withdrawn', updated_at = ? WHERE id = ?" (now) id])))

(defn open-proposals
  "Proposals that are generating or still have undecided items."
  [ds]
  (db/query ds ["SELECT p.id, p.kind, p.monday, p.status, p.delivery, p.created_at FROM plan_proposals p
                 WHERE p.status = 'running'
                    OR (p.status = 'open' AND EXISTS (SELECT 1 FROM proposal_items i
                                                      WHERE i.proposal_id = p.id AND i.decision = 'pending'))
                 ORDER BY p.id DESC"]))

(defn latest-proposal [ds monday & [kind]]
  (some->> (db/query ds ["SELECT id FROM plan_proposals WHERE monday = ? AND kind = ? ORDER BY id DESC LIMIT 1"
                         monday (or kind "week")])
           first :id (proposal ds)))

(defn- workout-row [tx id]
  (first (db/query tx ["SELECT * FROM planned_workouts WHERE id = ?" id])))

(defn- undo-item!
  "Reverts an accepted item: an added workout is deleted, a changed or
  removed one gets its previous values back."
  [tx {:keys [op workout_id target_id prev]}]
  (case op
    "add" (when workout_id (delete-workout! tx workout_id))
    (when (and target_id prev)
      (update-workout! tx target_id (select-keys (json/read-str prev :key-fn keyword)
                                                 (conj workout-cols :status))))))

(defn decide-item!
  "Accepts (optionally with edits) or rejects one proposed item.
  op add: creates a planned workout. op change: updates the target workout.
  op remove: cancels the target workout. Previous values are kept so a
  later reject undoes the change."
  [ds proposal-id idx decision edits]
  (jdbc/with-transaction [tx ds]
    (let [item (first (db/query tx ["SELECT * FROM proposal_items WHERE proposal_id = ? AND idx = ?" proposal-id idx]))
          op   (:op item)]
      (when-not item (throw (ex-info "No such proposal item" {:proposal proposal-id :idx idx})))
      (when (#{"accepted" "edited"} (:decision item)) (undo-item! tx item))
      (if (= decision "accepted")
        (let [w   (merge item (select-keys edits workout-cols))
              cur (some->> (:target_id item) (workout-row tx))]
          (when (and (#{"change" "remove"} op) (nil? cur))
            (throw (ex-info (i18n/t "The session to change no longer exists") {:target (:target_id item)})))
          (let [wid (case op
                      "add"    (add-workout! tx w proposal-id)
                      "change" (do (update-workout! tx (:target_id item) (select-keys w workout-cols)) nil)
                      "remove" (do (update-workout! tx (:target_id item) {:status "cancelled"}) nil))]
            (jdbc/execute! tx ["UPDATE proposal_items SET decision = ?, workout_id = ?, prev = ?
                                WHERE proposal_id = ? AND idx = ?"
                               (if (seq edits) "edited" "accepted") wid
                               (some-> cur (select-keys (conj workout-cols :status)) json/write-str)
                               proposal-id idx])))
        (jdbc/execute! tx ["UPDATE proposal_items SET decision = 'rejected', workout_id = NULL
                            WHERE proposal_id = ? AND idx = ?" proposal-id idx])))))

(defn accept-all!
  "Accepts every pending item. With `replace?`, planned (not done or skipped)
  workouts already in that week that didn't come from this proposal are removed, except the athlete's own.
  `replace?` is ignored for adjustments: their items change or remove the
  planned sessions themselves, so clearing the week first would lose them.
  `days`: {idx date} of the stretching routines moved on the page."
  [ds proposal-id replace? & [days]]
  (let [{:keys [monday items kind]} (proposal ds proposal-id)]
    (when (and replace? (not= "adjust" kind))
      (jdbc/execute! ds ["DELETE FROM planned_workouts WHERE date BETWEEN ? AND ? AND status = 'planned'
                          AND session_id NOT LIKE 'OWN!_%' ESCAPE '!'
                          AND (proposal_id IS NULL OR proposal_id <> ?)"
                         monday (season/add-days monday 6) proposal-id]))
    (doseq [i items :when (= "pending" (:decision i))]
      (decide-item! ds proposal-id (:idx i) "accepted"
                    (when-let [day (and (stretching/stretch? i) (get days (keyword (str (:idx i)))))] {:date day})))
    (jdbc/execute! ds ["UPDATE plan_proposals SET status = 'closed', updated_at = ? WHERE id = ?" (now) proposal-id])))

;; ---------------------------------------------------------------------------
;; Season plans (the long-term plan to race day, or a block of weeks without one; coach.season-plan drafts them)
;;
;; The race_date column is NOT NULL: a plan without a race day stores "", read as nil.
;; status: running -> ready (the current plan, at most one) or failed.
;; A ready plan replaced by a redraft, deleted or swapped out by a restore
;; becomes archived: a backup. The newest `keep-season-backups` are kept.

(def keep-season-backups 3)

(def ^:private season-cols
  "id, nullif(race_date, '') AS race_date, start_monday, status, model, response, warnings, error, usage,
   created_at, updated_at, archived_at, archived_reason, delivery")

(defn create-season-plan! [ds race-date start-monday model & [delivery]]
  (:id (exec! ds ["INSERT INTO season_plans (race_date, start_monday, status, model, delivery, created_at, updated_at)
                   VALUES (?, ?, 'running', ?, ?, ?, ?) RETURNING id"
                  (or race-date "") start-monday model delivery (now) (now)])))

(defn fail-season-plan! [ds id error]
  (jdbc/execute! ds ["UPDATE season_plans SET status = 'failed', error = ?, updated_at = ? WHERE id = ?"
                     error (now) id]))

(defn- archive-current!
  "Turns the current plan into a backup and drops the oldest backups."
  [tx reason]
  (jdbc/execute! tx ["UPDATE season_plans SET status = 'archived', archived_at = ?, archived_reason = ?
                      WHERE status = 'ready'" (now) reason])
  (jdbc/execute! tx ["DELETE FROM season_plans WHERE status = 'archived' AND id NOT IN
                        (SELECT id FROM season_plans WHERE status = 'archived'
                         ORDER BY archived_at DESC, id DESC LIMIT ?)" keep-season-backups]))

(defn finish-season-plan!
  "Stores a finished draft as the current plan, with the model that answered; the previous one becomes a backup."
  [ds id {:keys [context response warnings usage]}]
  (jdbc/with-transaction [tx ds]
    (archive-current! tx "redraft")
    (jdbc/execute! tx ["UPDATE season_plans SET status = 'ready', context = ?, response = ?, warnings = ?,
                          usage = ?, model = coalesce(?, model), updated_at = ? WHERE id = ?"
                       (json/write-str context) (json/write-str response) (json/write-str warnings)
                       (json/write-str usage) (:model usage) (now) id])))

(defn latest-season-plan
  "The newest season plan, or the newest with `status` (\"ready\" is the current plan)."
  ([ds] (latest-season-plan ds nil))
  ([ds status]
   (some-> (first (db/query ds (cond-> [(str "SELECT " season-cols " FROM season_plans"
                                              (when status " WHERE status = ?") " ORDER BY id DESC LIMIT 1")]
                                 status (conj status))))
           (parse :response :warnings :usage))))

(defn season-backups
  "Backups, newest first, without their full week list."
  [ds]
  (mapv (fn [p] (let [weeks (get-in p [:response :weeks])]
                  (-> (dissoc p :response :warnings :usage :error)
                      (assoc :weeks (count weeks)
                             :peak_tss
                             (some->> (seq (remove #(= "Race week" (:phase %)) weeks)) (map :tss) (apply max))))))
        (map #(parse % :response)
             (db/query ds [(str "SELECT " season-cols " FROM season_plans WHERE status = 'archived'
                                 ORDER BY archived_at DESC, id DESC")]))))

(defn delete-season-plan!
  "Removes the current plan; it is kept as a backup."
  [ds]
  (when-not (latest-season-plan ds "ready")
    (throw (ex-info (i18n/t "There is no season plan to delete.") {})))
  (jdbc/with-transaction [tx ds] (archive-current! tx "delete")))

(defn restore-season-plan!
  "Makes backup `id` the current plan; the current one becomes a backup."
  [ds id]
  (when-not (seq (db/query ds ["SELECT 1 FROM season_plans WHERE id = ? AND status = 'archived'" id]))
    (throw (ex-info "Unknown season plan backup" {:id id})))
  (jdbc/with-transaction [tx ds]
    ;; take the backup out first so pruning can't drop it
    (jdbc/execute! tx ["UPDATE season_plans SET status = 'restoring' WHERE id = ?" id])
    (archive-current! tx "restore")
    (jdbc/execute! tx ["UPDATE season_plans SET status = 'ready', archived_at = NULL, archived_reason = NULL,
                          updated_at = ? WHERE id = ?" (now) id])))

(defn clear-upcoming!
  "What goes with the season plan when it is deleted: planned sessions and
  stretching routines from `today` on that aren't done are cancelled, and week proposals still running
  or awaiting review are withdrawn. Done, skipped and past sessions stay, and the athlete's own.
  Returns the number of sessions cancelled."
  [ds today]
  (let [planned  #(filter (comp #{"planned"} :status) %)
        ids      (map :id (remove rules/own? (planned (workouts ds today "9999-12-31"))))
        routines (map :id (planned (stretches ds today "9999-12-31")))]
    (jdbc/with-transaction [tx ds]
      (doseq [id (concat ids routines)]
        (jdbc/execute! tx ["UPDATE planned_workouts SET status = 'cancelled', updated_at = ? WHERE id = ?" (now) id]))
      (jdbc/execute! tx ["UPDATE proposal_items SET decision = 'rejected' WHERE decision = 'pending' AND proposal_id IN
                            (SELECT id FROM plan_proposals WHERE status IN ('running', 'open'))"])
      (jdbc/execute! tx
                     ["UPDATE plan_proposals SET status = 'withdrawn', updated_at = ? WHERE status IN ('running', 'open')"
                      (now)]))
    (count ids)))

(defn season-target
  "The current season plan's entry for the week of `monday`, if there is one."
  [ds monday]
  (some #(when (= monday (:monday %)) %) (get-in (latest-season-plan ds "ready") [:response :weeks])))
