(ns coach.strength-session
  "Pure. A strength session while the athlete writes it down, set by set in the gym or all at once afterwards. The page
  keeps it in the browser (coach.strength-page), so it survives a lost connection; `payload` is what the server gets."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t]]
            [coach.strength :as strength]))

(defn number
  "A field's text as a number, with a point or a comma; nil when it is none."
  [x]
  (cond (number? x) x
        (string? x) (let [s (str/replace (str/trim x) "," ".")]
                      (when (re-matches #"\d+(\.\d+)?" s) (parse-double s)))))

(defn weighs?
  "Whether a weight belongs to the exercise with this equipment."
  [entry equipment]
  (boolean (or (strength/own? entry) (and (:step (strength/exercise entry)) (not= "none" equipment)))))

(defn- fresh-now [{:keys [plan sets]}]
  {:reps (:reps plan) :kg (if (seq sets) (:kg (peek sets)) (:kg plan)) :left nil})

(defn item [s] (get-in s [:items (:i s)]))

(defn goto [s i]
  (let [s (assoc s :i i)] (assoc s :now (fresh-now (item s)) :rest-until nil)))

(defn begin
  "A session of `entries`, each with its :target; one that rests isn't in it. With `after?` every set is filled in as
  planned."
  [{:keys [id date session program entries equipment after?]}]
  (goto {:id id :date date :session session :program program :equipment equipment :after? (boolean after?)
         :items (vec (for [{:keys [target] :as e} entries :when (not (:rest e))
                           :let [plan (select-keys target [:sets :reps :kg])]]
                       (assoc (select-keys e [:exercise :name :last]) :entry (dissoc e :target :last) :plan plan
                              :sets (if after? (vec (repeat (:sets plan) (select-keys plan [:reps :kg]))) []))))}
        0))

(defn reopen
  "A stored log, to be corrected."
  [{:keys [id date session exercises program_id]} equipment]
  (goto {:id id :date date :session session :program program_id :equipment equipment :after? true :again? true
         :items (mapv #(update % :sets vec) exercises)} 0))

(defn set-aside
  "`correction`, a reopened log, with the session `open` kept behind it; one being corrected already gives way."
  [open correction]
  (let [kept (if (:again? open) (:behind open) open)]
    (cond-> correction kept (assoc :behind kept))))

(defn nudge
  "The repetitions or the weight of the set to come, one step up or down (`dir` 1 or -1)."
  [s k dir]
  (let [{:keys [timed step]} (strength/exercise (item s))
        by (if (= :kg k) (or step 2.5) (if timed 5 1))]
    (update-in s [:now k] #(max 0 (+ (or % 0) (* dir by))))))

(defn how-many-left [s n] (update-in s [:now :left] #(when (not= n %) n)))

(defn rest-seconds "The rest after a set: longer where weight is lifted." [entry equipment]
  (if (and (:heavy (strength/exercise entry)) (weighs? entry equipment)) 150
      (if (:step (strength/exercise entry)) 90 60)))

(defn set-done
  "The set just done, at `now-ms`. After it comes a rest, unless it was the last of its exercise."
  [s now-ms]
  (let [{:keys [plan] :as it} (item s)
        {:keys [reps kg left]} (:now s)
        s (update-in s [:items (:i s) :sets] conj (cond-> {:reps reps :kg (when (weighs? it (:equipment s)) kg)}
                                                    left (assoc :left left)))]
    (assoc s :now (fresh-now (item s))
           :rest-until (when (< (count (:sets (item s))) (:sets plan))
                         (+ now-ms (* 1000 (rest-seconds it (:equipment s))))))))

(defn take-back
  "Set `j` of the exercise shown, back into the fields to be corrected."
  [s j]
  (let [was (get-in s [:items (:i s) :sets j])]
    (-> s
        (update-in [:items (:i s) :sets] #(into (subvec % 0 j) (subvec % (inc j))))
        (assoc :now (merge {:left nil} was) :rest-until nil))))

(defn longer [s] (cond-> s (:rest-until s) (update :rest-until + 30000)))
(defn go-on [s] (assoc s :rest-until nil))

(defn write "A field of the list afterwards: `k` of set `j` of exercise `i`, as typed." [s i j k v]
  (assoc-in s [:items i :sets j k] v))

(defn add-set [s i]
  (update-in s [:items i] (fn [{:keys [plan sets] :as it}]
                            (assoc it :sets (conj sets (select-keys (or (peek sets) plan) [:reps :kg]))))))

(defn left-after
  "How many more were possible after the last set of exercise `i`; the same tapped again takes it back."
  [s i n]
  (let [j (dec (count (get-in s [:items i :sets])))]
    (cond-> s (>= j 0) (update-in [:items i :sets j :left] #(when (not= n %) n)))))

(defn- clean-set [{:keys [reps kg left]}]
  (let [reps (number reps) kg (number kg)]
    (when (and reps (pos? reps))
      (cond-> {:reps (long reps) :kg (when (and kg (pos? kg)) kg)} left (assoc :left left)))))

(defn on-day
  "The session filled in afterwards, moved to `date`, when the program asked for `entries`. Sets the athlete has changed
  stay; the others are filled in as planned then, with the answer how many more were possible."
  [s date entries]
  (let [new   (:items (begin (assoc s :entries entries :after? true)))
        plain (fn [{:keys [plan]}] (vec (repeat (:sets plan) (select-keys plan [:reps :kg]))))
        typed (fn [sets] (map #(dissoc (clean-set %) :left) sets))
        mine  (filterv #(not= (typed (:sets %)) (typed (plain %))) (:items s))
        same  (fn [items it] (some #(when (strength/same-exercise? it %) %) items))]
    (assoc s :date date
           :items (into (mapv (fn [it]
                              (let [left (:left (peek (or (:sets (same (:items s) it)) [])))]
                                (cond (same mine it) (assoc it :sets (:sets (same mine it)))
                                      left           (assoc-in it [:sets (dec (count (:sets it))) :left] left)
                                      :else          it)))
                            new)
                        (remove #(same new %) mine)))))

(defn- done [it] (vec (keep clean-set (:sets it))))

(defn payload
  "What the server stores; without an exercise when nothing was done."
  [{:keys [date session program items]}]
  (cond-> {:date date :session session
           :exercises (vec (for [it items :let [sets (done it)] :when (seq sets)]
                             (assoc (select-keys it [:exercise :name :plan]) :sets sets)))}
    program (assoc :program_id program)))

(defn problem
  "Why the server wouldn't take the session as typed, or nil. `last-day`: the latest day allowed."
  [{:keys [date items]} last-day]
  (let [typed   (fn [k] (remove #(or (nil? %) (and (string? %) (str/blank? %))) (map k (mapcat :sets items))))
        fits?   (fn [most x] (when-let [n (number x)] (<= 0 n most)))
        {:keys [kg seconds]} strength/limits]
    (cond (or (str/blank? date) (pos? (compare date last-day))) (t "Choose a day that has begun.")
          (not-every? #(and (fits? (* 2 seconds) %) (== (number %) (long (number %)))) (typed :reps))
          (t "Enter the repetitions as a number.")
          (not-every? #(fits? kg %) (typed :kg))   (t "Enter a weight up to {0} kg." kg)
          (every? (comp empty? done) items)        (t "Write down at least one set."))))

(defn progress "The share of the planned sets that is done, 0 to 1." [{:keys [items]}]
  (let [planned (reduce + (map #(get-in % [:plan :sets]) items))]
    (if (pos? planned) (/ (reduce + (map #(min (count (:sets %)) (get-in % [:plan :sets])) items)) planned) 0)))

(defn moved-kg
  "All the weight moved, in kg: twice for a pair of dumbbells, and for both sides."
  [{:keys [items]}]
  (reduce + 0 (for [it items
                    :let [{:keys [each sides]} (strength/exercise it)]
                    {:keys [reps kg]} (done it) :when kg]
                (* reps kg (if each 2 1) (if sides 2 1)))))

(defn next-time
  "What the rule makes of this session: [{:exercise :name :target}], :target nil for an exercise left out. `ctx`: the
  program's :equipment, :reps and :keep? now, and the days since
  (:away). Worked out here too, so that it is there without a connection."
  [{:keys [items]} ctx at]
  (vec (for [{:keys [entry plan last] :as it} items :let [sets (done it)]]
         (assoc (select-keys it [:exercise :name])
                :target (when (seq sets)
                          (strength/target entry (assoc ctx :logs (cons {:at at :plan plan :sets sets}
                                                                        (when last [last])))))))))
