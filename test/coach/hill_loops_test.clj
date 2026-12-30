(ns coach.hill-loops-test
  "Round trips over made-up terrain at the equator, where a degree is 111,195 m both ways."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.hill-loops :as hills]
            [coach.route :as route]))

(def ^:private start [0.0 0.0])
(defn- east [[lon _]] (* 111195 lon))
(defn- north [[_ lat]] (* 111195 lat))

(defn- trips
  "Those of 20 km towards `direction` on terrain where `height` gives the metres at a place."
  [height direction & {:keys [seek apart] :or {apart 0.12}}]
  (let [places (hills/places start 20000)]
    (hills/choose (hills/terrain places (map height places) 20000 seek) 20000 direction apart)))

(defn- valley
  "A valley 2 km wide to the east and west that hardly rises to the east (level, it would be a lake), with slopes of
  20 % on both sides."
  [p] (+ (* 0.002 (east p)) (* 0.2 (max 0 (- (abs (north p)) 1000)))))

(defn- beside "How far `p` lies beside the straight line from the start to `b`, right of it positive." [p b]
  (/ (- (* (east p) (north b)) (* (north p) (east b))) (route/metres start b)))

(deftest the-square
  (let [places (hills/places start 20000)]
    (is (= 6400 (count places)))
    (is (= start (nth places (+ 40 (* 80 40)))) "the start in the middle")
    (is (< 17999 (- (east (peek places)) (east (first places))) 18001) "0.9 of the length wide")))

(deftest avoiding-climbs
  (testing "in a valley every point stays on its floor, out on one side and back on the other"
    (let [found (trips valley 90)]
      (is (seq found))
      (doseq [[a b c :as places] (take 3 found)]
        (is (every? #(<= (abs (north %)) 1000) places))
        (is (< 4000 (east b) 9500) "to the east, up to half the length away")
        (is (neg? (* (beside a b) (beside c b)))))))
  (testing "across it, it can't: the flattest is as good as it gets"
    (is (every? (fn [[_ b _]] (> (north b) (abs (east b)))) (trips valley 0)))))

(defn- tilted "Hardly rises to the east, but no lake." [p] (* 0.002 (east p)))

(deftest out-and-back-apart
  (doseq [[a b c] (trips tilted 90 :apart 0.4)
          p [a c]]
    (is (<= (* 0.4 (route/metres start b)) (abs (beside p b))))))

(deftest lakes-and-the-unknown
  (let [there? (fn [p] (and (< 2000 (east p) 7000) (< -3000 (north p) 3000)))
        points #(set (apply concat (trips % 90)))]
    (is (some there? (points tilted)))
    (testing "no point on a lake, and none where the height isn't known"
      (doseq [what [0.0 nil]]
        (let [found (points #(if (there? %) what (+ 10 (tilted %))))]
          (is (seq found))
          (is (not-any? #(and (< 2500 (east %) 6500) (< -2500 (north %) 2500)) found) (str what)))))))

(defn- half-hilly "Ridges of 100 m every 2 km in the north, hardly a slope in the south." [p]
  (if (pos? (north p)) (* 50 (- 1 (Math/cos (* Math/PI (/ (north p) 1000))))) (tilted p)))

(deftest seeking-climbs
  (let [in-north (fn [trip] (count (filter #(> (north %) 300) trip)))
        flat     (first (trips half-hilly 90))
        hilly    (first (trips half-hilly 90 :seek "hike"))]
    (is (= 0 (in-north flat)))
    (is (<= 2 (in-north hilly)))))
