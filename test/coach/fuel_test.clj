(ns coach.fuel-test
  "Expected values come from the research in docs/research/eating.md and from sums worked out here."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.eating :as eating]
            [coach.fuel :as fuel]))

(def me {:way "everything" :avoid [] :kg 70 :amounts? true :fuels [] :fuel-avoid []})
(defn- own [name kind g & {:as more}]
  (merge {:name name :times #{"during"} :kind kind :sports #{} :g g :contains []} more))
(defn- run "A long run." [minutes] {:kind :run :min minutes :title "Long run"})
(defn- items [plan] (mapcat (comp :items :pack) (:parts plan)))
(defn- ids [plan] (map :id (items plan)))

(def ^:private sums "Each food again from its carbohydrate per 100 g in `eating/foods`."
  {"banana" [:banana 120] "bread-jam" [:bread-jam 70] "dried-fruit" [:dried-fruit 40] "potatoes" [:potato 200]})

(deftest the-foods
  (doseq [[id [food g]] sums]
    (is (< (Math/abs (- (:g (fuel/suggestions id)) (* g 0.01 (first (:per (eating/foods food)))))) 0.6) id))
  (is (== 30 (:g (fuel/suggestions "sports-drink")) (* 0.06 fuel/bottle-ml)) "6% of half a litre")
  (is (= (set eating/fuel-ids) (set (keys fuel/suggestions))) "the file can rule out each"))

(deftest only-long-sessions
  (doseq [[kind minutes expected] [[:run 90 false] [:run 91 true] [:ride 119 false] [:ride 120 true] [:swim 90 false]
                                   [:hike 91 true] [:strength 200 false]]]
    (is (= expected (some? (fuel/plan {:kind kind :min minutes} me {}))) (str kind minutes))))

(deftest the-sweat-test
  (is (= 1.5 (fuel/sweat-rate {:before 70 :after 69 :drunk 1.25 :minutes 90})) "(70 - 69 + 1.25) / 1.5")
  (is (= 1.0 (fuel/sweat-rate {:before 70 :after 69 :drunk 0.5 :urine 0.5 :minutes 60}))
      "what was passed is no sweat")
  (let [good {:before 70 :after 69 :drunk 0.5 :minutes 90 :weather "hot"}]
    (is (nil? (fuel/test-problem good)))
    (doseq [[change problem] [[{:before nil} :numbers] [{:after 700} :weight] [{:drunk 500} :drunk]
                              [{:minutes 59} :too-short] [{:weather "snow"} :weather] [{:after 71} :rate]]]
      (is (= problem (fuel/test-problem (merge good change)))))))

(defn- sweats "A test that gives `rate` l an hour." [rate weather]
  {:before 70.0 :after (- 70.0 rate) :minutes 60 :weather weather})

(deftest what-to-drink
  (testing "never more than is sweated, nor than a stomach takes; enough to lose 2% at most"
    (doseq [rate [0.2 0.35 0.5 0.8 1.1 1.6 2.4] h [1.5 3 6 12] kg [48 70 95]
            :let [{[lo hi] :ml :keys [short? tested?]} (fuel/fluid [(sweats rate "hot")] "hot" kg h)
                  lost (fn [ml] (* h (- rate (/ ml 1000.0))))]]
      (is (<= 0 lo hi 800) [rate h kg])
      (is (<= hi (+ 1e-6 (* 1000 rate))) [rate h kg])
      (is tested?)
      (is (= short? (> (lost 800) (+ 1e-9 (* 0.02 kg)))) [rate h kg])
      (when-not short? (is (<= (lost lo) (+ 1e-6 (* 0.02 kg))) [rate h kg]))))
  (testing "a triathlon of 5 hours, 0.6 of them in the water, at 1 l an hour: 5 - 1 l in 4.4 hours are 909 ml an hour"
    (is (= [800 true] ((juxt (comp second :ml) :short?) (fuel/fluid [(sweats 1 "mild")] "mild" 50 5 4.4))))
    (is (= [true false] (for [kind [:triathlon :ride]]
                          (:short (fuel/plan {:kind kind :min 300} (assoc me :kg 50)
                                             {:race? true :tests [(sweats 1 "mild")]}))))))
  (is (= [700 true] ((juxt (comp second :ml) :short?) (fuel/fluid [(sweats 0.7 "mild")] "mild" 48 12 10)))
      "744 ml an hour would be needed, but that is more than they sweat")
  (testing "24 hours at 0.645 l and 48 kg: 605 ml an hour are needed, which steps of 50 would miss"
    (let [{[lo hi] :ml :keys [short?]} (fuel/fluid [(sweats 0.645 "mild")] "mild" 48 24)]
      (is (<= 605 lo hi 645))
      (is (false? short?))))
  (testing "tests in the same weather are averaged"
    (is (= 600 (second (:ml (fuel/fluid [(sweats 0.5 "mild") (sweats 0.7 "mild") (sweats 2 "hot")] "mild" 70 3))))))
  (testing "without a test in such weather the usual range, but not more than on a hotter day"
    (is (= {:ml [400 650] :tested? false :short? false} (fuel/fluid [] "mild" 70 3)
           (fuel/fluid [(sweats 0.3 "cool")] "mild" 70 3)))
    (is (= [300 300] (:ml (fuel/fluid [(sweats 0.3 "hot")] "cool" 70 3))))))

(deftest from-what-the-stomach-is-used-to
  (is (= {:g 60 :range [60 90] :low? false :next 75} (fuel/target [60 90] nil)) "unknown: the least of the range")
  (is (= {:g 45 :range [60 90] :low? true :next 60} (fuel/target [60 90] 45)))
  (is (= {:g 60 :range [30 60] :low? false} (fuel/target [30 60] 90)) "never beyond the range")
  (let [used (fn [logs day] (fuel/practised {:g 30 :day 100} logs day))
        good (fn [day] {:day day :stomach "good"}) bad (fn [day] {:day day :stomach "bad"})]
    (is (nil? (fuel/practised nil [(good 120)] 200)) "they never said")
    (is (= 90 (fuel/practised {:g 90 :day 100} [(good 120)] 200)) "90 g is the most that is planned")
    (is (= [30 45] [(used [(good 113)] 200) (used [(good 114)] 200)]) "two weeks after they said it")
    (is (= [45 60] [(used [(good 114) (good 127)] 200) (used [(good 128) (good 114)] 200)]) "and after the last step")
    (is (= 45 (used (map good [156 157 158 159]) 200)) "four good days in a row after a long break are one step")
    (is (= 30 (used [(good 120)] 119)) "nothing from after the day")
    (is (= 30 (used [] 200)) "time alone is no practice")
    (is (= 30 (used [{:day 99 :stomach "good"}] 200)) "from before they said it")
    (is (= [30 30 45] (map #(used (into [(good 114) (bad 120)] %) 200) [[] [(good 133)] [(good 134)]]))
        "a bad one takes a step back, and the two weeks start again")
    (is (= 30 (used [(bad 101) (bad 102)] 200)) "never below what they said")))

(deftest own-fuels-first
  (let [p (fn [fuels & [context kind]]
            (fuel/plan {:kind (or kind :run) :min 180} (assoc me :fuels fuels) (or context {})))]
    (is (= ["own:maple gel"] (ids (p [(own "Maple gel" "gel" 28)]))) "their own food, and water")
    (is (= "own:tea" (first (ids (p [(own "Tea" "drink" 10)])))) "their own drink, and suggestions to fill up")
    (is (= 3 (count (ids (p (for [n "abcde"] (own (str n) "bar" 30)))))) "three kinds at most")
    (is (not-any? :own (items (p [(own "Rice ball" "bread" 30 :sports #{"ride"})]))) "one for another sport")
    (is (= ["own:rice ball"] (ids (p [(own "Rice ball" "bread" 30 :sports #{"ride"})] {} :ride))))
    (is (not-any? :own (items (p [(own "Porridge" "other" 60 :times #{"before"})]))))
    (is (some #(= ["Porridge"] (:args %)) (:before (p [(own "Porridge" "other" 60 :times #{"before"})]))))
    (testing "an allergy wins over a favourite"
      (let [athlete (assoc me :avoid ["nuts"] :fuels [(own "Nut bar" "bar" 30 :contains ["nuts"])])]
        (is (not-any? :own (items (fuel/plan (run 180) athlete {}))))))
    (testing "an amount nobody gave is marked"
      (is (= [[true 25]] (map (juxt :about #(/ (:g %) (:n %))) (items (p [(own "Jelly" "gel" nil)]))))))))

(deftest what-the-athlete-leaves-out
  (doseq [kind [:run :ride :swim :hike] avoid [["gluten"] ["nuts"] ["gluten" "nuts"]]
          :let [a (assoc me :avoid avoid :fuel-avoid ["gel"])
                p (fuel/plan {:kind kind :min 400} a {})
                has (set (mapcat (comp :has fuel/suggestions) (concat (ids p) (map :id (fuel/choices a kind)))))]]
    (is (seq (ids p)))
    (is (not-any? has (map eating/avoidable avoid)))
    (is (not-any? #{"gel"} (ids p)))))

(defn- log [date stomach & items] {:date date :at date :stomach stomach :items items})

(deftest learning-from-long-sessions
  (let [verdicts (fn [logs & [restored]] (fuel/verdicts logs restored))
        plan     (fn [logs & {:keys [race? fuels restored]}]
                   (fuel/plan (run 180) (assoc me :fuels fuels) {:verdicts (verdicts logs restored) :race? race?}))]
    (is (= "gel" (second (ids (plan [])))))
    (testing "what went well comes first"
      (is (= "dried-fruit" (second (ids (plan [(log "2027-05-01" "good" "dried-fruit")]))))))
    (testing "what went badly drops out and is named, until a good one or a tap"
      (let [p (plan [(log "2027-05-01" "bad" "gel" "chews")])]
        (is (not-any? #{"gel" "chews"} (ids p)))
        (is (= ["gel" "chews"] (map :id (:dropped p)))))
      (is (some #{"gel"} (ids (plan [(log "2027-05-01" "bad" "gel") (log "2027-05-08" "good" "gel")]))))
      (is (some #{"gel"} (ids (plan [(log "2027-05-01" "bad" "gel")] :restored {"gel" "2027-05-02"}))))
      (is (not-any? #{"gel"} (ids (plan [(log "2027-05-09" "bad" "gel")] :restored {"gel" "2027-05-02"}))) "bad again"))
    (is (= (ids (plan [])) (ids (plan [(log "2027-05-01" "so-so" "gel")]))))
    (testing "the race: what is proven before what is only liked, and what is untried is named"
      (let [bar  (own "Bar" "bar" 40)
            logs [(log "2027-05-01" "good" "gel" "sports-drink")]]
        (is (= ["own:bar"] (ids (plan logs :fuels [bar]))) "in training their own comes first")
        (is (= "gel" (first (ids (plan logs :fuels [bar] :race? true)))))
        (is (= [{:id "own:bar" :name "Bar"}] (:untried (plan logs :fuels [bar] :race? true))))
        (is (= [] (:untried (plan [(log "2027-05-01" "good" "own:bar")] :fuels [bar] :race? true))))
        (is (nil? (:untried (plan logs))))))))

(defn- all-plans []
  (for [kind [:run :ride :swim :hike :ski :mountain] minutes (range 95 721 35) used [nil 30 45 75 90]
        weather fuel/weathers
        fuels [[] [(own "A" "bar" 42)] [(own "A" "drink" 40)] [(own "A" "drink" 80)] [(own "Salt tablet" "salty" 0)]
               [(own "A" "gel" 22) (own "B" "bread" 33) (own "C" "drink" 0)]]
        :let [p (fuel/plan {:kind kind :min minutes} (assoc me :fuels fuels) {:weather weather :used used})] :when p]
    p))

(deftest the-packing-adds-up
  (doseq [{:keys [min ml] [{:keys [g pack]}] :parts :as p} (all-plans)
          :let [asked (* g (/ min 60.0))
                again (reduce + (map :g (:items pack)))
                off   (Math/abs (- asked again))]]
    (is (= (double again) (double (:g pack))))
    ;; half a piece where nothing smaller can be packed
    (is (or (<= off (* 0.1 asked)) (<= off 13)) [(:title p) asked again (:items pack)])
    (is (<= (- (first ml) 170) (/ (* 500 (:bottles pack)) (/ min 60.0)) (+ (second ml) 170)) [min ml (:bottles pack)])
    (is (<= (reduce + 0 (map :n (filter :drink (:items pack)))) (:bottles pack)))))

(deftest the-race
  (let [p (fn [session & {:as athlete}] (fuel/plan session (merge me athlete) {:race? true}))]
    (testing "two days of 8 to 10 g per kg before more than 90 minutes"
      (is (= [560 700] (:args (first (:loading (p (run 200)))))))
      (is (nil? (:args (first (:loading (p (run 200) :amounts? false))))))
      (is (nil? (:loading (p {:kind :triathlon :min 90})))))
    (testing "a triathlon: nothing in the water, the most on the bike"
      (let [[swim ride run :as parts] (:parts (p {:kind :triathlon :min 660}))]
        (is (= [nil [60 90] [30 60]] (map :range parts)))
        (is (nil? (:pack swim)))
        (is (> (:g (:pack ride)) (:g (:pack run))))
        (is (= 660 (reduce + (map :min parts)))))
      (is (= [nil [30 60] nil] (map :range (:parts (p {:kind :triathlon :min 160})))) "Olympic: on the bike")
      (is (= [[] true] ((juxt :items (comp pos? :bottles)) (:pack (last (:parts (p {:kind :triathlon :min 160}))))))
          "on foot only to drink")
      (let [untried (map :id (:untried (p {:kind :triathlon :min 660})))]
        (is (= untried (distinct untried)) "named once, also when it is packed twice")))
    (is (= ["Run" "Bike" "Run"] (map :name (:parts (p {:kind :duathlon :min 150})))))))

(deftest who-gets-no-amounts
  (let [plan (fn [athlete & [race?]] (fuel/plan (run 200) (merge me athlete) {:race? race?}))]
    (is (= #{:only :title :id :min :race} (into #{:id} (keys (plan {:words-only true :amounts? false})))))
    (is (true? (:race (plan {:words-only true} true))) "the page knows which one is the race")
    (is (str/includes? (:text (:only (plan {:words-only true :pending true}))) "once the coach has read"))
    (testing "without amounts no g, but still what to pack"
      (let [p (plan {:amounts? false})]
        (is (= [nil nil] ((juxt :g :range) (first (:parts p)))))
        (is (nil? (:next p)))
        (is (seq (items p)))
        (is (not (re-find #":g |:about" (pr-str p))) "nowhere in what the page gets")
        (is (not-any? #(re-find #"\{0\} to \{1\} g" (:text %)) (concat (:before p) (:after p))))))
    (testing "keto: water in training, carbohydrate as an offer in the race"
      (is (= [[] true] ((juxt items (comp some? :keto)) (plan {:way "keto"}))))
      (is (= [true true nil]
             ((juxt (comp boolean seq items) (comp some? :keto) :loading) (plan {:way "keto"} true)))))))

(deftest own-food-without-carbohydrate
  (let [p (fuel/plan (run 180) (assoc me :fuels [(own "Salt tablet" "salty" 0) (own "Tea" "drink" 0)]) {})]
    (is (= ["own:tea" "gel"] (take 2 (ids p))) "their drink, and suggestions for the energy")
    (is (= [{:id "own:salt tablet" :name "Salt tablet"}] (:extras p)))))

(deftest cold-weather-in-the-mountains-only
  (let [cold? (fn [kind weather] (some? (:cold (fuel/plan {:kind kind :min 300} me {:weather weather :race? true}))))]
    (is (= [true true false false false false]
           (map cold? [:hike :ski :hike :triathlon :duathlon :run] ["cool" "cool" "hot" "cool" "cool" "cool"])))))

(deftest the-example-before
  (let [example (fn [& {:as athlete}] (some #(when (str/starts-with? (:text %) "For example") (:text %))
                                            (:before (fuel/plan (run 180) (merge me athlete) {}))))]
    (is (= "For example white bread with jam and a banana." (example)))
    (is (= "For example white bread with jam." (example :fuel-avoid ["banana"])))
    (is (= "For example rice with some jam." (example :fuel-avoid ["banana"] :avoid ["gluten"])))
    (is (= "For example rice with a banana and some jam." (example :fuel-avoid ["bread-jam"])))))

(deftest with-a-sweat-test-the-bottles-fit
  (doseq [rate [0.35 0.7 1.4] minutes [100 240 600]
          :let [p (fuel/plan (run minutes) me {:tests [(sweats rate "mild")]})]]
    ;; whole bottles, so half a one over at most
    (is (<= (* 0.5 (:bottles (:pack (first (:parts p))))) (+ 0.25 (* rate (/ minutes 60.0)))) [rate minutes])))

(deftest own-food-and-the-way-of-eating
  (let [milk (own "Milk rice" "other" 30 :contains ["milk"])]
    (is (contains? (set (ids (fuel/plan (run 180) (assoc me :fuels [milk]) {}))) "own:milk rice"))
    (is (not-any? :own (items (fuel/plan (run 180) (assoc me :way "vegan" :fuels [milk]) {})))
        "vegan, nothing else said")))

(deftest no-gluten-before-a-race
  (doseq [amounts? [true false] race? [true false]
          :let [words (fn [avoid]
                        (let [p (fuel/plan (run 180) (assoc me :avoid avoid :amounts? amounts?) {:race? race?})]
                          (str/join " " (map :text (concat (:before p) (:loading p))))))]]
    (is (not (re-find #"pasta|bread" (words ["gluten"]))))
    (is (re-find #"pasta|bread" (words [])))))

(deftest what-fits-is-packed
  (let [p (fuel/plan {:kind :ride :min 180 :hard true}
                     (assoc me :fuels [(own "Water" "drink" 0) (own "Small" "bar" 20) (own "Big" "bar" 90)])
                     {:used 60})]
    (is (== 180 (:g (:pack (first (:parts p))))) "60 g for 3 hours: 90 and 20 fit, then 20 more often")))

(deftest no-carbohydrate-from-a-drink-that-may-not-be-drunk
  (doseq [rate [0.1 0.15 0.3] minutes [120 180]
          :let [p (fuel/plan {:kind :ride :min minutes} me {:tests [(sweats rate "mild")]})
                mixed (or (some #(when (:drink %) (:n %)) (items p)) 0)]]
    (is (<= (* 500 mixed) (+ 1e-6 (* 1000 rate (/ minutes 60)))) [rate minutes])
    (is (<= (Math/abs (- (:g (:pack (first (:parts p)))) (* 30 (/ minutes 60)))) 15) "solid food brings the rest")))
