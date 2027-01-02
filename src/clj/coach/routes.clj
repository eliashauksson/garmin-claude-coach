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
            [coach.explored :as explored]
            [coach.hill-loops :as hill-loops]
            [coach.i18n :as i18n]
            [coach.off-paths :as off-paths]
            [coach.peak-loops :as peak-loops]
            [coach.peaks :as peaks]
            [coach.push :as push]
            [coach.route :as route]
            [coach.route-draft :as draft]
            [coach.route-section :as section]
            [coach.routing :as routing]
            [coach.season :as season]
            [coach.sharing :as sharing]
            [coach.summits :as summits]))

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

(defn- check-settings [{:keys [sport pref climbs explore]}]
  (when-not (route/sports sport) (wrong (str "Unknown sport: " sport)))
  (when-not (#{0 1 2} pref) (wrong (str "Unknown preference: " pref)))
  (when-not (#{0 1 2} climbs) (wrong (str "Unknown climbs: " climbs)))
  {:sport sport :pref pref :climbs climbs :explore (true? explore)})

(defn- check-pathless
  "What parts without a path may cross (coach.route/allowed-at-first); nil for a route without such parts."
  [{:keys [sport pathless]}]
  (when (and pathless (route/on-foot? sport))
    (let [{:keys [slope climb] :as allowed} (select-keys pathless (keys route/allowed-at-first))]
      (when-not (and (= (count allowed) (count route/allowed-at-first)) (some #{slope} route/slopes) (#{0 1 2} climb)
                     (every? boolean? (vals (dissoc allowed :slope :climb))))
        (wrong "Not what parts without a path may cross."))
      allowed)))

(defn check
  "The draft the page sent, checked: {:sport :pref :climbs :explore :closed :points}, its `:edit` and its `:pathless`,
  if it has them."
  [{:keys [points closed edit] :as body}]
  (when-not (and (sequential? points) (<= 2 (count points)))
    (wrong (i18n/t "A route needs at least two points.")))
  (when (> (count points) draft/max-points)
    (wrong (i18n/t "A route can have at most {0} points." draft/max-points)))
  (when-not (or (nil? edit) (and (string? edit) (<= (count edit) 80))) (wrong "Not a name of a way."))
  (cond-> (assoc (check-settings body) :closed (true? closed) :points (mapv check-point! points))
    edit                  (assoc :edit edit)
    (check-pathless body) (assoc :pathless (check-pathless body))))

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
(def ^:private most-points "Of all lines in each of the three: some 50 MB each, and 25 round trips of 300 km." 300000)

(defonce ^:private loops (atom [])) ; [[k line]], newest last: a loop is shown without its dead ends, so it is saved so
(defonce ^:private drawn (atom [])) ; the same for ways to new places through the athlete's own points, only for saving
(defonce ^:private edited (atom [])) ; whole ways that have a name of their own, `:edit` (coach.route-draft)
(def ^:private most-kept "In `loops` and `drawn`." 40)
(def ^:private most-edited "Each tap while a section is changed gives one more." 200)

(defn- question
  "What a way along paths depends on. Roads loaded again can give another one; with `:explore` so do the athlete's own
  tracks, `been` (coach.explored/version)."
  [{:keys [sport pref climbs explore pathless]} stops been]
  [(routing/roads) (:profile (route/sports sport)) (route/setting sport pref climbs (:alpine pathless)) stops
   (when explore been)])

(defn- points-in [lines] (transduce (map count) + lines))

(defn- shown-question
  "What was shown stays as it was shown, also when a sync has brought new tracks since. It is the athlete's own."
  [{:keys [explore] :as settings} stops]
  [(context/athlete) (boolean explore) (question settings stops nil)])

(defn- keep-line! [store most k line]
  (swap! store #(loop [kept (conj (filterv (fn [[k2]] (not= k k2)) %) [k line])]
                  (if (and (next kept) (or (> (count kept) most) (> (points-in (map second kept)) most-points)))
                    (recur (subvec kept 1))
                    kept))))

(defn- kept-line [store k] (some (fn [[k2 line]] (when (= k k2) line)) @store))

(defn- keep-shown! [store settings stops line] (keep-line! store most-kept (shown-question settings stops) line))
(defn- was-shown [store settings stops] (kept-line store (shown-question settings stops)))

(defn- keep-loop! [settings {:keys [points line]}]
  (keep-shown! loops settings (conj points (first points)) line))

(defn- ask-engine [ds [_ profile setting stops been]]
  (if-let [lines (when been (seq (explored/hurdles ds stops)))]
    (routing/answer profile setting stops {:lines lines :cost explored/hurdle-cost})
    (routing/answer profile setting stops)))

(defn- path-through
  "The way along paths through the stops, for a loop as it was shown. `:as-shown?` in the settings, for saving: any way.
  `:to-show?` keeps one to new places for that."
  [ds {:keys [explore as-shown? to-show?] :as settings} stops]
  (let [k (question settings stops (when explore (explored/version ds)))]
    (or (was-shown loops settings stops)
        (when as-shown? (was-shown drawn settings stops))
        (let [known (@found k)
              line  (or known (route/line (ask-engine ds k)))]
          (when (< (count line) 2)
            (throw (ex-info (i18n/t "No route through here for your sport. Move the point or undo the last change.")
                            {:kind :no-way})))
          (when-not known
            (swap! found #(assoc (if (or (>= (count %) most-found)
                                         (> (+ (count line) (points-in (vals %))) most-points))
                                   {}
                                   %)
                                 k line)))
          (when (and explore to-show?) (keep-shown! drawn settings stops line))
          line))))

(defonce ^:private crossed (atom [])) ; the same for ways with parts without a path, with what was in the way as meta

(defn- way-through
  "{:line} through the stops, along paths and, where the draft allows it, over ground without one; `:blocked` as
  coach.off-paths/way. Where nothing leads through, an error with `:blocked`."
  [ds {:keys [pathless] :as settings} stops]
  (if-not pathless
    {:line (path-through ds settings stops)}
    (let [k      [(shown-question settings stops) pathless]
          refused (atom nil)
          engine (fn [points]
                   (try (path-through ds settings points)
                        (catch clojure.lang.ExceptionInfo e
                          (when-not (#{:no-road :no-way :other} (:kind (ex-data e))) (throw e))
                          (reset! refused e)
                          (:kind (ex-data e)))))
          known  (kept-line crossed k)
          {:keys [line blocked]} (if known
                                   {:line known :blocked (:blocked (meta known))}
                                   (try (off-paths/way engine stops pathless)
                                        (catch java.io.IOException e
                                          (println "Ground without a path not loaded:" (str e))
                                          (let [line (engine stops)]
                                            {:line (when (vector? line) line) :blocked [{:why [{:why :offline}]}]}))))]
      (when-not line (throw (ex-info (ex-message @refused) {:kind :no-way :blocked blocked})))
      (when-not (or known (some #(= :offline (:why (first (:why %)))) blocked))
        (keep-line! crossed most-kept k (with-meta line {:blocked blocked})))
      {:line line :blocked blocked})))

(defn- along
  "The stretches with their `:line`, but for straight ones, and what was in the way of those."
  [ds settings stretches]
  (let [ways (mapv #(when-not (:straight %) (way-through ds settings (:points %))) stretches)]
    [(mapv #(cond-> %1 %2 (assoc :line (:line %2))) stretches ways) (vec (mapcat :blocked ways))]))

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

(defn- with-gaps
  "The figures, saying that heights couldn't be loaded, if that is so and a straight part is still there."
  [line figures no-heights]
  (cond-> figures (and no-heights (some #(= 3 (route/ground-of (nth % 3))) line)) (assoc :no_heights true)))

(defn- the-way
  "Which way a draft with an `:edit` is, whatever roads were loaded since; nil for the engine's."
  [{:keys [sport pref climbs explore edit pathless]} stops]
  (when edit [(context/athlete) edit sport pref climbs (boolean explore) pathless stops]))

(defn- keep-edited!
  "From now on `line` is the way through the draft `d` with its `:edit`, whatever the engine would find."
  [d line figures]
  (when-let [k (the-way d (draft/stops d))]
    (keep-line! edited most-edited k (with-meta line (select-keys figures [:no_heights])))))

(defn- saved-line
  "[line figures] of the saved route that the settings with their `:edit` and the stops are, unchanged; or nil."
  [ds {:keys [edit] :as settings} stops]
  (when-let [[_ id] (re-find #"^saved:(\d{1,18}):" (str edit))]
    (when-let [r (first (db/routes ds (parse-long id)))]
      (when (= (the-way settings stops)
               (let [r (merge r (check r) {:edit (draft/saved-edit r)})] (the-way r (draft/stops r))))
        [(:line r) (:figures r)]))))

(defn- known-way
  "[line figures] of a way with a name of its own; nil for the engine's, and after a restart for one never saved."
  [ds settings stops]
  (if-let [line (some->> (the-way settings stops) (kept-line edited))]
    (update (with-figures settings line) 1 merge (meta line))
    (saved-line ds settings stops)))

(defn- new-line
  "[line figures blocked] through the stops, along paths, over ground without one or straight; the figures have
  `:no_heights` when a straight part's couldn't be loaded, also in a saved route. `blocked`: see `way-through`."
  [ds {:keys [closed] :as settings} stops]
  (let [parts   (route/stretches stops)
        missing (atom false)]
    (if (not-any? :straight parts)
      (let [{:keys [line blocked]} (way-through ds settings stops)] (conj (with-figures settings line) blocked))
      (let [[parts blocked] (along ds settings parts)
            line  (route/with-straight parts closed (partial heights #(reset! missing true)))]
        (when (< (count line) 2) (wrong (i18n/t "A route needs at least two points.")))
        (cond-> (conj (with-figures settings line) blocked) @missing (assoc-in [1 :no_heights] true))))))

(defn- line-through
  "As `new-line`, or the way with this name."
  [ds settings stops]
  (or (known-way ds settings stops) (new-line ds settings stops)))

(defn- roads-missing
  "The squares to download for the parts along paths."
  [stops]
  (seq (distinct (mapcat (comp routing/missing :points) (remove :straight (route/stretches stops))))))

(defn- box-around
  "[south west north east] of the [lon lat] places, `m` metres wider on each side."
  [places m]
  (let [lons (map first places) lats (map second places) far (reduce max (map abs lats))
        dy   (/ m 111195.0) dx (/ dy (max 0.05 (Math/cos (Math/toRadians far))))]
    [(- (reduce min lats) dy) (- (reduce min lons) dx) (+ (reduce max lats) dy) (+ (reduce max lons) dx)]))

(defn- finely
  "The line with a point at least every 200 m: the summit log doesn't look between points further apart (a lost GPS)."
  [line]
  (into [(first line)]
        (mapcat (fn [[a b]]
                  (let [n (inc (int (/ (route/metres a b) 200)))]
                    (for [i (range 1 (inc n))] (mapv #(+ %1 (* (/ i (double n)) (- %2 %1))) (take 3 a) (take 3 b))))))
        (partition 2 1 line)))

(defn- reached
  "Those of the `peaks` the line reaches, as the summit log counts it (coach.summits), in the order of the way."
  [line peaks]
  (let [by   (into {} (map (juxt :id identity)) peaks)
        line (finely line)]
    (map (comp by :id)
         (sort-by :time_s (summits/detect {:lat (mapv second line) :lon (mapv first line) :alt (mapv #(nth % 2) line)
                                           :t (vec (range (count line)))}
                                          peaks)))))

(defn- for-page [{:keys [name near_name ele reached?]}]
  (cond-> {:name (or name near_name) :ele (some-> ele Math/round)} reached? (assoc :reached true)))

(defn- shown
  "The way for the page: its line, where the points are on it, its figures, the summits on it, and with `:explore` the
  share of it that is new."
  [ds {:keys [sport points explore]} line figures]
  {:line line :vias (route/via-indices line points)
   :figures (cond-> (assoc (with-time sport figures)
                           :peaks (mapv for-page (reached line (peaks/in-box ds (box-around line 200)))))
              explore (assoc :new (explored/new-share ds line)))})

(defn find!
  "The way through a draft's points: {:line :vias :figures}; {:need [{:square :mb}]} while roads are missing. With
  `:blocked` [{:place :why}] where ground the athlete doesn't allow is in the way of a part without a path; the line
  then goes as near as paths do, or is missing."
  [ds body]
  (let [d     (check body)
        stops (draft/stops d)]
    (if-let [[line figures] (known-way ds d stops)]
      (shown ds d line figures)
      (if-let [need (roads-missing stops)]
        {:need (routing/offer need)}
        (try
          (let [[line figures blocked] (new-line ds (assoc d :to-show? true) stops)]
            (cond-> (shown ds d line figures) (seq blocked) (assoc :blocked blocked)))
          (catch clojure.lang.ExceptionInfo e
            (if-let [blocked (:blocked (ex-data e))] {:blocked blocked} (throw e))))))))

;; ---------------------------------------------------------------------------
;; One section of a way that is there (coach.route-section)

(def ^:private longest-line "Points of a line the page may send: more than the longest round trip has." 60000)

(defn- check-line! [line]
  (when-not (and (sequential? line) (<= 2 (count line) longest-line)) (wrong "Not a route's line."))
  (mapv (fn [[_ _ h k :as p]]
          (when-not (and (= 4 (count p)) (number? h) (route/valid-kind? k)) (wrong "Not a route's line."))
          (conj (check-place! (take 2 p)) (double h) k))
        line))

(defn- check-marks! [line marks]
  (when-not (and (sequential? marks) (= 2 (count marks)) (every? number? marks)) (wrong "Not two marks."))
  (or (apply section/place line marks) (wrong (i18n/t "The two places are too close together."))))

(def ^:private gap-m "A way along paths that begins this far from its mark doesn't begin at it." 20)

(defn- bridged
  "The stretches with a straight one wherever a way along paths doesn't reach its mark, `from` or `to`: a mark on a
  straight line can be far from any path."
  [from stretches to]
  (let [far? (fn [{:keys [line]} end mark] (and line (> (route/metres (end line) mark) gap-m)))
        leap (fn [mark] {:straight true :points [(vec (take 2 mark))]})]
    (concat (when (far? (first stretches) first from) [(leap from)])
            stretches
            (when (far? (last stretches) peek to) [(leap (peek (:line (last stretches))))]))))

(defn- joined
  "[line figures blocked] of the line with the way through `stops` between its marks (`way-through`)."
  [ds settings {:keys [line i j]} stops]
  (let [missing (atom false)
        [new blocked] (along ds settings (route/stretches stops))
        ;; what is kept on both sides gives straight parts their heights at the ends
        whole   (route/with-straight (vec (concat [{:line (subvec line 0 (inc i))}]
                                                        (bridged (line i) new (line j))
                                                        [{:line (subvec line j)}]))
                                     false (partial heights #(reset! missing true)))]
    (cond-> (conj (with-figures settings whole) blocked) @missing (assoc-in [1 :no_heights] true))))

(defn section!
  "Changes one section of the `:line` the page shows for its draft, between two `:marks` (metres along it): another way
  between them through the places `:through` (`:straight`: a straight line to the second mark), or with `:only` nothing
  but that section, or the `:other` side of a round trip. Returns the draft's new points, the `:edit` that names
  its way from now on, and that way, as `find!`. The rest of the line stays as it is."
  [ds {:keys [line marks through straight only other no_heights] :as body}]
  (let [d      (check body)
        before (check-line! line)
        {:keys [line i j] :as at} (check-marks! before marks)
        other  (and (:closed d) (true? other))
        via    (mapv check-point! through)
        new    (assoc (if only (section/keep-only d at other) (section/redo d at via (true? straight)))
                      :edit (str (random-uuid)))
        end    #(vec (take 2 (line %)))
        stops  (-> [(end i)] (into via) (conj (cond-> (end j) straight (conj true))))]
    (when (> (count (:points new)) draft/max-points)
      (wrong (i18n/t "A route can have at most {0} points." draft/max-points)))
    (keep-edited! d before {:no_heights no_heights}) ; for going back
    (if-let [need (when-not only (roads-missing stops))]
      {:need (routing/offer need)}
      (let [[line figures blocked] (if only
                             (let [part (section/part at other)]
                               (when (< (count part) 2) (wrong (i18n/t "The two places are too close together.")))
                               (with-figures d part))
                             (joined ds d at stops))
            figures        (with-gaps line figures no_heights)]
        (keep-edited! new line figures)
        (cond-> (merge (select-keys new [:points :closed :edit]) (shown ds new line figures))
          (seq blocked) (assoc :blocked blocked))))))

(def ^:private tries "How often a loop's circle is made larger or smaller to reach the length." 3)

(defn- loop-of
  "The loop through the `points`: its dead ends cut off, its points on what is left; nil when that is nothing."
  [ds {:keys [sport] :as settings} points goal]
  (let [line   (route/cut-spurs (path-through ds settings (conj points (first points))))]
    (when (> (count line) 2)
      (let [f (route/measure sport line)]
        {:points (into [(first points)] (map #(vec (take 2 (line (route/nearest line %))))) (rest points))
         :line line :figures f :twice (route/twice line)
         :off (/ (abs (- (:distance f) goal)) goal)}))))

(defn- unless-refused
  "`(f)`, or the kind of the engine's refusal: a point in a lake or on a glacier (coach.routing/answer)."
  [f]
  (try (f) (catch clojure.lang.ExceptionInfo e (or (:kind (ex-data e)) (throw e)))))

(defn- suggestion
  "What the page gets for a loop, or for none."
  [ds settings best]
  {:loop (when best
           (keep-loop! settings best)
           (let [d (assoc settings :closed true :points (:points best))]
             (merge d (select-keys best [:off :twice]) (shown ds d (:line best) (:figures best)))))})

(defn- larger-or-smaller
  "The next radius after the loop `l`, nil when the engine refused: a smaller circle may do."
  [r l goal]
  (* r (if l (-> (/ goal (max 1.0 (get-in l [:figures :distance]))) (max 0.5) (min 1.7)) 0.85)))

(def ^:private around-known "Avoiding known ways makes a loop about this much longer." 1.1)

(defn- first-radius
  "Where new ways are looked for each try takes seconds: a quick ordinary loop shows how large the circle should be."
  [ds {:keys [explore] :as settings} start goal direction]
  (let [r (/ goal 8)
        l (when explore
            (unless-refused #(loop-of ds (assoc settings :explore false) (route/circle start r direction) goal)))]
    (if (map? l) (/ (larger-or-smaller r l goal) around-known) r)))

(defn- circle-loop
  "A loop through three points of a circle, nil when none fits; {:need squares} while roads are missing. Where new ways
  are looked for, an earlier try does."
  [ds {:keys [explore] :as settings} start goal direction]
  (loop [n 1 r nil best nil]
    (let [fits (when (and best (route/fits? goal (get-in best [:figures :distance]) (:twice best))) best)
          ;; the first look is a little further than the first circle
          need (when (<= n tries) (seq (routing/missing (route/circle start (or r (/ goal 7)) direction))))]
      (cond
        (and need (not fits)) {:need need}
        (or need (> n tries) (and best (<= (:off best) (if explore 0.12 0.07)))) fits
        :else
        (let [r (or r (first-radius ds settings start goal direction))
              l (unless-refused #(loop-of ds settings (route/circle start r direction) goal))]
          (if (= :too-long l) ; and so would the next ones: 25 seconds each
            fits
            (let [l (when (map? l) l)]
              (recur (inc n)
                     (larger-or-smaller r l goal)
                     (if (and l (or (nil? best) (< (:off l) (:off best)))) l best)))))))))

;; ---------------------------------------------------------------------------
;; Along flat ground, or hilly ground

(def ^:private hill-tries "How many loops the terrain suggests are tried on real ways, until two are good." 12)
(def ^:private first-round "After so many without a good one, their far ends may come again." 9)
(def ^:private other-place "Two far ends are the same when they are nearer than this share of the length." 0.04)
(def ^:private valley-twice "In a narrow valley more of a flat loop may be the same way back." 0.25)

(defn- hill-loop
  "The loop that climbs the least, or the most, of those the terrain suggests (coach.hill-loops) and the ordinary one;
  as `circle-loop`."
  [ds {:keys [sport climbs] :as settings} start goal direction]
  (let [avoid?  (= 1 climbs)
        places  (hill-loops/places start goal)
        hs      (heights (constantly nil) places)
        terrain (when (some some? hs) (hill-loops/terrain places hs goal (when-not avoid? sport)))
        fits?   #(route/fits? goal (get-in % [:figures :distance]) (:twice %) (if avoid? valley-twice 0.15))
        up      (fn [{{:keys [up distance]} :figures}] (/ up (max 1.0 distance)))]
    ;; `winding`: how much longer real ways are than those over the terrain; `apart`: how far out and back should be
    (loop [n 1 winding 1.25 apart 0.12 tried #{} good []]
      (let [points (when (and terrain (<= n hill-tries) (< (count good) 2))
                     (->> (hill-loops/choose terrain (/ goal winding) direction apart)
                          (map #(into [start] %))
                          (remove (fn [[_ _ far]] (some #(< (route/metres far %) (* other-place goal)) tried)))
                          (remove #(seq (routing/missing %)))
                          first))]
        (if points
          (let [l      (unless-refused #(loop-of ds settings points goal))
                tried  (conj tried (nth points 2))
                twice? (and (map? l) (> (:twice l) (* 0.15 (:distance (:figures l)))))]
            (cond
              (= :too-long l) (recur (inc hill-tries) winding apart tried good)
              (not (map? l))  (recur (inc n) winding apart tried good)
              :else
              (recur (inc n)
                     (* winding (Math/sqrt (-> (/ (:distance (:figures l)) goal) (max 0.6) (min 1.6))))
                     (if twice? (min 0.45 (+ apart 0.12)) apart)
                     ;; at last the same far ends again: they may do with other ways there and back
                     (if (and (= n first-round) (empty? good)) #{} tried)
                     (cond-> good (fits? l) (conj l)))))
          (let [ordinary (circle-loop ds settings start goal direction)
                good     (if (:line ordinary) (into [ordinary] good) good)] ; of equals the last wins
            (if (seq good) (apply (if avoid? min-key max-key) up good) ordinary)))))))

;; ---------------------------------------------------------------------------
;; Over the summits

(def ^:private peak-tries "How often other summits are chosen, once the engine has shown the way through the first." 6)
(def ^:private winding "How much longer a way is than the straight lines, before the engine has shown one." 1.45)
(def ^:private hardly-winding "The same where not one summit seems to fit any more." 1.1)
(def ^:private shortest-share "A loop over summits is at least this much of the length asked for …" 0.7)
(def ^:private longest-share "… and at most this much: the way there and back is what it is." 1.25)

(defn- place-of [{:keys [lat lon lat_snap lon_snap]}] [(or lon_snap lon) (or lat_snap lat)])

(defn- unreachable
  "Those of the summits the engine finds no way to from the start; one of them if it finds one to each."
  [ds settings start chosen]
  (or (not-empty (into #{} (remove #(vector? (unless-refused (fn [] (path-through ds settings [start (:at %)])))))
                       chosen))
      #{(first chosen)}))

(defn- over-peaks
  "The loop along the `tour`, with `:up`, the ids of the summits it reaches of those `wanted`, and `:share`, how much it
  has of the length asked for; or the kind of the engine's refusal."
  [ds {:keys [sport] :as settings} tour wanted goal]
  (let [line (unless-refused #(path-through ds settings tour))]
    (if (keyword? line)
      line
      (let [figures (route/measure sport line) share (/ (:distance figures) goal)]
        {:points (pop tour) :line line :figures figures :twice (route/twice line)
         :up (set (map :id (reached line wanted))) :share share :off (abs (- share 1))}))))

(defn- worth-it? [{:keys [up share]}] (and (seq up) (<= shortest-share share longest-share)))

(defn- longer
  "A loop that is too short for the length asked for, where no further summit fits: led around on one side."
  [ds settings {:keys [points up share]} wanted goal]
  (when (and (seq up) (< share shortest-share))
    (let [tour    (conj points (first points))
          winding (/ (* share goal) (peak-loops/length tour))]
      (->> [1 -1]
           (map #(peak-loops/widened tour (/ (* goal (- 1 share)) winding) %))
           (remove #(seq (routing/missing %)))
           (map #(over-peaks ds settings % wanted goal))
           (filter #(and (map? %) (worth-it? %)))
           (sort-by (juxt (comp - count :up) :twice))
           first))))

(defn- peak-loop
  "A loop over as many summits as the length allows. It may go up and down the same way."
  [ds settings start goal direction only-new?]
  (if-not (peaks/known-at? (second start) (first start))
    {:loop nil :no_peaks true}
    (let [around (map #(assoc % :at (place-of %)) (peaks/in-box ds (box-around [start] (/ goal 2))))
          wanted (peak-loops/towards start direction (cond->> around only-new? (remove :reached?)))
          rank   (juxt (comp - count :up) :off)
          better (fn [a b] (if (and b (<= (compare (rank b) (rank a)) 0)) b a))]
      ;; metres of straight lines: `limit`, what fits by the ways found so far, and `most`, what may still fit
      (loop [n 1 limit (/ goal winding) most (/ goal hardly-winding) out #{} before nil best nil short nil]
        (let [{:keys [tour] chosen :summits} (when (<= n peak-tries)
                                               (peak-loops/choose start (remove out wanted) limit))
              need (when tour (seq (routing/missing tour)))
              done #(suggestion ds settings (or best (when short (longer ds settings short wanted goal))))]
          (cond
            (and need (not best)) {:need (routing/offer need)}
            ;; nothing fits: a little longer trips, step by step, which costs the engine nothing
            (and (nil? tour) (not best) (<= n peak-tries) (< limit most))
            (recur n (min most (* longest-share limit)) most out before best short)
            (or need (nil? tour) (= tour before)) (done)
            :else
            (let [l (over-peaks ds settings tour wanted goal)]
              (cond
                (= :too-long l) (done)
                (keyword? l)
                (recur (inc n) limit most (into out (unreachable ds settings start chosen)) tour best short)
                :else
                (let [straight (peak-loops/length tour)
                      f        (-> (/ (:distance (:figures l)) (max 1.0 straight)) (max 1.05) (min 4.0))
                      ;; this round trip was too long: from now on only shorter ones
                      most     (if (> (:share l) longest-share) (min most (- straight 1)) most)]
                  (recur (inc n)
                         (min (/ goal f) most)
                         most
                         (into out (remove (comp (:up l) :id) chosen))
                         tour
                         (if (worth-it? l) (better l best) best)
                         (if (and (seq (:up l)) (< (:share l) shortest-share)) (better l short) short)))))))))))

(defn find-loop!
  "One round trip of about `km` from `start` towards `direction` (degrees): the draft with its way, {:loop nil} when
  none of a good length fits there, {:need …} as `find!`. `purpose`: \"any\", \"new\" (where the athlete hasn't been) or
  \"peaks\", with `only_new` those not reached yet; {:loop nil :no_peaks true} where the summits aren't downloaded."
  [ds {:keys [start km direction purpose only_new] :as body}]
  (let [purpose    (or purpose "any")
        settings   (assoc (check-settings body) :explore (= "new" purpose))
        start      (check-place! start)
        [low high] (:km (route/sports (:sport settings)))]
    (when-not (#{"any" "new" "peaks"} purpose) (wrong (str "Unknown purpose: " purpose)))
    (when-not (and (number? km) (<= low km high)) (wrong (str "Not a length for this sport: " km)))
    (when-not (and (number? direction) (<= 0 direction 360)) (wrong (str "Not a direction: " direction)))
    (let [goal (* 1000.0 km)]
      (if (= "peaks" purpose)
        (peak-loop ds settings start goal direction (true? only_new))
        ;; to new places each try takes seconds, too long for as many
        (let [by-hills? (and (not= "new" purpose) (pos? (:climbs settings)))
              {:keys [need] :as l} ((if by-hills? hill-loop circle-loop) ds settings start goal direction)]
          (if need {:need (routing/offer need)} (suggestion ds settings l)))))))

(def ^:private peak-near-m "How far from a drawn way \"Add a peak\" looks." 5000)
(def ^:private peak-wait-ms "How long it tries one summit after the other, the nearest first." 20000)

(defn- with-peak
  "The draft with `summit` between the points `leg` and `leg` + 1, along paths there and on, also where a straight line
  led; nil when there is no way up."
  [ds draft leg summit]
  (let [{:keys [points] :as longer} (draft/insert-point draft leg (place-of summit))
        at     #(mod % (count points))
        longer (reduce #(draft/straighten %1 %2 false) longer [(inc leg) (at (+ leg 2))])
        up?    (fn [stops]
                 (when-not (roads-missing stops)
                   (let [line (unless-refused #(first (line-through ds longer stops)))]
                     (and (vector? line) (seq (reached line [summit]))))))]
    ;; the way up alone first: it is found much sooner than a long route
    (when (and (up? (mapv #(vec (take 2 (points (at %)))) [leg (inc leg) (+ leg 2)]))
               (up? (draft/stops longer)))
      longer)))

(defn add-peak
  "The draft's points with one more: the nearest summit the way doesn't pass yet and that has a way up. {:points :peak},
  {:peak nil} when there is none, {:peak nil :no_peaks true} where the summits aren't downloaded."
  [ds body]
  (let [{:keys [points] :as d} (check body)
        stops  (draft/stops d)]
    (cond
      (>= (count points) draft/max-points) (wrong (i18n/t "A route can have at most {0} points." draft/max-points))
      (roads-missing stops) {:need (routing/offer (roads-missing stops))}
      (not (peaks/known-at? (second (first points)) (ffirst points))) {:peak nil :no_peaks true}
      :else
      (let [[line {:keys [distance]}] (line-through ds d stops)
            far    (min peak-near-m (max 1500 (* 0.15 distance)))
            all    (peaks/in-box ds (box-around line far))
            up     (set (map :id (reached line all)))
            spots  (vec (explored/between line 100))
            vias   (route/via-indices line points)
            near   #(let [at (place-of %) spot (spots (route/nearest spots at))] [(route/metres at spot) spot %])]
        (loop [left (->> (remove (comp up :id) all) (map near) (filter #(<= (first %) far)) (sort-by first))
               until (+ (System/currentTimeMillis) peak-wait-ms)]
          (if-let [[_ spot p] (when (< (System/currentTimeMillis) until) (first left))]
            (if-let [longer (with-peak ds d (route/leg-at line vias spot) p)]
              {:points (:points longer) :peak (for-page p)}
              (recur (rest left) until))
            {:peak nil}))))))

;; ---------------------------------------------------------------------------
;; Saved routes

(def ^:private shape-points "For the small drawing in the list." 60)

(defn- in-list [{:keys [line sport] :as r}]
  (let [every (max 1 (quot (count line) shape-points))]
    (-> (select-keys r [:id :name :sport :pref :climbs :explore :pathless :closed :points :created_at :garmin_sent_at
                         :coros_sent_at :changed_at])
        (assoc :figures (with-time sport (:figures r))
               :shape (mapv #(vec (take 2 %)) (concat (take-nth every line) [(peek line)]))))))

(defn saved
  "The saved routes, those with a link with its `:shared_url`."
  [ds]
  (let [urls (sharing/urls ds)]
    (mapv #(let [r (in-list %) url (urls (:id r))] (cond-> r url (assoc :shared_url url))) (db/routes ds))))

(defn overview
  "What the page starts with: the saved routes and the roads on this machine."
  [ds]
  (learn-soon! ds)
  (explored/prepare! ds)
  {:routes (saved ds) :squares (routing/squares) :services (push/route-services ds)
   :sharing (sharing/can-share?)})

(defn- way-to-save
  "[line figures] of the draft `d`: the `:line` the page shows, if it sent it, else the way through the points."
  [ds d {:keys [line no_heights]}]
  (if line
    (let [[line figures] (with-figures d (check-line! line))] [line (with-gaps line figures no_heights)])
    (line-through ds (assoc d :as-shown? true) (draft/stops d))))

(defn save!
  "Saves the draft with its way. Returns the overview's list and the new id."
  [ds body]
  (let [route-name (check-name! (:name body))
        d          (check body)
        [line figures] (way-to-save ds d body)
        id         (db/save-route! ds (assoc d :name route-name :line line :figures figures))]
    {:id id :routes (saved ds)}))

(defn open
  "A saved route with its line; nil when this athlete has none with this id."
  [ds id]
  (when-let [{:keys [line figures] :as r} (when id (first (db/routes ds id)))]
    (merge (select-keys r [:id :name :sport :pref :climbs :explore :pathless :closed :points :changed_at])
           (shown ds r line figures))))

(defn- there [ds id] (when id (first (db/routes ds id))))
(defn- there? [ds id] (some? (there ds id)))

(defn update!
  "Puts the draft in the place of a saved route, which keeps its name, its link and what was sent of it; nil when this
  athlete has no such route. The link has no pictures until the page makes new ones."
  [ds id body]
  (when-let [before (there ds id)]
    (let [d              (check body)
          [line figures] (way-to-save ds d body)]
      (when (db/update-route! ds id (assoc d :line line :figures figures))
        (keep-edited! (merge before (check before) {:edit (draft/saved-edit before)}) ; for going back
                      (:line before) (:figures before))
        {:id id :routes (saved ds)}))))

(defn rename! [ds id new-name]
  (when (there? ds id)
    (db/rename-route! ds id (check-name! new-name))
    {:routes (saved ds)}))

(defn delete! [ds id]
  (when (there? ds id)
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

(defn share!
  "Gives a saved route its link, with the pictures the page made of it; nil when this athlete has no such route."
  [ds id pictures]
  (when (there? ds id)
    (when-let [url (sharing/share! ds id pictures)] {:url url :routes (saved ds)})))

(defn new-pictures!
  "The pictures of a route that was updated, for the link it has; never makes one. They are left out when the route
  was changed again since `:changed_at`."
  [ds id {:keys [changed_at] :as pictures}]
  (when (there? ds id)
    (sharing/new-pictures! ds id changed_at pictures)
    {:routes (saved ds)}))

(defn stop-sharing!
  "Ends the link of a saved route."
  [ds id]
  (when (there? ds id)
    (db/stop-sharing-route! ds id)
    {:routes (saved ds)}))
