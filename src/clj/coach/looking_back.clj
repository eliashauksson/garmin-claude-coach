(ns coach.looking-back
  "DB glue for looking back at past activities: keeps the climbs, routes and best efforts up to date (`update!`, after
  each sync) and answers what the activity page and More › Looking back ask. The rules are in `coach.repeats` and
  `coach.efforts`.

  Every recording is looked at once per `repeats/version`, and again when its sport is corrected. `name-places!` names
  the climbs and routes after the map; for that Overpass is asked for whole map tiles (`coach.map-names`), and nothing
  else leaves the machine."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.context :as context]
            [coach.db :as db]
            [coach.deleted :as deleted]
            [coach.efforts :as efforts]
            [coach.i18n :as i18n]
            [coach.laps :as laps]
            [coach.map-names :as map-names]
            [coach.naming :as naming]
            [coach.repeats :as repeats]
            [coach.season :as season]
            [coach.snow :as snow]
            [coach.sport :as sport]
            [coach.track :as track]
            [next.jdbc :as jdbc])
  (:import (java.text Normalizer Normalizer$Form)))

;; ---------------------------------------------------------------------------
;; Lines and places in the database

(def ^:private scales "What a channel of a line is multiplied with to be stored as whole numbers."
  {:lat 1e5 :lon 1e5 :alt 10.0 :hr 10.0 :t 10.0})

(defn- pack-line [line]
  (db/pack (into {} (for [[k xs] line :when xs] [k (mapv #(Math/round (* (double %) (double (scales k)))) xs)]))))

(defn- unpack-line [b]
  (into {} (for [[k xs] (db/unpack b)]
             [k (into (vector-of :double) (map #(/ (double %) (double (scales k)))) xs)])))

(defn- line-of [ds activity-id]
  (some-> (db/query ds ["SELECT data FROM activity_lines WHERE activity_id = ?" activity-id]) first :data unpack-line))

(defn- box-of [{:keys [south north west east]}] [south north west east])

(def ^:private cached-lines "How many lines a round keeps unpacked, about 30 KB each." 2500)

(defn- line-cache
  "(fn [activity-id]) to its line, keeping the last ones: a round compares each recording with many."
  [ds]
  (let [cache (atom {})]
    (fn [id]
      (or (get @cache id)
          (let [l (line-of ds id)]
            (swap! cache #(assoc (if (< (count %) cached-lines) % {}) id l))
            l)))))

;; ---------------------------------------------------------------------------
;; Finding climbs and routes

(def ^:private listed-from "A climb or route is listed once it was done this many times." 3)

(def ^:private gap-steps "Into how many even steps the way is cut to lay two times side by side." 40)

(defn- along
  "The seconds since the start at even steps along the stretch."
  [{:keys [t]} [i j]]
  (mapv (fn [k] (let [x (+ i (* (- j i) (/ k (double gap-steps))))
                      a (min (dec j) (long (Math/floor x)))]
                  (/ (Math/round (* 10 (- (+ (t a) (* (- x a) (- (t (inc a)) (t a)))) (t i)))) 10.0)))
        (range (inc gap-steps))))

(defn- save-effort! [ds place-id activity-id line [i j :as stretch] aligned?]
  (let [{:keys [start sec hr]} (repeats/effort line stretch)]
    (jdbc/execute! ds ["INSERT OR REPLACE INTO place_efforts
                          (place_id, activity_id, first_point, last_point, start_s, sec, hr, along)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
                       place-id activity-id i j start sec hr (when aligned? (json/write-str (along line stretch)))])))

(defn- insert-place! [ds {:keys [kind family line full]}]
  (let [[s n w e] (repeats/box line)]
    (:id (first (db/query ds ["INSERT INTO places
                                 (kind, family, points, full_points, south, north, west, east, data, created_at)
                               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id"
                              kind family (count (:lat line)) full s n w e (pack-line line)
                              (str (java.time.Instant/now))])))))

(defn- lines-near
  "The ids of the lines of a family that come near a box."
  [ds family box]
  (->> (db/query ds [(str "SELECT activity_id, south, north, west, east FROM activity_lines WHERE family = ? AND "
                          (deleted/kept "activity_lines.activity_id") " ORDER BY activity_id") family])
       (filter #(repeats/boxes-meet? box (box-of %)))
       (mapv :activity_id)))

(def ^:private place-lines "The lines of the places used last, by [id created_at points]: unpacking them takes longest."
  (context/per-athlete-atom {}))

(defn- with-line [{:keys [id created_at points data] :as place}]
  (let [k    [id created_at points]
        line (or (get @place-lines k)
                 (let [l (unpack-line data)]
                   (swap! place-lines #(assoc (if (< (count %) 100) % {}) k l))
                   l))]
    (assoc place :line line)))

(defn- places-near [ds kind family box]
  (->> (db/query ds ["SELECT * FROM places WHERE kind = ? AND family = ? ORDER BY id" kind family])
       (filter #(repeats/boxes-meet? box (box-of %)))
       (mapv with-line)))

(defn- climbed
  "The stretches where a recording went up `climb`, without those of a lift."
  [climb line]
  (let [up (repeats/gain climb [0 (dec (count (:lat climb)))])]
    (filterv #(repeats/climbable? up (:sec (repeats/effort line %))) (repeats/passes climb line))))

(defn- time-climb!
  "Stores the times of these activities on a climb, instead of those it had. Returns how many."
  [ds line-for place-id climb ids]
  (jdbc/execute! ds ["DELETE FROM place_efforts WHERE place_id = ?" place-id])
  (reduce (fn [n id]
            (let [line (line-for id) ps (climbed climb line)]
              (run! #(save-effort! ds place-id id line % true) ps)
              (+ n (count ps))))
          0 ids))

(defn- retrim!
  "A recording that shares most of a known climb but joins or leaves it elsewhere: cuts the climb to what they share
  and times everyone again. Returns its id when it did."
  [ds line-for {:keys [id line full_points family]} other]
  (when-let [stretch (repeats/shared line other)]
    (let [[i j :as cut] (repeats/trimmed line [stretch])]
      ;; `trimmed` keeps 80 % of what it is given; here that would add up from one recording to the next
      (when (and (not= cut [0 (dec (count (:lat line)))]) (>= (inc (- j i)) (* 0.8 full_points)))
        (let [climb     (repeats/part line cut)
              [s n w e] (repeats/box climb)]
          (jdbc/execute! ds ["UPDATE places SET map_version = NULL, points = ?, south = ?, north = ?, west = ?,
                              east = ?, data = ? WHERE id = ?"
                             (count (:lat climb)) s n w e (pack-line climb) id])
          (time-climb! ds line-for id climb (lines-near ds family [s n w e]))
          id)))))

(defn- known-climb?
  "Whether a place already is this climb, or nearly."
  [ds family climb]
  (some #(repeats/covers? (:line %) climb) (places-near ds "climb" family (repeats/box climb))))

(defn- twins-of [climb others]
  (filter #(and (not= (:id climb) (:id %)) (repeats/covers? (:line %) (:line climb))) others))

(defn- drop-twins!
  "After cutting a climb: when another one is now nearly the same, one of them goes. One with a name never does; one
  the athlete can see stays rather than a hidden one, then the shorter one. More recordings go up all of the shorter
  one, so its way and times are kept."
  [ds family place-id]
  (when-let [row (first (db/query ds ["SELECT * FROM places WHERE id = ?" place-id]))] ; not gone as a twin itself
    (let [me    (with-line row)
          twins (twins-of me (places-near ds "climb" family (box-of row)))
          rank  #(cond (pos? (:hidden %)) 2 (:name %) 0 :else 1)
          [stays & others] (sort-by (juxt rank :points :id) (cons me twins))
          goes  (remove :name others)
          best  (first (sort-by :points goes))]
      (when (and best (< (:points best) (:points stays)))
        (jdbc/execute! ds ["DELETE FROM place_efforts WHERE place_id = ?" (:id stays)])
        (jdbc/execute! ds ["UPDATE place_efforts SET place_id = ? WHERE place_id = ?" (:id stays) (:id best)])
        (jdbc/execute! ds ["UPDATE places SET (points, full_points, south, north, west, east, data, map_version) =
                              (SELECT points, full_points, south, north, west, east, data, NULL
                               FROM places WHERE id = ?)
                            WHERE id = ?" (:id best) (:id stays)]))
      (doseq [{:keys [id]} goes
              table ["place_efforts WHERE place_id" "places WHERE id"]]
        (jdbc/execute! ds [(str "DELETE FROM " table " = ?") id])))))

(defn- match-climbs! [ds line-for id family line]
  (let [known (places-near ds "climb" family (repeats/box line))
        cut   (keep (fn [{climb :line place-id :id :as place}]
                      (if-let [ps (seq (climbed climb line))]
                        (run! #(save-effort! ds place-id id line % true) ps)
                        (retrim! ds line-for place line)))
                    known)]
    (run! #(drop-twins! ds family %) (vec cut)))
  (doseq [stretch (repeats/climbs line)
          :let [climb (repeats/part line stretch)
                box   (repeats/box climb)]
          :when (not (known-climb? ds family climb))
          :let [others (remove #{id} (lines-near ds family box))
                shares (into {} (keep (fn [o] (some->> (repeats/shared climb (line-for o)) (vector o)))) others)]
          ;; up it again in the same outing needs no other recording
          :when (or (seq shares) (>= (count (climbed climb line)) 2))
          :let [cut  (if (seq shares) (repeats/part climb (repeats/trimmed climb (vals shares))) climb)]
          ;; a longer way up is often cut to a climb that is known
          :when (not (known-climb? ds family cut))
          :let [done (filterv #(seq (climbed cut (line-for %))) others)]
          ;; twice in one recording is a climb done again too
          :when (>= (+ (count done) (count (climbed cut line))) 2)]
    (let [place-id (insert-place! ds {:kind "climb" :family family :line cut :full (count (:lat climb))})]
      (time-climb! ds line-for place-id cut (conj done id)))))

(defn- same-box? [a b] (every? #(< (abs %) 0.002) (map - a b)))

(defn- route-effort! [ds place-id id line reference]
  (let [start (fn [{:keys [lat lon]}] [(first lat) (first lon)])]
    (save-effort! ds place-id id line [0 (dec (count (:lat line)))]
                  (< (track/metres-between (start line) (start reference)) (* 2 repeats/near-m)))))

(defn- match-route! [ds line-for id family line]
  (let [n     (count (:lat line))
        box   (repeats/box line)
        like? #(and (repeats/same-length? n (:points %)) (same-box? box (box-of %)))]
    (if-let [route (first (filter #(repeats/same-route? (:line %) line)
                                  (filter like? (places-near ds "route" family box))))]
      (route-effort! ds (:id route) id line (:line route))
      (when-let [other (->> (db/query ds [(str "SELECT activity_id, points, south, north, west, east
                                                FROM activity_lines l
                                                WHERE family = ? AND activity_id <> ? AND NOT EXISTS
                                                  (SELECT 1 FROM place_efforts e JOIN places p ON p.id = e.place_id
                                                   WHERE e.activity_id = l.activity_id AND p.kind = 'route') AND "
                                               (deleted/kept "l.activity_id") " ORDER BY activity_id") family id])
                            (filter like?)
                            (map :activity_id)
                            (filter #(repeats/same-route? (line-for %) line))
                            first)]
        (let [first-line (line-for other)
              place-id   (insert-place! ds {:kind "route" :family family :line first-line
                                             :full (count (:lat first-line))})]
          (route-effort! ds place-id other first-line first-line)
          (route-effort! ds place-id id line first-line))))))

(defn look-at!
  "Finds the best efforts of one activity, and its climbs and routes among those looked at before."
  [ds line-for {:keys [id sport]}]
  (let [stream (db/load-stream ds id)
        family (repeats/family sport)
        line   (when family (repeats/line stream))
        best   (efforts/best sport stream)]
    (jdbc/with-transaction [tx ds]
      (jdbc/execute! tx ["DELETE FROM activity_lines WHERE activity_id = ?" id])
      (jdbc/execute! tx ["DELETE FROM place_efforts WHERE activity_id = ?" id])
      (when line
        (let [[s n w e] (repeats/box line)
              packed    (pack-line line)
              line      (unpack-line packed)] ; as the others will see it
          (jdbc/execute! tx ["INSERT INTO activity_lines (activity_id, family, points, south, north, west, east, data)
                              VALUES (?, ?, ?, ?, ?, ?, ?, ?)" id family (count (:lat line)) s n w e packed])
          (let [line-for #(if (= id %) line (line-for %))]
            (match-climbs! tx line-for id family line)
            (match-route! tx line-for id family line))))
      (jdbc/execute! tx ["UPDATE activity_metrics SET efforts = ?, efforts_checked = ?, efforts_sport = ? WHERE activity_id = ?"
                         (when (seq best) (json/write-str best)) repeats/version sport id]))))

;; ---------------------------------------------------------------------------
;; Keeping up

(defn- pending
  "The activities with a recording that this version hasn't looked at, or not as the sport they are now (corrected in
  Garmin Connect), oldest first."
  [ds]
  (db/query ds ["SELECT a.id, a.sport FROM activities a
                 JOIN activity_metrics m ON m.activity_id = a.id
                 JOIN activity_streams s ON s.activity_id = a.id AND s.data IS NOT NULL
                 WHERE m.efforts_checked IS NULL OR m.efforts_checked < ? OR m.efforts_sport IS NOT a.sport
                 ORDER BY a.start_time_local, a.id" repeats/version]))

(defn- forget-old-version!
  "Before a new version looks at everything again: what the old one found goes, except places the athlete named or hid.
  They stay as they were and get new times."
  [ds]
  (when (not= (str repeats/version) (db/get-state ds :repeats_version))
    (jdbc/with-transaction [tx ds]
      ;; a hidden copy of a climb still in the list would hide that one too, as it would count as known
      (doseq [{:keys [id family] :as p} (db/query tx ["SELECT * FROM places
                                                       WHERE kind = 'climb' AND hidden = 1 AND name IS NULL"])
              :when (some (comp zero? :hidden) (twins-of (with-line p) (places-near tx "climb" family (box-of p))))]
        (jdbc/execute! tx ["DELETE FROM places WHERE id = ?" id]))
      (doseq [sql ["DELETE FROM place_efforts" "DELETE FROM activity_lines"
                   "DELETE FROM places WHERE name IS NULL AND hidden = 0"]]
        (jdbc/execute! tx [sql])))
    (db/set-state! ds :repeats_version (str repeats/version))))

(defonce ^:private running (context/per-athlete-atom nil)) ; nil, :running or :again

(defn updating? [] (some? @running))

(defn update!
  "Looks at the activities not looked at yet, in the caller's thread. A second call while one runs only makes
  that one go round again. Returns how many it looked at, nil when another one does it."
  [ds]
  (let [[old _] (swap-vals! running #(if % :again :running))]
    (when-not old
      (try
        (forget-old-version! ds)
        (loop [n 0]
          (reset! running :running)
          (let [todo     (pending ds)
                line-for (line-cache ds)]
            (doseq [{:keys [id sport] :as a} todo]
              (try (look-at! ds line-for a)
                   ;; the database was busy, say: the next sync tries again
                   (catch java.sql.SQLException e
                     (println "Looking back: activity" id "not stored:" (ex-message e)))
                   (catch Exception e
                     ;; marked all the same, or it would be tried again after every sync
                     (println "Looking back: activity" id "failed:" (ex-message e))
                     (jdbc/execute! ds ["UPDATE activity_metrics SET efforts_checked = ?, efforts_sport = ? WHERE activity_id = ?"
                                        repeats/version sport id]))))
            (if (= :again @running) (recur (+ n (count todo))) (+ n (count todo)))))
        (finally (reset! running nil))))))

(def ^:private patience "Without the internet each question takes a minute to fail." 3)

(defn name-places!
  "Names the climbs and routes that are listed after the places on the map around them (`coach.naming`). What the
  athlete called one stays. Where the map doesn't answer they keep the names they had and are tried again
  the next time; after `patience` failures the rest waits too. Returns how many it named, or throws the last failure."
  [ds]
  (loop [n 0 failures 0 failure nil [{:keys [id kind] :as p} & more]
          (db/query ds ["SELECT * FROM places p WHERE (map_version IS NULL OR map_version < ?)
                           AND (SELECT COUNT(*) FROM place_efforts e WHERE e.place_id = p.id) >= ? ORDER BY id"
                        naming/version listed-from])]
    (if (or (nil? p) (= patience failures))
      (if failure (throw failure) n)
      (let [failed (try
                     (let [{:keys [line]} (with-line p)
                           words ((if (= "climb" kind) naming/climb naming/route) line (map-names/around (box-of p)))]
                       (jdbc/execute! ds ["UPDATE places SET map_name = ?, map_version = ? WHERE id = ? AND points = ?"
                                          (some-> words json/write-str) naming/version id (:points p)])
                       nil)
                     (catch Exception e e))]
        (if failed (recur n (inc failures) failed more) (recur (inc n) failures failure more))))))

;; ---------------------------------------------------------------------------
;; Places

(defn- thumbnail
  "A track for a small picture: about 60 points at most."
  [points]
  (let [n (count points)]
    (when (> n 1)
      (track/encode (conj (vec (take-nth (max 1 (quot n 60)) (butlast points))) (last points))))))

(defn- place-line [line] (map vector (:lat line) (:lon line)))

(defn- efforts-of
  "Every time on the places (all, or one), by place, oldest first."
  [ds & [place-id]]
  (->> (db/query ds (cond-> [(str "SELECT e.place_id, e.activity_id, e.first_point, e.start_s, e.sec, e.hr, "
                                  (if place-id "e.along" "NULL AS along")
                                  ", a.date, a.name FROM place_efforts e JOIN activities a ON a.id = e.activity_id "
                                  (when place-id "WHERE e.place_id = ? ")
                                  "ORDER BY a.start_time_local, a.id, e.start_s")]
                      place-id (conj place-id)))
       (map #(update % :along (fn [s] (some-> s json/read-str))))
       (group-by :place_id)))

(defn- summary [{:keys [id kind family name map_name same_name hidden line]} times]
  (let [n    (count (:lat line))
        best (apply min-key :sec times)]
    {:id id :kind kind :family family :name name :hidden (= 1 hidden)
     :distance_m (* repeats/step-m (dec n))
     :up_m       (if (= "climb" kind)
                   (repeats/gain line [0 (dec n)])
                   (when-let [alt (:alt line)] (reduce + (filter pos? (map - (rest alt) alt)))))
     :count      (count times)
     :best       (select-keys best [:sec :date :activity_id :hr])
     :last       (select-keys (peek times) [:sec :date :activity_id])
     :since      (:date (first times))
     ;; what the athlete called the outing helps to tell it from others until it has a name
     :outing     (:name (peek times))
     :map_name   (some-> map_name (json/read-str :key-fn keyword))
     :same_name  (= 1 same_name)
     :track      (thumbnail (place-line line))}))

(def ^:private places-sql
  "The places; same_name: whether the map gives another one of the sport the same name."
  "SELECT p.*, p.name IS NULL AND EXISTS (SELECT 1 FROM places o WHERE o.id <> p.id AND o.name IS NULL
                                            AND o.map_name = p.map_name AND o.kind = p.kind AND o.family = p.family)
              AS same_name
   FROM places p")

(defn- place-row [ds id]
  (when-let [p (first (db/query ds [(str places-sql " WHERE p.id = ?") id]))]
    (with-line p)))

(defn places
  "The climbs and routes done `listed-from` times or more, most often first. Hidden ones are in it, marked."
  [ds]
  (let [by-place (efforts-of ds)]
    {:updating (updating?)
     :places   (->> (db/query ds [places-sql])
                    (keep (fn [{:keys [id] :as p}]
                            (let [times (vec (by-place id))]
                              (when (>= (count times) listed-from)
                                (assoc (summary (with-line p) times) :times (mapv :sec times))))))
                    (sort-by (juxt (comp - :count) :id))
                    vec)}))

(defn- resting-hr
  "The athlete's resting heart rate: the median of the 90 nights up to `date`, or of all there are; nil without any."
  [ds date]
  (let [nights (fn [sql & args]
                 (keep :rhr (db/query ds (into [(str "SELECT rhr FROM daily_wellness WHERE rhr IS NOT NULL" sql)]
                                               args))))
        rows   (or (seq (nights " AND date BETWEEN ? AND ?" (season/add-days date -90) date)) (seq (nights "")))]
    (when rows (nth (sort rows) (quot (count rows) 2)))))

(defn place
  "One climb or route with every time on it, oldest first, and the profile; nil when there is none."
  [ds id today]
  (when-let [{:keys [line] :as row} (place-row ds id)]
    (when-let [times (not-empty (vec (get (efforts-of ds id) id)))]
      (let [{:keys [usual efforts]} (repeats/at-usual-heart-rate times (resting-hr ds today))]
        (assoc (summary row times)
               :usual_hr usual
               :efforts (mapv #(dissoc % :place_id) efforts)
               :line    (track/encode (place-line line))
               :profile (when-let [alt (:alt line)]
                          (let [n (count alt)]
                            (mapv (fn [k] (let [i (quot (* k (dec n)) gap-steps)] [(* i repeats/step-m) (alt i)]))
                                  (range (inc gap-steps))))))))))

(defn change-place!
  "Names a climb or route ({:name \"…\"}, blank for none) or hides it ({:hidden true})."
  [ds id {:keys [name hidden] :as change}]
  (when-not (place-row ds id) (throw (ex-info (i18n/t "This climb or route no longer exists.") {})))
  (when (contains? change :name)
    (let [name (str/trim (str name))]
      (when (> (count name) 80) (throw (ex-info (i18n/t "The name is too long.") {})))
      (jdbc/execute! ds ["UPDATE places SET name = ? WHERE id = ?" (not-empty name) id])))
  (when (contains? change :hidden)
    (jdbc/execute! ds ["UPDATE places SET hidden = ? WHERE id = ?" (if hidden 1 0) id])))

;; ---------------------------------------------------------------------------
;; Records

(defn- lift-days-count?
  "Whether days with lifts count in the distances and the climbing here. Off until the athlete switches it on."
  [ds]
  (= "true" (db/get-state ds :lift_days_count)))

(defn- on-lifts? [{:keys [sport]}] (= "lift" (sport/up-by sport)))

(defn- without-lift-days
  "The activities, those with lifts without their distance and climbing, unless the athlete counts them."
  [ds activities]
  (if (lift-days-count? ds)
    activities
    (map #(cond-> % (on-lifts? %) (assoc :distance_m nil :elev_gain_m nil)) activities)))

(defn- lift-days
  "For the switch on the page: whether such days count, nil when there are none among `activities`."
  [ds activities]
  (when (some on-lifts? activities) (lift-days-count? ds)))

(defn save-settings! "Saves the switch :lift_days." [ds {:keys [lift_days]}]
  (when-not (boolean? lift_days) (throw (ex-info "lift_days: true or false" {})))
  (db/set-state! ds :lift_days_count lift_days)
  {:lift_days lift_days})

(defn- all-activities
  "Every activity as `coach.efforts` compares them, oldest first; of one family with its efforts and power. Days with
  lifts as `without-lift-days` has them."
  [ds & [family]]
  (->> (db/query ds [(str "SELECT a.id, a.date, a.name, a.sport, a.distance_m, a.duration_s, a.moving_s, a.elev_gain_m,
                                  a.avg_hr" (when family ", m.efforts, json_extract(m.peaks, '$.power') AS power") "
                           FROM activities a LEFT JOIN activity_metrics m ON m.activity_id = a.id
                           WHERE a.date IS NOT NULL ORDER BY a.start_time_local, a.id")])
       (without-lift-days ds)
       (into [] (comp (filter #(or (nil? family) (= family (sport/family (:sport %)))))
                      (map #(cond-> %
                              (:efforts %) (update :efforts (fn [s] (update-vals (json/read-str s)
                                                                                 (fn [e] (update-keys e keyword)))))
                              (:power %)   (update :power json/read-str)))))))

(defn- left-out [ds]
  (into #{} (map (juxt :activity_id :record)) (db/query ds ["SELECT activity_id, record FROM record_exclusions"])))

(defn- brief [a] (select-keys a [:id :date :name]))

(defn records
  "The records of a sport `family`, of all time or one `year`, each with how it improved; the families and years there
  are; and those left out."
  [ds family year]
  (let [all    (all-activities ds)
        order  ["run" "bike" "hike" "ski" "swim"]
        there  (into #{} (map (comp sport/family :sport)) all)
        family (or ((set order) family) (first (filter there order)) "run")
        out    (left-out ds)
        acts   (cond->> (all-activities ds family) year (filterv #(str/starts-with? (:date %) (str year))))]
    {:family   family
     :families (filterv there order)
     :lift_days (lift-days ds (filter #(= family (sport/family (:sport %))) all))
     :years    (vec (reverse (distinct (map #(parse-long (subs (:date %) 0 4)) all))))
     :updating (updating?)
     :records  (vec (for [{:keys [id] :as kind} (efforts/kinds family)
                          :let [h (efforts/history kind acts out)]
                          :when (seq h)]
                      {:id id
                       :history (mapv (fn [{:keys [activity] :as c}]
                                         (merge (brief activity) (select-keys c [:value :by]))) h)}))
     :left_out (let [by-id (into {} (map (juxt :id identity)) (all-activities ds family))
                     ids   (into #{} (map :id) (efforts/kinds family))]
                 (vec (for [[id record] (sort out) :when (and (by-id id) (ids record))]
                        (assoc (brief (by-id id)) :record record))))}))

(defn leave-out!
  "Leaves an activity out of one record, or with `on?` false counts it again."
  [ds activity-id record on?]
  (when-not (some #(= record (:id %)) (mapcat val efforts/kinds))
    (throw (ex-info (i18n/t "Unknown record.") {})))
  (if on?
    (jdbc/execute! ds ["INSERT OR IGNORE INTO record_exclusions (activity_id, record, created_at)
                        SELECT id, ?, ? FROM activities WHERE id = ?" record (str (java.time.Instant/now)) activity-id])
    (jdbc/execute! ds ["DELETE FROM record_exclusions WHERE activity_id = ? AND record = ?" activity-id record])))

;; ---------------------------------------------------------------------------
;; Finding activities again

(defn- plain
  "Lower case and without accents, so that \"zurich\" finds \"Zürich\"."
  [s]
  (-> (Normalizer/normalize (str s) Normalizer$Form/NFD) (str/replace #"\p{M}" "") str/lower-case))

(def ^:private page-size 15)

(defn- shown
  "The activities as a list shows them, with a small picture of the track."
  [ds activities]
  (let [ids    (mapv :id activities)
        tracks (when (seq ids)
                 (into {} (map (juxt :activity_id :track))
                       (db/query ds (into [(str "SELECT activity_id, track FROM activity_metrics WHERE activity_id IN ("
                                                (str/join "," (repeat (count ids) "?")) ")")] ids))))]
    (mapv #(assoc % :track (some->> (get tracks (:id %)) json/read-str (mapcat track/decode) thumbnail)) activities)))

(defn search
  "The activities that fit: every word of :q in the name or the athlete's note, :family, :from and :to, at least
  :min_km and :min_up. :sort is \"new\", \"old\", \"km\", \"time\" or \"up\"; :n how many to show. Also what was done a
  year ago this week."
  [ds {:keys [q family from to min_km min_up sort n]} today]
  (let [all   (db/query ds ["SELECT a.id, a.date, a.start_time_local, a.name, a.sport, a.distance_m, a.moving_s,
                                    a.duration_s, a.elev_gain_m, a.avg_hr, f.note
                             FROM activities a LEFT JOIN activity_feedback f ON f.activity_id = a.id
                             WHERE a.date IS NOT NULL ORDER BY a.start_time_local DESC, a.id DESC"])
        words (remove str/blank? (str/split (plain q) #"\s+"))
        secs  #(or (:moving_s %) (:duration_s %) 0)
        ;; as they count, for the sums, the filters and the order; the list shows each with its own distance
        count-as (into {} (map (juxt :id identity)) (without-lift-days ds all))
        metres   #(or (:distance_m (count-as (:id %))) 0)
        up       #(or (:elev_gain_m (count-as (:id %))) 0)
        fits? (fn [{:keys [name note date] :as a}]
                (and (or (nil? family) (= family (sport/family (:sport a))))
                     (or (nil? from) (<= (compare from date) 0))
                     (or (nil? to) (<= (compare date to) 0))
                     (or (nil? min_km) (>= (metres a) (* 1000 min_km)))
                     (or (nil? min_up) (>= (up a) min_up))
                     (or (empty? words)
                         (let [text (plain (str name " " note))] (every? #(str/includes? text %) words)))))
        found (filter fits? all)
        order (case sort "old" (reverse found)
                    "km"   (sort-by (comp - metres) found)
                    "time" (sort-by #(- (secs %)) found)
                    "up"   (sort-by (comp - up) found)
                    found)
        day   (str (.minusYears (java.time.LocalDate/parse today) 1))
        [a b] [(season/add-days day -3) (season/add-days day 3)]]
    {:count      (count found)
     :distance_m (reduce + 0 (map metres found))
     :sec        (reduce + 0 (map secs found))
     :up_m       (reduce + 0 (map up found))
     :lift_days  (lift-days ds all)
     :activities (shown ds (take (min 200 (or n page-size)) order))
     :years      (vec (distinct (map #(parse-long (subs (:date %) 0 4)) all)))
     :families   (vec (distinct (map (comp sport/family :sport) all)))
     :year_ago   (shown ds (filter #(<= (compare a (:date %)) 0 (compare b (:date %))) (reverse all)))}))

;; ---------------------------------------------------------------------------
;; Years

(defn years
  "What was done on each day in each sport, for the running totals (`coach.years`): [[date family sec km m-up n] …], in
  moving time as in the year in review."
  [ds]
  {:lift_days (lift-days ds (all-activities ds))
   :days (->> (all-activities ds)
              (group-by (juxt :date (comp sport/family :sport)))
              (map (fn [[[date family] as]]
                     (let [sum (fn [f] (reduce + 0 (keep f as)))]
                       [date family (sum #(or (:moving_s %) (:duration_s %)))
                        (/ (Math/round (/ (double (sum :distance_m)) 10)) 100.0)
                        (Math/round (double (sum :elev_gain_m))) (count as)])))
              sort vec)})

;; ---------------------------------------------------------------------------
;; One activity against the others

(defn- on-places
  "The climbs and routes in an activity that count as places, with its rank there."
  [ds id]
  (let [ids (map :place_id (db/query ds ["SELECT DISTINCT e.place_id FROM place_efforts e
                                          JOIN places p ON p.id = e.place_id
                                          WHERE e.activity_id = ? AND p.hidden = 0" id]))]
    (->> (for [place-id ids
               :let [times (vec (get (efforts-of ds place-id) place-id))]
               :when (>= (count times) listed-from)
               :let [mine   (apply min-key :sec (filter #(= id (:activity_id %)) times))
                     before (vec (take-while #(not= id (:activity_id %)) times))
                     faster (fn [ts] (count (filter #(< (:sec %) (:sec mine)) ts)))
                     brief  #(select-keys % [:activity_id :date :sec :hr :start_s])]]
           (assoc (summary (place-row ds place-id) times)
                  :effort   (brief mine)
                  :rank     (inc (faster times))
                  :previous (some-> (peek before) brief)
                  ;; the best on its day, though beaten since
                  :record_then (boolean (and (seq before) (zero? (faster before)) (pos? (faster times))))
                  :efforts  (mapv brief times)))
         ;; the climb or route it did best on first, a route before a climb
         (sort-by (juxt :rank #(if (= "route" (:kind %)) 0 1) (comp - :count)))
         vec)))

(defn- year-so-far
  "The distance, the time and the number of the family's activities from 1 January to that day with this one, the same
  a year before (nil when the records begin in that year), and the week up to it."
  [{:keys [id date sport distance_m] :as a} all]
  (let [family (sport/family sport)
        year   (subs date 0 4)
        before (str (dec (parse-long year)))
        upto   (vec (concat (take-while #(not= id (:id %)) all) (filter #(= id (:id %)) all)))
        ;; a day whose distance doesn't count is compared by time, not by the kilometres of ski tours
        km     (fn [as] (if (and (on-lifts? a) (nil? distance_m)) 0.0 (/ (reduce + 0.0 (keep :distance_m as)) 1000)))
        sum    (fn [as] {:km (km as) :n (count as)
                         :sec (reduce + 0 (keep #(or (:moving_s %) (:duration_s %)) as))})
        same   (fn [y as] (filter #(and (= family (sport/family (:sport %))) (str/starts-with? (:date %) y)) as))
        monday (str (.with (java.time.LocalDate/parse date) java.time.DayOfWeek/MONDAY))
        last-year-day (str (.minusYears (java.time.LocalDate/parse date) 1))]
    {:year   (parse-long year)
     :this   (sum (same year upto))
     :before (when (some #(neg? (compare (:date %) (str before "-01-01"))) all)
               (sum (filter #(<= (compare (:date %) last-year-day) 0) (same before all))))
     :week   (sum (filter #(<= (compare monday (:date %)) 0) upto))}))

(defn- climbs-of
  "The climbs of an activity, with the place each one is."
  [line dist-at places]
  (vec (for [[i j :as stretch] (repeats/climbs line)
             :let [{:keys [start sec hr]} (repeats/effort line stretch)
                   end   (+ start sec)
                   place (first (filter (fn [{:keys [kind efforts effort]}]
                                          (and (= "climb" kind)
                                               (some (fn [{:keys [activity_id start_s] s :sec}]
                                                       (and (= activity_id (:activity_id effort))
                                                            (> (- (min end (+ start_s s)) (max start start_s))
                                                               (* 0.6 sec))))
                                                     efforts)))
                                        places))]]
         {:from (or (dist-at start) (* i repeats/step-m)) :to (or (dist-at end) (* j repeats/step-m))
          :start start :sec sec :hr hr :up (repeats/gain line stretch)
          :place (some-> place (select-keys [:id :kind :name :map_name :same_name :distance_m]))})))

(defn- split-length [sport] (case (sport/family sport) "bike" 5000 ("run" "hike") 1000
                            ;; its ways up and down instead (`snow/parts`), cross-country skiing has none
                            "ski" (when-not (sport/up-by sport) 1000)
                            nil))

(def ^:private sessions-shown 5)

(defn- same-sessions
  "The last times the athlete did the interval session of activity `a`, that one first; nil when it was the first,
  or without distances, as for strength exercises."
  [ds {:keys [id sport]} family session]
  (when-not (or (nil? (:by session)) (nil? (:m session)) (str/starts-with? (str sport) "e_"))
    (let [stored (into {} (map (juxt :activity_id :laps))
                       (db/query ds ["SELECT activity_id, laps FROM activity_laps WHERE laps <> '[]'"]))
          before (->> (take-while #(not= id (:id %)) family)
                      reverse
                      (remove #(str/starts-with? (str (:sport %)) "e_"))
                      (keep (fn [a] (when-let [s (some-> (stored (:id a)) db/read-json laps/session)]
                                      (when (and (:m s) (laps/same? session s))
                                        ;; told as this one is: 5 × 1 km, not 5 × 4 min
                                        (merge (brief a) s (when-let [size (get (:lengths s) (:by session))]
                                                             {:by (:by session) :size size}))))))
                      (take (dec sessions-shown)))]
      (when (seq before) (into [session] before)))))

(defn compared
  "How an activity compares with the others: what it was best at on its day, its rank on its climbs and routes, similar
  ones, the year so far, the same interval session before; and its splits, or on skis its ways up and down, climbs and
  laps. Nil when there is no such activity."
  [ds id]
  (let [all (all-activities ds)]
    (when-let [{:keys [date sport] :as a} (first (filter #(= id (:id %)) all))]
      (let [family  (all-activities ds (sport/family sport))
            stream  (db/load-stream ds id)
            line    (line-of ds id)
            places  (on-places ds id)
            timed   (filterv #(get (:dist stream) %) (range (count (:t stream))))
            ts      (mapv (:t stream []) timed)
            ds-m    (mapv (:dist stream []) timed)
            dist-at (fn [sec] (when (> (count timed) 1) (first (repeats/at-distances ts ds-m [sec]))))
            since   (str (.minusYears (java.time.LocalDate/parse date) 1))
            similar (efforts/similar a family since (resting-hr ds date))
            laps    (let [ls (db/load-laps ds id)] (when-not (laps/automatic? ls) ls))
            session (laps/session laps)]
        {:updating (updating?)
         :standing (mapv (fn [s] (update s :beaten #(some-> % :activity brief)))
                         (efforts/standing (first (filter #(= id (:id %)) family)) family (left-out ds)))
         :places   places
         :similar  similar
         :year     (year-so-far a all)
         :split_m  (split-length sport)
         :splits   (some->> (split-length sport) (efforts/splits stream))
         :parts    (snow/parts sport stream)
         :climbs   (when line (climbs-of line dist-at places))
         :laps     (laps/marked laps)
         :session  session
         :sessions (same-sessions ds a family (merge (brief a) session))}))))
