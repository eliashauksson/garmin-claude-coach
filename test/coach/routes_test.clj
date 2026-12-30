(ns coach.routes-test
  "The route builder's API, with a made-up road network in place of the engine: every way is straight."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [coach.api :as api]
            [coach.context :as context]
            [coach.db :as db]
            [coach.peaks :as peaks]
            [coach.route :as route]
            [coach.routes :as routes]
            [coach.routing :as routing]
            [coach.season :as season]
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
    (reset! @#'routes/factors {})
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

(def ^:private draft {:sport "gravel" :pref 1 :flat false :closed false :points [[7.0 46.0] [7.0 46.1]]})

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
                         "unknown preference"    {:pref 7}}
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
                question (select-keys l [:sport :pref :flat :closed :points])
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
