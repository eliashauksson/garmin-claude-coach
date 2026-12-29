(ns coach.cities-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.cities :as cities]))

(defn- close? [a b] (< (abs (- a b)) 0.5))
(defn- at [id lat lon] {:id id :lat lat :lon lon})

(deftest the-list
  (is (< 230 (count cities/cities) 245))
  (is (apply distinct? (map :id cities/cities)))
  (doseq [{:keys [id lat lon en de fr]} cities/cities]
    (is (and (<= -90 lat 90) (<= -180 lon 180) (seq en) (seq de) (seq fr)) id)
    (is (not (re-find #"[?ß]" (str en de fr))) id))
  (is (= ["Vienna" "Wien" "Vienne"] ((juxt :en :de :fr) (cities/city "vienna"))))
  (is (= "Oslo" (:de (cities/city "oslo"))) "the same in every language"))

(deftest great-circles
  (testing "a quarter of the equator: 6371 · π/2 = 10,007.5 km"
    (is (close? 10007.5 (cities/distance-km (at "a" 0 0) (at "b" 0 90))))
    (is (close? 10007.5 (cities/distance-km (at "a" 0 0) (at "b" 90 0)))))
  (is (= "bern" (:id (cities/nearest (cities/city "bern")))))
  (testing "10° and 30° along the equator are 1,112 and 3,336 km: 2,224 is halfway"
    (let [start   (at "start" 0 0)
          choices [start (at "near" 0 10) (at "far" 0 30)]]
      (is (= ["near" "near" "far" "far"] (map #(:id (cities/target start % choices)) [5 2000 2400 9000])))))
  (testing "along the equator, beyond the end and round the back"
    (let [on (fn [km] (cities/along (at "a" 0 0) (at "b" 0 30) km))]
      (is (every? #(close? 0 (first %)) (map on [0 5000 25000])))
      (is (close? 0 (second (on 0))))
      (is (close? 90 (second (on 10007.5))))
      (is (close? -90 (second (on 30022.6))))))
  (testing "to a city's distance it is at the city"
    (let [a (cities/city "lisbon") b (cities/city "tbilisi")
          [lat lon] (cities/along a b (cities/distance-km a b))]
      (is (and (close? (:lat b) lat) (close? (:lon b) lon))))))
