(ns coach.mobility
  "Pure. The week on the page \"Strength & mobility\": its goal and what comes next. It only counts what the plan holds
  and what was done; no load, rule or warning reads it."
  (:require [clojure.string :as str]
            [coach.sport :as sport]))

(defn- strength? "Whether a planned session is strength training of the coach's; the athlete's own begin with OWN_." [w]
  (str/starts-with? (str (:session_id w)) "GYM"))

(defn- in? [from to] #(<= (compare from (:date %)) 0 (compare to (:date %))))

(defn- goal [items extra]
  (let [done (+ extra (count (filter #(= "done" (:status %)) items)))]
    {:done done :total (max done (count items))}))

(defn week-goal
  "{:strength {:done :total} :stretching {:done :total}} of the days [from, to]. `plan`: the answer of /api/plan;
  `logs`: the strength logs. What was skipped is no goal; a missed session stays one, as it can be made up for. Strength
  without a planned session counts too, once a day. A routine started without a plan isn't kept anywhere, so it isn't
  counted."
  [{:keys [workouts stretches extra]} logs from to]
  (let [now     (filter (in? from to) workouts)
        wanted  (remove #(= "skipped" (:status %)) (filter strength? now))
        by-id   (set (map :id wanted))
        besides (concat (remove (comp by-id :workout_id) logs)
                        (filter #(= :strength (sport/session-kind (:sport %))) extra))
        ;; a log on the day of a planned session done belongs to it, whichever of the two came first
        ticked  (set (map :date (filter #(= "done" (:status %)) wanted)))
        days    (into #{} (comp (filter (in? from to)) (map :date) (remove ticked)) besides)]
    {:strength   (goal wanted (count days))
     :stretching (goal (remove #(= "skipped" (:status %)) (filter (in? from to) stretches)) 0)}))

(defn next-stretch "The next routine planned from `today` on." [{:keys [stretches]} today]
  (first (sort-by :date (filter #(and (= "planned" (:status %)) (<= (compare today (:date %)) 0)) stretches))))
