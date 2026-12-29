(ns coach.gear-test
  "The rules of coach.gear. The expected numbers are worked out by hand in docs/plans/s24-plan.md."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.gear :as gear]))

(def chain [3000 5000])
(def shoes [600 800])

(defn- series
  "The next `n` checks when each is made on time and the part is still good."
  [rng last-check n]
  (->> (iterate #(gear/next-check rng %) last-check) rest (take n) (mapv #(Math/round (double %)))))

(deftest checks-come-closer-together
  ;; 3000; + 2000/3; + 1333/3; + 889/3; then 5% of 5000 is more than a third of the rest
  (is (= [3000 3667 4111 4407 4657 4907 5157] (series chain nil 7)))
  ;; 600; + 200/3; + 133/3; then 5% of 800 = 40 at least
  (is (= [600 667 711 751 791 831] (series shoes nil 6)))
  (testing "a late check counts from the km at which it was made: 3150 + 1850/3"
    (is (= [3767] (series chain 3150 1))))
  (testing "beyond the range every 5% of its end"
    (is (= [5450 5700 5950] (series chain 5200 3))))
  (testing "a check made before the range doesn't bring one forward"
    (is (= [3000] (series chain 100 1)))))

(deftest states-at-the-ends-of-the-range
  (is (= ["ok" "check" "check" "past" "past"] (map #(gear/state chain %) [2999.9 3000 4999.9 5000 5001])))
  (is (= "counting" (gear/state nil 9000))))

(defn- rounded [rng] (mapv #(Math/round (double %)) rng))

(deftest the-range-learns-from-worn-out-gear
  (testing "nothing worn out yet: the published range"
    (is (= [600 800] (rounded (gear/learned shoes [])))))
  (testing "one pair of the same model, 560 km: (700 + 2 · 560) / 3 = 606.7, and both ends scaled by it"
    (is (= [520 693] (rounded (gear/learned shoes [{:km 560 :same? true}])))))
  (testing "two pairs, 560 and 520 km: (700 + 2 · 560 + 2 · 520) / 5 = 572"
    (is (= [490 654] (rounded (gear/learned shoes [{:km 560 :same? true} {:km 520 :same? true}])))))
  (testing "another model says less: (700 + 560 / 2) / 1.5 = 653.3"
    (is (= [560 747] (rounded (gear/learned shoes [{:km 560 :same? false}])))))
  (testing "without a published range: its life minus and plus 20%"
    (is (= [3200 4800] (rounded (gear/learned nil [{:km 4000 :same? true}]))))
    (is (= [3200 4800] (rounded (gear/learned nil [{:km 4000 :same? false}]))))
    (is (nil? (gear/learned nil [])))))

(deftest learned-ranges-are-rounded
  (is (= [490 650] (gear/round-range [490.3 653.7])))
  (testing "short ones, as for hours and days, to ones: 6 and 12 h, minus and plus 20%"
    (is (= [[5 7] [10 14]] (map gear/round-range [[4.8 7.2] [9.6 14.4]]))))
  (testing "a part that hardly lasted still has a range"
    (is (= [1 2] (gear/round-range [0.8 1.2])))))

(deftest the-same-model-however-it-was-typed
  (is (gear/same-name? "Ridgeline 2" " ridgeline2"))
  (is (not (gear/same-name? "Ridgeline 2" "Ridgeline 3")))
  (is (not (gear/same-name? "" "")) "no name is no model")
  (is (not (gear/same-name? nil nil))))

(deftest which-gear-a-new-activity-gets
  (let [gears [{:id 1 :kind "bike" :default_from "2026-03-01" :default_to "2026-06-01"}
               {:id 2 :kind "bike" :default_from "2026-06-01"}
               {:id 3 :kind "shoes" :default_from "2026-03-01"}
               {:id 4 :kind "shoes"}]
        on    (fn [sport date] (:id (gear/gear-for {:sport sport :date date} gears)))]
    (is (= 2 (on "road_biking" "2026-07-01")))
    (is (= 2 (on "gravel_cycling" "2026-07-01")) "the type of ride isn't used to guess")
    (is (= [3 3 3] (map #(on % "2026-07-01") ["running" "trail_running" "hiking"])))
    (is (= [nil 1 1 2] (map #(on "cycling" %) ["2026-02-28" "2026-03-01" "2026-05-31" "2026-06-01"]))
        "the default of that day")
    (testing "none by itself"
      (doseq [sport ["virtual_ride" "indoor_cycling" "e_bike_fitness" "e_mountain_biking" "walking" "lap_swimming"
                     "strength_training" nil]]
        (is (nil? (on sport "2026-07-01")) sport)))
    (testing "but the athlete can choose one"
      (is (= ["bike" "bike" "shoes" nil] (map gear/kind ["virtual_ride" "e_biking" "walking" "lap_swimming"]))))
    (is (nil? (gear/gear-for {:sport "cycling" :date "2026-07-01"} [])) "no default set")))

(deftest every-item-can-be-followed
  (doseq [{:keys [id label range]} gear/items]
    (is (and (string? id) (string? label)))
    (when range (is (< 0 (first range) (second range)) id)))
  (is (= (count gear/items) (count gear/item)) "each id once"))

(deftest what-another-thing-goes-with
  (testing "runs and hikes together, one sport, or everything"
    (is (= [true true false]
           (map #(gear/thing-fits? "foot" %) ["trail_running" "hiking" "road_biking"])))
    (is (= [true false] (map #(gear/thing-fits? "hike" %) ["hiking" "running"])))
    (is (every? #(gear/thing-fits? "any" %) ["hiking" "yoga" "lap_swimming"])))
  (testing "by itself: indoor runs too, as for shoes, but no ride indoors and no walk"
    (is (= [true true] (map #(gear/thing-counts? "run" %) ["indoor_running" "virtual_run"])))
    (is (= [false false] [(gear/thing-counts? "bike" "indoor_cycling") (gear/thing-counts? "hike" "walking")])))
  (testing "strength is the gym, not yoga, which can still be chosen"
    (is (= [true false] (map #(gear/thing-counts? "strength" %) ["strength_training" "yoga"])))
    (is (gear/thing-fits? "strength" "yoga"))))
