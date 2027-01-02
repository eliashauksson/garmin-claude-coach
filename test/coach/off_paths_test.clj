(ns coach.off-paths-test
  "Where a way leaves the paths, on made-up ground with one path from west to east as the engine's only way."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.ground-tiles :as ground-tiles]
            [coach.off-paths :as off-paths]
            [coach.pathless :as pathless]
            [coach.route :as route]
            [coach.terrain :as terrain]))

(def ^:private lat "Of the path." 46.5)
(def ^:private n (pathless/per-block lat))
(def ^:private path-row
  (long (Math/floor (* n (/ (second (terrain/world-px pathless/zoom lat 8.0)) terrain/tile-size)))))
(defn- metres-east [m] (+ 8.0 (/ m (* 111195 (Math/cos (Math/toRadians lat))))))
(defn- place [east north] [(metres-east east) (+ lat (/ north 111195.0))])

(defn- blocks
  "Grass at 1000 m with the path in its row; `f` of the metres north of the path changes what is there."
  [f]
  (fn [n _ _]
    (fn [[_ by]]
      (let [cells (vec (for [y (range n) _ (range n)
                             :let [north (* 10 (- path-row (+ y (* n by))))]]
                         (merge {:ground 0 :steep 0.0} (f north) (when (zero? north) {:flags 4}))))]
        {:h (float-array (repeat (* n n) 1000.0)) :steep (float-array (map :steep cells))
         :real (float-array (map :steep cells)) :ground (byte-array (map :ground cells))
         :flags (byte-array (map #(or (:flags %) 0) cells))}))))

(def ^:private asked (atom []))
(defn- engine
  "Goes along the path, from the point of it nearest to each place to the next, with a point every 10 m, 1020 m up."
  [points]
  (swap! asked conj points)
  (let [east (fn [[lon]] (* (- lon 8.0) 111195 (Math/cos (Math/toRadians lat))))]
    (vec (dedupe (mapcat (fn [[a b]]
                           (let [a (east a) b (east b) k (max 1 (long (Math/ceil (/ (abs (- b a)) 10))))]
                             (for [i (range (inc k))] [(metres-east (+ a (* (/ i (double k)) (- b a)))) lat 1020.0 2])))
                         (partition 2 1 points))))))

(defn- way [f points & [settings find-way]]
  (reset! asked [])
  (with-redefs [ground-tiles/blocks (blocks f) ground-tiles/rest-periods (constantly ["01.12. - 20.04."])]
    (off-paths/way (or find-way engine) points (merge route/allowed-at-first settings))))

(def ^:private grass (constantly nil))

(deftest the-cheapest-place-on-a-way
  ;; seconds 0 10 20 30; the ground costs 25 from the second and 12 from the third point
  (is (= [32.0 0 2] (off-paths/cheapest [0.0 10.0 20.0 30.0] #(when (zero? %) 0.0) [nil 25.0 12.0 nil])))
  (is (= [10.0 1 2] (off-paths/cheapest [0.0 10.0 20.0 30.0] [20.0 0.0 nil nil] [nil nil 0.0 0.0])) "both ends")
  (is (nil? (off-paths/cheapest [0.0 10.0] #(when (zero? %) 0.0) [nil nil]))))

(deftest points-near-the-path-stay-on-it
  (let [points [(place 0 0) (place 500 45) (place 1000 0)]]
    (is (= {:line (engine points)} (way grass points)))
    (is (= 1 (count @asked)) "the engine's way, and nothing else is looked at")))

(deftest leaves-the-path-for-a-point-beside-it
  (let [b (place 1000 300)
        {:keys [line blocked]} (way grass [(place 0 0) b])
        [on off] (split-with #(not (route/off-path? (nth % 3))) line)
        left (/ (- (first (last on)) 8.0) (- (metres-east 1) 8.0))]
    (is (nil? blocked))
    (is (= b (vec (take 2 (peek line)))) "right to the point")
    (is (every? #(route/off-path? (nth % 3)) off) "first the path, then none")
    ;; grass costs 3 * 1.25 times a metre of path: the best angle to leave it at has the sine 1 / 3.75. The squares'
    ;; sixteen directions come near to that
    (let [angle (Math/asin (/ 1 3.75))
          best  (+ (- 1000 (* 300 (Math/tan angle))) (* 3.75 (/ 300 (Math/cos angle))))]
      (is (<= 0.99 (/ (+ left (* 3.75 (:metres (route/off-path line)))) best) 1.04)))
    (is (= 1020.0 (nth (last on) 2)))
    (is (= 1000.0 (nth (peek line) 2)) "the terrain's own height at the point")
    (is (every? #(<= (abs %) 3) (map #(- (nth %1 2) (nth %2 2)) line (rest line))) "no step between")
    (testing "and comes back to it, the other way around"
      (let [back (:line (way grass [b (place 0 0)]))]
        (is (= b (vec (take 2 (first back)))))
        (is (< (abs (- (peek (route/distances back)) (peek (route/distances line)))) 15))))
    (testing "on to another point on the path: the path is left and joined again"
      (let [line (:line (way grass [(place 0 0) b (place 2000 0)]))]
        (is (= [2 4 2] (map first (partition-by identity (map #(route/ground-of (nth % 3)) line)))))
        (is (some #(= b (vec (take 2 %))) line))))))

(deftest between-two-points-off-the-path
  (testing "near each other: straight there"
    (let [line (:line (way grass [(place 0 400) (place 300 400)]))]
      (is (every? #(route/off-path? (nth % 3)) line))
      (is (< (abs (- 300 (peek (route/distances line)))) 15))))
  (testing "far from each other: over the path"
    ;; straight 3000 * 3.75 = 11250; over the path some 2 * 200 * 3.75 + 3000 = 4500
    (let [line (:line (way grass [(place 0 200) (place 3000 200)]))]
      (is (= [4 2 4] (map first (partition-by identity (map #(route/ground-of (nth % 3)) line))))))))

(deftest says-what-is-in-the-way
  (let [rock   (fn [north] (when (<= 100 north 140) {:ground 2 :steep 48.0}))
        points [(place 0 0) (place 500 300)]
        {:keys [line blocked]} (way rock points)]
    (is (= (engine points) line) "as near as the path goes")
    (is (= [[(second points) [:rock]]] (map (juxt :place #(map :why (:why %))) blocked)))
    (is (nil? (:blocked (way rock points {:climb 1}))) "scrambling opens it"))
  (testing "a rest zone with its days"
    (is (= ["01.12. - 20.04."]
           (-> (way #(when (<= 100 % 140) {:flags 8}) [(place 0 0) (place 500 300)])
               :blocked first :why first :periods))))
  (testing "no terrain"
    (reset! asked [])
    (with-redefs [ground-tiles/blocks (fn [& _] (constantly nil))]
      (is (= [{:why :unknown}]
             (-> (off-paths/way engine [(place 0 0) (place 500 300)] route/allowed-at-first) :blocked first :why)))))
  (testing "no way on along the paths, and none over the ground either"
    (let [{:keys [line blocked]} (way #(when (<= 100 % 140) {:ground 7})
                                      [(place 0 0) (place 500 300)] {} (constantly :no-way))]
      (is (nil? line))
      (is (seq blocked)))))

(deftest looks-further-when-a-path-leads-nowhere
  (let [asked (atom [])
        none  (fn [points] (swap! asked conj points) :no-way)
        tries (fn [] (reset! asked []) (way grass [(place 5000 0) (place 1000 300)] {} none) (count (distinct @asked)))
        all   (tries)
        once  (with-redefs [off-paths/patience-ms 0] (tries))]
    (is (< 0 once all) "other places in further rounds, but none begins when the time is up")))
