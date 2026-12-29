(ns coach.views.compare
  "\"How it compares\" and the splits on an activity's page, from `/api/activities/:id/compare`: only the cards
  that have something to say about this activity."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.views.looking-back.parts :as parts]))

(defn url [id] (str "/api/activities/" id "/compare"))

(def ^:private rank-names {1 (tk "Your fastest time on {0}.") 2 (tk "Your second fastest time on {0}.")
                           3 (tk "Your third fastest time on {0}.")})

(defn- usual-form
  "How the activity was against similar ones, heart rate counted in; nil without."
  [{:keys [percent]}]
  (when percent
    (let [p (js/Math.abs percent)]
      (cond (< p 1.5)       (t "About your usual form.")
            (pos? percent)  (t "Allowing for heart rate, about {0} % faster than usual." (js/Math.round p))
            :else           (t "Allowing for heart rate, about {0} % slower than usual." (js/Math.round p))))))

(defn- headline
  "The most interesting fact in a line: a record of its day, a top time on a climb or route, a second or third best, or
  the form."
  [{:keys [standing places similar]}]
  (let [{:keys [id value rank beaten] :as top} (first standing)
        place (first places)
        what  (when top [(parts/record-name id) (parts/record-value id value)])]
    (cond
      (and (= 1 rank) beaten) (apply t "Your record until {0}: {1}, {2}." (ui/date-long (:date beaten)) what)
      (= 1 rank)              (apply t "New record: {0}, {1}." what)
      (and place (<= (:rank place) 3))
      (t (rank-names (:rank place)) (cond (parts/named? place)      (parts/place-name place)
                                          (= "climb" (:kind place)) (t "this climb")
                                          :else                     (t "this route")))
      (= 2 rank)              (apply t "Your second best: {0}, {1}." what)
      (= 3 rank)              (apply t "Your third best: {0}, {1}." what)
      :else                   (usual-form similar))))

(defn- card [title info & children]
  (into (ui/card {:flex "1 1 340px"} [:div.lab.card-title title (ui/info info)]) children))

(defn- standing-card [standing family]
  (card (t "Best efforts in it") "best-efforts"
        [:div.table-wrap
         [:table.plain-rows
          [:tbody
           (for [{:keys [id value rank by beaten]} standing]
             [:tr {:replicant/key id}
              [:td [:a.plain {:href (parts/page-url "records" {:sport family :open id})} [:b (parts/record-name id)]]]
              [:td.r [:b (parts/record-value id value)]]
              [:td.r (case rank
                       1 [:span [:b.good (t "Record")] " " (parts/better-by id by)]
                       2 (t "Second best")
                       (t "Third best"))
               (when beaten [:div.sub (t "beaten on {0}" (ui/date-short (:date beaten)))])]])]]]
        [:div.sub (t "As it stood on that day.")]))

(defn- rank-text [rank n]
  (case rank
    1 (t "your fastest of {0}" n) 2 (t "your second fastest of {0}" n) 3 (t "your third fastest of {0}" n)
    (t "number {0} of {1}" rank n)))

(defn- place-card [{:keys [id kind efforts effort rank best previous record_then] :as place} activity-id]
  (let [gap (when previous (- (:sec previous) (:sec effort)))]
    [:div.card-slot {:replicant/key (str "place-" id)}
     (ui/card {}
              [:div.lab.card-title (parts/place-name place)
               (ui/info (if (= "climb" kind) "repeat-climbs" "repeat-routes"))
               [:span.sp]
               [:a.link {:href (parts/page-url "repeats" {:place id :a activity-id})} (t "Compare two days")]]
              [:div.sub (parts/place-size place)]
              [:div [:b (ui/hms (:sec effort)) ", " (rank-text rank (count efforts))] ". "
               (when (> rank 1) (str (t "{0} off your best." (parts/span (- (:sec effort) (:sec best)))) " "))
               (when gap
                 (str (cond (< (js/Math.abs gap) 1) (t "The same as the time before.")
                            (pos? gap)              (t "{0} faster than the time before." (parts/span gap))
                            :else                   (t "{0} slower than the time before." (parts/span gap)))
                      " "))
               (when record_then (t "It was your record on that day."))]
              (parts/times-chart {:key (str "times-" id) :class "h150" :k :sec :efforts (vec efforts)
                                  :marks (assoc {(:activity_id best) "--amber"} activity-id "--blue")
                                  :on-pick (fn [{other :activity_id}]
                                             (when (not= other activity-id)
                                               (set! (.-hash js/location) (str "#/activities/" other))))})
              [:div.pills (ui/pill "--blue" (t "This one"))
               (when (not= (:activity_id best) activity-id) (ui/pill "--amber" (t "Your best")))])]))

(defn- difference [this usual text faster? slower-word faster-word]
  (if (= (text this) (text usual)) (t "the same")
      (str (if faster? faster-word slower-word))))

(defn- similar-card [{:keys [count pace usual_pace hr usual_hr] :as similar} family]
  (let [bike?  (= "bike" family)
        speed  #(parts/speed-text family (/ 1000 %))
        gap    (if bike?
                 (str (ui/fixed (js/Math.abs (- (/ 3600 pace) (/ 3600 usual_pace))) 1) " km/h")
                 (parts/span (- pace usual_pace)))
        row    (fn [label this usual diff]
                 [:tr {:replicant/key label} [:td label] [:td.r [:b this]] [:td.r usual] [:td.r diff]])]
    (card (t "Against similar ones") "similar-activities"
          (when-let [form (usual-form similar)] [:div [:b form]])
          [:div.table-wrap
           [:table.plain-rows
            [:thead [:tr [:th ""] [:th.r (t "This one")] [:th.r (t "Usual")] [:th.r (t "Difference")]]]
            [:tbody
             (row (if bike? (t "Speed") (t "Pace")) (speed pace) (speed usual_pace)
                  (difference pace usual_pace speed (< pace usual_pace) (t "{0} slower" gap) (t "{0} faster" gap)))
             (when (and hr usual_hr)
               (let [bpm #(str (js/Math.round %) " bpm")
                     by  (js/Math.abs (- (js/Math.round hr) (js/Math.round usual_hr)))]
                 (row (t "Heart rate") (bpm hr) (bpm usual_hr)
                      (difference hr usual_hr bpm (< hr usual_hr) (t "{0} higher" by) (t "{0} lower" by)))))]]]
          [:div.sub (t "{0} of a similar length and climbing in the 12 months before." count)])))

(defn- year-card [{:keys [year this before week]} family]
  (let [km?   (pos? (:km this))
        value (if km? :km #(/ (:sec %) 3600))
        text  #(str (ui/thousands (value %)) (if km? " km" " h"))
        gap   (when before (- (value this) (value before)))]
    (card (t "Your {0} with it" year) nil
          [:div [:b (t "{0} of {1} in {2} so far" (text this) (t (:plural (ui/family-by-id family))) year)]
           (when gap
             [:span ", " (if (neg? gap)
                           (t "{0} less than a year before" (text {:km (- gap) :sec (* 3600 (- gap))}))
                           (t "{0} more than a year before" (text {:km gap :sec (* 3600 gap)})))])
           "."]
          (when before
            (parts/bars [{:label (str year) :value (value this) :text (text this)}
                         {:label (str (dec year)) :value (value before) :text (text before) :color "--amber"}]))
          [:div.sub (if (= 1 (:n week))
                      (t "The first activity of that week.")
                      (t "Activity {0} of that week, {1} so far." (:n week) (ui/hm (:sec week))))])))

(defn section
  "\"How it compares\" for the activity `a`, `d` the answer for it."
  [d a]
  (let [family (name (:id (ui/family (:sport a))))]
    [:div.compare {:replicant/key "compare"}
     [:div.compare-head [:h2.section-title (t "How it compares")] (when-let [h (headline d)] [:b h])]
     (when (:updating d) [:div.sub (t "Still looking through your earlier activities. More may show up here in a few minutes.")])
     [:div.row
      (when (seq (:standing d)) (standing-card (:standing d) family))
      (for [p (take 2 (:places d))] (place-card p (:id a)))
      (when (:similar d) (similar-card (:similar d) family))
      (year-card (:year d) family)]
     (when-let [more (seq (drop 2 (:places d)))]
       [:div.sub (t "Also in it:") " "
        (interpose " · " (for [{:keys [id effort rank efforts] :as p} more]
                           [:a.link {:replicant/key id :href (parts/page-url "repeats" {:place id :a (:id a)})}
                            (str (parts/place-name p) ", " (ui/hms (:sec effort)) ", "
                                 (rank-text rank (count efforts)))]))])]))

;; ---------------------------------------------------------------------------
;; Splits and climbs. The chosen row is kept in [:ui :splits] and shows in the charts and on the map

(defn- rows-of [d tab] (if (= "climbs" tab) (:climbs d) (:splits d)))

(defn- choice
  "The tab and row chosen on this activity's page."
  [d activity-id {:keys [id tab row]}]
  (let [mine? (= id activity-id)
        tab   (if (or (empty? (:splits d)) (and mine? (= "climbs" tab) (seq (:climbs d)))) "climbs" "splits")]
    {:tab tab :row (when (and mine? row (< row (count (rows-of d tab)))) row)}))

(defn chosen
  "The chosen split or climb as [start end] in seconds of the recording, nil without one."
  [d activity-id ui-splits]
  (let [{:keys [tab row]} (choice d activity-id ui-splits)]
    (when-let [{:keys [start sec]} (when row (nth (rows-of d tab) row))]
      [start (+ start sec)])))

(defn- split-label [{:keys [from to]} split-m last?]
  (cond (not= 1000 split-m)                 (str (/ from 1000) "–" (ui/fixed (/ to 1000) (if last? 1 0)))
        (and last? (< (- to from) 990))     (t "Last {0} m" (* 10 (js/Math.round (/ (- to from) 10))))
        :else                               (str (inc (js/Math.round (/ from 1000))))))

(defn- halves
  "How the second half of a flat run went against the first, by its whole splits; nil when it says nothing."
  [{:keys [splits split_m]} family]
  (let [whole (vec (filter #(< (js/Math.abs (- (:to %) (:from %) split_m)) 1) splits))
        half  (quot (count whole) 2)
        up    (reduce + (keep :up whole))]
    (when (and (= "run" family) (>= half 2) (< (/ up (count whole)) 12))
      (let [sec (fn [rows] (reduce + (map :sec rows)))
            gap (- (sec (take half whole)) (sec (take-last half whole)))]
        (cond (< (js/Math.abs gap) (* 2 half)) (t "Evenly paced: both halves took about the same.")
              (pos? gap)                       (t "The second half was {0} faster than the first." (parts/span gap))
              :else
              (t "The second half was {0} slower than the first." (parts/span gap)))))))

(defn splits-card
  "The kilometres (5 km on a ride) and the climbs of the activity `a`; tapping a line marks it."
  [d a ui-splits]
  (let [family  (name (:id (ui/family (:sport a))))
        id      (:id a)
        {:keys [tab row]} (choice d id ui-splits)
        climbs? (= "climbs" tab)
        rows    (vec (rows-of d tab))
        speed   (fn [{:keys [from to sec]}] (if (pos? sec) (/ (- to from) sec) 0))
        speeds  (map speed rows)
        top     (apply max 0 speeds)
        low     (* 0.6 (apply min top speeds))
        pick    (fn [i] [[:set-ui :splits {:id id :tab tab :row (when (not= i row) i)}]])
        heads   [(cond climbs? (t "Climb") (= 1000 (:split_m d)) "km" :else "km")
                 (when climbs? (t "Distance")) "" (if (= "bike" family) (t "Speed") (t "Pace"))
                 (if climbs? (t "Time") (t "Up / down")) (if climbs? "m/h" "bpm")]]
    (when (seq rows)
      [:div {:replicant/key "splits"}
       (ui/card {}
                [:div.lab.card-title (if climbs? (t "Climbs") (t "Splits")) (ui/info "splits") [:span.sp]
                 (when (and (seq (:splits d)) (seq (:climbs d)))
                   (ui/seg tab [["splits" (if (= 1000 (:split_m d)) (tk "Every km") (tk "Every 5 km"))]
                                ["climbs" (tk "Climbs")]]
                           [:choose-splits id] {:soft? true}))]
                (when-let [h (when-not climbs? (halves d family))] [:div [:b h]])
                [:div.sub (t "Tap a line to see it in the charts and on the map.")]
                [:div.table-wrap.splits
                 [:table.plain-rows
                  [:thead [:tr (for [[i h] (map-indexed vector heads) :when h]
                                 [:th {:replicant/key i :class (remove nil? [(when (> i 2) "r")
                                                                                (when (= 4 i) "narrow-hide")
                                                                             (when (= 2 i) "bar-col")])} h])]]
                  [:tbody
                   (for [[i {:keys [from to sec hr up down place] :as r}] (map-indexed vector rows)]
                     [:tr.click {:replicant/key i :class (when (= i row) "on") :tabindex 0
                                 :on {:click (pick i) :keydown [[:on-enter-key (first (pick i))]]}}
                      [:td [:b (cond (not climbs?) (split-label r (:split_m d) (= i (dec (count rows))))
                                     (parts/named? place) (parts/place-name place)
                                     :else         (t "at km {0}" (ui/fixed (/ from 1000) 1)))]]
                      (when climbs? [:td (str (ui/km (- to from)) " km")])
                      [:td.bar-col [:div.cmp-bar {:class family
                                                  :style {:width (str (max 4 (* 100 (/ (- (speed r) low)
                                                                                        (max 1e-9 (- top low)))))
                                                                      "%")}}]]
                      [:td.r [:b (first (str/split (parts/speed-text family (speed r)) #" "))]]
                      [:td.r.narrow-hide (if climbs?
                                           (ui/hms sec)
                                           (when up (str "+" (js/Math.round up) " / −" (js/Math.round down) " m")))]
                      [:td.r (if climbs? (ui/thousands (/ up sec (/ 1 3600))) (some-> hr js/Math.round))]])]]])])))
