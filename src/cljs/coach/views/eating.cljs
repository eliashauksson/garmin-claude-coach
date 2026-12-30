(ns coach.views.eating
  "The Eating page (More): how much and what to eat on each of the next days, by the training and the way of eating
  (coach.eating, worked out on the server), the nutrients to look after and supplements. Also its card on Today and its
  switches for Settings. What to cook for a meal (coach.recipes) is picked and weighed here, so that a favourite or
  another number of people shows at once."
  (:require [clojure.string :as str]
            [coach.i18n :as i18n :refer [t]]
            [coach.recipes :as recipes]
            [coach.ui :as ui]
            [coach.views.fuel :as fuel]))

(def url "/api/eating")

(defn- line [{:keys [text args]}] (apply t text args))
(defn- inside
  "A food's name in the middle of a phrase: nouns keep their capital in German only."
  [label]
  (let [s (t label)] (if (= "de" @i18n/lang) s (str (str/lower-case (subs s 0 1)) (subs s 1)))))
(defn- title-of [i day] (t ((if (zero? i) :title :later_title) day)))
(defn- time-of [minutes] (ui/hm (* 60 minutes)))
(defn- g-range [[low high]] (str (ui/thousands low) "–" (ui/thousands high) " g"))

(defn- why
  "The reason for a day's suggestion: its training, and tomorrow's when that is what counts. `today?`: it is about today."
  [{:keys [minutes tomorrow_min eve]} today?]
  (str/join " " (remove nil? [(cond (pos? minutes) (t "Training: {0}." (time-of minutes))
                                    today?         (t "No training today.")
                                    :else          (t "No training."))
                              (when eve (t "The day after: {0}." (time-of tomorrow_min)))])))

(defn- level-bars "Four bars, as many filled as the day asks for." [level]
  [:span.eat-level {:aria-hidden "true"}
   (for [i (range 4)]
     [:i {:replicant/key i :class (when (<= i level) "on") :style {:height (str (+ 6 (* 4 i)) "px")}}])])

;; ---------------------------------------------------------------------------
;; The plate

(defn- point [r turn]
  (let [a (- (* 2 js/Math.PI turn) (/ js/Math.PI 2))]
    [(+ 160 (* r (js/Math.cos a))) (+ 160 (* r (js/Math.sin a)))]))

(defn- plate
  "The plate of the day: the shares of starchy food (keto: fat), protein, and vegetables with fruit."
  [[starch protein _] keto? no-nuts?]
  (let [seg   (fn [from to class]
                (let [[x1 y1] (point 134 from) [x2 y2] (point 134 to)]
                  [:path {:class class :d (str/join " " ["M160 160L" x1 y1 "A134 134 0" (if (> (- to from) 0.5) 1 0)
                                                         1 x2 y2 "Z"])}]))
        words (fn [at lines]
                (let [[x y] (point 82 at)]
                  (for [[i s] (map-indexed vector lines)]
                    [:text {:replicant/key s :x x :y (+ y 5 (* 18 (- i (/ (dec (count lines)) 2))))} s])))
        both  (+ starch protein)]
    [:svg.eat-plate {:viewBox "0 0 320 320" :role "img"
                     :aria-label (t "Your plate: {0}% {1}, {2}% protein, the rest vegetables and fruit"
                                    (js/Math.round (* 100 starch)) (if keto? (t "fatty food") (t "starchy food"))
                                    (js/Math.round (* 100 protein)))}
     [:circle.dish {:cx 160 :cy 160 :r 152}]
     (seg 0 starch "starch")
     (seg starch both "protein")
     (seg both 0.99999 "veg")
     (words (/ starch 2) (cond no-nuts? [(t "Oil,") (t "avocado")]
                                    keto?    [(t "Oil, nuts,") (t "avocado")]
                                    :else    [(t "Pasta, rice,") (t "potato, bread")]))
     (words (+ starch (/ protein 2)) [(t "Protein")])
     (words (/ (inc both) 2) [(t "Vegetables,") (t "fruit")])]))

;; ---------------------------------------------------------------------------
;; A day

(defn- amount-of [{:keys [amount unit]}]
  (when amount
    (case unit
      "slices" (if (= 1 amount) (t "1 slice") (t "{0} slices" amount))
      "pieces" (str amount)
      "tbsp"   (t "{0} tbsp" amount)
      (str amount " " unit))))

(defn- food-row [{:keys [label] :as item}]
  [:li {:replicant/key label} [:span (t label)] (when-let [a (amount-of item)] [:b a])])

(defn- carb-label [level]
  [:span.eat-carb {:class (nth ["low" "medium" "high"] level)}
   (nth [(t "Low in carbohydrate") (t "Medium in carbohydrate") (t "High in carbohydrate")] level)])

(def ^:private recipes-url "/api/recipes")

(defn- ingredient "A food of a recipe, with its amount when there is one." [[food g]]
  (let [{:keys [label unit portion]} (recipes/foods food)]
    (food-row {:label label :unit (clojure.core/name (or unit :g))
               :amount (when g (if portion (js/Math.round (/ g portion)) g))})))

(defn- people-choice [people]
  [:div.eat-people
   [:span.sub (t "For how many people?")]
   [:div.choice
    (for [n (range 1 7)]
      [:button {:replicant/key n :class (when (= n people) "on") :aria-pressed (= n people)
                :on {:click [[:api "PUT" recipes-url {:people n}]]}} (str n)])]])

(defn- mark-button "`show`: the action that says which recipe to show next." [id mark on? show label]
  [:button.pill {:replicant/key mark :class (when on? "current") :aria-pressed on?
                 :on {:click [show [:api "PUT" recipes-url {:id id :mark (when-not on? mark)}]]}} label])

(defn- recipe-block
  "\"Cook this\" under a meal: the first recipe of the day, or `shown`, the id of the one the athlete went on to; `k`
  is its place in the state. The first argument is :recipes of the page."
  [{:keys [people marks way avoid]} turn k shown {:keys [id target name]}]
  (let [athlete {:way way :avoid avoid}
        marks   (into {} marks)
        all     (recipes/for-meal id athlete marks turn)]
    (if (empty? all)
      [:p.sub (t "No recipe is left for this meal. Bring some back in Settings.")]
      (let [i    (max 0 (.indexOf (mapv :id all) shown))
            r    (nth all i)
            show (fn [i] [:set-in-ui :eating-recipes k (:id (nth all (mod i (count all))))])
            {:keys [items side share]} (recipes/cook athlete id r target people)
            good (recipes/good-for athlete id r)]
        [:details.eat-recipe {:replicant/key "recipe"}
         [:summary [:span.sub (t "Cook this")] " " [:b (t (:name r))]
          [:span.sub (str " · " (t "{0} min" (:minutes r)))]]
         (when (seq good) [:p.sub (t "Good for: {0}." (str/join ", " (map t good)))])
         (when target (people-choice people))
         [:ul.eat-foods (map ingredient items)]
         (when (seq (:season r))
           [:p.sub (t "To season: {0}." (str/join ", " (map #(inside (:label (recipes/foods %))) (:season r))))])
         (when (seq side)
           (list [:div.lab {:replicant/key "sl"} (if (= 1 people) (t "With it") (t "With it, for you alone"))]
                 [:ul.eat-foods {:replicant/key "s"} (map ingredient side)]))
         (when (and share (> people 1))
           [:p.notice (t "Your part of it is about {0}%, by your training. The others get a usual portion."
                         (js/Math.round (* 100 share)))])
         [:ol.eat-steps (for [s (recipes/steps r items)] [:li {:replicant/key s} (t s)])]
         [:p.sub (t "Pasta, rice and other grains are weighed dry, the rest raw. Drain what comes from a tin first; the tomatoes keep their juice.")]
         [:div.eat-recipe-buttons
          ;; a favourite moves to the front: the page stays on it
          (mark-button (:id r) "favourite" (= "favourite" (get marks (:id r))) (show i) (t "Favourite"))
          (mark-button (:id r) "hidden" false (show (inc i)) (t "Not for me"))
          (when (next all)
            [:button.pill {:replicant/key "next" :on {:click [(show (inc i))]}
                           :aria-label (str (t "Another recipe") ": " (t name))}
             (t "Another recipe")])]]))))

(defn- meal
  "`ui`: the page's state: how often \"Another idea\" was pressed (:eating-swaps) and the recipe gone on to
  (:eating-recipes), by date and meal. `cooking`: :recipes of the page, nil when there are none."
  [{:keys [date turn]} ui cooking i {:keys [id name carb ideas lines session] :as m}]
  (let [k     (str date " " id)
        n     (get-in ui [:eating-swaps k] 0)
        items (when (seq ideas) (nth ideas (mod (+ turn n) (count ideas))))]
    [:div.eat-meal {:replicant/key i :class (when lines "during")}
     [:h3 (t name)
      (when session [:span.sub (str (or (:title session) (t "Training")) " · " (time-of (:min session)))])
      (when carb (carb-label carb))
      (when (next ideas)
        [:button.eat-swap {:on {:click [[:set-in-ui :eating-swaps k (inc n)]]}
                           :aria-label (str (t "Another idea") ": " (t name))}
         (t "Another idea")])]
     (if lines
       (list [:ul.eat-lines {:replicant/key "l"}
              (for [[j l] (map-indexed vector lines)] [:li {:replicant/key j} (line l)])]
             (when (:plan session)
               [:a.link {:replicant/key "f" :href (str "#/workouts/" (:id session))}
                (t "What to pack, and what to drink")]))
       [:ul.eat-foods {:replicant/key "foods"} (map food-row items)])
     (when (and cooking (#{"breakfast" "lunch" "dinner"} id))
       (recipe-block cooking turn k (get-in ui [:eating-recipes k]) m))]))

(defn- figures [{:keys [carbs protein]} {:keys [weight]}]
  (when (or carbs protein)
    (list
     [:div.eat-figures {:replicant/key "f"}
      (when carbs [:div [:div.stat-value (g-range carbs)] [:div.sub (t "carbohydrate in the whole day")]])
      (when protein [:div [:div.stat-value (t "about {0} g" protein)]
                       [:div.sub (t "protein, spread over four meals")]])]
     [:div.sub {:replicant/key "w"}
      (t "Worked out for {0} kg. A starting point, not a limit: if you're hungry, eat more." (ui/fixed (:kg weight) 0))])))

(defn- day-button [i chosen {:keys [date level minutes] :as day}]
  (let [d (ui/parse-date date)]
    [:button.eat-day {:replicant/key date :class (when (= i chosen) "on") :aria-pressed (= i chosen)
                      :title (title-of i day)
                      :on {:click [[:set-ui :eating-day i]]}}
     [:b (if (zero? i) (t "Today") (ui/weekdays (.getDay d)))]
     (level-bars level)
     [:span.sub (if (pos? minutes) (time-of minutes) (t "Rest"))]]))

(defn way-card
  "How the athlete eats, on the Athlete page. `right`: what stands beside the title."
  [{:keys [known label note avoid other taken fuels]} right]
  (ui/card {:class "eat-way"}
           (ui/label-row {:icon :fork :accent "--green" :tint "--tint-green" :soft? true :label (t "How you eat")
                          :right right})
           (when (or known (seq avoid))
             [:div.pills (when known [:span.pill.current (t label)])
              (for [a avoid] [:span.pill {:replicant/key a} (t "without {0}" (inside a))])])
           (if known
             [:p (t note)]
             [:p (t "The coach doesn't know yet how you eat. Tell it with Edit with Claude: for example that you eat vegetarian, what you don't tolerate and which supplements you take.")])
           (when (seq other) [:p (t "You also leave out: {0}." (str/join ", " other))])
           (when (seq taken) [:p (t "You take: {0}." (str/join ", " taken))])
           (when (seq fuels) [:p (t "In long sessions and races you like: {0}." (str/join ", " fuels))])))

(defn- meal-notes
  "What to know about the example meals: whom they are for, and what they can't take into account."
  [{:keys [way avoid other words_only pending summarising weight grams]}]
  [:div.eat-notes
   (when pending
     [:p.notice (t "The coach hasn't read your current athlete information. Until it has, there are no amounts, and you have to check yourself that the meals fit you.") " "
      (if summarising
        [:span.sub (t "Claude is reading it…")]
        [:button.pill {:on {:click [[:athlete-summary]]}} (t "Let Claude read it now")])])
   (when-not (or (:known way) pending)
     [:p.notice (if (seq avoid)
                  (t "The coach knows what you leave out, but not yet whether you eat meat, fish and dairy.")
                  (t "The coach doesn't know yet how you eat, so these meals are for someone who eats everything.")) " "
      [:a.link {:href "#/athlete"} (t "Tell it under Athlete")]])
   (when (seq other)
     [:p.notice (t "You also leave out: {0}. The examples don't take that into account, so check them yourself." (str/join ", " other))])
   (when (and words_only (not pending))
     [:p.notice (t "From what is in your athlete information, amounts should come from a doctor or a dietitian, so the coach names none.")])
   (when (and grams (nil? weight) (not words_only))
     [:p.sub (t "Without your weight there are no amounts. The coach takes it from Garmin.")])
   (when (or (seq avoid) (seq other)) [:p.sub (t "With an allergy, always check the label.")])])

(defn- day-cards [{:keys [days way] :as d} chosen ui-state]
  (let [day   (get days chosen)
        keto? (= "keto" (:id way))]
    (list
     [:div.eat-week {:replicant/key "week" :role "group" :aria-label (t "The next seven days")}
      (map-indexed (fn [i x] (day-button i chosen x)) days)]
     [:div.row {:replicant/key "day"}
      (ui/card {:flex "1 1 320px" :class "eat-today"}
               [:h2 (title-of chosen day)]
               [:p.sub (why day (zero? chosen))]
               [:p (t (:meaning day))]
               (plate (:plate day) keto? (and keto? (some #{"Nuts"} (:avoid d))))
               (figures day d))
      (ui/card {:flex "2 1 420px" :class "eat-meals"}
               [:div.lab (t "What that can look like")]
               (meal-notes d)
               (map-indexed (partial meal day ui-state (:recipes d)) (:meals day))
               [:p.sub (t "Examples, not a menu: swap freely for what you like.")])])))

;; ---------------------------------------------------------------------------
;; Nutrients, supplements

(defn- nutrient-card [nutrients]
  (ui/card {:class "eat-nutrients"}
           [:div.lab (t "Nutrients to look after")]
           [:p.sub (t "These are the ones that are easier to miss with the way you eat. The rest usually comes by itself when you eat enough.")]
           [:div
            (for [{:keys [name foods notes]} nutrients]
              [:details {:replicant/key name}
               [:summary [:b (t name)] [:span.sub (str/join " · " (map t (take 3 foods)))]]
               (when (next (drop 2 foods)) [:p (str/join " · " (map t foods))])
               (for [n notes] [:p.sub {:replicant/key n} (t n)])])]))

(defn- supplement-card [items words-only?]
  (ui/card {:class "eat-supplements"}
           [:div.lab (t "Supplements that fit you now")]
           (if (seq items)
             (for [{:keys [name tag source] :as item} items]
               [:div.eat-supplement {:replicant/key name}
                [:h3 (t name) [:span.pill (t tag)]]
                [:p (line item) " " [:a.link {:href source :target "_blank" :rel "noopener"} (t "Source")]]])
             (when-not words-only? [:p (t "None. You get what you need from food.")]))
           [:p.sub (if words-only?
                     (t "Ask your doctor or pharmacist before you take any.")
                     (t "Chosen by your next seven days of training and how you eat. Ask a doctor or pharmacist if you take medicine. If you are tested for doping, choose products that were checked for it."))]))

;; ---------------------------------------------------------------------------

(defn- put [body] [[:api "PUT" url body]])

(defn- off-card []
  (ui/card {}
           [:p (t "The coach can tell you each day how much and what to eat for your training: a normal day, a bit more or a lot more, with example meals, what to eat during long sessions, the nutrients to look after and supplements.")]
           [:p (t "It fits how you eat, for example vegetarian, vegan or keto. You don't log your meals, and there is no calorie target.")]
           [:button.btn-ink {:on {:click (put {:on true})}} (t "Turn on eating suggestions")]))

(defn view [{:keys [data errors] ui-state :ui}]
  (let [{:keys [days nutrients supplements] :as d} (get data url)
        chosen (min (or (:eating-day ui-state) 0) (max 0 (dec (count days))))]
    [:div.eating {:style {:display "contents"}}
     [:div.page-head [:div.title (ui/back-link) [:h1 (t "Eating")]]]
     (when-let [e (get errors url)] [:div.error (t "Could not load: {0}" e)])
     (when d
       (if-not (:on d)
         (off-card)
         (list
          (day-cards d chosen ui-state)
          (fuel/card (:next (:fuel d)) (t "Fuel and drink for your next long session"))
          (fuel/card (:race (:fuel d)) (t "Fuel and drink for your race"))
          ;; amounts are for a doctor then, so there is nothing to tell or to test
          (when-not (:words_only d) (fuel/habits-card (:fuel d) (:grams d) (:fuel-test ui-state)))
          (nutrient-card nutrients)
          (supplement-card supplements (:words_only d))
          [:p.sub {:replicant/key "foot"}
           (t "General advice from sports nutrition research, not medical advice. Food values: Swiss Food Composition Database.")])))]))

(defn today-card
  "Today's suggestion in short, from the overview's :eating; nil while the suggestions are off."
  [{:keys [title meaning level carbs] :as day}]
  (when day
    [:section.card.eat-card {:replicant/key "eating"}
     (ui/label-row {:icon :fork :accent "--green" :tint "--tint-green" :soft? true :label (t "Eating")
                    :right [:a.link {:href "#/eating"} (t "Show meals")]})
     [:h2 (level-bars level) (t title)]
     [:p.sub (str (why day true) (when carbs (str " " (t "Carbohydrate: {0}." (g-range carbs)))))]
     [:p (t meaning)]]))

(defn- hidden-recipes
  "The recipes the athlete doesn't want, to bring them back."
  [{:keys [marks]}]
  (when-let [ids (seq (for [[id mark] marks :when (= "hidden" mark)] id))]
    [:div {:replicant/key "hidden"}
     [:div.sub {:style {:margin-top "10px"}} (t "Not for you. Tap one to bring it back:")]
     [:div.pills (for [id ids]
                   [:button.pill {:replicant/key id :on {:click [[:api "PUT" recipes-url {:id id :mark nil}]]}}
                    (t (:name (recipes/recipe id)))])]]))

(defn settings-card "The switches, and the recipes to bring back." [{:keys [on grams recipes_on recipes] :as d}]
  (when d
    (let [switch (fn [k value]
                   [:div.choice
                    (for [[v label] [[true (t "On")] [false (t "Off")]]]
                      [:button {:replicant/key (str v) :class (when (= v value) "on") :aria-pressed (= v value)
                                :on {:click (put {k v})}}
                       label])])]
      (ui/card {:flex "1 1 320px"}
               [:div.lab (t "Eating suggestions")]
               (switch :on on)
               [:div.sub (t "How much and what to eat, by your training and the way you eat, on Today and on the Eating page. Fixed rules on this computer; when it is on, the coach (Claude) sees the suggestion in the chat.")]
               (when on
                 (list
                  [:div.lab {:replicant/key "l" :style {:margin-top "14px"}} (t "Amounts in grams")]
                  [:div {:replicant/key "g"} (switch :grams grams)]
                  [:div.sub {:replicant/key "s"} (t "Without them you see the kinds of food and how the plate is shared out.")]
                  [:div.lab {:replicant/key "rl" :style {:margin-top "14px"}} (t "Recipes")]
                  [:div {:replicant/key "r"} (switch :recipes_on recipes_on)]
                  [:div.sub {:replicant/key "rs"} (t "Something to cook for breakfast, lunch and dinner, weighed for your day.")]
                  (hidden-recipes recipes)))))))
