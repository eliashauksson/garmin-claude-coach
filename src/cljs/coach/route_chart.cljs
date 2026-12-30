(ns coach.route-chart
  "The height profile of a planned route, drawn into an svg: in the route builder and on the page of a shared route."
  (:require [clojure.string :as str]
            [coach.route :as route]))

(def room "Around the drawing, in px." {:left 40 :right 8 :top 8 :bottom 30})

(defn- first-of [n steps] (or (some #(when (<= (/ n %) 1) %) steps) (peek steps)))

(defn draw!
  "The profile (coach.route/profile) with the ground below, in the size the page gives the svg `node`; `here` is the
  sample to mark, or nil."
  [^js node profile here]
  (let [{:keys [step h kinds]} profile
        {:keys [left right top bottom]} room
        wide (.-clientWidth node) tall (.-clientHeight node)
        w    (- wide left right) hh (- tall top bottom) n (count h)]
    (when (and (pos? w) (> n 1))
      (let [high  (reduce max h) low (reduce min h)
            need  (* 1.08 (max 120 (- high low)))
            low   (* 10 (js/Math.floor (/ (- (+ high low) need) 20)))
            x     (fn [i] (+ left (/ (* w i) (dec n))))
            y     (fn [v] (+ top (* hh (- 1 (/ (- v low) need)))))
            f     #(route/fixed % 1)
            every (max 1 (js/Math.floor (/ n w)))
            line  (str/join "L" (for [i (concat (range 0 (dec n) every) [(dec n)])]
                                  (str (f (x i)) "," (f (y (h i))))))
            total (/ (* step (dec n)) 1000)
            gap   (first-of (/ total (max 1 (/ w 62))) [0.5 1 2 5 10 20 50 100])
            tick  (first-of (/ need 3.2) [50 100 200 400 800 1600])
            base  (+ top hh)]
        (set! (.-innerHTML node)
              (str
               (str/join (for [v (range (* tick (js/Math.ceil (/ low tick))) (+ low need) tick)]
                           (str "<path class=\"grid\" d=\"M" left "," (f (y v)) "H" (- wide right) "\"/>"
                                "<text x=\"" (- left 6) "\" y=\"" (f (+ 4 (y v))) "\" text-anchor=\"end\">" v
                                "</text>")))
               "<path class=\"area\" d=\"M" line "L" (f (x (dec n))) "," base "L" left "," base "Z\"/>"
               "<path class=\"line\" d=\"M" line "\"/>"
               (str/join (for [[from to g] (route/runs (map route/ground-of (rest kinds)))]
                           (str "<rect class=\"ground-" g "\" x=\"" (f (x from)) "\" y=\"" (+ base 2) "\" width=\""
                                (f (+ 0.3 (- (x to) (x from)))) "\" height=\"6\"/>")))
               (str/join (for [k (range 0 total gap)
                               :let [px (+ left (/ (* w k) total))]
                               :when (or (zero? k) (< px (- wide 34)))]
                           (str "<text x=\"" (f px) "\" y=\"" (- tall 4) "\" text-anchor=\""
                                (if (zero? k) "start\">0 km" (str "middle\">" k)) "</text>")))
               (when here
                 (str "<path class=\"here-line\" d=\"M" (f (x here)) "," top "V" base "\"/>"
                      "<circle class=\"here-dot\" cx=\"" (f (x here)) "\" cy=\"" (f (y (h here)))
                      "\" r=\"4.5\"/>"))))))))
