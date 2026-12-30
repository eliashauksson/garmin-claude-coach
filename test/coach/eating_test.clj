(ns coach.eating-test
  "coach.eating against the table of the plan (docs/plans/s33-plan.md), the amounts of training-principles.md, a second
  estimate of a day's energy, food values and food facts typed in here by hand."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.eating :as eating]
            [coach.fuel :as fuel]
            [coach.own :as own]
            [coach.plan-rules :as rules]))

(def me {:way "everything" :avoid [] :kg 70 :amounts? true})
(defn- run [m & [hard]] {:kind :run :min m :hard (boolean hard)})
(defn- ride [m & [hard]] {:kind :ride :min m :hard (boolean hard)})
(def very-long [(ride 300)])

(deftest the-table
  (testing "g carbohydrate per kg, at, below and above each limit"
    (doseq [[sessions tomorrow band]
            [[[] [] [3 5]] [[(run 49)] [] [3 5]] [[(run 50)] [] [5 7]] [[(run 39 true)] [] [3 5]]
             [[(run 40 true)] [] [5 7]] [[(run 89)] [] [5 7]] [[(run 90)] [] [6 8]]
             [[(ride 180 true)] [] [6 8]] [[(ride 181 true)] [] [8 10]] [[(ride 181)] [] [6 8]]
             [[(ride 210)] [] [6 8]] [[(ride 211)] [] [8 10]] [[(ride 360)] [] [8 10]] [[(ride 361)] [] [8 12]]
             [[(run 30) (ride 60)] [] [6 8]]        ; the day's sessions together
             ;; the day before
             [[] [(ride 211)] [5 6]] [[] [(ride 210)] [3 5]] [[(run 60)] very-long [5 7]] [[(run 120)] very-long [6 8]]
             ;; strength and gentle sports, however long
             [[{:kind :strength :min 45}] [] [3 5]] [[{:kind :strength :min 60}] [] [5 7]]
             ;; and with a bit of another sport they stay it: at most one hour of them counts
             [[{:kind :other :min 210} (ride 10)] [] [5 7]] [[(ride 60) {:kind :strength :min 45}] [] [6 8]]
             [[(ride 151) {:kind :other :min 300}] [] [8 10]] [[(ride 150) {:kind :other :min 300}] [] [6 8]]
             [[{:kind :other :min 480}] [] [5 7]] [[] [{:kind :other :min 480}] [3 5]]]]
      (is (= band (:band (eating/need sessions tomorrow me))) (pr-str sessions tomorrow))))
  (testing "lower carb: less on short and easy days only"
    (let [low (assoc me :way "lower-carb")]
      (doseq [[sessions tomorrow band] [[[] [] [3 4]] [[(run 60)] [] [4 5]] [[(run 60 true)] [] [5 7]]
                                        [[(run 120)] [] [6 8]] [[] very-long [5 6]]]]
        (is (= band (:band (eating/need sessions tomorrow low))) (pr-str sessions tomorrow))))))

;; ---------------------------------------------------------------------------
;; A second definition of what a day can hold: its energy, from the basal rate and the METs of the Compendium of
;; Physical Activities. 1 g carbohydrate has 4 kcal.

(def met {:run 9.5 :ride 7.5 :swim 7 :hike 6 :mountain 7 :ski 7 :strength 4.5 :other 4})
(defn- energy-per-kg [kind minutes] (+ (* 1.5 24) (* (dec (met kind)) (/ minutes 60.0))))

(deftest nobody-is-asked-to-eat-more-than-fits
  (let [ids   (concat (keys rules/sessions) (keys rules/own-sessions))
        rows  (for [id ids minutes (range 0 721 10) tomorrow [[] very-long]
                    :let [w    {:session_id id}
                          kind (or (rules/kind w) (keyword (own/family id)))
                          s    (if (zero? minutes) [] [{:kind kind :min minutes :hard (rules/hard? w)}])
                          top  (second (:band (eating/need s tomorrow me)))]]
                {:id id :min minutes :share (/ (* 4 top) (energy-per-kg kind minutes))})]
    (is (> (count rows) 5000) "every session is looked at")
    (is (empty? (filter #(>= (:share %) 0.8) rows)) "carbohydrate below 80% of the day's energy")
    (testing "nor by the g the page shows, also with two sports on a day and for light athletes"
      (doseq [kg [45 95] a [:run :ride :hike :other] b [:strength :other :swim] hard? [true false]
              minutes (range 0 721 60) more [0 10 60 120]
              :let [day    [{:kind a :min minutes :hard hard?} {:kind b :min more}]
                    top    (second (:carbs (eating/day day [] (assoc me :kg kg))))
                    energy (* kg (+ (energy-per-kg a minutes) (- (energy-per-kg b more) 36)))]]
        (is (< (* 4 top) (* 0.8 energy)) (pr-str kg day top))))))

(deftest during-a-session
  (testing "g carbohydrate per hour, by hand from training-principles.md"
    (doseq [[session per-hour]
            [[(run 90) nil] [(run 91) [30 60]] [(run 150) [30 60]] [(run 151) [60 90]] [(run 301) [30 50]]
             [(ride 119) nil] [(ride 120) [30 60]] [(ride 240) [30 60]] [(ride 240 true) [60 90]]
             [(ride 150 true) [60 90]] [(ride 149 true) [30 60]]
             [{:kind :swim :min 90} nil] [{:kind :swim :min 95} [30 60]]
             [{:kind :hike :min 90} nil] [{:kind :hike :min 300} [30 50]] [{:kind :mountain :min 300} [30 50]]
             [{:kind :ski :min 200} [30 50]] [{:kind :strength :min 100} nil]]]
      (is (= per-hour (:per_hour (first (eating/during [session])))) (pr-str session))))
  (testing "a ride and the run off it are one effort: 100 min and 25 min count as 125"
    (is (= [[30 60] [30 60]]
           (map :per_hour (eating/during [(assoc (ride 100) :block 1) (assoc (run 25) :block 1)]))))
    (is (= [nil nil] (map :per_hour (eating/during [(ride 100) (run 25)]))) "two sessions apart aren't")))

;; ---------------------------------------------------------------------------
;; Meals

(def per-100
  "g carbohydrate and protein per 100 g, typed in from the Swiss Food Composition Database 7.1, by its food IDs.
  Bread with jam: 50 g bread (10446) and 20 g jam (696). The pea protein is from a label."
  {"oats" [59.5 13.5] #_198 "oats-gf" [59.5 13.5] "bread" [44.6 9.2] #_10446 "bread-gf" [44.6 9.2]
   "bread-jam" [(/ (+ (* 50 0.446) (* 20 0.587)) 0.70) (/ (+ (* 50 0.092) (* 20 0.005)) 0.70)]
   "bread-jam-gf" [(/ (+ (* 50 0.446) (* 20 0.587)) 0.70) (/ (+ (* 50 0.092) (* 20 0.005)) 0.70)]
   "rice" [25.8 2.5] #_1066 "potato" [15.6 2.0] #_1057 "pasta" [31.2 5.9] #_1063 "pasta-gf" [31.2 5.9]
   "juice" [9.6 0.6] #_576 "dried-fruit" [64.7 2.4] #_384 "banana" [19.7 1.1] #_381 "berries" [5.8 1.2] #_390
   "milk" [4.8 3.2] #_1194 "milk-lf" [4.8 3.2] "soy-drink" [1.5 3.6] #_14129 "oat-drink" [7.8 0.5] #_14130
   "coconut-drink" [2.8 0.4] #_14132 "quark" [4.2 10.6] #_71 "quark-lf" [4.2 10.6] "soy-yoghurt" [1.1 3.9] #_13452
   "coconut-yog" [5.0 0.7] #_14170 "pea-protein" [2 78] "eggs" [0.3 12.6] #_290 "chicken" [0 24.6] #_22
   "meat" [0 20.1] #_1105 "fish" [0 19.9] #_194 "tofu" [2.9 14.7] #_14120 "chickpeas" [16.8 7.3] #_1059
   "cheese" [0 26.4] "beans" [14.5 7.7]
   "lentils" [13.5 8.8] #_1060 "vegetables" [4.5 2] "pepper-broc" [4.5 2] "green-veg" [3 3]})
(def grams-of-one "A slice or a piece."
  {"bread" 50 "bread-gf" 50 "bread-jam" 70 "bread-jam-gf" 70 "banana" 120 "eggs" 55})

(defn- brings "g of nutrient `n` in one idea for a meal." [n items]
  (reduce + 0 (for [{:keys [food amount]} items :when amount]
                (* 0.01 amount (get grams-of-one food 1) (nth (per-100 food) n)))))

(defn- during-carbs "g carbohydrate eaten during a day's sessions, the middle." [day]
  (reduce + (for [{{:keys [per_hour] :as s} :session} (:meals day) :when per_hour]
              (* (/ (reduce + per_hour) 2) (/ (:min s) 60.0)))))

(defn- eaten
  "[least most] g of nutrient `n` in a day, whichever ideas are chosen, with what is eaten during the sessions
  (carbohydrate only, the middle)."
  [day n]
  (let [during (if (pos? n) 0 (during-carbs day))
        ideas  (for [m (:meals day) :when (:ideas m)] (map #(brings n %) (:ideas m)))]
    [(+ during (reduce + (map #(apply min %) ideas))) (+ during (reduce + (map #(apply max %) ideas)))]))

(def avoid-sets [[] ["gluten"] ["lactose"] ["milk"] ["soy"] ["nuts"] ["eggs" "fish"] ["milk" "soy" "gluten"]
                 (vec (keys eating/avoidable))])
(def some-days
  [[] [(run 45)] [(run 60 true)] [(ride 120)] [(ride 240)] [(ride 420)]
   [{:kind :hike :min 300}] [{:kind :strength :min 60}]
   [(assoc (ride 180) :block 1) (assoc (run 30) :block 1)]
   [(assoc (run 60 true) :slot "PM")] [(assoc (ride 240) :slot "PM")]
   [(assoc (run 60) :slot "AM") (assoc {:kind :strength :min 60} :slot "PM")]])

(deftest the-meals-hold-what-the-day-asks-for
  (doseq [way (remove #{"keto"} (map :id eating/ways)) avoid avoid-sets kg [45 70 95] sessions some-days
          tomorrow [[] very-long]
          :let [day       (eating/day sessions tomorrow {:way way :avoid avoid :kg kg :amounts? true})
                [low high] (:carbs day)
                [least most] (eaten day 0)
                about     (pr-str way avoid kg sessions tomorrow)]]
    (is (<= (* 0.9 low) least most (* 1.1 high)) (str least "-" most " g, asked for " low "-" high ": " about))
    (is (>= (first (eaten day 1)) (* 0.8 (:protein day))) (str "protein: " about))))

(defn- by-id [day id] (first (filter #(= id (:id %)) (:meals day))))
(defn- order [sessions] (mapv :id (:meals (eating/day sessions [] me))))

(deftest ideas-for-a-meal
  (let [day    (eating/day [(run 60)] [] me)
        starch #{"rice" "pasta" "potato" "bread" "oats"}]
    (testing "two or more for each meal, none twice, on every way of eating"
      (doseq [way (map :id eating/ways) avoid (butlast avoid-sets)
              m   (:meals (eating/day [] [] (assoc me :way way :avoid avoid)))
              :let [ideas (:ideas m) about (pr-str way avoid (:id m))]]
        (is (<= 2 (count ideas)) about)
        (is (apply distinct? ideas) about)))
    (testing "a piece of meat, fish or tofu one can eat, also at 95 kg on a day without training"
      (is (every? #(<= 60 % 300)
                  (for [kg [45 95] way ["everything" "vegan"] avoid [[] ["milk"]]
                        m  (:meals (eating/day [] [] {:way way :avoid avoid :kg kg :amounts? true}))
                        {:keys [food amount]} (apply concat (:ideas m))
                        :when (#{"chicken" "meat" "fish" "tofu"} food)]
                    amount))))
    (testing "the ideas that stand together on a day have different starches at the big meals"
      (doseq [n (range 3)
              :let [mains (for [id ["breakfast" "lunch" "dinner"]]
                            (some starch (map :food (nth (:ideas (by-id day id)) n))))]]
        (is (apply distinct? mains) (pr-str mains))))))

(deftest beans-leave-room-for-the-starch
  (doseq [kg [45 70 95] avoid [[] ["soy" "eggs"]]
          idea (mapcat :ideas (:meals (eating/day [] [] {:way "vegan" :avoid avoid :kg kg :amounts? true})))
          :let [of     (fn [names] (brings 0 (filter #(names (:food %)) idea)))
                pulse  (of #{"chickpeas" "beans" "lentils"})
                starch (of #{"rice" "pasta" "potato" "bread"})]]
    (is (or (zero? pulse) (>= starch (* 0.5 pulse))) (pr-str kg avoid idea))))

(deftest the-meals-follow-the-training
  (testing "the session and the food after it stand where they are in the day"
    (is (= ["breakfast" "lunch" "snack" "dinner"] (order [])))
    (is (= ["breakfast" "during" "snack" "lunch" "dinner"] (order [(run 90)]) (order [(assoc (run 90) :slot "AM")])))
    (is (= ["breakfast" "lunch" "during" "snack" "dinner"] (order [(assoc (run 90) :slot "PM")])))
    (is (= ["breakfast" "during" "lunch" "during" "snack" "dinner"]
           (order [(assoc (run 30) :slot "AM") (assoc (run 90) :slot "PM")])) "after the longer one"))
  (testing "g carbohydrate of the first idea: more before the training and after it, more at dinner before a long day"
    (let [g (fn [sessions tomorrow id] (brings 0 (first (:ideas (by-id (eating/day sessions tomorrow me) id)))))
          am [(assoc (run 90) :slot "AM")] pm [(assoc (run 90) :slot "PM")]]
      (is (> (g am [] "breakfast") (g pm [] "breakfast")))
      (is (< (g am [] "lunch") (g pm [] "lunch")))
      (is (> (g pm [] "lunch") (g pm [] "dinner")))
      (is (> (g [] very-long "dinner") (* 1.3 (g [] very-long "lunch")))))))

(deftest a-label-for-the-carbohydrate-of-a-meal
  (let [carbs (fn [s n athlete] (into {} (keep (juxt :id :carb)) (:meals (eating/day s n athlete))))]
    (is (= {"breakfast" 0 "lunch" 0 "snack" 0 "dinner" 0 "during" nil} (assoc (carbs [] [] me) "during" nil)))
    (is (= 2 (get (carbs [] very-long me) "dinner")) "the evening before a very long day")
    (is (= 2 (get (carbs [(run 60 true)] [] me) "snack")) "after a hard session")
    (is (every? nil? (vals (carbs [(run 60 true)] [] (assoc me :way "keto")))))
    (testing "by hand: under 1.25 g per kg is low, from 1.75 high; a snack counts as 0.65 of a meal"
      (doseq [kg [45 70 95] s some-days n [[] very-long] m (:meals (eating/day s n (assoc me :kg kg))) :when (:carb m)
              :let [mean   (/ (reduce + (map #(brings 0 %) (:ideas m))) (count (:ideas m)))
                    per-kg (/ mean kg (if (= "snack" (:id m)) 0.65 1))]]
        (is (= (cond (< per-kg 1.25) 0 (< per-kg 1.75) 1 :else 2) (:carb m)) (pr-str kg s (:id m) per-kg))))))

(deftest a-very-long-hard-day-still-has-meals
  (testing "7 h with 60 to 90 g/h fill a light athlete's band, 540 g at most; the meals bring 2.2 g per kg all the same"
    (doseq [way (remove #{"keto"} (map :id eating/ways)) avoid avoid-sets
            :let [day           (eating/day [(ride 420 true)] [] {:way way :avoid avoid :kg 45 :amounts? true})
                  [least most]  (eaten day 0)]]
      (is (= [520 620] (:carbs day)) "60 g x 7 h + 99 g; 75 g x 7 h + 99 g, to 10 g")
      (is (>= (- least (during-carbs day)) (* 2.2 45 0.9)) (pr-str way avoid))
      (is (<= most (* 1.15 620)) (pr-str way avoid)))))

(def is-or-has
  "What each food is or contains, by hand, in the words of the ways and of `avoid`."
  {"oats" #{"gluten"} "bread" #{"gluten"} "bread-jam" #{"gluten"} "pasta" #{"gluten"} "oat-drink" #{"gluten"}
   "wholegrain" #{"gluten"} "white-bread" #{"gluten"}
   "milk" #{"milk" "lactose"} "milk-lf" #{"milk"} "yoghurt" #{"milk" "lactose"} "yoghurt-lf" #{"milk"}
   "quark" #{"milk" "lactose"} "quark-lf" #{"milk"} "cheese" #{"milk"}
   "soy-drink" #{"soy"} "soy-yoghurt" #{"soy"} "tofu" #{"soy"} "tempeh" #{"soy"} "nuts" #{"nuts"} "walnuts" #{"nuts"}
   "eggs" #{"eggs"} "chicken" #{"meat"} "meat" #{"meat"} "red-meat" #{"meat"}
   "fish" #{"fish"} "salmon" #{"fish"} "mussels" #{"fish"}})
(def leaves-out {"fish" #{"meat"} "vegetarian" #{"meat" "fish"} "vegan" #{"meat" "fish" "eggs" "milk"}})
(def sweet-or-starchy #{"oats" "bread" "rice" "pasta" "potato" "banana" "juice" "lentils" "beans" "chickpeas"})

(deftest nothing-the-athlete-leaves-out
  (let [id-of (into {} (map (fn [[id {:keys [label]}]] [label (name id)])) eating/foods)
        named (fn [athlete sessions]
                (concat (for [m (:meals (eating/day sessions [] athlete)) idea (:ideas m) i idea] (:food i))
                        (map id-of (mapcat :foods (eating/nutrients athlete)))))]
    (is (= (count id-of) (count eating/foods)) "each food has its own name")
    (doseq [way (map :id eating/ways) avoid avoid-sets sessions [[] [(ride 240)]]
            :let [foods (named {:way way :avoid avoid :kg 70 :amounts? true} sessions)
                  out   (into (get leaves-out way #{}) avoid)]]
      (is (every? some? foods) (pr-str way avoid))
      (is (empty? (filter #(some out (is-or-has %)) foods)) (pr-str way avoid))
      (when (= "keto" way) (is (empty? (filter sweet-or-starchy foods)))))
    (testing "gluten: the texts name no sandwich either"
      (let [texts (fn [avoid] (pr-str (:meals (eating/day [{:kind :hike :min 300}] [] (assoc me :avoid avoid)))))]
        (is (str/includes? (texts []) "sandwich"))
        (is (not (str/includes? (texts ["gluten"]) "sandwich")))))))

;; ---------------------------------------------------------------------------
;; What is shown

(defn- numbers? "Whether a day names any amount." [day]
  (boolean (or (:carbs day) (:protein day) (some :amount (apply concat (mapcat :ideas (:meals day))))
               (some :per_hour (map :session (:meals day))) (some :args (mapcat :lines (:meals day))))))

(deftest amounts-only-when-they-may-be-shown
  (let [long-day [(ride 240)]]
    (is (numbers? (eating/day long-day [] me)))
    (is (not (numbers? (eating/day long-day [] (dissoc me :kg)))) "no weight")
    (is (not (numbers? (eating/day long-day [] (assoc me :amounts? false)))) "switched off, or words only")
    (is (= [560 700] (:carbs (eating/day long-day [] me))) "8 and 10 g for each of 70 kg")
    (is (= [125 140] (map #(:protein (eating/day % [] me)) [long-day []])) "1.8 and 2.0 g per kg, to 5 g")))

(deftest the-day-in-words
  (let [title (fn [s n] (:title (eating/day s n me)))]
    (is (= ["A normal day of eating" "Eat a bit more today" "Eat more today" "Eat a lot more today"]
           (map #(title % []) [[] [(run 60)] [(run 120)] [(ride 240)]])))
    (is (= "Eat a bit more, for tomorrow" (title [] very-long) (title [(run 60)] very-long)))
    (is (= "Eat more today" (title [(run 120)] very-long)) "a long day already asks for more")
    (doseq [[s n] [[[(run 60)] []] [[(run 120)] []] [[(ride 240)] []] [[] very-long]]]
      (is (not (re-find #"today|tomorrow" (:later_title (eating/day s n me)))) "another day isn't called today"))))

(deftest the-whole-session
  (is (some #{{:text "About {0} g over the whole session." :args [180]}}
            (mapcat :lines (:meals (eating/day [(ride 240)] [] me))))
      "4 hours at 45 g, the middle of 30 and 60"))

(deftest keto-is-respected
  (let [day (eating/day [(ride 240)] [] (assoc me :way "keto"))]
    (is (nil? (:carbs day)) "no carbohydrate is asked for")
    (is (= 125 (:protein day)))
    (is (not-any? :per_hour (map :session (:meals day))))
    (is (= [1 1] (for [s [[(ride 120)] [(ride 120) (run 100)]]]
                   (count (re-seq #"(?i)keto" (pr-str (eating/day s [] (assoc me :way "keto")))))))
        "what it costs is said once, however many sessions")))

(deftest nothing-for-an-ill-athlete-to-dose
  (let [ill (assoc me :words-only true :amounts? false)]
    (doseq [way (map :id eating/ways) :let [a (assoc ill :way way)]]
      (is (not (re-find #"\d ?(g|mg|µg)\b(?! calcium per litre)|half a litre|gels"
                            (pr-str (eating/nutrients a)
                                    (eating/supplements a {:days some-days :month 1 :race-in 3})
                                    (map #(eating/day % [] a) some-days))))
          way))
    (testing "nor told that water is enough; an unread file sends nobody to the doctor"
      (doseq [s [[(run 45)] [(run 85)] [(ride 240)]]
              [flags said] [[{} #"Agree with your doctor"] [{:pending true} #"once the coach has read"]]]
        (is (every? #(re-find said (pr-str %)) (keep :lines (:meals (eating/day s [] (merge ill flags))))) (pr-str s))))
    (is (re-find #"15 µg" (pr-str (eating/nutrients me))) "the others see it")
    (testing "without grams: none for creatine either"
      (is (not (re-find #"\d g" (pr-str (eating/supplements (assoc me :way "vegan" :amounts? false)
                                                            {:days [[{:kind :strength :min 60}]] :month 7}))))))))

(deftest supplements-that-fit
  (let [summer (fn [& days] {:days days :month 7})
        names  (fn [athlete now] (map :name (eating/supplements athlete now)))
        gym    {:kind :strength :min 45}
        way    #(assoc me :way %)]
    (testing "none without a reason"
      (is (= [] (names me (summer [] [(run 60 true)] [gym])))))
    (testing "a long run, ride or swim: from where food during it is advised; a hike takes normal food"
      (is (= ["Gels or sports drink"] (names me (summer [] [(run 91)]))))
      (is (= ["Gels or sports drink"] (names me (summer [(ride 60 true)] [(ride 120)]))))
      (is (= [] (names me (summer [(run 90)] [(ride 119)] [{:kind :hike :min 300}]))))
      (is (= [] (names (way "keto") (summer very-long)))))
    (testing "strength training without meat"
      (is (= ["Creatine"] (names (way "vegetarian") (summer [gym]))))
      (is (= [] (names (way "vegetarian") (summer [(run 60)])) (names (way "fish") (summer [gym])))))
    (testing "vitamin D from October to March"
      (is (= [1 2 3 10 11 12] (filter #(= ["Vitamin D"] (names me {:days [] :month %})) (range 1 13)))))
    (testing "caffeine in the two weeks before a race, 3 mg per kg"
      (is (= [0 14] (filter #(seq (names me {:days [] :month 7 :race-in %})) [-1 0 14 15])))
      (is (= [[210] nil] (for [a [me (assoc me :amounts? false)]]
                           (:args (first (eating/supplements a {:days [] :month 7 :race-in 3})))))))
    (testing "vitamin B12 for a vegan, always, and alone when the rest is for their doctor"
      (is (= ["Vitamin B12"] (names (way "vegan") (summer []))))
      (let [all {:days [very-long [gym]] :month 1 :race-in 3}]
        (is (= ["Vitamin B12" "Gels or sports drink" "Creatine" "Caffeine" "Vitamin D"] (names (way "vegan") all)))
        (is (every? #(re-find #"^https://" (:source %)) (eating/supplements (way "vegan") all)))
        (is (= ["Vitamin B12"] (names (assoc me :way "vegan" :words-only true) all)))
        (is (= [] (names (assoc me :words-only true) all)))))))

(deftest what-the-file-says
  (is (= {:way "everything" :known? false :avoid [] :other [] :supplements [] :words-only false :pending false}
         (dissoc (eating/from-summary nil) :fuels :fuel-avoid))
      "no document")
  (testing "while Claude hasn't read the current file: what was known, and no amounts"
    (is (= [["nuts"] true true] ((juxt :avoid :words-only :pending)
                                 (eating/from-summary {:avoid ["nuts"] :words_only false :pending true})))))
  (testing "an allergy alone is kept, and says nothing about meat"
    (is (= [false "everything" ["nuts"]] ((juxt :known? :way :avoid) (eating/from-summary {:way "" :avoid ["nuts"]})))))
  (is (= {:way "vegan" :known? true :avoid ["soy"] :other ["celery"] :supplements ["B12"] :words-only true
          :pending false}
         (dissoc (eating/from-summary {:way "vegan" :avoid ["soy" "soy" "air"] :other ["celery" ""]
                                       :supplements ["B12"] :words_only true})
                 :fuels :fuel-avoid)))
  (testing "what they like in long sessions; an amount nobody gave is unknown, not 0 g"
    (is (= [{:name "Bar" :times #{"during"} :kind "bar" :sports #{"ride"} :g nil :contains ["nuts"]}
            {:name "Tea" :times #{} :kind "other" :sports #{} :g 0 :contains []}]
           (:fuels (eating/from-summary
                    {:fuels [{:name " Bar" :when ["during" "never"] :kind "bar" :sports ["ride" "golf"] :carbs_g -1
                              :contains ["nuts" "air"]}
                             {:name "Tea" :kind "potion" :carbs_g 0} {:name " " :kind "gel" :carbs_g 25}]}))))
    (is (= ["gel"] (:fuel-avoid (eating/from-summary {:fuel_avoid ["gel" "cola"]}))))
    (is (= [[] []] ((juxt :fuels :fuel-avoid) (eating/from-summary {:way "vegan"}))) "an overview from before"))
  (is (= "everything" (:way (eating/from-summary {:way "" :avoid nil})))))

(deftest nothing-pushes-to-eat-less
  (let [texts (mapcat (fn [way] (let [a (assoc me :way way)]
                                  [(pr-str (for [s some-days] (eating/day s [] a))) (pr-str (eating/nutrients a))
                                   (pr-str (eating/supplements a {:days some-days :month 1 :race-in 3}))]))
                      (map :id eating/ways))]
    (is (not-any? #(re-find #"(?i)calorie|kcal|lose weight|eat less|too much food" %) texts))))

(deftest which-sessions-have-a-fuel-plan
  (let [plans (fn [amounts? & {:as more}]
                (->> (:meals (eating/day [(merge (run 150) {:id 7} more)] [] (assoc me :amounts? amounts?)))
                     (keep :session) (map :plan)))]
    (is (= [[true] [true]] [(plans true) (plans false)]) "also for those who want no g")
    (is (= [nil] (plans true [:recorded true])) "done: there is nothing left to pack")
    (is (= [nil] (plans true [:id nil])))
    (is (= [nil] (plans true [:min 45])) "too short")))

(deftest the-same-g-as-the-fuel-plan
  (let [during (fn [athlete & [more]]
                 (->> (:meals (eating/day [(merge (assoc (ride 180 true) :id 7) more)] [] (merge me athlete)))
                      (some #(when (= "during" (:id %)) %))))
        args   (fn [m] (keep :args (:lines m)))]
    (is (= [[60 90] [230]] (args (during {}))) "nothing is known: the range, and 75 for 3 hours")
    (doseq [used [nil 30 60 75 90]
            :let [g (:g (fuel/target [60 90] used))]]
      (is (= [[g] [(* 10 (Math/round (/ (* 3 g) 10.0)))]] (args (during {:used used})))))
    (is (= [30 30] (:per_hour (:session (during {:used 30})))))
    (testing "a race of several sports has an amount for each part, in its plan only"
      (is (= [["What to eat and drink in each part of the race is in its fuel and drink plan."] nil]
             ((juxt #(map :text (:lines %)) (comp :per_hour :session)) (during {:used 30} {:parts true})))))))

(deftest what-isn-t-eaten-on-the-way-is-in-the-meals
  (let [meals (fn [used] (:meals (eating/day [(ride 180 true)] [] (assoc me :used used))))
        g     (fn [used] (reduce + (for [m (meals used) :when (:ideas m), {:keys [food amount]} (first (:ideas m))
                                            :when amount
                                            :let [{:keys [per portion]} (eating/foods (keyword food))]]
                                        (* amount (or portion 1) 0.01 (first per)))))]
    (is (< 60 (- (g 30) (g 75))) "45 g an hour for 3 hours, as far as the portions allow")))

(deftest no-gluten-before-the-race
  (let [meaning (fn [avoid] (:meaning (eating/day [] [] (assoc me :avoid avoid :loading? true))))]
    (is (re-find #"pasta, white bread" (meaning [])))
    (is (not (re-find #"pasta|bread" (meaning ["gluten"]))))))
