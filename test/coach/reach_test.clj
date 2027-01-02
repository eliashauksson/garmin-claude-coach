(ns coach.reach-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.reach :as reach]))

(deftest a-warning-needs-two-failed-checks
  (let [once (reach/missed {:sync {}}) twice (reach/missed once)]
    (is (not (:server-down once)))
    (is (:server-down twice))
    (is (:server-down (reach/missed twice)) "and stays")
    (testing "both are over with an answer, as what was asked meanwhile failed"
      (is (= [false true true] (map reach/back? [{:sync {}} once twice])))
      (is (reach/back? {:server-down true}) "after \"Quit\", which doesn't wait for a check"))
    (testing "the second check comes soon, later ones as often as ever"
      (is (= [30000 4000 30000] (map reach/next-check [{:sync {}} once twice]))))))

(deftest checks-are-closer-while-something-runs
  (is (= [3000 3000] (map #(reach/next-check {:sync {% true}}) [:running :translating])))
  (is (= 3000 (reach/next-check {:sync {:running true} :missed? true})))
  (is (= 1500 (reach/next-check {:sync {:running true} :restarting {:kind :update} :missed? true}))))
