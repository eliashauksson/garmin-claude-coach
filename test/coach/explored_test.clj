(ns coach.explored-test
  "Where the athlete has been: on made-up straight tracks, so that lengths can be worked out by hand."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.explored :as explored]))

;; at the equator a degree is 111,195 m both ways
(defn- at [x y] [(/ x 111195.0) (/ y 111195.0)])
(defn- metres [[x1 y1] [x2 y2]] (* 111195 (Math/hypot (- x2 x1) (- y2 y1))))
(defn- length [line] (reduce + (map metres line (rest line))))
(defn- near? [want tolerance have] (< (abs (- want have)) tolerance))

(deftest share-of-new-ways
  (let [track [(at 0 0) (at 1000 0)]]
    (is (near? 0.48 0.011 (explored/share-of [track] [(at 0 0) (at 2000 0)]))
        "1,000 m and 40 m beyond the end are known")
    (is (zero? (explored/share-of [track] [(at 1000 39) (at 0 39)])) "the other side of the road, the other way")
    (is (= 1.0 (explored/share-of [track] [(at 0 60) (at 1000 60)])) "a road beside it")
    (is (= 1.0 (explored/share-of [] [(at 0 0) (at 1000 0)])))
    (is (near? 0.92 0.011 (explored/share-of [track] [(at 500 500) (at 500 -500)])) "crossing it: 80 of 1,000 m")
    (is (near? 0.48 0.011 (explored/share-of [track]
                                               (concat (for [x (range 1000)] (at x 0)) [(at 1000 0) (at 2000 0)])))
        "by length, however many points the known part has")))

(deftest a-road-taken-often-is-there-once
  (let [track [(at 0 0) (at 3000 0)]
        total #(reduce + (map length (explored/pieces-of %)))]
    (is (near? 3000 1 (total [track])))
    (is (every? #(<= (length %) 1001) (explored/pieces-of [track])))
    (is (near? 3000 1 (total [track track (vec (reverse track)) [(at 0 20) (at 3000 20)]])))
    (testing "what is new about a second one is added"
      (is (near? 5000 60 (total [track [(at 1000 0) (at 5000 0)]]))))
    (testing "a road 100 m beside it is another one"
      (is (near? 6000 1 (total [track [(at 0 100) (at 3000 100)]]))))
    (testing "in the north too, after a track at the equator: at 60° a degree of longitude is half as wide"
      (let [north    (fn [x y] [(/ x 55597.5) (+ 60 (/ y 111195.0))])
            count-of #(count (explored/pieces-of (into [[(at 0 0) (at 900 0)]] %)))
            beside   (fn [x] [[(north 0 0) (north 0 900)] [(north x 0) (north x 900)]])]
        (is (= 2 (count-of (beside 30))) "30 m beside it: the same road")
        (is (= 3 (count-of (beside 60))) "60 m: another one")))
    (testing "nor how often within one activity"
      (is (near? 3000 200 (total [[(at 0 0) (at 3000 0) (at 0 0)]])) "out and back")
      (let [lap [(at 0 0) (at 100 0) (at 100 100) (at 0 100)]]
        (is (near? 400 200 (total [(conj (vec (apply concat (repeat 25 lap))) (at 0 0))])) "25 laps of 400 m")))
    (testing "but a bend is no second time"
      (is (near? 2100 60 (total [[(at 0 0) (at 1000 0) (at 1000 100) (at 0 100)]]))))
    (is (empty? (explored/pieces-of [])))))

(deftest places-along-a-line
  (is (= [0 20 40 60 65] (map #(Math/round (* 111195 (first %))) (explored/evenly [(at 0 0) (at 50 0) (at 65 0)] 20))))
  (is (= [(at 0 0) (at 40 0)] (explored/evenly [(at 0 0) (at 1 0) (at 2 0) (at 40 0)] 40)))
  (is (= [(at 5 5)] (explored/evenly [(at 5 5)] 20))))

(defn- crossings "How often the line changes the side of the x axis." [line]
  (count (filter (fn [[[_ a] [_ b]]] (neg? (* a b))) (partition 2 1 line))))

(deftest hurdles-lie-across-the-way
  (let [[piece] (explored/pieces-of [[(at 0 0) (at 900 0)]])
        line    (explored/zigzag piece)]
    (is (= 5 (crossings line)) "every 200 m of 900")
    (is (every? #(near? 35 0.1 (abs (* 111195 (second %)))) line))
    (is (near? 0 0.1 (* 111195 (ffirst line))))
    (is (near? 900 0.1 (* 111195 (first (peek line)))))))

(deftest at-most-so-many-hurdles
  (with-redefs [explored/most-hurdles 2]
    (is (= [[(at 0 0)] [(at 0 200)]]
           (#'explored/nearest-lines [[(at 0 0)] [(at 0 900)] [(at 0 200)]] [(at -500 0) (at 500 0)]))
        "those nearest to the straight line between the stops")))
