(ns coach.gear-data
  "The DB glue of coach.gear: the athlete's bikes, shoes and other things, their parts and jobs, and which activity was
  done with which. Everything shown is worked out from the activities on reading; only the assignment is stored per
  activity, so another default never changes older ones."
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
  "The start of a gear's first pair of shoes, or of a thing itself: whatever is given to it counts, however old."
  "1970-01-01T00:00:00")

(defn- gears [ds] (db/query ds ["SELECT * FROM gear ORDER BY id"]))

(defn- rows!
  "Runs one statement that must change a row; else what it was for is gone."
  [ds sqlvec]
  (when (zero? (:next.jdbc/update-count (jdbc/execute-one! ds sqlvec)))
    (throw (ex-info (t "That gear is no longer there. Reload the page.") {}))))

;; ---------------------------------------------------------------------------
;; Which activity was done with which gear

(defn- add-thing!
  "Counts an activity for another thing, unless the athlete said it wasn't used."
  [ds activity-id gear-id]
  (jdbc/execute! ds ["INSERT OR IGNORE INTO activity_things (activity_id, gear_id) VALUES (?, ?)" activity-id gear-id]))

(defn assign-new!
  "Gives every activity without a bike or shoes the default of its day, if there was one, and each other thing that
  counts by itself the activities it has no answer for. What is assigned stays, a choice of the athlete's (also
  \"none\") above all. Run after each sync and when a default is set. Returns how many activities got a bike or shoes."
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
                               activity-id gear-id]))
          (when (some #(= "other" (:kind %)) all)
            (doseq [a (db/query tx ["SELECT id, sport, date FROM activities WHERE date >= ?" first-day])
                    g (gear/things-for a all)]
              (add-thing! tx (:id a) (:id g)))))
        (count found)))))

(defn choose!
  "The athlete's choice for one activity: the id of its bike or shoes, or nil for none; or another thing's id and
  whether it was `used` (default yes)."
  [ds activity-id gear-id & [used]]
  (let [a      (first (db/query ds ["SELECT sport FROM activities WHERE id = ?" activity-id]))
        g      (when gear-id (first (db/query ds ["SELECT kind, use FROM gear WHERE id = ?" gear-id])))
        thing? (= "other" (:kind g))]
    (when (or (nil? a)
              (and gear-id (not (if thing?
                                  (or (false? used) (gear/thing-fits? (:use g) (:sport a)))
                                  (and g (= (:kind g) (gear/kind (:sport a))))))))
      (throw (ex-info (t "That gear doesn't fit this activity.") {:activity activity-id :gear gear-id})))
    (if thing?
      (jdbc/execute! ds ["INSERT INTO activity_things (activity_id, gear_id, used) VALUES (?, ?, ?)
                          ON CONFLICT(activity_id, gear_id) DO UPDATE SET used = excluded.used"
                         activity-id gear-id (if (false? used) 0 1)])
      (jdbc/execute! ds ["INSERT INTO activity_gear (activity_id, gear_id, by_hand) VALUES (?, ?, 1)
                          ON CONFLICT(activity_id) DO UPDATE SET gear_id = excluded.gear_id, by_hand = 1"
                         activity-id gear-id]))))

(defn with-gear
  "`activities` with the id of the bike or shoes of each (:gear_id) and those of the other things used (:things)."
  [ds activities]
  (let [ids    (map :id activities)
        rows   (fn [table more]
                 (when (seq ids)
                   (db/query ds (into [(str "SELECT activity_id, gear_id FROM " table " WHERE activity_id IN ("
                                            (str/join "," (repeat (count ids) "?")) ")" more)]
                                      ids))))
        used   (into {} (map (juxt :activity_id :gear_id)) (rows "activity_gear" ""))
        things (group-by :activity_id (rows "activity_things" " AND used = 1"))]
    (mapv #(assoc % :gear_id (get used (:id %)) :things (mapv :gear_id (things (:id %)))) activities)))

;; ---------------------------------------------------------------------------
;; What is shown

(defn- activities-of
  "Gear id -> its activities [{:at :km :s}]."
  [ds]
  (group-by :gear_id
            (db/query ds ["SELECT g.gear_id, replace(a.start_time_local, ' ', 'T') AS at,
                             coalesce(a.distance_m, 0) / 1000.0 AS km, coalesce(a.moving_s, a.duration_s, 0) AS s
                           FROM (SELECT activity_id, gear_id FROM activity_gear WHERE gear_id IS NOT NULL
                                 UNION ALL SELECT activity_id, gear_id FROM activity_things WHERE used = 1) g
                           JOIN activities a ON a.id = g.activity_id"])))

(defn- days-between [from to]
  (.between ChronoUnit/DAYS (LocalDate/parse (subs from 0 10)) (LocalDate/parse (subs to 0 10))))

(defn- used
  "A part's use so far, or until it ended: days, or the km (or hours) before the app counted plus those of the
  activities that began in its time. Days end when its gear is `retired`."
  [{:keys [unit base_km started_at ended_at retired]} acts today]
  (if (= "days" unit)
    (days-between started_at (or ended_at retired today))
    (transduce (comp (filter #(and (:at %) (<= (compare started_at (:at %)) 0)
                                   (or (nil? ended_at) (neg? (compare (:at %) ended_at)))))
                     (map (if (= "hours" unit) #(/ (:s %) 3600.0) :km)))
               + base_km acts)))

(defn- same-item?
  "Whether `b` is the same kind of part or job as `a`, whatever it was counted in. Two other things, or their parts,
  have nothing in common unless they are the same model."
  [a b]
  (and (= (:kind a) (:kind b))
       (= (:item a) (:item b))
       (or (some? (:item a)) (gear/same-name? (:name a) (:name b)))
       (or (not= "other" (:kind a)) (= (:gear_id a) (:gear_id b)) (gear/same-name? (:model a) (:model b)))))

(defn- shown-part
  "A running part or job as the page shows it. `ended`: every ended one with its :used, and the
  :use and :kind of its gear, as `part` has them."
  [{:keys [id item name model job unit low high last_check started_at base_km gear_id use] :as part} acts ended today]
  (let [job?      (= 1 job)
        use-now   (used part acts today)
        before    (filter #(same-item? part %) ended)
        published (when (= unit (:unit (gear/item item) "km")) (:range (gear/item item)))
        past      (when-not job?
                    (for [e before :when (and (= 1 (:worn e)) (= use (:use e)) (= unit (:unit e)))]
                      {:km (:used e) :same? (gear/same-name? model (:model e))}))
        own       (when (and low high) [low high])
        rng       (or own (some-> (gear/learned published past) gear/round-range))
        next-at   (when rng (gear/next-check rng last_check))
        mine      (filter #(= gear_id (:gear_id %)) before)]
    {:id id :gear_id gear_id :item item :name name :model model :job job? :unit unit
     :used use-now :low (first rng) :high (second rng) :own (some? own) :published published
     :last_check last_check :next next-at
     :state (gear/state rng use-now)
     :due (boolean (and next-at (>= use-now next-at)))
     :learned (when-not own (vec past))
     :started_on (when (and (not= beginning started_at) (zero? base_km)) (subs started_at 0 10))
     ;; the ones before on this gear, the newest first; of a job the days it was done
     :before (->> mine (sort-by :ended_at) reverse
                  (mapv #(-> (select-keys % [:model :used :unit]) (assoc :worn (= 1 (:worn %))
                                                                   :ended_on (subs (:ended_at %) 0 10)))))}))

(defn overview
  "Everything the Gear page, Today and the choice of gear for an activity show."
  [ds today]
  (let [all   (gears ds)
        by-id (into {} (map (juxt :id identity)) all)
        acts  (activities-of ds)
        parts (for [p (db/query ds ["SELECT * FROM gear_parts ORDER BY id"]) :let [g (by-id (:gear_id p))] :when g]
                (assoc p :use (:use g) :kind (:kind g) :retired (:retired_at g)))
        ended (for [p parts :when (:ended_at p)]
                (assoc p :used (used p (acts (:gear_id p)) today)))
        ;; the shoes or the thing itself first, also after a replacement
        live  (group-by :gear_id (sort-by #(if (gear/itself? %) 0 1) (remove :ended_at parts)))]
    {:gear (vec (for [{:keys [id kind name use base_km retired_at] :as g} all]
                  {:id id :kind kind :name name :use use
                   :km (transduce (map :km) + base_km (acts id))
                   :hours (/ (transduce (map :s) + 0 (acts id)) 3600.0)
                   :default (gear/default? g)
                   :retired (some? retired_at)
                   :parts (mapv #(cond-> (shown-part % (acts id) ended today)
                                   (= "whole" (:item %)) (assoc :name name)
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
        :else (throw (ex-info (t "Enter a number, 0 or more.") {:km v}))))

(defn- parse-date [s] (try (str (LocalDate/parse s)) (catch DateTimeParseException _ nil)))

(defn- past-day! [s]
  (let [day (or (parse-date (str s)) (throw (ex-info (t "Not a date: {0}" s) {})))]
    (if (pos? (compare day (season/today))) (throw (ex-info (t "That date is in the future.") {:day day})) day)))

(defn- range!
  "[low high], both nil without a range of the athlete's own."
  [low high]
  (cond (and (nil? low) (nil? high)) [nil nil]
        (and (number? low) (number? high) (< 0 low high)) [low high]
        :else (throw (ex-info (t "The range must end after the first check.") {:low low :high high}))))

(defn- use! [kind use]
  (if (gear/use-label kind use) use (throw (ex-info (t "Choose how you use it.") {:kind kind :use use}))))

(defn- unit! [unit]
  (cond (nil? unit) "km" (gear/units unit) unit :else (throw (ex-info (t "Choose what to count.") {:unit unit}))))

(defn- add-row! [ds {:keys [gear_id item name model job unit base_km started_at]}]
  (jdbc/execute! ds ["INSERT INTO gear_parts (gear_id, item, name, model, job, unit, base_km, started_at)
                      VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
                     gear_id item name model (if job 1 0) (or unit "km") (or base_km 0) started_at]))

(defn- end-default!
  "New activities stop going to those of the gears `gs` that got them, on `day`; one that began then or
  later never was."
  [ds gs day]
  (doseq [{:keys [id default_from]} (filter gear/default? gs)]
    (if (neg? (compare default_from day))
      (jdbc/execute! ds ["UPDATE gear SET default_to = ? WHERE id = ?" day id])
      (jdbc/execute! ds ["UPDATE gear SET default_from = NULL WHERE id = ?" id]))))

(defn- set-default!
  "From today on, new activities get this gear: instead of the default bike or pair until now, or, for another thing,
  besides all else. Set again on the day it was given up, as after a slip, it goes on as if it hadn't been."
  [ds g]
  (when-not (gear/default? g)
    (when-not (= "other" (:kind g))
      (end-default! ds (filter #(= (:kind g) (:kind %)) (gears ds)) (season/today)))
    (rows! ds ["UPDATE gear SET default_from = ?, default_to = NULL, retired_at = NULL WHERE id = ?"
               (if (= (season/today) (:default_to g)) (:default_from g) (season/today)) (:id g)])))

(defn- get! [ds table id]
  (or (first (db/query ds [(str "SELECT * FROM " table " WHERE id = ?") id]))
      (throw (ex-info (t "That gear is no longer there. Reload the page.") {}))))

(defn- give-from!
  "The recorded activities from `day` on that fit the gear become its own: for a bike or shoes, those
  that have none, unless the athlete chose none."
  [ds g day]
  (if (= "other" (:kind g))
    (doseq [{:keys [id sport]} (db/query ds ["SELECT id, sport FROM activities WHERE date >= ?" day])
            :when (gear/thing-counts? (:use g) sport)]
      (add-thing! ds id (:id g)))
    (doseq [{:keys [id sport]} (db/query ds ["SELECT a.id, a.sport FROM activities a
                                              LEFT JOIN activity_gear x ON x.activity_id = a.id
                                              WHERE x.gear_id IS NULL AND coalesce(x.by_hand, 0) = 0
                                                AND a.date >= ?" day])
            :when (= (gear/default-kind sport) (:kind g))]
      (jdbc/execute! ds ["INSERT INTO activity_gear (activity_id, gear_id) VALUES (?, ?)
                          ON CONFLICT(activity_id) DO UPDATE SET gear_id = excluded.gear_id" id (:id g)]))))

(defn add!
  "A new bike, pair of shoes or other thing (:kind \"other\", counted in `unit`). `from`: the day from which recorded
  activities count for it, or since when it is in use if days are counted."
  [ds {:keys [kind name use model km from default unit]}]
  (when-not (gear/uses kind) (throw (ex-info (t "Choose a bike, shoes or something else.") {:kind kind})))
  (let [name (text! name) use (use! kind use) km (km! km)
        from (past-day! (or from (season/today))) unit (unit! unit)]
    (jdbc/with-transaction [tx ds]
      (jdbc/execute! tx ["INSERT INTO gear (kind, name, use, base_km, created_at) VALUES (?, ?, ?, ?, ?)"
                         kind name use (if (= "km" unit) km 0) (now)])
      (let [id (:id (first (db/query tx ["SELECT last_insert_rowid() AS id"])))
            g  {:id id :kind kind :use use}]
        (when (= "shoes" kind)
          (add-row! tx {:gear_id id :item "shoes" :model (or (text model) name) :base_km km
                        :started_at beginning}))
        (when (= "other" kind)
          (add-row! tx {:gear_id id :item "whole" :model (text model) :unit unit :base_km km
                        :started_at (if (= "days" unit) (str from "T00:00:00") beginning)}))
        (give-from! tx g from)
        (when default (set-default! tx g))))
    (assign-new! ds)))

(defn change!
  "Changes a gear's :name or :use, makes it the :default (false: no longer), or :retired (true or false)."
  [ds id {:keys [name use default retired] :as changes}]
  (jdbc/with-transaction [tx ds]
    (let [g (get! tx "gear" id)]
      (when (contains? changes :name) (rows! tx ["UPDATE gear SET name = ? WHERE id = ?" (text! name) id]))
      (when (contains? changes :use)
        (rows! tx ["UPDATE gear SET use = ? WHERE id = ?" (use! (:kind g) use) id]))
      (when (contains? changes :retired)
        (rows! tx ["UPDATE gear SET retired_at = ? WHERE id = ?" (when retired (now)) id])
        (when retired (end-default! tx [g] (season/today))))
      (when (false? default) (end-default! tx [g] (season/today)))
      (when default (set-default! tx (get! tx "gear" id)))))
  (assign-new! ds))

(defn delete!
  "Removes a gear with its parts and their history; its activities have none then."
  [ds id]
  (jdbc/with-transaction [tx ds]
    (rows! tx ["DELETE FROM gear WHERE id = ?" id])
    (jdbc/execute! tx ["DELETE FROM gear_parts WHERE gear_id = ?" id])
    ;; a row still: else the next sync would give them to the default. Not by_hand, so gear added again gets them
    (jdbc/execute! tx ["UPDATE activity_gear SET gear_id = NULL, by_hand = 0 WHERE gear_id = ?" id])
    (jdbc/execute! tx ["DELETE FROM activity_things WHERE gear_id = ?" id])))

(defn add-part!
  "Adds a part or a job: to a bike an `item` of coach.gear/items, to any gear one with a `name` of the athlete's,
  counted in `unit`. `km`: on it so far, in that unit; `since`: the day it was done or fitted, for one that counts
  days."
  [ds gear-id {:keys [item name model job km since unit]}]
  (let [g     (get! ds "gear" gear-id)
        entry (when item (gear/item item))
        unit  (if item (:unit entry "km") (unit! unit))]
    (when (and item (or (not= "bike" (:kind g)) (nil? entry) (:itself? entry)))
      (throw (ex-info (t "That can't be added here.") {:gear gear-id :item item})))
    (add-row! ds {:gear_id gear-id :item item :name (when-not item (text! name)) :model (text model)
                  :job (if item (:job? entry) job) :unit unit :base_km (km! km)
                  :started_at (if (and since (= "days" unit))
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
        unit       (if (and (= 1 (:job p)) unit) (unit! unit) (:unit p))
        ;; km before the app counted aren't hours
        base       (if (and (not= unit (:unit p)) (some #{"hours"} [unit (:unit p)])) 0 (:base_km p))]
    (rows! ds ["UPDATE gear_parts SET low = ?, high = ?, unit = ?, base_km = ?, model = ?, last_check = ? WHERE id = ?"
               low high unit base (if (contains? changes :model) (text model) (:model p))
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
  (when (gear/itself? (running! ds id)) (throw (ex-info (t "That can't be removed.") {})))
  (rows! ds ["DELETE FROM gear_parts WHERE id = ?" id]))
