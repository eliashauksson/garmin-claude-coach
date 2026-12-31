(ns coach.setup
  "Pure. The guided setup of a new athlete (#/setup): its steps in their order, who sees which, which are done and what
  is still left. `s` everywhere is the :setup of /api/sync (coach.setup-data/overview): the facts, which say what is
  done, and what the athlete answered: :status (nil: never opened, \"open\", \"left\": finished or left), :marks
  {step \"later\", \"no\" or \"done\"} and :hidden. Done is worked out from the facts; only the steps without one
  (`by-mark`) keep a \"done\"."
  (:require [coach.i18n :refer [tk]]))

(def steps
  "`:title` in the list of steps, `:todo` on Today while it is left. `:base?`: planning needs it. `:optional?`: can be
  declined. The features are last and need nothing done. Strength and stretching come before the plan: the first weeks
  are planned right after it, with what is there by then."
  [{:id "watch"      :title (tk "Your watch") :todo (tk "Connect your watch") :base? true}
   {:id "claude"     :title (tk "Your coach, Claude") :todo (tk "Connect Claude") :base? true}
   {:id "you"        :title (tk "You and your goal") :todo (tk "Tell the coach about yourself") :base? true}
   {:id "strength"   :title (tk "Strength") :todo (tk "Choose a strength program") :optional? true}
   {:id "stretching" :title (tk "Stretching") :todo (tk "Set up stretching") :optional? true}
   {:id "eating"     :title (tk "Eating") :todo (tk "Turn on eating suggestions") :optional? true}
   {:id "cycle"      :title (tk "Your cycle") :todo (tk "Follow your cycle") :optional? true}
   {:id "plan"       :title (tk "Your training plan") :todo (tk "Create your training plan") :base? true}
   {:id "gear"       :title (tk "Bikes and shoes") :todo (tk "Add bikes and shoes") :optional? true}
   {:id "today"      :title (tk "Your Today page") :todo (tk "Arrange your Today page") :optional? true}
   {:id "features"   :title (tk "Everything else")}])

(def ids (mapv :id steps))
(def by-id (into {} (map (juxt :id identity)) steps))
(def by-mark "The steps that no fact shows as done." #{"stretching" "today" "features"})

(defn- shown? [{:keys [admin claude woman]} id]
  (case id
    ;; the key is the main athlete's to give
    "claude" (or (true? admin) (not claude))
    "cycle"  (boolean woman)
    true))

(defn shown "The steps this athlete sees." [s] (filterv #(shown? s (:id %)) steps))

(defn mark [s id] (get-in s [:marks (keyword id)]))

(defn done? [{:keys [garmin coros claude athlete strength eating cycle season gear] :as s} id]
  (boolean (case id
             "watch"    (or garmin coros)
             "claude"   claude
             "you"      athlete
             "strength" strength
             "eating"   eating
             "cycle"    cycle
             "plan"     season
             "gear"     gear
             (= "done" (mark s id)))))

(defn state-of "\"done\", \"later\", \"no\" or nil." [s id]
  (if (done? s id) "done" (#{"later" "no"} (mark s id))))

(defn left
  "The steps still to do, for the card on Today. An athlete from before the guided setup (never opened) only sees what
  planning needs."
  [{:keys [status] :as s}]
  (filterv (fn [{:keys [id base?]}]
             (and (not= "features" id) (or status base?) (not (#{"done" "no"} (state-of s id)))))
           (shown s)))

(defn opens?
  "Whether the app begins with the setup: under way, or a new athlete, with neither a file nor a season plan."
  [{:keys [status athlete season season_running]}]
  (or (= "open" status) (and (nil? status) (not athlete) (not season) (not season_running))))

(defn before
  "The ids of the steps this athlete sees before `id`, which needn't be one of them: the page may still be on a step
  that has just gone (Claude, once the main athlete has added the key)."
  [s id]
  (let [earlier (set (take-while #(not= id %) ids))]
    (filterv earlier (map :id (shown s)))))

(defn neighbour "The id of the step after `id` (`n` 1) or before it (-1), nil past the ends." [s id n]
  (let [earlier (before s id)]
    (if (neg? n)
      (peek earlier)
      (first (remove (conj (set earlier) id) (map :id (shown s)))))))

(defn first-open "Where to go on: the first step that is neither done nor answered, else the features." [s]
  (or (some #(when-not (state-of s (:id %)) (:id %)) (shown s)) "features"))

(defn after
  "What is kept, `kept` ({:status :marks :hidden}), after one `change` of the page: {:status \"open\" or \"left\"},
  {:hidden true} or {:step id :mark \"later\", \"no\", \"done\" or nil}. Nil when it isn't one."
  [kept {:keys [status hidden step mark] :as change}]
  (cond
    (contains? change :status) (when (#{"open" "left"} status) (assoc kept :status status))
    (contains? change :hidden) (when (boolean? hidden) (assoc kept :hidden hidden))
    (nil? (by-id step))        nil
    (nil? mark)                (update kept :marks dissoc (keyword step))
    (and (= "done" mark) (not (by-mark step)))         nil
    (and (= "no" mark) (not (:optional? (by-id step)))) nil
    (#{"later" "no" "done"} mark) (assoc-in kept [:marks (keyword step)] mark)))
