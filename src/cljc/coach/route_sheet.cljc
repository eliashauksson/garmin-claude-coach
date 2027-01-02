(ns coach.route-sheet
  "Pure. How much of the route builder's panel a phone shows, in the builder's state (coach.route-page): all of it,
  folded to the figures and the profile (`:low?`), or only its handle (`:away?`; `:low?` is then the size it comes
  back to).")

(defn moved
  "The state after the handle was tapped (:tap), swiped (:up, :down) or pressed without a finger on it (:next). A tap
  puts the panel away and brings it back as it was, a swipe goes one size further, and a key, which can't swipe, goes
  through all three sizes."
  [{:keys [low? away?] :as s} gesture]
  (case gesture
    :tap  (assoc s :away? (not away?))
    :up   (if away? (assoc s :away? false) (assoc s :low? false))
    :down (cond away? s, low? (assoc s :away? true), :else (assoc s :low? true))
    :next (cond away? (assoc s :away? false :low? true), low? (assoc s :low? false), :else (assoc s :away? true))))

(defn chosen
  "The state with the suggested loop on the map as the athlete's choice, which no other one found later replaces."
  [s]
  (cond-> s (:on (:loops s)) (assoc-in [:loops :picked?] true)))

(defn search-over
  "The state when the search for loops can't go on, `why` being what the panel then says ({:need …}, {:error …} …).
  Without a choice that takes the place of the loops; a chosen one stays, and only the search ends."
  [s why]
  (if (:picked? (:loops s))
    (update s :loops assoc :busy? false :over? true)
    (merge s why {:loops nil})))

(defn searching?
  "Whether the search `run` still goes on."
  [s run]
  (and (= run (:run (:loops s))) (not (:over? (:loops s)))))

(defn opened
  "The state with the suggested loop on the map opened: its figures and profile under Draw, folded. The list stays."
  [s]
  (-> (chosen s) (assoc :tab "draw" :low? true :away? false) (update :fit inc)))

(defn- to-answer
  "What the panel has for the athlete to read or answer, {what its value}: with another value it is something new."
  [{:keys [need error no-peaks? offer section loops squares sending sharing-panel saved naming]}]
  (into {} (filter (comp some? val))
        {:need          need
         :download      (seq (for [{:keys [square error]} squares :when (and error (some #(= square (:square %)) need))]
                               [square error]))
         :error         error
         :no-peaks      (when no-peaks? true)
         :offer         (:for offer)
         :loops         (when (seq (:shown loops)) (:run loops))
         :no-loop       (when (and loops (not (:busy? loops)) (empty? (:shown loops))) (:run loops))
         :section       (when section true)
         :marked        (when (= 2 (count (:marks section))) true)
         :section-new   (when (:new section) true)
         :section-error (:error section)
         :sending       (not-empty (select-keys sending [:id :service :error :sent]))
         :sharing       (when sharing-panel [(:error sharing-panel) (keep :shared_url saved)])
         :naming        (:error naming)}))

(defn brought-back
  "The state `after` a change, with a panel that was put away back in sight if there is something new to read or answer.
  `off-road` gives for a state the point that no road leads to, or nil."
  [before after off-road]
  (if (and (:away? before) (:away? after)
           (let [known (to-answer before) place (off-road after)]
             (or (some (fn [[k v]] (not= v (known k))) (to-answer after))
                 (and place (not= place (off-road before))))))
    (assoc after :away? false)
    after))
