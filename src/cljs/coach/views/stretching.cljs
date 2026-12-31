(ns coach.views.stretching
  "The Stretching page (of Strength & mobility, and from the plan): the routines with why they were chosen, a routine
  with its stretches (?r=), one stretch with its moving figure and notes (?s=), and the guided mode. Also a planned or
  suggested routine's row on the Plan page and its line on Today, a day and the calendar."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t]]
            [coach.sound :as sound]
            [coach.stretch-texts :as texts]
            [coach.stretching :as stretching]
            [coach.ui :as ui]
            [coach.views.figure :as figure]
            [coach.views.wiki :as wiki]))

(def url "/api/stretching")

(defn- workout-url [id] (str "/api/plan/workouts/" id))

(defn urls [{{:keys [w]} :params}] (cond-> [url] w (conj (workout-url w))))

(defn- href [params]
  (let [qs (for [[k v] params :when v] (str (name k) "=" v))]
    (str "#/stretching" (when (seq qs) (str "?" (str/join "&" qs))))))

(defn- top [params] {:href (href params) :on {:click [[:scroll-top]]}})

;; ---------------------------------------------------------------------------
;; Words

(defn stretch-name [id] (t (:name (texts/stretches id))))
(defn routine-name [id] (t (texts/routines id)))

(defn dose
  "How long or how often: \"2 × 35 s each side\"."
  [{:keys [stretch hold sets]}]
  (let [{:keys [sides reps]} (stretching/stretches stretch)
        n (if reps (t "{0} times" reps) (str hold " s"))]
    (str (when (> sets 1) (str sets " × ")) n (when (= 2 sides) (str " " (t "each side"))))))

(defn- minutes-of [routine prefs]
  (stretching/minutes (stretching/steps routine prefs) (stretching/change-of prefs)))

(defn- evidence [rows]
  [:ul.stretch-evidence
   (for [{:keys [text grade url]} rows]
     [:li {:replicant/key text} (t text) " " (wiki/grade-pill grade)
      (when url (list " " [:a {:href url :target "_blank" :rel "noopener"} (t "Source")]))])])

(defn- notes
  "How a stretch is done, and when to stop. `shown` and `on-mistake` as in `figure/notes`."
  [id shown on-mistake]
  (list (figure/notes (texts/stretches id) shown on-mistake)
        [:p.sub {:replicant/key "stop"}
         (t "A stretch pulls, it never hurts. Stop if you feel sharp pain, numbness or tingling, and leave out a spot that is injured.")]))

(defn- stage [id mistake & [opts]]
  (figure/stage (merge {:move id :stretch? true :label (stretch-name id) :mistake mistake
                        :mistake-label (some #(when (= mistake (:id %)) (t (:what %)))
                                             (:mistakes (texts/stretches id)))}
                       opts)))

;; ---------------------------------------------------------------------------
;; The routine in the plan

(defn- when-text [w] (t (texts/times (if (= "AM" (:slot w)) :morning :evening))))

(defn page-of "The page of a planned routine." [w] (href {:r (stretching/routine-of w) :w (:id w)}))

(defn line
  "A planned routine as one link, on Today, a day's page and in the calendar. Nothing for one that was skipped."
  [{:keys [id status] :as w} & [{:keys [class]}]]
  (when-let [r (and (not= "skipped" status) (stretching/routine-of w))]
    [:a.stretch-line {:replicant/key (str "s" id) :href (page-of w) :class (remove nil? [class status])}
     (ui/stretch-icon 15)
     [:span [:b (t "Stretching")] " " (routine-name r)
      [:span.sub (str " · " (when-text w) (when (= "done" status) (str " · " (t "done"))))]]]))

(defn plan-row
  "A planned routine on the Plan page; it is never missed."
  [{:keys [id date status reason] :as w} prefs date-text]
  (when-let [r (stretching/routine-of w)]
    (let [patch (fn [k label body]
                  [:button.pill {:replicant/key k :on {:click [[:api "PATCH" (workout-url id) body]]}} label])]
      [:div.plan-row.stretch-row {:replicant/key id :class status}
       [:div.plan-when (date-text date) [:span.sub (str " " (when-text w))]]
       [:div.plan-what
        [:div (ui/stretch-chip) " " [:a.plain {:href (page-of w)} [:b (routine-name r)]]]
        [:div.sub (str/join " · " (remove str/blank? [(str (minutes-of r prefs) " min") reason]))]]
       [:div.plan-actions
        (if (= "planned" status)
          (list [:a.pill {:replicant/key "o" :href (page-of w)} (t "Open")]
                (patch "m" (t "Mark done") {:status "done"})
                (patch "k" (t "Skip") {:status "skipped"}))
          (list [:span.pill {:replicant/key "s"} (if (= "done" status) (t "✓ done") (t "skipped"))]
                (patch "u" (t "Undo") {:status "planned"})))]])))

(defn- week-dates [monday] (map #(ui/add-days monday %) (range 7)))

(defn- item-row
  [{:keys [idx date reason decision] :as item} {:keys [proposal prefs ui-state monday date-text items planned]}]
  (let [r       (stretching/routine-of item)
        url     (str "/api/plan/proposals/" proposal "/items/" idx)
        edits   (get-in ui-state [:edits proposal idx])
        open?   (= "pending" decision)]
    [:div.plan-row.stretch-row {:replicant/key idx :class decision}
     [:div.plan-when (date-text (get edits :date date)) [:span.sub (str " " (when-text item))]]
     [:div.plan-what
      [:div (ui/stretch-chip) " " [:a.plain {:href (href {:r r})} [:b (routine-name r)]]]
      [:div.sub (str/join " · " (remove str/blank? [(str (minutes-of r prefs) " min") reason]))]
      (when (get-in ui-state [:editing proposal idx])
        [:div.plan-edit
         [:label (t "Day") " "
          [:select {:on {:change [[:set-in-ui :edits proposal idx :date :event/target-value]]}}
           (for [d (stretching/free-days (week-dates monday) idx items (get-in ui-state [:edits proposal])
                                         planned)]
             [:option {:replicant/key d :value d :selected (= d (get edits :date date))} (date-text d)])]]])]
     [:div.plan-actions
      (if open?
        (list [:button.btn-ink {:replicant/key "a"
                                :on {:click [[:api "POST" url {:decision "accepted" :edits edits}]
                                             [:set-in-ui :editing proposal idx false]]}} (t "Accept")]
              [:a.pill {:replicant/key "v" :href (href {:r r})} (t "View and edit")]
              [:button.pill {:replicant/key "e"
                             :on {:click [[:set-in-ui :editing proposal idx
                                           (not (get-in ui-state [:editing proposal idx]))]]}} (t "Other day")]
              [:button.pill {:replicant/key "r" :on {:click [[:api "POST" url {:decision "rejected"}]]}} (t "Skip")])
        (list [:span.pill {:replicant/key "d"} (if (= "rejected" decision) (t "skipped") (t "✓ accepted"))]
              [:button.pill {:replicant/key "u"
                             :on {:click [[:api "POST" url {:decision (if (= decision "rejected")
                                                                        "accepted" "rejected")}]]}}
               (if (= decision "rejected") (t "Accept instead") (t "Undo"))]))]]))

(defn moved
  "The days chosen on the page for routines of a proposal that aren't accepted yet, for accepting all: {idx date}."
  [items edits]
  (into {} (for [{:keys [idx decision] :as i} items
                 :let [day (get-in edits [idx :date])]
                 :when (and day (= "pending" decision) (stretching/stretch? i))]
             [idx day])))

(defn proposal-part
  "The routines a week's proposal suggests, under its sessions. `opts`: :proposal its id, :prefs, :ui-state, :monday,
  :planned the routines the week keeps, and :date-text."
  [items opts]
  (when-let [items (seq (filter stretching/routine-of items))]
    [:div.stretch-proposal {:replicant/key "stretching"}
     [:h3 (t "Stretching")]
     [:div.sub (t "Short routines that fit your sport and the day's training. They add no training load, a rest day stays a rest day, and a routine you leave out isn't marked as missed.")]
     [:div.plan-list (for [i items] (item-row i (assoc opts :items items)))]]))

;; ---------------------------------------------------------------------------
;; Pages

(defn- thumb-row [id sub link & [button]]
  [:div.stretch-item {:replicant/key id}
   [:a (top link)
    (figure/still id (stretch-name id))
    [:span [:b (stretch-name id)] [:span.sub sub]]]
   button])

(defn tap [change id & [more]] [:api "PUT" url (merge {:change change :id id} more)])

(defn- overview [{:keys [sport prefs]}]
  (let [{:keys [why] rows :evidence} (texts/sports (keyword sport))
        offered (stretching/offered (keyword sport))]
    (list
     [:div.page-head
      [:div.title (ui/back-link "#/strength-mobility" (t "← Strength & mobility")) [:h1 (t "Stretching")]]]
     (ui/card {}
              [:p (t "The coach suggests about four short routines a week with your plan, two or three in weeks with two strength sessions. You can also start one at any time.")]
              [:div.stretch-routines
               (for [id (distinct (concat offered (keys stretching/routines)))]
                 [:a.stretch-routine (assoc (top {:r id}) :replicant/key id)
                  (let [s (or (:stretch (first (stretching/steps id prefs))) "cat_cow")]
                    (figure/still s (stretch-name s)))
                  [:span [:b (routine-name id)]
                   [:span.sub (t (texts/times (:when (stretching/routines id)))) " · " (minutes-of id prefs) " min"]
                   (when (some #{id} offered) [:span.sub (t "Fits your sport")])]])])
     (ui/card {}
              [:h2.section-title (t "Where do you feel stiff?")]
              [:div.stretch-chips
               (for [[k label] texts/stiff-areas
                     :let [on? (boolean (some #{k} (:stiff prefs)))]]
                 [:button.pill {:replicant/key k :type "button" :aria-pressed (str on?)
                                :on {:click [(tap "stiff" k {:on (not on?)})]}}
                  (t label)])]
              [:div.sub (t "These areas get more time in every evening routine. People who are stiff gain the most from stretching.")])
     (ui/card {}
              [:h2.section-title (t "Routines in your plan")]
              [:div.choice
               (for [[off? label] [[false (t "On")] [true (t "Off")]]
                     :let [now? (= off? (boolean (:off prefs)))]]
                 [:button {:replicant/key label :type "button" :class (when now? "on") :aria-pressed (str now?)
                           :on {:click [[:api "PUT" url {:change "off" :on off?}]]}}
                  label])]
              [:div.sub (t "When it is off, the coach plans your weeks without stretching. This page stays as it is.")])
     (ui/card {} [:h2.section-title (t "Why these stretches")] [:p (t why)] (evidence rows))
     (ui/card {} [:h2.section-title (t "What stretching does, and what it doesn't")] (evidence texts/general)
              [:p.sub (t "A physiotherapist has not checked these stretches and notes.")])
     (ui/card {}
              [:h2.section-title (t "All stretches")]
              [:div (for [id (keys texts/stretches)]
                      (thumb-row id (t (:works (texts/stretches id))) {:s id}))]))))

(defn- routine-page
  "`waiting?`: the planned routine isn't loaded yet, so starting now couldn't tick it off. `short?`: one round only."
  [{:keys [prefs]} routine {:keys [id status] :as planned} waiting? short?]
  (let [full  (stretching/steps routine prefs)
        brief (stretching/short-version full)
        steps (if short? (or brief full) full)
        change (stretching/change-of prefs)
        in    (set (map :stretch steps))
        here  {:r routine :w id}
        props (distinct (mapcat #(:props (stretching/stretches %)) in))]
    (list
     [:div.page-head
      [:div.title (if id (ui/back-link "#/plan" (t "← Plan")) (ui/back-link "#/stretching" (t "← Stretching")))
       [:h1 (routine-name routine)]
       [:div.sub (str/join " · " (remove nil? [(when planned (ui/date-short (:date planned)))
                                               (t (texts/times (:when (stretching/routines routine))))
                                               (str (stretching/minutes steps change) " min")
                                               (when (= "done" status) (t "done"))]))]]]
     (when-not (str/blank? (:reason planned)) [:p.stretch-reason (:reason planned)])
     (when brief
       (ui/seg (boolean short?) [[false (t "Full, about {0} min" (stretching/minutes full change))]
                                 [true (t "Short, about {0} min" (stretching/minutes brief change))]]
               [:set-ui :stretch-short?] {:soft? true}))
     [:button.btn-ink.stretch-start
      {:type "button" :disabled (or waiting? (empty? steps))
       :on {:click [[:stretch-play :start steps change routine (when (= "planned" status) id)]]}}
      (t "Start routine")]
     (when (seq props)
       [:div.sub (t "You need: {0}." (str/join ", " (map #(t (texts/props %)) props)))])
     (ui/card {}
              (if (seq steps)
                [:div (for [{:keys [stretch] :as step} steps]
                        (thumb-row stretch
                                   (str (dose step) (when (some #{stretch} (:always prefs))
                                                      (str " · " (t "always included"))))
                                   (assoc here :s stretch)
                                   [:button.stretch-x {:type "button"
                                                       :aria-label (t "Remove {0}" (stretch-name stretch))
                                                       :on {:click [(tap "out" stretch {:routine routine})]}}
                                    "✕"]))]
                [:p (t "No stretches left. Add one below.")]))
     (ui/card {}
              [:h2.section-title (t "Time to change side or position")]
              [:div.stretch-chips
               (for [secs stretching/change-choices]
                 [:button.pill {:replicant/key secs :type "button" :aria-pressed (str (= secs change))
                                :on {:click [(tap "time" secs)]}} (str secs " s")])]
              [:div.sub (t "This holds for every routine.")]
              [:div (sound/button)]
              [:div.sub (t "You hear when to change, when a hold begins and when you are done.")])
     (when-let [more (seq (filter #(and (not (in %)) (stretching/fits? routine %)) (keys texts/stretches)))]
       (ui/card {}
                [:h2.section-title (t "Add a stretch")]
                [:div (for [s more]
                        (thumb-row s (t (:works (texts/stretches s))) (assoc here :s s)
                                   [:button.stretch-x {:type "button" :aria-label (t "Add {0}" (stretch-name s))
                                                       :on {:click [(tap "in" s {:routine routine})]}}
                                    "+"]))]))
     [:div.sub (t "Your changes hold for every {0} routine from now on." (routine-name routine))])))

(defn- stretch-page [{:keys [prefs]} id {:keys [r w]} {:keys [mistake] :as fig}]
  (let [always? (some #{id} (:always prefs))]
    (list
     [:div.page-head
      [:div.title (if r (ui/back-link (href {:r r :w w}) (str "← " (routine-name r)))
                      (ui/back-link "#/stretching" (t "← Stretching")))
       [:h1 (stretch-name id)]]]
     [:div {:id "stretch-figure"}
      (stage id mistake (select-keys fig [:paused? :yaw]))
      (figure/controls fig [:stretch-fig])
      [:p.sub (t "Red shows where you should feel it.")]]
     (notes id mistake (fn [m] [[:set-in-ui :stretch-fig :mistake m] [:scroll-to "stretch-figure"]]))
     [:button.btn-ghost {:type "button" :aria-pressed (str (boolean always?))
                         :on {:click [(tap "always" id {:on (not always?)})]}}
      (cond always?                 (t "Always included. Tap to stop")
            (stretching/moving? id) (t "Always include in my routines")
            :else                   (t "Always include in my evening routines"))])))

(defn- play-page
  "The guided mode. `planned`: the routine in the plan it was started for, if any."
  [{:keys [parts i ready? left paused? done? routine mistake workout] :as play} planned failed?]
  (if done?
    [:div.card.stretch-done {:replicant/key "done" :role "status"}
     [:h1 (t "Done")]
     ;; only what the server has confirmed
     [:p (if (and workout (= "done" (:status planned)))
           (t "{0} is ticked off in your plan." (routine-name routine))
           (routine-name routine))]
     (when (and workout failed? (not= "done" (:status planned)))
       [:button.btn-ghost {:type "button" :on {:click [[:api "PATCH" (workout-url workout) {:status "done"}]]}}
        (t "Mark done")])
     [:button.btn-ink {:type "button" :on {:click [[:stretch-play :close]]}} (t "Close")]]
    (let [{:keys [stretch side sides set sets]} (nth parts i)
          moving? (stretching/moving? stretch)]
      [:div.stretch-play {:replicant/key "play"}
       [:div.stretch-bar [:i {:style {:width (str (* 100 (stretching/progress play)) "%")}}]]
       [:div.stretch-top
        [:button.link {:type "button" :on {:click [[:stretch-play :close]]}} (str "✕ " (t "Stop"))]
        (sound/button)
        [:span.sub (t "{0} of {1}" (inc i) (count parts))]]
       [:h1 (stretch-name stretch)]
       [:div.sub {:aria-live "polite"}
        (str/join " · " (remove nil? [(when (= 2 sides) (if (zero? side) (t "First side") (t "Other side")))
                                      (when (> sets 1) (t "Round {0} of {1}" (inc set) sets))]))]
       [:div {:id "stretch-figure"}
        (stage stretch mistake {:paused? paused? :guide {:side side :hold? (not (or ready? moving?))}})]
       [:div.stretch-count {:class (when ready? "ready")} left]
       [:div.sub (cond paused? (t "Paused") ready? (t "Get into position")
                       moving? (t "Move slowly and breathe") :else (t "Hold and breathe"))]
       [:div.stretch-buttons
        [:button.btn-ghost {:type "button" :disabled (zero? i) :on {:click [[:stretch-play :step -1]]}} (t "Back")]
        [:button.btn-ink {:type "button" :on {:click [[:stretch-play :pause]]}} (if paused? (t "Resume") (t "Pause"))]
        [:button.btn-ghost {:type "button" :on {:click [[:stretch-play :step 1]]}} (t "Next")]]
       [:div.stretch-notes
        (notes stretch mistake (fn [m] [[:stretch-play :mistake m] [:scroll-to "stretch-figure"]]))]])))

(defn view [{:keys [data errors flash route] ui-state :ui}]
  (let [d (get data url)
        {:keys [r s w] :as params} (:params route)
        row     (when w (get data (workout-url w)))
        ;; a link can name any row of the plan: only this routine's own is ticked off
        planned (when (and r (= r (stretching/routine-of row))) row)]
    [:div.stretching
     (when flash [:div.error flash])
     (when-let [e (get errors url)] [:div.error (t "Could not load: {0}" e)])
     (when d
       (cond
         (:stretch-play ui-state)     (play-page (:stretch-play ui-state) planned (some? flash))
         (texts/stretches s)          (stretch-page d s params (:stretch-fig ui-state))
         (stretching/routines r)      (routine-page d r planned (and w (nil? row) (nil? (get errors (workout-url w))))
                                                    (:stretch-short? ui-state))
         :else                        (overview d)))]))
