(ns coach.planner-test
  "The runs a planned week is checked against (coach.planner/runs-before), from a made-up database."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.db :as db]
            [coach.plan :as plan]
            [coach.planner :as planner]
            [coach.season :as season]))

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

(defn- runs [ds monday] (map (juxt :date :min) (sort-by :date (planner/runs-before ds monday))))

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
                     (str (:warnings (planner/validate "2027-01-18" response {} [{:date "2027-01-10" :min longest}]))))]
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
