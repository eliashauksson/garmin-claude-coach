(ns coach.looking-back-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.context :as context]
            [coach.db :as db]
            [coach.looking-back :as looking-back]
            [coach.map-names :as map-names]
            [coach.repeats :as repeats]
            [coach.sync.sources :as sources]
            [coach.test-tracks :as tracks]
            [coach.year-data :as year-data]
            [next.jdbc :as jdbc]))

(def ^:private today "2026-06-30")
(defn- near? [a b tolerance] (<= (Math/abs (double (- a b))) tolerance))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-looking-back" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- save!
  "Stores an activity of `date` along `road`, with its recording."
  [ds id date road opts & [m]]
  (let [stream (tracks/recording road (merge {:seed id} opts))
        sec    (peek (:t stream))]
    (db/upsert-activities! ds [(merge {:id id :date date :start_time_local (str date " 08:00:00") :sport "running"
                                       :name (str "Run " id) :distance_m (tracks/length road) :duration_s sec
                                       :moving_s sec :elev_gain_m 200 :avg_hr (:hr opts 140) :raw {}} m)])
    (db/save-stream! ds id stream nil)
    (db/upsert-metrics! ds [{:activity_id id}])))

(def ^:private there-and-over tracks/over-the-hill)
(def ^:private from-south tracks/from-the-south)

(defn- hill-runs
  "Four runs over the hill: 1, 3 and 4 the same route, 2 from another road."
  [ds]
  (save! ds 1 "2026-01-10" there-and-over {:speed 3})
  (save! ds 2 "2026-02-10" from-south {:speed 2.5 :noise 3 :hr 130})
  (save! ds 3 "2026-03-10" there-and-over {:speed 4 :noise 3 :hr 150})
  (save! ds 4 "2026-04-10" there-and-over {:speed 3.5 :noise 3 :hr 150})
  (looking-back/update! ds))

(defn- of-kind [kind r] (filter #(= kind (:kind %)) r))

(deftest climbs-and-routes-are-found
  (let [ds (temp-ds)]
    (is (= 4 (hill-runs ds)))
    (let [{:keys [places updating]} (looking-back/places ds)
          [climb & more]  (of-kind "climb" places)
          [route & more2] (of-kind "route" places)]
      (is (false? updating))
      (is (= [nil nil] [more more2]))
      (is (= 4 (:count climb)))
      (is (= 3 (:count route)))
      (is (near? (:distance_m climb) 2000 110))
      (is (near? (:up_m climb) 160 6))
      (is (= [3 "2026-03-10"] ((juxt :activity_id :date) (:best climb))))
      (is (= [4 "2026-04-10"] ((juxt :activity_id :date) (:last climb))))
      (testing "distance ÷ speed"
        (is (near? (get-in climb [:best :sec]) (/ (:distance_m climb) 4) 25))
        (is (near? (get-in route [:best :sec]) (/ 5000 4) 2)))
      (testing "one of them with all its times"
        (let [p (looking-back/place ds (:id climb) today)]
          (is (= [1 2 3 4] (map :activity_id (:efforts p))))
          (is (= [140 130 150 150] (map (comp #(Math/round (double %)) :hr) (:efforts p))))
          (testing "the time halfway up is half the time"
            (doseq [{:keys [along sec]} (:efforts p)]
              (is (= 41 (count along)))
              (is (near? (peek along) sec 0.1))
              (is (near? (along 20) (/ sec 2) 15))))
          (is (nil? (:usual_hr p)) "no resting heart rate, no estimate")
          (db/upsert-wellness! ds [{:date "2026-06-01" :rhr 50 :raw {}}])
          (let [p (looking-back/place ds (:id climb) today)]
            (is (near? (:usual_hr p) 150 0.1))
            (is (near? (:fair (second (:efforts p))) (* 0.8 (:sec (second (:efforts p)))) 1)))))
      (is (nil? (looking-back/place ds 999 today))))))

(deftest looking-twice-changes-nothing-and-a-new-version-looks-again
  (let [ds     (temp-ds)
        tables (fn [] [(db/query ds ["SELECT id, kind, name, hidden, points FROM places ORDER BY id"])
                       (db/query ds ["SELECT * FROM place_efforts ORDER BY place_id, activity_id"])])
        _      (hill-runs ds)
        before (tables)]
    (is (= 0 (looking-back/update! ds)))
    (is (= before (tables)))
    (let [climb (:id (first (of-kind "climb" (:places (looking-back/places ds)))))]
      (looking-back/change-place! ds climb {:name " Home hill "})
      (with-redefs [repeats/version (inc repeats/version)]
        (is (= 4 (looking-back/update! ds)))
        (testing "a named place keeps its name and number"
          (let [[p & more] (of-kind "climb" (:places (looking-back/places ds)))]
            (is (nil? more))
            (is (= [climb "Home hill" 4] ((juxt :id :name :count) p)))))
        (is (= 1 (count (of-kind "route" (:places (looking-back/places ds))))))
        (is (= 0 (looking-back/update! ds)))))))

(deftest a-corrected-sport-is-looked-at-again
  (let [ds    (temp-ds)
        count-of (fn [kind] (:count (first (of-kind kind (:places (looking-back/places ds))))))]
    (hill-runs ds)
    (is (= [4 3] [(count-of "climb") (count-of "route")]))
    (jdbc/execute! ds ["UPDATE activities SET sport = 'e_bike_fitness' WHERE id = 2"])
    (is (= 1 (looking-back/update! ds)))
    (is (= [3 3] [(count-of "climb") (count-of "route")]) "no longer a run up the hill")
    (is (= 0 (looking-back/update! ds)))))

(deftest one-athlete-never-sees-anothers
  (let [anna (temp-ds) ben (temp-ds) seen (atom nil) look! looking-back/look-at!]
    (with-redefs [looking-back/look-at!
                  (fn [& args]
                    (when-not @seen
                      (reset! seen [(looking-back/updating?) (context/with-athlete "ben" looking-back/updating?)
                                    (context/with-athlete "ben" #(looking-back/update! ben))
                                    ;; more came in meanwhile: this one goes round again
                                    (do (save! anna 5 "2026-05-10" there-and-over {:speed 3})
                                        (looking-back/update! anna))]))
                    (apply look! args))]
      (context/with-athlete "anna" #(is (= 5 (hill-runs anna)))))
    (is (= [true false 0 nil] @seen) "hers runs, his is his own, and hers runs only once")
    (is (= 2 (count (:places (context/with-athlete "anna" #(looking-back/places anna))))))
    (is (= [] (:places (context/with-athlete "ben" #(looking-back/places ben)))))))

(deftest a-later-road-trims-the-climb
  ;; the first two came up a longer way, 400 m more at the bottom
  (let [ds       (temp-ds)
        long-way (concat [[600 -300 470]] tracks/hill [[2000 2000 640]])]
    (save! ds 1 "2026-01-10" long-way {:speed 3})
    (save! ds 2 "2026-02-10" long-way {:speed 3 :noise 3})
    (looking-back/update! ds)
    (let [points #(:points (first (db/query ds ["SELECT points FROM places WHERE kind = 'climb'"])))
          before (points)]
      (save! ds 3 "2026-03-10" from-south {:speed 3 :noise 3})
      (looking-back/update! ds)
      (is (< (points) (- before 10)))
      (is (= [3] (map :count (of-kind "climb" (:places (looking-back/places ds))))) "all three count"))))

(defn- up-from
  "The road to a pass at 4 km, 8 % all the way, joined at `m` from a flat side road, and left at `to` for another one."
  [m to]
  (let [h #(+ 500 (* 0.08 %))] [[m -600 (h m)] [m 0 (h m)] [to 0 (h to)] [(+ to 100) 500 (- (h to) 60)]]))

(defn- climbs-after
  "The climbs with their :points and :n times after runs up from these places, one a day; [from to] leaves the road
  before the pass."
  [ds starts]
  (doseq [[i m] (map-indexed vector starts)]
    (save! ds (inc i) (format "2026-01-%02d" (inc i)) (apply up-from (if (vector? m) m [m 4000])) {:speed 3 :noise 2})
    (looking-back/update! ds))
  (db/query ds ["SELECT p.id, p.name, p.hidden, p.points, count(e.activity_id) AS n FROM places p
                 LEFT JOIN place_efforts e ON e.place_id = p.id WHERE p.kind = 'climb' GROUP BY p.id ORDER BY p.id"]))

(deftest one-climb-is-listed-once
  (testing "a longer way up, cut to what others did, is the climb that is known"
    ;; 3.6 km shares 3 km with the third run, and that is nearly the 2.7 km of the first two
    (is (= [4] (map :n (climbs-after (temp-ds) [1300 1300 1000 400])))))
  (testing "a climb of 3.6 km and one of 2.8 km: the last run cuts the longer to 3 km, and one of them goes"
    (let [ds (temp-ds) both (climbs-after ds [400 400 1200 1200])]
      (is (= [2 4] (map :n both)) "two different ones so far")
      (testing "all five went up the shorter one"
        (is (= [[(:id (second both)) 5]] (map (juxt :id :n) (climbs-after ds [400 400 1200 1200 1000])))))))
  (testing "the one the athlete named stays, with all the times"
    (let [ds (temp-ds) [longer shorter] (climbs-after ds [400 400 1200 1200])]
      (looking-back/change-place! ds (:id longer) {:name "Home pass"})
      (is (= [["Home pass" (:points shorter) 5]]
             (map (juxt :name :points :n) (climbs-after ds [400 400 1200 1200 1000]))))))
  (testing "one run that cuts both"
    (is (= [5] (map :n (climbs-after (temp-ds) [1300 1300 400 400 [1000 3900]])))))
  (testing "a hidden copy never takes the climb out of the list"
    (let [ds (temp-ds) [longer shorter] (climbs-after ds [400 400 1200 1200])]
      (looking-back/change-place! ds (:id shorter) {:hidden true})
      (is (= [[(:id longer) 0 (:points shorter) 5]]
             (map (juxt :id :hidden :points :n) (climbs-after ds [400 400 1200 1200 1000])))))
    ;; as version 2 left it: twice the same, and the athlete hid one
    (let [ds (temp-ds) [climb] (climbs-after ds [400 400 400])]
      (jdbc/execute! ds ["INSERT INTO places (kind, family, points, full_points, south, north, west, east, data,
                                              created_at, hidden)
                          SELECT kind, family, points, full_points, south, north, west, east, data, created_at, 1
                          FROM places WHERE kind = 'climb'"])
      (with-redefs [repeats/version (inc repeats/version)]
        (is (= [[0 (:points climb) 3]] (map (juxt :hidden :points :n) (climbs-after ds [400 400 400])))))))
  (testing "a climb hidden on its own stays hidden"
    (let [ds (temp-ds) [climb] (climbs-after ds [400 400 400])]
      (looking-back/change-place! ds (:id climb) {:hidden true})
      (with-redefs [repeats/version (inc repeats/version)]
        (is (= [[(:id climb) 1]] (map (juxt :id :hidden) (climbs-after ds [400 400 400]))))))))

(deftest a-lift-up-a-known-climb-is-no-time-on-it
  (let [ds (temp-ds)]
    (hill-runs ds)
    ;; 160 m up in 200 s
    (save! ds 5 "2026-05-10" from-south {:speed 10})
    (looking-back/update! ds)
    (let [climb (first (of-kind "climb" (:places (looking-back/places ds))))]
      (is (= [4 4] [(:count climb) (:activity_id (:last climb))])))))

(deftest three-times-up-in-one-outing-is-a-climb
  (let [ds (temp-ds) up tracks/hill down (rest (reverse up))]
    (save! ds 1 "2026-01-10" (concat [[500 0 500]] up down (rest up) down (rest up)) {:speed 4 :noise 3})
    (looking-back/update! ds)
    (is (= [["climb" 3]] (map (juxt :kind :count) (:places (looking-back/places ds)))))))

(deftest a-busy-database-is-tried-again
  (let [ds (temp-ds) look! looking-back/look-at!]
    (with-redefs [looking-back/look-at! (fn [ds line-for a]
                                          (case (long (:id a))
                                            1 (throw (java.sql.SQLException. "database is locked"))
                                            2 (throw (ex-info "a broken recording" {}))
                                            (look! ds line-for a)))]
      (hill-runs ds))
    (is (= 1 (looking-back/update! ds)) "the busy one, not the broken one")))

(deftest twice-is-not-yet-a-place
  (let [ds (temp-ds)
        _  (hill-runs ds)
        id (:id (first (of-kind "route" (:places (looking-back/places ds)))))]
    (jdbc/execute! ds ["DELETE FROM place_efforts WHERE place_id = ? AND activity_id = 1" id])
    (is (empty? (of-kind "route" (:places (looking-back/places ds)))) "two times are left")))

(deftest naming-and-hiding
  (let [ds (temp-ds)
        _  (hill-runs ds)
        id (:id (first (of-kind "climb" (:places (looking-back/places ds)))))]
    (looking-back/change-place! ds id {:name "Home hill"})
    (looking-back/change-place! ds id {:hidden true})
    (is (= ["Home hill" true] ((juxt :name :hidden) (looking-back/place ds id today))))
    (is (empty? (of-kind "climb" (:places (looking-back/compared ds 4)))) "hidden on the activity page")
    (looking-back/change-place! ds id {:name "" :hidden false})
    (is (= [nil false] ((juxt :name :hidden) (looking-back/place ds id today))))
    (is (thrown? Exception (looking-back/change-place! ds id {:name (apply str (repeat 81 "x"))})))
    (is (thrown? Exception (looking-back/change-place! ds 999 {:name "x"})))))

(deftest the-map-names-a-place-until-the-athlete-does
  (let [ds    (temp-ds)
        ;; at the bottom and the top of the made-up hill
        spot  (fn [kind name x y] {:kind kind :name name :lat (+ 46.0 (/ y 111194.9))
                                   :lon (+ 8.0 (/ x (* 111194.9 (Math/cos (Math/toRadians 46.0)))))})
        map*  [(spot "village" "Aldorf" 800 0) (spot "pass" "Falkenpass" 2000 1000)]
        climb (fn [] (first (of-kind "climb" (:places (looking-back/places ds)))))]
    (hill-runs ds)
    (is (nil? (:map_name (climb))))
    (testing "without the internet it stays as it is and is tried again"
      (with-redefs [map-names/around (fn [_] (throw (ex-info "busy" {})))]
        (is (thrown? Exception (looking-back/name-places! ds))))
      (is (nil? (:map_name (climb)))))
    (testing "one tile without an answer doesn't hold up the others"
      (let [asked (atom 0)]
        (with-redefs [map-names/around (fn [_] (if (= 1 (swap! asked inc)) (throw (ex-info "busy" {})) map*))]
          (is (thrown? Exception (looking-back/name-places! ds))))
        (is (= 1 (count (keep :map_name (:places (looking-back/places ds))))))
        (jdbc/execute! ds ["UPDATE places SET map_name = NULL, map_version = NULL"])))
    (with-redefs [map-names/around (constantly map*)]
      (is (= 2 (looking-back/name-places! ds)) "the climb and the route")
      (is (= 0 (looking-back/name-places! ds)) "once is enough"))
    (is (= {:form "climb-from" :to "Falkenpass" :from "Aldorf"} (:map_name (climb))))
    (looking-back/change-place! ds (:id (climb)) {:name "Home hill"})
    (is (= ["Home hill" "Falkenpass"] [(:name (climb)) (:to (:map_name (climb)))]))
    (looking-back/change-place! ds (:id (climb)) {:name ""})
    (is (= [nil "Falkenpass"] [(:name (climb)) (:to (:map_name (climb)))]) "back to the map's")
    (testing "two with the same name are told apart"
      (is (false? (:same_name (climb))))
      (jdbc/execute! ds ["INSERT INTO places (kind, family, map_name, points, full_points, south, north, west, east,
                                              data, created_at)
                          SELECT kind, family, map_name, points, full_points, south, north, west, east, data, created_at
                          FROM places WHERE id = ?" (:id (climb))])
      (is (true? (:same_name (climb)))))))

(deftest a-dropped-activity-leaves-nothing-behind
  (let [ds (temp-ds)]
    (hill-runs ds)
    (looking-back/leave-out! ds 3 "d1000" true)
    (sources/drop-activity! ds 3)
    (is (= [0 0 0] (for [t ["activity_lines" "place_efforts" "record_exclusions"]]
                     (:n (first (db/query ds [(str "SELECT count(*) AS n FROM " t " WHERE activity_id = 3")]))))))
    (testing "the last one on a climb or route takes its line along, except for one the athlete named or hid"
      (let [left  #(count (db/query ds ["SELECT id FROM places"]))
            climb (:id (first (of-kind "climb" (:places (looking-back/places ds)))))]
        (is (= 2 (left)))
        (looking-back/change-place! ds climb {:hidden true})
        (run! #(sources/drop-activity! ds %) [1 2 4])
        (is (= 1 (left)))
        (is (= 0 (:hidden (do (looking-back/change-place! ds climb {:hidden false})
                              (first (db/query ds ["SELECT hidden FROM places"]))))))
        (sources/drop-activity! ds 1)
        (is (= 0 (left)))))))

(deftest the-records-of-a-sport
  (let [ds (temp-ds)]
    (hill-runs ds)
    (let [five  (fn [r] (:history (first (filter #(= "d1000" (:id %)) (:records r)))))
          times (fn [year] (map (juxt :id #(Math/round (double (:value %))))
                                (five (looking-back/records ds "run" year))))]
      (is (= [[1 333] [3 250]] (times nil)) "1,000 m ÷ speed")
      (is (= [] (times 2025)))
      (testing "left out, and back"
        (looking-back/leave-out! ds 3 "d1000" true)
        (is (= [[1 333] [4 286]] (times nil)))
        (is (= [{:id 3 :date "2026-03-10" :name "Run 3" :record "d1000"}]
               (:left_out (looking-back/records ds "run" nil))))
        (looking-back/leave-out! ds 3 "d1000" false)
        (is (= [[1 333] [3 250]] (times nil))))
      (is (thrown? Exception (looking-back/leave-out! ds 3 "nonsense" true)))
      (is (= ["run"] (:families (looking-back/records ds nil nil))))
      (is (= [2026] (:years (looking-back/records ds nil nil)))))))

(deftest one-activity-against-the-others
  (let [ds (temp-ds)]
    (save! ds 90 "2025-02-01" [[0 9000 500] [4000 9000 500]] {:speed 3})
    (hill-runs ds)
    (let [r     (looking-back/compared ds 4)
          route (first (of-kind "route" (:places r)))]
      (testing "its rank on the route: 3.5 m/s after 3 and 4 m/s"
        (is (= [2 3 3 false] [(:rank route) (:count route) (get-in route [:best :activity_id]) (:record_then route)])))
      (testing "splits and climbs"
        (is (= 5 (count (:splits r))))
        (is (near? (reduce + (map :sec (:splits r))) (/ 5000 3.5) 1))
        (is (= 1 (count (:climbs r))))
        (is (near? (:from (first (:climbs r))) 2000 120))
        (is (= (:id (first (of-kind "climb" (:places r)))) (get-in r [:climbs 0 :place :id]))))
      (testing "the year up to that day, and the same days a year before"
        (is (near? (get-in r [:year :this :km]) (+ 15 (/ (tracks/length from-south) 1000)) 0.01))
        (is (nil? (get-in r [:year :before])) "2025 isn't whole: the records begin in it")
        (is (= 1 (get-in r [:year :week :n])))))
    (testing "3 m/s first, then 4: a record on its day, and still"
      (let [route #(first (of-kind "route" (:places (looking-back/compared ds %))))]
        (is (= [1 false] ((juxt :rank :record_then) (route 3))))
        (save! ds 6 "2026-05-10" there-and-over {:speed 4.5})
        (looking-back/update! ds)
        (is (= [2 true] ((juxt :rank :record_then) (route 3))) "beaten since")))
    (testing "the year before: same sport, up to the same day"
      (save! ds 91 "2024-06-01" [[0 9000 500] [4000 9000 500]] {:speed 3})
      (save! ds 92 "2025-04-10" [[0 9000 500] [6000 9000 500]] {:speed 3})
      (save! ds 93 "2025-04-11" [[0 9000 500] [8000 9000 500]] {:speed 3})
      (save! ds 94 "2025-03-01" [[0 9000 500] [9000 9000 500]] {:speed 6} {:sport "cycling"})
      (let [b (get-in (looking-back/compared ds 4) [:year :before])]
        (is (= 2 (:n b)))
        (is (near? (:km b) (+ 4 6) 0.01))))
    (is (nil? (looking-back/compared ds 999)))))

(deftest the-same-interval-session-before
  (let [ds      (temp-ds)
        session (fn [n sec] (cons {:start 0 :sec 600.0 :m 2000.0 :kind "warmup"}
                                  (mapcat (fn [i] [{:start (+ 600 (* 400 i)) :sec (double sec) :m 1000.0 :kind "work"}
                                                   {:start (+ 600 sec (* 400 i)) :sec 100.0 :m 200.0 :kind "rest"}])
                                          (range n))))
        run!*   (fn [id date laps & [m]]
                  (save! ds id date [[0 0 400] [9000 0 400]] {:speed 3} m)
                  (db/save-laps! ds id {:laps laps :raw {}}))]
    (doseq [i (range 1 7)] (run!* i (str "2026-01-0" i) (session 5 (- 250 i))))
    (run!* 7 "2026-02-01" (session 8 240))
    (run!* 8 "2026-02-02" (session 5 200) {:sport "cycling"})
    (run!* 9 "2026-02-03" [{:start 0 :sec 300.0 :m 1000.0} {:start 300 :sec 301.0 :m 1000.0}
                          {:start 601 :sec 90.0 :m 300.0}])
    (run!* 10 "2026-02-04" (session 6 240))
    (run!* 11 "2026-02-05" (session 5 230))
    (let [r (looking-back/compared ds 10)]
      (testing "itself and the last four of five or six, no later one, no ride, no eight"
        (is (= [10 6 5 4 3] (map :id (:sessions r))))
        (is (= [[6 1440.0] [5 1220.0]] (map (juxt :n :sec) (take 2 (:sessions r))))))
      (is (= 13 (count (:laps r))))
      (is (= 6 (count (filter :fast (:laps r))))))
    (testing "exercises by time, without a distance"
      (doseq [[id date] [[20 "2026-03-01"] [21 "2026-03-02"]]]
        (run!* id date (mapv #(dissoc % :m) (session 5 200)) {:sport "strength_training"}))
      (is (nil? (:sessions (looking-back/compared ds 21)))))
    (testing "an earlier one without distances doesn't count"
      (run!* 22 "2026-02-05" (mapv #(if (= "work" (:kind %)) (dissoc % :m) %) (session 5 230)))
      (run!* 23 "2026-02-06" (session 5 230))
      (is (= [23 11 10 6 5] (map :id (:sessions (looking-back/compared ds 23))))))
    (testing "an e-bike's laps are shown, but neither compared nor compared with"
      (run!* 30 "2026-03-05" (session 5 200) {:sport "e_bike_fitness"})
      (run!* 31 "2026-03-06" (session 5 200) {:sport "e_bike_fitness"})
      (run!* 32 "2026-03-07" (session 5 200) {:sport "cycling"})
      (let [[e bike] (map #(looking-back/compared ds %) [31 32])]
        (is (= [11 5] [(count (:laps e)) (:n (:session e))]))
        (is (nil? (:sessions e)))
        (is (= [32 8] (map :id (:sessions bike))))))
    (testing "an earlier one told in minutes by itself is told in metres here"
      (run!* 40 "2026-04-01" (map #(cond-> % (= 600 (:start %)) (assoc :m 1040.0)) (session 3 240)))
      (run!* 41 "2026-04-02" (map #(cond-> % (= 600 (:start %)) (assoc :sec 250.0)) (session 3 240)))
      (is (= "sec" (some-> (looking-back/compared ds 40) :session :by name)))
      (is (= [[41 :m 1000.0] [40 :m 1000.0]] (map (juxt :id :by :size) (:sessions (looking-back/compared ds 41))))))
    (testing "the first of its kind has nothing to compare, automatic laps aren't shown"
      (is (nil? (:sessions (looking-back/compared ds 7))))
      (is (= 5 (:n (:session (looking-back/compared ds 8)))))
      (is (= [] (:laps (looking-back/compared ds 9)))))))

(deftest power-records-come-from-the-power-curve
  (let [ds (temp-ds)]
    (doseq [[id date watts] [[1 "2026-01-10" 250] [2 "2026-02-10" 270]]]
      (save! ds id date [[0 0 400] [9000 0 400]] {:speed 8} {:sport "cycling"})
      ;; as coach.analysis stores it
      (db/upsert-metrics! ds [{:activity_id id :peaks {:power {300 watts}}}]))
    (is (= [[1 250] [2 270]]
           (map (juxt :id :value) (:history (first (filter #(= "p300" (:id %))
                                                           (:records (looking-back/records ds "bike" nil))))))))))

(deftest the-resting-heart-rate-of-the-last-90-nights
  (let [ds    (temp-ds)
        usual (fn [day] (let [id (:id (first (of-kind "climb" (:places (looking-back/places ds)))))]
                          (:fair (second (:efforts (looking-back/place ds id day))))))
        sec   (fn [] (let [id (:id (first (of-kind "climb" (:places (looking-back/places ds)))))]
                       (:sec (second (:efforts (looking-back/place ds id today))))))]
    (hill-runs ds)
    (db/upsert-wellness! ds [{:date "2025-01-01" :rhr 70 :raw {}} {:date "2026-06-01" :rhr 50 :raw {}}])
    ;; at 130 bpm against a usual 150
    (is (near? (usual today) (* (/ 80 100) (sec)) 1)
        "50: the old night is out")
    (is (near? (usual "2025-02-01") (* (/ 60 80) (sec)) 1) "70, the only one until then")
    (is (near? (usual "2024-06-01") (* (/ 60 80) (sec)) 1) "no night in the 90 days: the median of all")))

(deftest finding-activities-again
  (let [ds (temp-ds)]
    (hill-runs ds)
    (save! ds 5 "2025-06-28" [[0 0 400] [30000 0 900]] {:speed 8}
           {:sport "cycling" :name "Zürich Ride" :elev_gain_m 500})
    (jdbc/execute! ds ["INSERT INTO activity_feedback (activity_id, note, updated_at) VALUES (2, 'Left knee sore', 'x')"])
    (let [ids (fn [m] (map :id (:activities (looking-back/search ds m today))))]
      (is (= [4 3 2 1 5] (ids {})))
      (is (= [5] (ids {:q "zurich"})))
      (is (= [2] (ids {:q "KNEE run"})))
      (is (= [] (ids {:q "knee ride"})))
      (is (= [5] (ids {:family "bike"})))
      (is (= [3 2] (ids {:from "2026-02-10" :to "2026-03-10"})))
      (is (= [5] (ids {:min_km 20})))
      (is (= [5] (ids {:min_up 201})))
      (is (= [5 1 2 3 4] (ids {:sort "old"})))
      (is (= 5 (first (ids {:sort "km"}))))
      (is (= [4 3] (ids {:n 2}))))
    (let [r (looking-back/search ds {:n 1 :family "run"} today)]
      (is (= 4 (:count r)) "all of them, not only those shown")
      (is (near? (:distance_m r) (+ 15000 (tracks/length from-south)) 0.1))
      (is (= [5] (map :id (:year_ago r))) "three days either side of the day a year ago"))
    (is (empty? (:year_ago (looking-back/search ds {} "2026-07-05"))))))

(deftest the-years-add-up-as-in-the-year-in-review
  (let [ds (temp-ds)]
    (hill-runs ds)
    (save! ds 5 "2026-04-10" [[0 0 400] [30000 0 900]] {:speed 8} {:sport "cycling"})
    (let [days   (:days (looking-back/years ds))
          totals (:totals (year-data/summary ds 2026 today))
          sum    (fn [i] (reduce + (map #(nth % i) days)))]
      (is (= 5 (count days)) "a day with a run and a ride has two rows")
      (is (= (:sessions totals) (sum 5)))
      (is (near? (:km totals) (sum 3) 0.1))
      (is (near? (:hours totals) (/ (sum 2) 3600.0) 0.1)))))

(deftest an-old-database-opens
  (let [f  (java.io.File/createTempFile "coach-old" ".db")
        ds (db/datasource (str f))]
    (.deleteOnExit f)
    (db/migrate! ds)
    (save! ds 1 "2026-01-10" there-and-over {:speed 3})
    ;; as before this step: none of its tables and columns
    (doseq [t ["activity_lines" "places" "place_efforts" "record_exclusions" "activity_laps"]]
      (jdbc/execute! ds [(str "DROP TABLE " t)]))
    (doseq [c ["efforts" "efforts_checked" "efforts_sport"]]
      (jdbc/execute! ds [(str "ALTER TABLE activity_metrics DROP COLUMN " c)]))
    (let [rows   #(db/query ds ["SELECT * FROM activities"])
          before (rows)]
      (db/migrate! ds)
      (is (= before (rows)))
      (is (= 1 (looking-back/update! ds)))
      (is (= [] (:laps (looking-back/compared ds 1)))))))

(deftest ski-days-with-lifts-count-only-when-switched-on
  (let [ds    (temp-ds)
        other (temp-ds)
        flat  (fn [km] [[0 0 500] [(* 1000 km) 0 500]])
        add   (fn [id date km sport up] (save! ds id date (flat km) {:speed 5} {:sport sport :elev_gain_m up}))
        found (fn [m] (looking-back/search ds m today))
        ids   (fn [m] (map :id (:activities (found m))))
        sums  (fn [] (let [r (found {})] (mapv #(Math/round (double %)) [(/ (:distance_m r) 1000) (:up_m r)])))
        far   (fn [] (->> (looking-back/records ds "ski" nil) :records (filter #(= "far" (:id %))) first :history
                          peek :value))
        days  (fn [] (into {} (map (fn [[date _ sec km up n]] [date [(pos? sec) (Math/round (double km)) up n]]))
                           (:days (looking-back/years ds))))
        year  (fn [id] (get-in (looking-back/compared ds id) [:year :this]))]
    (add 1 "2026-01-10" 30 "resort_snowboarding" 5000)
    (add 2 "2026-01-11" 10 "backcountry_skiing" 900)
    (add 3 "2026-01-12" 12 "running" 100)
    (testing "left out at first: only the tour and the run"
      (is (false? (:lift_days (found {}))))
      (is (= [22 1000] (sums)))
      (is (near? (far) 10000 1))
      (is (= [true 0 0 1] (get (days) "2026-01-10")) "the time and the day still count")
      (is (= [3 2] (ids {:min_km 5})))
      (is (= [2 3 1] (ids {:sort "up"})))
      (is (= 30000.0 (double (:distance_m (first (:activities (found {:family "ski" :sort "old"}))))))
          "the list still says how far it was")
      (is (near? (:km (year 2)) 10 0.01)))
    (testing "switched on"
      (looking-back/save-settings! ds {:lift_days true})
      (is (true? (:lift_days (found {}))))
      (is (= [52 6000] (sums)))
      (is (near? (far) 30000 1))
      (is (= [true 30 5000 1] (get (days) "2026-01-10")))
      (is (= [3 2 1] (ids {:min_km 5})))
      (is (= [1 2 3] (ids {:sort "up"})))
      (is (near? (:km (year 2)) 40 0.01)))
    (testing "and off again"
      (looking-back/save-settings! ds {:lift_days false})
      (is (= [22 1000] (sums))))
    (testing "a day with lifts is told in hours, not in the kilometres of the tour before it"
      (add 5 "2026-01-20" 20 "resort_skiing" 3000)
      (is (= [0.0 3] ((juxt :km :n) (year 5)))))
    (is (thrown? Exception (looking-back/save-settings! ds {:lift_days nil})))
    (testing "no switch without such days"
      (save! other 1 "2026-01-10" (flat 5) {:speed 3})
      (is (nil? (:lift_days (looking-back/search other {} today))))
      (is (nil? (:lift_days (looking-back/years other))))
      (is (nil? (:lift_days (looking-back/records ds "run" nil)))))
    (testing "an activity page has the ways up and down instead of kilometres"
      (save! ds 4 "2026-01-13" [[0 0 2000] [3000 0 1500] [3000 1500 2000] [0 1500 1500]] {:speed 5} {:sport "resort_skiing"})
      (let [r (looking-back/compared ds 4)]
        (is (= ["run" "lift" "run"] (map :kind (:parts r))))
        (is (nil? (:splits r)))
        (is (nil? (:split_m r))))
      (testing ", but kilometres when no height was recorded"
        (db/save-stream! ds 4 (dissoc (db/load-stream ds 4) :alt) nil)
        (is (seq (:splits (looking-back/compared ds 4)))))
      (is (nil? (:parts (looking-back/compared ds 3))))
      (is (seq (:splits (looking-back/compared ds 3)))))))
