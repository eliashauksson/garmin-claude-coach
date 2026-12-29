(ns coach.main-sport
  "Pure. The sports an athlete's plan can be made for, and everything that differs between them: the sessions Claude may
  plan, the words of its instructions, the field names in requests and answers, the limits and the texts of the checks
  (coach.plan-rules, coach.adapt, coach.readiness). Which one is an athlete's: `coach.athlete/sport`.
  Another sport is one more entry in `sports`, and its own part in each of these: `plan-rules/sessions` and
  `length-checks`, `sport/fulfils?` (which activities tick its sessions off), `analysis/training-secs` (which time
  counts), `planner/week-summary`, `readiness/easier` and its `easy-session`,
  `device-workout` (the sport a session is sent as, or that it can't be sent), the wording in
  `athlete-chat/system-intro`, `interview/main-sports` and `first-question/answers`, and on the pages the session names,
  `ui/planned-family`, the sport on the Athlete page and the proposal's pills.
  A sport made of several (:parts, as triathlon) takes the sessions, texts, limits and settings of its parts
  (`parts`, `kinds`, `part-settings`, `part-texts`); no code asks for one of them by name."
  (:require [clojure.set :as set]
            [clojure.string :as str]
            [coach.i18n :refer [tk]]))

(defn- lthr-and-aet
  "The planner's instructions on the threshold HR and the aerobic threshold test, for a sport that has both: its two
  tests, with their articles, what becomes of the LT test's result and when an estimate needs no test."
  [{:keys [lt-test an-lt-test lt-result lt-known an-aet-test]}]
  (str "`lthr` is the lactate threshold HR the zones and scores use; its `source` is `garmin` or
`estimate` (Garmin has none, so it is guessed from the athlete's hardest efforts). While it is an
estimate, put one " lt-test " into this week or the next (after an easy or rest day, only when
readiness is fine and the hard rules allow intensity) and say in its `reason` that the LTHR is only
an estimate and " lt-result ". Skip it when " an-lt-test " is already planned or proposed in
the previous or target week" lt-known ".
When you plan " an-aet-test ", say in its `reason` that its result belongs in athlete.md: until it is there, the
AeT counts as untested. Skip it when one is already planned, proposed or done in the previous or target week."))

(defn- step-targets
  "How Claude writes the targets of a session's steps; `hard` says which target the hard work of the sport gets."
  [hard]
  (str "Choose each step's target
  by what matters in it: `hr` when the point is staying in a zone (easy and long running,
  warm-ups, recoveries), " hard ", `open` when no number applies
  (strides, hill sprints by feel, gym, hikes). Use the athlete's zones and thresholds.
  `from`/`to` hold the range: bpm or watts as numbers in a string (\"135\"), pace as min/km
  \"m:ss\" (\"4:20\"); one value to hold goes in both; both \"\" for open."))

(def ^:private swim-sets
  "How Claude writes a swim's steps, for a sport with :sets?."
  "Swims are written in sets, the way they are swum: every
  swum step has its `distance_m` (the metres of one repeat, a multiple of the pool length, at least 25) and in
  `duration_s` the time these metres take at the step's pace, the middle of its range. A rest at the wall is a step of
  kind recovery with `distance_m` 0, its seconds in `duration_s` and target open. `distance_m` is 0 in everything that
  isn't swum. ")

(def ^:private swim-distance
  "What the distance and the intensity of a swim are, in Claude's instructions."
  "`distance_km` of a swim is its total distance, the sum of its steps. In the data `pace_100m` is a swim's pace while
moving, without the rests. A swim's `intensity` is the zone with its pace or RPE, never a heart rate.")

(def ^:private swim-note
  "What the coach's note on an activity (`debrief/system-intro`) is told where swims have a pace."
  "- A swim's `minutes` are its whole time with the rests at the wall; its pace is `pace_100m`, without them.
  Never judge a swim by heart rate: watches read it too low in the water.
")

;; ---------------------------------------------------------------------------
;; Triathlon and duathlon: the same words, with or without the swim

(defn- combined-longest [swim?]
  (str (if swim? "`longest_swim_last_30_days_min`, `longest_ride_last_30_days_min`" "`longest_ride_last_30_days_min`")
       " and `longest_run_last_30_days_min`, when present, are the longest " (if swim? "swim, ride" "ride") " and run,
recorded or already planned, of the 30 days before the target week's last day. No "
       (when swim? "swim may be more than 15 min longer, no ")
       "ride " (when-not swim? "may be ") "more than 20 min longer, no run
more than 10% longer (at least 5, at most 30 min). A longer session within the week raises its own for the later
days."))

(defn- combined-tests [swim?]
  (str "`lthr` is a running threshold: never use it for a ride" (when swim? " or a swim") ". Each sport has tests of
its own, whose results belong in athlete.md: " (when swim? "`SWIM_CSS_TEST` for the swim, ")
       "`RIDE_AET_TEST` and `RIDE_FTP_TEST` for the bike,
`AET_TEST` and `LT_TEST` for the run. When athlete.md lacks a result of the athlete's own test, plan that test, at most
one test a week, not in a recovery week or with poor readiness. The day before and the day after a test are easy or
rest: no long or hard session on either. The order: "
       (if swim?
         "first the CSS test, then the AeT test on the bike, then"
         "first the AeT test on the bike, then")
       " that of the run once
the longest run allows its 75 min, then FTP and LT. Skip one that is planned, proposed or done in the previous or target
week. Say in its `reason` that its result belongs in athlete.md. A sport without its AeT "
       (when swim? "(swim: CSS) ") "test has one hard
session a week at most, its hard test included; all sports together two."
       (when swim? "
`last_css_test`, when present, is the day the athlete last did the CSS test: when athlete.md lacks its result, ask for
it in `warnings` instead of planning the test again. Until the CSS is tested a swim has no paces: steer by RPE.")))

(defn- combined-volume [swim?]
  (str "`targets.total_min` is the week's
time in " (if swim? "all three sports" "both sports") " in minutes, " (when swim? "`swim_min`, ")
       "`ride_min` and `run_min` that of each"
       (when swim? " (a swim with its rests at the wall, as the watch records it)") ":
the sums of your sessions' `duration_min`, gym not counted. Before you answer, compare each with last week's in
`last_6_weeks`, the run first. A last week that isn't over counts with its sessions still to come
(`planned_previous_and_target_weeks`, `proposed_previous_week`); if none were ever planned for it, compare with the
fuller of the two weeks before it instead, and after a recovery week with the last normal week. The total and the run
grow by 10% at most, " (if swim? "the swim and the ride" "the ride") " by 10% or 20 min, whichever is more,
as long as the total holds.
A brick is two sessions on the same day in the same slot, unlike any other two sessions of a day: the ride, then
`BRICK` (easy) or `BRICK_RP` (race effort) for the run straight off the bike. Each has its own time and
blocks, and its minutes count in its own sport; together they are one session, hard if one of them is. Bricks belong to
the specific period, one a week; none in base.
Never plan a `BRICK` or `BRICK_RP` without a ride in the same slot. The `goal` of both sessions, the ride's too, also
says to record the ride and the run as two activities, not in the watch's multisport mode.
Never plan a session on the day of the race (`race_date`): the race is that day's training."
       (when swim? (str "
" swim-distance))))

(defn- combined-sections [swim?]
  (str "\nThe athlete trains for "
       (if swim?
         "triathlon: TRIATHLON / DUATHLON and its subsection for the race (SHORT or LONG) apply, with SWIMMING,
CYCLING and RUNNING for each sport"
         "duathlon: TRIATHLON / DUATHLON with DUATHLON and SHORT or LONG apply, with CYCLING and RUNNING for
each sport")
       ". Where they differ, TRIATHLON / DUATHLON wins.
Never copy heart rate zones from one sport to another."
       (when swim? " Wrist heart rate reads low in the water: never judge a swim by it.
For open water name no place and no water temperature; put the safety rules of OPEN WATER into the session's text.")))

(defn- combined-targets [swim?]
  (str (when swim? swim-sets)
       "Choose each step's target by what matters in it: "
       (when swim? "`swim_pace` for swims once the CSS is tested,
  `open` with the RPE in the `note` before that, and always for sprints and drills; ")
       "`power` for tempo, threshold,
  intervals and race pace on the bike with a power meter (without one `hr`), `pace` for a run at a specific speed, `hr`
  for easy and long rides and runs, `open` for gym. `from`/`to` hold the range: "
       (when swim? "`swim_pace` as min per 100 m
  \"m:ss\" (\"1:45\"), ")
       "`pace` as min/km \"m:ss\" (\"4:20\"), bpm or watts as numbers in a string (\"135\"); one value to hold goes
  in both; both \"\" for open."))

(def ^:private combined-sessions
  #{"REC" "EASY" "EASY_ST" "HILL_SPRINT" "LONG" "RACE_PACE" "TEMPO" "THR" "VO2" "AET_TEST" "LT_TEST" "BRICK" "BRICK_RP"
    "RIDE_REC" "RIDE" "RIDE_LONG" "RIDE_LONG_RP" "RIDE_TEMPO" "RIDE_THR" "RIDE_VO2" "RIDE_AET_TEST" "RIDE_FTP_TEST"
    "GYM_LOWER" "GYM_UPPER" "GYM_MAINT"})

(def ^:private combined-texts
  "For the whole week; what is about one sport is in `combined-part-texts`, or that sport's own."
  {:volume     (tk "Your {0} min of training are more than {1}% above last week's {2} min (Triathlon / Duathlon: Replaces in GENERAL).")
   :volume-build (tk "Your {0} min of training are more than {1}% above the {2} min of the last week before recovery (Triathlon / Duathlon: Replaces in GENERAL).")
   :volume-full (tk "Your {0} min of training are more than {1}% above {2} min, the higher of your last two full weeks (Triathlon / Duathlon: Replaces in GENERAL).")
   :rest-day   (tk "You have no rest day. Keep at least one day a week free of training. Even an easy swim, ride or run counts as training (Triathlon / Duathlon: Counting).")
   :bad-sleep  (tk "Short or poor sleep: move morning sessions to the evening, or rest")
   :missed     (tk "You missed {0} of your {1} planned training minutes this week (over 30%). Don't increase your training time next week.")})

(def ^:private combined-part-texts
  "Where a part's limits aren't those of the same sport alone, or its own text doesn't name the sport."
  {:swimming
   {:volume     (tk "Your {0} min of swimming are more than {1}% and more than 20 min above last week's {2} min (Triathlon / Duathlon: Replaces in GENERAL).")
    :volume-build (tk "Your {0} min of swimming are more than {1}% and more than 20 min above the {2} min of the last week before recovery (Triathlon / Duathlon: Replaces in GENERAL).")
    :volume-full (tk "Your {0} min of swimming are more than {1}% and more than 20 min above {2} min of swimming in the week with more total training time across all sports out of your last two full weeks (Triathlon / Duathlon: Replaces in GENERAL).")
    :share      (tk "This {0} min swim accounts for more than 35% of your {1} min across all three sports this week (Triathlon / Duathlon: Replaces in GENERAL).")
    :untested   (tk "You have {0} hard swims. Keep to {1} a week until you test your critical swim speed (CSS) over 400 m and 200 m (Triathlon / Duathlon: Replaces in GENERAL).")}
   :cycling
   {:volume     (tk "Your {0} min of riding are more than {1}% and more than 20 min above last week's {2} min (Triathlon / Duathlon: Replaces in GENERAL).")
    :volume-build (tk "Your {0} min of riding are more than {1}% and more than 20 min above the {2} min of the last week before recovery (Triathlon / Duathlon: Replaces in GENERAL).")
    :volume-full (tk "Your {0} min of riding are more than {1}% and more than 20 min above {2} min of riding in the week with more total training time across all sports out of your last two full weeks (Triathlon / Duathlon: Replaces in GENERAL).")
    :share      (tk "This {0} min ride accounts for more than 35% of your {1} min across all race disciplines this week (Triathlon / Duathlon: Replaces in GENERAL).")
    :untested   (tk "You have {0} hard rides. Keep to {1} a week until you test your aerobic threshold (AeT) on the bike (Triathlon / Duathlon: Replaces in GENERAL).")
    :ads        (tk "On the bike, the gap between your aerobic and lactate thresholds is {0}% (ADS). Build your aerobic base first. Skip rides in Z3–Z5 (Triathlon / Duathlon: Replaces in GENERAL).")
    :gap        (tk "You have {0} hard rides. Keep to {1} a week: on the bike, the gap between your aerobic and lactate thresholds is {2}% (Triathlon / Duathlon: Replaces in GENERAL).")}
   :running
   {:volume-full (tk "Your {0} min of running are more than {1}% above {2} min of running in the week with more total training time across all sports out of your last two full weeks (Triathlon / Duathlon: Replaces in GENERAL).")
    :share      (tk "This {0} min run accounts for more than 35% of your {1} min across all race disciplines this week (Triathlon / Duathlon: Replaces in GENERAL).")
    :run-limit  (tk "This {0} min run exceeds this week's limit of {1} min. Your race distance sets a limit of {2} min. With three or more runs in a full week, lower it to half of your {3} min of running if that's less. If 30% of your running time is higher than the resulting limit, use 30% instead (Triathlon / Duathlon: Replaces in GENERAL).")
    :untested   (tk "You have {0} hard runs. Keep to {1} a week until you test your aerobic threshold (AeT) while running (Triathlon / Duathlon: Replaces in GENERAL).")
    :ads        (tk "In running, the gap between your aerobic and lactate thresholds is {0}% (ADS). Build your aerobic base first. Skip runs in Z3–Z5. Keep hard efforts to strides, hill sprints and strength work (Triathlon / Duathlon: Replaces in GENERAL).")
    :gap        (tk "You have {0} hard runs. Keep to {1} a week: in running, the gap between your aerobic and lactate thresholds is {2}% (Triathlon / Duathlon: Replaces in GENERAL).")}})

(defn- combined
  "The entry of a sport of several in `sports`: triathlon, or without the swim duathlon."
  [swim?]
  (cond->
   {:parts        [:cycling :running]
    :volume-kinds #{:ride :run}
    :sessions     combined-sessions
    :sections     #{"## TRIATHLON / DUATHLON" "## CYCLING"}
    :total        "total_min"
    :longest      "longest_session"
    :prompt
    {"coach"          (if swim? "triathlon coach" "duathlon coach")
     "longest-before" (combined-longest swim?)
     "tests"          (combined-tests swim?)
     "volume"         (combined-volume swim?)
     "sections"       (combined-sections swim?)
     "strides"        "strides and hill sprints go with an easy run; "
     "unlisted"       "sessions not listed are never planned"
     "tss"            (str "TSS from power for rides with a\n  power meter, hrTSS for other rides, "
                           (when swim? "swims ") "and runs, plus gym")
     "by-period"      "Triathlon / Duathlon › By period"
     "targets"        (combined-targets swim?)
     "structure"      (if swim?
                        "400 m easy, 8×100 m at 1:45 with 15 s rest, 200 m easy"
                        "15' warm-up, 3×10' Z3 with 4' easy, 10' cool-down")
     "focus"          "Long ride 3 h, race-effort brick"
     "swim-note"      (if swim? swim-note "")}
    :texts        combined-texts
    :part-texts   combined-part-texts
    :part-settings {:cycling  {:ride_easy_hr_max :easy_hr_max :ride_steady_hr :steady_hr :ride_lt_hr :lt_hr
                               :ride_aet_tested :aet_tested}
                    :swimming {:css_tested :aet_tested}}}
    swim? (-> (update :parts #(into [:swimming] %))
              (update :volume-kinds conj :swim)
              (update :sessions into ["SWIM_REC" "SWIM_EASY" "SWIM_LONG" "SWIM_THR" "SWIM_VO2" "SWIM_CSS_TEST"])
              (update :sections conj "## SWIMMING")
              (assoc :sets? true :target-types ["swim_pace" "hr" "pace" "power" "open"]))))

(def sports
  "Main sport -> what is special about it:
  :kind          the kind of its sessions (`plan-rules/sessions`)
  :volume-kinds  the kinds whose time counts as the week's time in the main sport
  :steady-kind   the kind whose HR drift and efficiency are watched (`coach.adapt`): one with a pace or power
  :climbing?     climbing metres are planned, sent to Claude and checked
  :sessions      the session IDs Claude is offered and may answer with
  :sections      its sections of training-principles.md, which only athletes of a sport that has them are sent (RUNNING
                 goes to everyone)
  :sets?         sessions are written in sets of metres: a step has its distance
  :target-types  what the steps of a session can aim at, where that isn't `workout/target-types`
  :no-ads?       the gap between aerobic and lactate threshold (ADS) never rules out hard sessions
  :strict-growth? the week's time may not grow faster (+20%) up to a level held in the recent weeks
  :long-limit    minutes of the week's endurance time, number of sessions of :volume-kinds in it -> the longest a long
                 session may be; without it a session has no share of the week
  :cap-every?    :long-limit and the athlete's own cap hold for every session of :kind, not only the long ones
  :long-from-min an unplanned session from this many minutes on is a long one (d)
  :total, :longest           the fields of Claude's `targets`; :total is also the time in `planner/week-summary`
  :longest-before            the planner's field for the longest session of the last 30 days
  :prompt        the words for the {placeholders} of Claude's instructions (`fill`)
  :texts         what the athlete reads (English, the dictionary keys)
  A sport of several has :parts, the main sports it is made of, instead of :kind, :steady-kind, :long-from-min and
  :longest-before, which are each part's own; its :texts are only those about the whole week. :part-texts is what the
  athlete reads about one part where that differs from the part's own :texts (`part-texts`), :part-settings the names
  of a part's own settings (`part-settings`)."
  {:running
   {:kind :run
    :volume-kinds #{:run}
    :steady-kind :run
    :sessions #{"REC" "EASY" "EASY_ST" "HILL_SPRINT" "DOWNHILL" "LONG" "B2B" "LONG_RP" "RACE_PACE" "TEMPO" "THR" "VO2"
                "HILL_REP" "RACE_SIM" "AET_TEST" "LT_TEST" "HIKE" "RIDE" "GYM_LOWER" "GYM_UPPER" "GYM_MAINT"}
    ;; with one or two runs a week half of it can't be kept
    :long-limit (fn [endurance runs]
                  (max (if (< runs 3) 90 (min 180 (* 1/2 endurance))) (* 35/100 endurance)))
    :long-from-min 75
    :total "run_min"
    :longest "longest_run"
    :longest-before :longest_run_last_30_days_min
    :prompt
    {"coach" "running coach"
     "longest-before"
     "`longest_run_last_30_days_min`, when present, is the longest run, recorded or already planned, of the
30 days before the target week's last day: the base for the limit on every single run, easy ones too
(RUNNING: Progression). A longer run within the week raises it for the runs on later days."
     "tests" (lthr-and-aet {:lt-test "`LT_TEST`" :an-lt-test "an `LT_TEST`" :lt-result "the test replaces it"
                            :an-aet-test "an `AET_TEST`"})
     "volume"
     "`targets.run_min` is the week's
total running time in minutes. Hikes and rides count as endurance time, not running volume
(Cross-training)."
     "sections" ""
     "strides" "strides and hill sprints go with an easy run; "
     "unlisted" "sessions not listed - e.g. a
ski tour - are never planned"
     "tss" "hrTSS for runs and marches, plus gym"
     "by-period" "Running › By period"
     "targets" (step-targets "`pace` when it is about a specific speed (race pace, tempo,
  threshold, intervals), `power` for rides with a power meter")
     "structure" "15' warm-up, 3×10' T with 2' jog, 10' cool-down"
     "focus" "Long run 18 km, hill repeats"
     "swim-note" ""}
    :texts
    {:volume     (tk "Running time {0} min is more than +{1}% over last week's {2} min (Running: Progression).")
     :volume-build (tk "Running time {0} min is more than +{1}% over the {2} min of the last week before recovery (Running: Progression).")
     :volume-full (tk "Running time {0} min is more than +{1}% over {2} min, the higher of your last two full weeks (Running: Progression).")
     :cap        (tk "Long run {0} min is over the {1} min cap (Running: Progression).")
     :share      (tk "Long run {0} min is over the limit of {2} min: half of the week's {1} min endurance time but at most 3 h, 90 min with one or two runs a week, or 35% if that is more (Running: ROAD).")
     :untested   (tk "{0} hard sessions; the limit is {1} a week until the aerobic threshold (AeT) is tested (ADS).")
     :rest-day   (tk "No rest day (Load & recovery: at least one a week; a recovery run alone counts).")
     :bad-sleep  (tk "Short or poor sleep: move morning runs to the evening, or rest")
     :too-hard-1 (tk "1 easy run this week averaged above {0} bpm (that's steady, not easy)")
     :too-hard   (tk "{0} easy runs this week averaged above {1} bpm (that's steady, not easy)")
     :drift      (tk "Long run on {0} drifted {1}% in the second half: don't lengthen the next long run")
     :high-rpe   (tk "RPE {0} on an easy/long run ({1}): fatigue signal")
     :missed     (tk "{0} of {1} planned running minutes missed this week (> 30%): don't raise volume next week")
     :fitter     (tk "Efficiency on easy runs is up {0}% vs the 3 weeks before: paces may need recalibrating")}}

   :cycling
   {:kind :ride
    :volume-kinds #{:ride}
    :steady-kind :ride
    :sessions #{"RIDE_REC" "RIDE" "RIDE_LONG" "RIDE_LONG_RP" "RIDE_TEMPO" "RIDE_THR" "RIDE_VO2" "RIDE_AET_TEST"
                "RIDE_FTP_TEST" "REC" "EASY" "HIKE" "GYM_LOWER" "GYM_UPPER" "GYM_MAINT"}
    :sections #{"## CYCLING"}
    :long-limit (fn [endurance _] (max (min (* 1/2 endurance) 240) (* 35/100 endurance)))
    :long-from-min 150
    :total "ride_min"
    :longest "longest_ride"
    :longest-before :longest_ride_last_30_days_min
    :prompt
    {"coach" "cycling coach"
     "longest-before"
     "`longest_ride_last_30_days_min`, when present, is the longest ride, recorded or already planned, of the
30 days before the target week's last day: no ride may be more than 20 minutes longer
(CYCLING: Replaces in GENERAL). A longer ride within the week raises it for the rides on later days."
     ;; Garmin finds a threshold HR only in runs: the estimate would stay, and the test be planned again and again
     "tests" (lthr-and-aet {:lt-test "`RIDE_FTP_TEST`" :an-lt-test "a `RIDE_FTP_TEST`"
                            :lt-result "the test's result belongs in athlete.md"
                            :lt-known ", or when athlete.md gives an LTHR tested on the bike: that one counts then"
                            :an-aet-test "a `RIDE_AET_TEST`"})
     "volume"
     "`targets.ride_min` is the week's
total riding time in minutes. Runs and hikes count as endurance time, not riding volume
(Cross-training)."
     "sections" "
The athlete trains for cycling: CYCLING and its matching subsection apply, RUNNING only to a run."
     "strides" ""
     "unlisted" "sessions not listed - e.g. a
ski tour - are never planned"
     "tss" "TSS from power for rides with a
  power meter, hrTSS for other rides, runs and marches, plus gym"
     "by-period" "Cycling › By period"
     "targets" (step-targets "`power` for tempo, threshold, intervals and race pace
  with a power meter (without one `hr`, and `open` with the effort in the `note` for intervals under 3 min),
  `pace` only for a run at a specific speed")
     "structure" "15' warm-up, 3×10' Z3 with 4' easy, 10' cool-down"
     "focus" "Long ride 3 h, threshold intervals"
     "swim-note" ""}
    :texts
    {:volume     (tk "Riding time {0} min is more than +{1}% over last week's {2} min (Cycling: Progression).")
     :volume-build (tk "Riding time {0} min is more than +{1}% over the {2} min of the last week before recovery (Cycling: Progression).")
     :volume-full (tk "Riding time {0} min is more than +{1}% over {2} min, the higher of your last two full weeks (Cycling: Progression).")
     :cap        (tk "Long ride {0} min is over your own cap of {1} min (Cycling: Replaces in GENERAL).")
     :share      (tk "Long ride {0} min is over the limit of {2} min: half of the week's {1} min endurance time but at most 4 h, or 35% if that is more (Cycling: Replaces in GENERAL).")
     :untested   (tk "{0} hard sessions; the limit is {1} a week until the aerobic threshold (AeT) is tested (ADS).")
     :rest-day   (tk "No rest day (Load & recovery: at least one a week; a recovery ride or run alone counts).")
     :bad-sleep  (tk "Short or poor sleep: move morning sessions to the evening, or rest")
     :too-hard-1 (tk "1 easy ride this week averaged above {0} bpm (that's steady, not easy)")
     :too-hard   (tk "{0} easy rides this week averaged above {1} bpm (that's steady, not easy)")
     :drift      (tk "Long ride on {0} drifted {1}% in the second half: don't lengthen the next long ride")
     :high-rpe   (tk "RPE {0} on an easy/long ride ({1}): fatigue signal")
     :missed     (tk "{0} of {1} planned riding minutes missed this week (> 30%): don't raise volume next week")
     :fitter     (tk "Efficiency on easy rides is up {0}% vs the 3 weeks before: power targets may need recalibrating")}}

   ;; mountaineering, ski touring and trekking: the athlete document says which subsection applies
   :mountain
   {:kind :mountain
    :volume-kinds #{:mountain :run}
    :steady-kind :run
    :climbing? true
    :cap-every? true
    :sessions #{"MTN_REC" "MTN_EASY" "MTN_LONG" "MTN_B2B" "MTN_PACK" "MTN_DOWN" "MTN_ME" "MTN_THR" "MTN_VO2"
                "MTN_AET_TEST" "MTN_LT_TEST" "REC" "EASY" "EASY_ST" "HILL_SPRINT" "RIDE" "GYM_LOWER" "GYM_UPPER"
                "GYM_MAINT"}
    :sections #{"## MOUNTAIN SPORTS"}
    :long-from-min 180
    :total "mountain_min"
    :longest "longest_day"
    :longest-before :longest_day_last_30_days_min
    :prompt
    {"coach" "mountain sports coach"
     "longest-before"
     "`longest_day_last_30_days_min`, when present, is the longest hike, climb, ski tour or run, recorded or already
planned, of the 30 days before the target week's last day: no mountain session may be more than 30 minutes longer
(TRAIL / MOUNTAIN). `longest_run_last_30_days_min` is the same for runs alone, the base for the limit on every
single run (RUNNING: Progression). A longer session within the week raises them for the later days."
     ;; as for a cyclist: Garmin finds a threshold HR only in runs
     "tests" (lthr-and-aet {:lt-test "`MTN_LT_TEST`" :an-lt-test "an `MTN_LT_TEST`"
                            :lt-result "the test's result belongs in athlete.md"
                            :lt-known ", or when athlete.md gives a tested LTHR: that one counts then"
                            :an-aet-test "an `MTN_AET_TEST`"})
     "volume"
     "`targets.mountain_min` is the week's
total time on foot and on touring skis in minutes, runs included; `targets.ascent_m` its total climbing. Rides count
as endurance time, not as this volume (Cross-training).
`duration_min` of a hike, climb or ski tour is the whole outing with its short breaks, as the watch records it.
`ascent_m` is a session's climbing in metres, on every session (0 on the flat, for rides and gym).
`last_6_weeks` has both as recorded (`mountain_min` and `ascent_m` with the runs, `mountain_sessions` without them).
Raise only one of them per week: when `mountain_min` rises, `ascent_m` stays about level; when it doesn't, climbing may
rise by about 20% (MOUNTAIN SPORTS: Replaces in GENERAL).
Pack weight has no field: give it in kg in `intensity`, for every loaded session."
     "sections" "
The athlete trains for the mountains: MOUNTAIN SPORTS and its matching subsection apply, with TRAIL / MOUNTAIN; RUNNING
otherwise only to a run. Never name a route, a summit or snow conditions: the athlete picks the terrain, and avalanche
and weather conditions override the plan."
     "strides" "strides and hill sprints go with an easy run; "
     "unlisted" "sessions not listed are never planned"
     "tss" "hrTSS for hikes, climbs, ski tours and runs, plus gym"
     "by-period" "Mountain sports › By period"
     "targets" (step-targets "`hr` for uphill threshold intervals, `open` with the effort in
  the `note` for uphill intervals under 3 min and weighted climbing, `pace` only for a run at a specific speed,
  `power` for rides with a power meter")
     "structure" "20' warm-up, 5×6' Z4 uphill with 3' easy down, 15' cool-down"
     "focus" "Long mountain day 6 h, 1,400 m"
     "swim-note" ""}
    :texts
    {:volume     (tk "Your {0} min on foot and skis are more than {1}% above last week's {2} min (Mountain sports: Replaces in GENERAL).")
     :volume-build (tk "Your {0} min on foot and skis are more than {1}% above the {2} min of the last week before recovery (Mountain sports: Replaces in GENERAL).")
     :volume-full (tk "Your {0} min on foot and skis are more than {1}% above {2} min, the higher of your last two full weeks (Mountain sports: Replaces in GENERAL).")
     :cap        (tk "The {0} min mountain day exceeds your personal limit of {1} min (Mountain sports: Replaces in GENERAL).")
     :untested   (tk "{0} hard sessions; the limit is {1} a week until the aerobic threshold (AeT) is tested (ADS).")
     :rest-day   (tk "No rest day (Load & recovery: at least one a week; a recovery walk or run alone counts).")
     :bad-sleep  (tk "Short or poor sleep? Move morning sessions to the evening, except long mountain days, or rest")
     :too-hard-1 (tk "1 easy session this week averaged over {0} bpm (steady, not easy)")
     :too-hard   (tk "{0} easy sessions this week averaged over {1} bpm (steady, not easy)")
     ;; drift and efficiency are those of runs (:steady-kind)
     :drift      (tk "Long run on {0} drifted {1}% in the second half: don't lengthen the next long run")
     :high-rpe   (tk "RPE {0} on an easy or long session ({1}) signals fatigue")
     :missed     (tk "You missed {0} of {1} planned minutes on foot and skis this week (> 30%). Don't increase volume next week")
     :fitter     (tk "Efficiency on easy runs is up {0}% vs the 3 weeks before: paces may need recalibrating")}}

   :swimming
   {:kind :swim
    :volume-kinds #{:swim}
    :steady-kind :run
    :sets? true
    :target-types ["swim_pace" "hr" "power" "open"]
    :no-ads? true
    :strict-growth? true
    :cap-every? true
    :sessions #{"SWIM_REC" "SWIM_EASY" "SWIM_LONG" "SWIM_THR" "SWIM_VO2" "SWIM_CSS_TEST" "REC" "EASY" "RIDE" "HIKE"
                "GYM_LOWER" "GYM_UPPER" "GYM_MAINT"}
    :sections #{"## SWIMMING"}
    ;; with one or two swims a week half of it can't be kept
    :long-limit (fn [endurance swims]
                  (max (if (< swims 3) 90 (min 90 (* 1/2 endurance))) (* 35/100 endurance)))
    :long-from-min 75
    :total "swim_min"
    :longest "longest_swim"
    :longest-before :longest_swim_last_30_days_min
    :prompt
    {"coach" "swimming coach"
     "longest-before"
     "`longest_swim_last_30_days_min`, when present, is the longest swim, recorded or already planned, of the
30 days before the target week's last day: no swim may be more than 15 minutes longer, except the CSS test, which is
long because of its rest (SWIMMING: Replaces in GENERAL). A longer swim within the week raises it for the swims on
later days."
     "tests"
     "`lthr` is a running threshold: use it for runs and rides only. A swim's paces come from the critical swim
speed (CSS) in athlete.md.
CSS test: look at the previous and the target week first, in an adjustment at all of `plan_in_scope`. When a
`SWIM_CSS_TEST` is already planned, proposed or done there, plan no other. `last_css_test`, when present, is the day the
athlete last did one: when athlete.md has no CSS from that test, its result is only missing there, so plan no other and
ask for the result in `warnings`. Otherwise, when athlete.md gives no CSS from the athlete's own test, or that test is
more than 8 weeks old, put one `SWIM_CSS_TEST` into the target week, after an easy or rest day, and say in its `reason`
that its result belongs in athlete.md. It is a hard session, before the first test the only one of the week. Leave it
for the week after only when the target week is a recovery week or readiness is poor, and then say so in `warnings`.
Until the CSS is tested the zones have no paces: steer by RPE."
     "volume"
     (str "`targets.swim_min` is the week's
total time in the water in minutes, rests at the wall included, as the watch records it; `duration_min` of a swim too.
Runs, rides and hikes count as endurance time, not swimming volume (Cross-training).
" swim-distance)
     "sections" "
The athlete trains for swimming: SWIMMING and its matching subsection apply, RUNNING only to a run. The CSS test takes
the place of the AeT test, and ADS doesn't apply to swims. Wrist heart rate reads low in the water: never judge a swim
by it. For open water name no place and no water temperature; put the safety rules of OPEN WATER into the session's
text."
     "strides" ""
     "unlisted" "sessions not listed are never planned"
     "tss" "hrTSS for swims, runs and rides, plus gym"
     "by-period" "Swimming › By period"
     "targets"
     (str
      swim-sets
      "Choose each step's target by what matters in it: `swim_pace` for swims once the CSS is tested; `open`
  with the RPE in the `note` before that, and always for sprints and drills; `hr` for runs and rides, `power` for rides
  with a power meter, `open` for gym and hikes. `from`/`to` hold the range: `swim_pace` as min per 100 m
  \"m:ss\" (\"1:45\"), bpm or watts as numbers in a string (\"135\"); one value to hold goes in both; both \"\" for
  open.")
     "structure" "400 m easy, 8×100 m at 1:45 with 15 s rest, 200 m easy"
     "focus" "CSS intervals, 2.4 km"
     "swim-note" swim-note}
    :texts
    {:volume     (tk "Swimming time {0} min is more than +{1}% over last week's {2} min (Swimming: Progression).")
     :volume-build (tk "Swimming time {0} min is more than +{1}% over the {2} min of the last week before recovery (Swimming: Progression).")
     :volume-full (tk "Swimming time {0} min is more than +{1}% over {2} min, the higher of your last two full weeks (Swimming: Progression).")
     :cap        (tk "The {0} min swim is over your own cap of {1} min (Swimming: Replaces in GENERAL).")
     :share      (tk "The {0} min swim is over this week's limit of {2} min: 90 min or 35% of the {1} min endurance time, whichever is more, and from three swims on at most half of that time (Swimming: Replaces in GENERAL).")
     :untested   (tk "{0} hard sessions; the limit is {1} a week until the CSS test (Swimming: Replaces in GENERAL).")
     :rest-day   (tk "No rest day (Load & recovery: at least one a week; a recovery swim or run alone counts).")
     :bad-sleep  (tk "Short or poor sleep: move morning sessions to the evening, or rest")
     :too-hard-1 (tk "1 easy swim this week averaged above {0} bpm (that's steady, not easy)")
     :too-hard   (tk "{0} easy swims this week averaged above {1} bpm (that's steady, not easy)")
     ;; a swim has no drift or efficiency, these are the runner's (:steady-kind)
     :drift      (tk "Long run on {0} drifted {1}% in the second half: don't lengthen the next long run")
     :high-rpe   (tk "RPE {0} on an easy/long swim ({1}): fatigue signal")
     :missed     (tk "{0} of {1} planned swimming minutes missed this week (> 30%): don't raise volume next week")
     :fitter     (tk "Efficiency on easy runs is up {0}% vs the 3 weeks before: paces may need recalibrating")}}

   :triathlon (combined true)
   :duathlon  (combined false)})

(defn of
  "The entry of `sport` in `sports`; nil means running, as everywhere."
  [sport]
  (sports (or sport :running)))

(defn parts
  "The main sports that `sport` is made of: itself, or the several of a triathlon or duathlon."
  [sport]
  (:parts (of sport) [(or sport :running)]))

(defn combined?
  "Whether `sport` is made of several main sports."
  [sport]
  (some? (:parts (of sport))))

(defn kinds
  "The kinds of session looked after for an athlete of `sport`: runs, and those of the main sport, or those of its
  parts. Every one is checked against the longest of the 30 days before, and eased or moved on a bad morning."
  [sport]
  (distinct (cons :run (map #(:kind (of %)) (parts sport)))))

(defn part-settings
  "What `settings` (`coach.athlete/settings`) say about `part`, one of the `parts` of `sport`, under the names they have
  for an athlete of that sport alone. The bare names are the main sport's, in a sport of several those of running; its
  rides and swims have fields of their own, a swim only whether its CSS is tested."
  [sport part settings]
  (if-let [names (get-in (of sport) [:part-settings part])]
    (set/rename-keys (select-keys settings (keys names)) names)
    settings))

(defn part-texts
  "The texts about `part`, one of the `parts` of `sport`."
  [sport part]
  (merge (:texts (of part)) (get-in (of sport) [:part-texts part])))

(defn parse
  "\"cycling\" -> :cycling; nil for anything that isn't in `sports`."
  [s]
  (let [k (some-> s keyword)] (when (contains? sports k) k)))

(defn of-request
  "The sport a request was made for, from its context (`planner/context`, `season-plan/context`), which names it only
  when it isn't running. The answer, a day later in a batch, is read and checked by it."
  [ctx]
  (or (parse (:main_sport ctx)) :running))

(defn in-context
  "`ctx` with the main sport named, when it isn't running (see `of-request`)."
  [ctx sport]
  (cond-> ctx (not= :running sport) (assoc :main_sport (name sport))))

(defn fill
  "One of Claude's instructions with its {placeholders} replaced by `sport`'s words."
  [sport text]
  (reduce-kv (fn [s k word] (str/replace s (str "{" k "}") word)) text (:prompt (of sport))))
