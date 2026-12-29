(ns coach.naming-test
  "Names for climbs and routes on a made-up map: x and y in metres from 46° N, 8° E."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.naming :as naming]))

(def ^:private m-per-deg 111194.9)
(defn- lat [y] (+ 46.0 (/ y m-per-deg)))
(defn- lon [x] (+ 8.0 (/ x (* m-per-deg (Math/cos (Math/toRadians 46.0))))))

(defn- place [kind name x y & [ele]] {:kind kind :name name :lat (lat y) :lon (lon x) :ele ele})

(defn- line
  "A point every 20 m along straight pieces between corners [x y height]."
  [corners]
  (let [pts (concat [(first corners)]
                    (mapcat (fn [[ax ay az] [bx by bz]]
                              (let [n (max 1 (Math/round (/ (Math/hypot (- bx ax) (- by ay)) 20.0)))]
                                (for [k (range 1 (inc n)) :let [u (/ k (double n))]]
                                  [(+ ax (* u (- bx ax))) (+ ay (* u (- by ay))) (+ az (* u (- bz az)))])))
                            corners (rest corners)))]
    {:lat (mapv #(lat (second %)) pts) :lon (mapv #(lon (first %)) pts) :alt (mapv #(nth % 2) pts)}))

(def ^:private up (line [[0 0 1000] [4000 0 1400]]))

(deftest a-climb-is-called-after-its-top
  (let [a (place "village" "Aldorf" -500 300) p (place "pass" "Falkenpass" 4200 100)]
    (is (= {:form "climb-from" :to "Falkenpass" :from "Aldorf"} (naming/climb up [a p])))
    (is (= {:form "climb-to" :to "Falkenpass"} (naming/climb up [p])))
    (testing "the nearest of the spots, within the reach of its kind"
      (is (= "Hut" (:to (naming/climb up [a p (place "hut" "Hut" 4100 0)]))))
      (is (= {:form "climb-near" :near "Aldorf"} (naming/climb up [a (place "pass" "Far" 4500 0)]))))
    (testing "a summit high above the road isn't where it leads"
      (is (= "Horn" (:to (naming/climb up [a (place "peak" "Horn" 4100 0 1440)]))))
      (is (= "climb-near" (:form (naming/climb up [a (place "peak" "Horn" 4100 0 1500)])))))
    (testing "a village at the top"
      (is (= {:form "climb-from" :to "Bergen" :from "Aldorf"} (naming/climb up [a (place "hamlet" "Bergen" 4000 500)])))
      (is (= {:form "climb-near" :near "Aldorf"} (naming/climb up [a (place "hamlet" "Bergen" 4000 700)]))))
    (testing "with nothing better at the top, the name of a field or a farm there"
      (let [f (place "locality" "Langacher" 4100 0)]
        (is (= {:form "climb-from" :to "Langacher" :from "Aldorf"} (naming/climb up [a f])))
        (is (= "Bergen" (:to (naming/climb up [a f (place "hamlet" "Bergen" 4000 500)]))))
        (is (= "climb-near" (:form (naming/climb up [a (place "farm" "Hof" 4500 0)]))))))
    (testing "a climb inside one village"
      (is (= {:form "climb-to" :to "Aldorf"} (naming/climb up [(place "village" "Aldorf" 4000 100)
                                                               (place "suburb" "Aldorf" 0 100)]))))
    (testing "a village off the road says where it is; an empty map says nothing"
      (is (= {:form "climb-near" :near "Weit"} (naming/climb up [(place "town" "Weit" 2000 5000)])))
      (is (nil? (naming/climb up [(place "town" "Weit" 2000 7000)])))
      (is (nil? (naming/climb up []))))))

(deftest a-route-is-called-after-its-start-and-its-goal
  (let [a    (place "village" "Aldorf" -500 0)
        b    (place "village" "Bergen" 4000 3500)
        loop* (line [[0 0 500] [4000 0 500] [4000 3000 500] [0 3000 500] [0 0 500]])]
    (is (= {:form "loop" :from "Aldorf" :via "Bergen" :to nil} (naming/route loop* [a b])))
    (is (= {:form "loop-from" :from "Aldorf"} (naming/route loop* [a])))
    (testing "the highest pass, hut or summit on the way comes before the village"
      (let [over (line [[0 0 500] [4000 0 900] [4000 3000 700] [0 3000 600] [0 0 500]])]
        (is (= "High" (:via (naming/route over [a b (place "pass" "Low" 0 3000) (place "pass" "High" 4000 0)]))))))
    (testing "out and back the same way"
      (is (= {:form "back" :from "Aldorf" :via "Falkenpass" :to nil}
             (naming/route (line [[0 0 500] [5000 0 900] [0 0 500]]) [a (place "pass" "Falkenpass" 5000 0)]))))
    (testing "from one place to another"
      (let [over (line [[0 0 500] [5000 0 900] [9000 0 500]]) z (place "village" "Zell" 9200 0)]
        (is (= {:form "way" :from "Aldorf" :via "Falkenpass" :to "Zell"}
               (naming/route over [a z (place "pass" "Falkenpass" 5000 0)])))
        (is (= {:form "way" :from "Aldorf" :to "Zell"} (naming/route over [a z])))))
    (is (nil? (naming/route loop* [])))))
