(ns coach.peak-loops-test
  "Which summits a round trip takes in, compared with trying out every choice."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.peak-loops :as peak-loops]
            [coach.route :as route]))

(def ^:private start [7.0 46.0])

(defn- summits "`n` made-up summits within some 5 km." [seed n]
  (let [r (java.util.Random. seed)]
    (vec (for [i (range n)]
           {:id i :prominence (* 100 (.nextDouble r))
            :at [(+ 7.0 (* 0.12 (- (.nextDouble r) 0.5))) (+ 46.0 (* 0.08 (- (.nextDouble r) 0.5)))]}))))

(defn- orders [xs] (if (empty? xs) [[]] (for [x xs more (orders (remove #{x} xs))] (cons x more))))
(defn- shortest "The shortest round trip there is." [places]
  (reduce min (map #(peak-loops/length (concat [start] % [start])) (orders places))))
(defn- subsets [xs] (reduce (fn [out x] (into out (map #(conj % x) out))) [[]] xs))

(deftest a-round-trip-is-short
  (doseq [seed (range 12)]
    (let [places (map :at (summits seed 6)) tour (peak-loops/round start places)]
      (is (= (set tour) (set (cons start places))))
      (is (= [start start 8] [(first tour) (peek tour) (count tour)]))
      (is (<= (peak-loops/length tour) (* 1.1 (shortest places)))
          (str "seed " seed ": within 10 % of the best order")))))

(deftest as-many-summits-as-fit
  (let [found (for [seed (range 12)]
                (let [ps      (summits seed 6)
                      {:keys [tour] in :summits} (peak-loops/choose start ps 9000)
                      most    (reduce max (map count (filter #(<= (shortest (map :at %)) 9000) (subsets ps))))]
                  (is (= (set (map :at in)) (set (butlast (rest tour)))))
                  (is (<= (peak-loops/length tour) 9000))
                  (is (<= (dec most) (count in)) (str "seed " seed ": at most one short of the best choice"))
                  (= most (count in))))]
    (is (<= 9 (count (filter true? found))) "and mostly as many"))
  (is (nil? (peak-loops/choose start [{:id 1 :at [7.0 46.05]}] 11000)) "11.1 km there and back"))

(defn- plainly
  "The same choice from one first summit, every detour worked out anew."
  [start summits limit one]
  (loop [tour [start (:at one) start] in #{one}]
    (let [wider (some->> (remove in summits) seq
                         (apply min-key (fn [{p :at}]
                                          (reduce min (map (fn [a b] (- (+ (route/metres a p) (route/metres p b))
                                                                        (route/metres a b)))
                                                           tour (rest tour))))))
          trip  (when wider (#'peak-loops/untangled (#'peak-loops/insert tour (:at wider))))]
      (if (and trip (<= (peak-loops/length trip) limit)) (recur trip (conj in wider)) {:tour tour :summits in}))))

(deftest among-many-summits
  (doseq [seed (range 4) :let [ps (summits seed 60)]]
    (is (= (plainly start ps 25000 (first ps)) (#'peak-loops/fill start ps 25000 (first ps))))))

(deftest no-more-than-a-route-has-points
  (let [row (for [i (range 60)] {:id i :at [7.0 (+ 46.0 (* 0.0002 (inc i)))]})]
    (is (= peak-loops/most (count (:summits (peak-loops/choose start row 100000)))))))

(deftest towards-a-direction
  (let [north {:at [7.0 46.1]} east {:at [7.1 46.0]} north-west {:at [6.93 46.05]}]
    (testing "up to 75 degrees beside it"
      (is (= [north north-west] (peak-loops/towards start 0 [north east north-west])))
      (is (= [north north-west] (peak-loops/towards start 350 [north east north-west])))
      (is (= [north east] (peak-loops/towards start 45 [north east north-west]))))))

(deftest led-around-on-one-side
  (doseq [side [1 -1]]
    (let [tour [start [7.0 46.03] start] wider (peak-loops/widened tour 3000 side)]
      (is (= 4 (count wider)))
      (is (< (abs (- 3000 (- (peak-loops/length wider) (peak-loops/length tour)))) 10))
      (is (= [start start] [(first wider) (peek wider)]))
      (is (some #{[7.0 46.03]} wider))
      (is (neg? (* side (- (first (first (remove (set tour) wider))) 7.0)))
          "of two equal pieces the last, which goes south: right is west"))))
