(ns coach.map-names-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.db :as db]
            [coach.map-names :as map-names]
            [coach.peaks :as peaks]))

(defn- temp-shared! []
  (let [f (java.io.File/createTempFile "coach-map-names" ".db")]
    (.deleteOnExit f)
    (peaks/use-shared! (doto (db/datasource (str f)) db/migrate-peaks!))))

(def ^:private answer
  [{:type "node" :id 1 :lat 46.10 :lon 8.10 :tags
    {:name "Falkenpass" :mountain_pass "yes" :place "locality" :ele "2,100"}}
   {:type "node" :id 2 :lat 46.11 :lon 8.11 :tags {:name "Joch" :natural "saddle"}}
   {:type "node" :id 3 :lat 46.12 :lon 8.12 :tags {:name "Horn" :natural "peak" :ele "2500 m"}}
   {:type "way" :id 4 :center {:lat 46.13 :lon 8.13} :tags {:name "Hütte" :tourism "alpine_hut"}}
   {:type "node" :id 5 :lat 46.14 :lon 8.14 :tags {:name "Blick" :tourism "viewpoint"}}
   {:type "node" :id 6 :lat 46.15 :lon 8.15 :tags {:name "Aldorf" :place "village"}}
   {:type "way" :id 7 :tags {:name "Nowhere" :tourism "alpine_hut"}}])

(deftest what-the-map-says
  (is (= [["pass" "Falkenpass" 2100.0] ["pass" "Joch" nil] ["peak" "Horn" 2500.0] ["hut" "Hütte" nil]
          ["view" "Blick" nil] ["village" "Aldorf" nil]]
         (map (juxt :kind :name :ele) (keep map-names/element->place answer)))))

(deftest a-tile-is-asked-for-once-and-only-as-a-whole
  (temp-shared!)
  (let [boxes (atom [])]
    (with-redefs [map-names/fetch! (fn [box] (swap! boxes conj box) (if (= [46.0 8.0 46.25 8.25] box) answer []))]
      (is (= #{"Falkenpass" "Joch" "Horn"} (set (map :name (map-names/around [46.1001 46.1002 8.0901 8.0902]))))
          "0.03° around: up to 46.1302 N and 8.1202 E")
      (is (= [[46.0 8.0 46.25 8.25]] @boxes) "the tile, not the track")
      (map-names/around [46.1001 46.1002 8.0901 8.0902])
      (is (= 1 (count @boxes)) "it is there now")
      (testing "near the edge the tile beside it too"
        (map-names/around [46.1001 46.1002 8.2401 8.2402])
        (is (= [46.0 8.25 46.25 8.5] (peek @boxes)))
        (is (= 2 (count @boxes))))))
  (testing "a tile that failed is asked for again"
    (temp-shared!)
    (with-redefs [map-names/fetch! (fn [_] (throw (ex-info "busy" {})))]
      (is (thrown? Exception (map-names/around [46.1 46.1 8.1 8.1]))))
    (with-redefs [map-names/fetch! (constantly answer)]
      (is (seq (map-names/around [46.1 46.1 8.1 8.1]))))))

(deftest an-answer-cut-short-is-a-failure
  (with-redefs [peaks/overpass (constantly {:elements answer})]
    (is (= answer (map-names/fetch! [46.0 8.0 46.25 8.25]))))
  (with-redefs [peaks/overpass (constantly {:elements [] :remark "runtime error: Query timed out"})]
    (is (thrown? Exception (map-names/fetch! [46.0 8.0 46.25 8.25])))))

(deftest the-question
  (is (str/includes? (map-names/query [46.0 8.0 46.25 8.25]) "|locality|"))
  (is (str/includes? (map-names/query [46.0 8.0 46.25 8.25]) "[\"mountain_pass\"=\"yes\"](46.0,8.0,46.25,8.25);")))
