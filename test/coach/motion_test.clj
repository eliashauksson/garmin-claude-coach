(ns coach.motion-test
  (:require [clojure.test :refer [deftest is testing]]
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
