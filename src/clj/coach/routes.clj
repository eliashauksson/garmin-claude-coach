(ns coach.routes
  "The route builder's server side: checks what the page sends, has coach.routing find the way, works out its figures
  (coach.route) and keeps the routes the athlete saves. Only `send!`
  reaches Garmin or COROS, through coach.push.

  The time is the model's times the athlete's own factor, learned from their recorded activities. That reads many
  streams, so it runs in the background when the page opens; until then, and with too few activities, the time is
  the general one, and the page says which it is."
  (:require [clojure.string :as str]
            [coach.context :as context]
            [coach.db :as db]
            [coach.i18n :as i18n]
            [coach.peaks :as peaks]
            [coach.push :as push]
            [coach.route :as route]
            [coach.route-draft :as draft]
            [coach.routing :as routing]
            [coach.season :as season]))

(defn- wrong [message] (throw (ex-info message {})))

;; ---------------------------------------------------------------------------
;; What the page sends

(defn- check-place! [p]
  (let [[lon lat] (when (sequential? p) p)]
    (if (and (sequential? p) (<= 2 (count p) 3) (number? lon) (number? lat) (<= -180 lon 180) (<= -85 lat 85))
      [(double lon) (double lat)]
      (wrong "Not a place on earth."))))

(defn- check-point!
  "A place, and whether a straight line leads there (coach.route-draft)."
  [p]
  (cond-> (check-place! p) (draft/straight? p) (conj true)))

(defn- check-settings [{:keys [sport pref flat]}]
  (when-not (route/sports sport) (wrong (str "Unknown sport: " sport)))
  (when-not (#{0 1 2} pref) (wrong (str "Unknown preference: " pref)))
  {:sport sport :pref pref :flat (true? flat)})

(defn check
  "The draft the page sent, checked: {:sport :pref :flat :closed :points}."
  [{:keys [points closed] :as body}]
  (when-not (and (sequential? points) (<= 2 (count points)))
    (wrong (i18n/t "A route needs at least two points.")))
  (when (> (count points) draft/max-points)
    (wrong (i18n/t "A route can have at most {0} points." draft/max-points)))
  (assoc (check-settings body) :closed (true? closed) :points (mapv check-point! points)))

(defn- check-name! [s]
  (or (some-> s str (str/replace #"\s+" " ") str/trim not-empty (#(subs % 0 (min 100 (count %)))))
      (wrong (i18n/t "Give the route a name."))))

;; ---------------------------------------------------------------------------
;; The athlete's own time

(def ^:private most-activities "The newest of the last year are enough for a median." 40)
(def ^:private shortest-m 3000)

(defn- modelled
  "The model's seconds for a recorded activity, on the mean of the ground its sport is taken to be on."
  [sport {:keys [dist alt]}]
  (let [points (reduce (fn [out [d h]]
                         (if (and d h (or (empty? out) (> d (first (peek out))))) (conj out [d h]) out))
                       [] (map vector dist alt))]
    (when (and (> (count points) 10) (> (- (first (peek points)) (ffirst points)) shortest-m))
      (let [start            (ffirst points)
            {:keys [step h]} (route/samples (mapv #(double (- (first %) start)) points) (mapv second points))
            grounds          (:ground (route/sports sport))]
        (/ (reduce + (map #(route/seconds sport step h (repeat %)) grounds)) (count grounds))))))

(defn- recorded
  "The newest activities of the sport in the last year, with a distance, a time and their stream, which the sync
  loads later than the activity."
  [ds sport]
  (let [types (:types (route/sports sport))]
    (db/query ds (into [(str "SELECT id, coalesce(moving_s, duration_s) AS s FROM activities
                              WHERE date >= ? AND distance_m > ? AND coalesce(moving_s, duration_s) > 0
                              AND sport IN (" (str/join "," (repeat (count types) "?")) ")
                              AND id IN (SELECT activity_id FROM activity_streams WHERE data IS NOT NULL)
                              ORDER BY date DESC, id DESC LIMIT " most-activities)
                        (season/add-days (season/today) -365) shortest-m]
                       (sort types)))))

(defn learn-factor
  "The athlete's own factor for a sport (coach.route/own-factor)."
  [ds sport]
  (route/own-factor (for [{:keys [id s]} (recorded ds sport)
                          :let [m (some->> (db/load-stream ds id) (modelled sport))]
                          :when m]
                      [s m])))

(defonce ^:private factors (context/per-athlete-atom {})) ; {sport {:from activity-ids :factor :activities}}

(defn- factor [sport] (get @factors sport {:factor 1.0 :activities 0}))

(defn learn!
  "Learns the factor of every sport whose activities are others than the last time."
  [ds]
  (doseq [sport (keys route/sports)
          :let [ids (mapv :id (recorded ds sport))]
          :when (not= ids (get-in @factors [sport :from]))]
    (swap! factors assoc sport (assoc (learn-factor ds sport) :from ids))))

(defn learn-soon! [ds]
  (future (try (learn! ds) (catch Throwable e (println "Learning the pace for routes failed:" (ex-message e))))))

(defn- with-time
  "The figures with `:time_s`, the athlete's own time or the general one (`:own_time`)."
  [sport figures]
  (let [{f :factor n :activities} (factor sport)]
    (-> figures (dissoc :seconds)
        (assoc :time_s (* f (:seconds figures)) :own_time (>= n route/min-activities)))))

;; ---------------------------------------------------------------------------
;; Finding

(defonce ^:private found (atom {})) ; {question line}: undo, redo and saving ask for the same again
(def ^:private most-found 60)
(def ^:private most-points "Of all lines in `found`, and in `loops`: some 50 MB each, and 25 round trips of 300 km." 300000)

(defonce ^:private loops (atom [])) ; [[k line]], newest last: a loop is shown without its dead ends, so it is saved so
(def ^:private most-loops 40)

(defn- question
  "What a way along paths depends on. Roads loaded again can give another one."
  [{:keys [sport pref flat]} stops]
  [(routing/roads) (:profile (route/sports sport)) (route/setting sport pref flat) stops])

(defn- points-in [lines] (transduce (map count) + lines))

(defn- keep-loop! [settings {:keys [points line]}]
  (let [k (question settings (conj points (first points)))]
    (swap! loops #(loop [kept (conj % [k line])]
                    (if (and (next kept) (or (> (count kept) most-loops) (> (points-in (map second kept)) most-points)))
                      (recur (subvec kept 1))
                      kept)))))

(defn- path-through [settings stops]
  (let [k (question settings stops)]
    (or (some (fn [[loop-k line]] (when (= k loop-k) line)) (rseq @loops))
        (@found k)
        (let [line (route/line (apply routing/answer (rest k)))]
          (when (< (count line) 2) (wrong (i18n/t "No route through here for your sport. Move the point or undo the last change.")))
          (swap! found #(assoc (if (or (>= (count %) most-found)
                                   (> (+ (count line) (points-in (vals %))) most-points))
                             {}
                             %)
                           k line))
          line))))

(def ^:private terrain-wait-ms 10000)

(defn- heights
  "The terrain's heights at the places; nil where they can't be had (`missing!` is told)."
  [missing! places]
  (let [asked (future (try (peaks/heights places)
                           (catch Exception e (println "Heights for a route not loaded:" (str e)))))
        hs    (deref asked terrain-wait-ms nil)]
    (when-not (and hs (every? some? hs)) (missing!))
    (or hs (vec (repeat (count places) nil)))))

(defn- with-figures [{:keys [sport]} line] [line (route/measure sport line)])

(defn- line-through
  "[line figures] through the stops, along paths or straight; the figures have `:no_heights` when a straight part's
  couldn't be loaded, also in a saved route."
  [{:keys [closed] :as settings} stops]
  (let [parts   (route/stretches stops)
        missing (atom false)]
    (if (not-any? :straight parts)
      (with-figures settings (path-through settings stops))
      (let [parts (mapv #(cond-> % (not (:straight %)) (assoc :line (path-through settings (:points %)))) parts)
            line  (route/with-straight parts closed (partial heights #(reset! missing true)))]
        (when (< (count line) 2) (wrong (i18n/t "A route needs at least two points.")))
        (cond-> (with-figures settings line) @missing (assoc-in [1 :no_heights] true))))))

(defn- roads-missing
  "The squares to download for the parts along paths."
  [stops]
  (seq (distinct (mapcat (comp routing/missing :points) (remove :straight (route/stretches stops))))))

(defn- shown [{:keys [sport points]} line figures]
  {:line line :vias (route/via-indices line points) :figures (with-time sport figures)})

(defn find!
  "The way through a draft's points: {:line :vias :figures}; {:need [{:square :mb}]} while roads are missing."
  [body]
  (let [d     (check body)
        stops (draft/stops d)]
    (if-let [need (roads-missing stops)]
      {:need (routing/offer need)}
      (let [[line figures] (line-through d stops)] (shown d line figures)))))

(def ^:private tries "How often a loop's circle is made larger or smaller to reach the length." 3)

(defn- loop-of
  "The loop for a circle of radius `r`: its dead ends cut off, its points on what is left; nil when that is nothing."
  [{:keys [sport] :as settings} start r direction goal]
  (let [points (route/circle start r direction)
        line   (route/cut-spurs (path-through settings (conj points (first points))))]
    (when (> (count line) 2)
      (let [f (route/measure sport line)]
        {:points (into [(first points)] (map #(vec (take 2 (line (route/nearest line %))))) (rest points))
         :line line :figures f :twice (route/twice line)
         :off (/ (abs (- (:distance f) goal)) goal)}))))

(defn find-loop!
  "One round trip of about `km` from `start` towards `direction` (degrees): the draft with its way, {:loop nil} when
  none of a good length fits there, {:need …} as `find!`."
  [{:keys [start km direction] :as body}]
  (let [settings   (check-settings body)
        start      (check-place! start)
        [low high] (:km (route/sports (:sport settings)))]
    (when-not (and (number? km) (<= low km high)) (wrong (str "Not a length for this sport: " km)))
    (when-not (and (number? direction) (<= 0 direction 360)) (wrong (str "Not a direction: " direction)))
    (let [goal   (* 1000.0 km)
          answer (fn [best]
                   {:loop (when best
                            (keep-loop! settings best)
                            (let [d (assoc settings :closed true :points (:points best))]
                              (merge d (select-keys best [:off :twice]) (shown d (:line best) (:figures best)))))})]
      (loop [n 1 r (/ goal 8) best nil]
        (let [fits (when (and best (route/fits? goal (get-in best [:figures :distance]) (:twice best))) best)
              ;; the first look is a little further than the first circle
              need (when (<= n tries) (seq (routing/missing (route/circle start (if (= n 1) (/ goal 7) r) direction))))]
          (cond
            (and need (not fits)) {:need (routing/offer need)}
            (or need (> n tries) (and best (<= (:off best) 0.07))) (answer fits)
            :else
            (let [l (try (loop-of settings start r direction goal)
                         ;; a point in a lake or on a glacier: a smaller circle may do
                         (catch clojure.lang.ExceptionInfo e (or (:kind (ex-data e)) (throw e))))]
              (if (= :too-long l) ; and so would the next ones: 25 seconds each
                (answer fits)
                (let [l (when (map? l) l)]
                  (recur (inc n)
                         (* r (if l (-> (/ goal (max 1.0 (get-in l [:figures :distance]))) (max 0.5) (min 1.7)) 0.85))
                         (if (and l (or (nil? best) (< (:off l) (:off best)))) l best)))))))))))

;; ---------------------------------------------------------------------------
;; Saved routes

(def ^:private shape-points "For the small drawing in the list." 60)

(defn- in-list [{:keys [line sport] :as r}]
  (let [every (max 1 (quot (count line) shape-points))]
    (-> (select-keys r [:id :name :sport :pref :flat :closed :points :created_at :garmin_sent_at
                         :coros_sent_at])
        (assoc :figures (with-time sport (:figures r))
               :shape (mapv #(vec (take 2 %)) (concat (take-nth every line) [(peek line)]))))))

(defn saved [ds] (mapv in-list (db/routes ds)))

(defn overview
  "What the page starts with: the saved routes and the roads on this machine."
  [ds]
  (learn-soon! ds)
  {:routes (saved ds) :squares (routing/squares) :services (push/route-services ds)})

(defn save!
  "Saves the draft with the way through it. Returns the overview's list and the new id."
  [ds body]
  (let [route-name (check-name! (:name body))
        d          (check body)
        [line figures] (line-through d (draft/stops d))
        id         (db/save-route! ds (assoc d :name route-name :line line :figures figures))]
    {:id id :routes (saved ds)}))

(defn open
  "A saved route with its line; nil when this athlete has none with this id."
  [ds id]
  (when-let [{:keys [line figures] :as r} (when id (first (db/routes ds id)))]
    (merge (select-keys r [:id :name :sport :pref :flat :closed :points]) (shown r line figures))))

(defn rename! [ds id new-name]
  (when (open ds id)
    (db/rename-route! ds id (check-name! new-name))
    {:routes (saved ds)}))

(defn delete! [ds id]
  (when (open ds id)
    (db/delete-route! ds id)
    {:routes (saved ds)}))

(defn send!
  "Sends a saved route to `service`, \"garmin\" or \"coros\"; for Garmin to the device with `device-id`, if given.
  Returns what coach.push says (:sent), with the list and the services; nil when this athlete has no such route."
  [ds id service device-id]
  (when-let [r (when id (first (db/routes ds id)))]
    (let [sent (case service
                 "garmin" (push/garmin-route! ds r device-id)
                 "coros"  (push/coros-route! ds r))]
      {:sent sent :routes (saved ds) :services (push/route-services ds)})))
