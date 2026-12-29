(ns coach.stretching-data
  "The athlete's choices for the stretching routines (coach.stretching), in one row of `stretch_prefs`, and the
  routines Claude suggests with a week."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.db :as db]
            [coach.season :as season]
            [coach.stretch-texts :as texts]
            [coach.stretching :as stretching]
            [next.jdbc :as jdbc])
  (:import (java.time Instant)))

(defn prefs [ds]
  (stretching/clean (some-> (first (db/query ds ["SELECT prefs FROM stretch_prefs WHERE id = 1"]))
                            :prefs (json/read-str :key-fn keyword))))

(defn save-prefs! "Stores what is valid in `p` and returns it." [ds p]
  (let [p (stretching/clean p)]
    (jdbc/execute! ds ["INSERT INTO stretch_prefs (id, prefs, updated_at) VALUES (1, ?, ?)
                        ON CONFLICT(id) DO UPDATE SET prefs = excluded.prefs, updated_at = excluded.updated_at"
                       (json/write-str p) (str (Instant/now))])
    p))

(defonce ^:private change-lock (Object.))

(defn change! "One tap on the page (`stretching/change-prefs`); two at once wait for each other." [ds tap]
  (locking change-lock (save-prefs! ds (stretching/change-prefs (prefs ds) tap))))

;; ---------------------------------------------------------------------------
;; With a week's plan

(defn- line [id]
  (let [{:keys [steps] :as routine} (stretching/routines id)]
    (str "- " id ": " (texts/routines id) ", " (name (:when routine)) ", " (stretching/minutes steps) " min ("
         (str/lower-case (str/join ", " (map #(:works (texts/stretches (:stretch %))) steps))) ")")))

(defn guide
  "Added to the request for a week of an athlete of main sport `main`."
  [main]
  (str "\n\nAlso suggest stretching routines for the week in `stretching` (General: Stretching), each with its `date`,"
       " `routine` and a `reason` of at most 12 words. They aren't sessions: leave them out of `workouts`, `targets`"
       " and `summary`. The app knows each routine's stretches, length and time of day. Routines:\n"
       (str/join "\n" (map line (stretching/offered main)))))

(defn schema "The answer's `stretching`." [main]
  {"type" "array"
   "items" {"type" "object" "additionalProperties" false
            "required" ["date" "routine" "reason"]
            "properties" {"date"    {"type" "string" "format" "date"}
                          "routine" {"type" "string" "enum" (stretching/offered main)}
                          "reason"  {"type" "string"}}}})

(defn rows
  "The routines of an answer as rows of the plan, one a day at most. One that isn't offered, or lies outside the week of
  `monday`, is left out: it's not worth failing the week for."
  [monday main suggested]
  (let [sunday (season/add-days monday 6)]
    (->> suggested
         (filter #(and (some #{(:routine %)} (stretching/offered main))
                       (<= (compare monday (:date %)) 0 (compare sunday (:date %)))))
         (reduce (fn [m s] (if (m (:date s)) m (assoc m (:date s) s))) (sorted-map))
         vals
         (mapv (fn [{:keys [date routine reason]}]
                 {:date date :slot (stretching/slot routine) :session_id (stretching/session-id routine) :title ""
                  :duration_min (stretching/minutes (:steps (stretching/routines routine))) :distance_km 0
                  :intensity "" :description "" :reason (str reason) :goal "" :blocks nil})))))
