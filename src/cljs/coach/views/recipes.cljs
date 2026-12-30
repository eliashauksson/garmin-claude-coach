(ns coach.views.recipes
  "What to cook (coach.recipes): the recipe under a meal of the Eating page, weighed for the day, and the list of all
  recipes (#/recipes, from the Wiki and the Eating page) to search, with the favourites and those the athlete doesn't
  want. Both pick and weigh here, from what the Eating page's answer brings (:recipes), so that a mark or another
  number of people shows at once."
  (:require [clojure.string :as str]
            [coach.i18n :as i18n :refer [t tk]]
            [coach.recipes :as recipes]
            [coach.ui :as ui]))

(def data-url "/api/eating")
(def page "#/recipes")

(defn inside
  "A food's name in the middle of a phrase: nouns keep their capital in German only."
  [label]
  (let [s (t label)] (if (= "de" @i18n/lang) s (str (str/lower-case (subs s 0 1)) (subs s 1)))))

(defn- amount-of [{:keys [amount unit]}]
  (when amount
    (case unit
      "slices" (if (= 1 amount) (t "1 slice") (t "{0} slices" amount))
      "pieces" (str amount)
      "tbsp"   (t "{0} tbsp" amount)
      (str amount " " unit))))

(defn food-row "A food with its amount, when there is one." [{:keys [label] :as item}]
  [:li {:replicant/key label} [:span (t label)] (when-let [a (amount-of item)] [:b a])])

(def ^:private url "/api/recipes")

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
                :on {:click [[:api "PUT" url {:people n}]]}} (str n)])]])

(defn- mark-button "`show`: the action that says which recipe to show next." [id mark on? show label]
  [:button.pill {:replicant/key mark :class (when on? "current") :aria-pressed on?
                 :on {:click [show [:api "PUT" url {:id id :mark (when-not on? mark)}]]}} label])

(defn- body
  "Ingredients and steps of a fitted recipe. `cooked`: what `recipes/cook` gave; `portion`: the
  athlete's own [[food g]].
  `day?`: weighed for the athlete's day. `more?`: a day that asks for a lot, said in words when there are no amounts."
  [athlete r {:keys [items side share]} portion people day? more?]
  (list
   (when (and more? (not share))
     [:p.notice {:replicant/key "more"} (t "This day asks for a bigger portion than usual.")])
   (when-let [good (seq (recipes/good-for athlete portion))]
     [:p.sub {:replicant/key "good"} (t "Good for: {0}." (str/join ", " (map t good)))])
   (when share [:div {:replicant/key "people"} (people-choice people)])
   [:ul.eat-foods {:replicant/key "items"} (map ingredient items)]
   (when (seq (:season r))
     [:p.sub {:replicant/key "season"}
      (t "To season: {0}." (str/join ", " (map #(inside (:label (recipes/foods %))) (:season r))))])
   (when (and day? (seq side))
     [:div {:replicant/key "side"}
      [:div.lab (if (= 1 people) (t "With it") (t "With it, for you alone"))]
      [:ul.eat-foods (map ingredient side)]])
   (when (and day? share (> people 1))
     [:p.notice {:replicant/key "share"}
      (t "Your part of it is about {0}%, by your training. The others get a usual portion."
         (js/Math.round (* 100 share)))])
   [:ol.eat-steps {:replicant/key "steps"}
    (for [s (recipes/steps r items t)] [:li {:replicant/key s} s])]
   (when share
     [:p.sub {:replicant/key "weighed"}
      (t "Pasta, rice and other grains are weighed dry, the rest raw. Drain what comes from a tin first; the tomatoes keep their juice.")])))

;; ---------------------------------------------------------------------------
;; Under a meal

(defn block
  "\"Cook this\" under a meal: the first recipe of the day, or `shown`, the id of the one the athlete went on to; `k`
  is its place in the state. The first argument is :recipes of the page, the second the day."
  [{:keys [people marks way avoid]} {:keys [turn level loading]} k shown {:keys [id target name]}]
  (let [athlete {:way way :avoid avoid :loading? loading}
        marks   (into {} marks)
        all     (recipes/for-meal id athlete marks turn)
        list-of (fn [label] [:a.link {:replicant/key "all" :on {:click [[:scroll-top]]}
                                      :href (str page "?meal=" (if (= "breakfast" id) id "main"))} label])]
    (if (empty? all)
      [:p.sub (t "You have put aside every recipe for this meal.") " " (list-of (t "All recipes"))]
      (let [i    (max 0 (.indexOf (mapv :id all) shown))
            r    (nth all i)
            show (fn [i] [:set-in-ui :eating-recipes k (:id (nth all (mod i (count all))))])]
        [:details.eat-recipe {:replicant/key "recipe"}
         [:summary [:span.sub (t "Cook this")] " " [:b (t (:name r))]
          [:span.sub (str " · " (t "{0} min" (:minutes r)))]]
         (body athlete r (recipes/cook athlete id r target people)
               (:items (recipes/portion athlete id r (or target (recipes/usual-for r)))) people true (<= 2 level))
         [:div.eat-recipe-buttons
          ;; a favourite moves to the front: the page stays on it
          (mark-button (:id r) "favourite" (= "favourite" (get marks (:id r))) (show i) (t "Favourite"))
          (mark-button (:id r) "hidden" false (show (inc i)) (t "Not for me"))
          (when (next all)
            [:button.pill {:replicant/key "next" :on {:click [(show (inc i))]}
                           :aria-label (str (t "Another recipe") ": " (t name))}
             (t "Another recipe")])
          (list-of (t "All recipes"))]]))))

;; ---------------------------------------------------------------------------
;; The list

(def ^:private meal-choices [[nil (tk "All meals")] ["breakfast" (tk "Breakfast")] ["main" (tk "Lunch and dinner")]])
(def ^:private mark-choices [[nil (tk "All")] ["favourite" (tk "Favourites")] ["hidden" (tk "Not for me")]])

(defn- choices
  "Buttons for one of the address's parameters `k`. `n`: how many recipes a value has, nil without a number."
  [k value options n]
  [:div.choice {:role "group"}
   (for [[v label] options]
     [:button {:replicant/key (str v) :class (when (= v value) "on") :aria-pressed (= v value)
               :on {:click [[:replace-params {k v}]]}}
      (t label) (when-let [n (n v)] (str " (" n ")"))])])

(defn- row [athlete people grams? {:keys [id name minutes meals mark] :as r}]
  (let [meal (if (:breakfast meals) "breakfast" "dinner")]
    [:div.recipe-row {:replicant/key id :class mark}
     [:details
      [:summary [:b (t name)]
       [:span.sub (str (t "{0} min" minutes) " · "
                       (t (cond (not (:breakfast meals)) (tk "Lunch and dinner")
                                (:dinner meals)          (tk "Any meal")
                                :else                    (tk "Breakfast"))))]]
      (body athlete r (recipes/cook athlete meal r (when grams? (recipes/usual-for r)) people)
            (:items (recipes/portion athlete meal r (recipes/usual-for r))) people false false)]
     [:div.recipe-marks
      (mark-button id "favourite" (= "favourite" mark) nil (t "Favourite"))
      (mark-button id "hidden" (= "hidden" mark) nil (t "Not for me"))]]))

(defn- found [{:keys [recipes grams words_only other]} {:keys [q meal mark]}]
  (let [{:keys [people marks way avoid]} recipes
        athlete {:way way :avoid avoid}
        marks   (into {} marks)
        all     (recipes/listing athlete marks {} t)
        shown   (recipes/listing athlete marks {:q q :meal meal :mark mark} t)
        n       (fn [m] (when m (count (filter #(= m (:mark %)) all))))
        left    (- (count recipes/recipes) (count all))]
    (list
     (ui/card {:replicant/key "find"}
              [:p (t "Recipes of the app that fit how you eat. A favourite comes first on the Eating page, and what isn't for you never comes there. You can change both here at any time.")]
              [:div.metric-search
               [:input.note {:type "search" :value (or q "") :placeholder (t "Search a recipe or an ingredient")
                             :aria-label (t "Search a recipe or an ingredient")
                             :on {:input [[:replace-params {:q :event/target-value}]]}}]]
              [:div.recipe-choices (choices :meal meal meal-choices (constantly nil))
                                   (choices :mark mark mark-choices n)])
     (ui/card {:class "recipe-list"}
              [:div.lab (if (= 1 (count shown)) (t "1 recipe") (t "{0} recipes" (count shown)))]
              (when (seq other)
                [:p.notice (t "You also leave out: {0}. The recipes don't take that into account, so check them yourself."
                              (str/join ", " other))])
              (when (or (seq avoid) (seq other)) [:p.sub (t "With an allergy, always check the label.")])
              (when (and (empty? shown) (seq all))
                [:p (cond (not (str/blank? q))    (t "No recipe matches \"{0}\"." q)
                          (some-> (n mark) pos?)  (t "None for this meal.")
                          (= "favourite" mark)    (t "No favourites yet. Tap Favourite on a recipe you like.")
                          :else                   (t "You haven't put any recipe aside."))])
              (map (partial row athlete people (and grams (not words_only))) shown)
              (when (and grams (not words_only) (seq shown))
                [:p.sub (t "The amounts here are usual portions. Under a meal on the Eating page they are weighed for your day.")])
              (when (pos? left)
                [:p.sub (t "{0} more recipes of the app don't fit how you eat, so they aren't listed." left)])))))

(defn view [{:keys [data errors route]}]
  (let [d (get data data-url)]
    [:div.recipes {:style {:display "contents"}}
     [:div.page-head [:div.title (ui/back-link "#/wiki" (t "← Wiki")) [:h1 (t "Recipes")]]]
     (when-let [e (get errors data-url)] [:div.error (t "Could not load: {0}" e)])
     (when d
       (if (:recipes d)
         (found d (:params route))
         (ui/card {}
                  (cond
                    (not (:on d))
                    [:p (t "The recipes belong to the eating suggestions, which are off.") " "
                     [:a.link {:href "#/eating"} (t "Open Eating")]]
                    (not (:recipes_on d))
                    [:p (t "The recipes are switched off.") " "
                     [:button.pill {:on {:click [[:api "PUT" data-url {:recipes_on true}]]}} (t "Turn on recipes")]]
                    :else
                    [:p (t "The coach hasn't read your current athlete information. Until it has, there are no recipes, because it wouldn't know of a new allergy.") " "
                     [:a.link {:href "#/eating"} (t "Open Eating")]]))))]))
