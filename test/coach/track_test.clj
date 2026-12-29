(ns coach.track-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.track :as track]))

(deftest encode-decode
  (testing "the reference example from Google's documentation"
    (is (= "_p~iF~ps|U_ulLnnqC_mqNvxq`@"
           (track/encode [[38.5 -120.2] [40.7 -120.95] [43.252 -126.453]]))))
  (testing "round trip within 1e-5"
    (let [pts [[47.37689 8.54169] [47.37702 8.5419] [-33.85678 151.21528] [0.0 0.0]]]
      (is (every? true? (map (fn [[a b] [c d]] (and (< (abs (- a c)) 1e-5) (< (abs (- b d)) 1e-5)))
                             pts (track/decode (track/encode pts))))))))

(deftest segments
  (testing "a straight line collapses to its endpoints"
    (let [line (for [i (range 50)] [(+ 47.0 (* i 1e-4)) 8.0])]
      (is (= [[[47.0 8.0] (last line)]] (track/segments line)))))
  (testing "a corner is kept"
    (let [pts (concat (for [i (range 20)] [(+ 47.0 (* i 1e-4)) 8.0])
                      (for [i (range 1 20)] [47.0019 (+ 8.0 (* i 1e-4))]))]
      (is (= 3 (count (first (track/segments pts)))))))
  (testing "nils are dropped and a GPS jump splits the track"
    (let [segs (track/segments [[47.0 8.0] [nil nil] [47.0001 8.0] [48.0 8.0] [48.0001 8.0]])]
      (is (= 2 (count segs)))))
  (testing "fewer than two fixes: nothing"
    (is (nil? (track/segments [[47.0 8.0] [nil 8.0]])))))

(deftest cluster-pins
  (let [pts [{:px [1 1] :ll [10.0 20.0] :v :a} {:px [10 10] :ll [12.0 22.0] :v :b}
             {:px [100 5] :ll [30.0 40.0] :v :c}]
        out (track/cluster pts 44)]
    (is (= 2 (count out)))
    (let [pair (first (filter #(= 2 (count (:vs %))) out))]
      (is (= [:a :b] (:vs pair)))
      (is (= [11.0 21.0] (:ll pair))))
    (is (= [] (track/cluster [] 44)))))

(deftest cluster-never-overlaps
  (testing "points in neighbouring grid squares still merge, and merged groups are re-checked"
    (let [pts (for [i (range 60)] {:px [(* i 13) (* 7 (mod i 5))] :ll [(double i) 0.0] :v i})
          out (track/cluster pts 50)
          px  (fn [g] (let [ps (filter #((set (:vs g)) (:v %)) pts)]
                        [(/ (reduce + (map #(get-in % [:px 0]) ps)) (count ps))
                         (/ (reduce + (map #(get-in % [:px 1]) ps)) (count ps))]))
          cs  (map px out)]
      (is (= 60 (count (mapcat :vs out))))
      (is (every? (fn [[a b]] (>= (Math/hypot (- (first a) (first b)) (- (second a) (second b))) 50))
                  (for [a cs b cs :when (not (identical? a b))] [a b]))))))

(deftest busiest-area
  (let [around (fn [n lat lon] (for [i (range n)] [(+ lat (* i 0.002)) (+ lon (* i 0.003))]))]
    (is (= (range 12) (track/busiest-area (around 12 47.0 8.0))) "all near each other")
    (testing "the region with more starts; 150 km lie between them"
      (is (= (range 5 35) (track/busiest-area (concat (around 5 48.35 8.0) (around 30 47.0 8.0))))))
    (is (= [0 1 2] (track/busiest-area (concat (around 3 47.0 8.0) (around 3 48.35 8.0)))) "a tie goes to the first")
    (testing "measured to the centre, not between each other: 40 km west and east of it"
      (let [west [47.0 (- 8.0 0.527)] east [47.0 (+ 8.0 0.527)]]
        (is (< 79000 (track/metres-between west east) 81000))
        (is (= [0 1 2] (track/busiest-area [west [47.0 8.0] east])))))
    (is (= [] (track/busiest-area [])))))

(deftest thin
  (let [line (vec (for [i (range 11)] [(+ 47.0 (* i 1e-4)) 8.0]))] ; a point every 11 m
    (is (= line (track/thin line 8)) "points farther apart than the tolerance all stay")
    (is (= (mapv line [0 3 6 9 10]) (track/thin line 30)) "closer ones go, the first and last stay")
    (is (= [(first line) (peek line)] (track/thin line 5000)))
    (is (= (subvec line 0 2) (track/thin (subvec line 0 2) 5000)))))

(deftest shape-test
  (testing "a square at 60° north, where a degree of longitude is half as long: its corners are 100/√2 from the middle"
    (is (= [-71 -71, -71 71, 71 71, 71 -71]
           (track/shape [[[60.0 8.0] [60.01 8.0] [60.01 8.02] [60.0 8.02]]] 60))))
  (testing "long or short, a line ends at 100, and its segments are one line"
    (is (= [0 -100, 0 100] (track/shape [[[47.0 8.0] [47.1 8.0]]] 60) (track/shape [[[47.0 8.0] [47.2 8.0]]] 60)))
    (is (= [0 -100, 0 0, 0 50, 0 100] (track/shape [[[47.0 8.0] [47.2 8.0]] [[47.3 8.0] [47.4 8.0]]] 60))))
  (testing "at most n points, the first and the last among them"
    (let [ys (take-nth 2 (rest (track/shape [(mapv #(vector (+ 47 (* 0.001 %)) 8.0) (range 200))] 60)))]
      (is (= [60 -100 100] [(count ys) (first ys) (last ys)]))
      (is (apply < ys))))
  (testing "the last point is the route's own last one: here it alone lies in the east"
    (let [line (conj (mapv #(vector (+ 47 (* 0.001 %)) 8.0) (range 199)) [47.1 8.1])
          xs   (take-nth 2 (track/shape [line] 60))]
      (is (= 1 (count (filter pos? xs))))
      (is (pos? (last xs)))))
  (is (nil? (track/shape [[[47.0 8.0] [47.0 8.0]]] 60)) "never moved")
  (is (nil? (track/shape [] 60))))

(deftest evenly-test
  (is (= (range 250) (track/evenly (range 250) 250)) "all of them, when they fit")
  (let [xs (track/evenly (range 1000) 250)]
    (is (= [250 0 999] [(count xs) (first xs) (last xs)]))
    (is (every? #{4 5} (map - (rest xs) xs)) "999 steps in 249 gaps are 4 or 5 each")))
