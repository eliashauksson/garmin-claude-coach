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
    (is (= whole (after whole :tap :down :tap)) "nor is the size to come back to another one then")
    (is (= folded (after whole :down :down :up)))
    (is (= whole (after whole :down :down :up :up) (after whole :up))))
  (testing "a key gets to every size"
    (is (= [folded whole] [(after whole :next :next) (after whole :next :next :next)]))
    (is (:away? (after whole :next)))))

(deftest a-question-brings-the-panel-back
  (let [away (after folded :tap)
        back? (fn [before change]
                (not (:away? (sheet/brought-back before (merge before change) :off))))]
    (doseq [change [{:need [{:square "E5_N45"}]} {:error "No way"} {:no-peaks? true}
                    {:offer {:for {:points []} :peak {}}}
                    {:section {:marks []}}
                    {:loops {:run 1 :busy? true :shown [{:direction 0}]}} {:loops {:run 1 :busy? false :shown []}}
                    {:naming {:value "A" :error "No"}} {:sending {:id 7}} {:off [7 46]}]]
      (is (back? away change) (pr-str change)))
    (testing "also in the middle of changing a section"
      (let [marking (assoc away :section {:marks [1]})
            marked  (assoc away :section {:marks [1 2]})]
        (is (back? marking {:section {:marks [1 2]}}))
        (is (back? marked {:section {:marks [1 2] :new {:points []}}}))
        (is (back? marked {:section {:marks [1 2] :error "No way"}}))))
    (testing "also another one of the same kind"
      (is (back? (assoc away :need [{:square "E5_N45"}]) {:need [{:square "E10_N45"}]}))
      (is (back? (assoc away :error "No way") {:error "Too long"}))
      (is (back? (assoc away :off [7 46]) {:off [8 46]})))
    (testing "how a download, sending or a link went"
      (let [needed (assoc away :need [{:square "E5_N45"}] :squares [{:square "E5_N45" :percent 40}])
            busy   (assoc away :sending {:id 7 :busy "garmin"})
            linked (assoc away :sharing-panel {} :saved [{:id 7}])]
        (is (back? needed {:squares [{:square "E5_N45" :error "Lost"}]}))
        (is (not (back? needed {:squares [{:square "E5_N45" :percent 50} {:square "E0_N45" :error "Lost"}]})))
        (is (back? busy {:sending {:id 7 :service "garmin" :error "No"}}))
        (is (back? (assoc-in busy [:sending :service] "garmin") {:sending {:id 7 :service "garmin" :error "No"}}))
        (is (back? busy {:sending {:id 7 :service "garmin" :sent {:choose [1 2]}}}))
        (is (not (back? busy {:sending {:id 7 :busy "coros"}})))
        (is (back? linked {:sharing-panel {:error "No"}}))
        (is (back? linked {:saved [{:id 7 :shared_url "https://a"}]}))
        (is (not (back? (dissoc linked :sharing-panel) {:saved [{:id 7 :shared_url "https://a"}]})))))
    (testing "but nothing else does, nor a question the panel was put away with"
      (is (not (back? away {:found {} :finding? true :loops {:run 1 :busy? true :shown []}})))
      (is (not (back? (assoc away :need [1]) {:need [1] :found nil})))
      (is (not (back? (assoc away :section {:marks [1 2] :new {:points [1]}})
                      {:section {:marks [1 2] :new {:points [2]}}}))))
    (is (= folded (sheet/brought-back folded (assoc folded :away? false) :off)))
    (is (:away? (sheet/brought-back (assoc folded :need [1]) (after (assoc folded :need [1]) :tap) :off))
        "putting it away is not undone at once")))

(deftest a-suggested-loop-is-opened
  (let [loops {:run 1 :on 90 :busy? true :shown [{:direction 90}]}]
    (is (= {:tab "draw" :low? true :away? false :fit 4 :loops (assoc loops :picked? true)}
           (sheet/opened {:tab "loop" :low? false :away? false :fit 3 :loops loops})) "the list and the choice stay")
    (testing "what is on the map before a loop is found is no choice"
      (is (= {:loops {:run 1 :busy? true :shown []}} (sheet/chosen {:loops {:run 1 :busy? true :shown []}})))
      (is (= {} (sheet/chosen {}))))))

(deftest a-search-that-can-t-go-on
  (let [s {:loops {:run 1 :on 90 :busy? true :shown [{:direction 90}]}}]
    (is (sheet/searching? s 1))
    (is (not (sheet/searching? s 2)))
    (is (= {:need [1] :again :loops :loops nil} (sheet/search-over s {:need [1] :again :loops})))
    (let [over (sheet/search-over (sheet/chosen s) {:need [1] :again :loops})]
      (is (nil? (:need over)) "a chosen loop isn't taken away")
      (is (= [[{:direction 90}] 90 false] ((juxt :shown :on :busy?) (:loops over))))
      (is (not (sheet/searching? over 1))))))

(deftest a-folded-panel-can-save
  (let [css    (slurp (io/resource "public/css/app.css"))
        hidden (second (re-find #"\.route-panel\.low :is\(([^)]*)\)" css))]
    (is (str/includes? hidden ".route-prefs"))
    (doseq [shown [".route-acts" ".route-send" ".route-share"]]
      (is (not (str/includes? hidden shown)) shown))
    (is (str/includes? css ".route-panel.low.loop > .route-acts > .route-details { display: block;"))
    (testing "the loops found come first, and no rule for them brings back what is put away"
      (is (str/includes? css ".route-panel.loop:not(.naming, .away):has(.route-card) > .route-tab { display: contents; }")))))

(deftest only-the-handle-is-left
  (let [css   (slurp (io/resource "public/css/app.css"))
        phone (second (re-find #"(?s)/\* a phone: the panel is a sheet.*?@media \(max-width: 760px\) \{(.*?)\n\}" css))]
    (is (str/includes? phone ".route-panel.away > :not(.route-grip) { display: none; }"))
    (is (= 1 (count (re-seq #"\.route-panel\.away > " css))) "on a wide screen there is no handle to bring it back")
    (testing "the tab bar leaves only for a name that is in sight"
      (is (str/includes? phone ".shell:has(.route-panel:not(.away) .route-name) nav.side { display: none; }")))))
