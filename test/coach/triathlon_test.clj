(ns coach.triathlon-test
  "Plans for triathletes and duathletes: the parts of a sport made of several, the checks of a week, bricks, what Claude
  gets, and the signals and readiness changes during the week. All data is made up."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.adapt :as adapt]
            [coach.analysis :as analysis]
            [coach.athlete :as athlete]
            [coach.athlete-chat :as athlete-chat]
            [coach.auth :as auth]
            [coach.claude :as claude]
            [coach.coros-auth :as coros-auth]
            [coach.db :as db]
            [coach.debrief :as debrief]
            [coach.first-question :as first-question]
            [coach.main-sport :as main-sport]
            [coach.plan :as plan]
            [coach.plan-rules :as rules]
            [coach.planner :as planner]
            [coach.push :as push]
            [coach.readiness :as readiness]
            [coach.season :as season]
            [coach.season-plan :as season-plan]
            [coach.translate :as translate]))

(def today "2027-01-14") ; a Thursday

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-triathlon" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- matching [pattern ws] (filterv #(re-find pattern %) ws))

;; ---------------------------------------------------------------------------
;; The parts

(def all-settings
  {:easy_hr_max 148 :steady_hr 152 :lt_hr 163 :aet_tested 1 :run_increase_pct 5 :long_run_max_min 80
   :ride_easy_hr_max 139 :ride_steady_hr 143 :ride_lt_hr 153 :ride_aet_tested 1 :css_tested 1 :long_course 1
   :hrv_low 45 :rhr_high 57 :quality_max 2})

(deftest parts-test
  (is (= [[:running] [:running] [:cycling] [:mountain] [:swimming] [:swimming :cycling :running] [:cycling :running]]
         (map main-sport/parts [nil :running :cycling :mountain :swimming :triathlon :duathlon])))
  (is (= [[:run] [:run :ride] [:run :mountain] [:run :swim] [:run :swim :ride] [:run :ride]]
         (map main-sport/kinds [:running :cycling :mountain :swimming :triathlon :duathlon])))
  (testing "each part reads its own thresholds; how far runs may grow is about runs only"
    (is (= [{:aet_tested 1}
            {:easy_hr_max 139 :steady_hr 143 :lt_hr 153 :aet_tested 1}
            all-settings] ; the bare names are the run's
           (map #(main-sport/part-settings :triathlon % all-settings) (main-sport/parts :triathlon))))
    (is (= {} (main-sport/part-settings :duathlon :cycling {:easy_hr_max 148 :lt_hr 163 :aet_tested 1}))
        "never the run's"))
  (testing "a sport by itself keeps all of its settings"
    (doseq [sport [:running :cycling :mountain :swimming]]
      (is (= all-settings (main-sport/part-settings sport sport all-settings)) (name sport)))))

(deftest whole-swims-test
  (let [swim {:sport "lap_swimming" :moving_s 1600 :duration_s 3000 :distance_m 1500.0}]
    (is (= [3000 3000 1600 1600] (map #(analysis/training-secs % swim) [:triathlon :swimming :duathlon :running])))
    (is (= [1600 1600] (map #(analysis/training-secs % (assoc swim :sport "running")) [:triathlon :duathlon])))
    (is (= ["1:47" nil] (map #(analysis/swim-pace % swim) [:triathlon :duathlon])))))

(deftest overview-settings-test
  (let [settings (get-in athlete-chat/schema ["properties" "summary" "properties" "settings"])]
    (doseq [k ["ride_easy_hr_max" "ride_steady_hr" "ride_lt_hr" "ride_aet_tested" "css_tested" "long_course"]]
      (is (some #{k} (get settings "required")) k)
      (is (= {"type" "integer"} (get-in settings ["properties" k])) k)
      (is (str/includes? athlete-chat/system-intro (str "`" k "`")) k)))
  (is (some #{"A triathlon"} first-question/answers) "a new athlete can tap it"))

;; ---------------------------------------------------------------------------
;; The checks of a week

(def monday "2027-03-08")

(defn- w [day session mins & [slot]]
  {:date (season/add-days monday day) :slot (or slot "AM") :session_id session :duration_min mins})

(def ok-week ; 440 min: swims 125, rides 170, runs 145; nothing on Mon
  [(w 1 "SWIM_THR" 50) (w 1 "EASY" 55 "PM") (w 2 "SWIM_EASY" 45) (w 2 "GYM_UPPER" 40 "PM") (w 3 "LONG" 70)
   (w 4 "SWIM_REC" 30) (w 5 "RIDE_LONG" 110) (w 5 "BRICK" 20) (w 6 "RIDE" 60)])

(def tested {:aet_tested 1 :ride_aet_tested 1 :css_tested 1})

(def opts {:sport :triathlon :phase "Specific" :full-week? true :settings tested
           :prev {:total_min 420 :by-kind {:swim 120 :ride 160 :run 140}}
           :runs [{:date "2027-03-04" :min 70}] :rides [{:date "2027-03-06" :min 100}]
           :swims [{:date "2027-03-05" :min 45}]})

(defn- check [ws & [more]] (rules/check-week monday ws (merge opts more)))

(deftest sound-week-test
  (is (= [] (check ok-week)))
  (testing "the checks of every sport stay"
    (is (seq (matching #"consecutive" (check (conj ok-week (w 4 "RIDE_THR" 60 "PM"))))))
    (is (seq (matching #"^No strength session" (check (remove #(= "GYM_UPPER" (:session_id %)) ok-week)))))
    (is (seq (matching #"GYM_LOWER on 2027-03-08 is less than 48 h before SWIM_THR"
                       (check (conj ok-week (w 0 "GYM_LOWER" 40))))))
    (is (seq (matching #"^No hard sessions in Transition" (check ok-week {:phase "Transition"}))))
    (is (seq (matching #"in the final 10 days"
                       (check (conj ok-week (w 0 "GYM_LOWER" 40)) {:race-date "2027-03-14"}))))))

(def growth-warning #"^(?:Your \d+ min of (training|swimming|riding|running)|Running time) ")

(defn- growth
  "What is said about growth: [the sport's word, its numbers] of each warning."
  [ws & [more]]
  (for [s (matching growth-warning (check ws more))]
    (into [(or (second (re-find growth-warning s)) "running")]
          (map parse-long (take 3 (re-seq #"\d+" (str/replace s "than 20 min" "")))))))

(defn- prev [total by-kind & [more]] {:prev (merge {:total_min total :by-kind by-kind} more)})

(deftest growth-test
  (testing "the total: 10%, whatever was held before a break"
    (is (= [[] [["training" 440 10 399]]] (map #(growth ok-week (prev % {})) [400 399])))
    (is (= [["training" 440 10 399]] (growth ok-week (prev 399 {} {:peak_min 900}))))
    (is (= [] (growth ok-week (prev 0 {})) (growth ok-week {:prev nil}))))
  (testing "runs: 10%, or the athlete's own limit, which says nothing about the rest"
    (is (= [[] [["running" 145 10 131]]] (map #(growth ok-week (prev 440 {:run %})) [132 131])))
    (is (= [[] [["running" 145 5 138]]]
           (map #(growth ok-week (assoc (prev 440 {:run %}) :settings (assoc tested :run_increase_pct 5))) [139 138])))
    (is (= [["training" 440 10 399] ["riding" 170 10 149]]
           (growth ok-week (assoc (prev 399 {:ride 149 :run 120}) :settings (assoc tested :run_increase_pct 30))))))
  (testing "swims and rides: 10% or 20 min, whichever is more"
    (doseq [[id word k] [["SWIM_EASY" "swimming" :swim] ["RIDE" "riding" :ride]]
            :let [of (fn [mins base] (growth [(w 1 id mins)] (prev 900 {k base})))]]
      (is (= [] (of 120 100)) "+20 min")
      (is (= [[word 121 10 100]] (of 121 100)))
      (is (= [] (of 330 300)) "+10%")
      (is (= [[word 331 10 300]] (of 331 300)))))
  (testing "a sport without any time in the week before isn't compared"
    (is (= [] (growth ok-week (prev 440 {:swim 0 :ride 0 :run 0})))))
  (testing "the same words for the three weeks it can be compared with"
    (doseq [[flags week] [[{} "last week's 100 min"]
                          [{:before-recovery? true} "the 100 min of the last week before recovery"]]]
      (is (= (for [s ["Your 440 min of training are more than 10% above "
                      "Your 125 min of swimming are more than 10% and more than 20 min above "
                      "Your 170 min of riding are more than 10% and more than 20 min above "]]
               (str s week " (Triathlon / Duathlon: Replaces in GENERAL)."))
             (matching #"^Your \d+ min of" (check ok-week (prev 100 {:swim 100 :ride 100} flags)))))
      (is (= [(str "Running time 145 min is more than +10% over " week " (Running: Progression).")]
             (matching #"^Running time" (check ok-week (prev 440 {:run 100} flags))))))
    (let [fuller "in the week with more total training time across all sports out of your last two full weeks"
          rule   " (Triathlon / Duathlon: Replaces in GENERAL)."]
      (is (= [(str "Your 440 min of training are more than 10% above 100 min, the higher of your last two full weeks" rule)
              (str "Your 125 min of swimming are more than 10% and more than 20 min above 100 min of swimming " fuller rule)
              (str "Your 170 min of riding are more than 10% and more than 20 min above 100 min of riding " fuller rule)
              (str "Your 145 min of running are more than 10% above 100 min of running " fuller rule)]
             (matching growth-warning (check ok-week (prev 100 {:swim 100 :ride 100 :run 100} {:last-full? true}))))
          "the minutes of one sport needn't be the higher ones"))))

(deftest longest-run-test
  (let [over (fn [runs & [settings]]
               (->> (check (cons (w 0 "RIDE" 2000) (map-indexed (fn [i [id mins]] (w (inc i) id mins)) runs))
                           {:settings (merge tested settings)})
                    (matching #"^This \d+ min run exceeds")
                    (map #(mapv parse-long (take 4 (re-seq #"\d+" %))))))]
    (testing "one or two runs: 90 min, or 2 h for a long race"
      (is (= [[] [[91 90 90 91]]] (map #(over [["LONG" %]]) [90 91])))
      (is (= [[] [[91 90 90 111]]] (map #(over [["LONG" %] ["EASY" 20]]) [90 91])))
      (is (= [[] [[121 120 120 141]]] (map #(over [["LONG" %] ["EASY" 20]] {:long_course 1}) [120 121]))))
    (testing "from three on also half of the running time; a brick run is one of them"
      (is (= [[] [[61 60 90 121]]] (map #(over [["LONG" %] ["EASY" 30] ["BRICK" 30]]) [60 61])))
      (is (= [[] [[91 90 90 211]]] (map #(over [["LONG" %] ["EASY" 60] ["EASY" 60]]) [90 91]))))
    (testing "30% once that is more"
      (is (= [[] [[106 105 90 351]]]
             (map #(over [["EASY" 80] ["EASY" 85] ["EASY" 80] ["LONG" %]]) [105 106]))))
    (testing "every run, whatever it is called"
      (is (= [[91 90 90 91]] (over [["EASY" 91]]))))
    (is (= [(str "This 100 min run exceeds this week's limit of 90 min. Your race distance sets a limit of 90 min. With "
                 "three or more runs in a full week, lower it to half of your 100 min of running if that's less. If "
                 "30% of your running time is higher than the resulting limit, use 30% instead "
                 "(Triathlon / Duathlon: Replaces in GENERAL).")]
           (matching #"^This 100" (check [(w 0 "RIDE" 2000) (w 1 "LONG" 100)] {:runs [] :prev nil})))))
  (testing "the athlete's own cap is one more limit, for runs only"
    (is (= [] (matching #"cap" (check ok-week {:settings (assoc tested :long_run_max_min 70)}))))
    (is (= ["Long run 70 min is over the 69 min cap (Running: Progression)."]
           (matching #"cap" (check ok-week {:settings (assoc tested :long_run_max_min 69)}))))))

(deftest share-of-the-week-test
  (let [over (fn [& ws] (matching #"more than 35%" (check ws {:prev nil})))]
    (testing "35% of the minutes of all three, for each of them"
      (doseq [[id word] [["RIDE" "ride"] ["SWIM_EASY" "swim"] ["EASY" "run"]]
              :let [rest-of (for [i (range 13)] (w (mod i 7) "RIDE_REC" 5))
                    at      #(matching #"more than 35%" (check (cons (w 1 id %) rest-of) {:prev nil}))]]
        (is (= [] (at 35)) "35 of 100")
        (is (= [(str "This 36 min " word " accounts for more than 35% of your 101 min across all "
                     (if (= "swim" word) "three sports" "race disciplines") " this week "
                     "(Triathlon / Duathlon: Replaces in GENERAL).")] (at 36)))))
    (testing "the CSS test is long because of its rest"
      (is (empty? (over (w 1 "SWIM_CSS_TEST" 60) (w 2 "RIDE" 30) (w 3 "EASY" 30) (w 4 "RIDE" 30))))
      (is (seq (over (w 1 "SWIM_THR" 60) (w 2 "RIDE" 30) (w 3 "EASY" 30) (w 4 "RIDE" 30)))))
    (testing "gym is no part of the week's time"
      (is (= 1 (count (over (w 1 "RIDE" 36) (w 2 "RIDE" 32) (w 3 "RIDE" 32) (w 4 "GYM_UPPER" 60))))))))

(deftest longer-than-the-month-before-test
  (let [over? (fn [id mins before]
                (let [ws (check [(w 5 id mins)] (merge {:runs [] :rides [] :swims []} before))]
                  (boolean (seq (matching #"of the 30 days before" ws)))))
        at    (fn [mins] [{:date (season/add-days monday -5) :min mins}])]
    (doseq [[k base ids most] [[:runs 100 ["LONG" "EASY" "BRICK"] 110] [:runs 30 ["EASY"] 35] [:runs 320 ["LONG"] 350]
                               [:rides 100 ["RIDE_LONG" "RIDE"] 120] [:swims 40 ["SWIM_EASY" "SWIM_LONG"] 55]]
            id ids]
      (is (= [false true] (map #(over? id % {k (at base)}) [most (inc most)])) (str id " after " base)))
    (is (not (over? "SWIM_CSS_TEST" 70 {:swims (at 40)})) "but the CSS test")
    (testing "each only against its own kind"
      (is (not (over? "EASY" 60 {:rides (at 20) :swims (at 20)})))
      (is (over? "EASY" 60 {:runs (at 40) :rides (at 200) :swims (at 200)})))))

(defn- hard [ws & [settings sport]]
  (keep #(second (re-find #"^(?:You have )?(\d+ hard \w+)" %))
        (check ws {:settings (or settings tested) :sport (or sport :triathlon)})))

(deftest hard-sessions-test
  (let [brick [(w 1 "RIDE_THR" 60) (w 1 "BRICK_RP" 20)]]
    (testing "a hard ride and a hard run off it are one session, in two slots they are two"
      (is (= [] (hard (conj brick (w 3 "SWIM_THR" 40)))))
      (is (= ["3 hard sessions"] (hard [(w 1 "RIDE_THR" 60) (w 1 "BRICK_RP" 20 "PM") (w 3 "SWIM_THR" 40)])))
      (is (= ["3 hard sessions"] (hard (into brick [(w 3 "SWIM_THR" 40) (w 5 "THR" 40)])))))
    (testing "without a brick run two in a slot stay two"
      (is (= ["3 hard sessions"] (hard [(w 1 "RIDE_THR" 60) (w 1 "THR" 30) (w 3 "SWIM_THR" 40)]))))
    (testing "one of them hard makes the brick hard"
      (is (= ["3 hard sessions"] (hard [(w 1 "RIDE" 60) (w 1 "BRICK_RP" 20) (w 3 "THR" 40) (w 5 "RIDE_VO2" 40)])
             (hard [(w 1 "RIDE_THR" 60) (w 1 "BRICK" 20) (w 3 "THR" 40) (w 5 "RIDE_VO2" 40)]))))
    (testing "run, ride and run of a duathlete are one, also among the runs"
      (let [rbr (conj brick (w 1 "THR" 30))]
        (is (= [] (hard (conj rbr (w 4 "RIDE_VO2" 40)) tested :duathlon) (hard rbr {} :duathlon)))
        (is (= ["2 hard rides"] (hard (conj rbr (w 4 "RIDE_VO2" 40)) {:aet_tested 1} :duathlon)))))
    (testing "a hard swim before a brick is a session of its own"
      (is (= ["3 hard sessions"] (hard (into brick [(w 1 "SWIM_THR" 40) (w 4 "THR" 40)])))))
    (testing "the athlete's own limit"
      (is (= ["2 hard sessions"] (hard [(w 1 "THR" 40) (w 3 "SWIM_THR" 40)] (assoc tested :quality_max 1)))))
    (testing "one a week in a sport whose own test is missing, that test included"
      (doseq [[k ids text] [[:css_tested ["SWIM_VO2" "SWIM_CSS_TEST"] "2 hard swims"]
                            [:ride_aet_tested ["RIDE_VO2" "RIDE_FTP_TEST"] "2 hard rides"]
                            [:aet_tested ["VO2" "LT_TEST"] "2 hard runs"]]
              :let [ws (map #(w %1 %2 40) [1 4] ids)]]
        (is (= [] (hard ws (select-keys tested [k]))) text)
        (is (= [text] (hard ws (dissoc tested k)))))
      (is (= [] (hard [(w 1 "SWIM_THR" 40) (w 4 "THR" 40)] {})) "one in each of two"))
    (is (= [(str "You have 2 hard rides. Keep to 1 a week until you test your aerobic threshold (AeT) on the bike "
                 "(Triathlon / Duathlon: Replaces in GENERAL).")]
           (matching #"hard rides" (check [(w 1 "RIDE_THR" 40) (w 4 "RIDE_VO2" 40)] {:settings {}}))))))

(deftest aerobic-gap-test
  (let [run-gap  (merge tested {:easy_hr_max 140 :lt_hr 170 :ride_easy_hr_max 140 :ride_lt_hr 150})
        ride-gap (merge tested {:easy_hr_max 160 :lt_hr 170 :ride_easy_hr_max 126 :ride_lt_hr 150})
        gaps     (fn [settings & ids]
                   (matching #"\(ADS\)" (check (map-indexed #(w (* 2 %1) %2 40) ids) {:settings settings})))]
    (is (= [(str "In running, the gap between your aerobic and lactate thresholds is 17.7% (ADS). Build your aerobic base "
                 "first. Skip runs in Z3–Z5. Keep hard efforts to strides, hill sprints and strength work "
                 "(Triathlon / Duathlon: Replaces in GENERAL).")] (gaps run-gap "THR" "RIDE_THR" "SWIM_THR")))
    (is (= [(str "On the bike, the gap between your aerobic and lactate thresholds is 16% (ADS). Build your aerobic base "
                 "first. Skip rides in Z3–Z5 (Triathlon / Duathlon: Replaces in GENERAL).")]
           (gaps ride-gap "THR" "RIDE_THR" "SWIM_THR")))
    (is (= 1 (count (gaps run-gap "BRICK_RP"))) "a run off the bike at race effort too")
    (is (= [] (gaps run-gap "RIDE_THR" "SWIM_THR" "BRICK" "LT_TEST") (gaps ride-gap "THR" "RIDE_FTP_TEST")))
    (is (= [] (gaps (dissoc run-gap :aet_tested) "THR")) "untested")
    (testing "a gap of 10-15%: one hard session a week in that sport"
      (let [found (fn [settings & ids]
                    (matching #"the gap between" (check (map-indexed #(w (* 2 %1) %2 40) ids)
                                                        {:settings (merge tested settings)})))
            ride  {:easy_hr_max 160 :lt_hr 170 :ride_easy_hr_max 130 :ride_lt_hr 150}
            run   {:easy_hr_max 148 :lt_hr 170 :ride_easy_hr_max 140 :ride_lt_hr 150}]
        (is (= [] (found ride "RIDE_THR" "THR" "SWIM_THR") (found run "THR" "RIDE_THR")))
        (is (= [(str "You have 2 hard rides. Keep to 1 a week: on the bike, the gap between your aerobic and lactate "
                     "thresholds is 13.4% (Triathlon / Duathlon: Replaces in GENERAL).")]
               (found ride "RIDE_THR" "RIDE_VO2")))
        (testing "a wider one doesn't allow more race pace, which isn't Z3-Z5 work"
          (is (= [(str "You have 2 hard runs. Keep to 1 a week: in running, the gap between your aerobic and lactate "
                       "thresholds is 20% (Triathlon / Duathlon: Replaces in GENERAL).")]
                 (found (assoc run :easy_hr_max 136) "RACE_PACE" "RACE_PACE")))
          (is (= 1 (count (found (assoc ride :ride_easy_hr_max 120) "RIDE_LONG_RP" "RIDE_LONG_RP"))))
          (let [[limit ads & more] (found (assoc run :easy_hr_max 136) "RACE_PACE" "RACE_PACE" "THR")]
            (is (str/starts-with? limit "You have 3 hard runs. Keep to 1 a week") "also beside a Z3-Z5 session")
            (is (str/includes? ads "Skip runs in Z3–Z5"))
            (is (nil? more)))
          (is (= 1 (count (found (assoc run :easy_hr_max 136) "RACE_PACE" "THR"))) "one other hard run is allowed"))
        (testing "the athlete's own limit of 0 is named in both warnings"
          (is (str/includes? (first (found (assoc ride :quality_max 0) "RIDE_THR" "RIDE_VO2")) "Keep to 0 a week"))
          (is (str/includes? (first (matching #"hard rides" (check [(w 1 "RIDE_THR" 40) (w 4 "RIDE_VO2" 40)]
                                                                   {:settings {:quality_max 0}})))
                             "Keep to 0 a week until")))
        (is (= [(str "You have 2 hard runs. Keep to 1 a week: in running, the gap between your aerobic and lactate "
                     "thresholds is 13% (Triathlon / Duathlon: Replaces in GENERAL).")]
               (found run "THR" "VO2")))))))

(deftest bricks-and-rest-days-test
  (testing "a brick run needs a ride in its slot"
    (let [lone (fn [& ws] (matching #"same half of the day" (check ws)))]
      (is (= [] (lone (w 1 "RIDE" 60) (w 1 "BRICK" 20))))
      (is (= [(str "BRICK on 2027-03-09 has no ride in the same half of the day. For a brick, plan a ride followed "
                   "immediately by a run, both in the morning or both in the afternoon "
                   "(Triathlon / Duathlon: Counting).")]
             (lone (w 1 "BRICK" 20)) (lone (w 1 "RIDE" 60 "PM") (w 1 "BRICK" 20))
             (lone (w 2 "RIDE" 60) (w 1 "BRICK" 20))))))
  (testing "a rest day has no session at all"
    (doseq [id ["SWIM_REC" "RIDE_REC" "REC" "GYM_MAINT"]]
      (is (= [(str "You have no rest day. Keep at least one day a week free of training. Even an easy swim, ride or run "
                   "counts as training (Triathlon / Duathlon: Counting).")]
             (matching #"rest day" (check (conj ok-week (w 0 id 10))))) id))
    (is (= [] (matching #"rest day" (check (conj ok-week (w 0 "REC" 10)) {:full-week? false}))))
    (testing "and the day of the race is none"
      (is (seq (matching #"^You have no rest day" (check ok-week {:race-date monday}))))
      (is (= [] (matching #"^You have no rest day" (check ok-week {:race-date "2027-03-14"})))))))

;; ---------------------------------------------------------------------------
;; The week it is compared with, and adjustments

(defn- activity [id date sport mins & {:as more}]
  (merge {:id id :date date :start_time_local (str date " 08:00:00") :sport sport :name "x" :moving_s (* 60 mins)
          :duration_s (* 60 mins) :raw "{}" :fetched_at "x"} more))

(defn- session [date id mins & [slot]]
  {:date date :slot (or slot "AM") :session_id id :title "t" :duration_min mins :distance_km 0 :intensity "Z2"
   :description "d" :reason "r" :goal "g" :blocks []})

(defn- targets [sport]
  (cond-> {:total_min 1 :ride_min 1 :run_min 1 :longest_session "x" :quality "q"}
    (= :triathlon sport) (assoc :swim_min 1)))

(defn- week-warnings
  "The warnings stored with a triathlete's `sessions` for the week of 2027-01-18."
  [ds & sessions]
  (with-redefs [plan/today             (constantly today)
                season/today           (constantly today)
                athlete/settings       (constantly {})
                athlete/sport          (constantly :triathlon)
                claude/translate-soon! (constantly nil)]
    (let [id (plan/create-proposal! ds "2027-01-18" "test")]
      (#'planner/finish-week! ds id "2027-01-18" {:main_sport "triathlon" :last_6_weeks [{:total_min 900}]}
                              {:summary "s" :warnings [] :targets (targets :triathlon) :workouts (vec sessions)} {})
      (matching growth-warning (:warnings (plan/proposal ds id))))))

(defn- week-of [monday first-id run ride swim]
  [(activity first-id monday "running" run) (activity (+ 1 first-id) monday "road_biking" ride)
   (activity (+ 2 first-id) monday "lap_swimming" 1 :duration_s (* 60 swim))])

(deftest compared-week-test
  (testing "this week was never planned: the full week with more time in total gives every part's time"
    (let [ds (temp-ds)]
      (db/upsert-activities! ds (concat (week-of "2026-12-28" 1 60 100 40) (week-of "2027-01-04" 11 100 50 10)
                                        (week-of "2027-01-12" 21 20 20 10)))
      (is (= [] (week-warnings ds (session "2027-01-19" "EASY" 66) (session "2027-01-20" "SWIM_EASY" 60)
                               (session "2027-01-21" "RIDE" 94))) "220 of 200")
      (is (= ["Your 254 min of training are more than 10% above 200 min, the higher"
              "Your 61 min of swimming are more than 10% and more than 20 min above 40 min of swimming in the week"
              "Your 121 min of riding are more than 10% and more than 20 min above 100 min of riding in the week"
              "Your 72 min of running are more than 10% above 60 min of running in the week"]
             (map #(re-find #"^.*? above \d+ min(?:, the higher| of \w+ in the week)" %)
                  (week-warnings ds (session "2027-01-19" "EASY" 72) (session "2027-01-20" "SWIM_EASY" 61)
                                 (session "2027-01-21" "RIDE" 121))))
          "the run against 60, not the 100 of the other week")))
  (testing "neither full week has any of it: nothing is compared"
    (let [ds (temp-ds)]
      (db/upsert-activities! ds (week-of "2027-01-12" 21 20 20 10))
      (is (= [] (week-warnings ds (session "2027-01-19" "EASY" 300))))))
  (testing "after a recovery week: the last normal one, for the total and the parts"
    (let [ds  (temp-ds)
          sid (plan/create-season-plan! ds "2027-04-25" "2026-12-28" "m")]
      (plan/finish-season-plan! ds sid {:response {:summary "s" :warnings []
                                                   :weeks (for [[m cutback] [["2027-01-04" false] ["2027-01-11" true]
                                                                             ["2027-01-18" false]]]
                                                            {:monday m :phase "Base" :tss 100 :cutback cutback})}})
      (db/upsert-activities! ds (week-of "2027-01-04" 1 60 100 40))
      (plan/add-workout! ds (session "2027-01-15" "EASY" 30))
      (is (= [] (week-warnings ds (session "2027-01-19" "EASY" 66) (session "2027-01-21" "RIDE" 120))))
      (is (= [(str "Running time 67 min is more than +10% over the 60 min of the last week before recovery "
                   "(Running: Progression).")]
             (week-warnings ds (session "2027-01-19" "EASY" 67)))))))

(deftest adjustment-test
  (with-redefs [athlete/settings (constantly {})]
    (let [change   (fn [date id mins] (assoc (session date id mins) :op "add" :workout_id 0))
          warnings (fn [& changes]
                     (matching #"more than 35%|this week's limit"
                               (:warnings (planner/validate-adjustment
                                           today "2027-01-24" {:summary "s" :warnings [] :changes (vec changes)} []
                                           (constantly nil) (rules/before-week :triathlon (constantly []))))))]
      (testing "what is left of this week says nothing about its shares"
        (is (= [] (warnings (change "2027-01-15" "RIDE" 90) (change "2027-01-16" "EASY" 90)))))
      (testing "but the time for the race still counts"
        (is (= 1 (count (warnings (change "2027-01-15" "RIDE" 90) (change "2027-01-16" "EASY" 91))))))
      (testing "next week is a whole one"
        (is (= 3 (count (warnings (change "2027-01-19" "RIDE" 90) (change "2027-01-20" "EASY" 95)))))))
    (testing "a ride moved to another week leaves its brick run alone"
      (let [planned (fn [id session-id] (assoc (session "2027-01-17" session-id 40) :id id :status "planned"))
            lone    (fn [date in-scope]
                      (matching #"same half of the day"
                                (:warnings (planner/validate-adjustment
                                            today "2027-01-24"
                                            {:summary "s" :warnings []
                                             :changes [(assoc (session date "RIDE" 40) :op "change" :workout_id 1)]}
                                            in-scope (constantly nil)
                                            (rules/before-week :triathlon (constantly []))))))]
        (is (= 1 (count (lone "2027-01-18" [(planned 1 "RIDE") (planned 2 "BRICK")]))))
        (is (= [] (lone "2027-01-18" [(planned 1 "RIDE") (planned 2 "EASY")])))
        (is (= [] (lone "2027-01-19" [(assoc (planned 1 "RIDE") :date "2027-01-18") (planned 2 "BRICK")]))
            "it had none before")))))

;; ---------------------------------------------------------------------------
;; Bricks and recordings

(def day "2027-01-12")

(defn- matched
  "[id status recording] of each of the `sessions` [[slot id] ...] on `day` with `recorded` [[id hour type-key] ...]."
  [sessions recorded & [status]]
  (->> (plan/with-done (for [[slot id] sessions]
                         {:date day :slot slot :session_id id :status (or status "planned")})
         (for [[id hour sport] recorded] {:id id :date day :start_time_local (str day " " hour ":00") :sport sport})
         today)
       (map (juxt :session_id :activity_id))))

(deftest brick-recordings-test
  (let [run [1 "07:00" "running"] ride [2 "10:00" "road_biking"] off [3 "12:00" "running"]
        plan-of [["AM" "BRICK"] ["AM" "RIDE"] ["PM" "EASY"]]]
    (testing "the first run after the ride is the brick's, whatever order they are stored in"
      (doseq [recorded [[run ride off] [off ride run] [ride off run]]]
        (is (= [["RIDE" 2] ["BRICK" 3] ["EASY" 1]] (matched plan-of recorded)))))
    (testing "run, ride, run: the others in the order they started, the brick listed after its ride"
      (is (= [["THR" 1] ["RIDE" 2] ["BRICK" 3]]
             (matched [["AM" "BRICK"] ["AM" "THR"] ["AM" "RIDE"]] [off ride run])))
      (is (= [["THR" 1] ["RIDE" 2] ["BRICK" 3] ["EASY" 4]]
             (matched [["AM" "THR"] ["AM" "RIDE"] ["AM" "BRICK"] ["PM" "EASY"]]
                      [[4 "18:00" "running"] off run ride]))))
    (testing "no run after a ride: the brick gets what the others leave"
      (is (= [["RIDE" 2] ["BRICK" nil] ["EASY" 1]] (matched plan-of [run ride])))
      (is (= [["RIDE" 2] ["BRICK" 4] ["EASY" 1]] (matched plan-of [[4 "08:00" "running"] run ride])))
      (is (= [["RIDE" nil] ["BRICK" 1]] (matched [["AM" "RIDE"] ["AM" "BRICK"]] [run]))))
    (testing "a skipped brick run takes nothing, and the day is matched as any other"
      (is (= [["RIDE" nil] ["BRICK" nil] ["EASY" nil]] (matched plan-of [run ride off] "skipped"))))
    (testing "a day without a brick run: in the order they are stored"
      (is (= [["RIDE" 2] ["EASY" 3] ["LONG" 1]]
             (matched [["AM" "RIDE"] ["AM" "EASY"] ["PM" "LONG"]] [off ride run])))))
  (testing "the start times come with the stored activities"
    (let [ds (temp-ds)]
      (db/upsert-activities! ds [(activity 1 day "running" 20 :start_time_local (str day " 11:30:00"))
                                 (activity 2 day "running" 50 :start_time_local (str day " 18:00:00"))
                                 (activity 3 day "road_biking" 60 :start_time_local (str day " 10:00:00"))
                                 (activity 4 day "running" 40 :start_time_local (str day " 06:00:00"))])
      (doseq [[id mins slot] [["EASY" 40 "AM"] ["RIDE" 60 "AM"] ["BRICK" 20 "AM"] ["EASY_ST" 50 "PM"]]]
        (plan/add-workout! ds (session day id mins slot)))
      (is (= [["EASY" 4 nil] ["RIDE" 3 nil] ["BRICK" 1 nil] ["EASY_ST" 2 nil]]
             (map (juxt :session_id :activity_id :deviation) (plan/workouts ds day day today)))))))

(deftest sending-test
  (with-redefs [plan/today            (constantly today)
                season/today          (constantly today)
                auth/connected?       (constantly true) ; whatever logins this computer has
                coros-auth/connected? (constantly true)]
    (let [ds     (temp-ds)
          reason (fn [id]
                   (let [w (plan/workout ds (plan/add-workout! ds (session "2027-01-16" id 40)))]
                     (map :reason (vals (push/info w)))))]
      (is (= [nil nil] (reason "BRICK") (reason "BRICK_RP") (reason "RIDE")) "the ride and the run, each by itself")
      (is (= [:unsupported :unsupported] (reason "SWIM_EASY"))))))

;; ---------------------------------------------------------------------------
;; What Claude gets

(deftest week-summary-test
  (with-redefs [athlete/settings (constantly {:easy_hr_max 148 :ride_easy_hr_max 130})]
    (let [acts [(activity 1 day "running" 60 :avg_hr 145 :distance_m 10000.0)
                (activity 2 day "trail_running" 20 :avg_hr 150 :distance_m 3000.0)
                (activity 3 day "road_biking" 90 :avg_hr 135) (activity 4 day "e_bike_fitness" 100 :avg_hr 100)
                (activity 5 day "gravel_cycling" 30 :avg_hr 125)
                (activity 6 day "lap_swimming" 20 :duration_s 2400 :distance_m 1500.0) (activity 7 day "hiking" 50)]
          week #(planner/week-summary % "2027-01-11" acts)
          both {:ride_min 120 :rides 2 :longest_ride_min 90 :run_min 80 :runs 2 :run_km 13.0 :longest_min 60
                :run_easy_pct 75 :ride_easy_pct 25}
          fields [:total_min :ride_min :rides :longest_ride_min :run_min :runs :run_km :longest_min :run_easy_pct
                  :ride_easy_pct :swim_min :swims :swim_km :longest_swim_min :easy_pct :mountain_min]]
      (is (= (merge both {:total_min 240 :swim_min 40 :swims 1 :swim_km 1.5 :longest_swim_min 40})
             (select-keys (week :triathlon) fields)))
      (is (= (assoc both :total_min 200) (select-keys (week :duathlon) fields)))
      (with-redefs [athlete/settings (constantly {:easy_hr_max 148})]
        (is (= [75 false] ((juxt :run_easy_pct #(contains? % :ride_easy_pct)) (week :triathlon)))
            "without the bike's own limit no share, and not the run's")))))

(deftest context-test
  (let [now    (season/today)
        next-m (season/add-days (season/monday now) 7)
        ds     (temp-ds)]
    (db/upsert-activities! ds [(activity 1 (season/add-days now -3) "lap_swimming" 30 :moving_s 1635 :duration_s 3000
                                         :distance_m 1500.0)
                               (activity 2 (season/add-days now -2) "running" 62)
                               (activity 3 (season/add-days now -2) "cycling" 95)])
    (plan/add-workout! ds (session (season/add-days now -4) "SWIM_CSS_TEST" 58))
    (plan/update-workout! ds 1 {:status "done"})
    (let [fields [:main_sport :longest_swim_last_30_days_min :longest_ride_last_30_days_min
                  :longest_run_last_30_days_min :last_css_test]
          ctx    (fn [sport]
                   (with-redefs [athlete/sport (constantly sport) athlete/settings (constantly {})]
                     (planner/context ds next-m)))]
      (is (= {:main_sport "triathlon" :longest_swim_last_30_days_min 50 :longest_ride_last_30_days_min 95
              :longest_run_last_30_days_min 62 :last_css_test (season/add-days now -4)}
             (select-keys (ctx :triathlon) fields)) "the CSS test, long because of its rest, is no longest swim")
      (is (= {:main_sport "duathlon" :longest_ride_last_30_days_min 95 :longest_run_last_30_days_min 62}
             (select-keys (ctx :duathlon) fields)))
      (is (= [["1:49"] []] (map #(keep :pace_100m (:recent_activities (ctx %))) [:triathlon :duathlon]))))))

(def step-path ["items" "properties" "blocks" "items" "properties" "steps" "items"])

(deftest schemas-test
  (let [targets-of #(get-in (planner/response-schema %) ["properties" "targets"])]
    (is (= ["total_min" "swim_min" "ride_min" "run_min" "longest_session" "quality"]
           (get (targets-of :triathlon) "required")))
    (is (= ["total_min" "ride_min" "run_min" "longest_session" "quality"] (get (targets-of :duathlon) "required")))
    (is (= {"total_min" {"type" "integer"} "ride_min" {"type" "integer"} "run_min" {"type" "integer"}
            "longest_session" {"type" "string"} "quality" {"type" "string"}}
           (get (targets-of :duathlon) "properties"))))
  (doseq [[schema-of list-key] [[planner/response-schema "workouts"] [planner/adjust-schema "changes"]
                                [#'planner/structure-schema "workouts"]]
          :let [steps #(get-in (schema-of %) (into ["properties" list-key] step-path))]]
    (is (= ["swim_pace" "hr" "pace" "power" "open"] (get-in (steps :triathlon) ["properties" "target" "enum"])))
    (is (= {"type" "integer"} (get-in (steps :triathlon) ["properties" "distance_m"])))
    (is (= (steps :running) (steps :duathlon)) "ordinary steps")))

(deftest batch-answer-follows-its-request-test
  (with-redefs [plan/today             (constantly today)
                athlete/settings       (constantly {})
                athlete/sport          (constantly :running)
                claude/translate-soon! (constantly nil)]
    (let [ds     (temp-ds)
          done   (:done (get @claude/batch-handlers "week_plan"))
          step   {:kind "work" :duration_s 1800 :target "pace" :from "4:20" :to "4:30" :note ""}
          block  (fn [step] [{:label "Main" :repeat 1 :steps [step]}])
          result (fn [sport & workouts]
                   (let [id (plan/create-proposal! ds "2027-01-18" "test")]
                     (done ds {:id id :monday "2027-01-18" :ctx {:main_sport (name sport)}}
                           {:summary "s" :warnings [] :targets (targets sport) :workouts (vec workouts)} {})
                     (plan/proposal ds id)))
          swim   (assoc (session "2027-01-20" "SWIM_EASY" 30)
                        :blocks (block (assoc step :target "swim_pace" :from "1:49" :to "1:53" :distance_m 1000)))
          run    (assoc (session "2027-01-21" "BRICK" 30) :blocks (block step))]
      (let [p (result :triathlon swim (assoc run :blocks (block (assoc step :distance_m 0))))]
        (is (= ["open" [1.0 0.0]] [(:status p) (map (comp double :distance_km) (:items p))]))
        (is (= ["x" "q"] (filter #{"x" "q"} (translate/response-texts (:response p)))) "both are translated"))
      (is (= ["BRICK"] (map :session_id (:items (result :duathlon run)))))
      (is (thrown-with-msg? Exception #"Invalid plan" (result :duathlon swim)))
      (is (thrown-with-msg? Exception #"Invalid plan" (result :triathlon run))
          "every step of a triathlete has metres"))))

(deftest instructions-test
  (let [texts (fn [sport] [(planner/system-intro sport) (season-plan/system-intro sport)
                           (season-plan/system-intro sport true) (planner/structure-message sport [])
                           (debrief/system-intro sport)])
        [tri-week tri-season] (texts :triathlon)
        [dua-week dua-season] (texts :duathlon)]
    (doseq [sport [:triathlon :duathlon] text (texts sport)]
      (is (nil? (re-find #"\{[a-z-]+\}" text)) (name sport)))
    (doseq [text [tri-week dua-week]
            s ["`targets.total_min`" "The total and the run\ngrow by 10% at most"
               "in the same slot, unlike any other two sessions of a day: the ride, then\n`BRICK`"
               "if none were ever planned for it, compare with the\nfuller of the two weeks before it"
               "one a week; none in base" "The `goal` of both sessions" "as two activities" "Never plan a session on the day of the race"
               "at most\none test a week, not in a recovery week" "Never copy heart rate zones" "`BRICK_RP`"
               "all sports together two" "`longest_run_last_30_days_min`"]]
      (is (str/includes? text s) s))
    (doseq [s ["triathlon coach" "swim may be more than 15 min longer"
               "first the CSS test, then the AeT test on the bike"
               "`swim_pace` for swims" "SHORT or LONG" "never judge a swim" "`last_css_test`" "OPEN WATER"]]
      (is (str/includes? tri-week s) s))
    (is (str/includes? dua-week "duathlon coach"))
    (is (str/includes? (debrief/system-intro :triathlon) "judge a swim by heart rate"))
    (doseq [season [tri-season dua-season]] (is (str/includes? season "Triathlon / Duathlon › By period")))
    (doseq [text (texts :duathlon) s ["SWIM" "swim" "CSS" "distance_m" "100 m"]]
      (is (not (str/includes? text s)) s))
    (doseq [sport [:running :cycling :mountain :swimming]
            text  (texts sport)
            s     ["BRICK" "TRIATHLON" "total_min" "brick"]]
      (is (not (str/includes? text s)) (str sport s)))))

(deftest sections-test
  (let [headings (fn [sport] (filter #(re-find (re-pattern (str "(?m)^## " % "$")) (claude/knowledge "x" sport))
                                     ["RUNNING" "CYCLING" "MOUNTAIN SPORTS" "SWIMMING" "TRIATHLON / DUATHLON"]))]
    (is (= {:running ["RUNNING"] :cycling ["RUNNING" "CYCLING"] :mountain ["RUNNING" "MOUNTAIN SPORTS"]
            :swimming ["RUNNING" "SWIMMING"] :triathlon ["RUNNING" "CYCLING" "SWIMMING" "TRIATHLON / DUATHLON"]
            :duathlon ["RUNNING" "CYCLING" "TRIATHLON / DUATHLON"]}
           (into {} (for [sport (keys main-sport/sports)] [sport (headings sport)]))))))

;; ---------------------------------------------------------------------------
;; During the week

(deftest signals-test
  (let [calm    {:today today :acts [] :wellness [] :workouts [] :tsb 0 :phase "Base" :sport :triathlon
                 :settings {:steady_hr 152 :ride_steady_hr 140}}
        signals (fn [m] (adapt/signals (merge calm m)))
        of      (fn [m id] (map (juxt :key :message) (filter #(= id (:id %)) (signals m))))
        done    (fn [id date session-id & [slot]]
                  {:id id :date date :slot (or slot "AM") :session_id session-id :status "done" :activity_id id})]
    (testing "easy sessions too hard, each sport by its own limit, both in one week"
      (is (= [["easy-hard:2027-01-11:1:cycling"
               "1 easy ride this week averaged above 140 bpm (that's steady, not easy)"]
              ["easy-hard:2027-01-11:1:running"
               "1 easy run this week averaged above 152 bpm (that's steady, not easy)"]]
             (of {:acts [(activity 1 "2027-01-11" "running" 40 :avg_hr 153)
                         (activity 2 "2027-01-12" "cycling" 60 :avg_hr 145)
                         (activity 3 "2027-01-12" "running" 40 :avg_hr 150)
                         (activity 4 "2027-01-13" "lap_swimming" 40 :avg_hr 170)]} :easy-too-hard)))
      (is (= ["easy-hard:2027-01-11:1"]
             (map first (of {:sport :running :acts [(activity 1 "2027-01-11" "running" 40 :avg_hr 153)]}
                            :easy-too-hard)))
          "a runner's key stays"))
    (testing "drift and efficiency of rides and runs, not of swims"
      (is (= ["drift:1:cycling" "drift:2:running"]
             (map first (of {:acts [(activity 1 "2027-01-10" "cycling" 160 :decoupling 9.0)
                                    (activity 2 "2027-01-12" "running" 80 :decoupling 9.0)
                                    (activity 3 "2027-01-13" "open_water_swimming" 90 :decoupling 20.0)]}
                            :long-drift))))
      (is (= [["ef-up:2027-01-11:cycling"
               "Efficiency on easy rides is up 10% vs the 3 weeks before: power targets may need recalibrating"]
              ["ef-up:2027-01-11:running"
               "Efficiency on easy runs is up 8% vs the 3 weeks before: paces may need recalibrating"]]
             (of {:acts (for [[i date sport ef] [[1 "2026-12-10" "cycling" 1.0] [2 "2026-12-10" "running" 1.2]
                                                 [3 "2026-12-10" "lap_swimming" 1.0] [4 "2027-01-05" "cycling" 1.1]
                                                 [5 "2027-01-05" "running" 1.3] [6 "2027-01-05" "lap_swimming" 2.0]]]
                          (activity i date sport 40 :ef ef))} :fitter))))
    (testing "high effort in any of them"
      (is (= [["rpe-high:1:swimming" "RPE 9 on an easy/long swim (2027-01-12): fatigue signal"]
              ["rpe-high:2:cycling" "RPE 8 on an easy/long ride (2027-01-13): fatigue signal"]]
             (of {:acts [(activity 1 "2027-01-12" "lap_swimming" 40 :rpe 9)
                         (activity 2 "2027-01-13" "cycling" 40 :rpe 8)]}
                 :rpe-high)))
      (testing "but the easy part of a hard brick isn't an easy session"
        (let [high (fn [ride run]
                     (map first (of {:acts     [(activity 1 "2027-01-12" "cycling" 60 :rpe 8)
                                                (activity 2 "2027-01-12" "running" 20 :rpe 8)]
                                     :workouts [(done 1 "2027-01-12" ride) (done 2 "2027-01-12" run)]} :rpe-high)))]
          (is (= [] (high "RIDE_THR" "BRICK") (high "RIDE" "BRICK_RP")))
          (is (= ["rpe-high:1:cycling" "rpe-high:2:running"] (high "RIDE" "BRICK")))))
      (testing "unless the hard part was skipped"
        (is (= ["rpe-high:2:running"]
               (map first (of {:acts     [(activity 2 "2027-01-12" "running" 20 :rpe 9)]
                               :workouts [(assoc (done 1 "2027-01-12" "RIDE_THR") :status "skipped" :activity_id nil)
                                          (done 2 "2027-01-12" "BRICK")]} :rpe-high))))))
    (testing "the last two key sessions, across the sports; a brick is one of them"
      (let [acts [(activity 1 "2027-01-10" "lap_swimming" 40 :rpe 3) (activity 2 "2027-01-12" "cycling" 60 :rpe 3)
                  (activity 3 "2027-01-12" "running" 20 :rpe 2)]
            ws   [(done 1 "2027-01-10" "SWIM_THR") (done 2 "2027-01-12" "RIDE_THR") (done 3 "2027-01-12" "BRICK_RP")]]
        (is (= ["rpe-low:1,2,3"] (map first (of {:acts acts :workouts ws} :too-easy))))
        (is (= [] (of {:acts (rest acts) :workouts (rest ws)} :too-easy)) "one brick isn't two sessions")
        (is (= [] (of {:acts (assoc-in acts [1 :rpe] 7) :workouts ws} :too-easy)) "its ride was hard")
        (is (= [] (of {:acts (assoc-in acts [2 :rpe] 9) :workouts (assoc-in ws [2 :session_id] "BRICK")} :too-easy))
            "its easy run was")
        (is (= ["rpe-low:1,2"] (map first (of {:acts (pop acts) :workouts (pop ws)} :too-easy))))))
    (testing "missed minutes of all sports together, without the gym"
      (is (= [["missed-vol:2027-01-11"
               (str "You missed 100 of your 300 planned training minutes this week (over 30%). "
                    "Don't increase your training time next week.")]]
             (of {:workouts (for [[i id status mins] [[1 "SWIM_EASY" "missed" 40] [2 "EASY" "missed" 60]
                                                      [3 "RIDE_LONG" "planned" 200] [4 "GYM_UPPER" "missed" 90]]]
                              {:id i :date "2027-01-13" :session_id id :status status :duration_min mins})}
                 :missed-volume))))))

(deftest readiness-test
  (let [good    {:hrv_avg 55 :hrv_status "BALANCED" :rhr 52 :sleep_s 27000 :sleep_score 80 :readiness 70
                 :body_battery_high 80}
        changes (fn [sport bad & ids]
                  (map (juxt :from :to :slot)
                       (:changes (readiness/check [good (merge good bad)]
                                                  (map-indexed (fn [i id] {:id i :session_id id :slot "AM"}) ids)
                                                  {:hrv_low 46 :rhr_high 57} nil sport))))]
    (testing "low HRV: a hard brick run becomes an easy one, an easy one a recovery run, the rest as in its sport"
      (is (= [["RIDE_THR" "RIDE" nil] ["BRICK_RP" "BRICK" nil] ["BRICK" "REC" nil] ["SWIM_THR" "SWIM_EASY" nil]
              ["THR" "EASY" nil] ["RIDE" "RIDE_REC" nil]]
             (changes :triathlon {:hrv_avg 40} "RIDE_THR" "BRICK_RP" "BRICK" "SWIM_THR" "THR" "RIDE"))))
    (testing "bad sleep: both sessions of the brick to the evening"
      (is (= [["RIDE" nil "PM"] ["BRICK_RP" nil "PM"]] (changes :duathlon {:sleep_s 18000} "RIDE" "BRICK_RP"))))
    (testing "both vitals bad: rest, a ride too"
      (is (= [["RIDE" "REST" nil] ["BRICK" "REST" nil]] (changes :duathlon {:hrv_avg 40 :rhr 58} "RIDE" "BRICK"))))))
