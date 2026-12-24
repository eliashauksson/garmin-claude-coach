(ns coach.claude
  "Every Claude request goes through here: the API key, the shared system
  prompt (training principles + athlete.md), instant requests with their cost
  log, and half-price batches (Message Batches API)."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [coach.ai-settings :as ai]
            [coach.athlete :as athlete]
            [coach.costs :as costs]
            [coach.db :as db]
            [coach.i18n :as i18n :refer [t]]
            [coach.main-sport :as main-sport]
            [coach.models :as models]
            [coach.paths :as paths]
            [coach.translate :as translate]
            [next.jdbc])
  (:import (com.anthropic.client.okhttp AnthropicOkHttpClient)
           (com.anthropic.core JsonValue ObjectMappers)
           (com.anthropic.errors AnthropicServiceException)
           (com.anthropic.models.beta.messages BetaCacheControlEphemeral BetaJsonOutputFormat
                                               BetaJsonOutputFormat$Schema BetaOutputConfig
                                               BetaOutputConfig$Effort BetaTextBlockParam
                                               BetaThinkingConfigAdaptive MessageCreateParams)
           (com.anthropic.models.beta.messages.batches BatchCreateParams BatchCreateParams$Request
                                                       BatchCreateParams$Request$Params BetaMessageBatchResult)
           (com.anthropic.models.models ModelInfo)
           (java.time Duration)))

(defn model-for
  "The model the athlete chose for `task` (coach.ai-settings)."
  [task]
  (:model (ai/for-task task)))

(def general-file "training-principles.md")

(def cycle-file
  "The menstrual cycle evidence the planner reads when the athlete tracks her cycle (planner/claude-opts)."
  "cycle-science.md")

(defn doc-text
  "A read-only knowledge file (`general-file`, `cycle-file`) from the project folder, else the copy inside the
  installed app's jar."
  [file]
  (let [f (paths/app-file file)]
    (slurp (if (.exists f) f (or (io/resource file)
                                 (throw (ex-info (str file " is missing") {:file file})))))))

(def unplanned-sections
  "Sections of `general-file` left out of every request, by their heading: rules for sports the app has no sessions
  and plan checks for yet. A step that adds a sport moves its heading to its entry in `main-sport/sports`."
  #{"## SWIMMING" "## TRIATHLON / DUATHLON"})

(defn unsent-sections
  "The sections left out for an athlete of main sport `sport`: `unplanned-sections` and those of the other main
  sports. RUNNING isn't one of these, everyone gets it. `:any` is an athlete whose sport isn't known yet
  (`coach.interview`): the sections of every main sport are sent."
  [sport]
  (if (= :any sport)
    unplanned-sections
    (into unplanned-sections (keep :section) (vals (dissoc main-sport/sports sport)))))

(defn without-sections
  "The Markdown `text` without the `## ` sections whose whole heading line is in `headings`, each from its heading to
  the next `## ` one."
  [text headings]
  (->> (str/split text #"(?m)^(?=## )")
       (remove #(contains? headings (first (str/split-lines %))))
       str/join))

(defn- general-text [sport] (without-sections (doc-text general-file) (unsent-sections sport)))

(defn knowledge
  "The first system block of every Claude request: the general principles and
  athlete.md, the same text for every task (`sport`, the athlete's main sport,
  decides which sports' rules are in it). Task instructions come after it.
  It is cached (request :cache?) only where another request of the same task
  is likely within the cache's 5 minutes: the cache is per model and per
  output schema (measured: a different schema misses, a different effort
  hits), and an unread cache write costs 25% more than plain input."
  ([doc] (knowledge doc (athlete/sport)))
  ([doc sport]
   (str "# General training principles (read-only)\n\n" (general-text sport)
        "\n\n# Current athlete.md\n\n" (or doc "(no athlete.md yet)"))))

(defn principles
  "knowledge for the planning tasks, which need athlete.md."
  ([] (principles (athlete/sport)))
  ([sport]
   (knowledge (or (athlete/content)
                  (throw (ex-info (t "No athlete information yet. Add it on the Plan page first.")
                                  {:type :no-athlete})))
              sport)))

(def key-file (str (System/getProperty "user.home") "/.config/coach/anthropic-key"))

(def ^:dynamic *key-file* key-file)

(defn- file-key [] (let [f (io/file *key-file*)] (when (.exists f) (not-empty (str/trim (slurp f))))))

(defn api-key []
  (or (file-key)
      (not-empty (System/getenv "ANTHROPIC_API_KEY"))
      (throw (ex-info (t "Claude isn't connected yet. Add your API key in Settings.") {:type :no-api-key}))))

(defn key-hint
  "\"sk-ant-…a1b2\": enough to recognise a key, never the key itself."
  [k]
  (when (and k (> (count k) 12)) (str (subs k 0 7) "…" (subs k (- (count k) 4)))))

(defn key-status
  "Whether Claude is connected, and where its key comes from (\"file\": saved
  in Settings; \"env\": ANTHROPIC_API_KEY, which only the shell can change)."
  []
  (let [fk (file-key) ek (not-empty (System/getenv "ANTHROPIC_API_KEY"))]
    {:connected (boolean (or fk ek))
     :source    (cond fk "file" ek "env")
     :hint      (key-hint (or fk ek))
     :file      *key-file*}))

(defn valid-key-format? [k]
  (boolean (and (string? k) (re-matches #"sk-ant-[A-Za-z0-9_\-]{20,}" k))))

(defn save-key!
  "Stores the API key in *key-file*, readable only by this user."
  [k]
  (let [k (str/trim (str k))]
    (when-not (valid-key-format? k)
      (throw (ex-info (t "That doesn't look like a Claude API key. It starts with sk-ant- (Claude Console → API keys).")
                      {})))
    (paths/secure-spit! *key-file* k)
    (key-status)))

(defn remove-key!
  "Deletes the saved key (a key from ANTHROPIC_API_KEY stays)."
  []
  (io/delete-file (io/file *key-file*) true)
  (key-status))

(defn key-rejected?
  "Whether a failed request means the key itself is wrong (not credits or the network)."
  [msg]
  (boolean (re-find #"(?i)\b401\b|authentication_error|invalid x-api-key|invalid api key" (str msg))))


;; ---------------------------------------------------------------------------
;; Claude call

(defn- ->json-value [x] (JsonValue/from (json/read-str (json/write-str x))))

(defn- client []
  (-> (AnthropicOkHttpClient/builder)
      (.apiKey ^String (api-key))
      (.timeout (Duration/ofMinutes 10))
      ;; athletes share one key: a rate limit or a busy API means waiting (with backoff), not an error
      (.maxRetries (int 6))
      (.build)))

(defn- api-json
  "An SDK object as the API's own JSON (snake_case keys), via the SDK's mapper."
  [x]
  (json/read-str (.writeValueAsString (ObjectMappers/jsonMapper) x) :key-fn keyword))

(def billing-url
  "The Claude Console page where credits are bought."
  "https://platform.claude.com/settings/billing")

(defn no-credits-message
  "In the current language, with the link to add funds."
  []
  (t "Your Claude API credits have run out. Add funds in the Claude Console ({0}), then try again." billing-url))

(def ^:private credits-error
  "The API's message in a 400 that is about the credit balance, not the request."
  #"(?i)credit balance is too low")

(defn- error-type-of [^AnthropicServiceException e] (some-> (.orElse (.errorType e) nil) str))

(defn no-credits?
  "True for the API's out-of-credits error: the typed billing_error (HTTP 402),
  or the 400 that says the credit balance is too low."
  [^Throwable e]
  (boolean
   (or (and (instance? AnthropicServiceException e)
            (or (= 402 (.statusCode ^AnthropicServiceException e))
                (= "billing_error" (error-type-of e))))
       (re-find credits-error (str (ex-message e))))))

(defn limit-message
  "`hit` (coach.costs/limit-hit) as a sentence for the athlete."
  [{:keys [period limit_usd]}]
  (let [limit (str (String/format java.util.Locale/ROOT "%.2f" (object-array [limit_usd])) " USD")
        who   (paths/main-name)]
    (if (= "month" period)
      (t "This athlete's Claude spending limit for this month ({0}) is reached. Claude requests resume next month, or when {1} raises the limit in Settings." limit who)
      (t "This athlete's Claude spending limit for today ({0}) is reached. Claude requests resume tomorrow, or when {1} raises the limit in Settings." limit who))))

(defn- check-limit!
  "Stops a request before it costs anything once this athlete's limit is reached."
  []
  (when-let [hit (some-> @costs/log-ds costs/limit-reached)]
    (throw (ex-info (limit-message hit) {:type :cost-limit :limit hit}))))

(defn- finished?
  "Only an answer that ended normally is used. Every other stop reason, also a missing one or one a later model
  brings, means it can be cut off or missing, so it is never parsed."
  [stop]
  (= "end_turn" stop))

(defn- unfinished-error
  "What the cost log calls an answer that didn't finish: failed, with the stop reason. nil for a finished one and
  for a refusal, which has its own status."
  [stop]
  (when-not (or (finished? stop) (= "refusal" stop)) (or stop "no stop reason")))

(defn- rejected-error?
  "Is this one of the API's two errors for a model it won't serve or a request the model doesn't take? They have
  other causes too, so the request is tried on the model before (request)."
  [error-type message]
  (boolean (and (#{"invalid_request_error" "not_found_error"} error-type)
                (not (re-find credits-error (str message))))))

(defn- model-rejected? [^Throwable e]
  (and (instance? AnthropicServiceException e)
       (contains? #{400 404} (.statusCode ^AnthropicServiceException e))
       (rejected-error? (error-type-of e) (ex-message e))))

(declare request*)

(defn- send!
  "Sends one request on opts' :model and :effort and logs it. Throws unless the answer is finished."
  [{:keys [task ref model effort] :as opts}]
  (let [t0     (System/currentTimeMillis)
        log    (fn [m] (costs/log! (merge {:task (or task :other) :ref ref :model model
                                           :effort effort :duration_ms (- (System/currentTimeMillis) t0)}
                                          m)))]
    (try
      (let [{:keys [usage-raw served-model stop request-id] :as r}
            (request* opts)]
        (log {:usage usage-raw :served_model served-model :stop_reason stop :request_id request-id
              :error (unfinished-error stop)})
        (when-not (finished? stop)
          (throw (ex-info (t "The model stopped early: {0}" (or stop "-")) {:stop_reason stop})))
        (select-keys r [:response :usage]))
      (catch clojure.lang.ExceptionInfo e
        (when-not (contains? (ex-data e) :stop_reason) (log {:error (ex-message e)}))
        (throw e))
      (catch Throwable e
        (if (no-credits? e)
          (do (log {:error (or (ex-message e) "billing_error") :error_type "no_credits"})
              (throw (ex-info (no-credits-message) {:type :no-credits :billing_url billing-url} e)))
          (do (log {:error (or (ex-message e) (str (class e)))})
              (throw e)))))))

(defn request
  "One Claude request: `system` in a cached block, `messages` as
  [[:user text] [:assistant text] ...], JSON out via structured outputs.
  Returns {:response map :usage map}. The model and effort are the ones
  chosen for `task` (coach.ai-settings) unless opts give :model / :effort.
  Every request, failed ones too, is logged with its cost under `task`.

  When the API rejects a request on a model the app moved to by itself, it is sent once more on the model before.
  If that one answers, the new model was the cause and its line goes back (coach.models)."
  [{:keys [task] :as opts}]
  (when-not (= :test task) (check-limit!)) ; testing the key stays possible, and costs next to nothing
  (let [chosen (ai/for-task task)
        model  (or (:model opts) (:model chosen))
        opts*  (assoc opts :model model :effort (or (:effort opts) (:effort chosen)))]
    (try
      (send! opts*)
      (catch Exception e
        (if-let [before (when (and (not (:model opts)) (not= :test task) (model-rejected? e))
                          (models/retry-model model))]
          (let [answer (try (send! (assoc opts* :model before))
                            (catch Exception _ (throw e)))] ; not the model's fault: nothing changes
            (models/go-back! model)
            answer)
          (throw e))))))

(def language-instructions
  "Added to the task instructions when the dashboard isn't in English. It sits
  after the cached knowledge block, so the cache is the same in every language."
  (let [keep (str "Keep session IDs, JSON field names, fixed values (such as phase names, slots and "
                  "intensity codes) and the section headings of the training principles and athlete.md "
                  "exactly as given. Text you write into athlete.md itself follows the language that "
                  "document is written in.")]
    {"de" (str "\n\nLanguage: write every text meant for the athlete (titles, descriptions, reasons, notes, "
               "summaries, chat replies) in German as written in Switzerland: Swiss Standard German spelling "
               "with \"ss\", never \"ß\". Address the athlete as \"du\". " keep)
     "fr" (str "\n\nLanguage: write every text meant for the athlete (titles, descriptions, reasons, notes, "
               "summaries, chat replies) in French as written in French-speaking Switzerland (standard "
               "French spelling; Swiss usage such as \"septante\" and \"nonante\" where numbers are "
               "written out). Address the athlete as \"tu\". " keep)}))

(defn with-language
  "The task instructions with the language instruction for the current
  dashboard language (none for English)."
  [system]
  (if-let [extra (and system (language-instructions @i18n/lang))]
    (str system extra)
    system))

(defn message-params
  "The request as SDK params. Batch requests leave out the server-side
  fallback, which the Message Batches API doesn't accept."
  [{:keys [knowledge system messages schema model effort cache? batch? task]}]
  (let [system (if (= :translation task) system (with-language system)) ; it names its own languages
        block (fn [^String text cache?]
                (cond-> (.text (BetaTextBlockParam/builder) text)
                  cache? (.cacheControl (.build (BetaCacheControlEphemeral/builder)))
                  true   (.build)))
        b     (-> (MessageCreateParams/builder)
                  (.model ^String model)
                  (.maxTokens 32000)
                  (.systemOfBetaTextBlockParams
                   ;; the shared knowledge first; the task's own instructions after it
                   (vec (remove nil? [(some-> knowledge (block cache?))
                                      (some-> system (block false))]))))]
    (doseq [[role text] messages]
      (if (= :assistant role) (.addAssistantMessage b ^String text) (.addUserMessage b ^String text)))
    (-> b
        (.thinking (.build (BetaThinkingConfigAdaptive/builder)))
        (.outputConfig (-> (BetaOutputConfig/builder)
                           (.effort (BetaOutputConfig$Effort/of ^String effort))
                           (.format (-> (BetaJsonOutputFormat/builder)
                                        (.schema (-> (BetaJsonOutputFormat$Schema/builder)
                                                     (.additionalProperties
                                                      (update-vals schema ->json-value))
                                                     (.build)))
                                        (.build)))
                           (.build)))
        ;; if the model declines, the API retries on a fallback model
        ;; (not offered for Haiku, nor in batches)
        (cond-> (and (not batch?) (models/fallback? model))
          (-> (.addBeta "server-side-fallback-2026-07-01")
              (.putAdditionalBodyProperty "fallbacks" (JsonValue/from "default"))))
        (.build))))

(defn parse-message
  "A BetaMessage -> what request returns, plus the raw usage for the cost
  log. `factor` scales the cost (costs/batch-factor for batch requests)."
  [msg model factor]
  (let [stop   (some-> (.orElse (.stopReason msg) nil) (.asString))
        text   (apply str (keep #(some-> (.orElse (.text %) nil) (.text)) (.content msg)))
        raw    (api-json (.usage msg))
        served (str (.model msg))
        sum    (costs/summarise (costs/lines raw served model factor))]
    {:usage-raw    raw
     :served-model served
     :stop         stop
     :request-id   (.id msg)
     ;; parsed only for a finished answer
     :response     (when (finished? stop) (json/read-str text :key-fn keyword))
     :usage        {:input_tokens (:input_tokens sum) :output_tokens (:output_tokens sum)
                    :cache_read (:cache_read sum)
                    :cache_write (+ (:cache_write_5m sum) (:cache_write_1h sum))
                    :stop_reason stop :model served
                    :cost_usd (:cost_usd sum)
                    :cost_chf (some-> (:cost_usd sum) (* costs/usd->chf))}}))

(defn- request*
  [{:keys [model] :as opts}]
  (parse-message (.create (.messages (.beta (client))) (message-params opts)) model 1.0))

(defn list-models
  "The models the API offers: [{:id :lifecycle}], :lifecycle being \"active\", \"deprecated\" or \"retired\". Free and
  without tokens, so it isn't logged."
  []
  (vec (for [^ModelInfo m (.autoPager (.list (.models (client))))]
         {:id (.id m) :lifecycle (.asString (.lifecycle m))})))

(defn translate-soon!
  "Translates Claude's texts into the wanted dashboard languages, in the
  background (coach.translate). `new-texts`: a result Claude just wrote, in
  the current language. Skipped while the credits are out (like the
  automatic planning); the next run after that fills in what's missing."
  [& [new-texts]]
  (when-not (when-let [ds @costs/log-ds] (or (costs/credits-out ds) (costs/limit-reached ds)))
    (translate/soon! request new-texts)))


;; ---------------------------------------------------------------------------
;; Half-price batches (Message Batches API)
;;
;; A batch request is sent now and answered within minutes (at most 24 h).
;; The pending request is stored in claude_batches with everything needed to
;; finish the job (its `data`); poll-batches! collects results - also after a
;; restart, since Anthropic keeps them for 29 days - and hands each to the
;; task's handler, the same validation and storage as an instant request.

(defonce ^{:doc "task -> {:done (fn [ds data response usage]) :fail (fn [ds data message])}"}
  batch-handlers (atom {}))

(defn register-batch-handler! [task handlers]
  (swap! batch-handlers assoc (name task) handlers))

(defn batch-request-params
  "The request's params as a batch request entry (via the SDK's own JSON,
  so instant and batch requests are built by the same code)."
  [opts]
  (let [mapper (ObjectMappers/jsonMapper)]
    (.readValue mapper
                (.writeValueAsString mapper (._body ^MessageCreateParams (message-params (assoc opts :batch? true))))
                BatchCreateParams$Request$Params)))

(defn- now-str [] (str (java.time.Instant/now)))

(defn submit-batch!
  "Sends one request through the Message Batches API and stores it as
  pending. `data` (JSON-able) goes to the task's batch handler with the
  result. Throws like request does (no credits included)."
  [ds {:keys [task ref data] :as opts}]
  (check-limit!)
  (let [chosen (ai/for-task task)
        model  (or (:model opts) (:model chosen))
        effort (or (:effort opts) (:effort chosen))
        opts   (assoc opts :model model :effort effort)
        cid    (str (name task) "-" (System/currentTimeMillis) "-" (rand-int 100000))]
    (try
      (let [request (-> (BatchCreateParams$Request/builder)
                        (.customId cid)
                        (.params (batch-request-params opts))
                        (.build))
            batch   (.create (.batches (.messages (.beta (client))))
                             (-> (BatchCreateParams/builder) (.addRequest request) (.build)))]
        (next.jdbc/execute! ds
                            ["INSERT INTO claude_batches
                                (custom_id, batch_id, task, ref, model, effort, data, status, submitted_at)
                              VALUES (?, ?, ?, ?, ?, ?, ?, 'pending', ?)"
                             cid (.id batch) (name task) ref model effort (json/write-str data) (now-str)])
        cid)
      (catch Throwable e
        (let [credits? (no-credits? e)]
          (costs/log! {:task task :ref ref :model model :effort effort :batch? true
                       :error (or (ex-message e) (str (class e)))
                       :error_type (when credits? "no_credits")})
          (throw (if credits?
                   (ex-info (no-credits-message) {:type :no-credits :billing_url billing-url} e)
                   e)))))))

(defn- finish-batch-row! [ds cid status error]
  (next.jdbc/execute! ds ["UPDATE claude_batches SET status = ?, error = ?, ended_at = ? WHERE custom_id = ?"
                          status error (now-str) cid]))

(defn handle-batch-result!
  "One batch result -> the task's handler. `result` is {:type
  \"succeeded\"|\"errored\"|\"expired\"|\"canceled\" :message BetaMessage :error msg}."
  [ds {:keys [custom_id task ref model effort data submitted_at]} {:keys [type message error error-type]}]
  (let [{:keys [done fail]} (get @batch-handlers task)
        data     (some-> data (json/read-str :key-fn keyword))
        ms       (- (System/currentTimeMillis) (.toEpochMilli (java.time.Instant/parse submitted_at)))
        log      (fn [m] (costs/log! (merge {:task task :ref ref :model model :effort effort
                                             :duration_ms ms :batch? true} m)))
        failed!  (fn [msg]
                   (finish-batch-row! ds custom_id "failed" msg)
                   (when fail (fail ds data msg)))]
    (case type
      "succeeded"
      (let [{:keys [usage-raw served-model stop request-id response usage]}
            (parse-message message model costs/batch-factor)]
        (log {:usage usage-raw :served_model served-model :stop_reason stop :request_id request-id
              :error (unfinished-error stop)})
        (if (finished? stop)
          (try (when done (done ds data response usage))
               (finish-batch-row! ds custom_id "done" nil)
               (catch Throwable e (failed! (or (ex-message e) (str (class e))))))
          (failed! (case stop
                     "refusal"    (t "Claude declined this request in the half-price batch, which has no automatic fallback to another model. Try again: your own click runs it instantly.")
                     "max_tokens" (t "The answer was cut off (max tokens). Try again.")
                     (t "Claude's answer didn't have the expected form. Try again.")))))
      "errored"
      (do (log {:error error :error_type (when (= "billing_error" error-type) "no_credits")})
          ;; the model or the request can be at fault: a test request tells, before the failure is handled, so that
          ;; whatever is sent next goes to the right model
          (when (rejected-error? error-type error) (models/recheck! request model))
          (failed! (if (= "billing_error" error-type) (no-credits-message)
                     (t "Claude couldn't process it: {0}" error))))
      ;; expired / canceled: not billed
      (failed! (t "The half-price batch didn't finish within 24 hours (not billed). Try again.")))))

(defn- batch-result->map [^BetaMessageBatchResult r]
  (cond
    (.isSucceeded r) {:type "succeeded" :message (.message (.asSucceeded r))}
    (.isErrored r)   (let [err (.error (.error (.asErrored r)))
                           j   (api-json err)]
                       {:type "errored" :error (or (get-in j [:message]) (str j))
                        :error-type (:type j)})
    (.isExpired r)   {:type "expired"}
    :else            {:type "canceled"}))

(defn pending-batches [ds]
  (db/query ds ["SELECT * FROM claude_batches WHERE status = 'pending' ORDER BY submitted_at"]))

(defn poll-batches!
  "Collects finished batches. Safe to call often; does nothing without
  pending requests. Returns how many results were handled."
  [ds]
  (let [pending (pending-batches ds)]
    (if (empty? pending)
      0
      (let [svc (.batches (.messages (.beta (client))))]
        (reduce + (for [[batch-id rows] (group-by :batch_id pending)]
                    (try
                      (let [b (.retrieve svc ^String batch-id)]
                        (if (= "ended" (.asString (.processingStatus b)))
                          (let [by-id (into {} (map (juxt :custom_id identity)) rows)]
                            (with-open [results (.resultsStreaming svc ^String batch-id)]
                              (reduce + (for [r (iterator-seq (.iterator results))
                                              :let [row (by-id (.customId r))] :when row]
                                          (do (handle-batch-result! ds row (batch-result->map (.result r))) 1)))))
                          0))
                      (catch Throwable e
                        (println "Checking batch" batch-id "failed:" (ex-message e))
                        0))))))))


(defn api-key? [] (try (api-key) true (catch Exception _ false)))
