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
  (testing "by hand: 7 s for the most, half as long for a quarter as many, at least 1.4 s, and 1.8 s between"
    (is (= {:slots [{:begin 0.0 :draw 7.0} {:begin 8.8 :draw 3.5} {:begin 14.1 :draw 1.4}] :ending 16.1 :total 20.1}
           (clojure.walk/postwalk #(if (double? %) (/ (Math/round (* 1000 %)) 1000.0) %)
                                  (motion/timetable [100 25 1])))))
  (testing "a single place: no map with all of them"
    (is (= {:slots [{:begin 0.0 :draw 7.0}] :ending nil :total 7.0} (motion/timetable [3]))))
  (testing "what doesn't fit into 60 s comes in the ending: 7 s, then 3.2 s each, 16 of them (58.2 s)"
    (let [{:keys [slots total]} (motion/timetable (cons 1000 (repeat 80 1)))]
      (is (= 17 (count slots)))
      (is (< total 65)))))

(deftest at-place-test
  (let [table (motion/timetable [100 25])
        at    (fn [t] (update-vals (motion/at-place table t) #(/ (Math/round (* 100.0 %)) 100.0)))]
    (is (= {:place 0.0 :part 0.0 :veil 0.0} (at 0)))
    (is (= {:place 0.0 :part 0.5 :veil 1.0} (at 3.5)))
    (is (= {:place 0.0 :part 1.0 :veil 1.0} (at 7.3)) "it stays a moment")
    (is (= {:place 0.0 :part 1.0 :veil 0.5} (at 7.475)))
    (is (= {:place 0.0 :flight 0.5 :veil 1.0} (at 8.2)) "the flight lasts from 7.6 to 8.8 s")
    (is (= {:place 0.0 :flight 0.9 :veil 0.5} (at 8.675)))
    (is (= {:place 1.0 :part 0.5 :veil 1.0} (at 10.55)))
    (is (= {:ending 0.0 :veil 0.0} (at 12.9)) "no flight after the last: 8.8 + 3.5 + 0.6 s")
    (is (= {:ending 0.5 :veil 1.0} (at 14.9)))
    (is (= {:ending 1.0 :veil 1.0} (motion/at-place table (:total table)) (motion/at-place table 99))))
  (is (= {:place 0 :part 1.0 :veil 1.0} (motion/at-place (motion/timetable [3]) 7.0)) "a single place stays"))

(deftest way-at-test
  (is (= [0.0 25.0 100.0] (map #(motion/way-at % 100) [0.0 0.5 1.0]))
      "a 25 km run is over at half the time of a 100 km ride"))
