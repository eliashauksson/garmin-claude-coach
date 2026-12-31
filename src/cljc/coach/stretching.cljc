(ns coach.stretching
  "Pure. Stretching routines (S32): the stretches, the routines, which sport is offered which, how the athlete's own
  choices change a routine, and how long it takes. The words are in coach.stretch-texts, the figures in
  resources/public/figures, the DB glue in coach.stretching-data.

  A step of a routine is {:stretch \"hip_flexor\" :hold 35 :sets 2}; one that moves (:reps in `stretches`) has no :hold.
  A planned routine is a row of `planned_workouts` with the session ID STRETCH_…, but no training session:
  `plan/workouts` leaves it out, so it counts in no load, time, rule or signal (`plan/stretches`)."
  (:require [clojure.string :as str]))

(def stretches
  "id -> :sides, 2 for left and right; :reps, moved that often per side instead of held; :props, what it needs."
  {"calf_straight"   {:sides 2 :props [:wall]}
   "calf_bent"       {:sides 2 :props [:wall]}
   "hip_flexor"      {:sides 2 :props [:mat]}
   "quad_stand"      {:sides 2 :props [:wall]}
   "ankle_front"     {:sides 1 :props [:mat]}
   "hamstring_strap" {:sides 2 :props [:mat :strap]}
   "figure_four"     {:sides 2 :props [:mat]}
   "adductor_rock"   {:sides 2 :props [:mat] :reps 10}
   "child_reach"     {:sides 2 :props [:mat]}
   "open_book"       {:sides 2 :props [:mat] :reps 8}
   "chest_door"      {:sides 2 :props [:wall]}
   "shoulder_cross"  {:sides 2 :props []}
   "cat_cow"         {:sides 1 :props [:mat] :reps 10}
   "ankle_rock"      {:sides 2 :props [:wall] :reps 10}
   "lunge_turn"      {:sides 2 :props [:mat] :reps 6}})

(defn moving? [id] (boolean (:reps (stretches id))))

(defn- steps-of [& steps]
  (vec (for [[id hold sets] steps] (cond-> {:stretch id :sets (or sets 1)} hold (assoc :hold hold)))))

(def routines
  "id -> :when, the time of day it is meant for, and its :steps. Long holds are for the evening, the morning only moves
  (training-principles: Stretching)."
  (array-map
   "legs"      {:when :evening
                :steps (steps-of ["calf_straight" 35 2] ["calf_bent" 35 2] ["hip_flexor" 35 2]
                                 ["hamstring_strap" 35 2] ["figure_four" 35 2])}
   "mountain"  {:when :evening
                :steps (steps-of ["ankle_rock"] ["calf_straight" 40 2] ["calf_bent" 40 2] ["quad_stand" 40 2]
                                 ["hip_flexor" 40 1] ["figure_four" 40 1])}
   "hips"      {:when :evening
                :steps (steps-of ["cat_cow"] ["hip_flexor" 45 2] ["quad_stand" 40 2] ["figure_four" 45 2]
                                 ["chest_door" 40 1] ["open_book"])}
   "shoulders" {:when :evening
                :steps (steps-of ["cat_cow"] ["open_book"] ["child_reach" 45 2] ["chest_door" 45 2]
                                 ["shoulder_cross" 40 1] ["ankle_front" 45 2])}
   "allround"  {:when :evening
                :steps (steps-of ["calf_straight" 40 2] ["hip_flexor" 40 2] ["figure_four" 40 1] ["chest_door" 40 2]
                                 ["child_reach" 40 1] ["open_book"])}
   "morning"   {:when :morning
                :steps (steps-of ["cat_cow"] ["open_book"] ["adductor_rock"] ["lunge_turn"] ["ankle_rock"])}))

(def by-sport
  "Main sport -> the routines the coach may suggest, the usual one first. A runner's goal in the hills takes the one for
  the mountains."
  {:running   ["legs" "mountain" "morning"]
   :cycling   ["hips" "morning"]
   :mountain  ["mountain" "morning"]
   :swimming  ["shoulders" "morning"]
   :triathlon ["allround" "morning"]
   :duathlon  ["allround" "morning"]})

(defn offered [sport] (by-sport (or sport :running)))

;; ---------------------------------------------------------------------------
;; In the plan

(def ^:private prefix "STRETCH_")

(defn session-id [routine] (str prefix (str/upper-case routine)))

(defn stretch? "Whether a row of the plan is a stretching routine, not a session." [w]
  (str/starts-with? (str (:session_id w)) prefix))

(defn routine-of "The routine of a planned row, or nil." [w]
  (when (stretch? w)
    (let [id (str/lower-case (subs (:session_id w) (count prefix)))]
      (when (routines id) id))))

(defn slot "The half of the day a routine belongs to." [routine]
  (if (= :morning (:when (routines routine))) "AM" "PM"))

(defn free-days
  "The `days` on which the routine `idx` of a proposal can go: one a day at most, and always the day it is on. `items`
  are the proposal's, `edits` {idx {:date}} the days chosen on the page, `planned` the routines already planned."
  [days idx items edits planned]
  (let [day   #(get-in edits [(:idx %) :date] (:date %))
        own   (some #(when (= idx (:idx %)) (day %)) items)
        taken (into (set (map :date planned))
                    (for [i items :when (and (stretch? i) (not= idx (:idx i)) (not= "rejected" (:decision i)))]
                      (day i)))]
    (remove (disj taken own) days)))

;; ---------------------------------------------------------------------------
;; The athlete's own choices: {:stiff [area] :always [stretch] :routines {:legs {:out [stretch] :in [stretch]}}} and,
;; when it isn't the usual one, :change, the seconds to change side or position; :off, no routines in the planned weeks

(def stiff-areas
  "Where an athlete may feel stiff -> the stretch that gets one more set, or comes in, in every evening routine."
  (array-map "calves" "calf_straight" "hips" "hip_flexor" "hams" "hamstring_strap" "glutes" "figure_four"
             "back" "open_book" "chest" "chest_door"))

(def max-sets "No stretch gets more sets than this (d): gains level off at about 10 minutes a week per muscle." 3)

(defn- added "A stretch the athlete, not the routine, brings in." [id]
  (cond-> {:stretch id :sets 1} (not (moving? id)) (assoc :hold 40)))

(defn fits? "Whether stretch `id` may be in `routine`: nothing is held in the morning." [routine id]
  (or (moving? id) (= :evening (:when (routines routine)))))

(defn steps
  "The steps of `routine` with the athlete's choices `prefs`: without what they took out, with what they added to it,
  want in every routine, and with more for where they feel stiff."
  [routine prefs]
  (let [{:keys [out in]} (get-in prefs [:routines (keyword routine)])
        in     (filter #(fits? routine %) in)
        always (filter #(fits? routine %) (:always prefs))
        out    (reduce disj (set out) always)
        with   (fn [ss id] (cond-> ss (not-any? #(= id (:stretch %)) ss) (conj (added id))))
        longer #(update % :sets (comp (partial min max-sets) inc))
        more   (fn [ss id]
                 (cond
                   (out id)                       ss
                   (some #(= id (:stretch %)) ss) (mapv #(if (= id (:stretch %)) (longer %) %) ss)
                   :else                          (with ss id)))
        kept   (filterv #(not (out (:stretch %))) (:steps (routines routine)))
        chosen (reduce with kept (concat in always))]
    (if (= :evening (:when (routines routine)))
      (reduce more chosen (keep stiff-areas (:stiff prefs)))
      chosen)))

(defn- change [prefs routine f] (update-in prefs [:routines (keyword routine)] f))

(defn take-out "Stretch `id` out of `routine`; one that was always in is no longer." [prefs routine id]
  (-> (update prefs :always (partial filterv (complement #{id})))
      (change routine (fn [r] (-> (update r :in (partial filterv (complement #{id})))
                                  (update :out #(vec (distinct (conj (vec %) id)))))))))

(defn put-in "Stretch `id` into `routine`." [prefs routine id]
  (change prefs routine (fn [r] (-> (update r :out (partial filterv (complement #{id})))
                                    (update :in #(if (some #{id} (map :stretch (:steps (routines routine))))
                                                   (vec %)
                                                   (vec (distinct (conj (vec %) id)))))))))

(defn- choose "`x` in the list `k` of `prefs` (:always, :stiff), or not." [prefs k x on]
  (update prefs k #(cond-> (filterv (complement #{x}) %) on (conj x))))

(defn change-prefs
  "`prefs` after one tap on the page: {:change \"stiff\" or \"always\", :id, :on}, {:change \"in\" or \"out\", :id,
  :routine}, {:change \"time\", :id seconds} or {:change \"off\", :on} (no routines in the planned weeks). The page
  sends the tap, not all it knows, so that two quick ones don't overwrite each other."
  [prefs {id :id routine :routine on :on what :change}]
  (case what
    "stiff"  (choose prefs :stiff id on)
    "always" (choose prefs :always id on)
    "in"     (put-in prefs routine id)
    "out"    (take-out prefs routine id)
    "time"   (assoc prefs :change id)
    "off"    (assoc prefs :off (boolean on))
    prefs))

(def change-s "Seconds to change side or position (d), unless the athlete chose others." 10)
(def change-choices [5 10 15 20])

(defn change-of "The seconds to change side or position with the choices `prefs`." [prefs]
  (or (some #{(:change prefs)} change-choices) change-s))

(defn clean
  "What is stored of `prefs` from the page: only known names, each once."
  [prefs]
  (let [known (fn [names xs] (vec (distinct (filter (set (keys names)) (when (sequential? xs) xs)))))]
    (cond->
     {:stiff    (known stiff-areas (:stiff prefs))
      :always   (known stretches (:always prefs))
      :routines (into {} (for [id (keys routines)
                              :let [k (keyword id)
                                    {:keys [out in]} (get-in prefs [:routines k])
                                    r {:out (known stretches out) :in (known stretches in)}]
                              :when (or (seq (:out r)) (seq (:in r)))]
                          [k r]))}
      (true? (:off prefs)) (assoc :off true)
      (not= change-s (change-of prefs)) (assoc :change (change-of prefs)))))

;; ---------------------------------------------------------------------------
;; Time

(def rep-s "Seconds of one slow repetition (d)." 4)

(defn work-s "Seconds of one side of a step." [{:keys [stretch hold]}]
  (if (moving? stretch) (* rep-s (:reps (stretches stretch))) hold))

(defn parts
  "`steps` one side at a time, as the guided mode goes through them: [{:stretch :side :sides :set :sets :secs}]."
  [steps]
  (vec (for [{:keys [stretch sets] :as step} steps
             n    (range sets)
             side (range (:sides (stretches stretch)))]
         {:stretch stretch :side side :sides (:sides (stretches stretch)) :set n :sets sets :secs (work-s step)})))

(defn seconds "How long `steps` take, with the `change` seconds before each side." [steps & [change]]
  (reduce + 0 (map #(+ (or change change-s) (:secs %)) (parts steps))))

(defn minutes [steps & [change]] (Math/round (/ (seconds steps change) 60.0)))

(defn short-version "`steps` in one round each, for a day with little time; nil where that is no shorter." [steps]
  (let [once (mapv #(assoc % :sets 1) steps)]
    (when (not= once steps) once)))

;; ---------------------------------------------------------------------------
;; The guided mode: {:parts :change :i :ready? :left :paused? :done?}. Each part starts with the seconds :change to get
;; into position.

(defn- part-at "Part `i` from its start. A mistake shown on the figure was the part before's." [p i]
  (assoc (dissoc p :mistake) :i i :ready? true :left (:change p)))

(defn start [steps & [change]] (part-at {:parts (parts steps) :change (or change change-s)} 0))

(defn go-to "Part `i`, or the end after the last one. Before the first there is none." [{:keys [parts] :as p} i]
  (if (< i (count parts)) (part-at p (max 0 i)) (assoc p :done? true)))

(defn advance
  "The guided mode `secs` later."
  [{:keys [parts i ready? left paused? done?] :as p} secs]
  (cond
    (or paused? done?) p
    (< secs left)      (assoc p :left (- left secs))
    ready?             (recur (assoc p :ready? false :left (:secs (nth parts i))) (- secs left))
    :else              (recur (go-to p (inc i)) (- secs left))))

(def asleep-s "A longer gap between two counts means the phone slept. A tab in the background still counts once a minute." 90)

(defn tick
  "`advance` for the running clock. After a sleep it pauses where it was: nobody stretched meanwhile, and a routine
  isn't ticked off for it."
  [p secs]
  (if (and (> secs asleep-s) (not (:done? p))) (assoc p :paused? true) (advance p secs)))

(defn progress "How much of the guided mode is over, 0 to 1." [{:keys [parts change i ready? left done?]}]
  (if done?
    1
    (let [of   #(+ change (:secs %))
          over (reduce + (map of (take i parts)))
          part (nth parts i)]
      (/ (+ over (if ready? (- change left) (+ change (- (:secs part) left)))) (reduce + (map of parts))))))

(defn cue
  "What there is to hear when the clock went from `before` to `after`: :change (to the next side or stretch), :hold (a
  hold or a movement begins), :end, or nil, as in a pause. One
  of them, also after a gap."
  [before after]
  (cond
    (:done? before)               nil
    (:done? after)                :end
    (not= (:i before) (:i after)) :change
    (and (:ready? before) (not (:ready? after))) :hold))
