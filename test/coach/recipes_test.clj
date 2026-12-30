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

(def usual-kind {:oats-gf :oats :pasta-gf :pasta :bread-gf :bread :milk-lf :milk :quark-lf :quark})

(defn- sums "[carbohydrate protein] of [[food g]]." [items]
  (reduce (fn [sum [food g]] (mapv + sum (map #(* g 0.01 %) (values (usual-kind food food))))) [0 0] items))

(def avoided (into [[]] (map vector (sort (keys eating/avoidable)))))
(def ways (map :id eating/ways))

(def days
  {:rest [[] []] :hour [[{:kind :run :min 60}] []] :long [[{:kind :run :min 120}] []]
   :very-long [[{:kind :ride :min 240}] []] :eve [[] [{:kind :ride :min 300}]]})

(def water "g of water that 1 g takes up in the pan: dry foods get about 2.5 times as heavy, polenta 4."
  {:rice 1.6 :pasta 1.4 :pasta-gf 1.4 :quinoa 1.6 :red-lentils 1.6 :polenta 3})

(defn- plate "g on the plate; what cooks in milk takes up the milk." [items]
  (let [drink (reduce + 0 (for [[food g] items :when (#{:milk :milk-lf :soy-drink :oat-drink :coconut-drink} food)] g))
        taken (reduce + 0 (for [[food g] items] (* g (water food 0))))]
    (+ (reduce + (map second items)) (max 0 (- taken drink)))))

(def portions
  "Every recipe for every athlete and kind of day: the g it brings beside those the meal asks for."
  (delay
    (vec (for [kg [50 70 90] way ways avoid avoided [day [sessions tomorrow]] days
               :let [me {:way way :avoid avoid :kg kg :amounts? true}]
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
  (is (= [] (take 3 (remove (fn [{:keys [target sums]}] (<= -10 (- (second sums) (:protein target)) 20)) @portions)))
      "protein: at most 10 g missing; more does no harm")
  (is (= [] (take 3 (remove #(<= (:plate %) 900) @portions))) "a plate that a person can eat"))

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
    (doseq [food (keys four)]
      (is (= (* 3 (- (two food) (one food 0))) (- (four food) (one food 0))) "each of the others gets the same"))
    (is (= (:side (cook 1)) (:side (cook 4))) "the side is for the athlete alone")
    (is (< 0 (:share (cook 4)) (:share (cook 2)) 1)))
  (testing "a usual portion is the same whoever cooks"
    (let [me {:way "everything" :avoid []}
          r  (recipes/fitted me (recipes/recipe "chicken-rice"))
          of (fn [target] (let [pan #(into {} (:items (recipes/cook me "dinner" r target %)))]
                            (merge-with - (pan 2) (pan 1))))]
      (is (= (of {:carbs 70 :protein 30}) (of {:carbs 130 :protein 50}))))))

(deftest without-amounts
  (doseq [r (recipes/for-meal "dinner" {:way "everything" :avoid []} {} 0)
          :let [{:keys [items side share]} (recipes/cook {:way "everything" :avoid []} "dinner" r nil 4)]]
    (is (seq items))
    (is (every? nil? (map second items)))
    (is (= [[] nil] [side share]))))

(deftest good-for
  (let [of #(recipes/good-for {:way %1 :avoid []} "dinner" (recipes/fitted {:way %1 :avoid []} (recipes/recipe %2)))]
    ;; 100 g red lentils hold 5.6 mg of iron, a third of a day; a portion of cheese has 270 mg of calcium
    (is (some #{"Iron"} (of "vegan" "lentil-dal")))
    (is (some #{"Calcium"} (of "vegetarian" "alpine-macaroni")))
    (is (some #{"Vitamin B12"} (of "fish" "salmon-potatoes")))
    ;; chicken has 0.3 mg, rice 0.2 mg
    (is (not-any? #{"Iron" "Calcium"} (of "everything" "chicken-rice")))
    (doseq [r (filter (comp :dinner :meals) (remove :keto? recipes/recipes))]
      (is (<= (count (of "everything" (:id r))) 3)))))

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

(deftest steps-and-ingredients-agree
  (doseq [[i lang] (map-indexed vector ["en" "de" "fr"])
          {:keys [id starch protein fixed season steps]} recipes/recipes
          :let [text (-> (str/join " " (map #(i18n/translate lang % nil) steps))
                         ;; "lait de coco" is no milk, "pommes de terre" no apple, a risotto rice still rice
                         (str/replace #"pommes de terre" "patates") (str/replace #"lait de coco" "coco"))
                uses (set (remove nil? (concat [starch protein] (map first fixed) season)))
                word #(-> (get-in words [% i]) (str/replace "pommes de terre" "patates")
                          (str/replace "lait de coco" "coco"))]]
    (doseq [food uses] (is (says? text (word food)) (str lang " " id ": no step uses " food)))
    (let [same (set (map word uses))]
      (doseq [food (keys words) :when (and (not (uses food)) (not (same (word food))))
              ;; "the beef" is also the minced one, "coconut milk" also says milk
              :when (not (or (and (= :beef food) (uses :mince)) (and (= :milk food) (uses :coconut-milk))))]
        (is (not (says? text (word food))) (str lang " " id ": the steps use " food))))))

(deftest every-text-is-translated
  (doseq [lang ["de" "fr"]
          text (concat [recipes/pea-step] (map :label (vals recipes/foods))
                       (mapcat #(cons (:name %) (:steps %)) recipes/recipes))]
    (is (some? (get (i18n/dictionaries lang) text)) (str lang ": " text))))
