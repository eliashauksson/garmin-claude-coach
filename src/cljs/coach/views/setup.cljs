(ns coach.views.setup
  "The guided setup (#/setup): one step after the other with a list of all of them beside it, each to be done, left for
  later or declined, and at the end a gallery of what the app can do. It has its own frame instead of the
  menu. The rules are in coach.setup; what a step shows is mostly the card of its own page. Also the card on Today with
  what is left."
  (:require [coach.charts :as c]
            [coach.features :as features]
            [coach.gear :as gear-rules]
            [coach.i18n :refer [t tk]]
            [coach.setup :as setup]
            [coach.strength :as strength-rules]
            [coach.strength-sports :as strength-sports]
            [coach.stretch-texts :as stretch-texts]
            [coach.stretching :as stretching-rules]
            [coach.ui :as ui]
            [coach.views.arrange :as arrange]
            [coach.views.athlete :as athlete]
            [coach.views.eating :as eating]
            [coach.views.figure :as figure]
            [coach.views.gear :as gear]
            [coach.views.season :as season]
            [coach.views.settings :as settings]
            [coach.views.status :as status]
            [coach.views.strength :as strength]
            [coach.views.stretching :as stretching]
            [coach.views.today :as today]))

(defn step-of "The step in the address; nil without one (coach.app then chooses it)." [route]
  (let [step (get-in route [:params :step])]
    (when (or (= "welcome" step) (setup/by-id step)) step)))

(defn urls [route sync]
  (case (step-of route)
    "claude"     (when-not (false? (:admin sync)) [settings/key-url]) ; `sync` is nil until its first answer
    "you"        [athlete/url settings/profile-url]
    "strength"   [strength/url]
    "stretching" [stretching/url]
    "eating"     [eating/url]
    "cycle"      [settings/profile-url]
    "plan"       [season/url]
    "gear"       [gear/url]
    "today"      [today/url]
    []))

(defn href [step] (str "#/setup?step=" step))

(defn begin
  "The step to land on without one in the address: the welcome while nothing is done yet."
  [{:keys [status marks] :as s}]
  (if (and (not= "left" status) (setup/opens? s) (empty? marks) (= "watch" (setup/first-open s)))
    "welcome"
    (setup/first-open s)))

;; ---------------------------------------------------------------------------
;; Parts

(defn- head [title lead] [:div.gs-head {:replicant/key "head"} [:h1 title] [:p.gs-lead lead]])

(defn- answer "The action that saves `changes` and goes to `to`." [changes to] [:setup-answer changes to])

(defn- leaving
  "The change with which the setup ends. None for an athlete from before it who only looks: a status would offer them all
  steps on Today and load their history."
  [{:keys [status]}]
  (when (= "open" status) [{:status "left"}]))

(defn- foot
  "Back, and the ways on. `next`: {:label :changes} for a step that is done by saying so; without it Continue waits
  until the step is done or `ready?`."
  [s id & [{:keys [ready? next]}]]
  (let [done?     (setup/done? s id)
        optional? (:optional? (setup/by-id id))
        to        (href (or (setup/neighbour s id 1) "features"))]
    [:div.gs-foot {:replicant/key "foot"}
     [:a.btn-ghost {:href (href (or (setup/neighbour s id -1) "welcome")) :on {:click [[:scroll-top]]}} (t "Back")]
     [:span.sp]
     (when-not (or done? ready?)
       (list
        (when optional?
          [:button.gs-text {:replicant/key "no" :type "button"
                            :on {:click [(answer [{:step id :mark "no"}] to)]}} (t "Not for me")])
        [:button {:replicant/key "later" :type "button" :class (if optional? "gs-text" "btn-ghost")
                  :on {:click [(answer [{:step id :mark "later"}] to)]}} (t "Do it later")]))
     [:button.btn-ink.gs-go {:type "button" :disabled (not (or done? ready? next))
                             :on {:click [(answer (when-not done? (:changes next)) to)]}}
      (if (and next (not done?)) (:label next) (t "Continue"))]]))

(defn- known-row [label value & [step]]
  [:div {:replicant/key label} [:dt label]
   [:dd value (when step (list " " [:a {:href (href step) :on {:click [[:scroll-top]]}} (t "Set up")]))]])

(defn- loading-part
  "How much of the first 18 weeks is there, 0 to 1: the days back so far, and a last part for the scores."
  [{:keys [history setup]}]
  (cond (:weeks setup) 1
        (:loaded_from history)
        (let [days (/ (- (js/Date.) (ui/parse-date (:loaded_from history))) 86400000)]
          (* 0.9 (min 1 (max 0.05 (/ days 126)))))
        :else 0.03))

(defn- loading
  "What is being loaded from Garmin; nil before the login."
  [{:keys [setup running history last_result] :as sync}]
  (when (:garmin setup)
    (let [{:keys [weeks synced status]} setup
          ;; the history follows by itself only for whoever was led through the setup
          load! [:button.pill {:type "button" :on {:click [[:load-history]]}} (t "Load full history")]
          all? (and (:history setup) (zero? (or (:streams_missing history) 0)))]
      [:div.gs-loading {:replicant/key "loading" :role "status" :class (when weeks "there")}
       (cond
         all?    [:b (t "Your whole history is here.")]
         weeks   (list [:b (t "Your last 18 weeks are here.")]
                       (cond running [:div.sub (t "Older years follow by themselves. You don't have to wait for them.")]
                             status  [:div.sub (t "Older years follow with the next sync.")]
                             :else   load!))
         running (list [:b (t "Loading your last 18 weeks…")]
                       [:div.gs-bar [:i {:style {:width (str (* 100 (loading-part sync)) "%")}}]]
                       [:div.sub (t "You don't have to wait. Go on with the next step.")])
         :else   (list [:b (t "Your last 18 weeks aren't loaded yet.")]
                       (when (false? (:ok last_result)) [:div.error (:message last_result)])
                       (if (and synced (not status)) load! (status/sync-button sync))))])))

;; ---------------------------------------------------------------------------
;; The steps

(defn- welcome [{:keys [sync]}]
  (let [point (fn [icon accent tint title text]
                [:div.gs-point (ui/icon-chip icon accent tint {:soft? true}) [:div [:b title] [:div.sub text]]])]
    (list
     (head (t "Welcome")
           (t "Let's set up your coach. You can leave any step for later, and stop whenever you like."))
     (ui/card {:class "gs-points"}
              (point :pulse "--blue" "--tint-blue" (t "Connect") (t "Your watch, and Claude as your coach"))
              (point :chat "--purple" "--tint-purple" (t "Talk") (t "About your goal, your time and your body"))
              (point :bolt "--green" "--tint-green" (t "Train")
                     (t "With a plan that includes strength, stretching and eating")))
     (settings/language-card (settings/admin? sync))
     [:div.gs-foot {:replicant/key "foot"}
      [:button.gs-text {:type "button" :on {:click [(answer (leaving (:setup sync)) "#/")]}} (t "Look around first")]
      [:span.sp]
      [:a.btn-ink.inline.gs-go {:href (href "watch") :on {:click [[:scroll-top]]}} (t "Start")]])))

(defn- watch [{:keys [sync] :as s}]
  (list
   (head (t "Connect your watch")
         (t "The coach plans from what you really do: your training, sleep and recovery."))
   [:div.gs-stack {:replicant/key "cards"}
    (settings/garmin-card (assoc sync :in-setup? true) (get-in s [:ui :garmin-login]))
    (settings/coros-card sync (get-in s [:ui :coros]))]
   (foot (:setup sync) "watch")))

(defn- claude [{:keys [data sync] :as s}]
  (list
   (head (t "Connect Claude, your coach")
         (t "Claude writes your plan and answers your questions. It needs a key of your own, which you make once."))
   (if (settings/admin? sync)
     (settings/claude-card (get data settings/key-url) (get-in s [:ui :claude-key]))
     (ui/card {} [:p (t "Ask {0} to add the Claude key." (or (:admin_name sync) (t "the main athlete")))]))
   [:p.sub {:replicant/key "without"}
    (t "Without Claude you still get your data, the maps, peaks, the route builder, the usual strength program and eating suggestions. Only the plan and the talks need it.")]
   (foot (:setup sync) "claude")))

(def ^:private talk-length "About how many questions the first interview asks (coach.interview)." 6)

(defn- talk-progress [{:keys [messages proposal]}]
  (let [answered (count (filter #(= "user" (:role %)) messages))]
    (when (and (not proposal) (< answered talk-length))
      [:div.gs-talk {:replicant/key "progress"}
       [:div.gs-bar [:i {:style {:width (str (* 100 (/ answered talk-length)) "%")}}]]
       [:span.sub (t "Question {0} of about {1}" (inc answered) talk-length)]])))

(defn- you [{:keys [data sync] ui-state :ui}]
  (let [a       (get data athlete/url)
        profile (get data settings/profile-url)
        chat    (get-in ui-state [:athlete :chat])]
    (list
     (head (t "You and your goal")
           (cond (:exists a)      (t "This is what the coach knows about you. You can change it at any time under Athlete.")
                 (:proposal chat) (t "This is what I understood. Read it, and change what isn't right.")
                 :else            (t "A short talk. Tap an answer or write your own.")))
     (when a
       (list
        (when (and (not (:exists a)) (:claude (:setup sync))) (talk-progress chat))
        [:div {:replicant/key "file" :style {:display "contents"}}
         (athlete/card a (dissoc (:athlete ui-state) :ready?) sync (href "claude"))]))
     ;; only where Garmin doesn't say it: it decides if the cycle step is offered
     (when (and profile (not (#{"MALE" "FEMALE"} (:garmin_sex profile))))
       (ui/card {}
                [:div.lab (t "Profile")]
                (settings/put-choice (:sex profile) [["MALE" (t "Male") {:sex "MALE"}]
                                                     ["FEMALE" (t "Female") {:sex "FEMALE"}]])
                [:div.sub (t "It is only used to offer cycle tracking.")]))
     (foot (:setup sync) "you"))))

(defn- exercises [sport entries]
  [:div.gs-moves
   (for [{:keys [exercise] :as e} entries]
     [:div.gs-move {:replicant/key (str exercise (:name e))}
      (if (strength-rules/own? e) [:span.fig-still.none] (figure/still exercise ""))
      [:b (strength/exercise-name e)]
      [:span.sub (strength/amount (assoc e :sport sport) (dissoc e :kg))]])])

(defn- sessions-block [sport sessions]
  (for [[letter entries] (sort-by key sessions)]
    [:div {:replicant/key (name letter)}
      [:h3.gs-h3 (t "Session {0}, about {1} minutes" (name letter) (strength-rules/minutes entries))]
      (exercises sport entries)]))

(defn- strength-step [{:keys [data sync] ui-state :ui}]
  (let [{:keys [program proposal sport] :as d} (get data strength/url)
        {:keys [equipment busy? error]} (:strength ui-state)
        equipment (or equipment "gym")
        claude?   (:claude (:setup sync))
        status    (:status proposal)
        link      (fn [text] [:a.btn-ghost {:href "#/strength"} text])]
    (list
     (head (t "Strength twice a week?")
           (t "It makes you stronger for your sport. The coach puts it on days that fit your other training."))
     (cond
       (nil? d) nil

       program
       (ui/card {:replicant/key "program"}
                [:div (ui/status-pill :ok (t "In your plan"))]
                (sessions-block sport (:sessions program))
                [:div.gs-buttons (link (t "Change the program"))])

       (= "writing" status)
       (ui/card {:replicant/key "waits"}
                [:b [:span.spinner-inline {:aria-hidden "true"}] (t "Claude is working on your program")]
                [:p.sub (t "This takes about a minute. Go on meanwhile; you find it here afterwards.")])

       (and proposal (not= "failed" status))
       (ui/card {:replicant/key "proposal"}
                [:h2.section-title (t "Your program is ready to look at")]
                (sessions-block sport (:sessions proposal))
                [:div.gs-buttons
                 [:button.btn-ink {:type "button" :disabled busy?
                                    :on {:click [[:strength :accept-here (:id proposal)]]}}
                  (t "Add to my plan")]
                 (link (t "Look closer or change it"))])

       :else
       (list
        (when (= "failed" status) [:div.error {:replicant/key "failed"} (:error proposal)])
        (ui/card {:replicant/key "equipment"}
                 [:h2.section-title (t "What can you train with?")]
                 [:div.choice
                  (for [[id label] strength-rules/equipments]
                    [:button {:replicant/key id :type "button" :class (when (= id equipment) "on")
                              :aria-pressed (str (= id equipment))
                              :on {:click [[:set-in-ui :strength :equipment id]]}} (t label)])])
        (ui/card {:replicant/key "suggestion"}
                 [:h2.section-title (t "Two sessions for you")]
                 (sessions-block sport (strength-sports/suggestion (keyword sport) equipment))
                 [:p.sub (if claude?
                           (t "This is the usual program for your sport, and free. Claude can fit it to your body and wishes for a few cents, now or later.")
                           (t "This is the usual program for your sport. You can change every exercise later."))]
                 [:div.gs-buttons
                  [:button.btn-ink {:type "button" :disabled busy? :on {:click [[:strength :take equipment]]}}
                   (t "Add to my plan")]
                  (when claude?
                    [:button.btn-ghost {:type "button" :disabled busy? :on {:click [[:strength :ask equipment]]}}
                     (t "Let Claude fit it")])])))
     (when error [:div.error {:replicant/key "error"} error])
     (foot (:setup sync) "strength" {:ready? (= "writing" status)}))))

(defn- stretching-step [{:keys [data sync]}]
  (let [{:keys [sport prefs] :as d} (get data stretching/url)
        routine (first (stretching-rules/offered (keyword sport)))]
    (list
     (head (t "Short stretching routines")
           (t "The coach suggests short routines that fit your training. Tell it where you feel stiff."))
     (when d
       (list
        (ui/card {:replicant/key "stiff"}
                 [:h2.section-title (t "Where do you feel stiff?")]
                 [:div.choice
                  (for [[k label] stretch-texts/stiff-areas
                        :let [on? (boolean (some #{k} (:stiff prefs)))]]
                    [:button {:replicant/key k :type "button" :class (when on? "on") :aria-pressed (str on?)
                              :on {:click [(stretching/tap "stiff" k {:on (not on?)})]}} (t label)])]
                 [:p.sub (t "Nowhere? Then just go on.")])
        (ui/card {:replicant/key "example"}
                 [:h2.section-title (t "For example: {0}, {1} minutes" (stretching/routine-name routine)
                                       (stretching-rules/minutes (stretching-rules/steps routine prefs)))]
                 [:div.gs-moves
                  (for [{:keys [stretch] :as step} (take 4 (stretching-rules/steps routine prefs))]
                    [:div.gs-move {:replicant/key stretch} (figure/still stretch "")
                      [:b (stretching/stretch-name stretch)]
                     [:span.sub (stretching/dose step)]])]
                 [:p.sub (t "A timer and sounds lead you through, so you can put the phone down.")])))
     (foot (:setup sync) "stretching"
           {:next {:label (t "Suggest routines") :changes [{:step "stretching" :mark "done"}]}}))))

(defn- eating-step [{:keys [data sync]}]
  (let [{:keys [on days] :as d} (get data eating/url)]
    (list
     (head (t "What to eat for your training")
           (t "Each day the app says how much and what fits the training. You log nothing, and there is no calorie target."))
     (when d
       (list
        (eating/settings-card d)
        (when (and on (seq days)) (eating/today-card (first days)))
        (when on
          [:p.sub {:replicant/key "way"}
           (t "The way you eat comes from your athlete file. Tell the coach when it changes.")])))
     (foot (:setup sync) "eating"))))

(defn- cycle-step [{:keys [data sync]}]
  (let [{:keys [cycle_tracking contraception] :as p} (get data settings/profile-url)]
    (list
     (head (t "Follow your cycle?")
           (t "Only if you want to. The coach then takes your symptoms and how you feel into account."))
     (when p
       (ui/card {}
                (if cycle_tracking
                  (list
                   [:div {:replicant/key "on"} (ui/status-pill :ok (t "Cycle tracking is on"))]
                   [:div.lab {:replicant/key "l"} (t "Contraception")]
                   (settings/put-choice
                    contraception [["natural" (t "Natural cycle") {:contraception "natural"}]
                                   ["hormonal" (t "Hormonal contraception") {:contraception "hormonal"}]
                                   ["unspecified" (t "Not specified") {:contraception "unspecified"}]]))
                  [:div {:replicant/key "off"}
                   [:button.btn-ink {:type "button"
                                     :on {:click [[:api "PUT" settings/profile-url {:cycle_tracking true}]]}}
                    (t "Turn on cycle tracking")]])
                [:p.sub (t "Cycle data stays on this computer. When tracking is on, Claude sees your phase and the symptoms you log. You can delete everything in Settings.")]))
     (foot (:setup sync) "cycle"))))

(defn- plan-ready [{:keys [plan current_monday]}]
  (let [{:keys [summary weeks]} (:response plan)]
    (ui/card {:replicant/key "ready"}
             (when summary [:p summary])
             (season/phase-legend weeks)
             (c/echart {:key "setup-season" :class "h240" :option-fn #(season/chart-option weeks current_monday)})
             (season/phase-summary weeks current_monday)
             [:p.sub (t "Next, the coach plans your first two weeks. They wait for your yes on the Plan page.")]
             [:div.gs-buttons [:a.btn-ghost {:href "#/plan"} (t "Open the Plan page")]])))

(defn- plan-knows [{:keys [garmin coros weeks athlete strength marks no_stretching]}]
  [:dl.gs-known
   (known-row (t "Your goal and time") (if athlete (t "In your athlete file") (t "Not told yet")))
   (known-row (t "Your watch") (cond (and garmin weeks) (t "Your last 18 weeks")
                                     garmin             (t "Your last 18 weeks, still loading")
                                     coros              (t "Your rides from Coros")
                                     :else              (t "Not connected")))
   (known-row (t "Strength") (if strength (t "Two sessions a week") (t "Not set up")) (when-not strength "strength"))
   (let [on? (= "done" (:stretching marks))]
     (known-row (t "Stretching") (cond no_stretching (t "Not for me") on? (t "Short routines")
                                       :else (t "Short routines, unless you switch them off"))))])

(defn- plan-step [{:keys [data sync] ui-state :ui}]
  (let [{:keys [athlete claude weeks plan_waits plan_error season_running] :as s} (:setup sync)
        {:keys [status error plan] :as d} (get data season/url)
        {:keys [busy?]} (:setup ui-state)
        ready?   (seq (:weeks (:response plan)))
        running? (or season_running (= "running" status))
        missing  (remove nil? [(when-not claude ["claude" (t "Connect Claude")])
                               (when-not athlete ["you" (t "Tell the coach about yourself")])])]
    (list
     (head (if ready? (t "Your plan is ready") (t "Your training plan"))
           (if ready? (t "This is your season, week by week.")
                      (t "The coach plans with everything you have set up. Check it, then press the button.")))
     (cond
       (nil? d)          nil
       (and ready? (not running?)) (plan-ready d)
       :else
       (ui/card {:replicant/key "create"}
                [:h2.section-title (t "What the coach knows")]
                (plan-knows s)
                (when-let [why (when-not (or running? plan_waits) (or plan_error (when (= "failed" status) error)))]
                  [:div.error (t "Drafting failed: {0}" why)])
                (cond
                  running?
                  (list
                   [:b {:replicant/key "r"} [:span.spinner-inline {:aria-hidden "true"}]
                     (t "The coach is writing your plan…")]
                   [:p.sub {:replicant/key "rs"} (t "This takes a minute or two. Go on meanwhile; you find it here and on the Plan page.")])

                  plan_waits
                  (list
                   [:b {:replicant/key "w"} [:span.spinner-inline {:aria-hidden "true"}]
                    (t "Your plan starts as soon as your last 18 weeks are loaded.")]
                   [:p.sub {:replicant/key "ws"} (t "Go on meanwhile. It is made even if you close this page.")]
                   [:div.gs-buttons {:replicant/key "wb"}
                    [:button.btn-ghost {:type "button" :disabled busy? :on {:click [(answer [{:plan "now"}] nil)]}}
                     (t "Create it now with what is there")]])

                  (seq missing)
                  (list
                   [:p.sub {:replicant/key "m"} (t "First the plan needs:")]
                   [:div.gs-buttons {:replicant/key "mb"}
                    (for [[id label] missing]
                      [:a.btn-ghost {:replicant/key id :href (href id) :on {:click [[:scroll-top]]}} label])])

                  :else
                  [:div.gs-buttons {:replicant/key "go"}
                   [:button.btn-ink {:type "button" :disabled busy? :on {:click [(answer [{:plan "wait"}] nil)]}}
                    (t "Create my plan")]])
                (when-not (or weeks running? plan_waits (seq missing))
                  [:p.sub (t "Your last 18 weeks are still loading. The plan starts by itself when they are there.")])))
     (foot s "plan" {:ready? (or running? plan_waits)}))))

(def ^:private gear-choices
  "[kind use name unit] of what can be added with one tap; the rest is on the Gear page."
  [["shoes" "road" (tk "Road shoes") "km"] ["shoes" "trail" (tk "Trail shoes") "km"]
   ["shoes" "hiking" (tk "Hiking boots") "km"] ["bike" "road" (tk "Road bike") "km"]
   ["bike" "gravel" (tk "Gravel bike") "km"] ["bike" "mtb" (tk "Mountain bike") "km"]
   ["other" "ski" (tk "Skis") "days"]])

(defn- gear-step [{:keys [data sync] ui-state :ui}]
  (let [d      (get data gear/url)
        there  (remove :retired (:gear d))
        chosen (or (get-in ui-state [:setup :gear]) #{})
        bodies (for [[i [kind use label unit]] (map-indexed vector gear-choices) :when (chosen i)]
                 [i
                  {:kind kind :use use :name (t label) :unit unit :km 0
                   ;; the first of its kind gets the new activities
                   :default (and (not-any? #(= kind (:kind %)) there)
                                 (= i (first (filter #(= kind (first (gear-choices %))) (sort chosen)))))}])]
    (list
     (head (t "Bikes and shoes")
           (t "The app counts the kilometres and tells you when a chain or a pair of shoes is due."))
     (when d
       (list
        (when (seq there)
          (ui/card {:replicant/key "there"}
                   [:h2.section-title (t "Your gear")]
                   [:ul.gs-list (for [{:keys [id name kind use]} there]
                                  [:li {:replicant/key id} [:b name]
                                   [:span.sub (some-> (gear-rules/use-label kind use) t)]])]
                   [:div.gs-buttons [:a.btn-ghost {:href "#/gear"} (t "Open the Gear page")]]))
        (ui/card {:replicant/key "add"}
                 [:h2.section-title (t "What do you use?")]
                 [:div.choice
                  (for [[i [_ _ label]] (map-indexed vector gear-choices) :let [on? (contains? chosen i)]]
                    [:button {:replicant/key label :type "button" :class (when on? "on") :aria-pressed (str on?)
                              :on {:click [[:set-in-ui :setup :gear ((if on? disj conj) chosen i)]]}} (t label)])]
                 [:p.sub (t "Names, kilometres so far and parts can wait until you open the Gear page.")]
                 [:div.gs-buttons
                  [:button.btn-ink {:type "button" :disabled (or (empty? chosen) (get-in ui-state [:setup :busy?]))
                                    :on {:click [[:setup-gear (vec bodies)]]}} (t "Add")]])))
     (foot (:setup sync) "gear"))))

(defn- today-step [{:keys [data sync] :as s}]
  (let [{:keys [garmin eating woman cycle]} (:setup sync)
        d (get data today/url)]
    (list
     (head (t "Your Today page") (t "This is what you see first each day. Keep what helps you, hide the rest."))
     (arrange/cards-lists s #(cond (= "eating" %) eating
                                   (= "cycle" %)  (and woman cycle)
                                   ;; before the first data nobody knows what the watch measures
                                   (and garmin (:weeks (:setup sync)) d) (today/listed? d %)
                                   :else true))
     (foot (:setup sync) "today" {:next {:label (t "Continue") :changes [{:step "today" :mark "done"}]}}))))

(defn- gallery [{:keys [sync]}]
  (let [s (:setup sync)]
    (list
     (head (t "Everything else the app can do")
           (t "Nothing to set up here. Open what makes you curious. You find this page again under More."))
     (for [{:keys [title features]} features/groups]
       [:section {:replicant/key title}
        [:h2.gs-group (t title)]
        [:div.gs-gallery
         (for [{:keys [id title sub]} features]
           [:button.gs-feature {:replicant/key id :type "button" :on {:click [[:set-in-ui :setup :feature id]]}}
            [:img {:src (features/picture id) :alt "" :width 720 :height 450 :loading "lazy"}]
            [:span [:b (t title)] [:span.sub (t sub)]]])]])
     [:div.gs-foot {:replicant/key "foot"}
      [:a.btn-ghost {:href (href (setup/neighbour s "features" -1)) :on {:click [[:scroll-top]]}} (t "Back")]
      [:span.sp]
      [:button.btn-ink.gs-go {:type "button"
                              :on {:click [(answer (into [{:step "features" :mark "done"}] (leaving s)) "#/")]}}
       (t "Finish")]])))

(def close-feature [:set-in-ui :setup :feature nil])

(defn- feature-dialog [id]
  (when-let [{:keys [title sub href]} (features/by-id id)]
    [:div.modal-backdrop {:replicant/key "feature" :on {:click [[:backdrop-close close-feature]]}}
     [:div.modal {:role "dialog" :aria-modal "true" :aria-label (t title)}
      [:div.modal-head [:div.lab (t title)]
       [:button.modal-close {:type "button" :aria-label (t "Close") :on {:click [close-feature]}} "×"]]
      [:img.gs-picture {:src (features/picture id) :alt "" :width 720 :height 450}]
      [:p (t sub)]
      [:p.sub (t "The picture shows made-up data.")]
      (when href [:div [:a.btn-ink.inline {:href href} (t "Open")]])]]))

;; ---------------------------------------------------------------------------
;; The frame

(defn- state-label [state] (case state "done" (t "done") "later" (t "Later") "no" (t "Not for me") nil))

(defn- rail [s step]
  [:ol.gs-steps
   (for [[i {:keys [id title]}] (map-indexed vector (setup/shown s))
         :let [state (setup/state-of s id)]]
     [:li {:replicant/key id}
      [:a {:href (href id) :class (remove nil? [state (when (= id step) "on")])
           :aria-current (when (= id step) "step") :on {:click [[:scroll-top] [:set-in-ui :setup :menu? false]]}}
       [:span.gs-dot {:aria-hidden "true"} (if (= "done" state) "✓" (str (inc i)))]
       [:span (t title)
        (when (= "done" state) [:span.visually-hidden (str " " (state-label state))])
        (when (#{"later" "no"} state) [:small (state-label state)])]]])])

(defn view [{:keys [sync route errors flash] ui-state :ui :as s}]
  (let [{:keys [status] :as facts} (:setup sync)
        step   (step-of route)
        shown  (when facts (setup/shown facts))
        n      (inc (count (setup/before facts step)))
        menu?  (get-in ui-state [:setup :menu?])
        leave  [:button.gs-text {:type "button"
                                   :on {:click [(answer (leaving facts) "#/")]}}
                (if (= "open" status) (t "Finish later") (t "Close"))]]
    [:div.gs
     [:header.gs-top
      [:div.gs-brand [:span.logo] "Coach"]
      [:button.gs-menu {:type "button" :aria-expanded (str (boolean menu?))
                        :on {:click [[:set-in-ui :setup :menu? (not menu?)]]}}
       [:b (if-let [{:keys [title]} (setup/by-id step)] (t title) (t "Welcome"))]
       (when (setup/by-id step) [:span.sub (t "Step {0} of {1}" n (count shown))])]
      leave
      [:div.gs-bar [:i {:style {:width (str (if (setup/by-id step) (* 100 (/ n (max 1 (count shown)))) 0) "%")}}]]]
     (when facts
       [:nav.gs-rail {:aria-label (t "Steps of the setup") :class (when menu? "open")}
        (rail facts step) (loading sync)])
     [:main.gs-main {:id "gs-main"}
      (status/view s)
      (when flash [:div.error {:replicant/key "flash"} flash])
      (when-let [e (get-in ui-state [:setup :error])] [:div.error {:replicant/key "error"} e])
      (for [url (urls route sync) :let [e (get errors url)] :when e]
        [:div.error {:replicant/key url} (t "Could not load: {0}" e)])
      (when facts
        (case step
          "welcome"    (welcome s)
          "watch"      (watch s)
          "claude"     (claude s)
          "you"        (you s)
          "strength"   (strength-step s)
          "stretching" (stretching-step s)
          "eating"     (eating-step s)
          "cycle"      (cycle-step s)
          "plan"       (plan-step s)
          "gear"       (gear-step s)
          "today"      (today-step s)
          "features"   (gallery s)
          nil))]
     (feature-dialog (get-in ui-state [:setup :feature]))]))

;; ---------------------------------------------------------------------------
;; What is left, on Today

(defn today-card
  "What is still to set up. An athlete from before the guided setup is also offered the full history, which only loads
  by itself for whoever came through it."
  [{:keys [setup running job]}]
  (when (and setup (not (:hidden setup)))
    (let [left     (setup/left setup)
          history? (and (nil? (:status setup)) (:synced setup) (not (:history setup)))]
      (when (or (seq left) history?)
        [:section.card {:replicant/key "setup"}
         (ui/label-row {:icon :bolt :accent "--blue" :tint "--tint-blue" :soft? true :label (t "Still to set up")
                        :right [:button.gs-text {:type "button" :on {:click [(answer [{:hidden true}] nil)]}}
                                (t "Hide this")]})
         [:ul.gs-left
          (for [{:keys [id todo]} left]
            [:li {:replicant/key id} [:b (t todo)]
             [:a.pill {:href (href id) :aria-label (str (t "Set up") ": " (t todo))} (t "Set up")]])
          (when history?
            [:li {:replicant/key "history"}
             [:span [:b (t "Load your full history")]
              [:span.sub (if (and running (= "history" job))
                           (t "Loading… you can use the dashboard meanwhile.")
                           (t "Everything before the first sync, for the long-term charts and the coach."))]]
             [:button.pill {:type "button" :disabled running :on {:click [[:load-history]]}} (t "Load")]])]
         [:p.sub (t "The setup and all features stay under More.")]]))))
