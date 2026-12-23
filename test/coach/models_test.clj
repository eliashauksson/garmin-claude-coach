(ns coach.models-test
  "Always the newest Claude model of each line: choosing, testing, switching and going back. The API is a stand-in."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [coach.claude :as claude]
            [coach.costs :as costs]
            [coach.db :as db]
            [coach.models :as models]
            [coach.paths :as paths]
            [coach.season :as season]
            [coach.test-helpers :as helpers :refer [error-body headers]])
  (:import (com.anthropic.errors AnthropicIoException BadRequestException InternalServerException NotFoundException
                                 PermissionDeniedException RateLimitException UnauthorizedException)))

(def ^:dynamic *today* "2027-01-04")

(use-fixtures :each
  helpers/without-models-file
  (fn [f]
    (with-redefs [season/today (fn [] *today*)]
      (binding [*out* (java.io.StringWriter.)] ; switches are printed
        (try (f) (finally (costs/use-db! nil)))))))

(defn- state! [m] (spit (models/state-file) (pr-str m)))
(defn- state [] (when (.isFile (models/state-file)) (edn/read-string (slurp (models/state-file)))))

(defn- bad-request [msg]
  (-> (BadRequestException/builder) (.headers (headers)) (.body (error-body "invalid_request_error" msg)) (.build)))
(def not-found
  (-> (NotFoundException/builder) (.headers (headers)) (.body (error-body "not_found_error" "model: gone")) (.build)))
(def unauthorized
  (-> (UnauthorizedException/builder) (.headers (headers))
      (.body (error-body "authentication_error" "invalid x-api-key")) (.build)))
(def forbidden
  (-> (PermissionDeniedException/builder) (.headers (headers))
      (.body (error-body "permission_error" "no permission")) (.build)))
(def rate-limited
  (-> (RateLimitException/builder) (.headers (headers)) (.body (error-body "rate_limit_error" "slow down")) (.build)))
(def overloaded
  (-> (InternalServerException/builder) (.statusCode 529) (.headers (headers))
      (.body (error-body "overloaded_error" "Overloaded")) (.build)))

;; ---------------------------------------------------------------------------

(deftest versions-test
  (is (= {:line "opus" :version [5 6]} (models/parse "claude-opus-5-6")))
  (is (= {:line "opus" :version [6 0]} (models/parse "claude-opus-6")))
  (testing "dated ids and variants with a suffix aren't chosen from"
    (doseq [id ["claude-haiku-4-5-20251001" "claude-opus-4-20250514" "claude-opus-5-7-fast" "claude-3-5-sonnet-20241022"
                "claude-opus-latest" "gpt-9" "" nil]]
      (is (nil? (models/parse id)) (str id))))
  (testing "versions compare as numbers, within one line"
    (is (models/newer? "claude-opus-5-10" "claude-opus-5-9"))
    (is (models/newer? "claude-opus-6" "claude-opus-5-9"))
    (is (models/newer? "claude-opus-5-1" "claude-opus-5"))
    (is (not (models/newer? "claude-opus-5-9" "claude-opus-5-10")))
    (is (not (models/newer? "claude-opus-5-6" "claude-opus-5-6")))
    (is (not (models/newer? "claude-opus-6" "claude-sonnet-5"))))
  (is (= ["5.6" "5.10" "6"] (map models/version-name ["claude-opus-5-6" "claude-opus-5-10" "claude-opus-6"])))
  (is (= ["haiku" "sonnet" "opus" nil nil]
         (map models/line-of ["claude-haiku-4-5-20251001" "claude-3-5-sonnet-20241022" "claude-opus-5" "gpt-9" nil]))))

(defn- listed [& ids] (for [id ids] {:id id :lifecycle "active"}))

(deftest candidate-test
  (let [pick (fn [models & [blocked]] (models/candidate models "claude-opus-5-6" (or blocked #{})))]
    (is (= "claude-opus-5-10" (pick (listed "claude-opus-5-9" "claude-opus-5-10" "claude-opus-5-7"))))
    (is (= "claude-opus-6-1" (pick (listed "claude-opus-5-9" "claude-opus-6-1"))) "a major version too")
    (is (nil? (pick (listed "claude-opus-5-6" "claude-opus-5-5" "claude-opus-4-8"))) "never down")
    (is (nil? (pick (listed "claude-sonnet-6" "claude-opus-5-7-20270101" "claude-opus-6-fast"))))
    (is (= "claude-opus-5-7" (pick (concat (listed "claude-opus-5-7") [{:id "claude-opus-5-8" :lifecycle "deprecated"}
                                                                       {:id "claude-opus-5-9" :lifecycle "retired"}])))
        "active ones only")
    (is (= "claude-opus-5-7" (pick (listed "claude-opus-5-7" "claude-opus-5-8") #{"claude-opus-5-8"})) "not blocked")))

(deftest fallback-test
  (is (= [true true false false false]
         (map models/fallback? ["claude-opus-5-6" "claude-opus-5-9" "claude-haiku-5-5" "claude-mythos-6"
                                "claude-opus-4-20250514"]))
      "by line, so a new model has it too; not for an id it can't parse"))

(deftest state-file-test
  (is (= "claude-opus-5-6" (models/current "opus")) "no file: the bundled model")
  (spit (models/state-file) "{not edn")
  (is (= "claude-opus-5-6" (models/current "opus")) "nor one that can't be read")
  (state! {"opus" {:current "claude-opus-5-7"}})
  (is (= ["claude-opus-5-7" "claude-sonnet-5-6"] (map models/current ["opus" "sonnet"])))
  (testing "an app update that brings a newer model wins, also when it was blocked before"
    (state! {"opus" {:current "claude-opus-5-5" :previous "claude-opus-5-4" :since "2026-10-01"
                     :blocked {"claude-opus-5-6" "2026-11-01"}}})
    (is (= "claude-opus-5-6" (models/current "opus")))
    (is (= {:id "opus" :label "Opus" :model "claude-opus-5-6" :version "5.6"} (second (models/overview)))
        "and the older story isn't told any more"))
  (testing "a model of another line isn't taken"
    (state! {"opus" {:current "claude-sonnet-9"}})
    (is (= "claude-opus-5-6" (models/current "opus")))))

(deftest overview-test
  (state! {"opus" {:current "claude-opus-5-7" :previous "claude-opus-5-6" :since "2027-01-03"
                   :blocked {"claude-opus-5-8" "2027-01-04" "claude-opus-5-1" "2026-01-01"}}})
  (is (= {:id "opus" :label "Opus" :model "claude-opus-5-7" :version "5.7"
          :changed {:since "2027-01-03" :from "5.6"} :turned_down {:version "5.8" :on "2027-01-04"}}
         (second (models/overview))))
  (is (= ["fable" "opus" "sonnet" "haiku"] (map :id (models/overview)))))

;; ---------------------------------------------------------------------------
;; The daily check

(def ^:private good-sessions @#'models/test-stops)

(defn- check!
  "models/check! with `ids` listed; `answer` is called with the request. Returns the models tested."
  [ids answer]
  (let [tested (atom [])]
    (models/check! (constantly (apply listed ids))
                   (fn [opts] (swap! tested conj (:model opts)) (answer opts)))
    @tested))

(defn- sessions
  "A stand-in answer with `xs`, by the model asked or by `served`."
  [xs & [served]]
  (fn [{:keys [model]}] {:response {:sessions xs} :usage {:model (or served model)}}))

(deftest check-switches-test
  (testing "a newer model that passes the test is taken over"
    (let [sent (atom nil)]
      (is (= ["claude-opus-5-7"] (check! ["claude-opus-5-6" "claude-opus-5-7" "claude-sonnet-5-6"]
                                         (fn [opts] (reset! sent opts) ((sessions good-sessions) opts)))))
      (is (= "claude-opus-5-7" (models/current "opus")))
      (is (= {"opus" {:current "claude-opus-5-7" :previous "claude-opus-5-6" :since "2027-01-04"}} (state)))
      (testing "with a request in the app's own form that every language leaves alone"
        (is (= [:test "low"] ((juxt :task :effort) @sent)))
        (is (every? #(contains? @sent %) [:knowledge :system :messages :schema]))
        (is (str/includes? (:ref @sent) "claude-opus-5-7")))))
  (testing "nothing newer: nothing tested"
    (is (= [] (check! ["claude-opus-5-7" "claude-opus-5-6"] (sessions good-sessions)))))
  (testing "the next one remembers which it replaced"
    (check! ["claude-opus-6"] (sessions good-sessions))
    (is (= {:current "claude-opus-6" :previous "claude-opus-5-7" :since "2027-01-04"} (get (state) "opus")))))

(deftest served-with-a-date-test
  (check! ["claude-opus-5-7"] (sessions good-sessions "claude-opus-5-7-20270104"))
  (is (= "claude-opus-5-7" (models/current "opus")) "a date after the id is the same model"))

(deftest check-stays-test
  (doseq [[why answer] {"a short list"  (sessions (butlast good-sessions))
                        "a wrong value" (sessions (assoc-in good-sessions [1 :minutes] 56))
                        "no list"       (sessions nil)
                        "a fallback model's answer" (sessions good-sessions "claude-opus-4-8")
                        "another candidate's"       (sessions good-sessions "claude-opus-5-70")
                        "nobody's"                  (constantly {:response {:sessions good-sessions}})
                        "a 400"         (fn [_] (throw (bad-request "thinking: not supported")))
                        "a cut answer"  (fn [_] (throw (ex-info "stopped early" {:stop_reason "max_tokens"})))}]
    (testing why
      (.delete (models/state-file))
      (is (= ["claude-opus-5-7"] (check! ["claude-opus-5-7"] answer)))
      (is (= "claude-opus-5-6" (models/current "opus")))
      (testing "is tested once a day, however often the app starts"
        (is (= [] (check! ["claude-opus-5-7"] (sessions good-sessions))))
        (is (= ["claude-opus-5-8"] (check! ["claude-opus-5-8"] answer)) "but a newer one is"))
      (testing "and again the next day"
        (binding [*today* "2027-01-05"]
          (is (= ["claude-opus-5-8"] (check! ["claude-opus-5-8"] (sessions good-sessions))))
          (is (= {:current "claude-opus-5-8" :previous "claude-opus-5-6" :since "2027-01-05"}
                 (get (state) "opus"))))))))

(deftest check-records-nothing-when-untested-test
  (doseq [e [(ex-info "no credits" {:type :no-credits}) unauthorized (AnthropicIoException. "no network")]]
    (is (thrown? Exception (check! ["claude-opus-5-7"] (fn [_] (throw e)))))
    (is (nil? (state)) (ex-message e)))
  (testing "a failing list changes nothing either"
    (is (thrown? Exception (models/check! (fn [] (throw (AnthropicIoException. "no network"))) (sessions []))))
    (is (nil? (state)))))

(deftest check-skips-blocked-test
  (state! {"opus" {:blocked {"claude-opus-5-7" "2027-01-01"}}})
  (is (= [] (check! ["claude-opus-5-7"] (sessions good-sessions))))
  (is (= ["claude-opus-5-8"] (check! ["claude-opus-5-7" "claude-opus-5-8"] (sessions good-sessions)))))

;; ---------------------------------------------------------------------------
;; Going back

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-models" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- request-with
  "claude/request with a stand-in API: `api` maps a model to its answer, a throwable or a stop reason.
  -> {:models sent, :result or :error, :logged [[model status]]}"
  [api opts]
  (let [sent (atom []) ds (temp-ds)]
    (costs/use-db! ds)
    (with-redefs-fn {#'claude/request* (fn [{:keys [model]}]
                                         (swap! sent conj model)
                                         (let [a (get api model)]
                                           (cond (instance? Throwable a) (throw a)
                                                 (string? a) {:stop a :usage-raw {}}
                                                 :else {:response a :usage {} :usage-raw {} :stop "end_turn"})))}
      #(let [r (try {:result (:response (claude/request (merge {:system "x" :messages [[:user "y"]] :schema {}
                                                                :task :week_plan} opts)))}
                    (catch Throwable e {:error e}))]
         (assoc r :sent @sent
                :logged (map (juxt :model_requested :status)
                             (db/query ds ["SELECT model_requested, status FROM api_calls ORDER BY id"])))))))

(def on-5-8 {"opus" {:current "claude-opus-5-8" :previous "claude-opus-5-7" :since "2027-01-03"}})

(deftest go-back-test
  (doseq [e [(bad-request "thinking: not supported") not-found]]
    (state! on-5-8)
    (let [r (request-with {"claude-opus-5-8" e "claude-opus-5-7" {:ok 1}} {})]
      (is (= {:ok 1} (:result r)) "the athlete gets the answer")
      (is (= ["claude-opus-5-8" "claude-opus-5-7"] (:sent r)))
      (is (= [["claude-opus-5-8" "error"] ["claude-opus-5-7" "ok"]] (:logged r)) "both are logged")
      (is (= "claude-opus-5-7" (models/current "opus")))
      (is (= {:version "5.8" :on "2027-01-04"} (:turned_down (second (models/overview)))))))
  (testing "a request that was under way on the new model meanwhile is answered too"
    (is (= "claude-opus-5-7" (models/retry-model "claude-opus-5-8"))))
  (testing "5.7 rejected as well: back to the bundled model, which is never left"
    (is (= {:ok 2} (:result (request-with {"claude-opus-5-7" not-found "claude-opus-5-6" {:ok 2}} {}))))
    (is (= "claude-opus-5-6" (models/current "opus")))
    (let [before (state)
          r      (request-with {"claude-opus-5-6" not-found} {})]
      (is (= not-found (:error r)))
      (is (= ["claude-opus-5-6"] (:sent r)))
      (is (= before (state))))))

(deftest go-back-to-a-newer-bundled-model-test
  (state! {"opus" {:current "claude-opus-5-8" :previous "claude-opus-5-5" :since "2026-11-01"}})
  (is (= ["claude-opus-5-8" "claude-opus-5-6"]
         (:sent (request-with {"claude-opus-5-8" not-found "claude-opus-5-6" {:ok 1}} {})))
      "an app update since the switch brought a newer one than the previous"))

(deftest not-the-models-fault-test
  (let [first-error (bad-request "messages: too long")]
    (testing "rejected on both: the first error, and nothing changes"
      (doseq [second-answer [(bad-request "messages: too long, too") "refusal"]]
        (state! on-5-8)
        (is (identical? first-error (:error (request-with {"claude-opus-5-8" first-error
                                                           "claude-opus-5-7" second-answer} {}))))
        (is (= on-5-8 (state))))))
  (testing "other errors aren't tried again"
    (doseq [e [(bad-request "Your credit balance is too low to access the Anthropic API.") unauthorized overloaded
               (ex-info "boom" {}) "max_tokens"]]
      (state! on-5-8)
      (is (= ["claude-opus-5-8"] (:sent (request-with {"claude-opus-5-8" e "claude-opus-5-7" {:ok 1}} {}))))
      (is (= on-5-8 (state)))))
  (testing "nor is a test request or one that names its model"
    (doseq [opts [{:task :test} {:model "claude-opus-5-8"}]]
      (state! on-5-8)
      (is (= 1 (count (:sent (request-with {"claude-opus-5-8" not-found "claude-opus-5-7" {:ok 1}} opts)))))
      (is (= on-5-8 (state))))))

;; ---------------------------------------------------------------------------
;; After a rejected batch request

(defn- recheck!
  "models/recheck! of `model`; returns the models tested."
  [model answer]
  (let [tested (atom [])]
    (models/recheck! (fn [opts] (swap! tested conj (:model opts)) (answer opts)) model)
    @tested))

(deftest recheck-test
  (testing "the model fails the test too: back, and blocked"
    (doseq [[why answer] {"rejected"     (fn [_] (throw (bad-request "thinking: not supported")))
                          "gone"         (fn [_] (throw not-found))
                          "wrong answer" (sessions (butlast good-sessions))
                          "cut off"      (fn [_] (throw (ex-info "stopped early" {:stop_reason "max_tokens"})))
                          "a fallback"   (sessions good-sessions "claude-opus-4-8")}]
      (state! on-5-8)
      (is (= ["claude-opus-5-8"] (recheck! "claude-opus-5-8" answer)) why)
      (is (= {:current "claude-opus-5-7" :blocked {"claude-opus-5-8" "2027-01-04"}}
             (dissoc (get (state) "opus") :tested)) why)))
  (testing "it passes: the request was at fault; tested once a day"
    (state! on-5-8)
    (is (= ["claude-opus-5-8"] (recheck! "claude-opus-5-8" (sessions good-sessions))))
    (is (= "claude-opus-5-8" (models/current "opus")))
    (is (= [] (recheck! "claude-opus-5-8" (fn [_] (throw not-found)))))
    (is (= "claude-opus-5-8" (models/current "opus")))
    (check! ["claude-opus-5-9"] (sessions nil))
    (is (= [] (recheck! "claude-opus-5-8" (fn [_] (throw not-found)))) "a newer one's failed test doesn't change that")
    (is (= {:since "2027-01-03" :from "5.7"} (:changed (second (models/overview)))) "Settings still tells the switch")
    (binding [*today* "2027-01-05"]
      (is (= ["claude-opus-5-8"] (recheck! "claude-opus-5-8" (fn [_] (throw not-found)))))
      (is (= "claude-opus-5-7" (models/current "opus"))))))

(deftest recheck-that-could-not-be-made-test
  (doseq [e [(ex-info "no credits" {:type :no-credits}) (ex-info "no key" {:type :no-api-key}) unauthorized overloaded
             rate-limited forbidden (AnthropicIoException. "no network")]]
    (state! on-5-8)
    (is (= ["claude-opus-5-8"] (recheck! "claude-opus-5-8" (fn [_] (throw e)))) "and nothing is thrown")
    (is (= "claude-opus-5-8" (models/current "opus")) (ex-message e))
    (is (= ["claude-opus-5-8"] (recheck! "claude-opus-5-8" (sessions good-sessions))) "it wasn't the day's test")))

(deftest recheck-only-a-model-on-trial-test
  (state! on-5-8)
  (is (= [] (recheck! "claude-opus-5-7" (fn [_] (throw not-found)))) "no longer in use")
  (is (= [] (recheck! "claude-sonnet-5-6" (fn [_] (throw not-found)))) "bundled")
  (is (= [] (recheck! "gpt-9" (fn [_] (throw not-found)))))
  (is (= on-5-8 (state))))

;; ---------------------------------------------------------------------------
;; The lock

(defn- free?
  "Could another app change the state now?"
  []
  @(future (not= paths/busy (paths/try-lock "claude-models" (constantly :mine)))))

(deftest one-change-at-a-time-test
  (testing "nothing is sent while the lock is held"
    (let [seen (atom [])]
      (check! ["claude-opus-5-7"] (fn [opts] (swap! seen conj (free?)) ((sessions good-sessions) opts)))
      (state! on-5-8)
      (recheck! "claude-opus-5-8" (fn [opts] (swap! seen conj (free?)) ((sessions good-sessions) opts)))
      (is (= [true true] @seen))))
  (testing "a change waits for whoever holds it"
    (state! on-5-8)
    (let [change (paths/with-lock "claude-models"
                   #(let [f (future (models/go-back! "claude-opus-5-8"))]
                      (is (= ::waits (deref f 300 ::waits)))
                      (is (= on-5-8 (state)))
                      f))]
      @change
      (is (= "claude-opus-5-7" (models/current "opus")))))
  (testing "going back never throws, whatever happens to the file or the lock"
    (state! on-5-8)
    (with-redefs [paths/with-lock (fn [& _] (throw (java.io.IOException. "disk full")))]
      (is (nil? (models/go-back! "claude-opus-5-8")))
      (is (= [] (recheck! "claude-opus-5-8" (sessions good-sessions)))))))
