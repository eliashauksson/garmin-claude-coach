(ns coach.repeats-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.repeats :as repeats]
            [coach.test-tracks :as tracks]))

(defn- line [road opts] (repeats/line (tracks/recording road opts)))
(defn- near? [a b tolerance] (<= (Math/abs (double (- a b))) tolerance))
(defn- the-climb [l] (repeats/part l (first (repeats/climbs l))))

(deftest which-activities-are-compared
  (is (= ["run" "run" "bike" "hike" "ski"]
         (map repeats/family ["running" "trail_running" "gravel_cycling" "hiking" "backcountry_skiing"])))
  (is (every? nil? (map repeats/family ["treadmill_running" "virtual_ride" "indoor_cycling" "e_bike_mountain" "e_biking"
                                        "resort_skiing" "lap_swimming" "strength_training"]))))

(deftest a-line-has-a-point-every-20-metres
  (let [l (line tracks/over-the-hill {:speed 4})] ; 2 + 2 + 1 km
    (is (near? (count (:lat l)) 250 2))
    (is (near? (peek (:t l)) (/ 5000 4) 6))
    (is (near? (apply max (:alt l)) 660 2)))
  (testing "nothing without GPS, or with too little of it"
    (is (nil? (repeats/line {:t (vec (range 900)) :hr (vec (repeat 900 140))})))
    (is (nil? (line [[0 0 500] [500 0 500]] {:speed 3})))))

(deftest gaps-are-bridged
  (is (= [1.0 1.0 2.0 3.0 4.0 5.0 5.0] (repeats/filled [nil 1 nil 3 4 5 nil])))
  (is (nil? (repeats/filled [nil nil 3 4]))))

(deftest a-climb-is-found-with-its-length-and-height
  (let [l       (line tracks/over-the-hill {:speed 4})
        [c & more] (repeats/climbs l)]
    (is (empty? more))
    (is (near? (* 20 (- (peek c) (first c))) 2000 80))
    (is (near? (repeats/gain l c) 160 6)))
  (testing "the limits: 80 m up, at 3 %"
    (let [found? (fn [km up] (boolean (seq (repeats/climbs (line [[0 0 500] [(* 1000 km) 0 (+ 500 up)]] {:speed 4})))))]
      (is (= [true false] [(found? 2 90) (found? 2 70)]))
      (is (= [true false] [(found? 3 100) (found? 4 100)]))))
  (testing "two short ramps with 4 km of flat road between them: 2.5 % on average"
    (is (empty? (repeats/climbs (line [[0 0 500] [400 0 560] [4400 0 560] [4800 0 620]] {:speed 4})))))
  (testing "a dip of 20 m ends it, a smaller one doesn't"
    (let [climbs (fn [dip] (count (repeats/climbs (line [[0 0 500] [1500 0 620] [2000 0 (- 620 dip)]
                                                         [3500 0 (- 740 dip)]] {:speed 4}))))]
      (is (= [1 2] [(climbs 10) (climbs 40)]))))
  (testing "a lift is no climb: 160 m up in 200 s are 2,880 m an hour"
    (is (empty? (repeats/climbs (line tracks/hill {:speed 10}))))
    (is (seq (repeats/climbs (line tracks/hill {:speed 7}))))))

(def ^:private climb "The hill alone, bottom to top: 2 km." (line tracks/hill {:speed 4}))

(deftest the-time-on-a-climb
  (doseq [speed [2 3 5] noise [0 5 9]
          :let [l  (line tracks/from-the-south {:speed speed :noise noise :seed (+ speed noise) :hr 150})
                ps (repeats/passes climb l)
                e  (repeats/effort l (first ps))]]
    (testing (str speed " m/s, GPS error " noise " m")
      (is (= 1 (count ps)))
      (is (near? (:sec e) (/ 2000 speed) (/ 90 speed))) ; at most `near-m` off at each end
      (is (near? (:hr e) 150 0.01)))))

(deftest what-is-not-the-climb
  (let [none? (fn [road] (empty? (repeats/passes climb (line road {:speed 4 :noise 3}))))]
    (is (none? (reverse tracks/over-the-hill)) "the way down")
    (is (none? [[1000 0 500] [2000 0 580] [3000 0 640]]) "turned off halfway")
    (is (none? [[1000 0 500] [1300 0 520] [1400 70 530] [2000 70 575] [2000 1000 660]]) "the middle on another road")
    (is (none? (map (fn [[x y z]] [(+ x 130) (- y 130) z]) tracks/hill)) "a parallel road")))

(deftest hill-repeats-count-each-time
  (let [up tracks/hill
        l  (line (concat [[500 0 500]] up (rest (reverse up)) (rest up) (rest (reverse up)) (rest up))
                 {:speed 4 :noise 3})]
    (is (= 3 (count (repeats/passes climb l))))))

(deftest a-climb-is-trimmed-to-what-others-share
  ;; the first recording came up a longer way: 400 m more at the bottom
  (let [long-way (the-climb (line (concat [[600 -300 470]] tracks/hill) {:speed 4}))
        others   (keep #(repeats/shared long-way %)
                       [(line tracks/from-the-south {:speed 4 :noise 3})
                        (line tracks/over-the-hill {:speed 3 :noise 3})])
        [i j]    (repeats/trimmed long-way others)
        n        (count (:lat long-way))]
    (is (= 2 (count others)))
    (is (near? (* 20 i) 440 100)) ; about where the roads meet (500 m along, seen 45 m before)
    (is (near? (* 20 (- j i)) 2060 120))
    (testing "but never to less than 80 % of it, nor below 80 m up"
      (is (= [0 (dec n)] (repeats/trimmed long-way [[(long (* 0.3 n)) (dec n)]])))
      (let [low (the-climb (line [[0 0 500] [2000 0 585]] {:speed 4}))]
        (is (= [0 (dec (count (:lat low)))] (repeats/trimmed low [[15 (dec (count (:lat low)))]])))))
    (is (repeats/covers? (repeats/part long-way [i j]) (the-climb (line tracks/over-the-hill {:speed 3}))))
    (is (not (repeats/covers? long-way (the-climb (line [[0 0 500] [1000 0 500] [1000 2000 660]] {:speed 3})))))))

(def ^:private round-trip [[0 0 500] [3000 0 520] [3000 2000 540] [0 2000 520] [0 0 500]]) ; 10 km

(deftest the-same-route
  (let [a     (line round-trip {:speed 3})
        same? (fn [road] (repeats/same-route? a (line road {:speed 4 :noise 6})))]
    (is (same? round-trip))
    (is (same? [[3000 0 520] [3000 2000 540] [0 2000 520] [0 0 500] [3000 0 520]]) "a loop started elsewhere")
    (is (not (same? (reverse round-trip))) "the other way round")
    (is (not (same? [[0 0 500] [3000 0 520] [3000 1000 530] [4000 1000 540] [4000 2000 540] [1000 2000 520]
                     [1000 0 500] [0 0 500]]))
        "another way of about the same length")
    (is (not (same? [[0 0 500] [3000 0 520] [3000 2000 540] [0 2000 520] [0 500 500]])) "stopped 500 m short"))
  (testing "out and back: the start matters"
    (let [out  [[0 0 500] [3000 0 520]]
          l    (line (concat out (rest (reverse out))) {:speed 3})
          from (fn [road] (line road {:speed 3 :noise 4}))]
      (is (true? (repeats/same-route? l (from (concat out (rest (reverse out)))))))
      (is (not (repeats/same-route? l (from [[0 0 500] [0 3000 520] [0 0 500]])))))))

(deftest the-same-heart-rate
  ;; usual 150, resting 50: at 160 a time of 600 s is worth 600 × 110 / 100
  (let [{:keys [usual efforts]} (repeats/at-usual-heart-rate
                                 [{:sec 600 :hr 160} {:sec 640 :hr 140} {:sec 620 :hr 150} {:sec 500}] 50)]
    (is (= 150 usual))
    (is (= [660.0 576.0 620.0 nil] (map :fair efforts))))
  (is (= [{:sec 600 :hr 160}] (:efforts (repeats/at-usual-heart-rate [{:sec 600 :hr 160}] nil)))))
