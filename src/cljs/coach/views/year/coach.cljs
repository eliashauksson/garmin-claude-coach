(ns coach.views.year.coach
  "The year in review's card about the plan and the coach."
  (:require [coach.i18n :refer [t]]
            [coach.ui :as ui]
            [coach.views.dashboard.common :refer [axis-date]]
            [coach.views.year.common :refer [headline tile]]))

(defn coach-card [{{:keys [sessions rpe adjustments notes]} :coach}]
  (let [{:keys [done skipped missed share since]} sessions
        planned (+ done skipped missed)
        line    (fn [label meta value]
                  [:div.story-line {:replicant/key label}
                   label (when meta [:span.story-meta meta]) [:span.sp] [:b value]])]
    (list
     (if sessions
       (headline {:text (str share " %")
                  :under (if (= 1 planned)
                           (t "of 1 planned session done")
                           (t "of {0} planned sessions done" (ui/thousands planned)))})
       (headline {:word? true :text (t "Your coach")}))
     (when sessions
       [:div.story-tiles.three
        (tile (t "Done") done nil nil)
        (tile (t "Skipped") skipped nil nil)
        (tile (t "Missed") missed nil nil)])
     (when (or rpe adjustments notes)
       [:div.story-list
        (when-let [{n :sessions :keys [avg]} rpe]
          (line (t "Average RPE")
                (if (= 1 n) (t "from 1 session") (t "from {0} sessions" (ui/thousands n)))
                (ui/fixed avg 1)))
        (when adjustments (line (t "Plan adjustments accepted") nil (ui/thousands adjustments)))
        (when notes (line (t "Coach's notes") nil (ui/thousands notes)))])
     (when since [:p.story-hint (t "Planned sessions from {0} on" (axis-date since))]))))
