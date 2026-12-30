(ns coach.strength-data
  "The DB glue of coach.strength: the athlete's strength program, the open proposal for it, and the logs.
  What to do next time is worked out from the logs on reading; the program stores only what the athlete accepted or set
  by hand. Nothing here changes the week plan, except that a logged session ticks off the planned one of its day."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.analysis :as analysis]
            [coach.athlete :as athlete]
            [coach.db :as db]
            [coach.exercise-texts :as texts]
            [coach.i18n :refer [t]]
            [coach.plan :as plan]
            [coach.plan-rules :as rules]
            [coach.season :as season]
            [coach.sport :as sport]
            [coach.strength :as strength]
            [coach.strength-sports :as sports]
            [next.jdbc :as jdbc])
  (:import (java.time Instant LocalDate ZoneId)))

(defn- now [] (str (Instant/now)))

(defn- in-line!
  "First in a transaction that reads before it writes. SQLite refuses such a one at once when another has written
  meanwhile; beginning with a write, it waits its turn."
  [tx]
  (jdbc/execute! tx ["DELETE FROM strength_logs WHERE 0"]))

(defn- fail! [msg] (throw (ex-info msg {})))

(defn- iso? [s] (and (string? s) (try (LocalDate/parse s) (catch Exception _ nil))))

(defn- gone! [] (fail! (t "That program is no longer there. Reload the page.")))

;; ---------------------------------------------------------------------------
;; Programs

(defn- parsed [row] (some-> row (update :sessions #(some-> % (json/read-str :key-fn keyword)))))

(defn- row-with [ds where & args]
  (parsed (first (db/query ds (into [(str "SELECT * FROM strength_programs WHERE " where " ORDER BY id DESC LIMIT 1")]
                                    args)))))

(defn program [ds id] (row-with ds "id = ?" id))
(defn active [ds] (row-with ds "status = 'active'"))
(defn proposal "The one open proposal: being written, ready or failed." [ds]
  (row-with ds "status IN ('writing', 'proposed', 'failed')"))

(defn goal
  "What a program started today leads to: {:date :name}, both nil without a dated goal ahead."
  [today]
  (let [{:keys [name date]} (athlete/race)]
    (if (and date (pos? (compare date today))) {:date date :name name} {:date nil :name nil})))

(defn- fit
  "The weeks of a program from the Monday `start` to `goal`, as columns."
  [start {:keys [date name]}]
  {:start_monday start :goal_date date :goal_name name
   :weeks (if date
            (min strength/max-weeks (inc (quot (season/days-between start (season/monday date)) 7)))
            strength/block-weeks)})

(defn- set-columns! [ds id m]
  (jdbc/execute! ds (into [(str "UPDATE strength_programs SET " (str/join ", " (map #(str (name %) " = ?") (keys m)))
                                ", updated_at = ? WHERE id = ?")]
                          (concat (vals m) [(now) id]))))

(defn- close-proposals! [ds]
  (jdbc/execute! ds ["UPDATE strength_programs SET status = 'dismissed', updated_at = ?
                      WHERE status IN ('writing', 'proposed', 'failed')" (now)]))

(defn add-proposal!
  "Opens a proposal in place of an open one. `row`: :status, :equipment, and :change_of, :sessions, :note as known.
  Returns its id."
  [ds {:keys [status change_of equipment sessions note]}]
  (when-not (strength/equipment-ids equipment) (fail! (t "Choose your equipment.")))
  (jdbc/with-transaction [tx ds]
    (close-proposals! tx)
    (:id (first (db/query tx ["INSERT INTO strength_programs (status, change_of, equipment, sessions, note, created_at,
                                 updated_at) VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id"
                              status change_of equipment (some-> sessions json/write-str) note (now) (now)])))))

(defn finish-proposal!
  "Stores Claude's answer for the proposal `id`, unless it was withdrawn or given up meanwhile."
  [ds id {:keys [sessions reply model equipment]}]
  (jdbc/execute! ds ["UPDATE strength_programs SET status = 'proposed', sessions = ?, reply = ?, model = ?,
                        equipment = coalesce(?, equipment), error = NULL, updated_at = ?
                      WHERE id = ? AND status = 'writing'"
                     (json/write-str sessions) reply model equipment (now) id]))

(defn fail-proposal! [ds id msg]
  (jdbc/execute! ds ["UPDATE strength_programs SET status = 'failed', error = ?, updated_at = ?
                      WHERE id = ? AND status = 'writing'" msg (now) id]))

(defn suggest!
  "Opens the app's own suggestion for the athlete's sport as a proposal, which the athlete can edit: no request to
  Claude."
  [ds equipment]
  (add-proposal! ds {:status "proposed" :equipment equipment
                     :sessions (when (strength/equipment-ids equipment)
                                 (sports/suggestion (athlete/sport) equipment))}))

(defn- entry
  "A program entry from the page, only with what belongs into one."
  [{:keys [exercise name sets reps kg why pin set_at]}]
  (cond-> {:exercise exercise :sets sets :reps reps :kg (when (and (number? kg) (pos? kg)) kg)}
    (= "own" exercise)              (assoc :name (some-> name str str/trim))
    (and (string? why) (seq why))   (assoc :why (subs why 0 (min 200 (count why))))
    pin                             (assoc :pin true)
    (string? set_at)                (assoc :set_at set_at)))

(defn- set-by-hand
  "`sessions` from the page, where an entry the athlete gave other repetitions or another weight is marked :changed: it
  counts from now on, also for the same exercise in the other session."
  [sessions]
  (let [changed (filter :changed (mapcat sessions strength/letters))
        at      (now)]
    (into {} (for [letter strength/letters]
               [letter (mapv (fn [e]
                               (let [c (if (:changed e) e (some #(when (strength/same-exercise? e %) %) changed))]
                                 (entry (cond-> e c (assoc :reps (:reps c) :kg (:kg c) :set_at at)))))
                             (get sessions letter))]))))

(def stuck-after-min "A proposal being written for longer was cut off: the app stopped meanwhile." 15)

(defn- stuck? [{:keys [status updated_at]}]
  (and (= "writing" status)
       (neg? (compare updated_at (str (.minusSeconds (Instant/now) (* 60 stuck-after-min)))))))

(defn- open-change? "Whether Claude's change of the program `id` is being written or waits for the yes." [ds id]
  (let [{:keys [status change_of] :as p} (proposal ds)]
    (and (= id change_of) (#{"writing" "proposed"} status) (not (stuck? p)))))

(defn save-sessions!
  "The athlete's own changes to the active program or the open proposal `id`."
  [ds id {:keys [sessions equipment]}]
  (let [{:keys [status] :as p} (program ds id)]
    (when-not (#{"active" "proposed"} status) (gone!))
    ;; accepting it would throw the edit away
    (when (open-change? ds id) (fail! (t "Decide on Claude's suggestion first.")))
    (when-not (and (map? sessions) (every? #(and (sequential? %) (every? map? %)) (vals sessions)))
      (fail! (t "The program could not be read.")))
    (when-not (or (nil? equipment) (strength/equipment-ids equipment)) (fail! (t "Choose your equipment.")))
    (let [sessions (set-by-hand sessions)]
      (some-> (strength/error sessions) fail!)
      (set-columns! ds id {:sessions (json/write-str sessions) :equipment (or equipment (:equipment p))}))))

(defn accept!
  "Makes the proposal `id` the program. A change of the active program keeps its weeks and whatever is always in now; a
  new one starts this week and takes the old one's place."
  [ds id today]
  (jdbc/with-transaction [tx ds]
    (in-line! tx)
    (let [{:keys [status change_of sessions equipment]} (program tx id)
          current (active tx)]
      (when-not (= "proposed" status) (gone!))
      (if (and current (= change_of (:id current)))
        (do (set-columns! tx change_of {:sessions (json/write-str (strength/with-pinned (:sessions current) sessions
                                                                                              equipment))
                                        :equipment equipment})
            (set-columns! tx id {:status "accepted"}))
        (do (when current (set-columns! tx (:id current) {:status "ended"}))
            (set-columns! tx id (assoc (fit (season/monday today) (goal today))
                                         ;; a program begins when it is accepted
                                         :status "active" :created_at (now))))))))

(defn drop!
  "Turns the proposal `id` down, or ends the program `id`. The logs stay."
  [ds id]
  (case (:status (program ds id))
    "active" (set-columns! ds id {:status "ended"})
    ("writing" "proposed" "failed") (set-columns! ds id {:status "dismissed"})
    (gone!)))

(defn- week-of "The week of the program `day` is in, from 1." [{:keys [start_monday]} day]
  (inc (quot (season/days-between start_monday (season/monday day)) 7)))

(defn- new-weeks
  "The weeks the active program `p` would get for today's goal, nil when they are those it has. One that is over starts
  again; so does one whose goal has passed once there is a new goal, and one that the new weeks would end at once."
  [p today]
  (let [g       (goal today)
        over?   (> (week-of p today) (:weeks p))
        passed? (and (:goal_date p) (not (neg? (compare today (:goal_date p)))))
        kept    (fit (:start_monday p) g)]
    (cond
      (or over? (and passed? (:date g)))                   (assoc (fit (season/monday today) g) :over true)
      ;; the days between the goal and the end of its week
      (or passed? (= (:date g) (:goal_date p)))            nil
      (> (week-of p today) (:weeks kept))                  (assoc (fit (season/monday today) g) :over false)
      :else                                                (assoc kept :over false))))

(defn refit!
  "Fits the active program `id` to today's goal, on the athlete's word."
  [ds id today]
  (let [p (active ds)]
    (when-not (= id (:id p)) (gone!))
    (when-let [w (new-weeks p today)] (set-columns! ds id (dissoc w :over)))))

;; ---------------------------------------------------------------------------
;; Logs

(defn- log-row [row] (update row :exercises #(json/read-str % :key-fn keyword)))

(defn logs
  "All logs, the newest first, each with the instant from which it counts (:at): the end of its day, or earlier when it
  was written on the day itself."
  [ds]
  (for [{:keys [date created_at] :as l}
        (map log-row (db/query ds ["SELECT * FROM strength_logs ORDER BY date DESC, created_at DESC, id"]))
        :let [end (str (.toInstant (.atStartOfDay (LocalDate/parse (season/add-days date 1)) (ZoneId/systemDefault))))]]
    (assoc l :at (if (neg? (compare created_at end)) created_at end))))

(defn- of-exercise
  "The parts of `logs` about the exercise of `e`, as `strength/target` reads them."
  [logs e]
  (for [l logs, x (:exercises l) :when (strength/same-exercise? e x)]
    (assoc (select-keys x [:plan :sets]) :at (:at l) :date (:date l))))

(def ^:private most {:exercises 20 :sets 20})

(defn- log-exercise [{:keys [exercise name plan sets] :as x}]
  (let [number  (fn [v lo hi] (when (and (number? v) (<= lo v hi)) v))
        whole   (fn [v lo hi] (some-> (number v lo hi) (#(when (== % (long %)) (long %)))))
        {:keys [seconds kg]} strength/limits
        set-row (fn [{:keys [left] :as s}]
                  {:reps (or (whole (:reps s) 0 (* 2 seconds)) (fail! (t "Enter the repetitions as a number.")))
                   :kg   (when-let [v (:kg s)] (or (number v 0 kg) (fail! (t "Enter a weight up to {0} kg." kg))))
                   :left (whole left 0 10)})]
    (when-not (and (strength/exercise x) (or (not (strength/own? x)) (not (str/blank? name)))
                   (sequential? sets) (<= (count sets) (:sets most)))
      (fail! (t "This exercise isn't in the list.")))
    (cond-> {:exercise exercise
             :plan {:sets (or (whole (:sets plan) 0 (:sets most)) 0) :reps (or (whole (:reps plan) 0 seconds) 0)
                    :kg (number (:kg plan) 0 kg)}
             :sets (filterv (comp pos? :reps) (map set-row sets))}
      (= "own" exercise) (assoc :name (str/trim (subs name 0 (min (count name) (:name strength/limits))))))))

(defn- gym-session? [w] (and (= :strength (rules/kind w)) (not (rules/own? w))))

(defn- tick-off!
  "Marks the planned gym session of `date` as done, when there is one without a recording. Returns its id."
  [ds date]
  (when-let [{:keys [id]} (some #(when (and (gym-session? %) (#{"planned" "missed"} (:status %))) %)
                                (plan/workouts ds date date))]
    (plan/update-workout! ds id {:status "done"})
    id))

(defn- untick! [ds workout-id]
  (when workout-id
    (jdbc/execute! ds ["UPDATE planned_workouts SET status = 'planned', updated_at = ? WHERE id = ? AND status = 'done'"
                       (now) workout-id])))

(defn save-log!
  "Stores what was done, under the id the phone made: sent again, it is the same log. Returns it."
  [ds id {:keys [date session exercises program_id]} today]
  (when-not (re-matches #"[A-Za-z0-9-]{8,64}" (str id)) (fail! (t "The log could not be read.")))
  ;; a phone may be a day ahead of the server
  (when-not (and (iso? date) (<= (compare date (season/add-days today 1)) 0))
    (fail! (t "Choose a day that has begun.")))
  (when-not (and (sequential? exercises) (every? map? exercises) (<= (count exercises) (:exercises most)))
    (fail! (t "The log could not be read.")))
  (let [exercises (filterv (comp seq :sets) (map log-exercise exercises))]
    (when (empty? exercises) (fail! (t "Write down at least one set.")))
    (jdbc/with-transaction [tx ds]
      (in-line! tx)
      (let [was        (first (db/query tx ["SELECT date, program_id, workout_id FROM strength_logs WHERE id = ?" id]))
            same-day?  (= date (:date was))
            _          (when (and was (not same-day?)) (untick! tx (:workout_id was)))
            workout-id (if same-day? (:workout_id was) (tick-off! tx date))
            ;; a log that waited for a connection belongs to the program it was begun with
            program-id (cond was                                              (:program_id was)
                             (and (int? program_id) (program tx program_id)) program_id
                             :else                                            (:id (active tx)))]
        (jdbc/execute! tx ["INSERT INTO strength_logs (id, date, program_id, session, workout_id, exercises, created_at,
                              updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                            ON CONFLICT(id) DO UPDATE SET date = excluded.date, workout_id = excluded.workout_id,
                              exercises = excluded.exercises, updated_at = excluded.updated_at"
                           id date program-id (some #{"A" "B"} [session]) workout-id (json/write-str exercises)
                           (now) (now)])))
    {:id id}))

(defn delete-log! [ds id]
  (jdbc/with-transaction [tx ds]
    (in-line! tx)
    (untick! tx (:workout_id (first (db/query tx ["SELECT workout_id FROM strength_logs WHERE id = ?" id]))))
    (jdbc/execute! tx ["DELETE FROM strength_logs WHERE id = ?" id])))

;; ---------------------------------------------------------------------------
;; A log and the recording of the watch are one session

(defn- strength-activity? [a] (= :strength (sport/session-kind (:sport a))))

(defn logs-of-activities
  "Activity id -> its log, for those of `activities` that have one: the first log of a day goes with the first strength
  activity of that day, and so on."
  [ds activities]
  (let [days (distinct (map :date (filter strength-activity? activities)))]
    (when (seq days)
      (let [in      (str "(" (str/join "," (repeat (count days) "?")) ")")
            all     (db/query ds (into [(str "SELECT id, date, sport FROM activities WHERE date IN " in
                                             " ORDER BY start_time_local, id")] days))
            logged  (str "SELECT * FROM strength_logs WHERE date IN " in " ORDER BY created_at, id")
            by-day  (group-by :date (filter strength-activity? all))
            written (group-by :date (map log-row (db/query ds (into [logged] days))))
            wanted  (set (map :id activities))]
        (into {} (for [day days
                       [a l] (map vector (by-day day) (written day))
                       :when (wanted (:id a))]
                   [(:id a) l]))))))

(defn shown-name "An exercise's name in English, for Claude." [e]
  (or (:name e) (:name (texts/texts (:exercise e)))))

(defn- summary
  "A log in the shape of `garmin-mcp/exercise-summary`, with the sets one by one."
  [log]
  (vec (for [{:keys [sets] :as x} (:exercises log)
             :let [kgs (keep :kg sets)]]
         {:exercise (shown-name x) :sets (count sets) :reps (reduce + (map :reps sets))
          :max_kg (when (seq kgs) (apply max kgs))
          :each_set (str/join ", " (for [{:keys [reps kg left]} sets]
                                     (str reps (when (:timed (strength/exercise x)) " s") (when kg (str " × " kg " kg"))
                                          (when left (str " (" left " left)")))))})))

(defn exercises
  "The exercises of strength `activities`, as `analysis/exercises`: what the athlete wrote down, else what the watch
  recorded."
  [ds activities]
  (merge (analysis/exercises ds (map :id activities))
         (update-vals (logs-of-activities ds activities) summary)))

;; ---------------------------------------------------------------------------
;; The program on a day

(defn- on-day
  "Where the program `p` stands on `day`: {:week :phase :phases :per_week :equipment :reps :days-left}."
  [{:keys [weeks goal_date equipment] :as p} day]
  (let [phases (strength/phases weeks (nil? goal_date))
        week   (max 1 (week-of p day))
        phase  (strength/phase-of phases week)]
    {:week week :phases phases :phase (:id phase) :per_week (strength/per-week weeks phase)
     :equipment equipment
     :reps (strength/reps-in equipment phases week)
     :days-left (when goal_date (season/days-between day goal_date))}))

(defn- session-on
  "The entries of a session with their :target on that day, the last log of each (:last), and :rest where the goal is
  too near for it."
  [entries {:keys [equipment reps phase days-left away]} logs]
  (vec (for [e entries :let [ls (of-exercise logs e)]]
         (cond-> (assoc e :target (strength/target e {:equipment equipment :reps reps :keep? (= :keep phase) :logs ls
                                                       :away away}))
           (seq ls) (assoc :last (first ls))
           (strength/rests? e equipment days-left) (assoc :rest true)))))

(def ^:private other {:A :B :B :A})

(defn- legs? "Whether a session has heavy leg work, so that the week plan has it as \"Gym: lower body\"." [entries equipment]
  (boolean (some #(strength/rests? % equipment 0) entries)))

(defn- in-turn
  "`workouts`, planned gym sessions, as [workout letter], beginning with `letter`. Where only one session of the program
  loads the legs, one planned for the upper body is the other: heavy legs there could be too close to a hard day."
  [{:keys [sessions equipment]} letter workouts]
  (let [[light :as lights] (remove #(legs? (% sessions) equipment) strength/letters)]
    (loop [[w & more] workouts, letter letter, out []]
      (if w
        (let [l (if (and (= 1 (count lights)) (= "GYM_UPPER" (:session_id w))) light letter)]
          (recur more (other l) (conj out [w l])))
        out))))

(defn- next-letter
  "The session after the last one done with this program: logged, or since then only recorded by the watch, which ticks
  off the planned one."
  [ds {:keys [id created_at] :as p} logs today]
  (let [mine     (filter #(= id (:program_id %)) logs)
        letter   (case (some :session mine) "A" :B :A)
        since    (if (seq mine)
                   (season/add-days (:date (first mine)) 1)
                   (str (LocalDate/ofInstant (Instant/parse created_at) (ZoneId/systemDefault))))
        ;; on the day it was accepted, only a session ticked off afterwards is one of this program
        ours?    #(or (seq mine) (pos? (compare (:updated_at %) created_at)))
        recorded (when-not (pos? (compare since today))
                   (->> (plan/workouts ds since today)
                        (filter #(and (gym-session? %) (= "done" (:status %)) (ours? %)))
                        (remove (comp (set (keep :workout_id logs)) :id))))]
    (if-let [[_ l] (peek (in-turn p letter recorded))] (other l) letter)))

(defn planned-letters
  "Workout id -> \"A\" or \"B\" for the gym sessions still planned from today on, in turn; those of a program."
  [ds today]
  (if-let [p (active ds)]
    (->> (plan/workouts ds today (season/add-days today 27))
         (filter #(and (gym-session? %) (= "planned" (:status %))))
         (in-turn p (next-letter ds p (logs ds) today))
         (into {} (map (fn [[w l]] [(:id w) (name l)]))))
    {}))

(defn with-letters
  "`workouts` with the program's :strength_session on each planned gym session."
  [ds workouts today]
  (if (some gym-session? workouts)
    (let [letters (planned-letters ds today)]
      (map #(if-let [l (letters (:id %))] (assoc % :strength_session l) %) workouts))
    workouts))

(defn- progress
  "Per exercise ever logged, those of the program first: {:exercise :name :points [{:date :kg :reps}]}, the oldest point
  first; :kg nil for one without weight."
  [p logs]
  (let [all (reduce (fn [out e] (if (some #(strength/same-exercise? e %) out) out (conj out e))) []
                    (concat (mapcat #(get-in p [:sessions %]) strength/letters) (mapcat :exercises logs)))]
    (vec (for [e all :let [ls (reverse (of-exercise logs e))] :when (seq ls)]
           (assoc (select-keys e [:exercise :name])
                  :points (vec (for [{:keys [date] :as l} ls :let [kg (strength/best-kg l)]]
                                 {:date date :kg (when (pos? kg) kg) :reps (apply max (map :reps (:sets l)))})))))))

(defn- shown-proposal
  [{:keys [status change_of sessions equipment] :as p} current today]
  (let [change? (and current (= change_of (:id current)))
        weeks   (if change? current (assoc (fit (season/monday today) (goal today)) :equipment equipment))]
    (cond-> (merge (select-keys p [:id :equipment :sessions :note :reply :error])
                   (select-keys weeks [:start_monday :weeks :goal_date :goal_name])
                   {:status status :change (boolean change?) :phases (:phases (on-day weeks today))})
      sessions (assoc :warnings (strength/warnings sessions equipment))
      (stuck? p) (assoc :status "failed" :error (t "It took too long. Try again.")))))

(defn- last-training "The day of the last strength session up to `until`, written down or only recorded by the watch."
  [ds logs until]
  (->> (db/query ds ["SELECT date, sport FROM activities WHERE date <= ? AND sport LIKE '%strength%'" until])
       (filter strength-activity?)
       (concat (filter #(<= (compare (:date %) until) 0) logs))
       (map :date) sort last))

(defn- sessions-on
  "Both sessions of `p` as they are on `date`, from `logs` and from what was trained up to `until`."
  [ds p date logs until]
  (let [day (assoc (on-day p date) :away (some-> (last-training ds logs until) (season/days-between date)))]
    (into {} (for [l strength/letters] [l (session-on (get-in p [:sessions l]) day logs)]))))

(defn day-sessions
  "What the program asked for on `date`, for a log written down later: {:A :B}, from the logs before that day."
  [ds date]
  (when-not (iso? date) (fail! (t "Choose a day that has begun.")))
  (if-let [p (active ds)]
    (sessions-on ds p date (filter #(neg? (compare (:date %) date)) (logs ds)) (season/add-days date -1))
    (gone!)))

(def ^:private kept-logs "As many of an exercise as the next weight looks at, and one more." 3)

(defn- earlier
  "The newest logs of each exercise of the list, however long ago, for one swapped in today: [{:exercise :logs}]."
  [logs]
  (vec (for [id (keys strength/exercises)
             :let [ls (take kept-logs (of-exercise logs {:exercise id}))] :when (seq ls)]
         {:exercise id :logs (vec ls)})))

(defn- recorded-days "The days from `from` to `to` with strength training recorded by the watch, planned or not." [ds from to]
  (->> (db/query ds ["SELECT date, sport FROM activities WHERE date BETWEEN ? AND ? ORDER BY date" from to])
       (filter strength-activity?) (map :date) distinct vec))

(defn overview
  "What the Strength page shows."
  [ds today]
  (let [p      (active ds)
        open   (proposal ds)
        logs   (logs ds)
        shown  (when open (shown-proposal open p today))
        base   {:sport (name (athlete/sport)) :goal (goal today) :proposal shown
                :logs (vec (take 30 (map #(dissoc % :at) logs)))
                :earlier (earlier logs)
                :recorded (recorded-days ds (season/monday today) today)
                :progress (progress p logs)}]
    (cond-> base
      p (merge (let [day      (on-day p today)
                     letters  (planned-letters ds today)
                     planned  (->> (plan/workouts ds today (season/add-days today 13))
                                   (filter #(letters (:id %)))
                                   (mapv #(assoc (select-keys % [:id :date :slot]) :session (letters (:id %)))))]
                 {:program (merge (select-keys p [:id :equipment :sessions :start_monday :weeks :goal_date :goal_name])
                                  (select-keys day [:week :phase :phases :per_week :reps])
                                  {:warnings (strength/warnings (:sessions p) (:equipment p))
                                   :new_weeks (when-let [w (new-weeks p today)]
                                                (assoc w :phases (strength/phases (:weeks w) (nil? (:goal_date w)))))})
                  :next (or (some-> (first planned) :session keyword) (next-letter ds p logs today))
                  :planned planned
                  :today (sessions-on ds p today logs today)}))
      ;; the page asks again while this says so
      (= "writing" (:status shown)) (assoc :status "running"))))

;; ---------------------------------------------------------------------------
;; What the week planner gets

(defn unrecorded
  "The logs from `from` on that go with none of `activities`, which the planner and Claude get from the watch."
  [ds activities from]
  (let [paired (set (map :id (vals (logs-of-activities ds activities))))]
    (vec (for [l (logs ds) :when (and (not (paired (:id l))) (<= (compare from (:date l)) 0))]
           {:date (:date l) :exercises (summary l)}))))

(defn planner-context
  "The accepted program as the week of `monday` needs it, nil without one."
  [ds monday today]
  (when-let [{:keys [sessions goal_date equipment] :as p} (active ds)]
    (let [{:keys [week weeks phase per_week]} (assoc (on-day p monday) :weeks (:weeks p))
          logs   (logs ds)
          from   (season/add-days today -14)
          alone  (unrecorded ds (analysis/activities ds {:from from :to today}) from)]
      (cond-> {:week week :weeks weeks :phase phase :sessions_this_week per_week
               :next_session (next-letter ds p logs today)
               :sessions (into {} (for [l strength/letters :let [es (l sessions)]]
                                    [l {:exercises (mapv shown-name es) :minutes (strength/minutes es)
                                        :plan_as (cond (= :keep phase) "GYM_MAINT"
                                                       (legs? es equipment) "GYM_LOWER"
                                                       :else "GYM_UPPER")}]))}
        goal_date (assoc :no_heavy_legs_from (season/add-days goal_date (- strength/leg-rest-days)))
        (seq alone) (assoc :logged_without_recording alone)))))
