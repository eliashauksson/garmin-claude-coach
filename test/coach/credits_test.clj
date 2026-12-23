(ns coach.credits-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.claude :as claude]
            [coach.costs :as costs]
            [coach.db :as db]
            [coach.test-helpers :refer [error-body headers]])
  (:import (com.anthropic.errors BadRequestException UnexpectedStatusCodeException)))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-credits" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(def billing-402
  (-> (UnexpectedStatusCodeException/builder) (.statusCode 402) (.headers (headers))
      (.body (error-body "billing_error" "Billing problem")) (.build)))

(def low-balance-400
  (-> (BadRequestException/builder) (.headers (headers))
      (.body (error-body "invalid_request_error" "Your credit balance is too low to access the Anthropic API."))
      (.build)))

(def other-400
  (-> (BadRequestException/builder) (.headers (headers))
      (.body (error-body "invalid_request_error" "max_tokens: too large")) (.build)))

(deftest no-credits-test
  (is (claude/no-credits? billing-402) "the typed billing_error")
  (is (claude/no-credits? low-balance-400) "the older 400 form")
  (is (not (claude/no-credits? other-400)))
  (is (not (claude/no-credits? (ex-info "boom" {})))))

(deftest request-without-credits-test
  (let [ds (temp-ds)]
    (try
      (costs/use-db! ds)
      (with-redefs [claude/request* (fn [_] (throw billing-402))]
        (let [e (is (thrown? clojure.lang.ExceptionInfo
                             (claude/request {:system "x" :messages [[:user "y"]] :schema {} :task :week_plan})))]
          (testing "a clear message with the link to add funds"
            (is (= :no-credits (:type (ex-data e))))
            (is (re-find #"credits have run out" (ex-message e)))
            (is (re-find #"platform\.claude\.com/settings/billing" (ex-message e))))))
      (testing "logged, so every page can show the banner"
        (is (= {:status "error" :error_type "no_credits"}
               (first (db/query ds ["SELECT status, error_type FROM api_calls"]))))
        (is (costs/credits-out ds)))
      (testing "an unrelated failure afterwards doesn't hide it"
        (with-redefs [claude/request* (fn [_] (throw other-400))]
          (is (thrown? Exception (claude/request {:system "x" :messages [[:user "y"]] :schema {} :task :test}))))
        (is (costs/credits-out ds)))
      (testing "a successful request clears it"
        (costs/log! {:task :test :model "claude-haiku-5-5" :usage {:input_tokens 10 :output_tokens 2}
                     :served_model "claude-haiku-5-5" :stop_reason "end_turn"})
        (is (nil? (costs/credits-out ds))))
      (testing "so does any answer, finished or not: only a request with credits gets one"
        (doseq [end [{:stop_reason "refusal"} {:stop_reason "max_tokens" :error "max_tokens"}
                     {:error "no stop reason"}]]
          (costs/log! {:task :test :model "claude-haiku-5-5" :error "Billing" :error_type "no_credits"})
          (is (costs/credits-out ds))
          (Thread/sleep 5)
          (costs/log! (merge {:task :test :model "claude-haiku-5-5" :served_model "claude-haiku-5-5"
                              :usage {:input_tokens 10 :output_tokens 2}} end))
          (is (nil? (costs/credits-out ds)) (pr-str end))
          (Thread/sleep 5)))
      (finally (costs/use-db! nil)))))
