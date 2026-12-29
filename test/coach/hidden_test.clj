(ns coach.hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.hidden :as hidden]
            [coach.track :as track]))

(defn- place [& lines]
  {:start (ffirst lines) :sessions (count lines) :km 10.0
   :routes (mapv (fn [line] {:family "run" :lines [(track/encode line)]}) lines)})
(defn- lines-of [place] (mapcat :lines (:routes place)))
(defn- between "Points along a line, 100 in each of its pieces." [line]
  (for [[a b] (partition 2 1 line) i (range 101)] (mapv #(+ %1 (* (/ i 100.0) (- %2 %1))) a b)))
(def ^:private degree "Kilometres in a degree of a meridian: 6371 π / 180." (/ (* 6371 Math/PI) 180))
(defn- km [n] (/ n degree))

(deftest middle-test
  (let [random (java.util.Random. 7)
        starts (repeatedly 1000 (fn [] [(- (* 140 (.nextDouble random)) 70) (- (* 358 (.nextDouble random)) 179)]))
        far    (map #(track/metres-between % (hidden/middle %)) starts)]
    (is (every? #(<= % 212.5) far) "half the diagonal of a square of 300 m")
    (is (< 90 (/ (reduce + far) 1000) 140) "0.3826 of the side is a point's mean distance from a square's middle: 115 m")
    (is (= (map hidden/middle starts) (map (comp hidden/middle hidden/middle) starts)) "a cell has one middle")))

(deftest hide-test
  (testing "no line comes within 400 m of an area's middle, wherever in its cell the start is"
    (doseq [i (range 40)
            :let [start [(+ 47 (km (* i 0.021))) (+ 8 (km (* i 0.013)))]
                  far   [(+ 47.05 (km (* i 0.021))) 8.03]
                  [hid] (hidden/hide [(place [start far start])])
                  lines (lines-of hid)]]
      (is (seq lines))
      (doseq [middle [(:start hid) (hidden/middle start)] p (mapcat between lines)]
        (is (>= (track/metres-between p middle) 399)))
      (is (every? #(>= (track/metres-between % start) 149) (mapcat between lines)) "150 m around the start at least")))
  (testing "a route along a meridian passes the area of another start again: cut in two"
    (let [home  (hidden/middle [47.0 8.0])
          up    (fn [n] [(+ (home 0) (km n)) (home 1)])
          [hid] (hidden/hide [(place [home (up 3) home]) (place [(up -5) (up 5)])])
          [_ through] (hidden/hide [(place [home (up 3) home]) (place [(up -5) (up 5)])])
          along (fn [p] (* degree (- (first p) (home 0))))
          [below above :as pieces] (lines-of through)]
      (is (= 2 (count pieces)))
      (is (< (abs (- 0.4 (along (ffirst (lines-of hid))))) 0.002))
      (is (< (abs (+ 0.4 (along (peek below)))) 0.002))
      (is (< (abs (- 0.4 (along (first above)))) 0.002))
      (is (< 4.38 (along (peek above)) 4.82) "its own finish at 5 km is hidden too")))
  (testing "starts from the same door, a few metres apart by GPS, have one area"
    (let [door [47.001 8.001]
          hid  (hidden/hide [(apply place (for [i (range 30)]
                                            [(mapv + door [(km (/ (mod i 7) 1000)) (km (/ (mod i 5) 1000))])
                                             [47.1 8.1]]))])
          ends (map ffirst (map :lines (:routes (first hid))))]
      (is (every? #(< 398 (track/metres-between (:start (first hid)) %) 402) ends))))
  (testing "another door 200 to 500 m away has its 150 m around it too, in the first one's area or its own"
    (doseq [m (range 200 500 10)
            :let [[lat lon] (hidden/middle [47.0 8.0])
                  door  [(+ lat (km (/ m 1000.0))) lon]
                  hid   (hidden/hide [(place [[lat lon] [47.1 8.1]] [door [47.1 7.9]]
                                             [[47.05 7.95] [lat lon] door [47.05 8.05]])])]]
      (is (every? #(>= (track/metres-between % door) 149) (mapcat between (mapcat lines-of hid))) (str m " m"))))
  (testing "on both sides of the 180th meridian it is the same area"
    (let [[hid] (hidden/hide [(place [[-17.0 179.9999] [-17.03 179.9999]]
                                     [[-17.03 -179.9999] [-17.0 -179.9999] [-16.97 -179.9999] [-16.97 179.99]])])
          near  (fn [[lat lon]] (Math/hypot (* 111195 (- lat -17.0)) (* 111195 (Math/cos (Math/toRadians 17))
                                                                       (- (mod lon 360) 180))))]
      (is (= 2 (count (:routes hid))))
      (is (every? #(>= (near %) 149) (mapcat between (lines-of hid))))
      (is (every? #(< (abs (- (second %) 179.9999)) 0.02) (mapcat identity (lines-of hid)))
          "one piece, not round the world")))
  (testing "a route within the area goes, its place and the totals stay"
    (is (= [{:sessions 1 :km 10.0 :routes []}]
           (map #(dissoc % :start) (hidden/hide [(place [[47.0 8.0] [47.001 8.0]])])))))
  (testing "after a GPS gap a line may begin outside every area: it stays whole"
    (let [after [[47.05 8.0] [47.06 8.0]]
          [hid] (hidden/hide [{:start [47.0 8.0]
                               :routes [{:lines (mapv track/encode [[[47.0 8.0] [47.02 8.0]] after
                                                                           [[47.1 8.0] [47.12 8.0]]])}]}])]
      (is (= after (second (lines-of hid))))))
  (testing "what is far from every start and finish stays as it is"
    (let [line [[47.0 8.0] [47.1 8.0] [47.1 8.1] [47.0 8.1]]
          [hid] (hidden/hide [(place line)])]
      (is (= [[47.1 8.0] [47.1 8.1]] (butlast (rest (first (lines-of hid)))))))))
