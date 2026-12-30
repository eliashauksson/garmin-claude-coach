(ns coach.ai-settings
  "Which line of Claude models (coach.models) and effort each task uses, chosen
  by the athlete on the API costs page; a task always gets its line's current
  model. Stored in sync_state (so backups carry it); tasks without a choice use
  `defaults`, or the better `credit-defaults` while the monthly API credit of a
  Claude Max plan lasts (coach.costs/credit)."
  (:require [clojure.data.json :as json]
            [coach.context :as context]
            [coach.costs :as costs]
            [coach.db :as db]
            [coach.i18n :as i18n :refer [tk]]
            [coach.models :as models]
            [coach.paths :as paths]))

(def efforts ["low" "medium" "high" "xhigh" "max"])

(def deliveries
  "How a task's requests are sent. Batch requests (the Message Batches API)
  cost half and take minutes, at most 24 hours."
  [{:id "auto"    :label (tk "Batch when automatic")
    :about (tk "Half price for requests nobody waits for (after a sync); instant when you click.")}
   {:id "batch"   :label (tk "Always batch")
    :about (tk "Always half price; also your own clicks wait for the batch (usually under an hour).")}
   {:id "instant" :label (tk "Always instant")
    :about (tk "Full price, the answer in a minute or two.")}])

(def delivery-ids (set (map :id deliveries)))

(def batchable
  "Tasks that can go through the batch. Chat and the summary are always
  instant: someone is waiting for them."
  #{"season_plan" "week_plan" "adjust" "debrief"})

(def tasks
  "Every task that calls Claude, with the recommended line of models and effort (the
  defaults), the better ones used while the Max credit lasts (:credit; without it, the same) and
  why the default. Judgement, not measured: care goes where a mistake is
  costly or rare work sets up everything after it; simple, frequent work
  goes to cheaper models."
  [{:id "season_plan"     :label (tk "Season plans")     :line "opus" :effort "high"
    :credit {:line "fable" :effort "high"}
    :about (tk "Plans to race day, or 12 weeks without a date. Rare, long reply.")
    :why   (tk "The hardest reasoning, and every week builds on it; it runs a few times a season.")}
   {:id "week_plan"       :label (tk "Week plans")       :line "opus" :effort "medium"
    :credit {:line "fable" :effort "high"}
    :about (tk "One week of sessions, checked against the rules.")
    :why   (tk "Medium is Opus's own default; the rule checks and your review catch slips.")}
   {:id "adjust"          :label (tk "Plan adjustments") :line "opus" :effort "high"
    :credit {:line "fable" :effort "high"}
    :about (tk "Changes to the next two weeks after signals or a note.")
    :why   (tk "Reacts to pain, illness and fatigue - the riskiest calls. Short answers, so high costs little.")}
   {:id "coach_chat"      :label (tk "Ask the coach")    :line "sonnet" :effort "medium"
    :credit {:line "opus" :effort "high"}
    :about (tk "Your questions about your training, answered from your data.")
    :why   (tk "Reads a lot of data and answers in a few sentences; Sonnet does this at half Opus's price, and plan changes still go through Plan adjustments.")}
   {:id "debrief"         :label (tk "Coach's notes")    :line "sonnet" :effort "medium"
    :credit {:line "opus" :effort "medium"}
    :about (tk "A short note after each workout: planned vs done and what it means for the week.")
    :why   (tk "Short, but later week plans read it too, so Sonnet checks its work at medium effort; after a sync it goes through the half-price batch.")}
   {:id "year_review"     :label (tk "Year review")      :line "opus" :effort "medium"
    :credit {:line "fable" :effort "high"}
    :about (tk "A short review of your year, written from its numbers when you ask for it.")
    :why   (tk "Read once a year, so the wording counts; it runs only on your click and costs a few cents.")}
   {:id "strength_plan"   :label (tk "Strength programs") :line "opus" :effort "medium"
    :credit {:line "fable" :effort "high"}
    :about (tk "A strength program up to your goal, and changes to it that you ask for.")
    :why   (tk "It holds for months, and pain or injuries in your description matter; it runs only on your click.")}
   {:id "athlete_chat"    :label (tk "Athlete chat")     :line "sonnet" :effort "medium"
    :credit {:line "opus" :effort "high"}
    :about (tk "Editing the athlete document by chat.")
    :why   (tk "Exact text edits that must keep the whole document consistent; Sonnet does this at half Opus's price, and you review them before saving.")}
   {:id "athlete_summary" :label (tk "Athlete summary")  :line "haiku" :effort "high"
    :credit {:line "sonnet" :effort "high"}
    :about (tk "The short overview on the athlete card.")
    :why   (tk "It also reads out the limits the app's checks use, so they must be right; Haiku costs about a fortieth of Opus, even high effort costs very little.")}
   {:id "structure"       :label (tk "Session structure") :line "sonnet" :effort "medium"
    :credit {:line "opus" :effort "medium"}
    :about (tk "Blocks and goal for sessions planned before sessions had them, once.")
    :why   (tk "Turns an accepted session's description into steps with targets; careful reading, no planning.")}
   {:id "translation"     :label (tk "Translations")    :line "sonnet" :effort "low"
    :about (tk "Claude's texts in the other dashboard languages, once per result.")
    :why   (tk "Translating short texts needs good wording, not deep thought; Sonnet writes natural German and French.")}])

(def scopes
  "For the Translations task: which languages Claude's texts are kept in."
  [{:id "selected" :label (tk "Selected language only")
    :about (tk "Translated only into the language in use; switching fills in the rest (about a minute). Cheaper.")}
   {:id "all"      :label (tk "All languages")
    :about (tk "Every result is translated into every language right away; switching is instant.")}])

(def scope-ids (set (map :id scopes)))

(def defaults
  (into {} (for [t tasks]
             [(:id t) (cond-> (select-keys t [:line :effort])
                        (batchable (:id t)) (assoc :delivery "auto")
                        (= "translation" (:id t)) (assoc :scope "selected"))])))

(def credit-defaults
  "task id -> {:line :effort} while the Max credit lasts, for the tasks that then get a better model."
  (into {} (for [{:keys [id credit]} tasks :when credit] [id credit])))

(defonce ^{:doc "The DB the choices live in; set by the dashboard on start.
  nil (tests, REPL) means the defaults apply."}
  settings-ds (context/per-athlete-atom nil))

(defn use-db! [ds] (reset! settings-ds ds))

(defn- with-line
  "A stored choice by line. One from before the lines names a model (`\"model\"`): its line counts. Without a line
  that is offered, the task's default applies."
  [choice]
  (let [line (or (models/line-ids (get choice "line")) (models/line-of (get choice "model")))]
    (cond-> (dissoc choice "model" "line")
      line (assoc "line" line))))

(defn- stored [ds]
  (update-vals (or (some-> (db/get-state ds :ai_settings) (json/read-str)) {}) with-line))

(defn- choices
  "stored, with keyword keys and only for known tasks."
  [ds]
  (into {} (for [[t m] (stored ds) :when (defaults t)] [t (update-keys m keyword)])))

(defn all
  "task id -> {:line :effort}: the athlete's choices, else the defaults, whatever the credit says."
  ([] (if-let [ds @settings-ds] (all ds) defaults))
  ([ds] (merge-with merge defaults (update-vals (choices ds) #(dissoc % :own)))))

(defn- own?
  "Did the athlete choose this task's model or effort? A stored choice equal to the default doesn't count (saving the
  delivery alone stored one too), unless it was made in place of the credit's model (:own)."
  [task choice]
  (boolean (or (:own choice)
               (some (fn [k] (and (k choice) (not= (k choice) (get-in defaults [task k])))) [:line :effort]))))

(defn in-use
  "task id -> {:line :effort} as requests use them now: `all`, but with the better `credit-defaults` while the Max
  credit lasts, except for the tasks the athlete chose a model or effort for."
  ([] (if-let [ds @settings-ds] (in-use ds) defaults))
  ([ds] (in-use ds (costs/credit ds)))
  ([ds {:keys [active]}]
   (let [chosen (choices ds)]
     (cond-> (all ds)
       active (->> (into {} (map (fn [[task m]]
                                   [task (if (own? task (chosen task)) m (merge m (credit-defaults task)))]))))))))

(defn for-task
  "{:line :model :effort} for a task (keyword or string), :model being the line's
  current one. Unknown tasks get Opus at high effort."
  [task]
  (let [choice (get (in-use) (some-> task name) {:line "opus" :effort "high"})]
    (assoc choice :model (models/current (:line choice)))))

(defn batch?
  "Should this request go through the half-price batch? `trigger` is :auto
  (started by the app, e.g. after a sync) or :manual (the athlete clicked)."
  [task trigger]
  (case (:delivery (get (all) (name task)))
    "batch" true
    "auto"  (= :auto trigger)
    false))

(defn save!
  "Stores a task's line of models, effort and (for batchable tasks) delivery. The page sends them all, and `field` says
  which one was changed: after a change of the delivery or scope the line and effort aren't a choice, so the stored ones
  stay (the page may show the credit's). While the credit's models are in use, choosing exactly the credit's one takes a
  choice back, and any other is marked :own, or it couldn't be the default's. `with_credit`: the page showed the
  credit's model, which counts as in use, also when the credit ran out since."
  [ds task {:keys [line effort delivery scope field with_credit]}]
  (when-not (defaults task) (throw (ex-info (str "Unknown task: " task) {:task task})))
  (when-not (models/line-ids line) (throw (ex-info (str "Unknown line of models: " line) {:line line})))
  (when-not (some #{effort} efforts) (throw (ex-info (str "Unknown effort: " effort) {:effort effort})))
  (when (and delivery (not (and (batchable task) (delivery-ids delivery))))
    (throw (ex-info (str "Unknown delivery for " task ": " delivery) {:delivery delivery})))
  (when (and scope (not (and (= "translation" task) (scope-ids scope))))
    (throw (ex-info (str "Unknown scope for " task ": " scope) {:scope scope})))
  (let [chosen  {:line line :effort effort}
        better  (credit-defaults task)
        active? (and better (or (true? with_credit) (:active (costs/credit ds))))
        model   (cond
                  (#{"delivery" "scope"} field)   (select-keys (get (choices ds) task) [:line :effort :own])
                  (and active? (= better chosen)) {}
                  active?                         (assoc chosen :own true)
                  :else                           chosen)]
    (db/set-state! ds :ai_settings
                   (json/write-str (assoc (stored ds) task (cond-> model
                                                             delivery (assoc :delivery delivery)
                                                             scope    (assoc :scope scope))))))
  (all ds))

(defn reset-all! [ds]
  (db/set-state! ds :ai_settings (json/write-str {}))
  (all ds))

(defn- overview-task
  "`task` as the page shows it: :line and :effort are the ones in use, :with_credit says that they are the credit's."
  [task saved used]
  (cond-> (merge task used)
    (not= (select-keys saved [:line :effort]) (select-keys used [:line :effort])) (assoc :with_credit true)))

(defn- overview-for [ds credit]
  {:tasks (for [task tasks]
           (-> (overview-task task (get (all ds) (:id task)) (get (in-use ds credit) (:id task)))
               (update :label i18n/t) (update :about i18n/t) (update :why i18n/t)))
   :defaults defaults
   :deliveries (for [d deliveries] (-> d (update :label i18n/t) (update :about i18n/t)))
   :scopes (for [d scopes] (-> d (update :label i18n/t) (update :about i18n/t)))
   :lines (models/overview)
   :efforts efforts
   ;; what all athletes spent together is the main athlete's to know, like the costs page
   :credit (when-not (paths/instance) credit)})

(defn overview [ds] (overview-for ds (costs/credit ds)))
