(ns coach.efforts-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.efforts :as efforts]
            [coach.test-tracks :as tracks]))

(defn- near? [a b tolerance] (<= (Math/abs (double (- a b))) tolerance))
(def ^:private flat [[0 0 500] [12000 0 500]])

(deftest the-fastest-stretch-of-a-run
  ;; 12 km at 3 m/s with 5 km at 4 m/s from km 3 to km 8
  (let [s (tracks/recording flat {:speed-at #(if (<= 3000 % 7999) 4 3)})]
    (is (near? (:sec (efforts/fastest s 5000)) (/ 5000 4) 1))
    (is (near? (:start (efforts/fastest s 5000)) 1000 1))
    (is (near? (:sec (efforts/fastest s 10000)) (+ (/ 5000 4) (/ 5000 3)) 1))
    (is (near? (:sec (efforts/fastest s 1000)) 250 1))
    (is (nil? (efforts/fastest s 21097.5)) "shorter than that")))

(deftest stops-count
  ;; ten minutes of standing after 2 km, as a gap in the recording
  (let [s (update (tracks/recording [[0 0 500] [6200 0 500]] {:speed 4})
                  :t (fn [t] (mapv #(if (> % 500) (+ % 600) %) t)))]
    (is (near? (:sec (efforts/fastest s 5000)) (+ 1250 600) 1))
    (is (near? (:sec (efforts/fastest s 4000)) 1000 1) "4 km fit in after the stop")))

(deftest a-kilometre-nobody-ever-ran-spoils-the-longer-ones
  ;; 9 km at 3 m/s with one at 8 m/s (125 s, the record is 131 s) after 6 km: too slow to be a jump over 100 m
  (let [s (tracks/recording [[0 0 500] [9000 0 500]] {:speed-at #(if (<= 6000 % 6999) 8 3)})]
    (is (near? (:sec (efforts/fastest s 5000)) (/ 5000 3) 1))))

(deftest a-gps-jump-is-no-record
  ;; 3 m/s, with 400 m in 10 s after 2 km
  (let [s (tracks/recording [[0 0 500] [9000 0 500]] {:speed-at #(if (<= 2000 % 2399) 40 3)})]
    (is (near? (:sec (efforts/fastest s 1000)) (/ 1000 3) 1))
    (is (near? (:sec (efforts/fastest s 5000)) (/ 5000 3) 1) "a 5 km over the jump would be faster"))
  (is (nil? (efforts/fastest (tracks/recording [[0 0 500] [1100 0 500]] {:speed 8}) 1000))
      "faster than the world record"))

(deftest the-fastest-climb
  (let [s (tracks/recording [[0 0 500] [5000 0 900] [10000 0 1000]] {:speed 2})] ; 400 m in 2500 s, then 100 m in 2500 s
    (is (near? (:sec (efforts/fastest-climb s 400)) 2500 15))
    (is (near? (:sec (efforts/fastest-climb s 200)) 1250 5))
    (is (nil? (efforts/fastest-climb s 520))))
  (testing "a way down in between takes its time"
    (let [s (tracks/recording [[0 0 500] [1000 0 700] [1500 0 600] [3000 0 902]] {:speed 2})]
      (is (near? (:sec (efforts/fastest-climb s 400)) 1500 10))))
  (testing "a cable car doesn't count, also not as a part of it"
    ;; 300 m on foot in 1000 s, then 600 m in 120 s, then 300 m on foot
    (let [s (tracks/recording [[0 0 500] [2000 0 800] [4400 0 1400] [6400 0 1700]]
                               {:speed-at #(if (<= 2000 % 4399) 20 2)})]
      (is (nil? (efforts/fastest-climb s 500)))
      (is (near? (:sec (efforts/fastest-climb s 250)) 833 15)))))

(deftest what-is-looked-for-in-which-sport
  (let [s (tracks/recording flat {:speed 3})]
    (is (= #{"d1000" "d5000" "d10000"} (set (keys (efforts/best "running" s)))))
    (is (nil? (efforts/best "treadmill_running" s)))
    (is (= {} (efforts/best "cycling" s)))))

(deftest splits-add-up
  (let [s    (tracks/recording [[0 0 500] [2000 0 600] [4300 0 540]] {:speed 2.5 :hr 145})
        rows (efforts/splits s 1000)]
    (is (= [1000.0 1000.0 1000.0 1000.0 300.0] (map #(- (:to %) (:from %)) rows)))
    (is (near? (reduce + (map :sec rows)) (peek (:t s)) 1e-6))
    (is (every? #(near? (:sec %) 400 1) (take 4 rows)))
    (is (every? #(near? (:hr %) 145 0.01) rows))
    (is (near? (reduce + (map :up rows)) 100 4))
    (is (near? (reduce + (map :down rows)) 60 4))
    (is (near? (:up (first rows)) 50 3)))
  (testing "a rest of 30 m belongs to the last whole split"
    (is (= [[0.0 1000.0] [1000.0 2030.0]]
           (map (juxt :from :to) (efforts/splits (tracks/recording [[0 0 500] [2030 0 500]] {:speed 3}) 1000)))))
  (is (nil? (efforts/splits {:t [0 1 2] :hr [100 100 100]} 1000))))

;; ---------------------------------------------------------------------------

(defn- run [id date sec & [m]]
  (merge {:id id :date date :sport "running" :distance_m 6000 :duration_s 2000 :moving_s 1900 :elev_gain_m 40
          :avg_hr 150 :efforts {"d5000" {:sec sec :start 0}}} m))

(def ^:private five (first (filter #(= "d5000" (:id %)) (efforts/kinds "run"))))
(def ^:private runs
  [(run 1 "2025-01-01" 1500) (run 2 "2025-02-01" 1450) (run 3 "2025-03-01" 1470) (run 4 "2025-04-01" 900)
   (run 5 "2025-05-01" 1400) (run 6 "2025-06-01" 1399.8) (run 7 "2025-07-01" 1420) (run 8 "2025-08-01" 1380)])

(deftest a-record-and-how-it-improved
  (let [ids (fn [out] (map (comp :id :activity) (efforts/history five runs out)))]
    (is (= [1 2 4] (ids #{})))
    (testing "left out by hand, the one before takes its place; half a second is no improvement"
      (is (= [1 2 5 8] (ids #{[4 "d5000"]}))))
    (is (= [1 2 4] (ids #{[4 "d1000"]})) "only that record")))

(deftest gains-as-shown
  (let [gains (fn [id field values]
                (map :by (efforts/history (first (filter #(= id (:id %)) (efforts/kinds "run")))
                                          (map-indexed (fn [i v] {:id i :sport "running" field v}) values) #{})))]
    (is (= [nil 10 10] (gains "far" :distance_m [21384 21381 21386 21394 21396]))
        "21.38, 21.38, 21.39, 21.39 and 21.40 km"))
  (let [up (first (filter #(= "up" (:id %)) (efforts/kinds "run")))]
    (is (= [nil 1 9] (map :by (efforts/history up (map-indexed (fn [i v] {:id i :sport "running" :elev_gain_m v})
                                                              [500 500.4 501 499 510]) #{}))))))

(deftest where-an-activity-stood-on-its-day
  (let [stands (fn [id out] (filter #(= "d5000" (:id %))
                                     (efforts/standing (first (filter #(= id (:id %)) runs)) runs out)))]
    (is (empty? (stands 5 #{})) "fewer than five before it")
    (is (= [[3 500]] (map (juxt :rank #(Math/round (double (:by %)))) (stands 6 #{})))
        "behind the 900 s and the 1400 s: 0.2 s faster is a tie, and the first one keeps its place")
    (is (= [[1 20 nil]] (map (juxt :rank #(Math/round (double (:by %))) :beaten) (stands 8 #{[4 "d5000"]}))))
    (is (empty? (stands 4 #{[4 "d5000"]}))))
  (testing "what beat it later"
    (let [more (conj runs (run 9 "2025-09-01" 1300))
          s    (first (filter #(= "d5000" (:id %)) (efforts/standing (runs 7) more #{[4 "d5000"]})))]
      (is (= 1 (:rank s)))
      (testing "the records and the place on the day agree on what is a tie: 1500, 1500 and 1499 s as shown"
        (let [slow  (for [i (range 6)] (run (+ 20 i) (str "2025-01-0" (inc i)) 1600))
              acts  (concat slow [(run 31 "2025-02-01" 1500) (run 32 "2025-02-02" 1499.6)
                                  (run 33 "2025-02-03" 1499.2)])
              rank  (fn [id] (:rank (first (filter #(= "d5000" (:id %))
                                                   (efforts/standing (first (filter #(= id (:id %)) acts))
                                                              acts #{})))))]
          (is (= [20 31 33] (map (comp :id :activity) (efforts/history five acts #{}))))
          (is (= [1 2 1] (map rank [31 32 33])))
          (is (= [nil 100 1] (map :by (efforts/history five acts #{}))) "the gain between the times shown")))
      (is (= 9 (get-in s [:beaten :activity :id]))))))

(deftest which-values-count
  (let [v (fn [family id a] (efforts/value (first (filter #(= id (:id %)) (efforts/kinds family))) a))]
    (is (= 250 (v "bike" "p1200" {:sport "cycling" :power {"1200" 250}})))
    (is (nil? (v "bike" "p1200" {:sport "e_bike_fitness" :power {"1200" 250}})))
    (is (= 250 (v "bike" "p1200" {:sport "virtual_ride" :power {"1200" 250}})))
    (is (nil? (v "bike" "far" {:sport "virtual_ride" :distance_m 40000})))
    (is (= 3600 (v "bike" "long" {:sport "virtual_ride" :duration_s 3600})))
    (is (= 3300 (v "bike" "long" {:sport "cycling" :duration_s 3600 :moving_s 3300})) "without breaks, as in the list")
    (is (nil? (v "bike" "far" {:sport "e_biking" :distance_m 90000})))))

(deftest similar-activities
  (let [like (fn [id m] (run id "2025-05-01" 1500 m))
        this (run 99 "2025-08-01" 1500 {:moving_s 1800 :avg_hr 150})
        four [(like 1 {}) (like 2 {}) (like 3 {}) (like 4 {:avg_hr 154 :moving_s 2100})]
        of   #(efforts/similar this % "2024-08-01" 50)]
    (testing "300 s against a usual 1900/6 s per km at the same heart rate"
      (let [r (of four)]
        (is (= [4 300.0 150 150] ((juxt :count :pace :hr :usual_hr) r)))
        (is (near? (:usual_pace r) 316.67 0.01))
        (is (near? (:percent r) (* 100 (- 1 (/ 1800 1900))) 1e-6))))
    (is (nil? (of (rest four))) "fewer than four")
    (testing "at the limits"
      (let [counts? (fn [m] (boolean (of (conj (vec (rest four)) (merge (like 5 {}) m)))))]
        (is (= [true false] [(counts? {:distance_m 7400}) (counts? {:distance_m 7600})]))
        (is (= [true false] [(counts? {:elev_gain_m 85}) (counts? {:elev_gain_m 95})]))
        (is (= [true false] [(counts? {:distance_m 4600}) (counts? {:distance_m 4400})]))
        (testing "in the hills 35 % of the climbing: 30 m per km, so up to 40.5"
          (let [hilly   (run 99 "2025-08-01" 1500 {:elev_gain_m 180})
                counts? (fn [up] (boolean (efforts/similar hilly (map #(like % {:elev_gain_m (if (= 4 %) up 180)})
                                                                      [1 2 3 4]) "2024-08-01" 50)))]
            (is (= [true false] [(counts? 242) (counts? 244)]))))
        (is (= [true false] [(counts? {:date "2024-08-01"}) (counts? {:date "2024-07-31"})]))
        (is (not (counts? {:date "2025-08-02"})))
        (is (not (counts? {:sport "cycling"})))
        (is (not (counts? {:sport "treadmill_running"})))))))
