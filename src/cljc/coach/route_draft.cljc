(ns coach.route-draft
  "Pure. The route the athlete is drawing and its undo and redo: {:now draft :past [] :future []}. A draft is
  {:name :sport :pref :climbs :explore :pathless :closed :points}, `:climbs` as in coach.route/setting, `:explore` when
  ways the athlete hasn't been on are preferred, `:pathless` what parts without a path may cross
  (coach.route/allowed-at-first), missing while there are none and false when the athlete doesn't want any;
  its points are [lon lat], a closed one ends where it starts. A point [lon lat true] is reached in a straight line from
  the one before it, whatever is there; the start of a round trip so from the last one.
  `:edit` names a way that isn't simply the engine's through these points: one with a section changed
  (coach.routes/section!) or a saved one (`saved-edit`). With other points it means nothing."
  (:require [coach.route :as route]))

(def max-points "As many points as the server takes (coach.routes)." 50)
(def ^:private max-past 80)

(def empty-draft {:name nil :sport "gravel" :pref 1 :climbs 0 :explore false :closed false :points []})
(def fresh {:now empty-draft :past [] :future []})

(defn change
  "`f` applied to the draft, undoable. A change that changes nothing is none, and one with too many points isn't made."
  [{:keys [now past] :as h} f & args]
  (let [new (apply f now args)]
    (if (or (= new now) (> (count (:points new)) max-points))
      h
      {:now new :past (vec (take-last max-past (conj past now))) :future []})))

(defn undo [{:keys [now past future] :as h}]
  (if (seq past) {:now (peek past) :past (pop past) :future (conj future now)} h))

(defn redo [{:keys [now past future] :as h}]
  (if (seq future) {:now (peek future) :past (conj past now) :future (pop future)} h))

(defn renewed
  "A draft as an older version kept it in the browser: without `:explore`, with `:flat` true for avoided climbs."
  [{:keys [flat] :as draft}]
  (cond-> (-> (dissoc draft :flat) (update :explore boolean) (update :climbs #(or % (if flat 1 0))))
    (:as draft) (update-in [:as 1] renewed)))

(defn question
  "What the way depends on."
  [draft]
  (let [{:keys [sport pathless] :as draft} (renewed draft)]
    (cond-> (select-keys draft [:sport :pref :climbs :explore :closed :points :edit])
      (and pathless (route/on-foot? sport)) (assoc :pathless pathless))))

(defn saved-edit "The `:edit` of a saved route, as it is since its last change." [{:keys [id changed_at]}]
  (str "saved:" id ":" changed_at))

(defn as-saved
  "The draft as the saved `route` it now is: `:as` is [id question changed-at]."
  [draft {:keys [id changed_at] :as route}]
  (let [d (assoc draft :edit (saved-edit route))]
    (assoc d :as [id (question d) changed_at])))

(defn once-saved
  "The draft `now` after `d` was saved as `route`: it is that one, or, if it was changed meanwhile, comes from it.
  Another one opened meanwhile stays what it is."
  [now d route]
  (cond
    (= (question now) (question d)) (assoc (as-saved now route) :name (:name route))
    (= (:as now) (:as d))           (assoc now :as (:as (as-saved d route)))
    :else                           now))

(defn named "The draft with a name for its way, which it may have." [draft edit]
  (cond-> draft (nil? (:edit draft)) (assoc :edit edit)))

(defn- size [{:keys [figures]}] (mapv #(Math/round (double (get figures % 0))) [:distance :up]))

(defn saved-id
  "The one of the `saved` routes that is the `draft` with the way `found`, or nil: the draft remembers as what it was
  saved or opened (`:as`), the saved one wasn't changed since, and its length and climbing are the same (an older
  draft's way is looked for again after a reload, perhaps on newer roads)."
  [{[id as changed-at] :as :as draft} found saved]
  (when (and id found (= as (question draft))
             (some #(and (= id (:id %)) (= changed-at (:changed_at %)) (= (size %) (size found))) saved))
    id))

(defn origin
  "The one of the `saved` routes the `draft` was opened from or saved as, changed since or not; nil when it is gone."
  [{[id] :as} saved]
  (when id (first (filter #(= id (:id %)) saved))))

(defn changed-since?
  "Whether the saved route was changed after it was sent (`sent-at`, nil when it never was)."
  [{:keys [changed_at]} sent-at]
  (boolean (and sent-at changed_at (neg? (compare sent-at changed_at)))))

(defn device-for
  "The device a route goes to when the athlete presses Send (`device` nil), has picked one, or wants to pick (0): the
  one the page shows, which another tab may have changed on the server since. COROS has none."
  [service device services]
  (when (= "garmin" service) (or device (get-in services [:garmin :device :id]))))

(defn added
  "The place of the first of `points` that isn't among those `before`, [lon lat]."
  [before points]
  (let [place #(vec (take 2 %))]
    (first (remove (set (map place before)) (map place points)))))

(defn add-point [draft p] (update draft :points conj p))

(defn straight? "Whether the way to this point is a straight line." [p] (true? (nth p 2 nil)))
(defn- as [p straight] (cond-> (vec (take 2 p)) straight (conj true)))

(defn straighten
  "The way to point `i` as a straight line, or along paths again."
  [draft i straight]
  (update-in draft [:points i] as straight))

(defn insert-point
  "`p` between the points `leg` and `leg` + 1; a straight line stays one on both sides."
  [{:keys [points] :as draft} leg p]
  (let [p (as p (straight? (nth points (mod (inc leg) (count points)))))]
    (assoc draft :points (vec (concat (take (inc leg) points) [p] (drop (inc leg) points))))))

(defn move-point [draft i p] (update-in draft [:points i] #(as p (straight? %))))

;; the legs, each as the index of the point it leads to with its two ends
(defn- legs [{:keys [closed points]}]
  (let [at #(vec (take 2 %)) n (count points)]
    (for [i (range (if closed 0 1) n) :when (> n 1)] [i [(at (nth points (mod (dec i) n))) (at (nth points i))]])))

(defn new-legs
  "The points that are reached along paths, in a way `before` (a draft, or nil) didn't have."
  [draft before]
  (let [known (set (map second (when before (legs before))))]
    (for [[i ends] (legs draft) :when (not (or (known ends) (straight? (nth (:points draft) i))))] i)))

(defn- from-its-start
  "Nothing leads to the start of a way that isn't a round trip."
  [{:keys [closed points] :as draft}]
  (cond-> draft (and (not closed) (seq points)) (straighten 0 false)))

(defn remove-point [draft i]
  (let [d (update draft :points #(vec (concat (take i %) (drop (inc i) %))))]
    (from-its-start (cond-> d (< (count (:points d)) 2) (assoc :closed false)))))

(defn close
  "Back to the start, in a straight line if `straight`."
  [draft straight]
  (cond-> draft (> (count (:points draft)) 1) (-> (assoc :closed true) (straighten 0 straight))))

(defn start-at
  "A round trip that starts at its point `i` instead."
  [{:keys [closed] :as draft} i]
  (cond-> draft closed (update :points #(vec (concat (drop i %) (take i %))))))

(defn turn-around
  "The same way in the other direction; a round trip keeps its start."
  [{:keys [closed points] :as draft}]
  (let [;; what led from a point to the next one now leads to it
        turned (mapv (fn [p after] (as p (straight? after))) points (concat (rest points) (take 1 points)))]
    (from-its-start
     (assoc draft :points (if closed (into (vec (take 1 turned)) (reverse (rest turned))) (vec (reverse turned)))))))

(defn clear "An empty map, no longer the saved route it was; a new route has no parts without a path at first." [draft]
  (-> draft (dissoc :as :edit :pathless) (assoc :points [] :closed false :name nil)))

(defn stops
  "The points the way goes through: a round trip's start again at the end."
  [{:keys [points closed]}]
  (cond-> (vec points) (and closed (> (count points) 1)) (conj (first points))))
