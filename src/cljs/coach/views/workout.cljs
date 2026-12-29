(ns coach.views.workout
  "One planned session as a card: what it is for, what to focus on, and its
  blocks (coach.workout). Opened from the calendar, the plan and the day."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t]]
            [coach.ui :as ui]
            [coach.views.own :as own]
            [coach.views.plan :as plan]
            [coach.views.structure :as st]))

(defn url [id] (str "/api/plan/workouts/" id))

(defn- status-pill [{:keys [status activity_id deviation]}]
  (case status
    "done"      (if activity_id
                  [:a.pill {:href (str "#/activities/" activity_id)} (t "✓ done") " · " (t "Open activity")
                   (when deviation (str " · " (t (ui/deviation-labels deviation))))]
                  (ui/pill "--green" (t "✓ done")))
    "missed"    [:span.pill.missed (t "missed")]
    "skipped"   (ui/pill (t "skipped"))
    "cancelled" (ui/pill (t "cancelled"))
    nil))

(defn goal-section [{:keys [goal reason intensity]}]
  (list
   (when-not (str/blank? goal)
     [:div {:replicant/key "goal"} [:div.lab (t "Goal & focus")] [:div.wk-goal goal]])
   (when-not (str/blank? intensity)
     [:div.sub {:replicant/key "int"} intensity])
   (when-not (str/blank? reason)
     [:div.sub {:replicant/key "why"} (t "Why: {0}" reason)])))

(defn structure-section [{:keys [blocks description]}]
  (if (seq blocks)
    (list [:div.lab {:replicant/key "lab"} (t "Structure")]
          [:div {:replicant/key "prof"} (st/profile blocks)]
          [:div {:replicant/key "list"} (st/block-list blocks)])
    (when-not (str/blank? description)
      (list [:div.lab {:replicant/key "lab"} (t "Structure")]
            [:div {:replicant/key "desc"} description]))))

(defn- apply-change
  "PATCH body for one readiness suggestion."
  [{:keys [to slot]}]
  (cond (= "REST" to) {:status "skipped"}
        :else (cond-> {}
                to   (assoc :session_id to :title (plan/session-names to))
                slot (assoc :slot slot))))

(defn planned-today [{:keys [workouts signals changes level]}]
  (let [by-id (into {} (map (juxt :workout_id identity)) changes)]
    [:div.divider
     [:div.lab (t "Planned today")]
     (if (seq workouts)
       (for [w workouts
             :let [c (by-id (:id w))]]
         [:div {:replicant/key (:id w) :style {:display "flex" :flex-direction "column" :gap "4px"}}
          (ui/planned-card w)
          (when c
            [:div {:style {:display "flex" :gap "8px" :align-items "center" :flex-wrap "wrap"}}
             [:span.sub (t "Readiness suggests: {0}"
                           (cond (= "REST" (:to c)) (t "rest instead")
                                 :else (str/join ", "
                                                 (remove nil? [(some->> (:to c) plan/session-names (t "change to {0}"))
                                                               (when (:slot c) (t "move to the evening"))]))))]
             [:button.pill {:on {:click [[:api "PATCH" (str "/api/plan/workouts/" (:id w)) (apply-change c)]]}}
              (t "Apply")]])])
       [:div.sub (t "Nothing planned today.")])
     (when (seq signals)
       [:div.sub {:style {:color (if (= "rest" (name level)) "var(--red)" "var(--text-2)")}}
        (str/join " · " signals)])]))

(defn- reason-text [reason]
  (case reason
    "not-planned"   (t "Only planned sessions can be sent.")
    "past"          (t "This session's day has passed.")
    "unsupported"   (t "This device can't receive this kind of session.")
    "too-far"       (t "Coros takes workouts up to {0} days ahead." 90)
    "not-connected" (t "Not connected. Connect it in Settings.")
    nil))

(defn- device-row
  "One device in the send panel: what was sent, or why nothing can be, and the button."
  [id service label {:keys [reason sent_at changed]} {:keys [busy error old-left]}]
  [:div.send-row {:replicant/key service}
   [:div
    [:b label]
    [:div.sub
     (cond reason (reason-text reason)
           sent_at (str (t "Sent {0}" (ui/date-long (subs sent_at 0 10)))
                        (when changed (str " · " (t "changed since sent"))))
           :else (t "Not sent yet."))]
    (when (and (= "coros" service) old-left)
      [:div.sub.send-warn
       (t "The earlier copy stays on {0} in the COROS app. Remove it there." (ui/date-long old-left))])
    (when (and error (not busy)) [:div.error error])]
   [:button.pill {:disabled (boolean (or reason busy))
                  :on {:click [[:send-workout id service]]}}
    (cond (= busy service) (t "Sending…")
          sent_at (t "Send again")
          :else (t "Send"))]])

(defn send-panel
  "The \"Send to device\" button and, once opened, a row per device."
  [{:keys [id send]} {:keys [open] :as st}]
  (when (some #(not (#{"past" "not-planned"} (:reason %))) (vals send))
    [:div {:replicant/key "send"}
     [:button.pill {:on {:click [[:set-in-ui :send id :open (not open)]]}}
      (t "Send to device")]
     (when open
       [:div.send-panel
        (device-row id "garmin" (t "Garmin (watch)") (:garmin send) st)
        (device-row id "coros" (t "Coros (bike computer)") (:coros send) st)
        [:div.sub (t "It reaches the device at its next sync with Garmin Connect or the COROS app.")]])]))

(defn- own-section
  "An own session's page: its form, or what can be done with it."
  [{:keys [id status] :as w} {:keys [open note] :as st}]
  (ui/card {}
           [:div.lab (t "Your own session")]
           (if open
             (own/form id w nil st)
             (list
              [:div (t "This session counts towards your weekly training load. The coach leaves it as you entered it and plans your other sessions around it.")]
              (when note [:div.sub note])
              (when (= "planned" status)
                [:div.pills {:style {:margin-top "8px"}}
                 [:button.pill {:on {:click [[:set-in-ui :own id {:open true}]]}} (t "Edit")]
                 [:button.pill {:on {:click [[:own-remove id]]}} (t "Remove")]])))))

(defn view [{:keys [data errors ui]} url]
  (let [w (get data url)]
    [:div {:style {:display "contents"}}
     [:div [:button.link-back {:on {:click [[:back]]}} (t "← Back")]]
     (when-let [e (get errors url)] [:div.error (t "Could not load: {0}" e)])
     (when w
       (list
        [:div.workout-head {:replicant/key "head" :class [(str "st-" (ui/session-status w)) (when (:own w) "own")]}
         [:div (plan/session-chip (:session_id w)) (when (:own w) (list " " (ui/extra-tag)))]
         [:h1 (if (:own w) (ui/workout-name w) (:title w))]
         [:div.sub (str/join " · " (remove str/blank? [(ui/date-long (:date w)) (:slot w) (plan/amount w)]))]
         (let [p (status-pill w) sp (when-not (:own w) (send-panel w (get-in ui [:send (:id w)])))]
           (when (or p sp) [:div.pills {:style {:margin-top "8px"}} p sp]))]
        ;; which session of the strength program it is (coach.strength-data)
        (when-let [l (:strength_session w)]
          [:div {:replicant/key "strength"}
           (ui/card {:tint "purple"}
                    [:p [:b (t "Session {0} of your strength program" l)]]
                    [:div [:a.btn-ink.inline {:href "#/strength"} (t "Open the session")]])])
        (if (:own w)
          [:div {:replicant/key "own"} (own-section w (get-in ui [:own (:id w)]))]
          [:div.row {:replicant/key "body"}
           (into (ui/card {:flex "1 1 320px"}) (goal-section w))
           (into (ui/card {:flex "2 1 420px"}) (or (structure-section w)
                                                   [[:div.empty (t "No structure for this session.")]]))])))]))
