(ns coach.season-plan-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.analysis]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.db]
            [coach.plan]
            [coach.planner]
            [coach.season]
            [coach.season-plan :as sp]
            [coach.test-helpers :as helpers]))

(deftest mondays-test
  (testing "from the current week to race week, inclusive"
    (let [ms (sp/mondays "2026-10-26" "2027-03-28")]
      (is (= "2026-10-26" (first ms)))
      (is (= "2027-03-22" (last ms)))
      (is (= 22 (count ms)))))
  (is (= ["2027-03-22"] (sp/mondays "2027-03-22" "2027-03-28"))))

(deftest weekly-tss-test
  (is (= {"2026-10-26" 150 "2026-10-19" 40}
         (sp/weekly-tss [{:date "2026-10-27" :tss 100.4} {:date "2026-11-01" :tss 49.8}
                         {:date "2026-10-19" :tss 40} {:date "2026-10-20" :tss nil}]))))

(defn- wk [monday phase tss] {:monday monday :phase phase :tss tss :cutback false :focus "x"})

(deftest validate-test
  (let [ctx  {:weeks_to_plan ["2027-03-29" "2027-04-05"]}
        good {:summary "s" :warnings [] :weeks [(wk "2027-03-29" "Taper" 200) (wk "2027-04-05" "Race week" 450)]}]
    (is (= good (sp/validate good ctx)))
    (testing "a missing or extra week is rejected"
      (is (thrown? Exception (sp/validate (update good :weeks pop) ctx)))
      (is (thrown? Exception (sp/validate (update good :weeks conj (wk "2027-04-12" "Race week" 1)) ctx))))
    (testing "unknown phases and negative TSS are rejected"
      (is (thrown? Exception (sp/validate (assoc-in good [:weeks 0 :phase] "Peak") ctx)))
      (is (thrown? Exception (sp/validate (assoc-in good [:weeks 0 :tss] -5) ctx))))
    (testing "a block without a race has no taper and no race week"
      (let [block (fn [phase] {:summary "s" :warnings [] :weeks [(wk "2027-03-29" "Base" 200)
                                                                 (wk "2027-04-05" phase 200)]})]
        (doseq [phase ["Taper" "Race week"]]
          (is (= (block phase) (sp/validate (block phase) ctx)) phase)
          (is (thrown? Exception (sp/validate (block phase) (assoc ctx :ongoing true))) phase))
        (doseq [phase ["Transition" "Base" "Specific"]]
          (is (= (block phase) (sp/validate (block phase) (assoc ctx :ongoing true))) phase))))))

(deftest target-test
  (doseq [[race target] [[{:date "2027-04-11" :ongoing false} {:race-date "2027-04-11"}]
                         [{:date nil :ongoing true} {:ongoing true}]
                         [{:date "2027-04-11" :ongoing true} {:race-date "2027-04-11"}]]]
    (with-redefs [athlete/race (constantly race)]
      (is (= target (sp/target!)))))
  (with-redefs [athlete/race (constantly {:date nil :ongoing false})]
    (is (= :no-target (try (sp/target!) (catch Exception e (:type (ex-data e))))))))

(deftest ongoing-instructions-test
  (let [phases #(get-in (sp/response-schema %) ["properties" "weeks" "items" "properties" "phase" "enum"])
        race   (sp/system-intro :running)
        block  (sp/system-intro :running true)]
    (is (= ["Transition" "Base" "Specific" "Taper" "Race week"] (phases nil)))
    (is (= ["Transition" "Base" "Specific"] (phases true)))
    (is (= [true false] (map #(str/includes? % "The last week is `Race week`") [race block])))
    (is (= [false true] (map #(str/includes? % "Draft the next block of 12 weeks") [race block])))
    (is (= [false true] (map #(str/includes? % "`current_block`, when present") [race block])))
    (is (not (re-find #"\{[a-z-]+\}" block)) "every placeholder has its word")))

(defn- temp-ds []
  (let [f (doto (java.io.File/createTempFile "coach-test" ".db") .deleteOnExit)]
    (doto (coach.db/datasource (.getPath f)) coach.db/migrate!)))

(defn- with-season!
  "A current season plan with race day `race` (default 28 Mar 2027); the weeks don't matter here."
  [ds & [race]]
  (let [id (coach.plan/create-season-plan! ds (or race "2027-03-28") "2026-10-26" "m")]
    (coach.plan/finish-season-plan! ds id {:response {:summary "s" :warnings [] :weeks []}})))

(defn- with-block!
  "A current 12-week block without a race from the Monday `start`. Returns its id."
  [ds start]
  (let [id   (coach.plan/create-season-plan! ds nil start "m")
        week #(assoc (wk (coach.season/add-days start (* 7 %)) "Base" (+ 100 %)) :cutback (= 3 (mod % 4)))]
    (coach.plan/finish-season-plan! ds id {:response {:summary "s" :warnings [] :weeks (mapv week (range 12))}})
    id))

(deftest block-storage-test
  (let [ds (temp-ds)
        a  (with-block! ds "2026-11-02")]
    (testing "no race date wherever a plan is read"
      (is (nil? (:race_date (coach.plan/latest-season-plan ds "ready"))))
      (is (= [nil true 12] ((juxt :race_date :ongoing (comp count :weeks)) (coach.plan/current-season ds)))))
    (coach.plan/delete-season-plan! ds)
    (is (= [[a nil]] (map (juxt :id :race_date) (coach.plan/season-backups ds))))
    (is (nil? (coach.plan/current-season ds)))
    (coach.plan/restore-season-plan! ds a)
    (is (= [nil true] ((juxt :race_date :ongoing) (coach.plan/current-season ds))))
    (testing "a plan with a race says nothing of ongoing"
      (coach.plan/finish-season-plan! ds (coach.plan/create-season-plan! ds "2027-03-28" "2026-10-26" "m")
                                      {:response {:summary "s" :warnings [] :weeks []}})
      (is (= {:race_date "2027-03-28" :weeks []} (coach.plan/current-season ds))))))

(deftest block-context-test
  (let [ds    (temp-ds)
        block #(sp/context ds % {:ongoing true})]
    (with-redefs [athlete/sport (constantly :running)]
      (testing "12 weeks, the current one first, and no race"
        (let [ctx (block "2026-11-05")]
          (is (= ["2026-11-02" "2027-01-18" 12] ((juxt first last count) (:weeks_to_plan ctx))))
          (is (true? (:ongoing ctx)))
          (is (not-any? #(contains? ctx %) [:race_date :days_to_race :current_block]))))
      (with-block! ds "2026-11-02")
      (testing "what is left of the current block, this week included"
        (is (= [{:monday "2027-01-04" :phase "Base" :tss 109 :cutback false}
                {:monday "2027-01-11" :phase "Base" :tss 110 :cutback false}
                {:monday "2027-01-18" :phase "Base" :tss 111 :cutback true}]
               (:current_block (block "2027-01-06"))))
        (is (= 1 (count (:current_block (block "2027-01-24")))))
        (is (not (contains? (block "2027-01-25") :current_block)) "nothing is left after it"))
      (testing "a redraft before its last three weeks is free to change them"
        (is (not-any? #(contains? (block %) :current_block) ["2026-11-16" "2027-01-03"])))
      (testing "never for a plan to a race"
        (is (= [:today :race_date :days_to_race :weeks_to_plan :load_today :last_12_weeks :this_week_so_far]
               (keys (sp/context ds "2027-01-06" {:race-date "2027-04-11"})))))
      (coach.plan/finish-season-plan! ds (coach.plan/create-season-plan! ds "2027-01-24" "2026-11-02" "m")
                                      {:response {:summary "s" :warnings []
                                                  :weeks [(wk "2027-01-04" "Taper" 90)
                                                          (wk "2027-01-18" "Race week" 200)]}})
      (testing "a plan to a race isn't a block to keep"
        (is (not (contains? (block "2027-01-06") :current_block)))))))

(deftest block-weeks-to-plan-test
  (let [ds (temp-ds)]
    (with-redefs [coach.plan/today (constantly "2026-11-02")]
      (with-block! ds "2026-11-02")
      ;; a day of weeks 9 to 13
      (is (= [["2027-01-04" "2027-01-11"] ["2027-01-11" "2027-01-18"] ["2027-01-18"] [] []]
             (map #(coach.planner/weeks-to-plan ds %)
                  ["2026-12-30" "2027-01-06" "2027-01-13" "2027-01-20" "2027-01-27"]))))))

(deftest block-overview-test
  (let [ds   (temp-ds)
        now  (coach.season/today)
        shown (juxt :ongoing :block_ending :race_date :days_to_race)
        race (atom {:date nil :ongoing true})]
    (with-redefs [athlete/race (fn [] @race)]
      (is (= [true false nil nil] (shown (sp/overview ds now))) "no plan yet")
      (with-block! ds (coach.season/add-days (coach.season/monday now) (* -7 8)))
      (is (= [true false nil nil] (shown (sp/overview ds now))) "week 9")
      (is (= (coach.season/add-days (coach.season/monday now) 27)
             (:date (last (coach.analysis/forecast ds now (coach.plan/current-season ds)))))
          "the forecast ends on the block's last Sunday")
      (with-block! ds (coach.season/add-days (coach.season/monday now) (* -7 9)))
      (is (= [true true nil nil] (shown (sp/overview ds now))) "week 10")
      (testing "not while the overview is missing: the click would be refused"
        (reset! race {:date nil :ongoing false})
        (is (= [true false nil nil] (shown (sp/overview ds now)))))
      (testing "a race date added since: the next plan leads to it, so no block is offered"
        (reset! race {:date (coach.season/add-days now 60) :ongoing false})
        (is (= [true false nil nil] (shown (sp/overview ds now)))))
      (testing "a plan to a race"
        (with-season! ds (coach.season/add-days now 60))
        (is (= [false false (coach.season/add-days now 60) 60] (shown (sp/overview ds now))))))))

(deftest keep-block-test
  (let [new-weeks [(wk "2027-01-11" "Specific" 205) (wk "2027-01-18" "Base" 190) (wk "2027-01-25" "Base" 220)]
        left      [{:monday "2027-01-11" :phase "Base" :tss 195 :cutback false}
                   {:monday "2027-01-18" :phase "Base" :tss 110 :cutback true}]
        kept      (:weeks (sp/keep-block {:summary "s" :weeks new-weeks} {:current_block left}))]
    (is (= left (map #(select-keys % [:monday :phase :tss :cutback]) (take 2 kept))) "as they were planned")
    (is (= ["x" "x" "x"] (map :focus kept)))
    (is (= (last new-weeks) (last kept)) "the new weeks are Claude's")
    (is (= new-weeks (:weeks (sp/keep-block {:weeks new-weeks} {}))) "nothing to keep")))

(deftest block-draft-test
  (let [ds   (temp-ds)
        now  (coach.season/today)
        week #(wk (coach.season/add-days (coach.season/monday now) (* 7 %)) "Base" 100)
        sent (atom nil)]
    (with-redefs [athlete/sport         (constantly :running)
                  athlete/content       (constantly "# Kim Example")
                  athlete/race          (constantly {:date nil :ongoing true})
                  claude/translate-soon! (constantly nil)
                  coach.planner/plan-ahead! (constantly [])
                  claude/request        (fn [opts]
                                          (reset! sent opts)
                                          {:response {:summary "s" :warnings [] :weeks (mapv week (range 12))}
                                           :usage {}})]
      (sp/draft! ds)
      (is (helpers/until #(not= "running" (:status (coach.plan/latest-season-plan ds)))))
      (is (= ["ready" nil] ((juxt :status :race_date) (coach.plan/latest-season-plan ds))))
      (is (= [(sp/system-intro :running true) (sp/response-schema true)] ((juxt :system :schema) @sent)))
      (is (re-find #"\"ongoing\":true" (second (first (:messages @sent)))))
      (testing "the next block, asked for in week 10, keeps the three weeks left"
        (with-block! ds (coach.season/add-days (coach.season/monday now) (* -7 9)))
        (let [left #(map (juxt :monday :tss :cutback) (take 3 %))
              old  (drop 9 (:weeks (coach.plan/current-season ds)))
              id   (sp/draft! ds)]
          (is (helpers/until #(not= "running" (:status (coach.plan/latest-season-plan ds)))))
          (is (= [id "ready"] ((juxt :id :status) (coach.plan/latest-season-plan ds))))
          (is (= (left old) (left (:weeks (coach.plan/current-season ds))))))))))

(deftest weeks-to-plan-test
  (let [f  (java.io.File/createTempFile "coach-test" ".db")
        ds (coach.db/datasource (.getPath f))]
    ;; the weeks in this test lie in the past by now: pin today, or their sessions count as missed
    (with-redefs [coach.plan/today (constantly "2026-11-09")]
     (try
      (coach.db/migrate! ds)
      (testing "nothing without a season plan"
        (is (= [] (coach.planner/weeks-to-plan ds "2026-10-31"))))
      (with-season! ds)
      (testing "the two weeks after the current one"
        (is (= ["2026-11-02" "2026-11-09"] (coach.planner/weeks-to-plan ds "2026-10-31"))))
      (testing "a week with a proposal (running, open or recently failed) is left alone"
        (coach.plan/create-proposal! ds "2026-11-02" "m")
        (let [id (coach.plan/create-proposal! ds "2026-11-09" "m")]
          (coach.plan/fail-proposal! ds id "boom"))
        (is (= [] (coach.planner/weeks-to-plan ds "2026-10-31"))))
      (testing "an accepted week whose sessions were cancelled since is planned again"
        (let [id (coach.plan/create-proposal! ds "2026-11-16" "m")]
          (coach.plan/finish-proposal! ds id {:response {:workouts [{:date "2026-11-17" :slot "AM" :session_id "EASY"
                                                                     :title "t" :duration_min 30 :distance_km 5}]}})
          (coach.plan/accept-all! ds id false)
          (is (not-any? #{"2026-11-16"} (coach.planner/weeks-to-plan ds "2026-11-09")) "not while its session stands")
          (coach.plan/clear-upcoming! ds "2026-11-09")
          (is (some #{"2026-11-16"} (coach.planner/weeks-to-plan ds "2026-11-09")))))
      (testing "a week the athlete turned down is left alone"
        (let [id (coach.plan/create-proposal! ds "2026-11-23" "m")]
          (coach.plan/finish-proposal! ds id {:response {:workouts [{:date "2026-11-24" :slot "AM" :session_id "EASY"
                                                                     :title "t" :duration_min 30 :distance_km 5}]}})
          (is (not-any? #{"2026-11-23"} (coach.planner/weeks-to-plan ds "2026-11-16")) "not while it awaits review")
          (coach.plan/decide-item! ds id 0 "rejected" nil)
          (is (not-any? #{"2026-11-23"} (coach.planner/weeks-to-plan ds "2026-11-16")) "nor once it is turned down")))
      (testing "on Monday the new second week is due"
        (is (= ["2026-11-16"] (coach.planner/weeks-to-plan ds "2026-11-02"))))
      (testing "nothing after race week"
        (is (= ["2027-03-22"] (coach.planner/weeks-to-plan ds "2027-03-17")))
        (is (= [] (coach.planner/weeks-to-plan ds "2027-03-23"))))
      (finally (.delete f))))))

(deftest backups-test
  (let [f  (java.io.File/createTempFile "coach-test" ".db")
        ds (coach.db/datasource (.getPath f))
        draft! (fn [tss]
                 (let [id (coach.plan/create-season-plan! ds "2027-03-28" "2026-10-26" "m")]
                   (coach.plan/finish-season-plan! ds id {:response {:summary "s" :warnings []
                                                                     :weeks [(wk "2026-10-26" "Base" tss)]}})
                   id))
        current #(:id (coach.plan/latest-season-plan ds "ready"))
        backup-ids #(mapv :id (coach.plan/season-backups ds))]
    (try
      (coach.db/migrate! ds)
      (let [a (draft! 100) b (draft! 200)]
        (testing "a redraft keeps the previous plan as a backup"
          (is (= b (current)))
          (is (= [a] (backup-ids)))
          (is (= 100 (:peak_tss (first (coach.plan/season-backups ds))))))
        (testing "delete leaves no current plan and keeps it as a backup"
          (coach.plan/delete-season-plan! ds)
          (is (nil? (current)))
          (is (= [b a] (backup-ids)))
          (is (thrown? Exception (coach.plan/delete-season-plan! ds))))
        (testing "restore brings a backup back"
          (coach.plan/restore-season-plan! ds a)
          (is (= a (current)))
          (is (= [b] (backup-ids)))
          (is (thrown? Exception (coach.plan/restore-season-plan! ds 999))))
        (testing "restore swaps out the current plan"
          (coach.plan/restore-season-plan! ds b)
          (is (= b (current)))
          (is (= [a] (backup-ids))))
        (testing "only the newest 3 backups are kept"
          (let [c (draft! 300) d (draft! 400) e (draft! 500)]
            (is (= e (current)))
            (is (= [d c b] (backup-ids))))))
      (finally (.delete f)))))

(deftest clear-upcoming-test
  (let [f  (java.io.File/createTempFile "coach-test" ".db")
        ds (coach.db/datasource (.getPath f))
        today (str (java.time.LocalDate/now))
        day   #(str (.plusDays (java.time.LocalDate/now) %))
        add!  (fn [d] (coach.plan/add-workout! ds {:date d :slot "AM" :session_id "EASY" :title "t"
                                                    :duration_min 30 :distance_km 5}))
        status #(:status (first (coach.db/query ds ["SELECT status FROM planned_workouts WHERE id = ?" %])))]
    (try
      (coach.db/migrate! ds)
      (with-season! ds (day 365))
      (let [m1 (coach.season/add-days (coach.season/monday today) 7)
            m2 (coach.season/add-days m1 7)
            past (add! (day -2)) now (add! today) later (add! today) skipped (add! today)
            open (coach.plan/create-proposal! ds m1 "m")
            running (coach.plan/create-proposal! ds m2 "m")]
        (coach.plan/update-workout! ds skipped {:status "skipped"})
        (coach.plan/finish-proposal! ds open {:response {:workouts [{:date m1 :slot "AM" :session_id "EASY"
                                                                      :title "t" :duration_min 30 :distance_km 5}]}})
        (is (= 2 (coach.plan/clear-upcoming! ds today)))
        (testing "upcoming planned sessions are cancelled; past and skipped ones stay"
          (is (= ["planned" "cancelled" "cancelled" "skipped"] (mapv status [past now later skipped]))))
        (testing "open and running proposals are withdrawn, their pending items rejected"
          (is (= "withdrawn" (:status (coach.plan/proposal ds open))))
          (is (= ["rejected"] (mapv :decision (:items (coach.plan/proposal ds open)))))
          (is (= "withdrawn" (:status (coach.plan/proposal ds running)))))
        (testing "a proposal finishing after it was withdrawn stays withdrawn"
          (coach.plan/finish-proposal! ds running {:response {:workouts []}})
          (coach.plan/fail-proposal! ds running "late")
          (is (= "withdrawn" (:status (coach.plan/proposal ds running)))))
        (testing "weeks whose proposals were withdrawn can be planned again"
          (is (= [m1 m2] (coach.planner/weeks-to-plan ds today)))))
      (finally (.delete f)))))

(deftest the-model-that-answered-test
  (let [f        (doto (java.io.File/createTempFile "coach-test" ".db") .deleteOnExit)
        ds       (doto (coach.db/datasource (.getPath f)) coach.db/migrate!)
        proposal #(let [id (coach.plan/create-proposal! ds "2026-11-16" "claude-opus-5-8")]
                    (coach.plan/finish-proposal! ds id {:response {:workouts []} :usage %})
                    (:model (coach.plan/proposal ds id)))
        season   #(let [id (coach.plan/create-season-plan! ds "2027-04-11" "2026-11-16" "claude-opus-5-8")]
                    (coach.plan/finish-season-plan! ds id {:response {:summary "s" :warnings [] :weeks []} :usage %})
                    (:model (coach.plan/latest-season-plan ds "ready")))]
    (doseq [finish [proposal season]]
      (is (= "claude-opus-5-7" (finish {:model "claude-opus-5-7"})) "not the one the row was made with")
      (is (= "claude-opus-5-8" (finish {})) "unless the usage doesn't say"))))

(deftest cyclist-draft-test
  (let [file (java.io.File/createTempFile "coach-season" ".db")
        ds   (coach.db/datasource (.getPath file))
        now  (coach.season/today)
        sent (promise)]
    (coach.db/migrate! ds)
    (coach.db/upsert-activities! ds [{:id 1 :date now :start_time_local (str now " 08:00:00") :sport "cycling"
                                      :name "x" :moving_s 5400 :raw "{}" :fetched_at "x"}])
    (with-redefs [athlete/sport   (constantly :cycling)
                  athlete/content (constantly "# Kim Example")
                  athlete/race    (constantly {:date (coach.season/add-days now 60)})
                  claude/request  (fn [opts] (deliver sent opts) (throw (ex-info "stop" {})))]
      (sp/draft! ds)
      (let [{:keys [knowledge system messages]} (deref sent 10000 {})
            data (second (first messages))]
        (is (re-find #"(?m)^## CYCLING$" (str knowledge)))
        (is (= (sp/system-intro :cycling) system))
        (is (re-find #"\"main_sport\":\"cycling\"" (str data)))
        (is (re-find #"\"ride_min\":90" (str data)))
        ;; the failure is stored before the stand-ins go
        (helpers/until #(not= "running" (:status (coach.plan/latest-season-plan ds))))))
    (.delete file)))
