(ns coach.views.year.recovery
  "The year in review's cards about recovery: sleep (with the steps), and the heart at rest (resting heart rate and
  overnight HRV). Numbers are shown whole, and a change is that of the numbers as shown."
  (:require [coach.i18n :refer [t]]
            [coach.ui :as ui]
            [coach.views.year.common :refer [change compared-hint headline tile whole-change]]))

(defn- with-unit [text unit] (when text (str text " " unit)))

(defn sleep-card [{{:keys [sleep_s sleep_score steps]} :recovery :as d}]
  (let [{:keys [avg previous] nights :days} sleep_s]
    (list
     (headline {:over (t "Average sleep") :text (ui/hm avg)
                :under (if (= 1 nights) (t "from 1 night") (t "from {0} nights" nights))
                :change (with-unit (whole-change (/ avg 60) (some-> previous (/ 60))) "min")})
     (when (or sleep_score steps)
       [:div.story-tiles
        (when-let [{:keys [avg previous]} sleep_score]
          (tile (t "Sleep score") avg nil (whole-change avg previous)))
        (when-let [{:keys [avg previous]} steps]
          (tile (t "Steps per day") avg nil (change avg previous)))])
     (when (some :previous [sleep_s sleep_score steps]) (compared-hint d)))))

(defn- month-lines
  "The lowest and the highest month of a heart metric, where there are any."
  [{:keys [lowest highest]} unit]
  (for [[label {:keys [month avg]}] [[(t "Lowest month") lowest] [(t "Highest month") highest]]
        :when month]
    [:div.story-line {:replicant/key label}
     label [:span.story-meta (ui/months (dec month))] [:span.sp] [:b (with-unit (ui/thousands avg) unit)]]))

(defn heart-card
  "Resting heart rate first, then HRV; only HRV when there is no resting heart rate."
  [{{:keys [rhr hrv]} :recovery :as d}]
  (let [[{:keys [avg previous days] :as main} label unit] (if rhr
                                                            [rhr (t "Resting heart rate") "bpm"]
                                                            [hrv (t "Overnight HRV") "ms"])]
    (list
     (headline {:over label :text (with-unit (ui/thousands avg) unit)
                :under (if (= 1 days) (t "from 1 day") (t "average of {0} days" days))
                :change (with-unit (whole-change avg previous) unit)})
     (when (:lowest main) [:div.story-list (month-lines main unit)])
     (when (and rhr hrv)
       [:div.story-list
        [:div.story-label (t "Overnight HRV")]
        [:div.story-line
         (t "Average") [:span.sp]
         (when (:previous hrv)
           [:span.story-change (with-unit (whole-change (:avg hrv) (:previous hrv)) "ms")])
         [:b (with-unit (ui/thousands (:avg hrv)) "ms")]]
        (month-lines hrv "ms")])
     (when (some :previous [rhr hrv]) (compared-hint d)))))
