(ns coach.pathless-test
  "Ways over made-up ground, where the best one can be worked out by hand."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.pathless :as pathless]
            [coach.route :as route]))

(def ^:private middle [8.0 46.5])
(def ^:private area (pathless/area middle 800))
(def ^:private n (:n area))
(def ^:private side (* n (:wide area)))
(def ^:private cell (:cell area))
(def ^:private allowed route/allowed-at-first)

(defn- ground
  "Blocks of ground where `f` of a square's column and row says what is not flat open grass at 1000 m."
  [f]
  (fn [[bx by]]
    (let [cells (vec (for [y (range n) x (range n)]
                       (merge {:h 1000.0 :steep 0.0 :ground :open :flags 0}
                              (f (+ x (* n (- bx (:west area)))) (+ y (* n (- by (:north area))))))))
          number (zipmap pathless/grounds (range))]
      {:h      (float-array (map :h cells))
       :steep  (float-array (map :steep cells))
       :real   (float-array (map #(or (:real %) (:steep %)) cells))
       :ground (byte-array (map (comp number :ground) cells))
       :flags  (byte-array (map :flags cells))})))

(defn- at [x y] (pathless/place-of area (+ x (* side y))))
(def ^:private row (quot side 2))
(def ^:private from [20 row])
(def ^:private to [60 row])

(defn- explored [f settings & [opts]]
  (pathless/explore area (ground f) (apply at from) (conj (apply at to) 1000.0) settings (merge {:direct? true} opts)))

(defn- line [found] (when-let [g (some-> found pathless/goal)] (pathless/way found g)))
(defn- length [line] (peek (route/distances line)))
(defn- squares-of [line] (map (fn [p] (let [s (pathless/square-at area p)] [(rem s side) (quot s side)])) line))

(deftest squares-and-places
  (is (< 9 cell 11) "some 10 m")
  (is (= 1234 (pathless/square-at area (pathless/place-of area 1234))) "there and back")
  (is (< (abs (- (* 10 cell) (route/metres (at 10 10) (at 20 10)))) 0.5) "ten squares to the east")
  (is (nil? (pathless/square-at area [9.0 46.5])) "outside"))

(deftest seconds-of-walking
  (is (= 90.0 (pathless/walk 100.0 0.0 9.0 6.0)) "level: 4 km an hour")
  (is (= 945.0 (pathless/walk 100.0 100.0 9.0 6.0)) "up: 900 s for the climb and half of 90 s")
  (is (= 645.0 (pathless/walk 100.0 -100.0 9.0 6.0)) "down: 600 s and half of 90 s"))

(deftest over-a-plain
  (let [l (line (explored (constantly nil) allowed))]
    (is (< (abs (- (* 40 cell) (length l))) 1) "straight across")
    (is (every? #(= 16 (nth % 3)) l) "no path, open ground, level")
    (is (< (route/metres (first l) (apply at from)) 1))
    (is (< (route/metres (peek l) (apply at to)) 1))))

(deftest through-the-gap-of-a-wall
  (let [gap  (- row 20)
        wall (fn [x y] (when (and (<= 39 x 41) (not (<= (dec gap) y (inc gap)))) {:steep 80.0 :ground :rock}))
        l    (line (explored wall allowed))]
    (is (some (fn [[x y]] (and (= 40 x) (<= (abs (- y gap)) 1))) (squares-of l)))
    ;; twice 20 squares to the side and 20 on, at best in a straight line, at worst with the corners of
    ;; sixteen directions
    (is (<= (* 0.98 2 (Math/hypot 20 19) cell) (length l) (* 1.1 2 (Math/hypot 20 20) cell)))))

(deftest around-a-lake
  (let [lake (fn [x y] (when (and (<= 35 x 45) (<= (abs (- y row)) 5)) {:ground :water}))
        l    (line (explored lake allowed))]
    (is (not-any? (fn [[x y]] (lake x y)) (squares-of l)))
    (testing "over a bridge where the map has one"
      (let [l (line (explored #(when-let [w (lake %1 %2)] (cond-> w (= %2 row) (assoc :flags 4))) allowed))]
        (is (< (abs (- (* 40 cell) (length l))) 1))))))

(def ^:private band "Something in the way all along, which can't be gone around."
  (fn [what] (fn [x _] (when (<= 38 x 42) what))))

(deftest only-what-is-allowed
  (doseq [[what why change] [[{:ground :glacier} :glacier {:glacier true}]
                             [{:ground :bush} :bush {:bush true}]
                             [{:flags 8} :zone {:zones false}]
                             [{:steep 36.0} :steep {:slope 40}]
                             [{:steep 49.0 :ground :rock} :rock {:climb 1}]
                             [{:steep 51.0 :ground :rock} :rock {:climb 2}]]
          :let [f (band what)]]
    (is (nil? (line (explored f allowed))) (str why))
    (let [[{:keys [metres] :as obstacle} & more] (pathless/in-the-way (explored f allowed {:relaxed? true}))]
      (is (= why (:why obstacle)))
      (is (empty? more))
      (is (< (abs (- (* 5 cell) metres)) (* 1.5 cell)) "five squares wide")
      (is (= (merge allowed change) (route/allowing allowed [obstacle])) "what to allow follows from it"))
    (is (some? (line (explored f (merge allowed change)))) (str why " allowed")))
  (testing "at and below the limit it is open"
    (is (some? (line (explored (band {:steep 35.0}) allowed)))))
  (testing "scree can be ruled out"
    (is (some? (line (explored (band {:ground :scree}) allowed))))
    (is (nil? (line (explored (band {:ground :scree}) (assoc allowed :scree false))))))
  (testing "what nothing opens"
    (doseq [what [{:ground :water} {:ground :built} {:flags 2} {:steep 66.0 :ground :rock}]]
      (is (nil? (line (explored (band what) {:slope 45 :climb 2 :glacier true :scree true :bush true :zones false}))))
      (is (nil? (route/allowing allowed (pathless/in-the-way (explored (band what) allowed {:relaxed? true}))))))))

(deftest no-slipping-between-two-closed-corners
  ;; a wall one square thick that only touches at its corners
  (let [stairs (fn [x y] (when (= (- x 40) (- y row)) {:steep 80.0 :ground :rock}))]
    (is (nil? (line (explored stairs allowed))))))

(deftest the-places-to-leave-a-path
  ;; a path from north to south, 30 squares west of the start; the aim is far south on it
  (let [path  (fn [x _] (when (= x 30) {:flags 4}))
        find  (fn [aim opts] (pathless/explore area (ground path) (apply at to) (conj (at 30 aim) 1000.0) allowed opts))
        found (find (+ row 50) {:arrive? true})
        [best] (pathless/exits found)
        [x y] [(rem best side) (quot best side)]]
    (is (= 30 x))
    ;; a metre of grass counts 3 * 1.25 times one of a path, here 1.4 times longer than straight: sin = 1.4 / 3.75
    (is (< (abs (- (* 30 (Math/tan (Math/asin (/ 1.4 3.75)))) (- y row))) 4) "the angle of a refracted ray")
    (testing "the way leads to the start, or away from it"
      (let [place (pathless/place-of area best)
            there (pathless/way found place)
            back  (pathless/way (find (+ row 50) {}) place)]
        (is (< (route/metres (first there) place) 1))
        (is (< (route/metres (peek there) (apply at to)) 1))
        (is (= (map #(take 2 %) there) (reverse (map #(take 2 %) back))) "on level ground both are the same")))
    (testing "paths that lead nowhere are left out"
      (let [dead (find (+ row 50) {:arrive? true :dead [(pathless/place-of area best)]})]
        (is (every? #(> (route/metres (pathless/place-of area %) (pathless/place-of area best)) 400)
                    (pathless/exits dead)))))))

(deftest up-takes-longer-than-down
  ;; a ramp that rises by half a square's width each square
  (let [ramp  (fn [x _] {:h (+ 1000.0 (* 0.5 cell x)) :steep 20.0})
        cost  (fn [opts]
                (let [found (pathless/explore area (ground ramp) (apply at from)
                                              (conj (apply at to) (+ 1000 (* 30 cell)))
                                              allowed (merge {:direct? true} opts))]
                  (pathless/cost-at found (pathless/goal found))))
        d     (* 40 cell) dz (* 20 cell)]
    ;; grass: 3 * 1.25
    (is (< (abs (- (/ (cost {}) (* 3.75 (+ (* 12 dz) (* 0.45 d)))) 1)) 0.01) "up from the start")
    (is (< (abs (- (/ (cost {:arrive? true}) (* 3.75 (+ (* 7.2 dz) (* 0.45 d)))) 1)) 0.01) "down to it")))

(deftest nowhere-to-stand
  (is (nil? (explored (constantly {:steep 80.0 :ground :rock}) allowed)))
  (is (nil? (pathless/explore area (constantly nil) (apply at from) (conj (apply at to) 1000.0) allowed {})))
  (testing "a steep spot with open ground within 40 m"
    (is (some? (line (explored #(when (= [%1 %2] from) {:steep 80.0 :ground :rock}) allowed))))))
