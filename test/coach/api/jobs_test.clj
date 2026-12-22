(ns coach.api.jobs-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.api.jobs :as jobs]
            [coach.auth :as auth]
            [coach.backup :as backup]
            [coach.context :as context]
            [coach.coros-auth :as coros-auth]
            [coach.garmin-mcp :as garmin]
            [coach.paths :as paths]
            [coach.sync :as sync]))

(defn- until
  "Waits up to 5 s for (f) to be true. Returns whether it was."
  [f]
  (loop [n 0]
    (cond (f) true (< n 500) (do (Thread/sleep 10) (recur (inc n))) :else false)))

(deftest one-job-at-a-time-per-athlete
  (let [dir      (.toFile (java.nio.file.Files/createTempDirectory
                           "coach-jobs" (make-array java.nio.file.attribute.FileAttribute 0)))
        ran      (atom [])
        go       (promise)
        running? (fn [athlete] (context/with-athlete athlete #(:running @jobs/sync-state)))
        ;; many requests at the same moment, for a sync and for the history
        storm    (fn [athlete]
                   (let [start (promise)
                         fs (doall (for [i (range 16) :let [job (if (even? i) "sync" "history")]]
                                     (future (context/with-athlete athlete
                                               #(do @start
                                                    (jobs/run-job! nil job
                                                                   (fn [_] (swap! ran conj athlete) @go)))))))]
                     (deliver start true)
                     (run! deref fs)))]
    (with-redefs [paths/app-dir         (constantly dir)
                  auth/connected?       (constantly true)
                  coros-auth/connected? (constantly false)
                  backup/daily!         (constantly nil)
                  sync/record-result!   (constantly nil)
                  garmin/start!         (constantly :client)
                  garmin/stop!          (constantly nil)]
      (try
        (storm "anna")
        (is (until #(seq @ran)))
        (is (running? "anna"))
        (storm "anna")
        (Thread/sleep 200)
        (is (= ["anna"] @ran) "32 requests, one job")
        (testing "another athlete's job is their own: it is taken, and waits its turn"
          (storm "ben")
          (is (running? "ben")))
        (deliver go true)
        (is (until #(not (or (running? "anna") (running? "ben")))))
        (is (= ["anna" "ben"] @ran))
        (testing "once it has finished, the next one starts"
          (context/with-athlete "anna" #(jobs/run-job! nil "sync" (fn [_] (swap! ran conj "again"))))
          (is (until #(not (running? "anna"))))
          (is (= ["anna" "ben" "again"] @ran)))
        (finally (deliver go true)
                 (until #(not (or (running? "anna") (running? "ben"))))
                 (doseq [a ["anna" "ben"]]
                   (context/with-athlete a #(reset! jobs/sync-state {:running false}))))))))
