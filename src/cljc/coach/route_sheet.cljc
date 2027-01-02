(ns coach.route-sheet
  "Pure. How much of the route builder's panel a phone shows, in the builder's state (coach.route-page): all of it,
  folded to the figures and the profile (`:low?`), or only its handle (`:away?`; `:low?` is then the size it comes
  back to).")

(defn moved
  "The state after the handle was tapped (:tap) or swiped (:up, :down). A tap puts the panel away and brings it back as
  it was, a swipe goes one size further."
  [{:keys [low? away?] :as s} gesture]
  (case gesture
    :tap  (assoc s :away? (not away?))
    :up   (if away? (assoc s :away? false) (assoc s :low? false))
    :down (if low? (assoc s :away? true) (assoc s :low? true))))

(defn- to-answer
  "What the panel has for the athlete to read or answer."
  [{:keys [need error no-peaks? offer section loops]}]
  (cond-> #{}
    need                          (conj :need)
    error                         (conj :error)
    no-peaks?                     (conj :no-peaks)
    offer                         (conj :offer)
    (seq (:shown loops))          (conj :loops)
    section                       (conj :section)
    (= 2 (count (:marks section))) (conj :marked)
    (:new section)                (conj :section-new)
    (:error section)              (conj :section-error)))

(defn brought-back
  "The state `after` a change, with a panel that was put away back in sight if there is something new to read or answer."
  [before after]
  (cond-> after
    (and (:away? before) (:away? after) (not-every? (to-answer before) (to-answer after))) (assoc :away? false)))
