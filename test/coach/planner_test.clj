(ns coach.planner-test
  "The runs a planned week is checked against (coach.planner/lengths-before), from a made-up database."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.coach-chat :as coach-chat]
            [coach.db :as db]
            [coach.plan :as plan]
            [coach.planner :as planner]
            [coach.season :as season]
            [coach.test-helpers :as helpers]))

(def today "2027-01-14") ; a Thursday

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-planner" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- activity [id date sport mins]
  {:id id :date date :start_time_local (str date " 08:00:00") :sport sport :name "x" :moving_s (* 60 mins)
   :raw "{}" :fetched_at "x"})

(defn- session [date id mins]
  {:date date :slot "AM" :session_id id :title "t" :duration_min mins :distance_km 0 :intensity "Z2"
   :description "d" :reason "r" :goal "g" :blocks []})

(defn- propose! [ds monday & sessions]
  (let [id (plan/create-proposal! ds monday "test")]
    (plan/finish-proposal! ds id {:context {} :warnings [] :usage {}
                                  :response {:summary "s" :warnings [] :workouts (vec sessions)}})
    id))

(defn- lengths [ds k monday] (map (juxt :date :min) (sort-by :date (planner/lengths-before ds k monday))))
(defn- runs [ds monday] (lengths ds :run monday))

(deftest runs-before-test
  (with-redefs [plan/today (constantly today)]
    (let [ds (temp-ds)]
      (db/upsert-activities! ds [(activity 1 "2027-01-13" "running" 50)
                                 (activity 2 "2027-01-12" "trail_running" 61)
                                 (activity 3 "2027-01-11" "cycling" 180)
                                 (activity 4 "2026-12-01" "running" 100)])
      (testing "recorded runs only, no other sport and nothing over 30 days before the week"
        (is (= [["2027-01-12" 61] ["2027-01-13" 50]] (runs ds "2027-01-18"))))
      (testing "planned runs from today on; one before today that wasn't done, or a skipped one, doesn't count"
        (doseq [s [(session "2027-01-12" "GYM_UPPER" 40) (session "2027-01-10" "LONG" 120) (session today "EASY" 45)
                   (session "2027-01-16" "LONG" 67) (session "2027-01-17" "RACE_SIM" 200)
                   (session "2027-01-20" "LONG" 73)]]
          (plan/add-workout! ds s))
        (plan/update-workout! ds (plan/add-workout! ds (session "2027-01-15" "LONG" 90)) {:status "skipped"})
        (is (= [["2027-01-12" 61] ["2027-01-13" 50] [today 45] ["2027-01-16" 67]] (runs ds "2027-01-18"))))
      (testing "nothing of the checked week itself or later"
        (is (= [["2027-01-12" 61] ["2027-01-13" 50]] (runs ds "2027-01-11"))))
      (testing "the weeks planned before the checked one"
        (is (= [[today 45] ["2027-01-16" 67] ["2027-01-20" 73]] (drop 2 (runs ds "2027-01-25")))))
      (testing "a week with an open proposal counts with its pending sessions instead"
        (let [id (propose! ds "2027-01-18" (session "2027-01-21" "LONG" 70) (session "2027-01-22" "EASY" 40))]
          (is (= [[today 45] ["2027-01-16" 67] ["2027-01-21" 70] ["2027-01-22" 40]] (drop 2 (runs ds "2027-01-25"))))
          (plan/decide-item! ds id 0 "accepted" nil)
          (is (= [["2027-01-21" 70] ["2027-01-22" 40]] (drop 4 (runs ds "2027-01-25"))) "one accepted, one still open")
          (plan/decide-item! ds id 0 "rejected" nil)
          (plan/decide-item! ds id 1 "rejected" nil)
          (is (= [["2027-01-20" 73]] (drop 4 (runs ds "2027-01-25"))) "all decided: the planned sessions again"))
        (let [id (propose! ds "2027-01-18" (session "2027-01-21" "LONG" 70) (session "2027-01-22" "EASY" 40))]
          (plan/decide-item! ds id 1 "rejected" nil)
          (is (= [["2027-01-21" 70]] (drop 4 (runs ds "2027-01-25"))))
          (plan/decide-item! ds id 0 "rejected" nil)
          (is (= [["2027-01-20" 73]] (drop 4 (runs ds "2027-01-25"))) "all decided: the planned sessions again")))
      (testing "pending sessions before today don't count"
        (propose! ds "2027-01-11" (session "2027-01-13" "LONG" 90) (session "2027-01-15" "LONG" 65))
        (is (= [["2027-01-15" 65]] (drop 2 (runs ds "2027-01-18"))))))))

(deftest runs-before-edge-test
  (with-redefs [plan/today (constantly today)]
    (testing "a run marked done by hand counts with its planned time, one with a recording only once, one of 0 min not"
      (let [ds (temp-ds)]
        (plan/update-workout! ds (plan/add-workout! ds (session "2027-01-09" "LONG" 90)) {:status "done"})
        (plan/update-workout! ds (plan/add-workout! ds (session "2027-01-10" "LONG" 100)) {:status "done"})
        (db/upsert-activities! ds [(activity 1 "2027-01-10" "running" 60) (activity 2 "2027-01-08" "running" 0)])
        (is (= [["2027-01-09" 90] ["2027-01-10" 60]] (runs ds "2027-01-18")))))
    (testing "an undecided session of the past doesn't hide the week's planned runs"
      (let [ds (temp-ds)]
        (plan/add-workout! ds (session "2027-01-16" "LONG" 75))
        (propose! ds "2027-01-11" (session "2027-01-11" "GYM_UPPER" 40))
        (is (= [["2027-01-16" 75]] (runs ds "2027-01-18")))))
    (testing "today's undecided run counts until a run is recorded"
      (let [ds (temp-ds)]
        (propose! ds "2027-01-11" (session today "LONG" 90))
        (is (= [[today 90]] (runs ds "2027-01-18")))
        (db/upsert-activities! ds [(activity 1 today "running" 40)])
        (is (= [[today 40]] (runs ds "2027-01-18")))))))

(deftest finish-adjustment-test
  (with-redefs [plan/today (constantly today)
                claude/translate-soon! (constantly nil)]
    (let [ds       (temp-ds)
          next-id  (do (plan/add-workout! ds (session "2027-01-20" "EASY" 60))
                       (:id (first (plan/workouts ds "2027-01-20" "2027-01-20"))))
          change   (merge (session "2027-01-20" "EASY" 72) {:op "change" :workout_id next-id})
          warnings (fn [sent]
                     (let [id (plan/create-proposal! ds "2027-01-11" "test" {:kind "adjust" :scope-end "2027-01-24"})]
                       (#'planner/finish-adjustment! ds id sent "2027-01-24" {}
                                                     {:summary "s" :warnings [] :changes [change]} {})
                       (str (:warnings (plan/proposal ds id)))))]
      (db/upsert-activities! ds [(activity 1 "2027-01-10" "running" 60)])
      (is (re-find #"72 min, over the limit of 66" (warnings today)))
      (testing "a run planned for a day that has passed since the request was sent doesn't count"
        (plan/add-workout! ds (session "2027-01-13" "LONG" 90))
        (is (re-find #"72 min, over the limit of 66" (warnings "2027-01-13"))))
      (testing "a change for a day that has passed since is dropped"
        (let [id (plan/create-proposal! ds "2027-01-11" "test" {:kind "adjust" :scope-end "2027-01-24"})]
          (#'planner/finish-adjustment! ds id "2027-01-13" "2027-01-24" {}
                                        {:summary "s" :warnings [] :changes
                                         [change (merge (session "2027-01-13" "EASY" 90) {:op "add" :workout_id 0})]}
                                        {})
          (is (= ["2027-01-20"] (map :date (:items (plan/proposal ds id)))))))
      (testing "a run of an open weekly proposal counts"
        (propose! ds "2027-01-11" (session "2027-01-16" "LONG" 66))
        (is (not (re-find #"over the limit" (warnings today))))))))

(deftest validate-run-length-test
  (testing "a proposed week is checked against the runs before it, with the time of its blocks"
    (let [response {:summary "s" :warnings [] :targets {:run_min 60 :longest_run "" :quality ""}
                    :workouts [(assoc (session "2027-01-20" "EASY" 60)
                                      :blocks [{:label "Easy" :repeat 1
                                                :steps [{:kind "steady" :duration_s (* 60 67) :target "open"
                                                         :from "" :to "" :note ""}]}])]}
          warnings (fn [longest]
                     (str (:warnings (planner/validate "2027-01-18" response {}
                                                       {:runs [{:date "2027-01-10" :min longest}]}))))]
      (is (re-find #"2027-01-20 is 67 min, over the limit of 66 min" (warnings 60)))
      (is (not (re-find #"The run on" (warnings 61)))))))

(deftest context-longest-run-test
  (let [ds   (temp-ds)
        now  (season/today)
        next-monday (season/add-days (season/monday now) 7)
        longest #(:longest_run_last_30_days_min (planner/context ds next-monday))]
    (binding [athlete/*doc-file* (str (java.io.File/createTempFile "coach-planner" ".md"))]
      (is (not (contains? (planner/context ds next-monday) :longest_run_last_30_days_min)) "no run: left out")
      (db/upsert-activities! ds [(activity 1 (season/add-days now -3) "running" 62)
                                 (activity 2 (season/add-days now -45) "running" 100)])
      (is (= 62 (longest)))
      (testing "a run already planned before the target week counts"
        (plan/add-workout! ds (session now "EASY" 68))
        (is (= 68 (longest))))
      (testing "a run that is over 30 days old by the end of the week isn't the base"
        (db/upsert-activities! ds [(activity 3 (season/add-days next-monday -27) "running" 95)])
        (is (= 68 (longest))))
      (testing "without a later one it is"
        (let [ds (temp-ds)]
          (db/upsert-activities! ds [(activity 1 (season/add-days next-monday -27) "running" 95)])
          (is (= 95 (:longest_run_last_30_days_min (planner/context ds next-monday)))))))))

(deftest rides-before-test
  (with-redefs [plan/today (constantly today)]
    (let [ds    (temp-ds)
          rides #(lengths ds :ride %)]
      (db/upsert-activities! ds [(activity 1 "2027-01-11" "road_biking" 100)
                                 (activity 2 "2027-01-12" "e_bike_fitness" 240)
                                 (activity 3 "2027-01-13" "running" 50)])
      (plan/add-workout! ds (session "2027-01-12" "RIDE_LONG" 200)) ; ticked off by the e-bike ride
      (plan/add-workout! ds (session "2027-01-16" "RIDE_LONG" 120))
      (plan/add-workout! ds (session "2027-01-15" "EASY" 45))
      (is (= "done" (:status (first (plan/workouts ds "2027-01-12" "2027-01-12")))))
      (is (= [["2027-01-11" 100] ["2027-01-16" 120]] (rides "2027-01-18")) "no e-bike, no run")
      (testing "today's undecided ride counts until a ride is recorded, a run doesn't matter"
        (propose! ds "2027-01-11" (session today "RIDE" 90))
        (is (= [["2027-01-11" 100] [today 90]] (rides "2027-01-18")))
        (db/upsert-activities! ds [(activity 4 today "running" 40)])
        (is (= [["2027-01-11" 100] [today 90]] (rides "2027-01-18")))
        (db/upsert-activities! ds [(activity 5 today "cycling" 70)])
        (is (= [["2027-01-11" 100] [today 70] ["2027-01-16" 120]] (rides "2027-01-18"))
            "nothing undecided is left: the planned rides again")))))

(deftest week-summary-test
  (with-redefs [athlete/settings (constantly {:easy_hr_max 140})]
    (let [act  (fn [sport mins hr] {:sport sport :moving_s (* 60 mins) :avg_hr hr :distance_m 10000.0})
          acts [(act "running" 40 150) (act "cycling" 60 130) (act "road_biking" 180 150)
                (act "e_bike_fitness" 300 120)]
          runner  (planner/week-summary :running "2027-01-11" acts)
          cyclist (planner/week-summary :cycling "2027-01-11" acts)]
      (is (= {:ride_min 240 :rides 2 :longest_ride_min 180 :easy_pct 25 :run_min 40 :runs 1}
             (select-keys cyclist [:ride_min :rides :longest_ride_min :easy_pct :run_min :runs])) "without the e-bike")
      (is (= 0 (:easy_pct runner)))
      (is (= (dissoc cyclist :ride_min :rides :longest_ride_min :easy_pct) (dissoc runner :easy_pct))))))

(defn- answer [total longest & sessions]
  {:summary "s" :warnings [] :targets {total 200 longest "2 h" :quality "q"} :workouts (vec sessions)})

(deftest batch-answer-follows-its-request
  (with-redefs [plan/today (constantly today)
                claude/translate-soon! (constantly nil)]
    (let [ds     (temp-ds)
          done   (:done (get @claude/batch-handlers "week_plan"))
          result (fn [ctx response]
                   (let [id (plan/create-proposal! ds "2027-01-18" "test")]
                     (done ds {:id id :monday "2027-01-18" :ctx ctx} response {})
                     (plan/proposal ds id)))
          ride   (session "2027-01-20" "RIDE_THR" 131)
          bike   {:main_sport "cycling" :last_6_weeks [{:ride_min 150} {:ride_min 100}]}]
      (db/upsert-activities! ds [(activity 1 "2027-01-12" "cycling" 110)])
      (testing "asked for a cyclist, though the athlete is a runner by now"
        (with-redefs [athlete/sport (constantly :running)]
          (let [{:keys [status warnings]} (result bike (answer :ride_min :longest_ride ride))]
            (is (= "open" status))
            (is (some #(re-find #"The ride on 2027-01-20 is 131 min, over the limit of 130 min" %) warnings))
            (is (some #(re-find #"Riding time 131 min is more than \+20% over last week's 100 min" %) warnings)))))
      (testing "asked for a runner, though the athlete is a cyclist by now"
        (with-redefs [athlete/sport (constantly :cycling)]
          (is (thrown-with-msg? Exception #"Invalid plan" (result {} (answer :ride_min :longest_ride ride))))
          (is (= "open" (:status (result {} (answer :run_min :longest_run (session "2027-01-20" "THR" 50)))))))))))

(deftest cyclist-instructions-test
  (let [has? #(boolean (re-find (re-pattern %2) %1))]
    (testing "hard rides are steered by power or heart rate, not by pace"
      (doseq [text [(planner/system-intro :cycling) (planner/structure-message :cycling [])]]
        (is (has? text "`power` for tempo, threshold, intervals and race pace"))
        (is (not (has? text "`pace` when it is about a specific speed")))
        (is (not (has? text "\\{[a-z-]+\\}")) "every word is filled in")))
    (testing "Garmin never finds a cyclist's threshold HR, so a tested one in athlete.md ends the tests"
      (is (has? (planner/system-intro :cycling) "when athlete.md gives an LTHR tested on the bike"))
      (is (not (has? (planner/system-intro :running) "tested on the bike"))))))

(deftest cyclist-requests-test
  (let [ds       (temp-ds)
        now      (season/today)
        requests (atom {})]
    (with-redefs [athlete/sport          (constantly :cycling)
                  athlete/content        (constantly "# Kim Example")
                  athlete/settings       (constantly {})
                  claude/translate-soon! (constantly nil)
                  claude/request         (fn [opts]
                                           (swap! requests assoc (:task opts) opts)
                                           {:response {:reply "r" :adjust_note "" :summary "s" :warnings [] :changes []}
                                            :usage {}})]
      (db/upsert-activities! ds [(activity 1 (season/add-days now -3) "cycling" 90)
                                 (activity 2 (season/add-days now -2) "e_bike_fitness" 200)
                                 (activity 3 (season/add-days now -2) "running" 62)])
      (testing "the data names the sport and the longest ride"
        (let [ctx (planner/context ds (season/add-days (season/monday now) 7))]
          (is (= "cycling" (:main_sport ctx)))
          (is (= 90 (:longest_ride_last_30_days_min ctx)))
          (is (not (contains? ctx :longest_run_last_30_days_min)))))
      (testing "an adjustment and the chat get the cycling rules; the adjustment the ride sessions too"
        (planner/propose-adjustment! ds [] "tired")
        (helpers/until #(:adjust @requests))
        (coach-chat/chat ds [{:role "user" :text "How am I?"}])
        (doseq [task [:adjust :coach_chat]]
          (is (re-find #"(?m)^## CYCLING$" (:knowledge (task @requests))) (name task)))
        (is (= (planner/system-intro :cycling) (:system (:adjust @requests))))
        (is (= (planner/adjust-schema :cycling) (:schema (:adjust @requests))))))))
