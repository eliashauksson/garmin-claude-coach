(ns coach.main-sport-test
  "What a runner, a cyclist, a mountain athlete, a swimmer, a triathlete and a duathlete are offered, asked and told (coach.main-sport)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.debrief :as debrief]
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

(def mountain-ids
  ["EASY" "EASY_ST" "GYM_LOWER" "GYM_MAINT" "GYM_UPPER" "HILL_SPRINT" "MTN_AET_TEST" "MTN_B2B" "MTN_DOWN" "MTN_EASY"
   "MTN_LONG" "MTN_LT_TEST" "MTN_ME" "MTN_PACK" "MTN_REC" "MTN_THR" "MTN_VO2" "REC" "RIDE"])

(def swimmer-ids
  ["EASY" "GYM_LOWER" "GYM_MAINT" "GYM_UPPER" "HIKE" "REC" "RIDE" "SWIM_CSS_TEST" "SWIM_EASY" "SWIM_LONG" "SWIM_REC"
   "SWIM_THR" "SWIM_VO2"])

(def duathlete-ids
  ["AET_TEST" "BRICK" "BRICK_RP" "EASY" "EASY_ST" "GYM_LOWER" "GYM_MAINT" "GYM_UPPER" "HILL_SPRINT" "LONG" "LT_TEST"
   "RACE_PACE" "REC" "RIDE" "RIDE_AET_TEST" "RIDE_FTP_TEST" "RIDE_LONG" "RIDE_LONG_RP" "RIDE_REC" "RIDE_TEMPO"
   "RIDE_THR" "RIDE_VO2" "TEMPO" "THR" "VO2"])

(def triathlete-ids
  ["AET_TEST" "BRICK" "BRICK_RP" "EASY" "EASY_ST" "GYM_LOWER" "GYM_MAINT" "GYM_UPPER" "HILL_SPRINT" "LONG" "LT_TEST"
   "RACE_PACE" "REC" "RIDE" "RIDE_AET_TEST" "RIDE_FTP_TEST" "RIDE_LONG" "RIDE_LONG_RP" "RIDE_REC" "RIDE_TEMPO"
   "RIDE_THR" "RIDE_VO2" "SWIM_CSS_TEST" "SWIM_EASY" "SWIM_LONG" "SWIM_REC" "SWIM_THR" "SWIM_VO2" "TEMPO" "THR" "VO2"])

(defn- enum-of [schema list-key]
  (get-in schema ["properties" list-key "items" "properties" "session_id" "enum"]))

(deftest offered-sessions-test
  (doseq [[sport ids] {:running runner-ids :cycling cyclist-ids :mountain mountain-ids
                       :swimming swimmer-ids :triathlon triathlete-ids :duathlon duathlete-ids}]
    (testing (name sport)
      (is (= ids (rules/session-ids sport)))
      (is (= ids (enum-of (planner/response-schema sport) "workouts")
             (enum-of (planner/adjust-schema sport) "changes")))
      (is (= ids (map second (re-seq #"(?m)^- ([A-Z0-9_]+): " (planner/system-intro sport)))))))
  (testing "the lists hold known sessions only, and every session is on one"
    (is (= (set (keys rules/sessions))
           (into #{} cat [runner-ids cyclist-ids mountain-ids swimmer-ids triathlete-ids])))))

(deftest sessions-have-names
  (let [names (second (re-find #"(?s)\(def session-names-en\s+\{(.*?)\}\)" (slurp "src/cljs/coach/ui.cljs")))
        ids   (set (map second (re-seq #"\"([A-Z0-9_]+)\" \(tk " names)))]
    (is (= (conj (set (keys rules/sessions)) "REST") ids) "ui/session-names-en and plan-rules/sessions")))

(deftest instructions-test
  (testing "every placeholder has a word, in every sport"
    (doseq [sport (keys main-sport/sports) text [(planner/system-intro sport) (season-plan/system-intro sport)
                                                         (planner/structure-message sport [])
                                                         (debrief/system-intro sport)]]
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

(deftest mountain-instructions-test
  (let [week (planner/system-intro :mountain) season (season-plan/system-intro :mountain)]
    (doseq [s ["mountain sports coach" "`longest_day_last_30_days_min`" "`longest_run_last_30_days_min`" "`MTN_LT_TEST`"
               "`MTN_AET_TEST`" "targets.mountain_min" "targets.ascent_m" "with its short breaks"
               "Raise only one of them per week" "kg in `intensity`" "gives a tested LTHR"]]
      (is (str/includes? week s) s))
    (is (str/includes? season "Mountain sports › By period"))
    (doseq [text [week season] s ["Never name a route, a summit or snow conditions" "MOUNTAIN SPORTS and its matching"
                                  "conditions override the plan"]]
      (is (str/includes? text s) s))
    (doseq [text [week season] s ["running coach" "run_min" "`longest_run`" "`LT_TEST`" "`AET_TEST`"
                                   "ski tour - are never"
                                  "Running › By period"]]
      (is (not (str/includes? text s)) s))
    (doseq [sport [:running :cycling] s ["ascent_m" "MTN_" "mountain_min" "MOUNTAIN SPORTS"]]
      (is (not (str/includes? (planner/system-intro sport) s)) (str sport s)))
    (is (str/includes? (planner/system-intro :running) "sessions not listed - e.g. a\nski tour - are never planned"))))

(deftest climbing-in-the-answer-test
  (let [asks (fn [sport]
               (let [week (planner/response-schema sport)]
                 (for [node [(get-in week ["properties" "targets"]) (get-in week ["properties" "workouts" "items"])
                             (get-in (planner/adjust-schema sport) ["properties" "changes" "items"])]]
                   [(boolean (some #{"ascent_m"} (get node "required"))) (get-in node ["properties" "ascent_m"])])))]
    (is (= (repeat 3 [true {"type" "integer"}]) (asks :mountain)))
    (is (= (repeat 3 [false nil]) (asks :running) (asks :cycling)))))

(deftest entries-test
  (testing "every sport has the same words and texts"
    (is (apply = (map (comp set keys :prompt) (vals main-sport/sports))))
    (is (apply = (for [[sport {:keys [texts]}] main-sport/sports
                       part (if (main-sport/combined? sport) (main-sport/parts sport) [sport])]
                   (into #{:share :ads :gap :run-limit}
                         (keys (if (= part sport) texts (main-sport/part-texts sport part))))))
        "in a sport made of several, about each part")
    (is (apply = #{:volume :volume-build :volume-full :rest-day :bad-sleep :missed}
               (map (comp set keys :texts main-sport/sports) (filter main-sport/combined? (keys main-sport/sports))))
        "and about the whole week")
    (doseq [{:keys [long-limit texts parts]} (vals main-sport/sports) :when (not parts)]
      (is (= (some? long-limit) (contains? texts :share)) "a text for the share of the week where there is a limit")))
  (testing "names"
    (is (= [:cycling :running :mountain :swimming :triathlon :duathlon nil nil]
           (map main-sport/parse ["cycling" "running" "mountain" "swimming" "triathlon" "duathlon" "rowing" nil])))
    (is (= [:mountain :cycling :running] (map main-sport/of-request [(main-sport/in-context {} :mountain)
                                                                     (main-sport/in-context {} :cycling)
                                                           (main-sport/in-context {} :running)])))
    (is (= {:a 1} (main-sport/in-context {:a 1} :running)) "a runner's request names no sport")))
