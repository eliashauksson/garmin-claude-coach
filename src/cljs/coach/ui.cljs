(ns coach.ui
  "Formatting helpers and small shared components."
  (:require [clojure.string :as str]
            [coach.i18n :as i18n :refer [t tk]]
            [coach.own :as own]
            [coach.sport :as sport]))

;; The loopback token the server hands this page (coach.app fetches it). Sent
;; on the download link and the requests that need it; nil until it arrives.
(defonce token (atom nil))

(defn token-qs
  "\"?token=…\" for a link the browser can't add a header to, else \"\"."
  []
  (if-let [tok @token] (str "?token=" (js/encodeURIComponent tok)) ""))

;; ---------------------------------------------------------------------------
;; Formatting

(defn num? [x] (and (number? x) (not (js/isNaN x))))

(defn fixed [x digits] (when (num? x) (.toFixed x digits)))

(defn thousands [x]
  (when (num? x) (.toLocaleString (js/Math.round x) (if (= "en" @i18n/lang) "en-US" (i18n/locale)))))

(defn hms
  "Seconds -> h:mm:ss (or m:ss under an hour)."
  [s]
  (when (num? s)
    (let [s (js/Math.round s) h (quot s 3600) m (quot (mod s 3600) 60) sec (mod s 60)
          pad #(if (< % 10) (str "0" %) (str %))]
      (if (pos? h) (str h ":" (pad m) ":" (pad sec)) (str m ":" (pad sec))))))

(defn- pad2 [n] (if (< n 10) (str "0" n) (str n)))

(defn hm
  "Seconds -> 6h 32m (11h 07m)."
  [s]
  (when (num? s)
    (let [m (js/Math.round (/ s 60)) h (quot m 60)]
      (if (pos? h) (str h "h " (pad2 (mod m 60)) "m") (str m "m")))))

(defn h-mm
  "Seconds -> 2:05 (hours:minutes, for tables)."
  [s]
  (when (num? s)
    (let [m (js/Math.round (/ s 60))]
      (str (quot m 60) ":" (pad2 (mod m 60))))))

(defn dur-label
  "Seconds -> \"5 s\", \"1 min\", \"1 h\"."
  [s]
  (cond (< s 60)       (str s " s")
        (< s 3600)     (str (js/Math.round (/ s 60)) " min")
        :else          (str (js/Math.round (/ s 3600)) " h")))

(defn has?
  "Whether a page shows `k` (coach.analysis/available, sent as :has in `data`): the athlete's devices have
  measured it lately, or there is no health data yet at all."
  [data k]
  (let [h (:has data)]
    (or (nil? h) (boolean (some #{(name k)} h)))))

(defn measured?
  "has? for parts that only appear once there is data: false while there is no health data at all."
  [data k]
  (boolean (some #{(name k)} (:has data))))

(defn signed
  "+1.2 / -3 / 0: the sign always shown."
  [x]
  (when (num? x) (str (if (pos? x) "+" "") x)))

(defn rich
  "A translated sentence with its {0}, {1}... filled in bold."
  [template & args]
  (let [args  (vec args)
        parts (.split (str template) (js/RegExp. "\\{(\\d+)\\}"))]
    (into [:span]
          (map-indexed (fn [i part]
                         (if (odd? i) [:b (str (get args (js/parseInt part) "—"))] part))
                       parts))))

(defn enum
  "A Garmin enum as a translated sentence: LISTEN_TO_YOUR_BODY -> \"Listen to
  your body\" (a trailing variant number, as in PRODUCTIVE_2, is dropped)."
  [s]
  (when (and (string? s) (not (str/blank? s)))
    (t (-> s (str/replace #"_\d+$" "") (str/replace "_" " ") str/lower-case str/capitalize))))

(defn km [m] (when (num? m) (fixed (/ m 1000) (if (< m 10000) 2 1))))

(defn pace
  "m/s -> m:ss per km."
  [mps]
  (when (and (num? mps) (> mps 0.3))
    (hms (/ 1000 mps))))

(defn kmh [mps] (when (num? mps) (fixed (* mps 3.6) 1)))

(defn swim-pace
  "m/s -> m:ss per 100 m."
  [mps]
  (when (and (num? mps) (> mps 0.1))
    (hms (/ 100 mps))))

(defn metres [x] (when (num? x) (str (js/Math.round x) " m")))

(defn distance
  "An activity's distance: \"2500 m\" for a swim, else \"12.3 km\"; nil without one."
  [sport m]
  (when (and m (pos? m))
    (if (= "swim" (sport/family sport)) (metres m) (str (km m) " km"))))

(def month-names [(tk "Jan") (tk "Feb") (tk "Mar") (tk "Apr") (tk "May") (tk "Jun") (tk "Jul") (tk "Aug") (tk "Sep")
                  (tk "Oct") (tk "Nov") (tk "Dec")])
(def weekday-names [(tk "Sun") (tk "Mon") (tk "Tue") (tk "Wed") (tk "Thu") (tk "Fri") (tk "Sat")])
(def long-month-names [(tk "January") (tk "February") (tk "March") (tk "April") (tk "May") (tk "June") (tk "July")
                       (tk "August")
                       (tk "September") (tk "October") (tk "November") (tk "December")])
(def long-weekday-names [(tk "Sunday") (tk "Monday") (tk "Tuesday") (tk "Wednesday") (tk "Thursday") (tk "Friday")
                         (tk "Saturday")])

(defn months "Short month name, 0-11, in the current language." [i] (t (month-names i)))
(defn weekdays "Short weekday name, 0 = Sunday, in the current language." [i] (t (weekday-names i)))
(defn long-months [i] (t (long-month-names i)))
(defn long-weekdays [i] (t (long-weekday-names i)))

(defn day-month
  "\"1 Nov\" / \"1. Nov\" / \"1 nov.\" for a Date (the pattern is translated)."
  [^js d]
  (t "{0} {1}" (.getDate d) (months (.getMonth d))))

(defn parse-date [iso] (js/Date. (str (subs iso 0 10) "T12:00:00")))

(defn iso-date?
  "A string that starts with a YYYY-MM-DD date (Claude's summaries can leave a date empty)."
  [iso]
  (boolean (and (string? iso) (re-find #"^\d{4}-\d{2}-\d{2}" iso))))

(defn date-long [iso]
  (when (iso-date? iso)
    (let [d (parse-date iso)]
      (t "{0} {1} {2}" (weekdays (.getDay d)) (day-month d) (.getFullYear d)))))

(defn date-short [iso]
  (when (iso-date? iso)
    (let [d (parse-date iso)]
      (str (day-month d) " " (.getFullYear d)))))

(defn with-dates
  "`text` with its ISO dates written as on the rest of the page: signals and warnings keep the form Claude gets."
  [text]
  (some-> text (str/replace #"\b\d{4}-\d{2}-\d{2}\b" date-short)))

(defn time-of [iso] (when (and (string? iso) (> (count iso) 15)) (subs iso 11 16)))

(defn iso-today [] (let [d (js/Date.)]
                     (.slice (.toISOString (js/Date. (- (.getTime d) (* 60000 (.getTimezoneOffset d))))) 0 10)))

(defn add-days [iso n]
  (let [d (parse-date iso)] (.setDate d (+ (.getDate d) n)) (.slice (.toISOString d) 0 10)))

(defn days-ago [n] (add-days (iso-today) (- n)))

(defn monday
  "The Monday on or before `iso`."
  [iso]
  (add-days iso (- (mod (+ (.getDay (parse-date iso)) 6) 7))))

(defn active-secs
  "An activity's moving time in seconds (its duration when unknown); for a mountain athlete, a swimmer and a triathlete
  the time that counts in the plan (:training_s from the server, coach.analysis/training-secs)."
  [a]
  (or (:training_s a) (:moving_s a) (:duration_s a)))

(defn esc
  "Escape text for the (HTML) chart tooltips."
  [s]
  (-> (str s)
      (str/replace "&" "&amp;") (str/replace "<" "&lt;") (str/replace ">" "&gt;")
      (str/replace "\"" "&quot;")))

(defn sport-label [s]
  (when s (t (str/capitalize (str/replace s "_" " ")))))

;; Sport families: a fixed colour per family, assigned by entity, never by rank.
(def families
  [{:id :run :icon :sport-run :label (tk "Run") :plural (tk "runs") :color "--fam-run"}
   {:id :bike :icon :sport-bike :label (tk "Bike") :plural (tk "rides") :color "--fam-bike"}
   {:id :swim :icon :sport-swim :label (tk "Swim") :plural (tk "swims") :color "--fam-swim"}
   {:id :hike :icon :sport-hike :label (tk "Hike/walk") :plural (tk "hikes") :color "--fam-hike"}
   {:id :ski :icon :sport-ski :label (tk "Ski/snow") :plural (tk "ski days") :color "--fam-ski"}
   {:id :strength :icon :sport-strength :label (tk "Strength") :plural (tk "strength sessions")
    :color "--fam-strength"}
   {:id :other :icon :sport-sport :label (tk "Other") :plural (tk "other") :color "--fam-other"}])

(defn family-by-id
  "The family the server calls `id` (\"run\" or :run)."
  [id]
  (some #(when (= (:id %) (keyword id)) %) families))

(defn family
  "The family of a Garmin activity type key (coach.sport/family)."
  [sport]
  (family-by-id (sport/family sport)))

;; Session library names (training-principles.md: Running, Cycling, Mountain sports, Swimming and Triathlon / Duathlon ›
;; Sessions; athlete.md: Overrides & specifics); the IDs are those of coach.plan-rules/sessions (main_sport_test)
(def session-names-en
  {"REC" (tk "Recovery run") "EASY" (tk "Easy run") "EASY_ST" (tk "Easy + strides")
   "HILL_SPRINT" (tk "Easy + hill sprints")
   "DOWNHILL" (tk "Downhill conditioning") "LONG" (tk "Long run") "B2B" (tk "Back-to-back")
   "LONG_RP" (tk "Long run, race pace")
   "RACE_PACE" (tk "Race pace") "TEMPO" (tk "Tempo") "THR" (tk "Threshold") "VO2" (tk "VO2max")
   "HILL_REP" (tk "Hill repeats")
   "RACE_SIM" (tk "Race simulation") "AET_TEST" (tk "AeT drift test") "LT_TEST" (tk "LT test")
   "BRICK" (tk "Easy brick run") "BRICK_RP" (tk "Brick run at race effort")
   "HIKE" (tk "Hike") "RIDE" (tk "Ride")
   "RIDE_REC" (tk "Recovery ride") "RIDE_LONG" (tk "Long ride") "RIDE_LONG_RP" (tk "Long ride, race pace")
   "RIDE_TEMPO" (tk "Tempo ride") "RIDE_THR" (tk "Threshold ride") "RIDE_VO2" (tk "VO2max ride")
   "RIDE_AET_TEST" (tk "AeT drift test, ride") "RIDE_FTP_TEST" (tk "FTP test")
   "MTN_REC" (tk "Recovery walk") "MTN_EASY" (tk "Easy hike or skin") "MTN_LONG" (tk "Long mountain day")
   "MTN_B2B" (tk "Second mountain day") "MTN_PACK" (tk "Loaded hike") "MTN_DOWN" (tk "Downhill conditioning")
   "MTN_ME" (tk "Weighted uphill") "MTN_THR" (tk "Uphill threshold") "MTN_VO2" (tk "Uphill VO2max")
   "MTN_AET_TEST" (tk "Uphill AeT drift test") "MTN_LT_TEST" (tk "Uphill LT test")
   "SWIM_REC" (tk "Technique or recovery swim") "SWIM_EASY" (tk "Aerobic swim") "SWIM_LONG" (tk "Long swim")
   "SWIM_THR" (tk "Threshold swim") "SWIM_VO2" (tk "VO2max swim") "SWIM_CSS_TEST" (tk "CSS test")
   "GYM_LOWER" (tk "Gym: lower body") "GYM_UPPER" (tk "Gym: upper body") "GYM_MAINT" (tk "Gym: maintenance")
   "REST" (tk "Rest")})

(defn session-names
  "A session ID's name in the current language (or `default`)."
  ([id] (session-names id nil))
  ([id default]
   (cond (session-names-en id) (t (session-names-en id))
         (own/family id)       (t (:label (family-by-id (own/family id))))
         :else                 default)))

(defn workout-name
  "What a planned workout is called on a card: the name of its session, an own one's title if it has one."
  [{:keys [own session_id title]}]
  (or (when own (not-empty title)) (session-names session_id session_id)))

(defn extra-tag "The mark of what came on top of the coach's plan." []
  [:span.extra-tag {:title (t "The coach didn't plan this training. It counts towards your weekly training load.")} (t "+ Extra")])

;; ---------------------------------------------------------------------------
;; Icons (inline SVG, 24x24 stroke icons from the mockup)

(def icon-paths
  {:nav-home       [[:path {:d "M3 11l9-8 9 8"}] [:path {:d "M5 10v10h14V10"}] [:path {:d "M10 20v-6h4v6"}]]
   :nav-calendar   [[:rect {:x 3 :y 5 :width 18 :height 16 :rx 2}] [:path {:d "M3 10h18M8 3v4M16 3v4"}]]
   :nav-trends     [[:path {:d "M3 17l6-6 4 4 8-8"}] [:path {:d "M15 7h6v6"}]]
   :nav-more       [[:circle {:cx 5 :cy 12 :r 1.5}] [:circle {:cx 12 :cy 12 :r 1.5}] [:circle {:cx 19 :cy 12 :r 1.5}]]
   :nav-map        [[:path {:d "M9 4 3 6v14l6-2 6 2 6-2V4l-6 2-6-2zM9 4v14M15 6v14"}]]
   :nav-plan       [[:rect {:x 5 :y 4 :width 14 :height 17 :rx 2}] [:path {:d "M9 3h6v3H9zM9 11h6M9 15h6"}]]
   :stretch        [[:circle {:cx 5 :cy 9 :r 2}] [:path {:d "M8 11l5 2 1 6M13 13l7-2M14 19H4"}]]
   :play           [[:path {:d "M7 4.5v15l12-7.5z"}]]
   :nav-metrics    [[:path {:d "M5 21V11M12 21V4M19 21v-7"}]]
   :nav-settings   [[:circle {:cx 12 :cy 12 :r 3}]
                    [:path {:d "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"}]]
   :sport-run      [[:circle {:cx 15 :cy 4.5 :r 2}]
                    [:path {:d "M13 9l-3 3 3 3-2 6M10 12l-4 2M13 9l4 3 3-1M13 15l4 2 1 4"}]]
   :sport-bike     [[:circle {:cx 5.5 :cy 17.5 :r 3.5}] [:circle {:cx 18.5 :cy 17.5 :r 3.5}]
                    [:path {:d "M15 6a1 1 0 1 0 0-2 1 1 0 0 0 0 2zm-3 11.5V14l-3-3 4-3 2 3h2"}]]
   :sport-swim     [[:circle {:cx 17 :cy 6 :r 2}] [:path {:d "M4 12l5-3 4 2 2-3"}]
                    [:path {:d "M2 16c1.5 1 3 1 4.5 0s3-1 4.5 0 3 1 4.5 0 3-1 4.5 0"}]
                    [:path {:d "M2 20c1.5 1 3 1 4.5 0s3-1 4.5 0 3 1 4.5 0 3-1 4.5 0"}]]
   :sport-hike     [[:path {:d "M3 20l6-11 4 6 2-3 6 8z"}]]
   :sport-ski      [[:path {:d "M12 2v20M4.9 7l14.2 10M4.9 17L19.1 7"}]]
   :sport-strength [[:path {:d "M6.5 6.5v11M17.5 6.5v11M3.5 9v6M20.5 9v6M6.5 12h11"}]]
   :sport-sport    [[:path {:d "M3 12h4l3-8 4 16 3-8h4"}]]
   :bolt       [[:path {:d "M13 2 3 14h9l-1 8 10-12h-9l1-8z"}]]
   :battery    [[:rect {:x 2 :y 7 :width 18 :height 10 :rx 2}] [:path {:d "M22 11v2"}]]
   :moon       [[:path {:d "M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"}]]
   :sun        [[:circle {:cx 12 :cy 12 :r 4}]
                [:path
                 {:d "M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"}]]
   :heart      [[:path {:d "M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1-1.1a5.5 5.5 0 0 0-7.8 7.8L12 21l8.8-8.6a5.5 5.5 0 0 0 0-7.8z"}]]
   :pulse      [[:path {:d "M3 12h4l3-8 4 16 3-8h4"}]]
   :footprints [[:path {:d "M4 16v-2.4C4 11.5 3 10.5 3 8c0-2.7 1.5-6 4.5-6C9.4 2 10 3.8 10 5.5c0 3.1-2 5.7-2 8.7V16a2 2 0 1 1-4 0z"}]
                [:path {:d "M20 20v-2.4c0-2.1 1-3.1 1-5.6 0-2.7-1.5-6-4.5-6-1.9 0-2.5 1.8-2.5 3.5 0 3.1 2 5.7 2 8.7V20a2 2 0 1 0 4 0z"}]]
   :chat       [[:path {:d "M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"}]]
   :history    [[:path {:d "M3 12a9 9 0 1 0 3-6.7L3 8"}] [:path {:d "M3 3v5h5M12 7v5l3 2"}]]
   :wrench     [[:path {:d "M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.8-3.8a6 6 0 0 1-7.9 7.9l-6.9 6.9a2.1 2.1 0 0 1-3-3l6.9-6.9a6 6 0 0 1 7.9-7.9l-3.8 3.8z"}]]
   :fork       [[:path {:d "M7 3v18M4 3v5a3 3 0 0 0 6 0V3M17 21v-7M17 14c-2 0-3-2-3-5s1-6 3-6v11z"}]]
   :mountain   [[:path {:d "m8 3 4 8 5-5 5 15H2L8 3z"}]]
   ;; the route builder
   :gravel-bike [[:circle {:cx 5.5 :cy 15.5 :r 3.5}] [:circle {:cx 18.5 :cy 15.5 :r 3.5}]
                 [:path {:d "M12 15.5V12L9 9l4-3 2 3h2M3 22h.01M8 21.5h.01M12.5 22h.01M17 21.5h.01M21 22h.01"}]]
   :undo       [[:path {:d "M9 14 4 9l5-5"}] [:path {:d "M4 9h10a6 6 0 0 1 0 12h-3"}]]
   :redo       [[:path {:d "m15 14 5-5-5-5"}] [:path {:d "M20 9H10a6 6 0 0 0 0 12h3"}]]
   :turn       [[:path {:d "M7 4 3 8l4 4M3 8h14M17 12l4 4-4 4M21 16H7"}]]
   :straight   [[:path {:d "M8 16l1.5-1.5M11.5 12.5l1.5-1.5M15 9l1-1"}] [:circle {:cx 5.5 :cy 18.5 :r 2.2}]
                [:circle {:cx 18.5 :cy 5.5 :r 2.2}]]
   :section    [[:path {:d "M2.5 12h4M17.5 12h4M11 12h2"}] [:circle {:cx 8.7 :cy 12 :r 2.2}]
                [:circle {:cx 15.3 :cy 12 :r 2.2}]]
   :loop       [[:path {:d "M20 12a8 8 0 1 1-2.5-5.8M20 3v5h-5"}]]
   :bin        [[:path {:d "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"}]]
   :send       [[:path {:d "M12 15V3M7.5 7.5L12 3l4.5 4.5M5 13v7h14v-7"}]]
   :pencil     [[:path {:d "M4 20h4L19 9l-4-4L4 16zM13 7l4 4"}]]
   :fit        [[:path {:d "M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"}]]
   :chevron-up   [[:path {:d "m6 15 6-6 6 6"}]]
   :chevron-down [[:path {:d "m6 9 6 6 6-6"}]]
   :plus       [[:path {:d "M12 5v14M5 12h14"}]]
   :minus      [[:path {:d "M5 12h14"}]]
   :layers     [[:path {:d "m12 3 9 5-9 5-9-5z"}] [:path {:d "m3 12.5 9 5 9-5"}] [:path {:d "m3 17 9 5 9-5"}]]
   :rough      [[:path {:d "M4 20c1-6 7-4 8-8s5-3 8-8" :class "rough"}]]})

(defn icon-chip
  "28px chip. Filled (accent background, white icon) on tinted cards; on white
  cards use :soft? true (tint background, accent icon)."
  [icon accent tint & [{:keys [soft?]}]]
  [:span.ic {:style {:background (str "var(" (if soft? tint accent) ")")}}
   (into [:svg {:aria-hidden "true" :width 16 :height 16 :viewBox "0 0 24 24" :fill "none"
                :stroke (if soft? (str "var(" accent ")") "#fff") :stroke-width 2.4
                :stroke-linecap "round" :stroke-linejoin "round"}]
         (icon-paths icon))])

;; ---------------------------------------------------------------------------
;; Components

(defn pill
  ([text] (pill nil text))
  ([dot-color text]
   [:span.pill (when dot-color
                 [:span.dot
                  {:style {:background (if (.startsWith dot-color "--") (str "var(" dot-color ")") dot-color)}}])
    text]))

(defn pills [& items] (into [:div.pills] (remove nil? items)))

(defn peak-label
  "A peak's name; one nobody named is \"Near X\" (the nearest name, `near_name`), else \"Unnamed peak\"."
  [{:keys [name near_name]}]
  (cond (not (str/blank? name)) name
        (not (str/blank? near_name)) (t "Near {0}" near_name)
        :else (t "Unnamed peak")))

(defn info
  "A small \"?\" link to the Metrics page's entry `id` (coach.wiki.metrics-daily and -training)."
  [id]
  (when id
    [:a.info {:href (str "#/metrics?m=" id) :title (t "What does this mean?")
              :aria-label (t "What does this mean?")}
     "?"]))

(defn label-row
  "Icon chip, label (with an optional Metrics link), spacer, then optional
  right-hand controls."
  [{:keys [icon accent tint soft? label right] :as opts}]
  [:div.lab
   (when icon (icon-chip icon accent tint {:soft? soft?}))
   label
   (info (:info opts))
   [:span.sp]
   right])

(defn chat-thread
  "A chat's messages ({:role \"user\"|\"assistant\" :text}), a note while Claude is answering and the
  error, if any. The athlete chat and Ask the coach share it (CSS: .athlete-chat). With `on-suggest`, an
  action that takes the text, the chat's :suggestions are buttons under the last message."
  [{:keys [messages busy? error suggestions]} & [on-suggest]]
  (list
   (for [[i {:keys [role text]}] (map-indexed vector messages)]
     [:div.msg {:replicant/key i :class role} text])
   (when busy? [:div.msg.assistant.typing {:replicant/key "typing"} [:span.spinner] (t "Claude is thinking…")])
   (when (and on-suggest (seq suggestions) (not busy?))
     [:div.pills {:replicant/key "suggestions"}
      (for [s suggestions]
        [:button.pill {:replicant/key s :on {:click [(conj on-suggest s)]}} s])])
   (when error [:div.error {:replicant/key "error"} error])))

(defn chat-input
  "The message field and its Send button. `chat` is the chat's state ({:input :busy?}); `ui-path` where
  it lives under the ui state (e.g. [:athlete :chat]); `send` and `on-key` are the actions that send it
  (a click, an Enter keydown)."
  [{:keys [input busy?]} {:keys [ui-path placeholder send on-key]}]
  (list
   [:input.note {:replicant/key "input" :type "text" :placeholder placeholder
                 :value (or input "") :disabled busy?
                 :on {:input [(into [:set-in-ui] (concat ui-path [:input :event/target-value]))]
                      :keydown [on-key]}}]
   [:button.btn-ink {:replicant/key "send" :disabled (or busy? (str/blank? input)) :on {:click [send]}}
    (t "Send")]))

(defn jump-pills
  "Buttons that scroll to a part of the page. `parts`: [element-id label], the label still in English."
  [parts]
  (for [[id label] parts]
    [:button.pill {:replicant/key id :on {:click [[:scroll-to id]]}} (t label)]))

(defn scroll-on-mount
  "A :replicant/on-mount hook that scrolls to its element, `block` as in scrollIntoView. It waits for the fonts: on a
  fresh load they still move the text."
  [block]
  (fn [{:replicant/keys [node]}]
    (js/setTimeout (fn [] (.then (.. js/document -fonts -ready) #(.scrollIntoView node #js {:block block}))) 0)))

(defn back-link
  "The way back from a page: \"← More\" for one opened from the More tab (hidden while the page is in the menu), or `label` to `href`."
  ([] (update (back-link "#/more" (t "← More")) 1 assoc :class "to-more"))
  ([href label] [:a.back {:href href} label]))

(defn card
  "A bento card. :tint is a token suffix (\"green\", \"blue\"…) or nil for white."
  [{:keys [tint flex class]} & children]
  (into [:section.card {:class (remove nil? [(when tint (str "tint-" tint)) class])
                        :style (when flex {:flex flex})}]
        children))

(defn tile
  "KPI card: label, big number (with optional unit) and a sub line."
  [{:keys [label value unit sub tint flex size] :as opts}]
  (card {:tint tint :flex (or flex "1 1 150px")}
        [:div.lab label (info (:info opts))]
        [:div.big {:class size} (or value "—") (when (and value unit) [:small unit])]
        (when sub [:div.sub sub])))

(defn seg
  "Segmented control. `options` is [[value label] ...]; `action` gets the value appended."
  [current options action & [{:keys [soft? big?]}]]
  [:div.seg {:class (remove nil? [(when soft? "soft") (when big? "big")])}
   (for [[v label] options]
     [:button {:replicant/key v
               :class (when (= v current) "on")
               :on {:click [(conj action v)]}}
      (t label)])])

(def not-connected (tk "Not connected. Connect it in Settings."))

(defn- local-day
  "The day here, as yyyy-mm-dd, of a time the server wrote down (UTC)."
  [instant]
  (let [d (js/Date. instant) two #(.padStart (str %) 2 "0")]
    (str (.getFullYear d) "-" (two (inc (.getMonth d))) "-" (two (.getDate d)))))

(defn send-row
  "One device in a send panel: what was sent, or why nothing can be, and the button. `busy` is the service something is
  being sent to, `extra` goes under the text."
  [{:keys [service label reason sent-at more busy action]} & extra]
  [:div.send-row {:replicant/key service}
   [:div
    [:b label]
    [:div.sub (cond reason  reason
                    sent-at (str (t "Sent {0}" (date-long (local-day sent-at))) more)
                    :else   (t "Not sent yet."))]
    extra]
   [:button.pill {:replicant/key "go" :type "button" :disabled (boolean (or reason busy)) :on {:click [action]}}
    (cond (= busy service) (t "Sending…")
          sent-at          (t "Send again")
          :else            (t "Send"))]])

(defn map-sides
  "The Map tab's two sides, the heatmap and the route builder; `current` is one of the links."
  [current]
  [:div.map-sides (seg current [["#/map" (tk "Heatmap")] ["#/map/routes" (tk "Routes")]] [:navigate])])

(def route-sports
  "What the route builder plans for (coach.route/sports): id -> label."
  (array-map "road" (tk "Road") "gravel" (tk "Gravel") "hike" (tk "Hike") "trail" (tk "Trail run")))

(defn legend
  "Legend as pills with a colour dot. items: [{:label :color css-var}]"
  [items]
  (into [:div.pills] (for [{:keys [label color]} items] (pill color label))))

;; heart-rate zone -> colour
(def ^:private zone-colors {"Z1" "--fam-other" "Z2" "--blue" "Z3" "--green" "Z4" "--amber" "Z5" "--red"})

(defn zone-split
  "The time in Z1 to Z5 (`seconds`, not all zero) as one bar, with each zone's hours and percent under it."
  [seconds]
  (let [total (reduce + seconds)
        zones (for [[i s] (map-indexed vector seconds) :let [zone (str "Z" (inc i))]]
                {:zone zone :s s :style {:background (str "var(" (zone-colors zone) ")")}})]
    (list
     [:div.zone-bar {:replicant/key "bar" :role "img" :aria-label (t "Time in heart-rate zones")}
      (for [{:keys [zone s style]} zones :when (pos? s)]
        [:div {:replicant/key zone :style (assoc style :flex s)}])]
     [:div.zone-legend {:replicant/key "legend"}
      (for [{:keys [zone s style]} zones]
        [:div {:replicant/key zone}
         [:div.zl [:span.dot {:style style}] zone]
         [:div.zv (h-mm s)]
         [:div.sub (str (js/Math.round (* 100 (/ s total))) "%")]])])))

(defn table
  "columns: [{:label :value fn :align :r :class str :title fn}]"
  [columns rows & [{:keys [on-row key-fn]}]]
  [:div.table-wrap
   [:table
    [:thead [:tr (for [{:keys [label align]} columns]
                   [:th {:replicant/key label :class (when (= align :r) "r")} label])]]
    [:tbody
     (for [[i row] (map-indexed vector rows)]
       [:tr {:replicant/key (if key-fn (key-fn row) i)
             :class (when on-row "click")
             :on (when on-row {:click (on-row row)})}
        (for [{:keys [label value align class title render]} columns]
          [:td {:replicant/key label
                :class (remove nil? [(when (= align :r) "r") class])
                :title (when title (title row))}
           (if render (render row) (str (or (value row) "")))])])]]])

(defn chart-card
  "A bento card with a label row (icon, title, optional controls), optional
  legend pills, the chart and a footer."
  [{:keys [title icon accent tint soft? flex legend-items controls header chart footer info]}]
  (card {:tint tint :flex flex}
        (label-row {:icon icon :accent accent :tint (str "--tint-" (or tint "blue")) :soft? soft?
                    :label title :info info :right controls})
        header
        (when legend-items (legend legend-items))
        chart
        footer))

(defn sport-icon
  "The family's icon in its colour (the calendar's session cards, the chips)."
  [fam size]
  (into [:svg {:aria-hidden "true" :width size :height size :viewBox "0 0 24 24" :fill "none"
               :stroke (str "var(" (:color fam) ")") :stroke-width 2.2 :stroke-linecap "round"
               :stroke-linejoin "round"}]
        (icon-paths (:icon fam))))

(defn nav-icon
  "A tab of the main navigation, drawn in the link's text colour."
  [icon]
  (into [:svg {:aria-hidden "true" :width 22 :height 22 :viewBox "0 0 24 24" :fill "none"
               :stroke "currentColor" :stroke-width 2 :stroke-linecap "round" :stroke-linejoin "round"}]
        (icon-paths icon)))

(defn sport-chip [sport]
  (let [f (family sport)]
    [:span.chip {:class (name (:id f))} (sport-icon f 13) (sport-label sport)]))

(defn planned-family
  "The sport family of a planned session: GYM… strength, HIKE and MTN… hike, RIDE… bike, SWIM… swim, else a run."
  [session-id]
  (let [id (str session-id)]
    (family-by-id (cond (own/family id)            (own/family id)
                        (re-find #"^GYM" id)       :strength
                        (re-find #"^HIKE|^MTN" id) :hike
                        (re-find #"^RIDE" id)      :bike
                        (re-find #"^SWIM" id)      :swim
                        :else                      :run))))

(defn stretch-icon [size]
  (into [:svg {:aria-hidden "true" :width size :height size :viewBox "0 0 24 24" :fill "none" :stroke "currentColor"
               :stroke-width 2.2 :stroke-linecap "round" :stroke-linejoin "round"}]
        (icon-paths :stretch)))

(defn stretch-chip "Marks a stretching routine, which is no session and has no sport." []
  [:span.chip.stretch (stretch-icon 13) (t "Stretching")])

(defn planned-swim? [session-id] (= :swim (:id (planned-family session-id))))

(defn planned-brick-run? "The run of a brick, planned beside its ride in the same slot." [session-id]
  (str/starts-with? (str session-id) "BRICK"))

(defn planned-distance
  "A planned session's distance: \"2200 m\" for a swim, else \"12 km\"; nil without one."
  [{:keys [session_id distance_km]}]
  (when (and distance_km (pos? distance_km))
    (if (planned-swim? session_id)
      (metres (* 1000 distance_km))
      (str distance_km " km"))))

(defn climbing
  "A planned session's climbing metres (\"1050 m ↑\"), nil without any."
  [{:keys [ascent_m]}]
  (when (and ascent_m (pos? ascent_m)) (str ascent_m " m ↑")))

(def deviation-labels
  {"long"  (tk "Longer than planned")
   "short" (tk "Shorter than planned")
   "hard"  (tk "Harder than planned")
   "easy"  (tk "Easier than planned")})

(defn session-status
  "How a planned workout (coach.plan/with-done) stands: \"off\" is done but not as planned, else its status."
  [{:keys [status deviation]}]
  (if (and (= "done" status) deviation) "off" (or status "planned")))

(defn- kind-line [fam]
  [:div.session-kind (sport-icon fam 15) (t (:label fam))])

(defn activity-card
  "A recorded activity as a card: green, or yellow when it departed from its planned session (`dev`); with its own
  colour and a mark when it was `extra`."
  [{:keys [id sport name distance_m tss tss_method] :as a} dev & [{:keys [class extra]}]]
  [:a.session.done {:replicant/key id :class (remove nil? [(when dev "off") (when extra "extra") class])
                    :href (str "#/activities/" id)
                    :title (str name (when tss_method (str " · " tss_method)))}
   (kind-line (family sport))
   [:div.session-name name]
   [:div.session-big (hms (active-secs a))]
   (when-let [d (distance sport distance_m)] [:div.session-meta d])
   (when tss [:div.session-meta (str (js/Math.round tss) " " (or tss_method "TSS"))])
   (when dev [:div.session-dev (t (deviation-labels dev))])
   (when extra [:div (extra-tag)])])

(defn planned-card
  "A planned session as a card: blue while planned, red once missed; the athlete's own with its mark and its
  estimated load."
  [{:keys [id session_id title slot duration_min status own load_est strength_session] :as w} & [{:keys [class]}]]
  [:a.session.planned {:replicant/key (str "p" id) :href (str "#/workouts/" id)
                       :class (remove nil? [status (when own "extra") class])
                       :title (str slot " · " title)}
   (kind-line (planned-family session_id))
   [:div.session-name (workout-name w)]
   (when (pos? duration_min) [:div.session-big (hms (* 60 duration_min))])
   (when-let [d (planned-distance w)] [:div.session-meta d])
   (when-let [up (climbing w)] [:div.session-meta up])
   (when strength_session [:div.session-meta (t "Session {0}" strength_session)])
   (when own [:div.session-meta (str "≈ " load_est " TSS")])
   [:div.session-meta slot]
   (when own [:div (extra-tag)])
   (when (= "missed" status) [:div.session-miss (t "missed")])])

(defn status-pill [level text]
  [:span.pill {:style {:background "var(--surface)"}}
   [:span.dot {:style {:background (case level
                                     (:ok "ok") "var(--green)"
                                     (:warn "warn") "var(--amber)"
                                     "var(--red)")}}]
   text])
