(ns coach.credit-test
  "The monthly API credit of a Claude Max plan: better models while it lasts, for all athletes together."
  (:require [clojure.data.json :as json]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [coach.ai-settings :as ai]
            [coach.claude :as claude]
            [coach.costs :as costs]
            [coach.db :as db]
            [coach.paths :as paths]
            [coach.test-helpers :as helpers])
  (:import (java.io File)
           (java.nio.file Files)
           (java.nio.file.attribute FileAttribute)
           (java.time Instant)
           (java.time.temporal ChronoUnit)))

(def ^:dynamic *main* "The main athlete's database." nil)
(def ^:dynamic *anna* "The second athlete's database." nil)
(def ^:dynamic *anna-file* nil)

(defn- dir! ^File [] (.toFile (Files/createTempDirectory "coach-credit" (make-array FileAttribute 0))))

(defn- database! [^File dir]
  (doto (db/datasource (str (File. dir "coach.db"))) db/migrate!))

(use-fixtures :each
  helpers/without-models-file
  (fn [f]
    (let [main (dir!) anna (dir!)]
      (with-redefs [paths/athletes (fn [] [{:name nil :data-dir main :current true}
                                           {:name "anna" :data-dir anna :current false}])
                    paths/unreadable-folder (constantly nil)
                    paths/instance (constantly nil)]
        (binding [*main* (database! main) *anna* (database! anna) *anna-file* (File. anna "coach.db")]
          (try (ai/use-db! *main*)
               (f)
               (finally (ai/use-db! nil)
                        (costs/use-db! nil)
                        (doseq [d [main anna]] (run! File/.delete (reverse (file-seq d)))))))))))

(defn- spend!
  ([ds usd] (spend! ds usd 0))
  ([ds usd hours-ago]
   (costs/insert! ds {:at (str (.minus (Instant/now) (long hours-ago) ChronoUnit/HOURS)) :task "week_plan"
                      :status "ok" :cost_usd usd})))

(defn- used
  "[line effort] of `task` as a request would use them."
  [task]
  ((juxt :line :effort) (ai/for-task task)))

(defn- shown [task] (some #(when (= task (:id %)) %) (:tasks (ai/overview *main*))))

(def saving
  "The table of docs/plans/s30-plan.md, column Today, and what came later."
  {"season_plan" ["opus" "high"] "week_plan" ["opus" "medium"] "adjust" ["opus" "high"]
   "coach_chat" ["sonnet" "medium"] "debrief" ["sonnet" "medium"] "athlete_chat" ["sonnet" "medium"]
   "athlete_summary" ["haiku" "high"] "year_review" ["opus" "medium"] "structure" ["sonnet" "medium"]
   "translation" ["sonnet" "low"] "strength_plan" ["opus" "medium"]})

(def better
  "The same table, column With the switch on."
  {"season_plan" ["fable" "high"] "week_plan" ["fable" "high"] "adjust" ["fable" "high"]
   "coach_chat" ["opus" "high"] "debrief" ["opus" "medium"] "athlete_chat" ["opus" "high"]
   "athlete_summary" ["sonnet" "high"] "year_review" ["fable" "high"] "structure" ["opus" "medium"]
   "translation" ["sonnet" "low"] "strength_plan" ["fable" "high"]})

(defn- all-used [] (into {} (for [{:keys [id]} ai/tasks] [id (used id)])))

(deftest switch-test
  (testing "no file, switched off, and a damaged file: the token-saving models"
    (is (= saving (all-used)))
    (costs/save-credit! false)
    (is (= saving (all-used)))
    (spit (costs/credit-file) "{not edn")
    (is (= saving (all-used)))
    (is (= {:on false :active false} (costs/credit *main*))))
  (testing "switched on: the better ones"
    (costs/save-credit! true)
    (is (= better (all-used)))
    (is (= "claude-fable-5-2" (:model (ai/for-task :week_plan))) "the line's current model"))
  (testing "how requests are sent stays the same"
    (is (ai/batch? :week_plan :auto))
    (is (not (ai/batch? :week_plan :manual))))
  (testing "only true and false can be saved"
    (is (thrown? clojure.lang.ExceptionInfo (costs/save-credit! "yes")))
    (is (true? (:on (costs/credit *main*))))))

(deftest used-up-test
  (costs/save-credit! true)
  (spend! *main* 50.0)
  (spend! *anna* 39.99)
  (testing "89.99 of both athletes together"
    (is (= better (all-used)))
    (is (< 89.98 (:spent_usd (costs/credit *main*)) 90.0)))
  (testing "90 dollars: back to the token-saving models"
    (spend! *anna* 0.01)
    (is (= saving (all-used)))
    (is (= [true false] ((juxt :on :active) (costs/credit *main*))) "the switch itself stays on")))

(deftest window-test
  (costs/save-credit! true)
  (spend! *main* 95.0 (+ (* 31 24) 1))
  (is (= better (all-used)) "longer than 31 days ago: an earlier month's credit")
  (spend! *main* 95.0 (- (* 31 24) 1))
  (is (= saving (all-used)) "within 31 days it can be this month's"))

(deftest unreadable-test
  (costs/save-credit! true)
  (spit *anna-file* "not a database, but long enough to be looked at as one by the driver")
  (with-out-str (is (= saving (all-used)) "unknown spending: the cheaper side"))
  (with-out-str (is (string? (:error (costs/credit *main*))))))

;; 1 + 63.01 + 25.99 is 90, but a little less as floating-point numbers added in this order.
(deftest exactly-90-test
  (costs/save-credit! true)
  (doseq [usd [1.0 63.01]] (spend! *main* usd))
  (spend! *anna* 25.99)
  (is (= 90.0 (:spent_usd (costs/credit *main*))))
  (is (= saving (all-used))))

(deftest unknown-price-test
  (costs/save-credit! true)
  (costs/insert! *anna* {:at (str (Instant/now)) :task "week_plan" :status "error"})
  (is (= better (all-used)) "a failed request used no tokens and cost nothing")
  (costs/insert! *anna* {:at (str (Instant/now)) :task "week_plan" :status "ok" :output_tokens 9000})
  (with-out-str (is (= saving (all-used)) "tokens without a price: the cost is unknown, not zero")))

(deftest unreadable-folder-test
  (costs/save-credit! true)
  (with-redefs [paths/unreadable-folder (constantly (File. "/athletes/anna"))]
    (with-out-str (is (= saving (all-used))))))

(deftest asked-by-another-athlete-test
  (costs/save-credit! true)
  (spend! *main* 50.0)
  (spend! *anna* 39.0)
  (let [both (mapv #(update % :current not) (paths/athletes))]
    (with-redefs [paths/athletes (constantly both)
                  paths/instance (constantly "anna")]
      (is (= 89.0 (:spent_usd (costs/credit *anna*))) "each athlete once, the main one from their own file"))))

(deftest switched-twice-at-once-test
  (let [saves (doall (for [i (range 200)] (future (costs/save-credit! (even? i)))))]
    (is (every? nil? (map deref saves)))
    (is (not (.exists (File. (str (costs/credit-file) ".tmp")))))))

(deftest own-choice-test
  (testing "a model or effort chosen before stays"
    (ai/save! *main* "week_plan" {:line "opus" :effort "low" :delivery "auto"})
    ;; as earlier versions stored it when only the delivery was changed
    (db/set-state! *main* :ai_settings
                   (json/write-str (assoc (json/read-str (db/get-state *main* :ai_settings))
                                          "debrief" {:line "sonnet" :effort "medium" :delivery "batch"})))
    (costs/save-credit! true)
    (is (= ["opus" "low"] (used :week_plan)))
    (is (nil? (:with_credit (shown "week_plan")))))
  (testing "a stored choice equal to the default is none: only the delivery was chosen"
    (is (= ["opus" "medium"] (used :debrief)))
    (is (= "batch" (:delivery (shown "debrief")))))
  (testing "changing the delivery while the credit lasts doesn't turn its model into a choice"
    (is (true? (:with_credit (shown "adjust"))))
    (ai/save! *main* "adjust" {:line "fable" :effort "high" :delivery "instant" :field "delivery"})
    (is (= ["fable" "high"] (used :adjust)))
    (costs/save-credit! false)
    (is (= ["opus" "high"] (used :adjust)))
    (is (not (ai/batch? :adjust :auto)) "the delivery was kept"))
  (testing "the default's model chosen in place of the credit's stays too"
    (costs/save-credit! true)
    (ai/save! *main* "coach_chat" {:line "sonnet" :effort "medium"})
    (is (= ["sonnet" "medium"] (used :coach_chat)))
    (ai/reset-all! *main*)
    (is (= better (all-used)) "Reset to recommended brings the credit's models back")))

;; The page sends the line and effort it last loaded. Meanwhile the credit can have run out, or come back.
(deftest stale-page-test
  (testing "the delivery changed on a page that still shows the credit's model"
    (ai/save! *main* "week_plan" {:line "fable" :effort "high" :delivery "batch" :field "delivery"})
    (is (= ["opus" "medium"] (used :week_plan))))
  (testing "and on one that still shows the token-saving model"
    (costs/save-credit! true)
    (ai/save! *main* "adjust" {:line "opus" :effort "high" :delivery "batch" :field "delivery"})
    (is (= ["fable" "high"] (used :adjust)))
    (is (= "batch" (:delivery (shown "adjust")))))
  (testing "the default's model chosen on a page that still shows the credit's is a choice, also for later"
    (costs/save-credit! false)
    (ai/save! *main* "debrief" {:line "sonnet" :effort "medium" :delivery "auto" :field "line" :with_credit true})
    (costs/save-credit! true)
    (is (= ["sonnet" "medium"] (used :debrief)))))

(deftest choice-taken-back-test
  (costs/save-credit! true)
  (ai/save! *main* "week_plan" {:line "opus" :effort "high" :delivery "batch" :field "line"})
  (is (= ["opus" "high"] (used :week_plan)))
  (ai/save! *main* "week_plan" {:line "fable" :effort "high" :delivery "batch" :field "line"})
  (is (true? (:with_credit (shown "week_plan"))) "the credit's own model again, not a choice")
  (costs/save-credit! false)
  (is (= ["opus" "medium"] (used :week_plan)))
  (is (= "batch" (:delivery (shown "week_plan")))))

(deftest batch-uses-the-credit-test
  (costs/save-credit! true)
  (costs/use-db! *main*)
  (let [asked (atom nil)]
    ;; stops before anything is sent; the failed request is logged with its model and effort
    (with-redefs [claude/batch-request-params (fn [opts] (reset! asked ((juxt :model :effort) opts))
                                                (throw (ex-info "stop here" {})))]
      (is (thrown? clojure.lang.ExceptionInfo
                   (claude/submit-batch! *main* {:task :week_plan :system "x" :messages [[:user "y"]] :schema {}
                                                 :data {}}))))
    (is (= ["claude-fable-5-2" "high"] @asked))))

(deftest only-the-main-athlete-sees-the-sum-test
  (costs/save-credit! true)
  (spend! *anna* 7.0)
  (is (= 7.0 (get-in (ai/overview *main*) [:credit :spent_usd])))
  (with-redefs [paths/instance (constantly "anna")]
    (is (nil? (:credit (ai/overview *main*))) "it would give away what the others spend")))

(deftest limits-still-stop-test
  (let [limits (File/createTempFile "coach-limits" ".edn")
        sent   (atom [])]
    (try
      (with-redefs [costs/limits-file (constantly limits)
                    claude/request*   (fn [opts] (swap! sent conj ((juxt :model :effort) opts))
                                        {:response {} :usage-raw {} :stop "end_turn"})]
        (costs/use-db! *main*)
        (costs/save-credit! true)
        (costs/save-limits! [{:name nil :monthly_usd 5}])
        (let [opts {:system "x" :messages [[:user "y"]] :schema {} :task :week_plan}]
          (claude/request opts)
          (is (= [["claude-fable-5-2" "high"]] @sent) "a request goes to the better model")
          (spend! *main* 5.0)
          (is (thrown? clojure.lang.ExceptionInfo (claude/request opts)))
          (is (= 1 (count @sent)) "the athlete's own limit still stops requests")))
      (finally (.delete limits)))))
