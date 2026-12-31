(ns coach.stretching-test
  "Stretching routines (S32): their length and the athlete's choices by hand, and that a planned one is no session."
  (:require [clojure.data.json :as json]
            [clojure.set :as set]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.adapt :as adapt]
            [coach.api :as api]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.db :as db]
            [coach.device-workout :as dw]
            [coach.main-sport :as main-sport]
            [coach.plan :as plan]
            [coach.planner :as planner]
            [coach.push :as push]
            [coach.season :as season]
            [coach.stretch-texts :as texts]
            [coach.stretching :as stretching]
            [coach.stretching-data :as data]
            [reitit.ring :as ring]))

(def ^:private today "2027-01-14") ; a Thursday
(def ^:private monday "2027-01-11")

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-stretching" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- session [date id mins]
  {:date date :slot "AM" :session_id id :title "t" :duration_min mins :distance_km 0 :intensity "Z2"
   :description "d" :reason "r" :goal "g" :blocks []})

(defn- routine-row [date routine]
  (first (data/rows (season/monday date) :running [{:date date :routine routine :reason "after the run"}])))

;; ---------------------------------------------------------------------------
;; The routines

(deftest routine-lengths
  (testing "seconds, by hand: sides x sets x (hold + 10), a repetition is 4 s"
    (doseq [[id secs] {"legs"      (* 5 2 2 45)                             ; five held 35 s
                       "mountain"  (+ (* 2 50) (* 3 2 2 50) (* 2 2 50))     ; knee to wall, three twice, two once
                       "hips"      (+ 50 (* 2 2 55) (* 2 2 50) (* 2 2 55) (* 2 50) (* 2 42))
                       "shoulders" (+ 50 (* 2 42) (* 2 2 55) (* 2 2 55) (* 2 50) (* 1 2 55))
                       "allround"  (+ (* 2 2 50) (* 2 2 50) (* 2 50) (* 2 2 50) (* 2 50) (* 2 42))
                       "morning"   (+ 50 (* 2 42) (* 2 50) (* 2 34) (* 2 50))}]
      (is (= secs (stretching/seconds (stretching/steps id nil))) id)))
  (is (= {"legs" 15 "mountain" 15 "hips" 15 "shoulders" 13 "allround" 15 "morning" 7}
         (into {} (for [id (keys stretching/routines)] [id (stretching/minutes (stretching/steps id nil))])))))

(deftest nothing-held-in-the-morning
  (is (every? stretching/moving? (map :stretch (:steps (stretching/routines "morning"))))))

(deftest guided-parts
  (is (= [["calf_straight" 0 0] ["calf_straight" 0 1] ["calf_straight" 1 0] ["calf_straight" 1 1] ["cat_cow" 0 0]]
         (map (juxt :stretch :set :side)
              (stretching/parts [{:stretch "calf_straight" :hold 35 :sets 2} {:stretch "cat_cow" :sets 1}])))))

(deftest guided-mode
  (let [now (juxt :i :ready? :left)
        p   (stretching/start [{:stretch "calf_straight" :hold 35 :sets 1} {:stretch "cat_cow" :sets 1}])]
    (testing "10 s to get ready, 35 s each side, then ten movements of 4 s: 45 + 45 + 50 s"
      (is (= [[0 true 10] [0 true 1] [0 false 35] [0 false 1] [1 true 10] [2 true 10] [2 false 1]]
             (map #(now (stretching/advance p %)) [0 9 10 44 45 90 139])))
      (is (:done? (stretching/advance p 140)))
      (is (:done? (stretching/advance p 5000)))
      (is (= [0 1/14 1/2 1] (map #(stretching/progress (stretching/advance p %)) [0 10 70 140]))))
    (testing "a pause stands still"
      (is (= [0 true 10] (now (stretching/advance (assoc p :paused? true) 60)))))
    (testing "a phone that slept has not stretched: it pauses instead of ending the routine"
      (is (= [0 true 9] (now (stretching/tick p 1))))
      (is (= [2 true 10] (now (stretching/tick p 90))) "a tab in the background counts once a minute")
      (let [slept (stretching/tick p 600)]
        (is (= [0 true 10] (now slept)))
        (is (:paused? slept))
        (is (not (:done? slept)))))
    (testing "a mistake shown on the figure belongs to its stretch: the next part starts without it"
      (let [shown (assoc p :mistake "heel")]
        (is (= "heel" (:mistake (stretching/advance shown 44))))
        (is (nil? (:mistake (stretching/advance shown 45))))
        (is (nil? (:mistake (stretching/go-to shown 1))))))
    (testing "back and next"
      (is (= [1 true 10] (now (stretching/go-to p 1))))
      (is (= [0 true 10] (now (stretching/go-to p -1))))
      (is (:done? (stretching/go-to p 3))))))

(deftest a-short-routine
  (testing "one round each, by hand: sides x (hold + 10), a repetition is 4 s"
    (doseq [[id secs] {"legs"      (* 5 2 45)
                       "mountain"  (+ (* 2 50) (* 3 2 50) (* 2 2 50))
                       "hips"      (+ 50 (* 2 55) (* 2 50) (* 2 55) (* 2 50) (* 2 42))
                       "shoulders" (+ 50 (* 2 42) (* 2 55) (* 2 55) (* 2 50) 55)
                       "allround"  (+ (* 2 50) (* 2 50) (* 2 50) (* 2 50) (* 2 50) (* 2 42))}]
      (is (= secs (stretching/seconds (stretching/short-version (stretching/steps id nil)))) id)))
  (is (nil? (stretching/short-version (stretching/steps "morning" nil))) "the morning is short already"))

(deftest time-to-change
  (let [legs (stretching/steps "legs" nil)
        now  (juxt :i :ready? :left)
        p    (stretching/start [{:stretch "calf_straight" :hold 35 :sets 1}] 20)]
    (is (= [(* 20 40) (* 20 45) (* 20 50) (* 20 55)] (map #(stretching/seconds legs %) stretching/change-choices))
        "20 holds of 35 s")
    (is (= 18 (stretching/minutes legs 20)) "1100 s")
    (is (= [[0 true 20] [0 false 35] [1 true 20]] (map #(now (stretching/advance p %)) [0 20 55])))
    (is (= [2/11 1/2] (map #(stretching/progress (stretching/advance p %)) [20 55])) "of 110 s")
    (testing "kept when it is one of the choices and not the usual one"
      (is (= [15 10 10]
             (map #(stretching/change-of (stretching/clean (stretching/change-prefs {} {:change "time" :id %})))
                  [15 10 7])))
      (is (= {:stiff [] :always [] :routines {} :change 5} (stretching/clean {:change 5})))
      (is (= {:stiff [] :always [] :routines {}} (stretching/clean {:change 10}) (stretching/clean {:change "5"}))))))

(deftest what-is-heard
  (let [p      (stretching/start [{:stretch "calf_straight" :hold 35 :sets 1} {:stretch "cat_cow" :sets 1}])
        heard  (fn [p secs] (loop [s 1, p p, out []]
                              (let [after (stretching/tick p 1) c (stretching/cue p after)]
                                (if (> s secs) out (recur (inc s) after (cond-> out c (conj [s c])))))))
        all    [[10 :hold] [45 :change] [55 :hold] [90 :change] [100 :hold] [140 :end]]]
    (is (= all (heard p 200)) "each once: 45 + 45 + 50 s, each part beginning with 10 s to change")
    (is (= [] (heard (assoc p :paused? true) 200)))
    (is (nil? (stretching/cue p (stretching/tick p 600))) "a phone that slept pauses in silence")
    (is (= :change (stretching/cue p (stretching/tick p 60))) "one sound after a gap, not two")))

(deftest every-stretch-and-routine-has-its-words
  (is (= (set (keys stretching/stretches)) (set (keys texts/stretches))))
  (is (= (set (keys stretching/routines)) (set (keys texts/routines))))
  (is (= (set (keys stretching/stiff-areas)) (set (keys texts/stiff-areas))))
  (is (= (set (keys main-sport/sports)) (set (keys stretching/by-sport)) (set (keys texts/sports))))
  (is (set/subset? (set (mapcat :props (vals stretching/stretches))) (set (keys texts/props))))
  (doseq [[id {:keys [name works how feel mistakes easier]}] texts/stretches]
    (is (not-any? str/blank? [name works feel easier]) id)
    (is (= 3 (count how)) id)
    (is (seq mistakes) id)
    (is (every? #(and (:what %) (:fix %)) mistakes) id))
  (doseq [id (concat (mapcat val stretching/by-sport) ["morning"])]
    (is (stretching/routines id) id)))

(deftest the-athletes-choices
  (let [ids  (fn [routine prefs] (map :stretch (stretching/steps routine prefs)))
        sets (fn [routine prefs id] (some #(when (= id (:stretch %)) (:sets %)) (stretching/steps routine prefs)))
        legs ["calf_straight" "calf_bent" "hip_flexor" "hamstring_strap" "figure_four"]]
    (testing "taken out and put in again"
      (let [out (stretching/take-out {} "legs" "calf_bent")]
        (is (= (remove #{"calf_bent"} legs) (ids "legs" out)))
        (is (some #{"calf_bent"} (ids "mountain" out)) "only in that routine")
        (is (= legs (ids "legs" (stretching/put-in out "legs" "calf_bent"))))))
    (testing "added, and out again"
      (let [in (stretching/put-in {} "legs" "chest_door")]
        (is (= (conj legs "chest_door") (ids "legs" in)))
        (is (= (+ 900 (* 2 50)) (stretching/seconds (stretching/steps "legs" in))) "40 s on each side")
        (is (= legs (ids "legs" (stretching/take-out in "legs" "chest_door"))))))
    (testing "nothing held comes into the morning, also by the athlete's hand"
      (is (= [false true] (map #(stretching/fits? "morning" %) ["calf_straight" "ankle_rock"])))
      (is (every? stretching/moving? (ids "morning" (stretching/put-in {} "morning" "calf_straight")))))
    (testing "always in: in every evening routine, once; a held one not in the morning"
      (let [prefs {:always ["hip_flexor" "cat_cow" "chest_door"]}]
        (is (= (concat legs ["cat_cow" "chest_door"]) (ids "legs" prefs)))
        (is (= (map :stretch (:steps (stretching/routines "morning"))) (ids "morning" prefs)))
        (is (= (remove #{"hip_flexor"} (ids "legs" prefs))
               (ids "legs" (stretching/take-out prefs "legs" "hip_flexor"))) "taking it out ends it")))
    (testing "stiff: one more set, at most 3, or it comes in; nothing changes in the morning"
      (let [prefs {:stiff ["calves" "chest"]}]
        (is (= 3 (sets "legs" prefs "calf_straight")))
        (is (= 1 (sets "legs" prefs "chest_door")))
        (is (= 2 (sets "legs" prefs "calf_bent")))
        (is (= (stretching/steps "morning" nil) (stretching/steps "morning" prefs)))
        (is (= (remove #{"calf_straight"} (conj legs "chest_door"))
               (ids "legs" (stretching/take-out prefs "legs" "calf_straight"))) "what was taken out stays out")))))

(deftest one-tap-at-a-time
  (let [ds   (temp-ds)
        tap! (fn [m] (data/change! ds m))]
    (testing "two taps sent from the same page both count, and one sent twice counts once"
      (doseq [id ["hips" "calves" "calves"]] (tap! {:change "stiff" :id id :on true}))
      (is (= ["hips" "calves"] (:stiff (data/prefs ds))))
      (tap! {:change "stiff" :id "hips" :on false})
      (tap! {:change "always" :id "cat_cow" :on true})
      (tap! {:change "out" :id "calf_bent" :routine "legs"})
      (tap! {:change "in" :id "chest_door" :routine "legs"})
      (is (= {:stiff ["calves"] :always ["cat_cow"] :routines {:legs {:out ["calf_bent"] :in ["chest_door"]}}}
             (data/prefs ds))))
    (testing "all at once"
      (run! deref (mapv #(future (tap! {:change "always" :id % :on true})) (keys stretching/stretches)))
      (is (= (set (keys stretching/stretches)) (set (:always (data/prefs ds))))))
    (testing "an unknown one changes nothing"
      (let [before (data/prefs ds)]
        (is (= before (tap! {:change "yoga" :id "cat_cow"}) (tap! {:change "stiff" :id "nose" :on true})))))))

(deftest only-known-names-are-stored
  (let [ds (temp-ds)]
    (is (= {:stiff [] :always [] :routines {}} (data/prefs ds)))
    (data/save-prefs! ds {:stiff ["hips" "hips" "nose"] :always ["cat_cow" 7] :other 1
                          :routines {:legs {:out ["calf_bent"] :in ["x"]} :morning {:out []} :yoga {:out ["cat_cow"]}}})
    (is (= {:stiff ["hips"] :always ["cat_cow"] :routines {:legs {:out ["calf_bent"] :in []}}} (data/prefs ds)))
    (data/save-prefs! ds {:stiff "hips"})
    (is (= {:stiff [] :always [] :routines {}} (data/prefs ds)))))

;; ---------------------------------------------------------------------------
;; In the plan

(deftest rows-of-an-answer
  (let [rows (fn [main & ss] (map (juxt :date :slot :session_id :duration_min)
                                  (data/rows monday main (for [[d r] ss] {:date d :routine r :reason "x"}))))]
    (is (= [["2027-01-11" "PM" "STRETCH_LEGS" 15] ["2027-01-13" "AM" "STRETCH_MORNING" 7]]
           (rows :running ["2027-01-13" "morning"] ["2027-01-11" "legs"])))
    (is (= [["2027-01-11" "PM" "STRETCH_LEGS" 15]] (rows :running ["2027-01-11" "legs"] ["2027-01-11" "morning"]))
        "one a day")
    (is (= [] (rows :running ["2027-01-10" "legs"] ["2027-01-18" "legs"] ["2027-01-12" "shoulders"]))
        "outside the week, or for another sport"))
  (is (= "legs" (stretching/routine-of {:session_id "STRETCH_LEGS"})))
  (is (nil? (stretching/routine-of {:session_id "STRETCH_YOGA"})))
  (is (not (stretching/stretch? {:session_id "GYM_LOWER"}))))

(deftest a-routine-moved-by-the-athlete
  (let [days  ["mon" "tue" "wed" "thu"]
        items [{:idx 0 :session_id "EASY" :date "mon" :decision "pending"}
               {:idx 1 :session_id "STRETCH_LEGS" :date "mon" :decision "pending"}
               {:idx 2 :session_id "STRETCH_HIPS" :date "tue" :decision "pending"}
               {:idx 3 :session_id "STRETCH_HIPS" :date "wed" :decision "rejected"}]]
    (is (= ["mon" "wed" "thu"] (stretching/free-days days 1 items {} []))
        "its own day, one with sessions only, and that of one turned down")
    (is (= ["mon" "tue" "wed"] (stretching/free-days days 1 items {2 {:date "thu"}} [])) "the other one was moved")
    (is (= ["mon" "thu"] (stretching/free-days days 1 items {} [{:date "wed"} {:date "mon"}]))
        "one is planned already; its own day stays to choose")))

(defn- response [workouts stretches]
  {:summary "s" :warnings [] :targets {:run_min 60 :longest_run "" :quality ""} :workouts workouts
   :stretching (vec stretches)})

(defn- validated [workouts stretches]
  (with-redefs [athlete/settings (constantly {})]
    (planner/validate monday (response workouts stretches)
                      {:target_week {:monday monday} :last_6_weeks [{:run_min 200}]} {:sport :running})))

(deftest a-week-is-judged-without-its-routines
  (let [runs    (mapv #(session (season/add-days monday %) "EASY" 40) (range 7))
        every   (for [d (range 7)] {:date (season/add-days monday d) :routine "legs" :reason "r"})
        without (validated runs [])
        with    (validated runs every)]
    (is (= (:warnings without) (:warnings with)))
    (is (= 1 (count (filter #(str/includes? % "strength") (:warnings with)))) "a routine is no strength session")
    (is (= 14 (count (:workouts (:response with)))))
    (is (not (contains? (:response with) :stretching)))
    (testing "six runs and a day with stretching only: that is a rest day"
      (is (= (:warnings (validated (subvec runs 0 6) []))
             (:warnings (validated (subvec runs 0 6) (take-last 1 every))))))
    (testing "an answer without the field, sent before there were routines"
      (is (= (:warnings without)
             (:warnings (with-redefs [athlete/settings (constantly {})]
                          (planner/validate monday (dissoc (response runs []) :stretching)
                                            {:target_week {:monday monday} :last_6_weeks [{:run_min 200}]}
                                            {:sport :running}))))))))

(deftest a-planned-routine-is-no-session
  (with-redefs [plan/today (constantly today)]
    (let [ds (temp-ds)
          id (plan/add-workout! ds (routine-row "2027-01-12" "legs"))]
      (plan/add-workout! ds (routine-row "2027-01-15" "legs"))
      (db/upsert-activities! ds (for [[n sport] [[1 "strength_training"] [2 "yoga"] [3 "running"]]]
                                  {:id n :date "2027-01-12" :start_time_local "2027-01-12 08:00:00" :sport sport
                                   :name "x" :moving_s 900 :raw "{}" :fetched_at "x"}))
      (testing "no recording ticks it off, and the day after it isn't missed"
        (is (= [["2027-01-12" "planned"] ["2027-01-15" "planned"]]
               (map (juxt :date :status) (plan/stretches ds monday "2027-01-17")))))
      (testing "it is in no list of sessions, asks for no adjustment and explains no extra training"
        (is (= [] (plan/workouts ds monday "2027-01-17")))
        (is (= [] (plan/extras ds monday "2027-01-17")))
        (is (= [] (planner/unstructured ds today)))
        (is (= [] (adapt/signals {:today today :acts [] :wellness [] :settings {} :sport :running
                                  :workouts (plan/workouts ds monday "2027-01-24")}))))
      (testing "done by a tap"
        (plan/update-workout! ds id {:status "done"})
        (is (= ["done" "planned"] (map :status (plan/stretches ds monday "2027-01-17"))))
        (is (= "STRETCH_LEGS" (:session_id (plan/workout ds id)))))
      (testing "it can't be sent to a watch"
        (let [w (first (filter #(= "planned" (:status %)) (plan/stretches ds monday "2027-01-17")))]
          (with-redefs [season/today (constantly today)]
            (is (= [:unsupported :unsupported] (map #(dw/sendable w % today) [:garmin :coros])))
            (is (= [:unsupported :unsupported] (map #(:reason (% (push/info w))) [:garmin :coros])))))))))

(deftest a-week-has-the-same-minutes-and-load
  (with-redefs [plan/today (constantly today)]
    (let [week (fn [& rows]
                 (let [ds (temp-ds)]
                   (doseq [r rows] (plan/add-workout! ds r))
                   (plan/workouts ds monday "2027-01-17")))
          run  (session "2027-01-16" "EASY" 40)
          own  (assoc (session "2027-01-17" "OWN_RUN" 60) :intensity "easy")]
      (is (= [40 60] (map :duration_min (week run own))))
      (is (= (map #(dissoc % :created_at :updated_at :id) (week run own))
             (map #(dissoc % :created_at :updated_at :id)
                  (week (routine-row "2027-01-15" "legs") run (routine-row "2027-01-16" "legs") own)))))))

(deftest suggested-with-the-week
  (with-redefs [plan/today (constantly today)
                claude/translate-soon! (constantly nil)
                athlete/settings (constantly {})]
    (let [ds      (temp-ds)
          suggest (fn [& days]
                    (let [id (plan/create-proposal! ds "2027-01-18" "test")]
                      (#'planner/finish-week! ds id "2027-01-18" {:target_week {:monday "2027-01-18"} :last_6_weeks []}
                                              (response [(session "2027-01-19" "EASY" 40)]
                                                        (for [d days] {:date d :routine "legs" :reason "easy day"})) {})
                      id))
          id      (suggest "2027-01-19" "2027-01-21")]
      (is (= [["2027-01-19" "EASY"] ["2027-01-19" "STRETCH_LEGS"] ["2027-01-21" "STRETCH_LEGS"]]
             (map (juxt :date :session_id) (:items (plan/proposal ds id)))))
      (is (= ["EASY"] (map :session_id (planner/proposed-week ds "2027-01-18"))) "Claude sees the sessions only")
      (testing "nothing is planned before it is accepted; one is taken, one turned down"
        (is (= [] (plan/stretches ds "2027-01-18" "2027-01-24")))
        (plan/decide-item! ds id 1 "accepted" {:date "2027-01-20"})
        (plan/decide-item! ds id 2 "rejected" nil)
        (is (= [["2027-01-20" "easy day"]] (map (juxt :date :reason) (plan/stretches ds "2027-01-18" "2027-01-24")))))
      (testing "the athlete's choices stay when a new week's routines take the old one's place"
        (let [mine {:stiff ["hips"] :always ["chest_door"] :routines {:legs {:out ["calf_bent"] :in ["open_book"]}}}]
          (data/save-prefs! ds mine)
          (plan/accept-all! ds (suggest "2027-01-22") true)
          (is (= ["2027-01-22"] (map :date (plan/stretches ds "2027-01-18" "2027-01-24"))))
          (is (= mine (data/prefs ds)))))
      (testing "accepting all takes the day chosen on the page, for routines only"
        (plan/accept-all! ds (suggest "2027-01-19" "2027-01-21") true {:0 "2027-01-23" :2 "2027-01-24"})
        (is (= ["2027-01-19"] (map :date (plan/workouts ds "2027-01-18" "2027-01-24"))))
        (is (= ["2027-01-19" "2027-01-24"] (map :date (plan/stretches ds "2027-01-18" "2027-01-24"))))))))

(deftest a-routine-is-no-reason-to-plan-a-week-again
  (with-redefs [plan/today (constantly today)
                claude/translate-soon! (constantly nil)
                plan/current-season (constantly {:race_date "2027-03-07"})]
    (let [week   "2027-01-18"
          due?   (fn [ds] (some #{week} (planner/weeks-to-plan ds today)))
          decide (fn [run routine]
                   (let [ds (temp-ds)
                         id (plan/create-proposal! ds week "test")]
                     (plan/finish-proposal! ds id {:response {:workouts [(session "2027-01-19" "EASY" 40)
                                                                         (routine-row "2027-01-19" "legs")]}})
                     (doseq [[i d] [[0 run] [1 routine]] :when d] (plan/decide-item! ds id i d nil))
                     ds))]
      (is (not (due? (decide "rejected" "accepted"))) "the athlete turned the sessions down")
      (is (not (due? (decide "accepted" "accepted"))))
      (testing "sessions cancelled since: due again, whatever became of the routine"
        (doseq [routine ["accepted" "rejected" nil]]
          (let [ds (decide "accepted" routine)]
            (plan/update-workout! ds (:id (first (plan/workouts ds week "2027-01-24"))) {:status "cancelled"})
            (is (due? ds) (str routine))))))))

(deftest deleting-the-season-plan-takes-the-routines-along
  (with-redefs [plan/today (constantly today)]
    (let [ds   (temp-ds)
          done (plan/add-workout! ds (routine-row "2027-01-14" "legs"))]
      (plan/update-workout! ds done {:status "done"})
      (doseq [d ["2027-01-12" "2027-01-16"]] (plan/add-workout! ds (routine-row d "legs")))
      (plan/add-workout! ds (session "2027-01-15" "EASY" 40))
      (is (= 1 (plan/clear-upcoming! ds today)) "sessions cancelled")
      (is (= [] (plan/workouts ds today "2027-02-01")))
      (is (= [["2027-01-12" "planned"] ["2027-01-14" "done"]]
             (map (juxt :date :status) (plan/stretches ds monday "2027-02-01"))) "past and done ones stay"))))

(deftest what-claude-is-asked
  (doseq [[main names] {:running ["legs" "mountain" "morning"] :cycling ["hips" "morning"]
                        :swimming ["shoulders" "morning"]}]
    (is (= names (get-in (planner/response-schema main)
                         ["properties" "stretching" "items" "properties" "routine" "enum"])))
    (let [message (planner/user-message {:main_sport (name main)})]
      (is (every? #(str/includes? message (str "\n- " % ": ")) names))))
  (is (not (str/includes? (planner/adjust-message {} today today) "stretching")))
  (is (some #{"stretching"} (get (planner/response-schema :running) "required"))))

(deftest who-wants-no-routines-gets-none
  (let [ds      (temp-ds)
        context #(planner/context ds monday)
        before  (planner/user-message (context))]
    (is (not (str/includes? before "stretching_routines")) "a request with them is as it always was")
    (data/change! ds {:change "off" :on true})
    (let [message (planner/user-message (context))]
      (is (= "off" (:stretching_routines (context))))
      (is (str/includes? message "leave `stretching` empty"))
      (is (not (str/includes? message "\n- legs: ")) "none of them is offered"))
    (testing "and one that Claude suggests all the same isn't planned"
      (let [answer (response [] [{:routine "legs" :date monday :reason "r"}])
            rows   #(count (get-in (planner/validate monday answer % {:sport :running}) [:response :workouts]))]
        (is (= [1 0] [(rows (dissoc (context) :stretching_routines)) (rows (context))]))))
    (data/change! ds {:change "off" :on false})
    (is (= before (planner/user-message (context))) "switched on again: letter by letter the same")))

(deftest routes
  (let [ds   (temp-ds)
        app  (ring/ring-handler (ring/router (into ["/api"] (conj (#'api/stretching-routes ds) (api/plan-routes ds)))))
        call (fn [method uri & [body]]
               (let [r (app {:request-method method :uri uri :query-params {}
                             :body (when body (java.io.ByteArrayInputStream. (.getBytes (json/write-str body))))})]
                 (json/read-str (:body r) :key-fn keyword)))]
    (with-redefs [athlete/sport (constantly :cycling)]
      (is (= {:sport "cycling" :prefs {:stiff [] :always [] :routines {}}} (call :get "/api/stretching")))
      (is (= {:stiff ["back"] :always [] :routines {:hips {:out ["cat_cow"] :in []}}}
             (do (call :put "/api/stretching" {:change "stiff" :id "back" :on true})
                 (:prefs (call :put "/api/stretching" {:change "out" :id "cat_cow" :routine "hips"})))
             (:prefs (call :get "/api/stretching")))))))
