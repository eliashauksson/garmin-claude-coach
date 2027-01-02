(ns coach.years
  "Pure. Running totals of the years against each other, from what was done on each day: [[date family sec km m-up n] …]
  (`coach.looking-back/years`). Days line up by month and day, so that a leap year doesn't shift the rest of the year.")

(def measures "What can be added up: key → a function of a row."
  {"hours" (fn [[_ _ sec]] (/ sec 3600)) "km" (fn [[_ _ _ km]] km) "up" (fn [[_ _ _ _ up]] up)
   "n" (fn [[_ _ _ _ _ n]] n)})

(def ^:private month-starts "The day of a leap year each month starts on, the first one being 0."
  (vec (reductions + 0 [31 29 31 30 31 30 31 31 30 31 30 31])))

(defn- number [s] #?(:clj (parse-long s) :cljs (js/parseInt s 10)))

(defn day-index "0 for 1 January to 365 for 31 December, the same in every year." [date]
  (+ (month-starts (dec (number (subs date 5 7)))) (dec (number (subs date 8 10)))))

(defn month-of "The month (0 to 11) of a day index." [i]
  (dec (count (take-while #(<= % i) month-starts))))

(defn day-of "The day of the month (1 to 31) of a day index." [i] (inc (- i (month-starts (month-of i)))))

(defn month-middle "The day index in the middle of a month (0 to 11)." [m]
  (/ (+ (month-starts m) (month-starts (inc m))) 2))

(defn years-in "The years with activities of the family (nil: of all), newest first." [days family]
  (->> days
       (filter #(or (nil? family) (= family (second %))))
       (map #(number (subs (first %) 0 4)))
       distinct (sort >) vec))

(defn- of-year [days family year]
  (filter #(and (= year (number (subs (first %) 0 4))) (or (nil? family) (= family (second %)))) days))

(defn total
  "What a year came to by the day `upto` (a day index, included)."
  [days family measure year upto]
  (transduce (comp (filter #(<= (day-index (first %)) upto)) (map (measures measure))) + 0 (of-year days family year)))

(defn against
  "Two totals compared as they are shown, in whole numbers: [:same], [:about] when only the rounded ones are the same,
  [:more n] or [:less n]."
  [now before]
  (let [whole #?(:clj #(Math/round (double %)) :cljs js/Math.round)
        by    (- (whole now) (whole before))]
    (cond (pos? by)                      [:more by]
          (neg? by)                      [:less (- by)]
          (< (abs (- now before)) 1e-6)  [:same]
          :else                          [:about])))

(defn running
  "The running total of a year for each day from 0 to `upto`: [[day total] …]."
  [days family measure year upto]
  (let [f      (measures measure)
        by-day (reduce (fn [m row] (update m (day-index (first row)) (fnil + 0) (f row))) {}
                       (of-year days family year))]
    (->> (range (inc upto))
         (reductions (fn [[_ sum] i] [i (+ sum (get by-day i 0))]) [-1 0])
         rest vec)))

(defn biggest-months
  "The `n` months with the most: [[\"2026-05\" total] …]."
  [days family measure n]
  (let [f (measures measure)]
    (->> days
         (filter #(or (nil? family) (= family (second %))))
         (reduce (fn [m row] (update m (subs (first row) 0 7) (fnil + 0) (f row))) {})
         (filter (comp pos? val))
         (sort-by (juxt (comp - val) key))
         (take n) vec)))
