(ns coach.models
  "The lines of Claude models the app offers (Fable, Opus, Sonnet, Haiku) and which model of each is in use. The
  app moves to a new model by itself: once a day it looks at the API's model list (`check!`), sends the newest one
  a small made-up request and takes it over when the answer is right. If the API rejects it later, the line goes
  back to the model before (`go-back!`); for a batch only after another test (`recheck!`). The state is one file in
  the app folder, shared by all athletes.

  Required by coach.claude, coach.costs and coach.ai-settings, so it must not require them."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.paths :as paths]
            [coach.season :as season])
  (:import (com.anthropic.errors AnthropicIoException AnthropicRetryableException AnthropicServiceException)
           (java.io File)))

(def lines
  "The offered lines, most capable first. :bundled = the model this release was made and tested with; :fallback? =
  the server-side refusal fallback is available (Haiku has none)."
  [{:id "fable"  :label "Fable"  :bundled "claude-fable-5-2"  :fallback? true}
   {:id "opus"   :label "Opus"   :bundled "claude-opus-5-6"   :fallback? true}
   {:id "sonnet" :label "Sonnet" :bundled "claude-sonnet-5-6" :fallback? true}
   {:id "haiku"  :label "Haiku"  :bundled "claude-haiku-5-5"  :fallback? false}])

(def ^:private by-id (into {} (map (juxt :id identity)) lines))

(def line-ids (set (keys by-id)))

;; ---------------------------------------------------------------------------
;; Model ids

(defn parse
  "Pure: \"claude-opus-5-6\" -> {:line \"opus\" :version [5 6]}, \"claude-opus-5\" -> [5 0]. nil for anything else,
  also for a dated id or a variant with a suffix: those are never chosen."
  [model]
  (when-let [[_ line major minor] (re-matches #"claude-([a-z]+)-(\d{1,2})(?:-(\d{1,2}))?" (str model))]
    {:line line :version [(parse-long major) (if minor (parse-long minor) 0)]}))

(defn undated
  "Pure: a model id without the date the API may add when it answers (\"claude-opus-5-7-20270104\"): the same model."
  [model]
  (some-> model (str/replace #"-\d{8}$" "")))

(defn version-name
  "\"claude-opus-5-6\" -> \"5.6\"."
  [model]
  (some-> (parse model) :version (->> (str/join ".")) (str/replace #"\.0$" "")))

(defn newer?
  "Pure: is model `a` a newer version than `b` of the same line? Versions compare as numbers: 5.10 is after 5.9."
  [a b]
  (let [a (parse a) b (parse b)]
    (boolean (and a b (= (:line a) (:line b)) (pos? (compare (:version a) (:version b)))))))

(defn newest
  "Pure: the newest of `models` (ids of one line), nil without any."
  [models]
  (last (sort-by (comp :version parse) models)))

(defn line-of
  "The offered line any model id belongs to, dated and older forms too (\"claude-3-5-sonnet-20241022\"), else nil."
  [model]
  (some line-ids (str/split (str model) #"-")))

(defn fallback?
  "Is the server-side refusal fallback available for this model? Decided by its line."
  [model]
  (boolean (:fallback? (by-id (:line (parse model))))))

(defn candidate
  "Pure: the newest active model in `listed` [{:id :lifecycle}] that is newer than `current`, of the same line and
  not in the set `blocked`, else nil."
  [listed current blocked]
  (newest (for [{:keys [id lifecycle]} listed
                :when (and (= "active" lifecycle) (newer? id current) (not (blocked id)))]
            id)))

;; ---------------------------------------------------------------------------
;; The state: {"opus" {:current id :previous id :since day, :blocked {id day}, :tested {id day}}}
;; :blocked = rejected by the API after the switch; :tested = the last test of a newer model that didn't pass, or of
;; the current one after a rejected batch request. A switch clears it.

(defn state-file ^File [] (paths/app-file "claude-models.edn"))

(defn- read-state
  "A file that can't be read counts as empty: the bundled models apply."
  []
  (paths/read-edn-map (state-file) "the Claude models"))

(defn- change!
  "Writes what `f` makes of the state, unless that is nil, and returns it; nil too when it can't be written, never
  throws. One change at a time, also between the apps of several athletes. `f` must not send a request: everybody
  else would wait for it."
  [f]
  (try
    (paths/with-lock "claude-models"
      #(when-let [new (f (read-state))]
         (paths/replace-file! (state-file) (pr-str new))
         new))
    (catch Exception e (println "Could not save the Claude models:" (ex-message e)))))

(defn- current-in [state line]
  (let [{:keys [bundled]} (by-id line)
        stored (get-in state [line :current])]
    (if (newer? stored bundled) stored bundled)))

(defn current
  "The model in use for an offered line: the newer of the bundled one and the one the app moved to."
  [line]
  (current-in (read-state) line))

(defn- previous-in
  "The model `line` goes back to: the one before the switch, or the bundled one if that is newer."
  [state line]
  (let [{:keys [bundled]} (by-id line)
        {:keys [previous blocked]} (get state line)]
    (if (and (newer? previous bundled) (not (contains? blocked previous))) previous bundled)))

(defn- switch!
  "Moves `line` to `model`, unless it is already on a newer one."
  [line model]
  (when-let [new (change! (fn [state]
                            (let [old (current-in state line)]
                              (when (newer? model old)
                                (update state line #(-> (dissoc % :tested)
                                                        (assoc :current model :previous old
                                                               :since (season/today))))))))]
    (println "Claude" (:label (by-id line)) "moved from" (version-name (get-in new [line :previous]))
             "to" (version-name model))))

(defn- on-trial?
  "Is `model` the current one of its line and newer than the bundled one? Only such a model is ever left."
  [state model]
  (let [{:keys [line]} (parse model)
        {:keys [bundled]} (by-id line)]
    (and (some? bundled) (= model (current-in state line)) (newer? model bundled))))

(defn retry-model
  "The model to try a request on that `model` rejected: the one its line would go back to, or is already back on.
  nil for a bundled model, which is never left."
  [model]
  (let [{:keys [line]} (parse model)
        state (read-state)
        now   (current-in state line)]
    (cond
      (on-trial? state model)                                      (previous-in state line)
      (and (not= now model) (get-in state [line :blocked model])) now)))

(defn go-back!
  "The API rejected `model`: its line returns to the model before and doesn't take this one again. Does nothing for
  a bundled model or one that is no longer in use. Never throws: the answer in hand must not be lost."
  [model]
  (let [{:keys [line]} (parse model)]
    (when-let [new (change! (fn [state]
                              (when (on-trial? state model)
                                (update state line #(-> (dissoc % :previous :since)
                                                        (assoc :current (previous-in state line))
                                                        (assoc-in [:blocked model] (season/today)))))))]
      (println "Claude" (:label (by-id line)) (version-name model) "was rejected; back to"
               (version-name (current-in new line))))))

(defn overview
  "Per line, for Settings: {:id :label :model :version}, with :changed {:since :from} when the app moved to this
  model by itself, and :turned_down {:version :on} for a newer model the API rejected."
  []
  (let [state (read-state)]
    (vec (for [{:keys [id label]} lines
               :let [now (current-in state id)
                     {:keys [current previous since blocked]} (get state id)
                     no  (newest (filter #(newer? % now) (keys blocked)))]]
           (cond-> {:id id :label label :model now :version (version-name now)}
             (and since (= now current)) (assoc :changed {:since since :from (version-name previous)})
             no (assoc :turned_down {:version (version-name no) :on (get blocked no)}))))))

;; ---------------------------------------------------------------------------
;; The daily check

(def ^:private test-stops
  "What the test request asks for. Codes and made-up names, which stay the same in every dashboard language."
  [{:code "EASY_ST" :minutes 40 :place "Adlerhorn"}
   {:code "HILL_REP" :minutes 55 :place "Birkenau"}
   {:code "LONG_TR" :minutes 130 :place "Falkenstein"}])

(defn- test-request
  "One small request in the form the app's own have: knowledge, instructions, a schema with a list."
  [model]
  {:task :test :ref (str "new model " model) :model model :effort "low"
   :knowledge (str "# Test plan (made up)\n\n"
                   (str/join "\n" (for [{:keys [code minutes place]} test-stops]
                                    (str "- " code ": " minutes " minutes, at " place))))
   :system "You copy sessions from a plan. Return every session of the test plan, in its order, with its code, minutes
and place exactly as given."
   :messages [[:user (json/write-str {:sessions_wanted (count test-stops)})]]
   :schema {"type" "object"
            "properties" {"sessions" {"type" "array"
                                      "items" {"type" "object"
                                               "properties" {"code"    {"type" "string"}
                                                             "minutes" {"type" "integer"}
                                                             "place"   {"type" "string"}}
                                               "required" ["code" "minutes" "place"]
                                               "additionalProperties" false}}}
            "required" ["sessions"] "additionalProperties" false}})

(defn- status-code [e]
  (when (instance? AnthropicServiceException e) (.statusCode ^AnthropicServiceException e)))

(defn- says-nothing-about-the-model?
  "No credits, no key, a rejected key or no network: the test didn't happen."
  [e]
  (or (contains? #{:no-credits :no-api-key} (:type (ex-data e)))
      (instance? AnthropicIoException e)
      (instance? AnthropicRetryableException e)
      (= 401 (status-code e))))

(defn- api-trouble?
  "says-nothing-about-the-model?, or the API refuses the key, is busy or broken."
  [e]
  (or (says-nothing-about-the-model? e)
      (when-let [code (status-code e)] (or (contains? #{403 429} code) (<= 500 code)))))

(defn- served-by?
  "Did `model` itself answer, not a fallback model?"
  [model served]
  (= model (undated served)))

(defn- passes?
  "Does `model` itself answer the test request with exactly the sessions asked for? Throws the errors that are
  `untested?`: they say nothing about it."
  [request model untested?]
  (try
    (let [{:keys [response usage]} (request (test-request model))]
      (and (served-by? model (:model usage)) (= test-stops (:sessions response))))
    (catch Exception e
      (when (untested? e) (throw e))
      (println "Testing" model "failed:" (ex-message e))
      false)))

(defn check!
  "Moves every line to its newest active model, if there is a newer one and it passes a test request; one that fails
  is tested again on another day. `list-models` and `request` are coach.claude's (passed in to avoid a namespace
  cycle). Throws, recording nothing, when the API can't be used at all (credits, key, network)."
  [list-models request]
  (let [listed (list-models)]
    (doseq [{line :id} lines
            :let [{:keys [blocked tested]} (get (read-state) line)
                  model (candidate listed (current line) (set (keys blocked)))]
            :when (and model (not= (season/today) (get tested model)))]
      (if (passes? request model says-nothing-about-the-model?)
        (switch! line model)
        (do (change! #(assoc-in % [line :tested model] (season/today)))
            (println "Claude" model "didn't pass the test; staying on" (current line)))))))

(defn recheck!
  "The API rejected a batch request on `model`. The model or the request can be at fault, so the model gets the test
  request, at most once a day, and is left when it doesn't pass. Does nothing for a bundled model or one that is no
  longer in use. A test that couldn't be made changes nothing and doesn't count. Never throws."
  [request model]
  (let [{:keys [line]} (parse model)
        today (season/today)]
    ;; the day is taken before the test: two athletes' batches can fail at the same time
    (when (change! (fn [state]
                     (when (and (on-trial? state model) (not= today (get-in state [line :tested model])))
                       (assoc-in state [line :tested model] today))))
      (try
        (when-not (passes? request model api-trouble?) (go-back! model))
        (catch Throwable e
          (change! (fn [state] (update-in state [line :tested] dissoc model)))
          (println "Could not test" model "again:" (ex-message e)))))))
