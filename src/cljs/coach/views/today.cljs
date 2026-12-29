(ns coach.views.today
  "The start page: what do I do today, and am I ready? The takeaway, today's
  session, this morning's readiness and vitals, \"How did it go?\", the week
  and the last activity. The long-term sections are on the Trends page
  (coach.views.trends). The athlete chooses the cards and their order
  (coach.layout, coach.views.arrange). Everything is worked out on the server
  (/api/overview); this only formats and draws. The cards are namespaces under
  coach.views.dashboard."
  (:require [coach.i18n :refer [t tk]]
            [coach.layout :as layout]
            [coach.ui :as ui]
            [coach.views.arrange :as arrange]
            [coach.views.dashboard.common :refer [lower tone]]
            [coach.views.dashboard.cycle :as cycle]
            [coach.views.dashboard.detail :as detail]
            [coach.views.dashboard.morning :as morning]
            [coach.views.dashboard.race :as race]
            [coach.views.dashboard.week :as week]
            [coach.views.debrief :as debrief]
            [coach.views.feedback :as feedback]
            [coach.views.gear :as gear]
            [coach.views.load :as load]
            [coach.views.season :as season]
            [coach.views.status :as status]
            [coach.views.year :as year]))

(def url "/api/overview")

(defn urls
  "The overview, the training load's (the week card needs its daily TSS), the
  activities waiting for \"How did it go?\", today's readiness check, this
  week's plan, the coach's newest note, the gear, then the open card's history."
  [route]
  (let [vital (get-in route [:params :vital])
        trend (detail/url vital (detail/range-of route))]
    (cond-> [url (first (load/urls route)) feedback/due-url week/readiness-url (week/plan-url)
             debrief/latest-url gear/url]
      trend (conj trend))))

;; Garmin's enums as shown (ui/enum); listed so each has a translation.
(def enum-texts
  [;; readiness levels, HRV status, sleep quality
   (tk "Poor") (tk "Low") (tk "Moderate") (tk "High") (tk "Prime") (tk "Balanced") (tk "Unbalanced")
   (tk "Fair") (tk "Good") (tk "Excellent")
   ;; readiness feedback
   (tk "Listen to your body") (tk "Ready for the day") (tk "Ready to train") (tk "Prime to train")
   (tk "Well recovered") (tk "Recovering") (tk "Rest") (tk "Take it easy") (tk "Recovered")
   (tk "Good sleep") (tk "Poor sleep") (tk "High stress") (tk "Low hrv") (tk "Elevated stress")
   ;; training status
   (tk "Productive") (tk "Maintaining") (tk "Recovery") (tk "Unproductive") (tk "Detraining")
   (tk "Peaking") (tk "Overreaching") (tk "Strained") (tk "No status") (tk "Paused")
   ;; load ratio (ACWR)
   (tk "Optimal") (tk "Very high") (tk "None")
   ;; load focus
   (tk "Aerobic low shortage") (tk "Aerobic high shortage") (tk "Anaerobic shortage")
   (tk "Aerobic low focus") (tk "Aerobic high focus") (tk "Anaerobic focus") (tk "No data")
   ;; endurance classes
   (tk "Recreational") (tk "Intermediate") (tk "Trained") (tk "Expert")
   (tk "Superior") (tk "Elite")])

;; ---------------------------------------------------------------------------
;; Header

(defn- eyebrow-date [iso]
  (let [d (ui/parse-date iso)]
    (str (ui/long-weekdays (.getDay d)) " " (t "{0} {1}" (.getDate d) (ui/long-months (.getMonth d)))
         " " (.getFullYear d) " · Garmin")))

(defn- takeaway [{:keys [readiness vitals]}]
  (let [{:keys [score level estimate]} readiness
        lvl (lower (ui/enum level))
        hrv (lower (ui/enum (:hrv_status vitals)))]
    [:p.takeaway {:replicant/key "take"}
     (when estimate (str (t "Garmin has no readiness this morning; this is the app's estimate.") " "))
     (cond
       (nil? score)
       (t "Your watch hasn't worked out today's readiness yet. It appears after you wake up and sync.")
       ;; no HRV (the watch doesn't measure it, or not last night)
       (and (nil? hrv) (= :bad (tone level)))
       (ui/rich (t "Readiness is {0} at {1}. Your body is asking for a rest day, or something very easy.") lvl score)
       (and (nil? hrv) (= :warn (tone level)))
       (ui/rich (t "Readiness is {0} at {1}. Keep today aerobic and easy, and save the hard session for a better morning.") lvl score)
       (nil? hrv)
       (ui/rich (t "Readiness is {0} at {1}. You are ready for quality work today.") lvl score)
       (= :bad (tone level))
       (ui/rich (t "Readiness is {0} at {1} and HRV is {2}. Your body is asking for a rest day, or something very easy.") lvl score hrv)
       (= :warn (tone level))
       (ui/rich (t "Readiness is {0} at {1} and HRV is {2}. Keep today aerobic and easy, and save the hard session for a better morning.") lvl score hrv)
       :else
       (ui/rich (t "Readiness is {0} at {1} and HRV is {2}. You are ready for quality work today.") lvl score hrv))]))

;; ---------------------------------------------------------------------------
;; Getting started (a new install)

(defn- setup-card
  "The steps a new install still needs; gone once all are done."
  [{:keys [setup running job] :as sync}]
  (let [{:keys [garmin synced claude history athlete season]} setup
        step (fn [k done? title body]
               [:li.setup-step {:replicant/key k :class (when done? "done")}
                [:span.setup-check {:aria-hidden "true"} (if done? "✓" "")]
                [:div [:div.setup-title title (when done? [:span.visually-hidden (str " " (t "done"))])]
                 (when-not done? [:div.sub body])]])]
    (when (and setup (not (and garmin synced claude history athlete season)))
      [:section.card.setup {:replicant/key "setup"}
       (ui/label-row {:icon :bolt :accent "--blue" :tint "--tint-blue" :soft? true :label (t "Getting started")})
       [:ol.setup-steps
        (step "garmin" garmin (t "Connect Garmin")
              [:span (t "Log in with your Garmin account once.") " " [:a {:href "#/settings"} (t "Connect")]])
        (step "sync" synced (t "First sync")
              (if garmin
                [:span (t "Loads the last 4 weeks (a few minutes).") " " (status/sync-button sync)]
                (t "After Garmin is connected.")))
        (step "claude" claude (t "Connect Claude")
              (if (false? (:admin sync))
                (t "Ask {0} to add the Claude key." (or (:admin_name sync) (t "the main athlete")))
                [:span (t "With your own API key.") " " [:a {:href "#/settings"} (t "How to connect")]]))
        (step "history" history (t "Load your full history")
              (cond
                (and running (= "history" job)) (t "Loading… you can use the dashboard meanwhile.")
                synced [:span (t "Everything before the first sync, for the long-term charts and the coach.") " "
                        [:button.pill {:disabled running :on {:click [[:load-history]]}} (t "Load full history")]]
                :else (t "After the first sync.")))
        (step "athlete" athlete (t "Tell the coach about yourself")
              [:span (t "A chat with a few questions: your goal, experience, time and preferences.") " "
               [:a {:href "#/athlete"} (t "Open your athlete profile")]])
        (step "season" season (t "Create the season plan")
              [:span (t "From then on the coach keeps the next two weeks planned.") " "
               [:a {:href "#/plan?view=season"} (t "Open the season plan")]])]])))

;; ---------------------------------------------------------------------------

(defn- skeleton []
  [:div.skeleton {:aria-hidden "true"}
   [:div.skel {:style {:height "140px"}}]
   [:div.row [:div.skel {:style {:flex "1 1 360px" :height "300px"}}]
    [:div.skel {:style {:flex "1 1 360px" :height "300px"}}]]])

(defn- listed?
  "Whether \"Edit\" offers the card `id`: not one that can never show for this athlete."
  [d id]
  (let [has (some #(when (= id (:id %)) (:has %)) layout/cards)]
    (case id
      ("takeaway" "readiness") (boolean (or (:score (:readiness d)) (ui/has? d :readiness)))
      "cycle" (some? (:cycle d))
      "race"  (not (:ongoing (:race d)))
      (or (nil? has) (ui/has? d has)))))

(def ^:private morning-ids #{"readiness" "sleep" "hrv" "rhr" "bb"})

(defn- morning-group
  "Neighbours among readiness and the tiles share a grid: the tiles together, readiness before them if it comes first."
  [cards]
  (let [ready  (some (fn [[id el]] (when (= "readiness" id) el)) cards)
        tiles  (for [[id el] cards :when (not= "readiness" id)] el)
        tiles  (when (seq tiles) [:div.vitals {:replicant/key "vitals"} tiles])
        first? (= "readiness" (ffirst cards))]
    [:div.morning {:replicant/key (str "morning-" (ffirst cards))}
     (if first? (list ready tiles) (list tiles ready))]))

(defn- in-order
  "The [id element] pairs drawn in their order."
  [cards]
  (mapcat (fn [group]
            (if (morning-ids (ffirst group))
              [(morning-group group)]
              (for [[id el] group] [:div {:replicant/key id :style {:display "contents"}} el])))
          (partition-by (comp boolean morning-ids first) cards)))

(defn- card
  "The card `id` of coach.layout/cards; nil when it has nothing to show today."
  [{:keys [data route] ui-state :ui} id d today]
  (let [[_ load-url due-url check-url plan-url note-url gear-url] (urls route)
        plan (get data plan-url)]
    (case id
      "takeaway"  (when (listed? d id) (takeaway d))
      "today"     (week/today-card (get data check-url) plan today)
      "year"      (year/today-card today)
      "cycle"     (when-let [c (:cycle d)] (cycle/card c today))
      "readiness" (when (listed? d id) (morning/readiness-card (:readiness d) d))
      ("sleep" "hrv" "rhr" "bb") (morning/vital-card id d)
      "note"      (debrief/today-card (get data note-url))
      "feedback"  (feedback/due-card ui-state (get data due-url) (get data gear-url))
      "gear"      (gear/today-card (get data gear-url) ui-state)
      "week"      (when plan (week/week-card plan d (get data load-url) today))
      "last"      (week/last-activity-card d)
      "race"      (when (listed? d id) (race/race-hero (:race d)))
      "form"      (load/today-card (get data load-url)))))

(defn- cards
  "What the athlete chose to see, in their order. The offer to plan the next block always shows: behind today's
  training or, without that card, first."
  [{:keys [data] {{:keys [shown]} :cards} :layout :as s} d today]
  (let [block (when (:block_ending (get data (week/plan-url))) [["block" (season/today-card)]])
        drawn (for [id shown :let [el (card s id d today)] :when el] [id el])
        [a b] (split-with #(not= "today" (first %)) drawn)]
    (cond
      (and (empty? shown) (not block))
      [:section.card {:replicant/key "none"}
       [:div (t "You have hidden every card.") " " [:a {:href "#/?edit=1"} (t "Edit Today")]]]
      (seq b) (in-order (concat a (take 1 b) block (rest b)))
      :else   (in-order (concat block drawn)))))

(defn view [{:keys [data errors sync route] :as s}]
  (let [d     (get data url)
        today (or (:date d) (ui/iso-today))]
    (if (and d (arrange/editing? route))
      (arrange/cards-view s #(listed? d %))
      [:div {:style {:display "contents"}}
       [:div.page-head
        [:div.title
         [:div.eyebrow (eyebrow-date today)]
         [:h1 "Coach"]]
        (when d (arrange/edit-link "#/?edit=1"))
        [:a.pill.ask-coach {:href "#/coach"}
         (ui/icon-chip :chat "--blue" "--tint-blue" {:soft? true}) (t "Ask the coach")]
        (status/auth-pill (:auth sync))
        (status/sync-button sync)]
       (setup-card sync)
       (when-let [e (get errors url)] [:div.error (t "Could not load: {0}" e)])
       (when-not (or d (get errors url)) (skeleton))
       (when d (cards s d today))
       (when-let [v (get-in route [:params :vital])] (detail/modal s v))])))
