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
    (is (near? (* 100 degree-km) 5 (:length-m (flyover/route (line [47.0 8.0] [47.1 8.0] 500) :hike 0.0)))))
  (testing "east at 60 degrees north a degree is half as long"
    (is (near? (* 50 degree-km) 5 (:length-m (flyover/route (line [60.0 8.0] [60.0 8.1] 500) :hike 0.0)))))
  (testing "too short, one point, nothing"
    (is (nil? (flyover/route (line [47.0 8.0] [47.0008 8.0] 50) :hike 0.0)) "89 m")
    (is (nil? (flyover/route {:lat [47.0] :lon [8.0] :alt [500]} :hike 0.0)))
    (is (nil? (flyover/route {:lat [nil nil] :lon [nil nil]} :hike 200.0)))
    (is (nil? (flyover/route nil :hike 200.0)))))

(deftest hidden-ends
  (testing "200 m at each end are 0.0017986 degrees"
    (let [r (flyover/route (line [47.0 8.0] [47.1 8.0] 1000) :hike 200.0)]
      (is (near? 47.0017986 1e-5 (first-lat r)))
      (is (near? 47.0982014 1e-5 (last-lat r)))
      (testing "and no point of the answer lies in them"
        (is (every? (fn [[la]] (< 47.00179 la 47.09821)) (:points r)))
        (is (every? (fn [s] (< 47.00179 (first (:here (flyover/at r s))) 47.09821))
                    (range 0 (:seconds r) 0.5))))))
  (testing "nor does the camera look at them, before it rises at the end"
    (let [r (flyover/route (line [47.0 8.0] [47.1 8.0] 1000) :hike 200.0)]
      (is (every? #(< 47.00179 (:lat (flyover/at r %)) 47.09821) (range 0 (:seconds r) 0.1)))))
  (testing "a short route loses as much: 156 m of 556 are left, and nothing worth a film of 489 m"
    (let [r (flyover/route (line [47.0 8.0] [47.005 8.0] 100) :hike 200.0)]
      (is (near? 47.0017986 1e-5 (first-lat r)))
      (is (near? 47.0032014 1e-5 (last-lat r))))
    (is (nil? (flyover/route (line [47.0 8.0] [47.0044 8.0] 100) :hike 200.0)))
    (is (some? (flyover/route (line [47.0 8.0] [47.0044 8.0] 100) :hike 0.0)))))

(deftest date-line
  (testing "from 179.99 east to 179.99 west at the equator are 0.02 degrees, not 359.98"
    (let [lons (mapv #(let [x (+ 179.99 (* 0.02 (/ % 100.0)))] (if (> x 180) (- x 360) x)) (range 101))]
      (doseq [lons [lons (vec (rseq lons))]
              :let [r (flyover/route {:lat (vec (repeat 101 0.0)) :lon lons} :hike 0.0)]]
        (is (near? (* 20 degree-km) 1 (:length-m r)))
        (is (near? 180 0.011 (abs (second (:here (flyover/at r 8))))))))))

(deftest climbing
  (testing "up 200 m, down 200, up 200: half of the climbing is done in the middle, and the way down adds none"
    (let [n 901
          r (flyover/route {:lat (mapv #(+ 47.0 (* 0.1 (/ % 900.0))) (range n)) :lon (vec (repeat n 8.0))
                            :alt (mapv #(cond (<= % 300) (+ 500 (/ % 1.5)) (<= % 600) (- 700 (/ (- % 300) 1.5))
                                              :else (+ 500 (/ (- % 600) 1.5))) (range n))}
                           :hike 0.0)
          climbed (fn [p] (:climbed (first (filter #(>= (:progress %) p) (map #(flyover/at r %) (range 0 30 0.02))))))]
      (is (near? 0.5 0.01 (climbed 0.34)))
      (is (near? 0.5 0.01 (climbed 0.66)))
      (is (near? 0.75 0.01 (climbed 0.8333))))))

(deftest nearness
  (testing "the picture is as wide as 2.5 s of flight: 11,119 m in 17.3 - 5.5 s"
    (let [r (flyover/route (line [47.0 8.0] [47.1 8.0] 1000) :hike 0.0)]
      (is (near? 2350 10 (:width-m (flyover/at r (/ (:seconds r) 2)))))))
  (testing "at least 600 m, at most 15 km"
    (is (= 600.0 (:width-m (flyover/route (line [47.0 8.0] [47.01 8.0] 1000) :hike 0.0))))
    (is (= 15000.0 (:width-m (flyover/route (line [47.0 8.0] [52.0 8.0] 9000) :hike 0.0))))))

(deftest gaps-and-pauses
  (let [stream {:lat (vec (concat [nil 47.0 47.001] (repeat 300 47.001) [nil nil 47.003 47.004]))
                :lon (vec (concat [nil 8.0 8.0] (take 300 (cycle [8.00003 8.0])) [nil nil 8.0 8.0])) ; 2 m to and fro
                :alt (vec (concat [nil nil 500] (repeat 300 nil) [nil nil 700 700]))}
        r      (flyover/route stream :hike 0.0)]
    (testing "the pause adds nothing and the gap is a straight line: 0.004 degrees"
      (is (near? (* 4 degree-km) 1 (:length-m r)))
      (is (near? 47.002 1e-5 (first (nth (:points r) 2000)))))
    (testing "a missing height is the last known one, the first the next"
      (is (= 500.0 (peek (first (:points r)))))
      (is (near? 600.0 0.5 (peek (nth (:points r) 2000))))))
  (testing "without any height there is none, and no climbing"
    (let [r (flyover/route (dissoc (line [47.0 8.0] [47.1 8.0] 500) :alt) :hike 0.0)
          a (flyover/at r 10)]
      (is (nil? (:alt a)))
      (is (nil? (:climbed a)))
      (is (nil? (peek (:here a)))))))

(deftest film-length
  (is (= 17.0 (flyover/seconds 10 0)))
  (is (= 45.0 (flyover/seconds 200 0)))
  (is (= 48.0 (flyover/seconds 200 2)) "1.5 s for each highlight"))

(deftest progress
  (let [r    (flyover/route (line [47.0 8.0] [47.1 8.0] 1000) :hike 0.0)
        end  (:seconds r)
        done (mapv #(:progress (flyover/at r %)) (range 0 (+ end 0.05) 0.1))]
    (is (= 0.0 (first done)))
    (is (= 0.0 (:progress (flyover/at r 2.0))) "it stands while the camera comes down")
    (is (= 1.0 (:progress (flyover/at r (- end 3.5)))) "and while it rises")
    (is (= 1.0 (peek done)))
    (is (apply <= done))
    (is (< 0.4 (:progress (flyover/at r (+ 2.0 (/ (- end 5.5) 2)))) 0.6))
    (testing "at the end the whole route is in the picture, seen from its middle"
      (let [a (flyover/at r end)]
        (is (near? 47.05 1e-6 (:lat a)))
        (is (< (* 100 degree-km) (:width-m a)))))
    (testing "half of an even climb is done half way"
      (let [a (flyover/at r (+ 2.0 (/ (- end 5.5) 2)))]
        (is (near? (:progress a) 0.01 (:climbed a)))
        (is (near? (+ 500 (* 100 (:progress a))) 1 (peek (:here a))))))))

(defn- bearings [r] (mapv #(:bearing (flyover/at r %)) (range 0 (:seconds r) 0.1)))

(deftest direction
  (testing "due east, and due south"
    (is (every? #(near? 90 0.5 %) (bearings (flyover/route (line [47.0 8.0] [47.0 8.1] 500) :hike 0.0))))
    (is (every? #(near? 180 0.5 (abs %)) (bearings (flyover/route (line [47.1 8.0] [47.0 8.0] 500) :hike 0.0)))))
  (testing "a bend of 20 degrees turns the camera by 20, not by 340: over north and over south"
    (doseq [[from to] [[350 10] [170 190]]
            :let [tenth (fn [deg] [(* 0.05 (Math/cos (Math/toRadians deg)))
                                   (/ (* 0.05 (Math/sin (Math/toRadians deg))) (Math/cos (Math/toRadians 47.0)))])
                  mid   (mapv + [47.0 8.0] (tenth from))
                  bs    (bearings (flyover/route (merge-with into (line [47.0 8.0] mid 300)
                                                             (line mid (mapv + mid (tenth to)) 300))
                                                 :hike 0.0))]]
      (is (near? 20 1.5 (- (peek bs) (first bs))))
      (is (< (- (apply max bs) (apply min bs)) 22))))
  (testing "switchbacks 30 m wide don't shake the camera: north all the way"
    (let [zigzag {:lat (mapv #(+ 47.0 (* % 0.0001)) (range 600))
                  :lon (mapv #(+ 8.0 (if (even? %) 0.0 0.0004)) (range 600))}]
      (is (every? #(near? 0 10 %) (bearings (flyover/route zigzag :hike 0.0))))))
  (testing "laps on a track: the camera stays, and doesn't spin with them"
    (let [turns 25
          lap   (fn [f k] (mapv #(+ k (f (/ (* 2 Math/PI %) 40))) (range (* 40 turns))))
          r     (flyover/route {:lat (lap #(* 0.00057 (Math/sin %)) 47.0) :lon (lap #(* 0.00084 (Math/cos %)) 8.0)}
                               :hike 0.0)
          bs    (bearings r)]
      (is (< (- (apply max bs) (apply min bs)) 360) "of 9,000 degrees run"))))

;; ---------------------------------------------------------------------------
;; Highlights

(defn- ride
  "1,000 s due north over 0.09 degrees (10 km) at 10 m/s, with the changes given by `speeds` and `alts`
  ({second value})."
  [speeds alts]
  (let [n 1000 s (range n)]
    {:t (vec s) :lat (mapv #(+ 47.0 (* 0.09 (/ % (dec n) 1.0))) s) :lon (vec (repeat n 8.0))
     :speed (mapv #(get speeds % 10.0) s) :alt (mapv #(get alts % 500.0) s)}))

(defn- lights [stream family hide] (:highlights (flyover/route stream family hide)))
(defn- spread [from n v] (zipmap (range from (+ from n)) (repeat v)))

(deftest fastest-stretch
  (testing "a ride: the mean of its fastest five seconds, in the middle of them"
    (let [[light & more] (lights (ride (merge (spread 300 5 20.0) {700 30.0}) {}) :bike 0.0)]
      (is (nil? more) "a flat route has no highest point")
      (is (= :fastest (:kind light)))
      (is (= 20.0 (:value light)) "one second at 30 m/s makes 14")
      (is (near? 0.302 0.002 (:progress light)))
      (is (near? 47.0272 0.0002 (first (:at light))))))
  (testing "a run: a whole minute, not five seconds that were faster"
    (let [run (assoc (ride {} {}) :speed (mapv #(cond (<= 400 % 459) 5.0 (<= 700 % 704) 6.0 :else 3.0) (range 1000)))]
      (is (near? 5.0 1e-9 (:value (first (lights run :run 0.0)))))))
  (testing "not worth showing: less than a quarter faster than the average"
    (is (empty? (lights (ride (spread 300 5 12.0) {}) :bike 0.0)))
    (is (= 1 (count (lights (ride (spread 300 5 12.7) {}) :bike 0.0)))))
  (testing "a GPS error, a gap in the speeds or in the recording is no top speed"
    (is (empty? (lights (ride (spread 300 5 90.0) {}) :bike 0.0)))
    ;; 14: two seconds at 20 m/s and three at 10; 16: three and two
    (is (= [14.0] (map :value (lights (ride (assoc (spread 300 5 20.0) 302 nil) {}) :bike 0.0))))
    (is (= [16.0] (map :value (lights (update (ride (spread 300 5 20.0) {}) :t
                                                 (partial mapv #(if (> % 301) (+ % 600) %)))
                                      :bike 0.0)))))
  (testing "two values of 30 m/s four seconds apart are no five seconds; the second with four at 10 makes 14"
    (is (= [14.0] (map :value (lights (update (ride (spread 300 2 30.0) {}) :t
                                (partial mapv #(cond (> % 300) (+ % 6) (= % 300) (+ % 3) :else %)))
                        :bike 0.0)))))
  (testing "a run's minute may be recorded every ten seconds"
    (is (= [5.0] (map :value (lights (-> (ride (spread 300 7 5.0) {}) (update :t (partial mapv #(* 10 %)))
                                         (update :speed (partial mapv #(if (= % 10.0) 3.0 %))))
                                     :run 0.0)))))
  (testing "skiing over five seconds up to 45 m/s, running up to 10 m/s"
    (is (= [44.0] (map :value (lights (ride (spread 300 5 44.0) {}) :ski 0.0))))
    (is (empty? (lights (ride (spread 300 5 46.0) {}) :ski 0.0)))
    (is (empty? (lights (assoc (ride {} {}) :speed (mapv #(if (<= 400 % 470) 10.5 3.0) (range 1000))) :run 0.0))))
  (testing "a hike or a swim has none, nor an activity without speeds"
    (is (empty? (lights (ride (spread 300 5 20.0) {}) :hike 0.0)))
    (is (empty? (lights (ride (spread 300 5 20.0) {}) :swim 0.0)))
    (is (empty? (lights (dissoc (ride {} {}) :speed) :bike 0.0)))))

(deftest highest-point
  (testing "100 m between bottom and top, 50 m above the start"
    (is (= [[:highest 600.0]] (map (juxt :kind :value) (lights (ride {} {500 600.0}) :hike 0.0))))
    (is (empty? (lights (ride {} {500 599.0}) :hike 0.0)))
    (is (empty? (lights (ride {} (merge (spread 0 2 560.0) {500 600.0})) :hike 0.0)) "40 m above the start"))
  (testing "a summit two metres after the fix before it"
    (let [s (update (ride {} {500 650.0}) :lat #(assoc % 500 (+ (% 499) 0.00002)))]
      (is (= [650.0] (map :value (lights s :hike 0.0))))
      (is (near? 0.5 0.002 (:progress (first (lights s :hike 0.0)))))))
  (testing "a summit at the finish counts, a start at the top doesn't"
    (is (near? 1.0 0.001 (:progress (first (lights (ride {} {999 700.0}) :hike 0.0)))))
    (is (empty? (lights (ride {} {0 700.0}) :hike 0.0)))))

(deftest hidden-highlights
  (testing "one in the first 200 m (20 s) is left out, and the second best isn't called the best"
    (is (empty? (lights (ride (merge (spread 5 5 25.0) (spread 500 5 20.0)) {5 800.0 500 700.0}) :bike 200.0)))
    (is (= 2 (count (lights (ride (merge (spread 5 5 25.0) (spread 500 5 20.0)) {5 800.0 500 700.0}) :bike 0.0))))))

(deftest slower-at-a-highlight
  (let [plain (flyover/route (ride {} {}) :bike 0.0)
        r     (flyover/route (ride (spread 498 5 20.0) {}) :bike 0.0)
        speed (fn [r s] (- (:progress (flyover/at r (+ s 0.1))) (:progress (flyover/at r s))))
        there (first (filter #(>= (:progress (flyover/at r %)) 0.5) (range 0 30 0.02)))
        done  (mapv #(:progress (flyover/at r %)) (range 0 (:seconds r) 0.05))]
    (is (= 1 (count (:highlights r))))
    (is (near? 1.5 1e-9 (- (:seconds r) (:seconds plain))))
    ;; one second of flight each way takes 0.75 s more; where it is slowest, 1 / (1 + 1.5 * 0.75) of the speed
    (is (near? 0.47 0.03 (/ (speed r there) (speed plain (/ (:seconds plain) 2)))))
    (is (apply <= done))
    (is (= 1.0 (:progress (flyover/at r (- (:seconds r) 3.5)))))
    (testing "its label shows there and at the end, not before and not between"
      (is (= [1.0] (:labels (flyover/at r there))))
      (is (= [0.0] (:labels (flyover/at r (- there 3)))))
      (is (= [0.0] (:labels (flyover/at r (+ there 4)))))
      (is (= [1.0] (:labels (flyover/at r (:seconds r))))))))

(deftest mountains-in-the-way
  ;; due north at 500 m; the camera is behind, in the south
  (let [r     (flyover/route (dissoc (ride {} {}) :speed) :bike 0.0)
        mid   (/ (:seconds r) 2)
        pitch (fn [height-at] (:pitch (flyover/at (flyover/clear-view r height-at 2.0) (- mid 1))))
        away  (* 2.0 (:width-m r))
        here  (:lat (flyover/at r (- mid 1)))
        ;; a wall across, `k` of the way to where the camera stands at 65 degrees, `up` metres above the athlete
        wall  (fn [k up]
                (fn [lat _]
                  (if (< (abs (- (* 111195 (- here lat)) (* k away (Math/sin (Math/toRadians 65))))) 200)
                    (+ 500.0 up)
                    500.0)))]
    (testing "on flat ground, and where the ground isn't known, it stays at 65 degrees"
      (is (= 65.0 (pitch (constantly 500.0))))
      (is (= 65.0 (pitch (constantly nil)))))
    (testing "at 65 degrees the sight is cos 65 = 0.423 of the way up: half way 0.211 of the distance"
      (is (near? 65 0.01 (pitch (wall 0.5 (* 0.05 away)))) "far below it, also for the seconds around")
      (is (> 58 (pitch (wall 0.5 (* 0.3 away))))))
    (testing "a wall that the sight passes with little room is in the way too"
      (is (> 64.5 (pitch (wall 0.5 (* 0.125 away))))))
    (testing "a wall in the north, ahead, doesn't matter"
      (is (= 65.0 (pitch (fn [lat _] (if (> lat 47.2) 3000.0 500.0))))))
    (testing "without heights the camera stays as it is"
      (let [flat (flyover/route (dissoc (ride {} {}) :alt) :bike 0.0)]
        (is (= flat (flyover/clear-view flat (constantly 9000.0) 2.0)))))))
