(ns coach.strength-plan-test
  "Claude's answers as programs: what is let through, what stays the athlete's."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.db :as db]
            [coach.plan :as plan]
            [coach.planner :as planner]
            [coach.season :as season]
            [coach.strength-data :as data]
            [coach.strength-plan :as strength-plan]))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-strength-plan" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- e [id & [m]] (merge {:exercise id :name "" :sets 3 :reps 10 :kg 0 :why "For running"} m))

(def ^:private answer {:reply "Two sessions." :equipment "gym" :A [(e "squat") (e "plank")] :B [(e "rdl") (e "calf")]})

(defn- with-claude
  "Runs `f` with an athlete, and Claude answering what `respond` makes of a request."
  [respond f]
  (with-redefs [claude/request         (fn [opts] {:response (respond opts) :usage {:model "claude-opus-5-6"}})
                claude/translate-soon! (fn [& _])
                athlete/content        (constantly "# Athlete")
                athlete/sport          (constantly :running)
                athlete/race           (constantly {:name "Test race" :date (season/add-days (season/today) 100)})]
    (f)))

(defn- ask!
  "The proposal after Claude has answered."
  [ds opts]
  (let [id (strength-plan/ask! ds opts (season/today))]
    (loop [n 0]
      (when (and (< n 250) (= "writing" (:status (data/program ds id)))) (Thread/sleep 20) (recur (inc n))))
    (data/program ds id)))

(defn- ids [entries] (mapv :exercise entries))

(deftest a-new-program
  (let [ds (temp-ds) seen (atom nil)]
    (with-claude (fn [opts] (reset! seen opts) answer)
      (fn []
        (let [{:keys [status sessions reply model]} (ask! ds {:equipment "gym" :note " no back squats "})]
          (is (= ["proposed" "Two sessions." "claude-opus-5-6"] [status reply model]))
          (is (= {:A ["squat" "plank"] :B ["rdl" "calf"]} (update-vals sessions ids)))
          (is (nil? (:kg (first (:A sessions)))) "0 is no weight yet"))
        (is (= :strength_plan (:task @seen)))
        (let [message (second (first (:messages @seen)))]
          (is (str/includes? message "\"athlete_words\":\"no back squats\""))
          (is (re-find #"\"weeks\":1[56]" message) "100 days ahead: the race is in the 15th or 16th week")
          (is (not (str/includes? message "\"program\":")) "there is none yet"))
        (is (nil? (data/active ds)) "nothing counts before the yes")))))

(deftest what-an-answer-may-not-hold
  (let [checked #(strength-plan/checked (merge answer %1) (merge {:note "I like the Wall sit"} %2) "now")]
    (is (= ["goblet" "plank"]
           (ids (:A (checked {:equipment "dumbbells" :A [(e "squat") (e "goblet") (e "goblet") (e "plank")]
                              :B [(e "rdldb")]} {}))))
        "no barbell at home, and nothing twice")
    (is (= [["own" "Wall sit"]]
           (map (juxt :exercise :name)
                (:A (checked {:A [(e "own" {:name "Wall sit"}) (e "own" {:name "Burpees"})]} {}))))
        "an exercise of the athlete's own must be one")
    (is (= ["own"] (ids (:A (checked {:A [(e "own" {:name "Burpees"})]}
                                     {:logged [{:exercise "own" :name "burpees"}]})))) "or in a log")
    (is (thrown-with-msg? Exception #"Session A needs an exercise" (checked {:A []} {})))
    (is (thrown-with-msg? Exception #"1 to 6 sets" (checked {:A [(e "squat" {:sets 40})]} {})))))

(deftest a-change-in-words
  (let [ds (temp-ds) seen (atom nil)
        today (season/today)]
    (with-claude (fn [opts] (reset! seen opts)
                   (assoc answer :A [(e "squat" {:kg 60}) (e "deadbug" {:sets 2 :reps 8})]))
      (fn []
        (let [id (data/add-proposal! ds {:status "proposed" :equipment "gym"
                                         :sessions {:A [{:exercise "squat" :sets 3 :reps 10 :kg 40}
                                                        {:exercise "plank" :sets 2 :reps 30 :pin true}]
                                                    :B [{:exercise "calf" :sets 3 :reps 10 :kg 16}]}})]
          (data/accept! ds id today)
          (data/save-log! ds "log-00001" {:date today :session "A"
                                          :exercises [{:exercise "squat" :plan {:sets 3 :reps 10 :kg 57.5}
                                                       :sets (repeat 3 {:reps 10 :kg 57.5 :left 3})}]} today)
          (let [{:keys [change_of sessions]} (ask! ds {:change? true :note "something for the trunk"})
                message (second (first (:messages @seen)))]
            (is (= id change_of))
            (is (str/starts-with? message "Change my strength program"))
            (is (str/includes? message "\"kg\":60") "Claude sees the weight of today")
            (is (str/includes? message "\"always_in\":true"))
            (is (= ["squat" "deadbug" "plank"] (ids (:A sessions))) "what is always in is put back")
            (is (= 40 (:kg (first (:A sessions)))) "the squat goes on following the log"))
          (is (= ["squat" "plank"] (ids (get-in (data/active ds) [:sessions :A]))) "the program is as it was"))
        (is (thrown? Exception (strength-plan/ask! ds {:change? true :note " "} today)))
        (is (thrown? Exception (strength-plan/ask! (temp-ds) {:change? true :note "x"} today)))))))

(deftest claude-knows-sessions-without-a-watch
  (let [ds (temp-ds) today (season/today) seen (atom nil)]
    (with-claude (fn [opts] (reset! seen opts) answer)
      (fn []
        (data/save-log! ds "log-00001" {:date (season/add-days today -40) :session nil
                                        :exercises [{:exercise "squat" :plan {:sets 1 :reps 5 :kg 45}
                                                     :sets [{:reps 5 :kg 45}]}]} today)
        (ask! ds {:equipment "gym"})
        (is (str/includes? (second (first (:messages @seen))) "\"max_kg\":45"))))))

(deftest a-new-program-for-other-equipment
  (let [ds (temp-ds) today (season/today)]
    (with-claude (constantly (assoc answer :equipment "none" :A [(e "airsquat")] :B [(e "bridge")]))
      (fn []
        (data/accept! ds (data/add-proposal! ds {:status "proposed" :equipment "gym"
                                                 :sessions {:A [{:exercise "squat" :sets 3 :reps 10 :kg 40 :pin true}
                                                                {:exercise "plank" :sets 2 :reps 30 :pin true}]
                                                            :B [{:exercise "calf" :sets 3 :reps 10}]}}) today)
        (is (= ["airsquat" "plank"] (ids (:A (:sessions (ask! ds {:equipment "none"})))))
            "always in stays, but not a barbell without one")))))

(deftest a-failure-is-said
  (let [ds (temp-ds)]
    (with-claude (fn [_] (throw (ex-info "out of credits" {})))
      #(is (= ["failed" "out of credits"] ((juxt :status :error) (ask! ds {:equipment "gym"})))))
    (with-claude (constantly (assoc answer :B []))
      #(is (= "failed" (:status (ask! ds {:equipment "gym"})))))))

(deftest the-week-planner-knows-the-program
  (let [ds (temp-ds) monday (season/add-days (season/monday (season/today)) 7)]
    (with-claude (constantly answer)
      (fn []
        (let [without (planner/context ds monday)]
          (is (not (contains? without :strength_program)))
          (is (not (str/includes? (planner/user-message without) "strength_program"))
              "a request without a program is as it always was"))
        (data/suggest! ds "gym")
        (is (not (contains? (planner/context ds monday) :strength_program)) "a proposal doesn't count")
        (data/accept! ds (:id (data/proposal ds)) (season/today))
        (let [ctx (planner/context ds monday)]
          (is (= [2 "GYM_LOWER"] [(get-in ctx [:strength_program :sessions_this_week])
                                  (get-in ctx [:strength_program :sessions :A :plan_as])]))
          (is (str/ends-with? (planner/user-message ctx) planner/strength-rules))
          (is (str/ends-with? (planner/adjust-message ctx (season/today) monday) planner/strength-rules)))))))

(deftest a-plan-without-a-program-is-unchanged
  (let [ds (temp-ds)
        id (plan/add-workout! ds {:date (season/today) :slot "AM" :session_id "GYM_LOWER" :duration_min 45})
        w  (plan/workout ds id)]
    (is (= [w] (data/with-letters ds [w] (season/today))))))
