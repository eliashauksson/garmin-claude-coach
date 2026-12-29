(ns coach.layout-data
  "The athlete's choice of pages and cards (coach.layout) in their database, as JSON under `:layout`. A part
  that is as by default isn't kept, so that it follows a later default."
  (:require [clojure.data.json :as json]
            [coach.db :as db]
            [coach.layout :as layout]))

(defn- saved [ds]
  (let [m (db/state-json ds :layout)]
    (if (map? m) m {})))

(defn- arranged [saved]
  (into {} (for [part (keys layout/parts)] [part (layout/arrange part (get saved part))])))

(defn current "{:pages choice :cards choice}, complete: every page and card is in it once." [ds]
  (arranged (saved ds)))

(defn save!
  "Keeps `choice` for `part` (nil: back to the default) and returns `current`."
  [ds part choice]
  (when-let [problem (layout/problem part (or choice {}))]
    (throw (ex-info problem {})))
  (let [choice (layout/arrange part choice)
        m      (if (= choice (layout/arrange part nil)) (dissoc (saved ds) part) (assoc (saved ds) part choice))]
    (db/set-state! ds :layout (json/write-str m))
    (arranged m)))
