(ns coach.years-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.years :as years]))

(def ^:private days
  [["2025-01-01" "run" 3600 10 100 1] ["2025-02-01" "bike" 7200 60 500 2] ["2025-12-31" "run" 1800 5 0 1]
   ["2028-02-29" "run" 3600 12 50 1] ["2028-03-01" "run" 5400 15 80 1]])

(deftest days-line-up-in-every-year
  (is (= [0 59 60 365] (map years/day-index ["2025-01-01" "2028-02-29" "2025-03-01" "2025-12-31"])))
  (is (= [0 1 1 2 11] (map years/month-of [30 31 59 60 365]))))

(deftest totals-by-a-day
  (is (= [2028 2025] (years/years-in days nil)))
  (is (= [2025] (years/years-in days "bike")))
  (is (= [3 70 600 3] (map #(years/total days nil % 2025 31) ["hours" "km" "up" "n"])))
  (is (= [10 12 27] [(years/total days "run" "km" 2025 364) (years/total days "run" "km" 2028 59)
                     (years/total days "run" "km" 2028 60)])))

(deftest two-years-against-each-other
  (is (= [:same] (years/against 3 3) (years/against (+ 0.1 0.2) 0.3)))
  (is (= [:about] (years/against 3.2 2.9) (years/against 2.9 3.2)))
  (is (= [:more 2] (years/against 5.1 2.9)))
  (is (= [:less 2] (years/against 2.9 5.1))))

(deftest the-running-total
  (let [r (years/running days nil "km" 2025 40)]
    (is (= 41 (count r)))
    (is (= [[0 10] [30 10] [31 70] [40 70]] (map r [0 30 31 40]))))
  (is (= [365 75] (peek (years/running days nil "km" 2025 365)))))

(deftest the-biggest-months
  (is (= [["2025-02" 60] ["2028-03" 15]] (years/biggest-months days nil "km" 2)))
  (testing "a month with none of it isn't listed"
    (is (= ["2025-01" "2028-03" "2028-02"] (map first (years/biggest-months days "run" "up" 9))))))
