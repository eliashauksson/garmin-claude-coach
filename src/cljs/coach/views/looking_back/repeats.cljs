(ns coach.views.looking-back.repeats
  "Looking back › Repeats: the climbs and routes done three times or more, and the page of one of them: every time on
  it, two days side by side, and the times as if at the same heart rate."
  (:require [coach.charts :as c]
            [coach.i18n :refer [t tk]]
            [coach.track :as track]
            [coach.ui :as ui]
            [coach.views.looking-back.parts :as parts]))

(def list-url "/api/looking-back/places")
(defn place-url [id] (str list-url "/" id))

(defn- change! [id change] [:api "PATCH" (place-url id) change])

;; ---------------------------------------------------------------------------
;; The list

(defn- row [{:keys [id family best count outing times] :as place}]
  [:a.look-row {:replicant/key id :href (parts/page-url "repeats" {:place id})}
   (parts/thumbnail (:track place) family)
   [:span.look-text
    [:b (parts/place-name place)]
    [:span.sub (t (:label (ui/family-by-id family))) " · " (parts/place-size place)]
    (when-not (parts/named? place) [:span.sub (t "Last in: {0}" outing)])]
   [:span.look-nums
    [:span [:b count] " " [:span.sub (t "times")]]
    [:span [:b (ui/hms (:sec best))] " " [:span.sub (t "best")]]
    [:span [:b (ui/hms (:sec (:last place)))] " " [:span.sub (t "last")]]
    [:span.narrow-hide {:style {:width "90px"}}
     (c/spark (str "spark-" id) "h44" {:color (:color (ui/family-by-id family)) :values times :inverse? true})]]])

(defn- list-view [d show-hidden?]
  (let [{shown false hidden true} (group-by :hidden (:places d))]
    (list
     (when (:updating d)
       [:div.sub {:replicant/key "updating"} (t "Still looking through your activities. More may show up here in a few minutes.")])
     (for [[kind title sub] [["climb" (t "Climbs")
                              (t "Found in your recordings, whatever way you took before and after.")]
                             ["route" (t "Routes")
                              (t "The whole way, done at least three times in the same direction.")]]
           :let [places (filter #(= kind (:kind %)) shown)]]
       [:div.look-section {:replicant/key kind}
        [:div.look-head [:h2.section-title title] (ui/info (if (= "climb" kind) "repeat-climbs" "repeat-routes"))
         [:span.sub sub]]
        (if (seq places)
          (ui/card {:class "look-list"} (map row places))
          (ui/card {} [:div.sub (if (= "climb" kind)
                                  (t "No climb of 80 m or more done three times yet.")
                                  (t "No route done three times yet."))]))])
     (when (seq hidden)
       [:div.look-section {:replicant/key "hidden"}
        [:div [:button.link {:on {:click [[:set-ui :hidden-places (not show-hidden?)]]}}
               (if show-hidden? (t "Hide them again") (t "Show {0} hidden ones" (count hidden)))]]
        (when show-hidden? (ui/card {:class "look-list"} (map row hidden)))]))))

;; ---------------------------------------------------------------------------
;; One place

(defn- day-bests
  "Of each activity its best time there, oldest first."
  [efforts]
  (->> (group-by :activity_id efforts) vals
       (map #(apply min-key :sec %))
       (sort-by (juxt :date :activity_id)) vec))

(defn- chosen-pair
  "The two times side by side, of `days`: those in the address, else the last one against the best, or the second best.
  The second is nil when it was all on one day."
  [days a b]
  (let [of  (fn [id] (some #(when (= (str id) (str (:activity_id %))) %) days))
        one (or (of a) (peek days))]
    [one (or (of b) (first (remove #{one} (sort-by :sec days))))]))

(defn gap-along
  "Seconds the first effort is ahead of the second at each step of the way, nil when they can't be laid side by side."
  [a b]
  (when (and (:along a) (:along b))
    (mapv - (:along b) (:along a))))

(defn- decisive
  "The quarter of the way where most of the final gap came about: [from to] as shares of the way."
  [gap]
  (let [n    (dec (count gap))
        w    (quot n 4)
        sign (if (neg? (peek gap)) -1 1)
        i    (apply max-key #(* sign (- (gap (+ % w)) (gap %))) (range (inc (- n w))))]
    [(/ i n) (/ (+ i w) n)]))

(defn- km-axis [metres] {:type "value" :min 0 :max (/ metres 1000)})

(defn- gap-charts [{:keys [distance_m profile]} gap]
  (let [km  (/ distance_m 1000)
        n   (dec (count gap))
        at  (fn [i] (* km (/ i n)))
        most (* 1.1 (apply max 5 (map js/Math.abs gap)))
        step (parts/time-step most 2)
        top  (* step (js/Math.ceil (/ most step)))
        fmt (fn [v] (if (zero? v) "0" (str (if (neg? v) "−" "+") (parts/span v))))]
    (list
     (c/echart
      {:key "gap" :class "h170" :group "place"
       :option-fn
       (fn []
         (-> (c/base {:x-type "value" :grid-left 64 :y-min (- top) :y-max top :y-fmt fmt :x-fmt #(str (ui/fixed % 1) " km")
                      :tooltip-fmt (fn [^js ps]
                                     (let [[x y] (js->clj (.-value (first ps)))]
                                       (c/tooltip-rows (t "at km {0}" (ui/fixed x 1))
                                                       [{:label (if (neg? y) (t "behind") (t "ahead"))
                                                         :value (parts/span y) :color (c/css-var "--blue")}])))})
             (update :xAxis merge (km-axis distance_m))
             (assoc-in [:yAxis :interval] step)
             (assoc :series [(assoc (c/line (t "Gap") "--blue" (map-indexed (fn [i y] [(at i) y]) gap))
                                    :markLine {:silent true :symbol "none" :label {:show false}
                                               :lineStyle {:color (c/css-var "--text-3") :type "solid"}
                                               :data [{:yAxis 0}]})])))})
     (when profile
       (c/echart
        {:key "profile" :class "h120" :group "place"
         :option-fn
         (fn []
           (-> (c/base {:x-type "value" :grid-left 64 :y-fmt #(str % " m") :x-fmt #(str (ui/fixed % 1) " km")
                        :tooltip-fmt (fn [^js ps]
                                       (let [[x y] (js->clj (.-value (first ps)))]
                                         (c/tooltip-rows (t "at km {0}" (ui/fixed x 1))
                                                         [{:label (t "Altitude") 
                                                          :value (str (js/Math.round y) " m")}])))})
               (update :xAxis merge (km-axis distance_m))
               (assoc-in [:yAxis :splitNumber] 3)
               (assoc :series [(c/area-wash (c/line (t "Altitude") "--green"
                                                        (map (fn [[m h]] [(/ m 1000) h]) profile)))])))})))))

(defn- pick-day [k label color efforts chosen best]
  [:label.look-field [:span [:span.dot-inline {:style {:background (str "var(" color ")")}}] label]
   [:select {:value (str (:activity_id chosen)) :on {:change [[:replace-params {k :event/target-value}]]}}
    (for [{:keys [activity_id date sec start_s] :as e} (reverse efforts)]
      [:option {:replicant/key (str activity_id "-" start_s) :value (str activity_id) :selected (= e chosen)}
       (str (ui/date-short date) " · " (ui/hms sec) (when (= e best) (str " (" (t "best") ")")))])]])

(defn- side-by-side [{:keys [distance_m] :as place} days [a b] best]
  (let [ahead (- (:sec b) (:sec a))
        bpm   (when (and (:hr a) (:hr b)) (- (js/Math.round (:hr a)) (js/Math.round (:hr b))))
        gap   (gap-along a b)]
    (ui/card {}
             [:div.lab.card-title (t "Two days side by side")]
             [:div.look-find.pair
              (pick-day :a (t "This day") "--blue" days a best)
              (pick-day :b (t "Against") "--amber" days b best)
              [:button.btn-ghost {:on {:click [[:replace-params {:a (str (:activity_id b))
                                                                 :b (str (:activity_id a))}]]}}
               (t "Swap")]]
             (if (= (:activity_id a) (:activity_id b))
               [:div.sub (t "Choose two different days.")]
               (list
                [:div {:replicant/key "say"}
                 [:b (cond (< (js/Math.abs ahead) 1) (t "Both took the same time.")
                           (pos? ahead) (t "{0} was {1} faster." (ui/date-long (:date a)) (parts/span ahead))
                           :else        (t "{0} was {1} slower." (ui/date-long (:date a)) (parts/span ahead)))]
                 (when bpm
                   (str " " (cond (zero? bpm) (t "The heart rate was the same.")
                                  (pos? bpm)  (t "The heart rate was {0} bpm higher." bpm)
                                  :else       (t "The heart rate was {0} bpm lower." (- bpm)))))
                 (when (and gap (>= (js/Math.abs ahead) 1))
                   (let [[from to] (decisive gap) km #(ui/fixed (* % (/ distance_m 1000)) 1)]
                     (str " " (if (pos? ahead)
                                (t "Most of it was won between km {0} and {1}." (km from) (km to))
                                (t "Most of it was lost between km {0} and {1}." (km from) (km to))))))]
                (if gap
                  [:div.look-section {:replicant/key "charts"}
                   [:div.sub (t "How far ahead or behind along the way. Above the line, {0} is ahead."
                            (ui/date-long (:date a)))]
                   (gap-charts place gap)]
                  [:div.sub {:replicant/key "no-charts"}
                   (t "One of the two started somewhere else on the loop, so they can't be compared along the way.")]))))))

(defn- median [xs] (let [s (vec (sort xs))] (when (seq s) (s (quot (count s) 2)))))

(defn fair-change
  "How much faster at the same heart rate the times of the last year with three or more were than those of the year
  before: [year seconds], nil without two such years in a row."
  [efforts]
  (let [by-year (->> efforts (filter :fair) (group-by #(js/parseInt (subs (:date %) 0 4) 10)))
        enough? #(>= (count (by-year %)) 3)
        year    (last (sort (filter #(and (enough? %) (enough? (dec %))) (keys by-year))))]
    (when year
      [year (- (median (map :fair (by-year (dec year)))) (median (map :fair (by-year year))))])))

(defn- times-card [{:keys [id efforts usual_hr]} [a b] fair? best]
  (let [efforts (if fair? (vec (filter :fair efforts)) (vec efforts))]
    (ui/card {}
             [:div.lab.card-title (t "Every time you did it") (ui/info "same-heart-rate") [:span.sp]
              (when usual_hr
                (ui/seg (boolean fair?) [[false (tk "Your time")] [true (tk "At the same heart rate")]]
                        [:set-ui :fair-times]
                        {:soft? true}))]
             (when fair?
               (list
                (when-let [[year gap] (fair-change efforts)]
                  [:div {:replicant/key "say"}
                   [:b (cond
                         ;; the heart rate alone moves a time more than this
                         (< (js/Math.abs gap) (* 0.02 (:sec best)))
                         (t "About as fast in {0} as in {1} for the same effort." year (dec year))
                         (pos? gap)
                         (t "About {0} faster in {1} than in {2} for the same effort." (parts/span gap) year (dec year))
                         :else
                         (t "About {0} slower in {1} than in {2} for the same effort."
                            (parts/span gap) year (dec year)))]])
                [:div.sub {:replicant/key "sub"}
                 (t "An estimate of each time as if your heart had beaten at {0} bpm, your usual here. Heat, sleep and caffeine move the heart rate too, so trust the direction more than single dots." (js/Math.round usual_hr))]))
             (when-not fair? [:div.sub (t "Higher is faster. Tap a dot to compare that day below.")])
             (parts/times-chart {:key (str "all-" fair?) :class "h230" :efforts efforts :k (if fair? :fair :sec)
                                 :marks {(:activity_id b) "--amber" (:activity_id a) "--blue"}
                                 :on-pick (fn [{day :activity_id}]
                                            (.replace js/location
                                                      (parts/page-url "repeats" {:place id :a day
                                                                                 :b (when (not= day (:activity_id b))
                                                                                      (:activity_id b))})))})
             [:div.pills (ui/pill "--blue" (ui/date-short (:date a)))
              (when b (ui/pill "--amber" (ui/date-short (:date b))))
              (when-not (#{(:activity_id a) (:activity_id b)} (:activity_id best))
                (ui/pill (t "Best: {0} on {1}" (ui/hms (:sec best)) (ui/date-short (:date best)))))])))

(def ^:private table-rows 10)

(defn- fastest-card [{:keys [efforts]} best]
  (ui/card {:flex "1 1 340px"}
           [:div.lab.card-title (t "Fastest first")]
           [:div.table-wrap
            [:table.plain-rows
             [:thead [:tr [:th (t "Date")] [:th.r (t "Time")] [:th.r (t "To best")] [:th.r "bpm"]]]
             [:tbody
              (for [{:keys [activity_id start_s date sec hr] :as e} (take table-rows (sort-by :sec efforts))]
                [:tr {:replicant/key (str activity_id "-" start_s)}
                 [:td [:a.plain {:href (str "#/activities/" activity_id)} (ui/date-short date)]]
                 [:td.r [:b (ui/hms sec)]]
                 [:td.r (if (= e best) [:b.good (t "best")] (str "+" (ui/hms (- sec (:sec best)))))]
                 [:td.r (some-> hr js/Math.round)]])]]]
           (when (> (count efforts) table-rows)
             [:div.sub (t "The {0} fastest of {1}." table-rows (count efforts))])))

(defn- name-form
  "The heading with its buttons, or the field for a name while `editing` holds one."
  [{:keys [id] :as place} editing]
  (if editing
    [:form.look-name {:on {:submit [[:prevent-default]
                                    ;; the map's name, left as it is, stays the map's
                                    (when (not= editing (parts/place-name place)) (change! id {:name editing}))
                                    [:set-in-ui :place-names id nil]]}}
     [:input {:value editing :maxlength 80 :aria-label (t "Name") :placeholder (parts/place-name (dissoc place :name))
              :replicant/on-mount (fn [{:replicant/keys [node]}] (.focus node))
              :on {:input [[:set-in-ui :place-names id :event/target-value]]}}]
     [:button.btn-ink {:type "submit"} (t "Save")]
     [:button.link {:type "button" :on {:click [[:set-in-ui :place-names id nil]]}} (t "Cancel")]
     (when (:map_name place) [:div.sub (t "Empty the field to go back to the name from the map.")])]
    [:div.page-head
     [:div.title [:h1 (parts/place-name place)]]
     [:button.link {:on {:click [[:set-in-ui :place-names id (if (parts/named? place) (parts/place-name place) "")]]}}
      (if (parts/named? place) (t "Rename") (t "Give it a name"))]
     [:button.link {:on {:click [(change! id {:hidden (not (:hidden place))})]}}
      (if (:hidden place) (t "Show it again") (t "Hide"))]]))

(defn- place-view [{:keys [kind family efforts up_m] :as place} {:keys [a b]} ui-state]
  (let [best  (apply min-key :sec efforts)
        days  (day-bests efforts)
        pair  (chosen-pair days a b)
        climb? (= "climb" kind)
        mps   (/ (:distance_m place) (:sec best))
        latest (last efforts)]
    (list
     [:div {:replicant/key "back"} (ui/back-link (parts/page-url "repeats") (t "← Repeats"))]
     [:div {:replicant/key "name"} (name-form place (get-in ui-state [:place-names (:id place)]))
      [:div.sub (t (:label (ui/family-by-id family))) " · " (parts/place-size place)]
      (when (:hidden place) [:div.sub (t "Hidden: it doesn't show in the list or under an activity.")])]
     [:div.row {:replicant/key "tiles"}
      (ui/tile {:label (t "Best") :value (ui/hms (:sec best)) :sub (ui/date-long (:date best))
                :tint "green" :size "sm"})
      (ui/tile {:label (t "Last time") :value (ui/hms (:sec latest)) :sub (ui/date-long (:date latest))
                :tint "blue" :size "sm"})
      (if climb?
        (ui/tile {:label (t "Best climbing rate") :value (ui/thousands (/ (* 3600 up_m) (:sec best))) 
                  :unit "m/h" :tint "amber"
                  :size "sm" :sub (t "on your best day")})
        (let [[v unit] (.split (parts/speed-text family mps) " ")]
          (ui/tile {:label (if (= "bike" family) (t "Best speed") (t "Best pace")) :value v :unit unit
                    :tint "amber" :size "sm"
                    :sub (t "on your best day")})))
      (ui/tile {:label (t "Times done") :value (str (count efforts)) :tint "purple" :size "sm"
                :sub (t "since {0}" (ui/date-long (:date (first efforts))))})]
     [:div {:replicant/key "times"} (times-card place pair (and (:usual_hr place) (:fair-times ui-state)) best)]
     (when (second pair) [:div {:replicant/key "pair"} (side-by-side place days pair best)])
     [:div.row {:replicant/key "last"}
      (fastest-card place best)
      (ui/card {:flex "1 1 340px"} [:div.lab.card-title (t "Where it is")]
               (c/route-map {:key (str "place-map-" (:id place) "-" (count (:line place)))
                             :latlngs (track/decode (:line place)) :family (keyword family)}))])))

(defn view [{:keys [data route] ui-state :ui}]
  (let [{id :place :as params} (:params route)]
    (if id
      (when-let [p (get data (place-url id))] (place-view p params ui-state))
      (when-let [d (get data list-url)] (list-view d (:hidden-places ui-state))))))
