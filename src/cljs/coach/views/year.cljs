(ns coach.views.year
  "The year in review (`#/year?y=2026&c=months`): the athlete's year as a
  full-screen story, one card at a time. `cards` lists them; the story shows
  those `/api/year/:year` sent data for. The numbers are coach.year's.

  A card that needs more than that answer has its own URL in `urls`, so the
  story opens without waiting for it; the section in `/api/year/:year` still
  decides whether the card is shown.

  Moving is done by three real buttons (.story-prev, .story-next,
  .story-close); arrow keys and swipes click them (`story-hook`). Cards and
  years replace the history entry, so one \"back\" leaves the story."
  (:require [clojure.string :as str]
            [coach.charts :as c]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.views.dashboard.common :refer [axis-date]]
            [coach.views.more :as more]
            [coach.year-tracks :as year-tracks]))

;; ---------------------------------------------------------------------------
;; Which year, which card

(defn- default-year
  "The year to look back on: this one, in January the one before."
  [today]
  (let [year (parse-long (subs today 0 4))]
    (if (= "01" (subs today 5 7)) (dec year) year)))

(defn- year-of [route]
  (or (some->> (get-in route [:params :y]) (re-matches #"[12]\d{3}") parse-long)
      (default-year (ui/iso-today))))

(defn- url [route] (str "/api/year/" (year-of route)))
(defn- tracks-url [route] (str (url route) "/tracks"))
(defn urls [route] [(url route) (tracks-url route)])

(defn- year-answer? [url] (str/starts-with? url "/api/year/"))

(defn without-years
  "The loaded `data` without the years' numbers, which a summit visit added or removed on another page
  changes. The tracks stay."
  [data]
  (into {} (remove (fn [[url]] (and (year-answer? url) (not (str/ends-with? url "/tracks"))))) data))

(defn- hash-for
  "The story's address; without a `card-id` it starts at the first card."
  [year card-id]
  (str "#/year?y=" year (when card-id (str "&c=" (name card-id)))))

;; ---------------------------------------------------------------------------
;; Pieces of a card

(defn- change
  "The change from `before` in whole percent (\"+12 %\"), nil without both."
  [now before]
  (when (and now before (pos? before))
    (str (ui/signed (js/Math.round (* 100 (/ (- now before) before)))) " %")))

(defn- count-change
  "The change from `before` as a count (\"+4\"), for numbers too small for percent; nil without it."
  [now before]
  (when before (ui/signed (- now before))))

(defn- hours-text [h] (str (if (< h 10) h (ui/thousands h)) " h"))

(defn- sessions-text [n]
  (if (= 1 n) (t "1 session") (t "{0} sessions" (ui/thousands n))))

(defn- dates-text [{:keys [from to]}]
  (if (= from to) (axis-date from) (str (axis-date from) " – " (axis-date to))))

(defn- headline
  "A card's one big thing, with a line over and one under it. `word?` is for
  text, which needs a smaller size than a number to fit a phone."
  [{:keys [over text under word?]}]
  [:div.story-top
   (when over [:div.story-over over])
   [:h1.story-head {:class (when word? "word")} text]
   (when under [:div.story-under under])])

(defn- tile [label value unit change]
  [:div.story-tile {:replicant/key label}
   [:div.story-label label]
   [:div.story-value (ui/thousands value) (when unit [:small unit])]
   (when change [:div.story-change change])])

(defn- compared-hint
  "What the changes on a card compare with."
  [{:keys [year in_progress]}]
  [:p.story-hint (if in_progress
                   (t "Compared with the same dates of {0}." (dec year))
                   (t "Compared with {0}." (dec year)))])

(defn- family-legend [families]
  (ui/legend (for [{:keys [label color]} families] {:label (t label) :color color})))

(defn- hours-chart
  "The hours of `rows` (months or weekdays) as bars stacked by sport family,
  with their legend. Nothing in it reacts: a tap always moves the story."
  [key rows labels]
  (let [fams (filter (fn [{:keys [id]}] (some #(get-in % [:families id]) rows)) ui/families)]
    (list
     (family-legend fams)
     (c/echart
      {:key key :class "h230"
       :option-fn
       (fn []
         (-> (c/base {:x-type "category" :y-min 0 :grid-left 32})
             (assoc-in [:xAxis :data] labels)
             (assoc :tooltip {:show false}
                    :series (c/stacked 5 (for [{:keys [id label color]} fams]
                                           (c/bars (t label) color (map #(get-in % [:families id]) rows)
                                                   :stack "hours" :silent true))))))}))))

(defn- most-hours [rows] (apply max-key :hours rows))

;; ---------------------------------------------------------------------------
;; The cards

(defn- opening-card [{:keys [year to in_progress]}]
  (list
   (headline {:over (t "Year in review") :text year
              :under (when in_progress (t "So far, to {0}" (axis-date to)))})
   [:p.story-hint (t "Tap on the right for the next card and on the left to go back. Swiping and the arrow keys work too.")]))

(defn- totals-card [{:keys [totals] :as d}]
  (let [{:keys [previous]} totals
        total (fn [label k unit]
                (when-let [v (k totals)]
                  (tile label v unit (change v (k previous)))))]
    (list
     (headline {:over (t "Time") :text (hours-text (:hours totals))
                :under (change (:hours totals) (:hours previous))})
     [:div.story-tiles
      (total (t "Sessions") :sessions nil)
      (total (t "Active days") :active_days nil)
      (total (t "Distance") :km "km")
      (total (t "Elevation gain") :climb_m "m")
      (total (t "Training load") :load nil)]
     (when previous (compared-hint d)))))

(defn- sports-card [{:keys [sports totals]}]
  (let [top     (first sports)
        longest (:hours top)]
    (list
     (headline {:over (t "Your top sport") :word? true :text (t (:label (ui/family-by-id (:family top))))
                :under (when (pos? longest)
                         (t "{0} % of the hours" (js/Math.round (* 100 (/ longest (:hours totals))))))})
     [:div.story-rows
      (for [{:keys [family hours sessions km]} sports
            :let [fam (ui/family-by-id family)]]
        [:div.story-row {:replicant/key family}
         [:div.story-line (ui/sport-icon fam 20) [:b (t (:label fam))] [:span.sp] [:b (hours-text hours)]]
         [:div.story-bar {:style {:width     (str (if (pos? longest) (* 100 (/ hours longest)) 0) "%")
                                  :background (str "var(" (:color fam) ")")}}]
         [:div.story-meta (str (sessions-text sessions) (when km (str " · " (ui/thousands km) " km")))]])])))

(defn- months-card [{:keys [months]}]
  (let [{:keys [month hours]} (most-hours months)]
    (list
     (headline {:over (t "Your biggest month") :word? true :text (ui/long-months (dec month))
                :under (hours-text hours)})
     (hours-chart "months" months (mapv #(ui/months (dec (:month %))) months)))))

(defn- weekdays-card [{:keys [weekdays]}]
  (let [{:keys [weekday hours sessions]} (most-hours weekdays)
        sunday-first #(mod % 7)] ; the server counts Monday 1 to Sunday 7
    (list
     (headline {:over (t "Your biggest weekday") :word? true :text (ui/long-weekdays (sunday-first weekday))
                :under (str (hours-text hours) " · " (sessions-text sessions))})
     (hours-chart "weekdays" weekdays (mapv #(ui/weekdays (sunday-first (:weekday %))) weekdays)))))

(def measures
  "What a biggest activity can win: key, label and how its value reads."
  [[:duration_s (tk "Longest") ui/hm]
   [:distance_m (tk "Farthest") #(str (ui/km %) " km")]
   [:climb_m (tk "Most climb") #(str (ui/thousands %) " m")]
   [:load (tk "Highest load") ui/thousands]])

(defn- biggest-card
  "One row per activity, with every measure it won."
  [{:keys [biggest]}]
  (list
   (headline {:word? true :text (t "Biggest days")})
   [:div.story-rows
    (for [{:keys [id name sport date] :as activity} (distinct (keep (fn [[k]] (k biggest)) measures))]
      [:a.story-row {:replicant/key id :href (str "#/activities/" id)}
       (for [[k label text] measures
             :when (= id (:id (k biggest)))]
         [:div.story-line {:replicant/key k} [:span.story-label (t label)] [:span.sp] [:b (text (k activity))]])
       [:div.story-meta (str (or name (ui/sport-label sport)) " · " (axis-date date))]])]))

(defn- streaks-card [{{:keys [days weeks]} :streaks}]
  (let [n (:length days)
        w (:length weeks)]
    (list
     (headline {:over (t "Your longest streak") :word? true
                :text (if (= 1 n) (t "1 day in a row") (t "{0} days in a row" n))
                :under (dates-text days)})
     [:div.story-rows
      [:div.story-row
       [:div.story-line [:b (if (= 1 w) (t "1 week in a row") (t "{0} weeks in a row" w))]]
       [:div.story-meta (t "with at least one activity") " · " (dates-text weeks)]]])))

(defn- tracks-card
  "The drawing comes with its own answer (`tracks-url`)."
  [{:keys [tracks drawing drawing-error]}]
  (let [n (:activities tracks)
        {:keys [lines elsewhere area_km]} drawing]
    (list
     (headline {:text (ui/thousands n)
                :under (if (= 1 n) (t "activity with a GPS track") (t "activities with a GPS track"))})
     (cond
       lines
       (list
        (family-legend (filter (comp lines :id) ui/families))
        (year-tracks/canvas drawing)
        (when (pos? elsewhere)
          [:p.story-hint (t "Where you start most often, and up to {0} km around it." area_km) " "
           (if (= 1 elsewhere) (t "1 activity is elsewhere.") (t "{0} activities are elsewhere." elsewhere))]))

       drawing-error [:p.story-hint (t "Could not load: {0}" drawing-error)]
       :else         [:p.story-hint (t "Loading…")]))))

(defn- peak-href [{:keys [id]}] (str "#/peaks?peak=" id))
(defn- height-text [{:keys [ele]}] (when ele (str (ui/thousands ele) " m")))

(defn- peaks-card [{:keys [year peaks] :as d}]
  (let [{n :peaks :keys [visits first_time highest most_visited new previous]} peaks
        more   (- first_time (count new))
        change (count-change n (:peaks previous))
        row    (fn [label peak value]
                 [:a.story-row {:replicant/key label :href (peak-href peak)}
                  [:div.story-line [:span.story-label label] [:span.sp] [:b value]]
                  [:div.story-meta (ui/peak-label peak)]])]
    (list
     (headline {:text (ui/thousands n)
                :under (list (if (= 1 n) (t "different peak reached") (t "different peaks reached"))
                             (when change [:div.story-change change]))})
     [:div.story-tiles
      (tile (t "Summit visits") visits nil (count-change visits (:visits previous)))
      (tile (t "For the first time") first_time nil nil)]
     [:div.story-rows
      (when highest (row (t "Highest") highest (height-text highest)))
      (when most_visited (row (t "Most visited") most_visited (t "{0} visits" (:visits most_visited))))]
     (when (seq new)
       [:div.story-list
        [:div.story-label (t "New in {0}" year)]
        (for [peak new]
          [:a.story-line {:replicant/key (:id peak) :href (peak-href peak)}
           (ui/peak-label peak) [:span.sp] [:b (height-text peak)]])
        (when (pos? more) [:div.story-meta (t "and {0} more" more)])])
     (when previous (compared-hint d)))))

(def cards
  "The story, in order. A card is shown when `:shown?` holds for the year's
  answer, and gets it with the tracks' `:drawing` (or `:drawing-error`);
  `:accent` is its chapter's colour (a class of .story)."
  [{:id :opening :accent "blue" :shown? :totals :view opening-card}
   {:id :totals :accent "blue" :shown? :totals :view totals-card}
   {:id :sports :accent "blue" :shown? :sports :view sports-card}
   {:id :months :accent "purple" :shown? :months :view months-card}
   {:id :weekdays :accent "purple" :shown? :weekdays :view weekdays-card}
   {:id :biggest :accent "amber" :shown? (comp seq :biggest) :view biggest-card}
   {:id :streaks :accent "amber" :shown? :streaks :view streaks-card}
   {:id :tracks :accent "green" :shown? :tracks :view tracks-card}
   {:id :peaks :accent "green" :shown? :peaks :view peaks-card}])

;; ---------------------------------------------------------------------------
;; The story

(def key-buttons {"ArrowRight" ".story-next" "ArrowLeft" ".story-prev" "Escape" ".story-close"})

(defn- swipe-button
  "The button a swipe of `dx`, `dy` pixels stands for; nil when it is too short or too steep."
  [dx dy]
  (when (and (>= (abs dx) 48) (> (abs dx) (* 1.5 (abs dy))))
    (if (neg? dx) ".story-next" ".story-prev")))

(defn- story-hook
  "Keys and swipes click the story's buttons while it is on the page."
  [{:replicant/keys [life-cycle] :as hook}]
  (let [^js node (:replicant/node hook)
        click!   (fn [selector] (some-> (.querySelector node selector) .click))]
    (cond
      (= life-cycle :replicant.life-cycle/unmount)
      (.removeEventListener js/window "keydown" (.-__keys node))

      (nil? (.-__keys node))
      (let [start  (atom nil)
            on-key (fn [^js ev]
                     ;; the year picker uses the arrows itself; Alt and an arrow is the browser's own "back"
                     (when-not (or (instance? js/HTMLSelectElement (.-target ev))
                                   (.-altKey ev) (.-ctrlKey ev) (.-metaKey ev) (.-shiftKey ev))
                       (some-> (key-buttons (.-key ev)) click!)))]
        (set! (.-__keys node) on-key)
        (.addEventListener js/window "keydown" on-key)
        ;; a picked year gives the arrow keys back to the story
        (.addEventListener node "change" (fn [^js ev] (.blur (.-target ev))))
        (.addEventListener node "touchstart"
                           (fn [^js ev]
                             (let [^js touch (aget (.-touches ev) 0)]
                               (reset! start (when (= 1 (.. ev -touches -length))
                                               [(.-clientX touch) (.-clientY touch)]))))
                           #js {:passive true})
        (.addEventListener node "touchend"
                           (fn [^js ev]
                             (when-let [[x y] @start]
                               (let [^js touch (aget (.-changedTouches ev) 0)]
                                 (some-> (swipe-button (- (.-clientX touch) x) (- (.-clientY touch) y)) click!))
                               (reset! start nil))))))))

(defn- known-years
  "The years with activities, from any year's answer: the picker stays while
  another year loads, and when that fails."
  [data]
  (some (fn [[url answer]] (when (year-answer? url) (:years answer))) data))

(defn- year-picker
  "The year shown, as a choice when there are others."
  [year years]
  (let [choices (sort > (distinct (cons year years)))]
    (if (next choices)
      [:select.story-year {:aria-label (t "Year") :on {:change [[:replace-hash :event/target-value]]}}
       (for [y choices]
         [:option {:replicant/key y :value (hash-for y nil) :selected (= y year)} y])]
      [:span.story-year year])))

(defn- to-top
  "A new card starts at its top, also when the one before was scrolled."
  [{:replicant/keys [node]}]
  (set! (.-scrollTop (.closest ^js node ".story")) 0))

(defn view [{:keys [route data errors]}]
  (let [year  (year-of route)
        d     (get data (url route))
        error (get errors (url route))
        shown (filterv #((:shown? %) d) cards)
        i     (max 0 (.indexOf (mapv (comp name :id) shown) (get-in route [:params :c]))) ; unknown: the first
        card  (get shown i)
        go    (fn [j] {:click [[:replace-hash (hash-for year (:id (shown j)))]]})]
    [:div.story {:replicant/key "story" :class (:accent card "blue") :replicant/on-render story-hook}
     [:div.story-frame
      (when (pos? i)
        [:button.story-prev {:replicant/key "prev" :aria-label (t "Previous card") :on (go (dec i))}])
      (when (< (inc i) (count shown))
        [:button.story-next {:replicant/key "next" :aria-label (t "Next card") :on (go (inc i))}])
      [:div.story-bar-top {:replicant/key "top"}
       [:div.story-progress {:role "img" :aria-label (when card (t "Card {0} of {1}" (inc i) (count shown)))}
        (for [j (range (count shown))]
          [:span {:replicant/key j :class (when (<= j i) "on")}])]
       [:div.story-tools
        (year-picker year (known-years data))
        (ui/info "year-review")
        [:span.sp]
        [:button.story-close {:aria-label (t "Close") :on {:click [[:back]]}} "×"]]]
      (if card
        [:div.story-card {:replicant/key (str year "-" (name (:id card))) :replicant/on-mount to-top}
         ((:view card) (assoc d :drawing (get data (tracks-url route))
                              :drawing-error (get errors (tracks-url route))))]
        [:p.story-note {:replicant/key "note"}
         (cond
           error (t "Could not load: {0}" error)
           d     (t "No activities in {0}." year)
           :else (t "Loading…"))])]]))

(defn today-card
  "The story's row on Today, while a year ends and the next begins (December and January)."
  [today]
  (when (#{"12" "01"} (subs today 5 7))
    (let [year (default-year today)]
      (more/row {:href (hash-for year nil) :icon :nav-calendar :accent "--pink" :tint "--chip-ski-bg"
                 :title (t "Your {0} in review" year)
                 :sub (t "Your hours, sports, biggest days and streaks, card by card")}))))
