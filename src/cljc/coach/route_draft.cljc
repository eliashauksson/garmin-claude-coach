(ns coach.route-draft
  "Pure. The route the athlete is drawing and its undo and redo: {:now draft :past [] :future []}. A draft is
  {:name :sport :pref :flat :closed :points}; its points are [lon lat], a closed one ends where it starts.")

(def max-points "As many points as the server takes (coach.routes)." 50)
(def ^:private max-past 80)

(def empty-draft {:name nil :sport "gravel" :pref 1 :flat false :closed false :points []})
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

(defn add-point [draft p] (update draft :points conj p))

(defn insert-point
  "`p` between the points `leg` and `leg` + 1."
  [draft leg p]
  (update draft :points #(vec (concat (take (inc leg) %) [p] (drop (inc leg) %)))))

(defn move-point [draft i p] (assoc-in draft [:points i] p))

(defn remove-point [draft i]
  (let [d (update draft :points #(vec (concat (take i %) (drop (inc i) %))))]
    (cond-> d (< (count (:points d)) 2) (assoc :closed false))))

(defn close [draft] (cond-> draft (> (count (:points draft)) 1) (assoc :closed true)))

(defn start-at
  "A round trip that starts at its point `i` instead."
  [{:keys [closed] :as draft} i]
  (cond-> draft closed (update :points #(vec (concat (drop i %) (take i %))))))

(defn turn-around
  "The same way in the other direction; a round trip keeps its start."
  [{:keys [closed] :as draft}]
  (update draft :points #(if closed (into (vec (take 1 %)) (reverse (rest %))) (vec (reverse %)))))

(defn clear [draft] (assoc draft :points [] :closed false :name nil))

(defn stops
  "The points the way goes through: a round trip's start again at the end."
  [{:keys [points closed]}]
  (cond-> (vec points) (and closed (> (count points) 1)) (conj (first points))))
