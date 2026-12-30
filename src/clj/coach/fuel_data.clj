(ns coach.fuel-data
  "The DB glue of coach.fuel: which session or race a plan is for, the athlete's sweat tests, the g an hour they are
  used to, the weather they tapped, and what they ate in earlier long sessions. Only while the eating suggestions are on
  (coach.eating-data)."
  (:require [clojure.data.json :as json]
            [coach.athlete :as athlete]
            [coach.db :as db]
            [coach.eating :as eating]
            [coach.eating-data :as eating-data]
            [coach.fuel :as fuel]
            [coach.i18n :as i18n]
            [coach.plan :as plan]
            [coach.season :as season]))

(def race-days "The race plan shows from this many days before the race." 14)
(def ^:private tests-kept "Older sweat tests are dropped." 30)

(defn- tests [ds] (vec (db/state-json ds :fuel_tests)))
(defn- usual [ds] (db/state-json ds :fuel_usual))
(defn- restored "{id time}, the ids as strings: an own fuel's has a colon." [ds]
  (update-keys (db/state-json ds :fuel_restored) #(subs (str %) 1)))
(defn- weather-of [ds k] (get (db/state-json ds :fuel_weather) (keyword k)))

(defn- logs
  "What was eaten in the past year, and how the stomach was."
  [ds today]
  (for [{:keys [fuel_items] :as row}
        (db/query ds ["SELECT a.date, f.fuel_items, f.stomach, f.updated_at FROM activity_feedback f
                       JOIN activities a ON a.id = f.activity_id
                       WHERE f.stomach IS NOT NULL AND a.date >= ? AND a.date <= ?"
                      (season/add-days today -365) today])]
    {:date (:date row) :at (:updated_at row) :stomach (:stomach row) :items (some-> fuel_items json/read-str)}))

(defn- day-number [date] (.toEpochDay (java.time.LocalDate/parse date)))

(defn- context
  "What `fuel/plan` needs besides the session and the athlete."
  [ds today weather]
  (let [logs (logs ds today)
        {:keys [g date]} (usual ds)]
    {:weather  weather
     :tests    (tests ds)
     :used     (when g (fuel/practised {:g g :day (day-number date)}
                                       (map #(assoc % :day (day-number (:date %))) logs)
                                       (day-number today)))
     :verdicts (fuel/verdicts logs (restored ds))}))

(declare race-plan)

(defn session-plan
  "The plan for a planned workout, that of the race on its day, nil while the suggestions are off, for one that is over
  and when water is enough."
  [ds today id]
  (when-let [{:keys [date status]} (when (eating-data/on? ds) (plan/workout ds id))]
    (when (and (= "planned" status) (>= (compare date today) 0))
      (if (= date (:date (eating-data/race ds today)))
        (race-plan ds today)
        ;; the whole day, as a ride and the run after it count as one effort
        (let [n (season/days-between today date)
              s (some #(when (= id (:id %)) %)
                      (eating/during (peek (eating-data/sessions-from ds today (inc n)))))
              k (str "w" id)]
          (when s
            (some-> (fuel/plan s (eating-data/who ds today) (context ds today (weather-of ds k)))
                    (assoc :key k :date date))))))))

(defn race-plan
  "The plan for the goal race from two weeks before it; {:no-time true} when nobody knows how long it takes."
  [ds today]
  (when (eating-data/on? ds)
    (when-let [{:keys [in date title] :as race} (eating-data/race ds today)]
      (when (<= in race-days)
        (if (nil? (:min race))
          {:no-time true :title title :date date :race true}
          (some-> (fuel/plan race (eating-data/who ds today)
                             (assoc (context ds today (weather-of ds (str "race-" date))) :race? true))
                  (assoc :key (str "race-" date) :date date)))))))

(defn page
  "What the Eating page adds: the next long session of the week, the race, the sweat tests and the usual g an hour."
  [ds today]
  (let [ids (for [day  (eating-data/sessions-from ds today eating-data/days-ahead)
                  {:keys [id recorded]} day :when (and id (not recorded))] id)
        {:keys [g]} (usual ds)]
    {:next  (some #(let [p (session-plan ds today %)] (when-not (:race p) p)) ids)
     :race  (race-plan ds today)
     :usual g
     :used  (:used (context ds today nil))
     :tests (mapv #(assoc % :rate (/ (Math/round (* 100.0 (fuel/sweat-rate %))) 100.0)) (rseq (tests ds)))}))

(defn for-chat
  "The next long session's plan and the race's, in short and in English, for the coach's chat."
  [ds today]
  (let [{:keys [next race]} (page ds today)]
    (vec (for [{:keys [title date ml parts]} [next race] :when parts]
           {:session title :date date :drink_ml_per_hour ml
            :carbohydrate_g_per_hour (vec (keep :g parts))
            :packed (vec (for [part parts, {:keys [id n]} (:items (:pack part))]
                           (str n " x " (first (fuel/spoken [id])))))}))))

(defn with-choices
  "Activity `a` with :fuel_choices, what the athlete can tap as eaten, when it was long enough to eat during it."
  [ds today a]
  (let [[{:keys [kind per_hour]}] (when (eating-data/on? ds)
                                    (eating/during (eating-data/day-sessions (athlete/sport) [] [a])))
        athlete (when per_hour (eating-data/who ds today))]
    (cond-> a
      (and athlete (not (:words-only athlete))) (assoc :fuel_choices (fuel/choices athlete kind)))))

;; ---------------------------------------------------------------------------
;; What the athlete saves

(def ^:private problems
  {:numbers   (i18n/tk "Enter your weight before and after, and how long it took.")
   :weight    (i18n/tk "This weight can't be right. Enter it in kg.")
   :drunk     (i18n/tk "This amount to drink can't be right. Enter it in litres.")
   :too-short (i18n/tk "The test needs an hour or more, otherwise the scale isn't exact enough.")
   :weather   (i18n/tk "Choose how warm it was.")
   :rate      (i18n/tk "These numbers don't give a possible sweat rate. Check them once more.")})

(defn- add-test! [ds today t]
  (let [t (select-keys t [:before :after :drunk :urine :minutes :weather])]
    (when-let [p (fuel/test-problem t)] (throw (ex-info (i18n/t (problems p)) {:problem p})))
    (let [all (tests ds)
          t   (assoc t :id (inc (reduce max 0 (map :id all))) :date today)]
      (db/set-state! ds :fuel_tests (json/write-str (vec (take-last tests-kept (conj all t))))))))

(defn- set-weather! [ds today {:keys [key weather]}]
  (when-not (and (some #{weather} fuel/weathers) (re-matches #"race-\d{4}-\d\d-\d\d|w\d+" (str key)))
    (throw (ex-info "Unknown weather or session" {})))
  (let [open? (fn [k] (let [date (or (second (re-find #"race-(.+)" k))
                                       (:date (plan/workout ds (parse-long (subs k 1)))))]
                          (and date (>= (compare date today) 0))))
        saved (update-keys (db/state-json ds :fuel_weather) name)]
    (db/set-state! ds :fuel_weather
                   (json/write-str (into {} (filter (comp open? first)) (assoc saved key weather))))))

(defn save!
  "Saves what is given: {:usual g} or nil for unknown, {:weather {:key :weather}}, {:test {...}}, {:remove-test id},
  {:restore id} (a fuel that went badly may come back)."
  [ds today {:keys [usual weather test remove_test restore] :as request}]
  (when (contains? request :usual)
    (when-not (or (nil? usual) (some #{usual} fuel/usual-choices)) (throw (ex-info "Unknown amount" {})))
    (db/set-state! ds :fuel_usual (json/write-str (when usual {:g usual :date today}))))
  (when weather (set-weather! ds today weather))
  (when test (add-test! ds today test))
  (when remove_test (db/set-state! ds :fuel_tests (json/write-str (vec (remove #(= remove_test (:id %)) (tests ds))))))
  (when restore
    (when-not (and (string? restore) (<= (count restore) 100)) (throw (ex-info "Unknown food" {})))
    (db/set-state! ds :fuel_restored (json/write-str (assoc (restored ds) restore (str (java.time.Instant/now)))))))
