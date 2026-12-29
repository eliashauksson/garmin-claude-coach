(ns coach.route-draft-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.route-draft :as draft]))

(def ^:private a [7.0 46.0])
(def ^:private b [7.1 46.0])
(def ^:private c [7.2 46.0])
(def ^:private d [7.3 46.0])

(defn- with [points closed] (assoc draft/empty-draft :points points :closed closed))

(deftest edits
  (is (= [a b c] (:points (reduce draft/add-point draft/empty-draft [a b c]))))
  (is (= [a d b c] (:points (draft/insert-point (with [a b c] false) 0 d))) "into the first leg")
  (is (= [a b c d] (:points (draft/insert-point (with [a b c] true) 2 d))) "into the way back to the start")
  (is (= [a d c] (:points (draft/move-point (with [a b c] false) 1 d))))
  (is (= [a c] (:points (draft/remove-point (with [a b c] false) 1))))
  (testing "a round trip needs two points"
    (is (:closed (draft/remove-point (with [a b c] true) 1)))
    (is (not (:closed (draft/remove-point (with [a b] true) 1))))
    (is (:closed (draft/close (with [a b] false))))
    (is (not (:closed (draft/close (with [a] false))))))
  (testing "the way round"
    (is (= [c b a] (:points (draft/turn-around (with [a b c] false)))))
    (is (= [a c b] (:points (draft/turn-around (with [a b c] true)))) "a round trip keeps its start"))
  (is (= [b c a] (:points (draft/start-at (with [a b c] true) 1))))
  (is (= [a b c] (:points (draft/start-at (with [a b c] false) 1))) "only a round trip can start elsewhere")
  (is (= [a b a] (draft/stops (with [a b] true))))
  (is (= [a b] (draft/stops (with [a b] false))))
  (is (= [a] (draft/stops (with [a] true)))))

(deftest undo-and-redo
  (let [h (-> draft/fresh (draft/change draft/add-point a) (draft/change draft/add-point b))]
    (is (= [a] (:points (:now (draft/undo h)))))
    (is (= h (draft/redo (draft/undo h))))
    (is (= draft/empty-draft (:now (draft/undo (draft/undo h)))))
    (is (= draft/fresh (draft/undo draft/fresh)) "nothing to undo")
    (is (= h (draft/redo h)) "nothing to redo")
    (testing "a new change ends the redo"
      (is (empty? (:future (draft/change (draft/undo h) draft/add-point c)))))
    (testing "what changes nothing isn't a step"
      (is (= h (draft/change h assoc :pref 1))))
    (testing "50 points are the most"
      (let [full (nth (iterate #(draft/change % draft/add-point [(rand) 46.0]) draft/fresh) 50)]
        (is (= 50 (count (:points (:now full)))))
        (is (= full (draft/change full draft/add-point a)))))))
