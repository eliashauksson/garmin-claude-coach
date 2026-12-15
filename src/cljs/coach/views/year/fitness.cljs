(ns coach.views.year.fitness
  "The year in review's cards about fitness and records: CTL, cycling power, running and heart-rate zones. Numbers
  are shown whole, and a change is that of the whole numbers."
  (:require [coach.charts :as c]
            [coach.i18n :refer [t]]
            [coach.ui :as ui]
            [coach.views.dashboard.common :refer [axis-date]]
            [coach.views.dashboard.race :as race]
            [coach.views.year.common :refer [compared-hint count-change dates-text headline hours-text sessions-text
                                             tile]]))

(defn- whole-change
  "The change between two numbers as they are shown, rounded (\"+5\"); nil without `before`."
  [now before]
  (count-change (js/Math.round now) (some-> before js/Math.round)))

(defn- since-start
  "How a `coach.year/start-end` changed, as a line under the headline (\"+21 W since 1 Jan\"); nil when it didn't."
  [{:keys [end start since]} unit]
  (when (and start (not= (js/Math.round end) (js/Math.round start)))
    (t "{0} since {1}" (str (whole-change end start) unit) (axis-date since))))

(defn- signed-time
  "A change in seconds as \"−0:40\" or \"+1:05\"."
  [s]
  (str (cond (neg? s) "−" (pos? s) "+") (ui/hms (abs s))))

(defn- ctl-chart
  "The year's CTL as a line with a dot at its peak. Nothing in it reacts: a tap always moves the story."
  [{:keys [series peak]}]
  (c/echart
   {:key "ctl" :class "h170"
    :option-fn
    (fn []
      (assoc (c/base {:y-min 0 :grid-left 32 :x-fmt #(ui/day-month (js/Date. %))})
             :tooltip {:show false}
             :series [(-> (c/line (t "Fitness (CTL)") "--pink" series :sampling nil :silent true) c/area-wash)
                      {:type "scatter" :silent true :symbolSize 12 :data [[(:date peak) (:value peak)]]
                       :itemStyle {:color       (c/css-var "--pink")
                                   :opacity     1
                                   :borderColor (c/css-var "--surface")
                                   :borderWidth 2}}]))}))

(defn fitness-card [{:keys [from to fitness] :as d}]
  (let [{:keys [start end peak previous hardest_week]} fitness]
    (list
     (headline {:over (t "Peak fitness (CTL)") :text (ui/thousands (:value peak))
                :under (axis-date (:date peak)) :change (whole-change (:value peak) (:peak previous))})
     (ctl-chart fitness)
     [:div.story-tiles
      (when start (tile (axis-date from) start nil nil))
      (tile (axis-date to) end nil nil)]
     (when hardest_week
       [:div.story-row
        [:div.story-line
         [:span.story-label (t "Hardest week")] [:span.sp] [:b (t "{0} TSS" (ui/thousands (:tss hardest_week)))]]
        [:div.story-meta (str (dates-text hardest_week) " · " (hours-text (:hours hardest_week)) " · "
                              (sessions-text (:sessions hardest_week)))]])
     (when previous (compared-hint d)))))

(defn power-card [{:keys [power] :as d}]
  (let [{:keys [ftp bests]} power
        watts #(str (ui/thousands %) " W")]
    (list
     (if ftp
       (headline {:over (t "FTP (estimate)") :text (watts (:end ftp)) :under (since-start ftp " W")})
       (headline {:word? true :text (t "Best power")}))
     [:div.story-list
      (when ftp [:div.story-label (t "Best power")])
      (for [{:keys [s id date previous] w :watts} bests]
        [:a.story-line {:replicant/key s :href (str "#/activities/" id)}
         [:b (ui/dur-label s)] [:span.story-meta (axis-date date)] [:span.sp]
         (when previous [:span.story-change (str (whole-change w previous) " W")])
         [:b (watts w)]])]
     (when (some :previous bests) (compared-hint d)))))

(defn running-card [{{:keys [vo2max predictions]} :running}]
  (let [{:keys [start end]} predictions]
    (list
     (if vo2max
       (headline {:over (t "VO₂ max (running)") :text (ui/thousands (:end vo2max)) :under (since-start vo2max nil)})
       (headline {:word? true :text (t "Race predictions")}))
     (when end
       [:div.story-list
        [:div.story-label (t "Garmin's race predictions")]
        (for [leg ["5k" "10k" "half" "marathon"]
              :let [k (race/leg-key leg) now (k end) before (k start)]
              :when now]
          [:div.story-line {:replicant/key leg}
           (t (race/leg-short leg)) [:span.sp]
           (when before [:span.story-change (signed-time (- (js/Math.round now) (js/Math.round before)))])
           [:b (ui/hms now)]])])
     (when start [:p.story-hint (t "From {0} to {1}" (axis-date (:date start)) (axis-date (:date end)))]))))

(defn zones-card [{{:keys [seconds low_share activities previous]} :zones :as d}]
  (let [points (when previous (- low_share (:low_share previous)))]
    (list
     (headline {:text (str low_share " %") :under (t "of your heart-rate time in zones 1 and 2")
                :change (when points
                          (if (= 1 (abs points))
                            (t "{0} point" (ui/signed points))
                            (t "{0} points" (ui/signed points))))})
     (ui/zone-split seconds)
     [:p.story-hint (if (= 1 activities)
                      (t "From 1 activity with heart rate.")
                      (t "From {0} activities with heart rate." (ui/thousands activities)))]
     (when previous (compared-hint d)))))
