(ns coach.costs
  "A log of every Claude API request (coach.claude/request writes it), with
  the cost of each computed when it ran, the way the Claude platform bills it:
  token counts from the response × that model's list prices.

  Costs are stored per request and never recomputed, so a later price change
  doesn't rewrite history. A request served by a fallback model is priced per
  model, from the response's usage.iterations."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [coach.context :as context]
            [coach.db :as db]
            [coach.i18n :as i18n]
            [coach.models :as models]
            [coach.paths :as paths]
            [next.jdbc :as jdbc]))

;; ---------------------------------------------------------------------------
;; Prices

(def prices
  "USD per million tokens (Anthropic list prices, Dec 2026). Cache writes:
  5-minute TTL = 1.25x input, 1-hour TTL = 2x input. Haiku 5.5 is priced for
  prompts up to 100K tokens; the coach's prompts are far below that."
  (let [p (fn [in out read] {:input in :output out :cache_read read
                             :cache_write_5m (* 1.25 in) :cache_write_1h (* 2.0 in)})]
    {"claude-fable-5-2"  (p 8.0 40.0 0.20)
     "claude-fable-5-1"  (p 10.0 50.0 0.25)
     "claude-fable-5"    (p 10.0 50.0 1.00)
     "claude-opus-5-6"   (p 4.0 20.0 0.20)
     "claude-opus-5-5"   (p 4.0 20.0 0.20)
     "claude-opus-5"     (p 5.0 25.0 0.50)
     "claude-opus-4-8"   (p 5.0 25.0 0.50)
     "claude-opus-4-7"   (p 5.0 25.0 0.50)
     "claude-sonnet-5-6" (p 2.0 10.0 0.10)
     "claude-sonnet-5-5" (p 2.0 10.0 0.10)
     "claude-sonnet-5"   (p 2.0 10.0 0.20)
     "claude-haiku-5-5"  (p 0.10 0.50 0.01)}))

(defn price-of
  "Pure: a model's prices. One without its own entry gets those of the newest priced version of its line that is
  older, marked :estimated, so its costs count before an app update brings the real price. nil without one."
  [model]
  (or (prices model)
      (when-let [older (models/newest (filter #(models/newer? model %) (keys prices)))]
        (assoc (prices older) :estimated true))))

(def batch-factor "Message Batches API requests cost half." 0.5)

(def usd->chf
  "Approximate exchange rate for showing costs in CHF. Anthropic bills in USD;
  this is only for display."
  0.81)

(def token-keys [:input_tokens :output_tokens :cache_read :cache_write_5m :cache_write_1h])

(def ^:private price-key
  {:input_tokens :input :output_tokens :output :cache_read :cache_read
   :cache_write_5m :cache_write_5m :cache_write_1h :cache_write_1h})

(defn line-cost
  "Pure: USD for one model's tokens, or nil if the model has no known price.
  `factor` scales the list price (batch-factor for batch requests)."
  ([model tokens] (line-cost model tokens 1.0))
  ([model tokens factor]
   (when-let [p (price-of model)]
     (* factor (reduce + (for [k token-keys] (* (or (get tokens k) 0) (p (price-key k)) 1e-6)))))))

(defn- n [x] (if (number? x) (long x) 0))

(defn- tokens-of
  "API usage map (snake_case, as the API sends it) -> our token keys. Cache
  creation without the 5m/1h split counts as 5m (the default TTL)."
  [u]
  (let [w5 (get-in u [:cache_creation :ephemeral_5m_input_tokens])
        w1 (get-in u [:cache_creation :ephemeral_1h_input_tokens])
        total-w (n (:cache_creation_input_tokens u))]
    {:input_tokens   (n (:input_tokens u))
     :output_tokens  (n (:output_tokens u))
     :cache_read     (n (:cache_read_input_tokens u))
     :cache_write_5m (if (or w5 w1) (n w5) total-w)
     :cache_write_1h (n w1)}))

(defn- priced
  "One line: `tokens` with the model (without a date, or it had no price), its cost and, when the price is an
  estimate, :estimated."
  [model tokens factor]
  (let [model (models/undated model)]
    (cond-> (assoc tokens :model model :cost_usd (line-cost model tokens factor))
      (:estimated (price-of model)) (assoc :estimated true))))

(defn lines
  "Pure: the API's usage map -> one priced line per model that ran.
  With usage.iterations (a fallback), each iteration is its own line: the
  plain \"message\" iteration ran on the requested model, fallback ones
  name theirs. Without iterations, everything ran on `served-model`."
  ([usage served-model] (lines usage served-model served-model 1.0))
  ([usage served-model requested-model] (lines usage served-model requested-model 1.0))
  ([usage served-model requested-model factor]
  (let [its (filter map? (:iterations usage))]
    (if (seq its)
      (vec (for [[model grp] (group-by #(or (:model %) requested-model) its)
                 :let [t (apply merge-with + (map tokens-of grp))]]
             (priced model t factor)))
      [(priced served-model (tokens-of usage) factor)]))))

(defn summarise
  "Pure: lines -> totals for one request (cost nil if any line is unpriced)."
  [ls]
  (let [costs (map :cost_usd ls)]
    (merge (apply merge-with + (map #(select-keys % token-keys) ls))
           {:cost_usd (when (every? some? costs) (reduce + 0.0 costs))
            :models   (vec (distinct (map :model ls)))})))

;; ---------------------------------------------------------------------------
;; Storage

(defonce ^{:doc "The DB requests are logged to; set by the dashboard on start.
  nil (tests, REPL) means requests aren't logged."}
  log-ds (context/per-athlete-atom nil))

(defn use-db! [ds] (reset! log-ds ds))

(defn insert! [ds {:keys [lines] :as row}]
  (let [cols [:at :task :ref :model_requested :model_used :effort :status :stop_reason :error
              :input_tokens :output_tokens :cache_read :cache_write_5m :cache_write_1h
              :cost_usd :duration_ms :request_id :lines :usage_raw :source :error_type :batch]
        row  (-> (merge (zipmap token-keys (repeat 0)) {:batch 0} row)
                 (update :lines #(some-> % json/write-str))
                 (update :usage_raw #(some-> % json/write-str))
                 (update :source #(or % "logged")))]
    (jdbc/execute! ds (into [(str "INSERT INTO api_calls (" (str/join ", " (map name cols)) ") VALUES ("
                                  (str/join ", " (repeat (count cols) "?")) ")")]
                            (map #(get row %) cols)))
    (some? lines)))

(defn log!
  "Records one request. `call`: {:task :ref :model :effort :duration_ms} plus,
  on success, {:usage <API usage map> :served_model :stop_reason :request_id}
  or, on failure, {:error msg}; both for an answer that didn't finish: it
  failed, but is billed. Never throws: logging must not break a request."
  [{:keys [task ref model effort duration_ms usage served_model stop_reason request_id error error_type batch?]}]
  (when-let [ds @log-ds]
    (try
      (let [ls  (when usage (lines usage (or served_model model) model (if batch? batch-factor 1.0)))
            sum (when ls (summarise ls))]
        (insert! ds (merge {:at (str (java.time.Instant/now)) :task (name task) :ref (some-> ref str)
                            :model_requested model :model_used (some->> (:models sum) (str/join ", "))
                            :effort (some-> effort str/lower-case)
                            :status (cond error "error" (= "refusal" stop_reason) "refused" :else "ok")
                            :stop_reason stop_reason :error error :error_type error_type
                            :batch (if batch? 1 0)
                            :duration_ms duration_ms :request_id request_id
                            :lines ls :usage_raw usage}
                           (select-keys sum (conj token-keys :cost_usd)))))
      (catch Throwable e
        (println "Could not log the API request:" (ex-message e))))))

;; ---------------------------------------------------------------------------
;; Earlier requests: the week/adjustment proposals and season plans stored
;; their usage before this log existed. Imported once.

(defn- old-usage->tokens [u]
  {:input_tokens (n (:input_tokens u)) :output_tokens (n (:output_tokens u))
   :cache_read (n (:cache_read u)) :cache_write_5m (n (:cache_write u)) :cache_write_1h 0})

(defn import-earlier!
  "Copies usage stored on plan_proposals and season_plans into api_calls,
  once. Returns how many requests were imported."
  [ds]
  (if (db/get-state ds :api_calls_imported)
    0
    (let [rows (concat
                (for [p (db/query ds
                                  ["SELECT id, kind, model, usage, created_at FROM plan_proposals WHERE usage IS NOT NULL"])]
                  (assoc p :task (if (= "adjust" (:kind p)) "adjust" "week_plan") :ref (str "proposal " (:id p))))
                (for [p (db/query ds ["SELECT id, model, usage, created_at FROM season_plans WHERE usage IS NOT NULL"])]
                  (assoc p :task "season_plan" :ref (str "season plan " (:id p)))))]
      (doseq [{:keys [model usage created_at task ref]} rows
              :let [u (json/read-str usage :key-fn keyword)
                    t (old-usage->tokens u)
                    line (priced model t 1.0)]]
        (insert! ds (merge t {:at created_at :task task :ref ref
                              :model_requested model :model_used model :effort "high"
                              :status "ok" :stop_reason (:stop_reason u)
                              :cost_usd (:cost_usd line)
                              :lines [line]
                              :source "imported"})))
      (db/set-state! ds :api_calls_imported (str (java.time.Instant/now)))
      (count rows))))

;; ---------------------------------------------------------------------------
;; Overview (what the Costs page shows)

(defn- cost-sum
  "{:cost_usd :requests :estimated} of request rows. A sum with an estimated price in it is an estimate."
  [rows]
  {:cost_usd (reduce + 0.0 (keep :cost_usd rows)) :requests (count rows) :estimated (boolean (some :estimated rows))})

(defn- group-sums
  "Request rows -> per-group totals, most expensive first."
  [rows k]
  (->> (group-by k rows)
       (map (fn [[g rs]]
              (merge (cost-sum rs)
                     {:key g :errors (count (remove #(= "ok" (:status %)) rs))}
                     (into {} (for [t token-keys] [t (reduce + 0 (map #(or (get % t) 0) rs))])))))
       (sort-by :cost_usd >)
       vec))

(defn- by-model
  "Per-model totals from each request's priced lines (a fallback request
  counts toward both models)."
  [rows]
  (group-sums (for [r rows
                    l (or (:lines r)
                          [{:model (or (:model_used r) (:model_requested r))}])]
                (assoc (merge (select-keys r [:status]) l) :model (or (:model l) "unknown")))
              :model))

(defn- page-prices
  "The price list for the page: of the models in use now and of the `used` ones, marked :estimated where they are."
  [used]
  (into {} (for [m (concat (map :model (models/overview)) used) :let [p (price-of m)] :when p] [m p])))

(defn credits-out
  "Pure-ish: {:since at} when the latest Claude request failed for lack of
  credits (and none has been answered since, finished or not), else nil."
  [ds]
  (let [last (first (db/query ds ["SELECT at, status, error_type FROM api_calls
                                   WHERE status = 'ok' OR usage_raw IS NOT NULL OR error_type IS NOT NULL
                                   ORDER BY at DESC LIMIT 1"]))]
    (when (= "no_credits" (:error_type last))
      {:since (:at last)})))

(defn local-date
  "\"2026-11-01T23:30:00Z\" -> the local calendar date (here: 2026-11-02)."
  [instant]
  (str (.toLocalDate (.atZone (java.time.Instant/parse instant) (java.time.ZoneId/systemDefault)))))

(def ^:private estimated-sql
  "Of a request in api_calls: was it priced with an estimate (`priced`)? 1 or 0."
  "coalesce(lines LIKE '%\"estimated\":true%', 0)")

(defn- cost-since
  "cost-sum of the requests from the instant or ISO date `since` on."
  [ds since]
  (update (first (db/query ds [(str "SELECT coalesce(sum(cost_usd), 0) AS cost_usd, count(*) AS requests,
                                            coalesce(max(" estimated-sql "), 0) AS estimated
                                     FROM api_calls WHERE at >= ?") since]))
          :estimated pos?))

(defn- this-month [ds] (cost-since ds (str (subs (str (java.time.LocalDate/now)) 0 7) "-01")))

(def ^:private athlete-sums-sql
  "SELECT count(*) AS requests, coalesce(sum(cost_usd), 0) AS cost_usd,
          coalesce(sum(input_tokens), 0) + coalesce(sum(cache_read), 0)
            + coalesce(sum(cache_write_5m), 0) + coalesce(sum(cache_write_1h), 0) AS input_tokens,
          coalesce(sum(output_tokens), 0) AS output_tokens
   FROM api_calls")

(defn daily-totals
  "Pure: `rows` (api_calls with :at, :cost_usd and :estimated) as [{:date :cost_usd :requests :estimated}] per
  local calendar day, oldest first."
  [rows]
  (->> rows
       (group-by #(local-date (:at %)))
       (map (fn [[d rs]] (assoc (cost-sum rs) :date d)))
       (sort-by :date)
       vec))

(defn athlete-totals
  "One athlete's Claude costs from `from` (ISO date; nil = all), this month (as cost-sum), and per day, each saying
  whether an estimated price is in it."
  [ds from]
  (let [where (fn [sql] (if from [(str sql " WHERE at >= ?") from] [sql]))
        rows  (map #(update % :estimated pos?)
                   (db/query ds (where (str "SELECT at, cost_usd, " estimated-sql " AS estimated FROM api_calls"))))]
    (assoc (first (db/query ds (where athlete-sums-sql)))
           :estimated (boolean (some :estimated rows))
           :this_month (this-month ds)
           :daily (daily-totals rows))))

(defn by-athlete
  "Costs per athlete when several share this server (and the Claude key), else
  nil. `ds` is this athlete's database; the others are read read-only. An
  athlete whose database can't be read shows :error instead of numbers."
  [ds from]
  (let [as (paths/athletes)]
    (when (> (count as) 1)
      (vec (for [{:keys [name data-dir current]} as]
             (merge {:name name :label (paths/athlete-label name) :current current}
                    (try (athlete-totals (if current
                                           ds
                                           (db/read-only-datasource (str (io/file data-dir "coach.db"))))
                                         from)
                         (catch Exception e {:error (ex-message e)}))))))))

;; ---------------------------------------------------------------------------
;; Spending limits: each athlete's own daily and monthly amount in USD, counted against that athlete's
;; requests only. One file in the app folder, so every athlete's app reads it; only the main athlete
;; changes it. {nil {:daily_usd 2.0 :monthly_usd 20.0} "anna" {:daily_usd 1.0}}, nil being the main athlete.

(defn limits-file ^java.io.File [] (paths/app-file "claude-limits.edn"))

(defn read-limits
  "Every athlete's limits. A file that can't be read means no limits: it mustn't stop the coach."
  []
  (paths/read-edn-map (limits-file) "the Claude limits"))

(defn- amount
  "A limit as typed: a positive number of dollars, nil when empty."
  [v]
  (let [x (cond (nil? v)    nil
                (number? v) (double v)
                (string? v) (when-let [s (not-empty (str/trim (str/replace v "," ".")))]
                              (try (Double/parseDouble s) (catch NumberFormatException _ ##NaN)))
                :else       ##NaN)]
    (when (and x (not (< 0 x 1e6)))
      (throw (ex-info (i18n/t "Enter an amount in dollars, or leave it empty for no limit.") {:amount v})))
    x))

(defn save-limits!
  "Stores `rows` [{:name :daily_usd :monthly_usd}], empty amounts meaning no limit. Limits of athletes
  not on this server any more stay, in case they come back."
  [rows]
  (let [known (set (map :name (paths/athletes)))
        new   (into {} (for [{:keys [name daily_usd monthly_usd]} rows
                             :when (contains? known name) ; the main athlete's name is nil
                             :let [d (amount daily_usd) m (amount monthly_usd)]
                             :when (or d m)]
                         [name (cond-> {} d (assoc :daily_usd d) m (assoc :monthly_usd m))]))
        kept  (apply dissoc (read-limits) known)]
    (paths/replace-file! (limits-file) (pr-str (merge kept new)))))

(defn- period-starts
  "The instants this local day and month began, in the form api_calls.at is stored."
  []
  (let [zone  (java.time.ZoneId/systemDefault)
        today (java.time.LocalDate/now zone)
        at    (fn [^java.time.LocalDate d] (str (.toInstant (.atStartOfDay d zone))))]
    {:day (at today) :month (at (.withDayOfMonth today 1))}))

(defn spent
  "What the athlete of database `ds` has spent: {:today :month}, each as cost-sum."
  [ds]
  (let [{:keys [day month]} (period-starts)]
    {:today (cost-since ds day) :month (cost-since ds month)}))

(defn limit-hit
  "Pure: {:period \"day\"|\"month\" :limit_usd :spent_usd} for the limit `spending` has reached, else nil.
  The month first, since it lasts longer."
  [{:keys [daily_usd monthly_usd]} {{today :cost_usd} :today {month :cost_usd} :month}]
  (cond
    (and monthly_usd (>= month monthly_usd)) {:period "month" :limit_usd monthly_usd :spent_usd month}
    (and daily_usd (>= today daily_usd))     {:period "day" :limit_usd daily_usd :spent_usd today}))

(defn limit-reached
  "The limit this athlete (database `ds`) has reached, else nil. If spending can't be read, no limit
  applies: a failed check mustn't stop the coach."
  [ds]
  (when-let [limits (not-empty (get (read-limits) (paths/instance)))]
    (try (limit-hit limits (spent ds))
         (catch Exception e (println "Could not check the Claude limit:" (ex-message e))))))

(defn limits-overview
  "For Settings: the main athlete sees and edits everyone's limits, the others see only their own."
  [ds]
  (let [limits (read-limits)
        main?  (nil? (paths/instance))]
    {:can_edit main?
     :athletes
     (vec (for [{:keys [name data-dir current]} (paths/athletes)
                :when (or main? current)
                :let [own (get limits name)
                      s   (try (spent (if current ds (db/read-only-datasource (str (io/file data-dir "coach.db")))))
                               (catch Exception e {:error (ex-message e)}))]]
            (merge {:name name :label (paths/athlete-label name) :current current
                    :spent_today (:today s) :spent_month (:month s) :error (:error s)
                    :hit (when-not (:error s) (limit-hit own s))}
                   own)))}))

;; ---------------------------------------------------------------------------
;; The monthly API credit of a Claude Max plan. The API tells neither the plan nor the credit left, so the main
;; athlete says that there is one, and the app counts what all athletes spent: they share the key, so also the
;; credit. While it lasts, coach.ai-settings uses better models. One file in the app folder, for every athlete.

(def credit-usd "The API credit of Claude Max, a month (Dec 2026)." 100.0)

(def credit-stop-usd
  "From here on the credit counts as used up. The rest is for requests under way and batches, which are logged only
  when they come back."
  90.0)

(def credit-days
  "Anthropic renews the credit on the plan's billing day, which the app doesn't know. No billing month is longer than
  31 days, so what was spent in the last 31 is never less than what was spent since the renewal."
  31)

(defn credit-file ^java.io.File [] (paths/app-file "claude-credit.edn"))

(defn save-credit!
  "Switches the Max credit on or off, for every athlete."
  [on?]
  (when-not (boolean? on?) (throw (ex-info "on must be true or false" {:on on?})))
  (paths/replace-file! (credit-file) (pr-str {:max on?})))

(defn- known-cost-since
  "The USD of `cost-since`. Throws when a request that used tokens has no price: its cost is unknown, not zero."
  [ds since]
  (when (seq (db/query ds ["SELECT 1 FROM api_calls WHERE at >= ? AND cost_usd IS NULL
                              AND input_tokens + output_tokens + cache_read + cache_write_5m + cache_write_1h > 0
                            LIMIT 1" since]))
    (throw (ex-info "a request ran on a model without a known price" {})))
  (:cost_usd (cost-since ds since)))

(defn- spent-by-all
  "USD all athletes together spent in the last `credit-days`. `ds` is this athlete's database. Throws when one can't
  be read. Rounded, or adding 1, 63.01 and 25.99 would give a little less than 90."
  [ds]
  (when-let [dir (paths/unreadable-folder)] (throw (ex-info (str "can't read the folder " dir) {})))
  (let [since (str (.minus (java.time.Instant/now) (long credit-days) java.time.temporal.ChronoUnit/DAYS))
        usd   (reduce + 0.0 (for [{:keys [data-dir current]} (paths/athletes)]
                              (known-cost-since
                               (if current ds (db/read-only-datasource (str (io/file data-dir "coach.db"))))
                               since)))]
    (/ (Math/round (* 1e6 (double usd))) 1e6)))

(defn credit
  "The Max credit as coach.ai-settings and the page need it: {:on false}, or {:on true :active :spent_usd :credit_usd
  :stop_usd :days}. :active: there is credit left for the better models. When the costs can't be read there is
  :error, and it isn't active: the cheaper models are the safe side."
  [ds]
  (if-not (true? (:max (paths/read-edn-map (credit-file) "the Claude credit")))
    {:on false :active false}
    (merge {:on true :active false :credit_usd credit-usd :stop_usd credit-stop-usd :days credit-days}
           (try (let [usd (spent-by-all ds)]
                  {:spent_usd usd :active (< usd credit-stop-usd)})
                (catch Exception e
                  (println "Could not count the Claude credit:" (ex-message e))
                  {:error (or (ex-message e) (str (class e)))})))))

(defn overview
  "Everything the Costs page needs for requests from `from` (ISO date,
  inclusive; nil = all)."
  [ds from]
  (let [rows (for [r (db/query ds (if from
                                    ["SELECT * FROM api_calls WHERE at >= ? ORDER BY at DESC" from]
                                    ["SELECT * FROM api_calls ORDER BY at DESC"]))
                   :let [ls (some-> (:lines r) (json/read-str :key-fn keyword))]]
               (assoc r :lines ls :estimated (boolean (some :estimated ls))))
        models-used (by-model rows)
        all  (first (db/query ds ["SELECT coalesce(sum(cost_usd), 0) AS cost_usd, count(*) AS requests,
                                          min(at) AS first_at FROM api_calls"]))]
    {:usd_chf   usd->chf
     :prices    (page-prices (map :key models-used))
     :all_time  all
     :this_month (this-month ds)
     :totals    (first (group-sums rows (constantly :all)))
     :by_task   (group-sums rows :task)
     :by_model  models-used
     :daily     (->> rows
                     (group-by (juxt #(local-date (:at %)) :task))
                     (map (fn [[[d t] rs]] (assoc (cost-sum rs) :date d :task t)))
                     (sort-by :date)
                     vec)
     ;; what each task cost with each model and effort it has run with
     :by_setting (->> (filter #(= "ok" (:status %)) rows)
                      (group-by (juxt :task :model_requested :effort #(= 1 (:batch %))))
                      (map (fn [[[t m e b] rs]]
                             (let [n (count rs) avg #(/ (reduce + 0.0 (keep % rs)) n)]
                               {:task t :model m :effort e :batch b :requests n
                                :estimated (boolean (some :estimated rs))
                                :avg_cost_usd (avg :cost_usd)
                                :avg_output_tokens (avg :output_tokens)
                                :avg_duration_ms (let [ds (keep :duration_ms rs)]
                                                   (when (seq ds) (/ (reduce + ds) (count ds))))
                                :last_at (:at (first rs))})))
                      (sort-by :last_at #(compare %2 %1))
                      vec)
     :by_athlete (by-athlete ds from)
     :limits    (limits-overview ds)
     :requests  (vec (for [r (take 200 rows)] (dissoc r :usage_raw :lines)))
     :pending_batches (first (db/query ds ["SELECT count(*) AS n, min(submitted_at) AS since
                                            FROM claude_batches WHERE status = 'pending'"]))
     :unpriced  (count (filter #(and (or (= "ok" (:status %)) (:lines %)) (nil? (:cost_usd %))) rows))
     :imported_until (:at (first (db/query ds ["SELECT max(at) AS at FROM api_calls WHERE source = 'imported'"])))}))
