(ns coach.views.looking-back.parts
  "What the activity page (coach.views.compare) and More › Looking back share: names and values of records and
  places, the chart of all times, small tracks and bars."
  (:require [clojure.string :as str]
            [coach.charts :as c]
            [coach.i18n :refer [t tk]]
            [coach.track :as track]
            [coach.ui :as ui]))

(defn page-url
  "The address of a tab of Looking back, with what it should open."
  [tab & [params]]
  (str "#/looking-back?" (str/join "&" (for [[k v] (assoc params :tab tab) :when (some? v)]
                                         (str (name k) "=" (js/encodeURIComponent v))))))

(def ^:private record-names
  {"d1000" (tk "1 km") "d5000" (tk "5 km") "d10000" (tk "10 km") "d21097" (tk "Half marathon")
   "c400" (tk "400 m of climbing") "c500" (tk "500 m of climbing") "c1000" (tk "1,000 m of climbing")
   "p300" (tk "Power, 5 minutes") "p1200" (tk "Power, 20 minutes") "p3600" (tk "Power, 1 hour")
   "far" (tk "Longest distance") "long" (tk "Longest time") "up" (tk "Most climbing")})

(defn record-name "A record's name from its id (coach.efforts/kinds)." [id] (t (record-names id)))

(defn- metres-record? [id] (= "far" id))
(defn watts? [id] (str/starts-with? id "p"))
(defn timed? "Whether a record is a time." [id] (or (= "long" id) (boolean (re-find #"^[dc]" id))))
(defn lower-is-better? [id] (boolean (re-find #"^[dc]" id)))

(defn record-value
  "A record's value with its unit: 23:10, 21.4 km, 245 W, 1,240 m."
  [id v]
  (cond (timed? id)         (ui/hms v)
        (watts? id)         (str (ui/thousands v) " W")
        (metres-record? id) (str (ui/km v) " km")
        :else               (str (ui/thousands v) " m")))

(defn record-pace
  "The pace of a fastest distance, nil for other records."
  [id v]
  (when-let [metres ({"d1000" 1000 "d5000" 5000 "d10000" 10000 "d21097" 21097.5} id)]
    (str (ui/hms (/ v (/ metres 1000))) " /km")))

(defn better-by "By how much a record got better, signed the way it improved." [id by]
  (str (if (lower-is-better? id) "−" "+") (record-value id by)))

(defn span "Seconds in words: 45 s, 1:20 min, 1:02:10 h." [s]
  (let [s (js/Math.round (js/Math.abs s))]
    (cond (< s 60) (str s " s") (< s 3600) (str (ui/hms s) " min") :else (str (ui/hms s) " h"))))

(defn place-size "\"2.1 km · 87 m up · 4.1 %\", the grade for a climb only." [{:keys [kind distance_m up_m]}]
  (str/join " · " (remove nil? [(str (ui/km distance_m) " km")
                                (some->> up_m js/Math.round ui/thousands (t "{0} m up"))
                                (when (and up_m (= "climb" kind)) (str (ui/fixed (/ up_m distance_m 0.01) 1) " %"))])))

(defn- map-words
  "The name the map gives a place (coach.naming) in words."
  [{:keys [form from via to near]}]
  (case form
    "climb-from" (t "{0} from {1}" to from)
    "climb-to"   (t "Climb to {0}" to)
    "climb-near" (t "Climb near {0}" near)
    "loop"       (t "Loop {0} – {1}" from via)
    "back"       (t "{0} – {1} and back" from via)
    "way"        (str/join " – " (remove nil? [from via to]))
    "loop-from"  (t "Loop from {0}" from)
    "back-from"  (t "Out and back from {0}" from)
    "way-from"   (t "Route from {0}" from)
    nil))

(defn named? "Whether the athlete or the map has a name for a place."
  [{:keys [name map_name]}] (boolean (or name map_name)))

(defn place-name
  "What a place is called: the athlete's name for it, that of the map, or what it is. One that shares its name with
  another says how long it is."
  [{:keys [name kind distance_m map_name same_name]}]
  (cond name                 name
        (map-words map_name) (cond-> (map-words map_name)
                               same_name (str ", " (ui/fixed (/ distance_m 1000) 1) " km"))
        (= "climb" kind)     (t "Climb of {0} km" (ui/fixed (/ distance_m 1000) 1))
        :else                (t "Route of {0} km" (ui/fixed (/ distance_m 1000) 1))))

(defn speed-text
  "Metres per second as the family is used to: 5:10 /km, 28.4 km/h or 1:45 /100 m."
  [family mps]
  (case family
    "bike" (str (ui/kmh mps) " km/h")
    "swim" (str (ui/hms (/ 100 mps)) " /100 m")
    (str (ui/pace mps) " /km")))

(defn lift-days-switch
  "Whether ski days with lifts count in the distances and climbing of Looking back; nothing without such days (`on?` nil)."
  [on?]
  (when (some? on?)
    [:div {:replicant/key "lift-days"}
     [:button.credit-switch {:type "button" :role "switch" :aria-checked (str on?)
                             :on {:click [[:api "PUT" "/api/looking-back/settings" {:lift_days (not on?)}]]}}
      [:span.map-switch {:aria-hidden "true"}]
      [:span (t "Count ski days with lifts")]]
     [:div.sub (if on?
                 (t "Their distance and climbing, lift rides included, count on Looking back.")
                 (t "Their distance and climbing don't count on Looking back. Their time does."))]]))

(defn thumbnail
  "A track (an encoded line) as a small drawing in its sport's colour, an empty box without one."
  [encoded family & [{:keys [size] :or {size 44}}]]
  (let [pts (when encoded (track/decode encoded))]
    (if (< (count pts) 2)
      [:span.thumb {:style {:width (str size "px") :height (str size "px")}}
       (ui/sport-icon (ui/family-by-id family) 18)]
      (let [k   (js/Math.cos (* (/ js/Math.PI 180) (ffirst pts)))
            xs  (map #(* k (second %)) pts)
            ys  (map #(- (first %)) pts)
            x0  (apply min xs) y0 (apply min ys)
            w   (- (apply max xs) x0) h (- (apply max ys) y0)
            f   (/ 100 (max w h 1e-9))
            mid #(/ (- 100 (* f %)) 2)
            xy  (map (fn [x y] [(+ (mid w) (* f (- x x0))) (+ (mid h) (* f (- y y0)))]) xs ys)]
        [:svg.thumb {:width size :height size :viewBox "-8 -8 116 116" :aria-hidden "true"}
         [:path {:class family :vector-effect "non-scaling-stroke"
                 :d (str "M" (str/join "L" (for [[x y] xy] (str (.toFixed x 1) " " (.toFixed y 1)))))}]
         [:circle {:cx (ffirst xy) :cy (second (first xy)) :r 6}]]))))

(defn bars
  "Labelled bars to compare a few numbers: [{:label :value :text :color}], the longest is full."
  [rows]
  (let [top (apply max 1e-9 (map :value rows))]
    (into [:div.cmp-bars]
          (mapcat (fn [{:keys [label value text color]}]
                    [[:span.sub label]
                     [:div [:div.cmp-bar {:style {:width (str (* 100 (/ (or value 0) top)) "%")
                                                  :background (str "var(" (or color "--blue") ")")}}]]
                     [:b.r text]])
                  rows))))

;; ---------------------------------------------------------------------------
;; Charts

(def ^:private time-steps [1 2 5 10 15 30 60 120 300 600 900 1800 3600 7200 14400])

(defn time-step "A round number of seconds that cuts `width` into at most `n` parts." [width n]
  (or (first (filter #(<= (/ width %) n) time-steps)) (/ width n)))

(defn time-axis
  "Limits and step of an axis of seconds around `values`, so that its labels are whole minutes or tens of seconds."
  [values]
  (let [lo   (apply min values) hi (apply max values)
        pad  (max 5 (* 0.12 (- hi lo)))
        lo   (max 0 (- lo pad)) hi (+ hi pad)
        step (time-step (- hi lo) 4)]
    {:min (* step (js/Math.floor (/ lo step))) :max (* step (js/Math.ceil (/ hi step))) :interval step}))

(defn times-chart
  "Every time on a place as a dot by its date, faster higher. `efforts`: [{:date :activity_id :hr} …] with the
  seconds under `k`; `marks` {activity-id color-var} for the ones in colour; `on-pick` gets the effort of a tapped dot."
  [{:keys [key class efforts k marks on-pick]}]
  (c/echart
   {:key key :class class
    :on-click (fn [^js p] (some-> (.-data p) .-i efforts on-pick))
    :option-fn
    (fn []
      (let [axis (time-axis (map k efforts))]
        (-> (c/base {:grid-left 56 :y-fmt ui/hms :y-inverse true
                     :tooltip-fmt (fn [^js p]
                                    (let [e (nth efforts (.. p -data -i))]
                                      (c/tooltip-rows (ui/date-long (:date e))
                                                      [{:label "" :value (ui/hms (k e))}
                                                       {:label "bpm" :value (some-> (:hr e) js/Math.round)}])))})
            (update :tooltip assoc :trigger "item")
            (update :yAxis merge axis)
            (assoc :series
                   [{:type "scatter" :cursor "pointer"
                     :data (map-indexed (fn [i {:keys [date activity_id] :as e}]
                                          (let [mark (get marks activity_id)]
                                            {:i i :value [date (k e)] :symbolSize (if mark 14 8)
                                             :itemStyle {:color (c/css-var (or mark "--text-3"))
                                                         :borderColor (c/css-var "--surface") :borderWidth 1.5}}))
                                        ;; the coloured ones on top
                                        efforts)}]))))}))
