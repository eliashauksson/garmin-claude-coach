(ns coach.flyover-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.flyover :as flyover]))

(def degree-km "One degree of a great circle, by hand: 6,371 km · π / 180." 111.19)

(defn- near? [expected tolerance x] (<= (abs (- expected x)) tolerance))

(defn- line
  "A stream of `n` fixes in a straight line from [lat lon] to [lat lon], rising from 500 to 600 m."
  [[la lo] [la2 lo2] n]
  (let [k (fn [a b] (mapv #(+ a (* (- b a) (/ % (dec n) 1.0))) (range n)))]
    {:lat (k la la2) :lon (k lo lo2) :alt (k 500.0 600.0)}))

(defn- first-lat [r] (first (first (:points r))))
(defn- last-lat [r] (first (peek (:points r))))

(deftest length
  (testing "a tenth of a degree north"
    (is (near? (* 100 degree-km) 5 (:length-m (flyover/route (line [47.0 8.0] [47.1 8.0] 500) 0.0)))))
  (testing "east at 60 degrees north a degree is half as long"
    (is (near? (* 50 degree-km) 5 (:length-m (flyover/route (line [60.0 8.0] [60.0 8.1] 500) 0.0)))))
  (testing "too short, one point, nothing"
    (is (nil? (flyover/route (line [47.0 8.0] [47.0008 8.0] 50) 0.0)) "89 m")
    (is (nil? (flyover/route {:lat [47.0] :lon [8.0] :alt [500]} 0.0)))
    (is (nil? (flyover/route {:lat [nil nil] :lon [nil nil]} 200.0)))
    (is (nil? (flyover/route nil 200.0)))))

(deftest hidden-ends
  (testing "200 m at each end are 0.0017986 degrees"
    (let [r (flyover/route (line [47.0 8.0] [47.1 8.0] 1000) 200.0)]
      (is (near? 47.0017986 1e-5 (first-lat r)))
      (is (near? 47.0982014 1e-5 (last-lat r)))
      (testing "and no point of the answer lies in them"
        (is (every? (fn [[la]] (< 47.00179 la 47.09821)) (:points r)))
        (is (every? (fn [s] (< 47.00179 (first (:here (flyover/at r s))) 47.09821))
                    (range 0 (:seconds r) 0.5))))))
  (testing "a route of 556 m loses a fifth at each end"
    (let [r (flyover/route (line [47.0 8.0] [47.005 8.0] 100) 200.0)]
      (is (near? 47.001 1e-5 (first-lat r)))
      (is (near? 47.004 1e-5 (last-lat r))))))

(deftest gaps-and-pauses
  (let [stream {:lat (vec (concat [nil 47.0 47.001] (repeat 300 47.001) [nil nil 47.003 47.004]))
                :lon (vec (concat [nil 8.0 8.0] (take 300 (cycle [8.00003 8.0])) [nil nil 8.0 8.0])) ; 2 m to and fro
                :alt (vec (concat [nil nil 500] (repeat 300 nil) [nil nil 700 700]))}
        r      (flyover/route stream 0.0)]
    (testing "the pause adds nothing and the gap is a straight line: 0.004 degrees"
      (is (near? (* 4 degree-km) 1 (:length-m r)))
      (is (near? 47.002 1e-5 (first (nth (:points r) 2000)))))
    (testing "a missing height is the last known one, the first the next"
      (is (= 500.0 (peek (first (:points r)))))
      (is (near? 600.0 0.5 (peek (nth (:points r) 2000))))))
  (testing "without any height there is none, and no climbing"
    (let [r (flyover/route (dissoc (line [47.0 8.0] [47.1 8.0] 500) :alt) 0.0)
          a (flyover/at r 10)]
      (is (nil? (:alt a)))
      (is (nil? (:climbed a)))
      (is (nil? (peek (:here a)))))))

(deftest film-length
  (is (= 25.0 (flyover/seconds 10)))
  (is (= 60.0 (flyover/seconds 80)))
  (is (= 60.0 (flyover/seconds 200))))

(deftest progress
  (let [r    (flyover/route (line [47.0 8.0] [47.1 8.0] 1000) 0.0)
        end  (:seconds r)
        done (mapv #(:progress (flyover/at r %)) (range 0 (+ end 0.05) 0.1))]
    (is (= 0.0 (first done)))
    (is (= 0.0 (:progress (flyover/at r 2.5))) "it stands while the camera comes down")
    (is (= 1.0 (:progress (flyover/at r (- end 3.5)))) "and while it rises")
    (is (= 1.0 (peek done)))
    (is (apply <= done))
    (is (< 0.4 (:progress (flyover/at r (+ 2.5 (/ (- end 6) 2)))) 0.6))
    (testing "at the end the whole route is in the picture, seen from its middle"
      (let [a (flyover/at r end)]
        (is (near? 47.05 1e-6 (:lat a)))
        (is (< (* 100 degree-km) (:width-m a)))))
    (testing "half of an even climb is done half way"
      (let [a (flyover/at r (+ 2.5 (/ (- end 6) 2)))]
        (is (near? (:progress a) 0.01 (:climbed a)))
        (is (near? (+ 500 (* 100 (:progress a))) 1 (peek (:here a))))))))

(defn- bearings [r] (mapv #(:bearing (flyover/at r %)) (range 0 (:seconds r) 0.1)))

(deftest direction
  (testing "due east, and due south"
    (is (every? #(near? 90 0.5 %) (bearings (flyover/route (line [47.0 8.0] [47.0 8.1] 500) 0.0))))
    (is (every? #(near? 180 0.5 (abs %)) (bearings (flyover/route (line [47.1 8.0] [47.0 8.0] 500) 0.0)))))
  (testing "a bend of 20 degrees turns the camera by 20, not by 340: over north and over south"
    (doseq [[from to] [[350 10] [170 190]]
            :let [tenth (fn [deg] [(* 0.05 (Math/cos (Math/toRadians deg)))
                                   (/ (* 0.05 (Math/sin (Math/toRadians deg))) (Math/cos (Math/toRadians 47.0)))])
                  mid   (mapv + [47.0 8.0] (tenth from))
                  bs    (bearings (flyover/route (merge-with into (line [47.0 8.0] mid 300)
                                                             (line mid (mapv + mid (tenth to)) 300))
                                                 0.0))]]
      (is (near? 20 1.5 (- (peek bs) (first bs))))
      (is (< (- (apply max bs) (apply min bs)) 22))))
  (testing "switchbacks 30 m wide don't shake the camera: north all the way"
    (let [zigzag {:lat (mapv #(+ 47.0 (* % 0.0001)) (range 600))
                  :lon (mapv #(+ 8.0 (if (even? %) 0.0 0.0004)) (range 600))}]
      (is (every? #(near? 0 10 %) (bearings (flyover/route zigzag 0.0))))))
  (testing "laps on a track: the camera stays, and doesn't spin with them"
    (let [turns 25
          lap   (fn [f k] (mapv #(+ k (f (/ (* 2 Math/PI %) 40))) (range (* 40 turns))))
          r     (flyover/route {:lat (lap #(* 0.00057 (Math/sin %)) 47.0) :lon (lap #(* 0.00084 (Math/cos %)) 8.0)} 0.0)
          bs    (bearings r)]
      (is (< (- (apply max bs) (apply min bs)) 360) "of 9,000 degrees run"))))
