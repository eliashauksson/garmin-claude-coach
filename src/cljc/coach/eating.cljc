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
   :berries       {:label (tk "Berries") :per [7.0 0.9] :has #{}}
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

(defn ruled-out
  "The tags of `foods` this athlete leaves out."
  [{:keys [way avoid]}]
  (into (:out (coach.eating/way way) #{}) (keep avoidable) avoid))

(defn allowed
  "The foods among the ids `prefs` that the athlete eats, in the same order."
  [athlete prefs]
  (let [out (ruled-out athlete)] (remove #(some out (:has (foods %))) prefs)))

(defn no-gluten? [athlete] (contains? (ruled-out athlete) :gluten))

(def ^:private replaces "A special kind of food, and the usual one it stands in for."
  {:oats-gf :oats :milk-lf :milk :yoghurt-lf :yoghurt})

(defn- pick [athlete & prefs] (first (allowed athlete prefs)))

(def ^:private plants? #{"mostly-plants" "vegetarian" "vegan"})
(defn keto? [athlete] (= "keto" (:way athlete)))

;; ---------------------------------------------------------------------------
;; How much on a day

(def bands
  "Carbohydrate per kg body weight for a day (g), lowest and highest. The reviews give 3-5 for light days, 5-7 for about
  an hour, 6-10 for one to three hours and 8-12 beyond four; the limits between are the app's choice, checked against
  the energy of such a day (docs/plans/s33-plan.md)."
  {:light [3 5] :eve [5 6] :medium [5 7] :long [6 8] :long-hard [8 10] :very-long [8 10] :extreme [8 12]
   ;; the two days before a race of more than 90 minutes (docs/plans/s34-plan.md)
   :race [8 10]
   ;; the way "lower carb", on days that are neither hard nor long
   :light-low [3 4] :medium-low [4 5]})

(def very-long-min "A day with more training than this is prepared on the day before." 210)

(def ^:private gentle?
  "Kinds that burn little for their time: they never ask for more than a medium day." #{:strength :other})

(defn- total-min [sessions] (reduce + 0 (keep :min sessions)))
(defn- hard-day? [sessions] (boolean (some #(and (:hard %) (>= (or (:min %) 0) 30)) sessions)))

(defn- counted-min
  "The minutes that ask for food: those of gentle kinds count as an hour at most, so that they never make a long day."
  [sessions]
  (let [{gentle true others false} (group-by (comp boolean gentle? :kind) sessions)]
    (+ (total-min others) (min 60 (total-min gentle)))))

(defn- level*
  "0 light, 1 medium, 2 long, 3 very long: how much training a day has."
  [sessions]
  (let [m (counted-min sessions)]
    (cond (> m very-long-min) 3 (>= m 90) 2 (>= m (if (hard-day? sessions) 40 50)) 1 :else 0)))

(defn need
  "How much a day asks for: {:level 0-3 :eve? :band}. `sessions`: [{:kind :min :hard}] of the day; `tomorrow`: those of
  the next day. A day with little training before a very long one is an eve. With the athlete's `:loading?` (one of the
  two days before a long race) the stores are filled, whatever the training."
  [sessions tomorrow athlete]
  (let [l     (level* sessions)
        m     (counted-min sessions)
        hard? (hard-day? sessions)
        eve?  (and (< l 2) (= 3 (level* tomorrow)))
        low?  (and (= "lower-carb" (:way athlete)) (not eve?) (not hard?))
        load? (boolean (and (:loading? athlete) (not (keto? athlete))))]
    {:level l :eve? (and eve? (not load?)) :load? load?
     :band  (bands (if load? :race (case (int l)
                     0 (cond eve? :eve low? :light-low :else :light)
                     1 (if low? :medium-low :medium)
                     2 (if (and hard? (> m 180)) :long-hard :long)
                     3 (if (> m 360) :extreme :very-long))))}))

(defn- during-band
  "g carbohydrate per hour in a session of `kind` that is part of `m` minutes in a row, nil when water is enough. The
  amounts of training-principles.md; for skiing, mountain and other long days those of long hikes."
  [kind m hard?]
  (case kind
    :run  (cond (> m 300) [30 50] (> m 150) [60 90] (> m 90) [30 60])
    :ride (cond (and hard? (>= m 150)) [60 90] (>= m 120) [30 60])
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

(defn start-g
  "Where to start in the band [low high] of g an hour for someone whose stomach is used to `used` g (nil: unknown)."
  [[lo hi] used]
  (min hi (or used lo)))

(defn- own-g
  "The g an hour of a session of `during` as its fuel plan has it (coach.fuel), when the athlete's `:used` is given."
  [athlete {:keys [per_hour]}]
  (when (and per_hour (contains? athlete :used)) (start-g per_hour (:used athlete))))

(def ^:private least-beside "g carbohydrate per kg that the meals bring on any day, beside what a session needs." 2.2)

(defn- middle [[a b]] (/ (+ a b) 2.0))

(defn day-carbs
  "[lowest highest] g of carbohydrate of the whole day for a body weight of `kg`. A very long day can need more than its
  band: what is eaten during it, the middle at most, and the meals around it."
  [band sessions kg]
  (let [[lo :as eaten] (during-g sessions)]
    (mapv (fn [per-kg g] (max (* per-kg kg) (+ g (* least-beside kg)))) band [lo (middle eaten)])))

(defn protein-per-kg
  "g protein per kg and day: more on a day without training, when the muscles are repaired."
  [sessions]
  (if (zero? (total-min sessions)) 2.0 1.8))

;; ---------------------------------------------------------------------------
;; Meals

(defn round-to [step x] (* step (Math/round (/ (double x) step))))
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
   :lentils [150 350] :beans [150 350] :cheese [30 90] :pea-protein [10 40]})

(defn- build
  "A meal's items: what it always has (`fixed`), the `protein` food for `protein-goal`, the `main` starch [food lo hi]
  for the carbohydrate still missing of `goal`, then `extras` [food most step] (in steps of that many g, else in
  portions) while more is missing. Beans and the like bring at most 60% of the starch, so that they don't push the main
  one off the plate. `side`: a second protein food, for when the first one's biggest portion leaves 10 g
  or more missing."
  [{:keys [goal protein-goal fixed protein side main extras]}]
  (let [[starch & limits] main
        [least most]      (protein-portions protein)
        starchy           (get-in foods [protein :per 0] 0)
        most  (if (> starchy 10) (max least (min most (/ (* 60 (- goal (sum-of fixed 0))) starchy))) most)
        grams (fn [items] (weigh starch (- goal (sum-of items 0)) 0 limits))
        guess (if main (g-of starch (grams fixed) 1) 0)
        items (cond-> (vec fixed)
                protein (conj {:food protein :g 
                                               (weigh protein (- protein-goal (sum-of fixed 1) guess) 1 [least most])}))
        items (cond->> items main (into [{:food starch :g (grams items)}]))
        short (if side (- protein-goal (sum-of items 1)) 0)
        items (cond-> items
                (>= short 10) (conj {:food side :g (weigh side short 1 (protein-portions side))}))]
    (reduce (fn [items [food most step]]
              (let [step    (or step (:portion (foods food)))
                    missing (- goal (sum-of items 0))
                    n       (min most (Math/round (/ missing (g-of food step 0))))]
                (cond-> items (pos? n) (conj {:food food :g (* n step)}))))
            items extras)))

(defn- with-amounts
  "Items for the page: {:food :label :amount :unit}; without amounts when `grams?` is false."
  [items grams?]
  (mapv (fn [{:keys [food g]}]
          (let [{:keys [label unit portion]} (foods food)]
            (cond-> {:food (name food) :label label}
              (and grams? g) (assoc :amount (long (if portion (Math/round (/ (double g) portion)) (r10 g)))
                                    :unit (name (or unit :g))))))
        items))

(defn- drink [a] (pick a :milk :milk-lf :soy-drink :oat-drink :coconut-drink))

(defn- bowl
  "A bowl of something with protein, a bigger one where it has less; coconut yoghurt has hardly any, so pea protein
  comes with it."
  [{:keys [kg] :as a}]
  (let [y             (pick a :quark :quark-lf :soy-yoghurt :coconut-yog)
        [per-kg most] (if (= :soy-yoghurt y) [3.5 300] [2.5 200])]
    (cond-> [{:food y :g (r10 (min most (max 100 (* per-kg (or kg 65)))))}]
      (= :coconut-yog y) (conj {:food :pea-protein :g 30}))))

(def ^:private shares
  "How the day's carbohydrate, without that during sessions, is spread: more before and after the training, and at
  dinner before a very long day. The app's own choice; the total of the day counts more."
  {:rest {:breakfast 0.26 :lunch 0.27 :snack 0.17 :dinner 0.30}
   :am   {:breakfast 0.28 :lunch 0.26 :snack 0.22 :dinner 0.24}
   :pm   {:breakfast 0.23 :lunch 0.29 :snack 0.22 :dinner 0.26}
   :eve  {:breakfast 0.23 :lunch 0.25 :snack 0.15 :dinner 0.37}})

(defn- usual-meals
  "The ideas for breakfast, lunch, snack and dinner, each a list of items (one
  that doesn't suit the athlete repeats the first), for `left` g of carbohydrate and `protein` g
  of protein spread by `share`. The ideas for one meal bring about the same, so that any can be
  swapped. The first ones, the second ones and so on make a day without the same starch at two big meals."
  [a left protein share]
  (let [goal  (update-vals share #(* left %))
        jam   (pick a :bread-jam :bread-jam-gf)
        bread (pick a :bread :bread-gf)
        plant (plants? (:way a))
        veg   (if plant :pepper-broc :vegetables)
        green (if plant :green-veg :vegetables)
        fruit (if (> (:breakfast goal) 55) {:food :banana :g 120} {:food :berries :g 80})
        more  [[jam 4] [:juice 2 200]]
        oats  (build {:goal   (:breakfast goal)
                      :fixed  (cond-> (into [{:food (drink a) :g 200}] (bowl a))
                                true  (conj fruit)
                                plant (conj {:food :linseed}))
                      :main   [(pick a :oats :oats-gf) 30 110]
                      :extras more})
        yoghurt (build {:goal   (:snack goal) :fixed (bowl a)
                        :extras [[:banana 1] [jam 2] [:dried-fruit 3 30] [:juice 2 200]]})
        morning (sum-of oats 1)
        between (sum-of yoghurt 1)
        ;; the two big meals bring what is left of the protein
        p       (/ (- protein morning between) 2)
        sides   (allowed a (if plant [:cheese :tofu :pea-protein] [:chicken :fish :cheese :tofu :pea-protein]))
        plate   (fn [meal starch lo hi protein-food & fixed]
                  (build {:goal (meal goal) :protein-goal p :protein protein-food :main [starch lo hi]
                          :side (first (remove #{protein-food} sides))
                          :fixed fixed :extras [[:juice 2 200] [bread 5]]}))
        salad   {:food veg :g 200}
        greens  {:food green :g 200}
        olive   {:food :olive-oil}
        rape    {:food :rapeseed-oil}]
    {:breakfast [oats
                 (if-let [food (pick a :eggs :cheese :tofu)]
                   (build {:goal (:breakfast goal) :protein-goal morning :fixed [fruit]
                           :protein food :main [bread 50 200] :extras more})
                   oats)
                 (build {:goal (:breakfast goal) :fixed (into [{:food (drink a) :g 200} fruit] (bowl a))
                         :main [:rice 60 250] :extras [[:dried-fruit 2 30] [:juice 2 200] [jam 4]]})]
     :lunch     [(plate :lunch :potato 100 600 (pick a :eggs :cheese :chicken :tofu :chickpeas) greens rape)
                 (plate :lunch :rice 60 350
                        (if plant (pick a :tofu :eggs :chickpeas) (pick a :chicken :fish :eggs :tofu :chickpeas))
                        salad olive)
                 (plate :lunch bread 50 250 (pick a :fish :cheese :eggs :tofu :chickpeas) salad olive)]
     :snack     [yoghurt
                 (let [food (pick a :cheese :eggs :tofu)]
                   (build {:goal (:snack goal) :protein-goal between :protein food
                           :fixed (when-not food (conj (bowl a) {:food :berries :g 80}))
                           :main [bread 50 150] :extras [[:banana 1] [:juice 2 200] [:dried-fruit 3 30]]}))]
     :dinner    [(plate :dinner :rice 60 350 :beans salad rape)
                 (plate :dinner (pick a :pasta :pasta-gf) 60 380 (if plant :lentils (pick a :meat :fish :lentils))
                        greens rape)
                 (plate :dinner :potato 100 600 (pick a :fish :tofu :eggs :cheese :beans) greens olive)]}))

(defn- keto-meals
  "The ideas on keto, named foods only: the amounts of fat and vegetables follow the appetite."
  [a]
  (let [idea (fn [proteins & others]
               (when-let [food (apply pick a proteins)]
                 (mapv #(hash-map :food %) (distinct (cons food (allowed a others))))))
        bowl [:yoghurt :yoghurt-lf :soy-yoghurt :coconut-yog]
        ideas (fn [& all] (vec (distinct (remove nil? all))))]
    {:breakfast (ideas (idea [:eggs :tofu :chicken] :cheese :avocado :spinach)
                       (idea bowl :berries :nuts :chia))
     :lunch     (ideas (idea [:chicken :fish :eggs :tofu] :vegetables :olive-oil :nuts)
                       (idea [:salmon :cheese :tofu] :avocado :green-veg :rapeseed-oil))
     :snack     (ideas (idea bowl :berries :pumpkin-seeds)
                       (idea [:cheese :eggs :nuts] :olives :vegetables))
     :dinner    (ideas (idea [:salmon :eggs :tofu] :green-veg :olives :rapeseed-oil)
                       (idea [:meat :eggs :tofu] :vegetables :avocado :olive-oil))}))

(def ^:private usual-size "A meal's size beside a main meal, for judging its carbohydrate."
  {:breakfast 1.0 :lunch 1.0 :snack 0.65 :dinner 1.0})

(defn- carb-level
  "0 low, 1 medium, 2 high: how much carbohydrate the `ideas` for a meal bring on average for the body weight. On a rest
  day a main meal has about 1.1 g per kg, on a long day about 1.8. The limits are the app's own choice."
  [id ideas kg]
  (let [per-kg (/ (reduce + (map #(sum-of % 0) ideas)) (count ideas) (* kg (usual-size id)))]
    (cond (< per-kg 1.25) 0 (< per-kg 1.75) 1 :else 2)))

(def meal-names
  {:breakfast (tk "Breakfast") :lunch (tk "Lunch") :snack (tk "Snack") :dinner (tk "Dinner")
   :after (tk "Soon after training") :during (tk "During")})

(defn text [s & args] (cond-> {:text s} args (assoc :args (vec args))))

(def ^:private during-foods
  "What such an amount per hour can be, by its highest value; 50 without gluten too."
  {90 (tk "For example a bottle of sports drink and one or two gels.")
   60 (tk "For example a banana and half a litre of sports drink.")
   50 (tk "For example a small sandwich or a bar, and something to drink.")})

(defn- during-lines
  [athlete grams? {:keys [per_hour] :as s}]
  (let [[lo hi] per_hour
        g     (own-g athlete s)
        most  (if g (first (filter #(<= g %) [50 60 90])) hi)
        each  (* (or g (middle (or per_hour [0 0]))) (/ (or (:min s) 0) 60.0))]
    (cond
      (:pending athlete)
      [(text (tk "What to eat and drink during it follows once the coach has read your athlete information."))]
      (:words-only athlete)
      [(text (tk "Agree with your doctor or dietitian what to eat and drink during it."))]
      (nil? per_hour)
      [(text (cond (> (or (:min s) 0) 150) (tk "Take food along and eat when you feel like it.")
                   (>= (or (:min s) 0) 75) (tk "Water is enough. Take something to eat in case it gets longer.")
                   :else                   (tk "Water is enough.")))]
      (keto? athlete)
      [(text (tk "Water and salt. Take a gel along in case you run empty."))]
      (:parts s)
      [(text (tk "What to eat and drink in each part of the race is in its fuel and drink plan."))]
      :else
      (cond-> [(cond (not grams?) (text (tk "Something with carbohydrate every hour."))
                     g            (text (tk "{0} g of carbohydrate each hour.") g)
                     :else        (text (tk "{0} to {1} g of carbohydrate each hour.") lo hi))
               (text (if (and (no-gluten? athlete) (= 50 most))
                       (tk "For example rice cakes and dried fruit, and something to drink.")
                       (during-foods most)))
               (text (tk "Start in the first half hour, before you feel hungry, and drink to your thirst."))]
        grams? (conj (text (tk "About {0} g over the whole session.") (r10 each)))
        (and (> hi 60) (nil? (:used athlete))) (conj (text (tk "Build up to this amount over a few weeks.")))
        (= "lower-carb" (:way athlete)) (conj (text (tk "Lower carb fits other meals better than this one.")))))))

(defn meals
  "The day's meals in order: [{:id :name :carb :target :ideas [items]}], and a row for each session, {:id \"during\"
  :session :lines}. `:target`: the g its first idea brings, for coach.recipes. `amounts?`: whether to say how
  much. A session's `:slot` (\"AM\", \"PM\") gives its place among the meals."
  [sessions {:keys [band eve?]} athlete amounts?]
  (let [kg      (or (:kg athlete) 65)            ; without a weight only the kinds of food are shown
        k?      (keto? athlete)
        trained (filter #(pos? (or (:min %) 0)) sessions)
        big?    (and (seq trained) (or (>= (total-min trained) 60) (hard-day? trained)))
        pm?     #(= "PM" (:slot %))
        late?   (and big? (pm? (apply max-key :min trained)))  ; the main session is in the afternoon
        eaten   (transduce (map #(* (or (own-g athlete %) (middle (or (:per_hour %) [0 0]))) (/ (or (:min %) 0) 60.0)))
                           + 0 (during sessions))
        left    (max (- (middle (day-carbs band sessions kg)) eaten) (* least-beside kg))
        protein (* kg (protein-per-kg sessions))
        ideas   (if k? (keto-meals athlete)
                    (usual-meals athlete left protein
                                 (shares (cond eve? :eve (not big?) :rest late? :pm :else :am))))
        target  (fn [items]
                  (if k? {:protein (r5 (/ protein 4.0))} ; the day's, spread over its four meals
                      {:carbs (r5 (sum-of items 0)) :protein (r5 (sum-of items 1))}))
        row     (fn [id]
                  (let [all (distinct (ideas id))]
                    (cond-> {:id (name id) :name (meal-names id) :ideas (mapv #(with-amounts % amounts?) all)}
                      (not k?) (assoc :carb (carb-level id all kg))
                      amounts? (assoc :target (target (first all))))))
        snack   (cond-> (row :snack) big? (assoc :name (meal-names :after)))
        in-it   (fn [s] {:id "during" :name (meal-names :during)
                         :session (cond-> (select-keys s [:title :kind :min :id])
                                    ;; its page has a fuel plan (coach.fuel) until it is done
                                    (and (:id s) (:per_hour s) (not (:recorded s))) (assoc :plan true)
                                    (and amounts? (:per_hour s) (not k?) (not (:parts s)))
                                    (assoc :per_hour (if-let [g (own-g athlete s)] [g g] (:per_hour s))))
                         :lines (during-lines athlete amounts? s)})
        [am pm] (map (fn [these?] (map in-it (filter these? (during trained)))) [(complement pm?) pm?])]
    (vec (concat [(row :breakfast)] am (when (and big? (not late?)) [snack])
                 [(row :lunch)] pm (when (or (not big?) late?) [snack])
                 [(row :dinner)]))))

;; ---------------------------------------------------------------------------
;; The day in words

(def titles {0 (tk "A normal day of eating") 1 (tk "Eat a bit more today") 2 (tk "Eat more today")
             3 (tk "Eat a lot more today")})
(def eve-title (tk "Eat a bit more, for tomorrow"))
(def later-titles "The same for a day that isn't today."
  {0 (tk "A normal day of eating") 1 (tk "Eat a bit more") 2 (tk "Eat more") 3 (tk "Eat a lot more")})
(def ^:private later-eve-title (tk "Eat a bit more, for the day after"))

(def ^:private load-title (tk "Eat a lot more, for your race"))
(def ^:private load-meaning
  (tk "Fill your stores for the race: rice, pasta, white bread and juice in many small meals, with little fibre and fat. Stop where it is still comfortable."))

(def ^:private load-meaning-no-gluten
  (tk "Fill your stores for the race: rice, potatoes and juice in many small meals, with little fibre and fat. Stop where it is still comfortable."))

(def ^:private meanings
  {0 (tk "About a quarter of your plate is pasta, rice, potatoes or bread.")
   1 (tk "About a third of your plate is pasta, rice, potatoes or bread, at every meal.")
   2 (tk "Half of your plate is pasta, rice, potatoes or bread, and you eat something soon after training.")
   3 (tk "More than half of your plate is pasta, rice, potatoes or bread. Eat during the training too, and soon after.")})
(def ^:private eve-meaning (tk "Take a bigger portion of pasta, rice or potatoes at dinner, so that you start with full stores."))
(def ^:private keto-meanings
  {0 (tk "Vegetables, a portion of protein at every meal, and enough fat to be full.")
   1 (tk "Vegetables, a portion of protein at every meal, and a bit more fat than usual.")
   2 (tk "Bigger portions of protein and fat at every meal, and something soon after training. Keto costs the most speed in long and hard sessions.")
   3 (tk "Clearly bigger meals with more fat, and an extra one. This is the kind of day where keto fits training least.")})

(def ^:private plates "Shares of the plate: starchy food (keto: fatty food), protein, vegetables and fruit."
  {0 [0.28 0.27 0.45] 1 [0.34 0.25 0.41] 2 [0.5 0.25 0.25] 3 [0.55 0.25 0.2]})

(defn day
  "The suggestion for one day. `sessions` and `tomorrow`: [{:kind :min :hard :title :block :slot}]. `athlete`: {:way
  :avoid :kg :amounts?}; amounts only with a weight. The g are left out, not nil, when there are none to show."
  [sessions tomorrow {:keys [kg amounts?] :as athlete}]
  (let [{:keys [level eve? load? band] :as n} (need sessions tomorrow athlete)
        grams? (boolean (and kg amounts?))
        k?     (keto? athlete)
        shown  (cond load? 3 eve? (max 1 level) :else level)]
    (cond-> {:level shown :eve eve? :loading load?
             :title    (cond load? load-title eve? eve-title :else (titles level))
             :later_title (cond load? load-title eve? later-eve-title :else (later-titles level))
             :meaning  (cond k?    (keto-meanings shown)
                             load? (if (no-gluten? athlete) load-meaning-no-gluten load-meaning)
                             eve?  eve-meaning
                             :else (meanings level))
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
  [{:keys [avoid words-only] :as athlete}]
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
              (if words-only
                (tk "Mostly from the sun, from spring to autumn.")
                (tk "Mostly from the sun, from spring to autumn. Drops can make sense in winter: the Swiss advice is 15 µg a day.")))
       (when (#{"keto" "lower-carb"} w)
         (entry (tk "Fibre and potassium") [:vegetables :berries :avocado :nuts :pumpkin-seeds]
                (when k? (tk "The body loses more salt and water at the start."))))
       (when (no? "gluten")
         (entry (tk "Carbohydrate without gluten") [:rice :potato :polenta :millet :buckwheat :oats-gf]
                (tk "Without coeliac disease, no study shows that avoiding gluten helps athletes.")))]))))

;; ---------------------------------------------------------------------------
;; Supplements

(def ^:private race-soon-days "Caffeine is named this many days before a race, so that there is time to try it." 14)

(defn supplements
  "The few supplements that research supports for this athlete now: [{:name :tag :text :source}], none when nothing
  fits. `days`: the sessions of each of the coming days. `month`: 1 to 12. `race-in`: days to the race, or nil. An
  athlete with `:words-only` gets only the one a vegan needs: the rest is for their doctor. Everything else that was
  looked at, and why it isn't named, is in docs/research/eating.md."
  [{:keys [kg amounts? words-only] :as athlete} {:keys [days month race-in]}]
  (let [w     (:way athlete)
        item  (fn [label tag source s & args] (assoc (apply text s args) :name label :tag tag :source source))
        long? (some (fn [{:keys [kind per_hour]}] (and per_hour (#{:run :ride :swim} kind))) (mapcat during days))
        race? (and race-in (<= 0 race-in race-soon-days))]
    (vec
     (remove
      nil?
      (flatten
       [(when (= "vegan" w)
         (item (tk "Vitamin B12") (tk "needed") "https://www.sge-ssn.ch/media/Merkblatt-Vegane-Ernaehrung-2021.pdf"
               (tk "The one supplement a vegan can't do without. Have your level checked from time to time.")))
       (when-not words-only
         (list
          (when (and long? (not (keto? athlete)))
            (item (tk "Gels or sports drink") (tk "for your long sessions")
                  "https://pmc.ncbi.nlm.nih.gov/articles/PMC9734239"
                  (tk "You have a long session in the next seven days. This is carbohydrate in a handy form; bread and bananas do the same job.")))
          (when (and (#{"vegan" "vegetarian"} w) (some (comp #{:strength} :kind) (mapcat identity days)))
            (item (tk "Creatine") (tk "for your strength training") "https://pmc.ncbi.nlm.nih.gov/articles/PMC10132248/"
                  (if amounts?
                    (tk "Without meat your muscles store less. 3 to 5 g a day helps with strength and sprints. It adds about 1 kg of water, which counts when you go uphill.")
                    (tk "Without meat your muscles store less. A little each day helps with strength and sprints. It adds about 1 kg of water, which counts when you go uphill."))))
          (when race?
            (if (and kg amounts?)
              (item (tk "Caffeine") (tk "for your race") "https://pubmed.ncbi.nlm.nih.gov/29876876/"
                    (tk "About 2% faster in time trials on average. For you about {0} mg one hour before is enough to start with. Try it in training: it can make you nervous and cost you sleep.") (r10 (* 3 kg)))
              (item (tk "Caffeine") (tk "for your race") "https://pubmed.ncbi.nlm.nih.gov/29876876/"
                    (tk "About 2% faster in time trials on average, from 3 mg per kg one hour before. Try it in training: it can make you nervous and cost you sleep."))))
          (when (or (<= month 3) (>= month 10))
            (item (tk "Vitamin D") (tk "in winter") "https://www.sge-ssn.ch/media/mx0crxpd/vitamin-d-2026.pdf"
                  (tk "15 µg a day is the Swiss advice when you get little sun. It corrects a lack, it doesn't make you faster.")))))])))))

;; ---------------------------------------------------------------------------
;; What the athlete's file says

(def fuel-kinds "What an own fuel can be." ["drink" "gel" "chews" "bar" "fruit" "bread" "salty" "other"])
(def fuel-times ["before" "during" "after"])
(def fuel-sports ["run" "ride" "swim" "mountain"])
(def fuel-ids "The app's own suggestions (`coach.fuel/suggestions`) the file can say the athlete doesn't want."
  ["sports-drink" "gel" "chews" "bar" "banana" "bread-jam" "rice-cakes" "dried-fruit" "potatoes"])

(defn- safe-fuel
  "An own fuel of the summary, made safe, nil without a name. :g is nil when nobody gave it."
  [{:keys [carbs_g] :as fuel}]
  (when-not (str/blank? (:name fuel))
    {:name   (str/trim (:name fuel))
     :times  (set (filter (set fuel-times) (:when fuel)))
     :kind   (or ((set fuel-kinds) (:kind fuel)) "other")
     :sports (set (filter (set fuel-sports) (:sports fuel)))
     :g      (when (and (number? carbs_g) (<= 0 carbs_g 200)) carbs_g)
     :contains (vec (filter avoidable (:contains fuel)))}))

(defn from-summary
  "The `eating` of the athlete summary, made safe: {:way :avoid :other :supplements :words-only :pending :known? :fuels
  :fuel-avoid}.
  Everything, with nothing avoided, for one without it; an unknown way or food is dropped. While it is `pending` (Claude
  hasn't read the athlete's current file), nobody knows of a new illness or allergy: then `:words-only` holds too."
  [{:keys [avoid other supplements words_only pending fuels fuel_avoid] :as eating}]
  (let [known (way (:way eating))]
    {:way (:id known "everything") :known? (boolean known)
     :avoid (vec (filter avoidable (distinct avoid)))
     :fuels (vec (keep safe-fuel fuels)) :fuel-avoid (vec (filter (set fuel-ids) fuel_avoid))
     :other (vec (remove str/blank? other)) :supplements (vec (remove str/blank? supplements))
     :pending (true? pending) :words-only (boolean (or (true? words_only) (true? pending)))}))
