(ns coach.route-test
  "The figures of a planned route. Lines are drawn by hand; 1° of a meridian is 111.19 km (6371 km × π / 180)."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [clojure.xml :as xml]
            [coach.route :as route]))

(def ^:private degree 111194.9)

(defn- north
  "A line due north from 46° N, 7° E with a point every `gap` metres at the given heights."
  ([gap heights] (north gap heights 0))
  ([gap heights kind]
   (vec (map-indexed (fn [i h] [7.0 (+ 46.0 (/ (* i gap) degree)) h kind]) heights))))

(defn- near? [expected x tolerance] (< (abs (- expected x)) tolerance))

(deftest ground-from-tags
  ;; from OpenStreetMap's wiki, Key:surface and Key:tracktype: grade1 is paved or as hard, grade2 mostly gravel,
  ;; grade3 half and half, grade4 and 5 mostly soft ground
  (doseq [[ts expected] {"highway=track surface=asphalt"                  [0 false]
                         "highway=residential surface=paving_stones"      [0 false]
                         "highway=track surface=gravel tracktype=grade1"  [1 false]
                         "highway=path surface=fine_gravel"               [1 false]
                         "highway=path surface=compacted"                 [1 false]
                         "highway=path surface=ground"                    [2 false]
                         "highway=track surface=grass"                    [2 false]
                         "highway=path surface=dirt"                      [2 false]
                         "highway=track tracktype=grade1"                 [0 false]
                         "highway=track tracktype=grade2"                 [1 false]
                         "highway=track tracktype=grade3"                 [1 false]
                         "highway=track tracktype=grade4"                 [2 false]
                         "highway=track tracktype=grade5"                 [2 false]
                         "highway=track"                                  [1 true]
                         "highway=path"                                   [2 true]
                         "highway=service"                                [0 true]
                         "highway=footway"                                [0 true]
                         "highway=cycleway"                               [0 true]
                         "highway=unclassified"                           [0 true]
                         "highway=tertiary"                               [0 false]
                         "reversedirection=yes highway=residential"       [0 false]}]
    (is (= expected (route/ground (route/tags ts))) ts))
  (testing "a kind holds all three and gives them back"
    (let [k (route/kind (route/tags "highway=track"))]
      (is (= [1 true false] [(route/ground-of k) (route/assumed? k) (route/main-road? k)])))
    (let [k (route/kind (route/tags "highway=primary surface=asphalt"))]
      (is (= [0 false true] [(route/ground-of k) (route/assumed? k) (route/main-road? k)])))))

(deftest profiles-know-the-same-ground
  ;; the routing engine chooses by the surfaces its profiles name, the page shows what coach.route makes of them
  (doseq [profile ["bike" "foot"]
          :let [text (slurp (io/resource (str "brouter/" profile ".brf")))
                named (fn [what]
                        (-> (re-pattern (str "assign " what "_surface +surface=(\\S+)"))
                            (re-find text) second (str/split #"\|")))]
          [what expected] {"paved" 0 "gravel" 1}
          surface (named what)]
    (is (= [expected false] (route/ground {"highway" "path" "surface" surface})) (str profile " " surface))
    (is (= (set (named what)) @({"paved" #'route/paved "gravel" #'route/gravel} what)) (str profile ", no other one")))
  (testing "without a surface: the same grades and kinds of way"
    (doseq [profile ["bike" "foot"]
            [_ k values ground] (re-seq #"(?m)^    switch (tracktype|highway)=(\S+) (\d)$"
                                        (slurp (io/resource (str "brouter/" profile ".brf"))))
            v (str/split values #"\|")]
      (is (= (parse-long ground) (first (route/ground (assoc {"highway" "track"} k v)))) (str profile " " k "=" v)))))

(def ^:private answer
  "BRouter's answer for four pieces of way, as it writes them: numbers of `messages` as strings, a piece's end in
  millionths of a degree, a message for each change of tags only."
  {"features"
   [{"properties" {"messages" [["Longitude" "Latitude" "Elevation" "Distance" "WayTags"]
                               ["7001000" "46000000" "500" "77" "highway=residential"]
                               ["7003000" "46000000" "510" "154" "highway=track tracktype=grade2"]
                               ["7004000" "46000000" "520" "77" "highway=secondary surface=asphalt"]]}
     "geometry" {"coordinates" [[7.0 46.0 500.0] [7.001 46.0 502.0] [7.002 46.0] [7.003 46.0 510.0]
                                [7.004 46.0 520.0]]}}]})

(deftest a-line-from-the-answer
  (is (= [[7.0 46.0 500.0 0]
          [7.001 46.0 502.0 0]
          [7.002 46.0 502.0 1] ; no height there: the last one stays
          [7.003 46.0 510.0 1]
          [7.004 46.0 520.0 8]]
         (route/line answer))))

(defn- kinds
  "The kinds of way along a line through `xs` (thousandths of a degree), for pieces [where it ends, its tags]."
  [xs pieces]
  (map peek (route/line {"features" [{"properties" {"messages" (into [["Longitude" "Latitude" "WayTags"]]
                                                                     (for [[x tags] pieces]
                                                                       [(str (+ 7000000 (* 1000 x))) "46000000" tags]))}
                                      "geometry" {"coordinates" (for [x xs] [(+ 7.0 (/ x 1000.0)) 46.0 500.0])}}]})))

(deftest a-piece-of-no-length
  (let [paved  "highway=residential"
        gravel "highway=track tracktype=grade2"
        main   "highway=secondary surface=asphalt"]
    (is (= [1 1 1 8] (kinds [0 1 2 3] [[0 paved] [2 gravel] [3 main]])) "at the start")
    (is (= [1 1 8] (kinds [0 1 2] [[0 paved] [0 main] [1 gravel] [2 main]])) "two of them")
    (is (= [0 0 8 8] (kinds [0 1 2 3] [[1 paved] [1 gravel] [3 main]])) "at a point on the way")
    (is (= [1 1 1] (kinds [0 1 0] [[0 paved] [0 gravel]])) "before a round trip on one kind of way")
    (is (= [0 0 0 8 8] (kinds [0 1 0 2 3] [[0 paved] [3 main]])) "a loop back to the start has a length")
    (is (= [0 0 0 1 1 8] (kinds [0 1 0 2 0 3] [[0 paved] [0 gravel] [3 main]])) "two such loops")
    (is (= [1 1 1 8] (kinds [0 1 0 3] [[0 paved] [0 gravel] [3 main]])) "none, then a loop")
    (is (= [0 0 0 0 8] (kinds [0 1 2 1 3] [[1 paved] [1 paved] [3 main]])) "and so has one on the way")))

(deftest distance-and-ground
  (let [line (into (north 1000 [500 500 500] 0)
                   (map (fn [[x y h] k] [x (+ y (/ 3000 degree)) h k]) (north 1000 [500 500]) [5 10]))
        {:keys [distance ground assumed main_roads up down high]} (route/measure "gravel" line)]
    (is (near? 4000 distance 1))
    (is (every? true? (map #(near? %1 %2 25) [2000 1000 1000] ground)) "paved, gravel, natural ground")
    (is (near? 1000 assumed 25) "the piece of kind 5")
    (is (near? 1000 main_roads 25) "the piece of kind 10")
    (is (= [0.0 0.0 500.0] [up down high])))
  (testing "a whole degree of the meridian"
    (is (near? 111190 (peek (route/distances [[7 46 0 0] [7 47 0 0]])) 10))))

(deftest a-way-of-no-length
  (is (= [0.0 0.0 0.0] ((juxt :distance :up :seconds) (route/measure "road" [[7.0 46.0 500 0] [7.0 46.0 500 0]])))))

(deftest climbing
  (testing "up 100 m, down 60 m"
    (let [hill (north 100 (concat (repeat 3 500) (range 500 600 10) (repeat 3 600) (range 600 540 -10) (repeat 3 540)))
          {:keys [up down high]} (route/measure "hike" hill)]
      (is (near? 100 up 8))
      (is (near? 60 down 8))
      (is (near? 600 high 8))))
  (testing "a flat way whose heights wobble by 3 m climbs nothing"
    (is (= [0.0 0.0] (route/climbing (take 500 (cycle [500 503 501 498])))))
    (is (zero? (:up (route/measure "road" (north 20 (take 500 (cycle [500 503 501 498]))))))))
  (testing "a rise in small steps counts in full"
    (is (near? 100 (first (route/climbing (range 500 601 2))) 5))))

(deftest time-of-the-model
  (testing "on the flat it is the sport's speed: 27 km in an hour on a road, 4.8 km on foot"
    (is (near? 3600 (:seconds (route/measure "road" (north 1000 (repeat 28 500)))) 1))
    (is (near? 3600 (:seconds (route/measure "hike" (north 100 (repeat 49 500)))) 1)))
  (testing "steeper is slower uphill, for every sport, and rough ground is slower on a bike"
    (doseq [sport (keys route/sports)]
      (is (apply > (map #(route/speed sport % 0) [0 0.03 0.08 0.15])) sport))
    (is (apply > (map #(route/speed "gravel" 0 %) [0 1 2])))))

(deftest the-athletes-own-factor
  (testing "four activities change nothing, five do: the middle one's ratio"
    (is (= {:activities 4 :factor 1.0} (route/own-factor [[80 100] [90 100] [120 100] [80 100]])))
    (is (= {:activities 5 :factor 0.9} (route/own-factor [[80 100] [200 100] [90 100] [120 100] [80 100]]))))
  (testing "an even number: between the two in the middle; those without a time are left out"
    (is (near? 1.05 (:factor (route/own-factor [[80 100] [90 100] [100 100] [110 100] [120 100] [130 100] [nil 100]
                                                [100 0]]))
               1e-9))))

;; a square of 1 km sides with a spur of 200 m at its first corner
(def ^:private a [7.0 46.0 500 0])
(def ^:private b [7.0 46.009 500 0])
(def ^:private spur-1 [7.0 46.0099 500 0])
(def ^:private spur-2 [7.0 46.0108 500 0])
(def ^:private c [7.013 46.009 500 0])
(def ^:private d [7.013 46.0 500 0])
(def ^:private with-spur [a b spur-1 spur-2 spur-1 b c d a])

(deftest dead-ends
  (is (= [a b c d a] (route/cut-spurs with-spur)) "the 200 m there and back are gone")
  (is (= [a b c d a] (route/cut-spurs [a b c d a])) "a loop without one stays as it is")
  (is (near? 200 (route/twice with-spur) 1) "0.0018° = 200 m gone over a second time")
  (is (zero? (route/twice [a b c d a]))))

(deftest which-loops-are-shown
  (testing "15 % off the length and 15 % twice are the limits"
    (is (route/fits? 10000 11400 1000))
    (is (not (route/fits? 10000 11600 1000)))
    (is (not (route/fits? 10000 8400 1000)))
    (is (route/fits? 10000 10000 1450))
    (is (not (route/fits? 10000 10000 1550))))
  (testing "at most three, the best first, no two alike"
    (let [way  (fn [i] (vec (for [j (range 10)] [(+ i (/ j 100.0)) 46.0 0 0])))
          loop (fn [i off] {:line (way i) :off off :twice 0 :distance 1000 :main_roads 0})
          same (assoc (loop 1 0.02) :line (assoc (way 1) 9 [9.0 46.0 0 0]))
          four [(loop 0 0.1) (loop 1 0.01) same (loop 2 0.05) (loop 3 0.12)]]
      (is (= [0.01 0.05 0.1] (map :off (route/pick-loops four "any" 0))))
      (testing "the most new ways, or the most summits, first"
        (is (= [0.12 0.05 0.01]
               (map :off (route/pick-loops (map #(assoc %1 :new %2) four [0.1 0.3 0.2 0.5 0.9]) "new" 0))))
        (is (= [0.05 0.1 0.12]
               (map :off (route/pick-loops (map #(assoc %1 :peaks (range %2)) four [2 0 0 3 1]) "peaks" 0))))
      (is (= [{:name "b"}] (route/wanted-peaks [{:name "a" :reached true} {:name "b"}] true)))
      (is (= 2 (count (route/wanted-peaks [{:name "a" :reached true} {:name "b"}] nil)))))
      (testing "the most climbing first where climbs are sought, the least where they are avoided"
        (let [hilly (map #(assoc %1 :up %2) four [10 20 0 40 5])]
          (is (= [0.05 0.01 0.1] (map :off (route/pick-loops hilly "any" 2))))
          (is (= [0.02 0.12 0.1] (map :off (route/pick-loops hilly "any" 1))) "of the two alike the flat one"))))))

(deftest a-circle-through-the-start
  (let [start [7.0 46.0]]
    (doseq [direction route/directions
            :let [[p q r s] (route/circle start 1000 direction)]]
      (is (= start p))
      ;; the circle's middle is 1 km ahead, so its far side is 2 km away and the other two √2 km
      (is (near? 2000 (route/metres p r) 5) direction)
      (is (near? 1414 (route/metres p q) 5) direction)
      (is (near? 1414 (route/metres p s) 5) direction))
    (is (> (second (nth (route/circle start 1000 0) 2)) 46.01) "0 leads north")
    (is (> (first (nth (route/circle start 1000 90) 2)) 7.01) "90 leads east")))

(deftest where-the-points-are-on-the-line
  (is (= [0 2 6] (route/via-indices with-spur [[7.0 46.0] [7.0001 46.0099] [7.013 46.0091]])))
  (is (= [0 6 8] (route/via-indices with-spur [[7.0 46.0] [7.013 46.009] [7.0 46.0]]))
      "the end of a round trip isn't its start")
  (is (= [0 1] (route/via-indices [a b c [7.0 46.009003 500 0] a] [[7.0 46.0] [7.0 46.009004]]))
      "passed twice, equally near to a metre: the first time"))

(deftest squares-of-the-road-data
  ;; the names of BRouter's files: the south-west corner of 5° by 5°
  (is (= "E5_N45" (route/square [7.4993 46.889])))
  (is (= "W5_S5" (route/square [-0.1 -0.1])))
  (is (= "E0_N0" (route/square [0 0])))
  (is (= "W180_N60" (route/square [-179.9 64.9])))
  (is (= ["E5_N45"] (route/squares [[7.0 46.0] [7.5 46.5]])))
  (is (= ["E5_N45" "E10_N45"] (route/squares [[9.9 46.0] [10.1 46.0]])))
  (is (= ["E0_N45" "E5_N45" "E10_N45"] (route/squares [[4.9 46.0] [10.1 46.0]])) "also the one only passed through"))

(deftest settings-are-one-number-each
  (let [all (for [s (keys route/sports) p (range 3) c (range 3)]
              [(:profile (route/sports s)) (route/setting s p c)])]
    (is (= 36 (count (set all))))
    (is (= [120 121 122] (map #(route/setting "gravel" 2 %) (range 3))))
    (is (= [1120 120] (map #(route/setting "trail" 2 0 %) [true false])) "alpine paths")))

(deftest kinds-without-a-path
  (doseq [[i ground] (map-indexed vector [:open :glacier :scree :rock]) degrees [0 37 90]
          :let [k (route/off-path-kind ground degrees)]]
    (is (= (+ 16 i (* 32 degrees)) k))
    (is (route/valid-kind? k))
    (is (= [4 false false] [(route/ground-of k) (route/assumed? k) (route/main-road? k)])))
  (is (every? route/valid-kind? (range 16)))
  (is (not-any? route/off-path? (range 16)))
  (is (not-any? route/valid-kind? [-1 20 31 (+ 16 (* 32 91)) 1.5 nil])))

(deftest figures-of-parts-without-a-path
  ;; 0.01° of a meridian is 1111.95 m: a path, glacier at 20°, scree at 41°, open ground at 5°
  (let [line [[7.0 46.0 500 2] [7.0 46.01 500 2] [7.0 46.02 500 (+ 17 (* 32 20))] [7.0 46.03 500 (+ 18 (* 32 41))]
              [7.0 46.04 500 (+ 16 (* 32 5))]]
        {:keys [off_path ground seconds]} (route/measure "hike" line)]
    (is (= {:metres 3336 :glacier 1112 :scree 1112 :rock 0 :steepest 41}
           (update-vals off_path #(Math/round (double %)))))
    (is (every? #(< (abs %) 25) (map - ground [0 0 1112 0 3336])))
    (is (< (abs (- seconds (/ (+ 1112 (/ 3336 0.7)) (/ 4.8 3.6)))) 15) "4.8 km/h on the path, 0.7 of it without")
    (is (nil? (:off_path (route/measure "hike" (subvec line 0 2)))) "a route on paths has no such figures")))

(deftest allowing-what-is-in-the-way
  (let [a route/allowed-at-first with #(route/allowing a %)]
    (is (= [40 45 45] (map #(:slope (with [{:why :steep :needs %}])) [35.1 40.5 45])))
    (is (nil? (with [{:why :steep :needs 45.1}])))
    (is (= [1 2] (map #(:climb (with [{:why "rock" :needs %}])) [50 50.1])) "also as the page reads it")
    (is (nil? (with [{:why :rock :needs 65.1}])))
    (is (= (assoc a :glacier true :zones false) (with [{:why :glacier} {:why :zone}])))
    (is (nil? (with [{:why :glacier} {:why :water}])) "one that nothing opens")
    (is (nil? (with [])))))

(deftest gpx-is-read-back
  (let [name "Belp <\"&'> Längenberg"
        line [[7.499121 46.888919 520.75 0] [7.4 46.0 500 1]]
        doc  (xml/parse (io/input-stream (.getBytes ^String (route/gpx name line) "UTF-8")))
        tags (fn [tag] (filter #(= tag (:tag %)) (xml-seq doc)))]
    (is (= [name name] (map (comp first :content) (tags :name))) "of the file and of the track")
    (is (= [["46.888919" "7.499121"] ["46.000000" "7.400000"]]
           (map (comp (juxt :lat :lon) :attrs) (tags :trkpt))))
    (is (= ["520.8" "500.0"] (map (comp first :content) (tags :ele))))))

(deftest lengths-of-a-round-trip
  (is (= {"road" 300 "gravel" 250 "hike" 80 "trail" 160} (update-vals route/sports #(second (:km %))))
      "chosen by the user's wish for much longer ones than 100, 80, 30 and 40 km")
  (doseq [[sport {[low high start step] :km}] route/sports]
    (is (< low start high) sport)
    (is (= [0 0] (map #(mod (- % low) step) [high start]))
        (str sport ": the slider, which counts from `low`, gets there"))))

(deftest the-way-while-dragging
  (is (= [true true false] (map route/follows-finger? [nil {:distance 100000} {:distance 100001}]))
      "nothing found yet, and the longest there was before the round trips of 300 km"))

(deftest where-loops-are-looked-for
  (is (= [0 45 90 135 180 225 270 315] (route/towards nil)))
  (is (= [0 340 20 320] (take 4 (route/towards 0))) "north and around it, never below 0"))

(deftest pieces-of-a-line
  (is (= [[0 2 :a] [2 3 :b] [3 4 :a]] (route/runs [:a :a :b :a])))
  (let [[a b c d] [[7.0 46.0 500 0] [7.0 46.1 500 8] [7.0 46.2 500 5] [7.0 46.3 500 1]]]
    (is (= [{:ground 0 :assumed false :points [a b]} {:ground 1 :assumed true :points [b c]}
            {:ground 1 :assumed false :points [c d]}]
           (route/pieces [a b c d]))
        "a main road is no piece of its own")
    (is (= [] (route/pieces [a])))))

(deftest height-profile
  ;; 0.1 degrees of a meridian, 11.119 km, up 1112 m: 10 %
  (let [p (route/profile [[7.0 46.0 500 0] [7.0 46.1 1612 2] [7.0 46.2 1612 1]])]
    (is (< 22200 (* (:step p) (dec (count (:h p)))) 22280))
    (is (= [2 1] [(first (:kinds p)) (peek (:kinds p))]))
    (is (= #{1 2} (set (:points p))))
    (is (< 9.9 (route/slope p 100) 10.1))
    (is (< -0.1 (route/slope p 1000) 0.1))
    (is (= 0 (route/slope {:step 0 :h [1 1]} 0)))))

(deftest straight-lines
  (let [a [7.0 46.0] b [7.0 46.01] c [7.01 46.01] d [7.02 46.01]
        hill (fn [places] (mapv (fn [[_ lat]] (+ 1000 (* 10000 (- lat 46.0)))) places))] ; 100 m up from a to b
    (testing "legs of one manner that follow each other stay together"
      (is (= [{:straight false :points [a b c]} {:straight true :points [c d a]}]
             (route/stretches [a b c (conj d true) (conj a true)]))))
    (testing "a point every 25 m: 0.01° of a meridian are 1112 m"
      (let [l (route/dotted [a b])]
        (is (= [a b] [(first l) (peek l)]))
        (is (= 46 (count l)))
        (is (every? #(< 24 % 25) (map route/metres l (rest l))))))
    (is (= (route/dotted [a b]) (route/dotted [a a b b])) "the same point twice")
    (testing "on its own: from point to point over the terrain"
      (let [l (route/with-straight (route/stretches [a (conj b true)]) false hill)
            {:keys [distance up ground]} (route/measure "hike" l)]
        (is (every? #(= 3 (peek %)) l))
        (is (< (abs (- 1111.95 distance)) 1))
        (is (< 90 up 100.1) "smoothing takes a little off both ends")
        (is (= [0 0 0] (map int (take 3 ground))))
        (is (< (abs (- 1111.95 (nth ground 3))) 1))))
    (testing "joined to the roads before and after, which don't reach the athlete's points"
      (let [near-b [7.0 46.0099 500.0 0] near-c [7.0099 46.01 560.0 1]
            l (route/with-straight [{:straight false :points [a b] :line [[7.0 46.0 490.0 0] near-b]}
                                    {:straight true :points [b c]}
                                    {:straight false :points [c d] :line [near-c [7.02 46.01 600.0 1]]}]
                                   false (fn [ps] (vec (repeat (count ps) 1000))))
            between (filter #(= 3 (peek %)) l)]
        (is (= [[7.0 46.0 490.0 0] near-b] (take 2 l)))
        (is (= [7.02 46.01 600.0 1] (peek l)))
        (is (= (count l) (count (distinct (map #(take 2 %) l)))) "no place twice")
        (is (< (abs (- 560 (nth (last between) 2))) 0.01) "the heights meet those of the road")
        (is (apply < 500 (map #(nth % 2) (butlast between))) "no step between the two height models")))
    (testing "a round trip closes, whichever part is the straight one"
      (doseq [parts [[{:straight true :points [a b]}
                      {:straight false :points [b a] :line [(conj b 5 0) [7.0001 46.0 5 0]]}]
                     [{:straight false :points [a b] :line [[7.0001 46.0 5 0] (conj b 5 0)]}
                      {:straight true :points [b a]}]]
              :let [l (route/with-straight parts true hill)]]
        (is (= [7.0001 46.0] (take 2 (first l)) (take 2 (peek l))))))
    (testing "heights"
      (is (= [500.0 510.0 520.0] (route/leveled [nil nil nil] 500.0 520.0)) "none known: a steady rise")
      (is (= [0.0 0.0] (route/leveled [nil nil] nil nil)))
      (is (= [7.0 7.0] (route/leveled [nil nil] nil 7.0)))
      (is (= [10.0 10.0 30.0 30.0] (route/leveled [nil 10 30 nil] nil nil)) "a gap keeps the height before it")
      (is (= [100.0 140.0] (route/leveled [90 130] 100.0 nil)) "one end known: all of it moves"))))

(deftest points-off-the-way
  (let [line [[7.0 46.0 0 0] [7.0 46.01 0 0] [7.0 46.02 0 0]]]
    (is (nil? (route/off-the-way [[7.0 46.002] [7.0 46.02]] line [0 2] 300)) "222 m are near")
    (is (= [221] (filter #(route/off-the-way [[7.0 46.002] [7.0 46.02]] line [0 2] %) [221 223])))
    (let [[i m] (route/off-the-way [[7.0 46.003] [7.0 46.015] [7.0 46.02]] line [0 1 2] 300)]
      (is (= 1 i) "0.005° of a meridian, more than the start's 0.003°")
      (is (< (abs (- 556 m)) 1)))))

(deftest the-leg-a-place-is-on
  ;; three points a - b - c; the line has few corners: a to b in one long piece
  (let [line [[7.0 46.0 0 0] [7.05 46.0 0 0] [7.06 46.0 0 0] [7.1 46.0 0 0]] vias [0 1 3]]
    (is (= 0 (route/leg-at line vias [7.045 46.0001])) "nearer to b, but still before it")
    (is (= 0 (route/leg-at line vias [7.01 46.0])))
    (is (= 1 (route/leg-at line vias [7.055 46.0001])))
    (is (= 1 (route/leg-at line vias [7.099 46.0])) "before the end, not after it")
    (testing "a degree of longitude is shorter than one of latitude: 0.0012° east are 93 m, 0.001° north 111 m"
      (is (= 1 (route/leg-at [[7.01 46.0 0 0] [7.0 46.0 0 0] [7.0 46.01 0 0]] [0 1 2] [7.0012 46.001]))))))
