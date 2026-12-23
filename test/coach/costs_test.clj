(ns coach.costs-test
  (:require [clojure.data.json :as json]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [coach.costs :as costs]
            [coach.db :as db]
            [coach.models :as models]
            [coach.test-helpers :as helpers]
            [next.jdbc :as jdbc]))

(use-fixtures :each helpers/without-models-file)

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-costs" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- close? [a b] (< (Math/abs (- a b)) 1e-9))

;; Shaped like the API's usage JSON (as the SDK's mapper writes it).
(def plain
  {:input_tokens 3000 :output_tokens 9000 :cache_read_input_tokens 0
   :cache_creation_input_tokens 8000
   :cache_creation {:ephemeral_5m_input_tokens 8000 :ephemeral_1h_input_tokens 0}})

(def fallback
  {:input_tokens 12 :output_tokens 34 :cache_read_input_tokens 5 :cache_creation_input_tokens 100
   :iterations [{:type "message" :input_tokens 1000 :output_tokens 2000
                 :cache_read_input_tokens 0 :cache_creation_input_tokens 0}
                {:type "fallback_message" :model "claude-opus-4-8" :input_tokens 1000 :output_tokens 2000
                 :cache_read_input_tokens 0 :cache_creation_input_tokens 0}]})

(deftest lines-test
  (testing "one model: the same as the old single-model formula"
    (let [[l] (costs/lines plain "claude-opus-5-5")]
      (is (= "claude-opus-5-5" (:model l)))
      (is (close? 0.232 (:cost_usd l)))))
  (testing "1-hour cache writes cost 2x input"
    (let [[l] (costs/lines {:cache_creation_input_tokens 1000000
                            :cache_creation {:ephemeral_5m_input_tokens 0 :ephemeral_1h_input_tokens 1000000}}
                           "claude-opus-5-5")]
      (is (close? 8.0 (:cost_usd l)))))
  (testing "Sonnet reads its cache at a twentieth of its input price"
    (let [[l] (costs/lines {:cache_read_input_tokens 1000000} "claude-sonnet-5-6")]
      (is (close? 0.10 (:cost_usd l)))))
  (testing "a fallback is priced per model, from usage.iterations"
    (let [ls (costs/lines fallback "claude-opus-4-8" "claude-opus-5-5")
          by (into {} (map (juxt :model identity) ls))]
      (is (= #{"claude-opus-5-5" "claude-opus-4-8"} (set (keys by))))
      (is (close? 0.044 (:cost_usd (by "claude-opus-5-5"))) "1k in x $4 + 2k out x $20")
      (is (close? 0.055 (:cost_usd (by "claude-opus-4-8"))) "1k in x $5 + 2k out x $25")
      (is (close? 0.099 (:cost_usd (costs/summarise ls))))))
  (testing "an unknown model has no price rather than a wrong one"
    (is (nil? (:cost_usd (costs/summarise (costs/lines plain "claude-new-9")))))))

(deftest estimated-price-test
  (testing "a version without a price of its own gets the newest older one of its line, marked"
    (is (= (assoc (costs/prices "claude-opus-5-6") :estimated true) (costs/price-of "claude-opus-5-7")))
    (is (= (assoc (costs/prices "claude-opus-5-6") :estimated true) (costs/price-of "claude-opus-6")))
    (is (= (assoc (costs/prices "claude-opus-5") :estimated true) (costs/price-of "claude-opus-5-3"))
        "older than it, not the newest there is"))
  (testing "a known price is no estimate"
    (is (= (costs/prices "claude-opus-5-5") (costs/price-of "claude-opus-5-5"))))
  (testing "no price: an unknown line, a version before all priced ones"
    (is (nil? (costs/price-of "claude-mythos-6")))
    (is (nil? (costs/price-of "claude-opus-4-1"))))
  (testing "a priced line says so"
    (is (= [true 0.232] ((juxt :estimated :cost_usd) (first (costs/lines plain "claude-opus-5-7")))))
    (is (not (contains? (first (costs/lines plain "claude-opus-5-6")) :estimated))))
  (testing "a model that answers under a dated id costs the same, so spending limits count it"
    (is (= (costs/lines plain "claude-opus-5-7") (costs/lines plain "claude-opus-5-7-20270104")))
    (is (= (costs/lines plain "claude-opus-5-6") (costs/lines plain "claude-opus-5-6-20261201")))))

(deftest estimates-in-the-overview-test
  (let [ds (temp-ds)]
    (spit (models/state-file) (pr-str {"opus" {:current "claude-opus-5-8"}}))
    (try
      (costs/use-db! ds)
      (doseq [m ["claude-opus-5-7" "claude-sonnet-5-6"]]
        (costs/log! {:task :week_plan :model m :usage plain :served_model m :stop_reason "end_turn"}))
      (let [{:keys [prices requests by_model by_setting by_task unpriced totals this_month daily limits]}
            (costs/overview ds nil)
            marked (fn [k rows] (into {} (map (juxt k :estimated)) rows))
            each   {"claude-opus-5-7" true "claude-sonnet-5-6" false}]
        (is (= each (marked :model_requested requests)))
        (is (= each (marked :key by_model)))
        (is (= each (marked :model by_setting)))
        (is (= {"week_plan" true} (marked :key by_task)) "a sum with an estimate in it is one")
        (is (zero? unpriced))
        (testing "every other sum with an estimate in it says so"
          (is (true? (:estimated totals)))
          (is (true? (:estimated this_month)))
          (is (= [true] (map :estimated daily)))
          (is (= [true true] (map :estimated ((juxt :spent_today :spent_month) (first (:athletes limits))))))
          (let [a (costs/athlete-totals ds nil)]
            (is (= [true true [true]] [(:estimated a) (:estimated (:this_month a)) (map :estimated (:daily a))]))))
        (testing "the price list: the models in use, and a used one that no longer is"
          (is (= {"claude-opus-5-8" true "claude-opus-5-7" true "claude-sonnet-5-6" nil "claude-haiku-5-5" nil
                  "claude-fable-5-2" nil}
                 (update-vals prices :estimated)))))
      (finally (costs/use-db! nil)))))

(deftest no-estimate-no-mark-test
  (let [ds (temp-ds)]
    (try
      (costs/use-db! ds)
      (costs/log! {:task :week_plan :model "claude-opus-5-6" :usage plain :served_model "claude-opus-5-6"
                   :stop_reason "end_turn"})
      (let [{:keys [totals this_month daily limits]} (costs/overview ds nil)
            a (costs/athlete-totals ds nil)]
        (is (not-any? true? [(:estimated totals) (:estimated this_month) (:estimated (first daily)) (:estimated a)
                             (:estimated (:this_month a)) (:estimated (first (:daily a)))
                             (:estimated (:spent_today (first (:athletes limits))))])))
      (finally (costs/use-db! nil)))))

(deftest unfinished-answers-test
  (let [ds (temp-ds)
        log (fn [m] (costs/log! (merge {:task :week_plan :model "claude-opus-5-6" :served_model "claude-opus-5-6"
                                        :effort "high" :usage plain} m)))]
    (try
      (costs/use-db! ds)
      (log {:stop_reason "end_turn"})
      (log {:stop_reason "max_tokens" :error "max_tokens"})
      (let [o (costs/overview ds nil)]
        (is (= [2 1] ((juxt :requests :errors) (:totals o))))
        (is (close? 0.464 (:cost_usd (:totals o))) "billed all the same")
        (is (close? 0.464 (:cost_usd (:today (costs/spent ds)))) "and counted in the limits")
        (is (= [1] (map :requests (:by_setting o))) "but not in the averages")
        (is (= ["error" "max_tokens"] ((juxt :status :error) (first (:requests o))))))
      (log {:model "claude-new-9" :served_model "claude-new-9" :stop_reason "max_tokens" :error "max_tokens"})
      (is (= 1 (:unpriced (costs/overview ds nil))) "one without a price is still reported")
      (finally (costs/use-db! nil)))))

(deftest log-and-overview-test
  (let [ds (temp-ds)]
    (testing "nothing is logged without a DB (tests, REPL)"
      (costs/use-db! nil)
      (costs/log! {:task :week_plan :model "claude-opus-5-5" :usage plain})
      (is (empty? (db/query ds ["SELECT * FROM api_calls"]))))
    (try
      (costs/use-db! ds)
      (costs/log! {:task :week_plan :ref "proposal 9" :model "claude-opus-5-5" :effort "high"
                   :usage plain :served_model "claude-opus-5-5" :stop_reason "end_turn" :duration_ms 1200})
      (costs/log! {:task :athlete_chat :model "claude-opus-5-5" :effort "low"
                   :usage fallback :served_model "claude-opus-4-8" :stop_reason "end_turn"})
      (costs/log! {:task :athlete_chat :model "claude-opus-5-5" :error "Connection refused"})
      (let [o (costs/overview ds nil)]
        (is (= 3 (get-in o [:totals :requests])))
        (is (= 1 (get-in o [:totals :errors])))
        (is (close? (+ 0.232 0.099) (get-in o [:all_time :cost_usd])))
        (is (= ["week_plan" "athlete_chat"] (map :key (:by_task o))) "most expensive first")
        (is (= {"claude-opus-5-5" 0.276 "claude-opus-4-8" 0.055}
               (into {} (for [m (:by_model o) :when (pos? (:cost_usd m))]
                          [(:key m) (/ (Math/round (* 1000 (:cost_usd m))) 1000.0)])))
            "a fallback request counts toward both models")
        (is (= "claude-opus-5-5, claude-opus-4-8" (:model_used (second (:requests o)))))
        (is (= "error" (:status (first (:requests o))))))
      (finally (costs/use-db! nil)))))

(deftest import-earlier-test
  (let [ds (temp-ds)
        old {:input_tokens 3000 :output_tokens 9000 :cache_read 0 :cache_write 8000 :stop_reason "end_turn"}]
    (db/query ds ["INSERT INTO plan_proposals (monday, status, model, kind, usage, created_at, updated_at)
                   VALUES ('2026-11-02', 'closed', 'claude-opus-5-5', 'week', ?, '2026-10-29T21:51:00Z', 'x')
                   RETURNING id" (json/write-str old)])
    (is (= 1 (costs/import-earlier! ds)))
    (is (zero? (costs/import-earlier! ds)) "only once")
    (let [[r] (db/query ds ["SELECT * FROM api_calls"])]
      (is (= ["week_plan" "imported"] [(:task r) (:source r)]))
      (is (close? 0.232 (:cost_usd r))))))

(deftest athlete-totals-test
  (let [ds    (temp-ds)
        today (str (java.time.LocalDate/now))
        add!  (fn [at cost in out cr]
                (jdbc/execute! ds ["INSERT INTO api_calls (at, task, model_requested, status, input_tokens,
                                          output_tokens, cache_read, cost_usd) VALUES (?,?,?,?,?,?,?,?)"
                                        at "week_plan" "claude-opus-5-5" "ok" in out cr cost]))]
    (is (= 0 (:requests (costs/athlete-totals ds nil))) "no requests: zeros, not nil")
    (add! "2020-01-01T10:00:00Z" 1.0 100 10 0)
    (add! (str today "T00:00:01Z") 0.5 200 20 1000)
    (let [all    (costs/athlete-totals ds nil)
          recent (costs/athlete-totals ds today)]
      (is (= 2 (:requests all)))
      (is (close? 1.5 (:cost_usd all)))
      (is (= 1300 (:input_tokens all)) "input counts cached tokens too, like the rest of the page")
      (is (= 30 (:output_tokens all)))
      (is (= 1 (:requests recent)))
      (is (close? 0.5 (:cost_usd (:this_month all))))
      (is (= 2 (count (:daily all))) "one entry per day, oldest first")
      (is (= 1 (:requests (last (:daily all)))))
      (is (= 1 (count (:daily recent)))))
    (is (nil? (costs/by-athlete ds nil)) "one athlete: no per-athlete table")))

(deftest daily-totals-test
  (let [rows [{:at "2020-01-01T10:00:00Z" :cost_usd 1.0} {:at "2020-01-01T10:05:00Z" :cost_usd nil}
              {:at "2020-01-03T10:00:00Z" :cost_usd 0.25}]
        r    (costs/daily-totals rows)]
    (is (= 2 (count r)))
    (is (= 2 (:requests (first r))) "a request without a cost still counts")
    (is (close? 1.0 (:cost_usd (first r))))
    (is (= [] (costs/daily-totals [])))))
