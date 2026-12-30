(ns coach.strength
  "Pure. Strength programs (S31): the exercises, how the weeks up to the goal are split, the next weight from what was
  logged, and what a program must look like. Its DB glue is coach.strength-data, Claude's part coach.strength-plan; the
  words about each exercise are in coach.exercise-texts, the figures in resources/public/figures.

  A program: {:weeks :equipment :sessions {:A [entry] :B [entry]}}. An entry is an exercise from the list
  ({:exercise \"squat\"}) or one of the athlete's own ({:exercise \"own\" :name \"Kettlebell swing\"}) with :sets,
  :reps (or seconds, `timed?`), :kg (nil: not known yet), :why, :pin (always in) and :set_at, the instant the athlete
  last set its repetitions or weight by hand."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t tk]]))

(def exercises
  "id -> :move, the kind of movement, which is also what it can be swapped within; :step, the smallest change of weight
  in kg (none: only repetitions change); :each, the weight is of one dumbbell; :sides, repetitions per side; :timed,
  seconds in place of repetitions; :legs; :heavy, its repetitions follow the program's phase; :with, the equipment it
  can be done with. In the order they are offered."
  (array-map
   "squat"       {:move :squat :step 2.5 :legs true :heavy true :with #{"gym"}}
   "goblet"      {:move :squat :step 2 :legs true :heavy true :with #{"gym" "dumbbells"}}
   "airsquat"    {:move :squat :legs true :with #{"gym" "dumbbells" "none"}}
   "rdl"         {:move :hinge :step 2.5 :legs true :heavy true :with #{"gym"}}
   "rdldb"       {:move :hinge :step 2 :each true :legs true :heavy true :with #{"gym" "dumbbells"}}
   "hipthrust"   {:move :hinge :step 2.5 :legs true :heavy true :with #{"gym"}}
   "bridge"      {:move :hinge :sides true :legs true :with #{"gym" "dumbbells" "none"}}
   "split"       {:move :single :step 2 :each true :sides true :legs true :heavy true :with #{"gym" "dumbbells" "none"}}
   "stepup"      {:move :single :step 2 :each true :sides true :legs true :heavy true :with #{"gym" "dumbbells" "none"}}
   "lunge"       {:move :single :step 2 :each true :sides true :legs true :heavy true :with #{"gym" "dumbbells" "none"}}
   "calf"        {:move :calf :step 2 :each true :legs true :with #{"gym" "dumbbells" "none"}}
   "calfseat"    {:move :calf :step 2 :each true :legs true :with #{"gym" "dumbbells"}}
   "hipside"     {:move :hip :sides true :with #{"gym" "dumbbells" "none"}}
   "deadbug"     {:move :trunk :sides true :with #{"gym" "dumbbells" "none"}}
   "birddog"     {:move :trunk :sides true :with #{"gym" "dumbbells" "none"}}
   "plank"       {:move :trunk :sides true :timed true :with #{"gym" "dumbbells" "none"}}
   "frontplank"  {:move :trunk :timed true :with #{"gym" "dumbbells" "none"}}
   "pallof"      {:move :trunk :sides true :with #{"gym" "dumbbells"}}
   "row"         {:move :pull :step 2 :sides true :with #{"gym" "dumbbells"}}
   "pullup"      {:move :pull :with #{"gym"}}
   "pulldown"    {:move :pull :step 2.5 :with #{"gym"}}
   "pushup"      {:move :push :with #{"gym" "dumbbells" "none"}}
   "bench"       {:move :push :step 2.5 :with #{"gym"}}
   "press"       {:move :push :step 2 :each true :with #{"gym" "dumbbells"}}
   "rotate"      {:move :shoulder :sides true :with #{"gym" "dumbbells"}}))

(def equipments [["gym" (tk "Gym with a barbell")] ["dumbbells" (tk "Dumbbells at home")] ["none" (tk "No equipment")]])
(def equipment-ids (set (map first equipments)))

(def letters [:A :B])

(defn own? [entry] (= "own" (:exercise entry)))

(defn exercise
  "What the list says about an entry; an exercise of the athlete's own counts its weight in steps of 2.5 kg."
  [entry]
  (if (own? entry) {:move :own :step 2.5} (exercises (:exercise entry))))

(defn same-exercise? [a b]
  (and (= (:exercise a) (:exercise b))
       (or (not (own? a)) (= (str/lower-case (str/trim (:name a))) (str/lower-case (str/trim (:name b)))))))

(defn offered "The ids that can be done with `equipment`, in the list's order." [equipment]
  (vec (for [[id {:keys [with]}] exercises :when (contains? with equipment)] id)))

;; ---------------------------------------------------------------------------
;; The weeks up to the goal

(def block-weeks "The length of a program without a dated goal." 12)
(def max-weeks "A goal further away gets a program of this length first." 60)

(defn- spans
  "[[id weeks] ...] as phases with their first and last week, without the empty ones."
  [parts]
  (:out (reduce (fn [{:keys [at] :as m} [id n]]
                  (if (pos? n)
                    (-> m (update :out conj {:id id :from at :to (+ at n -1)}) (assoc :at (+ at n)))
                    m))
                {:at 1 :out []} parts)))

(defn- half-up [n] (quot (inc n) 2))

(defn- heavy [n] [[:heavy1 (half-up n)] [:heavy2 (- n (half-up n))]])

(defn- keeping
  "The `left` weeks after a heavy block: once a week, but never more than 10 weeks of that in a row, as strength fades.
  In between comes another heavy block of up to 8 weeks, the last one ending 4 weeks before the goal."
  [left]
  (cond (<= left 10) [[:keep left]]
        (<= left 22) (let [again (min 8 (- left 7))]
                       (concat [[:keep (- left again 4)]] (heavy again) [[:keep 4]]))
        :else        (concat [[:keep 8]] (heavy 8) (keeping (- left 16)))))

(defn phases
  "How `weeks` weeks are split: 4 to learn the movements, 8 to 12 heavy ones (fewer when the goal is near), then once a
  week until the goal (`keeping`). Without a dated goal (`ongoing?`) there is nothing to keep it for: all is learning
  and heavy. [{:id :learn|:heavy1|:heavy2|:keep :from :to}], weeks counted from 1."
  [weeks & [ongoing?]]
  (let [block #(concat [[:learn 4]] (heavy %))
        near  (max 0 (- weeks 6))
        far   (min 12 (- weeks 7))]
    (spans (cond (<= weeks 4)  [[:learn weeks]]
                 ongoing?      (block (- weeks 4))
                 (<= weeks 10) (concat (block near) [[:keep (- weeks 4 near)]])
                 :else         (concat (block far) (keeping (- weeks 4 far)))))))

(defn phase-of
  "The phase of week `n`; the last one after the end."
  [phases n]
  (or (some #(when (<= (:from %) n (:to %)) %) phases)
      (last phases)))

(defn per-week
  "Sessions a week in a phase: 2 while building, 1 while keeping, or in a program too short to build anything."
  [weeks {:keys [id]}]
  (if (or (= :keep id) (<= weeks 4)) 1 2))

(def ^:private phase-reps
  "Repetitions of the heavy exercises. Dumbbells at home rarely weigh enough for 4 (d)."
  {"gym" {:learn 10 :heavy1 6 :heavy2 4} "dumbbells" {:learn 10 :heavy1 8 :heavy2 6}})

(defn reps-in
  "The repetitions of the heavy exercises in week `n` of `phases` with `equipment`, nil without weights. While keeping,
  those of the phase before."
  [equipment phases n]
  (when-let [reps (phase-reps equipment)]
    (let [now (phase-of phases n)]
      (reps (if (= :keep (:id now))
              (:id (last (take-while #(< (:from %) (:from now)) (remove #(= :keep (:id %)) phases))))
              (:id now))))))

;; ---------------------------------------------------------------------------
;; What to do next time, from the log

(def max-reps "An exercise without weight stops growing here; then a harder one is due." 20)
(def max-seconds 60)
(def leg-rest-days "No heavy leg work this many days before the goal (training-principles.md, Strength / ME)." 10)

(defn- floor-to [step kg] (* step (quot (+ kg 1e-6) step)))

(defn- tidy "60.0 as 60, for texts and JSON." [kg]
  (when kg (let [n (long kg)] (if (== n kg) n (double kg)))))

(defn- finding? "Whether the log is of a session that looked for the weight." [{:keys [plan sets]}]
  (and (nil? (:kg plan)) (some :kg sets)))

(defn- held-kg
  "The heaviest weight at which all planned sets were done with all planned repetitions, nil when there is none. More
  sets than planned, or lighter ones to warm up, don't matter. Without a planned weight the sets went up to find it:
  then the heaviest one with all repetitions."
  [{:keys [plan sets] :as log}]
  (let [full (sort > (keep #(when (>= (:reps %) (:reps plan)) (or (:kg %) 0)) sets))]
    (cond (finding? log)                                                  (first full)
          (and (pos? (:sets plan)) (>= (count full) (:sets plan))) (nth full (dec (:sets plan))))))

(defn- held-in-all?
  "Whether the weight held was that of all planned sets, not only of the last ones while finding it."
  [{:keys [plan sets] :as log}]
  (>= (count (filter #(and (>= (:reps %) (:reps plan)) (= (:kg %) (held-kg log))) sets)) (:sets plan)))

(defn- left-in
  "How many more repetitions the last set that says so had in it."
  [{:keys [sets]}]
  (last (keep :left sets)))

(defn- lifted "The weight the log was about: planned, or without a plan the heaviest." [{:keys [plan sets]}]
  (or (:kg plan) (apply max 0 (keep :kg sets))))

(defn- for-other-reps
  "The weight for `reps` repetitions with 2 left, from a log with other ones: Epley's estimate, weight × (1 +
  repetitions to the limit / 30), solved for the weight."
  [step log reps]
  (let [kg    (held-kg log)
        limit (if kg
                (+ (:reps (:plan log)) (min 2 (or (left-in log) 2)))
                (apply min (map :reps (:sets log))))]
    (floor-to step (/ (* (or kg (lifted log)) (+ 1 (/ limit 30.0))) (+ 1 (/ (+ reps 2) 30.0))))))

(defn- next-kg
  "[kg change] after the newest of `logs` for `reps` repetitions."
  [step [log before] reps]
  (let [kg (held-kg log) left (left-in log)]
    (cond
      (not= reps (:reps (:plan log)))  [(for-other-reps step log reps) :phase]
      ;; the weight just found is tried in all sets first
      (and kg (finding? log) (not (held-in-all? log))) [kg :start]
      (and kg (or (nil? left) (>= left 2))) [(+ kg step) :up]
      kg                               [kg :close]
      (and before (= reps (:reps (:plan before))) (nil? (held-kg before)) (= (lifted before) (lifted log)))
      [(floor-to step (* 0.95 (lifted log))) :less]
      :else                            [(lifted log) :missed])))

(defn- next-reps
  "[repetitions change] of an exercise without weight. `most`: where it stops growing."
  [by most [log]]
  (let [{:keys [reps]} (:plan log)]
    (cond (nil? (held-kg log)) [reps :missed]
          (>= reps most)       [reps :top]
          :else                [(min most (+ reps by)) :up])))

(defn weighted?
  "Whether the weight of `entry` is what changes: not without equipment. An exercise of the athlete's own has whatever
  they gave it: weight counts once there was some."
  [entry equipment logs]
  (boolean (if (own? entry)
             (or (some-> (:kg entry) pos?) (some #(some-> (:kg %) pos?) (mapcat :sets logs)))
             (and (:step (exercise entry)) (not= "none" equipment)))))

(def break-days
  "How many days after the last strength training no weight grows (:pause), and from when it starts lighter (:back).
  Counted from any strength session: an exercise of A alone comes only every two weeks where there is one a week.
  Judgement, not from a study."
  {:pause 15 :back 28})

(defn- after-break
  "[value change], the weight or the repetitions the rules made in steps of `step`, `away` days after the last strength
  training. `held`: what was done in the last log."
  [[value change] held step away]
  ;; a new phase may ask for more, too
  (let [again (if (= :up change) held value)]
    (cond (nil? away)                   [value change]
          (>= away (:back break-days))  [(min again (max step (floor-to step (* 0.9 again)))) :back]
          (and (>= away (:pause break-days)) held (> value held)) [held :pause]
          :else                         [value change])))

(defn target
  "What to do for `entry` next time: {:sets :reps :kg :change}. `logs`: this exercise's logged sessions, the newest
  first, each {:at :plan {:sets :reps :kg} :sets [{:reps :kg :left}]}; `reps`: those of the heavy exercises now
  (`reps-in`); `keep?`: only two sets. What the athlete set by hand (:set_at) counts until the next log.
  `away`: days from the last strength training to the session, nil right after it (`break-days`).
  :change says why: :start, :find (weight not known yet), :phase, :up, :close, :missed, :less, :top, :pause, :back."
  [entry {:keys [equipment reps keep? logs away]}]
  (let [{:keys [step timed heavy]} (exercise entry)
        logs  (vec (cond->> (remove #(empty? (:sets %)) logs)
                     (:set_at entry) (filter #(pos? (compare (:at %) (:set_at entry))))))
        loaded? (weighted? entry equipment logs)
        ;; sets written down without their weight say nothing about it
        logs  (if loaded? (filterv #(some (comp some? :kg) (:sets %)) logs) logs)
        reps  (if (and heavy loaded? reps) reps (:reps entry))
        sets  (if keep? (min 2 (:sets entry)) (:sets entry))
        [reps kg change]
        (cond
          (and (empty? logs) loaded?) [reps (:kg entry) (if (:kg entry) :start :find)]
          (empty? logs)               [reps nil :start]
          loaded?                     (let [[kg change] (after-break (next-kg step logs reps) (held-kg (first logs))
                                                                  step away)]
                                        [reps kg change])
          :else                       (let [by (if timed 5 1)
                                            [n change] (after-break (next-reps by (if timed max-seconds max-reps) logs)
                                                                    (:reps (:plan (first logs))) by away)]
                                        [(long n) nil change]))]
    {:sets sets :reps reps :kg (tidy kg) :change change}))

(defn rests?
  "Whether `entry` is left out `days` before the goal: legs with weight, in the last 10 days."
  [entry equipment days]
  (boolean (and days (<= 0 days leg-rest-days) (not= "none" equipment)
                (:legs (exercise entry)) (:step (exercise entry)))))

(defn minutes
  "About how long a session takes: warming up, then each set with its rest."
  [entries]
  (long (+ 8.5 (reduce + (map #(* (:sets %) (if (:step (exercise %)) 3 1.7)) entries)))))

(defn short-version
  "The entries of a session for a day with little time: its first two exercises, which come first for a reason, with all
  their sets. What is left out keeps its weight, as nothing is logged for it."
  [entries]
  (vec (take 2 (remove :rest entries))))

(def ^:private bar-kg "What a barbell weighs without plates." 20)

(defn warm-up
  "The lighter sets before `kg` of `entry`, a heavy exercise: [{:reps :kg}], 5 at about half the weight and 3 at about
  three quarters, rounded down to what can be loaded; a barbell (steps of 2.5 kg) is never lighter than itself. None
  without a weight. Judgement: studies disagree on how much warm-up sets help."
  [entry kg]
  (let [{:keys [heavy step]} (exercise entry)
        least (if (= 2.5 step) bar-kg step)]
    (when (and heavy kg)
      (->> [[5 0.5] [3 0.75]]
           (map (fn [[reps share]] {:reps reps :kg (tidy (max least (floor-to step (* share kg))))}))
           (reduce (fn [out s] (if (or (>= (:kg s) kg) (= (:kg s) (:kg (peek out)))) out (conj out s))) [])))))

(defn fresh "A new entry with exercise `id`, or one of the athlete's own called `name`." [id & [name]]
  (let [{:keys [timed step]} (exercises id)]
    (cond-> {:exercise id :sets 3 :reps (cond timed 30 step 10 :else 8) :kg nil}
      name (assoc :name name))))

(defn swaps
  "The ids that can take the place of `entry` for one day: the same movement, doable with `equipment`, not among the
  session's `entries` and not left out `days` before the goal (`rests?`)."
  [entry entries equipment days]
  (let [move (:move (exercise entry))]
    (filterv (fn [id] (and (= move (:move (exercises id)))
                           (not-any? #(= id (:exercise %)) entries)
                           (not (rests? {:exercise id} equipment days))))
             (offered equipment))))

(defn best-kg
  "What a log says about strength: the weight held for all planned repetitions, else the heaviest."
  [log]
  (or (held-kg log) (apply max 0 (keep :kg (:sets log)))))

;; ---------------------------------------------------------------------------
;; What a program must look like

(def limits {:exercises 8 :sets 6 :reps 50 :seconds 180 :kg 400 :name 40})

(defn- whole? [x lo hi] (and (int? x) (<= lo x hi)))

(defn- entry-error [{:keys [sets reps kg name] :as entry}]
  (cond
    (nil? (exercise entry)) (t "This exercise isn't in the list.")
    (and (own? entry) (or (str/blank? name) (> (count name) (:name limits)))) (t "Give your exercise a short name.")
    (not (whole? sets 1 (:sets limits))) (t "Plan 1 to {0} sets." (:sets limits))
    (not (whole? reps 1 (if (:timed (exercise entry)) (:seconds limits) (:reps limits))))
    (t "Plan 1 to {0} repetitions." (:reps limits))
    (not (or (nil? kg) (and (number? kg) (<= 0 kg (:kg limits))))) (t "Enter a weight up to {0} kg." (:kg limits))))

(defn error
  "Why `sessions` can't be a program, or nil."
  [sessions]
  (some (fn [letter]
          (let [entries (get sessions letter)]
            (cond
              (empty? entries) (t "Session {0} needs an exercise." (name letter))
              (> (count entries) (:exercises limits)) (t "At most {0} exercises in a session." (:exercises limits))
              (some (fn [[i e]] (some #(same-exercise? e %) (drop (inc i) entries))) (map-indexed vector entries))
              (t "An exercise is twice in session {0}." (name letter))
              :else (some entry-error entries))))
        letters))

(defn warnings
  "What the athlete should know about a program that is allowed."
  [sessions equipment]
  (let [entries (mapcat sessions letters)
        moves   (set (map (comp :move exercise) entries))]
    (vec (remove nil?
                 [(when-not (some #{:squat :single} moves)
                    (t "No exercise bends the knees under load, such as a squat."))
                  (when-not (moves :hinge) (t "No exercise for the back of the legs, such as a Romanian deadlift."))
                  (when-not (moves :trunk) (t "No exercise for the trunk."))
                  (when (some #(and (not (own? %)) (not (contains? (:with (exercise %)) equipment))) entries)
                    (t "An exercise needs equipment you said you don't have."))
                  (when (some #(> (minutes (sessions %)) 75) letters)
                    (t "A session takes more than 75 minutes. Shorter ones are easier to keep up."))]))))

(defn with-pinned
  "`sessions` proposed by Claude with every exercise that is always in, in `before`, as it was: put back into its place
  where it is missing, unchanged where it is there. One that `equipment` doesn't allow is not put back."
  [before sessions equipment]
  (into {} (for [letter letters
                 :let [pinned (filter #(and (:pin %) (or (own? %) (contains? (:with (exercise %)) equipment)))
                                      (get before letter))
                       pin-of (fn [e] (some #(when (same-exercise? e %) %) pinned))
                       kept   (mapv #(or (pin-of %) %) (get sessions letter))]]
             [letter (into kept (remove (fn [p] (some #(same-exercise? p %) kept)) pinned))])))

(defn with-details
  "`sessions` proposed by Claude, who saw `shown`, the entries of the program with their :target, and answers with
  weights and repetitions of today. Where they are the target's, the stored entry holds and goes on following the log;
  where they differ, they count from `at` on, as a value set by hand. No weight in the answer is no change of it. The
  repetitions of a heavy exercise belong to the phase, unless `equipment` is \"none\": then they grow with the log."
  [shown sessions equipment at]
  (into {} (for [letter letters
                 :let [known (concat (shown letter) (mapcat shown letters))]]
             [letter
              (mapv (fn [{:keys [kg reps] :as e}]
                      (if-let [{:keys [target] :as was} (some #(when (same-exercise? e %) %) known)]
                        (let [kg    (or (when (and kg (pos? kg)) kg) (:kg target))
                              follows-phase? (and (:heavy (exercise e)) (not= "none" equipment))]
                          (if (and (= (tidy kg) (:kg target)) (or follows-phase? (= reps (:reps target))))
                            (merge (dissoc e :set_at) (select-keys was [:kg :reps :set_at]))
                            (assoc e :kg kg :set_at at)))
                        e))
                    (get sessions letter))])))
