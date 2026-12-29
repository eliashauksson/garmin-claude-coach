(ns coach.garmin-courses
  "Garmin Connect's courses, for a planned route the athlete sends (coach.push, its only caller). The pinned garmin-mcp
  loses a course's heights and can't queue one for a device, so a small script of our own does it,
  resources/garmin/courses.py, with that server's Python packages and login. It knows the four `commands` and no other."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [coach.garmin-mcp :as garmin]
            [coach.i18n :refer [t]]
            [coach.paths :as paths])
  (:import (java.io BufferedReader File)
           (java.nio.file Files)
           (java.nio.file.attribute FileAttribute)
           (java.util.concurrent TimeUnit)))

(def commands #{"devices" "create" "delete" "queue"})

(def ^:private timeout-ms "The first run may have to install the packages." 180000)

(defn start!
  "The script, waiting for commands. Stop it with `stop!`."
  []
  (let [;; a folder of its own, only for this user: Python looks for its modules beside the script first
        folder (.toFile (Files/createTempDirectory "garmin-courses" (make-array FileAttribute 0)))
        script (io/file folder "courses.py")
        _      (spit script (slurp (io/resource "garmin/courses.py")))
        ^java.util.List cmd (garmin/server-cmd "python" (.getPath script))
        pb     (doto (ProcessBuilder. cmd)
                 (.redirectError (java.lang.ProcessBuilder$Redirect/appendTo
                                  (io/file (paths/data-file "mcp-server.log")))))]
    (.putAll (.environment pb) (garmin/python-env))
    (let [process (try (.start pb)
                       (catch java.io.IOException e
                         (.delete script) (.delete folder)
                         (throw (ex-info (ex-message e) {:kind :server} e))))]
      {:process process :script script :in (io/writer (.getOutputStream process) :encoding "UTF-8")
       :out (io/reader (.getInputStream process) :encoding "UTF-8")})))

(defn stop! [{:keys [^Process process ^File script]}]
  (try (.close (.getOutputStream process)) (catch java.io.IOException _)) ; it has died: what it did still counts
  (when-not (.waitFor process 2 TimeUnit/SECONDS) (.destroyForcibly process))
  (.delete script)
  (.delete (.getParentFile script)))

(defn call!
  "Runs one of `commands` and returns its answer. Throws ex-info with :kind when Garmin or the script reports an error;
  :timeout and :lost mean that Garmin may have done it."
  [{:keys [^BufferedReader out ^java.io.Writer in]} command args]
  (when-not (commands command) (throw (ex-info (str "Refusing Garmin command: " command) {:command command})))
  (let [lost   #(throw (ex-info (t "The connection to Garmin broke off.") {:kind :lost}))
        _      (try (.write in (str (json/write-str (assoc args :command command)) "\n")) (.flush in)
                    (catch java.io.IOException _ (lost)))
        line   (deref (future (try (.readLine out) (catch java.io.IOException _ nil))) timeout-ms ::timeout)
        answer (cond (= ::timeout line) {:error (t "Garmin took too long to answer.") :kind :timeout}
                     (nil? line)        (lost)
                     :else              (json/read-str line :key-fn keyword))]
    (when-let [e (:error answer)]
      (throw (ex-info (str/trim (str e)) {:command command :kind (or (:kind answer) (garmin/error-kind e))})))
    answer))
