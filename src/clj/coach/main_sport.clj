(ns coach.main-sport
  "Pure. The sports an athlete's plan can be made for, and everything that differs between them: the sessions Claude may
  plan, the words of its instructions, the field names in requests and answers, the limits and the texts of the checks
  (coach.plan-rules, coach.adapt, coach.readiness). Which one is an athlete's: `coach.athlete/sport`.
  Another sport is one more entry in `sports`, and its own part in each of these: `plan-rules/sessions` and
  `length-checks`, `claude/unplanned-sections`, `planner/week-summary`, `readiness/easier`, `translate/response-texts`,
  the wording in `athlete-chat/system-intro`, and on the pages the session names and the proposal's pills."
  (:require [clojure.string :as str]
            [coach.i18n :refer [tk]]))

(def sports
  "Main sport -> what is special about it:
  :kind          the kind of its sessions (`plan-rules/sessions`)
  :sessions      the session IDs Claude is offered and may answer with
  :section       its section of training-principles.md, which only its athletes are sent (RUNNING goes to everyone)
  :long-limit    minutes of the week's endurance time -> the longest a long session may be
  :long-from-min an unplanned session from this many minutes on is a long one (d)
  :total, :longest           the fields of Claude's `targets`; :total is also the time in `planner/week-summary`
  :longest-before            the planner's field for the longest session of the last 30 days
  :prompt        the words for the {placeholders} of Claude's instructions (`fill`)
  :texts         what the athlete reads (English, the dictionary keys)"
  {:running
   {:kind :run
    :sessions #{"REC" "EASY" "EASY_ST" "HILL_SPRINT" "DOWNHILL" "LONG" "B2B" "LONG_RP" "RACE_PACE" "TEMPO" "THR" "VO2"
                "HILL_REP" "RACE_SIM" "AET_TEST" "LT_TEST" "HIKE" "RIDE" "GYM_LOWER" "GYM_UPPER" "GYM_MAINT"}
    :long-limit (fn [endurance] (* 0.35 endurance))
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
     "lt-test" "`LT_TEST`"
     "an-lt-test" "an `LT_TEST`"
     "lt-result" "the test replaces it"
     "lt-known" ""
     "an-aet-test" "an `AET_TEST`"
     "volume"
     "`targets.run_min` is the week's
total running time in minutes. Hikes and rides count as endurance time, not running volume
(Cross-training)."
     "sections" ""
     "strides" "strides and hill sprints go with an easy run; "
     "tss" "hrTSS for runs and marches, plus gym"
     "by-period" "Running › By period"
     "hard-targets" "`pace` when it is about a specific speed (race pace, tempo,
  threshold, intervals), `power` for rides with a power meter"
     "structure" "15' warm-up, 3×10' T with 2' jog, 10' cool-down"
     "focus" "Long run 18 km, hill repeats"}
    :texts
    {:volume     (tk "Running time {0} min is more than +{1}% over last week's {2} min (Running: Progression).")
     :volume-build (tk "Running time {0} min is more than +{1}% over the {2} min of the last week before recovery (Running: Progression).")
     :cap        (tk "Long run {0} min is over the {1} min cap (Running: Progression).")
     :share      (tk "Long run {0} min is more than 35% of the week's {1} min endurance time (Load & recovery).")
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
    :sessions #{"RIDE_REC" "RIDE" "RIDE_LONG" "RIDE_LONG_RP" "RIDE_TEMPO" "RIDE_THR" "RIDE_VO2" "RIDE_AET_TEST"
                "RIDE_FTP_TEST" "REC" "EASY" "HIKE" "GYM_LOWER" "GYM_UPPER" "GYM_MAINT"}
    :section "## CYCLING"
    :long-limit (fn [endurance] (max (min (* 1/2 endurance) 240) (* 35/100 endurance)))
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
     "lt-test" "`RIDE_FTP_TEST`"
     "an-lt-test" "a `RIDE_FTP_TEST`"
     ;; Garmin finds a threshold HR only in runs: the estimate would stay, and the test be planned again and again
     "lt-result" "the test's result belongs in athlete.md"
     "lt-known" ", or when athlete.md gives an LTHR tested on the bike: that one counts then"
     "an-aet-test" "a `RIDE_AET_TEST`"
     "volume"
     "`targets.ride_min` is the week's
total riding time in minutes. Runs and hikes count as endurance time, not riding volume
(Cross-training)."
     "sections" "
The athlete trains for cycling: CYCLING and its matching subsection apply, RUNNING only to a run."
     "strides" ""
     "tss" "TSS from power for rides with a
  power meter, hrTSS for other rides, runs and marches, plus gym"
     "by-period" "Cycling › By period"
     "hard-targets" "`power` for tempo, threshold, intervals and race pace
  with a power meter (without one `hr`, and `open` with the effort in the `note` for intervals under 3 min),
  `pace` only for a run at a specific speed"
     "structure" "15' warm-up, 3×10' Z3 with 4' easy, 10' cool-down"
     "focus" "Long ride 3 h, threshold intervals"}
    :texts
    {:volume     (tk "Riding time {0} min is more than +{1}% over last week's {2} min (Cycling: Progression).")
     :volume-build (tk "Riding time {0} min is more than +{1}% over the {2} min of the last week before recovery (Cycling: Progression).")
     :cap        (tk "Long ride {0} min is over your own cap of {1} min (Cycling: Replaces in GENERAL).")
     :share      (tk "Long ride {0} min is over the limit of {2} min: half of the week's {1} min endurance time but at most 4 h, or 35% if that is more (Cycling: Replaces in GENERAL).")
     :rest-day   (tk "No rest day (Load & recovery: at least one a week; a recovery ride or run alone counts).")
     :bad-sleep  (tk "Short or poor sleep: move morning sessions to the evening, or rest")
     :too-hard-1 (tk "1 easy ride this week averaged above {0} bpm (that's steady, not easy)")
     :too-hard   (tk "{0} easy rides this week averaged above {1} bpm (that's steady, not easy)")
     :drift      (tk "Long ride on {0} drifted {1}% in the second half: don't lengthen the next long ride")
     :high-rpe   (tk "RPE {0} on an easy/long ride ({1}): fatigue signal")
     :missed     (tk "{0} of {1} planned riding minutes missed this week (> 30%): don't raise volume next week")
     :fitter     (tk "Efficiency on easy rides is up {0}% vs the 3 weeks before: power targets may need recalibrating")}}})

(defn of
  "The entry of `sport` in `sports`; nil means running, as everywhere."
  [sport]
  (sports (or sport :running)))

(defn kinds
  "The kinds of session looked after for an athlete of `sport`: runs, and those of the main sport. Every one is checked
  against the longest of the 30 days before, and eased or moved on a bad morning."
  [sport]
  (distinct [:run (:kind (of sport))]))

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
