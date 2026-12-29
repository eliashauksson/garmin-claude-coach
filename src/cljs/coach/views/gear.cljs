(ns coach.views.gear
  "The Gear page (More): bikes with their parts and jobs, and shoes, how worn each is and when to look at it again
  (coach.gear). Also the card on Today when something is due, and the choice of gear for one activity."
  (:require [clojure.string :as str]
            [coach.gear :as gear]
            [coach.i18n :refer [t]]
            [coach.ui :as ui]))

(def url "/api/gear")

;; What is open on the page lives in [:ui :gear]: {:dialog :part|:replace|:add-part|:add|:edit :id .. & the fields}

(defn- open [dialog id & [fields]] [:set-in-ui :gear (merge {:dialog dialog :id id} fields)])
(def ^:private close [:set-in-ui :gear nil])
(defn- put [k] [:set-in-ui :gear k :event/target-value])

(defn- number-of
  "A field's text as a number; nil when empty or no number."
  [s]
  (let [s (str/trim (str s))]
    (when-not (str/blank? s) (let [n (js/Number s)] (when-not (js/isNaN n) n)))))

;; ---------------------------------------------------------------------------
;; Words

(defn- unit-of [unit] (if (= "days" unit) (t "days") "km"))
(defn- amount [n unit] (str (ui/thousands n) " " (unit-of unit)))

(defn- item-label [{:keys [item name]}] (if item (t (:label (gear/item item))) name))

(defn- part-title
  "A part's name; a pair of shoes goes by its model."
  [{:keys [item model] :as part}]
  (if (= "shoes" item) model (item-label part)))

(defn- goes-here [kind]
  (if (= "bike" kind) (t "New rides count for this bike") (t "New runs and hikes count for these shoes")))

(defn- why
  "Why the range isn't the published one: what the athlete wore out before."
  [{:keys [learned published]} use-label]
  (when (seq learned)
    (str (when-let [[low high] published]
           (str (t "Usually {0} to {1} km." (ui/thousands low) (ui/thousands high)) " "))
         (t "Your range is based on gear you've already worn out ({0}): {1}." (t use-label)
            (str/join ", " (for [{:keys [km same?]} learned]
                             (str (ui/thousands km) " km" (when-not same? (str " (" (t "another model") ")")))))))))

;; ---------------------------------------------------------------------------
;; A part

(defn- meter
  "The bar to the range's end with a dotted line at its start, and a line saying how the part stands."
  [{:keys [low high used unit state due job item next last_check before]}]
  (if-not high
    [:div.sub
     (if job
       (if-let [{:keys [ended_on]} (first before)]
         (t "Last done {0}, {1} ago" (ui/date-short ended_on) (amount used unit))
         (t "Not done yet, {0} so far" (amount used unit)))
       (list [:b (t "Counting")] " · " (amount used unit) " · " (t "range set after the first wears out")))]
    (let [at (str (* 100 (/ low high)) "%")]
      (list
       [:div.gear-bar {:replicant/key "bar" :role "img"
                       :aria-label (t "{0} of {1}, first check at {2}" (amount used unit) (amount high unit)
                                      (amount low unit))}
        [:i {:style {:width (str (min 100 (* 100 (/ used high))) "%")}}]
        [:u {:style {:left at}}]]
       [:div.gear-axis {:replicant/key "axis" :aria-hidden "true"}
        [:span "0"] [:span.at {:style {:left at}} (ui/thousands low)] [:span.end (amount high unit)]]
       [:div.sub {:replicant/key "line"}
        [:b.gear-state (cond (= "past" state)                 (t "Past its range")
                             (and due job)                    (t "Due")
                             due                              (t "Check it")
                             (and last_check (= "check" state)) (t "Checked")
                             :else                            (t "OK"))]
        " · " (amount used unit)
        (cond (and due (:hint (gear/item item))) (str " · " (t (:hint (gear/item item))))
              due                                nil
              job        (str " · " (t "due at {0}" (amount next unit)))
              last_check (str " · " (t "next check at {0}" (amount next unit)))
              :else      (str " · " (t "first check at {0}" (amount next unit))))]))))

(defn- part-url [{:keys [id]} & [what]] (str "/api/gear-parts/" id (when what (str "/" what))))

(defn- answers
  "The buttons that answer a check, or note a job."
  [{:keys [id job high model] :as part} & [then]]
  (let [then (if then [then] [])]
    (list
     (when job
       [:button.btn-ghost {:replicant/key "done" :type "button"
                           :on {:click (into [[:api "POST" (part-url part "replace") {}]] then)}}
        (t "Done today")])
     (when high
       [:button.btn-ghost {:replicant/key "good" :type "button"
                           :on {:click (into [[:api "POST" (part-url part "check") {}]] then)}}
        (if job (t "Not needed yet") (t "Still good"))])
     (when-not job
       [:button.btn-ghost {:replicant/key "replaced" :type "button" :on {:click [(open :replace id {:model model})]}}
        (t "Replaced")]))))

(defn- part-row [{:keys [state due job high model item] :as part} g]
  [:div.gear-part {:replicant/key (:id part) :class state}
   [:div.gear-row
    [:div [:h3 (part-title part)]
     (when (and (not (str/blank? model)) (not= "shoes" item)) [:div.sub model])]
    [:button.link {:type "button" :aria-label (t "Details of {0}" (part-title part))
                   :on {:click [(open :part (:id part))]}}
     (t "Details")]]
   (meter part)
   (when-let [w (why part (gear/use-label (:kind g) (:use g)))] [:div.sub w])
   (when (or due (and job (not high))) [:div.gear-buttons (answers part)])])

;; ---------------------------------------------------------------------------
;; Dialogs

(defn- dialog [title & body]
  [:div.modal-backdrop {:replicant/key "gear-dialog" :on {:click [[:backdrop-close close]]}}
   (into [:div.modal.gear-dialog {:role "dialog" :aria-modal "true" :aria-label title}
          [:div.modal-head
           [:h2 {:tabindex -1 :replicant/on-mount (fn [{:replicant/keys [node]}] (.focus node))} title]
           [:button.modal-close {:type "button" :aria-label (t "Close") :on {:click [close]}} "×"]]]
         body)])

(defn- field [label attrs]
  [:label.gear-field {:replicant/key label} [:span label] [:input.note (merge {:type "text"} attrs)]])

(defn- number-field [label k ui-state]
  (field label {:type "number" :min 0 :inputmode "decimal" :value (or (get ui-state k) "") :on {:input [(put k)]}}))

(defn- choice [label value options action]
  [:label.gear-field {:replicant/key label} [:span label]
   [:select {:on {:change [action]}}
    (for [[v text] options]
      [:option {:replicant/key v :value v :selected (= v value)} text])]])

(defn- use-choice [kind value]
  (choice (t "Used for") value (for [[id label] (gear/uses kind)] [id (t label)]) (put :use)))

(defn- upcoming
  "The next checks if the part stays good each time, also now when one is due."
  [{:keys [low high next due used]}]
  (let [after #(gear/next-check [low high] %)]
    (take 5 (iterate after (if due (after used) next)))))

(defn- part-dialog [{:keys [low high unit used job own last_check before started_on item] :as part} g ui-state]
  (let [text   (fn [k v] (str (get ui-state k (or v ""))))
        lo     (number-of (text :low low))
        hi     (number-of (text :high high))
        unit   (:unit ui-state unit)
        empty  (and (str/blank? (text :low low)) (str/blank? (text :high high)))
        valid? (or empty (and lo hi (< 0 lo hi)))
        number (fn [label k v]
                 (field label {:type "number" :min 1 :value (text k v) :on {:input [(put k)]}}))]
    (dialog (part-title part)
            [:p (t "{0} on {1}." (amount used (:unit part)) (:name g))
             (when (and started_on (not job)) (str " " (t "In use since {0}." (ui/date-short started_on))))
             (when last_check (str " " (t "Last checked at {0}." (amount last_check (:unit part)))))]
            (when (and high (not job))
              [:p.sub (t "If it stays in good condition, the next checks are at {0} {1}."
                         (str/join ", " (map ui/thousands (upcoming part))) (unit-of (:unit part)))])
            (when-let [w (why part (gear/use-label (:kind g) (:use g)))] [:p.sub w])
            (when (seq before)
              [:div [:h3 (if job (t "Done on") (t "Before this one"))]
               [:ul.gear-list
                (for [[i {:keys [model used worn ended_on]}] (map-indexed vector (take 12 before))]
                  [:li {:replicant/key i}
                   (if job
                     (ui/date-short ended_on)
                     (str (if (str/blank? model) (item-label part) model) ": " (amount used (:unit part)) ", "
                          (if worn (t "worn out") (t "not worn out, so not counted"))))])]])
            [:div.gear-two
             (number (if (= "days" unit) (t "First check (days)") (t "First check (km)")) :low low)
             (number (if (= "days" unit) (t "Range end (days)") (t "Range end (km)")) :high high)]
            (when job
              (choice (t "Counted in") unit [["km" "km"] ["days" (t "days")]] (put :unit)))
            [:p.sub (cond (not valid?) (t "The range must end after the first check.")
                          own          (t "You set this range yourself. Clear both fields to use the app's range again.")
                          high         (t "You can set your own range.")
                          :else        (t "Fill in both fields to get a reminder."))]
            [:div.gear-buttons
             [:button.btn-ink {:type "button" :disabled (not valid?)
                               :on {:click [[:api "PUT" (part-url part)
                                             ;; untouched fields leave the app's own range as it is
                                             (merge {:unit unit}
                                                    (when (or own (not= [lo hi] [low high])) {:low lo :high hi}))]
                                            close]}}
              (t "Save")]
             (answers part close)
             (when-not (= "shoes" item)
               [:button.btn-ghost {:type "button" :on {:click [[:api "DELETE" (part-url part) nil] close]}}
                (t "Remove")])])))

(defn- replace-dialog [{:keys [used unit item] :as part} g models {:keys [model]}]
  (let [answer (fn [worn] [[:api "POST" (part-url part "replace") {:worn worn :model model}] close])]
    (dialog (t "{0} replaced" (if (= "shoes" item) (:name g) (item-label part)))
            [:p (t "You got {0} out of the old gear. Was it worn out?" (amount used unit))]
            [:p.sub (t "Only worn-out gear affects the next range. A lost shoe or a cut tyre doesn't count.")]
            (field (t "New make or model?")
                   {:value (or model "") :maxlength 80 :list "gear-models" :on {:input [(put :model)]}})
            [:datalist#gear-models (for [m models] [:option {:replicant/key m :value m}])]
            [:div.gear-buttons
             [:button.btn-ink {:type "button" :on {:click (answer true)}} (t "Yes, worn out")]
             [:button.btn-ghost {:type "button" :on {:click (answer false)}} (t "No, another reason")]])))

(defn- add-part-dialog [g models {:keys [item name model km since job]}]
  (let [has    (into #{} (map :item) (:parts g))
        entry  (gear/item item)
        own?   (= "own" item)
        days?  (= "days" (:unit entry))
        pick   (fn [id label]
                 [:button.pill {:replicant/key id :type "button" :class (when (= id item) "on")
                                :aria-pressed (= id item) :on {:click [[:set-in-ui :gear :item id]]}} label])
        group  (fn [jobs?]
                 [:div.pills (for [{:keys [id label job? shoes?]} gear/items
                                   :when (and (not shoes?) (= jobs? (boolean job?)) (not (has id)))]
                               (pick id (t label)))])
        ready? (or entry (and own? (not (str/blank? name))))]
    (dialog (t "Add to {0}" (:name g))
            [:p.sub (t "Add only what you want to track.")]
            [:h3 (t "Parts")] (group false)
            [:h3 (t "Jobs")] (group true)
            [:div.pills (pick "own" (t "Something else"))]
            (when item
              [:div.gear-fields {:replicant/key "fields"}
               (when own?
                 (list (field (t "Name") {:value (or name "") :maxlength 80
                                          :placeholder (t "e.g. bottom bracket, wash the bike")
                                          :on {:input [(put :name)]}})
                       (choice (t "Type") (or job "part") [["part" (t "a part that wears out")]
                                                                 ["job" (t "a recurring job")]]
                               (put :job))))
               (when-not (or (:job? entry) (and own? (= "job" job)))
                 (list (field (t "Make or model (optional)")
                              {:value (or model "") :maxlength 80 :list "gear-models" :on {:input [(put :model)]}})
                       [:datalist#gear-models {:replicant/key "models"}
                        (for [m models] [:option {:replicant/key m :value m}])]))
               (if days?
                 (field (t "Last done on") {:type "date" :max (ui/iso-today) :value (or since (ui/iso-today))
                                            :on {:input [(put :since)]}})
                 (number-field (if (or (:job? entry) (and own? (= "job" job)))
                                 (t "km since last done")
                                 (t "km of use so far"))
                               :km {:km km}))])
            [:div.gear-buttons
             [:button.btn-ink {:type "button" :disabled (not ready?)
                               :on {:click [[:api "POST" (str url "/" (:id g) "/parts")
                                             (cond-> {:model model :km (max 0 (or (number-of km) 0))}
                                               own?       (assoc :name name :job (= "job" job))
                                               entry      (assoc :item item)
                                               days?      (assoc :since (if (str/blank? since) (ui/iso-today) since)))]
                                            close]}}
              (t "Add")]])))

(defn- add-dialog [all models {:keys [kind use name model km from default]}]
  (let [kind     (or kind "bike")
        use      (if (gear/use-label kind use) use (ffirst (gear/uses kind)))
        default? (if (nil? default) (not-any? #(and (= kind (:kind %)) (:default %)) all) (= "yes" default))]
    (dialog (t "Add a bike or shoes")
            [:div.gear-two
             (choice (t "Gear type") kind [["bike" (t "Bike")] ["shoes" (t "Shoes")]] (put :kind))
             (use-choice kind use)]
            (field (t "Name") {:value (or name "") :maxlength 80 :on {:input [(put :name)]}
                               :placeholder (if (= "bike" kind) (t "e.g. winter bike") (t "e.g. trail shoes"))})
            (when (= "shoes" kind)
              (list (field (t "Make or model (optional)")
                           {:value (or model "") :maxlength 80 :list "gear-models" :on {:input [(put :model)]}})
                    [:datalist#gear-models {:replicant/key "models"}
                     (for [m models] [:option {:replicant/key m :value m}])]))
            [:div.gear-two
             (number-field (t "km so far") :km {:km km})
             (field (t "Count recorded activities from") {:type "date" :max (ui/iso-today)
                                                          :value (or from (ui/iso-today))
                                                          :on {:input [(put :from)]}})]
            [:p.sub (t "Activities from that day onwards count if they have no gear assigned yet. Enter the kilometres from before that day.")]
            [:label.gear-check
             [:input {:type "checkbox" :checked default? :on {:change [[:set-in-ui :gear :default (if default? "no" "yes")]]}}]
             (goes-here kind)]
            [:div.gear-buttons
             [:button.btn-ink {:type "button" :disabled (str/blank? name)
                               :on {:click [[:api "POST" url {:kind kind :use use :name name :default default?
                                                              :model (when (= "shoes" kind) model)
                                                              :km (max 0 (or (number-of km) 0))
                                                              :from (if (str/blank? from) (ui/iso-today) from)}]
                                            close]}}
              (t "Add")]])))

(defn- edit-dialog [{:keys [id kind retired] :as g} ui-state]
  (let [{:keys [name use sure]} (merge (select-keys g [:name :use]) ui-state)
        gear-url (str url "/" id)]
    (dialog (t "Edit {0}" (:name g))
            (field (t "Name") {:value (or name "") :maxlength 80 :on {:input [(put :name)]}})
            (use-choice kind use)
            [:p.sub (t "Retired gear keeps its kilometres. The app still uses them to estimate wear, but no new activities count.")]
            [:div.gear-buttons
             [:button.btn-ink {:type "button" :disabled (str/blank? name)
                               :on {:click [[:api "PUT" gear-url {:name name :use use}] close]}}
              (t "Save")]
             [:button.btn-ghost {:type "button" :on {:click [[:api "PUT" gear-url {:retired (not retired)}] close]}}
              (if retired (t "Bring back") (t "Retire"))]
             (if sure
               [:button.btn-ghost.danger {:replicant/key "sure" :type "button"
                                          :on {:click [[:api "DELETE" gear-url nil] close]}}
                (t "Yes, delete it and its history")]
               [:button.btn-ghost {:replicant/key "delete" :type "button" :on {:click [[:set-in-ui :gear :sure true]]}}
                (t "Delete")])])))

(defn- open-dialog [{all :gear :keys [models]} {:keys [dialog id] :as ui-state}]
  (let [part (some (fn [g] (some #(when (= id (:id %)) [% g]) (:parts g))) all)
        g    (some #(when (= id (:id %)) %) all)]
    (case dialog
      :part     (when-let [[p g] part] (part-dialog p g ui-state))
      :replace  (when-let [[p g] part] (replace-dialog p g models ui-state))
      :add-part (when g (add-part-dialog g models ui-state))
      :edit     (when g (edit-dialog g ui-state))
      :add      (add-dialog all models ui-state)
      nil)))

;; ---------------------------------------------------------------------------
;; The page

(defn- gear-card [{:keys [id kind use km hours default parts] :as g}]
  (let [bike? (= "bike" kind)
        pair  (first parts)]
    [:section.card.gear-card {:replicant/key id}
     [:div.gear-row
      [:h2 (:name g)]
      [:span.chip {:class (if bike? "bike" "run")} (if default (goes-here kind) (t (gear/use-label kind use)))]]
     [:div.big (ui/thousands (if bike? km (:used pair)))
      [:small (str "km" (cond bike? (when (>= hours 1) (str " · " (ui/thousands hours) " h"))
                              (seq (:before pair)) (str " · " (t "pair no. {0}" (inc (count (:before pair)))))))]]
     (for [p parts] (part-row p g))
     (when (empty? parts) [:p.sub (t "Nothing added yet. Add only what you want to track.")])
     [:div.gear-buttons
      (when bike?
        [:button.btn-ghost {:type "button" :on {:click [(open :add-part id)]}} (t "Add part or job")])
      (when-not default
        [:button.btn-ghost {:type "button" :on {:click [[:api "PUT" (str url "/" id) {:default true}]]}}
         (if bike? (t "Use for new rides") (t "Use for new runs and hikes"))])
      [:button.btn-ghost {:type "button" :on {:click [(open :edit id)]}} (t "Edit")]]]))

(defn view [{:keys [data errors] ui-state :ui}]
  (let [d       (get data url)
        in-use  (remove :retired (:gear d))
        retired (filter :retired (:gear d))
        add     [:button.btn-ink {:type "button" :on {:click [(open :add nil)]}} (t "Add a bike or shoes")]]
    [:div {:style {:display "contents"}}
     (ui/back-link)
     [:div.page-head [:div.title [:h1 (t "Gear") " " (ui/info "gear-wear")]] (when (seq in-use) add)]
     (when-let [e (get errors url)] [:div.error (t "Could not load: {0}" e)])
     (when d
       (list
        (when (empty? in-use)
          (ui/card {}
                   [:p (t "Add your bikes and shoes. The app counts new rides, runs and hikes towards them and tells you when to check a chain or a pair of shoes.")]
                   [:div.gear-buttons add]))
        (when (seq in-use) [:div.gear-cards {:replicant/key "cards"} (map gear-card in-use)])
        (when (seq retired)
          [:div.sub.gear-retired {:replicant/key "retired"} (t "Retired:")
           (for [{:keys [id km] :as g} retired]
             [:button.link {:replicant/key id :type "button" :on {:click [(open :edit id)]}}
              (str (:name g) " (" (ui/thousands km) " km)")])])
        (open-dialog d (:gear ui-state))))]))

;; ---------------------------------------------------------------------------
;; On Today and with an activity

(defn today-card
  "What should be looked at now; nil when nothing is due."
  [d ui-state]
  (when-let [due (seq (for [g (:gear d) p (:parts g) :when (:due p)] [p g]))]
    [:section.card.gear-card {:replicant/key "gear"}
     (ui/label-row {:icon :wrench :accent "--amber" :tint "--tint-amber" :soft? true :label (t "Gear to look at")
                    :right [:a.link {:href "#/gear"} (t "Gear")]})
     (for [[p g] due]
       [:div.gear-part {:replicant/key (:id p) :class (:state p)}
        [:h3 (if (= "shoes" (:item p)) (:name g) (item-label p))]
        [:div.sub (if (= "shoes" (:item p)) (:model p) (:name g))]
        (meter p)
        [:div.gear-buttons (answers p)]])
     (when (= :replace (get-in ui-state [:gear :dialog])) (open-dialog d (:gear ui-state)))]))

(defn chooser
  "Which bike or shoes activity `a` was done with, to tap another; nil when there are none for its sport."
  [d {:keys [id sport gear_id]}]
  (let [kind (gear/kind sport)
        all  (filter #(and (= kind (:kind %)) (or (not (:retired %)) (= gear_id (:id %)))) (:gear d))]
    (when (seq all)
      [:div.fb-row {:replicant/key "gear"}
       [:span.fb-lab (if (= "bike" kind) (t "Which bike?") (t "Which shoes?"))]
       [:div.pills
        (for [[gid label] (conj (mapv (juxt :id :name) all) [nil (t "None of these")])]
          [:button.pill {:replicant/key (or gid "none") :type "button" :class (when (= gid gear_id) "on")
                         :aria-pressed (= gid gear_id)
                         :on {:click [[:api "PUT" (str "/api/activities/" id "/gear") {:gear_id gid}]]}}
           label])]])))
