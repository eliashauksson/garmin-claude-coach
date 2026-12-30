(ns coach.fuel-data-test
  "coach.fuel-data on a database with hand-written days."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.analysis :as analysis]
            [coach.api :as api]
            [coach.athlete :as athlete]
            [coach.athlete-chat :as athlete-chat]
            [coach.db :as db]
            [coach.eating :as eating]
            [coach.eating-data :as eating-data]
            [coach.fuel-data :as data]
            [coach.planner :as planner]
            [coach.season :as season]
            [next.jdbc :as jdbc]))

(def today "2027-05-05")
(defn- day [n] (season/add-days today n))

(defn- temp-ds [& [on?]]
  (let [f (java.io.File/createTempFile "coach-fuel" ".db")]
    (.deleteOnExit f)
    (let [ds (doto (db/datasource (.getPath f)) db/migrate!)]
      (db/set-state! ds :weight_kg 70)
      (when-not (false? on?) (eating-data/save-settings! ds {:on true}))
      ds)))

(defn- plan!
  "Plans a session and returns its id."
  [ds n session-id minutes & [status]]
  (jdbc/execute! ds ["INSERT INTO planned_workouts (date, slot, session_id, title, duration_min, status, created_at,
                      updated_at) VALUES (?, 'am', ?, ?, ?, ?, '', '')"
                     (day n) session-id session-id minutes (or status "planned")])
  (:id (first (db/query ds ["SELECT max(id) AS id FROM planned_workouts"]))))

(defn- done! "A run on day `n` and what was said about it." [ds id n minutes feedback]
  (db/upsert-activities! ds
                         [{:id id :date (day n) :start_time_local (str (day n) "T08:00:00") :sport "running"
                           :name "Run" :distance_m 20000.0 :moving_s (* 60 minutes) :duration_s (* 60 minutes)
                           :raw {}}])
  (when feedback (analysis/save-feedback! ds id feedback)))

(defmacro ^:private with-athlete [{:keys [eats race sport]} & body]
  `(with-redefs [athlete/eating (constantly ~eats) athlete/race (constantly ~race)
                 athlete/sport (constantly (or ~sport :running)) season/today (constantly today)]
     ~@body))

(deftest which-sessions-get-a-plan
  (let [ds (temp-ds) off (temp-ds false)
        long-run (plan! ds 2 "LONG" 150) short-run (plan! ds 1 "EASY" 60) skipped (plan! ds 3 "LONG" 150 "skipped")
        ticked (plan! ds 4 "LONG" 150 "done")
        gone (plan! ds -1 "LONG" 150)]
    (plan! off 2 "LONG" 150)
    (with-athlete {}
      (is (= [(day 2) (str "w" long-run)] ((juxt :date :key) (data/session-plan ds today long-run))))
      (is (= (repeat 5 nil) (map #(data/session-plan ds today %) [short-run skipped ticked gone 999])))
      (is (nil? (data/session-plan off today 1)) "switched off")
      (is (= long-run (:id (:next (data/page ds today)))) "the next one on the Eating page"))))

(deftest the-race-and-the-days-before
  (let [ds    (temp-ds)
        race  (fn [in goal] {:name "City Marathon" :date (day in) :goal_s goal :legs []})
        level (fn [n] (:title (nth (:days (eating-data/page ds today)) n)))
        carbs (fn [n] (:carbs (nth (:days (eating-data/page ds today)) n)))]
    (with-athlete {:race (race 14 12600)}
      (is (= ["City Marathon" 210.0 true] ((juxt :title :min :race) (data/race-plan ds today)))))
    (with-athlete {:race (race 15 12600)} (is (nil? (data/race-plan ds today)) "more than two weeks away"))
    (with-athlete {:race (race -1 12600)} (is (nil? (data/race-plan ds today))))
    (with-athlete {:race (race 3 nil)}
      (is (= {:no-time true :title "City Marathon" :date (day 3) :race true} (data/race-plan ds today))))
    (with-athlete {:race (race 3 12600)}
      (is (= [false true true false] (map #(= "Eat a lot more, for your race" (level %)) [0 1 2 3])))
      (is (= [560 700] (carbs 1) (carbs 2)
             (:args (first (:loading (data/race-plan ds today)))))
          "the day and the race plan say the same: 8 to 10 g for 70 kg")
      (is (= "Eat more today" (level 3)) "the race day counts, also when it isn't in the plan"))
    (with-athlete {:race (race 3 6000) :sport :cycling}
      (is (= [nil "A normal day of eating"] [(data/race-plan ds today) (level 2)])
          "a ride of 100 minutes needs no plan"))
    (with-athlete {:race (race 3 3000)} (is (= "A normal day of eating" (level 2)) "not for a short race"))
    (testing "a session on the race day gets the race's plan, and its time counts without a goal"
      (let [id (plan! ds 4 "RACE_SIM" 240)]
        (with-athlete {:race (race 4 nil)}
          (is (= [true 240 (str "race-" (day 4))] ((juxt :race :min :key) (data/session-plan ds today id))))
          (is (nil? (:next (data/page ds today))) "once on the page"))
        (with-athlete {:race (race 4 nil) :eats {:words_only true}}
          (is (= [nil "City Marathon"] ((juxt :next (comp :title :race)) (data/page ds today)))
              "also without amounts")))
      (testing "the weather tapped for one race isn't that of the next"
        (with-athlete {:race (race 4 12600)}
          (data/save! ds today {:weather {:key (str "race-" (day 4)) :weather "hot"}})
          (is (= "hot" (:weather (data/race-plan ds today))))
          (data/save! ds (day 5) {:weather {:key (str "race-" (day 8)) :weather "cool"}})
          (is (= [(str "race-" (day 8))] (map name (keys (db/state-json ds :fuel_weather)))) "the past one is dropped"))
        (with-athlete {:race (race 9 12600)} (is (= "mild" (:weather (data/race-plan ds today)))))))))

(deftest what-is-saved
  (let [ds (temp-ds) id (plan! ds 2 "LONG" 200) save (fn [m] (data/save! ds today m))
        plan (fn [] (data/session-plan ds today id))]
    (with-athlete {}
      (save {:usual 30})
      (is (= 30 (:g (first (:parts (plan))))))
      (save {:weather {:key (str "w" id) :weather "hot"}})
      (is (= ["hot" [500 800]] ((juxt :weather :ml) (plan))))
      (save {:test {:before 70 :after 69.4 :drunk 0 :minutes 60 :weather "hot"}})
      (is (= [[true 600] 30] [[(:tested (plan)) (second (:ml (plan)))] (:usual (data/page ds today))]))
      (is (= [[1 0.6]] (map (juxt :id :rate) (:tests (data/page ds today)))))
      (save {:remove_test 1})
      (is (= [] (:tests (data/page ds today))))
      (save {:usual nil})
      (is (nil? (:usual (data/page ds today))))
      (testing "through the route, and only in this athlete's own database"
        (let [put (fn [m] (:status ((:put (second (#'api/fuel-routes ds)))
                                    {:body (java.io.ByteArrayInputStream. (.getBytes (json/write-str m)))})))]
          (is (= 200 (put {:test {:before 70 :after 69 :drunk 0 :minutes 60 :weather "mild"} :usual 60})))
          (is (= [1 60] ((juxt (comp count :tests) :usual) (data/page ds today))))
          (is (= [0 nil] ((juxt (comp count :tests) :usual) (data/page (temp-ds) today))))
          (is (<= 400 (put {:usual 1000})))))
      (doseq [bad [{:usual 200} {:weather {:key "w1" :weather "snow"}} {:weather {:key "x" :weather "hot"}} {:restore 5}
                   {:test {:before 70 :after 69 :minutes 20 :weather "hot"}}]]
        (is (thrown? clojure.lang.ExceptionInfo (save bad)) bad)))))

(deftest it-learns-from-the-feedback
  (let [ds (temp-ds) id (plan! ds 2 "LONG" 200)
        ids (fn [] (set (map :id (mapcat (comp :items :pack) (:parts (data/session-plan ds today id))))))]
    (with-athlete {:eats {:way "everything" :fuels [{:name "Rice/ball: big" :when ["during"] :kind "bread" :sports []
                                                     :carbs_g 30}]}}
      (is (= #{"own:rice/ball: big"} (ids)))
      (done! ds 1 -3 150 {:fuel_items ["own:rice/ball: big"] :stomach "bad"})
      (is (not (contains? (ids) "own:rice/ball: big")))
      (data/save! ds today {:restore "own:rice/ball: big"})
      (is (= #{"own:rice/ball: big"} (ids)) "tapped back, also with a colon and a slash in its name")
      (Thread/sleep 5)
      (done! ds 1 -3 150 {:fuel_items ["own:rice/ball: big"] :stomach "bad"})
      (is (not (contains? (ids) "own:rice/ball: big")) "bad again on the same day")
      (data/save! ds today {:restore "own:rice/ball: big"})
      (testing "and a step more after two weeks with a good one"
        (data/save! ds (day -20) {:usual 30})
        (is (= 30 (:used (data/page ds today))))
        (data/save! ds (day -40) {:usual 30})
        (done! ds 2 -22 150 {:stomach "good"})
        (is (= 30 (:used (data/page ds today))) "up, and the bad one three days ago takes it back")
        (done! ds 3 -5 150 {:stomach "good"})
        (is (= 45 (:used (data/page ds today))) "twice up and once back")))
    (is (thrown? clojure.lang.ExceptionInfo (analysis/save-feedback! ds 2 {:stomach "fine"})))
    (is (= ["good" nil] ((juxt :stomach :fuel_items) (analysis/activity ds 2))))))

(deftest what-can-be-tapped
  (let [ds (temp-ds)]
    (done! ds 1 0 150 nil) (done! ds 2 0 60 nil)
    (let [choices (fn [id] (:fuel_choices (data/with-choices ds today (analysis/activity ds id))))]
      (with-athlete {}
        (is (some #{"gel"} (map :id (choices 1))))
        (is (nil? (choices 2)) "a short one")
        (eating-data/save-settings! ds {:on false})
        (is (nil? (choices 1))))
      (eating-data/save-settings! ds {:on true})
      (with-athlete {:eats {:words_only true}} (is (nil? (choices 1)))))))

(deftest the-overview-names-the-fuels
  (let [shape (get-in athlete-chat/schema ["properties" "summary" "properties" "eating" "properties" "fuels" "items"])]
    (is (= (set (keys (shape "properties"))) (set (shape "required"))))
    (is (= eating/fuel-ids (get-in athlete-chat/schema ["properties" "summary" "properties" "eating" "properties"
                                                        "fuel_avoid" "items" "enum"])))
    (doseq [id (shape "required")] (is (str/includes? athlete-chat/system-intro (str "`" id "`")) id))))

(deftest for-claude-and-the-page
  (let [ds (temp-ds) id (plan! ds 2 "LONG" 150)]
    (with-athlete {}
      (is (= [{:session "LONG" :date (day 2) :drink_ml_per_hour [400 650] :carbohydrate_g_per_hour [30]}]
             (map #(dissoc % :packed) (data/for-chat ds today))))
      (let [get (:get (second (#'api/fuel-routes ds)))
            answer (json/read-str (:body (get {:query-params {"session" (str id)}})) :key-fn keyword)]
        (is (= [(day 2) 150] ((juxt :date :min) (:plan answer))))))))

(deftest the-chat-and-the-planner-only-while-it-is-on
  (let [ds (temp-ds)]
    ;; the planner looks at the real day
    (done! ds 1 (dec (season/days-between today (season/today))) 150 {:rpe 5 :fuel_items ["gel"] :stomach "bad"})
    (with-redefs [athlete/eating (constantly nil) athlete/race (constantly nil) athlete/sport (constantly :running)]
      (let [recent (fn [] (first (:recent_activities (planner/context ds (season/monday (season/today))))))]
        (is (= ["bad" ["Gel"]] ((juxt :stomach :ate) (recent))))
        (eating-data/save-settings! ds {:on false})
        (is (= [5 nil nil] ((juxt :rpe :stomach :ate) (recent))) "switched off: the effort, not the food")))))

(deftest all-of-a-request-or-nothing
  (let [ds (temp-ds)]
    (with-athlete {}
      (data/save! ds today {:usual 45})
      (is (thrown? Exception
                   (data/save! ds today {:usual 60 :test {:before 700 :after 69 :minutes 60 :weather "mild"}})))
      (is (= 45 (:usual (data/page ds today)))))))

(deftest the-meals-and-the-plan-name-the-same-amount
  (let [ds (temp-ds)]
    (plan! ds 0 "LONG" 180)
    (with-athlete {}
      (data/save! ds today {:usual 45})
      (let [during (some #(when (= "during" (:id %)) (:session %))
                         (:meals (first (:days (eating-data/page ds today)))))]
        (is (= [45 45] (:per_hour during)))
        (is (= 45 (:g (first (:parts (:next (data/page ds today)))))))))
    (with-athlete {:race {:name "City Triathlon" :date today :goal_s 18000} :sport :triathlon}
      (is (= ["What to eat and drink in each part of the race is in its fuel and drink plan."]
             (some #(when (= "during" (:id %)) (map :text (:lines %)))
                   (:meals (first (:days (eating-data/page ds today))))))))))
