(ns coach.views.fuel
  "Fuel and drink for long sessions and the goal race (coach.fuel, worked out on the server): the plan as a card on the
  session's page and the Eating page, what the athlete is used to, their sweat tests, and what they ate, asked with
  \"How did it go?\"."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t]]
            [coach.ui :as ui]))

(defn url [workout-id] (str "/api/fuel?session=" workout-id))
(defn- put [body] [[:api "PUT" "/api/fuel" body]])

(defn- line [{:keys [text args]}] (apply t text args))
(defn- food-name [{:keys [name label]}] (or name (t label)))
(defn- lines [items] [:ul.eat-lines (for [[i l] (map-indexed vector items)] [:li {:replicant/key i} (line l)])])
(defn- range-of [[low high] unit] (if (= low high) (str low " " unit) (str low "–" high " " unit)))
(defn- amount [n]
  (let [whole (js/Math.floor n)]
    (cond (= n whole) (str whole) (zero? whole) "½" :else (str whole "½"))))

(defn- talk-button [label]
  [:button.pill {:on {:click [[:fuel-talk]]}} label])

(defn- weather-choice [{:keys [key weather weathers]}]
  [:div.fuel-weather
   [:span.sub (t "How warm will it be?")]
   [:div.choice
    (for [{:keys [id label]} weathers]
      [:button {:replicant/key id :class (when (= id weather) "on") :aria-pressed (= id weather)
                :on {:click (put {:weather {:key key :weather id}})}}
       (t label)])]])

(defn- packing [{:keys [pack]}]
  (let [{:keys [bottles items every]} pack
        mixed (some #(when (:drink %) (:n %)) items)
        plain (- bottles (or mixed 0))]
    [:div
     [:div.lab.fuel-lab (t "What to take along")]
     [:ul.eat-foods.fuel-pack
      (for [{:keys [id n g drink about] :as item} items]
        [:li {:replicant/key id}
         [:span [:b (amount n) (if drink " × ½ l " " × ")] (food-name item)]
         (when g [:span.sub (if about (t "about {0} g" (js/Math.round g)) (str (js/Math.round g) " g"))])])
      (when (pos? plain) [:li {:replicant/key "water"} [:span [:b (amount plain) " × ½ l "] (t "Water")]])]
     (when every [:p.sub (t "That is something to eat about every {0} minutes. Start in the first half hour." every)])
     (when (> bottles 3) [:p.sub (t "Nobody carries {0} bottles: plan where to fill up." bottles)])]))

(defn- figures [{:keys [parts ml sodium tested]}]
  [:div.eat-figures
   (for [{:keys [name g]} parts :when g]
     [:div {:replicant/key (str "g" name)}
      [:div.stat-value (t "{0} g an hour" g)]
      [:div.sub (if name (str (t "carbohydrate") " · " (t name)) (t "carbohydrate"))]])
   [:div {:replicant/key "ml"} [:div.stat-value (t "{0} an hour" (range-of ml "ml"))]
    [:div.sub (if tested (t "to drink, from your sweat test") (t "to drink, as a start: your thirst decides"))]]
   (when sodium
     [:div {:replicant/key "na"} [:div.stat-value (t "{0} an hour" (range-of sodium "mg"))]
      [:div.sub (t "sodium, about 0.8 to 1.5 g of salt")]])])

(defn- section [k title & body]
  (into [:div.fuel-part {:replicant/key k} [:h3 title]] body))

(defn- names [items] (str/join ", " (map food-name items)))

(defn- during [{:keys [parts next low short amounts dropped extras] :as plan}]
  (section "during" (t "During")
           (figures plan)
           (for [{:keys [name min pack] :as part} parts]
             [:div {:replicant/key (str "p" name)}
              (when name [:h4 (t name) [:span.sub (str " " (t "about {0}" (ui/hm (* 60 min))))]])
              (cond pack (packing part)
                    name [:p.sub (t "Nothing to eat or drink here.")])])
           (when (seq extras) [:p.sub (t "You also take: {0}." (names extras))])
           (when short [:p.sub (t "You sweat more than you can drink on the way. Drink the rest afterwards.")])
           (when (and next amounts)
             [:p.sub (if low
                       (t "More would help at this length, but only with practice. Try {0} g an hour next, once this goes down well." next)
                       (t "Once this goes down well, try {0} g an hour." next))])
           (when (seq dropped)
             [:div.fuel-dropped
              [:span.sub (t "Left out, because your stomach was bad after it last time:")]
              (for [{:keys [id] :as item} dropped]
                [:button.pill {:replicant/key id :on {:click (put {:restore id})}}
                 (t "{0}: use it again" (food-name item))])])))

(defn- warning []
  [:p.notice {:replicant/key "warn"}
   [:b (t "Don't drink more than you sweat.")] " "
   (t "If you weigh more after than before, it was too much. A bloated stomach, headache, nausea or confusion can mean too little salt in the blood: stop drinking and get medical help at once.")])

(defn- body
  "The whole plan. `talk?`: with the way to tell the coach what they like, which the Eating page has once below."
  [{:keys [only before after loading race cold keto own knows untried key] :as plan} talk?]
  (if only
    [:p (line only)]
    (list
     (when key (weather-choice plan))
     (when keto [:p.notice {:replicant/key "keto"} (line keto)])
     (when (seq loading) (section "load" (t "The two days before") (lines loading)))
     (section "before" (t "Before") (lines before))
     (during plan)
     (when (and race (seq untried))
       [:p.notice {:replicant/key "untried"}
        (t "Not tried yet, as far as the coach knows: {0}. Take it on a long session before the race, and tell the coach how it went." (names untried))])
     (section "after" (t "Afterwards") (lines after))
     (when cold [:p.sub {:replicant/key "cold"} (line cold)])
     (warning)
     (when talk?
       [:div.fuel-own {:replicant/key "own"}
        [:p.sub (cond own   (t "Packed with what you like.")
                      knows (t "What you like doesn't cover this kind of session yet, so these are suggestions.")
                      :else (t "These are suggestions. What do you like to eat and drink before, during and after? Tell the coach, and your plans use that."))]
        (talk-button (if knows (t "Change what you like") (t "Tell the coach what you like")))]))))

(defn- short-body "What to take along, with a link to the rest on the session's page." [{:keys [only id keto] :as plan}]
  (if only
    [:p (line only)]
    (list
     (when keto [:p.notice {:replicant/key "keto"} (line keto)])
     (during plan)
     (warning)
     [:p {:replicant/key "more"}
      [:a.link {:href (str "#/workouts/" id)} (t "Before, afterwards and the weather")]])))

(defn card
  "The plan of a session or the race. `heading`: what stands above it on the Eating page, where a session's is short."
  [{:keys [title date min race no-time] :as plan} heading]
  (when plan
    [:section.card.fuel-card {:replicant/key (str "fuel" heading)}
     (ui/label-row {:icon :fork :accent "--blue" :tint "--tint-blue" :soft? true
                    :label (or heading (t "Fuel and drink"))})
     (when heading
       [:h2 title
        [:span.sub " " (str/join " · " (remove nil? [(ui/date-long date) (when min (ui/hm (* 60 min)))]))]])
     (if no-time
       [:p (t "The coach needs your goal time to plan what to eat and drink.") " "
        [:a.link {:href "#/athlete"} (t "Tell it under Athlete")]]
       (if (and heading (not race)) (short-body plan) (body plan (nil? heading))))
     (when (and race (not no-time) (not (:only plan)))
       [:p.sub (t "Check beforehand what the race hands out, and train with that or carry your own.")])]))

;; ---------------------------------------------------------------------------
;; What the athlete is used to, and sweat tests

(def ^:private usual-choices [30 45 60 75 90])

(defn- folded [k title now open? & body]
  (into [:details.fuel-part {:replicant/key k :open open?} [:summary [:b title] " " [:span.sub now]]] body))

(defn- usual-choice [{:keys [usual used]}]
  (folded "usual" (t "What your stomach is used to") (if used (t "{0} g an hour" used) (t "not told yet")) false
           [:p.sub (t "How much carbohydrate do you eat in an hour of long training now? A gel has about 25 g, half a litre of sports drink about 30 g.")]
           [:div.choice
            (for [g (cons nil usual-choices)]
              [:button {:replicant/key (str g) :class (when (= g usual) "on") :aria-pressed (= g usual)
                        :on {:click (put {:usual g})}}
               (if g (str g " g") (t "I don't know"))])]
           (when usual
             [:p.sub (t "Your plans start at {0} g. After every two weeks with a long session that went well, they ask for 15 g more." used)])))

(defn- number-of [s] (let [x (js/parseFloat (str/replace (str s) "," "."))] (when-not (js/isNaN x) x)))

(defn- field [form k label hint]
  [:label.fuel-field [:span.sub label]
   [:input.fuel-input {:type "text" :inputmode "decimal" :placeholder hint :value (get form k "")
                 :on {:input [[:set-in-ui :fuel-test k :event/target-value]]}}]])

(defn- sweat-form [{:keys [weather error] :as form}]
  (let [n (fn [k] (number-of (get form k)))]
    [:div
     [:p.sub (t "Weigh yourself without clothes before and after an hour or more of training, dry yourself off first, and note what you drank. Do it in weather like on race day.")]
     [:div.fuel-fields
      (field form :before (t "Weight before, kg") "70.0")
      (field form :after (t "Weight after, kg") "69.2")
      (field form :drunk (t "Drunk, litres") "0.5")
      (field form :urine (t "Toilet on the way, litres") "0")
      (field form :minutes (t "Time, minutes") "90")]
     [:div.choice
      (for [[id label] [["cool" (t "Cool")] ["mild" (t "Mild")] ["hot" (t "Hot")]]]
        [:button {:replicant/key id :class (when (= id weather) "on") :aria-pressed (= id weather)
                  :on {:click [[:set-in-ui :fuel-test :weather id]]}} label])]
     [:div.plan-footer
      [:button.btn-ink {:disabled (not (and (n :before) (n :after) (n :minutes) weather))
                        :on {:click [[:fuel-test-save {:before (n :before) :after (n :after) :drunk (or (n :drunk) 0)
                                                       :urine (or (n :urine) 0) :minutes (n :minutes)
                                                       :weather weather}]]}}
       (t "Save")]
      [:button.pill {:on {:click [[:set-ui :fuel-test nil]]}} (t "Cancel")]]
     (when error [:div.error error])]))

(defn- sweat-tests [{:keys [tests]} form]
  (folded "sweat" (t "Sweat test") (if (seq tests) (str (count tests)) (t "none yet")) (some? form)
           (if (seq tests)
             [:ul.eat-foods
              (for [{:keys [id date weather rate]} tests]
                [:li {:replicant/key id}
                 [:span (ui/date-long date) " · " (case weather "cool" (t "Cool") "hot" (t "Hot") (t "Mild"))]
                 [:span [:b (t "{0} l an hour" (ui/fixed rate 1))] " "
                  [:button.pill {:on {:click (put {:remove_test id})}} (t "Remove")]]])]
             [:p.sub (t "People sweat between half a litre and two litres an hour. With a test, what to drink fits you.")])
           (if form
             (sweat-form form)
             [:button.pill {:on {:click [[:set-ui :fuel-test {}]]}} (t "Enter a sweat test")])))

(defn habits-card
  "What the athlete tells about their own fuelling, on the Eating page. `grams?`: they want to see amounts."
  [fuel grams? form]
  (when fuel
    [:section.card.fuel-card {:replicant/key "fuel-habits"}
     (ui/label-row {:icon :fork :accent "--blue" :tint "--tint-blue" :soft? true :label (t "Your own fuelling")})
     [:p (t "In long sessions and races, what works is personal. Tell the coach what you like, and after each long session how it went.")]
     [:div (talk-button (t "Tell the coach what you like"))]
     (when grams? (usual-choice fuel))
     (sweat-tests fuel form)]))

;; ---------------------------------------------------------------------------
;; With "How did it go?"

(defn eaten
  "The question after a long session: what they had, and how the stomach was. `put`: the form's own setter."
  [choices {:keys [fuel_items stomach]} put]
  (when (seq choices)
    (let [had (set fuel_items)]
      [:div.fuel-eaten {:replicant/key "fuel"}
       [:div.fb-row
        [:span.fb-lab (t "What did you eat and drink?")]
        (for [{:keys [id] :as item} choices]
          [:button.pill {:replicant/key id :type "button" :class (when (had id) "current")
                         :aria-pressed (boolean (had id))
                         :on {:click [(put :fuel_items (vec (if (had id) (disj had id) (conj had id))))]}}
           (food-name item)])]
       [:div.fb-row
        [:span.fb-lab (t "How was your stomach?")]
        [:div.choice
         (for [[id label] [["good" (t "Good")] ["so-so" (t "So-so")] ["bad" (t "Bad")]]]
           [:button {:replicant/key id :type "button" :class (when (= id stomach) "on") :aria-pressed (= id stomach)
                     :on {:click [(put :stomach (when-not (= id stomach) id))]}} label])]]])))
