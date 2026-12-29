(ns coach.motion
  "Pure. The timing of the animations: what is drawn after some seconds, and what the counters say. The drawings are
  coach.motion-canvas's.")

(def drawing-s "Seconds in which the activities are drawn one after another." 14.0)
(def ending-s "Seconds of the ending: the months merge, the stack folds flat." 2.2)
(def total-s (+ drawing-s ending-s))
(def max-layers "The stack turns, so all its lines are drawn again in every frame: a phone can't do more." 250)

(defn- clamp [x] (max 0.0 (min 1.0 (double x))))

(defn state
  "After `t` seconds of an animation with `n` activities: `:at`, how many are drawn (1.5: one and half of the second),
  and `:ending` from 0 to 1."
  [t n]
  {:at     (* n (clamp (/ t drawing-s)))
   ;; the seconds don't add up exactly, and the end has to be 1
   :ending (if (>= t total-s) 1.0 (clamp (/ (- t drawing-s) ending-s)))})

(defn freshness
  "How new the line of activity `i` is, from 1 while it is drawn to 0: a twentieth of the running time later."
  [i at n]
  (clamp (- 1 (/ (- at i 1) (* 0.05 n)))))

(defn few
  "How much a drawing of `n` lines needs stronger ones, from 1 (up to 10 lines) to 0 (from 160); each doubling takes a
  quarter."
  [n]
  (clamp (- 1 (/ (Math/log (/ (max 1 n) 10.0)) (* 4 (Math/log 2))))))

(defn running
  "The totals after 0, 1, 2 ... of the activities, so that no frame adds up a whole year."
  [acts]
  (vec (reductions (fn [sums a] (merge-with + sums (merge {:km 0 :hours 0 :climb_m 0}
                                                          (select-keys a [:km :hours :climb_m]))))
                   {:km 0.0 :hours 0.0 :climb_m 0.0} acts)))

(defn so-far
  "The counters at `at`, from the activities and their `running` totals: {:sessions :km :hours :climb_m}, and the
  activity being drawn as `:now` (nil at the end)."
  [acts sums at]
  (let [whole (int (Math/floor at))
        now   (nth acts whole nil)]
    (assoc (into {} (map (fn [[k v]] [k (+ v (* (- at whole) (or (k now) 0)))])) (nth sums whole))
           :sessions whole :now now)))

(defn columns "The columns of a grid with `n` small drawings." [n]
  (cond (<= n 12) 3 (<= n 16) 4 :else 5))

(defn ending
  "What One way says at its end: `:city` when the target is within a tenth of the distance, `:around` (times round the
  Earth, to one decimal) beyond half the way round, else nil."
  [km target-km around-km]
  (cond (> km (/ around-km 2))               {:around (/ (Math/round (double (* 10 (/ km around-km)))) 10.0)}
        (<= (abs (- km target-km)) (* 0.1 km)) {:city true}))
