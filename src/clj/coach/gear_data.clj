(ns coach.gear-data
  "The DB glue of coach.gear: the athlete's bikes and shoes, their parts and jobs, and which activity was done with
  which. Everything shown is worked out from the activities on reading; only the assignment is stored per activity, so
  another default never changes older ones."
  (:require [clojure.string :as str]
            [coach.db :as db]
            [coach.gear :as gear]
            [coach.i18n :refer [t]]
            [coach.season :as season]
            [next.jdbc :as jdbc])
  (:import (java.time LocalDate LocalDateTime)
           (java.time.format DateTimeFormatter DateTimeParseException)
           (java.time.temporal ChronoUnit)))

(defn- now
  "Local date and time, as activities have it."
  []
  (.format (.truncatedTo (LocalDateTime/now) ChronoUnit/SECONDS) (DateTimeFormatter/ofPattern "yyyy-MM-dd'T'HH:mm:ss")))

(def ^:private beginning
  "The start of a gear's first pair of shoes: whatever is given to it counts, however old."
  "1970-01-01T00:00:00")

(defn- gears [ds] (db/query ds ["SELECT * FROM gear ORDER BY id"]))

(defn- rows!
  "Runs one statement that must change a row; else what it was for is gone."
  [ds sqlvec]
  (when (zero? (:next.jdbc/update-count (jdbc/execute-one! ds sqlvec)))
    (throw (ex-info (t "That gear is no longer there. Reload the page.") {}))))

;; ---------------------------------------------------------------------------
;; Which activity was done with which gear

(defn assign-new!
  "Gives every activity without gear the default of its day, if there was one. What is assigned stays, a choice of the
  athlete's (also \"none\") above all. Run after each sync and when a default is set. Returns how many it gave."
  [ds]
  (let [all   (gears ds)
        first-day (first (sort (keep :default_from all)))]
    (if-not first-day
      0
      (let [found (for [a (db/query ds ["SELECT a.id, a.sport, a.date FROM activities a
                                         LEFT JOIN activity_gear g ON g.activity_id = a.id
                                         WHERE g.activity_id IS NULL AND a.date >= ?" first-day])
                        :let [g (gear/gear-for a all)] :when g]
                    [(:id a) (:id g)])]
        (jdbc/with-transaction [tx ds]
          (doseq [[activity-id gear-id] found]
            (jdbc/execute! tx ["INSERT OR IGNORE INTO activity_gear (activity_id, gear_id) VALUES (?, ?)"
                               activity-id gear-id])))
        (count found)))))

(defn choose!
  "The athlete's choice for one activity: a gear's id, or nil for none."
  [ds activity-id gear-id]
  (let [a (first (db/query ds ["SELECT sport FROM activities WHERE id = ?" activity-id]))
        g (when gear-id (first (db/query ds ["SELECT kind FROM gear WHERE id = ?" gear-id])))]
    (when (or (nil? a) (and gear-id (or (nil? g) (not= (:kind g) (gear/kind (:sport a))))))
      (throw (ex-info (t "That gear doesn't fit this activity.") {:activity activity-id :gear gear-id})))
    (jdbc/execute! ds ["INSERT INTO activity_gear (activity_id, gear_id, by_hand) VALUES (?, ?, 1)
                        ON CONFLICT(activity_id) DO UPDATE SET gear_id = excluded.gear_id, by_hand = 1"
                       activity-id gear-id])))

(defn with-gear
  "`activities` with the id of the gear of each (:gear_id)."
  [ds activities]
  (let [ids  (map :id activities)
        used (when (seq ids)
               (into {} (map (juxt :activity_id :gear_id))
                     (db/query ds (into [(str "SELECT activity_id, gear_id FROM activity_gear WHERE activity_id IN ("
                                              (str/join "," (repeat (count ids) "?")) ")")]
                                        ids))))]
    (mapv #(assoc % :gear_id (get used (:id %))) activities)))

;; ---------------------------------------------------------------------------
;; What is shown

(defn- activities-of
  "Gear id -> its activities [{:at :km :s}]."
  [ds]
  (group-by :gear_id
            (db/query ds ["SELECT g.gear_id, replace(a.start_time_local, ' ', 'T') AS at,
                             coalesce(a.distance_m, 0) / 1000.0 AS km, coalesce(a.moving_s, a.duration_s, 0) AS s
                           FROM activity_gear g JOIN activities a ON a.id = g.activity_id
                           WHERE g.gear_id IS NOT NULL"])))

(defn- days-between [from to]
  (.between ChronoUnit/DAYS (LocalDate/parse (subs from 0 10)) (LocalDate/parse (subs to 0 10))))

(defn- used
  "A part's use so far, or until it ended: days, or the km before the app counted plus those of the activities that
  began in its time."
  [{:keys [unit base_km started_at ended_at]} acts today]
  (if (= "days" unit)
    (days-between started_at (or ended_at today))
    (transduce (comp (filter #(and (:at %) (<= (compare started_at (:at %)) 0)
                                   (or (nil? ended_at) (neg? (compare (:at %) ended_at)))))
                     (map :km))
               + base_km acts)))

(defn- same-item? [a b]
  (if (:item a) (= (:item a) (:item b)) (and (nil? (:item b)) (gear/same-name? (:name a) (:name b)))))

(defn- shown-part
  "A running part or job as the page shows it. `ended`: every ended one with its :used and :use."
  [{:keys [id item name model job unit low high last_check started_at base_km gear_id] :as part} use acts ended today]
  (let [job?      (= 1 job)
        km        (used part acts today)
        before    (filter #(same-item? part %) ended)
        published (when (= unit (:unit (gear/item item) "km")) (:range (gear/item item)))
        past      (when (and (not job?) (= "km" unit))
                    (for [e before :when (and (= 1 (:worn e)) (= use (:use e)))]
                      {:km (:used e) :same? (gear/same-name? model (:model e))}))
        own       (when (and low high) [low high])
        rng       (or own (some-> (gear/learned published past) gear/round-range))
        next-at   (when rng (gear/next-check rng last_check))
        mine      (filter #(= gear_id (:gear_id %)) before)]
    {:id id :gear_id gear_id :item item :name name :model model :job job? :unit unit
     :used km :low (first rng) :high (second rng) :own (some? own) :published published
     :last_check last_check :next next-at
     :state (gear/state rng km)
     :due (boolean (and next-at (>= km next-at)))
     :learned (when-not own (vec past))
     :started_on (when (and (not= beginning started_at) (zero? base_km)) (subs started_at 0 10))
     ;; the ones before on this gear, the newest first; of a job the days it was done
     :before (->> mine (sort-by :ended_at) reverse
                  (mapv #(-> (select-keys % [:model :used]) (assoc :worn (= 1 (:worn %))
                                                                   :ended_on (subs (:ended_at %) 0 10)))))}))

(defn overview
  "Everything the Gear page, Today and the choice of gear for an activity show."
  [ds today]
  (let [all   (gears ds)
        by-id (into {} (map (juxt :id identity)) all)
        acts  (activities-of ds)
        parts (filter #(by-id (:gear_id %)) (db/query ds ["SELECT * FROM gear_parts ORDER BY id"]))
        ended (for [p parts :when (:ended_at p)]
                (assoc p :used (used p (acts (:gear_id p)) today) :use (:use (by-id (:gear_id p)))))
        live  (group-by :gear_id (remove :ended_at parts))]
    {:gear (vec (for [{:keys [id kind name use base_km default_from default_to retired_at]} all]
                  {:id id :kind kind :name name :use use
                   :km (transduce (map :km) + base_km (acts id))
                   :hours (/ (transduce (map :s) + 0 (acts id)) 3600.0)
                   :default (boolean (and default_from (nil? default_to)))
                   :retired (some? retired_at)
                   :parts (mapv #(cond-> (shown-part % use (acts id) ended today)
                                   retired_at (assoc :due false))
                                (live id))}))
     ;; names typed before, offered when something is replaced or added
     :models (into (sorted-set) (comp (keep :model) (remove str/blank?)) parts)}))

;; ---------------------------------------------------------------------------
;; What the athlete changes

(defn- text [s] (some-> s str str/trim not-empty (as-> x (subs x 0 (min 80 (count x))))))

(defn- text! [s] (or (text s) (throw (ex-info (t "Enter a name.") {}))))

(defn- km! [v]
  (cond (nil? v) 0
        (and (number? v) (<= 0 v 1000000)) v
        :else (throw (ex-info (t "Enter the kilometres as a number, 0 or more.") {:km v}))))

(defn- parse-date [s] (try (str (LocalDate/parse s)) (catch DateTimeParseException _ nil)))

(defn- past-day! [s]
  (let [day (or (parse-date (str s)) (throw (ex-info (t "Not a date: {0}" s) {})))]
    (if (pos? (compare day (season/today))) (throw (ex-info (t "That day is still to come.") {:day day})) day)))

(defn- range!
  "[low high], both nil without a range of the athlete's own."
  [low high]
  (cond (and (nil? low) (nil? high)) [nil nil]
        (and (number? low) (number? high) (< 0 low high)) [low high]
        :else (throw (ex-info (t "The end of the range must be higher than the first check.") {:low low :high high}))))

(defn- use! [kind use]
  (if (gear/use-label kind use) use (throw (ex-info (t "Choose what it is used for.") {:kind kind :use use}))))

(defn- add-row! [ds {:keys [gear_id item name model job unit base_km started_at]}]
  (jdbc/execute! ds ["INSERT INTO gear_parts (gear_id, item, name, model, job, unit, base_km, started_at)
                      VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
                     gear_id item name model (if job 1 0) (or unit "km") (or base_km 0) started_at]))

(defn- end-default!
  "The default bike or pair ends on `day`; one that began then or later never was."
  [ds kind day]
  (doseq [{:keys [id default_from]} (filter #(and (:default_from %) (nil? (:default_to %)) (= kind (:kind %)))
                                            (gears ds))]
    (if (neg? (compare default_from day))
      (jdbc/execute! ds ["UPDATE gear SET default_to = ? WHERE id = ?" day id])
      (jdbc/execute! ds ["UPDATE gear SET default_from = NULL WHERE id = ?" id]))))

(defn- set-default!
  "From today on, new activities get this gear."
  [ds g]
  (let [today (season/today)]
    (end-default! ds (:kind g) today)
    (rows! ds ["UPDATE gear SET default_from = ?, default_to = NULL, retired_at = NULL WHERE id = ?" today (:id g)])))

(defn- get! [ds table id]
  (or (first (db/query ds [(str "SELECT * FROM " table " WHERE id = ?") id]))
      (throw (ex-info (t "That gear is no longer there. Reload the page.") {}))))

(defn- give-from!
  "The recorded activities that fit the gear, have none yet and are from `day` on become its own."
  [ds g day]
  (doseq [{:keys [id sport]} (db/query ds ["SELECT a.id, a.sport FROM activities a
                                            LEFT JOIN activity_gear x ON x.activity_id = a.id
                                            WHERE x.activity_id IS NULL AND a.date >= ?" day])
          :when (= (gear/default-kind sport) (:kind g))]
    (jdbc/execute! ds ["INSERT INTO activity_gear (activity_id, gear_id) VALUES (?, ?)" id (:id g)])))

(defn add!
  "A new bike or pair of shoes. `from`: the day from which recorded activities without gear count for it."
  [ds {:keys [kind name use model km from default]}]
  (when-not (gear/uses kind) (throw (ex-info (t "Choose a bike or shoes.") {:kind kind})))
  (let [name (text! name) use (use! kind use) km (km! km)
        from (past-day! (or from (season/today)))]
    (jdbc/with-transaction [tx ds]
      (jdbc/execute! tx ["INSERT INTO gear (kind, name, use, base_km, created_at) VALUES (?, ?, ?, ?, ?)"
                         kind name use km (now)])
      (let [id (:id (first (db/query tx ["SELECT last_insert_rowid() AS id"])))
            g  {:id id :kind kind :use use}]
        (when (= "shoes" kind)
          (add-row! tx {:gear_id id :item "shoes" :model (or (text model) name) :base_km km
                        :started_at beginning}))
        (give-from! tx g from)
        (when default (set-default! tx g))))
    (assign-new! ds)))

(defn change!
  "Changes a gear's :name or :use, makes it the :default, or :retired (true or false)."
  [ds id {:keys [name use default retired] :as changes}]
  (jdbc/with-transaction [tx ds]
    (let [g (get! tx "gear" id)]
      (when (contains? changes :name) (rows! tx ["UPDATE gear SET name = ? WHERE id = ?" (text! name) id]))
      (when (contains? changes :use)
        (rows! tx ["UPDATE gear SET use = ? WHERE id = ?" (use! (:kind g) use) id]))
      (when (contains? changes :retired)
        (rows! tx ["UPDATE gear SET retired_at = ? WHERE id = ?" (when retired (now)) id])
        (when (and retired (:default_from g) (nil? (:default_to g))) (end-default! tx (:kind g) (season/today))))
      (when default (set-default! tx (get! tx "gear" id)))))
  (assign-new! ds))

(defn delete!
  "Removes a gear with its parts and their history; its activities have none then."
  [ds id]
  (jdbc/with-transaction [tx ds]
    (rows! tx ["DELETE FROM gear WHERE id = ?" id])
    (jdbc/execute! tx ["DELETE FROM gear_parts WHERE gear_id = ?" id])
    (jdbc/execute! tx ["DELETE FROM activity_gear WHERE gear_id = ?" id])))

(defn add-part!
  "Adds a part or a job to a bike: an `item` of coach.gear/items, or one with a `name` of the athlete's. `km`: on it
  so far; `since`: the day it was done or fitted, for one that counts days."
  [ds gear-id {:keys [item name model job km since]}]
  (let [g     (get! ds "gear" gear-id)
        entry (when item (gear/item item))]
    (when (or (not= "bike" (:kind g)) (and item (or (nil? entry) (:shoes? entry))))
      (throw (ex-info (t "That can't be added here.") {:gear gear-id :item item})))
    (add-row! ds {:gear_id gear-id :item item :name (when-not item (text! name)) :model (text model)
                  :job (if item (:job? entry) job) :unit (:unit entry) :base_km (km! km)
                  :started_at (if (and since (= "days" (:unit entry)))
                                (str (past-day! since) "T00:00:00")
                                (now))})))

(defn- running! [ds id]
  (let [p (get! ds "gear_parts" id)]
    (when (:ended_at p) (throw (ex-info (t "That gear is no longer there. Reload the page.") {})))
    p))

(defn change-part!
  "The athlete's own range (both nil: the app's again), the unit of a job's, and the model."
  [ds id {:keys [low high unit model] :as changes}]
  (let [p          (running! ds id)
        [low high] (range! low high)
        unit       (if (and (= 1 (:job p)) (#{"km" "days"} unit)) unit (:unit p))]
    (rows! ds ["UPDATE gear_parts SET low = ?, high = ?, unit = ?, model = ?, last_check = ? WHERE id = ?"
               low high unit (if (contains? changes :model) (text model) (:model p))
               (when (= unit (:unit p)) (:last_check p)) id])))

(defn check!
  "The athlete looked: still good. The next check comes later (`gear/next-check`)."
  [ds id]
  (let [p (running! ds id)]
    (rows! ds ["UPDATE gear_parts SET last_check = ? WHERE id = ?"
               (used p (get (activities-of ds) (:gear_id p)) (season/today)) id])))

(defn replace!
  "Ends a part, `worn` out or for another reason, and starts the next of its kind at 0, a `model` of its own; for a job:
  it was done. A range of the athlete's own stays."
  [ds id {:keys [worn model]}]
  (jdbc/with-transaction [tx ds]
    (let [p   (running! tx id)
          at  (now)]
      (rows! tx ["UPDATE gear_parts SET ended_at = ?, worn = ? WHERE id = ?"
                 at (if (and worn (zero? (:job p))) 1 0) id])
      (jdbc/execute! tx ["INSERT INTO gear_parts (gear_id, item, name, model, job, unit, low, high, started_at)
                          VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)"
                         (:gear_id p) (:item p) (:name p) (if (= 1 (:job p)) (:model p) (text model)) (:job p) (:unit p)
                         (:low p) (:high p) at]))))

(defn delete-part!
  "Stops following a part or a job; the ones before it stay and go on teaching."
  [ds id]
  (when (= "shoes" (:item (running! ds id))) (throw (ex-info (t "That can't be removed.") {})))
  (rows! ds ["DELETE FROM gear_parts WHERE id = ?" id]))
