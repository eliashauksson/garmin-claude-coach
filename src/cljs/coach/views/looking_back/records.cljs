(ns coach.views.looking-back.records
  "Looking back › Records: the best efforts of a sport, how each improved over time, and the ones left out."
  (:require [clojure.string :as str]
            [coach.charts :as c]
            [coach.i18n :refer [t]]
            [coach.ui :as ui]
            [coach.views.looking-back.parts :as parts]))

(defn url [{:keys [sport year]}]
  (let [params (for [[k v] {:family sport :year year} :when (not (str/blank? v))]
                 (str (name k) "=" (js/encodeURIComponent v)))]
    (cond-> "/api/looking-back/records" (seq params) (str "?" (str/join "&" params)))))

(defn- change! [method record activity-id]
  [:api method (str "/api/looking-back/records/" record "/" activity-id)])

(defn- history-chart [id history family]
  (let [time?  (parts/timed? id)
        points (mapv (juxt :date :value) history)
        ;; the record still stands today
        until  (conj points [(ui/iso-today) (second (peek points))])]
    (c/echart
     {:key (str "record-" id) :class "h150"
      :option-fn
      (fn []
        (-> (c/base {:grid-left 64 :y-inverse (parts/lower-is-better? id)
                     :y-fmt (if time? ui/hms (fn [v] (if (= "far" id) (ui/thousands (/ v 1000)) (ui/thousands v))))
                     :tooltip-fmt (fn [^js p]
                                    (when-let [h (get history (.-dataIndex p))]
                                      (c/tooltip-rows (ui/date-long (:date h))
                                                      [{:label "" :value (parts/record-value id (:value h))}])))})
            (update :tooltip assoc :trigger "item")
            (cond-> time? (update :yAxis merge (parts/time-axis (map second points))))
            (assoc :series [(assoc (c/line (parts/record-name id) (:color (ui/family-by-id family)) until)
                                   :step "end" :silent true :sampling nil)
                            {:type "scatter" :symbolSize 9 :data points
                             :itemStyle {:color (c/css-var (:color (ui/family-by-id family)))
                                         :borderColor (c/css-var "--surface") :borderWidth 2}}])))})))

(defn- steps
  "How the record improved, newest first, each with a way to leave it out."
  [id history]
  [:div.table-wrap
   [:table.plain-rows
    [:tbody
     (for [[h before] (map vector (reverse history) (concat (rest (reverse history)) [nil]))]
       [:tr {:replicant/key (:id h)}
        [:td [:a.plain {:href (str "#/activities/" (:id h))} (:name h)] [:div.sub (ui/date-long (:date h))]]
        [:td.r [:b (parts/record-value id (:value h))]
         (when before [:div.sub (parts/better-by id (js/Math.abs (- (:value h) (:value before))))])]
        [:td.r [:button.link {:on {:click [(change! "DELETE" id (:id h))]}
                              :title (t "For a wrong recording, such as a lift or a car ride")}
                (t "Leave out")]]])]]])

(defn- record-card [{:keys [id history]} family open?]
  (let [{:keys [value date name]} (peek history)
        toggle [[:replace-params {:open (when-not open? id)}]]]
    [:div.look-record {:replicant/key id}
     [:button.look-row {:aria-expanded (str open?) :on {:click toggle}}
      [:span.look-text [:b (parts/record-name id)] [:span.sub name " · " (ui/date-long date)]]
      [:span.look-nums
       [:span [:b.look-value (parts/record-value id value)]]
       (when-let [p (parts/record-pace id value)] [:span.sub.narrow-hide p])
       [:span.more-chevron {:aria-hidden "true"} (if open? "⌄" "›")]]]
     (when open?
       [:div.look-open
        (if (next history)
          (history-chart id history family)
          [:div.sub (t "Not beaten since the first one.")])
        (steps id history)])]))

(defn view [{:keys [data route]}]
  (let [{:keys [open year] :as params} (:params route)]
    (when-let [d (get data (url params))]
      (let [family (:family d)]
        (list
         [:div.controls {:replicant/key "controls"}
          [:div.seg
           (for [f (:families d)]
             [:button {:replicant/key f :class (when (= f family) "on")
                       :on {:click [[:replace-params {:sport f :open nil}]]}} (t (:label (ui/family-by-id f)))])]
          [:select.look-select {:aria-label (t "Year") :on {:change [[:replace-params {:year :event/target-value}]]}}
           [:option {:value "" :selected (str/blank? year)} (t "All time")]
           (for [y (:years d)] [:option {:replicant/key y :value (str y) :selected (= (str y) year)} (str y)])]
          (ui/info "best-efforts")]
         (when (:updating d)
           [:div.sub {:replicant/key "updating"}
            (t "Still looking through your activities. More may show up here in a few minutes.")])
         [:div {:replicant/key "records"}
          (if (seq (:records d))
            (ui/card {:class "look-list"}
                     (for [r (:records d)] (record-card r family (= open (:id r)))))
            (ui/card {} [:div.sub (t "No records here yet.")]))]
         [:div.sub {:replicant/key "note"}
          (t "The fastest stretch anywhere in an activity counts. Stops count too, and GPS jumps don't.")]
         (when (seq (:left_out d))
           [:div {:replicant/key "out"}
            (ui/card {} [:div.lab.card-title (t "Left out")]
                     [:div.table-wrap
                      [:table.plain-rows
                       [:tbody
                        (for [{:keys [id name date record]} (:left_out d)]
                          [:tr {:replicant/key (str id record)}
                           [:td [:a.plain {:href (str "#/activities/" id)} name] [:div.sub (ui/date-long date)]]
                           [:td (parts/record-name record)]
                           [:td.r [:button.link {:on {:click [(change! "PUT" record id)]}}
                                  (t "Count it again")]]])]]])]))))))
