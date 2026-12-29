(ns coach.eating
  "Pure. What and how much to eat on a day, from its training and the athlete's way of eating: the band of carbohydrate,
  the amount during a session, meals with portions, the nutrients to look after and the supplements. Fixed rules and
  texts, no request to Claude. There is no calorie target, no weight goal and nothing that says \"too much\", on
  purpose. The research is in docs/research/eating.md; its DB glue is coach.eating-data."
  (:require [clojure.string :as str]
            [coach.i18n :refer [tk]]))

;; ---------------------------------------------------------------------------
;; Ways of eating

(def ways
  "The ways of eating the athlete's file can name (`way` in the summary). :out: what they leave out, tags of `foods`."
  [{:id "everything"    :label (tk "Everything")       :out #{}
    :note (tk "Meat, fish, eggs, dairy and plants. The rules for training days apply as they are.")}
   {:id "mostly-plants" :label (tk "Mostly plants")    :out #{}
    :note (tk "Little meat and a lot from plants. Close to the Mediterranean way of eating.")}
   {:id "fish"          :label (tk "Fish, no meat")    :out #{:meat}
    :note (tk "Fish brings the omega-3 fats, iodine and vitamin B12 that are harder to get without meat.")}
   {:id "vegetarian"    :label (tk "Vegetarian")       :out #{:meat :fish}
    :note (tk "Endurance doesn't suffer from eating vegetarian. Iron needs attention, above all if you have periods.")}
   {:id "vegan"         :label (tk "Vegan")            :out #{:meat :fish :egg :dairy :lactose}
    :note (tk "Works well for endurance when it is planned. Vitamin B12 has to come from a supplement.")}
   {:id "lower-carb"    :label (tk "Lower carb")       :out #{}
    :note (tk "Your everyday meals stay lower in carbohydrate. On long and hard days it goes around the training, where it counts most.")}
   {:id "keto"          :label (tk "Keto")             :out #{:starch}
    :note (tk "Very little carbohydrate, so you burn more fat. At race pace you need more oxygen for the same speed, and in studies with elite athletes the performance got worse. The coach respects your choice and says when a session doesn't fit it.")}])

(def way "A way of eating by its id." (into {} (map (juxt :id identity)) ways))

(def avoidable
  "What the athlete's file can say they leave out or don't tolerate, and the tag of `foods` it rules out."
  {"gluten" :gluten "lactose" :lactose "milk" :dairy "soy" :soy "nuts" :nuts "eggs" :egg "fish" :fish})

(def avoid-labels
  {"gluten" (tk "Gluten") "lactose" (tk "Lactose") "milk" (tk "Milk protein") "soy" (tk "Soy") "nuts" (tk "Nuts")
   "eggs" (tk "Eggs") "fish" (tk "Fish")})

;; ---------------------------------------------------------------------------
;; Foods

(def foods
  "The foods the suggestions name. :per: g carbohydrate and protein per 100 g as weighed (cooked where the label says
  so), from the Swiss Food Composition Database 7.1 (naehrwertdaten.ch). :has: what a food is or contains; an athlete
  who leaves that out never sees it. :portion: the g of one, for what is counted in slices or pieces (:unit). The
  gluten-free kinds and the lactose-free ones take the values of their usual kind."
  {:oats          {:label (tk "Oats") :per [59.5 13.5] :has #{:gluten :starch}}
   :oats-gf       {:label (tk "Gluten-free oats") :per [59.5 13.5] :has #{:starch}}
   :bread         {:label (tk "Bread") :per [44.6 9.2] :has #{:gluten :starch} :unit :slices :portion 50}
   :bread-gf      {:label (tk "Gluten-free bread") :per [44.6 9.2] :has #{:starch} :unit :slices :portion 50}
   :bread-jam     {:label (tk "Bread with jam") :per [48.6 6.7] :has #{:gluten :starch} :unit :slices :portion 70}
   :bread-jam-gf  {:label (tk "Gluten-free bread with jam") :per [48.6 6.7] :has #{:starch} :unit :slices :portion 70}
   :rice          {:label (tk "Rice, cooked") :per [25.8 2.5] :has #{:starch}}
   :potato        {:label (tk "Potatoes") :per [15.6 2.0] :has #{:starch}}
   :pasta         {:label (tk "Pasta, cooked") :per [31.2 5.9] :has #{:gluten :starch}}
   :pasta-gf      {:label (tk "Gluten-free pasta, cooked") :per [31.2 5.9] :has #{:starch}}
   :juice         {:label (tk "Fruit juice") :per [9.6 0.6] :has #{:starch} :unit :ml}
   :dried-fruit   {:label (tk "Dried fruit") :per [64.7 2.4] :has #{:starch}}
   :banana        {:label (tk "Banana") :per [19.7 1.1] :has #{:starch} :unit :pieces :portion 120}
   :berries       {:label (tk "Berries") :per [5.8 1.2] :has #{}}
   :milk          {:label (tk "Milk") :per [4.8 3.2] :has #{:dairy :lactose} :unit :ml}
   :milk-lf       {:label (tk "Lactose-free milk") :per [4.8 3.2] :has #{:dairy} :unit :ml}
   :soy-drink     {:label (tk "Soy drink with calcium") :per [1.5 3.6] :has #{:soy} :unit :ml}
   :oat-drink     {:label (tk "Oat drink with calcium") :per [7.8 0.5] :has #{:gluten :starch} :unit :ml}
   :coconut-drink {:label (tk "Coconut drink with calcium") :per [2.8 0.4] :has #{} :unit :ml}
   :yoghurt       {:label (tk "Plain yoghurt") :per [4.5 3.9] :has #{:dairy :lactose}}
   :yoghurt-lf    {:label (tk "Lactose-free yoghurt") :per [4.5 3.9] :has #{:dairy}}
   :quark         {:label (tk "Low-fat quark or skyr") :per [4.2 10.6] :has #{:dairy :lactose}}
   :quark-lf      {:label (tk "Lactose-free quark or skyr") :per [4.2 10.6] :has #{:dairy}}
   :soy-yoghurt   {:label (tk "Soy yoghurt with calcium") :per [1.1 3.9] :has #{:soy}}
   :coconut-yog   {:label (tk "Coconut yoghurt") :per [5.0 0.7] :has #{}}
   :pea-protein   {:label (tk "Pea protein powder") :per [2.0 78.0] :has #{}}
   :eggs          {:label (tk "Eggs") :per [0.3 12.6] :has #{:egg} :unit :pieces :portion 55}
   :chicken       {:label (tk "Chicken") :per [0.0 24.6] :has #{:meat}}
   :meat          {:label (tk "Lean meat") :per [0.0 20.1] :has #{:meat}}
   :salmon        {:label (tk "Salmon or another oily fish") :per [0.0 19.9] :has #{:fish}}
   :tofu          {:label (tk "Tofu") :per [2.9 14.7] :has #{:soy}}
   :chickpeas     {:label (tk "Chickpeas, cooked") :per [16.8 7.3] :has #{:starch}}
   :lentils       {:label (tk "Lentils, cooked") :per [13.5 8.8] :has #{:starch}}
   :beans         {:label (tk "Beans, cooked") :per [14.5 7.7] :has #{:starch}}
   :cheese        {:label (tk "Hard cheese") :per [0.0 26.4] :has #{:dairy}}
   :vegetables    {:label (tk "Vegetables or salad") :per [4.5 2.0] :has #{}}
   :pepper-broc   {:label (tk "Red pepper or broccoli") :per [4.5 2.0] :has #{}}
   :green-veg     {:label (tk "Green vegetables") :per [3.0 3.0] :has #{}}
   :olive-oil     {:label (tk "Olive oil") :has #{}}
   :rapeseed-oil  {:label (tk "Rapeseed oil") :has #{}}
   :linseed       {:label (tk "Ground linseed") :has #{}}
   :chia          {:label (tk "Chia seeds") :has #{}}
   :pumpkin-seeds {:label (tk "Pumpkin seeds") :has #{}}
   :nuts          {:label (tk "Nuts") :has #{:nuts}}
   :walnuts       {:label (tk "Walnuts") :has #{:nuts}}
   :avocado       {:label (tk "Avocado") :has #{}}
   :olives        {:label (tk "Olives") :has #{}}
   :red-meat      {:label (tk "Red meat now and then") :has #{:meat}}
   :fish          {:label (tk "Fish") :per [0.0 19.9] :has #{:fish}}
   :mussels       {:label (tk "Mussels") :has #{:fish}}
   :tempeh        {:label (tk "Tempeh") :has #{:soy}}
   :kale          {:label (tk "Kale") :has #{}}
   :spinach       {:label (tk "Spinach") :has #{}}
   :broccoli      {:label (tk "Broccoli") :has #{}}
   :wholegrain    {:label (tk "Wholegrain bread") :has #{:gluten :starch}}
   :mineral-water {:label (tk "Mineral water with over 300 mg calcium per litre") :has #{}}
   :iodised-salt  {:label (tk "Iodised salt") :has #{}}
   :white-rice    {:label (tk "White rice") :has #{:starch}}
   :white-bread   {:label (tk "White bread") :has #{:gluten :starch}}
   :polenta       {:label (tk "Polenta") :has #{:starch}}
   :buckwheat     {:label (tk "Buckwheat") :has #{:starch}}
   :millet        {:label (tk "Millet") :has #{:starch}}})

(defn- ruled-out
  "The tags of `foods` this athlete leaves out."
  [{:keys [way avoid]}]
  (into (:out (coach.eating/way way) #{}) (keep avoidable) avoid))

(defn allowed
  "The foods among the ids `prefs` that the athlete eats, in the same order."
  [athlete prefs]
  (let [out (ruled-out athlete)] (remove #(some out (:has (foods %))) prefs)))

(def ^:private replaces "A special kind of food, and the usual one it stands in for."
  {:oats-gf :oats :milk-lf :milk :yoghurt-lf :yoghurt})

(defn- pick [athlete & prefs] (first (allowed athlete prefs)))

(def ^:private plants? #{"mostly-plants" "vegetarian" "vegan"})
(defn- keto? [athlete] (= "keto" (:way athlete)))

;; ---------------------------------------------------------------------------
;; How much on a day

(def bands
  "Carbohydrate per kg body weight for a day (g), lowest and highest. The reviews give 3-5 for light days, 5-7 for about
  an hour, 6-10 for one to three hours and 8-12 beyond four; the limits between are the app's choice, checked against
  the energy of such a day (docs/plans/s33-plan.md)."
  {:light [3 5] :eve [5 6] :medium [5 7] :long [6 8] :long-hard [8 10] :very-long [8 10] :extreme [8 12]
   ;; the way "lower carb", on days that are neither hard nor long
   :light-low [3 4] :medium-low [4 5]})

(def very-long-min "A day with more training than this is prepared on the day before." 210)

(def ^:private gentle?
  "Kinds that burn little for their time: they never ask for more than a medium day." #{:strength :other})

(defn- total-min [sessions] (reduce + 0 (keep :min sessions)))
(defn- hard-day? [sessions] (boolean (some #(and (:hard %) (>= (or (:min %) 0) 30)) sessions)))

(defn- level*
  "0 light, 1 medium, 2 long, 3 very long: how much training a day has."
  [sessions]
  (let [m (total-min sessions)
        l (cond (> m very-long-min) 3 (>= m 90) 2 (>= m (if (hard-day? sessions) 40 50)) 1 :else 0)]
    (if (every? (comp gentle? :kind) sessions) (min l 1) l)))

(defn need
  "How much a day asks for: {:level 0-3 :eve? :band}. `sessions`: [{:kind :min :hard}] of the day; `tomorrow`: those of
  the next day. A day with little training before a very long one is an eve."
  [sessions tomorrow athlete]
  (let [l     (level* sessions)
        m     (total-min sessions)
        hard? (hard-day? sessions)
        eve?  (and (< l 2) (= 3 (level* tomorrow)))
        low?  (and (= "lower-carb" (:way athlete)) (not eve?) (not hard?))]
    {:level l :eve? eve?
     :band  (bands (case (int l)
                     0 (cond eve? :eve low? :light-low :else :light)
                     1 (if low? :medium-low :medium)
                     2 (if (and hard? (> m 180)) :long-hard :long)
                     3 (if (> m 360) :extreme :very-long)))}))

(defn- during-band
  "g carbohydrate per hour in a session of `kind` that is part of `m` minutes in a row, nil when water is enough. The
  amounts of training-principles.md; for skiing, mountain and other long days those of long hikes."
  [kind m hard?]
  (case kind
    :run  (cond (> m 300) [30 50] (> m 150) [60 90] (> m 90) [30 60])
    :ride (cond (and hard? (> m 180)) [60 90] (>= m 120) [30 60])
    :swim (when (> m 90) [30 60])
    (:strength :other) nil
    (when (> m 90) [30 50])))

(defn during
  "The sessions of a day with :per_hour, the g of carbohydrate per hour. Sessions with the same :block (a ride and the
  run after it) count as one effort."
  [sessions]
  (let [whole (update-vals (group-by :block sessions) total-min)]
    (mapv (fn [{:keys [kind block hard] :as s}]
            (assoc s :per_hour (during-band kind (if block (whole block) (or (:min s) 0)) hard)))
          sessions)))

(defn- during-g
  "[lowest highest] g of carbohydrate eaten during a day's sessions."
  [sessions]
  (reduce (fn [sum {:keys [per_hour min]}] (mapv + sum (map #(* % (/ min 60.0)) per_hour)))
          [0 0] (filter :per_hour (during sessions))))

(def ^:private least-beside "g carbohydrate per kg that the meals bring on any day, beside what a session needs." 2.2)

(defn day-carbs
  "[lowest highest] g of carbohydrate of the whole day for a body weight of `kg`. A very long day can need more than its
  band: what is eaten during it, and the meals around it."
  [band sessions kg]
  (mapv (fn [per-kg eaten] (max (* per-kg kg) (+ eaten (* least-beside kg)))) band (during-g sessions)))

(defn- middle [[a b]] (/ (+ a b) 2.0))

(defn protein-per-kg
  "g protein per kg and day: more on a day without training, when the muscles are repaired."
  [sessions]
  (if (zero? (total-min sessions)) 2.0 1.8))

;; ---------------------------------------------------------------------------
;; Meals

(defn- round-to [step x] (* step (Math/round (/ (double x) step))))
(defn- r5 [x] (round-to 5 x))
(defn- r10 [x] (round-to 10 x))

(defn- g-of "The g of `nutrient` (0 carbohydrate, 1 protein) in `g` grams of a food." [food g nutrient]
  (* g (/ (get-in foods [food :per nutrient] 0) 100.0)))

(defn- sum-of [items nutrient] (reduce + 0 (for [{:keys [food g]} items :when g] (g-of food g nutrient))))

(defn- weigh
  "g of `food` for `goal` g of a nutrient, within [lo hi], in whole portions or steps of 10 g."
  [food goal nutrient [lo hi]]
  (let [per  (/ (get-in foods [food :per nutrient]) 100.0)
        step (or (:portion (foods food)) 10)]
    (round-to step (min hi (max lo (/ goal per))))))

(def ^:private protein-portions "The least and the most g of a protein food in one meal."
  {:chicken [60 260] :meat [60 260] :fish [60 260] :eggs [55 220] :tofu [60 280] :chickpeas [100 300]
   :lentils [150 350]})

(defn- build
  "A meal's items: what it always has (`fixed`), the food [food other] for `protein-goal`, the `main` starch
  [food lo hi other] for the carbohydrate still missing of `goal`, then `extras` [food most step] (in steps of
  that many g, else in portions) while more is missing."
  [{:keys [goal protein-goal fixed protein main extras]}]
  (let [main-guess  (when main (weigh (first main) (- goal (sum-of fixed 0)) 0 (take 2 (rest main))))
        protein-min (when protein (- protein-goal (sum-of fixed 1) (if main (g-of (first main) main-guess 1) 0)))
        protein     (when protein (let [[food alt] protein]
                                    {:food food :g (weigh food protein-min 1 (protein-portions food))
                                     :alt  (when alt {:food alt :g (weigh alt protein-min 1 (protein-portions alt))})}))
        items       (cond-> (vec fixed) protein (conj protein))
        main        (when main
                      (let [[food lo hi alt] main
                            g (weigh food (- goal (sum-of items 0)) 0 [lo hi])]
                        {:food food :g g
                         :alt  (when alt {:food alt :g (weigh alt (g-of food g 0) 0 [0 900])})}))
        items       (cond->> items main (into [main]))]
    (reduce (fn [items [food most step]]
              (let [step    (or step (:portion (foods food)))
                    missing (- goal (sum-of items 0))
                    n       (min most (Math/round (/ missing (g-of food step 0))))]
                (cond-> items (pos? n) (conj {:food food :g (* n step)}))))
            items extras)))

(defn- with-amounts
  "Items for the page: {:label :amount :unit :alt {:label :amount :unit}}; without amounts when `grams?` is false."
  [items grams?]
  (letfn [(shown [food g]
            (let [{:keys [label unit portion]} (foods food)]
              (cond-> {:food (name food) :label label}
                (and grams? g) (assoc :amount (long (if portion (Math/round (/ (double g) portion)) (r10 g)))
                                      :unit (name (or unit :g))))))]
    (mapv (fn [{:keys [food g alt]}] (cond-> (shown food g) alt (assoc :alt (shown (:food alt) (:g alt))))) items)))

(defn- drink [a] (pick a :milk :milk-lf :soy-drink :oat-drink :coconut-drink))

(defn- bowl
  "A bowl of something with protein; coconut yoghurt has hardly any, so pea protein comes with it."
  [{:keys [kg] :as a}]
  (let [y (pick a :quark :quark-lf :soy-yoghurt :coconut-yog)]
    (cond-> [{:food y :g (r10 (min 200 (max 100 (* 2.5 (or kg 65)))))}]
      (= :coconut-yog y) (conj {:food :pea-protein :g 30}))))

(def ^:private shares "How the day's carbohydrate, without that during sessions, is spread."
  {:breakfast 0.26 :lunch 0.27 :snack 0.17 :dinner 0.30})

(defn- usual-meals
  "The items of breakfast, lunch, snack and dinner for `left` g of carbohydrate and `protein` g of protein."
  [a left protein]
  (let [goal  (update-vals shares #(* left %))
        jam   (pick a :bread-jam :bread-jam-gf)
        bread (pick a :bread :bread-gf)
        plant (plants? (:way a))
        ;; the first one, and another animal food in its place
        two    (fn [prefs] (let [[food other] (allowed a prefs)] [food (#{:fish :meat} other)]))
        lunch  (if plant [(pick a :tofu :eggs :chickpeas)] (two [:chicken :fish :eggs :tofu :chickpeas]))
        dinner (if plant [:lentils] (two [:meat :fish :lentils]))
        breakfast (build {:goal   (:breakfast goal)
                          :fixed  (cond-> [{:food (drink a) :g 200}]
                                    true  (into (bowl a))
                                    true  (conj (if (> (:breakfast goal) 55)
                                                  {:food :banana :g 120}
                                                  {:food :berries :g 80}))
                                    plant (conj {:food :linseed}))
                          :main   [(pick a :oats :oats-gf) 30 110]
                          :extras [[jam 4] [:juice 2 200]]})
        snack     (build {:goal (:snack goal) :fixed (bowl a)
                          :extras [[:banana 1] [jam 2] [:dried-fruit 3 30] [:juice 2 200]]})
        ;; the two big meals bring what is left of the protein
        p         (/ (- protein (sum-of breakfast 1) (sum-of snack 1)) 2)]
    {:breakfast breakfast
     :lunch     (build {:goal (:lunch goal) :protein-goal p
                        :fixed [{:food (if plant :pepper-broc :vegetables) :g 200} {:food :olive-oil}]
                        :protein lunch
                        :main [:rice 60 350 :potato] :extras [[:juice 2 200] [bread 5]]})
     :snack     snack
     :dinner    (build {:goal (:dinner goal) :protein-goal p
                        :fixed [{:food (if plant :green-veg :vegetables) :g 200} {:food :rapeseed-oil}]
                        :protein dinner
                        :main [(pick a :pasta :pasta-gf) 60 380 :potato] :extras [[bread 5] [:juice 2 200]]})}))

(defn- keto-meals
  "Named foods only: on keto the amounts of fat and vegetables follow the appetite."
  [a]
  (let [main (allowed a [:chicken :fish :eggs :tofu])
        fish (allowed a [:salmon :meat :eggs :tofu])
        egg  (pick a :eggs :tofu :chicken)
        with-other (fn [[food other]] [(cond-> {:food food} other (assoc :alt {:food other}))])
        some-items (fn [& ids] (mapv #(hash-map :food %) (allowed a ids)))]
    {:breakfast (into [{:food egg}] (some-items :cheese :avocado :spinach))
     :lunch     (into (with-other main) (some-items :vegetables :olive-oil :nuts))
     :snack     (some-items (pick a :yoghurt :yoghurt-lf :soy-yoghurt :coconut-yog) :berries :pumpkin-seeds)
     :dinner    (into (with-other fish) (some-items :green-veg :olives :rapeseed-oil))}))

(def meal-names
  {:breakfast (tk "Breakfast") :lunch (tk "Lunch") :snack (tk "Snack") :dinner (tk "Dinner")
   :after (tk "Soon after training") :during (tk "During")})

(defn- text [s & args] (cond-> {:text s} args (assoc :args (vec args))))

(def ^:private during-foods
  "What such an amount per hour can be, by its highest value; 50 without gluten too."
  {90 (tk "For example a bottle of sports drink and one or two gels.")
   60 (tk "For example a banana and half a litre of sports drink.")
   50 (tk "For example a small sandwich or a bar, and something to drink.")})

(defn- during-lines
  [athlete grams? {:keys [per_hour] :as s}]
  (let [[lo hi] per_hour
        no-gluten? (some #{"gluten"} (:avoid athlete))]
    (cond
      (nil? per_hour)
      [(text (cond (> (or (:min s) 0) 150) (tk "Take food along and eat when you feel like it.")
                   (>= (or (:min s) 0) 75) (tk "Water is enough. Take something to eat in case it gets longer.")
                   :else                   (tk "Water is enough.")))]
      (keto? athlete)
      [(text (tk "Water and salt. Take a gel along in case you run empty."))
       (text (tk "Long and hard sessions are where keto costs the most speed."))]
      :else
      (cond-> [(if grams?
                 (text (tk "{0} to {1} g of carbohydrate each hour.") lo hi)
                 (text (tk "Something with carbohydrate every hour.")))
               (text (if (and no-gluten? (= 50 hi))
                       (tk "For example rice cakes and dried fruit, and something to drink.")
                       (during-foods hi)))
               (text (tk "Start in the first half hour, before you feel hungry, and drink to your thirst."))]
        grams? (conj (text (tk "About {0} g over the whole session.") (r10 (* (middle per_hour) (/ (:min s) 60.0)))))
        (> hi 60) (conj (text (tk "Build up to this amount over a few weeks.")))
        (= "lower-carb" (:way athlete)) (conj (text (tk "Lower carb fits other meals better than this one.")))))))

(defn meals
  "The day's meals in order: [{:id :name :items}], and a row for each session, {:id \"during\" :session :lines}.
  `amounts?`: whether to say how much."
  [sessions {:keys [band]} athlete amounts?]
  (let [kg     (or (:kg athlete) 65)            ; without a weight only the kinds of food are shown
        left   (- (middle (day-carbs band sessions kg)) (middle (during-g sessions)))
        items  (if (keto? athlete) (keto-meals athlete)
                   (usual-meals athlete left (* kg (protein-per-kg sessions))))
        row    (fn [id] {:id (name id) :name (meal-names id) :items (with-amounts (items id) amounts?)})
        trained (filter #(pos? (or (:min %) 0)) sessions)
        big?   (or (>= (total-min trained) 60) (hard-day? trained))
        snack  (cond-> (row :snack) (and (seq trained) big?) (assoc :name (meal-names :after)))]
    (-> [(row :breakfast)]
        (into (for [s (during trained)]
                {:id "during" :name (meal-names :during) :session (cond-> (select-keys s [:title :kind :min])
                           (and amounts? (:per_hour s) (not (keto? athlete))) (assoc :per_hour (:per_hour s)))
                 :lines (during-lines athlete amounts? s)}))
        (into (if (and (seq trained) big?) [snack (row :lunch)] [(row :lunch) snack]))
        (conj (row :dinner)))))

;; ---------------------------------------------------------------------------
;; The day in words

(def titles {0 (tk "A normal day of eating") 1 (tk "Eat a bit more today") 2 (tk "Eat more today")
             3 (tk "Eat a lot more today")})
(def eve-title (tk "Eat a bit more, for tomorrow"))
(def later-titles "The same for a day that isn't today."
  {0 (tk "A normal day of eating") 1 (tk "Eat a bit more") 2 (tk "Eat more") 3 (tk "Eat a lot more")})
(def ^:private later-eve-title (tk "Eat a bit more, for the day after"))

(def ^:private meanings
  {0 (tk "About a quarter of your plate is pasta, rice, potatoes or bread.")
   1 (tk "About a third of your plate is pasta, rice, potatoes or bread, at every meal.")
   2 (tk "Half of your plate is pasta, rice, potatoes or bread, and you eat something soon after training.")
   3 (tk "More than half of your plate is pasta, rice, potatoes or bread. Eat during the training too, and soon after.")})
(def ^:private eve-meaning (tk "Take a bigger portion of pasta, rice or potatoes at dinner, so that you start with full stores."))
(def ^:private keto-meanings
  {0 (tk "Vegetables, a portion of protein at every meal, and enough fat to be full.")
   1 (tk "Vegetables, a portion of protein at every meal, and a bit more fat than usual.")
   2 (tk "Bigger portions of protein and fat at every meal, and something soon after training.")
   3 (tk "Clearly bigger meals with more fat, and an extra one. This is the kind of day where keto fits training least.")})

(def ^:private plates "Shares of the plate: starchy food (keto: fatty food), protein, vegetables and fruit."
  {0 [0.28 0.27 0.45] 1 [0.34 0.25 0.41] 2 [0.5 0.25 0.25] 3 [0.55 0.25 0.2]})

(defn day
  "The suggestion for one day. `sessions` and `tomorrow`: [{:kind :min :hard :title :block}]. `athlete`: {:way :avoid
  :kg :amounts?}; amounts only with a weight. The g are left out, not nil, when there are none to show."
  [sessions tomorrow {:keys [kg amounts?] :as athlete}]
  (let [{:keys [level eve? band] :as n} (need sessions tomorrow athlete)
        grams? (boolean (and kg amounts?))
        k?     (keto? athlete)
        shown  (if eve? (max 1 level) level)]
    (cond-> {:level shown :eve eve?
             :title    (if eve? eve-title (titles level))
             :later_title (if eve? later-eve-title (later-titles level))
             :meaning  (cond k? (keto-meanings shown) eve? eve-meaning :else (meanings level))
             :minutes  (total-min sessions) :tomorrow_min (total-min tomorrow)
             :sessions (mapv #(select-keys % [:title :kind :min :id]) sessions)
             :plate    (if k? [0.34 0.26 0.4] (plates shown))
             :meals    (meals sessions n athlete grams?)}
      (and grams? (not k?)) (assoc :carbs (mapv r10 (day-carbs band sessions kg)))
      grams?                (assoc :protein (r5 (* kg (protein-per-kg sessions)))))))

;; ---------------------------------------------------------------------------
;; Nutrients to look after

(defn nutrients
  "The nutrients this way of eating makes easier to miss: [{:name :foods [label] :notes [text]}], the foods without what
  the athlete leaves out."
  [{:keys [avoid] :as athlete}]
  (let [w (:way athlete)
        vegan? (= "vegan" w) veg? (= "vegetarian" w) k? (keto? athlete)
        no?   (set avoid)
        no-dairy? (or vegan? (no? "milk"))
        entry (fn [label prefs & notes]
                {:name  label
                 :foods (let [ids (allowed athlete prefs)]
                          (mapv #(:label (foods %)) (take 7 (remove (comp (set ids) replaces) ids))))
                 :notes (vec (remove nil? notes))})]
    (vec
     (remove
      nil?
      [(entry (tk "Protein") (if (plants? w)
                               [:tofu :tempeh :lentils :beans :chickpeas :eggs :yoghurt :yoghurt-lf :soy-yoghurt
                                :pea-protein]
                               [:chicken :meat :fish :eggs :yoghurt :yoghurt-lf :soy-yoghurt :tofu :lentils])
              (tk "A portion at each of four meals works better than a lot at once.")
              (when vegan? (tk "Take slightly bigger portions than with meat, and mix pulses with grains.")))
       (entry (tk "Iron") (if (plants? w)
                            [:lentils :beans :tofu :oats :oats-gf :pumpkin-seeds :nuts :spinach]
                            [:red-meat :mussels :lentils :oats :oats-gf :eggs :spinach :pumpkin-seeds])
              (tk "Eat it with peppers, citrus fruit or berries, and drink coffee and tea an hour apart.")
              (tk "Have your ferritin measured before you take any iron."))
       (cond vegan? (entry (tk "Vitamin B12") []
                           (tk "No plant food is a reliable source. You need a supplement; agree the dose with a doctor or pharmacist."))
             veg?   (entry (tk "Vitamin B12") [:eggs :milk :milk-lf :cheese]
                           (tk "If you eat little of these, have it checked.")))
       (entry (tk "Calcium") (if no-dairy?
                               [:soy-drink :oat-drink :coconut-drink :tofu :kale :broccoli :mineral-water]
                               [:milk :milk-lf :yoghurt :yoghurt-lf :cheese :kale :mineral-water])
              (when k? (tk "In one study, bone markers got worse within weeks on keto.")))
       (when (or veg? no-dairy? (no? "fish"))
         (entry (tk "Iodine") [:iodised-salt :fish :milk]
                (tk "Use iodised salt at home and bread made with it. Seaweed varies too much to count on.")))
       (when (or (plants? w) (no? "fish"))
         (entry (tk "Omega-3 fats") [:rapeseed-oil :linseed :walnuts :chia :salmon]
                (when (or vegan? veg? (no? "fish")) (tk "Algae oil is an option for the forms found in fish."))))
       (when (or vegan? veg?) (entry (tk "Zinc") [:pumpkin-seeds :oats :oats-gf :lentils :beans :wholegrain :nuts]))
       (when vegan? (entry (tk "Enough energy") [:white-rice :white-bread :juice :dried-fruit :rapeseed-oil]
                           (tk "Plant food fills you up early because of its fibre. These help on long days.")))
       (entry (tk "Vitamin D") [:salmon :eggs]
              (tk "Mostly from the sun, from spring to autumn. Drops can make sense in winter: the Swiss advice is 15 µg a day."))
       (when (#{"keto" "lower-carb"} w)
         (entry (tk "Fibre and potassium") [:vegetables :berries :avocado :nuts :pumpkin-seeds]
                (when k? (tk "The body loses more salt and water at the start."))))
       (when (no? "gluten")
         (entry (tk "Carbohydrate without gluten") [:rice :potato :polenta :millet :buckwheat :oats-gf]
                (tk "Without coeliac disease, no study shows that avoiding gluten helps athletes.")))]))))

;; ---------------------------------------------------------------------------
;; Supplements

(defn supplements
  "The supplements worth knowing about: [{:name :items [{:name :tag :text}]}], first those this way of eating asks
  for. For an athlete with `:words-only` only the one a vegan needs: the rest is for their doctor."
  [{:keys [kg amounts? words-only avoid] :as athlete}]
  (let [w      (:way athlete)
        vegan? (= "vegan" w)
        no-meat? (#{"vegan" "vegetarian"} w)
        item   (fn [label tag s & args] (assoc (apply text s args) :name label :tag tag))
        b12    (when vegan? (item (tk "Vitamin B12") (tk "needed") (tk "The one supplement a vegan can't do without. Have your level checked from time to time.")))
        group  (fn [label & items] {:name label :items (vec (remove nil? items))})]
    (if words-only
      (if b12 [(group (tk "From how you eat") b12)] [])
      [(group (tk "From how you eat")
              b12
              (when (or no-meat? (some #{"fish"} avoid))
                (item (tk "Algae oil (omega-3)") (tk "optional") (tk "Gives the omega-3 forms that plants lack. It hasn't been shown to make you faster.")))
              (when no-meat?
                (item (tk "Creatine") (tk "optional") (tk "Without meat your muscles store less. 3 to 5 g a day helps with strength and sprints. It adds about 1 kg of water, which counts when you go uphill.")))
              (item (tk "Vitamin D") (tk "in winter") (tk "15 µg a day is the Swiss advice when you get little sun. It corrects a lack, it doesn't make you faster.")))
       (group (tk "Only after a blood test")
              (item (tk "Iron") (tk "test first") (tk "Only with a proven lack and with a doctor. Too much does harm, and some people store iron without knowing it."))
              (item (tk "Calcium, zinc and others") (tk "test first") (tk "Try food first.")))
       (group (tk "For training and races, if you want")
              (item (tk "Gels and sports drink") (tk "practical") (tk "Food in a handy form for long sessions. Bread and bananas do the same job."))
              (if (and kg amounts?)
                (item (tk "Caffeine") (tk "works") (tk "About 2% faster in time trials on average. For you about {0} mg one hour before is enough to start with. Try it in training: it can make you nervous and cost you sleep.") (r10 (* 3 kg)))
                (item (tk "Caffeine") (tk "works") (tk "About 2% faster in time trials on average, from 3 mg per kg one hour before. Try it in training: it can make you nervous and cost you sleep.")))
              (item (tk "Protein powder") (tk "practical")
                    (tk "Handy when you can't eat after training. It isn't better than food."))
              (item (tk "Beetroot juice") (tk "uncertain") (tk "Helped people hold out longer in tests, but time trials didn't get faster. It does less for trained athletes."))
              (item (tk "Bicarbonate") (tk "narrow use") (tk "For very hard efforts of about 30 seconds to 12 minutes. Stomach trouble is common."))
              (item (tk "Salt") (tk "long and hot") (tk "300 to 600 mg of sodium an hour in long efforts. It doesn't protect you if you drink too much, and it hasn't been shown to stop cramps.")))
       (group (tk "Better leave out")
              (item (tk "High doses of vitamins C and E") (tk "can hold you back") (tk "They can blunt what the muscles learn from training. Fruit and vegetables don't."))
              (item (tk "Ketone drinks") (tk "not enough known")
                    (tk "There is too little good research to recommend them."))
              (item (tk "Fat burners, pre-workout mixes and muscle builders") (tk "risky")
                    (tk "The products in which banned substances are found most often.")))])))

;; ---------------------------------------------------------------------------
;; What the athlete's file says

(defn from-summary
  "The `eating` of the athlete summary, made safe: {:way :avoid :other :supplements :words-only :known?}. Everything,
  with nothing avoided, for a summary without it (from before the app knew of it); an unknown way or food is dropped."
  [{:keys [avoid other supplements words_only] :as eating}]
  (let [known (way (:way eating))]
    {:way (:id known "everything") :known? (boolean known)
     :avoid (vec (filter avoidable (distinct avoid)))
     :other (vec (remove str/blank? other)) :supplements (vec (remove str/blank? supplements))
     :words-only (true? words_only)}))
