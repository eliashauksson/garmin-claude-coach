(ns coach.views.looking-back.years
  "Looking back › Years: the running totals of the years against each other, and the biggest months."
  (:require [clojure.string :as str]
            [coach.charts :as c]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.views.looking-back.parts :as parts]
            [coach.years :as years]))

(def url "/api/looking-back/years")

(def ^:private measures [["hours" (tk "Time")] ["km" (tk "Distance")] ["up" (tk "Climbing")] ["n" (tk "Activities")]])

(defn- text [measure v]
  (let [n (ui/thousands v)]
    (case measure "hours" (str n " h") "km" (str n " km") "up" (str n " m") n)))

(def ^:private last-day 365)
(def ^:private most-years "Lines that can still be told apart." 5)
(def ^:private colors ["--blue" "--amber" "--green" "--purple" "--text-3"])

(defn- chart [days family measure shown this-year today]
  (let [series (for [[year color] (map vector shown colors)]
                 [year color (years/running days family measure year (if (= year this-year) today last-day))])]
    (c/echart
     {:key (str "years-" measure "-" family) :class "h230"
      :option-fn
      (fn []
        (-> (c/base {:x-type "value" :grid-left 56 :y-min 0 :y-fmt ui/thousands
                     :tooltip-fmt (fn [^js ps]
                                    (let [i (first (js->clj (.-value (first ps)))) m (years/month-of i)]
                                      (c/tooltip-rows (str (t "End of day") " " (years/day-of i) " " (ui/months m))
                                                      (for [p ps]
                                                        {:label (.-seriesName p) :color (.-color p)
                                                         :value (text measure (second (js->clj (.-value p))))}))))})
            (update :xAxis assoc :min 0 :max last-day :interval 1000 :axisLabel {:show false})
            (assoc :series (concat
                            (for [[year color points] series]
                              (c/line (str year) color points :lineStyle {:width (if (= year this-year) 3 1.75)}
                                      :z (if (= year this-year) 3 2)))
                            ;; the months' names, on lines of no height, as the axis counts days
                            [{:type "scatter" :symbolSize 0 :silent true :tooltip {:show false}
                              :data (for [m (range 12)]
                                      {:value [(years/month-middle m) 0]
                                       :label {:show true :position "bottom" :distance 8
                                               :formatter (subs (ui/months m) 0 1)
                                               :color (c/css-var "--text-3") :fontSize 11}})}]))))})))

(defn view [{:keys [data route]}]
  (when-let [{:keys [days lift_days]} (get data url)]
    (let [{:keys [sport by]} (:params route)
          family  (when-not (str/blank? sport) sport)
          measure (if (contains? years/measures by) by "hours")
          there   (set (map second days))
          this    (js/parseInt (subs (ui/iso-today) 0 4) 10)
          today   (years/day-index (ui/iso-today))
          shown   (vec (take most-years (years/years-in days family)))
          so-far  #(years/total days family measure % today)]
      (list
       [:div.controls {:replicant/key "controls"}
        (ui/seg measure measures [:set-param :by])
        [:select.look-select {:aria-label (t "Sport") :on {:change [[:replace-params {:sport :event/target-value}]]}}
         [:option {:value "" :selected (nil? family)} (t "All sports")]
         (for [{:keys [id label]} ui/families :when (there (name id))]
           [:option {:replicant/key id :value (name id) :selected (= (name id) family)} (t label)])]]
       (when (contains? #{nil "ski"} family) (parts/lift-days-switch lift_days))
       (if (empty? shown)
         [:div {:replicant/key "none"} (ui/card {} [:div.sub (t "No activities yet.")])]
         (list
          [:div {:replicant/key "chart"}
           (ui/card {}
                    [:div.lab.card-title (t "Year against year")]
                    (let [before   (so-far (dec this))
                          [way by] (years/against (so-far this) before)]
                      (when (pos? (js/Math.round before))
                        [:div [:b (case way
                                    :same  (t "Exactly as much as at this point of {0}." (dec this))
                                    :about (t "About as much as at this point of {0}." (dec this))
                                    :more  (t "{0} more than at this point of {1}." (text measure by) (dec this))
                                    :less  (t "{0} less than at this point of {1}." (text measure by) (dec this)))]]))
                    (chart days family measure shown this today)
                    (ui/legend (for [[year color] (map vector shown colors)] {:label (str year) :color color})))]
          [:div.row {:replicant/key "bars"}
           (ui/card {:flex "1 1 340px"}
                    [:div.lab.card-title (t "Up to today's date")]
                    (parts/bars (for [[year color] (map vector shown colors) :let [v (so-far year)]]
                                  {:label (str year) :value v :text (text measure v) :color color}))
                    [:div.sub (t "Counted from 1 January to {0} in every year"
                                 (ui/day-month (ui/parse-date (ui/iso-today))))])
           (ui/card {:flex "1 1 340px"}
                    [:div.lab.card-title (t "Biggest months")]
                    (parts/bars (for [[month v] (years/biggest-months days family measure 5)]
                                  {:label (str (ui/months (dec (js/parseInt (subs month 5) 10)))
                                               " " (subs month 0 4))
                                   :value v :text (text measure v)})))]))))))
