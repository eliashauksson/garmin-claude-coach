(ns coach.views.year.activities
  "The year in review's cards made from the activities themselves: totals, sports, months and weekdays, biggest
  days, streaks, the GPS tracks and the summits."
  (:require [coach.charts :as c]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.views.dashboard.common :refer [axis-date]]
            [coach.views.year.common :refer [change compared-hint count-change dates-text family-legend headline
                                             hours-text sessions-text tile]]
            [coach.year-tracks :as year-tracks]))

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

(defn opening-card [{:keys [year to in_progress]}]
  (list
   (headline {:over (t "Year in review") :text year
              :under (when in_progress (t "So far, to {0}" (axis-date to)))})
   [:p.story-hint (t "Tap on the right for the next card and on the left to go back. Swiping and the arrow keys work too.")]))

(defn totals-card [{:keys [totals] :as d}]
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

(defn sports-card [{:keys [sports totals]}]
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

(defn months-card [{:keys [months]}]
  (let [{:keys [month hours]} (most-hours months)]
    (list
     (headline {:over (t "Your biggest month") :word? true :text (ui/long-months (dec month))
                :under (hours-text hours)})
     (hours-chart "months" months (mapv #(ui/months (dec (:month %))) months)))))

(defn weekdays-card [{:keys [weekdays]}]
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

(defn biggest-card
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

(defn streaks-card [{{:keys [days weeks]} :streaks}]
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

(defn tracks-card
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

(defn peaks-card [{:keys [year peaks] :as d}]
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
