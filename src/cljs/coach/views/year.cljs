(ns coach.views.year
  "The year in review (`#/year?y=2026&c=months`): the athlete's year as a
  full-screen story, one card at a time. `cards` lists them; the story shows
  those `/api/year/:year` sent data for. The numbers are coach.year's, the
  review Claude's (coach.year-review).

  A card that needs more than that answer has its own URL in `urls`, so the
  story opens without waiting for it; the section in `/api/year/:year` still
  decides whether the card is shown.

  Moving is done by three real buttons (.story-prev, .story-next,
  .story-close); arrow keys and swipes click them (`story-hook`). Cards and
  years replace the history entry, so one \"back\" leaves the story."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t]]
            [coach.ui :as ui]
            [coach.views.animations :as animations]
            [coach.views.more :as more]
            [coach.views.year.activities :as activities]
            [coach.views.year.coach :as coach]
            [coach.views.year.fitness :as fitness]
            [coach.views.year.motion :as motion]
            [coach.views.year.recovery :as recovery]
            [coach.views.year.review :as review]
            [coach.views.year.summary :as summary]))

;; ---------------------------------------------------------------------------
;; Which year, which card

(defn- default-year
  "The year to look back on: this one, in January the one before."
  [today]
  (let [year (parse-long (subs today 0 4))]
    (if (= "01" (subs today 5 7)) (dec year) year)))

(defn- year-of [route]
  (or (some->> (get-in route [:params :y]) (re-matches #"[12]\d{3}") parse-long)
      (default-year (ui/iso-today))))

(defn- url [route] (str "/api/year/" (year-of route)))
(defn- tracks-url [route] (str (url route) "/tracks"))
(defn- motion-url
  "The year for the animations, or with `animations/places-url` as `of` for the one on the map; this year ends today,
  as the story's numbers do."
  ([route] (motion-url route animations/url))
  ([route of]
   (let [year (year-of route) today (ui/iso-today)]
     (of (str year "-01-01") (if (str/starts-with? today (str year)) today (str year "-12-31"))))))
(defn- places-url [route] (motion-url route animations/places-url))
(defn urls [route] [(url route) (tracks-url route) (motion-url route) (places-url route)])

(defn- year-answer? [url] (str/starts-with? url "/api/year/"))

(defn- hash-for
  "The story's address; without a `card-id` it starts at the first card."
  [year card-id]
  (str "#/year?y=" year (when card-id (str "&c=" (name card-id)))))

(def cards
  "The story, in order. A card is shown when `:shown?` holds for the year's
  answer, and gets it with the tracks' `:drawing` (or `:drawing-error`), the
  animations' `:motion` and `:places` (or `:motion-error`)
  and `:refused`, the error of a request the server turned down;
  `:accent` is its chapter's colour (a class of .story), `:info` the metrics
  entry its \"?\" opens, \"year-review\" without one. The summary stays the last."
  [{:id :opening :accent "blue" :shown? :totals :view activities/opening-card}
   {:id :totals :accent "blue" :shown? :totals :view activities/totals-card}
   {:id :sports :accent "blue" :shown? :sports :view activities/sports-card}
   {:id :months :accent "purple" :shown? :months :view activities/months-card}
   {:id :weekdays :accent "purple" :shown? :weekdays :view activities/weekdays-card}
   {:id :biggest :accent "amber" :shown? (comp seq :biggest) :view activities/biggest-card}
   {:id :streaks :accent "amber" :shown? :streaks :view activities/streaks-card}
   {:id :tracks :accent "green" :shown? :tracks :view activities/tracks-card}
   {:id :tangle :accent "blue" :shown? :tracks :view (motion/card "tangle") :info "animations"}
   {:id :small :accent "purple" :shown? :tracks :view (motion/card "months") :info "animations"}
   {:id :layers :accent "pink" :shown? :tracks :view (motion/card "layers") :info "animations"}
   {:id :way :accent "green" :shown? :tracks :view (motion/card "way") :info "animations"}
   {:id :places :accent "blue" :shown? :tracks :view (motion/card "places") :info "animations"}
   {:id :peaks :accent "green" :shown? :peaks :view activities/peaks-card}
   {:id :fitness :accent "pink" :shown? :fitness :view fitness/fitness-card :info "ctl"}
   {:id :power :accent "pink" :shown? :power :view fitness/power-card :info "ftp"}
   {:id :running :accent "pink" :shown? :running :view fitness/running-card :info "vo2max"}
   {:id :zones :accent "pink" :shown? :zones :view fitness/zones-card :info "zones-28d"}
   {:id :sleep :accent "red" :shown? (comp :sleep_s :recovery) :view recovery/sleep-card :info "sleep"}
   {:id :heart :accent "red" :shown? (comp (some-fn :rhr :hrv) :recovery) :view recovery/heart-card :info "rhr"}
   {:id :coach :accent "yellow" :shown? :coach :view coach/coach-card :info "year-recovery"}
   {:id :review :accent "yellow" :shown? :review :view review/review-card}
   {:id :summary :accent "blue" :shown? :totals :view summary/summary-card}])

;; ---------------------------------------------------------------------------
;; The story

(def key-buttons {"ArrowRight" ".story-next" "ArrowLeft" ".story-prev" "Escape" ".story-close"})

(defn- swipe-button
  "The button a swipe of `dx`, `dy` pixels stands for; nil when it is too short or too steep."
  [dx dy]
  (when (and (>= (abs dx) 48) (> (abs dx) (* 1.5 (abs dy))))
    (if (neg? dx) ".story-next" ".story-prev")))

(defn- story-hook
  "Keys and swipes click the story's buttons while it is on the page."
  [{:replicant/keys [life-cycle] :as hook}]
  (let [^js node (:replicant/node hook)
        click!   (fn [selector] (some-> (.querySelector node selector) .click))]
    (cond
      (= life-cycle :replicant.life-cycle/unmount)
      (.removeEventListener js/window "keydown" (.-__keys node))

      (nil? (.-__keys node))
      (let [start  (atom nil)
            on-key (fn [^js ev]
                     ;; the year picker uses the arrows itself; Alt and an arrow is the browser's own "back"
                     (when-not (or (instance? js/HTMLSelectElement (.-target ev))
                                   (.-altKey ev) (.-ctrlKey ev) (.-metaKey ev) (.-shiftKey ev))
                       (some-> (key-buttons (.-key ev)) click!)))]
        (set! (.-__keys node) on-key)
        (.addEventListener js/window "keydown" on-key)
        ;; a picked year gives the arrow keys back to the story
        (.addEventListener node "change" (fn [^js ev] (.blur (.-target ev))))
        (.addEventListener node "touchstart"
                           (fn [^js ev]
                             (let [^js touch (aget (.-touches ev) 0)]
                               (reset! start (when (= 1 (.. ev -touches -length))
                                               [(.-clientX touch) (.-clientY touch)]))))
                           #js {:passive true})
        (.addEventListener node "touchend"
                           (fn [^js ev]
                             (when-let [[x y] @start]
                               (let [^js touch (aget (.-changedTouches ev) 0)]
                                 (some-> (swipe-button (- (.-clientX touch) x) (- (.-clientY touch) y)) click!))
                               (reset! start nil))))))))

(defn- known-years
  "The years with activities, from any year's answer: the picker stays while
  another year loads, and when that fails."
  [data]
  (some (fn [[url answer]] (when (year-answer? url) (:years answer))) data))

(defn- year-picker
  "The year shown, as a choice when there are others."
  [year years]
  (let [choices (sort > (distinct (cons year years)))]
    (if (next choices)
      [:select.story-year {:aria-label (t "Year") :on {:change [[:replace-hash :event/target-value]]}}
       (for [y choices]
         [:option {:replicant/key y :value (hash-for y nil) :selected (= y year)} y])]
      [:span.story-year year])))

(defn- to-top
  "A new card starts at its top, also when the one before was scrolled."
  [{:replicant/keys [node]}]
  (set! (.-scrollTop (.closest ^js node ".story")) 0))

(defn view [{:keys [route data errors ui flash]}]
  (let [year  (year-of route)
        d     (get data (url route))
        error (get errors (url route))
        shown (filterv #((:shown? %) d) cards)
        i     (max 0 (.indexOf (mapv (comp name :id) shown) (get-in route [:params :c]))) ; unknown: the first
        card  (get shown i)
        go    (fn [j] {:click [[:replace-hash (hash-for year (:id (shown j)))]]})]
    [:div.story {:replicant/key "story" :class (:accent card "blue") :replicant/on-render story-hook}
     [:div.story-frame
      (when (pos? i)
        [:button.story-prev {:replicant/key "prev" :aria-label (t "Previous card") :on (go (dec i))}])
      (when (< (inc i) (count shown))
        [:button.story-next {:replicant/key "next" :aria-label (t "Next card") :on (go (inc i))}])
      [:div.story-bar-top {:replicant/key "top"}
       [:div.story-progress {:role "img" :aria-label (when card (t "Card {0} of {1}" (inc i) (count shown)))}
        (for [j (range (count shown))]
          [:span {:replicant/key j :class (when (<= j i) "on")}])]
       [:div.story-tools
        (year-picker year (known-years data))
        (ui/info (:info card "year-review"))
        [:span.sp]
        [:button.story-close {:aria-label (t "Close") :on {:click [[:back]]}} "×"]]]
      (if card
        [:div.story-card {:replicant/key (str year "-" (name (:id card))) :replicant/on-mount to-top}
         ((:view card) (assoc d :drawing (get data (tracks-url route))
                              :drawing-error (get errors (tracks-url route))
                              :motion (get data (motion-url route))
                              :places (get data (places-url route))
                              :motion-error (or (get errors (motion-url route)) (get errors (places-url route)))
                              :with-tracks? (:year-picture-tracks ui)
                              :refused flash))]
        [:p.story-note {:replicant/key "note"}
         (cond
           error (t "Could not load: {0}" error)
           d     (t "No activities in {0}." year)
           :else (t "Loading…"))])]]))

(defn today-card
  "The story's row on Today, while a year ends and the next begins (December and January)."
  [today]
  (when (#{"12" "01"} (subs today 5 7))
    (let [year (default-year today)]
      (more/row {:href (hash-for year nil) :icon :nav-calendar :accent "--pink" :tint "--chip-ski-bg"
                 :title (t "Your {0} in review" year)
                 :sub (t "Your hours, sports, biggest days and streaks, card by card")}))))
