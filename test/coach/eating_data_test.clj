(ns coach.eating-data-test
  "coach.eating-data on a database with hand-written days, and what reaches the page, Today and Claude."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.api :as api]
            [coach.athlete :as athlete]
            [coach.athlete-chat :as athlete-chat]
            [coach.claude :as claude]
            [coach.coach-chat :as coach-chat]
            [coach.db :as db]
            [coach.eating :as eating]
            [coach.eating-data :as data]
            [coach.planner :as planner]
            [coach.recipes :as recipes]
            [coach.season :as season]
            [next.jdbc :as jdbc]))

(def today "2027-05-05")                          ; a Wednesday
(defn- day [n] (season/add-days today n))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-eating" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (.getPath f)) db/migrate!)))

(defn- plan! [ds n session-id minutes & [status]]
  (jdbc/execute! ds ["INSERT INTO planned_workouts (date, slot, session_id, title, duration_min, status, created_at,
                      updated_at) VALUES (?, 'am', ?, ?, ?, ?, '', '')"
                     (day n) session-id session-id minutes (or status "planned")]))

(defn- activity [id sport minutes]
  {:id id :date today :start_time_local (str today "T08:00:00") :sport sport :name sport
   :distance_m 10000.0 :moving_s (* 60 minutes) :duration_s (* 60 minutes) :raw {}})

(defn- weigh! [ds kg] (db/set-state! ds :weight_kg kg))
(defn- on! [ds] (data/save-settings! ds {:on true}))

(defmacro ^:private eats [eating & body]
  `(with-redefs [athlete/eating (constantly ~eating) athlete/sport (constantly :running)] ~@body))

(defn- minutes [ds] (map :minutes (:days (data/page ds today))))

(deftest off-until-switched-on
  (let [ds (temp-ds)]
    (plan! ds 0 "EASY" 60)
    (eats nil
      (is (= {:on false :grams true :recipes_on true} (data/page ds today)) "only the switches")
      (is (= [nil nil] [(data/today-card ds today) (data/for-chat ds today)]))
      (is (= {:on true :grams true :recipes_on true} (on! ds)))
      (is (= 7 (count (:days (data/page ds today)))))
      (is (= "Eat a bit more today" (:title (data/today-card ds today))))
      (is (= {:on true :grams false :recipes_on true} (data/save-settings! ds {:grams false}))
          "one switch leaves the other")
      (is (= {:on false :grams false :recipes_on true} (data/save-settings! ds {:on false}))))))

(deftest the-training-of-the-days
  (let [ds (temp-ds)]
    (on! ds)
    (plan! ds 0 "EASY" 60)
    (plan! ds 1 "LONG" 100 "skipped")
    (plan! ds 2 "THR" 55)
    (plan! ds 2 "OWN_GYM_EASY" 40)
    (plan! ds 3 "LONG" 100 "cancelled")
    (plan! ds 7 "RIDE_LONG" 300)
    (eats nil
      (is (= [60 0 95 0 0 0 0] (minutes ds)) "skipped and cancelled ones don't count, own ones do")
      (is (= "Eat a bit more, for tomorrow" (:title (last (:days (data/page ds today)))))
          "the last day knows the one after it")
      (testing "what was recorded counts with its real time, once"
        (db/upsert-activities! ds [(activity 1 "running" 95)])
        (is (= 95 (first (minutes ds)))))
      (testing "and so does what wasn't planned, but not yoga"
        (db/upsert-activities! ds [(activity 2 "cycling" 40) (activity 3 "yoga" 50)])
        (is (= 135 (first (minutes ds))))))))

(deftest what-was-done-counts-not-what-was-planned
  (let [ds   (temp-ds)
        kind (fn [] (name (:kind (first (:sessions (first (:days (data/page ds today))))))))]
    (on! ds)
    (plan! ds 0 "MTN_LONG" 180)
    (eats nil
      (is (= "mountain" (kind)))
      (doseq [[sport expected] [["running" "run"] ["stair_climbing" "mountain"]]]
        (db/upsert-activities! ds [(activity 1 sport 180)])
        (is (= [expected "MTN_LONG"] [(kind) (:title (first (:sessions (first (:days (data/page ds today))))))])
            sport)))))

(deftest without-a-plan
  (let [ds (temp-ds)]
    (on! ds)
    (db/upsert-activities! ds [(activity 1 "cycling" 130)])
    (eats nil
      (is (= [130 0 0 0 0 0 0] (minutes ds)))
      (is (= "ride" (name (:kind (first (:sessions (first (:days (data/page ds today)))))))) "its sport counts too"))))

(deftest when-amounts-are-shown
  (let [ds    (temp-ds)
        carbs (fn [] (:carbs (first (:days (data/page ds today)))))]
    (on! ds)
    (eats {:way "vegan" :avoid ["soy"]}
      (is (nil? (carbs)) "no weight")
      (weigh! ds 60)
      (is (= [180 300] (carbs)) "3 and 5 g for 60 kg")
      (is (= {:kg 60.0} (:weight (data/page ds today))))
      (data/save-settings! ds {:grams false})
      (is (nil? (carbs)) "switched off")
      (data/save-settings! ds {:grams true}))
    (eats {:way "vegan" :words_only true}
      (let [page (data/page ds today)]
        (is (= [nil nil true] [(carbs) (:weight page) (:words_only page)]))
        (is (not (str/includes? (json/write-str (:days page)) "amount")))))))

(deftest how-the-athlete-eats
  (eats {:way "vegan" :avoid ["soy"] :other ["celery"] :supplements ["B12"]}
    (is (= {:known true :label "Vegan" :avoid ["Soy"] :other ["celery"] :taken ["B12"] :fuels []}
           (dissoc (data/how) :note)))
    (testing "the Athlete page gets it, also while the suggestions are off"
      (let [ds  (temp-ds)
            get (some (fn [[path handlers]] (when (= "" path) (:get handlers))) (rest (api/athlete-routes ds)))]
        (with-redefs [claude/api-key? (constantly false)
                      athlete/status  (constantly {:exists true})]
          (is (re-find #"\"eats\":\{[^}]*\"label\":\"Vegan\"" (:body (get {})))))
        (on! ds)
        (testing "and the Eating page only what its meals need"
          (is (= [{:id "vegan" :known true} ["Soy"] ["celery"] nil]
                 ((juxt :way :avoid :other :taken) (data/page ds today))))))))
  (eats nil (is (false? (:known (data/how))) "the file doesn't say")))

(deftest supplements-follow-the-plan-and-the-race
  (let [ds    (temp-ds)
        names (fn [race] (with-redefs [athlete/race (constantly {:date race})]
                           (map :name (:supplements (data/page ds today)))))]
    (on! ds)
    (eats nil
      (plan! ds 7 "LONG" 120)
      (is (= [] (names nil)) "in May, and the long run is on the eighth day")
      (plan! ds 6 "LONG" 120)
      (is (= ["Gels or sports drink"] (names (day 15))))
      (is (= ["Gels or sports drink" "Caffeine"] (names (day 14)))))))

(deftest claude-in-the-chat
  (let [ds   (temp-ds)
        seen (atom nil)
        ask  (fn []
               (with-redefs [planner/context (fn [& _] {:readiness 1}) claude/principles (constantly "P")
                             season/today (constantly today)
                             claude/request (fn [opts] (reset! seen opts) {:response {:reply "Hi" :adjust_note ""}})]
                 (coach-chat/chat ds [{:role "user" :text "What should I eat?"}])
                 @seen))]
    (plan! ds 0 "RIDE_LONG_RP" 240)
    (weigh! ds 70)
    (eats {:way "vegan"}
      (testing "off: nothing about it in the request"
        (let [{:keys [system messages]} (ask)]
          (is (= coach-chat/system-intro system))
          (is (not (re-find #"eating|vegan" (second (first messages)))))))
      (on! ds)
      (testing "on: the numbers of the page, and the safety rules"
        (let [{:keys [system messages]} (ask)
              shown (first (:days (data/page ds today)))
              facts (second (re-find #"(?s)\n(\{.*\})\n" (second (first messages))))
              sent  (:eating (json/read-str facts :key-fn keyword))]
          (is (str/includes? system "Never give a calorie target"))
          (is (= "vegan" (:way_of_eating sent)))
          (is (= [(:carbs shown) (:protein shown)] ((juxt :carbohydrate_g :protein_g) (first (:days sent)))))
          (is (= [false false] ((juxt :words_only :athlete_file_unread) sent)))
          (is (= [[60 60]] (map :carbohydrate_g_per_hour (:during (first (:days sent)))))
              "where the fuel plan starts in 60 to 90"))))))

(deftest the-overview-names-how-the-athlete-eats
  (let [summary (get-in athlete-chat/schema ["properties" "summary"])
        shape   (get-in summary ["properties" "eating"])]
    (is (some #{"eating"} (summary "required")))
    (is (= (set (keys (shape "properties"))) (set (shape "required"))))
    (is (= (set (keys eating/avoid-labels)) (set (get-in shape ["properties" "avoid" "items" "enum"]))))
    (is (= (into #{""} (map :id) eating/ways) (set (get-in shape ["properties" "way" "enum"]))))
    (doseq [id (concat (map :id eating/ways) (shape "required"))]
      (is (str/includes? athlete-chat/system-intro id) (str "the rules name " id)))))

(deftest the-time-of-the-training
  (let [ds    (temp-ds)
        order (fn [n] (mapv :id (:meals (nth (:days (data/page ds today)) n))))
        am    ["breakfast" "during" "snack" "lunch" "dinner"]
        pm    ["breakfast" "lunch" "during" "snack" "dinner"]]
    (on! ds)
    (plan! ds 1 "THR" 60)
    (plan! ds 2 "THR" 60)
    (jdbc/execute! ds ["UPDATE planned_workouts SET slot = CASE date WHEN ? THEN 'PM' ELSE 'AM' END" (day 2)])
    (eats nil
      (is (= [am pm] [(order 1) (order 2)]) "planned")
      (doseq [[clock meals] [["T11:59:00" am] [" 12:00:00" pm] ["T18:30:00" pm]]]
        (db/upsert-activities! ds [(assoc (activity 1 "running" 90) :start_time_local (str today clock))])
        (is (= meals (order 0)) (str "recorded at" clock)))
      (is (= (repeat 6 1) (map (fn [[a b]] (- b a)) (partition 2 1 (map :turn (:days (data/page ds today))))))
          "each day starts with the next idea"))))

(deftest recipes-for-this-athlete
  (let [ds      (temp-ds)
        of      #(:recipes (data/page ds today))
        targets #(keep :target (mapcat :meals (:days (data/page ds today))))
        none    {:people 1 :marks []}]
    (eats {:way "vegetarian" :avoid ["nuts"]}
      (is (nil? (of)) "nothing while the suggestions are off")
      (on! ds)
      (weigh! ds 70)
      (is (= (assoc none :way "vegetarian" :avoid ["nuts"]) (of)))
      (is (= 28 (count (targets))) "four meals on seven days")
      (testing "people and marks are kept"
        (is (= {:people 3 :marks []} (data/save-recipe-settings! ds {:people 3})))
        (data/save-recipe-settings! ds {:id "tortilla" :mark "favourite"})
        (is (= {:people 3 :marks [["tofu-rice" "hidden"] ["tortilla" "favourite"]]}
               (data/save-recipe-settings! ds {:id "tofu-rice" :mark "hidden"})
               (select-keys (of) [:people :marks])))
        (is (= [["tortilla" "favourite"]] (:marks (data/save-recipe-settings! ds {:id "tofu-rice" :mark nil})))))
      (testing "nothing else is"
        (doseq [wrong [{:people 0} {:people 7} {:people "2"} {:id "nope" :mark "hidden"} {:id "tortilla" :mark "x"}]]
          (is (thrown? Exception (data/save-recipe-settings! ds wrong)) (pr-str wrong)))
        (is (= {:people 3 :marks [["tortilla" "favourite"]]} (data/recipe-settings ds))))
      (is (= none (data/recipe-settings (temp-ds))) "another athlete has their own")
      (testing "without amounts there is nothing to weigh for"
        (data/save-settings! ds {:grams false})
        (is (some? (of)))
        (is (empty? (targets)))
        (data/save-settings! ds {:grams true}))
      (is (false? (:recipes_on (data/save-settings! ds {:recipes_on false}))))
      (is (nil? (of)) "nothing without the switch")
      (data/save-settings! ds {:recipes_on true}))
    (eats {:way "vegetarian" :words_only true}
      (is (some? (of)))
      (is (empty? (targets)) "amounts are for a doctor to say"))
    (eats {:way "vegetarian" :pending true}
      (is (nil? (of)) "nobody knows of a new allergy"))))

(deftest recipes-over-http
  (let [ds  (temp-ds)
        put (some (fn [[path handlers]] (when (= "/recipes" path) (:put handlers))) (#'api/eating-routes ds))
        ask #(put {:body (java.io.ByteArrayInputStream. (.getBytes (json/write-str %)))})]
    (is (= {:people 2 :marks [["bircher" "hidden"]]}
           (do (ask {:people 2}) (ask {:id "bircher" :mark "hidden"}) (data/recipe-settings ds))))
    (is (<= 400 (:status (ask {:people 9}))))
    (testing "half a request changes nothing"
      (is (<= 400 (:status (ask {:people 6 :id "no-such-recipe" :mark "hidden"}))))
      (is (= 2 (:people (data/recipe-settings ds)))))
    (testing "taps at the same time"
      (let [all (map :id recipes/recipes)]
        (run! deref (mapv #(future (data/save-recipe-settings! ds {:id % :mark "favourite"})) all))
        (is (= (set all) (set (map first (:marks (data/recipe-settings ds))))))
        (run! #(data/save-recipe-settings! ds {:id % :mark nil}) (remove #{"bircher"} all))))
    (is (= [] (do (ask {:id "bircher" :mark nil}) (:marks (data/recipe-settings ds)))))))
