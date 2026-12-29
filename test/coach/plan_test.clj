(ns coach.plan-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.plan :as plan]
            [coach.plan-rules :as rules]
            [coach.readiness :as readiness]
            [coach.season :as season]))

(def sample-season
  "A made-up season plan: 2 Transition, 3 Base, 2 Specific weeks, then race week."
  {:race_date "2026-12-27"
   :weeks (mapv (fn [i p] {:monday (season/add-days "2026-11-02" (* 7 i)) :phase p :tss (* 100 (inc i))})
                (range) ["Transition" "Transition" "Base" "Base" "Base" "Specific" "Specific" "Race week"])})

(deftest season-test
  (is (= {:week 1 :phase "Transition" :monday "2026-11-02" :weeks_total 8 :tss_target 100}
         (select-keys (season/week-info "2026-11-04" sample-season) [:week :phase :monday :weeks_total :tss_target])))
  (is (= [4 "Base" 2 3] ((juxt :week :phase :phase_week :phase_weeks) (season/week-info "2026-11-23" sample-season))))
  (is (= [7 "Specific" 2 2]
         ((juxt :week :phase :phase_week :phase_weeks) (season/week-info "2026-12-19" sample-season))))
  (is (= [8 "Race week" 1 1]
         ((juxt :week :phase :phase_week :phase_weeks) (season/week-info "2026-12-27" sample-season))))
  (is (= "Before the plan" (:phase (season/week-info "2026-10-29" sample-season))))
  (is (= "After the race" (:phase (season/week-info "2026-12-28" sample-season))))
  (is (= 59 (:days_to_race (season/week-info "2026-10-29" sample-season))))
  (testing "without a season plan only the dates"
    (is (= {:monday "2026-10-26" :sunday "2026-11-01"} (season/week-info "2026-10-29" nil)))))

(deftest block-without-a-race-test
  (let [block   {:race_date nil :ongoing true
                 :weeks (vec (for [i (range 12)]
                               {:monday (season/add-days "2026-11-02" (* 7 i)) :phase "Base" :tss 100}))}
        ;; a day in week `n` of the block
        day     (fn [n] (season/add-days "2026-11-02" (+ 3 (* 7 (dec n)))))
        ending? #(season/block-ending? % block)]
    (testing "the next block is offered from Monday of week 10 on, also after the block"
      (is (= [false false true true true true] (map (comp ending? day) [1 9 10 12 13 20])))
      (is (= [false true] (map ending? ["2027-01-03" "2027-01-04"])) "the Sunday before, the Monday"))
    (testing "never for a plan with a race, nor without a plan"
      (is (not-any? #(season/block-ending? % sample-season) ["2026-12-14" "2026-12-27" "2027-01-15"]))
      (is (false? (season/block-ending? "2026-12-14" nil))))
    (testing "the week's place in the block"
      (is (= {:monday "2027-01-18" :sunday "2027-01-24" :week 12 :weeks_total 12 :phase "Base" :tss_target 100
              :phase_week 12 :phase_weeks 12}
             (season/week-info (day 12) block)))
      (is (= "After the block" (:phase (season/week-info (day 13) block))))
      (is (= "Before the plan" (:phase (season/week-info "2026-11-01" block)))))))

(defn- w [date session mins & [slot]]
  {:date date :slot (or slot "AM") :session_id session :duration_min mins})

(def ok-week ; a Base week: 270 min running, 90 min hike, rest day Mon, long run Sun
  [(w "2026-11-24" "GYM_LOWER" 50) (w "2026-11-24" "EASY" 40 "PM")
   (w "2026-11-25" "EASY_ST" 45)
   (w "2026-11-26" "GYM_UPPER" 50) (w "2026-11-26" "EASY" 40 "PM")
   (w "2026-11-27" "HILL_SPRINT" 45)
   (w "2026-11-28" "HIKE" 90)
   (w "2026-11-29" "LONG" 100)])

(def opts {:phase "Base" :full-week? true :prev {:run_min 260} :runs [{:date "2026-11-15" :min 95}]})

(defn- has? [ws s] (some #(str/includes? % s) ws))

(deftest check-week-test
  (testing "a sound week has no warnings"
    (is (= [] (rules/check-week "2026-11-23" ok-week opts))))
  (testing "running time: +10% by default, the athlete's limit, +20% back to an earlier level"
    (is (has? (rules/check-week "2026-11-23" ok-week (assoc-in opts [:prev :run_min] 240)) "+10%"))
    (is (empty? (rules/check-week "2026-11-23" ok-week (-> opts (assoc-in [:prev :run_min] 240)
                                                             (assoc :settings {:run_increase_pct 15})))))
    (is (empty? (rules/check-week "2026-11-23" ok-week
                                  (assoc opts :prev {:run_min 230 :peak_min 280})))))
  (testing "long run: the cap, share of the week"
    (is (has? (rules/check-week "2026-11-23" ok-week (assoc opts :settings {:long_run_max_min 90}))
              "over the 90 min cap"))
    (is (has? (rules/check-week "2026-11-23" (conj (pop ok-week) (w "2026-11-29" "LONG" 220)) opts)
              "Long run 220 min is over the limit of 180 min: half of the week's 480 min endurance time")))
  (testing "long run: half of the endurance time up to 3 h, 35% once that is more; from three runs a week on"
    (let [over? (fn [runs others long-min]
                  (boolean (has? (rules/check-week "2026-11-23"
                                                   (concat (repeat (dec runs) (w "2026-11-24" "EASY" 30))
                                                           [(w "2026-11-25" "HIKE" (- others (* 30 (dec runs))))
                                                            (w "2026-11-29" "LONG" long-min)])
                                                   {})
                                 "Long run")))]
      ;; [runs, endurance time without the long run, the longest long run allowed]
      (doseq [[runs others most] [[3 90 90] [3 150 150] [3 180 180] [3 320 180] [5 390 210] ; 390 + 210 = 10 h
                                  [2 90 90] [1 0 90] [2 60 90] [2 195 105]]]               ; 35% of 5 h
        (is (not (over? runs others most)) (pr-str runs others most))
        (is (over? runs others (inc most)) (pr-str runs others (inc most))))))
  (testing "hard sessions with a tested AeT: limit, ADS"
    (let [hard   (conj ok-week (w "2026-11-25" "THR" 50 "PM") (w "2026-11-27" "TEMPO" 50 "PM"))
          tested (fn [ws & [settings]]
                   (rules/check-week "2026-11-23" ws (assoc opts :settings (assoc settings :aet_tested 1))))]
      (is (not (has? (tested hard) "hard sessions")))
      (is (has? (tested hard {:quality_max 1}) "2 hard sessions; the limit is 1 a week (Intensity"))
      (let [three (conj hard (w "2026-11-29" "VO2" 40 "PM"))]
        (is (has? (tested three) "3 hard sessions; the limit is 2 a week (Intensity"))
        (is (not (has? (tested three {:quality_max 3}) "hard sessions"))))
      (is (has? (tested hard {:lt_hr 174 :easy_hr_max 140}) "AeT-LT gap is 19.6% (ADS)"))
      (is (not (has? (tested hard {:lt_hr 174 :easy_hr_max 160}) "ADS")))
      (testing "a gap over 10% allows one hard session, over 15% none"
        (let [one   (conj ok-week (w "2026-11-25" "THR" 50 "PM"))
              found (fn [ws aet & [own]]
                      (filter #(re-find #"hard sessions;|AeT-LT gap" %)
                              (tested ws (cond-> {:lt_hr 200 :easy_hr_max aet} own (assoc :quality_max own)))))
              limit (fn [pct] [(str "2 hard sessions; the limit is 1 a week with an AeT-LT gap of " pct "% (ADS).")])
              race  (conj ok-week (w "2026-11-25" "RACE_PACE" 50 "PM") (w "2026-11-27" "RACE_PACE" 50 "PM"))
              ads   (fn [pct] [(str "AeT-LT gap is " pct "% (ADS): no Z3-Z5 sessions, only strides, hill sprints and "
                                    "strength (ADS).")])]
          (is (= [[] []] [(found one 180) (found hard 180)]) "exactly 10%")
          (is (= [[] (limit "10.5")] [(found one 179) (found hard 179)]) "10.5%")
          (is (= [[] (limit 15)] [(found one 170) (found hard 170)]) "exactly 15%")
          (is (= [(ads "15.5") (ads "15.5")] [(found one 169) (found hard 169)]) "15.5%")
          (is (= [] (found ok-week 169)) "no hard session")
          (is (= (limit 13) (found hard 174 3)) "the athlete's own limit doesn't raise it")
          (is (= ["1 hard sessions; the limit is 0 a week (Intensity distribution)."] (found one 174 0))
              "a lower one of their own holds")
          (is (= ["2 hard sessions; the limit is 1 a week (Intensity distribution)."] (found hard 174 1))
              "an own limit of 1 is named as such")
          (is (= [(limit 12) (limit 20)] [(found race 176) (found race 160)])
              "race pace isn't Z3-Z5 work, but a wider gap never allows more than a smaller one")
          (is (= [] (found (remove #(= "2026-11-27" (:date %)) race) 160)))
          (is (= (cons "3 hard sessions; the limit is 1 a week with an AeT-LT gap of 20% (ADS)." (ads 20))
                 (found (conj race (w "2026-11-28" "THR" 50 "PM")) 160 3)) "also beside a Z3-Z5 session")
          (is (= (ads 20) (found (conj (vec (butlast race)) (w "2026-11-28" "THR" 50 "PM")) 160))
              "without the Z3-Z5 session one is left, which is allowed")
          (testing "a gap just over a limit doesn't read as the limit"
            (let [pct (fn [lt aet]
                        (some #(second (re-find #"gap (?:of|is) ([\d.]+)%" %))
                              (tested hard {:lt_hr lt :easy_hr_max aet})))]
              (is (= ["15.3" "10.4" "10.1"] [(pct 170 144) (pct 174 156) (pct 219 197)]) "15.29, 10.34 and 10.05%")))))
      (is (not (has? (tested (conj ok-week (w "2026-11-25" "LT_TEST" 50 "PM")) {:lt_hr 174 :easy_hr_max 140}) "ADS"))
          "tests are allowed")))
  (testing "hard sessions with an untested AeT: one a week, and the gap says nothing"
    (let [one   (conj ok-week (w "2026-11-25" "THR" 50 "PM"))
          two   (conj one (w "2026-11-27" "TEMPO" 50 "PM"))
          check (fn [ws settings] (rules/check-week "2026-11-23" ws (assoc opts :settings settings)))]
      (doseq [settings [nil {} {:lt_hr 174 :easy_hr_max 140} {:lt_hr 174 :easy_hr_max 160} {:quality_max 3}]]
        (testing (pr-str settings)
          (is (not (has? (check one settings) "ADS")))
          (is (has? (check two settings)
                    "2 hard sessions; the limit is 1 a week until the aerobic threshold (AeT) is tested"))
          (is (not (has? (check two settings) "gap")))))
      (is (has? (check one {:quality_max 0}) "the limit is 0 a week until") "the athlete's own lower limit")
      (is (has? (check (conj one (w "2026-11-27" "LT_TEST" 50 "PM")) nil) "2 hard sessions; the limit is 1")
          "an LT test counts as hard")))
  (testing "hard sessions: Transition, consecutive days"
    (let [hard (conj ok-week (w "2026-11-25" "THR" 50 "PM"))]
      (is (has? (rules/check-week "2026-11-23" hard (assoc opts :phase "Transition")) "Transition"))
      (is (has? (rules/check-week "2026-11-23" (conj ok-week (w "2026-11-28" "THR" 50 "PM")) opts) "consecutive"))))
  (testing "a back-to-back may follow the long run"
    (is (not (has? (rules/check-week "2026-11-16" [(w "2026-11-21" "LONG" 90) (w "2026-11-22" "B2B" 60)] {})
                   "consecutive"))))
  (testing "rest day and strength, only for a full week"
    (let [busy (conj ok-week (w "2026-11-23" "EASY" 30))]
      (is (has? (rules/check-week "2026-11-23" busy opts) "No rest day"))
      (is (not (has? (rules/check-week "2026-11-23" (conj ok-week (w "2026-11-23" "REC" 30)) opts) "No rest day")))
      (is (not (has? (rules/check-week "2026-11-23" busy (dissoc opts :full-week?)) "No rest day"))))
    (is (has? (rules/check-week "2026-11-23" (remove #(re-find #"^GYM" (:session_id %)) ok-week) opts) "No strength"))
    (is (not (has? (rules/check-week "2026-11-23" (remove #(re-find #"^GYM" (:session_id %)) ok-week)
                                     (assoc opts :phase "Race week"))
                   "No strength"))))
  (testing "lower-body strength: 48 h before key sessions, not in the final 10 days"
    (is (has? (rules/check-week "2026-11-23" (conj ok-week (w "2026-11-27" "GYM_LOWER" 50 "PM")) opts)
              "GYM_LOWER on 2026-11-27 is less than 48 h before LONG on 2026-11-29"))
    (is (has? (rules/check-week "2027-04-05" [(w "2027-04-06" "GYM_LOWER" 40)] {:race-date "2027-04-11"})
              "final 10 days"))
    (is (empty? (rules/check-week "2027-04-05" [(w "2027-04-06" "GYM_MAINT" 30)] {:race-date "2027-04-11"})))))

(deftest run-length-test
  (let [day   #(season/add-days "2026-11-25" %)
        ;; whether a run of `mins` on 2026-11-25 is over the limit after `runs`; `week`: other sessions of the week
        over? (fn [runs mins & {:keys [session week] :or {session "EASY"}}]
                (boolean (has? (rules/check-week "2026-11-23" (conj (vec week) (w "2026-11-25" session mins))
                                                 {:runs runs})
                               "The run on 2026-11-25")))
        after (fn [longest] [{:date (day -10) :min longest} {:date (day -5) :min 20}])]
    (testing "+10%, at least +5 min, at most +30 min"
      (doseq [[longest ok] [[60 66] [30 35] [50 55] [320 350] [300 330]]]
        (is (not (over? (after longest) ok)) (str longest " -> " ok))
        (is (over? (after longest) (inc ok)) (str longest " -> " (inc ok)))))
    (testing "the warning names the run, the limit and the longest run"
      (is (= ["The run on 2026-11-25 is 67 min, over the limit of 66 min: the longest run of the 30 days before is 60 min (Running: Progression)."]
             (filter #(str/includes? % "The run on")
                     (rules/check-week "2026-11-23" [(w "2026-11-25" "EASY" 67)] {:runs (after 60)})))))
    (testing "every kind of run but race simulations; the AeT test isn't exempt"
      (is (over? (after 60) 75 :session "AET_TEST"))
      (is (over? (after 60) 75 :session "LONG"))
      (is (not (over? (after 60) 75 :session "RACE_SIM")))
      (is (not (over? (after 60) 75 :session "HIKE"))))
    (testing "the race itself isn't checked, the day before is"
      (is (= [false true] (for [race ["2026-11-25" "2026-11-26"]]
                            (boolean (has? (rules/check-week "2026-11-23" [(w "2026-11-25" "LONG_RP" 240)]
                                                             {:runs (after 150) :race-date race})
                                           "The run on"))))))
    (testing "the 30 days before the run"
      (is (not (over? [{:date (day -30) :min 90} {:date (day -5) :min 60}] 90)))
      (is (over? [{:date (day -31) :min 90} {:date (day -5) :min 60}] 90))
      (is (over? [{:date (day 0) :min 90} {:date (day -5) :min 60}] 90) "not the same day"))
    (testing "no run before it, or no duration: not checked"
      (is (not (over? [] 200)))
      (is (not (over? nil 200)))
      (is (not (over? (after 60) nil))))
    (testing "an earlier run of the same week counts, unless it is a race simulation"
      (is (not (over? (after 60) 72 :week [(w "2026-11-24" "EASY" 66)])))
      (is (over? (after 60) 72 :week [(w "2026-11-24" "RACE_SIM" 66)]))
      (is (over? (after 60) 72 :week [(w "2026-11-24" "HIKE" 66)]))
      (is (over? (after 60) 72 :week [(w "2026-11-26" "EASY" 66)]) "a later one doesn't"))))

(def ride-week ; 6 h of riding with one tempo ride, an easy run, strength, rest day Mon, long ride Sun
  [(w "2026-11-24" "RIDE" 60) (w "2026-11-24" "GYM_UPPER" 45 "PM")
   (w "2026-11-25" "RIDE_TEMPO" 75)
   (w "2026-11-26" "EASY" 40)
   (w "2026-11-27" "RIDE" 45)
   (w "2026-11-29" "RIDE_LONG" 180)])

(def ride-opts {:sport :cycling :phase "Base" :full-week? true :prev {:ride_min 330 :peak_min 330}
                :runs [{:date "2026-11-15" :min 40}] :rides [{:date "2026-11-15" :min 165}]})

(defn- check-rides [ws & [opts*]] (rules/check-week "2026-11-23" ws (merge ride-opts opts*)))

(deftest cycling-week-test
  (is (= [] (check-rides ride-week)))
  (testing "riding time: +10%, the athlete's own limit, +20% back to a level held before"
    (let [over? (fn [prev & [settings]]
                  (boolean (has? (check-rides ride-week {:prev prev :settings settings}) "Riding time 360 min")))]
      (is (not (over? {:ride_min 328 :peak_min 328})))
      (is (over? {:ride_min 327 :peak_min 327}))
      (is (not (over? {:ride_min 327 :peak_min 327} {:run_increase_pct 15})))
      (is (not (over? {:ride_min 300 :peak_min 360})))
      (is (over? {:ride_min 299 :peak_min 360}))
      (is (over? {:ride_min 300 :peak_min 359}))
      (is (not (has? (check-rides ride-week {:prev {:run_min 10 :ride_min 330}}) "time")) "running time isn't checked")
      (is (= ["Riding time 360 min is more than +10% over last week's 327 min (Cycling: Progression)."]
             (check-rides ride-week {:prev {:ride_min 327}})))))
  (testing "the long ride: half of the endurance time up to 4 h, 35% once that is more"
    (let [over? (fn [others long-min]
                  (boolean (has? (check-rides [(w "2026-11-24" "HIKE" others) (w "2026-11-29" "RIDE_LONG" long-min)]
                                              {:rides []})
                                 "Cycling: Replaces in GENERAL")))]
      (is (not (over? 180 180)) "50%")
      (is (over? 179 181))
      (is (not (over? 300 240)) "4 h")
      (is (over? 300 241))
      (is (not (over? 520 280)) "35% of 800 min")
      (is (over? 519 281))))
  (is (= ["Long ride 181 min is over the limit of 180 min: half of the week's 360 min endurance time but at most 4 h, or 35% if that is more (Cycling: Replaces in GENERAL)."]
         (rules/check-week "2026-11-23" [(w "2026-11-24" "HIKE" 179) (w "2026-11-29" "RIDE_LONG" 181)]
                           {:sport :cycling})))
  (testing "the athlete's own cap"
    (is (empty? (check-rides ride-week {:settings {:long_run_max_min 180}})))
    (is (= ["Long ride 180 min is over your own cap of 170 min (Cycling: Replaces in GENERAL)."]
           (check-rides ride-week {:settings {:long_run_max_min 170}}))))
  (testing "a recovery ride alone is a rest day, an easy one isn't"
    (is (= [] (check-rides (conj ride-week (w "2026-11-23" "RIDE_REC" 30) (w "2026-11-28" "RIDE_REC" 25)) {:prev nil})))
    (is (= ["No rest day (Load & recovery: at least one a week; a recovery ride or run alone counts)."]
           (check-rides (conj ride-week (w "2026-11-23" "RIDE" 30) (w "2026-11-28" "RIDE" 25)) {:prev nil}))))
  (testing "hard and key rides: consecutive days, a hard ride before the threshold test, how many, ADS, Transition, gym"
    (let [with (fn [& ws] (into ride-week ws))]
      (is (has? (check-rides (with (w "2026-11-28" "RIDE_VO2" 60))) "consecutive"))
      (is (has? (check-rides (with (w "2026-11-26" "RIDE_FTP_TEST" 60 "PM"))) "consecutive"))
      (is (has? (check-rides (with (w "2026-11-26" "RIDE_AET_TEST" 80 "PM"))) "consecutive"))
      (is (has? (check-rides (with (w "2026-11-27" "RIDE_THR" 60 "PM"))) "2 hard sessions; the limit is 1"))
      (is (has? (check-rides ride-week {:settings {:aet_tested 1 :lt_hr 170 :easy_hr_max 140}}) "ADS"))
      (is (has? (check-rides ride-week {:phase "Transition"}) "Transition"))
      (is (has? (check-rides (with (w "2026-11-28" "GYM_LOWER" 50))) "less than 48 h before RIDE_LONG")))))

(deftest ride-length-test
  (let [day   #(season/add-days "2026-11-25" %)
        over? (fn [rides mins & {:keys [session week race sport] :or {session "RIDE" sport :cycling}}]
                (boolean (has? (rules/check-week "2026-11-23" (conj (vec week) (w "2026-11-25" session mins))
                                                 {:sport sport :rides rides :race-date race})
                               "The ride on 2026-11-25")))
        after (fn [longest] [{:date (day -10) :min longest} {:date (day -5) :min 20}])]
    (testing "20 min longer than the longest before, whatever its length"
      (doseq [longest [40 200]]
        (is (not (over? (after longest) (+ longest 20))))
        (is (over? (after longest) (+ longest 21)))))
    (is (has? (rules/check-week "2026-11-23" [(w "2026-11-25" "RIDE" 121)] {:sport :cycling :rides (after 100)})
              "The ride on 2026-11-25 is 121 min, over the limit of 120 min: the longest ride of the 30 days before is 100 min (Cycling: Replaces in GENERAL)."))
    (testing "the 30 days before the ride"
      (is (not (over? [{:date (day -30) :min 100} {:date (day -5) :min 60}] 120)))
      (is (over? [{:date (day -31) :min 100} {:date (day -5) :min 60}] 120)))
    (testing "race day is exempt, a test isn't, and without a ride before there is no check"
      (is (not (over? (after 100) 300 :session "RIDE_LONG_RP" :race "2026-11-25")))
      (is (over? (after 60) 90 :session "RIDE_FTP_TEST"))
      (is (not (over? [] 300))))
    (testing "the week's own rides count, a run doesn't"
      (is (not (over? (after 60) 95 :week [(w "2026-11-24" "RIDE" 80)])))
      (is (over? (after 60) 95 :week [(w "2026-11-24" "EASY" 80)])))
    (testing "a runner's rides aren't checked"
      (is (not (over? (after 60) 300 :sport :running)))
      (is (= [] (rules/check-week "2026-11-23" [(w "2026-11-25" "RIDE" 300)]
                                  {:prev {:run_min 60 :ride_min 60} :rides (after 60)}))))
    (testing "a cyclist's runs are checked as a runner's"
      (is (has? (rules/check-week "2026-11-23" [(w "2026-11-25" "EASY" 67)] {:sport :cycling :runs (after 60)})
                "The run on 2026-11-25 is 67 min, over the limit of 66 min")))))

(deftest readiness-test
  (let [good {:hrv_avg 55 :hrv_status "BALANCED" :rhr 52 :sleep_s 27000 :sleep_score 80
              :readiness 70 :body_battery_high 80}
        plan [{:id 1 :session_id "THR" :slot "AM" :date "2027-01-05"}
              {:id 2 :session_id "GYM_LOWER" :slot "PM" :date "2027-01-05"}]
        th   {:hrv_low 46 :rhr_high 57}]
    (is (= {:signals [] :level :ok :changes []} (readiness/check [good good] plan th)))
    (testing "low HRV: key session becomes EASY"
      (let [r (readiness/check [good (assoc good :hrv_avg 40)] plan th)]
        (is (= :adjust (:level r)))
        (is (= [{:workout_id 1 :from "THR" :to "EASY"}] (:changes r)))))
    (testing "low HRV: the long run becomes EASY too"
      (is (= [{:workout_id 4 :from "LONG" :to "EASY"}]
             (:changes (readiness/check [good (assoc good :hrv_avg 40)] [{:id 4 :session_id "LONG" :slot "AM"}] th)))))
    (testing "low HRV and high RHR: rest"
      (is (= [{:workout_id 1 :from "THR" :to "REST"}]
             (:changes (readiness/check [good (assoc good :hrv_avg 40 :rhr 58)] plan th)))))
    (testing "short sleep moves the morning run to the evening"
      (is (= [{:workout_id 3 :from "EASY" :slot "PM"}]
             (:changes (readiness/check [good (assoc good :sleep_s 18000)]
                                        [{:id 3 :session_id "EASY" :slot "AM"}] th)))))
    (testing "low HRV turns an easy run into recovery"
      (is (= [{:workout_id 3 :from "HILL_SPRINT" :to "REC"}]
             (:changes (readiness/check [good (assoc good :hrv_avg 44)]
                                        [{:id 3 :session_id "HILL_SPRINT" :slot "PM"}] th)))))
    (testing "without the athlete's thresholds, HRV and RHR aren't checked"
      (is (= :ok (:level (readiness/check [good (assoc good :hrv_avg 40 :rhr 58)] plan {})))))))

(deftest readiness-rides-test
  (let [good    {:hrv_avg 55 :hrv_status "BALANCED" :rhr 52 :sleep_s 27000 :sleep_score 80 :readiness 70
                 :body_battery_high 80}
        th      {:hrv_low 46 :rhr_high 57}
        changes (fn [sport today & ids]
                  (map (juxt :from :to :slot)
                       (:changes (readiness/check [good (merge good today)]
                                                  (map-indexed (fn [i id] {:id i :session_id id :slot "AM"}) ids)
                                                  th nil sport))))]
    (testing "a cyclist, low HRV: a key ride becomes an easy one, an easy one recovery"
      (is (= [["RIDE_THR" "RIDE" nil] ["RIDE_LONG" "RIDE" nil] ["RIDE_AET_TEST" "RIDE" nil] ["RIDE" "RIDE_REC" nil]]
             (changes :cycling {:hrv_avg 40} "RIDE_THR" "RIDE_LONG" "RIDE_AET_TEST" "RIDE" "RIDE_REC" "HIKE"))))
    (testing "high resting HR alone: only the key ride changes"
      (is (= [["RIDE_VO2" "RIDE" nil]] (changes :cycling {:rhr 58} "RIDE_VO2" "RIDE"))))
    (testing "both bad: rest"
      (is (= [["RIDE_THR" "REST" nil] ["RIDE" "REST" nil]]
             (changes :cycling {:hrv_avg 40 :rhr 58} "RIDE_THR" "RIDE"))))
    (testing "bad sleep moves the morning ride, and the text isn't about runs"
      (is (= [["RIDE" nil "PM"]] (changes :cycling {:sleep_s 18000} "RIDE")))
      (is (= ["Short or poor sleep: move morning sessions to the evening, or rest"]
             (:signals (readiness/check [good (assoc good :sleep_s 18000)] [] th nil :cycling)))))
    (testing "a cyclist's runs as a runner's"
      (is (= [["EASY" "REC" nil]] (changes :cycling {:hrv_avg 40} "EASY"))))
    (testing "a runner's ride is left alone"
      (doseq [bad [{:hrv_avg 40} {:hrv_avg 40 :rhr 58} {:sleep_s 18000}]]
        (is (= [] (changes :running bad "RIDE")) (pr-str bad))))))

(deftest cost-test
  (require 'coach.costs)
  (let [cost #((resolve 'coach.costs/line-cost) "claude-opus-5-5" %)]
    (testing "1M of each at Opus 5.5 list prices"
      (is (< (Math/abs (- 29.2 (cost {:input_tokens 1e6 :output_tokens 1e6 :cache_read 1e6 :cache_write_5m 1e6})))
             1e-9)))
    (testing "a typical proposal: 3k input, 8k cache write, 9k output"
      (is (< (Math/abs (- 0.232 (cost {:input_tokens 3000 :output_tokens 9000 :cache_read 0 :cache_write_5m 8000})))
             1e-9)))
    (is (zero? (cost {})))))

(deftest deviation-test
  (is (nil? (plan/deviation {:session_id "EASY" :duration_min 60} {:duration_s 3600})))
  (is (= :long (plan/deviation {:session_id "EASY" :duration_min 60} {:duration_s 4500})))
  (is (= :short (plan/deviation {:session_id "EASY" :duration_min 60} {:moving_s 2700})))
  (is (= :hard (plan/deviation {:session_id "EASY" :duration_min 60} {:duration_s 3600 :intensity 0.9})))
  (is (= :easy (plan/deviation {:session_id "THR" :duration_min 60} {:duration_s 3600 :intensity 0.6})))
  (is (nil? (plan/deviation {:session_id "EASY" :duration_min 0} {:duration_s 3600}))))
