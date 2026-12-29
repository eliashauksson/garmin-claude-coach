(ns coach.views.looking-back
  "More › Looking back: past activities, the climbs and routes done again and again, the records and the years. What is
  chosen is in the address, so that the way back from an activity leads to the same place."
  (:require [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.views.looking-back.activities :as activities]
            [coach.views.looking-back.parts :as parts]
            [coach.views.looking-back.records :as records]
            [coach.views.looking-back.repeats :as repeats]
            [coach.views.looking-back.years :as years]))

(def ^:private tabs [["activities" (tk "Activities")] ["repeats" (tk "Repeats")] ["records" (tk "Records")]
                     ["years" (tk "Years")]])

(defn- tab-of [{:keys [params]}] (or (some (fn [[id]] (when (= id (:tab params)) id)) tabs) "activities"))

(defn urls [{:keys [params] :as route}]
  (case (tab-of route)
    "activities" [(activities/url params)]
    "repeats"    [(if-let [id (:place params)] (repeats/place-url id) repeats/list-url)]
    "records"    [(records/url params)]
    "years"      [years/url]))

(defn keeps-shown?
  "Whether the page goes on showing what it has while more loads: the list while a search is typed."
  [{:keys [route]}]
  (and (= :looking-back (:page route)) (= "activities" (tab-of route))))

(defn view [{:keys [route data errors] :as s}]
  (let [tab   (tab-of route)
        error (some errors (urls route))]
    [:div.looking-back {:style {:display "contents"}}
     (when-not (:place (:params route))
       (list
        [:div {:replicant/key "back"} (ui/back-link)]
        [:div.page-head {:replicant/key "head"} [:div.title [:h1 (t "Looking back")]]]
        [:nav.seg {:replicant/key "tabs" :aria-label (t "Looking back")}
         (for [[id label] tabs]
           [:a {:replicant/key id :href (parts/page-url id) :class (when (= id tab) "on")
                :aria-current (when (= id tab) "page")} (t label)])]))
     (when (and error (not (some data (urls route)))) [:div.sub {:replicant/key "error"} (t "Error: {0}" error)])
     (case tab
       "activities" (activities/view s)
       "repeats"    (repeats/view s)
       "records"    (records/view s)
       "years"      (years/view s))]))
