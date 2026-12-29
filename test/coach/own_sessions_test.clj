(ns coach.own-sessions-test
  "The athlete's own sessions and extra training: matching, protection, load, and the suggestion they start."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.adapt :as adapt]
            [coach.api :as api]
            [coach.athlete :as athlete]
            [coach.auth :as auth]
            [coach.claude :as claude]
            [coach.coros-auth :as coros-auth]
            [coach.coros-mcp :as coros]
            [coach.db :as db]
            [coach.garmin-mcp :as garmin]
            [coach.plan :as plan]
            [coach.plan-rules :as rules]
            [coach.planner :as planner]
            [coach.push :as push]
            [coach.readiness :as readiness]
            [coach.season :as season]
            [coach.translate :as translate]
            [next.jdbc :as jdbc]
            [reitit.ring :as ring]))

(def today "2027-01-14") ; a Thursday
(def monday "2027-01-11")
(def next-monday "2027-01-18")

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-own" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- activity [id date sport mins & [time]]
  {:id id :date date :start_time_local (str date " " (or time "08:00:00")) :sport sport :name "x"
   :moving_s (* 60 mins) :raw "{}" :fetched_at "x"})

(defn- session [date id mins]
  {:date date :slot "AM" :session_id id :title "t" :duration_min mins :distance_km 0 :intensity "Z2"
   :description "d" :reason "r" :goal "g" :blocks []})

(defn- week-proposal! [ds & sessions]
  (let [id (plan/create-proposal! ds next-monday "test")]
    (plan/finish-proposal! ds id {:context {} :warnings [] :usage {}
                                  :response {:summary "s" :warnings [] :workouts (vec sessions)}})
    id))

(defn- ids [ds from to] (mapv :session_id (plan/workouts ds from to)))

(defmacro ^:private pinned [& body]
  `(with-redefs [plan/today (constantly today) season/today (constantly today)
                 claude/translate-soon! (constantly nil)
                 athlete/sport (constantly :running) athlete/settings (constantly {})]
     ~@body))

(deftest estimated-load-test
  (testing "hours x IF^2 x 100, by hand"
    (is (= [84.5 121.68 162.0]
           (for [e ["EASY" "MOD" "HARD"]]
             (/ (Math/round (* 100 (rules/own-load {:session_id (str "OWN_RIDE_" e) :duration_min 120}))) 100.0)))))
  (is (nil? (rules/own-load {:session_id "RIDE" :duration_min 120})) "the coach's sessions have none"))

(deftest own-ids-test
  (is (= "OWN_HIKE_EASY" (rules/own-id :running "HIKE" "EASY")))
  (is (= :mountain (rules/kind {:session_id (rules/own-id :mountain "HIKE" "EASY")}))
      "a mountain athlete's hike counts")
  (is (nil? (rules/own-id :running "RIDE" "MAX")))
  (is (nil? (rules/own-id :running "THR" "EASY")))
  (is (= [true false false] (map #(rules/hard? {:session_id %}) ["OWN_RIDE_HARD" "OWN_RIDE_MOD" "OWN_GYM_HARD"])))
  (is (not-any? #(str/starts-with? % "OWN") (rules/session-ids :running)) "never offered to Claude"))

(deftest matching-test
  (let [day  "2027-01-13"
        w    (fn [id sid mins] (assoc (session day sid mins) :id id :status "planned"))
        ws   [(w 1 "RIDE" 60) (w 2 "OWN_RIDE_EASY" 120)]
        show (fn [ws as & [links]]
               (into {} (map (juxt :id (juxt :status :activity_id))) (plan/with-done ws as today links)))]
    (testing "the closest time wins, not the first session"
      (is (= {1 ["missed" nil] 2 ["done" 9]} (show ws [(activity 9 day "cycling" 118)])))
      (is (= {1 ["done" 9] 2 ["missed" nil]} (show ws [(activity 9 day "cycling" 62)])))
      (is (= {1 ["done" 8] 2 ["done" 9]}
             (show ws [(activity 8 day "cycling" 61 "18:00:00") (activity 9 day "cycling" 118 "07:00:00")]))))
    (testing "the coach's session gets what fitted it best, not what comes first in the list"
      (is (= {1 ["missed" nil] 3 ["done" 9] 2 ["missed" nil]}
             (show [(w 1 "RIDE" 30) (w 3 "RIDE" 90) (w 2 "OWN_RIDE_EASY" 120)] [(activity 9 day "cycling" 90)]))))
    (testing "the athlete's correction comes first"
      (is (= {1 ["done" 9] 2 ["missed" nil]} (show ws [(activity 9 day "cycling" 118)] {9 1})))
      (is (= {1 ["missed" nil]} (show [(w 1 "RIDE" 60)] [(activity 9 day "cycling" 60)] {9 nil})) "extra")
      (is (= {1 ["done" 9]} (show [(w 1 "EASY" 60)] [(activity 9 day "cycling" 60)] {9 1}))
          "instead, in another sport")
      (is (= {1 ["done" 9]} (show [(w 1 "RIDE" 60)] [(activity 9 day "cycling" 60)] {9 77}))
          "a session that is gone corrects nothing"))
    (testing "a sport the coach never plans"
      (is (= {3 ["done" 9]} (show [(w 3 "OWN_OTHER_HARD" 90)] [(activity 9 day "rock_climbing" 80)])))
      (is (= {3 ["missed" nil]} (show [(w 3 "OWN_OTHER_HARD" 90)] [(activity 9 day "running" 80)]))))))

(deftest extra-test
  (pinned
   (let [ds (temp-ds)
         run  (plan/add-workout! ds (session "2027-01-12" "EASY" 45))
         ride (plan/add-workout! ds (session "2027-01-13" "OWN_RIDE_EASY" 120))
         as   [(activity 1 "2027-01-12" "running" 45) (activity 2 "2027-01-13" "cycling" 118)
               (activity 3 "2027-01-13" "walking" 30 "18:00:00") (activity 4 "2027-01-06" "cycling" 60)]
         extra #(mapv (juxt :id :workout_id) (plan/extras ds "2027-01-04" today))]
     (db/upsert-activities! ds as)
     (is (= [[2 ride] [3 nil]] (extra)) "not the planned run, and nothing in a week without a plan of the coach's")
     (is (= [[2 ride] [3 nil]] (mapv (juxt :id :workout_id) (plan/extras ds "2027-01-13" "2027-01-13")))
         "a day alone knows its week")
     (testing "planned and extra time add up to all recorded time of the week"
       (let [ws    (plan/workouts ds monday "2027-01-17")
             extra (reduce + (map :moving_s (plan/extras ds monday "2027-01-17")))
             done  (into #{} (comp (remove :own) (keep :activity_id)) ws)]
         (is (== (* 60 (+ 45 118 30)) (+ extra (reduce + (map :moving_s (filter (comp done :id) as))))))))
     (testing "corrections"
       (is (= {:extra false :workout_id run}
              (select-keys (plan/activity-match ds (first as)) [:extra :workout_id])))
       (plan/link-activity! ds 1 nil)
       (is (= [[1 nil] [2 ride] [3 nil]] (extra)))
       (is (= "missed" (:status (plan/workout ds run))))
       (plan/link-activity! ds 1 run)
       (is (= "done" (:status (plan/workout ds run))))
       (is (thrown? clojure.lang.ExceptionInfo (plan/link-activity! ds 1 ride)) "another day")
       (testing "a session is explained by one activity"
         (plan/link-activity! ds 3 ride)
         (plan/link-activity! ds 2 ride)
         (is (= {1 run 2 ride} (plan/links ds monday today))))))))

(deftest week-without-the-coach-test
  (pinned
   (let [ds   (temp-ds)
         ride (plan/add-workout! ds (session "2027-01-13" "OWN_RIDE_EASY" 120))
         as   [(activity 2 "2027-01-13" "cycling" 118) (activity 3 "2027-01-12" "running" 30)]]
     (db/upsert-activities! ds as)
     (is (= [[2 ride]] (mapv (juxt :id :workout_id) (plan/extras ds monday today)))
         "an own session stays extra once recorded; the run came on top of nothing")
     (is (= {:extra true :workout_id ride} (dissoc (plan/activity-match ds (first as)) :choices)))
     (is (= {:extra false :workout_id nil :choices []} (plan/activity-match ds (second as)))))))

(deftest protected-test
  (pinned
   (testing "accepting a week replaces the coach's sessions only"
     (let [ds (temp-ds)]
       (plan/add-workout! ds (session "2027-01-20" "OWN_RIDE_EASY" 120))
       (plan/add-workout! ds (session "2027-01-21" "TEMPO" 50))
       (plan/accept-all! ds (week-proposal! ds (session "2027-01-19" "EASY" 45)) true)
       (is (= ["EASY" "OWN_RIDE_EASY"] (ids ds next-monday "2027-01-24")))
       (testing "and deleting the season plan cancels the coach's only"
         (is (= 1 (plan/clear-upcoming! ds today)))
         (is (= ["OWN_RIDE_EASY"] (ids ds next-monday "2027-01-24"))))))
   (testing "a week with only own sessions is still planned"
     (let [ds (temp-ds)]
       (with-redefs [plan/current-season
                     (constantly {:ongoing true
                                  :weeks (for [i (range 4)] {:monday (season/add-days monday (* 7 i))})})]
         (plan/add-workout! ds (session "2027-01-20" "OWN_RIDE_EASY" 120))
         (is (= [next-monday "2027-01-25"] (planner/weeks-to-plan ds today)))
         (plan/add-workout! ds (session "2027-01-20" "EASY" 40))
         (is (= ["2027-01-25"] (planner/weeks-to-plan ds today))))))
   (testing "Claude's change to an own session is dropped, one to the coach's kept"
     (let [ds   (temp-ds)
           own  (plan/add-workout! ds (session "2027-01-16" "OWN_RIDE_EASY" 120))
           run  (plan/add-workout! ds (session "2027-01-17" "EASY" 60))
           resp {:summary "s" :warnings []
                 :changes (vec (for [id [own run], op ["change" "remove"]]
                                 (merge (session "2027-01-17" "EASY" 30) {:op op :workout_id id})))}
           out  (planner/validate-adjustment today "2027-01-24" resp (plan/workouts ds today "2027-01-24")
                                             (constantly {}) {:sport :running})]
       (is (= [run run] (map :workout_id (:changes (:response out)))))))
   (testing "a bad morning changes the coach's sessions only"
     (let [bad (fn [sid] (:changes (readiness/check [{:hrv_avg 20 :rhr 90}] [(assoc (session today sid 60) :id 1)]
                                                    {:hrv_low 40 :rhr_high 60} nil :running)))]
       (is (= "REST" (:to (first (bad "EASY")))))
       (is (= [] (bad "OWN_RUN_HARD")))))))

(deftest own-hard-session-counts-test
  (let [warns (fn [own]
                (:warnings (planner/validate next-monday
                                             {:summary "s" :warnings []
                                              :targets {:run_km 10 :run_min 50 :longest_run "x" :quality "x"}
                                              :workouts [(session "2027-01-19" "TEMPO" 50)]}
                                             {:target_week {}} {:sport :running :own own})))
        near? #(boolean (some (partial re-find #"consecutive days") %))]
    (pinned
     (is (not (near? (warns []))))
     (is (near? (warns [(session "2027-01-20" "OWN_RIDE_HARD" 90)])))
     (is (not (near? (warns [(session "2027-01-20" "OWN_RIDE_EASY" 90)])))))))

(deftest signal-test
  (let [run   (assoc (session "2027-01-16" "TEMPO" 60) :id 1 :status "planned" :created_at "2027-01-10T08:00:00Z")
        ride  (fn [mins & {:as m}] (merge (session "2027-01-15" "OWN_RIDE_EASY" mins)
                                          {:id 2 :status "planned" :updated_at "2027-01-12T08:00:00Z"} m))
        sigs  (fn [m] (map :id (adapt/signals (merge {:today today :acts [] :wellness [] :settings {} :ctl 50} m))))
        extra (fn [tss & {:as m}] [(merge {:id 9 :date "2027-01-13" :tss tss} m)])]
    (testing "recorded: from the athlete's average day on, and at least 30"
      (is (= [] (sigs {:workouts [run] :extra (extra 49.9)})))
      (is (= [:extra] (sigs {:workouts [run] :extra (extra 50)})))
      (is (= [] (sigs {:workouts [run] :ctl 12 :extra (extra 29.9)})))
      (is (= [:extra] (sigs {:workouts [run] :ctl 12 :extra (extra 30)})))
      (is (= [:extra] (sigs {:workouts [run] :extra (into (extra 25) (extra 25))})) "a day's sessions add up"))
    (testing "not once it is two days old, nor without anything left to adapt"
      (is (= [] (sigs {:workouts [run] :extra (extra 90 :date "2027-01-12")})))
      (is (= [] (sigs {:workouts [] :extra (extra 90)}))))
    (testing "an own session that went as planned doesn't count twice, one that grew does"
      (is (= [] (sigs {:workouts [run] :extra (extra 90 :workout_id 2)})))
      (is (= [:extra] (sigs {:workouts [run] :extra (extra 90 :workout_id 2 :deviation :long)}))))
    (testing "ahead: 71 min easy are 49.99 TSS, 72 min 50.7 (h x 0.65^2 x 100)"
      (is (= [] (sigs {:workouts [run (ride 71)]})))
      (is (= [:own-session] (sigs {:workouts [run (ride 72)]}))))
    (testing "not where the coach planned the week with the own session in it, or it is dropped"
      (is (= [] (sigs {:workouts [run (ride 120 :updated_at "2027-01-09T08:00:00Z")]})))
      (is (= [] (sigs {:workouts [run (ride 120 :status "skipped")]}))))
    (testing "a day's own sessions count together: 40 min easy are 28.2 TSS, two of them 56.3"
      (is (= [] (sigs {:workouts [run (ride 40)]})))
      (is (= [:own-session :own-session] (sigs {:workouts [run (ride 40) (ride 40 :id 3)]})))
      (is (= [] (sigs {:workouts [run (ride 40) (ride 40 :id 3 :date "2027-01-17")]}))))
    (testing "over the end of the week: up to 3 days after it"
      (let [on #(vector (assoc run :date %) (ride 120 :date "2027-01-17"))]
        (is (= [:own-session] (sigs {:workouts (on "2027-01-20")})))
        (is (= [] (sigs {:workouts (on "2027-01-21")})))))
    (testing "what has had its suggestion is left out, what came later the same day counts by itself"
      (let [two [{:id 9 :date "2027-01-13" :tss 60} {:id 10 :date "2027-01-13" :tss 150}]]
        (is (= [] (sigs {:workouts [run] :extra (take 1 two) :asked [9]})))
        (is (= [:extra] (sigs {:workouts [run] :extra two :asked [9]})))
        (is (= [] (sigs {:workouts [run] :asked [9] :extra [(first two) (assoc (second two) :tss 49)]})))))
    (testing "a dropped one of one's own is no missed key session, nor missing time of the coach's plan"
      (is (= [] (sigs {:workouts [run (ride 90 :date "2027-01-12" :session_id "OWN_RUN_HARD" :status "missed")]}))))))

(defn- fake-adjust!
  "Stands in for the request: the proposal is stored as Claude's answer would be, with session `target` made shorter."
  [target]
  (fn [ds sigs note & _]
    (let [id (plan/create-proposal! ds monday "test" {:kind "adjust" :scope-end "2027-01-24" :signals sigs})]
      (plan/finish-proposal! ds id {:context {:athlete_note note} :warnings [] :usage {}
                                    :response {:summary "s" :warnings []
                                               :changes [(assoc (session "2027-01-16" "TEMPO" 30)
                                                                :op "change" :workout_id target)]}})
      id)))

(defn- failing-adjust! [ds sigs & _]
  (let [id (plan/create-proposal! ds monday "test" {:kind "adjust" :signals sigs})]
    (plan/fail-proposal! ds id "limit reached")
    id))

(defmacro with-claude
  "Runs `body` with a fresh database and the ID of a coach session on 16 January, bound to the two names."
  [[ds target] & body]
  `(pinned
    (let [~ds     (temp-ds)
          ~target (plan/add-workout! ~ds (session "2027-01-16" "TEMPO" 60))]
      (Thread/sleep 5) ; the coach planned first
      (with-redefs [claude/api-key? (constantly true) athlete/content (constantly "x")
                    planner/plan-ahead! (constantly [])
                    planner/propose-adjustment! (fake-adjust! ~target)]
        ~@body))))

(defn- own! [ds mins] (plan/add-workout! ds (session "2027-01-15" "OWN_RIDE_EASY" mins)))
(defn- mins! [ds id mins] (plan/update-own! ds id (session "2027-01-15" "OWN_RIDE_EASY" mins)))
(defn- change!
  "What the PUT route does: changes own session `id` and looks at the days around it."
  [ds id f]
  (let [was (plan/workout ds id)]
    (f)
    (planner/suggest-around! ds id nil was)))
(defn- status [ds p] (:status (plan/proposal ds p)))
(defn- signal-ids [ds p] (mapv :id (:signals (plan/proposal ds p))))

(deftest suggestion-test
  (with-claude [ds _]
    (is (nil? (planner/suggest-around! ds (own! ds 30))) "too light")
    (let [id (own! ds 120) p1 (planner/suggest-around! ds id)]
      (is (= "open" (status ds p1)))
      (is (nil? (planner/suggest-around! ds id)) "once")
      (is (= [] (filter (comp #{:own-session} :id) (planner/open-signals ds today))) "asked for, so no longer shown")
      (plan/update-own! ds id (assoc (session "2027-01-15" "OWN_RIDE_EASY" 120) :title "With friends"))
      (is (nil? (planner/suggest-around! ds id)) "a new name is no new question")
      (mins! ds id 180)
      (let [p2 (planner/suggest-around! ds id)]
        (is (= ["withdrawn" "open"] [(status ds p1) (status ds p2)]) "the new one takes the old one's place")
        (is (= [p2] (map :id (plan/open-proposals ds))) "and nothing stays open out of sight"))
      (mins! ds id 120)
      (is (some? (planner/suggest-around! ds id)) "changed back: again")))
  (with-redefs [claude/api-key? (constantly false)]
    (is (nil? (planner/suggest-around! (temp-ds) 1)) "works without a Claude key")))

(deftest rename-after-planning-test
  (pinned
   (let [ds (temp-ds) id (own! ds 120)]
     (Thread/sleep 5)
     (plan/add-workout! ds (session "2027-01-16" "TEMPO" 60))
     (Thread/sleep 5)
     (plan/update-own! ds id (assoc (session "2027-01-15" "OWN_RIDE_EASY" 120) :title "With friends"))
     (is (= [] (planner/open-signals ds today)) "the coach planned with it: its name changes nothing")
     (with-redefs [claude/api-key? (constantly true) athlete/content (constantly "x")
                   planner/propose-adjustment! (fake-adjust! 2)]
       (is (nil? (change! ds id #(plan/update-own! ds id (assoc (session "2027-01-15" "OWN_RIDE_EASY" 120)
                                                                :title "Again" :distance_km 40.0))))
           "nor does it count as lighter"))
     (mins! ds id 150)
     (is (= [:own-session] (map :id (planner/open-signals ds today)))))))

(deftest lighter-or-gone-test
  (testing "nothing of the suggestion was accepted: it is taken back, without a new request"
    (doseq [change [(fn [ds id] (mins! ds id 30) (planner/suggest-around! ds id))
                    (fn [ds id] (let [w (plan/workout ds id)]
                                  (plan/delete-workout! ds id)
                                  (planner/suggest-around! ds id w)))]]
      (with-claude [ds _]
        (let [id (own! ds 120) p (planner/suggest-around! ds id)]
          (is (nil? (change ds id)))
          (is (= "withdrawn" (status ds p)))
          (is (= [] (plan/open-proposals ds)))))))
  (testing "it was accepted: asked how the days go back"
    (with-claude [ds target]
      (let [id (own! ds 120) p1 (planner/suggest-around! ds id)]
        (plan/accept-all! ds p1 false)
        (is (= 30 (:duration_min (plan/workout ds target))))
        (let [p2 (change! ds id #(mins! ds id 30))]
          (is (re-find #"2027-01-15 is off, lighter" (:message (first (:signals (plan/proposal ds p2))))))
          (is (nil? (planner/suggest-around! ds id)) "once")
          (is (= [] (planner/open-signals ds today)))))))
  (testing "skipped and taken up again: the question is open again"
    (with-claude [ds _]
      (let [id (own! ds 120)]
        (planner/suggest-around! ds id)
        (let [w (plan/workout ds id)]
          (plan/update-workout! ds id {:status "skipped"})
          (is (nil? (planner/suggest-around! ds id w))))
        (plan/update-workout! ds id {:status "planned"})
        (is (some? (planner/suggest-around! ds id))))))
  (testing "the coach had planned the days with it: asked how they go back"
    (doseq [change [(fn [ds id] (let [w (plan/workout ds id)]
                                  (plan/delete-workout! ds id)
                                  (planner/suggest-around! ds id w)))
                    (fn [ds id] (let [w (plan/workout ds id)]
                                  (mins! ds id 30)
                                  (planner/suggest-around! ds id nil w)))]]
      (with-claude [ds _]
        (let [id (own! ds 120)]
          (Thread/sleep 5)
          (plan/add-workout! ds (session "2027-01-17" "LONG" 90))
          (jdbc/execute! ds ["DELETE FROM planned_workouts WHERE session_id = 'TEMPO'"])
          (is (nil? (planner/suggest-around! ds id)) "planned with it: nothing to do")
          (is (some? (change ds id)))))))
  (testing "two of 40 min, 28.2 TSS each: only together above 30; one suggestion for both, gone with one of them"
    (with-claude [ds _]
      (let [a  (own! ds 40)
            p0 (planner/suggest-around! ds a)
            b  (own! ds 40)
            p  (planner/suggest-around! ds b)]
        (is (nil? p0))
        (is (= #{a b} (set (map :workout_id (:signals (plan/proposal ds p))))))
        (is (= [] (map :id (planner/open-signals ds today))) "both are answered")
        (let [w (plan/workout ds b)]
          (plan/delete-workout! ds b)
          (is (nil? (planner/suggest-around! ds b w))))
        (is (= "withdrawn" (status ds p))))))
  (testing "of two heavy ones one goes: the other gets its own suggestion"
    (with-claude [ds _]
      (let [a (own! ds 120) b (own! ds 120)
            p (planner/suggest-around! ds a)
            w (plan/workout ds b)]
        (plan/delete-workout! ds b)
        (let [p2 (planner/suggest-around! ds b w)]
          (is (= ["withdrawn" "open"] [(status ds p) (status ds p2)]))
          (is (= [a] (map :workout_id (:signals (plan/proposal ds p2)))))))))
  (testing "a light one never had a suggestion"
    (with-claude [ds _]
      (let [id (own! ds 30)] (is (nil? (planner/suggest-around! ds id {:id id :date "2027-01-15"})))))))

(deftest other-adjustments-test
  (testing "one that is open for another reason: its signals and note go along"
    (with-claude [ds _]
      (let [p1 (planner/propose-adjustment! ds [{:id :pain :message "knee"}] "sick since Monday")
            p2 (planner/suggest-around! ds (own! ds 120))]
        (is (= "withdrawn" (status ds p1)))
        (is (= ["own-session" "pain"] (signal-ids ds p2)))
        (is (str/includes? (:context (first (db/query ds ["SELECT context FROM plan_proposals WHERE id = ?" p2])))
                           "sick since Monday")))))
  (testing "one still being made gives way too, its note goes along; its late answer changes nothing"
    (with-claude [ds target]
      (let [p1 (plan/create-proposal! ds monday "test" {:kind "adjust" :scope-end "2027-01-24" :signals []})]
        (jdbc/execute! ds ["UPDATE plan_proposals SET context = '{\"athlete_note\":\"sick\"}' WHERE id = ?" p1])
        (let [p2 (planner/suggest-around! ds (own! ds 120))]
          (plan/finish-proposal! ds p1 {:context {} :warnings [] :usage {}
                                        :response {:summary "late" :warnings []
                                                   :changes [(assoc (session "2027-01-16" "TEMPO" 20)
                                                                    :op "change" :workout_id target)]}})
          (plan/fail-proposal! ds p1 "late")
          (is (= ["withdrawn" "open"] [(status ds p1) (status ds p2)]))
          (is (= [p2] (map :id (plan/open-proposals ds))))
          (is (str/includes? (:context (first (db/query ds ["SELECT context FROM plan_proposals WHERE id = ?" p2])))
                             "sick")))))))

(deftest two-days-test
  (with-claude [ds _]
    (let [fri (own! ds 120)
          p1  (planner/suggest-around! ds fri)
          sun (plan/add-workout! ds (session "2027-01-17" "OWN_RIDE_EASY" 120))
          p2  (planner/suggest-around! ds sun)]
      (is (= "withdrawn" (status ds p1)))
      (is (= #{fri sun} (set (map :workout_id (:signals (plan/proposal ds p2)))))
          "the open question of the other day goes along")
      (plan/accept-all! ds p2 false)
      (let [w (plan/workout ds fri)]
        (plan/delete-workout! ds fri)
        (let [p3 (planner/suggest-around! ds fri w)]
          (is (= [[fri (str "back:" fri ":2027-01-15")]]
                 (map (juxt :workout_id :key) (:signals (plan/proposal ds p3))))))))))

(deftest fitted-test
  (testing "accepted, edited while requests fail, then removed: still asked how the days go back"
    (with-claude [ds _]
      (let [id (own! ds 120)]
        (plan/accept-all! ds (planner/suggest-around! ds id) false)
        (with-redefs [planner/propose-adjustment! failing-adjust!] (change! ds id #(mins! ds id 180)))
        (let [w (plan/workout ds id)]
          (plan/delete-workout! ds id)
          (is (= [(str "back:" id ":2027-01-15")]
                 (map :key (:signals (plan/proposal ds (planner/suggest-around! ds id w))))))))))
  (testing "accepted, moved, and back again before anything else was accepted: the days fit already"
    (with-claude [ds _]
      (let [id (own! ds 120)]
        (plan/accept-all! ds (planner/suggest-around! ds id) false)
        (let [p (change! ds id #(plan/update-own! ds id (session "2027-01-17" "OWN_RIDE_EASY" 120)))]
          (is (nil? (change! ds id #(mins! ds id 120))))
          (is (= "withdrawn" (status ds p)))
          (is (= [] (planner/open-signals ds today)))))))
  (testing "accepted, skipped by mistake and taken up again: nothing to ask, the first question is taken back"
    (with-claude [ds _]
      (let [id (own! ds 120)]
        (plan/accept-all! ds (planner/suggest-around! ds id) false)
        (let [w (plan/workout ds id)
              p (do (plan/update-workout! ds id {:status "skipped"}) (planner/suggest-around! ds id w))]
          (is (some? p))
          (plan/update-workout! ds id {:status "planned"})
          (is (nil? (planner/suggest-around! ds id)))
          (is (= "withdrawn" (status ds p)))
          (is (= [] (planner/open-signals ds today)))))))
  (testing "a skipped one that is then removed was asked about already"
    (with-claude [ds _]
      (let [id (own! ds 120)]
        (plan/accept-all! ds (planner/suggest-around! ds id) false)
        (let [w (plan/workout ds id)]
          (plan/update-workout! ds id {:status "skipped"})
          (is (some? (planner/suggest-around! ds id w))))
        (let [w (plan/workout ds id)]
          (plan/delete-workout! ds id)
          (is (nil? (planner/suggest-around! ds id w)))))))
  (testing "the coach planned part of the days with it: asked, though an older session is near too"
    (with-claude [ds _]
      (let [id (own! ds 120)]
        (Thread/sleep 5)
        (plan/add-workout! ds (session "2027-01-17" "LONG" 90))
        (let [w (plan/workout ds id)]
          (plan/delete-workout! ds id)
          (is (some? (planner/suggest-around! ds id w))))))))

(deftest what-goes-along-test
  (testing "an old note and its signals are over"
    (with-claude [ds _]
      (let [p1 (planner/propose-adjustment! ds [{:id :pain :message "knee"}] "sick since yesterday")]
        (jdbc/execute! ds ["UPDATE plan_proposals SET created_at = '2026-01-10T08:00:00Z' WHERE id = ?" p1])
        (let [p2 (planner/suggest-around! ds (own! ds 120))]
          (is (= ["own-session"] (signal-ids ds p2)))
          (is (= [{:context "{\"athlete_note\":null}"}]
                 (db/query ds ["SELECT context FROM plan_proposals WHERE id = ?" p2])))))))
  (testing "a ride done meanwhile: its open question about the days after it stays"
    (with-claude [ds _]
      (let [ride (plan/add-workout! ds (session today "OWN_RIDE_EASY" 120))
            _    (planner/suggest-around! ds ride)
            _    (db/upsert-activities! ds [(activity 7 today "cycling" 120)])
            p2   (planner/suggest-around! ds (plan/add-workout! ds (session "2027-01-17" "OWN_RIDE_EASY" 120)))]
        (is (contains? (set (map :workout_id (:signals (plan/proposal ds p2)))) ride))))))

(deftest moved-test
  (let [to (fn [ds id date] (change! ds id #(plan/update-own! ds id (session date "OWN_RIDE_EASY" 120))))]
    (testing "accepted, then moved within the week: both days are named"
      (with-claude [ds _]
        (let [id (own! ds 120)]
          (plan/accept-all! ds (planner/suggest-around! ds id) false)
          (let [sigs (:signals (plan/proposal ds (to ds id "2027-01-17")))]
            (is (= #{(str "back:" id ":2027-01-15") (adapt/own-key (plan/workout ds id))} (set (map :key sigs))))))))
    (testing "to a day far from the coach's sessions: only the old day is asked about, by its own date"
      (with-claude [ds _]
        (let [id (own! ds 120)]
          (plan/accept-all! ds (planner/suggest-around! ds id) false)
          (is (= [(str "back:" id ":2027-01-15")] (map :key (:signals (plan/proposal ds (to ds id "2027-02-20")))))))))
    (testing "nothing accepted: only the new day"
      (with-claude [ds _]
        (let [id (own! ds 120)]
          (planner/suggest-around! ds id)
          (is (= [(adapt/own-key (assoc (plan/workout ds id) :date "2027-01-17"))]
                 (map :key (:signals (plan/proposal ds (to ds id "2027-01-17")))))))))))

(deftest back-again-test
  (testing "the question how days go back stays open when its request fails, and when another one takes its place"
    (with-claude [ds _]
      (let [id (own! ds 120) back (str "back:" id ":2027-01-15")]
        (plan/accept-all! ds (planner/suggest-around! ds id) false)
        (with-redefs [planner/propose-adjustment! failing-adjust!]
          (change! ds id #(mins! ds id 30)))
        (is (= [back] (map :key (planner/open-signals ds today))))
        (let [p (planner/replan! ds nil)
              q (planner/suggest-around! ds (plan/add-workout! ds (session "2027-01-17" "OWN_RIDE_EASY" 120)))]
          (is (= [back] (map :key (:signals (plan/proposal ds p)))))
          (is (contains? (set (map :key (:signals (plan/proposal ds q)))) back))
          (is (= [] (planner/open-signals ds today)))))))
  (testing "it isn't asked any more once its day is over"
    (with-claude [ds _]
      (let [id (own! ds 120)]
        (plan/accept-all! ds (planner/suggest-around! ds id) false)
        (with-redefs [planner/propose-adjustment! failing-adjust!]
          (change! ds id #(mins! ds id 30)))
        (is (= 1 (count (planner/open-signals ds today))))
        (is (= [] (filter (comp #{:own-session} :id) (planner/open-signals ds "2027-01-16"))))))))

(deftest failed-request-test
  (with-claude [ds _]
    (with-redefs [planner/propose-adjustment! failing-adjust!]
      (db/upsert-activities! ds [(activity 7 "2027-01-13" "cycling" 120)])
      (db/upsert-metrics! ds [{:activity_id 7 :tss 200.0 :tss_method "hrTSS" :peaks {}}])
      (planner/suggest-around! ds (own! ds 400))
      (planner/replan! ds nil))
    (is (= #{:own-session :extra} (set (map :id (planner/open-signals ds today)))) "a failed request asks again")
    (planner/replan! ds nil)
    (is (= []
           (map :id (planner/open-signals ds today))) "an answered one doesn't, also when the athlete asked for it")))

(deftest request-test
  (pinned
   (with-redefs [athlete/race (constantly nil)]
     (let [ds   (temp-ds)
           rows #(plan/request-rows (plan/workouts ds today "2027-01-24") [:id :date :session_id :title])
           msg  (fn [sigs] (planner/adjust-message {:plan_in_scope (rows) :signals sigs} today "2027-01-24"))]
       (plan/add-workout! ds (session "2027-01-16" "TEMPO" 60))
       (is (= #{:id :date :session_id :title} (set (keys (first (rows))))) "the coach's sessions as before")
       (is (str/ends-with? (msg [{:id :hrv-unbalanced}])
                           (json/write-str {:plan_in_scope (rows) :signals [{:id :hrv-unbalanced}]})) "nothing added")
       (is (str/includes? (msg [{:id :extra}]) "Never add training to make up"))
       (plan/add-workout! ds (session "2027-01-15" "OWN_RIDE_HARD" 60))
       (is (= {:own true :sport "RIDE" :effort "HARD"} (select-keys (first (rows)) [:own :sport :effort :session_id])))
       (is (str/includes? (msg []) "never change, move, remove"))))))

(deftest form-test
  (let [ok  {:date "2027-01-16" :slot "PM" :sport "RIDE" :effort "EASY" :title " With Anna " :duration_min 120}
        w   #(plan/own-workout :running (merge ok %) today)
        bad #(is (thrown? clojure.lang.ExceptionInfo (w %)))]
    (is (= {:date "2027-01-16" :slot "PM" :session_id "OWN_RIDE_EASY" :title "With Anna" :duration_min 120 :blocks []}
           (select-keys (w {}) [:date :slot :session_id :title :duration_min :blocks])))
    (bad {:date "2027-01-13"}) (bad {:date "soon"}) (bad {:sport "THR"}) (bad {:effort nil}) (bad {:duration_min 0})
    (bad {:duration_min nil}) (bad {:duration_min 1441})))

(deftest old-database-test
  (pinned
   (let [ds (temp-ds)]
     (plan/add-workout! ds (session "2027-01-16" "TEMPO" 60))
     (jdbc/execute! ds ["DROP TABLE activity_plan"]) ; a database from before
     (let [before (db/query ds ["SELECT * FROM planned_workouts"])]
       (db/migrate! ds)
       (is (= before (db/query ds ["SELECT * FROM planned_workouts"])))
       (is (= ["TEMPO"] (ids ds today "2027-01-24")))))))

(deftest names-test
  (testing "the names the athlete gives are neither sent to be translated nor replaced"
    (pinned
     (let [ds (temp-ds)]
       (plan/add-workout! ds (assoc (session "2027-01-16" "OWN_RIDE_EASY" 60) :title "Long easy ride"))
       (plan/add-workout! ds (assoc (session "2027-01-16" "RIDE" 60) :title "Quiet hill ride"))
       (with-redefs [athlete/summary (constantly nil)]
         (is (= ["Quiet hill ride"] (filter #(str/includes? % "ride") (translate/current-texts ds)))))
       (translate/store! ds "de" [["Long easy ride" "Lange lockere Fahrt"]])
       (is (= {:workouts [{:own true :title "Long easy ride"} {:title "Lange lockere Fahrt"}]}
              (translate/localize ds "de" {:workouts [{:own true :title "Long easy ride"}
                                                      {:title "Long easy ride"}]}))))))
  (testing "a warning names an own session by its name, or its sport"
    (is (= ["TEMPO" "\"With friends\"" "RIDE"]
           (map rules/shown-id [{:session_id "TEMPO" :title "Tempo"} {:session_id "OWN_RIDE_HARD" :title "With friends"}
                                {:session_id "OWN_RIDE_HARD" :title ""}])))))

(deftest never-sent-to-a-device-test
  (let [ds (temp-ds) sent (atom 0) day (season/add-days (season/today) 1)]
    (with-redefs [auth/connected? (constantly true) coros-auth/connected? (constantly true)
                  garmin/start-writer! (fn [& _] (swap! sent inc)) coros/connect! (fn [& _] (swap! sent inc))]
      (doseq [id ["OWN_RUN_EASY" "OWN_RIDE_HARD" "OWN_SWIM_MOD"]
              :let [w (plan/add-workout! ds (session day id 60))]]
        (is (= [:unsupported :unsupported] (map :reason (vals (push/info (plan/workout ds w))))))
        (is (thrown? clojure.lang.ExceptionInfo (push/garmin! ds w)))
        (is (thrown? clojure.lang.ExceptionInfo (push/coros! ds w)))))
    (is (zero? @sent))))

(deftest routes-test
  (let [ds    (temp-ds)
        day   (season/today)
        asked (atom [])
        app   (ring/ring-handler (ring/router ["/api" (api/plan-routes ds)]))
        call  (fn [method uri & [data]]
                (let [r (app {:request-method method :uri uri
                              :body (some-> data json/write-str .getBytes io/input-stream)})]
                  [(:status r) (some-> (:body r) (json/read-str :key-fn keyword))]))
        form  {:date day :slot "PM" :sport "RIDE" :effort "EASY" :title "x" :duration_min 90}]
    (with-redefs [athlete/sport (constantly :running)
                  planner/suggest-around! (fn [_ id & [w was]]
                                             (swap! asked conj [id (boolean w) (:duration_min was)]) 77)]
      (let [coach (plan/add-workout! ds (session day "EASY" 40))
            [s {:keys [id proposal]}] (call :post "/api/plan/workouts" form)
            uri   (str "/api/plan/workouts/" id)]
        (is (= [201 77] [s proposal]))
        (is (= 400 (first (call :post "/api/plan/workouts" (dissoc form :duration_min)))))
        (is (= 200 (first (call :put (str uri "/own") (assoc form :duration_min 60)))))
        (is (= 60 (:duration_min (plan/workout ds id))))
        (is (= 400 (first (call :put (str "/api/plan/workouts/" coach "/own") form))) "only one's own")
        (is (= "EASY" (:session_id (plan/workout ds coach))))
        (call :patch uri {:status "skipped"})
        (call :patch uri {:status "planned"})
        (call :delete uri)
        (is (nil? (plan/workout ds id)))
        (is (= [[id false nil] [id false 90] [id true nil] [id false nil] [id true nil]] @asked)
            "added, changed, skipped, undone, removed")
        (call :patch (str "/api/plan/workouts/" coach) {:status "skipped"})
        (is (= 5 (count @asked)) "the coach's sessions start none")))))
