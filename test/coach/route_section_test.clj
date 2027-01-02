(ns coach.route-section-test
  "On lines along a meridian and a parallel, where a place's distance and the points between two marks can be told by
  hand: 0.01° of latitude are 1,111.95 m."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.route :as route]
            [coach.route-section :as section]))

(def ^:private hundredth 1111.95)
(defn- north "A line north from 46.00° with a point every 0.01°." [n]
  (mapv (fn [i] [7.0 (/ (+ 4600 i) 100.0) (+ 500.0 i) 1]) (range (inc n))))
(defn- lat [i] [7.0 (/ (+ 4600 i) 100.0)])
(defn- near? [a b] (< (abs (- a b)) 1))

(def ^:private there-and-back "A round trip: 0.04° north, back beside it." ; 10 points, the last is the first
  (vec (concat (north 4) (map (fn [i] [7.01 (/ (+ 4600 i) 100.0) 500.0 1]) (range 4 -1 -1)) [[7.0 46.0 500.0 1]])))

(deftest along-the-line
  (is (near? (* 2.5 hundredth) (section/along (north 4) [7.0 46.025])))
  (is (near? (* 2.5 hundredth) (section/along (north 4) [7.003 46.025])) "beside it")
  (is (zero? (section/along (north 4) [7.0 45.9])) "before its start")
  (is (near? (* 4 hundredth) (section/along (north 4) [7.0 46.9])) "behind its end")
  (testing "a piece gone twice: the first time"
    (is (near? hundredth (section/along (into (north 4) (rest (rseq (north 4)))) (lat 1))))))

(deftest marks-on-the-line
  (let [{:keys [line i j]} (section/place (north 4) (* 3.5 hundredth) hundredth)]
    (is (= [1 4] [i j]) "in either order; the first is a point already, the second a new one")
    (is (= [7.0 46.035 1] (map (line 4) [0 1 3])))
    (is (near? 503.5 (nth (line 4) 2)))
    (is (= (north 4) (into (subvec line 0 4) (subvec line 5))) "the rest is as it was"))
  (testing "both on one piece"
    (let [{:keys [line i j]} (section/place (north 1) (* 0.25 hundredth) (* 0.75 hundredth))]
      (is (= [1 2] [i j]))
      (is (= [46.0 46.0025 46.0075 46.01] (map second line)))))
  (is (nil? (section/place (north 4) hundredth (+ hundredth 2))) "nothing between them"))

(deftest setting-marks
  (is (= [7.0 46.025] (section/place-of (north 4) (* 2.5 hundredth))))
  (is (= [5] (section/marked [] 5)))
  (is (= [5 2] (section/marked [5] 2)))
  (is (= [5 30] (section/marked [5 20] 30)) "a third one moves the nearer one")
  (is (= [7 20] (section/marked [5 20] 7))))

(defn- at [line a b] (section/place line (* a hundredth) (* b hundredth)))

(deftest another-way-between
  (let [open {:closed false :points [(lat 0) (lat 2) (lat 4)]} x [7.02 46.02]]
    (testing "the points between the marks go, the marks and the new ones come"
      (is (= [(lat 0) (lat 1) x (lat 3) (lat 4)] (:points (section/redo open (at (north 4) 1 3) [x] false))))
      (is (= [(lat 0) (lat 1) (lat 3) (lat 4)] (:points (section/redo open (at (north 4) 1 3) [] false)))))
    (testing "a mark on one of the points is that point"
      (is (= [(lat 0) (lat 2) x (lat 4)] (:points (section/redo open (at (north 4) 2 4) [x] false)))))
    (testing "straight lines: to the new points and the second mark as asked, in what is kept as they were"
      (is (= [(lat 0) (lat 1) (conj x true) (conj (lat 3) true) (lat 4)]
             (:points (section/redo open (at (north 4) 1 3) [(conj x true)] true))))
      (is (= [(lat 0) (conj (lat 1) true) x (lat 3) (conj (lat 4) true)]
             (:points (section/redo {:closed false :points [(lat 0) (conj (lat 2) true) (conj (lat 4) true)]}
                                    (at (north 4) 1 3) [x] false)))))
    (testing "a round trip stays one; its second mark can be the start"
      (let [ring {:closed true :points [(lat 0) (lat 4) [7.01 46.0]]}
            whole (peek (route/distances there-and-back))
            to-the-start (fn [straight?]
                           (section/redo ring (section/place there-and-back (* 4 hundredth) whole) [x] straight?))]
        (is (= {:closed true :points [(lat 0) (lat 1) x (lat 3) (lat 4) [7.01 46.0]]}
               (section/redo ring (at there-and-back 1 3) [x] false)))
        (is (= [(lat 0) (lat 4) x] (:points (to-the-start false))))
        (is (= [(conj (lat 0) true) (lat 4) x] (:points (to-the-start true))))))))

(deftest only-one-section
  (let [open {:closed false :points [(lat 0) (lat 2) (lat 4)]}]
    (is (= {:closed false :points [(lat 1) (lat 2) (lat 3)]} (section/keep-only open (at (north 4) 1 3) false)))
    (is (= (subvec (north 4) 1 4) (section/part (at (north 4) 1 3) false)))
    (is (= [(lat 1) (conj (lat 2) true) (conj (lat 3) true)]
           (:points (section/keep-only {:closed false :points [(lat 0) (conj (lat 2) true) (conj (lat 4) true)]}
                                       (at (north 4) 1 3) false)))
        "a straight leg cut in two stays straight, and nothing leads to the start"))
  (testing "a round trip: the section between, or the other side over the start"
    (let [ring {:closed true :points [(lat 0) (lat 4) [7.01 46.0]]} marks (at there-and-back 1 3)]
      (is (= {:closed false :points [(lat 1) (lat 3)]} (section/keep-only ring marks false)))
      (is (= {:closed false :points [(lat 3) (lat 4) [7.01 46.0] (lat 0) (lat 1)]} (section/keep-only ring marks true)))
      (is (= (into (subvec there-and-back 3) [(there-and-back 1)]) (section/part marks true)))
      (testing "from the start on, the other side ends there"
        (let [marks (at there-and-back 0 3)]
          (is (= [(lat 3) (lat 4) [7.01 46.0] (lat 0)] (:points (section/keep-only ring marks true))))
          (is (= (subvec there-and-back 3) (section/part marks true)))
          (is (= [(lat 3) (lat 4) [7.01 46.0] (conj (lat 0) true)]
                 (:points (section/keep-only (update-in ring [:points 0] conj true) marks true)))
              "in a straight line, when the round trip came back so"))))))
