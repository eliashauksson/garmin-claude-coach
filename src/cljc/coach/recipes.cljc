(ns coach.recipes
  "Pure. The app's own collection of recipes, and how much of each food goes into one so that it brings what
  coach.eating asks for that meal. Fixed recipes and rules, no request to Claude. What an athlete leaves out is ruled
  out by the tags of the foods, never by a text. No calories, on purpose. The sums come from the food values; nobody
  measured the dishes."
  (:require [clojure.string :as str]
            [coach.eating :as eating]
            [coach.i18n :refer [tk]]))

(def foods
  "What goes into the recipes, weighed raw or dry unless the label says otherwise. :per: g carbohydrate, g protein, mg
  iron, mg calcium, µg vitamin B12, mg zinc and g omega-3 fat in 100 g, from the Swiss Food Composition Database 7.1
  (naehrwertdaten.ch); none for what only seasons. :has: as in `eating/foods`. :portion: the g of one, for what is
  counted (:unit). :step: what one can weigh, else :portion or 10 g. The special kinds (gluten-free, lactose-free)
  take the values of their usual kind."
  {:oats            {:label (tk "Oats") :per [59.5 13.5 3.5 54 0 3.2 0.08] :has #{:gluten :starch}}
   :oats-gf         {:label (tk "Gluten-free oats") :per [59.5 13.5 3.5 54 0 3.2 0.08] :has #{:starch}}
   :rice            {:label (tk "Rice, dry") :per [78 7.4 0.2 5.8 0 1.1 0.01] :has #{:starch}}
   :pasta           {:label (tk "Pasta without egg, dry") :per [70.5 12.6 1.5 22 0 1.5 0] :has #{:gluten :starch}}
   :pasta-gf        {:label (tk "Gluten-free pasta without egg, dry") :per [70.5 12.6 1.5 22 0 1.5 0] :has #{:starch}}
   :potato          {:label (tk "Potatoes") :per [15.6 2 0.3 5.1 0 0.2 0] :has #{:starch} :step 50}
   :polenta         {:label (tk "Polenta, dry") :per [73.8 8.8 1 4 0 0.4 0.01] :has #{:starch}}
   :quinoa          {:label (tk "Quinoa, dry") :per [58.2 13.3 3.6 41 0 2.9 0.26] :has #{:starch}}
   :millet          {:label (tk "Millet, dry") :per [68.8 10.6 6.9 9.5 0 2.9 0.13] :has #{:starch}}
   :buckwheat-flour {:label (tk "Buckwheat flour") :per [65.4 12 2.3 15 0 1.4 0] :has #{:starch}}
   :bread           {:label (tk "Bread") :per [44.6 9.2 1.5 29 0 1.2 0.05]
                     :has #{:gluten :starch} :unit :slices :portion 50}
   :bread-gf        {:label (tk "Gluten-free bread") :per [44.6 9.2 1.5 29 0 1.2 0.05]
                     :has #{:starch} :unit :slices :portion 50}
   :red-lentils     {:label (tk "Red lentils, dry") :per [41.8 27 5.6 33 0 3 0.12] :has #{:starch}}
   :chickpeas       {:label (tk "Chickpeas, cooked") :per [16.8 7.3 1.9 44 0 0.9 0.05] :has #{:starch}}
   :beans           {:label (tk "Beans, cooked") :per [14.5 7.7 2 45 0 1.1 0.14] :has #{:starch}}
   :tofu            {:label (tk "Tofu with calcium") :per [2.9 14.7 2 220 0 1.2 0.55] :has #{:soy}}
   :eggs            {:label (tk "Eggs") :per [0.3 12.6 1.8 48 1.31 1.2 0.06] :has #{:egg} :unit :pieces :portion 55}
   :chicken         {:label (tk "Chicken breast") :per [0 24.6 0.3 3.3 0.29 0.5 0.01] :has #{:meat}}
   :mince           {:label (tk "Lean minced beef") :per [0 21.6 2 5 1.41 4.4 0.06] :has #{:meat}}
   :beef            {:label (tk "Beef strips") :per [0 22.2 1.4 4.2 1.18 3.5 0.02] :has #{:meat}}
   :salmon          {:label (tk "Salmon") :per [0 19.9 0.4 12 6.9 0.4 0.95] :has #{:fish :oily}}
   :smoked-salmon   {:label (tk "Smoked salmon") :per [0 23.2 0 10 4.3 0.4 0.46] :has #{:fish :oily}}
   :cod             {:label (tk "Cod") :per [0 18.1 0.2 13 1.4 0.4 0] :has #{:fish}}
   :cheese          {:label (tk "Gruyère") :per [0 26.4 0.4 900 1.45 4.2 0.24] :has #{:dairy}}
   :milk            {:label (tk "Milk") :per [4.8 3.2 0 120 0.22 0.4 0.02] :has #{:dairy :lactose} :unit :ml}
   :milk-lf         {:label (tk "Lactose-free milk") :per [4.8 3.2 0 120 0.22 0.4 0.02] :has #{:dairy} :unit :ml}
   :soy-drink       {:label (tk "Soy drink with calcium") :per [1.5 3.6 0.5 120 0.28 0.3 0.13] :has #{:soy} :unit :ml}
   :oat-drink       {:label (tk "Oat drink with calcium") :per [7.8 0.5 0 110 0.25 0 0.01]
                     :has #{:gluten :starch} :unit :ml}
   :coconut-drink   {:label (tk "Coconut drink with calcium") :per [2.8 0.4 0.1 120 0.37 0 0] :has #{} :unit :ml}
   :soy-yoghurt     {:label (tk "Soy yoghurt with calcium") :per [1.1 3.9 0.4 120 0.38 0.3 0.13] :has #{:soy}}
   :coconut-yog     {:label (tk "Coconut yoghurt") :per [5 0.7 0 5 0 0.1 0] :has #{}}
   :quark           {:label (tk "Low-fat quark or skyr") :per [4.2 10.6 0 110 0.42 0.5 0] :has #{:dairy :lactose}}
   :quark-lf        {:label (tk "Lactose-free quark or skyr") :per [4.2 10.6 0 110 0.42 0.5 0] :has #{:dairy}}
   :pea-protein     {:label (tk "Pea protein powder") :per [2 78 0 0 0 0 0] :has #{} :step 5}
   :banana          {:label (tk "Banana") :per [19.7 1.1 0.2 5.1 0 0.1 0.03]
                     :has #{:starch} :unit :pieces :portion 120}
   :apple           {:label (tk "Apple") :per [11.6 0.3 0.1 5.3 0 0.1 0.03]
                     :has #{:starch} :unit :pieces :portion 150}
   :berries         {:label (tk "Berries") :per [7 0.9 0.3 20 0 0.1 0.1] :has #{}}
   :dates           {:label (tk "Dried dates") :per [64.7 2.4 2.2 68 0 0.4 0] :has #{:starch}}
   :spinach         {:label (tk "Spinach") :per [1.3 2.6 1.8 100 0 0.6 0.29] :has #{}}
   :broccoli        {:label (tk "Broccoli") :per [3.2 3.6 0.9 46 0 0.5 0.06] :has #{}}
   :kale            {:label (tk "Kale") :per [2.5 4.3 1.4 240 0 0.7 0.36] :has #{}}
   :pepper          {:label (tk "Red pepper") :per [5.9 0.9 0.3 6.6 0 0.1 0.02] :has #{}}
   :carrots         {:label (tk "Carrots") :per [7.6 0.6 0.1 29 0 0.2 0.01] :has #{}}
   :leek            {:label (tk "Leek") :per [4 2 0.3 25 0 0.2 0.03] :has #{}}
   :onion           {:label (tk "Onion") :per [6.3 1.1 0.2 20 0 0.2 0] :has #{}}
   :courgette       {:label (tk "Courgette") :per [1.8 1.2 0.4 19 0 0.3 0.06] :has #{}}
   :cucumber        {:label (tk "Cucumber") :per [1.8 0.7 0.2 16 0 0.1 0.01] :has #{}}
   :mushrooms       {:label (tk "Mushrooms") :per [1.1 3.7 1 7 0 0.5 0] :has #{}}
   :peas            {:label (tk "Peas, frozen") :per [10.8 5.3 1.8 36 0 0.8 0.06] :has #{}}
   :sweetcorn       {:label (tk "Sweetcorn, tinned") :per [18.2 3 0.6 4 0 0.5 0.02] :has #{:starch}}
   :tomatoes        {:label (tk "Tinned tomatoes") :per [3.8 1.1 0.6 11 0 0.1 0] :has #{}}
   :avocado         {:label (tk "Avocado") :per [1.2 1.6 0.5 15 0 0.5 0.05] :has #{}}
   :olives          {:label (tk "Olives") :per [0 0 0 0 0 0 0] :has #{}}
   :coconut-milk    {:label (tk "Coconut milk") :per [3.1 2.4 3.3 18 0 0.6 0] :has #{} :unit :ml}
   :linseed         {:label (tk "Ground linseed") :per [3.6 21.3 6.3 240 0 4.3 21] :has #{} :step 5}
   :chia            {:label (tk "Chia seeds") :per [1.8 21.4 6.5 550 0 5.1 19.25] :has #{} :step 5}
   :walnuts         {:label (tk "Walnuts") :per [6.9 15.7 2.6 78 0 2.7 7.5] :has #{:nuts} :step 5}
   :pumpkin-seeds   {:label (tk "Pumpkin seeds") :per [4.7 35.6 8.2 63 0 5 0.1] :has #{} :step 5}
   :rapeseed-oil    {:label (tk "Rapeseed oil") :per [0 0 0 0 0 0 8.54] :has #{} :unit :tbsp :portion 10}
   :olive-oil       {:label (tk "Olive oil") :per [0 0 0.1 0 0 0 0.65] :has #{} :unit :tbsp :portion 10}
   :juice           {:label (tk "Fruit juice") :per [9.6 0.6 0.1 8 0 0 0] :has #{:starch} :unit :ml :step 50}
   :soy-sauce       {:label (tk "Soy sauce") :has #{:gluten :soy}}
   :soy-sauce-gf    {:label (tk "Gluten-free soy sauce") :has #{:soy}}
   :ginger          {:label (tk "Ginger") :has #{}}
   :lemon           {:label (tk "Lemon juice") :has #{}}
   :herbs           {:label (tk "Herbs") :has #{}}
   :curry           {:label (tk "Curry powder") :has #{}}
   :cumin           {:label (tk "Cumin") :has #{}}
   :cinnamon        {:label (tk "Cinnamon") :has #{}}
   :turmeric        {:label (tk "Turmeric") :has #{}}})

(def ^:private stand-ins
  "What takes a food's place in the pan for someone who leaves it out, the best one first."
  {:oats [:oats-gf] :pasta [:pasta-gf] :bread [:bread-gf] :soy-sauce [:soy-sauce-gf]
   :milk [:milk-lf :soy-drink :oat-drink :coconut-drink]
   :quark [:quark-lf :soy-yoghurt :coconut-yog]
   :walnuts [:pumpkin-seeds]})

(def ^:private keto-stand-ins
  "On keto cheese is there for its fat, not as the protein of the meal."
  {:cheese [:olives]})

(def recipes
  "The collection. :starch is weighed for the carbohydrate of the meal, :protein for its protein, :fixed is the same for
  everyone: [food g]. :fruit goes in when carbohydrate is still missing. :season: without amounts. A recipe without a
  :starch is for keto (:keto?)."
  [{:id "overnight-oats" :name (tk "Overnight oats with berries")
    :meals #{:breakfast} :minutes 10
    :starch :oats :protein :quark :fruit :banana
    :fixed [[:milk 200] [:berries 100] [:linseed 10]]
    :steps [(tk "In the evening stir the oats and the linseed into the [milk=milk|plant drink]. Leave them in the fridge.")
            (tk "In the morning stir in the [quark=quark|yoghurt] and put the fruit on top.")]}
   {:id "apple-porridge" :name (tk "Warm porridge with apple and cinnamon")
    :meals #{:breakfast} :minutes 10
    :starch :oats :protein :quark
    :fixed [[:milk 250] [:apple 150] [:walnuts 15]] :season [:cinnamon]
    :steps [(tk "Simmer the oats in the [milk=milk|plant drink] for 5 minutes and stir often. Add water if it gets thick.")
            (tk "Dice the apple and let it cook along for the last 2 minutes, with the cinnamon.")
            (tk "Serve with the [quark=quark|yoghurt] and the [walnuts=nuts|pumpkin seeds].")]}
   {:id "bircher" :name (tk "Bircher muesli")
    :meals #{:breakfast} :minutes 15
    :starch :oats :protein :quark
    :fixed [[:milk 100] [:apple 150] [:berries 100] [:walnuts 15]] :season [:lemon]
    :steps [(tk "Soak the oats in the [milk=milk|plant drink] for 10 minutes.")
            (tk "Grate the apple, mix it with the lemon juice at once and stir it in with the [quark=quark|yoghurt].")
            (tk "Put the berries and the [walnuts=nuts|pumpkin seeds] on top.")]}
   {:id "rice-pudding" :name (tk "Rice pudding with berries")
    :meals #{:breakfast} :minutes 35
    :starch :rice :protein :quark :fruit :banana
    :fixed [[:milk 300] [:berries 80]] :season [:cinnamon]
    :steps [(tk "Bring the rice to the boil in the [milk=milk|plant drink] and simmer it gently for about 25 minutes. Stir often and add water if it gets dry.")
            (tk "Season with cinnamon. Serve with the fruit and the [quark=quark|yoghurt].")]}
   {:id "millet-porridge" :name (tk "Millet porridge with dates")
    :meals #{:breakfast} :minutes 25
    :starch :millet :protein :quark
    :fixed [[:milk 300] [:dates 20] [:pumpkin-seeds 10]] :season [:cinnamon]
    :steps [(tk "Rinse the millet with hot water. Simmer it in the [milk=milk|plant drink] for 15 minutes. Add water if it gets dry.")
            (tk "Cut up the dates, stir them in with the cinnamon and leave it for 5 minutes with the lid on.")
            (tk "Serve with the [quark=quark|yoghurt] and the pumpkin seeds.")]}
   {:id "sweet-polenta" :name (tk "Sweet polenta with berries")
    :meals #{:breakfast} :minutes 15
    :starch :polenta :protein :quark :fruit :banana
    :fixed [[:milk 300] [:berries 100]] :season [:cinnamon]
    :steps [(tk "Heat the [milk=milk|plant drink]. Stir in the polenta and let it swell on a low heat for as long as the packet says. Add water if it gets thick.")
            (tk "Season with cinnamon. Serve with the fruit and the [quark=quark|yoghurt].")]}
   {:id "potatoes-eggs" :name (tk "Fried potatoes with egg and spinach")
    :meals #{:breakfast} :minutes 25
    :starch :potato :protein :eggs
    :fixed [[:spinach 100] [:pepper 80] [:rapeseed-oil 10]]
    :steps [(tk "Cut the potatoes into small dice and fry them in the oil for 15 to 20 minutes, until they are soft.")
            (tk "Add the pepper in strips and the spinach for 3 minutes.")
            (tk "Beat the eggs, pour them over and let them set. Season with iodised salt.")]}
   {:id "eggs-on-bread" :name (tk "Scrambled eggs on bread with tomato")
    :meals #{:breakfast} :minutes 10
    :starch :bread :protein :eggs
    :fixed [[:tomatoes 100] [:rapeseed-oil 10]] :season [:herbs]
    :steps [(tk "Let the tomatoes simmer in a small pan for 5 minutes with the herbs.")
            (tk "Beat the eggs with a pinch of iodised salt and stir them in the warm oil until they set.")
            (tk "Toast the bread and put both on top.")]}
   {:id "tofu-scramble" :name (tk "Scrambled tofu on bread")
    :meals #{:breakfast} :minutes 15
    :starch :bread :protein :tofu
    :fixed [[:pepper 80] [:spinach 80] [:rapeseed-oil 10]] :season [:turmeric]
    :steps [(tk "Crumble the tofu and fry it in the oil with the turmeric for 5 minutes.")
            (tk "Add the pepper in dice and the spinach for 3 minutes. Season with iodised salt.")
            (tk "Serve on toasted bread.")]}
   {:id "buckwheat-pancakes" :name (tk "Buckwheat pancakes with berries")
    :meals #{:breakfast} :minutes 20
    :starch :buckwheat-flour :protein :eggs :fruit :banana
    :fixed [[:milk 200] [:berries 120] [:rapeseed-oil 10]]
    :steps [(tk "Whisk the flour, eggs and [milk=milk|plant drink] with a pinch of salt until smooth. Leave it for 5 minutes.")
            (tk "Bake small pancakes in the oil, about 2 minutes on each side.")
            (tk "Serve with the fruit.")]}
   {:id "chickpea-toast" :name (tk "Chickpea and avocado toast")
    :meals #{:breakfast} :minutes 10
    :starch :bread :protein :chickpeas
    :fixed [[:avocado 60] [:cucumber 80]] :season [:lemon :cumin]
    :steps [(tk "Mash the chickpeas and the avocado with a fork. Season with lemon juice, cumin and iodised salt.")
            (tk "Toast the bread, spread it on and put slices of cucumber on top.")]}
   {:id "lentil-bolognese" :name (tk "Red lentil bolognese")
    :meals #{:lunch :dinner} :minutes 30
    :starch :pasta :protein :red-lentils
    :fixed [[:tomatoes 180] [:carrots 80] [:spinach 50] [:rapeseed-oil 10]] :season [:herbs]
    :steps [(tk "Grate the carrots and fry them in the oil for 3 minutes.")
            (tk "Add the lentils, the tomatoes, the herbs and a cup of water. Simmer for 15 minutes.")
            (tk "Meanwhile cook the pasta. Stir the spinach into the sauce and season with iodised salt.")]}
   {:id "tofu-rice" :name (tk "Tofu rice pan with broccoli")
    :meals #{:lunch :dinner} :minutes 25
    :starch :rice :protein :tofu
    :fixed [[:broccoli 200] [:carrots 80] [:rapeseed-oil 10]] :season [:soy-sauce :ginger]
    :steps [(tk "Cook the rice in salted water.")
            (tk "Dice the tofu and fry it in the oil until golden.")
            (tk "Add the broccoli in florets and the carrots in thin slices with a splash of water. Cook for 5 minutes with the lid on.")
            (tk "Stir in the rice. Season with grated ginger and [soy-sauce=the soy sauce|salt].")]}
   {:id "chickpea-curry" :name (tk "Chickpea and spinach curry")
    :meals #{:lunch :dinner} :minutes 25
    :starch :rice :protein :chickpeas
    :fixed [[:tomatoes 150] [:spinach 100] [:coconut-milk 60] [:rapeseed-oil 10]] :season [:curry :lemon]
    :steps [(tk "Cook the rice in salted water.")
            (tk "Warm the curry powder in the oil for a moment. Add the tomatoes, the coconut milk and the chickpeas and simmer for 10 minutes.")
            (tk "Stir in the spinach until it wilts. Season with lemon juice and iodised salt and serve on the rice.")]}
   {:id "bean-chilli" :name (tk "Bean chilli with polenta")
    :meals #{:lunch :dinner} :minutes 30
    :starch :polenta :protein :beans
    :fixed [[:tomatoes 150] [:pepper 100] [:rapeseed-oil 10] [:pumpkin-seeds 15]] :season [:cumin]
    :steps [(tk "Fry the pepper in dice in the oil for 5 minutes.")
            (tk "Add the tomatoes, the beans and the cumin, with chilli if you like it hot. Simmer for 15 minutes.")
            (tk "Stir the polenta into four times as much hot salted water and let it swell for as long as the packet says.")
            (tk "Scatter the pumpkin seeds on top.")]}
   {:id "herb-quark" :name (tk "Potatoes with herb dip")
    :meals #{:lunch :dinner} :minutes 35
    :starch :potato :protein :quark
    :fixed [[:pepper 80] [:cucumber 60] [:linseed 10] [:rapeseed-oil 10]] :season [:herbs]
    :steps [(tk "Boil the potatoes in their skins for about 25 minutes.")
            (tk "Stir the [quark=quark|yoghurt] with the oil, the linseed, the herbs and a pinch of iodised salt.")
            (tk "Serve with the pepper and the cucumber in strips.")]}
   {:id "salmon-potatoes" :name (tk "Salmon with potatoes and broccoli")
    :meals #{:lunch :dinner} :minutes 30
    :starch :potato :protein :salmon
    :fixed [[:broccoli 200] [:olive-oil 10]] :season [:lemon]
    :steps [(tk "Peel the potatoes and boil them in salted water for 20 minutes.")
            (tk "Bake the salmon in the oven at 180 °C for about 12 minutes, until it flakes.")
            (tk "Steam the broccoli for 5 minutes. Finish everything with the oil and lemon juice.")]}
   {:id "chicken-rice" :name (tk "Chicken rice bowl")
    :meals #{:lunch :dinner} :minutes 25
    :starch :rice :protein :chicken
    :fixed [[:carrots 100] [:cucumber 100] [:rapeseed-oil 10]] :season [:soy-sauce :lemon]
    :steps [(tk "Cook the rice in salted water.")
            (tk "Cut the chicken into strips and fry it in the oil until no piece is pink inside.")
            (tk "Grate the carrots and slice the cucumber.")
            (tk "Put everything in a bowl. Season with lemon juice and [soy-sauce=the soy sauce|salt].")]}
   {:id "meat-sauce" :name (tk "Pasta with meat sauce")
    :meals #{:lunch :dinner} :minutes 35
    :starch :pasta :protein :mince
    :fixed [[:tomatoes 200] [:carrots 80] [:onion 60] [:olive-oil 10]] :season [:herbs]
    :steps [(tk "Chop the onion and grate the carrots.")
            (tk "Brown the minced beef well in the oil and fry the vegetables with it for 3 minutes.")
            (tk "Add the tomatoes and the herbs and simmer for 20 minutes. Season with iodised salt.")
            (tk "Meanwhile cook the pasta and serve the sauce on it.")]}
   {:id "alpine-macaroni" :name (tk "Alpine macaroni with apple")
    :meals #{:lunch :dinner} :minutes 30
    :starch :pasta :protein :cheese
    :fixed [[:potato 100] [:milk 100] [:onion 80] [:apple 150] [:rapeseed-oil 10]]
    :steps [(tk "Dice the potatoes and boil them in salted water for 5 minutes. Add the pasta and cook both until done.")
            (tk "Slice the onion and fry it in the oil until brown.")
            (tk "Drain the pan, stir in the milk and the grated cheese and let it melt.")
            (tk "Cut up the apple and stew it with a little water for 10 minutes. Serve it with the pasta, with the onion on top.")]}
   {:id "cod-tray" :name (tk "Cod with potatoes from the oven")
    :meals #{:lunch :dinner} :minutes 40
    :starch :potato :protein :cod
    :fixed [[:courgette 120] [:tomatoes 120] [:olive-oil 10]] :season [:herbs :lemon]
    :steps [(tk "Slice the potatoes thinly, mix them with the oil and iodised salt and bake them on a tray at 200 °C for 20 minutes.")
            (tk "Spread the courgette in slices and the tomatoes over them. Lay the cod on top with the herbs and lemon juice.")
            (tk "Bake for another 15 minutes, until the fish flakes.")]}
   {:id "quinoa-salad" :name (tk "Quinoa salad with beans, to take along")
    :meals #{:lunch :dinner} :minutes 25
    :starch :quinoa :protein :beans
    :fixed [[:sweetcorn 80] [:pepper 120] [:olive-oil 10]] :season [:lemon :cumin]
    :steps [(tk "Rinse the quinoa and simmer it in twice as much salted water for 15 minutes. Let it cool.")
            (tk "Dice the pepper. Mix it with the quinoa, the beans and the sweetcorn.")
            (tk "Season with the oil, lemon juice, cumin and iodised salt. It keeps for two days in the fridge.")]}
   {:id "mushroom-risotto" :name (tk "Risotto with mushrooms and peas")
    :meals #{:lunch :dinner} :minutes 35
    :starch :rice :protein :cheese
    :fixed [[:peas 150] [:mushrooms 150] [:onion 50] [:olive-oil 10]] :season [:lemon]
    :steps [(tk "Chop the onion and fry it in the oil with the mushrooms in slices for 5 minutes.")
            (tk "Stir in the rice (risotto rice). Add hot salted water a ladle at a time and stir for 18 minutes.")
            (tk "Let the peas warm through for the last 3 minutes.")
            (tk "Stir in the grated cheese and a little lemon juice.")]}
   {:id "beef-stir-fry" :name (tk "Beef and vegetable stir-fry with rice")
    :meals #{:lunch :dinner} :minutes 25
    :starch :rice :protein :beef
    :fixed [[:pepper 120] [:carrots 80] [:leek 60] [:rapeseed-oil 10]] :season [:soy-sauce :ginger]
    :steps [(tk "Cook the rice in salted water.")
            (tk "Fry the beef in the hot oil for 2 minutes and take it out.")
            (tk "Cut the pepper, the carrots and the leek into thin strips and fry them for 5 minutes.")
            (tk "Add the beef again. Season with grated ginger and [soy-sauce=the soy sauce|salt].")]}
   {:id "lentil-dal" :name (tk "Red lentil dal with rice")
    :meals #{:lunch :dinner} :minutes 30
    :starch :rice :protein :red-lentils
    :fixed [[:carrots 100] [:spinach 100] [:coconut-milk 50] [:rapeseed-oil 10]] :season [:curry :ginger]
    :steps [(tk "Cook the rice in salted water.")
            (tk "Fry the curry powder and grated ginger in the oil for a moment. Add the carrots in small dice.")
            (tk "Add the lentils, the coconut milk and three times as much water as lentils. Simmer for 15 minutes.")
            (tk "Stir in the spinach and season with iodised salt.")]}
   {:id "chicken-pasta" :name (tk "Pasta with chicken and courgette")
    :meals #{:lunch :dinner} :minutes 25
    :starch :pasta :protein :chicken
    :fixed [[:courgette 150] [:tomatoes 150] [:olive-oil 10]] :season [:herbs :lemon]
    :steps [(tk "Cook the pasta in salted water.")
            (tk "Dice the chicken and fry it in the oil until no piece is pink inside.")
            (tk "Add the courgette in thin slices, the tomatoes and the herbs and simmer for 8 minutes.")
            (tk "Mix with the pasta. Season with lemon juice and iodised salt.")]}
   {:id "potato-soup" :name (tk "Potato and leek soup with beans")
    :meals #{:lunch :dinner} :minutes 35
    :starch :potato :protein :beans
    :fixed [[:leek 120] [:carrots 100] [:rapeseed-oil 10] [:pumpkin-seeds 15]] :season [:herbs]
    :steps [(tk "Slice the leek and the carrots and fry them in the oil for 5 minutes.")
            (tk "Dice the potatoes, add them and cover everything with water. Simmer for 20 minutes.")
            (tk "Blend half of it if you like it creamy. Warm the beans in it and season with the herbs and iodised salt.")
            (tk "Scatter the pumpkin seeds on top.")]}
   {:id "tortilla" :name (tk "Spanish potato omelette")
    :meals #{:lunch :dinner} :minutes 35
    :starch :potato :protein :eggs
    :fixed [[:onion 80] [:pepper 120] [:olive-oil 10]] :season [:herbs]
    :steps [(tk "Slice the potatoes, the onion and the pepper thinly. Cook them in the oil on a low heat with the lid on for 20 minutes.")
            (tk "Beat the eggs with the herbs and iodised salt and pour them over.")
            (tk "Let it set with the lid on for about 8 minutes. It also tastes good cold.")]}
   {:id "keto-omelette" :name (tk "Spinach omelette with avocado")
    :meals #{:breakfast :lunch :dinner} :minutes 15 :keto? true
    :protein :eggs
    :fixed [[:spinach 150] [:cheese 30] [:avocado 80] [:olive-oil 10]]
    :steps [(tk "Let the spinach wilt in the oil.")
            (tk "Beat the eggs with iodised salt, pour them over, put the [cheese=cheese|olives] on top and let it set with the lid on.")
            (tk "Serve with the avocado.")]}
   {:id "keto-bowl" :name (tk "Bowl with chia and berries")
    :meals #{:breakfast} :minutes 5 :keto? true
    :protein :quark
    :fixed [[:berries 80] [:chia 15] [:walnuts 30]] :season [:cinnamon]
    :steps [(tk "Stir the chia seeds into the [quark=quark|yoghurt] and leave it for 5 minutes, or overnight in the fridge.")
            (tk "Put the berries, the [walnuts=nuts|pumpkin seeds] and the cinnamon on top.")]}
   {:id "keto-smoked-salmon" :name (tk "Smoked salmon with avocado and cucumber")
    :meals #{:breakfast} :minutes 10 :keto? true
    :protein :smoked-salmon
    :fixed [[:avocado 100] [:cucumber 100] [:olive-oil 10]] :season [:lemon :herbs]
    :steps [(tk "Slice the avocado and the cucumber.")
            (tk "Lay the salmon on top. Season with the oil, lemon juice and herbs.")]}
   {:id "keto-tofu-scramble" :name (tk "Scrambled tofu with mushrooms and avocado")
    :meals #{:breakfast} :minutes 15 :keto? true
    :protein :tofu
    :fixed [[:avocado 80] [:spinach 100] [:mushrooms 80] [:rapeseed-oil 10]] :season [:turmeric]
    :steps [(tk "Crumble the tofu and fry it in the oil with the turmeric and the mushrooms in slices for 7 minutes.")
            (tk "Add the spinach until it wilts. Season with iodised salt and serve with the avocado.")]}
   {:id "keto-salmon-kale" :name (tk "Salmon with kale and pumpkin seeds")
    :meals #{:lunch :dinner} :minutes 20 :keto? true
    :protein :salmon
    :fixed [[:kale 200] [:olive-oil 20] [:pumpkin-seeds 25]] :season [:lemon]
    :steps [(tk "Bake the salmon in the oven at 180 °C for about 12 minutes, until it flakes.")
            (tk "Cut the kale into strips and fry it in the oil for 5 minutes.")
            (tk "Season with lemon juice and iodised salt and scatter the pumpkin seeds on top.")]}
   {:id "keto-tofu-coconut" :name (tk "Tofu with broccoli in coconut sauce")
    :meals #{:lunch :dinner} :minutes 20 :keto? true
    :protein :tofu
    :fixed [[:broccoli 200] [:coconut-milk 100] [:rapeseed-oil 10] [:pumpkin-seeds 15]] :season [:ginger :curry]
    :steps [(tk "Dice the tofu and fry it in the oil until golden.")
            (tk "Add the curry powder, grated ginger, the broccoli in florets and the coconut milk. Simmer for 6 minutes.")
            (tk "Season with iodised salt and scatter the pumpkin seeds on top.")]}
   {:id "keto-chicken" :name (tk "Chicken with courgette and mushrooms")
    :meals #{:breakfast :lunch :dinner} :minutes 25 :keto? true
    :protein :chicken
    :fixed [[:courgette 200] [:mushrooms 100] [:avocado 80] [:olive-oil 20]] :season [:herbs :lemon]
    :steps [(tk "Cut the chicken into strips and fry it in half of the oil until no piece is pink inside. Take it out.")
            (tk "Slice the courgette and the mushrooms and fry them in the rest of the oil for 6 minutes.")
            (tk "Mix with the chicken, the herbs, lemon juice and iodised salt. Serve with the avocado.")]}
   {:id "keto-beef-pan" :name (tk "Minced beef pan with courgette")
    :meals #{:lunch :dinner} :minutes 25 :keto? true
    :protein :mince
    :fixed [[:courgette 200] [:spinach 100] [:cheese 30] [:olive-oil 10]] :season [:herbs :cumin]
    :steps [(tk "Brown the minced beef well in the oil with the cumin.")
            (tk "Add the courgette in dice for 6 minutes, then the spinach and the herbs until the spinach wilts.")
            (tk "Season with iodised salt and put the [cheese=cheese|olives] on top.")]}])

(def recipe "A recipe by its id." (into {} (map (juxt :id identity)) recipes))

;; ---------------------------------------------------------------------------
;; Which recipes

(defn- kind-of
  "The food itself or what stands in for it, for this athlete; nil when they eat neither."
  [athlete keto? food]
  (let [out (eating/ruled-out athlete)]
    (first (remove #(some out (:has (foods %)))
                   (concat [food] (stand-ins food) (when keto? (keto-stand-ins food)))))))

(defn fitted
  "The recipe with the foods this athlete eats, nil when one of them has nothing to stand in for it. Only a seasoning is
  left out without one."
  [athlete {:keys [starch protein fixed fruit season keto?] :as r}]
  (let [kind (partial kind-of athlete keto?)]
    (when (and (= (boolean keto?) (eating/keto? athlete))
               (every? kind (remove nil? (concat [starch protein] (map first fixed)))))
      (assoc r
             :starch (some-> starch kind) :protein (kind protein) :fruit (some-> fruit kind)
             :fixed (mapv (fn [[food g]] [(kind food) g]) fixed)
             :season (vec (keep kind season))))))

(defn- meaty? [{:keys [protein]}] (contains? (:has (foods protein)) :meat))
(defn- beany? "With a lot of fibre." [{:keys [protein]}] (contains? #{:red-lentils :chickpeas :beans} protein))

(defn for-meal
  "The recipes for `meal` (\"breakfast\", \"lunch\", \"dinner\") that suit the athlete, fitted, in the order to show
  them.
  Favourites come first, then the others, another one each day (`turn`, the number of the day). Lunch and dinner of a
  day start half a round apart. What the athlete doesn't want is left out. With mostly plants the ones with meat come
  last, and before a race (`:loading?`) those with beans, chickpeas or lentils. `marks`: {id \"favourite\"|\"hidden\"}."
  [meal athlete marks turn]
  (let [fit    (filterv #(and ((:meals %) (keyword meal)) (not= "hidden" (get marks (:id %))))
                        (keep #(fitted athlete %) recipes))
        rotate (fn [rs]
                 (let [n (count rs)]
                   (when (pos? n)
                     (let [from (mod (+ turn (if (= "dinner" meal) (quot n 2) 0)) n)]
                       (concat (drop from rs) (take from rs))))))
        last?  #(or (and (:loading? athlete) (beany? %))
                    (and (= "mostly-plants" (:way athlete)) (meaty? %)))
        {fav true others false} (group-by #(= "favourite" (get marks (:id %))) fit)]
    (vec (concat (rotate fav) (rotate (remove last? others)) (rotate (filter last? others))))))

;; ---------------------------------------------------------------------------
;; The list of them

(def ^:private poor-in-protein
  "These bowls get pea protein stirred in when it is missing."
  #{:coconut-yog :soy-yoghurt})

(defn- plain "Lower case and without accents, so that \"creme\" finds \"Crème\"." [s]
  (reduce (fn [s [from to]] (str/replace s from to)) (str/lower-case (or s ""))
          [[#"[àâä]" "a"] [#"[éèêë]" "e"] [#"[îï]" "i"] [#"[ôö]" "o"] [#"[ûùü]" "u"] ["ç" "c"] ["œ" "oe"]]))

(defn listing
  "The recipes that suit the athlete, fitted, each with its :mark, for the list. `q`: words that all have to be in the
  name or the ingredients, as `t` translates them; `meal`: \"breakfast\" or \"main\"; `mark`: \"favourite\" or
  \"hidden\". nil or blank for all."
  [athlete marks {:keys [q meal mark]} t]
  (let [asked (remove str/blank? (str/split (plain q) #"\s+"))
        text  (fn [{:keys [name starch protein fixed fruit season]}]
                (let [all (remove nil? (concat [starch protein fruit (when (poor-in-protein protein) :pea-protein)]
                                             (map first fixed) season))]
                  (plain (str/join " " (map t (cons name (map (comp :label foods) all)))))))]
    (for [r recipes
          :let [r (some-> (fitted athlete r) (assoc :mark (get marks (:id r))))]
          :when (and r
                     (or (str/blank? meal) ((:meals r) (if (= "breakfast" meal) :breakfast :dinner)))
                     (or (str/blank? mark) (= mark (:mark r)))
                     (every? #(str/includes? (text r) %) asked))]
      r)))

;; ---------------------------------------------------------------------------
;; How much

(def ^:private limits
  "The least and the most g of a food in one portion, so that it stays a plate a person can eat."
  {:oats [30 110] :oats-gf [30 110] :rice [30 120] :pasta [30 130] :pasta-gf [30 130] :potato [150 400]
   :polenta [30 90] :quinoa [30 120] :millet [30 100] :buckwheat-flour [40 110] :bread [50 250] :bread-gf [50 250]
   :red-lentils [30 100] :chickpeas [60 200] :beans [60 200] :tofu [60 240] :eggs [55 220] :chicken [60 200]
   :mince [60 200] :beef [60 200] :salmon [60 200] :smoked-salmon [50 160] :cod [80 240] :cheese [30 80]
   :quark [80 250] :quark-lf [80 250] :soy-yoghurt [100 250]
   :coconut-yog [100 200] :pea-protein [5 50]})

(defn- g-of "The g of carbohydrate (0) or protein (1) in `g` grams of a food." [food g nutrient]
  (* g (/ (get-in foods [food :per nutrient] 0) 100.0)))

(defn sum-of
  "How much of a nutrient, by its place in :per, is in `items`, [[food g]]."
  [items nutrient]
  (reduce + 0 (for [[food g] items :when g] (g-of food g nutrient))))

(defn- step-of [food] (let [{:keys [step portion]} (foods food)] (or step portion 10)))

(defn- weigh "g of `food` for `goal` g of a nutrient, within its limits, rounded to what one can weigh or count."
  [food goal nutrient]
  (let [[lo hi] (limits food) step (step-of food)]
    (min hi (max lo (eating/round-to step (/ goal (/ (get-in foods [food :per nutrient]) 100.0)))))))

(def ^:private side-limits "What comes beside a recipe when carbohydrate is still missing: [food most-g]."
  {:breakfast [[:bread 150] [:banana 120] [:juice 300] [:dates 80]]
   :main      [[:bread 200] [:juice 300] [:banana 120] [:dates 80]]})

(defn- balance
  "The starch and the protein food for what `fixed` leaves of the goals. Each brings a bit of the other's nutrient, so
  the two are weighed in turns until nothing moves. `kept`: the g of the protein food when that is settled."
  [{:keys [starch protein kept]} fixed carbs protein-goal]
  (loop [s 0 p 0 n 0]
    (let [p' (weigh protein (- protein-goal (sum-of fixed 1) (if starch (g-of starch s 1) 0)) 1)
          ;; beans and the like bring at most 60% of the carbohydrate, so that they don't push the main one
          ;; off the plate
          p' (if (and starch (> (get-in foods [protein :per 0]) 10))
               (max (first (limits protein))
                    (min p' (eating/round-to (step-of protein)
                                             (/ (* 60 (- carbs (sum-of fixed 0))) (get-in foods [protein :per 0])))))
               p')
          p' (or kept p')
          s' (if starch (weigh starch (- carbs (sum-of fixed 0) (g-of protein p' 0)) 0) 0)]
      (if (or (= [s p] [s' p']) (= n 12))
        (into (if starch [[starch s']] []) [[protein p']])
        (recur s' p' (inc n))))))

(def ^:private protein-sides "What comes beside a recipe that can't hold enough protein, the first one the athlete eats."
  [:quark :quark-lf :tofu :pea-protein])

(defn- starchy-side
  "What to eat beside it for `missing` g of carbohydrate, [[food g]]: the first that covers it, a second one for the
  rest; nothing for less than half a slice of bread. A bread recipe gets no more bread."
  [athlete meal starch missing]
  (loop [missing missing [[food most] & more] (side-limits (if (= "breakfast" meal) :breakfast :main)) out []]
    (if-not food
      out
      (let [kind (kind-of athlete false food)
            g    (if (or (= kind starch) (< missing 10))
                   0
                   (min most (eating/round-to (step-of kind) (/ missing (g-of kind 1 0)))))]
        (recur (- missing (g-of kind g 0)) more (cond-> out (pos? g) (conj [kind g])))))))

(defn- protein-side [athlete]
  (let [out (eating/ruled-out athlete)] (first (remove #(some out (:has (foods %))) protein-sides))))

(defn portion
  "One athlete's portion of a `fitted` recipe: {:items [[food g]] :side [[food g]]}. `target`: {:carbs :protein}, the g
  of the meal; :carbs is nil on keto. What the recipe can't hold comes as a side."
  [athlete meal {:keys [starch protein fixed fruit] :as r} target]
  (let [goal   (:protein target)
        carbs  (:carbs target)
        whole  (fn [fixed side & [r']]
                 (into (balance (or r' r) fixed (when carbs (- carbs (sum-of side 0))) (- goal (sum-of side 1))) fixed))
        miss   (fn [items side] (if starch (- carbs (sum-of items 0) (sum-of side 0)) 0))
        fruit? (and fruit (>= (miss (whole fixed []) []) (/ (g-of fruit (step-of fruit) 0) 2)))
        fixed  (cond-> fixed fruit? (conj [fruit (step-of fruit)]))
        base   (whole fixed [])
        short  (- goal (sum-of base 1))
        ;; a bean stew stays one, whatever the side brings
        r'     (cond-> r (> (get-in foods [protein :per 0]) 10) (assoc :kept (get (into {} base) protein)))
        more   (when (>= short 8) (if (poor-in-protein protein) :pea-protein (protein-side athlete)))
        more   (when more [more (weigh more short 1)])
        in-it? (and more (poor-in-protein protein))
        fixed' (cond-> fixed in-it? (conj more))
        side   (if (and more (not in-it?)) [more] [])
        side   (into side (starchy-side athlete meal starch (miss (whole fixed' side r') side)))]
    {:items (whole fixed' side r') :side side}))

(def usual
  "A usual portion, for the others at the table: a bit more than a quarter of what an adult of 65 kg eats on a
  day with little sport (4 g of carbohydrate per kg), and the protein of a normal meal. The app's own choice."
  {:carbs 75 :protein 28})

(defn usual-for "The `target` of a usual portion of `r`." [r] (cond-> usual (:keto? r) (dissoc :carbs)))

(defn cook
  "What to weigh for `people` at the table, the athlete among them: {:items [[food g]] :side [[food g]] :share}. :side
  is for the athlete alone, :share the part of the pan (0-1) that is theirs. The pan is mixed, so
  with the athlete's part of the carbohydrate comes the same part of the protein: there is more of the protein food in
  it when a usual mix would leave them short. Without a `target` (amounts are off, or for
  a doctor to say) the g are nil."
  [athlete meal r target people]
  (if-not target
    {:items (mapv (fn [food] [food nil]) (remove nil? (concat [(:starch r) (:protein r)] (map first (:fixed r)))))
     :side [] :share nil}
    (let [own    (portion athlete meal r target)
          others (:items (portion athlete meal r (usual-for r)))
          n      (dec people)
          by     (into {} (:items own))
          by-2   (into {} others)
          order  (distinct (map first (concat (:items own) (when (pos? n) others))))
          size   #(sum-of % (if (:starch r) 0 1)) ; by the carbohydrate, on keto by the protein
          pan    (mapv (fn [food] [food (+ (by food 0) (* n (by-2 food 0)))]) order)
          mine   (sum-of (:items own) 1)
          share  #(/ (size (:items own)) (size %))
          food   (if (by :pea-protein) :pea-protein (:protein r))
          more   (fn [items] (mapv (fn [[f g]] [f (cond-> g (= f food) (+ (step-of f)))]) items))
          items  (->> (iterate more pan)
                      (take 200)
                      (some #(when (or (zero? n) (<= (- mine 8) (* (share %) (sum-of % 1)))) %)))
          items  (or items pan)]
      {:items items :side (:side own) :share (share items)})))

;; ---------------------------------------------------------------------------
;; What it is good for

(def ^:private reference
  "The nutrients a recipe can be good for: their place in :per and what an adult needs in a day, by the reference values
  of the European Food Safety Authority, the higher one of women and men (zinc: with
  600 mg of phytate a day; omega-3: 0.5% of 2300 kcal). Sources: docs/research/eating.md, \"Recipes\"."
  [[(tk "Iron") 2 16] [(tk "Calcium") 3 950] [(tk "Vitamin B12") 4 4] [(tk "Zinc") 5 11.7] [(tk "Omega-3 fats") 6 1.3]])

(defn good-for
  "Up to three nutrients of which `items`, the athlete's own portion, bring at least 15% of a day. The ones
  that are easy to miss with this way of eating (`eating/nutrients`) come first, then the one it brings the most of."
  [athlete items]
  (let [easy  (set (map :name (eating/nutrients athlete)))]
    (->> (for [[label i day] reference] [label (/ (sum-of items i) (double day))])
         (filter #(>= (second %) 0.15))
         (sort-by (fn [[label part]] [(if (easy label) 0 1) (- part)]))
         (take 3) (mapv first))))

(def pea-step (tk "Stir the pea protein powder into the yoghurt."))

(defn steps
  "The steps of a `fitted` recipe, for the items that `cook` gave. `tr` translates a text. \"[milk=milk|plant drink]\" in
  one stands for the food that goes in: the first words when it is the food itself (or its lactose-free or gluten-free
  kind), else the second ones, so that nobody reads of a food they leave out."
  [r items tr]
  (let [uses (set (concat (map first items) (:season r)))
        uses (into uses (keep {:milk-lf :milk :quark-lf :quark :soy-sauce-gf :soy-sauce}) uses)]
    (for [s (cond-> (:steps r) (uses :pea-protein) (conj pea-step))]
      (str/replace (tr s) #"\[([a-z-]+)=([^|\]]*)\|([^\]]*)\]"
                   (fn [[_ food itself other]] (if (uses (keyword food)) itself other))))))
