(ns coach.test-helpers
  "What several tests share: the source files, no file of the models in use, the API's errors, and waiting for a
  background job."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [coach.costs :as costs]
            [coach.models :as models]
            [coach.paths :as paths])
  (:import (com.anthropic.core JsonValue)
           (com.anthropic.core.http Headers)
           (java.io File)
           (java.nio.file Files)
           (java.nio.file.attribute FileAttribute)))

(defn sources
  "The source files below `dirs`."
  [& dirs]
  (filter #(re-find #"\.clj[cs]?$" (File/.getName %)) (mapcat #(file-seq (io/file %)) dirs)))

(defn without-models-file
  "Fixture: the models in use and the Max credit come from files of the app folder. Here there are none, so the
  bundled models apply and there is no credit. The lock for changing the models is a temporary one
  too, not that of a running app."
  [f]
  (let [dir  (.toFile (Files/createTempDirectory "coach-models" (make-array FileAttribute 0)))
        file (File. dir "claude-models.edn")]
    (with-redefs [models/state-file (constantly file)
                  costs/credit-file (constantly (File. dir "claude-credit.edn"))
                  paths/shared-dir  (constantly dir)]
      (try (f) (finally (run! File/.delete (reverse (file-seq dir))))))))

(defn error-body [error-type msg]
  (JsonValue/from (json/read-str (json/write-str {"type" "error" "error" {"type" error-type "message" msg}}))))

(defn headers [] (.build (Headers/builder)))

(defn until
  "Waits up to 5 s for (f) to be true. Returns whether it was."
  [f]
  (loop [n 0]
    (cond (f) true (< n 500) (do (Thread/sleep 10) (recur (inc n))) :else false)))
