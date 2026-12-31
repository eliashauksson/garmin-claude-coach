(ns coach.api.jobs-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.api.jobs :as jobs]
            [coach.athlete-chat :as athlete-chat]
            [coach.auth :as auth]
            [coach.backup :as backup]
            [coach.context :as context]
            [coach.coros-auth :as coros-auth]
            [coach.costs :as costs]
            [coach.garmin-mcp :as garmin]
            [coach.load-model :as load-model]
            [coach.paths :as paths]
            [coach.planner :as planner]
            [coach.readiness-estimate :as readiness-estimate]
            [coach.setup-data :as setup-data]
            [coach.sync :as sync]
            [coach.test-helpers :refer [until]]))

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
        (testing "another athlete's job is their own: it is taken, and waits its turn"
          (storm "ben")
          (is (running? "ben")))
        (deliver go true)
        (is (until #(not (or (running? "anna") (running? "ben")))))
        (is (= ["anna" "ben"] @ran) "of 32 requests at once, one job each")
        (testing "once it has finished, the next one starts"
          (context/with-athlete "anna" #(jobs/run-job! nil "sync" (fn [_] (swap! ran conj "again"))))
          (is (until #(not (running? "anna"))))
          (is (= ["anna" "ben" "again"] @ran)))
        (finally (deliver go true)
                 (until #(not (or (running? "anna") (running? "ben"))))
                 (doseq [a ["anna" "ben"]]
                   (context/with-athlete a #(reset! jobs/sync-state {:running false}))))))))

(deftest planning-waits-for-the-main-sport
  (let [steps (atom [])
        looks (atom 0)
        after (atom nil)]
    (with-redefs [auth/connected?              (constantly true)
                  jobs/run-job!                (fn [_ _ _ after! & _] (reset! after after!))
                  jobs/peaks-soon!             (constantly nil)
                  jobs/looking-back-soon!      (fn [_] (swap! looks inc))
                  jobs/notes-soon!             (constantly nil)
                  readiness-estimate/refit!    (constantly nil)
                  load-model/update!           (constantly nil)
                  costs/credits-out            (constantly nil)
                  costs/limit-reached          (constantly nil)
                  athlete-chat/await-summary!  #(swap! steps conj :overview)
                  planner/check!               (fn [_] (swap! steps conj :plan) {:proposed [7]})]
      (jobs/run-sync! nil)
      (is (= {:proposals [7]} (@after {})))
      (is (= [:overview :plan] @steps))
      (testing "the new activities are compared with the others"
        (is (= 1 @looks))
        (jobs/run-history! nil)
        (is (= {:ok true} (@after {:ok true})))
        (is (= 2 @looks) "the old ones too")))))

(deftest new-coros-rides-are-compared
  (let [looks (atom 0)]
    (with-redefs [coros-auth/connected?   (constantly true)
                  jobs/in-background!     (fn [f] (f))
                  jobs/run-coros!         (constantly {:ok true})
                  jobs/assign-gear!       (constantly nil)
                  backup/daily!           (constantly nil)
                  jobs/peaks-soon!        (constantly nil)
                  jobs/notes-soon!        (constantly nil)
                  jobs/looking-back-soon! (fn [_] (swap! looks inc))]
      (jobs/run-coros-sync! nil)
      (is (= 1 @looks)))))

(deftest the-guided-setup-loads-the-history-by-itself
  (let [ran (atom [])
        ds  :ds]
    (with-redefs [auth/connected?             (constantly true)
                  jobs/run-job!               (fn [_ job _ & [_ then]] (swap! ran conj job) (when then (then)))
                  setup-data/load-history?    (constantly true)
                  setup-data/weeks-arrived!   (fn [_] (swap! ran conj :plan))]
      (jobs/run-sync! ds)
      (is (= ["sync" "history"] @ran) "the older weeks follow the sync")
      (testing "nothing left to load: only a plan that still waits is looked at"
        (reset! ran [])
        (with-redefs [setup-data/load-history? (constantly false)]
          (jobs/run-sync! ds)
          (is (= ["sync" :plan] @ran)))))))

(deftest what-follows-a-job-starts-once-it-has-ended
  (let [dir (.toFile (java.nio.file.Files/createTempDirectory
                      "coach-jobs" (make-array java.nio.file.attribute.FileAttribute 0)))
        ran (atom [])
        run (fn [f] (context/with-athlete "cleo"
                      #(jobs/run-job! nil "sync" f nil
                                      (fn [] (swap! ran conj (:running @jobs/sync-state))
                                        (jobs/run-job! nil "history" (fn [_] (swap! ran conj :history)))))))
        ended? (fn [] (context/with-athlete "cleo" #(not (:running @jobs/sync-state))))]
    (with-redefs [paths/app-dir         (constantly dir)
                  auth/connected?       (constantly true)
                  coros-auth/connected? (constantly false)
                  backup/daily!         (constantly nil)
                  sync/record-result!   (constantly nil)
                  garmin/start!         (constantly :client)
                  garmin/stop!          (constantly nil)]
      (binding [*out* (java.io.StringWriter.)]
        (run (fn [_] (throw (ex-info "made-up failure" {}))))
        (is (until ended?))
        (Thread/sleep 100)
        (is (= [] @ran) "nothing follows a job that failed")
        (run (fn [_] nil))
        (is (until #(= 2 (count @ran))))
        (is (= [false :history] @ran) "the next job isn't turned away as one that comes while another runs")
        (is (until ended?))))))
