(ns coach.ground-tiles-test
  "A vector tile written by hand from the format's description
  (https://github.com/mapbox/vector-tile-spec/tree/master/2.1), and the steepness of planes."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.ground-tiles :as ground-tiles]
            [coach.pathless :as pathless])
  (:import (java.io ByteArrayOutputStream)
           (java.util.zip GZIPOutputStream)))

(defn- varint [n] (loop [n n out []] (if (< n 128) (conj out n) (recur (quot n 128) (conj out (+ 128 (rem n 128)))))))
(defn- part [number bytes] (concat (varint (+ 2 (* 8 number))) (varint (count bytes)) bytes))
(defn- text [number s] (part number (.getBytes ^String s "UTF-8")))
(defn- zigzag [n] (if (neg? n) (dec (* -2 n)) (* 2 n)))

(defn- geometry
  "Move to the first place, lines to the others, closed for an area (kind 3)."
  [kind [p & more :as places]]
  (let [steps (map (fn [a b] (map - b a)) places more)]
    (mapcat varint (concat [(+ 1 8)] (map zigzag p) [(+ 2 (* 8 (count steps)))] (map zigzag (apply concat steps))
                           (when (= 3 kind) [(+ 7 8)])))))

(defn- layer
  "A layer whose features are [kind class places]."
  [title features]
  (let [classes (distinct (map second features))]
    (part 3 (concat (text 1 title)
                    (mapcat (fn [[kind class places]]
                              (part 2 (concat (part 2 (concat (varint 0)
                                                              (varint (.indexOf ^java.util.List (vec classes) class))))
                                              (varint (* 8 3)) (varint kind)
                                              (part 4 (geometry kind places)))))
                            features)
                    (text 3 "class")
                    (mapcat #(part 4 (text 1 %)) classes)
                    (varint (* 8 5)) (varint 4096)))))

(defn- tile ^bytes [& layers] (byte-array (map unchecked-byte (apply concat layers))))
(defn- rectangle [x1 y1 x2 y2] [[x1 y1] [x2 y1] [x2 y2] [x1 y2]])

(deftest reads-a-vector-tile
  (let [data   (tile (layer "water" [[3 "lake" (rectangle 0 0 1024 2048)]])
                     (layer "poi" [[2 "shop" [[0 0] [1 1]]]])
                     (layer "transportation" [[2 "path" [[100 200] [90 4000]]] [2 "rail" [[-50 300] [5000 300]]]]))
        wanted #{"water" "transportation"}
        read   (ground-tiles/layers data wanted)]
    (is (= {"water"          {:extent 4096
                              :features [{:type 3 :tags {"class" "lake"} :shape [(rectangle 0 0 1024 2048)]}]}
            "transportation" {:extent 4096 :features [{:type 2 :tags {"class" "path"} :shape [[[100 200] [90 4000]]]}
                                                      {:type 2 :tags {"class" "rail"}
                                                       :shape [[[-50 300] [5000 300]]]}]}}
           read))
    (testing "zipped, as the server sends it"
      (let [out (ByteArrayOutputStream.)]
        (with-open [z (GZIPOutputStream. out)] (.write z data))
        (is (= read (ground-tiles/layers (.toByteArray out) wanted)))))))

(defn- drawn
  "The ground and flags of 16 by 16 squares, each 256 units wide, as a function of column and row."
  [zones & layers]
  (let [{:keys [ground flags]} (ground-tiles/squares
                                (ground-tiles/layers (apply tile layers)
                                                     #{"landcover" "building" "water" "waterway" "transportation"})
                                16 zones)]
    (fn [x y] [(pathless/grounds (long (nth ground (+ x (* 16 y))))) (nth flags (+ x (* 16 y)))])))

(deftest squares-from-the-map
  (let [at (drawn [[(rectangle 3072 3072 4096 4096)]]
                  (layer "landcover" [[3 "bare_rock" (rectangle 0 0 1024 1024)] [3 "ice" (rectangle 1024 0 2048 1024)]
                                      [3 "scree" (rectangle 512 0 1024 1024)] [3 "grass" (rectangle 2048 0 4096 1024)]])
                  (layer "water" [[3 "lake" (rectangle 0 2048 1024 3072)]])
                  (layer "waterway" [[2 "river" [[0 1664] [4096 1664]]] [2 "stream" [[2176 2048] [2176 4096]]]])
                  (layer "transportation" [[2 "path" [[1664 1024] [1664 4096]]] [2 "rail" [[0 3712] [4096 3712]]]]))]
    (is (= [:rock 0] (at 0 0)))
    (is (= [:glacier 0] (at 5 2)))
    (is (= [:rock 0] (at 3 0)) "rock counts more than the scree below it")
    (is (= [:open 0] (at 10 1)) "meadows are open ground")
    (is (= [:water 0] (at 1 9)))
    (is (= [:water 0] (at 12 6)) "a river")
    (is (= [:water 4] (at 6 6)) "a bridge over it")
    (is (= [:open 1] (at 8 10)) "a stream")
    (is (= [:open 2] (at 1 14)) "a railway")
    (is (= [:open 4] (at 6 14)) "a path across it")
    (is (= [:open 8] (at 13 13)) "a rest zone")
    (is (= [:open 10] (at 13 14)) "and the railway in it")))

(deftest steepness-of-a-plane
  (let [side 32 m 2.0
        plane (fn [east south] (float-array (for [y (range side) x (range side)] (* m (+ (* x east) (* y south))))))
        of    (fn [hs n] (ground-tiles/steepness hs side 0 0 side m n))]
    (doseq [[east south degrees] [[1.0 0.0 45.0] [0.0 (Math/tan (Math/toRadians 30)) 30.0]
                                  [0.6 -0.8 45.0] [0.0 0.0 0.0]]
            :let [{:keys [h steep real]} (of (plane east south) 5)]]
      (is (every? #(< (abs (- degrees %)) 0.01) (concat steep real)) (str degrees "°"))
      (is (= 25 (count h))))
    (testing "the height of a square is the mean of its own"
      (is (< (abs (- (* m 3.5) (first (:h (of (plane 1.0 0.0) 4))))) 1e-4) "columns 0 to 7"))
    (testing "a quarter of a tile"
      (let [{:keys [h]} (ground-tiles/steepness (plane 1.0 0.0) side 16 16 16 m 2)]
        (is (< (abs (- (* m 19.5) (first h))) 1e-4) "columns 16 to 23")))
    (testing "a narrow step doesn't close a square, a broad one does"
      (let [wall (fn [rows] (float-array (for [y (range side) _ (range side)] (* 10.0 (min y rows)))))]
        (is (= 0.0 (double (first (:steep (of (wall 2) 1))))) "3 of 32 rows are steep")
        (is (< 70 (first (:steep (of (wall 24) 1)))) "25 of 32 rows are: atan(10 / 2) is 79°")
        (let [{:keys [steep real]} (of (wall 10) 1)
              wall-angle (Math/toDegrees (Math/atan 5))]
          (is (< (abs (- wall-angle (first real))) 0.01) "11 of 32 rows, a third: more than the steepest fifth")
          (is (< (abs (- wall-angle 6 (first steep))) 0.01) "but not half, so 6° of leeway"))))))

(deftest only-so-many-tiles-in-a-search
  (with-redefs [ground-tiles/block-of (fn [x y & _] {:at [x y]}) ground-tiles/most-blocks 2]
    (let [full  (atom 0)
          block (ground-tiles/blocks -1 false #(swap! full inc))] ; no area has -1 squares, so nothing real is kept
      (is (= [{:at [1 1]} {:at [2 1]} nil] (map block [[1 1] [2 1] [3 1]])))
      (is (= 1 @full) "says so")
      (is (= {:at [1 1]} (block [1 1])) "those it had stay"))))
