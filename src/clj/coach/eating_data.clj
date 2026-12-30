(ns coach.eating-data
  "The DB glue of coach.eating: the training of the next days, the weight, what the athlete's file says about eating,
  the switches, and what the athlete says about the recipes (coach.recipes). Off until the athlete switches it
  on: until then there are no suggestions, and the chat gets none. How they eat stands on the Athlete page either way."
  (:require [clojure.data.json :as json]
            [coach.analysis :as analysis]
            [coach.athlete :as athlete]
            [coach.db :as db]
            [coach.eating :as eating]
            [coach.fuel :as fuel]
            [coach.own :as own]
            [coach.plan :as plan]
            [coach.plan-rules :as rules]
            [coach.recipes :as recipes]
            [coach.season :as season]
            [coach.sport :as sport]))

(defn on? [ds] (= "true" (db/get-state ds :eating)))
(defn- grams? "Amounts are shown unless the athlete switched them off."
  [ds]
  (not= "false" (db/get-state ds :eating_grams)))

(defn- recipes? "Recipes are shown unless the athlete switched them off."
  [ds]
  (not= "false" (db/get-state ds :eating_recipes)))

(defn settings [ds] {:on (on? ds) :grams (grams? ds) :recipes_on (recipes? ds)})

(defn- marks "{recipe id \"favourite\"|\"hidden\"} of this athlete." [ds] (or (db/state-json ds :recipe_marks) {}))

(defn recipe-settings
  "What the athlete says about recipes: {:people :marks}. The marks are pairs, as an id can't be a key in JSON here."
  [ds]
  {:people (or (parse-long (or (db/get-state ds :recipe_people) "")) 1)
   :marks  (vec (sort (map (fn [[id mark]] [(name id) mark]) (marks ds))))})

(defonce ^:private marks-lock (Object.))

(defn save-recipe-settings!
  "Saves for how many people the athlete cooks (`people`, 1 to 6), or their `mark` for the recipe `id`: \"favourite\",
  \"hidden\" or nil for none."
  [ds {:keys [people id mark]}]
  ;; all of it is checked before any of it is saved
  (when-not (or (nil? people) (and (int? people) (<= 1 people 6))) (throw (ex-info "people: 1 to 6" {})))
  (when-not (or (nil? id) (and (recipes/recipe id) (contains? #{"favourite" "hidden" nil} mark)))
    (throw (ex-info "unknown recipe or mark" {})))
  (when people (db/set-state! ds :recipe_people people))
  (when id
    (locking marks-lock ; two taps in a row, neither may undo the other
      (db/set-state! ds :recipe_marks
                     (json/write-str (let [all (update-keys (marks ds) name)]
                                       (if mark (assoc all id mark) (dissoc all id)))))))
  (recipe-settings ds))

(defn save-settings!
  "Saves the switches that are given, :on, :grams and :recipes_on. Returns all."
  [ds {:keys [on grams recipes_on]}]
  (when (some? on) (db/set-state! ds :eating (true? on)))
  (when (some? grams) (db/set-state! ds :eating_grams (true? grams)))
  (when (some? recipes_on) (db/set-state! ds :eating_recipes (true? recipes_on)))
  (settings ds))

(def ^:private family-kinds
  {"run" :run "bike" :ride "swim" :swim "hike" :hike "ski" :ski "strength" :strength "other" :other})

(defn- planned-session [together w]
  {:id    (:id w)
   :title (:title w)
   :kind  (or (rules/kind w) (family-kinds (own/family (:session_id w))) :other)
   :min   (or (:duration_min w) 0)
   :hard  (rules/hard? w)
   :slot  (:slot w)
   :block (together w)})

(defn- no-training? "Activities that need no food."
  [a]
  (boolean (re-find #"yoga|stretch|breath|meditat" (str (:sport a)))))

(defn day-sessions
  "The sessions of one day as `eating/day` takes them. What was recorded counts with its real time, whether it was
  planned or not; what is still planned with its planned time; skipped and missed sessions don't count."
  [main workouts activities]
  (let [active   (filter #(#{"planned" "done"} (:status %)) workouts)
        together (rules/together active)
        by-act   (into {} (keep #(when (:activity_id %) [(:activity_id %) %])) active)]
    (vec (concat
          (for [a (sort-by :start_time_local activities) :when (not (no-training? a))
                :let [w (by-act (:id a))]]
            (assoc (if w
                       (let [kind (family-kinds (sport/family (:sport a)))] ; what was done, not what was planned
                         (cond-> (planned-session together w)
                           (and kind (not= :other kind)) (assoc :kind kind)))
                       {:title (:name a) :kind (family-kinds (sport/family (:sport a))) :hard false :block nil})
                   :slot (if (<= 12 (parse-long (or (second (re-find #"[T ](\d\d):" (str (:start_time_local a)))) "0")))
                           "PM" "AM")
                   :min (Math/round (/ (double (analysis/training-secs main a)) 60.0))
                   :recorded true))
          (map #(planned-session together %) (remove :activity_id active))))))

(defn usual "{:g :date}: the g an hour the athlete said they are used to, and when." [ds] (db/state-json ds :fuel_usual))

(defn fuel-logs
  "What was eaten in long sessions of the past year, and how the stomach was."
  [ds today]
  (for [{:keys [fuel_items] :as row}
        (db/query ds ["SELECT a.date, f.fuel_items, f.stomach, f.updated_at FROM activity_feedback f
                       JOIN activities a ON a.id = f.activity_id
                       WHERE f.stomach IS NOT NULL AND a.date >= ? AND a.date <= ?"
                      (season/add-days today -365) today])]
    {:date (:date row) :at (:updated_at row) :stomach (:stomach row) :items (some-> fuel_items json/read-str)}))

(defn- day-number [date] (.toEpochDay (java.time.LocalDate/parse date)))

(defn- used "g an hour the stomach is used to by now (`fuel/practised`), nil when they never said." [ds today]
  (when-let [{:keys [g date]} (usual ds)]
    (when g (fuel/practised {:g g :day (day-number date)}
                            (map #(assoc % :day (day-number (:date %))) (fuel-logs ds today))
                            (day-number today)))))

(defn who
  "The athlete as coach.eating takes them: what the file says, the weight, the g an hour they are used to (:used) and
  whether to show amounts. With
  `:words-only` there are none."
  [ds today]
  (let [says (eating/from-summary (athlete/eating))]
    (assoc says
           :kg       (:kg (analysis/current-weight ds today))
           :used     (used ds today)
           :amounts? (and (grams? ds) (not (:words-only says))))))

(def days-ahead "The page shows today and the days after it, this many in all." 7)

(def ^:private race-kinds
  {:running :run :cycling :ride :mountain :mountain :swimming :swim :triathlon :triathlon :duathlon :duathlon})

(defn race
  "The goal race still to come, as coach.fuel takes it: {:title :date :in (days) :kind :min}. :min is the goal time, or
  what is planned on that day; nil when neither is known. nil without a race or a date."
  [ds today]
  (let [{:keys [name date goal_s]} (athlete/race)]
    (when (and date (<= 0 (compare date today)))
      (let [planned (transduce (keep :duration_min) + 0
                               (filter #(= "planned" (:status %)) (plan/workouts ds date date today)))]
        {:title name :date date :in (season/days-between today date) :kind (race-kinds (athlete/sport) :run)
         :min   (cond goal_s (/ goal_s 60.0) (pos? planned) planned)}))))

(defn- with-race
  "`sessions` with the race on its day when nothing else is known of that day, as one hard effort. A planned session on
  that day is the race; :parts marks one of several sports, whose fuel plan has an amount for each part."
  [sessions {:keys [title in kind] :as race}]
  (let [parts (when (#{:triathlon :duathlon} kind) {:parts true})]
    (cond
      (not (and (:min race) (< in (count sessions)))) sessions
      (empty? (nth sessions in))
      (assoc sessions in [(merge {:title title :kind (get {:triathlon :ride :duathlon :run} kind kind)
                                  :min (Math/round (double (:min race))) :hard true} parts)])
      :else (update sessions in (partial mapv #(if (:recorded %) % (merge % parts)))))))

(defn- loading-days
  "The dates of the two days before a race that is long enough for a fuel plan (coach.fuel)."
  [{:keys [date] :as race}]
  (when (and (:min race) (fuel/plan race {} {:race? true})) (set (map #(season/add-days date (- %)) [1 2]))))

(defn sessions-from
  "The sessions of `n` days from `today`, a vector for each day; the race counts on its day also without a plan."
  [ds today n]
  (let [by-date  (group-by :date (plan/workouts ds today (season/add-days today (dec n)) today))
        recorded (group-by :date (analysis/activities ds {:from today :to today}))
        main     (athlete/sport)]
    (with-race (mapv #(let [date (season/add-days today %)] (day-sessions main (by-date date) (recorded date)))
                     (range n))
               (race ds today))))

(defn- days
  "The suggestions from `today`, for all but the last of the days in `sessions`: a day looks at the next one.
  `race`: the goal race, before which the stores are filled. :turn: which idea for a meal
  the page shows first, another one each day."
  [today sessions athlete race]
  (vec (map-indexed (fn [i [here tomorrow]]
                      (let [date (season/add-days today i)]
                        (assoc (eating/day here tomorrow
                                           (assoc athlete :loading? (contains? (loading-days race) date)))
                               :date date :turn (.toEpochDay (java.time.LocalDate/parse date)))))
                    (partition 2 1 sessions))))

(defn- supplements [today sessions athlete]
  (let [race (:date (athlete/race))]
    (eating/supplements athlete {:days    sessions
                                 :month   (parse-long (subs today 5 7))
                                 :race-in (when race (season/days-between today race))})))

(defn how
  "How the athlete eats, as their file says it, for the Athlete page. The same whether the suggestions are on or off."
  []
  (let [{:keys [way known? avoid other supplements fuels]} (eating/from-summary (athlete/eating))
        {:keys [label note]} (eating/way way)]
    {:known known? :label label :note note :avoid (mapv eating/avoid-labels avoid) :other other :taken supplements
     :fuels (mapv :name fuels)}))

(defn page
  "What the Eating page shows. Only the switches while it is off. The page picks and weighs the recipes itself
  (coach.recipes); it gets what that takes, :recipes, unless they are switched off or the athlete's file is unread, when
  nobody knows of a new allergy."
  [ds today]
  (if-not (on? ds)
    (settings ds)
    (let [athlete (who ds today)
          {:keys [known avoid other]} (how)
          sessions (sessions-from ds today (inc days-ahead))]
      (merge (settings ds)
             (when (and (recipes? ds) (not (:pending athlete)))
               {:recipes (merge (recipe-settings ds) (select-keys athlete [:way :avoid]))})
             {:way         {:id (:way athlete) :known known}
              :avoid       avoid
              :other       other
              :words_only  (:words-only athlete)
              :pending     (:pending athlete)
              :weight      (when (:amounts? athlete) (analysis/current-weight ds today))
              :days        (days today sessions athlete (race ds today))
              :nutrients   (eating/nutrients athlete)
              :supplements (supplements today (pop sessions) athlete)}))))

(defn today-card
  "The card on Today: today's title, why and what it means. Nil while it is off."
  [ds today]
  (when (on? ds)
    (-> (first (days today (sessions-from ds today 2) (who ds today) (race ds today)))
        (select-keys [:date :title :meaning :level :eve :minutes :tomorrow_min :carbs]))))

(defn for-chat
  "What Claude gets in the chat, so that it names what the page shows: today and the next two days, in English. Nil
  while it is off."
  [ds today]
  (when (on? ds)
    (let [athlete (who ds today)]
      {:way_of_eating (:way athlete)
       :avoids        (into (:avoid athlete) (:other athlete))
       :supplements_taken (:supplements athlete)
       :words_only    (and (:words-only athlete) (not (:pending athlete)))
       :athlete_file_unread (:pending athlete)
       :days (mapv (fn [d]
                     {:date (:date d) :suggestion ((if (= today (:date d)) :title :later_title) d) :meaning (:meaning d)
                      :carbohydrate_g (:carbs d) :protein_g (:protein d)
                      :during (vec (for [m (:meals d) :let [g (:per_hour (:session m))] :when g]
                                     {:session (:title (:session m)) :carbohydrate_g_per_hour g}))})
                   (days today (sessions-from ds today 4) athlete (race ds today)))})))
