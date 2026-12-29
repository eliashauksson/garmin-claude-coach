(ns coach.motion
  "Pure. The timing of the animations: what is drawn after some seconds, and what the counters say. The drawings are
  coach.motion-canvas's."
  (:require [clojure.string :as str]))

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

(defn year-before
  "The day after the same date a year ago (\"2025-12-29\" -> \"2024-12-30\"), so that the time frame is a whole year.
  29 February goes by the 28th."
  [date]
  (let [[y m d] (map #?(:clj parse-long :cljs #(js/parseInt % 10)) (str/split date #"-"))
        y     (dec y)
        leap? (and (zero? (mod y 4)) (or (pos? (mod y 100)) (zero? (mod y 400))))
        long  (case m 2 (if leap? 29 28) (4 6 9 11) 30 31)
        [y m d] (cond (< d long) [y m (inc d)] (< m 12) [y (inc m) 1] :else [(inc y) 1 1])
        two   (fn [n] (str (when (< n 10) "0") n))]
    (str y "-" (two m) "-" (two d))))

(defn shown
  "Totals as the counters show them: whole kilometres, activities and metres, hours to a tenth, as coach.year/totals
  rounds them. First to the metre, as a sum of kilometres can be a hair below a half."
  [{:keys [km hours climb_m] :as sums}]
  (let [whole (fn [x] (Math/round (double x)))]
    (assoc sums :km (whole (/ (whole (* 1000 km)) 1000.0)) :hours (/ (whole (* 10 hours)) 10.0)
           :climb_m (whole climb_m))))

(defn dark
  "A colour [r g b] of the map in the animations' dark: as CSS has `invert(1) hue-rotate(180deg) grayscale(.8)
  brightness(.8) contrast(1.05)`, each step within 0 to 255. Worked out here, as Safari's canvas knows no filters and
  a film needs one."
  [rgb]
  (let [within #(max 0.0 (min 255.0 %))
        times  (fn [rows v] (mapv (fn [row] (within (reduce + (map * row v)))) rows))
        turned (times [[-0.574 1.43 0.144] [0.426 0.43 0.144] [0.426 1.43 -0.856]] (map #(- 255 %) rgb))
        grey   (* 0.8 (reduce + (map * [0.2126 0.7152 0.0722] turned)))]
    (mapv #(Math/round (double (within (+ 127.5 (* 1.05 (- (* 0.8 (+ grey (* 0.2 %))) 127.5)))))) turned)))

(defn columns "The columns of a grid with `n` small drawings." [n]
  (cond (<= n 12) 3 (<= n 16) 4 :else 5))

(defn ending
  "What One way says at its end: `:city` when the target is within a tenth of the distance, `:around` (times round the
  Earth, to one decimal) beyond half the way round, else nil."
  [km target-km around-km]
  (cond (> km (/ around-km 2))               {:around (/ (Math/round (double (* 10 (/ km around-km)))) 10.0)}
        (<= (abs (- km target-km)) (* 0.1 km)) {:city true}))

(def ^:private dive-share "The part of the drawing in which One way's camera comes down to the start." 0.12)

(defn globe-size
  "How many times larger than the picture One way's globe is, for a line of `km` (`earth-km` is the Earth's radius) with
  the `share` of it drawn and the `ending` at: from the size that shows the whole line, never less than the whole globe,
  down to three times that near the line's end, and back up in the ending."
  [km earth-km share ending]
  (let [ease  (fn [x] (let [x (clamp x)] (* x x (- 3 (* 2 x)))))
        whole (max 1.0 (min 8.0 (/ 0.9 (max 1e-6 (/ km (double earth-km))))))
        near  (min 16.0 (* 3 whole))]
    (* whole (Math/pow (/ near whole) (* (ease (/ share dive-share)) (- 1 (ease ending)))))))

;; ---------------------------------------------------------------------------
;; Place by place: the places one after another, then all together

(def ^:private first-place-s "Seconds in which the routes of the place with the most activities are drawn." 7.0)
(def ^:private least-place-s "And at least, however few a place has." 1.2)
(def ^:private pause-s "A finished place stays a moment." 0.5)
(def ^:private flight-s "Seconds of the flight to the next place, or up to the map with all of them." 2.0)
(def ^:private places-max-s "The places that don't fit into this come only in the ending, all at once." 90.0)
(def ^:private overview-s "Seconds of the ending: the map with all places." 4.0)

(defn timetable
  "When each place has its turn, from their numbers of activities (the most first): `:slots` {:begin :draw} in seconds,
  `:ending`, when the map with all places begins (nil with a single one), and `:total`."
  [counts]
  (let [draws (map (fn [n] (max least-place-s (* first-place-s (Math/sqrt (/ n (double (first counts))))))) counts)
        slots (->> (map (fn [begin draw] {:begin begin :draw draw})
                        (reductions + 0.0 (map #(+ % pause-s flight-s) draws))
                        draws)
                   (take-while #(<= (+ (:begin %) (:draw %)) places-max-s))
                   vec)
        done  (let [{:keys [begin draw]} (peek slots)] (+ begin draw))]
    (if (next counts)
      {:slots slots :ending (+ done pause-s flight-s) :total (+ done pause-s flight-s overview-s)}
      {:slots slots :ending nil :total done})))

(defn at-place
  "What shows after `t` seconds of a `timetable`: `:place` (its index) with `:part`, how much of its time is over, or
  with `:flight`, how much of the way from there to the next picture; or `:ending`. All go from 0 to 1."
  [{:keys [slots ending total]} t]
  (if (and ending (>= t ending))
    {:ending (if (>= t total) 1.0 (clamp (/ (- t ending) (- total ending))))}
    (let [i (dec (count (take-while #(<= (:begin %) t) slots)))
          {:keys [begin draw]} (slots i)
          gone (- t begin draw pause-s)]
      (if (and ending (>= gone 0))
        {:place i :flight (clamp (/ gone flight-s))}
        {:place i :part (clamp (/ (- t begin) draw))}))))

(def ^:private rho "How much a flight prefers height to way; 1.42 looked best to people (van Wijk and Nuij)." 1.42)

(defn flight-view
  "The view at `part` (0 to 1) of a flight between the views `a` and `b`, {:x :y :zoom} in pixels of the world at zoom
  0: up, over and down again, so that the picture passes at an even speed. `size` is the picture's in pixels.
  J. van Wijk and W. Nuij, Smooth and efficient zooming and panning, 2003."
  [a b size part]
  (let [width (fn [zoom] (/ size (Math/pow 2 zoom))) ; how much of the world shows
        w0 (width (:zoom a)) w1 (width (:zoom b))
        dx (- (:x b) (:x a)) dy (- (:y b) (:y a))
        d  (Math/sqrt (+ (* dx dx) (* dy dy)))
        at (fn [way w]
             {:x (+ (:x a) (* way dx)) :y (+ (:y a) (* way dy)) :zoom (/ (Math/log (/ size w)) (Math/log 2))})]
    (cond
      (<= part 0) a
      (>= part 1) b
      (< d (* 1e-6 w0)) (at part (* w0 (Math/pow (/ w1 w0) part)))
      :else
      (let [rho2 (* rho rho)
            r    (fn [w sign]
                   (let [b (/ (+ (- (* w1 w1) (* w0 w0)) (* sign rho2 rho2 d d)) (* 2 w rho2 d))]
                     (Math/log (- (Math/sqrt (inc (* b b))) b))))
            r0   (r w0 1) r1 (r w1 -1)
            now  (+ r0 (* part (- r1 r0)))]
        (at (/ (* w0 (- (* (Math/cosh r0) (Math/tanh now)) (Math/sinh r0))) (* rho2 d))
            (/ (* w0 (Math/cosh r0)) (Math/cosh now)))))))

(defn haste
  "How fast the pace of a place's routes rises, for `way-at`: so that one as long as the `usual` one is over a little
  after half the time, however much longer the `longest` is. The camera is near for that long."
  [longest usual]
  (max 2.0 (min 6.0 (/ (Math/log (/ usual (double longest))) (Math/log 0.55)))))

(defn way-at
  "The way every route of a place has covered at `part` of its time, when the longest is `longest`. All go at the same
  pace, and it rises with `haste`, or the short ones would be over at once beside a long ride."
  [part longest haste]
  (* longest (Math/pow part haste)))

(defn part-at "The `part` at which a route has covered `way`: `way-at` the other way round." [way longest haste]
  (Math/pow (/ way (double longest)) (/ 1.0 haste)))

(defn foreseen
  "`boxes` [x0 y0 x1 y1], each what is drawn at one moment and never smaller than the one before, as the camera should
  frame them: every edge is the mean of its next `n` ones, twice. So it moves smoothly and is always there in time."
  [boxes n]
  (let [ahead (fn [boxes]
                (mapv (fn [i]
                        (let [next-ones (map #(boxes (min (dec (count boxes)) (+ i %))) (range n))]
                          (mapv #(/ % (double n)) (apply map + next-ones))))
                      (range (count boxes))))]
    (ahead (ahead (vec boxes)))))
