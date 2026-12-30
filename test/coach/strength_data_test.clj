(ns coach.strength-data-test
  "Programs, logs and what the page and the planner see of them. Weeks and weights are worked out by hand."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.athlete :as athlete]
            [coach.db :as db]
            [coach.plan :as plan]
            [coach.season :as season]
            [coach.strength :as strength]
            [coach.strength-data :as data]
            [coach.strength-sports :as sports]
            [next.jdbc :as jdbc]))

(def ^:private today "A Wednesday; its week begins on 2026-03-02." "2026-03-04")

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-strength" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- with-athlete
  "Runs `f` with a new database, for an athlete of `sport` with a race on `date`."
  [{:keys [sport date] :or {sport :running}} f]
  (with-redefs [athlete/sport (constantly sport)
                athlete/race  (constantly {:name "Test race" :date date})
                plan/today    (constantly today)]
    (f (temp-ds))))

(def ^:private squat {:exercise "squat" :sets 3 :reps 10 :kg 60})
(def ^:private plank {:exercise "plank" :sets 2 :reps 30 :kg nil})
(def ^:private wall {:exercise "own" :name "Wall sit" :sets 2 :reps 40 :kg nil :pin true})

(defn- started
  "A running program with `sessions`, begun in the week of `day`. Returns its id."
  [ds sessions & [day]]
  (let [id (data/add-proposal! ds {:status "proposed" :equipment "gym" :sessions sessions})]
    (data/accept! ds id (or day today))
    id))

(defn- log [date session & exercises] {:date date :session session :exercises exercises})

(defn- did [exercise reps kg n & [left]]
  {:exercise exercise :plan {:sets n :reps reps :kg kg} :sets (repeat n {:reps reps :kg kg :left left})})

(deftest every-suggestion-is-a-program
  (doseq [sport (keys sports/sports), equipment strength/equipment-ids
          :let [sessions (sports/suggestion sport equipment)]]
    (testing [sport equipment]
      (is (nil? (strength/error sessions)))
      (is (= [] (strength/warnings sessions equipment)))
      (is (every? #(< 20 (strength/minutes %) 60) (vals sessions))))))

(deftest a-program-runs-to-the-goal
  (with-athlete {:date "2026-07-18"}
    (fn [ds]
      (testing "nothing counts before the yes"
        (data/suggest! ds "gym")
        (let [o (data/overview ds today)]
          (is (nil? (:program o)))
          (is (= ["proposed" 20 "2026-07-18"] ((juxt :status :weeks :goal_date) (:proposal o)))
              "2 March to 18 July: the race is in the 20th week")))
      (data/accept! ds (:id (data/proposal ds)) today)
      (let [{:keys [program proposal next today]} (data/overview ds today)]
        (is (nil? proposal))
        (is (= [1 20 "learn" 2] ((juxt :week :weeks (comp name :phase) :per_week) program)))
        (is (= :A next))
        (is (= (mapv first (get-in sports/sports [:running :A])) (mapv :exercise (:A today))))
        (is (= {:sets 3 :reps 10 :kg nil :change :find} (:target (first (:A today)))) "the weight is found first")))))

(deftest without-a-date-it-runs-in-blocks
  (with-athlete {}
    (fn [ds]
      (let [id (started ds {:A [squat] :B [plank]})]
        (is (= 12 (get-in (data/overview ds today) [:program :weeks])))
        (is (nil? (get-in (data/overview ds today) [:program :new_weeks])))
        (testing "after 12 weeks the next block is offered, and starts on the athlete's word"
          (let [later "2026-05-27"]                 ; Wednesday of the 13th week
            (is (= [true 12] ((juxt :over :weeks) (get-in (data/overview ds later) [:program :new_weeks]))))
            (is (= 13 (get-in (data/overview ds later) [:program :week])))
            (data/refit! ds id later)
            (is (= [1 "2026-05-25"] ((juxt :week :start_monday) (:program (data/overview ds later)))))))))))

(deftest a-moved-goal-changes-the-weeks-when-accepted
  (with-athlete {:date "2026-07-18"}
    (fn [ds]
      (let [id (started ds {:A [squat] :B [plank]})]
        (with-redefs [athlete/race (constantly {:name "Test race" :date "2026-08-01"})]
          (is (= [22 false] ((juxt :weeks :over) (get-in (data/overview ds today) [:program :new_weeks]))))
          (is (= 20 (get-in (data/overview ds today) [:program :weeks])) "not by itself")
          (data/refit! ds id today)
          (is (= [22 "2026-08-01" nil]
                 ((juxt :weeks :goal_date :new_weeks) (:program (data/overview ds today))))))))))

(deftest a-goal-that-is-gone
  (with-athlete {:date "2026-07-18"}
    (fn [ds]
      (let [id    (started ds {:A [squat] :B [plank]})
            weeks #(get-in (data/overview ds %) [:program :new_weeks])
            race  (fn [date] (constantly {:name "Test race" :date date}))]
        (is (nil? (weeks "2026-07-18")) "race day")
        (is (nil? (weeks "2026-07-19")) "and the rest of its week")
        (is (= [true 12 "2026-07-20"] ((juxt :over :weeks :start_monday) (weeks "2026-07-20"))) "then the next block")
        (with-redefs [athlete/race (race "2026-10-10")]
          (is (= [true 13 "2026-07-13"] ((juxt :over :weeks :start_monday) (weeks "2026-07-19")))
              "a new goal begins a program of its own: 13 July to 10 October"))
        (with-redefs [athlete/race (race nil)]
          (is (= [12 "2026-03-02"] ((juxt :weeks :start_monday) (weeks "2026-03-18"))) "week 3 of 12")
          (is (= [12 "2026-06-08"] ((juxt :weeks :start_monday) (weeks "2026-06-10"))) "not over at once in week 15")
          (data/refit! ds id "2026-06-10")
          (is (= 1 (get-in (data/overview ds "2026-06-10") [:program :week]))))))))

(deftest no-edit-gets-lost-in-a-change
  (with-athlete {}
    (fn [ds]
      (let [id     (started ds {:A [squat] :B [plank]})
            edit   #(data/save-sessions! ds id {:sessions {:A [(assoc squat :kg 70 :changed true)] :B [plank]}})
            change (data/add-proposal! ds {:status "proposed" :change_of id :equipment "gym"
                                           :sessions {:A [squat] :B [plank]}})]
        (is (thrown-with-msg? Exception #"Decide on Claude" (edit)))
        (data/drop! ds change)
        (edit)
        (is (= 70 (get-in (data/active ds) [:sessions :A 0 :kg])))
        (data/add-proposal! ds {:status "proposed" :equipment "gym" :sessions {:A [squat] :B [plank]}})
        (is (nil? (:error (edit))) "a new program doesn't touch the running one")
        (data/drop! ds (:id (data/proposal ds)))
        (let [writing (data/add-proposal! ds {:status "writing" :change_of id :equipment "gym"})]
          (is (thrown-with-msg? Exception #"Decide on Claude" (edit)) "Claude is still writing it")
          (jdbc/execute! ds ["UPDATE strength_programs SET updated_at = '2026-03-01T08:00:00Z' WHERE id = ?" writing])
          (is (nil? (:error (edit))) "one that got stuck holds nothing up"))))))

(deftest legs-rest-on-the-page
  (with-athlete {:date "2026-07-18"}
    (fn [ds]
      (started ds {:A [squat plank] :B [plank]})
      (let [rests #(mapv (comp boolean :rest) (get-in (data/overview ds %) [:today :A]))]
        (is (= [[false false] [true false]] (map rests ["2026-07-07" "2026-07-08"])) "10 days before the goal")))))

(deftest a-change-keeps-the-weeks-and-what-is-always-in
  (with-athlete {:date "2026-07-18"}
    (fn [ds]
      (let [id     (started ds {:A [squat wall] :B [plank]})
            change (data/add-proposal! ds {:status "proposed" :change_of id :equipment "gym"
                                           :sessions {:A [(assoc squat :sets 2)] :B [plank]}})]
        (is (true? (get-in (data/overview ds "2026-03-18") [:proposal :change])))
        (data/accept! ds change "2026-03-18")
        (let [p (:program (data/overview ds "2026-03-18"))]
          (is (= [id 3 20] ((juxt :id :week :weeks) p)))
          (is (= [["squat" 2] ["own" 2]] (map (juxt :exercise :sets) (get-in p [:sessions :A])))))
        (is (thrown? Exception (data/accept! ds change today)) "only once")
        (testing "a new program takes its place and starts this week"
          (let [n (data/suggest! ds "none")]
            (data/accept! ds n "2026-03-18")
            (is (= [n 1 "none"] ((juxt :id :week :equipment) (:program (data/overview ds "2026-03-18")))))
            (is (= "ended" (:status (data/program ds id))))))))))

(deftest one-proposal-at-a-time
  (with-athlete {}
    (fn [ds]
      (let [writing (data/add-proposal! ds {:status "writing" :equipment "gym"})]
        (is (= "running" (:status (data/overview ds today))) "the page asks again")
        (data/suggest! ds "gym")
        (data/finish-proposal! ds writing {:sessions {:A [squat] :B [plank]} :reply "Late"})
        (data/fail-proposal! ds writing "Late")
        (is (= "dismissed" (:status (data/program ds writing))) "a late answer changes nothing")
        (is (= "proposed" (get-in (data/overview ds today) [:proposal :status])))
        (data/drop! ds (:id (data/proposal ds)))
        (is (nil? (:proposal (data/overview ds today))))
        (is (thrown? Exception (data/suggest! ds "trampoline")))))))

(deftest the-athlete-sets-a-weight
  (with-athlete {}
    (fn [ds]
      (let [today  (season/today)               ; what counts is whether the log came after the change
            id     (started ds {:A [squat] :B [(assoc squat :reps 8) plank]} today)
            target (fn [l] (:target (first (get-in (data/overview ds today) [:today l]))))]
        (data/save-log! ds "log-00001" (log today "A" (did "squat" 10 60 3 3)) today)
        (is (= [62.5 :up] ((juxt :kg :change) (target :A))) "one step up after 3 × 10 with 3 left")
        (data/save-sessions! ds id {:sessions {:A [(assoc squat :kg 50 :changed true)]
                                               :B [(assoc squat :reps 8) plank]}})
        (is (= [50 :start] ((juxt :kg :change) (target :A))) "the hand-set weight counts")
        (is (= 50 (:kg (target :B))) "in both sessions")
        (testing "until the next log"
          (Thread/sleep 5)
          (data/save-log! ds "log-00002" (log today "B" (did "squat" 10 50 3 2)) today)
          (is (= 52.5 (:kg (target :A)))))
        (is (thrown-with-msg? Exception #"twice" (data/save-sessions! ds id {:sessions {:A [squat squat] :B [plank]}})))
        (is (thrown? Exception (data/save-sessions! ds 999 {:sessions {:A [squat] :B [plank]}})))))))

(deftest a-log-sent-twice-is-one
  (with-athlete {}
    (fn [ds]
      (started ds {:A [squat] :B [plank]})
      (dotimes [_ 2] (data/save-log! ds "log-00001" (log today "A" (did "squat" 10 60 3)) today))
      (is (= 1 (count (data/logs ds))))
      (is (= :B (:next (data/overview ds today))) "then comes the other session")
      (doseq [[id change] {"short" {} "log-00002" {:date "2026-03-06"} "log-00003" {:date "today"}
                           "log-00004" {:exercises []}
                           "log-00005" {:exercises [{:exercise "flying" :sets [{:reps 5}]}]}
                           "log-00006" {:exercises [{:exercise "squat" :sets [{:reps "5"}]}]}
                           "log-00007" {:exercises [{:exercise "squat" :sets [{:reps 5 :kg 4000}]}]}}]
        (is (thrown? Exception (data/save-log! ds id (merge (log today "A" (did "squat" 10 60 3)) change) today)) id))
      (is (= 1 (count (data/logs ds)))))))

(defn- gym! [ds date & [session-id]]
  (plan/add-workout! ds {:date date :slot "AM" :session_id (or session-id "GYM_LOWER") :title "Strength"
                         :duration_min 45}))

(deftest a-log-ticks-off-the-planned-session
  (with-athlete {}
    (fn [ds]
      (started ds {:A [squat] :B [plank]})
      (let [w      (gym! ds today)
            status #(:status (plan/workout ds w))]
        (data/save-log! ds "log-00001" (log today "A" (did "squat" 10 60 3)) today)
        (is (= "done" (status)))
        (data/save-log! ds "log-00001" (log "2026-03-03" "A" (did "squat" 10 60 3)) today)
        (is (= "planned" (status)) "it was another day")
        (data/save-log! ds "log-00001" (log today "A" (did "squat" 10 60 3)) today)
        (data/delete-log! ds "log-00001")
        (is (= ["planned" []] [(status) (vec (data/logs ds))]))))))

(deftest planned-gym-sessions-are-a-and-b-in-turn
  (with-athlete {}
    (fn [ds]
      (let [[a b c] (mapv #(gym! ds %) [today "2026-03-06" "2026-03-10"])
            run     (plan/add-workout! ds {:date "2026-03-05" :slot "AM" :session_id "EASY" :duration_min 40})]
        (is (= {} (data/planned-letters ds today)) "without a program they stay as they are")
        (started ds {:A [squat] :B [plank]})
        (is (= {a "A" b "B" c "A"} (data/planned-letters ds today)))
        (data/save-log! ds "log-00001" (log today "A" (did "squat" 10 60 3)) today)
        (is (= {b "B" c "A"} (data/planned-letters ds today)))
        (is (= [nil "B"] (map :strength_session (data/with-letters ds (map #(plan/workout ds %) [run b]) today))))))))

(deftest a-session-fits-the-day-it-is-planned-for
  (with-athlete {}
    (fn [ds]
      ;; only A loads the legs
      (started ds {:A [squat] :B [{:exercise "pullup" :sets 3 :reps 5} plank]})
      (let [upper (gym! ds "2026-03-06" "GYM_UPPER") lower (gym! ds "2026-03-09" "GYM_LOWER") free
            (gym! ds "2026-03-13" "GYM_MAINT")]
        (is (= {upper "B" lower "A" free "B"} (data/planned-letters ds today)) "no heavy legs on an upper-body day")
        (is (= :B (:next (data/overview ds today))) "the page begins with the one planned next")))))

(deftest a-session-only-the-watch-recorded
  (with-athlete {}
    (fn [ds]
      (started ds {:A [squat] :B [squat plank]})
      (data/save-log! ds "log-00001" (log "2026-03-02" "A" (did "squat" 10 60 3)) today)
      (let [done (gym! ds "2026-03-03") later (gym! ds "2026-03-06")]
        (is (= "B" ((data/planned-letters ds today) later)) "A is logged")
        (plan/update-workout! ds done {:status "done"})
        (is (= "A" ((data/planned-letters ds today) later)) "B was done on Tuesday")
        (data/save-log! ds "log-00002" (log "2026-03-03" "B" (did "squat" 10 60 3)) today)
        (is (= "A" ((data/planned-letters ds today) later)) "logged later it counts once")))))

(deftest a-program-begins-when-it-is-accepted
  (with-athlete {}
    (fn [ds]
      (let [day      (str (java.time.LocalDate/now))
            proposal (data/add-proposal! ds {:status "proposed" :equipment "gym" :sessions {:A [squat] :B [plank]}})
            done!    #(plan/update-workout! ds (gym! ds day) {:status "done"})
            next     #(:next (data/overview ds day))]
        (jdbc/execute! ds ["UPDATE strength_programs SET created_at = '2026-03-01T08:00:00Z'"])
        (done!)
        (data/accept! ds proposal day)
        (is (= :A (next)) "a session before the yes isn't one of this program")
        (done!)
        (is (= :B (next)) "one later the same day is, though only the watch recorded it")))))

(deftest logs-sent-at-the-same-time
  (with-athlete {}
    (fn [ds]
      (started ds {:A [squat] :B [plank]})
      (->> (range 24)
           (mapv #(future (data/save-log! ds (str "log-000" (+ 10 %)) (log today "A" (did "squat" 10 60 3)) today)))
           (run! deref))
      (is (= 24 (count (data/logs ds))) "two tabs, or a sync writing: each waits its turn"))))

(deftest a-log-belongs-to-the-program-it-was-begun-with
  (with-athlete {}
    (fn [ds]
      (let [old (started ds {:A [squat] :B [plank]})
            _   (started ds {:A [plank] :B [squat]})]
        (data/save-log! ds "log-00001" (assoc (log today "A" (did "squat" 10 60 3)) :program_id old) today)
        (is (= old (:program_id (first (data/logs ds)))) "sent after another program was accepted")
        (is (= :A (:next (data/overview ds today))) "the new one still begins with A")
        (jdbc/execute! ds ["UPDATE strength_programs SET created_at = '2026-03-01T08:00:00Z'"])
        (gym! ds "2026-03-03")
        (data/save-log! ds "log-00003" (assoc (log "2026-03-03" "B" (did "squat" 10 60 3)) :program_id old) today)
        (is (= :A (:next (data/overview ds today))) "a planned day ticked off by it isn't the new one's either")
        (data/save-log! ds "log-00002" (assoc (log today "A" (did "plank" 30 nil 2)) :program_id 999) today)
        (is (= :B (:next (data/overview ds today))) "an unknown one is the running one")))))

(deftest what-an-earlier-day-asked-for
  (with-athlete {:date "2026-07-18"}
    (fn [ds]
      (started ds {:A [squat plank] :B [plank]})
      (data/save-log! ds "log-00001" (log "2026-03-04" "A" (did "squat" 10 60 3)) "2026-07-10")
      (let [on #(mapv (juxt :exercise (comp (juxt :reps :kg) :target) (comp boolean :rest))
                      (:A (data/day-sessions ds %)))]
        (is (= [["squat" [10 60] false] ["plank" [30 nil] false]] (on "2026-03-04")) "before that day's own log")
        (is (= ["squat" [10 62.5] false] (first (on "2026-03-11"))) "still learning, one step up")
        (is (= ["squat" [10 60] false] (first (on "2026-03-19"))) "15 days later the same again")
        ;; week 6 of 20 has 6 repetitions: 60 × 42 / 38 = 66.3, so 65; five weeks later 10% less, 58.5
        (is (= ["squat" [6 57.5] false] (first (on "2026-04-08"))) "the heavy weeks, after a long break"))
      (testing "a break is one from all strength training"
        (let [on #((juxt (comp :kg :target) (comp :change :target)) (first (:A (data/day-sessions ds "2026-03-20"))))]
          (is (= [60 :pause] (on)) "16 days")
          (db/upsert-activities! ds [{:id 8 :date "2026-03-20" :start_time_local "2026-03-20 18:00:00" :name "Gym"
                                      :sport "strength_training" :duration_s 2700 :moving_s 2700}])
          (is (= [60 :pause] (on)) "that day's own recording doesn't end it")
          (db/upsert-activities! ds [{:id 7 :date "2026-03-12" :start_time_local "2026-03-12 18:00:00" :name "Gym"
                                      :sport "strength_training" :duration_s 2700 :moving_s 2700}])
          (is (= [62.5 :up] (on)) "the watch recorded one meanwhile")
          (jdbc/execute! ds ["DELETE FROM activities"])
          (data/save-log! ds "log-00002" (log "2026-03-11" "B" (did "plank" 30 nil 3)) "2026-07-10")
          (is (= [62.5 :up] (on)) "or the other session was done")))
      (is (thrown? Exception (data/day-sessions ds "yesterday"))))))

(defn- recorded! [ds id at sport]
  (db/upsert-activities! ds [{:id id :date today :start_time_local (str today " " at) :sport sport :name "Gym"
                              :duration_s 2700 :moving_s 2700}]))

(deftest a-log-and-the-recording-are-one
  (with-athlete {}
    (fn [ds]
      (recorded! ds 1 "07:00:00" "running")
      (recorded! ds 2 "18:00:00" "strength_training")
      (recorded! ds 3 "20:00:00" "strength_training")
      (db/upsert-exercise-sets! ds (for [id [2 3]] {:activity_id id :raw "{}" :fetched_at "x"
                                                    :summary "[{\"exercise\":\"DEADLIFT\",\"sets\":9}]"}))
      (data/save-log! ds "log-00001" (log today "A" {:exercise "squat" :plan {:sets 2 :reps 10 :kg 60}
                                                     :sets [{:reps 10 :kg 60 :left 2} {:reps 8 :kg 62.5}]}) today)
      (let [xs (data/exercises ds (db/query ds ["SELECT * FROM activities"]))]
        (is (= #{2 3} (set (keys xs))) "never the run")
        (is (= [{:exercise "Back squat" :sets 2 :reps 18 :max_kg 62.5 :each_set "10 × 60 kg (2 left), 8 × 62.5 kg"}]
               (xs 2)) "the log wins over the watch")
        (is (= "DEADLIFT" (:exercise (first (xs 3)))) "one log is one session")))))

(deftest what-the-planner-gets
  (with-athlete {:date "2026-07-18"}
    (fn [ds]
      (is (nil? (data/planner-context ds "2026-03-09" today)))
      (started ds {:A [squat wall] :B [plank]})
      (let [c (data/planner-context ds "2026-03-09" today)]
        (is (= [2 20 :learn 2 "2026-07-08"]
               ((juxt :week :weeks :phase :sessions_this_week :no_heavy_legs_from) c)))
        (is (= {:exercises ["Back squat" "Wall sit"] :plan_as "GYM_LOWER"} (dissoc (get-in c [:sessions :A]) :minutes)))
        (is (= "GYM_UPPER" (get-in c [:sessions :B :plan_as])))
        (is (not (contains? c :logged_without_recording))))
      (testing "near the goal it is one short session"
        (let [c (data/planner-context ds "2026-07-06" today)]
          (is (= [19 :keep 1 "GYM_MAINT"]
                 ((juxt :week :phase :sessions_this_week #(get-in % [:sessions :A :plan_as])) c)))))
      (testing "a log without a recording is told, one with it comes with the activity"
        (data/save-log! ds "log-00001" (log today "A" (did "squat" 10 60 3)) today)
        (is (= [today] (map :date (:logged_without_recording (data/planner-context ds "2026-03-09" today)))))
        (recorded! ds 2 "18:00:00" "strength_training")
        (is (not (contains? (data/planner-context ds "2026-03-09" today) :logged_without_recording)))))))

(deftest progress-per-exercise
  (with-athlete {}
    (fn [ds]
      (started ds {:A [squat] :B [plank]})
      (data/save-log! ds "log-00001" (log "2026-03-02" "A" (did "squat" 10 60 3)) today)
      (data/save-log! ds "log-00002" (log today "A" (did "squat" 10 62.5 3) (did "plank" 35 nil 2)) today)
      (is (= [{:exercise "squat" :points [{:date "2026-03-02" :kg 60 :reps 10} {:date today :kg 62.5 :reps 10}]}
              {:exercise "plank" :points [{:date today :kg nil :reps 35}]}]
             (:progress (data/overview ds today)))))))

(deftest for-a-swap-and-the-weeks-goal
  (with-athlete {}
    (fn [ds]
      (testing "an exercise's own logs come along, however many sessions ago"
        (data/save-log! ds "log-old01" (log "2026-01-01" "A" (did "hipthrust" 6 80 3)) today)
        (dotimes [n 31]
          (data/save-log! ds (str "log-new" (+ 10 n))
                          (log (season/add-days "2026-01-20" n) "A" (did "squat" 10 60 3)) today))
        (let [{:keys [logs earlier]} (data/overview ds today)
              of (fn [id] (some #(when (= id (:exercise %)) (map (juxt :date (comp :kg first :sets)) (:logs %)))
                                earlier))]
          (is (not-any? #(= "2026-01-01" (:date %)) logs) "31 sessions came after it")
          (is (= [["2026-01-01" 80]] (map (fn [[d kg]] [d (long kg)]) (of "hipthrust"))))
          (is (= ["2026-02-19" "2026-02-18" "2026-02-17"] (map first (of "squat"))) "the newest first")
          (is (nil? (of "row")))))
      (testing "the days with strength on the watch, this week, planned or not"
        (recorded! ds 2 "18:00:00" "strength_training")
        (recorded! ds 3 "19:00:00" "strength_training")
        (recorded! ds 4 "20:00:00" "yoga")
        (is (= [today] (:recorded (data/overview ds today))))
        (is (= [] (:recorded (data/overview ds "2026-03-09"))) "another week")))))
