(ns coach.layout-data
  "The athlete's choice of pages and cards (coach.layout) in their database, as JSON. Each part has its
  own entry, so that two devices that save different parts at once can't undo each other. A part that is as by default
  isn't kept, so that it follows a later default."
  (:require [clojure.data.json :as json]
            [coach.db :as db]
            [coach.layout :as layout]))

(defn- state-key [part] (keyword (str "layout_" (name part))))

(defn current "{:pages choice :cards choice}, complete: every page and card is in it once." [ds]
  (into {} (for [part (keys layout/parts)] [part (layout/arrange part (db/state-json ds (state-key part)))])))

(defn save!
  "Keeps the `choice` for `part` of a request {:part :choice} (nil: back to the default) and returns `current`."
  [ds {:keys [part choice] :as request}]
  (let [part (keyword part)]
    (when-let [problem (if (contains? request :choice)
                         (layout/problem part (if (nil? choice) {} choice))
                         "No choice")]
      (throw (ex-info problem {})))
    (let [choice (layout/arrange part choice)]
      (db/set-state! ds (state-key part) (json/write-str (when (not= choice (layout/arrange part nil)) choice))))
    (current ds)))
