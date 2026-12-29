(ns coach.views.stretching
  "The Stretching page (More, and from the plan): the routines with why they were chosen, a routine with its stretches
  (?r=), one stretch with its moving figure and notes (?s=), and the guided mode. Also a planned or suggested routine's
  row on the Plan page and its line on Today, a day and the calendar."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t]]
            [coach.stretch-texts :as texts]
            [coach.stretching :as stretching]
            [coach.ui :as ui]
            [coach.vendor :as vendor]
            [coach.views.wiki :as wiki]))

(def url "/api/stretching")

(defn- workout-url [id] (str "/api/plan/workouts/" id))

(defn urls [{{:keys [w]} :params}] (cond-> [url] w (conj (workout-url w))))

(defn- href [params]
  (let [qs (for [[k v] params :when v] (str (name k) "=" v))]
    (str "#/stretching" (when (seq qs) (str "?" (str/join "&" qs))))))

(defn- top [params] {:href (href params) :on {:click [[:scroll-top]]}})

;; ---------------------------------------------------------------------------
;; The figure (resources/public/figures)

(defn- figures "A promise of the figure's module, with the stretches loaded into it." []
  (.then (vendor/module "/figures/stretches.js") #(vendor/module "/figures/figure.js")))

(defn- keep-side!
  "In the guided mode the figure stays on the side being stretched, and in the held position as long as it's held."
  [^js f ^js moves {:keys [id side hold?]}]
  (let [^js move (aget moves id)
        [b0 b1 b2 b3] (.-beat move)
        round (+ b0 b1 b2 b3)
        base  (* side round)
        at    (mod (.-t f) round)]
    (cond
      (and hold? (or (< at b0) (> at (+ b0 b1 -0.3)))) (set! (.-t f) (+ base b0 0.05))
      (not= side (mod (js/Math.floor (/ (.-t f) round)) 2)) (set! (.-t f) (+ base at)))))

(defn- figure
  "A stretch's canvas. :mistake shows that mistake; :still is a small picture for a list; :guide {:side :hold?} is the
  guided mode's."
  [{:keys [id mistake still guide label]}]
  (let [want {:id id :mistake mistake}]
    [:canvas (merge {:class (if still "fig-thumb" "fig-stage")
                     :replicant/key (if still (str "fig" id) "fig")
                     :replicant/on-render
                     (fn [{:replicant/keys [node life-cycle]}]
                       (let [^js node node
                             ^js box  (or (.-coachFig node) (set! (.-coachFig node) #js {}))]
                         (set! (.-guide box) (when guide (assoc guide :id id)))
                         (case life-cycle
                           :replicant.life-cycle/unmount
                           (do (set! (.-gone box) true)
                               (js/clearInterval (.-timer box))
                               (some-> ^js (.-f box) .stop))

                           :replicant.life-cycle/mount
                           (do (set! (.-want box) want)
                               (-> (figures)
                                   (.then (fn [^js m]
                                            (when-not (.-gone box)
                                              (let [Fig (.-Figure m)
                                                    now (.-want box)
                                                    f   (new Fig node (:id now) (boolean still))]
                                                (when (:mistake now) (.set f (:id now) (:mistake now)))
                                                (set! (.-f box) f)
                                                (when guide
                                                  (set! (.-timer box)
                                                        (js/setInterval #(some->> (.-guide box)
                                                                                  (keep-side! f (.-MOVES m)))
                                                                        60)))))))
                                   (.catch (fn [_] nil)))) ; without the figure the notes still help

                           (when (not= want (.-want box))
                             (set! (.-want box) want)
                             (some-> ^js (.-f box) (.set id mistake))))))}
                    (if label {:role "img" :aria-label label} {:aria-hidden "true"}))]))

;; ---------------------------------------------------------------------------
;; Words

(defn- stretch-name [id] (t (:name (texts/stretches id))))
(defn- routine-name [id] (t (texts/routines id)))

(defn- dose
  "How long or how often: \"2 × 35 s each side\"."
  [{:keys [stretch hold sets]}]
  (let [{:keys [sides reps]} (stretching/stretches stretch)
        n (if reps (t "{0} times" reps) (str hold " s"))]
    (str (when (> sets 1) (str sets " × ")) n (when (= 2 sides) (str " " (t "each side"))))))

(defn- minutes-of [routine prefs] (stretching/minutes (stretching/steps routine prefs)))

(defn- evidence [rows]
  [:ul.stretch-evidence
   (for [{:keys [text grade url]} rows]
     [:li {:replicant/key text} (t text) " " (wiki/grade-pill grade)
      (when url (list " " [:a {:href url :target "_blank" :rel "noopener"} (t "Source")]))])])

(defn- notes
  "How a stretch is done. `on-mistake` gives the click's action for a mistake the figure can show, or nil to stop."
  [id shown on-mistake]
  (let [{:keys [how feel mistakes easier]} (texts/stretches id)]
    (list
     [:h2.section-title {:replicant/key "h1"} (t "How to do it")]
     [:ol.stretch-how {:replicant/key "how"} (for [s how] [:li {:replicant/key s} (t s)])]
     [:div.stretch-feel {:replicant/key "feel"} [:b (t "What you should feel")] [:div (t feel)]]
     [:h2.section-title {:replicant/key "h2"} (t "Common mistakes")]
     [:div.stretch-mistakes {:replicant/key "mistakes"}
      (for [{:keys [what fix] mid :id} mistakes
            :let [body (list [:b (t what)] [:span (t fix)])]]
        (if mid
          [:button {:replicant/key what :type "button" :aria-pressed (str (= mid shown))
                    :on {:click [(on-mistake (when (not= mid shown) mid)) [:scroll-to "stretch-figure"]]}}
           body [:span.link (if (= mid shown) (t "Show it done right") (t "Show it on the figure"))]]
          [:div {:replicant/key what} body]))]
     [:h2.section-title {:replicant/key "h3"} (t "Easier")]
     [:p {:replicant/key "easier"} (t easier)]
     [:p.sub {:replicant/key "stop"}
      (t "A stretch pulls, it never hurts. Stop if you feel sharp pain, numbness or tingling, and leave out a spot that is injured.")])))

;; ---------------------------------------------------------------------------
;; The routine in the plan

(defn- when-text [w] (t (texts/times (if (= "AM" (:slot w)) :morning :evening))))

(defn- page-of [w] (href {:r (stretching/routine-of w) :w (:id w)}))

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

(defn- item-row [{:keys [idx date reason decision] :as item} {:keys [proposal prefs ui-state monday date-text]}]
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
           (for [d (week-dates monday)]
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

(defn proposal-part
  "The routines a week's proposal suggests, under its sessions. `opts`: :proposal its id, :prefs, :ui-state, :monday
  and :date-text."
  [items opts]
  (when-let [items (seq (filter stretching/routine-of items))]
    [:div.stretch-proposal {:replicant/key "stretching"}
     [:h3 (t "Stretching")]
     [:div.sub (t "Short routines that fit your sport and the day's training. They add no training load, a rest day stays a rest day, and a routine you leave out isn't marked as missed.")]
     [:div.plan-list (for [i items] (item-row i opts))]]))

;; ---------------------------------------------------------------------------
;; Pages

(defn- thumb-row [id sub link & [button]]
  [:div.stretch-item {:replicant/key id}
   [:a (top link)
    (figure {:id id :still true})
    [:span [:b (stretch-name id)] [:span.sub sub]]]
   button])

(defn- save [prefs] [:api "PUT" url prefs])

(defn- overview [{:keys [sport prefs]}]
  (let [{:keys [why] rows :evidence} (texts/sports (keyword sport))
        offered (stretching/offered (keyword sport))]
    (list
     [:div.page-head [:div.title (ui/back-link) [:h1 (t "Stretching")]]]
     (ui/card {}
              [:p (t "The coach suggests about four short routines a week with your plan. You can also start one at any time.")]
              [:div.stretch-routines
               (for [id (distinct (concat offered (keys stretching/routines)))]
                 [:a.stretch-routine (assoc (top {:r id}) :replicant/key id)
                  (figure {:id (:stretch (first (stretching/steps id prefs))) :still true})
                  [:span [:b (routine-name id)]
                   [:span.sub (t (texts/times (:when (stretching/routines id)))) " · " (minutes-of id prefs) " min"]
                   (when (some #{id} offered) [:span.sub (t "Fits your sport")])]])])
     (ui/card {}
              [:h2.section-title (t "Where do you feel stiff?")]
              [:div.stretch-chips
               (for [[k label] texts/stiff-areas]
                 [:button.pill {:replicant/key k :type "button" :aria-pressed (str (boolean (some #{k} (:stiff prefs))))
                                :on {:click [(save (stretching/toggle prefs :stiff k))]}}
                  (t label)])]
              [:div.sub (t "These areas get more time in every evening routine. People who are stiff gain the most from stretching.")])
     (ui/card {} [:h2.section-title (t "Why these stretches")] [:p (t why)] (evidence rows))
     (ui/card {} [:h2.section-title (t "What stretching does, and what it doesn't")] (evidence texts/general)
              [:p.sub (t "A physiotherapist has not checked these stretches and notes.")])
     (ui/card {}
              [:h2.section-title (t "All stretches")]
              [:div (for [id (keys texts/stretches)]
                      (thumb-row id (t (:works (texts/stretches id))) {:s id}))]))))

(defn- routine-page [{:keys [prefs]} routine {:keys [id status] :as planned}]
  (let [steps (stretching/steps routine prefs)
        in    (set (map :stretch steps))
        here  {:r routine :w id}
        props (distinct (mapcat #(:props (stretching/stretches %)) in))]
    (list
     [:div.page-head
      [:div.title (if id (ui/back-link "#/plan" (t "← Plan")) (ui/back-link "#/stretching" (t "← Stretching")))
       [:h1 (routine-name routine)]
       [:div.sub (str/join " · " (remove nil? [(when planned (ui/date-short (:date planned)))
                                               (t (texts/times (:when (stretching/routines routine))))
                                               (str (stretching/minutes steps) " min")
                                               (when (= "done" status) (t "done"))]))]]]
     (when-not (str/blank? (:reason planned)) [:p.stretch-reason (:reason planned)])
     [:button.btn-ink.stretch-start
      {:type "button" :disabled (empty? steps)
       :on {:click [[:stretch-play :start steps routine (when (= "planned" status) id)]]}}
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
                                                       :on {:click [(save (stretching/take-out prefs routine
                                                                                               stretch))]}}
                                    "✕"]))]
                [:p (t "No stretches left. Add one below.")]))
     (ui/card {}
              [:h2.section-title (t "Add a stretch")]
              [:div (for [s (remove in (keys texts/stretches))]
                      (thumb-row s (t (:works (texts/stretches s))) (assoc here :s s)
                                 [:button.stretch-x {:type "button" :aria-label (t "Add {0}" (stretch-name s))
                                                     :on {:click [(save (stretching/put-in prefs routine s))]}}
                                  "+"]))])
     [:div.sub (t "Your changes hold for every {0} routine from now on." (routine-name routine))])))

(defn- stretch-page [{:keys [prefs]} id {:keys [r w]} mistake]
  (let [always? (some #{id} (:always prefs))]
    (list
     [:div.page-head
      [:div.title (if r (ui/back-link (href {:r r :w w}) (str "← " (routine-name r)))
                      (ui/back-link "#/stretching" (t "← Stretching")))
       [:h1 (stretch-name id)]]]
     (ui/card {}
              [:div {:id "stretch-figure"}
               (figure {:id id :mistake (when (= id (:id mistake)) (:mistake mistake))
                        :label (t "Moving figure: {0}" (stretch-name id))})]
              [:div.sub.stretch-hint (t "Drag to turn the figure. Red shows where you should feel it.")])
     (ui/card {:class "stretch-notes"}
              (notes id (when (= id (:id mistake)) (:mistake mistake))
                     (fn [m] [:set-ui :stretch-mistake {:id id :mistake m}])))
     [:button.btn-ghost {:type "button" :aria-pressed (str (boolean always?))
                         :on {:click [(save (stretching/toggle prefs :always id))]}}
      (cond always?                 (t "Always included. Tap to stop")
            (stretching/moving? id) (t "Always include in my routines")
            :else                   (t "Always include in my evening routines"))])))

(defn- play-page [{:keys [parts i ready? left paused? done? routine mistake] :as play}]
  (if done?
    [:div.card.stretch-done {:replicant/key "done" :role "status"}
     [:h1 (t "Done")]
     [:p (if (:workout play) (t "{0} is ticked off in your plan." (routine-name routine)) (routine-name routine))]
     [:button.btn-ink {:type "button" :on {:click [[:stretch-play :close]]}} (t "Close")]]
    (let [{:keys [stretch side sides set sets]} (nth parts i)
          moving? (stretching/moving? stretch)]
      [:div.stretch-play {:replicant/key "play"}
       [:div.stretch-bar [:i {:style {:width (str (* 100 (stretching/progress play)) "%")}}]]
       [:div.stretch-top
        [:button.link {:type "button" :on {:click [[:stretch-play :close]]}} (str "✕ " (t "Stop"))]
        [:span.sub (t "{0} of {1}" (inc i) (count parts))]]
       [:h1 (stretch-name stretch)]
       [:div.sub {:aria-live "polite"}
        (str/join " · " (remove nil? [(when (= 2 sides) (if (zero? side) (t "First side") (t "Other side")))
                                      (when (> sets 1) (t "Round {0} of {1}" (inc set) sets))]))]
       [:div {:id "stretch-figure"}
        (figure {:id stretch :mistake mistake :guide {:side side :hold? (not (or ready? moving? mistake))}
                 :label (t "Moving figure: {0}" (stretch-name stretch))})]
       [:div.stretch-count {:class (when ready? "ready")} left]
       [:div.sub (cond paused? (t "Paused") ready? (t "Get into position")
                       moving? (t "Move slowly and breathe") :else (t "Hold and breathe"))]
       [:div.stretch-buttons
        [:button.btn-ghost {:type "button" :disabled (zero? i) :on {:click [[:stretch-play :step -1]]}} (t "Back")]
        [:button.btn-ink {:type "button" :on {:click [[:stretch-play :pause]]}} (if paused? (t "Go on") (t "Pause"))]
        [:button.btn-ghost {:type "button" :on {:click [[:stretch-play :step 1]]}} (t "Next")]]
       (ui/card {:class "stretch-notes"} (notes stretch mistake (fn [m] [:stretch-play :mistake m])))])))

(defn view [{:keys [data errors flash route] ui-state :ui}]
  (let [d (get data url)
        {:keys [r s w] :as params} (:params route)
        planned (when w (get data (workout-url w)))]
    [:div.stretching
     (when flash [:div.error flash])
     (when-let [e (get errors url)] [:div.error (t "Could not load: {0}" e)])
     (when d
       (cond
         (:stretch-play ui-state)     (play-page (:stretch-play ui-state))
         (texts/stretches s)          (stretch-page d s params (:stretch-mistake ui-state))
         (stretching/routines r)      (routine-page d r planned)
         :else                        (overview d)))]))
