(ns coach.views.year.motion
  "The year in review's animations (coach.motion-canvas): the year's routes, drawn one activity after another."
  (:require [coach.i18n :refer [t]]
            [coach.motion-canvas :as motion-canvas]
            [coach.motion-map :as motion-map]))

(defn card
  "The view of the card that shows the animation `kind`. Its routes come with their own answer."
  [kind]
  (fn [{:keys [motion places motion-error]}]
    (list
     [:div.story-over (motion-canvas/label kind (:unit motion))]
     (cond
       (and (= "places" kind) (:places places)) (motion-map/view {:answer places})
       (and (not= "places" kind) (:start motion)) (motion-canvas/view {:kind kind :answer motion})
       motion-error    [:p.story-hint (t "Could not load: {0}" motion-error)]
       :else           [:p.story-hint (t "Loading…")]))))
