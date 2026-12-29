(ns coach.motion-test
  (:require [clojure.test :refer [deftest is testing]]
            [clojure.walk]
            [coach.motion :as motion]))

(deftest state-test
  (is (= {:at 0.0 :ending 0.0} (motion/state 0 100)))
  (is (= {:at 50.0 :ending 0.0} (motion/state 7 100)))
  (is (= {:at 100.0 :ending 0.0} (motion/state 14 100)) "all drawn before the ending begins")
  (is (= {:at 100.0 :ending 1.0} (motion/state motion/total-s 100) (motion/state 99 100))
      "the end is exactly 1: One way names its city there")
  (let [states (map #(motion/state (/ % 10.0) 100) (range 200))]
    (is (apply <= (map :at states)))
    (is (apply <= (map :ending states)))))

(deftest freshness-test
  (testing "of 100 activities a line fades over 5, of 1000 over 50"
    (is (= [1.0 1.0 0.5 0.0 0.0] (map #(motion/freshness 10 % 100) [10.5 11 13.5 16 40])))
    (is (= 0.5 (motion/freshness 10 36 1000)))))

(deftest few-test
  (is (= [1.0 1.0 0.75 0.5 0.0 0.0] (map #(/ (Math/round (* 1000 (motion/few %))) 1000.0) [0 10 20 40 160 3000]))))

(deftest so-far-test
  (let [acts [{:km 10.0 :hours 1.0 :climb_m 100} {:km 10.0 :hours 2.0}]
        sums (motion/running acts)]
    (is (= {:sessions 0 :km 0.0 :hours 0.0 :climb_m 0.0 :now (first acts)} (motion/so-far acts sums 0.0)))
    (is (= {:sessions 1 :km 15.0 :hours 2.0 :climb_m 100.0 :now (second acts)} (motion/so-far acts sums 1.5)))
    (is (= {:sessions 2 :km 20.0 :hours 3.0 :climb_m 100.0 :now nil} (motion/so-far acts sums 2.0)))))

(deftest columns-test
  (is (= [3 4 4 5] (map motion/columns [12 13 16 17]))))

(deftest ending-test
  (let [around 40030.0]
    (is (= {:city true} (motion/ending 1000 1099 around) (motion/ending 1000 901 around)))
    (is (nil? (motion/ending 1000 1101 around)))
    (is (= {:around 0.6} (motion/ending 25000 19000 around)) "25,000 of 40,030 km")))

(deftest timetable-test
  (testing "by hand: 7 s for the most, half as long for a quarter as many, at least 1.2 s, and 2.5 s between"
    (is (= {:slots [{:begin 0.0 :draw 7.0} {:begin 9.5 :draw 3.5} {:begin 15.5 :draw 1.2}] :ending 19.2 :total 23.2}
           (clojure.walk/postwalk #(if (double? %) (/ (Math/round (* 1000 %)) 1000.0) %)
                                  (motion/timetable [100 25 1])))))
  (testing "a single place: no map with all of them"
    (is (= {:slots [{:begin 0.0 :draw 7.0}] :ending nil :total 7.0} (motion/timetable [3]))))
  (testing "what doesn't fit into 90 s comes in the ending: 7 s, then 3.7 s each, 22 of them (88.4 s)"
    (let [{:keys [slots total]} (motion/timetable (cons 1000 (repeat 80 1)))]
      (is (= 23 (count slots)))
      (is (< total 97)))))

(deftest at-place-test
  (let [table (motion/timetable [100 25])
        at    (fn [t] (update-vals (motion/at-place table t) #(/ (Math/round (* 100.0 %)) 100.0)))]
    (is (= {:place 0.0 :part 0.0} (at 0)))
    (is (= {:place 0.0 :part 0.5} (at 3.5)))
    (is (= {:place 0.0 :part 1.0} (at 7.3)) "it stays a moment")
    (is (= {:place 0.0 :flight 0.5} (at 8.5)) "the flight lasts from 7.5 to 9.5 s")
    (is (= {:place 1.0 :part 0.5} (at 11.25)))
    (is (= {:place 1.0 :flight 0.5} (at 14.5)) "and one up to the map with all: from 9.5 + 3.5 + 0.5 s")
    (is (= {:ending 0.5} (at 17.5)))
    (is (= {:ending 1.0} (motion/at-place table (:total table)) (motion/at-place table 99))))
  (is (= {:place 0 :part 1.0} (motion/at-place (motion/timetable [3]) 7.0)) "a single place stays"))

(deftest flight-view-test
  (let [near    {:x 100.0 :y 50.0 :zoom 11.0}
        far     {:x 160.0 :y 130.0 :zoom 12.0} ; 100 pixels of the world's 256 away
        flight  (fn [a b] (map #(motion/flight-view a b 400 (/ % 1000.0)) (range 1001)))
        width   #(/ 400 (Math/pow 2 (:zoom %)))
        between (fn [a b] (Math/hypot (- (:x b) (:x a)) (- (:y b) (:y a))))
        ;; the length of a small step as van Wijk and Nuij measure what the eye sees pass (their equation 5)
        step    (fn [[a b]] (let [w (/ (+ (width a) (width b)) 2)]
                              (Math/hypot (* 1.42 (/ (between a b) w)) (/ (- (width b) (width a)) w 1.42))))
        even?   (fn [views] (let [steps (map step (partition 2 1 views))]
                              (< (/ (apply max steps) (apply min steps)) 1.01)))]
    (testing "it begins and ends in the two views, on the straight line between them"
      (is (= [near far] ((juxt first last) (flight near far))))
      (is (every? #(< (abs (- (/ (- (:x %) 100) 60) (/ (- (:y %) 50) 80))) 1e-9) (flight near far)))
      (is (< (between far (nth (flight near far) 999)) 0.01) "without a jump at the end"))
    (testing "the picture passes at an even speed"
      (is (even? (flight near far)))
      (is (even? (flight near (assoc near :zoom 5.0))) "also straight up"))
    (testing "far apart it goes up until both nearly fit, next door it stays low"
      (is (< 50 (apply max (map width (flight near far))) 200))
      (is (> (apply min (map :zoom (flight near (assoc near :x 100.05)))) 10.5)))))

(deftest dark-test
  (testing "the CSS filters' matrices (W3C, Filter Effects) one after the other, by hand"
    ;; white: inverted 0, brightness 0, contrast 127.5 - 1.05 * 127.5 = -6.4, held at 0
    (is (= [0 0 0] (motion/dark [255 255 255])))
    ;; black: 255 after the inversion, 204 after the brightness, 127.5 + 1.05 * 76.5 = 207.8
    (is (= [208 208 208] (motion/dark [0 0 0])))
    ;; red: inverted [0 255 255]; turned [401.4 146.4 146.4], held at [255 146.4 146.4]; its grey is 169.5;
    ;; 0.2 of it and 0.8 of the grey [186.6 164.9 164.9]; brightness [149.3 131.9 131.9]; contrast
    (is (= [150 132 132] (motion/dark [255 0 0])))))

(deftest year-before-test
  (testing "every day of a leap year and the years around it, as java.time has it"
    (doseq [i (range 1100)
            :let [day (.plusDays (java.time.LocalDate/of 2023 1 1) i)]]
      (is (= (str (.plusDays (.minusYears day 1) 1)) (motion/year-before (str day))))))
  (is (= "2023-03-01" (motion/year-before "2024-02-29"))))

(deftest shown-test
  (testing "as coach.year/totals: ten activities of 1,350 m are 14 km, though the kilometres add up to a hair less"
    (is (< (reduce + (repeat 10 1.35)) 13.5))
    (is (= {:km 14 :hours 0.5 :climb_m 100 :sessions 3}
           (motion/shown {:km (reduce + (repeat 10 1.35)) :hours 0.5 :climb_m 99.6 :sessions 3}))))
  (is (= [2.3 13] ((juxt :hours :km) (motion/shown {:km 13.4994 :hours 2.25 :climb_m 0})))))

(deftest way-at-test
  (is (= [0.0 25.0 100.0] (map #(motion/way-at % 100 2) [0.0 0.5 1.0]))
      "a 25 km run is over at half the time of a 100 km ride")
  (is (= [0.0 0.5 1.0] (map #(motion/part-at % 100 2) [0 25 100])) "and back"))

(deftest haste-test
  (let [over (fn [longest usual]
               (/ (Math/round (* 100 (motion/part-at usual longest (motion/haste longest usual)))) 100.0))]
    (testing "the usual route is over after 0.55 of the time"
      (is (= [0.55 0.55] [(over 100 25) (over 100 5)])))
    (testing "within limits: the square for routes all alike, the sixth power beside a very long one"
      (is (= [2.0 6.0] [(motion/haste 100 100) (motion/haste 1000 1)])))))

(deftest foreseen-test
  (is (= [[-6.0 0.0 0.0 0.0] [-8.0 0.0 0.0 0.0] [-8.0 0.0 0.0 0.0]]
         (motion/foreseen [[0 0 0 0] [-8 0 0 0] [-8 0 0 0]] 2)) "by hand: means -4, -8, -8, then -6, -8, -8")
  (let [grown  (vec (reductions (fn [[a b c d] i] [(- a (mod (* 7 i) 5)) (- b i) (+ c (mod (* 3 i) 4)) (+ d 1)])
                                [0 0 0 0] (range 40)))
        framed (motion/foreseen grown 5)]
    (is (every? (fn [[[a b c d] [e f g h]]] (and (>= a e) (>= b f) (<= c g) (<= d h))) (map vector grown framed))
        "what is drawn is always inside")
    (is (= (peek grown) (mapv long (peek framed))) "and the end shows no more than all")))

(deftest globe-size-test
  (let [size (fn [km share ending] (/ (Math/round (* 1000 (motion/globe-size km 1000 share ending))) 1000.0))]
    (testing "a line of 0.3 radii fills 0.9 of the globe's radius when it is 3 times as large"
      (is (= [3.0 3.0] [(size 300 0 0) (size 300 1 1)])))
    (testing "three times nearer on the way, and halfway there it is √3"
      (is (= [9.0 9.0 9.0] [(size 300 0.12 0) (size 300 0.5 0) (size 300 1 0)]))
      (is (= [5.196 5.196] [(size 300 0.06 0) (size 300 1 0.5)])))
    (testing "never smaller than the whole globe, never nearer than its limits"
      (is (= [1.0 3.0 1.0] [(size 40000 0 0) (size 40000 1 0) (size 40000 1 1)]))
      (is (= [8.0 16.0 8.0] [(size 10 0 0) (size 10 1 0) (size 0 1 1)])))))
