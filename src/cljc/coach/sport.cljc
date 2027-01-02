(ns coach.sport
  "Pure. The one rule for what kind of sport a Garmin activity type key (\"trail_running\") is."
  (:require [clojure.string :as str]))

(defn family
  "Sport family from Garmin's activity type key (coach-dashboard-spec.md §4), by which everything is totalled and
  coloured: \"run\", \"bike\", \"swim\", \"hike\", \"ski\", \"strength\" or \"other\". E-bikes are \"bike\"."
  [sport]
  (condp re-find (str/lower-case (str sport))
    #"run"                               "run"
    #"cycl|bik|ride"                     "bike"
    #"swim"                              "swim"
    #"hik|walk|mountaineer"              "hike"
    #"ski|snowboard"                     "ski"
    #"strength|fitness|cardio|hiit|yoga" "strength"
    "other"))

(defn unassisted-ride?
  "Whether it is a bike ride without a motor's help. The power curve, the FTP, the best power of the year and the
  training load from power take only these: an e-bike's watts (Garmin's e_bike_…, Coros's e_biking) aren't the legs'
  alone."
  [sport]
  (and (= "bike" (family sport))
       (not (str/starts-with? (str/lower-case (str sport)) "e_"))))

(defn real-place?
  "False for virtual and indoor sports: Zwift and Rouvy record real coordinates, but nobody was there."
  [sport]
  (not (re-find #"virtual|indoor|treadmill|trainer" (str/lower-case (str sport)))))

(defn up-by
  "How the athlete gets up in a snow sport that goes up and down: \"lift\" in a resort, \"climb\" on a tour. Nil for
  cross-country skiing and every other sport."
  [sport]
  (when (= "ski" (family sport))
    (condp re-find (str/lower-case (str sport))
      #"backcountry|touring"                   "climb"
      #"resort|snowboard|alpine|downhill|^skiing$" "lift"
      nil)))

(defn session-kind
  "Which kind of planned session (`plan-rules/sessions`) an activity fulfils, or nil. Any run counts as a run, any
  ride as a ride, virtual ones too, and any swim, in a pool or open water, as a swim; the others are narrower than
  their family: yoga is no planned gym session, mountaineering no planned hike."
  [sport]
  (case (family sport)
    "run"  :run
    "bike" :ride
    "swim" :swim
    (condp re-find (str sport)
      #"strength"       :strength
      #"hiking|walking" :hike
      nil)))

(defn- mountain?
  "On foot or on touring skis in the mountains: hiking (also with a pack, Garmin's \"rucking\"), walking,
  mountaineering, stairs (\"stair_climbing\", \"floor_climbing\") and ski tours, not resort or cross-country skiing, and
  not climbing."
  [sport]
  (boolean (re-find #"hiking|rucking|walking|mountaineering|stair|floor_climb|backcountry_ski" (str/lower-case (str sport)))))

(defn fulfils?
  "Whether an activity can tick off a planned session of `kind` (`plan-rules/sessions`): its `session-kind`, and for a
  mountain athlete's sessions (:mountain) any mountain activity. When a run may stand in for one: `plan/with-done`."
  [kind sport]
  (if (= :mountain kind) (mountain? sport) (= kind (session-kind sport))))

(defn trains?
  "Whether an activity counts towards the time and the longest session of `kind` (`plan-rules/sessions`) in the plan's
  checks: like `fulfils?`, but a ride only without a motor's help."
  [kind sport]
  (if (= :ride kind) (unassisted-ride? sport) (fulfils? kind sport)))

(defn trains-any?
  "`trains?` for any of `kinds`, such as a main sport's :volume-kinds (`main-sport/sports`)."
  [kinds sport]
  (boolean (some #(trains? % sport) kinds)))
