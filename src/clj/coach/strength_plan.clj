(ns coach.strength-plan
  "Claude's proposal for a strength program (coach.strength-data), and the change of one that the athlete asks for in
  words. Claude chooses exercises and sets; how repetitions and weight go on is the fixed rule in coach.strength.
  Nothing counts before the athlete accepts it."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.analysis :as analysis]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.exercise-texts :as texts]
            [coach.i18n :refer [t]]
            [coach.season :as season]
            [coach.strength :as strength]
            [coach.strength-data :as data]
            [coach.strength-sports :as sports])
  (:import (java.time Instant)))

(def system-intro
  "You are the athlete's strength coach. You build one fixed strength program for an endurance athlete, or change it as
they ask. The program is two sessions, A and B, that stay the same until the goal: only repetitions and weight change,
by a rule in the app. `phases` are the weeks of the program: learn, heavy1, heavy2, keep (once a week, two sets).

Choosing exercises:
- Start from `suggested`, the exercises for this sport, and change them where athlete.md, the goal, the equipment, the
  strength sessions so far, pain or the athlete's words give a reason. `research` says how sure the choice is.
- 4 to 6 exercises a session, about 30 to 50 minutes (3 minutes for each set with weight, under 2 for others). Over
  both sessions: one that bends the knees under load (squat, single leg), one hinge, calves for runners, triathletes and
  mountain athletes, a pull, the trunk.
- Only ids from `exercises` whose `with` has the chosen equipment. `own` with a `name` only for an exercise the athlete
  already has as their own or names in `athlete_words`.
- Exercises with `always_in` stay in their session, unchanged.
- Pain or an injury: leave out what loads the spot, take an exercise of the same `move` that spares it, and say in the
  reply to have it looked at if it lasts longer than about a week. No diagnosis.
- A change: do what `athlete_words` ask and leave the rest of `program` as it is, with the same order and values.
- What the athlete wants counts more than your preference; where it works against the goal, do it and say so.

Numbers:
- `reps`: seconds for exercises with `seconds`, per side with `per_side`. For exercises with `heavy` write 10, as the
  app sets them by phase; but with the equipment `none` they grow like the others. For those, a change repeats the
  repetitions in `program`.
- `kg`: of one dumbbell with `each_dumbbell`, else the total. Only from what the athlete has lifted; otherwise 0, and
  the athlete finds the weight in the first session. Never estimate it from body weight or sex. In a change, repeat the
  weight in `program`.
- `equipment`: the given one, unless `athlete_words` say they train with something else.

Texts, to the athlete (\"you\"), in plain words:
- `why`: under 10 words for each exercise, what it does for their sport or goal.
- `reply`: at most 4 short sentences: what you chose or changed and why, and what they should watch. Don't list the
  exercises and don't promise an effect the research doesn't show.")

(def ^:private entry-schema
  {"type" "object"
   "additionalProperties" false
   "required" ["exercise" "name" "sets" "reps" "kg" "why"]
   "properties" {"exercise" {"type" "string" "enum" (conj (vec (keys strength/exercises)) "own")}
                 "name"     {"type" "string"}
                 "sets"     {"type" "integer"}
                 "reps"     {"type" "integer"}
                 "kg"       {"type" "number"}
                 "why"      {"type" "string"}}})

(def schema
  {"type" "object"
   "additionalProperties" false
   "required" ["reply" "equipment" "A" "B"]
   "properties" {"reply"     {"type" "string"}
                 "equipment" {"type" "string" "enum" (mapv first strength/equipments)}
                 "A"         {"type" "array" "items" entry-schema}
                 "B"         {"type" "array" "items" entry-schema}}})

(def max-note "The athlete's words are cut to this length." 1000)

(defn- offered-list
  "The exercises as Claude reads them."
  []
  (vec (for [[id {:keys [move each sides timed heavy step with]}] strength/exercises]
         (cond-> {:id id :name (:name (texts/texts id)) :move move :with (vec (sort with))}
           heavy (assoc :heavy true) timed (assoc :seconds true) sides (assoc :per_side true)
           each (assoc :each_dumbbell true) step (assoc :kg_step step)))))

(defn- shown-entry [{:keys [target pin] :as e}]
  (cond-> {:exercise (:exercise e) :name (or (:name e) "") :sets (:sets e) :reps (:reps target) :kg (or (:kg target) 0)}
    (:why e) (assoc :why (:why e))
    pin      (assoc :always_in true)))

(defn context
  "What Claude gets for a program with `equipment`: `overview` is the page's (coach.strength-data), so the weights are
  today's."
  [ds {:keys [overview equipment note change?]} today]
  (let [sport (athlete/sport)
        from  (season/add-days today -84)
        acts  (analysis/activities ds {:from from :to today})
        done  (data/exercises ds acts)
        {:keys [weeks goal_date goal_name phases]} (if change? (:program overview) (:proposal overview))]
    (cond-> {:today today :sport (name sport) :weeks weeks :phases phases :equipment equipment
             :goal (when goal_date {:date goal_date :name goal_name})
             :research (:science (sports/of sport))
             :suggested (update-vals (sports/suggestion sport equipment) #(mapv :exercise %))
             :exercises (offered-list)
             :strength_sessions_last_12_weeks
             (->> (for [a acts :when (done (:id a))] {:date (:date a) :exercises (done (:id a))})
                  (concat (data/unrecorded ds acts from))
                  (sort-by :date)
                  vec)
             :pain_last_4_weeks
             (vec (for [a acts :when (and (pos? (or (:pain a) 0))
                                          (<= (compare (season/add-days today -28) (:date a)) 0))]
                    (select-keys a [:date :sport :pain_location :note])))}
      (seq note)          (assoc :athlete_words note)
      (:today overview)   (assoc :program (update-vals (:today overview) #(mapv shown-entry %))))))

(defn user-message [ctx]
  (str (if (:change ctx) "Change my strength program as I ask." "Propose my strength program.")
       "\n\n" (json/write-str (dissoc ctx :change))))

;; ---------------------------------------------------------------------------
;; Checking the answer

(defn- known-name?
  "Whether an exercise of the athlete's own is one: in the program or a log already, or in the athlete's words."
  [{:keys [name] :as e} {:keys [note before logged]}]
  (or (some #(strength/same-exercise? e %) (concat (mapcat #(get before %) strength/letters) logged))
      (and (seq name) note (str/includes? (str/lower-case note) (str/lower-case (str/trim name))))))

(defn- usable
  "The entries of the answer for one session that the rules allow, each exercise once."
  [entries equipment opts]
  (->> entries
       (map (fn [{:keys [exercise kg] :as e}]
              (cond-> (assoc (select-keys e [:exercise :sets :reps :why]) :kg (when (and kg (pos? kg)) kg))
                (= "own" exercise) (assoc :name (str/trim (str (:name e)))))))
       (filter #(if (strength/own? %)
                  (known-name? % opts)
                  (contains? (:with (strength/exercise %)) equipment)))
       (reduce (fn [out e] (if (some #(strength/same-exercise? e %) out) out (conj out e))) [])))

(defn checked
  "The sessions of Claude's `response` as a program: only what is allowed, what is always in put back, and today's
  weights as they were unless Claude changed them. Throws when no program is left. `opts`: :before, the program's
  sessions; :shown, the same with their targets; :logged, the logged exercises; :note."
  [{:keys [equipment A B]} {:keys [before shown] :as opts} at]
  (let [sessions (->> {:A (usable A equipment opts) :B (usable B equipment opts)}
                      (#(strength/with-details (or shown {}) % equipment at))
                      (#(strength/with-pinned (or before {}) % equipment)))]
    (when-let [e (strength/error sessions)]
      (throw (ex-info (t "Claude's program can't be used: {0} Try again." e) {})))
    sessions))

;; ---------------------------------------------------------------------------

(defn write!
  "Asks Claude and stores the answer in the proposal `id`. A failure is kept there, not thrown."
  [ds id {:keys [note change?] :as opts} today]
  (try
    (let [overview (data/overview ds today)
          before   (:sessions (data/active ds))
          {:keys [response usage]}
          (claude/request {:knowledge (claude/principles)
                           :system    system-intro
                           :messages  [[:user (user-message (cond-> (context ds (assoc opts :overview overview) today)
                                                              change? (assoc :change true)))]]
                           :schema    schema
                           :task      :strength_plan
                           :ref       (str "strength " id)})
          sessions (checked response {:before before :shown (:today overview) :note note
                                      :logged (mapcat :exercises (data/logs ds))}
                            (str (Instant/now)))]
      (data/finish-proposal! ds id {:sessions sessions :reply (:reply response) :model (:model usage)
                                    :equipment (:equipment response)})
      (claude/translate-soon! (cons (:reply response) (keep :why (mapcat sessions strength/letters)))))
    (catch Throwable e
      (data/fail-proposal! ds id (or (ex-message e) (str (class e)))))))

(defn ask!
  "Starts a proposal in the background: a new program for `equipment`, or with `change?` a change of the active one
  after the athlete's `note`. Returns its id."
  [ds {:keys [equipment note change?]} today]
  (let [note   (some-> note str str/trim not-empty (#(subs % 0 (min max-note (count %)))))
        active (when change? (data/active ds))]
    (when (and change? (not active)) (throw (ex-info (t "That program is no longer there. Reload the page.") {})))
    (when (and change? (not note)) (throw (ex-info (t "Write what you want to change.") {})))
    (let [equipment (or equipment (:equipment active))
          id        (data/add-proposal! ds {:status "writing" :change_of (:id active) :equipment equipment :note note})]
      (future (write! ds id {:equipment equipment :note note :change? (boolean change?)} today))
      id)))
