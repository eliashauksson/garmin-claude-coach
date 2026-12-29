(ns coach.layout-test
  "The expected orders are written by hand from the rules in coach.layout's docstrings."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.db :as db]
            [coach.layout :as layout]
            [coach.layout-data :as layout-data]))

(def by-default
  "The menu, More and Today as they were before anything could be arranged (v1.31.0)."
  {:pages {:menu   ["plan" "trends" "map"]
           :more   ["athlete" "peaks" "looking-back" "gear" "year" "animations" "wiki"]
           :hidden []}
   :cards {:shown  ["takeaway" "today" "year" "cycle" "readiness" "sleep" "hrv" "rhr" "bb" "note" "feedback" "gear"
                    "week" "last"]
           :hidden ["race" "form"]}})

(def ^:private letters
  {:pages {:items  [{:id "a" :group :menu} {:id "b" :group :menu} {:id "c" :group :more} {:id "d" :group :more}
                    {:id "e" :group :more}]
           :groups [:menu :more :hidden]}})

(deftest nothing-chosen
  (doseq [part [:pages :cards] nonsense [nil {} [] "x" 7 {:menu "x" :shown 3}]]
    (is (= (part by-default) (layout/arrange part nonsense)) (str part " " (pr-str nonsense)))))

(deftest arranging
  (with-redefs [layout/parts letters]
    (let [arrange #(layout/arrange :pages %)]
      (testing "a complete choice stays as it is"
        (is (= {:menu ["d" "a"] :more ["c"] :hidden ["e" "b"]}
               (arrange {:menu ["d" "a"] :more ["c"] :hidden ["e" "b"]}))))
      (testing "ids that are gone or come again are dropped; the first place counts"
        (is (= {:menu ["b" "a"] :more ["c" "d"] :hidden ["e"]}
               (arrange {:menu ["b" "x" "a" "b"] :more ["c" "a" "d"] :hidden ["e" "c"]}))))
      (testing "a new one goes behind the nearest one before it that is in its default group"
        (is (= ["c" "d" "e"] (:more (arrange {:menu ["a" "b"] :more ["c" "e"] :hidden []}))))
        (is (= ["e" "c" "d"] (:more (arrange {:menu ["a" "b"] :more ["e" "c"] :hidden []}))) "also in another order")
        (is (= ["c" "e"] (:more (arrange {:menu ["d" "a" "b"] :more ["c"] :hidden []}))) "d has moved, so behind c"))
      (testing "and in front when there is none"
        (is (= ["c" "e"] (:more (arrange {:menu ["a" "b" "d"] :more ["e"] :hidden []})))))
      (testing "two new ones keep their order"
        (is (= {:menu ["a" "b"] :more ["c" "d" "e"] :hidden []} (arrange {:menu ["a" "b"] :more ["c"]})))))))

(deftest each-item-once
  (let [r (java.util.Random. 36)]
    (doseq [part [:pages :cards]
            :let [{:keys [items groups]} (layout/parts part) ids (map :id items)]
            _ (range 300)
            :let [pool     (vec (cons "gone" ids))
                  some-ids #(vec (repeatedly (.nextInt r 9) (fn [] (nth pool (.nextInt r (count pool))))))
                  choice   (into {} (for [g groups :when (.nextBoolean r)] [g (some-ids)]))
                  out      (layout/arrange part choice)]]
      (is (= (sort ids) (sort (mapcat out groups))) (pr-str choice))
      (is (= out (layout/arrange part out)) "arranging again changes nothing"))))

(deftest moving
  (is (= ["c" "b" "a"] (layout/swap ["a" "b" "c"] "a" "c")))
  (is (= {:menu ["a"] :more ["c" "b"] :hidden []} (layout/put {:menu ["a" "b"] :more ["c"] :hidden []} "b" :more)))
  (is (= {:menu ["a" "b"] :more []} (layout/put {:menu ["a" "b"] :more []} "a" :menu))
      "already there: keeps its place"))

(deftest the-lists-are-drawn
  (let [source #(slurp (io/file "src/cljs/coach" %))
        app    (source "app.cljs") icons (source "ui.cljs")]
    (testing "every page has a route"
      (doseq [{:keys [id href]} layout/pages]
        (is (= (str "#/" id) href))
        (is (some #(and (str/includes? % (str "\"" id "\" ")) (str/includes? % (str " :" id))
                        (str/includes? % "{:page"))
                  (str/split-lines app)) id)
        (is (some #(str/starts-with? (str/triml %) (str ":" id " ")) (str/split-lines app)) id)))
    (testing "every icon exists"
      (doseq [{:keys [icon id]} (concat layout/pages layout/cards)]
        (is (some #(str/includes? % (str icon " ")) (str/split-lines icons)) id)))
    (testing "Today draws every card"
      (doseq [{:keys [id]} layout/cards]
        (is (some #(str/includes? % (str "\"" id "\"")) (str/split-lines (source "views/today.cljs"))) id)))))

(deftest saving
  (let [dir   (.toFile (java.nio.file.Files/createTempDirectory
                        "coach-layout" (make-array java.nio.file.attribute.FileAttribute 0)))
        ds    #(doto (db/datasource (str (io/file dir %))) db/migrate!)
        one   (ds "one.db") other (ds "other.db")
        mine  (-> (:pages by-default) (layout/put "peaks" :menu) (layout/put "wiki" :hidden))]
    (is (= by-default (layout-data/current one)))
    (is (= (assoc by-default :pages mine) (layout-data/save! one :pages mine) (layout-data/current one)))
    (is (= by-default (layout-data/current other)) "each athlete has their own")
    (testing "what can't be is refused, and the saved choice stays"
      (doseq [[part choice] [[:pages {:menu ["nothing"]}] [:pages {:shown ["plan"]}] [:pages {:menu "plan"}]
                             [:pages ["plan"]] [:cards {:shown ["peaks"]}] [:other {}] [nil nil]]]
        (is (thrown? clojure.lang.ExceptionInfo (layout-data/save! one part choice)) (pr-str part choice)))
      (is (= mine (:pages (layout-data/current one)))))
    (testing "the default isn't kept, so a later one applies"
      (is (= by-default (layout-data/save! one :pages nil)))
      (is (= {} (db/state-json one :layout)))
      (layout-data/save! one :cards (:cards by-default))
      (is (= {} (db/state-json one :layout))))
    (testing "a broken value counts as none"
      (db/set-state! one :layout "{\"pages\": 5")
      (is (= by-default (layout-data/current one)))
      (db/set-state! one :layout "[1]")
      (is (= by-default (layout-data/current one))))))
