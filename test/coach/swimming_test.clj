(ns coach.swimming-test
  "Plans for swimmers: the checks of a week, sets in metres on their way through the plan, what Claude gets, and the
  signals and readiness changes during the week. All data is made up."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.adapt :as adapt]
            [coach.api :as api]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.coach-chat :as coach-chat]
            [coach.db :as db]
            [coach.debrief :as debrief]
            [coach.plan :as plan]
            [coach.plan-rules :as rules]
            [coach.planner :as planner]
            [coach.push :as push]
            [coach.readiness :as readiness]
            [coach.season :as season]
            [coach.season-plan :as season-plan]
            [coach.test-helpers :as helpers]
            [coach.workout :as workout]))

(def today "2027-01-14") ; a Thursday

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-swimming" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- has? [ws s] (boolean (some #(str/includes? % s) ws)))

;; ---------------------------------------------------------------------------
;; The checks of a week

(def monday "2027-03-08")

(defn- w [day session mins & [slot]]
  {:date (season/add-days monday day) :slot (or slot "AM") :session_id session :duration_min mins})

(def ok-week ; 220 min of swimming in four swims, a rest day Mon
  [(w 1 "SWIM_THR" 50) (w 2 "GYM_UPPER" 40) (w 3 "SWIM_EASY" 60) (w 4 "SWIM_REC" 40) (w 5 "SWIM_LONG" 70)])

(def opts {:sport :swimming :phase "Base" :full-week? true :prev {:swim_min 200}
           :runs [] :swims [{:date "2027-03-06" :min 60}]})

(defn- check [ws & [more]] (rules/check-week monday ws (merge opts more)))

(deftest sound-week-test
  (is (= [] (check ok-week)))
  (testing "a recovery swim alone is a rest day, an easy swim isn't"
    (let [busy (conj ok-week (w 6 "GYM_MAINT" 20))]
      (is (= [] (check (conj busy (w 0 "SWIM_REC" 20)) {:prev nil})))
      (is (= ["No rest day (Load & recovery: at least one a week; a recovery swim or run alone counts)."]
             (check (conj busy (w 0 "SWIM_EASY" 20) (w 4 "SWIM_EASY" 20 "PM")) {:prev nil})))))
  (testing "days in a row, strength, 48 h after the legs, Transition, the race"
    (is (has? (check (conj ok-week (w 6 "SWIM_VO2" 40))) "consecutive"))
    (is (has? (check (conj ok-week (w 6 "SWIM_CSS_TEST" 40))) "consecutive"))
    (is (has? (check (remove #(= "GYM_UPPER" (:session_id %)) ok-week)) "No strength session"))
    (is (has? (check (conj ok-week (w 0 "GYM_LOWER" 40))) "GYM_LOWER on 2027-03-08 is less than 48 h before SWIM_THR"))
    (is (has? (check ok-week {:phase "Transition"}) "No hard sessions in Transition"))
    (is (has? (check (conj ok-week (w 0 "GYM_LOWER" 40)) {:race-date "2027-03-14"}) "in the final 10 days"))))

(deftest hard-sessions-test
  (let [two   (conj ok-week (w 3 "SWIM_VO2" 40 "PM"))
        three (conj two (w 5 "SWIM_CSS_TEST" 40 "PM"))
        n     (fn [ws settings] (filter #(str/includes? % "hard sessions; the limit") (check ws {:settings settings})))]
    (testing "one a week before the CSS test, two after it; the test is one of them"
      (is (= [] (n ok-week {})))
      (is (= ["2 hard sessions; the limit is 1 a week until the CSS test (Swimming: Replaces in GENERAL)."] (n two {})))
      (is (= [] (n two {:aet_tested 1})))
      (is (= ["3 hard sessions; the limit is 2 a week (Intensity distribution)."] (n three {:aet_tested 1}))))
    (testing "ADS never says anything, not even with thresholds that would"
      (let [settings {:aet_tested 1 :lt_hr 170 :easy_hr_max 130}]
        (is (= [] (check ok-week {:settings settings})))
        (is (has? (rules/check-week monday [(w 1 "THR" 50)] {:sport :running :settings settings}) "AeT-LT gap"))))))

(deftest weekly-time-test
  (let [over? (fn [prev & [settings]] (has? (check ok-week {:prev prev :settings settings}) "Swimming time 220 min"))]
    (testing "10% more at most, or the athlete's own limit"
      (is (= [false true] (map #(over? {:swim_min %}) [200 199])))
      (is (= [false true] (map #(over? {:swim_min %} {:run_increase_pct 15}) [192 191])))
      (is (= [false true] (map #(over? {:swim_min %} {:run_increase_pct 5}) [210 209]))))
    (testing "also back to a time held before a break, where a runner may add 20%"
      (is (over? {:swim_min 190 :peak_min 300}))
      (is (not (has? (rules/check-week monday [(w 1 "EASY" 220)] {:sport :running :prev {:run_min 190 :peak_min 300}})
                     "Running time")))))
  (testing "runs and rides aren't swimming time"
    (is (not (has? (check (conj ok-week (w 3 "EASY" 60 "PM") (w 4 "RIDE" 60 "PM"))) "Swimming time"))))
  (is (= ["Swimming time 220 min is more than +10% over last week's 150 min (Swimming: Progression)."]
         (check ok-week {:prev {:swim_min 150}})))
  (is (= [(str "Swimming time 220 min is more than +10% over the 150 min of the last week before recovery "
               "(Swimming: Progression).")]
         (check ok-week {:prev {:swim_min 150 :before-recovery? true}}))))

(deftest longer-than-the-month-before-test
  (let [over? (fn [before mins & [more]]
                (has? (check [(w 5 (:session more "SWIM_LONG") mins)] (merge {:swims [] :runs []} before more))
                      "The swim on 2027-03-13"))
        at    (fn [days mins] [{:date (season/add-days monday (- 5 days)) :min mins}])]
    (testing "15 min more than the longest swim of the 30 days before, every swim"
      (doseq [id ["SWIM_LONG" "SWIM_EASY" "SWIM_REC" "SWIM_THR"]]
        (is (= [false true] (map #(over? {:swims (at 10 45)} % {:session id}) [60 61])) id))
      (is (not (over? {:swims (at 10 40)} 60 {:session "SWIM_CSS_TEST"})) "but the CSS test, an hour with its rest")
      (is (= [true false] (map #(over? {:swims (at % 45)} 61) [30 31]))))
    (testing "a longer run says nothing about swims, nor a swim about runs"
      (is (over? {:swims (at 10 45) :runs (at 10 120)} 61))
      (is (has? (check [(w 5 "EASY" 60)] {:runs (at 10 40) :swims (at 10 90)}) "The run on 2027-03-13")))
    (testing "nothing on the day of the race, or without a swim before"
      (is (not (over? {:swims (at 10 45) :race-date "2027-03-13"} 100)))
      (is (not (over? {} 80))))
    (is (= (str "The swim on 2027-03-13 is 61 min, over the limit of 60 min: the longest swim of the 30 days before is "
                "45 min (Swimming: Replaces in GENERAL).")
           (first (filter #(str/starts-with? % "The swim on") (check [(w 5 "SWIM_EASY" 61)] {:swims (at 10 45)})))))))

(deftest longest-swim-test
  (let [over? (fn [ws & [settings]]
                (has? (rules/check-week monday ws {:sport :swimming :settings settings})
                      "min swim is over this week's limit of"))
        swims (fn [& mins] (map-indexed (fn [i m] (w (* 2 i) "SWIM_EASY" m)) mins))]
    (testing "one or two swims: 90 min, whatever their share of the week"
      (is (= [false true] (map #(over? (swims %)) [90 91])))
      (is (= [false true] (map #(over? (swims % 20)) [90 91]))))
    (testing "from three on also half of the endurance time"
      (is (= [false true] (map #(over? (swims % 30 30)) [60 61])))
      (is (= [false true] (map #(over? (swims % 75 75)) [90 91])))
      (is (not (over? [(w 1 "SWIM_REC" 25) (w 3 "SWIM_EASY" 25) (w 5 "SWIM_CSS_TEST" 60)])) "not the CSS test"))
    (testing "35% once that is more than 90 min; runs, rides and hikes count in the week's time"
      (is (= [false true] (map #(over? (conj (swims % 60 60) (w 1 "RIDE" (- 180 %)))) [105 106])))
      (is (over? (swims 105 60 60)))
      (is (= [false false true] (for [other [["EASY" 80] ["HIKE" 80] ["GYM_UPPER" 80]]]
                                  (over? (conj (swims 100 50 60) (w 1 (first other) (second other)))))))
      (is (= [false true] (map #(over? (conj (swims %) (w 1 "RIDE" (- 300 %)))) [105 106])) "with one swim too"))
    (testing "a run or a ride has no such limit"
      (is (not (over? [(w 1 "EASY" 120) (w 2 "RIDE" 200)]))))
    (is (= [(str "The 100 min swim is over this week's limit of 80 min: 90 min or 35% of the 160 min endurance time, "
                 "whichever is more, and from three swims on at most half of that time (Swimming: Replaces in GENERAL).")]
           (rules/check-week monday (swims 100 30 30) {:sport :swimming})))
    (testing "the athlete's own cap, for every swim"
      (doseq [id ["SWIM_LONG" "SWIM_EASY" "SWIM_THR" "SWIM_CSS_TEST"]]
        (is (= [false true] (map #(has? (rules/check-week monday [(w 1 id %)]
                                                          {:sport :swimming :settings {:long_run_max_min 45}})
                                        (str "The " % " min swim is over your own cap of 45 min"))
                                 [45 46])) id)))))

;; ---------------------------------------------------------------------------
;; Sets and time through the plan

(defn- activity [id date sport mins & {:as more}]
  (merge {:id id :date date :start_time_local (str date " 08:00:00") :sport sport :name "x" :moving_s (* 60 mins)
          :duration_s (* 60 mins) :raw "{}" :fetched_at "x"} more))

(defn- step [kind secs metres & [target from to]]
  {:kind kind :duration_s secs :distance_m metres :target (or target "open")
   :from (or from "") :to (or to "") :note ""})

(def sets ; 400 m, 8 x 200 m with 30 s rest, 200 m: 2200 m in 45:36
  [{:label "Warm-up" :repeat 1 :steps [(step "warmup" 480 400)]}
   {:label "Main set" :repeat 8 :steps [(step "work" 222 200 "swim_pace" "1:49" "1:53") (step "recovery" 30 0)]}
   {:label "Cool-down" :repeat 1 :steps [(step "cooldown" 240 200)]}])

(defn- session [date id mins & [blocks]]
  {:date date :slot "AM" :session_id id :title "t" :duration_min mins :distance_km 0 :intensity "Z2"
   :description "d" :reason "r" :goal "g" :blocks (or blocks [])})

(defn- answer [& sessions]
  {:summary "s" :warnings [] :targets {:swim_min 200 :longest_swim "60 min" :quality "q"} :workouts (vec sessions)})

(def plain-step-keys ["kind" "duration_s" "target" "from" "to" "note"])

(deftest sets-in-the-answer-test
  (let [steps (fn [sport]
                (for [[schema list-key] [[(planner/response-schema sport) "workouts"]
                                         [(planner/adjust-schema sport) "changes"]
                                         [(#'planner/structure-schema sport) "workouts"]]]
                  (get-in schema ["properties" list-key "items" "properties" "blocks" "items" "properties" "steps"
                                  "items"])))]
    (testing "a swimmer's steps have metres and a pace per 100 m, in the week, the adjustment and the structure"
      (doseq [s (steps :swimming)]
        (is (= (conj plain-step-keys "distance_m") (get s "required")))
        (is (= {"type" "integer"} (get-in s ["properties" "distance_m"])))
        (is (= ["swim_pace" "hr" "power" "open"] (get-in s ["properties" "target" "enum"])))))
    (testing "the others' are as they were"
      (doseq [sport [:running :cycling :mountain]]
        (is (= (repeat 3 {"type" "object" "additionalProperties" false
                          "required" plain-step-keys
                          "properties" {"kind" {"type" "string" "enum" ["warmup" "steady" "work" "recovery" "cooldown"]}
                                        "duration_s" {"type" "integer"}
                                        "target" {"type" "string" "enum" ["hr" "pace" "power" "open"]}
                                        "from" {"type" "string"} "to" {"type" "string"} "note" {"type" "string"}}})
               (steps sport)) (name sport)))))
  (testing "a session's distance and time are those of its steps"
    (is (= [2.2 46] ((juxt :distance_km :duration_min)
                     (planner/with-block-time
                      {:session_id "SWIM_THR" :distance_km 9 :duration_min 99 :blocks sets}))))
    (is (= [9 99] ((juxt :distance_km :duration_min)
                   (planner/with-block-time {:session_id "SWIM_THR" :distance_km 9 :duration_min 99 :blocks []})))
        "without blocks"))
  (testing "a swimmer's run keeps its distance and has no metres in its steps, or it would be shown as a swim"
    (let [run (planner/with-block-time
               {:session_id "EASY" :distance_km 9
                :blocks [{:label "x" :repeat 1 :steps [(step "steady" 600 5000 "hr")]}]})]
      (is (= [9 10 0] [(:distance_km run) (:duration_min run) (get-in run [:blocks 0 :steps 0 :distance_m])]))
      (is (not (workout/swim? (:blocks run)))))))

(deftest batch-answer-follows-its-request-test
  (with-redefs [plan/today             (constantly today)
                athlete/settings       (constantly {})
                claude/translate-soon! (constantly nil)]
    (let [ds     (temp-ds)
          done   (:done (get @claude/batch-handlers "week_plan"))
          result (fn [ctx response]
                   (let [id (plan/create-proposal! ds "2027-01-18" "test")]
                     (done ds {:id id :monday "2027-01-18" :ctx ctx} response {})
                     (plan/proposal ds id)))
          week   (answer (session "2027-01-20" "SWIM_THR" 40 sets))]
      (with-redefs [athlete/sport (constantly :running)]
        (let [p (result {:main_sport "swimming"} week)
              i (first (:items p))]
          (is (= ["open" 200 2.2 46] [(:status p) (get-in p [:response :targets :swim_min]) (:distance_km i)
                                      (:duration_min i)]))
          (is (= sets (:blocks i)) "metres and paces are stored")
          (plan/decide-item! ds (:id p) 0 "accepted" {:distance_km 2.4})
          (is (= [["SWIM_THR" 2.4 sets]] (map (juxt :session_id :distance_km :blocks)
                                              (plan/workouts ds "2027-01-18" "2027-01-24"))) "accepted with an edit")))
      (with-redefs [athlete/sport (constantly :swimming)]
        (is (thrown-with-msg? Exception #"Invalid plan" (result {} week)) "asked for a runner"))
      (testing "every step needs its metres, and a pace per km is none of a swimmer's targets"
        (doseq [bad [(update-in week [:workouts 0 :blocks 0 :steps 0] dissoc :distance_m)
                     (assoc-in week [:workouts 0 :blocks 0 :steps 0 :target] "pace")]]
          (is (thrown-with-msg? Exception #"Invalid plan" (result {:main_sport "swimming"} bad))))))))

(deftest adjustment-and-structure-answers-test
  (let [adjust (fn [sport blocks]
                 (planner/validate-adjustment
                  "2027-01-14" "2027-01-24"
                  {:summary "s" :warnings []
                   :changes [(assoc (session "2027-01-20" (if (= :swimming sport) "SWIM_THR" "EASY") 40 blocks)
                                    :op "add" :workout_id 0)]}
                  [] (constantly nil) (rules/before-week sport (constantly []))))]
    (with-redefs [athlete/settings (constantly {})]
      (is (= 2.2 (get-in (adjust :swimming sets) [:response :changes 0 :distance_km])))
      (is (thrown-with-msg? Exception #"Invalid adjustment" (adjust :running sets)) "swim_pace is a swimmer's")))
  (testing "the one-time structure of older sessions"
    (with-redefs [athlete/content        (constantly "# Kim Example")
                  claude/translate-soon! (constantly nil)]
      (let [filled (fn [sport]
                     (let [ds   (temp-ds)
                           id   (plan/add-workout! ds (dissoc (session "2027-01-20" "SWIM_THR" 40) :blocks))
                           seen (atom nil)]
                       (with-redefs [athlete/sport  (constantly sport)
                                     claude/request (fn [opts]
                                                      (reset! seen opts)
                                                      {:response
                                                       {:workouts [{:workout_id id :goal "g" :blocks sets}]}})]
                         (planner/structure! ds "2027-01-14")
                         [(str/includes? (str (:schema @seen)) "distance_m") (:blocks (plan/workout ds id))])))]
        (is (= [true sets] (filled :swimming)))
        (is (thrown-with-msg? Exception #"Invalid structure" (filled :running)))))))

(deftest whole-time-test
  (let [swim {:id 1 :date "2027-01-12" :sport "lap_swimming" :moving_s 1635 :duration_s 3000 :distance_m 1500.0}
        lake (assoc swim :id 2 :sport "open_water_swimming" :moving_s 3600 :duration_s 3660 :distance_m 3000.0)
        run  (assoc swim :id 3 :sport "running" :distance_m 5000.0)]
    (testing "planned against done, with the rests at the wall"
      (is (= [nil nil] (map #(plan/deviation {:session_id "SWIM_EASY" :duration_min 50} %)
                            [swim (assoc swim :sport "open_water_swimming")])))
      (is (= :short (plan/deviation {:session_id "SWIM_EASY" :duration_min 65} swim)))
      (is (= :short (plan/deviation {:session_id "EASY" :duration_min 50} run)) "a run with its moving time"))
    (testing "a swim in a pool or open water ticks a session off, a triathlon, a run or an unknown sport doesn't"
      (is (= ["done" "done" "missed" "missed" "missed"]
             (for [sport ["lap_swimming" "open_water_swimming" "triathlon" "running" nil]]
               (:status (first (plan/with-done [{:date "2027-01-12" :slot "AM" :session_id "SWIM_EASY"
                                                :status "planned"}]
                                               [(assoc swim :sport sport)] today)))))))
    (testing "the week's numbers"
      (with-redefs [athlete/settings (constantly {})]
        (let [week #(planner/week-summary % "2027-01-11" [swim lake run])]
          (is (= {:swim_min 111 :swims 2 :swim_km 4.5 :longest_swim_min 61 :runs 1 :run_min 27 :easy_pct nil}
                 (select-keys (week :swimming) [:swim_min :swims :swim_km :longest_swim_min :runs :run_min :easy_pct])))
          (doseq [sport [:running :cycling :mountain] k [:swim_min :swims :swim_km :longest_swim_min]]
            (is (not (contains? (week sport) k)) (str sport k))))))
    (testing "the sessions before a week: swims with the whole time, runs with the moving time"
      (with-redefs [plan/today (constantly today)]
        (let [ds (temp-ds)]
          (db/upsert-activities! ds [(merge (activity 1 "2027-01-12" "x" 1) swim)
                                     (merge (activity 3 "2027-01-13" "x" 1) run)])
          (plan/add-workout! ds (session "2027-01-16" "SWIM_LONG" 70))
          (let [before (rules/before-week :swimming #(planner/lengths-before ds % "2027-01-18"))]
            (is (= {:swims [50 70] :runs [27]} (update-vals (dissoc before :sport) #(sort (map :min %)))))
            (is (= 120 (rules/week-before-min before "2027-01-18")))))))
    (testing "the coach's note compares the same time and gives the pace without the rests, to a swimmer only"
      (let [ds (temp-ds)]
        (db/upsert-activities! ds [(merge (activity 1 "2027-01-12" "x" 1) swim)])
        (is (= [[50 "1:49"] [27 nil]]
               (for [sport [:swimming :running]]
                 (with-redefs [athlete/sport (constantly sport)]
                   ((juxt :minutes :pace_100m) (:activity (debrief/context ds swim)))))))))
    (testing "the calendar's list and the day page"
      (let [ds    (temp-ds)
            app   (api/app ds)
            times (fn [sport]
                    (with-redefs [athlete/sport (constantly sport)]
                      (vec (for [[uri k] [["/api/activities" identity] ["/api/day/2027-01-12" :activities]]
                                 a       (k (json/read-str (:body (app {:request-method :get :uri uri}))
                                                           :key-fn keyword))]
                             (some-> (:training_s a) long)))))]
        (db/upsert-activities! ds [(merge (activity 1 "2027-01-12" "x" 1) swim)
                                   (merge (activity 3 "2027-01-11" "x" 1) run {:date "2027-01-11"})])
        (is (= [3000 1635 3000] (times :swimming)))
        (is (= [nil nil nil] (times :running)))))
    (testing "Today's last activity and \"How did it go?\": a swim's whole time, a run's moving time"
      (let [ds   (temp-ds)
            app  (api/app ds)
            swim {:sport "lap_swimming" :duration_s 2820 :moving_s 2700}
            secs (fn [sport]
                   ;; without a key: the overview may ask Claude for the athlete's summary
                   (with-redefs [athlete/sport (constantly sport) claude/api-key? (constantly false)]
                     (vec (for [[uri k] [["/api/overview" :recent] ["/api/feedback/due" identity]]
                                a       (k (json/read-str (:body (app {:request-method :get :uri uri
                                                                       :query-string "date=2027-01-13"}))
                                                          :key-fn keyword))]
                            ;; as ui/active-secs reads it
                            (long (or (:training_s a) (:moving_s a) (:duration_s a)))))))]
        (db/upsert-activities! ds [(merge (activity 1 "2027-01-12" "x" 1) swim)
                                   (merge (activity 2 "2027-01-11" "x" 1) swim {:sport "running" :date "2027-01-11"})])
        (is (= [2820 2700 2820 2700] (secs :swimming)))
        (is (= [2700 2700 2700 2700] (secs :running)))))))

(deftest after-a-recovery-week-test
  (with-redefs [plan/today             (constantly today)
                athlete/settings       (constantly {})
                claude/translate-soon! (constantly nil)]
    (let [ds   (temp-ds)
          sid  (plan/create-season-plan! ds "2027-04-25" "2026-12-28" "m")
          time-of (fn [mins]
                    (let [id (plan/create-proposal! ds "2027-01-25" "test")]
                      (#'planner/finish-week! ds id "2027-01-25"
                                              {:main_sport "swimming" :last_6_weeks [{:swim_min 400}]}
                                              (answer (session "2027-01-27" "SWIM_EASY" mins)) {})
                      (first (filter #(str/starts-with? % "Swimming time") (:warnings (plan/proposal ds id))))))]
      (plan/finish-season-plan! ds sid {:response {:summary "s" :warnings []
                                                   :weeks (for [[m cutback] [["2027-01-11" false] ["2027-01-18" true]
                                                                             ["2027-01-25" false]]]
                                                            {:monday m :phase "Base" :tss 100 :cutback cutback})}})
      (db/upsert-activities! ds [(activity 1 "2027-01-12" "lap_swimming" 110 :duration_s 12000)])
      (plan/add-workout! ds (session "2027-01-20" "SWIM_EASY" 120))
      (is (nil? (time-of 220)) "10% over the last normal week, not over the recovery week")
      (is (= (str "Swimming time 221 min is more than +10% over the 200 min of the last week before recovery "
                  "(Swimming: Progression).")
             (time-of 221)) "also below the most of the recent weeks"))))

(deftest swims-stay-in-the-app-test
  (let [ds (temp-ds)
        id (plan/add-workout! ds (session (season/add-days (season/today) 2) "SWIM_EASY" 40))]
    (is (thrown-with-msg? Exception #"can't receive this kind of session" (push/garmin! ds id)))
    (is (thrown-with-msg? Exception #"can't receive this kind of session" (push/coros! ds id)))
    (is (= [:unsupported :unsupported] (map :reason (vals (push/info (plan/workout ds id))))))))

;; ---------------------------------------------------------------------------
;; What Claude gets

(deftest instructions-test
  (let [week (planner/system-intro :swimming) season (season-plan/system-intro :swimming)
        note (debrief/system-intro :swimming) structure (planner/structure-message :swimming [])]
    (doseq [s ["swimming coach" "`longest_swim_last_30_days_min`" "15 minutes longer" "targets.swim_min"
               "rests at the wall included" "`lthr` is a running threshold"
               "look at the previous and the target week first" "`plan_in_scope`" "`last_css_test`, when present"
               "except the CSS test"
               "8 weeks old" "`warnings`.\nUntil the CSS is tested" "sessions not listed are never planned"]]
      (is (str/includes? week s) s))
    (doseq [text [week structure] s ["written in sets" "multiple of the pool length" "`swim_pace` as min per 100 m"]]
      (is (str/includes? text s) s))
    (doseq [text [week season] s ["never judge a swim" "name no place and no water temperature" "OPEN WATER"
                                  "SWIMMING and its matching"]]
      (is (str/includes? text s) s))
    (is (str/includes? season "Swimming › By period"))
    (is (str/includes? note "judge a swim by heart rate"))
    (doseq [text [week season note structure]
            s ["running coach" "run_min" "`LT_TEST`" "AET_TEST" "pace as min/km" "lactate threshold HR the zones"
               "Running › By period"]]
      (is (not (str/includes? text s)) s))
    (doseq [sport [:running :cycling :mountain]
            text  [(planner/system-intro sport) (season-plan/system-intro sport) (debrief/system-intro sport)
                   (planner/structure-message sport [])]
            s     ["SWIM" "swim" "CSS" "distance_m" "100 m"]]
      (is (not (str/includes? text s)) (str sport s)))))

(deftest requests-test
  (let [now      (season/today)
        next-m   (season/add-days (season/monday now) 7)
        requests (atom {})
        filled   (fn []
                   (doto (temp-ds)
                     (db/upsert-activities! [(activity 1 (season/add-days now -3) "lap_swimming" 30 :moving_s 1635
                                                       :duration_s 3000 :distance_m 1500.0)
                                             (activity 2 (season/add-days now -2) "running" 62 :distance_m 9000.0)])
                     (plan/add-workout! (session now "EASY" 40))))]
    (with-redefs [athlete/content        (constantly "# Kim Example")
                  athlete/settings       (constantly {})
                  athlete/race           (constantly {:date (season/add-days now 60)})
                  claude/translate-soon! (constantly nil)
                  claude/request         (fn [opts]
                                           (swap! requests assoc (:task opts) opts)
                                           (when (= :season_plan (:task opts)) (throw (ex-info "stop" {})))
                                           {:response {:reply "r" :adjust_note "" :summary "s" :warnings [] :changes []}
                                            :usage {}})]
      (testing "a swimmer's data"
        (with-redefs [athlete/sport (constantly :swimming)]
          (let [ctx (planner/context (filled) next-m)]
            (is (= ["swimming" 50] ((juxt :main_sport :longest_swim_last_30_days_min) ctx)))
            (is (not (contains? ctx :longest_run_last_30_days_min)))
            (is (= #{[50 "1:49"] [62 nil]} (set (map (juxt :minutes :pace_100m) (:recent_activities ctx))))))))
      (testing "the last CSS test done, for a swimmer only and only while it isn't due again"
        (let [asked (fn [sport days status]
                      (let [ds (temp-ds)]
                        (plan/add-workout! ds (session (season/add-days now (- days)) "SWIM_CSS_TEST" 58))
                        (plan/update-workout! ds 1 {:status status})
                        (with-redefs [athlete/sport (constantly sport)] (:last_css_test (planner/context ds next-m)))))]
          (is (= [(season/add-days now -21) (season/add-days now -56) nil]
                 (map #(asked :swimming % "done") [21 56 57])))
          (is (= [nil nil] [(asked :swimming 21 "skipped") (asked :running 21 "done")]))))
      (testing "the week, the adjustment, the season plan and the chat of each sport"
        (doseq [[sport swimmer?] [[:swimming true] [:running false] [:cycling false] [:mountain false]]]
          (reset! requests {})
          (with-redefs [athlete/sport (constantly sport)]
            (let [ds (filled)]
              (planner/propose! ds next-m)
              (planner/propose-adjustment! ds [] "tired")
              (season-plan/draft! ds)
              (coach-chat/chat ds [{:role "user" :text "How am I?"}])
              (is (helpers/until #(= 4 (count @requests))))
              ;; the failures are stored before the stand-ins go
              (is (helpers/until #(empty? (db/query ds ["SELECT id FROM plan_proposals WHERE status = 'running'
                                                         UNION SELECT id FROM season_plans
                                                         WHERE status = 'running'"]))))))
          (doseq [[task {:keys [knowledge system messages schema]}] @requests
                  :let [data (str (vec messages))]]
            (testing (str sport task)
              (is (= swimmer? (boolean (re-find #"(?m)^## SWIMMING$" knowledge))))
              (is (= swimmer? (str/includes? data "swim_min")))
              (is (= (and swimmer? (not= :season_plan task)) (str/includes? data "pace_100m")))
              (when-not swimmer? (is (not (re-find #"SWIM_|swim_pace|distance_m" (str system schema))))))))))))

(deftest swims-are-not-compared-test
  (let [stream {:t (range 600) :hr (repeat 600 150)}
        blocks (fn [metres] [{:label "Main" :repeat 1 :steps [(step "work" 600 metres "hr" "120" "130")]}])]
    (testing "not even a swim's heart rate, which says little in the water"
      (is (nil? (debrief/steps-vs-actual (blocks 500) stream))))
    (testing "a run's is"
      (is (= ["high"] (map :verdict (debrief/steps-vs-actual (blocks 0) stream)))))))

;; ---------------------------------------------------------------------------
;; During the week

(deftest readiness-test
  (let [good    {:hrv_avg 55 :hrv_status "BALANCED" :rhr 52 :sleep_s 27000 :sleep_score 80 :readiness 70
                 :body_battery_high 80}
        changes (fn [sport bad & ids]
                  (map (juxt :from :to :slot)
                       (:changes (readiness/check [good (merge good bad)]
                                                  (map-indexed (fn [i id] {:id i :session_id id :slot "AM"}) ids)
                                                  {:hrv_low 46 :rhr_high 57} nil sport))))]
    (testing "low HRV: a key swim becomes an easy one, an easy one a recovery swim"
      (is (= (concat (for [id ["SWIM_LONG" "SWIM_THR" "SWIM_VO2" "SWIM_CSS_TEST"]] [id "SWIM_EASY" nil])
                     [["SWIM_EASY" "SWIM_REC" nil] ["EASY" "REC" nil]])
             (changes :swimming {:hrv_avg 40} "SWIM_LONG" "SWIM_THR" "SWIM_VO2" "SWIM_CSS_TEST" "SWIM_EASY" "SWIM_REC"
                      "EASY" "RIDE"))))
    (testing "both vitals bad: rest"
      (is (= [["SWIM_LONG" "REST" nil] ["SWIM_REC" "REST" nil]]
             (changes :swimming {:hrv_avg 40 :rhr 58} "SWIM_LONG" "SWIM_REC"))))
    (testing "bad sleep: to the evening"
      (is (= [["SWIM_EASY" nil "PM"] ["SWIM_THR" nil "PM"]]
             (changes :swimming {:sleep_s 18000} "SWIM_EASY" "SWIM_THR"))))
    (testing "a runner's easy swim, left from another main sport, stays"
      (is (= [] (changes :running {:hrv_avg 40} "SWIM_EASY"))))))

(deftest signals-test
  (let [calm    {:today today :acts [] :wellness [] :workouts [] :tsb 0 :phase "Base" :sport :swimming
                 :settings {:steady_hr 140}}
        message (fn [m id] (:message (first (filter #(= id (:id %)) (adapt/signals (merge calm m))))))
        done    (fn [id date session-id] {:id id :date date :session_id session-id :status "done" :activity_id id})
        fast    [(activity 1 "2027-01-11" "lap_swimming" 40 :avg_hr 150)]]
    (testing "easy swims too hard, only with a limit from the file"
      (is (= "1 easy swim this week averaged above 140 bpm (that's steady, not easy)"
             (message {:acts fast} :easy-too-hard)))
      (is (= "2 easy swims this week averaged above 140 bpm (that's steady, not easy)"
             (message {:acts (conj fast (activity 2 "2027-01-12" "open_water_swimming" 40 :avg_hr 150))}
                      :easy-too-hard)))
      (is (nil? (message {:acts fast :settings {}} :easy-too-hard))))
    (testing "without a plan long from 75 min of the whole time"
      (is (= [true false]
             (for [mins [74 75]]
               (some? (message {:acts [(activity 1 "2027-01-11" "lap_swimming" 40 :duration_s (* 60 mins) :avg_hr 150)]}
                               :easy-too-hard))))))
    (testing "effort, high and low"
      (is (= "RPE 9 on an easy/long swim (2027-01-13): fatigue signal"
             (message {:acts [(activity 3 "2027-01-13" "lap_swimming" 60 :rpe 9)]} :rpe-high)))
      (is (some? (message {:acts [(activity 1 "2027-01-11" "lap_swimming" 60 :rpe 3)
                                  (activity 2 "2027-01-13" "lap_swimming" 60 :rpe 2)]
                           :workouts [(done 1 "2027-01-11" "SWIM_THR") (done 2 "2027-01-13" "SWIM_VO2")]} :too-easy))))
    (testing "missed minutes in the water, without the run"
      (is (= "100 of 300 planned swimming minutes missed this week (> 30%): don't raise volume next week"
             (message {:workouts [{:id 1 :date "2027-01-11" :session_id "SWIM_EASY" :status "missed" :duration_min 100}
                                  {:id 2 :date "2027-01-13" :session_id "EASY" :status "missed" :duration_min 90}
                                  {:id 3 :date "2027-01-16" :session_id "SWIM_LONG" :status "planned"
                                   :duration_min 200}]}
                      :missed-volume))))
    (testing "swims have no drift and no efficiency"
      (is (nil? (message {:acts [(activity 1 "2027-01-11" "open_water_swimming" 100 :decoupling 11.0)]} :long-drift)))
      (is (nil? (message {:acts [(activity 1 "2026-12-05" "lap_swimming" 60 :ef 1.2)
                                 (activity 2 "2027-01-06" "lap_swimming" 60 :ef 1.3)]} :fitter))))
    (testing "and a runner's swims say nothing"
      (is (= [] (adapt/signals (assoc calm :sport :running
                                      :acts [(activity 1 "2027-01-13" "lap_swimming" 60 :avg_hr 170 :rpe 9)])))))))
