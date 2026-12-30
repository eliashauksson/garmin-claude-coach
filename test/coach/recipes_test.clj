(ns coach.recipes-test
  "coach.recipes: the sums worked out again from food values typed in here by hand, the foods and the words of the steps
  from a second list, in all three languages."
  (:require [clojure.set :as set]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.eating :as eating]
            [coach.i18n :as i18n]
            [coach.recipes :as recipes]))

(def values
  "g carbohydrate and protein in 100 g, from the Swiss Food Composition Database 7.1."
  {:oats [59.5 13.5] :rice [78 7.4] :pasta [70.5 12.6] :potato [15.6 2] :polenta [73.8 8.8] :quinoa [58.2 13.3]
   :millet [68.8 10.6] :buckwheat-flour [65.4 12] :bread [44.6 9.2] :red-lentils [41.8 27] :chickpeas [16.8 7.3]
   :beans [14.5 7.7] :tofu [2.9 14.7] :eggs [0.3 12.6] :chicken [0 24.6] :mince [0 21.6] :beef [0 22.2]
   :salmon [0 19.9] :smoked-salmon [0 23.2] :cod [0 18.1] :cheese [0 26.4] :milk [4.8 3.2] :soy-drink [1.5 3.6]
   :oat-drink [7.8 0.5] :coconut-drink [2.8 0.4] :soy-yoghurt [1.1 3.9] :coconut-yog [5 0.7] :quark [4.2 10.6]
   :pea-protein [2 78] :banana [19.7 1.1] :apple [11.6 0.3] :berries [7 0.9] :dates [64.7 2.4] :spinach [1.3 2.6]
   :broccoli [3.2 3.6] :kale [2.5 4.3] :pepper [5.9 0.9] :carrots [7.6 0.6] :leek [4 2] :onion [6.3 1.1]
   :courgette [1.8 1.2] :cucumber [1.8 0.7] :mushrooms [1.1 3.7] :peas [10.8 5.3] :sweetcorn [18.2 3]
   :tomatoes [3.8 1.1] :avocado [1.2 1.6] :olives [0 0] :coconut-milk [3.1 2.4] :linseed [3.6 21.3] :chia [1.8 21.4]
   :walnuts [6.9 15.7] :pumpkin-seeds [4.7 35.6] :rapeseed-oil [0 0] :olive-oil [0 0] :juice [9.6 0.6]})

(def minerals
  "mg iron, mg calcium, µg vitamin B12, mg zinc and g omega-3 (ALA) in 100 g, taken from the database's Excel file by a
  script, not from the code. A value below what can be measured is 0."
  {:apple [0.1 5.3 0 0.1 0.03] :avocado [0.5 15 0 0.5 0.05] :banana [0.2 5.1 0 0.1 0.03]
   :beans [2 45 0 1.1 0.14] :beef [1.4 4.2 1.18 3.5 0.02] :berries [0.3 20 0 0.1 0.1]
   :bread [1.5 29 0.03 1.2 0.05] :broccoli [0.9 46 0 0.5 0.06] :buckwheat-flour [2.3 15 0 1.4 0]
   :carrots [0.1 29 0 0.2 0.01] :cheese [0.4 900 1.45 4.2 0.24] :chia [6.5 550 0 5.1 19.25]
   :chicken [0.3 3.3 0.29 0.5 0.01] :chickpeas [1.9 44 0 0.9 0.05] :coconut-drink [0.1 120 0.37 0 0]
   :coconut-milk [3.3 18 0 0.6 0] :coconut-yog [0 5 0 0.1 0] :cod [0.2 13 1.4 0.4 0]
   :courgette [0.4 19 0 0.3 0.06] :cucumber [0.2 16 0 0.1 0.01] :dates [2.2 68 0 0.4 0]
   :eggs [1.8 48 1.31 1.2 0.06] :juice [0.1 8 0 0 0] :kale [1.4 240 0 0.7 0.36] :leek [0.3 25 0 0.2 0.03]
   :linseed [6.3 240 0 4.3 21] :milk [0 120 0.22 0.4 0.02] :millet [6.9 9.5 0 2.9 0.13]
   :mince [2 5 1.41 4.4 0.06] :mushrooms [1 7 0 0.5 0] :oat-drink [0 110 0.25 0 0.01] :oats [3.5 54 0 3.2 0.08]
   :olive-oil [0.1 0 0 0 0.65] :onion [0.2 20 0 0.2 0] :pasta [1.5 22 0 1.5 0] :peas [1.8 36 0 0.8 0.06]
   :pepper [0.3 6.6 0 0.1 0.02] :polenta [1 4 0 0.4 0.01] :potato [0.3 5.1 0 0.2 0]
   :pumpkin-seeds [8.2 63 0 5 0.1] :quark [0 110 0.42 0.5 0] :quinoa [3.6 41 0 2.9 0.26]
   :rapeseed-oil [0 0 0 0 8.54] :red-lentils [5.6 33 0 3 0.12] :rice [0.2 5.8 0 1.1 0.01]
   :salmon [0.4 12 6.9 0.4 0.95] :smoked-salmon [0 10 4.3 0.4 0.46] :soy-drink [0.5 120 0.28 0.3 0.13]
   :soy-yoghurt [0.4 120 0.38 0.3 0.13] :spinach [1.8 100 0 0.6 0.29] :sweetcorn [0.6 4 0 0.5 0.02]
   :tofu [2 220 0 1.2 0.55] :tomatoes [0.6 11 0 0.1 0] :walnuts [2.6 78 0 2.7 7.5]})

(def usual-kind {:oats-gf :oats :pasta-gf :pasta :bread-gf :bread :milk-lf :milk :quark-lf :quark})

(defn- sums "[carbohydrate protein] of [[food g]]." [items]
  (reduce (fn [sum [food g]] (mapv + sum (map #(* g 0.01 %) (values (usual-kind food food))))) [0 0] items))

(def avoided (into [[]] (map vector (sort (keys eating/avoidable)))))
(def ways (map :id eating/ways))

(def days
  {:rest [[] []] :hour [[{:kind :run :min 60}] []] :long [[{:kind :run :min 120}] []]
   :very-long [[{:kind :ride :min 240}] []] :eve [[] [{:kind :ride :min 300}]] :before-a-race [[] [] true]})

(def water "g of water that 1 g takes up in the pan: dry foods get about 2.5 times as heavy, polenta 4."
  {:rice 1.6 :pasta 1.4 :pasta-gf 1.4 :quinoa 1.6 :red-lentils 1.6 :polenta 3})

(defn- plate "g on the plate; what cooks in milk takes up the milk." [items]
  (let [drink (reduce + 0 (for [[food g] items :when (#{:milk :milk-lf :soy-drink :oat-drink :coconut-drink} food)] g))
        taken (reduce + 0 (for [[food g] items] (* g (water food 0))))]
    (+ (reduce + (map second items)) (max 0 (- taken drink)))))

(def portions
  "Every recipe for every athlete and kind of day: the g it brings beside those the meal asks for."
  (delay
    (vec (for [kg [50 70 90] way ways avoid avoided [day [sessions tomorrow loading?]] days
               :let [me {:way way :avoid avoid :kg kg :amounts? true :loading? loading?}]
               {:keys [id target]} (:meals (eating/day sessions tomorrow me))
               :when (#{"breakfast" "lunch" "dinner"} id)
               r (recipes/for-meal id me {} 0)
               :let [{:keys [items side]} (recipes/portion me id r target)]]
           {:case [kg way avoid day id (:id r)] :target target :items items :side side
            :sums (sums (concat items side)) :plate (plate items)}))))

(deftest a-recipe-brings-what-the-meal-asks-for
  (is (< 20000 (count @portions)))
  (let [off  (fn [{:keys [target sums]}] (abs (- (first sums) (:carbs target))))
        with (filter #(get-in % [:target :carbs]) @portions)
        near (filter #(<= (off %) (max 10 (* 0.1 (get-in % [:target :carbs])))) with)]
    (is (< 0.98 (/ (count near) (count with))) "carbohydrate within 10%, or 10 g of a small meal")
    (is (= [] (take 3 (remove #(<= (off %) 25) with))) "and never far off"))
  (is (= [] (take 3 (remove (fn [{:keys [target sums]}] (<= -10 (- (second sums) (:protein target)) 25)) @portions)))
      "protein: at most 10 g missing; more does no harm")
  (is (= [] (take 3 (remove #(<= (:plate %) 900) @portions))) "a plate that a person can eat"))

(deftest the-food-values
  (doseq [[food {:keys [per]}] recipes/foods :when per
          :let [known (usual-kind food food)]
          ;; pea protein isn't in the database, and olives count as nothing
          :when (not (#{:pea-protein :olives} food))]
    (is (= (map double (values known)) (map double (take 2 per))) (str food))
    (is (every? true? (map #(<= (abs (- %1 %2)) 0.05) (minerals known) (drop 2 per))) (str food)))
  (testing "the examples of the Eating page have the same"
    (doseq [[food {:keys [per]}] eating/foods
            :let [here (:per (recipes/foods food))]
            :when (and per here (not (#{:rice :pasta :pasta-gf} food)))] ; cooked there, dry here
      (is (= (map double per) (map double (take 2 here))) (str food)))))

(deftest what-the-kitchen-can-weigh
  (doseq [[food g] (distinct (mapcat (juxt identity) (mapcat #(concat (:items %) (:side %)) @portions)))
          :let [{:keys [portion unit]} (recipes/foods food)]]
    (is (pos? g) food)
    (is (zero? (mod g (or portion 5))) (str food " " g))
    (when (#{:slices :pieces} unit) (is portion food))))

(deftest nobody-gets-what-they-leave-out
  (let [meat      #{:chicken :mince :beef}
        forbidden {"gluten" #{:oats :pasta :bread :oat-drink :soy-sauce} "lactose" #{:milk :quark}
                   "milk"   #{:milk :milk-lf :quark :quark-lf :cheese}
                   "soy"    #{:tofu :soy-drink :soy-yoghurt :soy-sauce :soy-sauce-gf} "nuts" #{:walnuts}
                   "eggs"   #{:eggs} "fish" #{:salmon :smoked-salmon :cod}
                   ;; ways of eating
                   "vegan"  #{:milk :milk-lf :quark :quark-lf :cheese :eggs :chicken :mince :beef :salmon :smoked-salmon
                              :cod}
                   "vegetarian" #{:chicken :mince :beef :salmon :smoked-salmon :cod}
                   "keto"   #{:oats :oats-gf :rice :pasta :pasta-gf :potato :polenta :quinoa :millet :bread :bread-gf
                              :beans :chickpeas :red-lentils :buckwheat-flour :juice :banana :oat-drink}}]
    (doseq [{:keys [items side] [_ way avoid _ meal id] :case} @portions
            :let [me     {:way way :avoid avoid}
                  season (:season (recipes/fitted me (recipes/recipe id)))
                  no     (into (if (= "fish" way) meat (forbidden way #{})) (mapcat forbidden) avoid)
                  bad    (set/intersection no (set (concat (map first items) (map first side) season)))]]
      (when (seq bad) (is (= #{} bad) (str way avoid meal id)))))
  (testing "two things at once"
    (doseq [r (recipes/for-meal "dinner" {:way "vegan" :avoid ["gluten" "soy"]} {} 0)]
      (is (not-any? #{:pasta :bread :tofu :soy-sauce :soy-sauce-gf}
                    (concat [(:starch r) (:protein r)] (map first (:fixed r)) (:season r))) (:id r)))))

(deftest enough-to-choose-from
  (is (= 36 (count recipes/recipes) (count (set (map :id recipes/recipes)))))
  (doseq [way ways avoid avoided meal ["breakfast" "lunch" "dinner"]]
    (is (<= 4 (count (recipes/for-meal meal {:way way :avoid avoid} {} 0))) (str way avoid meal))))

(deftest the-order-of-the-recipes
  (let [me  {:way "everything" :avoid []}
        ids (fn [meal marks turn & [who]] (map :id (recipes/for-meal meal (or who me) marks turn)))]
    (is (= (set (ids "lunch" {} 0)) (set (ids "lunch" {} 5))))
    (is (= (rest (ids "lunch" {} 3)) (butlast (ids "lunch" {} 4))) "the next one each day")
    (doseq [turn (range 40)]
      (is (not= (first (ids "lunch" {} turn)) (first (ids "dinner" {} turn)))))
    (testing "favourites first, what they don't want never"
      (let [marks {"tortilla" "favourite" "tofu-rice" "hidden"}]
        (doseq [turn (range 20)]
          (is (= "tortilla" (first (ids "dinner" marks turn))))
          (is (not-any? #{"tofu-rice"} (ids "dinner" marks turn))))
        (is (not-any? #{"tortilla"} (ids "dinner" marks 0 (assoc me :avoid ["eggs"]))) "a favourite with eggs")))
    (testing "little fibre before a race"
      (let [beans #{"lentil-bolognese" "lentil-dal" "bean-chilli" "chickpea-curry" "chickpea-toast"
                    "potato-soup" "quinoa-salad"}]
        (doseq [turn (range 20) meal ["breakfast" "lunch" "dinner"]
                :let [order (ids meal {} turn (assoc me :loading? true))]]
          (is (not-any? beans (drop-last (count (filter beans order)) order))))
        (is (some beans (map #(first (ids "lunch" {} %)) (range 20))) "on other days they come first too")))
    (testing "little meat with mostly plants"
      (is (= #{"chicken-rice" "chicken-pasta" "meat-sauce" "beef-stir-fry"}
             (set (take-last 4 (ids "lunch" {} 7 (assoc me :way "mostly-plants")))))))))

(deftest the-list-of-recipes
  (let [me    {:way "everything" :avoid []}
        marks {"tortilla" "favourite" "tofu-rice" "hidden"}
        ids   (fn [asked & [lang who]]
                (set (map :id (recipes/listing (or who me) marks asked #(i18n/translate (or lang "en") % nil)))))]
    (is (= 28 (count (ids {}))) "all 36 but the eight for keto")
    (is (= 8 (count (ids {} "en" {:way "keto" :avoid []}))))
    (is (contains? (ids {}) "tofu-rice") "what isn't for them is still in the list")
    (is (= [#{"tortilla"} #{"tofu-rice"}] [(ids {:mark "favourite"}) (ids {:mark "hidden"})]))
    (is (= #{} (ids {:mark "favourite" :meal "breakfast"})) "both together")
    (testing "by meal"
      (is (= #{"overnight-oats" "apple-porridge" "bircher" "rice-pudding" "millet-porridge" "sweet-polenta"
               "potatoes-eggs" "eggs-on-bread" "tofu-scramble" "buckwheat-pancakes" "chickpea-toast"}
             (ids {:meal "breakfast"})))
      (is (= (ids {}) (into (ids {:meal "breakfast"}) (ids {:meal "main"})))))
    (testing "by name or ingredient, in the language of the page"
      (is (= #{"salmon-potatoes"} (ids {:q "salmon"}) (ids {:q " LACHS "} "de") (ids {:q "saumon"} "fr")))
      (is (= #{"lentil-bolognese" "lentil-dal"} (ids {:q "linsen"} "de")))
      (is (= #{"tofu-rice" "beef-stir-fry" "lentil-dal"} (ids {:q "ginger"})) "in no name")
      (is (= #{"lentil-dal"} (ids {:q "reis linsen"} "de")) "all the words")
      (is (= (ids {:q "épinards"} "fr") (ids {:q "epinards"} "fr")) "accents don't matter")
      (is (= #{"overnight-oats" "rice-pudding" "sweet-polenta" "buckwheat-pancakes"} (ids {:q "banana"}))
          "a fruit that only comes on days with a lot of training")
      (is (= #{"overnight-oats" "apple-porridge" "bircher" "rice-pudding" "millet-porridge" "sweet-polenta"
               "herb-quark"}
             (ids {:q "pea protein"} "en" {:way "vegan" :avoid ["soy"]})) "stirred into coconut yoghurt")
      (is (= #{} (ids {:q "pizza"})))
      (is (= (ids {}) (ids {:q "  " :meal nil :mark ""}))))
    (testing "nothing they leave out, even as a favourite"
      (is (= #{} (ids {:mark "favourite"} "en" (assoc me :avoid ["eggs"]))))
      (is (= (set (concat (map :id (recipes/for-meal "breakfast" {:way "vegan" :avoid ["soy"]} {} 0))
                          (map :id (recipes/for-meal "dinner" {:way "vegan" :avoid ["soy"]} {} 0))))
             (ids {} "en" {:way "vegan" :avoid ["soy"]}))))))

(deftest for-more-people
  (doseq [way ["everything" "keto"] :let [me {:way way :avoid []}] meal ["breakfast" "dinner"]
          r (recipes/for-meal meal me {} 0)
          :let [target (if (= "keto" way) {:protein 40} {:carbs 110 :protein 38})
                cook   #(recipes/cook me meal r target %)
                pan    #(into {} (:items (cook %)))
                [one two four] (map pan [1 2 4])]]
    (is (= one (into {} (:items (recipes/portion me meal r target)))))
    (is (== 1 (:share (cook 1))))
    (let [size #(nth (sums (:items (cook %))) (if (= "keto" way) 1 0))]
      (is (< (abs (- (:share (cook 4)) (/ (size 1) (size 4)))) 0.001) "the athlete's part of what gives the amount"))
    (doseq [food (keys four) :when (not (#{(:protein r) :pea-protein} food))]
      (is (= (* 3 (- (two food) (one food 0))) (- (four food) (one food 0))) "each of the others gets the same"))
    (is (= (:side (cook 1)) (:side (cook 4))) "the side is for the athlete alone")
    (is (< 0 (:share (cook 4)) (:share (cook 2)) 1)))
  (testing "a usual portion is the same whoever cooks"
    (let [me {:way "everything" :avoid []}
          r  (recipes/fitted me (recipes/recipe "chicken-rice"))
          of (fn [target] (let [pan #(into {} (:items (recipes/cook me "dinner" r target %)))]
                            (merge-with - (pan 2) (pan 1))))]
      (is (= (of {:carbs 70 :protein 30}) (of {:carbs 130 :protein 50}))))))

(deftest enough-protein-from-a-shared-pan
  (let [cooked (for [kg [50 70 90] way ways [day [sessions tomorrow loading?]] days
                     :let [me {:way way :avoid [] :kg kg :amounts? true :loading? loading?}]
                     {:keys [id target]} (:meals (eating/day sessions tomorrow me))
                     :when (#{"breakfast" "dinner"} id)
                     r (recipes/for-meal id me {} 0) people [2 4 6]
                     :let [{:keys [items side share]} (recipes/cook me id r target people)
                           part #(+ (* share (nth (sums items) %)) (nth (sums side) %))
                           own  (recipes/portion me id r target)
                           alone (sums (concat (:items own) (:side own)))]]
                 {:case [kg way day id (:id r) people] :pan items :target target
                  :protein (- (part 1) (second alone)) :carbs (- (part 0) (first alone))})]
    (is (< 3000 (count cooked)))
    (is (= [] (take 3 (remove #(<= -8 (:protein %)) cooked)))
        "at most 8 g of protein less than from their own plate")
    (is (= [] (take 3 (remove #(or (nil? (:carbs (:target %))) (<= -1 (:carbs %) 1)) cooked)))
        "and the same carbohydrate")))

(deftest without-amounts
  (doseq [r (recipes/for-meal "dinner" {:way "everything" :avoid []} {} 0)
          :let [{:keys [items side share]} (recipes/cook {:way "everything" :avoid []} "dinner" r nil 4)]]
    (is (seq items))
    (is (every? nil? (map second items)))
    (is (= [[] nil] [side share]))))

(defn- usual-items [way id]
  (let [me {:way way :avoid []} r (recipes/fitted me (recipes/recipe id))]
    (:items (recipes/portion me "dinner" r (recipes/usual-for r)))))

(deftest good-for
  (let [of #(recipes/good-for {:way %1 :avoid []} (usual-items %1 %2))]
    ;; 100 g red lentils hold 5.6 mg of iron, a third of a day; a portion of cheese has 270 mg of calcium
    (is (some #{"Iron"} (of "vegan" "lentil-dal")))
    (is (some #{"Calcium"} (of "vegetarian" "alpine-macaroni")))
    (is (some #{"Vitamin B12"} (of "fish" "salmon-potatoes")))
    ;; chicken has 0.3 mg, rice 0.2 mg
    (is (not-any? #{"Iron" "Calcium"} (of "everything" "chicken-rice")))
    (testing "15% of a day by EFSA's values, those easy to miss first, then by how much, at most three"
      (let [day {"Iron" [0 16] "Calcium" [1 950] "Vitamin B12" [2 4] "Zinc" [3 11.7] "Omega-3 fats" [4 1.3]}]
        (doseq [way ["everything" "vegan" "fish" "keto"]
                :let [me {:way way :avoid []} named (set (map :name (eating/nutrients me)))]
                r (recipes/listing me {} {} identity)
                :let [meal   (if (:dinner (:meals r)) "dinner" "breakfast")
                      target (cond-> {:protein 28} (not= "keto" way) (assoc :carbs 75))
                      items  (:items (recipes/portion me meal r target))
                      part   (fn [[i a-day]]
                               (/ (reduce + (for [[food g] items]
                                              (* g 0.01 (nth (minerals (usual-kind food food) (repeat 5 0)) i))))
                                  a-day))]]
          (is (= (->> (update-vals day part)
                      (filter #(<= 0.15 (val %)))
                      (sort-by (fn [[label p]] [(if (named label) 0 1) (- p)]))
                      (take 3) (map key))
                 (recipes/good-for me items))
              (str way " " (:id r)))))))
  (testing "what is on the plate counts: 30 g of oats bring 1 mg of iron, 90 g 3 mg"
    (is (not-any? #{"Iron"} (recipes/good-for {:way "everything" :avoid []} [[:oats 30]])))
    (is (some #{"Iron"} (recipes/good-for {:way "everything" :avoid []} [[:oats 90]])))))

;; ---------------------------------------------------------------------------
;; The words of the steps

(def words
  "How the steps speak of a food, in English, German and French."
  {:oats ["oats" "Haferflocken" "avoine"] :rice ["rice" "Reis" "riz"] :pasta ["pasta" "Teigwaren" "pâtes"]
   :potato ["potatoes" "Kartoffeln" "pommes de terre"] :polenta ["polenta" "Polenta" "polenta"]
   :quinoa ["quinoa" "Quinoa" "quinoa"] :millet ["millet" "Hirse" "millet"]
   :buckwheat-flour ["flour" "Mehl" "farine"] :bread ["bread" "Brot" "pain"]
   :red-lentils ["lentils" "Linsen" "lentilles"] :chickpeas ["chickpeas" "Kichererbsen" "pois chiches"]
   :beans ["beans" "Bohnen" "haricots"] :tofu ["tofu" "Tofu" "tofu"] :eggs ["eggs" "Eier" "œufs"]
   :chicken ["chicken" "Poulet" "poulet"] :mince ["minced beef" "Hackfleisch" "viande hachée"]
   :beef ["the beef" "Rindfleisch" "bœuf"] :salmon ["salmon" "Lachs" "saumon"]
   :smoked-salmon ["salmon" "Lachs" "saumon"] :cod ["cod" "Dorsch" "cabillaud"] :cheese ["cheese" "Käse" "fromage"]
   :milk ["milk" "Milch" "lait "] :quark ["quark" "Quark" "séré"] :apple ["apple" "Apfel" "pomme|pommes"]
   :berries ["berries|fruit" "Beeren|Früchte|Früchten" "baies|fruits"] :dates ["dates" "Datteln" "dattes"]
   :spinach ["spinach" "Spinat" "épinards"] :broccoli ["broccoli" "Broccoli" "brocoli"]
   :kale ["kale" "Federkohl" "chou frisé"] :pepper ["pepper" "Peperoni" "poivron"]
   :carrots ["carrots" "Rüebli" "carottes"] :leek ["leek" "Lauch" "poireau"] :onion ["onion" "Zwiebel" "oignon"]
   :courgette ["courgette" "Zucchetti" "courgette"] :cucumber ["cucumber" "Gurke|Gurkenscheiben" "concombre"]
   :mushrooms ["mushrooms" "Champignons" "champignons"] :peas ["peas" "Erbsen" "petits pois"]
   :sweetcorn ["sweetcorn" "Mais" "maïs"] :tomatoes ["tomatoes" "Tomaten" "tomates"]
   :avocado ["avocado" "Avocado" "avocat"] :coconut-milk ["coconut milk" "Kokosmilch" "lait de coco"]
   :linseed ["linseed" "Leinsamen" "graines de lin"] :chia ["chia" "Chiasamen" "chia"]
   :walnuts ["nuts" "Nüsse|Nüssen" "noix"]
   :pumpkin-seeds ["pumpkin seeds" "Kürbiskerne|Kürbiskernen" "graines de courge"]
   :rapeseed-oil ["oil" "Öl|Öls" "huile"] :olive-oil ["oil" "Öl|Öls" "huile"]
   :soy-sauce ["soy sauce" "Sojasauce" "sauce soja"] :ginger ["ginger" "Ingwer" "gingembre"]
   :lemon ["lemon juice" "Zitronensaft" "jus de citron"] :herbs ["herbs" "Kräuter|Kräutern" "herbes"]
   :curry ["curry powder" "Currypulver" "curry en poudre"] :cumin ["cumin" "Kreuzkümmel" "cumin"]
   :cinnamon ["cinnamon" "Zimt" "cannelle"] :turmeric ["turmeric" "Kurkuma" "curcuma"]})

(defn- says? [text word]
  (boolean (re-find (re-pattern (str "(?iu)(?<![\\p{L}])(?:" (str/trim word) ")(?![\\p{L}])")) text)))

(def stand-in-words
  {:soy-drink ["plant drink" "Pflanzendrink" "boisson végétale"]
   :oat-drink ["plant drink" "Pflanzendrink" "boisson végétale"]
   :coconut-drink ["plant drink" "Pflanzendrink" "boisson végétale"] :soy-yoghurt ["yoghurt" "Joghurt" "yogourt"]
   :coconut-yog ["yoghurt" "Joghurt" "yogourt"] :olives ["olives" "Oliven" "olives"]})

(def same-word
  {:oats-gf :oats :pasta-gf :pasta :bread-gf :bread :milk-lf :milk :quark-lf :quark :soy-sauce-gf :soy-sauce})

(deftest steps-and-ingredients-agree
  (doseq [[i lang] (map-indexed vector ["en" "de" "fr"])
          way ways avoid avoided
          {:keys [id starch protein fixed season] :as r} (recipes/listing {:way way :avoid avoid} {} {} identity)
          :let [foods (remove nil? (concat [starch protein] (map first fixed)))
                text (-> (str/join " " (recipes/steps r (map vector foods) #(i18n/translate lang % nil)))
                         ;; "lait de coco" is no milk, "pommes de terre" no apple, a risotto rice still rice
                         (str/replace #"pommes de terre" "patates") (str/replace #"lait de coco" "coco"))
                uses (set (map #(same-word % %) (concat foods season)))
                word #(-> (get-in (merge words stand-in-words) [% i]) (str/replace "pommes de terre" "patates")
                          (str/replace "lait de coco" "coco"))
                who  (str lang " " way " " avoid " " id)]]
    (is (not (re-find #"[\[\]|=]" text)) who)
    (doseq [food uses] (is (says? text (word food)) (str who ": no step uses " food)))
    (let [same (set (map word uses))]
      (doseq [food (keys (merge words stand-in-words)) :when (and (not (uses food)) (not (same (word food))))
              ;; "the beef" is also the minced one, "coconut milk" also says milk
              :when (not (or (and (= :beef food) (uses :mince)) (and (= :milk food) (uses :coconut-milk))))]
        (is (not (says? text (word food))) (str who ": the steps use " food))))))

(deftest every-text-is-translated
  (doseq [lang ["de" "fr"]
          text (concat [recipes/pea-step] (map :label (vals recipes/foods))
                       (mapcat #(cons (:name %) (:steps %)) recipes/recipes))]
    (is (some? (get (i18n/dictionaries lang) text)) (str lang ": " text))))
