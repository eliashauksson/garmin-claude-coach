(ns coach.fuel
  "Pure. What to eat and drink before, during and after a long session or the goal race, and what to pack: from the
  length and the sport, the weather, the athlete's own sweat tests, what their stomach is used to, and the fuels they
  like and got on well with. Fixed rules, no request to Claude. The carbohydrate an hour is that of
  `coach.eating/during`. Research: docs/research/eating.md; the DB glue is coach.fuel-data."
  (:require [clojure.string :as str]
            [coach.eating :as eating :refer [round-to text]]
            [coach.i18n :refer [tk]]))

;; ---------------------------------------------------------------------------
;; Fuels

(def suggestions
  "What the app names itself, for athletes who haven't said what they like. :g: carbohydrate of one, for a drink of half
  a litre. Sports drink is one of 6%; gel, gummies and bar are typical packs; the rest are the values of
  `eating/foods`. :has as there."
  {"sports-drink" {:label (tk "Sports drink") :g 30 :has #{} :drink? true}
   "gel"          {:label (tk "Gel") :g 25 :has #{}}
   "chews"        {:label (tk "Small bag of energy gummies") :g 30 :has #{}}
   "bar"          {:label (tk "Energy bar") :g 35 :has #{:gluten :nuts}}
   "banana"       {:label (tk "Banana") :g 24 :has #{}}
   "bread-jam"    {:label (tk "Slice of bread with jam") :g 34 :has #{:gluten}}
   "rice-cakes"   {:label (tk "Two rice cakes with jam") :g 25 :has #{}}
   "dried-fruit"  {:label (tk "Handful of dried fruit") :g 26 :has #{}}
   "potatoes"     {:label (tk "Small bag of salted potatoes") :g 31 :has #{}}})

(def ^:private typical-g "g carbohydrate of one own fuel when nobody gave it, by its kind."
  {"drink" 30 "gel" 25 "chews" 30 "bar" 35 "fruit" 25 "bread" 30 "salty" 30 "other" 25})

(defn group "The group of fuels that suits a kind of session." [kind]
  (get {:run :run :ride :ride :swim :swim} kind :mountain))

(def ^:private order "The solid suggestions for each group, the handiest first."
  {:run      ["gel" "chews" "banana" "dried-fruit"]
   :ride     ["bar" "banana" "gel" "bread-jam" "rice-cakes" "chews" "dried-fruit"]
   :swim     ["gel" "banana" "chews" "dried-fruit"]
   :mountain ["bread-jam" "dried-fruit" "bar" "potatoes" "rice-cakes" "banana" "gel"]})

(defn own-id "How an own fuel is named in the records of what was eaten." [name]
  (str "own:" (str/lower-case (str/trim name))))

(defn spoken "What was eaten, in words for Claude, from the ids of a record." [ids]
  (mapv #(or (:label (suggestions %)) (str/replace % #"^own:" "")) ids))

(defn- own-item [{:keys [name kind g]}]
  {:id (own-id name) :name name :own true :drink? (= "drink" kind)
   :whole? (contains? #{"gel" "chews"} kind) :g (or g (typical-g kind)) :about (nil? g)})

(defn- suggested [id]
  (assoc (select-keys (suggestions id) [:label :g :drink?]) :id id :own false :whole? (contains? #{"gel" "chews"} id)))

(defn- own-at
  "The athlete's own fuels for `time` and `group` that contain nothing they avoid or their way of eating leaves out."
  [{:keys [fuels] :as athlete} time group]
  (let [out (eating/ruled-out athlete)]
    (filter (fn [{:keys [times sports contains]}]
              (and (times time)
                   (or (nil? group) (empty? sports) (sports (name group)))
                   (not-any? (comp out eating/avoidable) contains)))
            fuels)))

(defn- offered
  "The app's suggestions for the group that the athlete eats, the drink first."
  [{:keys [fuel-avoid] :as athlete} group]
  (let [out (eating/ruled-out athlete)]
    (->> (cond->> (order group) (not= :mountain group) (cons "sports-drink"))
         (remove (set fuel-avoid))
         (remove #(some out (:has (suggestions %))))
         (map suggested))))

(defn choices
  "What can be tapped as eaten in a session of `kind`: own fuels, then the suggestions: [{:id :name or :label :own}]."
  [athlete kind]
  (let [g (group kind)]
    (mapv #(select-keys % [:id :name :label :own])
          (distinct (concat (map own-item (own-at athlete "during" g)) (offered athlete g))))))

(defn verdicts
  "What experience says about each fuel, {id {:last :good or :bad, :good n}}. `logs`:
  [{:date :at :items [id] :stomach}], :at the time it was said.
  A bad stomach counts against all that was eaten then, a later good one clears it; \"so-so\" says nothing. `restored`
  {id time}: what the athlete wants back, whatever was said until then."
  [logs restored]
  (reduce (fn [m {:keys [at items stomach]}]
            (reduce (fn [m id]
                      (case stomach
                        "good" (-> m (assoc-in [id :last] :good) (update-in [id :good] (fnil inc 0)))
                        "bad"  (let [back (get restored id)]
                                 (if (and back (pos? (compare back at))) m (assoc-in m [id :last] :bad)))
                        m))
                    m (distinct items)))
          {} (sort-by :date logs)))

(defn select
  "The fuels for a session of `kind`: {:drink :solids :extras :dropped :tried?}. Own ones come first and the
  suggestions fill in where there are none; what went well comes before what wasn't tried, for a race even before own
  ones. What went badly last time drops out. Own solids without carbohydrate, like salt tablets, are :extras. With own
  solid food and no own drink it is water: they said what they take."
  [athlete kind verdicts race?]
  (let [grp     (group kind)
        verdicts (or verdicts {})
        bad?    #(= :bad (:last (verdicts (:id %))))
        good    #(get-in verdicts [(:id %) :good] 0)
        own     (map own-item (own-at athlete "during" grp))
        others  (offered athlete grp)
        ranked  (fn [items] (sort-by (comp - good) (remove bad? items)))
        [own-d own-all]     (map ranked ((juxt filter remove) :drink? own))
        [own-s extras]      ((juxt filter remove) (comp pos? :g) own-all)
        [others-d others-s] (map ranked ((juxt filter remove) :drink? others))
        proven  (fn [items] (filter (comp pos? good) items))
        solids  (if (seq own-s)
                  (if (and race? (empty? (proven own-s))) (concat (proven others-s) own-s) own-s)
                  others-s)]
    {:drink   (or (first own-d) (when (empty? own-s) (first others-d)))
     :solids  (vec (take 3 solids))
     :extras  (vec extras)
     :dropped (filterv bad? (concat own others))
     :tried?  (comp pos? good)}))

;; ---------------------------------------------------------------------------
;; Drinking

(def weathers ["cool" "mild" "hot"])

(def ^:private usual-ml
  "ml an hour to start with, by the weather. Within the 400-800 of the position statements; the split is the app's."
  {"cool" [400 500] "mild" [400 650] "hot" [500 800]})

(def most-ml "More an hour than this most stomachs don't take during sport." 800)

(defn sweat-rate
  "Litres an hour lost in a sweat test: weight before less after, and what was drunk less what was passed, by the hours."
  [{:keys [before after drunk urine minutes]}]
  (/ (- (+ (- before after) (or drunk 0)) (or urine 0)) (/ minutes 60.0)))

(defn test-problem
  "Why a sweat test can't be right, or nil."
  [{:keys [before after drunk urine minutes weather] :as t}]
  (cond
    (not-every? number? [before after minutes])                    :numbers
    (not (and (<= 30 before 250) (<= 30 after 250)))               :weight
    (not (and (<= 0 (or drunk 0) 15) (<= 0 (or urine 0) 5)))       :drunk
    (not (<= 60 minutes 1440))                                     :too-short
    (not (some #{weather} weathers))                               :weather
    (not (<= 0.1 (sweat-rate t) 4))                                :rate))

(defn- mean [xs] (/ (reduce + xs) (count xs)))

(defn own-rate
  "The athlete's sweat rate in this weather, the mean of their tests in it, or nil."
  [tests weather]
  (when-let [these (seq (filter #(= weather (:weather %)) tests))] (mean (map sweat-rate these))))

(defn- most-sweat
  "Litres an hour the athlete can't sweat more than here, as far as tests in this or hotter weather say; nil without any."
  [tests weather]
  (or (own-rate tests weather)
      (some #(own-rate tests %) (rest (drop-while #(not= weather %) weathers)))))

(defn fluid
  "What to drink an hour: {:ml [low high] :tested? :short?}. With a sweat test in such weather: enough to end no more
  than 2% lighter, at most what is sweated and what a stomach takes (:short? when that isn't enough); without one the
  usual range, and never more than a test in hotter weather says. `drinking`: the hours in which one can drink, all but
  the swim of a race."
  [tests weather kg hours & [drinking]]
  (let [rate  (own-rate tests weather)
        cap   (some-> (most-sweat tests weather) (* 1000) double Math/round) ; whole ml, a sum of kg has no exact end
        down  (fn [step x] (* step (long (/ x step))))
        up    (fn [step x] (* step (long (Math/ceil (/ (- x 1e-6) step)))))
        [lo hi] (usual-ml weather)
        need  (when rate (* 1000 (max 0 (/ (- (* rate hours) (* 0.02 kg)) (or drinking hours)))))
        most  (min (if rate most-ml hi) (or cap most-ml))
        ;; in steps of 50 ml, on very long days of 10, where those would cost more than the 2%
        hi    (down (if (> (or need 0) (down 50 most)) 10 50) most)
        lo    (min hi (if rate (max (down 50 (min 300 hi)) (up 50 need)) lo))]
    {:ml [lo hi] :tested? (boolean rate) :short? (boolean (and need (> need hi)))}))

;; ---------------------------------------------------------------------------
;; Carbohydrate an hour

(def step-g "How much more an hour the stomach is asked to take at each step (the app's own choice)." 15)
(def step-days "The least time between two steps (the app's own choice)." 14)
(def usual-choices "g an hour the athlete can say they are used to." [30 45 60 75 90])

(defn practised
  "g an hour the athlete is used to on `day-n`: what they said, and a step more with each long session that went well
  two weeks or more after the last change. One that went badly takes the last step back, and the two weeks start again.
  nil when they never said. `usual`: {:g :day}, days as numbers; `logs`: [{:day :stomach}]."
  [{:keys [g day]} logs day-n]
  (when g
    (first (reduce (fn [[now since :as state] {:keys [day stomach]}]
                     (cond (= "bad" stomach) [(max g (- now step-g)) day]
                           (and (= "good" stomach) (>= (- day since) step-days))
                           ;; more than the most that is planned an hour says nothing
                           [(min (peek usual-choices) (+ now step-g)) day]
                           :else state))
                   [g day]
                   (sort-by :day (filter #(< day (:day %) (inc day-n)) logs))))))

(defn target
  "Where to start in the band [low high] for someone used to `used` g an hour (nil: unknown): {:g :low? :next}. :low?
  when it is less than the length asks for, :next what to try later."
  [[lo hi] used]
  (let [g (eating/start-g [lo hi] used)]
    (cond-> {:g g :range [lo hi] :low? (< g lo)}
      (< g hi) (assoc :next (min hi (+ g step-g))))))

;; ---------------------------------------------------------------------------
;; Packing

(def bottle-ml 500)

(defn- solid-food
  "How many of each of `solids` bring `g`, taken in turn as long as one fits; what is left at the end is a half of one
  that can be shared out (not a gel or gummies): [[item n]]."
  [solids g]
  (let [share (fn [left item] (/ left (double (:g item))))
        add   (fn [n x k] (update n x (fnil + 0) k))]
    (loop [left g, turn (vec solids), n {}]
      (if-let [item (first (filter #(>= (share left %) 0.75) turn))]
        (recur (- left (:g item)) (conj (vec (remove #{item} turn)) item) (add n item 1))
        (let [splits (remove :whole? solids)
              n (if-let [part (first (filter #(>= (share left %) 0.25) splits))]
                  (add n part 0.5)
                  (if-let [item (when (empty? splits) (first (filter #(>= (share left %) 0.5) solids)))]
                    (add n item 1)
                    n))]
          (for [s solids :when (n s)] [s (n s)]))))))

(defn- halves "`x` down to a half, a whole number where it is one." [x]
  (let [n (long (Math/floor (* 2.0 x)))] (if (even? n) (quot n 2) (/ n 2.0))))

(defn pack
  "What to take along for `g` of carbohydrate and `ml` to drink: {:bottles :items [{:id :name :label :n :g :drink}] :g
  :every}. About half of the carbohydrate comes from the drink when there is something solid too; of a strong mix also
  half a bottle, and never from more than `most` ml, all that may be drunk. :every: minutes from one piece of food to
  the next over `minutes`."
  [{:keys [drink solids]} g ml minutes most]
  (let [bottles (max 1 (Math/round (/ (double ml) bottle-ml)))
        per     (:g drink 0)
        part    (if (> per 45) 0.5 1)       ; the least of a bottle
        filled  (cond (nil? drink) 0
                      (zero? per)  bottles      ; a drink of their own without carbohydrate
                      (<= g 0)     0
                      :else (min bottles (halves (/ most bottle-ml))
                                 (* part (max 1 (Math/round (/ (* g (if (seq solids) 0.5 1.0)) per part))))))
        left    (- g (* per filled))
        food    (when (and (seq solids) (pos? left)) (solid-food solids left))
        pieces  (reduce + 0 (map second food))
        item    (fn [x n] (assoc (select-keys x [:id :name :label :own :about]) :n n :g (* n (:g x))))]
    (cond-> {:bottles bottles
             :items   (into (if (pos? filled) [(assoc (item drink filled) :drink true)] []) (map #(apply item %)) food)
             :g       (reduce + (* per filled) (map (fn [[x n]] (* n (:g x))) food))}
      (>= pieces 2) (assoc :every (max 10 (round-to 5 (/ minutes (double pieces))))))))

;; ---------------------------------------------------------------------------
;; Races of several sports

(def ^:private parts
  "The share of the time each part of a race of several sports takes. The app's own rough split."
  {:triathlon [[:swim 0.12] [:ride 0.52] [:run 0.36]]
   :duathlon  [[:run 0.30] [:ride 0.50] [:run 0.20]]})

(defn- part-band
  "g an hour in one part of a race of `minutes` in all: nothing in the water; up to 4 hours up to 60 g, all on the bike;
  beyond, 60 to 90 g on the bike and less on foot (training-principles.md, SHORT and LONG)."
  [kind minutes]
  (cond (or (= :swim kind) (<= minutes 90)) nil
        (> minutes 240) (if (= :run kind) [30 60] [60 90])
        (= :ride kind)  [30 60]))

(defn- legs
  "The parts of a session: [{:kind :min :band}], one unless it is a race of several sports."
  [{:keys [kind min] :as session}]
  (if-let [shares (parts kind)]
    (for [[k share] shares] {:kind k :min (* share min) :band (part-band k min)})
    [{:kind kind :min min :band (or (:per_hour session) (:per_hour (first (eating/during [session]))))}]))

;; ---------------------------------------------------------------------------
;; The plan

(def ^:private part-names {:swim (tk "Swim") :ride (tk "Bike") :run (tk "Run")})

(defn- r10 [x] (round-to 10 x))
(defn- hours [minutes] (/ minutes 60.0))

(defn- without-g "A part of the plan for someone who doesn't want to see g." [part]
  (cond-> (dissoc part :g :range)
    (:pack part) (update :pack (fn [p] (-> (dissoc p :g) (update :items (partial mapv #(dissoc % :g :about))))))))

(defn- names [items] (mapv #(select-keys % [:id :name :label]) items))

(defn- for-example "What to eat before, for those who haven't said what they like." [{:keys [fuel-avoid] :as athlete}]
  (let [no?    (set fuel-avoid)
        bread? (boolean (and (seq (eating/allowed athlete [:white-bread])) (not (no? "bread-jam"))))]
    (text (case [bread? (not (no? "banana"))]
            [true true]   (tk "For example white bread with jam and a banana.")
            [true false]  (tk "For example white bread with jam.")
            [false true]  (tk "For example rice with a banana and some jam.")
            [false false] (tk "For example rice with some jam.")))))

(defn- before-lines [{:keys [kg amounts?] :as athlete} race? long?]
  (let [keto? (eating/keto? athlete)
        likes (map :name (own-at athlete "before" nil))]
    (cond-> []
      (and long? (not race?) (not keto?))
      (conj (text (if (eating/no-gluten? athlete)
                    (tk "The evening before: a bigger portion of rice or potatoes at dinner.")
                    (tk "The evening before: a bigger portion of rice, pasta or potatoes at dinner."))))
      (not keto?)
      (conj (if (and kg amounts?)
              (text (tk "About 3 hours before: {0} to {1} g of carbohydrate.") (r10 kg) (r10 (* (if race? 3 2) kg)))
              (text (tk "About 3 hours before: a meal with plenty of carbohydrate."))))
      keto? (conj (text (tk "About 3 hours before: a meal you know and digest well.")))
      (seq likes) (conj (text (tk "What you like before: {0}.") (str/join ", " likes)))
      (and (empty? likes) (not keto?))
      (conj (for-example athlete))
      (and kg (not (:words-only athlete)))
      (conj (text (tk "Drink {0} to {1} ml in those hours, so that your urine is pale.")
                  (r10 (* 5 kg)) (r10 (* 10 kg))))
      race? (conj (text (tk "Nothing you haven't eaten before a long session yet."))))))

(defn- after-lines [{:keys [kg amounts?] :as athlete} long?]
  (let [likes (map :name (own-at athlete "after" nil))]
    (cond-> [(if (eating/keto? athlete)
               (text (tk "A meal with protein within a couple of hours."))
               (text (tk "A normal meal with carbohydrate and protein within a couple of hours.")))]
      (seq likes) (conj (text (tk "What you like after: {0}.") (str/join ", " likes)))
      long?       (conj (text (tk "Drink over the next hours, about 1.25 to 1.5 litres for each kg you lost, with salty food.")))
      (and long? kg amounts? (not (eating/keto? athlete)))
      (conj (text (tk "Only if you train again within 8 hours: {0} to {1} g of carbohydrate an hour for the first 4 hours.")
                  (r10 kg) (r10 (* 1.2 kg)))))))

(defn- loading
  "The two days before a race of more than 90 minutes."
  [{:keys [kg amounts?] :as athlete} minutes]
  (when (and (> minutes 90) (not (eating/keto? athlete)))
    [(if (and kg amounts?)
       (let [[lo hi] (:race eating/bands)]
         (text (tk "{0} to {1} g of carbohydrate a day. That is a lot of food, so spread it over many small meals.")
               (r10 (* lo kg)) (r10 (* hi kg))))
       (text (if (eating/no-gluten? athlete)
               (tk "Clearly more rice and potatoes than usual, in many small meals.")
               (tk "Clearly more rice, pasta, potatoes and bread than usual, in many small meals."))))
     (text (tk "Little fibre and little fat, and nothing new. Stop where it is still comfortable."))]))

(def ^:private weather-names {"cool" (tk "Cool") "mild" (tk "Mild") "hot" (tk "Hot")})

(defn plan
  "The fuel and drink plan of a session {:kind :min :hard :title :id :per_hour} or of the goal race (`race?`), nil when
  it is short enough for water alone. `kind` can be :triathlon or :duathlon for a race. `context`: {:weather :tests
  :used :verdicts}, `used` from `practised`. An athlete with `:words-only` or `:pending` gets no plan, only who to ask."
  [{:keys [min] :as session} athlete {:keys [weather tests used verdicts race?]}]
  (let [session (cond-> session race? (assoc :hard true))
        these   (legs session)
        weather (or ((set weathers) weather) "mild")
        about   (assoc (select-keys session [:title :id :min]) :race (boolean race?))]
    (cond
      (not-any? :band these) nil
      (:pending athlete)
      (assoc about :only (text (tk "What to eat and drink during it follows once the coach has read your athlete information.")))
      (:words-only athlete)
      (assoc about :only (text (tk "Agree with your doctor or dietitian what to eat and drink during it.")))
      :else
      (let [long?  (>= min 120)
            keto?  (eating/keto? athlete)
            carbs? (or race? (not keto?))
            kg     (or (:kg athlete) 65)
            swim   (if (next these) (transduce (comp (filter #(= :swim (:kind %))) (map :min)) + 0 these) 0)
            drink  (fluid tests weather kg (hours min) (hours (- min swim)))
            [lo hi] (:ml drink)
            part   (fn [{:keys [kind min band]}]
                     (let [fuels (select athlete kind verdicts race?)
                           t     (when (and band carbs?) (target band used))
                           p     (when-not (= :swim (when (next these) kind))
                                   (pack fuels (if t (* (:g t) (hours min)) 0) (* (hours min) (/ (+ lo hi) 2)) min
                                         (* (hours min) hi)))]
                       (cond-> {:min (Math/round (double min)) :fuels fuels}
                         (next these) (assoc :name (part-names kind))
                         t (merge (select-keys t [:g :range :low? :next]))
                         p (assoc :pack p))))
            all    (mapv part these)
            packed (mapcat (comp :items :pack) all)
            used-fuel? (fn [{:keys [id]}] (some #((:tried? (:fuels %)) {:id id}) all))
            main   (first (sort-by (comp - (fnil + 0) :g) all))]
        (cond-> (merge
                 about
                {:weather weather
                 :weathers (mapv (fn [w] {:id w :label (weather-names w)}) weathers)
                 :ml (:ml drink) :tested (:tested? drink) :short (:short? drink)
                 :amounts (boolean (:amounts? athlete))
                 :parts (mapv #(cond-> (dissoc % :fuels :low? :next)
                                 (not (:amounts? athlete)) without-g)
                              all)
                 :before (before-lines athlete race? (> min 90))
                 :after  (after-lines athlete long?)
                 :own    (boolean (some :own packed))
                 :knows  (boolean (seq (:fuels athlete)))
                 :extras  (distinct (names (mapcat (comp :extras :fuels) all)))
                 :dropped (distinct (names (mapcat (comp :dropped :fuels) all)))})
          long?                 (assoc :sodium [300 600])
          (and carbs? (:next main) (:amounts? athlete)) (assoc :next (:next main) :low (:low? main))
          (and keto? race?)     (assoc :keto (text (tk "You eat keto. The carbohydrate is an offer for the race, where keto costs the most speed. If you want it, try it in training several times first; if not, leave it out.")))
          (and keto? (not race?)) (assoc :keto (text (tk "You eat keto, so this is water and salt. Take a gel along in case you run empty.")))
          race?                 (assoc :loading (loading athlete min)
                                       :untried (distinct (names (remove used-fuel? packed))))
          (and (= "cool" weather) (#{:hike :ski :mountain} (:kind session)))
          (assoc :cold (text (tk "In the cold you feel less thirst and food gets hard: keep a bottle and your snacks close to your body."))))))))
