(ns coach.route-sheet-test
  "The expected sizes are written by hand from the rules in coach.route-sheet's docstrings."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.route-sheet :as sheet]))

(def ^:private whole  {:low? false :away? false})
(def ^:private folded {:low? true :away? false})

(defn- after [s & gestures] (reduce sheet/moved s gestures))

(deftest the-handle
  (testing "a tap puts the panel away, whatever its size, and the next one brings it back as it was"
    (doseq [s [whole folded]]
      (is (:away? (after s :tap)))
      (is (= s (after s :tap :tap)))))
  (testing "a swipe goes one size further"
    (is (= folded (after whole :down)))
    (is (:away? (after whole :down :down)))
    (is (:away? (after whole :down :down :down)) "and no further")
    (is (= folded (after whole :down :down :up)))
    (is (= whole (after whole :down :down :up :up) (after whole :up)))))

(deftest a-question-brings-the-panel-back
  (let [away (after folded :tap)
        back? (fn [before change] (not (:away? (sheet/brought-back before (merge before change)))))]
    (doseq [change [{:need [{:square "E5_N45"}]} {:error "No way"} {:no-peaks? true} {:offer {:peak {}}}
                    {:section {:marks []}} {:loops {:shown [{:direction 0}]}}]]
      (is (back? away change) (pr-str change)))
    (testing "also in the middle of changing a section"
      (let [marking (assoc away :section {:marks [1]})
            marked  (assoc away :section {:marks [1 2]})]
        (is (back? marking {:section {:marks [1 2]}}))
        (is (back? marked {:section {:marks [1 2] :new {:points []}}}))
        (is (back? marked {:section {:marks [1 2] :error "No way"}}))))
    (testing "but nothing else does, nor a question the panel was put away with"
      (is (not (back? away {:found {} :finding? true :loops {:busy? true :shown []}})))
      (is (not (back? (assoc away :need [1]) {:need [1] :found nil})))
      (is (not (back? (assoc away :section {:marks [1 2] :new {:points [1]}})
                      {:section {:marks [1 2] :new {:points [2]}}}))))
    (is (= folded (sheet/brought-back folded (assoc folded :away? false))))
    (is (:away? (sheet/brought-back (assoc folded :need [1]) (after (assoc folded :need [1]) :tap)))
        "putting it away is not undone at once")))

(deftest only-the-handle-is-left
  (let [css   (slurp (io/resource "public/css/app.css"))
        phone (second (re-find #"(?s)/\* a phone: the panel is a sheet.*?@media \(max-width: 760px\) \{(.*?)\n\}" css))]
    (is (str/includes? phone ".route-panel.away > :not(.route-grip) { display: none; }"))
    (is (= 1 (count (re-seq #"\.route-panel\.away > " css))) "on a wide screen there is no handle to bring it back")
    (testing "the tab bar leaves only for a name that is in sight"
      (is (str/includes? phone ".shell:has(.route-panel:not(.away) .route-name) nav.side { display: none; }")))))
