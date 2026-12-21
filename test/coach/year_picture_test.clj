(ns coach.year-picture-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.year-picture :as p]))

(def answer
  {:year        2026
   :to          "2026-12-15"
   :in_progress true
   :totals      {:sessions 312 :active_days 240 :hours 400.0 :km 5210 :climb_m 81234 :load 20000
                 :previous {:sessions 200 :hours 300.0}}
   :sports      [{:family "bike" :hours 200.0 :sessions 100 :km 4000}
                 {:family "run" :hours 100.0 :sessions 100}
                 {:family "hike" :hours 50.0 :sessions 60}
                 {:family "ski" :hours 30.0 :sessions 30}
                 {:family "strength" :hours 20.0 :sessions 22}]
   :peaks       {:peaks 34 :visits 50 :highest {:id 1 :name "Testhorn" :near_name nil :ele 3210 :date "2026-07-01"}}})

(defn- block [answer tracks? id] (some #(when (= id (:block %)) %) (p/blocks answer tracks?)))

(deftest blocks-test
  (testing "a full year"
    (is (= [:header :totals :sports :peaks :tracks] (mapv :block (p/blocks answer true))))
    (is (= [:header :totals :sports :peaks] (mapv :block (p/blocks answer false))))
    (is (nil? (p/blocks (dissoc answer :totals) true))))
  (testing "the date only in a year in progress"
    (is (= {:block :header :year 2026 :to "2026-12-15"} (block answer false :header)))
    (is (= {:block :header :year 2026} (block (assoc answer :in_progress false) false :header))))
  (testing "tiles for the totals that are there, never the load"
    (is (= {:block :totals :hours 400.0 :tiles [[:sessions 312] [:active_days 240] [:km 5210] [:climb_m 81234]]}
           (block answer false :totals)))
    (is (= [[:sessions 312] [:active_days 240] [:climb_m 81234]]
           (:tiles (block (update answer :totals dissoc :km) false :totals)))))
  (testing "three sports, measured against the first"
    (is (= [{:family "bike" :hours 200.0 :share 1.0}
            {:family "run" :hours 100.0 :share 0.5}
            {:family "hike" :hours 50.0 :share 0.25}]
           (:sports (block answer false :sports))))
    (is (= [{:family "bike" :hours 200.0 :share 1.0}]
           (:sports (block (update answer :sports subvec 0 1) false :sports))))
    (is (= [0.0] (map :share (:sports (block (assoc answer :sports [{:family "run" :hours 0.0}]) false :sports))))))
  (testing "peaks"
    (is (= {:block :peaks :peaks 34 :highest {:name "Testhorn" :near_name nil :ele 3210}} (block answer false :peaks)))
    (is (= {:block :peaks :peaks 34} (block (update answer :peaks dissoc :highest) false :peaks)))
    (is (nil? (block (dissoc answer :peaks) false :peaks)))))

(def ^:private combinations
  "Every set of blocks the picture can have."
  (for [in-progress [true false]
        without     [[:km :climb_m] [:km] []]
        sports      [1 2 3]
        peaks       [nil {:peaks 3} (:peaks answer)]
        tracks?     [true false]]
    (p/blocks (-> answer
                  (assoc :in_progress in-progress :peaks peaks)
                  (update :totals #(apply dissoc % without))
                  (update :sports subvec 0 sports))
              tracks?)))

(defn- near? [a b] (< (abs (- a b)) 0.001))

(deftest layout-test
  (let [margin     @#'p/margin
        bottom     (- p/height margin)
        max-scale  @#'p/max-scale
        min-tracks @#'p/min-tracks-height]
    (doseq [blocks combinations
            :let [{:keys [scale] placed :blocks} (p/layout blocks)
                  tracks?     (= :tracks (:block (peek blocks)))
                  rects       (map :rect placed)
                  [_ first-y] (first rects)
                  [_ y _ h]   (last rects)]]
      (testing (pr-str (map #(dissoc % :rect) blocks))
        (is (= blocks (map #(dissoc % :rect) placed)))
        (doseq [[x y w h] rects]
          (is (= [margin (- p/width (* 2 margin))] [x w]))
          (is (pos? h))
          (is (<= margin (+ y 0.001)))
          (is (<= (+ y h) (+ bottom 0.001))))
        (doseq [[[_ y _ h] [_ next-y]] (partition 2 1 rects)]
          (is (< (+ y h) next-y)))
        (is (< 0.5 scale))
        (is (<= scale (if tracks? 1 max-scale)))
        (if tracks?
          (do (is (<= min-tracks (+ h 0.001)))
              (is (near? bottom (+ y h))))
          (is (near? (- first-y margin) (- bottom (+ y h)))))))))
