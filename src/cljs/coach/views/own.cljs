(ns coach.views.own
  "The athlete's own sessions: the form to add or change one, the week's line of planned and extra time, and the
  choice on an activity's page of what it was."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t tk]]
            [coach.own :as own]
            [coach.ui :as ui]))

(def efforts [["EASY" (tk "Easy")] ["MOD" (tk "Moderate")] ["HARD" (tk "Hard")]])

(defn- defaults [w date]
  (let [{:keys [sport effort]} (own/parts (:session_id w))
        shown #(when (and % (pos? %)) (str %))]
    {:sport (or sport "RIDE") :effort (or effort "EASY") :date (or (:date w) date) :slot (or (:slot w) "AM")
     :title (or (:title w) "") :duration_min (or (shown (:duration_min w)) "")
     :distance_km (or (shown (:distance_km w)) "") :ascent_m (or (shown (:ascent_m w)) "")}))

(defn- select [value set options]
  [:select {:on {:change [set]}}
   (for [[v label] options] [:option {:replicant/key v :value v :selected (= v value)} label])])

(defn form
  "The form for a new session (`w` nil) on `date`, or own session `w`. `st` is its state, kept in [:ui :own id]: :fields
  typed so far, :busy and :error."
  [id w date {:keys [fields busy error]}]
  (let [shown (merge (defaults w date) fields)
        put   (fn [k] [:set-in-ui :own id :fields k :event/target-value])
        input (fn [k label attrs]
                [:label {:replicant/key (name k)} label
                 [:input (merge {:value (shown k) :on {:input [(put k)]}} attrs)]])]
    [:div.own-form {:replicant/key "own-form"}
     [:div.own-fields
      [:label (t "Sport") (select (:sport shown) (put :sport)
                                  (for [[s fam] own/sports] [s (t (:label (ui/family-by-id fam)))]))]
      (input :date (t "Day") {:type "date" :min (ui/iso-today)})
      [:label (t "Time of day") (select (:slot shown) (put :slot) [["AM" (t "Morning")] ["PM" (t "Afternoon")]])]
      (input :duration_min (t "Minutes") {:type "number" :min 1 :max 1440 :inputmode "numeric"})
      [:label (t "Effort") (select (:effort shown) (put :effort) (for [[e label] efforts] [e (t label)]))]
      (input :title (t "Name (optional)") {:type "text" :maxlength 80})
      (input :distance_km (t "Distance in km (optional)") {:type "number" :min 0 :step 0.1 :inputmode "decimal"})
      (input :ascent_m (t "Ascent in m (optional)") {:type "number" :min 0 :step 10 :inputmode "numeric"})]
     (when error [:div.error error])
     [:div.plan-footer
      [:button.btn-ink {:disabled (boolean busy) :on {:click [[:own-save id shown]]}}
       (if w (t "Save") (t "Add to the plan"))]
      [:button.pill {:on {:click [[:own-close id]]}} (t "Cancel")]]
     [:div.sub (t "This session counts towards your weekly training load. If its estimated load is at least 30 TSS and at least as high as your average daily load, the coach suggests changes to the days before and after it. You can accept or decline.")]]))

(defn add-card
  "On the Plan page: the button, or the form once it is open. `date` comes from the address (a day's \"Add own
  session\") and opens it too; what is typed there is kept for that day alone."
  [ui-state date]
  (let [id   (or date :new)
        note (get-in ui-state [:own :new :note])
        {:keys [open] :as st} (get-in ui-state [:own id])]
    [:div {:replicant/key "own"}
     (if (or open date)
       (ui/card {} [:h2.week-title (t "Your own session")] (form id nil (or date (ui/iso-today)) st))
       [:div.own-add
        [:button.pill {:on {:click [[:set-in-ui :own :new {:open true}]]}} (t "+ Add own session")]
        (when note [:span.sub note])])]))

(defn time-line
  "\"Planned 4h 15m + extra 2h\", nil without anything extra."
  [workouts extra]
  (let [more (own/extra-min workouts extra ui/active-secs)]
    (when (pos? more)
      [:div.own-time {:replicant/key "own-time"}
       [:span (t "Planned {0}" (ui/hm (* 60 (own/planned-min workouts))))]
       [:span.extra-tag (t "+ extra {0}" (ui/hm (* 60 more)))]])))

(defn extra-row
  "A recorded extra activity in the Plan page's week."
  [{:keys [id sport name date tss] :as a} short-date]
  (let [fam (ui/family sport)]
    [:div.plan-row.st-extra {:replicant/key (str "x" id)}
     [:div.plan-when (short-date date)]
     [:div.plan-what
      [:div [:span.chip {:class (clojure.core/name (:id fam))} (ui/sport-icon fam 13) (t (:label fam))] " "
       [:a.plain {:href (str "#/activities/" id)} [:b name]] " " (ui/extra-tag)]
      [:div.sub (str/join " · " (remove nil? [(str (js/Math.round (/ (or (ui/active-secs a) 0) 60)) " min")
                                              (when tss (str (js/Math.round tss) " TSS"))]))]]
     [:div.plan-actions [:a.pill {:href (str "#/activities/" id)} (t "✓ done")]]]))

(defn match-card
  "On an activity's page: whether it was extra or which planned session it was, and the buttons to correct that."
  [{:keys [id] {:keys [extra workout_id choices] :as match} :plan_match}]
  (when (and match (or extra (seq choices)))
    (let [url    (str "/api/activities/" id "/plan")
          button (fn [k label wid]
                   [:button.pill {:replicant/key k :on {:click [[:api "PUT" url {:workout_id wid}]]}} label])
          others (remove #(= workout_id (:id %)) choices)]
      [:div {:replicant/key "match"}
       (ui/card {}
                [:div.lab (t "In your plan")]
                [:div (if extra
                        (list (ui/extra-tag) " " (t "This activity was extra training on top of the coach's plan."))
                        (if workout_id
                          (t "It counts as a planned session.")
                          (t "This activity belongs to no session in your plan.")))]
                [:div.pills {:style {:margin-top "8px"}}
                 (when workout_id (button "extra" (if extra (t "It wasn't that session") (t "It was extra")) nil))
                 (for [w others]
                   (button (:id w) (t "It was: {0}" (ui/workout-name w)) (:id w)))])])))
