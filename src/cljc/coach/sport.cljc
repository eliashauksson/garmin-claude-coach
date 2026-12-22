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

(defn session-kind
  "Which kind of planned session (`plan-rules/sessions`) an activity fulfils, or nil. Narrower than the sport's
  family except for rides: yoga is no planned gym session, mountaineering no planned hike."
  [sport]
  (cond (re-find #"running" (str sport)) :run
        (re-find #"strength" (str sport)) :strength
        (re-find #"hiking|walking" (str sport)) :hike
        (= "bike" (family sport)) :ride))
