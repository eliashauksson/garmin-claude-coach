(ns coach.views.activity
  (:require [clojure.string :as str]
            [coach.charts :as c]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.views.compare :as compare]
            [coach.views.debrief :as debrief]
            [coach.views.feedback :as feedback]
            [coach.views.gear :as gear]
            [coach.views.own :as own]
            [coach.views.strength :as strength]
            [coach.views.structure :as st]
            [coach.workout :as w]))

(defn- rolling
  "Centered moving average over `w` samples (nils skipped), to calm GPS speed."
  [xs w]
  (let [v (vec xs) n (count v) h (quot w 2)]
    (mapv (fn [i]
            (let [win (keep v (range (max 0 (- i h)) (min n (+ i h 1))))]
              (when (and (v i) (seq win)) (/ (reduce + win) (count win)))))
          (range n))))

(defn- series-data [ts ys]
  (into [] (keep (fn [[x y]] (when (some? y) [x y]))) (map vector ts ys)))

(defn- percentile-bounds
  "[p2 p98] of the y values, padded 5%, so GPS spikes don't stretch the axis."
  [data]
  (let [ys (vec (sort (map second data))) n (count ys)]
    (when (> n 20)
      (let [lo (ys (js/Math.floor (* 0.02 n))) hi (ys (js/Math.floor (* 0.98 n))) pad (* 0.05 (- hi lo))]
        [(- lo pad) (+ hi pad)]))))

(defn- elapsed-fmt [s] (let [m (js/Math.round (/ s 60))] (str (quot m 60) ":" (.padStart (str (mod m 60)) 2 "0"))))

(defn- one-decimal
  "Axis label: at most one decimal (3.4, 5)."
  [v]
  (str (/ (js/Math.round (* v 10)) 10)))

(defn- stream-chart
  "One channel over time. `band`: a stretch [start end] in seconds to mark, the split chosen on the page."
  [{:keys [key title data y-fmt y-inverse unit color area? tip clip? band]}]
  (let [[lo hi] (when clip? (percentile-bounds data))]
  (ui/card {:flex "1 1 420px"}
   [:div.lab title]
   (c/echart
    {:key key :class "short" :group "activity"
     :option-fn
     (fn []
       (-> (merge (c/base {:x-type "value" :x-fmt elapsed-fmt :y-fmt (or y-fmt one-decimal) :y-inverse y-inverse
                       ;; clipped to the data's percentiles: rounded outward so the end labels stay short
                       :y-min (some-> lo (* 10) js/Math.floor (/ 10))
                       :y-max (some-> hi (* 10) js/Math.ceil (/ 10))
                       :tooltip-fmt (fn [params]
                                      (let [p (first params) [secs y] (js->clj (.-value p))]
                                        (c/tooltip-rows (t "at {0}" (elapsed-fmt secs))
                                                        [{:label unit :value (tip y)
                                                          :color (c/css-var color)}])))})
              {:series [(cond-> (c/line title color data)
                                   area? c/area-wash
                                   band  (assoc :markArea {:silent true
                                                           :itemStyle {:color (c/alpha "--text-3" 0.2)}
                                                           :data [[{:xAxis (first band)} {:xAxis (second band)}]]}))]})
              ;; the clipped ends fall between ticks: no label there
              (cond-> clip? (update-in [:yAxis :axisLabel] assoc :showMinLabel false :showMaxLabel false))))}))))

(defn- zones-chart [zones]
  (let [labels [(t "Below Z1") "Z1" "Z2" "Z3" "Z4" "Z5"]
        ramp   [["--text-3" 0.3] ["--blue" 0.25] ["--blue" 0.4] ["--blue" 0.55] ["--blue" 0.7] ["--blue" 0.85]]
        total  (reduce + zones)
        rows   (map vector labels zones ramp)]
    (c/echart
     {:key "zones" :class "short"
      :option-fn
      (fn []
        (-> (c/base {:x-type "value" :grid-left 64})
            (assoc :tooltip {:show false})
            (assoc :yAxis {:type "category" :data labels :inverse true
                           :axisLine {:show false} :axisTick {:show false}
                           :axisLabel {:color (c/css-var "--text-2") :fontFamily c/font}})
            (assoc-in [:xAxis :axisLabel :formatter] (fn [v] (str (js/Math.round (/ v 60)) "m")))
            (assoc :grid {:left 64 :right 90 :top 6 :bottom 24})
            (assoc :series [{:type "bar" :barMaxWidth 16
                             :data (for [[_ s color] rows]
                                     {:value s :itemStyle {:color (apply c/alpha color) :borderRadius [0 4 4 0]}})
                             :label {:show true :position "right" :color (c/css-var "--text-2") :fontFamily c/font
                                     :formatter (fn [p] (str (if (< (.-value p) 60) "<1m" (ui/hm (.-value p))) " · "
                                                             (js/Math.round (* 100 (/ (.-value p) (max 1 total))))
                                                             "%"))}}])))})))

;; ---------------------------------------------------------------------------
;; The planned session it fulfilled: planned vs actual per block

(def ^:private target-titles {"hr" (tk "Heart rate vs plan") "pace" (tk "Pace vs plan") "power" (tk "Power vs plan")})

(defn- target-data
  "[t value] pairs of the stream for a target type, smoothed like the
  stream charts (pace from 15 s speed, power over 5 s)."
  [s target]
  (case target
    "hr"    (series-data (:t s) (:hr s))
    "pace"  (series-data (:t s) (map #(when (and % (> % 1.0)) (/ 1000 %)) (rolling (:speed s) 15)))
    "power" (series-data (:t s) (rolling (:power s) 5))
    []))

(defn- goal-chart
  "The actual stream with a goal bar per block of this target type: the
  block's time across, its target range up and down."
  [target segments s]
  (let [color (st/target-colors target)
        segs  (filter #(and (= target (:target %)) (:low %)) segments)
        data  (target-data s target)
        [lo hi] (percentile-bounds data)
        lo    (apply min (remove nil? (cons lo (map :low segs))))
        hi    (apply max (remove nil? (cons hi (map :high segs))))
        pace? (= "pace" target)
        fmt   (if pace? w/pace-str #(str (js/Math.round %)))]
    (ui/card {:flex "1 1 420px"}
     [:div.lab (t (target-titles target)) (ui/info "planned-vs-actual")]
     (c/echart
      {:key (str "goal-" target) :class "short" :group "activity"
       :option-fn
       (fn []
         (-> (c/base {:x-type "value" :x-fmt elapsed-fmt :y-fmt fmt :y-inverse pace?
                      :y-min (js/Math.floor (- lo (* 0.05 (- hi lo)))) :y-max (js/Math.ceil (+ hi (* 0.05 (- hi lo))))
                      :tooltip-fmt (fn [params]
                                     (let [p (first params) [secs y] (js->clj (.-value p))
                                           seg (some #(when (and (<= (:start %) secs) (< secs (:end %))) %) segments)]
                                       (c/tooltip-rows (t "at {0}" (elapsed-fmt secs))
                                                       [{:label (case target "hr" "bpm" "pace" "/km" "power" "W")
                                                         :value (fmt y) :color (c/css-var color)}
                                                        (when seg
                                                          {:label (t "plan")
                                                           :value (or (st/target-str seg)
                                                                      (st/kind-label (:kind seg)))})])))})
             (update-in [:yAxis :axisLabel] assoc :showMinLabel false :showMaxLabel false)
             (assoc :series [(assoc (c/line (t (target-titles target)) color data)
                                    :markArea {:silent true
                                               :itemStyle {:color (c/alpha color 0.18)}
                                               :data (vec (for [g segs]
                                                            [{:xAxis (:start g) :yAxis (:low g)}
                                                             {:xAxis (:end g) :yAxis (:high g)}]))}
                                    :markLine {:silent true :symbol "none" :label {:show false}
                                               :lineStyle {:color (c/css-var "--text-3") :opacity 0.25 :type "solid"
                                                           :width 1}
                                               :data (vec (for [g (rest segments)] {:xAxis (:start g)}))})])))}))))

(defn- planned-section
  "The planned session (goal, profile) and, with a stream, each block's
  target against what was done; not for a swim (`w/swim?`)."
  [p s]
  (let [blocks   (:blocks p)
        segments (w/expand blocks)
        compare? (and (seq (:t s)) (not (w/swim? blocks)))
        compared (when compare? (w/compare-segments segments s))]
    (list
     [:div {:replicant/key "planned"}
      (ui/card {}
               [:div.lab (t "Planned session")]
               [:div [:a.plain {:href (str "#/workouts/" (:id p))} [:b (:title p)]]
                (when-not (str/blank? (:goal p)) [:div.sub (:goal p)])]
               (when (seq blocks) (st/profile blocks {:height "28px"})))]
     (when (and (seq blocks) compare?)
       (into [:div.row {:replicant/key "goal-charts"}]
             (for [target (w/targets blocks)
                   :when (seq (target-data s target))]
               (goal-chart target segments s))))
     (when (seq compared)
       [:div {:replicant/key "goal-table"}
        (ui/card {}
                 [:div.lab (t "Planned vs actual") (ui/info "planned-vs-actual")]
                 (ui/table [{:label (t "Step") :render (fn [g] [:span [:span.wk-dot {:class (:kind g)}]
                                                                (str (:label g)
                                                                     (when (> (:reps g) 1)
                                                                       (str " " (:rep g) "/" (:reps g)))
                                                                     ;; the step's kind, when the block has several
                                                                     (when (< 1
                                                                              (count (get-in blocks
                                                                                             [(:block g) :steps])))
                                                                       (str " · " (st/kind-label (:kind g)))))])}
                            {:label (t "Time") :value #(str (st/clock (:start %)) "–" (st/clock (:end %)))}
                            {:label (t "Target") :value #(or (st/target-str %) "—")}
                            {:label (t "Actual") :value #(or (st/value-str (:target %) (:actual %)) "—") :align :r}
                            {:label "" :render #(or (st/verdict-pill %) "")}]
                           compared))]))))

(def tints (cycle ["blue" "purple" "green" "amber" "red"]))

(defn- tile [label value unit sub & [info]]
  {:label label :value value :unit unit :sub sub :info info})

(def ^:private te-labels
  "Garmin's training effect labels; unknown ones are left out."
  {"RECOVERY" (tk "Recovery") "AEROBIC_BASE" (tk "Base") "TEMPO" (tk "Tempo")
   "LACTATE_THRESHOLD" (tk "Threshold") "VO2MAX" (tk "VO2 max") "ANAEROBIC_CAPACITY" (tk "Anaerobic capacity")
   "SPEED" (tk "Speed") "SPRINT" (tk "Sprint")})

(defn- effect-line
  "Aerobic and anaerobic training effect and what Garmin says the activity mainly trained."
  [a]
  (not-empty (str/join " · " (remove nil? [(some->> (ui/fixed (:aerobic_te a) 1) (t "aerobic TE {0}"))
                                           (some->> (ui/fixed (:anaerobic_te a) 1) (t "anaerobic TE {0}"))
                                           (some-> (te-labels (:te_label a)) t)]))))

(defn- dynamics-tile
  "One tile for the running dynamics the device measured: the first is the big number, the others sit below it."
  [a]
  (let [[[label v unit] & more]
        (filter second [[(t "Ground contact time") (some-> (:gct_ms a) js/Math.round) "ms"]
                        [(t "Vertical oscillation") (ui/fixed (:vert_osc_cm a) 1) "cm"]
                        [(t "Stride length") (some-> (:stride_cm a) (/ 100) (ui/fixed 2)) "m"]])]
    (tile label v unit
          (not-empty (str/join " · " (for [[l v u] more] (str l " " v " " u))))
          "running-dynamics")))

(def ^:private paces
  "The families shown with a pace, not km/h: the metres it is for, its unit, and the m/s up to which a sample stands
  still."
  {:run  {:per 1000 :unit "/km" :fmt ui/pace :still 1.0}
   :swim {:per 100 :unit "/100\u00a0m" :fmt ui/swim-pace :still 0.3}})

(defn- speed-tile
  "The average speed of an activity of `family`, as a pace where it has one (`paces`)."
  [family mps {:keys [ngp_mps]}]
  (if-let [{:keys [fmt unit]} (paces family)]
    (tile (t "Avg pace") (fmt mps) unit (some->> ngp_mps ui/pace (str "NGP ")) (when ngp_mps "ngp"))
    (tile (t "Avg speed") (some-> mps ui/kmh) "km/h" nil)))

(defn- tile-row
  "The activity's numbers. A tile without its main value (no heart rate strap, no power meter, a watch that
  doesn't measure it) is left out."
  [a family]
  (let [secs (or (:moving_s a) (:duration_s a))
        dist (when (some-> (:distance_m a) pos?) (:distance_m a))   ; none indoors: no distance, pace or speed
        mps  (when (and dist secs (pos? secs)) (/ dist secs))
        tiles (remove (comp nil? :value)
     [(if (= :swim family)
        (tile (t "Distance") (some-> dist js/Math.round) "m" nil)
        (tile (t "Distance") (some-> dist ui/km) "km" nil))
     (tile (t "Moving time") (ui/hms secs) nil (t "elapsed {0}" (ui/hms (:duration_s a))) "moving-time")
     (speed-tile family mps a)
     (tile (t "Elevation gain") (some-> (:elev_gain_m a) js/Math.round) "m" nil)
     (tile (t "Heart rate") (some-> (:avg_hr a) js/Math.round) "bpm"
           (not-empty (str/join " · " (remove nil? [(some->> (:max_hr a) js/Math.round (t "max {0}"))
                                                    (when (= "watch" (:hr_source a))
                                                      (t "from the watch's all-day heart rate"))]))))
     (tile (t "Training stress") (some-> (:tss a) js/Math.round) (:tss_method a)
              (str/join " · " (remove nil? [(some->> (ui/fixed (:intensity a) 2) (str "IF "))
                                            (some-> (:tss_per_hour a) js/Math.round (str " TSS/h"))]))
              "tss")
     (when (:np a) (tile (t "Normalized power") (js/Math.round (:np a)) "W"
                            (str/join " · " (remove nil? [(some->> (:vi a) (str "VI ")) (some->> (:kj a) (str "kJ "))]))
                            "np"))
     (tile (t "Efficiency factor") (ui/fixed (:ef a) 2) nil
              (some->> (:decoupling a) (t "decoupling {0}%")) "ef")
     (if (or (:garmin_load a) (not (:load_est a)))
       (tile (t "Garmin load") (some-> (:garmin_load a) js/Math.round) nil
             (effect-line a) "garmin-load")
       ;; a ride Garmin never saw: the app's own estimate (coach.epoc)
       (tile (t "Training load (estimate)") (js/Math.round (:load_est a)) nil
             (case (:load_method a)
               "hr+power" (t "from heart rate and power")
               "power"    (t "from power")
               "hr-watch" (t "from the watch's all-day heart rate")
               (t "from heart rate"))
             "load-estimate"))
     (tile (t "Heart rate recovery") (some-> (:recovery_hr a) js/Math.round) "bpm" (t "drop after stopping")
           "recovery-hr")
     (tile (t "Body Battery change") (some-> (:bb_impact a) ui/signed) nil nil "body-battery")
     (dynamics-tile a)])]
    (into [:div.row]
          (map (fn [tl tint] (ui/tile (assoc tl :tint tint :size "sm" :flex "1 1 140px"))) tiles tints))))

(defn- exercise-name
  "Garmin's exercise key, BARBELL_BENCH_PRESS, as words."
  [k]
  (str/capitalize (str/lower-case (str/replace k "_" " "))))

(defn- sets-card
  "A strength activity's exercises, as the watch recorded them."
  [exercises]
  [:div {:replicant/key "sets"}
   (ui/card {}
            [:div.lab (t "Sets") (ui/info "strength-sets")]
            (ui/table [{:label (t "Exercise") :class "name-wrap" :value #(exercise-name (:exercise %))}
                       {:label (t "Sets") :align :r :value :sets}
                       {:label (t "Reps") :align :r :value :reps}
                       {:label (t "Heaviest") :align :r :value #(some-> (:max_kg %) (str " kg"))}]
                      exercises
                      {:key-fn :exercise}))])

(defn- log-card
  "What the athlete wrote down for a strength activity (coach.strength-data), in place of what the watch recorded."
  [{:keys [session exercises]}]
  [:div {:replicant/key "sets"}
   (ui/card {}
            [:div.lab (if session (t "Session {0}" session) (t "Sets")) (ui/info "strength-sets") [:span.sp]
             [:a {:href "#/strength?view=progress"} (t "Progress")]]
            (ui/table [{:label (t "Exercise") :class "name-wrap" :value strength/exercise-name}
                       {:label (t "Sets") :value (fn [x] (strength/sets-text x (:sets x)))}]
                      exercises
                      {:key-fn strength/exercise-name}))])

(defn- summits-card
  "The peaks this activity's track passed (komoot-style peak bagging)."
  [summits]
  [:div {:replicant/key "summits"}
   (ui/card {}
            [:div.lab (t "Summits") (ui/info "peaks-bagged")]
            (into [:div.peak-list]
                  (for [{:keys [ele prominence dist_m visit_id] :as summit} summits]
                    [:div.peak-visit {:replicant/key visit_id}
                     [:span [:b (ui/peak-label summit)]
                      [:span.sub (str " " (some-> ele js/Math.round) " m"
                                      (when prominence (str " · " (t "{0} m prominence" (js/Math.round prominence)))))]]
                     [:span.sub (t "{0} m from the top" (js/Math.round dist_m))]
                     [:button.link {:on {:click [[:api "DELETE" (str "/api/peak-bags/" visit_id) nil]]}
                                    :title (t "This wasn't a summit visit")}
                      (t "Remove")]])))])

(defn view [{:keys [data errors] ui-state :ui} url]
  (let [a    (get data url)
        s    (:streams a)
        family (:id (ui/family (:sport a)))
        ts   (:t s)
        lat  (:lat s) lon (:lon s)
        ;; with the second of each, to cut the ways up out of the same line
        fixes (when (and (seq lat) (seq lon))
                (let [fixes (keep (fn [[sec la lo]] (when (and la lo) [sec [la lo]])) (map vector ts lat lon))
                      step  (max 1 (quot (count fixes) 3000))]
                  (vec (take-nth step fixes))))
        pts  (mapv second fixes)
        speed (some-> (:speed s) (rolling 15))
        cmp   (get data (compare/url (:id a)))
        parts   (:parts cmp)
        ways-up (vec (for [{:keys [kind start span]} parts
                           :when (not= "run" kind)
                           :let [in? (fn [[sec]] (<= start sec (+ start span)))
                                 way (into [] (comp (filter in?) (map second)) fixes)]
                           :when (next way)]
                       way))
        ;; the split or climb chosen in the table
        band  (when cmp (compare/chosen cmp (:id a) (:splits ui-state)))
        chart #(stream-chart (assoc % :band band))]
    [:div {:style {:display "contents"}}
     [:div [:button.link-back {:on {:click [[:back]]}} (t "← Back")]]
     (when-let [e (get errors url)] [:div.error (t "Could not load: {0}" e)])
     (when a
       (list
        [:div {:replicant/key "head"}
         [:h1 (:name a)]
         [:div.sub (str (ui/sport-label (:sport a)) " · " (ui/date-long (:date a))
                              (some->> (ui/time-of (:start_time_local a)) (str " · ")))]]
        [:div {:replicant/key "tiles"} (tile-row a family)]
        (debrief/activity-card a)
        (feedback/activity-card ui-state a (get data gear/url))
        (own/match-card a)
        (when-let [p (:planned a)] (when-not (:own p) (planned-section p s)))
        (when (seq pts)
          [:div {:replicant/key "map"}
           (ui/card {} (c/route-map {:key (str "map-" (:id a) "-" (count (:summits a))) :latlngs pts
                                     :family family
                                     :highlight (when band
                                                  (vec (keep (fn [[sec la lo]]
                                                               (when (and la lo
                                                                          (<= (first band) sec (second band))) [la lo]))
                                                             (map vector ts lat lon))))
                                     :ways-up ways-up
                                     :markers (:summits a)})
                    [:div.map-actions
                     (when (seq ways-up)
                       (ui/pills (ui/pill "--fam-ski" (t "Downhill runs"))
                                 (ui/pill "--way-up" (if (some #(= "lift" (:kind %)) parts) (t "Lifts") (t "Climbs")))))
                     [:a.btn-ink {:href (str "#/activities/" (:id a) "/flyover")} (t "Flyover")]])])
        (when cmp (compare/splits-card cmp a (:splits ui-state)))
        (if-let [l (:strength_log a)] (log-card l) (when (seq (:exercises a)) (sets-card (:exercises a))))
        (when (seq (:summits a)) (summits-card (:summits a)))
        (when (seq ts)
          [:div.row {:replicant/key "streams"}
           (when (some some? (:hr s))
             (chart {:key "hr" :title (t "Heart rate") :unit "bpm" :color "--red"
                            :data (series-data ts (:hr s)) :tip #(str (js/Math.round %))}))
           (when (some some? speed)
             (if-let [{:keys [per unit still]} (paces family)]
               (chart {:key "pace" :title (t "Pace (15 s smoothed)") :unit unit :color "--blue"
                              :y-inverse true :clip? true :y-fmt #(ui/hms %) :tip #(ui/hms %)
                              :data (series-data ts (map #(when (and % (> % still)) (/ per %)) speed))})
               (chart {:key "speed" :title (t "Speed (15 s smoothed)") :unit "km/h" :color "--blue"
                              :clip? true :tip #(ui/fixed % 1)
                              :data (series-data ts (map #(some-> % (* 3.6)) speed))})))
           (when (some some? (:alt s))
             (chart {:key "alt" :title (t "Elevation") :unit "m" :color "--green" :area? true
                            :tip #(str (js/Math.round %)) :data (series-data ts (:alt s))}))
           (when (some some? (:power s))
             (chart {:key "power" :title (t "Power") :unit "W" :color "--amber"
                            :tip #(str (js/Math.round %)) :data (series-data ts (:power s))}))])
        [:div.row {:replicant/key "zones"}
         (when (seq (:hr_zones_s a))
           (ui/card {:flex "1 1 420px"} [:div.lab (t "Time in heart-rate zones") (ui/info "zones-28d")]
                    (zones-chart (:hr_zones_s a))))
         (when (seq (:peaks a))
           (let [pk (:peaks a)]
             (ui/card {:flex "1 1 420px"}
              [:div.lab (t "Peak values") (ui/info "peaks")]
              (ui/table [{:label (t "Duration") :value #(ui/dur-label (parse-long (name %)))}
                         {:label (t "Heart rate") :value #(some-> (get-in pk [:hr %]) js/Math.round) :align :r}
                         {:label (if (paces family) (t "Pace") (t "Speed"))
                          :value #(when-let [v (get-in pk [:speed %])]
                                    (if-let [{:keys [fmt unit]} (paces family)]
                                      (some-> (fmt v) (str " " unit))
                                      (str (ui/kmh v) " km/h")))
                          :align :r}
                         {:label (t "Power") :value #(some-> (get-in pk [:power %]) js/Math.round) :align :r}]
                        [:5 :60 :300 :1200 :3600]))))]
        (when-let [th (:thresholds a)]
          [:div.sub {:replicant/key "th"}
           (str (if (= "estimate" (:lthr_source th))
                  (t "Scored with estimated LTHR {0} bpm" (some-> (:lthr th) js/Math.round))
                  (t "Scored with LTHR {0} bpm" (some-> (:lthr th) js/Math.round)))
                (some->> (:threshold_speed th) ui/pace (t ", threshold pace {0} /km"))
                (when-let [ftp (some-> (:ftp th) js/Math.round)]
                  (if (= "estimate" (:ftp_source th)) (t ", estimated FTP {0}" ftp) (t ", FTP {0}" ftp)))
                (t ", resting HR {0}." (:rest_hr th)))
           " " (ui/info "lthr")])
        ;; last: first what this activity was, then how it stands against the others
        (when cmp (compare/section cmp a))
        [:div {:replicant/key "delete"}
         [:button.btn-ghost.danger {:on {:click [[:delete-activity (:id a) (:name a)]]}} (t "Delete activity")]]))]))
