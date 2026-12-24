(ns coach.main-sport-test
  "What a runner and a cyclist are offered, asked and told (coach.main-sport)."
  (:require [clojure.set :as set]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.main-sport :as main-sport]
            [coach.plan-rules :as rules]
            [coach.planner :as planner]
            [coach.season-plan :as season-plan]))

(def runner-ids
  ["AET_TEST" "B2B" "DOWNHILL" "EASY" "EASY_ST" "GYM_LOWER" "GYM_MAINT" "GYM_UPPER" "HIKE" "HILL_REP" "HILL_SPRINT"
   "LONG" "LONG_RP" "LT_TEST" "RACE_PACE" "RACE_SIM" "REC" "RIDE" "TEMPO" "THR" "VO2"])

(def cyclist-ids
  ["EASY" "GYM_LOWER" "GYM_MAINT" "GYM_UPPER" "HIKE" "REC" "RIDE" "RIDE_AET_TEST" "RIDE_FTP_TEST" "RIDE_LONG"
   "RIDE_LONG_RP" "RIDE_REC" "RIDE_TEMPO" "RIDE_THR" "RIDE_VO2"])

(defn- enum-of [schema list-key]
  (get-in schema ["properties" list-key "items" "properties" "session_id" "enum"]))

(deftest offered-sessions-test
  (doseq [[sport ids] {:running runner-ids :cycling cyclist-ids}]
    (testing (name sport)
      (is (= ids (rules/session-ids sport)))
      (is (= ids (enum-of (planner/response-schema sport) "workouts")
             (enum-of (planner/adjust-schema sport) "changes")))
      (is (= ids (map second (re-seq #"(?m)^- ([A-Z0-9_]+): " (planner/system-intro sport)))))))
  (testing "the lists hold known sessions only, and every session is on one"
    (is (= (set (keys rules/sessions)) (set/union (set runner-ids) (set cyclist-ids))))))

(deftest sessions-have-names
  (let [names (second (re-find #"(?s)\(def session-names-en\s+\{(.*?)\}\)" (slurp "src/cljs/coach/ui.cljs")))
        ids   (set (map second (re-seq #"\"([A-Z0-9_]+)\" \(tk " names)))]
    (is (= (conj (set (keys rules/sessions)) "REST") ids) "ui/session-names-en and plan-rules/sessions")))

(deftest instructions-test
  (testing "every placeholder has a word, in every sport"
    (doseq [sport (keys main-sport/sports) text [(planner/system-intro sport) (season-plan/system-intro sport)]]
      (is (nil? (re-find #"\{[a-z-]+\}" text)))))
  (testing "a cyclist's instructions name the cycling fields, tests and rules, nothing of the runner's"
    (let [week (planner/system-intro :cycling) season (season-plan/system-intro :cycling)]
      (doseq [s ["cycling coach" "`longest_ride_last_30_days_min`" "`RIDE_FTP_TEST`" "`RIDE_AET_TEST`"
                 "targets.ride_min"
                 "CYCLING and its matching subsection apply"]]
        (is (str/includes? week s) s))
      (doseq [s ["cycling coach" "TSS from power" "Cycling › By period" "CYCLING and its matching subsection apply"]]
        (is (str/includes? season s) s))
      (doseq [text [week season] s ["running coach" "running time" "run_min" "longest_run" "`LT_TEST`" "`AET_TEST`"
                                    "Running › By period" "hill sprints go"]]
        (is (not (str/includes? text s)) s))))
  (testing "a runner's name the running ones and don't mention a main sport"
    (let [week (planner/system-intro :running)]
      (is (str/includes? week "targets.run_min"))
      (is (not (str/includes? week "CYCLING")))
      (is (not (str/includes? week "RIDE_"))))))

(deftest entries-test
  (testing "every sport has the same words and texts"
    (is (apply = (map (comp set keys :prompt) (vals main-sport/sports))))
    (is (apply = (map (comp set keys :texts) (vals main-sport/sports)))))
  (testing "names"
    (is (= [:cycling :running nil nil] (map main-sport/parse ["cycling" "running" "triathlon" nil])))
    (is (= [:cycling :running] (map main-sport/of-request [(main-sport/in-context {} :cycling)
                                                           (main-sport/in-context {} :running)])))
    (is (= {:a 1} (main-sport/in-context {:a 1} :running)) "a runner's request names no sport")))
