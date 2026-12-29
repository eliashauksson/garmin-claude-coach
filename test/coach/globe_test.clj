(ns coach.globe-test
  "The animations' globe, resources/public/world.json, as motion_globe.cljs reads it."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [coach.cities :as cities]))

(def world (delay (json/read-str (slurp (io/resource "public/world.json")) :key-fn keyword)))

(defn- points "An arc's [longitude latitude] points in hundredths of a degree." [steps]
  (rest (reductions (fn [[x y] [dx dy]] [(+ x dx) (+ y dy)]) [0 0] (partition 2 steps))))

(def outlines
  (delay (let [arcs (mapv (comp vec points) (:arcs @world))]
           (mapv (fn [ring] (into [] (mapcat #(if (neg? %) (rseq (arcs (bit-not %))) (arcs %))) ring))
                 (:land @world)))))

(defn- sides [ring] (map vector ring (concat (rest ring) [(first ring)])))

(defn- holds? [ring x y]
  (odd? (count (for [[[x0 y0] [x1 y1]] (sides ring)
                     :when (and (not= (> y0 y) (> y1 y)) (< x (+ x0 (/ (* (- x1 x0) (- y y0)) (double (- y1 y0))))))]
                 1))))

(defn- land? [lat lon] (odd? (count (filter #(holds? % (* 100.0 lon) (* 100.0 lat)) @outlines))))

(deftest the-world
  (testing "cities inland are on land, places at sea and on the Caspian aren't"
    (doseq [id ["bern" "madrid" "denver" "nairobi" "canberra" "brasilia" "ulaanbaatar" "moscow"]
            :let [{:keys [lat lon]} (cities/city id)]]
      (is (land? lat lon) id))
    (doseq [[lat lon] [[45 -30] [0 -140] [-30 80] [43 5] [42 51]]]
      (is (not (land? lat lon)) (str lat " " lon))))
  (testing "every outline goes round its inside to the left, or the globe shows land as sea"
    (is (every? (fn [ring] (pos? (reduce + (for [[[x0 y0] [x1 y1]] (sides ring)] (- (* x0 y1) (* x1 y0))))))
                @outlines)))
  (testing "each outline is closed"
    (is (every? (fn [ring] (= (first ring) (peek ring))) @outlines)))
  (testing "names in three languages, Swiss spelling"
    (is (some #(= ["Switzerland" "Schweiz" "Suisse"] (drop 3 %)) (:names @world)))
    (is (every? (fn [[_ _ size & names]]
                  (and (pos? size) (= 3 (count (remove empty? names))) (not-any? #(re-find #"ß" %) names)))
                (:names @world))))
  (testing "Switzerland's 41,285 km²: the side of a square of this size is 203 km, within what the outline leaves out"
    (is (< 199 (* cities/earth-km (nth (first (filter #(= "Schweiz" (nth % 4)) (:names @world))) 2)) 207))))
