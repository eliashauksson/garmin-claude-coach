(ns coach.gear-data-test
  "coach.gear-data on a database with hand-written activities; the kilometres are added by hand."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.api :as api]
            [coach.api.jobs :as jobs]
            [coach.auth :as auth]
            [coach.backup :as backup]
            [coach.coros-auth :as coros-auth]
            [coach.db :as db]
            [coach.garmin-mcp :as garmin-mcp]
            [coach.gear-data :as gear-data]
            [coach.paths :as paths]
            [coach.season :as season]
            [coach.test-helpers :as h]
            [next.jdbc :as jdbc]))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-gear" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (.getPath f)) db/migrate!)))

(defn- day [n] (season/add-days (season/today) n))

(defn- activity [id n sport km & [secs time]]
  {:id id :date (day n) :start_time_local (str (day n) "T" (or time "08:00:00")) :sport sport :name sport
   :distance_m (* 1000.0 km) :moving_s (or secs 3600) :raw {}})

(defn- overview [ds] (gear-data/overview ds (season/today)))
(defn- gear-named [ds name] (first (filter #(= name (:name %)) (:gear (overview ds)))))
(defn- part-of [ds name] (first (:parts (gear-named ds name))))
(defn- assigned [ds] (into {} (map (juxt :activity_id :gear_id)) (db/query ds ["SELECT * FROM activity_gear"])))

(defn- part-row!
  "A part as the database has it, in use since `n` days from today."
  [ds gear-id n & {:as columns}]
  (let [row (merge {:gear_id gear-id :item "chain" :started_at (str (day n) "T00:00:00")} columns)]
    (jdbc/execute! ds (into [(str "INSERT INTO gear_parts (" (str/join "," (map name (keys row))) ")"
                                  " VALUES (" (str/join "," (repeat (count row) "?")) ")")]
                            (vals row)))))

(deftest a-default-is-given-and-never-changes-older-activities
  (let [ds (temp-ds)]
    (db/upsert-activities! ds [(activity 1 -5 "road_biking" 100 7200) (activity 2 -4 "running" 10)
                               (activity 3 -3 "virtual_ride" 30) (activity 4 -20 "cycling" 50)])
    (gear-data/add! ds {:kind "bike" :name "Red" :use "road" :km 1000 :from (day -10) :default true})
    (is (= {1 1} (assigned ds)) "the ride since that day; not the run, the ride indoors or the older ride")
    (is (= [1100.0 2.0 true] ((juxt :km :hours :default) (gear-named ds "Red"))))
    (gear-data/add! ds {:kind "bike" :name "Blue" :use "gravel"})
    (is (= 0.0 (:km (gear-named ds "Blue"))))
    (db/upsert-activities! ds [(activity 5 0 "cycling" 40)])
    (is (= 1 (gear-data/assign-new! ds)))
    (testing "another default: old rides keep their bike"
      (gear-data/change! ds 2 {:default true})
      (db/upsert-activities! ds [(activity 6 0 "gravel_cycling" 25)])
      (gear-data/assign-new! ds)
      (is (= {1 1, 5 1, 6 2} (assigned ds)))
      (is (= [false true] (map :default (:gear (overview ds))))))
    (testing "a choice by hand moves the kilometres, leaves the default, and survives the next sync"
      (gear-data/choose! ds 5 2)
      (gear-data/choose! ds 6 nil)
      (is (= 0 (gear-data/assign-new! ds)))
      (is (= {1 1, 5 2, 6 nil} (assigned ds)))
      (is (= [1100.0 40.0] (map :km (:gear (overview ds)))))
      (is (= [false true] (map :default (:gear (overview ds)))))
      (is (= [2 nil] (map :gear_id (gear-data/with-gear ds [{:id 5} {:id 6}])))))
    (testing "only gear that fits"
      (gear-data/add! ds {:kind "shoes" :name "Shoe" :use "road"})
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"doesn't fit" (gear-data/choose! ds 5 3)))
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"doesn't fit" (gear-data/choose! ds 99 1)))
      (gear-data/choose! ds 3 1)
      (is (= 1130.0 (:km (gear-named ds "Red"))) "a ride indoors by hand"))
    (testing "retired: no default any more, the kilometres stay"
      (gear-data/change! ds 2 {:retired true})
      (is (= [40.0 true false] ((juxt :km :retired :default) (gear-named ds "Blue"))))
      (db/upsert-activities! ds [(activity 7 0 "cycling" 5)])
      (is (= 0 (gear-data/assign-new! ds)))
      (gear-data/change! ds 2 {:retired false})
      (is (false? (:retired (gear-named ds "Blue")))))
    (testing "deleted: its activities have none"
      (gear-data/delete! ds 1)
      (is (nil? (gear-named ds "Red")))
      (is (= {5 2, 6 nil} (assigned ds))))))

(deftest a-default-from-yesterday-still-holds-for-a-late-sync
  (let [ds (temp-ds)]
    (gear-data/add! ds {:kind "bike" :name "Old" :use "road" :default true})
    (jdbc/execute! ds ["UPDATE gear SET default_from = ?" (day -10)])
    (gear-data/add! ds {:kind "bike" :name "New" :use "road" :default true})
    (db/upsert-activities! ds [(activity 1 -1 "cycling" 10) (activity 2 0 "cycling" 10)])
    (gear-data/assign-new! ds)
    (is (= {1 1, 2 2} (assigned ds)))))

(deftest a-part-counts-from-its-start-to-its-end
  (let [ds (temp-ds)]
    (db/upsert-activities! ds [(activity 1 -9 "cycling" 100) (activity 2 -6 "cycling" 60) (activity 3 -2 "cycling" 25)])
    (gear-data/add! ds {:kind "bike" :name "Red" :use "road" :from (day -30)})
    (part-row! ds 1 -6 :base_km 500 :model "Eleven")
    (is (= 585.0 (:used (part-of ds "Red"))) "500 + 60 (on its first day) + 25")
    (testing "replaced: the new one starts at 0, the old count stays"
      (gear-data/replace! ds 1 {:worn true :model "Twelve"})
      (let [{:keys [used model before]} (part-of ds "Red")]
        (is (= [0.0 "Twelve"] [used model]))
        (is (= [{:used 585.0 :model "Eleven" :worn true :ended_on (day 0)}] before)))
      (db/upsert-activities! ds [(activity 4 0 "cycling" 12 3600 "23:59:59")])
      (gear-data/choose! ds 4 1)
      (is (= 12.0 (:used (part-of ds "Red"))))
      (is (= 585.0 (:used (first (:before (part-of ds "Red")))))))
    (testing "what was replaced can't be answered again (a second click)"
      (is (thrown? clojure.lang.ExceptionInfo (gear-data/replace! ds 1 {:worn true}))))))

(deftest checks-and-own-ranges
  (let [ds (temp-ds)
        look (fn [] ((juxt :state :due #(some-> (:next %) double Math/round)) (part-of ds "Red")))]
    (gear-data/add! ds {:kind "bike" :name "Red" :use "road"})
    (gear-data/add-part! ds 1 {:item "chain" :km 3150})
    (is (= ["check" true 3000] (look)))
    (gear-data/check! ds 1)
    (is (= ["check" false 3767] (look)) "3150 + 1850/3")
    (gear-data/change-part! ds 1 {:low 3200 :high 4000})
    (is (= ["ok" false 3433] (look)) "3150 + 850/3")
    (is (:own (part-of ds "Red")))
    (gear-data/change-part! ds 1 {:low nil :high nil})
    (is (= [3000 5000] ((juxt :low :high) (part-of ds "Red"))) "back to the app's")
    (doseq [bad [{:low 5 :high 5} {:low 0 :high 5} {:low 5} {:low "a" :high 6}]]
      (is (thrown? clojure.lang.ExceptionInfo (gear-data/change-part! ds 1 bad)) bad))))

(deftest only-worn-out-gear-with-the-same-use-teaches
  (let [ds    (temp-ds)
        rng   (fn [name] ((juxt :low :high) (part-of ds name)))
        worn! (fn [gear-id km model worn] (part-row! ds gear-id -9 :item "shoes" :model model :base_km km
                                                     :ended_at (str (day -8) "T00:00:00") :worn worn))]
    (doseq [[name use] [["Trail" "trail"] ["Road" "road"]]]
      (gear-data/add! ds {:kind "shoes" :name name :use use :model "Ridgeline 2" :km 100}))
    (is (= [600 800] (rng "Trail")))
    (is (= 100.0 (:used (part-of ds "Trail"))))
    (worn! 1 300 "ridgeline 2" 0)
    (is (= [600 800] (rng "Trail")) "lost, not worn out")
    (worn! 1 560 "ridgeline 2" 1)
    (worn! 1 520 "Ridgeline 2" 1)
    (is (= [490 650] (rng "Trail")) "572 km expected")
    (is (= [600 800] (rng "Road")) "another use")
    (is (= #{{:km 560.0 :same? true} {:km 520.0 :same? true}} (set (:learned (part-of ds "Trail")))))))

(deftest jobs-are-noted-again-and-again
  (let [ds  (temp-ds)
        job (fn [i] (get-in (overview ds) [:gear 0 :parts i]))]
    (gear-data/add! ds {:kind "bike" :name "Red" :use "road"})
    (gear-data/add-part! ds 1 {:item "sealant" :since (day -100)})
    (gear-data/add-part! ds 1 {:item "oil" :km 50})
    (gear-data/add-part! ds 1 {:name " Wash the bike " :job true})
    (is (= [100 90 "check" true] ((juxt :used :next :state :due) (job 0))))
    (is (= ["counting" false true] ((juxt :state :due :job) (job 1))))
    (is (= ["Wash the bike" nil true] ((juxt :name :item :job) (job 2))))
    (gear-data/replace! ds 2 {:worn true})
    (is (= [50.0 0.0 false] (let [j (last (get-in (overview ds) [:gear 0 :parts]))]
                            [(:used (first (:before j))) (:used j) (:worn (first (:before j)))]))
        "a job doesn't wear out")
    (testing "a job of the athlete's own can count days"
      (gear-data/change-part! ds 3 {:low 14 :high 28 :unit "days"})
      (is (= ["days" 0 14.0] ((juxt :unit :used :next)
                                 (first (filter :name (get-in (overview ds) [:gear 0 :parts])))))))
    (testing "what can't be added"
      (doseq [bad [{:item "shoes"} {:item "wings"} {:name " "} {:item "chain" :km -1} {:item "sealant" :since (day 1)}
                   {:item "sealant" :since "yesterday"}]]
        (is (thrown? clojure.lang.ExceptionInfo (gear-data/add-part! ds 1 bad)) bad)))))

(deftest retired-gear-asks-for-nothing
  (let [ds (temp-ds)]
    (gear-data/add! ds {:kind "shoes" :name "Old" :use "road" :km 900})
    (is (:due (part-of ds "Old")))
    (gear-data/change! ds 1 {:retired true})
    (is (not (:due (part-of ds "Old"))))
    (is (thrown? clojure.lang.ExceptionInfo (gear-data/delete-part! ds 1)) "a pair of shoes is its gear")))

(deftest each-sync-gives-new-activities-their-gear
  (doseq [[job start! connected] [["Garmin" #(jobs/run-job! % "sync" (constantly nil)) :garmin]
                                  ["COROS alone" jobs/run-coros-sync! :coros]]]
    (let [ds (temp-ds)]
      (gear-data/add! ds {:kind "bike" :name "Red" :use "road" :default true})
      (reset! jobs/sync-state {:running false})
      ;; the ride comes with the COROS part of either sync
      (with-redefs [auth/connected?            (constantly (= :garmin connected))
                    coros-auth/connected?      (constantly true)
                    garmin-mcp/start!          (constantly nil)
                    garmin-mcp/stop!           (constantly nil)
                    backup/daily!              (constantly nil)
                    paths/one-at-a-time        (fn [_ _ f] (f))
                    jobs/run-coros!            (fn [ds & _]
                                                 (db/upsert-activities! ds [(activity 1 0 "cycling" 40)])
                                                 {:ok true})
                    jobs/peaks-soon!           (constantly nil)
                    jobs/notes-soon!           (constantly nil)]
        (start! ds)
        (is (h/until #(not (:running @jobs/sync-state))) job))
      (is (= {1 1} (assigned ds)) job))))

(deftest an-older-database-gets-the-tables
  (let [ds (temp-ds)]
    (db/upsert-activities! ds [(activity 1 -1 "cycling" 10)])
    (doseq [table ["gear" "gear_parts" "activity_gear"]] (jdbc/execute! ds [(str "DROP TABLE " table)]))
    (let [before (db/query ds ["SELECT * FROM activities"])]
      (db/migrate! ds)
      (is (= before (db/query ds ["SELECT * FROM activities"])))
      (is (= {:gear [] :models #{}} (overview ds))))))

(deftest the-routes
  (let [ds   (temp-ds)
        app  (api/app ds)
        send (fn [method uri & [body]]
               (let [{:keys [status body]} (app (cond-> {:request-method method :uri uri
                                                         :headers {"host" "127.0.0.1:8080"}}
                                                  body (assoc :body (io/input-stream
                                                                     (.getBytes (json/write-str body) "UTF-8")))))]
                 [status (when (string? body) (json/read-str body :key-fn keyword))]))]
    (db/upsert-activities! ds [(activity 1 0 "running" 10)])
    (is (= [200 {:gear [] :models []}] (send :get "/api/gear")))
    (is (= [["Shoe" 10.0]] (->> (send :post "/api/gear" {:kind "shoes" :name "Shoe" :use "road" :default true})
                                second :gear (map (juxt :name :km)))))
    (is (= 1 (:gear_id (second (send :get "/api/activities/1")))))
    (is (= [1] (map :gear_id (second (send :get "/api/feedback/due")))))
    (is (= 0.0 (get-in (send :put "/api/activities/1/gear" {:gear_id nil}) [1 :gear 0 :km])))
    (is (= [400 {:error "Enter a name."}] (send :post "/api/gear" {:kind "bike" :name "" :use "road"})))
    (is (= 400 (first (send :post "/api/gear-parts/77/check"))))))
