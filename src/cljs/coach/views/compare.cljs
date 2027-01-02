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

(defn- session-name
  "6 × 1 km, 5 × 3 min, 8 × 400 m."
  [{:keys [n by size]}]
  (str n " × " (cond (= "sec" (some-> by name)) (if (zero? (mod (js/Math.round (/ size 5)) 12))
                                                  (str (js/Math.round (/ size 60)) " min")
                                                  (ui/hms (* 5 (js/Math.round (/ size 5)))))
                     (>= size 995)              (str (/ (js/Math.round (/ size 10)) 100) " km")
                     :else                      (let [step (if (< size 100) 5 10)] ; a pool's 25 m
                                                  (str (* step (js/Math.round (/ size step))) " m")))))

(defn- fast-speed "The speed over all the fast laps of a session, in m/s; nil without distances." [{:keys [m sec]}]
  (when m (/ m sec)))

(defn- gap-text "What lies between two speeds in m/s, in the family's words: 7 s /km, 1.2 km/h." [family v u]
  (let [unit (if (= "swim" family) 100 1000)]
    (if (= "bike" family)
      (str (ui/fixed (js/Math.abs (* 3.6 (- v u))) 1) " km/h")
      (str (parts/span (- (/ unit v) (/ unit u))) (if (= "swim" family) " /100 m" " /km")))))

(defn- against-text
  "How much faster `v` is than `usual`, both m/s, in the family's words; nil when they look the same."
  [family v usual]
  (when-not (= (parts/speed-text family v) (parts/speed-text family usual))
    (let [by (gap-text family v usual)]
      (if (> v usual) (t "{0} faster" by) (t "{0} slower" by)))))

(defn- sessions-card [[this before :as sessions] family]
  (let [[v u] (map fast-speed [this before])]
    (card (t "The same session before") "same-session"
          [:div [:b (session-name this)]
           (when (and v u)
             (str ": " (if-let [d (against-text family v u)]
                         (t "fast laps {0} than last time." d)
                         (t "fast laps as quick as last time."))))]
          [:div.table-wrap
           [:table.plain-rows
            [:thead [:tr [:th ""] [:th ""] [:th.r (if (= "bike" family) (t "Speed") (t "Pace"))] [:th.r "bpm"]]]
            [:tbody
             (for [[i {:keys [id date hr] :as s}] (map-indexed vector sessions)]
               [:tr {:replicant/key id}
                [:td (if (zero? i) [:b (t "This one")] [:a.plain {:href (str "#/activities/" id)} (ui/date-long date)])]
                [:td (session-name s)]
                [:td.r [:b (some->> (fast-speed s) (parts/speed-text family))]]
                [:td.r (some-> hr js/Math.round)]])]]]
          [:div.sub (t "Averages over the fast laps.")])))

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
      (when (seq (:sessions d)) (sessions-card (:sessions d) family))
      (when (:similar d) (similar-card (:similar d) family))
      (year-card (:year d) family)]
     (when-let [more (seq (drop 2 (:places d)))]
       [:div.sub (t "Also in it:") " "
        (interpose " · " (for [{:keys [id effort rank efforts] :as p} more]
                           [:a.link {:replicant/key id :href (parts/page-url "repeats" {:place id :a (:id a)})}
                            (str (parts/place-name p) ", " (ui/hms (:sec effort)) ", "
                                 (rank-text rank (count efforts)))]))])]))

;; ---------------------------------------------------------------------------
;; Splits, ways up and down, climbs and laps. The chosen row is kept in [:ui :splits] and shows in the charts and on the
;; map

(defn- rows-of [d tab] (get d (keyword tab)))

(defn- choice
  "The tab and row chosen on this activity's page."
  [d activity-id {:keys [id tab row]}]
  (let [mine? (= id activity-id)
        there (filter #(seq (rows-of d %)) ["parts" "splits" "laps" "climbs"])
        tab   (or (when mine? (some #{tab} there)) (when (:session d) (some #{"laps"} there)) (first there))]
    {:tab tab :row (when (and mine? row (< row (count (rows-of d tab)))) row)}))

(defn chosen
  "The chosen split, climb or lap as [start end] in seconds of the recording, nil without one."
  [d activity-id ui-splits]
  (let [{:keys [tab row]} (choice d activity-id ui-splits)]
    (when-let [{:keys [start sec span]} (when row (nth (rows-of d tab) row))]
      [start (+ start (or span sec))])))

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

(defn- evenness
  "How even the fast laps of an interval session were, nil without one."
  [{:keys [slowest fastest n] :as session} family]
  (when-let [v (when session (fast-speed session))]
    (str (t "{0} fast laps, {1} on average." n (parts/speed-text family v)) " "
         (t "{0} between the fastest and the slowest." (gap-text family fastest slowest)))))

(defn- lap-kind [kind fast]
  (cond fast (t "fast") (= "warmup" kind) (t "warm-up") (= "cooldown" kind) (t "cool-down") (= "rest" kind) (t "easy")))

(defn- parts-title [parts]
  (if (some #(= "climb" (:kind %)) parts) (tk "Climbs and runs") (tk "Runs and lifts")))

(defn- parts-sum "What the runs of a day on skis add up to." [parts]
  (let [runs (filter #(= "run" (:kind %)) parts)
        sum  (fn [k] (reduce + (map k runs)))
        down (ui/thousands (sum :down))
        km   (ui/fixed (/ (sum :m) 1000) 1)]
    (case (count runs)
      0 nil
      1 (t "1 run: {0} m down over {1} km." down km)
      (t "{0} runs: {1} m down over {2} km." (count runs) down km))))

(defn- parts-table
  "The ways up and down of a day on skis, the runs and the lifts each counted by themselves. `row-props` as in
  `splits-card`."
  [parts row-props]
  (let [metres  (fn [{:keys [kind up down]}] (if (= "run" kind) down up))
        most    (apply max 1 (map metres parts))
        numbers (map (fn [i {:keys [kind]}] (count (filter #(= kind (:kind %)) (take (inc i) parts)))) (range) parts)]
    [:table.plain-rows
     [:thead [:tr [:th ""] [:th.narrow-hide (t "Distance")] [:th.bar-col.narrow-hide ""] [:th.r (t "Up / down")]
              [:th.r "km/h"] [:th.r (t "Time")] [:th.r "bpm"]]]
     [:tbody
      (for [[i n {:keys [kind sec m hr] :as part}] (map vector (range) numbers parts)]
        [:tr.click (row-props i)
         [:td [:b (case kind "run" (t "Run {0}" n) "lift" (t "Lift {0}" n) (t "Climb {0}" n))]]
         [:td.narrow-hide (str (ui/km m) " km")]
         [:td.bar-col.narrow-hide [:div.cmp-bar {:class (if (= "run" kind) "ski" "way-up")
                                                 :style {:width (str (max 4 (* 100 (/ (metres part) most))) "%")}}]]
         [:td.r [:b (str (if (= "run" kind) "−" "+") (ui/thousands (metres part)) " m")]]
         [:td.r (when (pos? sec) (ui/kmh (/ m sec)))]
         [:td.r (ui/hms sec)]
         [:td.r (some-> hr js/Math.round)]])]]))

(defn splits-card
  "The kilometres (5 km on a ride), on skis the ways up and down, the climbs and the watch's laps of the activity `a`;
  tapping a line marks it."
  [d a ui-splits]
  (let [family  (name (:id (ui/family (:sport a))))
        id      (:id a)
        {:keys [tab row]} (choice d id ui-splits)
        climbs? (= "climbs" tab)
        laps?   (= "laps" tab)
        parts?  (= "parts" tab)
        rows    (vec (rows-of d tab))
        speed   (fn [{:keys [from to sec m]}] (if (pos? sec) (/ (if (or laps? parts?) (or m 0) (- to from)) sec) 0))
        speeds  (filter pos? (map speed rows))
        top     (apply max 0 speeds)
        low     (* 0.6 (apply min top speeds))
        pick    (fn [i] [[:set-ui :splits {:id id :tab tab :row (when (not= i row) i)}]])
        row-props (fn [i] {:replicant/key i :class (when (= i row) "on") :tabindex 0
                           :on {:click (pick i) :keydown [[:on-enter-key (first (pick i))]]}})
        tabs    (for [[k label] [["parts" (parts-title (:parts d))]
                                 ["splits" (if (= 1000 (:split_m d)) (tk "Every km") (tk "Every 5 km"))]
                                 ["laps" (tk "Laps")] ["climbs" (tk "Climbs")]]
                      :when (seq (rows-of d k))]
                  [k label])
        heads   [(cond climbs? (t "Climb") laps? (t "Lap") :else "km")
                 (when (or climbs? laps?) (t "Distance")) "" (if (= "bike" family) (t "Speed") (t "Pace"))
                 (if (or climbs? laps?) (t "Time") (t "Up / down")) (if climbs? "m/h" "bpm")]]
    (when (seq rows)
      [:div {:replicant/key "splits"}
       (ui/card {}
                [:div.lab.card-title (t (cond climbs? (tk "Climbs") laps? (tk "Laps") parts? (parts-title rows)
                                                  :else (tk "Splits")))
                 (ui/info (cond laps? "laps" parts? "ski-runs" :else "splits")) [:span.sp]
                 (when (next tabs) (ui/seg tab tabs [:choose-splits id] {:soft? true}))]
                (when-let [h (cond laps?         (evenness (:session d) family)
                                   parts?        (parts-sum rows)
                                   (not climbs?) (halves d family))]
                  [:div [:b h]])
                [:div.sub (t "Tap a line to see it in the charts and on the map.")]
                [:div.table-wrap.splits
                 (if parts?
                  (parts-table rows row-props)
                  [:table.plain-rows
                  [:thead [:tr (for [[i h] (map-indexed vector heads) :when h]
                                 [:th {:replicant/key i
                                       :class (remove nil? [(when (> i 2) "r") (when (= 2 i) "bar-col")
                                                            ;; no room on a phone: the bars of laps, or the climbing
                                                            (when (= (if laps? 2 4) i) "narrow-hide")])}
                                  h])]]
                  [:tbody
                   (for [[i {:keys [from to sec hr up down place m kind fast] :as r}] (map-indexed vector rows)]
                     [:tr.click (row-props i)
                      [:td [:b (cond laps? (str (inc i) (some->> (lap-kind kind fast) (str " · ")))
                                     (not climbs?) (split-label r (:split_m d) (= i (dec (count rows))))
                                     (parts/named? place) (parts/place-name place)
                                     :else         (t "at km {0}" (ui/fixed (/ from 1000) 1)))]]
                      (when climbs? [:td (str (ui/km (- to from)) " km")])
                      (when laps?
                        [:td (when m
                               (if (= "swim" family) (str (js/Math.round m) " m") (str (ui/km m) " km")))])
                      [:td.bar-col {:class (when laps? "narrow-hide")}
                       [:div.cmp-bar {:class (if (and laps? (:session d) (not fast)) "" family)
                                      :style {:width (str (max 4 (* 100 (/ (- (speed r) low) (max 1e-9 (- top low)))))
                                                          "%")}}]]
                      [:td.r [:b (when (pos? (speed r)) (first (str/split (parts/speed-text family (speed r)) #" ")))]]
                      [:td.r {:class (when-not laps? "narrow-hide")} (if (or climbs? laps?)
                                           (ui/hms sec)
                                           (when up (str "+" (js/Math.round up) " / −" (js/Math.round down) " m")))]
                      [:td.r (if climbs? (ui/thousands (/ up sec (/ 1 3600))) (some-> hr js/Math.round))]])]])])])))
