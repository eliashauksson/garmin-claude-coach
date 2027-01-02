(ns coach.snow-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.snow :as snow]
            [coach.sport :as sport]))

(defn- day
  "A made-up recording, a fix a second, from legs [seconds metres-along metres-up]; a leg :pause stops the watch."
  [legs & [{:keys [noise] :or {noise 0}}]]
  (let [rnd (java.util.Random. 1)]
    (loop [[[sec along up :as leg] & more] legs, t 0, d 0.0, h 1500.0, out {:t [0] :dist [0.0] :alt [1500.0] :hr [90]}]
      (cond (nil? leg)     out
            (= :pause sec) (recur more (+ t along) d h out)
            :else
            (recur more (+ t sec) (+ d along) (+ h up)
                   (reduce (fn [out i]
                             (let [u (/ i (double sec))]
                               (-> out
                                   (update :t conj (+ t i))
                                   (update :dist conj (+ d (* u along)))
                                   (update :alt conj (+ h (* u up) (* noise (.nextGaussian rnd))))
                                   (update :hr conj (if (neg? up) 130 90)))))
                           out (range 1 (inc sec))))))))

(defn- near? [a b tolerance] (<= (abs (- a b)) tolerance))

(def ^:private two-runs
  [[300 1500 400] [60 0 0] [200 2000 -400] [120 0 0] [300 1500 400] [250 2500 -400]])

(deftest a-day-is-cut-into-runs-and-lifts
  (doseq [noise [0 1.5]
          :let  [s  (day two-runs {:noise noise})
                 ps (snow/parts "resort_skiing" s)]]
    (testing (str "height noise " noise)
      (is (= ["lift" "run" "lift" "run"] (map :kind ps)))
      (testing "nothing is left out or counted twice"
        (is (= 0 (:start (first ps))))
        (is (every? (fn [[a b]] (= (:start b) (+ (:start a) (:span a)))) (partition 2 1 ps)))
        (is (near? (reduce + (map :m ps)) 7500 0.001))
        (is (= 1230 (reduce + (map :span ps)) (peek (:t s)))))
      (testing "resting on top and queueing belong to the run: 60 + 200 + 120 s"
        (is (near? (:span (second ps)) 380 12))
        (is (near? (:m (second ps)) 2000 50))))))

(deftest heights-and-heart-rate-of-the-parts
  (let [[lift run] (snow/parts "resort_snowboarding" (day two-runs))]
    (is (near? (:up lift) 400 6))
    (is (near? (:down run) 400 6))
    (is (near? (:hr lift) 90 1))
    (is (< 100 (:hr run) 130))))

(deftest small-ups-and-downs-start-nothing
  (testing "a rise of 20 m in a run, and a dip of 20 m on a lift"
    (is (= ["lift" "run"]
           (map :kind (snow/parts "resort_skiing" (day [[200 900 300] [20 50 -20] [100 400 200]
                                                        [100 900 -200] [30 100 20] [100 900 -300]]))))))
  (testing "a rise of 40 m is a lift"
    (is (= ["lift" "run" "lift" "run"]
           (map :kind (snow/parts "resort_skiing" (day [[200 900 300] [100 900 -200] [60 200 40] [100 900 -140]])))))))

(deftest a-dip-in-a-way-up-stays-in-it
  (testing "a rise of 32 m, almost all of it down again, and on up: one lift from the first rise on"
    (let [s (day [[600 900 -300] [600 90 32] [600 90 -28.5] [600 900 396.5]])
          [run lift & more] (snow/parts "resort_skiing" s)]
      (is (= ["run" "lift" nil] [(:kind run) (:kind lift) more]))
      (is (near? (:start lift) 660 30))
      (is (near? (:up lift) 428.5 10))))
  (testing "laps on a short practice lift"
    (let [ps (snow/parts "resort_skiing"
                         (day [[100 500 -100] [60 90 34] [60 90 -29] [60 90 30] [60 90 -35] [300 900 200]]))]
      (is (= ["run" "lift" "run" "lift"] (map :kind ps)))
      (is (every? #(pos? (:span %)) ps)))))

(deftest a-step-of-the-altimeter-is-no-lift
  (let [stepped (fn [h] (into (subvec h 0 300) (map #(+ % 35) (subvec h 300))))
        s       (update (day [[600 4000 -400]]) :alt stepped)]
    (is (= ["run"] (map :kind (snow/parts "resort_skiing" s)))))
  (testing "a fast cable car is one: 10 m up a second"
    (is (= ["lift" "run"] (map :kind (snow/parts "resort_skiing" (day [[60 700 600] [600 4000 -600]])))))))

(deftest missing-distances-are-no-pause
  (let [holed (fn [d] (vec (concat (subvec d 0 60) (repeat 180 nil) (subvec d 240))))
        s     (update (day [[300 1500 400] [250 2500 -400]]) :dist holed)
        lift (first (snow/parts "resort_skiing" s))]
    (is (near? (:sec lift) 297 6))))

(deftest a-paused-watch-adds-no-time
  (let [[_ run] (snow/parts "resort_skiing" (day [[300 1500 400] [100 1000 -200] [:pause 3600] [100 1000 -200]]))]
    (is (near? (:sec run) 200 6))
    (is (near? (:span run) (+ 3600 (:sec run)) 1))))

(deftest a-day-can-begin-with-a-run-and-end-on-top
  (is (= ["run" "lift"] (map :kind (snow/parts "resort_skiing" (day [[200 2000 -400] [300 1500 400] [60 50 0]])))))
  (is (= ["run"] (map :kind (snow/parts "resort_skiing" (day [[200 2000 -400]])))))
  (is (nil? (snow/parts "resort_skiing" (day [[200 2000 10]]))) "never up or down"))

(deftest only-snow-sports-that-go-up-and-down
  (is (= ["climb" "run"] (map :kind (snow/parts "backcountry_skiing" (day [[3000 4000 800] [600 5000 -800]])))))
  (is (nil? (snow/parts "cross_country_skiing_ws" (day two-runs))))
  (is (nil? (snow/parts "trail_running" (day two-runs))))
  (is (nil? (snow/parts "resort_skiing" nil)))
  (is (nil? (snow/parts "resort_skiing" (dissoc (day two-runs) :alt))))
  (is (= {"lift"  ["resort_skiing" "resort_snowboarding" "resort_skiing_snowboarding_ws" "snowboarding"]
          "climb" ["backcountry_skiing" "backcountry_snowboarding" "backcountry_skiing_snowboarding_ws"]
          nil     ["cross_country_skiing" "skate_skiing_ws" "water_skiing" "running" nil]}
         (group-by sport/up-by ["resort_skiing" "resort_snowboarding" "resort_skiing_snowboarding_ws" "snowboarding"
                                "backcountry_skiing" "backcountry_snowboarding" "backcountry_skiing_snowboarding_ws"
                                "cross_country_skiing" "skate_skiing_ws" "water_skiing" "running" nil]))))
