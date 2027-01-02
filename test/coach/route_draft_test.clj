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
    (is (:closed (draft/close (with [a b] false) false)))
    (is (not (:closed (draft/close (with [a] false) false)))))
  (testing "the way round"
    (is (= [c b a] (:points (draft/turn-around (with [a b c] false)))))
    (is (= [a c b] (:points (draft/turn-around (with [a b c] true)))) "a round trip keeps its start"))
  (is (= [b c a] (:points (draft/start-at (with [a b c] true) 1))))
  (is (= [a b c] (:points (draft/start-at (with [a b c] false) 1))) "only a round trip can start elsewhere")
  (is (= [a b a] (draft/stops (with [a b] true))))
  (is (= [a b] (draft/stops (with [a b] false))))
  (is (= [a] (draft/stops (with [a] true)))))

(defn- s "Reached in a straight line." [p] (conj p true))

(deftest straight-legs
  (let [t [a (s b) c (s d)]] ; a = b - c = d, as = is straight
    (testing "a leg stays what it is when its points change"
      (is (= [a (s d) c (s d)] (:points (draft/move-point (with t false) 1 d))))
      (is (= [a (s d) (s b) c (s d)] (:points (draft/insert-point (with t false) 0 d))) "both halves of a straight one")
      (is (= [a (s b) d c (s d)] (:points (draft/insert-point (with t false) 1 d))) "both halves of one along paths"))
    (testing "the start of a way that isn't closed is reached by nothing"
      (is (= [b c (s d)] (:points (draft/remove-point (with t false) 0)))))
    (testing "back to the start"
      (is (= [(s a) (s b) c (s d)] (:points (draft/close (with t false) true))))
      (is (= t (:points (draft/close (with t false) false))))
      (is (= [(s a) b (s c)] (:points (draft/insert-point (with [(s a) b] true) 1 c)))))
    (testing "turned around, the same pieces are straight"
      (is (= [d (s c) b (s a)] (:points (draft/turn-around (with t false)))))
      ;; a = b - c - a turned: a - c - b = a
      (is (= [(s a) c b] (:points (draft/turn-around (with [a (s b) c] true)))))
      (is (= [a c (s b)] (:points (draft/turn-around (with [a b (s c)] true)))))
      (doseq [d [(with t false) (with [(s a) (s b) c d] true)]]
        (is (= d (draft/turn-around (draft/turn-around d))))))
    (is (= [c (s a) b] (:points (draft/start-at (with [(s a) b c] true) 2))) "another start of a round trip")
    (is (= [a (s b)] (:points (draft/straighten (with [a b] false) 1 true))))
    (is (= [a b] (:points (draft/straighten (with [a (s b)] false) 1 false))))
    (is (= [(s a) b (s a)] (draft/stops (with [(s a) b] true))) "the way back ends as the start is reached")))

(deftest legs-that-are-new
  (is (= [2] (draft/new-legs (with [a b c] false) (with [a b] false))))
  (is (= [1 2] (draft/new-legs (with [a d c] false) (with [a b c] false))) "a moved point has two")
  (is (= [0] (draft/new-legs (with [a b] true) (with [a b] false))) "the way back")
  (is (= [1] (draft/new-legs (with [a b (s c)] false) nil)) "without straight ones")
  (is (= [] (draft/new-legs (with [a] false) nil)))
  (is (= [] (draft/new-legs (with [a b] false) (with [a b] false)))))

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

(deftest saved-id-test
  (let [d     {:name "Hill" :sport "hike" :pref 1 :climbs 0 :closed false :points [a b]}
        as    (assoc d :as [7 (draft/question d)])
        way   (fn [distance up] {:figures {:distance distance :up up :seconds 60}})
        saved [(assoc (way 900 10) :id 6) (assoc (way 1500.2 40) :id 7)]]
    (is (= 7 (draft/saved-id as (way 1500 40.4) saved)) "the same to the metre")
    (is (= 7 (draft/saved-id (assoc as :name "Other") (way 1500 40) saved)) "the name isn't the way")
    (is (nil? (draft/saved-id as (way 1480 40) saved)) "looked for again on newer roads: another way")
    (is (nil? (draft/saved-id as (way 1500 55) saved)))
    (is (nil? (draft/saved-id as nil saved)) "the way isn't known yet")
    (is (nil? (draft/saved-id (draft/add-point as c) (way 1500 40) saved)) "drawn on since")
    (is (nil? (draft/saved-id d (way 1500 40) saved)) "never saved")
    (is (nil? (draft/saved-id as (way 1500 40) [(first saved)])) "deleted")))

(deftest device-for-test
  (let [services {:garmin {:device {:id 11 :name "Watch"}}}]
    (is (= [11 22 0 nil nil]
           [(draft/device-for "garmin" nil services) (draft/device-for "garmin" 22 services)
            (draft/device-for "garmin" 0 services) (draft/device-for "garmin" nil {})
            (draft/device-for "coros" nil services)]))))

(deftest preferring-new-ways
  (let [d (with [a b] false)]
    (is (not= (draft/question d) (draft/question (assoc d :explore true))) "another way, so it is looked for again")
    (is (= (draft/question d) (draft/question (dissoc d :explore))) "a draft an older version kept")))

(deftest parts-without-a-path
  (let [d       (assoc (with [a b] false) :sport "hike")
        allowed {:slope 35 :climb 0}
        q       (fn [more] (draft/question (merge d more)))]
    (is (= (q {}) (q {:pathless false})) "none wanted: the way stays as it is")
    (is (= allowed (:pathless (q {:pathless allowed}))))
    (is (= (q {:sport "road"}) (q {:sport "road" :pathless allowed})) "not by bike")
    (testing "each setting can be undone"
      (let [h (-> {:now d :past [] :future []}
                  (draft/change assoc :pathless allowed)
                  (draft/change assoc-in [:pathless :slope] 40))]
        (is (= 40 (:slope (:pathless (:now h)))))
        (is (= 35 (:slope (:pathless (:now (draft/undo h))))))
        (is (nil? (:pathless (:now (draft/undo (draft/undo h))))))))
    (is (not (contains? (draft/clear (assoc d :pathless allowed)) :pathless)) "a new route is asked about again")))

(deftest drafts-of-older-versions
  (let [old (-> (with [a b] false) (dissoc :climbs :explore) (assoc :flat true))]
    (is (= [1 false nil] ((juxt :climbs :explore :flat) (draft/renewed old))) "climbs stay avoided")
    (is (= 0 (:climbs (draft/renewed (assoc old :flat false)))))
    (is (= 2 (:climbs (draft/renewed (assoc (with [a b] false) :climbs 2)))) "a new one stays as it is")
    (testing "it still knows as which route it was saved"
      (let [way {:figures {:distance 1500 :up 40}}
            kept (assoc old :as [7 (select-keys old [:sport :pref :flat :closed :points])])]
        (is (= 7 (draft/saved-id (draft/renewed kept) way [(assoc way :id 7)])))))))

(deftest the-place-added
  (is (= [3 3] (draft/added [[1 1] [2 2]] [[1 1] [3 3] [2 2]])))
  (is (= [3 3] (draft/added [[1 1] [2 2 true]] [[1 1] [2 2] [3 3]])) "a straight line that became a path adds nothing")
  (is (nil? (draft/added [[1 1]] [[1 1]]))))

(deftest a-saved-route-changed-since
  (let [way    {:figures {:distance 1500 :up 40}}
        opened (draft/as-saved (with [a b] false) {:id 7})
        other  (draft/as-saved (with [a b] false) {:id 7 :changed_at "2027-01-01T10:00:00Z"})
        saved  [(assoc way :id 7 :changed_at "2027-01-01T10:00:00Z")]]
    (is (= 7 (draft/saved-id opened way [(assoc way :id 7)])))
    (is (nil? (draft/saved-id opened way saved)) "the way before the update isn't the saved one, however alike")
    (is (= 7 (draft/saved-id other way saved)))
    (is (= 7 (:id (draft/origin opened saved))) "it can be put back, though")
    (is (not= (draft/question opened) (draft/question other)))
    (is (nil? (:edit (draft/clear other))))))

(deftest saved-while-drawn-on
  (let [d      (assoc (with [a b] false) :as [3 {} nil] :edit "x")
        route  {:id 7 :name "Hill" :changed_at nil}
        way    {:figures {:distance 1500 :up 40}}
        saved  [(assoc way :id 3) (assoc way :id 7)]
        moved  (draft/add-point d c)
        opened (draft/as-saved (with [a c] false) {:id 3})]
    (is (= [7 "Hill"] ((juxt #(draft/saved-id % way saved) :name) (draft/once-saved d d route))))
    (is (= [nil 7] ((juxt #(draft/saved-id % way saved) #(:id (draft/origin % saved)))
                    (draft/once-saved moved d route)))
        "drawn on meanwhile: it comes from the new one, so an update can't overwrite the old one")
    (is (= (:points moved) (:points (draft/once-saved moved d route))))
    (is (= opened (draft/once-saved opened d route)) "another one opened meanwhile")))

(deftest a-name-for-a-way
  (let [d (with [a b] false)]
    (is (= ["new" "old"] (map #(:edit (draft/named % "new")) [d (assoc d :edit "old")])))))

(deftest changed-after-sending
  (is (= [true false false false]
         (for [[changed sent] [["2027-01-02" "2027-01-01"] ["2027-01-01" "2027-01-02"]
                               [nil "2027-01-01"] ["2027-01-02" nil]]]
           (draft/changed-since? {:changed_at changed} sent)))))

(deftest the-saved-route-it-came-from
  (let [saved [{:id 1} {:id 2}] opened (assoc (with [a b] false) :as [2 {}])]
    (is (= {:id 2} (draft/origin opened saved)))
    (is (= {:id 2} (draft/origin (draft/add-point opened c) saved)) "also when it has been changed")
    (is (nil? (draft/origin opened [{:id 1}])) "but not when it was deleted")
    (is (nil? (draft/origin (draft/clear opened) saved)) "nor for what is drawn on an empty map")
    (is (nil? (draft/origin (with [a b] false) saved)))))
