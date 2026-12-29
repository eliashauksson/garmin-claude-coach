(ns coach.mountain-test
  "Plans for mountain athletes: the checks of a week, climbing metres on their way through the plan, what Claude gets,
  and the signals and readiness changes during the week. All data is made up."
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
            [coach.readiness :as readiness]
            [coach.season :as season]
            [coach.season-plan :as season-plan]
            [coach.test-helpers :as helpers]
            [next.jdbc :as jdbc]))

(def today "2027-01-14") ; a Thursday

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-mountain" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- has? [ws s] (some #(str/includes? % s) ws))

;; ---------------------------------------------------------------------------
;; The checks of a week

(def monday "2027-03-08")

(defn- w [day session mins & [ascent slot]]
  {:date (season/add-days monday day) :slot (or slot "AM") :session_id session :duration_min mins :ascent_m ascent})

(def ok-week ; 420 min on foot and 2000 m, a rest day Mon, a long day Sun
  [(w 1 "GYM_UPPER" 40 0) (w 2 "EASY" 50 100) (w 3 "MTN_THR" 70 450) (w 4 "RIDE" 60 0) (w 5 "MTN_EASY" 60 400)
   (w 6 "MTN_LONG" 240 1050)])

(def opts {:sport :mountain :phase "Base" :full-week? true :prev {:mountain_min 400 :ascent_m 2000}
           :runs [{:date "2027-03-01" :min 55}] :mountain [{:date "2027-03-07" :min 225}]})

(defn- check [ws & [more]] (rules/check-week monday ws (merge opts more)))

(deftest sound-week-test
  (is (= [] (check ok-week)))
  (testing "a runner's check of the long session as a share of the week isn't made"
    (is (= [] (rules/check-week monday [(w 6 "MTN_LONG" 600 1500)] {:sport :mountain}))))
  (testing "a recovery walk alone is a rest day, an easy hike isn't"
    (let [busy (conj ok-week (w 0 "MTN_REC" 30 0))]
      (is (= [] (check busy {:prev nil})))
      (is (= ["No rest day (Load & recovery: at least one a week; a recovery walk or run alone counts)."]
             (check (conj ok-week (w 0 "MTN_EASY" 30 0)) {:prev nil})))))
  (testing "hard sessions, ADS, Transition and strength by the flags"
    (is (has? (check (conj ok-week (w 1 "MTN_VO2" 50 300))) "2 hard sessions; the limit is 1 a week until"))
    (is (has? (check ok-week {:settings {:aet_tested 1 :lt_hr 170 :easy_hr_max 140}}) "AeT-LT gap is 17.7% (ADS)"))
    (is (has? (check ok-week {:phase "Transition"}) "No hard sessions in Transition"))
    (is (has? (check (rest ok-week)) "No strength session"))
    (is (has? (check (conj ok-week (w 5 "MTN_LT_TEST" 60 500 "PM"))) "consecutive"))
    (is (has? (check (conj ok-week (w 5 "MTN_AET_TEST" 60 500 "PM"))) "consecutive"))
    (is (not (has? (check [(w 5 "MTN_LONG" 240 900) (w 6 "MTN_B2B" 200 800)]) "consecutive")))))

(deftest weekly-time-test
  (let [over? (fn [prev & [settings]]
                (boolean (has? (check ok-week {:prev prev :settings settings}) "Your 420 min on foot and skis")))]
    (testing "runs count, rides don't: +10%, the athlete's own limit, +20% back to a level held before"
      (is (= [false true] (map #(over? {:mountain_min %}) [382 381])))
      (is (not (over? {:mountain_min 381} {:run_increase_pct 15})))
      (is (= [false true] (map #(over? {:mountain_min 350 :peak_min %}) [420 419])))
      (is (= [false true] (map #(over? {:mountain_min % :peak_min 420}) [350 349])))))
  (is (= [(str "Your 420 min on foot and skis are more than 10% above last week's 300 min (Mountain sports: "
               "Replaces in GENERAL).")]
         (check ok-week {:prev {:mountain_min 300}})))
  (is (= [(str "Your 420 min on foot and skis are more than 10% above the 300 min of the last week before "
               "recovery (Mountain sports: Replaces in GENERAL).")]
         (check ok-week {:prev {:mountain_min 300 :before-recovery? true}}))))

(defn- climbing
  "The warning about `up` metres in a week of `mins` minutes."
  [mins up prev]
  (first (filter #(str/starts-with? % "Planned ascent") (check [(w 2 "MTN_EASY" mins up)] {:prev prev}))))

(deftest weekly-climbing-test
  (let [over? (fn [mins prev up] (some? (climbing mins up prev)))]
    (testing "time doesn't rise (up to +5%): +20%, at least 300 m"
      (doseq [[base most] [[2000 2400] [1500 1800] [1000 1300] [0 300]]]
        (is (= [false true] (map #(over? 420 {:mountain_min 400 :ascent_m base} %) [most (inc most)])) (str base))))
    (testing "time rises by more than 5%: +5%, at least 100 m"
      (doseq [[base most] [[3000 3150] [2000 2100] [1000 1100] [0 100]]]
        (is (= [false true] (map #(over? 421 {:mountain_min 400 :ascent_m base} %) [most (inc most)])) (str base))))
    (testing "back to time and climbing both held in the recent weeks: +20% though time rises"
      (let [prev {:mountain_min 400 :ascent_m 1000 :peak_min 460 :peak_ascent 1290}]
        (is (= [false true] (map #(over? 460 (assoc prev :peak_ascent 1301) %) [1300 1301])))
        (is (not (over? 460 prev 1290)))
        (is (over? 460 prev 1291) "more climbing than held")
        (is (over? 461 prev 1290) "more time than held")))
    (testing "nothing to compare with"
      (is (not (over? 420 {:mountain_min 400} 5000)))
      (is (not (over? 420 nil 5000)))))
  (testing "each case has its own text"
    (is (= (str "Planned ascent of 1200 m exceeds the 1100 m limit. Time also increases, so add at most 5% or "
                "100 m to last week's 1000 m, whichever is greater (Mountain sports: Replaces in GENERAL).")
           (climbing 440 1200 {:mountain_min 400 :ascent_m 1000})))
    (is (= (str "Planned ascent of 1400 m exceeds the 1300 m limit. Add at most 20% or 300 m to last week's 1000 "
                "m, whichever is greater (Mountain sports: Replaces in GENERAL).")
           (climbing 400 1400 {:mountain_min 400 :ascent_m 1000})))
    (is (= (str "Planned ascent of 1200 m exceeds the 1100 m limit. Time also increases, so add at most 5% or "
                "100 m to the 1000 m of the last week before recovery, whichever is greater (Mountain sports: "
                "Replaces in GENERAL).")
           (climbing 440 1200 {:mountain_min 400 :ascent_m 1000 :before-recovery? true})))
    (is (= (str "Planned ascent of 1400 m exceeds the 1300 m limit. Add at most 20% or 300 m to the 1000 m of "
                "the last week before recovery, whichever is greater (Mountain sports: Replaces in GENERAL).")
           (climbing 400 1400 {:mountain_min 400 :ascent_m 1000 :before-recovery? true}))))
  (testing "climbing on a run counts, all sessions together"
    (is (some? (some #(re-find #"^Planned ascent of 1301 m" %)
                     (check [(w 2 "EASY" 200 401) (w 4 "MTN_EASY" 200 900)]
                            {:prev {:mountain_min 400 :ascent_m 1000}}))))))

(deftest longest-day-test
  (let [over? (fn [before mins & [more]]
                (boolean (has? (check [(w 5 (:session more "MTN_LONG") mins 900)]
                                      (merge {:mountain [] :runs []} before more))
                               "The mountain session on")))
        at    (fn [days mins] [{:date (season/add-days monday (- 5 days)) :min mins}])]
    (testing "30 min more than the longest hike, tour, climb or run of the 30 days before"
      (is (= [false true] (map #(over? {:mountain (at 10 200)} %) [230 231])))
      (is (= [false true] (map #(over? {:runs (at 10 200) :mountain (at 9 60)} %) [230 231])) "a run was longer")
      (is (not (over? {:mountain (at 30 200) :runs (at 5 60)} 230)))
      (is (over? {:mountain (at 31 200) :runs (at 5 60)} 230)))
    (testing "every mountain session, the test too; nothing before: no check"
      (is (over? {:mountain (at 10 60)} 91 {:session "MTN_AET_TEST"}))
      (is (over? {:mountain (at 10 60)} 91 {:session "MTN_EASY"}))
      (is (not (over? {} 400))))
    (testing "an earlier session of the week counts"
      (is (not (has? (check [(w 2 "MTN_EASY" 250 0) (w 5 "MTN_LONG" 280 0)]) "The mountain session on 2027-03-13"))))
    (testing "runs are compared with runs alone"
      (is (has? (check [(w 2 "EASY" 62 0)] {:runs (at 10 55) :mountain (at 9 300)})
                (str "The run on 2027-03-10 is 62 min, over the limit of 60 min: the longest run of the 30 days "
                     "before is 55 min"))))
    (is (= [(str "The mountain session on 2027-03-13 lasts 240 min, above the 230 min limit. The longest hike, "
                 "ski tour, climb or run in the 30 days before is 200 min (TRAIL / MOUNTAIN, Long sessions).")]
           (rules/check-week monday [(w 5 "MTN_LONG" 240 0)] {:sport :mountain :mountain (at 10 200)}))))
  (testing "the athlete's own cap, for any mountain day but not for a run"
    (let [cap (fn [session] (has? (check [(w 5 session 200 0)] {:runs [] :settings {:long_run_max_min 199}})
                                  (str "The 200 min mountain day exceeds your personal limit of 199 min "
                                       "(Mountain sports: Replaces in GENERAL).")))]
      (is (cap "MTN_LONG"))
      (is (cap "MTN_PACK"))
      (is (not (cap "EASY")))
      (is (not (has? (check [(w 5 "MTN_LONG" 199 0)] {:settings {:long_run_max_min 199}}) "personal limit"))))))

(deftest loaded-sessions-test
  (let [soon #(filter (partial re-find #"Leave at least 7 days") %)]
    (testing "7 days apart are fine, 6 aren't, with the one planned in the week before"
      (let [after (fn [days] (soon (check [(w 3 "MTN_PACK" 90 400)]
                                          {:loaded [{:date (season/add-days monday (- 3 days))
                                                     :session_id "MTN_ME"}]})))]
        (is (= [] (after 7)))
        (is (= [(str "MTN_PACK on 2027-03-11 comes 6 days after MTN_ME on 2027-03-05. Leave at least 7 days "
                     "between sessions with added weight (Mountain sports: Progression).")]
               (after 6)))))
    (testing "within the week, each one once and against the nearest"
      (is (= [(str "MTN_ME on 2027-03-14 comes 5 days after MTN_PACK on 2027-03-09. Leave at least 7 days "
                   "between sessions with added weight (Mountain sports: Progression).")]
             (soon (check [(w 6 "MTN_ME" 60 400) (w 1 "MTN_PACK" 90 400)]))))
      (is (= 1 (count (soon (check [(w 1 "MTN_PACK" 60 400) (w 1 "MTN_PACK" 90 400 "PM")]))))))
    (testing "one still undecided later on counts too; two outside the checked sessions don't, nor does a repeated one"
      (let [later [{:date (season/add-days monday 7) :session_id "MTN_ME"}]]
        (is (= [(str "MTN_ME on 2027-03-15 comes 3 days after MTN_PACK on 2027-03-12. Leave at least 7 days "
                     "between sessions with added weight (Mountain sports: Progression).")]
               (soon (check [(w 4 "MTN_PACK" 90 400)] {:loaded later}))))
        (is (= [] (soon (check [(w 0 "MTN_PACK" 90 400)] {:loaded later}))))
        (is (= [] (soon (check [(w 4 "MTN_PACK" 90 400)]
                               {:loaded later :race-date (season/add-days monday 7)}))) "the goal itself"))
      (is (= [] (soon (check [(w 0 "MTN_EASY" 90 400)] {:loaded [{:date "2027-03-05" :session_id "MTN_ME"}
                                                                   {:date "2027-03-06" :session_id "MTN_PACK"}]}))))
      (is (= [] (soon (check [(w 1 "MTN_ME" 60 400)] {:loaded [{:date "2027-03-09" :session_id "MTN_ME"}]})))))
    (testing "one alone, and sessions without weight"
      (is (= [] (soon (check [(w 1 "MTN_PACK" 90 400) (w 3 "MTN_EASY" 90 400) (w 5 "MTN_DOWN" 40 0)]))))))
  (testing "three easy days after uphill ME with weight"
    (let [me (fn [day session & [id]] (has? (check [(w 1 (or id "MTN_ME") 60 400) (w day session 60 300)])
                                            (str session " on " (season/add-days monday day)
                                                 " falls in the 3 days after MTN_ME")))]
      (doseq [session ["MTN_LONG" "MTN_THR" "MTN_AET_TEST" "MTN_LT_TEST"]]
        (is (me 4 session) session)
        (is (not (me 5 session)) session))
      (is (not (me 3 "MTN_EASY")))
      (is (not (me 4 "MTN_THR" "MTN_PACK")) "a loaded hike doesn't ask for them")))
  (testing "after one already done in the week too, once, but not after last week's"
    (let [after (fn [ws & days]
                  (count (filter #(re-find #"falls in the 3 days after MTN_ME" %)
                                 (check ws {:loaded (for [d days] {:date (season/add-days monday d)
                                                                   :session_id "MTN_ME"})}))))]
      (is (= 1 (after [(w 3 "MTN_THR" 60 300)] 0)))
      (is (= 1 (after [(w 0 "MTN_ME" 60 300) (w 3 "MTN_THR" 60 300)] 0)))
      (is (= 0 (after [(w 1 "MTN_THR" 60 300)] -1))))))

(deftest heavy-legs-test
  (testing "uphill ME alone isn't compared with itself"
    (is (= [] (check [(w 0 "GYM_UPPER" 40 0) (w 2 "MTN_ME" 60 400)] {:runs [] :mountain []}))))
  (testing "it is heavy for the legs before a key session, a loaded hike isn't"
    (is (has? (check [(w 2 "MTN_ME" 60 400) (w 3 "MTN_THR" 60 400)])
              "MTN_ME on 2027-03-10 is less than 48 h before MTN_THR"))
    (is (not (has? (check [(w 2 "MTN_PACK" 60 400) (w 3 "MTN_THR" 60 400)]) "48 h"))))
  (testing "neither in the final 10 days"
    (let [text (str "Avoid heavy packs and weighted uphill ME in the last 10 days before your goal (Mountain "
                    "sports: By period).")
          near (fn [id days] (filter #(re-find #"(final|last) 10 days" %)
                                     (check [(w 2 id 60 400)] {:race-date (season/add-days monday (+ 2 days))})))]
      (doseq [id ["MTN_ME" "MTN_PACK"]]
        (is (= [text] (near id 10)) id)
        (is (= [] (near id 11)) id))
      (is (= ["No lower-body max strength or ME in the final 10 days before the race (Strength / ME)."]
             (near "GYM_LOWER" 10))))))

(deftest goal-days-test
  (let [race     (season/add-days monday 3)
        warnings (fn [ws] (rules/check-week monday ws {:sport :mountain :race-date race
                                                       :mountain [{:date (season/add-days monday -5) :min 200}]
                                                       :loaded [{:date (season/add-days monday -1)
                                                                 :session_id "MTN_PACK"}]
                                                       :settings {:long_run_max_min 300}}))]
    (testing "the goal's first two days: no length, loaded or consecutive-day check"
      (is (= [] (warnings [(w 3 "MTN_LONG" 540 1500) (w 4 "MTN_LONG" 600 1400)])))
      (is (= [] (warnings [(w 3 "MTN_PACK" 540 1500) (w 4 "MTN_PACK" 600 1400)]))))
    (testing "nor do its days count in the week's time and climbing, or need a rest day"
      (let [tour  (for [d (range 3 7)] (w d "MTN_LONG" 400 1200))
            week  (fn [& training]
                    (rules/check-week monday (concat training [(w 0 "GYM_MAINT" 30 0)] tour)
                                      {:sport :mountain :race-date race :full-week? true :phase "Race week"
                                       :prev {:mountain_min 100 :ascent_m 500}}))]
        (is (= [] (week (w 1 "MTN_EASY" 60 300) (w 2 "MTN_REC" 30 0))))
        (is (= [] (week (w 1 "MTN_EASY" 60 300) (w 2 "MTN_EASY" 30 0))))
        (is (has? (week (w 1 "MTN_EASY" 60 801)) "Planned ascent of 801 m"))
        (is (has? (week (w 1 "MTN_EASY" 111 300)) "Your 111 min on foot and skis"))))
    (testing "for 14 days; then every check is back, though the season plan still has the old date"
      (let [week (fn [days-ago]
                   (rules/check-week monday [(w 0 "GYM_MAINT" 30 0) (w 0 "MTN_PACK" 100 900) (w 1 "MTN_PACK" 400 2000)
                                             (w 2 "MTN_LONG" 500 2500)]
                                     {:sport :mountain :race-date (season/add-days monday (- days-ago)) :full-week? true
                                      :prev {:mountain_min 200 :ascent_m 800} :settings {:long_run_max_min 300}
                                      :mountain [{:date (season/add-days monday -5) :min 200}]}))]
        (is (= [] (week 11)) "days 12 to 14")
        (is (has? (week 12) "The mountain session on 2027-03-10") "the third day is the 15th")
        (is (not (has? (week 12) "Leave at least 7 days")))
        (doseq [s ["Your 1000 min on foot and skis" "Planned ascent of 5400 m" "The 500 min mountain day exceeds"
                   "The mountain session on 2027-03-09" "Leave at least 7 days"]]
          (is (has? (week 14) s) s))))
    (testing "the day before it is still training"
      (is (has? (warnings [(w 2 "MTN_LONG" 540 1500)]) "The mountain session on 2027-03-10"))
      (is (has? (warnings [(w 2 "MTN_PACK" 100 500)]) "Leave at least 7 days"))
      (is (has? (warnings [(w 1 "MTN_LONG" 100 500) (w 2 "MTN_THR" 60 500)]) "consecutive")))
    (testing "a run after the first day isn't the goal"
      (is (has? (rules/check-week monday [(w 4 "EASY" 100 0)]
                                  {:sport :mountain :race-date race
                                   :runs [{:date (season/add-days monday -5) :min 50}]})
                "The run on 2027-03-12")))))

;; ---------------------------------------------------------------------------
;; Climbing metres and time through the plan

(defn- activity [id date sport mins & {:as more}]
  (merge {:id id :date date :start_time_local (str date " 08:00:00") :sport sport :name "x" :moving_s (* 60 mins)
          :duration_s (* 60 mins) :raw "{}" :fetched_at "x"} more))

(defn- session [date id mins ascent]
  {:date date :slot "AM" :session_id id :title "t" :duration_min mins :distance_km 0 :intensity "Z2" :ascent_m ascent
   :description "d" :reason "r" :goal "g" :blocks []})

(defn- answer [& sessions]
  {:summary "s" :warnings [] :targets {:mountain_min 200 :longest_day "4 h" :quality "q" :ascent_m 900}
   :workouts (vec sessions)})

(defn- propose! [ds monday & sessions]
  (let [id (plan/create-proposal! ds monday "test")]
    (plan/finish-proposal! ds id {:context {} :warnings [] :usage {} :response (apply answer sessions)})
    id))

(deftest older-database-test
  (let [f  (doto (java.io.File/createTempFile "coach-old" ".db") .deleteOnExit)
        ds (db/datasource (str f))]
    (db/migrate! ds)
    ;; as it was before climbing: without the column
    (doseq [table ["planned_workouts" "proposal_items"]]
      (jdbc/execute! ds [(str "ALTER TABLE " table " DROP COLUMN ascent_m")]))
    (jdbc/execute! ds ["INSERT INTO planned_workouts (date, slot, session_id, title, duration_min, status,
                                                      created_at, updated_at)
                        VALUES ('2027-01-15', 'AM', 'EASY', 'old', 40, 'planned', 'x', 'x')"])
    (jdbc/execute! ds [(str "INSERT INTO proposal_items (proposal_id, idx, date, slot, session_id) VALUES (1, 0, "
                            "'d', 'AM', 'EASY')")])
    (db/migrate! ds)
    (db/migrate! ds)
    (testing "old rows have no climbing"
      (is (= [["old" 40 nil]] (map (juxt :title :duration_min :ascent_m) (plan/workouts ds "2027-01-15" "2027-01-15"))))
      (is (= [{:ascent_m nil}] (db/query ds ["SELECT ascent_m FROM proposal_items"]))))
    (testing "new ones keep theirs"
      (is (= 700 (:ascent_m (plan/workout ds (plan/add-workout! ds (session "2027-01-16" "MTN_EASY" 90 700)))))))))

(deftest climbing-through-the-plan-test
  (with-redefs [plan/today (constantly today)]
    (let [ds     (temp-ds)
          id     (propose! ds "2027-01-18" (session "2027-01-20" "MTN_EASY" 90 700)
                           (session "2027-01-23" "MTN_LONG" 240 1200))
          climbs (fn [] (map (juxt :session_id :ascent_m) (plan/workouts ds "2027-01-18" "2027-01-24")))]
      (is (= [700 1200] (map :ascent_m (:items (plan/proposal ds id)))))
      (plan/decide-item! ds id 0 "accepted" nil)
      (plan/decide-item! ds id 1 "accepted" {:ascent_m 1050})
      (is (= [["MTN_EASY" 700] ["MTN_LONG" 1050]] (climbs)) "accepted, and accepted with an edit")
      (let [[easy long-day] (map :id (plan/workouts ds "2027-01-18" "2027-01-24"))
            adjust          (plan/create-proposal! ds "2027-01-11" "test" {:kind "adjust" :scope-end "2027-01-24"})]
        (plan/finish-proposal!
         ds adjust {:context {} :warnings [] :usage {}
                    :response {:changes [(assoc (session "2027-01-20" "MTN_REC" 40 100) :op "change" :workout_id easy)
                                         (assoc (session "2027-01-23" "MTN_LONG" 240 1050)
                                                :op "remove" :workout_id long-day)
                                         (assoc (session "2027-01-24" "MTN_EASY" 60 350) :op "add" :workout_id 0)]}})
        (is (= 700 (get-in (plan/proposal ds adjust) [:items 0 :current :ascent_m])) "what it changes is shown")
        (doseq [i [0 1 2]] (plan/decide-item! ds adjust i "accepted" nil))
        (is (= [["MTN_REC" 100] ["MTN_EASY" 350]] (climbs)))
        (doseq [i [0 1 2]] (plan/decide-item! ds adjust i "rejected" nil))
        (is (= [["MTN_EASY" 700] ["MTN_LONG" 1050]] (climbs)) "undone")
        (plan/update-workout! ds easy {:session_id "MTN_REC" :slot "PM"})
        (is (= 700 (:ascent_m (plan/workout ds easy))) "another edit leaves it")))))

(deftest whole-time-test
  (let [hike {:id 1 :date "2027-01-12" :sport "hiking" :moving_s 6000 :duration_s 9000}
        tour (assoc hike :sport "backcountry_skiing")
        run  (assoc hike :sport "running")]
    (testing "planned against done: a mountain session with its whole time, a run in its place with the moving time"
      (is (= [nil nil :short] (map #(plan/deviation {:session_id "MTN_LONG" :duration_min 150} %) [hike tour run])))
      (is (= :short (plan/deviation {:session_id "HIKE" :duration_min 150} hike)) "a runner's hike as before")
      (is (nil? (plan/deviation {:session_id "MTN_LONG" :duration_min 150} {:sport "hiking"})) "no time recorded"))
    (testing "the week's numbers"
      (with-redefs [athlete/settings (constantly {:easy_hr_max 140})]
        (let [acts [(assoc hike :avg_hr 120 :elev_gain_m 800.4) (assoc tour :avg_hr 150 :elev_gain_m 900.4)
                    (assoc run :avg_hr 130 :elev_gain_m 100.4) (assoc hike :sport "cycling" :elev_gain_m 500.0)
                    (assoc hike :sport "resort_skiing" :elev_gain_m 50.0)]
              week (planner/week-summary :mountain "2027-01-11" acts)]
          (is (= {:mountain_min 400 :ascent_m 1801 :longest_day_min 150 :mountain_sessions 2 :runs 1 :run_min 100
                  :marches 1 :march_hours 2.5 :easy_pct 63}
                 (select-keys week [:mountain_min :ascent_m :longest_day_min :mountain_sessions :runs :run_min :marches
                                    :march_hours :easy_pct])))
          (doseq [sport [:running :cycling] k [:mountain_min :ascent_m :longest_day_min :mountain_sessions]]
            (is (not (contains? (planner/week-summary sport "2027-01-11" acts) k)) (str sport k)))
          (is (= 1.7 (:march_hours (planner/week-summary :running "2027-01-11" acts))) "a runner's march")
          (testing "climbing nobody measured is left out, a week without training has none"
            (is (not (contains? (planner/week-summary :mountain "2027-01-11" [hike]) :ascent_m)))
            (is (= 0 (:ascent_m (planner/week-summary :mountain "2027-01-11" []))))))))
    (testing "the coach's note compares the same time"
      (let [ds (temp-ds)]
        (db/upsert-activities! ds [(merge (activity 1 "2027-01-12" "hiking" 1) hike)])
        (is (= [150 100] (for [sport [:mountain :running]]
                           (with-redefs [athlete/sport (constantly sport)]
                             (get-in (debrief/context ds hike) [:activity :minutes])))))))))

(defn- finish! [ds monday weeks & sessions]
  (let [id (plan/create-proposal! ds monday "test")]
    (#'planner/finish-week! ds id monday {:main_sport "mountain" :last_6_weeks weeks} (apply answer sessions) {})
    (:warnings (plan/proposal ds id))))

(deftest week-before-test
  (with-redefs [plan/today             (constantly today)
                athlete/settings       (constantly {})
                claude/translate-soon! (constantly nil)]
    (let [climbs (fn [warnings] (first (filter #(re-find #"^Planned ascent" %) warnings)))
          time-of (fn [warnings] (first (filter #(re-find #"min on foot and skis are more" %) warnings)))]
      (testing "all of this week: recorded, still to come and undecided; missed sessions, rides and gym aren't in it"
        (let [ds (temp-ds)]
          (db/upsert-activities! ds [(activity 1 "2027-01-11" "hiking" 60 :duration_s 6029 :elev_gain_m 300.4)
                                     (activity 2 "2027-01-12" "running" 40 :duration_s 3600 :elev_gain_m 100.4)
                                     (activity 3 "2027-01-12" "cycling" 100 :elev_gain_m 900.0)
                                     (activity 4 "2027-01-13" "backcountry_skiing" 50 :duration_s 6029
                                               :elev_gain_m 499.4)])
          (doseq [s [(session "2027-01-13" "MTN_THR" 60 5000) ; done by the tour
                     (session "2027-01-12" "MTN_EASY" 60 5000) ; missed: no mountain activity, and the run counts as one
                     (session "2027-01-15" "MTN_EASY" 60 400) (session "2027-01-16" "RIDE" 90 0)]]
            (plan/add-workout! ds s))
          ;; 100:29 + 40 + 100:29 recorded + 60 planned = 301 min; 900.2 m + 400 m = 1300 m
          (is (= [301 1300] ((juxt #(rules/week-before-min % "2027-01-18") #(rules/week-before-ascent % "2027-01-18"))
                             (rules/before-week :mountain #(planner/lengths-before ds % "2027-01-18")))))
          (is (nil? (climbs (finish! ds "2027-01-18" [] (session "2027-01-20" "MTN_EASY" 300 1600)))))
          (is (= (str "Planned ascent of 1601 m exceeds the 1600 m limit. Add at most 20% or 300 m to last "
                      "week's 1300 m, whichever is greater (Mountain sports: Replaces in GENERAL).")
                 (climbs (finish! ds "2027-01-18" [] (session "2027-01-20" "MTN_EASY" 300 1601)))))
          (testing "back to a week already recorded"
            (is (nil? (climbs (finish! ds "2027-01-18" [{:mountain_min 330 :ascent_m 1560}]
                                       (session "2027-01-20" "MTN_EASY" 330 1560)))))
            (is (some? (climbs (finish! ds "2027-01-18" [{:mountain_min 330 :ascent_m 1559}]
                                        (session "2027-01-20" "MTN_EASY" 330 1560))))))))
      (testing "today's undecided session counts until one is recorded"
        (let [ds   (temp-ds)
              base #(-> (rules/before-week :mountain (fn [k] (planner/lengths-before ds k "2027-01-18")))
                         (rules/week-before-ascent "2027-01-18"))]
          (is (nil? (base)) "nothing known")
          (propose! ds "2027-01-11" (session today "MTN_EASY" 60 400) (session "2027-01-16" "MTN_LONG" 200 900))
          (is (= 1300 (base)))
          (db/upsert-activities! ds [(activity 1 today "hiking" 60 :elev_gain_m 450.0)])
          (is (= 1350 (base)))))
      (testing "a mountain session done as a run doesn't use up a run that is still to come today"
        (let [ds (temp-ds)]
          (plan/add-workout! ds (session today "MTN_EASY" 60 400))
          (propose! ds "2027-01-11" (assoc (session today "EASY" 45 50) :slot "PM"))
          (db/upsert-activities! ds [(activity 1 today "treadmill_running" 60)])
          (is (= [45 60] (sort (map :min (planner/lengths-before ds :run "2027-01-18")))))))
      (testing "a run today stands in for the undecided mountain session, unless an undecided run or a tour comes first"
        (let [base (fn [proposed & done]
                     (let [ds (temp-ds)]
                       (apply propose! ds "2027-01-11" proposed)
                       (db/upsert-activities! ds (map-indexed (fn [i sport] (activity i today sport 60)) done))
                       (rules/week-before-min (rules/before-week :mountain #(planner/lengths-before ds % "2027-01-18"))
                                              "2027-01-18")))
              hike (session today "MTN_EASY" 120 400)
              run  (session today "EASY" 45 50)]
          (is (= 120 (base [hike])))
          (is (= 60 (base [hike] "treadmill_running")))
          (is (= 180 (base [hike run] "treadmill_running")) "the run was the planned one")
          (is (= 120 (base [hike run] "treadmill_running" "running")))
          (is (= 120 (base [hike] "hiking" "running")))
          (is (= 180 (base [hike hike] "running")) "one run, one session")))
      (testing "a session marked done by hand counts with its planned climbing"
        (let [ds (temp-ds)]
          (plan/update-workout! ds (plan/add-workout! ds (session "2027-01-12" "MTN_EASY" 60 400)) {:status "done"})
          (is (= 400 (rules/week-before-ascent (rules/before-week :mountain #(planner/lengths-before ds % "2027-01-18"))
                                               "2027-01-18")))))
      (testing "climbing the watch didn't measure: that of the session, and without one the week isn't compared"
        (let [ds   (temp-ds)
              base #(-> (rules/before-week :mountain (fn [k] (planner/lengths-before ds k "2027-01-18")))
                        (rules/week-before-ascent "2027-01-18"))]
          (db/upsert-activities! ds [(activity 1 "2027-01-11" "hiking" 60 :elev_gain_m 300.0)
                                     (activity 2 "2027-01-12" "stair_climbing" 60)])
          (is (nil? (base)))
          (plan/add-workout! ds (session "2027-01-12" "MTN_EASY" 60 700))
          (is (= 1000 (base)))
          (db/upsert-activities! ds [(activity 3 "2027-01-13" "treadmill_running" 40)])
          (is (= 1000 (base)) "a run without climbing is a flat one")
          (plan/add-workout! ds (session "2027-01-16" "EASY" 40 nil))
          (is (nil? (base)) "a planned run from before climbing was planned")))
      (testing "climbing neither recorded nor planned isn't checked"
        (let [ds (temp-ds)]
          (db/upsert-activities! ds [(activity 1 "2027-01-12" "hiking" 300)])
          (plan/add-workout! ds (session "2027-01-15" "EASY" 30 nil))
          (is (nil? (climbs (finish! ds "2027-01-18" [] (session "2027-01-20" "MTN_EASY" 300 5000)))))))
      (testing "after a recovery week, time and climbing are compared with the same week, the last normal one"
        (let [ds  (temp-ds)
              sid (plan/create-season-plan! ds "2027-04-25" "2026-12-28" "m")]
          (plan/finish-season-plan! ds sid {:response {:summary "s" :warnings []
                                                       :weeks (for [[m cutback] [["2027-01-11" false]
                                                                                 ["2027-01-18" true]
                                                                                 ["2027-01-25" false]]]
                                                                {:monday m :phase "Base" :tss 300
                                                                 :cutback cutback})}})
          (db/upsert-activities! ds [(activity 1 "2027-01-12" "hiking" 300 :elev_gain_m 1000.0)])
          (plan/add-workout! ds (session "2027-01-20" "MTN_EASY" 200 1500))
          (let [warnings #(finish! ds "2027-01-25" [] (session "2027-01-27" "MTN_EASY" %1 %2))]
            (is (nil? (climbs (warnings 300 1300))))
            (is (= (str "Planned ascent of 1301 m exceeds the 1300 m limit. Add at most 20% or 300 m to the 1000 "
                        "m of the last week before recovery, whichever is greater (Mountain sports: Replaces in "
                        "GENERAL).")
                   (climbs (warnings 300 1301))))
            (is (= (str "Your 331 min on foot and skis are more than 10% above the 300 min of the last week "
                        "before recovery (Mountain sports: Replaces in GENERAL).")
                   (time-of (warnings 331 1000))))))))))

(deftest loaded-before-the-week-test
  (with-redefs [plan/today             (constantly today)
                athlete/settings       (constantly {})
                claude/translate-soon! (constantly nil)]
    (let [soon  (fn [warnings] (count (filter #(re-find #"Leave at least 7 days" %) warnings)))
          next! (fn [ds] (soon (finish! ds "2027-01-18" [] (session "2027-01-18" "MTN_PACK" 90 300))))]
      (testing "done, still to come or proposed in the week before; not missed or skipped"
        (is (= [1 1 0 0]
               (for [[date status] [["2027-01-13" "done"] ["2027-01-16" "planned"] ["2027-01-13" "planned"]
                                    ["2027-01-16" "skipped"]]]
                 (let [ds (temp-ds)]
                   (plan/update-workout! ds (plan/add-workout! ds (session date "MTN_ME" 60 400)) {:status status})
                   (next! ds)))))
        (let [ds (temp-ds)]
          (propose! ds "2027-01-11" (session "2027-01-16" "MTN_ME" 60 400))
          (is (= 1 (next! ds)))))
      (testing "this week planned anew: against what is done in it"
        (let [ds (temp-ds)]
          (plan/update-workout! ds (plan/add-workout! ds (session "2027-01-12" "MTN_ME" 60 400)) {:status "done"})
          (is (= 1 (soon (finish! ds "2027-01-11" [] (session "2027-01-16" "MTN_PACK" 90 300)))))
          (is (= 0 (soon (finish! ds "2027-01-11" [] (session "2027-01-12" "MTN_ME" 60 400)))) "repeated in the answer")
          (is (some #(re-find #"MTN_THR on 2027-01-15 falls in the 3 days after MTN_ME on 2027-01-12" %)
                    (finish! ds "2027-01-11" [] (session "2027-01-15" "MTN_THR" 60 300))))))
      (testing "an adjustment: against what is done, and in a week it doesn't touch"
        (let [ds     (temp-ds)
              adjust (fn [& changes]
                       (let [id (plan/create-proposal! ds "2027-01-11" "test" {:kind "adjust" :scope-end "2027-01-24"})]
                         (#'planner/finish-adjustment! ds id today "2027-01-24" {:main_sport "mountain"}
                                                       {:summary "s" :warnings [] :changes (vec changes)} {})
                         (:warnings (plan/proposal ds id))))
              add    #(assoc (session %1 %2 60 300) :op "add" :workout_id 0)]
          (plan/add-workout! ds (session "2027-01-20" "MTN_ME" 60 400))
          (is (= 0 (soon (adjust (add "2027-01-15" "MTN_EASY")))))
          (is (= [(str "MTN_ME on 2027-01-20 comes 5 days after MTN_PACK on 2027-01-15. Leave at least 7 days "
                       "between sessions with added weight (Mountain sports: Progression).")]
                 (adjust (add "2027-01-15" "MTN_PACK"))) "climbing and weekly time aren't checked")
          (plan/update-workout! ds (plan/add-workout! ds (session "2027-01-11" "MTN_PACK" 60 400)) {:status "done"})
          (is (= 2 (soon (adjust (add "2027-01-15" "MTN_PACK"))))))))))

(deftest climbing-is-never-negative-test
  (is (= [0 300 nil] (map #(:ascent_m (planner/with-block-time {:ascent_m % :blocks []})) [-500 300 nil]))))

(deftest time-on-the-pages-test
  (let [ds    (temp-ds)
        app   (api/app ds)
        times (fn [sport]
                (with-redefs [athlete/sport (constantly sport)]
                  (vec
                   (for [[uri k] [["/api/activities" identity] ["/api/day/2027-01-12" :activities]]
                         a       (k (json/read-str (:body (app {:request-method :get :uri uri})) :key-fn keyword))]
                     (:training_s a)))))]
    (db/upsert-activities! ds [(activity 1 "2027-01-12" "hiking" 180 :duration_s 15000)
                               (activity 2 "2027-01-11" "running" 60 :duration_s 4000)])
    (testing "the calendar's list and the day page: a hike's whole time, a run's moving time"
      (is (= [15000 3600 15000] (map long (times :mountain)))))
    (is (= [nil nil nil] (times :running) (times :cycling)))))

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
          week   (answer (session "2027-01-20" "MTN_LONG" 240 900))]
      (with-redefs [athlete/sport (constantly :running)]
        (let [p (result {:main_sport "mountain"} week)]
          (is (= ["open" 900 900]
                 [(:status p) (get-in p [:response :targets :ascent_m]) (:ascent_m (first (:items p)))]))))
      (with-redefs [athlete/sport (constantly :mountain)]
        (is (thrown-with-msg? Exception #"Invalid plan" (result {} week)) "asked for a runner"))
      (testing "every session and the targets need their climbing"
        (doseq [bad [(update week :targets dissoc :ascent_m) (update-in week [:workouts 0] dissoc :ascent_m)]]
          (is (thrown-with-msg? Exception #"Invalid plan" (result {:main_sport "mountain"} bad))))))))

;; ---------------------------------------------------------------------------
;; What Claude gets

(deftest requests-test
  (let [now      (season/today)
        next-m   (season/add-days (season/monday now) 7)
        requests (atom {})
        filled   (fn []
                   (doto (temp-ds)
                     (db/upsert-activities! [(activity 1 (season/add-days now -3) "hiking" 100 :duration_s 9000
                                                       :elev_gain_m 800.4)
                                             (activity 2 (season/add-days now -2) "running" 62 :elev_gain_m 90.0)])
                     (plan/add-workout! (session now "EASY" 40 150))
                     (propose! (season/monday now) (session (season/add-days next-m -1) "EASY" 41 160))))]
    (with-redefs [athlete/content        (constantly "# Kim Example")
                  athlete/settings       (constantly {})
                  athlete/race           (constantly {:date (season/add-days now 60)})
                  claude/translate-soon! (constantly nil)
                  claude/request         (fn [opts]
                                           (swap! requests assoc (:task opts) opts)
                                           (when (= :season_plan (:task opts)) (throw (ex-info "stop" {})))
                                           {:response {:reply "r" :adjust_note "" :summary "s" :warnings [] :changes []}
                                            :usage {}})]
      (testing "a mountain athlete's data"
        (with-redefs [athlete/sport (constantly :mountain)]
          (let [ctx (planner/context (filled) next-m)]
            (is (= ["mountain" 150 62]
                   ((juxt :main_sport :longest_day_last_30_days_min :longest_run_last_30_days_min) ctx)))
            (is (= #{[150 800] [62 90]} (set (map (juxt :minutes :ascent_m) (:recent_activities ctx)))))
            (is (= [160] (map :ascent_m (:proposed_previous_week ctx))))
            (is (= [150] (map :ascent_m (:planned_previous_and_target_weeks ctx)))))))
      (testing "the week, the adjustment, the season plan and the chat of each sport"
        (doseq [[sport mountain?] [[:mountain true] [:running false] [:cycling false]]]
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
              (is (= mountain? (boolean (re-find #"(?m)^## MOUNTAIN SPORTS$" knowledge))))
              (is (= mountain? (str/includes? data "ascent_m")))
              (is (= mountain? (str/includes? data "mountain_min")))
              (when-not mountain? (is (not (re-find #"MTN_|ascent_m" (str system schema))))))))
        (testing "planned climbing in the plan the adjustment and the chat are about"
          (reset! requests {})
          (with-redefs [athlete/sport (constantly :mountain)]
            (let [ds (filled)]
              (planner/propose-adjustment! ds [] "tired")
              (is (helpers/until #(:adjust @requests)))
              (coach-chat/chat ds [{:role "user" :text "How am I?"}])
              (is (helpers/until #(not= "running" (:status (plan/latest-proposal ds (season/monday now) "adjust")))))
              (doseq [[task k] [[:adjust "plan_in_scope"] [:coach_chat "plan_next_two_weeks"]]]
                (is (re-find (re-pattern (str "\\\\?\"" k "\\\\?\":\\[\\{[^}]*\\\\?\"ascent_m\\\\?\":150"))
                             (str (vec (:messages (task @requests)))))
                    (name task))))))))))

;; ---------------------------------------------------------------------------
;; During the week

(deftest readiness-test
  (let [good    {:hrv_avg 55 :hrv_status "BALANCED" :rhr 52 :sleep_s 27000 :sleep_score 80 :readiness 70
                 :body_battery_high 80}
        changes (fn [bad & ids]
                  (map (juxt :from :to :slot)
                       (:changes (readiness/check [good (merge good bad)]
                                                  (map-indexed (fn [i id] {:id i :session_id id :slot "AM"}) ids)
                                                  {:hrv_low 46 :rhr_high 57} nil :mountain))))]
    (testing "low HRV: a key session becomes an easy one, an easy one a recovery walk"
      (is (= (concat (for [id ["MTN_LONG" "MTN_B2B" "MTN_ME" "MTN_THR" "MTN_VO2" "MTN_AET_TEST" "MTN_LT_TEST"]]
                       [id "MTN_EASY" nil])
                     (for [id ["MTN_EASY" "MTN_PACK" "MTN_DOWN"]] [id "MTN_REC" nil])
                     [["EASY" "REC" nil]])
             (changes {:hrv_avg 40} "MTN_LONG" "MTN_B2B" "MTN_ME" "MTN_THR" "MTN_VO2" "MTN_AET_TEST" "MTN_LT_TEST"
                      "MTN_EASY" "MTN_PACK" "MTN_DOWN" "MTN_REC" "EASY" "RIDE"))))
    (testing "both vitals bad: rest"
      (is (= [["MTN_LONG" "REST" nil] ["MTN_EASY" "REST" nil]] (changes {:hrv_avg 40 :rhr 58} "MTN_LONG" "MTN_EASY"))))
    (testing "bad sleep: to the evening, but not what needs daylight"
      (is (= [["MTN_EASY" nil "PM"] ["MTN_THR" nil "PM"]]
             (changes {:sleep_s 18000} "MTN_LONG" "MTN_B2B" "MTN_EASY" "MTN_THR"))))))

(deftest signals-test
  (let [calm    {:today today :acts [] :wellness [] :workouts [] :tsb 0 :phase "Base" :sport :mountain
                 :settings {:steady_hr 150}}
        message (fn [m id] (:message (first (filter #(= id (:id %)) (adapt/signals (merge calm m))))))
        act     (fn [id date sport mins & more] (apply activity id date sport mins more))
        done    (fn [id date session-id] {:id id :date date :session_id session-id :status "done" :activity_id id})]
    (testing "easy sessions too hard: tours and runs"
      (is (= "1 easy session this week averaged over 150 bpm (steady, not easy)"
             (message {:acts [(act 1 "2027-01-11" "backcountry_skiing" 100 :avg_hr 158)]} :easy-too-hard)))
      (is (= "2 easy sessions this week averaged over 150 bpm (steady, not easy)"
             (message {:acts [(act 1 "2027-01-11" "hiking" 100 :avg_hr 158)
                             (act 2 "2027-01-12" "running" 40 :avg_hr 158)]}
                      :easy-too-hard))))
    (testing "without a plan long from 180 min of the whole time"
      (is (= [true false]
             (for [mins [179 180]]
               (some? (message {:acts [(act 1 "2027-01-11" "hiking" 100 :duration_s (* 60 mins) :avg_hr 158)]}
                               :easy-too-hard))))))
    (testing "effort"
      (is (= "RPE 9 on an easy or long session (2027-01-13) signals fatigue"
             (message {:acts [(act 3 "2027-01-13" "mountaineering" 60 :rpe 9)]} :rpe-high)))
      (is (some? (message {:acts [(act 1 "2027-01-11" "hiking" 60 :rpe 3) (act 2 "2027-01-13" "hiking" 60 :rpe 2)]
                           :workouts [(done 1 "2027-01-11" "MTN_THR") (done 2 "2027-01-13" "MTN_ME")]} :too-easy))))
    (testing "missed minutes on foot and skis, without the ride"
      (is (= (str "You missed 100 of 300 planned minutes on foot and skis this week (> 30%). Don't increase "
                  "volume next week")
             (message {:workouts [{:id 1 :date "2027-01-11" :session_id "MTN_EASY" :status "missed" :duration_min 60}
                                  {:id 2 :date "2027-01-12" :session_id "EASY" :status "missed" :duration_min 40}
                                  {:id 3 :date "2027-01-13" :session_id "RIDE" :status "missed" :duration_min 90}
                                  {:id 4 :date "2027-01-16" :session_id "MTN_LONG" :status "planned"
                                   :duration_min 200}]}
                      :missed-volume))))
    (testing "drift and efficiency are looked at on runs only"
      (let [drift #(message {:acts [(act 1 "2027-01-11" % 200 :decoupling 11.0)]} :long-drift)
            ef    #(message {:acts [(act 1 "2026-12-05" % 60 :ef 1.2) (act 2 "2027-01-06" % 60 :ef 1.3)]} :fitter)]
        (is (= [true false] (map (comp some? drift) ["running" "hiking"])))
        (is (= [true false] (map (comp some? ef) ["running" "hiking"])))))
    (testing "a ride or a day at a resort says nothing"
      (is (= [] (adapt/signals (assoc calm :acts [(act 1 "2027-01-13" "cycling" 200 :avg_hr 170 :rpe 9)
                                                  (act 2 "2027-01-13" "resort_skiing" 200 :avg_hr 170 :rpe 9)])))))
    (testing "and hikes and tours nothing about a runner"
      (is (= [] (adapt/signals (assoc calm :sport :running
                                      :acts [(act 1 "2027-01-13" "hiking" 200 :avg_hr 170 :rpe 9)])))))))
