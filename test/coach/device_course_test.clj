(ns coach.device-course-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.device-course :as course]))

(def ^:private deg "One degree of a meridian in metres, by hand: 6371 km x pi / 180." 111195.0)
(defn- north [m] (+ 46.9 (/ m deg)))
(defn- east [m] (+ 7.5 (/ m (* deg (Math/cos (Math/toRadians 46.9))))))
(defn- at [x y h] [(east x) (north y) h 1])

(deftest thin-test
  (testing "a bend of 2 m goes, one of 5 m stays"
    (is (= 2 (count (course/thin [(at 0 0 500) (at 2 100 500) (at 0 200 500)]))))
    (is (= 3 (count (course/thin [(at 0 0 500) (at 5 100 500) (at 0 200 500)])))))
  (testing "on a straight road the heights decide: half way 505 m is what 500 and 510 give, 508 isn't"
    (is (= 2 (count (course/thin [(at 0 0 500) (at 0 100 505) (at 0 200 510)]))))
    (is (= 3 (count (course/thin [(at 0 0 500) (at 0 100 508) (at 0 200 510)])))))
  (testing "the highest and the lowest point stay, however small the hill"
    (is (= [500 501 499.5 500]
           (map #(nth % 2) (course/thin (mapv #(at 0 %1 %2) [0 100 200 300 400] [500 501 500.2 499.5 500]))))))
  (testing "a round trip, which ends where it starts"
    (is (= 5 (count (course/thin [(at 0 0 500) (at 0 100 500) (at 100 100 500) (at 100 0 500) (at 0 0 500)])))))
  (testing "there and back on a straight, flat road stays: 0, 1000, back to 500, on to 1500 m"
    (let [line (mapv #(at 0 % 500) [0 1000 500 1500])]
      (is (= line (course/thin line)))
      (is (= 2500 (Math/round (double (:distanceMeter (course/garmin-course {:name "x" :sport "road" :line line})))))))
    (is (= [0 1000 500 1500]
           (map (fn [[_ lat]] (Math/round (* deg (- lat 46.9))))
                (course/thin (mapv #(at 0 % 500)
                                   (concat (range 0 1000 10) (range 1000 500 -10) (range 500 1501 10)))))))
    (is (= 2 (count (course/thin (mapv #(at 0 % 500) [0 1000 998 1500]))))
        "2 m back is noise"))
  (testing "ten thousand points in a row"
    (is (= 2 (count (course/thin (mapv #(at 0 % 500) (range 10000))))))))

(deftest garmin-course-test
  (let [c (course/garmin-course {:name "Round the hill" :sport "gravel" :figures {:up 40.0 :down 25.0 :distance 9}
                                 :line [(at 0 0 500) (at 0 1000 540) (at 0 2000 515)]})]
    (is (= ["Round the hill" 143 2] ((juxt :courseName :activityTypePk :rulePK) c)) "gravel cycling, private")
    (is (= [40.0 25.0] ((juxt :elevationGainMeter :elevationLossMeter) c)))
    (is (= [500 540 515] (map :elevation (:geoPoints c))) "the heights are what Garmin's own import loses")
    (is (= [0 1000 2000] (map #(Math/round (double (:distance %))) (:geoPoints c))))
    (is (= 2000 (Math/round (double (:distanceMeter c)))))
    (is (< (Math/abs (- (north 1000) (get-in c [:boundingBox :center :latitude]))) 1e-9))
    (is (= [46.9 (north 2000)] (map #(get-in c [:boundingBox % :latitude]) [:lowerLeft :upperRight]))))
  (testing "Garmin's types: road cycling, gravel cycling, hiking, trail running (garmin-mcp's own list)"
    (is (= {"road" 10 "gravel" 143 "hike" 3 "trail" 6} course/garmin-types))))

(deftest coros-file-test
  (let [f (course/coros-file {:name "A/B: <hill> & back" :sport "trail" :line [(at 0 0 500) (at 0 1000 540)]})]
    (is (= 2 (f "routeType")) "on foot")
    (is (= "A-B- -hill- & back.gpx" (f "fileName")))
    (is (= "A/B: <hill> & back" (f "routeName")))
    (is (str/includes? (f "fileContent") "<name>A/B: &lt;hill&gt; &amp; back</name>"))
    (is (= 2 (count (re-seq #"<trkpt " (f "fileContent"))))))
  (is (= 1 ((course/coros-file {:name "x" :sport "road" :line [(at 0 0 1) (at 0 9 1)]}) "routeType")) "cycling")
  (is (= 95 (count ((course/coros-file {:name (apply str (repeat 100 "n")) :sport "hike" :line [(at 0 0 1) (at 0 9 1)]})
                    "routeName")))))

(deftest coros-refusal-test
  (is (= :known (course/coros-refusal "This file was already imported.")))
  (is (= :known (course/coros-refusal "The same file is still being processed.")))
  (is (nil? (course/coros-refusal "Accepted. The file is being processed and appears in a few minutes.")))
  (is (nil? (course/coros-refusal {"failed" 0 "duplicate" false "error" nil "accepted" 1})))
  (is (= [:unsure :unsure :refused :refused]
         (map course/coros-refusal [nil {} {:success false} "{\"accepted\": false}"])))
  (is (= [:refused :refused]
         (map course/coros-refusal ["The file was not accepted." {:error "File too large"}])))
  (is (= :refused (course/coros-refusal {:message "Upload failed: invalid file"})))
  (is (nil? (course/coros-refusal "The route file was accepted and will appear in the COROS app within a few minutes."))))
