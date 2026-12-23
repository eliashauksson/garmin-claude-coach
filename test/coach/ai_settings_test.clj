(ns coach.ai-settings-test
  (:require [clojure.data.json :as json]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [coach.ai-settings :as ai]
            [coach.costs :as costs]
            [coach.db :as db]
            [coach.models :as models]
            [coach.test-helpers :as helpers]))

(use-fixtures :each helpers/without-models-file)

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-ai" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(deftest settings-test
  (let [ds (temp-ds)]
    (testing "the recommended defaults"
      (is (= {:line "opus" :effort "high" :delivery "auto"} (get (ai/all ds) "season_plan")))
      (is (= {:line "opus" :effort "medium" :delivery "auto"} (get (ai/all ds) "week_plan")))
      (is (= {:line "sonnet" :effort "medium" :delivery "auto"} (get (ai/all ds) "debrief")))
      (is (= {:line "sonnet" :effort "medium"} (get (ai/all ds) "athlete_chat")))
      (is (= {:line "opus" :effort "medium"} (get (ai/all ds) "year_review")))
      (is (= {:line "haiku" :effort "high"} (get (ai/all ds) "athlete_summary"))))
    (testing "a choice is stored per task"
      (ai/save! ds "athlete_chat" {:line "haiku" :effort "medium"})
      (is (= {:line "haiku" :effort "medium"} (get (ai/all ds) "athlete_chat")))
      (is (= {:line "opus" :effort "medium" :delivery "auto"} (get (ai/all ds) "week_plan"))
          "others unchanged"))
    (testing "bad input is refused"
      (is (thrown? clojure.lang.ExceptionInfo (ai/save! ds "nope" {:line "opus" :effort "low"})))
      (is (thrown? clojure.lang.ExceptionInfo (ai/save! ds "week_plan" {:line "mythos" :effort "low"})))
      (is (thrown? clojure.lang.ExceptionInfo (ai/save! ds "week_plan" {:line "opus" :effort "huge"}))))
    (testing "for-task reads the dashboard's DB; without one, the defaults"
      (try
        (ai/use-db! ds)
        (is (= "claude-haiku-5-5" (:model (ai/for-task :athlete_chat))))
        (finally (ai/use-db! nil)))
      (is (= "claude-sonnet-5-6" (:model (ai/for-task :athlete_chat)))))
    (testing "reset"
      (ai/reset-all! ds)
      (is (= ai/defaults (ai/all ds))))))

(deftest older-choices-test
  (let [ds (temp-ds)]
    (db/set-state! ds :ai_settings
                   (json/write-str {"translation"     {"model" "claude-sonnet-5-6" "effort" "low" "scope" "all"}
                                    "adjust"          {"model" "claude-opus-5-5" "effort" "max" "delivery" "batch"}
                                    "debrief"         {"model" "claude-haiku-4-5-20251001" "effort" "low"}
                                    "athlete_summary" {"model" "gpt-9" "effort" "high"}
                                    "structure"       {"line" "mythos" "effort" "low"}}))
    (testing "a choice saved as a model counts by its line; the rest of it stays"
      (is (= {:line "sonnet" :effort "low" :scope "all"} (get (ai/all ds) "translation")))
      (is (= {:line "opus" :effort "max" :delivery "batch"} (get (ai/all ds) "adjust")))
      (is (= "haiku" (get-in (ai/all ds) ["debrief" :line])) "a dated id too"))
    (testing "an unknown model or line falls back to the task's default"
      (is (= {:line "haiku" :effort "high"} (get (ai/all ds) "athlete_summary")))
      (is (= "sonnet" (get-in (ai/all ds) ["structure" :line]))))
    (testing "saving one task keeps the others"
      (ai/save! ds "week_plan" {:line "fable" :effort "low"})
      (is (= {:line "opus" :effort "max" :delivery "batch"} (get (ai/all ds) "adjust"))))))

(deftest every-bundled-model-has-a-price-test
  (is (every? costs/prices (map :bundled models/lines))))

(deftest current-model-test
  (spit (models/state-file) (pr-str {"opus" {:current "claude-opus-5-7" :previous "claude-opus-5-6"
                                             :since "2027-01-03"}}))
  (is (= {:line "opus" :model "claude-opus-5-7" :effort "high" :delivery "auto"} (ai/for-task :season_plan)))
  (is (= "claude-opus-5-7" (:model (ai/for-task :no-such-task))) "an unknown task gets Opus")
  (is (= {:id "opus" :label "Opus" :model "claude-opus-5-7" :version "5.7"
          :changed {:since "2027-01-03" :from "5.6"}}
         (second (:lines (ai/overview (temp-ds)))))))

(deftest delivery-test
  (let [ds (temp-ds)]
    (try
      (ai/use-db! ds)
      (testing "default: batch when the app starts the request, instant when the athlete clicks"
        (is (ai/batch? :week_plan :auto))
        (is (not (ai/batch? :week_plan :manual)))
        (is (not (ai/batch? :athlete_chat :auto)) "chat is never batched")
        (is (not (ai/batch? :year_review :auto)) "someone waits for the year's review"))
      (testing "always batch / always instant"
        (ai/save! ds "adjust" {:line "opus" :effort "high" :delivery "batch"})
        (is (ai/batch? :adjust :manual))
        (ai/save! ds "adjust" {:line "opus" :effort "high" :delivery "instant"})
        (is (not (ai/batch? :adjust :auto))))
      (testing "chat can't be set to batch"
        (is (thrown? clojure.lang.ExceptionInfo
                     (ai/save! ds "athlete_chat" {:line "sonnet" :effort "low" :delivery "batch"}))))
      (finally (ai/use-db! nil)))))

(deftest translation-scope-test
  (let [ds (temp-ds)]
    (is (= "selected" (get-in (ai/all ds) ["translation" :scope])) "default: the language in use")
    (ai/save! ds "translation" {:line "sonnet" :effort "low" :scope "all"})
    (is (= "all" (get-in (ai/all ds) ["translation" :scope])))
    (is (thrown? clojure.lang.ExceptionInfo
                 (ai/save! ds "week_plan" {:line "opus" :effort "medium" :scope "all"}))
        "only the Translations task has a scope")))
