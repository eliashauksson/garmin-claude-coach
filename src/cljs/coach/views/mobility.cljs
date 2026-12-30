(ns coach.views.mobility
  "Strength & mobility: the one entry for the Strength and the Stretching page, with the week's goal for both and what
  comes next in each."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t]]
            [coach.mobility :as mobility]
            [coach.strength :as strength]
            [coach.stretching :as routines]
            [coach.ui :as ui]
            [coach.views.strength :as strength-view]
            [coach.views.stretching :as stretching]))

(defn- plan-url "This week and the next, for what comes next on a Sunday." [today]
  (let [monday (ui/monday today)] (str "/api/plan?from=" monday "&to=" (ui/add-days monday 13))))

(defn urls [] [(plan-url (ui/iso-today)) strength-view/url stretching/url])

(defn- day-text [today date]
  (condp = date
    today                 (t "Today")
    (ui/add-days today 1) (t "Tomorrow")
    (ui/date-long date)))

(defn- goal-part [k label color {:keys [done total]}]
  (when (pos? total)
    [:div {:replicant/key k}
     [:b (t "{0} of {1}" done total)] [:div.sub label]
     [:div.track {:aria-hidden "true"} [:i {:style {:width (str (* 100 (/ done total)) "%") :background color}}]]]))

(defn- week-card [plan {:keys [logs recorded]} today]
  (let [monday (ui/monday today)
        {:keys [strength stretching]} (mobility/week-goal plan logs recorded monday (ui/add-days monday 6))]
    (ui/card {}
             [:h2 (t "This week")]
             (if (zero? (+ (:total strength) (:total stretching)))
               [:p.sub (t "Nothing is planned for this week. You can train or stretch any day.")]
               [:div.mobility-goal
                (goal-part "strength" (t "Strength") "var(--purple)" strength)
                (goal-part "stretching" (t "Stretching") "var(--fam-swim)" stretching)]))))

(defn- part [icon title next-text & links]
  (ui/card {}
           [:div.mobility-part icon [:h2 title]]
           [:p next-text]
           (into [:div.mobility-part] links)))

(defn- strength-card [{:keys [program proposal today planned next]} live now]
  (let [on      (first planned)
        letter  (keyword (or (:session on) next))
        entries (remove :rest (get today letter))]
    (part (ui/icon-chip :sport-strength "--purple" "--tint-purple" {:soft? true}) (t "Strength")
          (cond
            live         (t "Session {0} is still open." (:session live))
            program      (str/join " · " (remove nil? [(t "Session {0}" (name letter))
                                                       (when on (day-text now (:date on)))
                                                       (t "about {0} min" (strength/minutes entries))]))
            proposal     (t "A new program waits for your decision.")
            :else        (t "A program for your sport and goal, with every exercise shown."))
          [:a.btn-ink.inline {:href (if live (str "#/strength?view=" (if (:after? live) "after" "gym")) "#/strength")}
           (cond live (t "Go on") program (t "Open the session") proposal (t "Look at it") :else (t "Get a program"))]
          (when program [:a {:replicant/key "program" :href "#/strength?view=program"} (t "Program")])
          (when program [:a {:replicant/key "progress" :href "#/strength?view=progress"} (t "Progress")]))))

(defn- stretching-card [plan now]
  (let [w (mobility/next-stretch plan now)]
    (part (ui/icon-chip :stretch "--fam-swim" "--chip-swim-bg" {:soft? true}) (t "Stretching")
          (if w
            (str (stretching/routine-name (routines/routine-of w)) " · " (day-text now (:date w)))
            (t "Short routines for your sport. You can start one at any time."))
          (when w [:a.btn-ink.inline {:replicant/key "open" :href (stretching/page-of w)} (t "Open the routine")])
          [:a {:replicant/key "all" :href "#/stretching" :class (when-not w "btn-ink inline")} (t "All routines")])))

(defn view [{:keys [data errors ui]}]
  (let [today (ui/iso-today)
        url   (plan-url today)
        plan  (get data url)
        d     (get data strength-view/url)]
    [:div.mobility {:replicant/key "mobility"}
     [:div.page-head [:div.title (ui/back-link) [:h1 (t "Strength & mobility")]]]
     (for [u (urls) :let [e (get errors u)] :when e]
       [:div.error {:replicant/key u} (t "Could not load: {0}" e)])
     (when (and plan d) (week-card plan d today))
     (when d (strength-card d (get-in ui [:strength :live]) today))
     (when plan (stretching-card plan today))]))
