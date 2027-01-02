(ns coach.routes-test
  "The route builder's API, with a made-up road network in place of the engine: every way is straight."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [coach.api :as api]
            [coach.context :as context]
            [coach.db :as db]
            [coach.explored :as explored]
            [coach.ground-tiles :as ground-tiles]
            [coach.hill-loops :as hill-loops]
            [coach.pathless :as pathless]
            [coach.peaks :as peaks]
            [coach.push :as push]
            [coach.route :as route]
            [coach.route-draft :as draft]
            [coach.routes :as routes]
            [coach.routing :as routing]
            [coach.season :as season]
            [coach.summits :as summits]
            [coach.terrain :as terrain]
            [coach.track :as track]
            [next.jdbc :as jdbc]))

(defn- temp-db []
  (let [dir (.toFile (java.nio.file.Files/createTempDirectory
                      "coach-planned" (make-array java.nio.file.attribute.FileAttribute 0)))]
    (doto (db/datasource (str (io/file dir "test.db"))) db/migrate!)))

(def ^:private asked (atom []))

(defn- straight
  "As BRouter answers: through the points on gravel tracks, all at 500 m."
  [profile setting points]
  (swap! asked conj [profile setting points])
  {"features" [{"geometry" {"coordinates" (mapv (fn [[x y]] [x y 500.0]) points)}
                "properties" {"messages" (into [["Longitude" "Latitude" "WayTags"]]
                                               (for [[x y] (rest points)]
                                                 [(str (Math/round (* 1e6 x))) (str (Math/round (* 1e6 y)))
                                                  "highway=track surface=gravel"]))}}]})

(use-fixtures :each
  (fn [f]
    (reset! asked [])
    (reset! @#'routes/found {})
    (reset! @#'routes/loops [])
    (reset! @#'routes/drawn [])
    (reset! @#'routes/edited [])
    (reset! @#'routes/crossed [])
    (reset! @#'routes/factors {})
    (reset! @#'explored/tracks {})
    (peaks/use-shared! (doto (db/datasource (str (doto (java.io.File/createTempFile "coach-planned-peaks" ".db")
                                                   .deleteOnExit)))
                         db/migrate-peaks!))
    (with-redefs [routing/answer straight routing/missing (constantly []) routing/squares (constantly [])
                  routing/roads (constantly {})]
      (f))))

(defn- app
  "(send method path body) → [status answer], to the app on `ds`."
  [ds]
  (let [handler (api/app ds)]
    (fn [method path & [body]]
      (let [r (handler {:request-method method :uri (str "/api/routes" path) :headers {"host" "127.0.0.1:8080"}
                        :body (io/input-stream (.getBytes (json/write-str body) "UTF-8"))})]
        [(:status r) (json/read-str (:body r) :key-fn keyword)]))))

(def ^:private draft {:sport "gravel" :pref 1 :climbs 0 :closed false :points [[7.0 46.0] [7.0 46.1]]})

(deftest finding-a-way
  (let [send (app (temp-db)) [status answer] (send :post "/find" draft)]
    (is (= 200 status))
    (is (= [["bike" 110 [[7.0 46.0] [7.0 46.1]]]] @asked))
    (is (= [[7.0 46.0 500.0 1] [7.0 46.1 500.0 1]] (:line answer)))
    (is (= [0 1] (:vias answer)))
    (is (< (abs (- 11119.5 (get-in answer [:figures :distance]))) 1) "0.1° of a meridian")
    (testing "a round trip comes back to its start"
      (send :post "/find" (assoc draft :closed true))
      (is (= [[7.0 46.0] [7.0 46.1] [7.0 46.0]] (last (last @asked)))))
    (testing "the same again isn't worked out again"
      (send :post "/find" draft)
      (is (= 2 (count @asked))))
    (testing "but it is once roads were loaded again"
      (with-redefs [routing/roads (constantly {"E5_N45.rd5" 1})]
        (send :post "/find" draft)
        (is (= 3 (count @asked)))))))

(deftest what-is-refused
  (let [ds (temp-db) send (app ds)]
    (doseq [[why wrong] {"outside the world"     {:points [[7 46] [7 96]]}
                         "beyond the date line"  {:points [[7 46] [181 46]]}
                         "numbers, not pairs"    {:points [7 46]}
                         "no numbers"            {:points [[7 46] ["7" "46"]]}
                         "no points"             {:points "7,46"}
                         "a point too many"      {:points (repeat 51 [7 46])}
                         "one point only"        {:points [[7 46]]}
                         "unknown sport"         {:sport "sail"}
                         "unknown preference"    {:pref 7}
                         "unknown climbs"        {:climbs true}}
            path ["/find" ""]]
      (is (= 400 (first (send :post path (merge draft {:name "x"} wrong)))) (str why " " path)))
    (is (= 200 (first (send :post "/find" (assoc draft :points (map #(vector 7 (+ 46 (/ % 1000.0))) (range 50)))))))
    (is (= 1 (count @asked)) "the engine only got the good one")
    (is (= 400 (first (send :post "" (assoc draft :name "  ")))) "no name")
    (is (empty? (db/routes ds)))
    (doseq [wrong [{:km 500} {:km "35"} {:direction 400} {:direction nil} {:start [7 96]} {:start nil}]]
      (is (= 400 (first (send :post "/loop" (merge draft {:start [7 46] :km 35 :direction 0} wrong)))) (str wrong)))))

(deftest roads-are-missing
  (with-redefs [routing/missing (constantly ["E5_N45"]) routing/offer (fn [s] (mapv #(hash-map :square % :mb 255) s))]
    (let [send (app (temp-db))]
      (is (= [200 {:need [{:square "E5_N45" :mb 255}]}] (send :post "/find" draft)))
      (is (= [200 {:need [{:square "E5_N45" :mb 255}]}]
             (send :post "/loop" (merge draft {:start [7 46] :km 35 :direction 0}))))
      (is (empty? @asked)))))

(deftest no-way-there
  (with-redefs [routing/answer (fn [& _] (throw (ex-info "No way." {:kind :no-way})))]
    (is (= [400 {:error "No way." :kind "no-way"}] ((app (temp-db)) :post "/find" draft))
        "the page offers a straight line for this kind")))

(deftest saving-and-the-others
  (let [ds (temp-db) send (app ds) others (app (temp-db))
        [status {:keys [id routes]}] (send :post "" (assoc draft :name " Over  the hill "))]
    (is (= 200 status))
    (is (= ["Over the hill"] (map :name routes)))
    (is (= [[7.0 46.0] [7.0 46.1]] (take 2 (:shape (first routes)))))
    (is (= [[7.0 46.0 500.0 1] [7.0 46.1 500.0 1]] (:line (second (send :get (str "/saved/" id))))))
    (testing "another athlete's route isn't there"
      (is (= 404 (first (others :get (str "/saved/" id)))))
      (is (= 404 (first (others :patch (str "/saved/" id) {:name "Mine"}))))
      (is (= 404 (first (others :delete (str "/saved/" id)))))
      (is (= 404 (first (send :get "/saved/x")))))
    (is (= ["Berg"] (map :name (:routes (second (send :patch (str "/saved/" id) {:name "Berg"}))))))
    (is (= 400 (first (send :patch (str "/saved/" id) {:name ""}))))
    (is (= ["Berg"] (map :name (:routes (second (send :get ""))))))
    (is (= [] (:routes (second (send :delete (str "/saved/" id))))))
    (is (= 404 (first (send :get (str "/saved/" id)))))))

(deftest three-levels-of-climbing
  (let [send (app (temp-db))]
    (doseq [climbs [0 1 2]]
      (send :post "/find" (assoc draft :climbs climbs))
      (is (= (+ 110 climbs) (second (peek @asked))) "the last digit of the profile's setting")
      (let [{:keys [id routes]} (second (send :post "" (assoc draft :name "x" :climbs climbs)))]
        (is (= climbs (:climbs (first routes)) (:climbs (second (send :get (str "/saved/" id))))))))
    (is (= 2 (get-in (second (send :post "/loop" (merge draft {:start [7.0 46.0] :km 40 :direction 0 :climbs 2})))
                     [:loop :climbs])))))

(deftest loops-along-flat-ground
  (let [send   (app (temp-db))
        ;; a valley of 2 km to the east and west that rises by 0.25 % (level, it would be a lake), slopes of 20 %
        beside (fn [[_ lat]] (abs (* 111195 (- lat 46.0))))
        n      (atom 0)
        valley (fn [places]
                 (swap! n inc)
                 (mapv #(+ (* 200 (first %)) (* 0.2 (max 0 (- (beside %) 1000)))) places))
        ask    (fn [& [more]]
                 (:loop (second (send :post "/loop" (merge draft {:start [7.0 46.0] :km 40 :direction 90 :climbs 1}
                                                           more)))))]
    (with-redefs [peaks/heights valley]
      (testing "avoiding climbs, all of a loop's points lie in the valley"
        (let [{:keys [points figures climbs]} (ask)]
          (is (= 1 climbs))
          (is (every? #(<= (beside %) 1000) points))
          (is (< 34000 (:distance figures) 46000))))
      (testing "seeking them, they don't"
        (is (some #(> (beside %) 2000) (:points (ask {:climbs 2})))))
      (testing "the terrain isn't asked for otherwise"
        (reset! n 0)
        (is (some #(> (beside %) 2000) (:points (ask {:climbs 0}))))
        (is (some? (ask {:purpose "new"})))
        (is (= 0 @n)))
      (testing "in a valley up to a quarter may be the same way back, elsewhere 15 %"
        ;; 8 km out from the start and back on the same road
        (let [spur  (fn [p s [a b c d _]] (straight p s [a b c d a [7.0 45.928] a]))
              share (fn [l] (/ (:twice l) (:distance (:figures l))))]
          (with-redefs [routing/answer spur route/cut-spurs identity]
            (is (< 0.15 (share (ask {:km 42})) 0.25))
            (is (nil? (ask {:km 42 :climbs 2}))))))
      (testing "the ordinary loop where the real ways to it climb less"
        (let [proposed [[7.06 46.005] [7.29 46.0] [7.06 45.995]] ; 22 km out and back
              trip     (assoc draft :closed true :points (cons [7.0 46.0] proposed))
              hilly    (fn [p s [_ b :as points]] ; the proposed one climbs 100 m
                         (cond-> (straight p s points)
                           (= b (first proposed))
                           (update-in ["features" 0 "geometry" "coordinates" 2] assoc 2 600.0)))]
          (with-redefs [hill-loops/choose (constantly [proposed]) routing/answer hilly]
            (let [up #(get-in % [:figures :up])]
              (is (< 85 (up (second (send :post "/find" trip))) 100) "100 m, less what the smoothing of heights takes")
              (is (zero? (up (ask {:km 44}))))))))
      (testing "compared by the climbing of a kilometre: 100 m on 48 km are less than 95 m on 40"
        (let [trip   (fn [east] [[(+ 7.0 (/ east 4)) 46.005] [(+ 7.0 east) 46.0] [(+ 7.0 (/ east 4)) 45.995]])
              [a b]  [(trip 0.31) (trip 0.257)]
              up-of  {(first a) 600.0 (first b) 595.0}
              rising (fn [p s [_ b :as points]] ; the ordinary loop climbs 1,000 m
                       (assoc-in (straight p s points) ["features" 0 "geometry" "coordinates" 2 2] (up-of b 1500.0)))]
          (with-redefs [routing/answer rising]
            (doseq [proposed [[a b] [b a]]]
              (reset! @#'routes/found {})
              (reset! @#'routes/loops [])
              (with-redefs [hill-loops/choose (constantly proposed)]
                (is (< 47000 (:distance (:figures (ask {:km 44}))) 49000)))))))
      (testing "an engine that takes too long is asked for one of them and for the ordinary loop"
        (reset! asked [])
        (with-redefs [routing/answer (fn [& _] (swap! asked conj 1) (throw (ex-info "slow" {:kind :too-long})))]
          (is (nil? (ask {:km 43})))
          (is (= 2 (count @asked))))))
    (testing "without the terrain, the ordinary loop"
      (with-redefs [peaks/heights (fn [_] (throw (ex-info "offline" {})))]
        (let [ordinary (:points (ask {:climbs 0 :pref 0}))]
          (is (some? ordinary))
          (is (= ordinary (:points (ask {:pref 0})))))))
    (testing "nor a loop where roads are missing"
      (with-redefs [peaks/heights valley
                    routing/missing (fn [ps] (when (some #(> (first %) 7.05) ps) ["E5_N45"])) routing/offer vec]
        (is (= {:need ["E5_N45"]}
               (second (send :post "/loop" (merge draft {:start [7.0 46.0] :km 41 :direction 90 :climbs 1})))))))))

(deftest straight-parts
  (let [ds (temp-db) send (app ds)
        way  {:points [[7.0 46.0] [7.0 46.1] [7.0 46.11 true]]}
        gone (atom false)]
    (with-redefs [peaks/heights (fn [places]
                                  (if @gone (throw (ex-info "offline" {})) (vec (repeat (count places) 800.0))))
                  routing/missing (fn [points] (when (some #(> (second %) 46.105) points) ["E5_N45"]))
                  routing/offer vec]
      (let [{:keys [line figures vias]} (second (send :post "/find" (merge draft way)))]
        (is (= [["bike" 110 [[7.0 46.0] [7.0 46.1]]]] @asked) "the engine gets the part along paths only")
        (is (= [7.0 46.11] (take 2 (peek line))))
        (is (< (abs (- 1112 (nth (:ground figures) 3))) 20) "0.01° of a meridian, counted in pieces of 20 m")
        (is (zero? (:up figures)) "the terrain is 300 m off the road's heights here, but level")
        (is (= [0 1 (dec (count line))] vias))
        (is (not (:no_heights figures))))
      (testing "without any roads downloaded"
        (reset! asked [])
        (is (= [[7.0 46.2] [7.0 46.21] [7.0 46.2]]
               (let [{:keys [line vias]} (second (send :post "/find" (assoc draft :closed true :points
                                                                            [[7.0 46.2 true] [7.0 46.21 true]])))]
                 (map #(take 2 (nth line %)) (conj vias (dec (count line)))))))
        (is (empty? @asked)))
      (testing "saved and opened again, the same parts are straight"
        (let [{:keys [id]} (second (send :post "" (merge draft way {:name "x"})))]
          (is (= (:points way) (:points (second (send :get (str "/saved/" id))))))))
      (testing "what isn't a point"
        (doseq [p [[7.0 46.1 true true] [7.0]]]
          (is (= 400 (first (send :post "/find" (assoc draft :points [[7.0 46.0] p])))))))
      (testing "a height missing in between is said too"
        (with-redefs [peaks/heights (fn [places] (assoc (vec (repeat (count places) 800.0)) 3 nil))]
          (is (get-in (send :post "/find" (merge draft way)) [1 :figures :no_heights]))))
      (reset! gone true)
      (testing "the terrain can't be reached: the way is there, and says so"
        (let [{:keys [line figures]} (second (send :post "/find" (merge draft way)))]
          (is (:no_heights figures))
          (is (= #{500.0} (set (map #(nth % 2) line)))))
        (let [{:keys [id]} (second (send :post "" (merge draft way {:name "y"})))]
          (is (:no_heights (:figures (second (send :get (str "/saved/" id))))) "also when it is opened again"))))))

(deftest round-trips
  (let [send (app (temp-db))
        ask  (fn [km direction]
               (let [[status answer] (send :post "/loop" (merge draft {:start [7.0 46.0] :km km :direction direction}))]
                 (is (= 200 status))
                 (:loop answer)))]
    (testing "straight between the circle's points the length is reached by the second or third try"
      (let [l (ask 40 90)]
        (is (< 37000 (get-in l [:figures :distance]) 43000))
        (is (= [7.0 46.0] (first (:points l))))
        (is (:closed l))
        (is (< 7.0 (apply min (map first (rest (:points l))))) "all of it east of the start")
        (is (zero? (:twice l)))))
    (testing "the longest of each sport, and not a step more"
      (doseq [[sport {[_ high] :km}] route/sports
              :let [loop-of #(send :post "/loop" (merge draft {:sport sport :start [7.0 46.0] :km % :direction 90}))]]
        (is (< 0.9 (/ (get-in (second (loop-of high)) [:loop :figures :distance]) (* 1000 high)) 1.1) sport)
        (is (= 400 (first (loop-of (inc high)))) sport)))
    (testing "saved as it was shown: its dead ends stay cut off"
      (let [spur (fn [p s [a b & more]] (straight p s (into [a b (update b 1 + 0.01) b] more)))] ; 1.1 km out and back
        (with-redefs [routing/answer spur]
          (let [l       (ask 39 90)
                question (select-keys l [:sport :pref :climbs :closed :points])
                again   (second (send :post "/find" question))
                {:keys [id]} (second (send :post "" (assoc question :name "Loop")))]
            (is (= (:line l) (:line again) (:line (second (send :get (str "/saved/" id))))))
            (is (= (:figures l) (:figures again)))))))
    (testing "where every way back is the way there, nothing is shown"
      (with-redefs [routing/answer (fn [p s [a b c d _]] (straight p s [a b c d c b a]))]
        (is (nil? (ask 41 0))))
      ;; a third of it: 5 km out, the loop, 5 km back
      (with-redefs [routing/answer (fn [p s [a b c d _]] (let [x [7.0 46.045]] (straight p s [a x b c d x a])))]
        (is (nil? (ask 25 0)))))
    (testing "a search that takes too long isn't tried twice more"
      (let [n (atom 0)]
        (with-redefs [routing/answer (fn [& _] (swap! n inc) (throw (ex-info "slow" {:kind :too-long})))]
          (is (nil? (ask 43 0)))
          (is (= 1 @n)))))
    (testing "what is kept of long ones is limited by their points"
      (let [size #(transduce (map count) + (if (map? %) (vals %) (map second %)))]
        (with-redefs-fn {#'routes/most-points 12}
          (fn []
            (doseq [km [31 32 33 34 35 36]] (ask km 90))
            (is (= [10 10] (map #(size @@%) [#'routes/loops #'routes/found]))
                "two of five points: a third would be too much")))))
    (testing "roads missing for a larger second circle are offered, unless the first one will do"
      (let [asked (atom 0)
            ;; straight lines through a circle's points are 0.71 of the length asked for
            scaled (fn [part]
                     (fn [p s ps]
                       (swap! asked inc)
                       (straight p s (mapv (fn [[x y]] [(+ 7.0 (* part (- x 7.0))) (+ 46.0 (* part (- y 46.0)))]) ps))))
            answer #(second (send :post "/loop" (merge draft {:start [7.0 46.0] :km % :direction 0})))
            ;; the far point is two radii away: 0.0899 degrees at 40/8 km, 0.103 at 40/7
            far?   (fn [ps] (if (> (apply max (map second ps)) 46.104) ["E5_N50"] []))]
        (with-redefs [routing/missing far? routing/offer vec routing/answer (scaled 0.5)]
          (is (= {:need ["E5_N50"]} (answer 40)))
          (is (= 1 @asked)))
        (reset! asked 0)
        (with-redefs [routing/missing far? routing/offer vec routing/answer (scaled 1.216)]
          (is (some? (:loop (answer 39.9))))
          (is (= 1 @asked)))))
    (testing "nor where there is no road at all"
      (with-redefs [routing/answer (fn [& _] (throw (ex-info "no road" {:kind :no-road})))]
        (is (nil? (ask 42 0)))))))

(defn- record!
  "A gravel ride of 10 km on the flat that took `seconds`, `days` ago."
  [ds id seconds days]
  (db/upsert-activities! ds [{:id id :date (season/add-days (season/today) (- days)) :sport "gravel_cycling" :name "x"
                              :start_time_local (str (season/add-days (season/today) (- days)) " 08:00:00")
                              :distance_m 10000 :duration_s (+ 500 seconds) :moving_s seconds :raw {}}])
  (db/save-stream! ds id {:t (range 101) :dist (range 0 10001 100) :alt (repeat 101 500)} nil))

(deftest the-athletes-own-time
  (let [ds       (temp-db)
        send     (app ds)
        time-of  #(select-keys (:figures (second (send :post "/find" draft))) [:time_s :own_time])
        general  (:seconds (route/measure "gravel" [[7.0 46.0 500 1] [7.0 46.1 500 1]]))
        ;; the model on the mean of paved and gravel: 25 km/h, and 82 % of it
        modelled (/ (+ (/ 10000 (/ 25 3.6)) (/ 10000 (* 0.82 (/ 25 3.6)))) 2)]
    ;; the first sync stores the activities long before their streams
    (doseq [i (range 5)] (record! ds i (* 1.2 modelled) (* 10 i)))
    (jdbc/execute! ds ["DELETE FROM activity_streams"])
    (routes/learn! ds)
    (is (not (:own_time (time-of))) "no stream yet")
    (doseq [i (range 5)] (db/save-stream! ds i {:t (range 101) :dist (range 0 10001 100) :alt (repeat 101 500)} nil))
    (routes/learn! ds)
    (is (:own_time (time-of)) "learned once they are here")
    (jdbc/execute! ds ["DELETE FROM activities"])
    (doseq [i (range 4)] (record! ds i (* 1.2 modelled) (* 10 i)))
    (record! ds 90 (* 3 modelled) 400)
    (routes/learn! ds)
    (is (= {:time_s general :own_time false} (time-of)) "four rides, and one that is over a year old")
    (record! ds 5 (* 2 modelled) 1)
    (routes/learn! ds)
    (let [{:keys [time_s own_time]} (time-of)]
      (is own_time)
      (is (< (abs (- time_s (* 1.2 general))) 10) "the fifth makes it the athlete's: the middle one took 1.2 times as long"))
    (testing "another athlete's time is their own"
      (let [theirs (context/with-athlete "other" #(app ds))]
        (is (= {:time_s general :own_time false}
               (select-keys (:figures (second (theirs :post "/find" draft))) [:time_s :own_time])))))
    (is (= 1.0 (:factor (routes/learn-factor ds "road"))) "other sports are apart")))

;; ---------------------------------------------------------------------------
;; New places

(defn- been!
  "An activity whose track is the [lat lon] `points`."
  [ds id sport points]
  (db/upsert-activities! ds [{:id id :date "2026-05-01" :sport sport :name "x" :raw {}}])
  (jdbc/execute! ds ["INSERT INTO activity_metrics (activity_id, track, computed_at) VALUES (?, ?, 'x')"
                     id (json/write-str [(track/encode points)])]))

(def ^:private avoided (atom []))

(defn- noting-lines [profile setting points & [avoid]]
  (swap! avoided conj avoid)
  (straight profile setting points))

(deftest new-places
  (reset! avoided [])
  (with-redefs [routing/answer noting-lines]
    (let [ds (temp-db) send (app ds) new-of #(get-in (second (send :post "/find" %)) [:figures :new])]
      (been! ds 1 "running" [[46.0 7.0] [46.05 7.0]])
      (testing "without the wish nothing is avoided or counted"
        (is (nil? (new-of draft)))
        (is (= [nil] @avoided)))
      (testing "half of the way from 46.0 to 46.1 is known"
        (is (< (abs (- 0.5 (new-of (assoc draft :explore true)))) 0.01))
        (is (= 6 (count (:lines (peek @avoided)))) "5.6 km in pieces of one"))
      (testing "a new activity counts at once, a virtual one never"
        (been! ds 2 "virtual_ride" [[46.05 7.0] [46.1 7.0]])
        (is (< 0.49 (new-of (assoc draft :explore true))))
        (been! ds 3 "road_biking" [[46.05 7.0] [46.1 7.0]])
        (is (zero? (new-of (assoc draft :explore true)))))
      (testing "nor one that has become virtual since"
        (jdbc/execute! ds ["UPDATE activities SET sport = 'virtual_run' WHERE id = 3"]) ; as many letters
        (is (< 0.49 (new-of (assoc draft :explore true)))))
      (testing "scoring an activity again changes no track"
        (let [before (explored/version ds)]
          (jdbc/execute! ds ["UPDATE activity_metrics SET computed_at = 'y'"])
          (is (= before (explored/version ds)))))
      (testing "two questions at once read the tracks once"
        (reset! @#'explored/tracks {})
        (let [n (atom 0) segments track/decode]
          (with-redefs [track/decode (fn [s] (swap! n inc) (Thread/sleep 50) (segments s))]
            (run! deref (doall (repeatedly 3 #(future (#'explored/all-tracks ds))))))
          (is (= 1 @n) "there is one that isn't virtual")))
      (testing "another athlete has been elsewhere"
        (is (= 1.0 (context/with-athlete "other"
                     #(let [send (app (temp-db))]
                        (get-in (second (send :post "/find" (assoc draft :explore true))) [:figures :new]))))))
      (testing "a saved route keeps the wish"
        (let [{:keys [id routes]} (second (send :post "" (assoc draft :name "x" :explore true)))]
          (is (true? (:explore (first routes))))
          (is (true? (:explore (second (send :get (str "/saved/" id)))))))))))

(defn- aside
  "Ways through the points that keep the further west the more there is to avoid."
  [p s ps & [{:keys [lines]}]]
  (straight p s (let [[x y] (first ps)]
                  (list* [x y] [(- x (* 0.001 (count lines))) (+ y 0.01)] (rest ps)))))

(deftest saved-as-it-was-shown
  (with-redefs [routing/answer aside]
    (let [ds (temp-db) send (app ds) wish (assoc draft :explore true)
          line-of  #(map (fn [p] (map double (take 2 p))) (:line %))
          shown    #(line-of (second (send :post "/find" %)))
          saved-as #(line-of (second (send :get (str "/saved/" (:id (second (send :post "" (assoc % :name "x"))))))))
          _        (been! ds 1 "running" [[46.0 7.0] [46.02 7.0]])
          before   (shown wish)]
      (been! ds 2 "running" [[46.05 7.0] [46.09 7.0]])
      (is (= before (saved-as wish)) "also after a sync has brought new tracks")
      (is (not= before (shown wish)) "which another look takes into account")
      (testing "a sync while the engine still works"
        (let [during (assoc wish :points [[7.0 46.0] [7.0 46.102]])
              before (with-redefs [routing/answer (fn [& xs]
                                                    (when-not (first
                                                                 (db/query ds ["SELECT id FROM activities WHERE id=9"]))
                                                      (been! ds 9 "running" [[46.092 7.0] [46.1 7.0]]))
                                                    (apply aside xs))]
                       (shown during))]
          (is (= before (saved-as during)))))
      (testing "the part along paths before a straight line too"
        (let [mixed (assoc wish :points [[7.0 46.0] [7.0 46.101] [7.0 46.12 true]]) before (shown mixed)]
          (been! ds 3 "running" [[46.03 7.0] [46.04 7.0]])
          (is (= before (saved-as mixed))))))))

(deftest a-suggested-loop-and-the-switch
  (with-redefs [routing/answer aside]
    (let [ds   (temp-db) send (app ds)
          _    (been! ds 1 "running" [[46.0 7.0] [46.05 7.0]])
          l    (:loop (second (send :post "/loop" (merge draft {:start [7.0 46.0] :km 40 :direction 0}))))
          line #(:line (second (send :post "/find" (merge (select-keys l [:sport :pref :climbs :closed :points]) %))))]
      (is (= (:line l) (line {})))
      (is (not= (:line l) (line {:explore true})) "\"Prefer new ones\" looks for another way")
      (is (= (:line l) (line {})) "and back")
      (testing "what one athlete was shown isn't another's"
        (let [mark [[7.0 46.0 500.0 1] [7.5 46.5 500.0 1]]]
          (swap! @#'routes/loops (fn [shown] (mapv (fn [[k _]] [k mark]) shown)))
          (is (= mark (line {})))
          (is (not= mark (:line (context/with-athlete "other"
                                  #(second ((app (temp-db)) :post "/find"
                                            (select-keys l [:sport :pref :climbs :closed :points]))))))))))))

(deftest a-loop-to-new-places
  (reset! avoided [])
  (with-redefs [routing/answer noting-lines]
    (let [ds (temp-db) send (app ds)
          ask  #(second (send :post "/loop" (merge draft {:start [7.0 46.0] :km 40 :direction 0 :purpose "new"})))
          _    (been! ds 1 "running" [[46.0 7.0] [46.2 7.0]])
          l    (:loop (ask))]
      (is (true? (:explore l)) "dragging one of its points looks for new ways too")
      (is (< 0.9 (get-in l [:figures :new]) 1.0) "a square beside the track, which leaves from its corner")
      (is (= 400 (first (send :post "/loop" (merge draft {:start [7.0 46.0] :km 40 :direction 0 :purpose "x"})))))
      (testing "an ordinary loop shows the size, so that one try that avoids known ways is enough"
        (is (= [true false] (map nil? @avoided))))
      (testing "the known ways are looked through once for all questions"
        (let [n (atom 0) pieces explored/pieces-of]
          (with-redefs [explored/pieces-of (fn [tracks] (swap! n inc) (pieces tracks))]
            (been! ds 3 "running" [[46.5 7.5] [46.51 7.5]])
            (doseq [direction [90 180]]
              (send :post "/loop" (merge draft {:start [7.0 46.0] :km 40 :direction direction :purpose "new"})))
            (is (= 1 @n)))))
      (testing "saved after a sync has brought new tracks, it is still the way that was shown"
        (reset! avoided [])
        (been! ds 2 "running" [[46.0 7.0] [46.0 7.3]])
        (send :post "" (assoc (select-keys l [:sport :pref :climbs :explore :closed :points]) :name "x"))
        (is (empty? @avoided))
        (is (= (map #(map double (take 2 %)) (:line l)) (map #(take 2 %) (:line (first (db/routes ds))))))))))

;; ---------------------------------------------------------------------------
;; Peaks

(defn- peak! [id lon lat ele & [prominence]]
  (jdbc/execute! (peaks/shared) ["INSERT INTO peaks (id, lat, lon, ele, prominence, name) VALUES (?, ?, ?, ?, ?, ?)"
                                 id lat lon ele (or prominence 100) (str "P" id)]))

(defn- area! "The summits of a square are here." []
  (let [square (summits/square-key 46.0 7.0)]
    (jdbc/execute! (peaks/shared) ["INSERT INTO dataset_blocks (block, rows, fetched_at) VALUES (?, 1, 'x')"
                                   (summits/square-block square)])
    (jdbc/execute! (peaks/shared) ["INSERT INTO peak_squares (square, added_at) VALUES (?, 'x')" square])))

(defn- names [figures] (map :name (:peaks figures)))

(deftest a-loop-over-peaks
  (let [ds (temp-db) send (app ds)
        ask #(second (send :post "/loop" (merge draft {:start [7.0 46.0] :km 20 :direction 0 :purpose "peaks"} %)))]
    (is (= {:loop nil :no_peaks true} (ask {})) "nothing downloaded here")
    (area!)
    (is (= {:loop nil :no_peaks true} (ask {:start [6.9 46.0]})) "nor in the next square, though its block is here")
    (peaks/request-world!)
    (is (= {:loop nil} (ask {:start [6.9 46.0]})) "unless the whole world was asked for")
    (peaks/stop-world!)
    (is (= {:loop nil} (ask {})) "no summit here")
    ;; three to the north on a triangle of some 16 km, one in the south, one too far, one too low to be shown
    (doseq [[id lon lat p] [[1 7.0 46.05] [2 7.04 46.05] [3 7.03 46.02] [4 7.0 45.96] [5 7.0 46.2] [6 7.02 46.05 5]]]
      (peak! id lon lat 500 p))
    (let [{:keys [figures points closed explore]} (:loop (ask {}))]
      (is (= #{"P1" "P2" "P3"} (set (names figures))))
      (is (= #{[7.0 46.0] [7.0 46.05] [7.04 46.05] [7.03 46.02]} (set points)) "the summits are its points")
      (is (= [true false] [closed explore]))
      ;; 5.56 + 3.09 + 3.42 + 3.21 km: straight, so shorter than the engine's first guess, and 0.76 of 20 km
      (is (< (abs (- 15280 (:distance figures))) 60)))
    (testing "towards the south there is one: for 20 km the 9 there and back are led around on one side"
      (let [{:keys [figures points]} (:loop (ask {:direction 180}))]
        (is (= ["P4"] (names figures)))
        (is (= 3 (count points)))
        (is (< 0.95 (/ (:distance figures) 20000) 1.05)))
      (is (= ["P4"] (names (:figures (:loop (ask {:direction 180 :km 10})))))))
    (testing "only new ones"
      (jdbc/execute! ds ["INSERT INTO summits (peak_id, date, source, created_at) VALUES (2, '2026-01-01', 'manual', 'x')"])
      (is (= #{[7.0 46.0] [7.0 46.05] [7.03 46.02]}
             (set (:points (:loop (ask {:km 18 :only_new true}))))))
      (is (= {"P1" nil "P2" true "P3" nil} (into {} (map (juxt :name :reached)) (:peaks (:figures (:loop (ask {}))))))
          "elsewhere the one reached already is marked"))
    (testing "a summit no path leads to is left out"
      (with-redefs [routing/answer (fn [p s ps]
                                     (when (some #{[7.04 46.05]} ps) (throw (ex-info "no way" {:kind :no-way})))
                                     (straight p s ps))]
        (reset! @#'routes/found {})
        (is (= #{"P1" "P3"} (set (names (:figures (:loop (ask {:km 15})))))))))
    (testing "and so is one the way ends 200 m below"
      (with-redefs [routing/answer (fn [p s ps]
                                     (straight p s (map (fn [[x y]] (if (= x 7.04) [x (- y 0.002)] [x y])) ps)))]
        (reset! @#'routes/found {})
        (is (= #{"P1" "P3"} (set (names (:figures (:loop (ask {:km 15})))))))))))

(defn- longer-by
  "Ways through the points that are `times` as long as the straight lines, with a corner beside the middle of each."
  [times]
  (fn [p s ps]
    (straight p s (cons (first ps)
                        (mapcat (fn [[[x1 y1] [x2 y2]]]
                                  (let [k (Math/cos (Math/toRadians y1)) dx (* k (- x2 x1)) dy (- y2 y1)
                                        off (* 0.5 (Math/sqrt (- (* times times) 1)))]
                                    [[(+ (/ (+ x1 x2) 2) (/ (* off dy) k)) (- (/ (+ y1 y2) 2) (* off dx))] [x2 y2]]))
                                (partition 2 1 ps))))))

(deftest peaks-too-far-apart
  (let [send (app (temp-db))
        ask  #(do (reset! @#'routes/found {})
                  (:loop (second (send :post "/loop" (merge draft {:start [7.0 46.0] :km 10 :direction 0
                                                                   :purpose "peaks"})))))]
    (area!)
    ;; 2.8 and 3.3 km to the north
    (peak! 1 7.0 46.02518 500)
    (peak! 2 7.0 46.02968 500)
    (testing "after a way over both that is far too long there is still the one over the nearer"
      ;; the winding way over both has 18 km, that over the first 8
      (with-redefs [routing/answer (fn [p s ps]
                                     ((longer-by (if (some #{[7.0 46.02968]} ps) 2.73 1.43)) p s ps))]
        (let [{:keys [figures]} (ask)]
          (is (= ["P1"] (names figures)))
          (is (< (abs (- 8000 (:distance figures))) 100)))))
    (testing "of seven in a row those that fit, though each longer trip was tried first"
      ;; ways twice as long as the straight lines: over the first four 12.4 km, over five 12.8, and 12.5 are allowed
      (jdbc/execute! (peaks/shared) ["DELETE FROM peaks"])
      (doseq [i (range 7)] (peak! (inc i) 7.0 (+ 46.0 (/ (+ 2800 (* i 100)) 111195.0)) 500))
      (with-redefs [routing/answer (longer-by 2.0)]
        (let [{:keys [figures]} (ask)]
          (is (seq (names figures)))
          (is (<= (:distance figures) 12500))))
      (jdbc/execute! (peaks/shared) ["DELETE FROM peaks WHERE id > 2"])
      (jdbc/execute! (peaks/shared) ["UPDATE peaks SET lat = CASE id WHEN 1 THEN 46.02518 ELSE 46.02968 END"]))
    (testing "each can be reached, but no way leads over both: one of them is left out"
      (with-redefs [routing/answer (fn [p s ps]
                                     (when (every? (set ps) [[7.0 46.02518] [7.0 46.02968]])
                                       (throw (ex-info "no way" {:kind :no-way})))
                                     ((longer-by 1.43) p s ps))]
        (is (= 1 (count (names (:figures (ask))))))))
    (testing "an engine that takes too long is asked once"
      (reset! asked [])
      (with-redefs [routing/answer (fn [& _] (swap! asked conj 1) (throw (ex-info "slow" {:kind :too-long})))]
        (is (nil? (ask)))
        (is (= 1 (count @asked)))))))

(deftest peaks-on-the-way
  (let [figures #(:figures (second ((app (temp-db)) :post "/find" draft)))]
    (is (= [] (:peaks (figures))))
    ;; 0.0009 degrees of longitude are 70 m here, 0.0011 are 85: the summit log counts up to 75
    (doseq [[id lon lat] [[1 7.0009 46.07] [2 7.0 46.05] [3 7.0011 46.03]]] (peak! id lon lat 500))
    (is (= [{:name "P2" :ele 500} {:name "P1" :ele 500}] (:peaks (figures)))
        "in the order of the way, also in the middle of 11 km without a point of the line")))

(deftest adding-a-peak
  (let [send (app (temp-db)) add #(second (send :post "/peak" (merge draft %)))]
    (is (= {:peak nil :no_peaks true} (add {})))
    (area!)
    (is (= {:peak nil} (add {})))
    ;; the way is a meridian of 11 km: 1.65 km to each side
    (doseq [[id lon lat] [[1 7.0 46.0005] [2 7.015 46.03] [3 7.01 46.07] [4 7.035 46.02]]] (peak! id lon lat 500))
    (let [{:keys [peak points]} (add {})]
      (is (= {:name "P3" :ele 500} peak) "P1 is on the way already, P2 is further off")
      (is (= [[7.0 46.0] [7.01 46.07] [7.0 46.1]] points))
      (let [{:keys [peak points]} (add {:points points})]
        (is (= "P2" (:name peak)))
        (is (= [[7.0 46.0] [7.015 46.03] [7.01 46.07] [7.0 46.1]] points) "where it lies on the way")
        (is (nil? (:peak (add {:points points}))) "P4 is too far off")))
    (testing "no way up the nearest five: the sixth"
      (let [five (into {} (for [i (range 5)] [(+ 10 i) [7.005 (+ 46.03 (* i 0.004))]]))]
        (doseq [[id [lon lat]] five] (peak! id lon lat 500))
        (with-redefs [routing/answer (fn [p s ps]
                                       (when (some (set (vals five)) ps) (throw (ex-info "no way" {:kind :no-way})))
                                       (straight p s ps))]
          (is (= "P3" (:name (:peak (add {}))))))
        (jdbc/execute! (peaks/shared) ["DELETE FROM peaks WHERE id >= 10"])))
    (testing "it stops when it takes too long"
      (with-redefs [routes/peak-wait-ms -1] (is (= {:peak nil} (add {})))))
    (testing "beside a straight line too, the way up and on follows paths"
      (is (= [[7.0 46.0] [7.01 46.07] [7.0 46.1]] (:points (add {:points [[7.0 46.0] [7.0 46.1 true]]}))))
      (is (= [[7.0 46.0] [7.01 46.07] [7.0 46.1] [7.0 46.12 true]]
             (:points (add {:points [[7.0 46.0] [7.0 46.1 true] [7.0 46.12 true]]})))
          "other straight lines stay")
      (is (= [[7.0 46.0] [7.0 46.1 true] [7.01 46.07]]
             (:points (add {:closed true :points [[7.0 46.0 true] [7.0 46.1 true]]})))
          "of a round trip the way back, where both are as near"))
    (is (= 400 (first (send :post "/peak" (assoc draft :points (map #(vector 7 (+ 46 (/ % 1000.0))) (range 50)))))))))

(defn- bent
  "As BRouter answers, but along a meridian it goes a little to the east, and differently each time it is asked."
  [calls]
  (fn [profile setting points]
    (let [off (* 0.001 (swap! calls inc))]
      (straight profile setting (dedupe (mapcat (fn [[[x y :as a] [_ y2 :as b]]] [a [(+ x off) (/ (+ y y2) 2)] b])
                                                (partition 2 1 points)))))))

(deftest one-section
  (let [calls (atom 0)]
    (with-redefs [routing/answer (bent calls)]
      (let [send  (app (temp-db)) ask #(second (send :post %1 %2))
            way   (ask "/find" draft)
            total (get-in way [:figures :distance])
            body  (merge draft (select-keys way [:line]) {:marks [(* 0.25 total) (* 0.75 total)]})
            places (fn [line] (set (map #(vec (take 2 %)) line)))]
        (testing "another way between the marks; the rest stays, though the engine would answer differently now"
          (let [new (ask "/section" (assoc body :through [[7.05 46.05]]))
                [a x b] (rest (:points new))
                [kept-from kept-to] [(take-while #(not= a (vec (take 2 %))) (:line new))
                                     (rest (drop-while #(not= b (vec (take 2 %))) (:line new)))]]
            (is (= [7.05 46.05] x))
            (is (= [[7.0 46.0]] (map #(vec (take 2 %)) kept-from)))
            (is (= [[7.0 46.1]] (map #(vec (take 2 %)) kept-to)))
            (is (contains? (places (:line new)) [7.05 46.05]))
            (is (not (contains? (places (:line new)) [7.001 46.05])) "the old middle is gone")
            (is (= [[a b]] (map (comp (juxt first last) last) (rest @asked))) "only the new piece is asked for")
            (testing "and it is the way through its points from now on, also saved"
              (let [d (merge draft (select-keys new [:points :closed :edit]))]
                (is (= (:line new) (:line (ask "/find" d))))
                (is (= (:line new) (:line (second (send :get (str "/saved/" (:id (ask "" (assoc d :name "x")))))))))
                (is (= 2 @calls))))
            (testing "while the way before it is still there to go back to"
              (is (= (:line way) (:line (ask "/find" draft)))))))
        (testing "between two points, without a new one: a way of its own all the same"
          (let [body (assoc body :marks [0 (* 2 total)] :through [])
                anew (fn [body] (reset! @#'routes/found {}) (ask "/section" body))
                new  (anew body)
                two  (anew (merge body (select-keys new [:line :edit])))]
            (is (= [(:points draft) (:points draft)] (map :points [new two])))
            (is (= 3 (count (set [(:line way) (:line new) (:line two)]))) "each time another way")
            (is (= 2 (count (set (map :edit [new two])))) "so there is something to undo")
            (is (= (:line new) (:line (ask "/find" (assoc draft :edit (:edit new))))) "undone")
            (with-redefs [routing/roads (constantly {"E5_N45" 1})]
              (is (= (:line two) (:line (ask "/find" (assoc draft :edit (:edit two))))) "also with other roads"))))
        (testing "only the section"
          (let [n @calls new (ask "/section" (assoc body :only true))]
            (is (< (abs (- (* 0.5 total) (get-in new [:figures :distance]))) 1))
            (is (= 2 (count (:points new))))
            (is (= (:line new) (:line (ask "/find" (merge draft (select-keys new [:points :closed :edit]))))))
            (is (= n @calls) "without the engine")))
        (testing "the other side of a round trip: the same start and end, but over its start"
          (let [trip (assoc draft :closed true :points [[7.0 46.0] [7.0 46.1] [7.1 46.1]])
                way  (ask "/find" trip) m (get-in way [:figures :distance])
                body (merge trip (select-keys way [:line]) {:marks [(* 0.25 m) (* 0.5 m)] :only true})
                [one other] (map #(ask "/section" (assoc body :other %)) [false true])]
            (is (= [0.25 0.75] (map #(/ (Math/round (* 100 (/ (get-in % [:figures :distance]) m))) 100.0) [one other])))
            (is (= [false false] (map :closed [one other])))
            (is (contains? (places (:line other)) [7.0 46.0]))))
        (testing "heights that couldn't be loaded are told of as long as the straight part is there"
          (let [line  [[7.0 46.0 500 0] [7.0 46.05 500 0] [7.0 46.1 500 3]] half (* 5 1111.95)
                notes (fn [marks]
                        (let [new (ask "/section" (assoc body :line line :marks marks :no_heights true :only true))
                              it  (ask "/find" (merge draft (select-keys new [:points :closed :edit])))]
                          (is (= (:figures new) (:figures it)))
                          (:no_heights (:figures new))))]
            (is (nil? (notes [0 half])))
            (is (true? (notes [half (* 2 half)])))))

        (testing "a straight piece has the heights of the way at both ends"
          (with-redefs [peaks/heights (fn [places] (vec (repeat (count places) 800.0)))]
            (let [new (ask "/section" (assoc body :through [] :straight true))]
              (is (= #{500.0} (set (map #(nth % 2) (:line new)))))
              (is (= [nil nil true nil] (map #(nth % 2 nil) (:points new)))))))
        (testing "what is refused"
          (doseq [[why wrong] {"no line"          {:line nil}
                               "a place only"     {:line [[7 46] [7 46.1]]}
                               "a kind unknown"   {:line [[7 46 1 99] [7 46.1 1 99]]}
                               "one mark"         {:marks [5]}
                               "marks in words"   {:marks ["a" "b"]}
                               "the same place"   {:marks [500 501]}
                               "a line too long"  {:line (mapv #(vector 7 (+ 46 (* 1e-5 %)) 1 0) (range 60001))}
                               "a name too long"  {:edit (apply str (repeat 81 "x"))}
                               "too many points"  {:through (repeat 60 [7.05 46.05])}}]
            (is (= 400 (first (send :post "/section" (merge body wrong)))) why)))
        (testing "roads that aren't here"
          (with-redefs [routing/missing (fn [ps] (when (some #(> (first %) 7.5) ps) ["E5_N45"])) routing/offer vec]
            (is (= {:need ["E5_N45"]} (ask "/section" (assoc body :edit "before" :through [[8.0 46.05]]))))
            (with-redefs [routing/roads (constantly {"E5_N45" 2})]
              (is (= (:line way) (:line (ask "/find" (assoc draft :edit "before"))))
                  "the way before is known, whatever roads come now"))))))))

(deftest updating-a-saved-route
  (let [ds (temp-db) send (app ds)
        id     (:id (second (send :post "" (assoc draft :name "Hill"))))
        longer (assoc draft :sport "hike" :points [[7.0 46.0] [7.0 46.2]])
        path   (str "/saved/" id)]
    (db/mark-route-sent! ds id {:garmin_course_id 77 :garmin_sent_at "2027-01-01T10:00:00Z"})
    (db/share-route! ds id "code" {:picture (byte-array [1]) :backdrop (byte-array [2])})
    (is (nil? (:changed_at (first (:routes (second (send :get "")))))))
    (with-redefs [push/garmin-route! (fn [& _] (throw (ex-info "sent" {})))
                  push/coros-route!  (fn [& _] (throw (ex-info "sent" {})))]
      (let [[status {:keys [routes]}] (send :put path longer) [r & more] routes]
        (is (= 200 status))
        (is (empty? more) "no second one")
        (is (= [id "Hill" "hike"] ((juxt :id :name :sport) r)))
        (is (string? (:changed_at r)))
        (is (< (abs (- 22239 (get-in r [:figures :distance]))) 1) "0.2° of a meridian")))
    (is (= [[7.0 46.0] [7.0 46.2]] (:points (second (send :get path)))))
    (is (= 77 (:garmin_course_id (first (db/routes ds id)))) "the next send replaces the course")
    (is (= {:picture nil :backdrop nil} (select-keys (db/shared-route ds "code") [:picture :backdrop]))
        "the link stays, without pictures of the old way")
    (testing "what isn't there, or isn't a route"
      (is (= 404 (first ((app (temp-db)) :put path longer))))
      (is (= 404 (first (send :put "/saved/x" longer))))
      (is (= 400 (first (send :put path (assoc longer :points [[7 46]]))))))))

(deftest a-mark-away-from-the-roads
  (let [near 7.01] ; the only road is 770 m east of the straight line
    (with-redefs [routing/answer (fn [profile setting points]
                                   (straight profile setting (map (fn [[_ y]] [near y]) points)))
                  peaks/heights  (fn [places] (vec (repeat (count places) 500.0)))]
      (let [line (vec (for [i (range 11)] [7.0 (+ 46 (* 0.01 i)) 500.0 3]))
            d    (assoc draft :points [[7.0 46.0] [7.0 46.1 true]])
            new  (:line (second ((app (temp-db)) :post "/section" (assoc d :line line :marks [2224 8896] :through []))))
            side (fn [[x]] (> x 7.005))
            over (filter (fn [[a b]] (not= (side a) (side b))) (partition 2 1 new))]
        (is (some #(= near (first %)) new))
        (is (= 2 (count over)) "there and back")
        (is (every? (fn [[_ [_ _ _ kind]]] (= 3 kind)) over) "as the straight lines they are")
        (is (every? #(< (route/metres (first %) (second %)) 300) over) "with points to see heights between")))))

(deftest updating-with-the-way-on-the-map
  (with-redefs [routing/answer (bent (atom 0))]
    (let [ds    (temp-db) send (app ds)
          id    (:id (second (send :post "" (assoc draft :name "x"))))
          path  (str "/saved/" id)
          old   (second (send :get path))
          named #(assoc draft :edit (draft/saved-edit %))
          line  [[7.0 46.0 500.0 0] [7.02 46.05 500.0 0] [7.0 46.1 500.0 0]]
          anew! (fn [] (reset! @#'routes/edited []) (reset! @#'routes/found {}))]
      (anew!)
      (send :put path (assoc draft :line line :edit "a section"))
      (let [new (second (send :get path))]
        (is (= line (:line new)) "what the page shows is saved, whatever the server still knows")
        (is (= (:line old) (:line (second (send :post "/find" (named old))))) "the way before can be gone back to")
        (anew!)
        (is (= line (:line (second (send :post "/find" (named new))))) "the saved way is found again after a restart")
        (is (not= line (:line (second (send :post "/find" (named old))))) "but not under its earlier name")
        (is (not= line (:line (second (send :post "/find" (assoc (named new) :sport "hike")))))))
      (testing "pictures go to the link there is, for the way they show"
        (let [changed (:changed_at (second (send :get path)))
              jpeg    (.encodeToString (java.util.Base64/getEncoder)
                                       (byte-array (map unchecked-byte [0xff 0xd8 0xff 1])))
              put     #(first (send :put (str path "/share") {:picture jpeg :changed_at %}))]
          (is (= 200 (put changed)))
          (is (empty? (db/shared-codes ds)) "no link comes back")
          (db/share-route! ds id "code" {})
          (put "2026-01-01T00:00:00Z")
          (is (nil? (:picture (db/shared-route ds "code"))) "of an earlier way")
          (put changed)
          (is (= 4 (count (:picture (db/shared-route ds "code"))))))))))

(deftest back-to-the-saved-way
  (with-redefs [routing/answer (bent (atom 0))]
    (let [send  (app (temp-db))
          r     (second (send :get (str "/saved/" (:id (second (send :post "" (assoc draft :name "x")))))))
          saved (:line r) draft (assoc draft :edit (draft/saved-edit r))]
      (reset! @#'routes/found {}) ; the app was started anew
      (send :post "/section" (assoc draft :line saved :marks [3000 6000] :through [[7.05 46.05]]))
      (is (= saved (:line (second (send :post "/find" draft)))) "undoing the change gives the way that was saved"))))

;; ---------------------------------------------------------------------------
;; Parts without a path: the only path is the meridian 7.0

(defn- on-the-meridian [profile setting points] (straight profile setting (map (fn [[_ y]] [7.0 y]) points)))

(defn- grass
  "Blocks of level grass at 500 m with that path, and a wall of rock along 7.0015° if `steep`."
  [steep]
  (fn [n _ _]
    (let [column (fn [lon]
                   (long (Math/floor (* n (/ (first (terrain/world-px pathless/zoom 46.0 lon)) terrain/tile-size)))))
          path (column 7.0) wall (column 7.0015)]
      (fn [[bx _]]
        (let [xs (vec (for [_ (range n) x (range n)] (+ x (* n bx)))) each (fn [f] (map f xs))
              rock? #(and steep (<= wall % (+ 2 wall)))
              slopes (float-array (each #(if (rock? %) steep 0.0)))]
          {:h (float-array (each (constantly 500.0))) :steep slopes :real slopes
           :ground (byte-array (each #(if (rock? %) 2 0))) :flags (byte-array (each #(if (= path %) 4 0)))})))))

(def ^:private meadow "Some 310 m east of the path." [7.004 46.05])
(def ^:private hike (assoc draft :sport "hike" :points [[7.0 46.0] meadow]))
(def ^:private allowed route/allowed-at-first)
(defn- grounds [line] (map first (partition-by identity (map #(route/ground-of (nth % 3)) line))))

(deftest parts-without-a-path
  (let [loaded (atom 0) steep (atom nil)]
    (with-redefs [routing/answer on-the-meridian
                  ground-tiles/blocks (fn [& args] (swap! loaded inc) (apply (grass @steep) args))]
      (let [ds (temp-db) send (app ds) find #(second (send :post "/find" %))]
        (testing "off: the way along paths, and no ground is loaded"
          (is (= [1] (grounds (:line (find hike)))))
          (is (= [1] (grounds (:line (find (assoc draft :points (:points hike) :pathless allowed))))) "never by bike")
          (is (zero? @loaded)))
        (testing "on: along the path, then over the grass to the point"
          (let [{:keys [line figures blocked vias]} (find (assoc hike :pathless allowed))]
            (is (= [1 4] (grounds line)))
            (is (= meadow (vec (take 2 (peek line)))))
            (is (= [0 (dec (count line))] vias))
            (is (nil? blocked))
            (is (< 300 (get-in figures [:off_path :metres]) 360) "310 m, or a little slanted")
            (is (< (abs (- (last (:ground figures)) (get-in figures [:off_path :metres]))) 20) "the bar says the same"))
          (let [n @loaded asked-before (count @asked)]
            (find (assoc hike :pathless allowed))
            (is (= [n asked-before] [@loaded (count @asked)]) "the same again isn't worked out again")))
        (testing "a saved route keeps what it may cross, and its line; one without stays without"
          (let [id   (:id (second (send :post "" (assoc hike :pathless allowed :name "Wild"))))
                open #(second (send :get (str "/saved/" %)))
                r    (open id)]
            (is (= allowed (:pathless r)))
            (is (= [1 4] (grounds (:line r))))
            (is (= (:line r) (:line (find (assoc hike :pathless allowed :edit (draft/saved-edit r))))))
            (send :put (str "/saved/" id) (assoc hike :pathless (assoc allowed :slope 45)))
            (is (= 45 (:slope (:pathless (open id)))))
            (send :put (str "/saved/" id) hike)
            (is (nil? (:pathless (open id))))
            (is (= [1] (grounds (:line (open id)))))))
        (testing "a changed section crosses the same ground"
          (let [line (:line (find (assoc hike :points [[7.0 46.0] [7.0 46.1]] :pathless allowed)))
                new  (second (send :post "/section" (assoc hike :points [[7.0 46.0] [7.0 46.1]]
                                                           :pathless allowed :line line
                                                           :marks [4000 7000] :through [meadow])))]
            (is (= [1 4 1] (grounds (:line new))))
            (is (some #(= meadow (vec (take 2 %))) (:line new)))
            (testing "and its line can be sent back"
              (is (= 200 (first (send :post "/section" (assoc hike :points (:points new)
                                                              :pathless allowed :edit (:edit new)
                                                              :line (:line new) :marks [1000 2000] :only true))))))))
        (testing "a summit without a path"
          (area!)
          (peak! 1 7.004 46.05 500)
          (let [meridian (assoc hike :points [[7.0 46.0] [7.0 46.1]]) add #(:peak (second (send :post "/peak" %)))]
            (is (nil? (add meridian)))
            (is (= "P1" (:name (add (assoc meridian :pathless allowed)))))))
        (testing "something in the way: along paths as near as they go, and why"
          (reset! steep 60.0)
          (let [{:keys [line blocked]} (find (assoc hike :pathless (assoc allowed :slope 30)))]
            (is (= [1] (grounds line)))
            (is (= [["rock"]] (map #(map :why (:why %)) blocked)))
            (is (= 60 (Math/round (double (:steepest (first (:why (first blocked)))))))))
          (testing "no path near there at all: only why"
            (with-redefs [routing/answer (fn [& _] (throw (ex-info "no" {:kind :no-road})))]
              (let [answer (find (assoc hike :pathless (assoc allowed :slope 40) :points [[7.01 46.0] meadow]))]
                (is (= [4] (grounds (:line answer))) "where the ground leads straight there, that")))
            (reset! @#'routes/found {})
            (with-redefs [routing/answer (fn [& _] (throw (ex-info "no" {:kind :no-road})))]
              (let [answer (find (assoc hike :pathless (assoc allowed :slope 40)))]
                (is (nil? (:line answer)))
                (is (seq (:blocked answer)))))))
        (testing "a server that doesn't answer costs only the part without a path, and is asked again"
          (reset! steep nil)
          (let [d (assoc hike :pathless (assoc allowed :bush true))]
            (with-redefs [ground-tiles/blocks (fn [& _] (fn [_] (throw (java.io.IOException. "offline"))))]
              (let [{:keys [line blocked]} (find d)]
                (is (= [1] (grounds line)))
                (is (= "offline" (-> blocked first :why first :why)))))
            (is (= [1 4] (grounds (:line (find d)))))))
        (testing "not what a part may cross"
          (doseq [wrong [{:slope 89} {:slope "35"} {:climb 3} {:glacier 1}]]
            (is (= 400 (first (send :post "/find" (assoc hike :pathless (merge allowed wrong))))) (str wrong)))
          (is (= 400 (first (send :post "/find" (assoc hike :pathless {:slope 35}))))))))))
