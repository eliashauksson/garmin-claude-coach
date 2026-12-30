(ns coach.views.strength
  "The Strength page (of Strength & mobility): the next session, the program with its editor, progress, one exercise
  with its moving figure, and a session being written down in the gym or afterwards. Which one is in the address
  (?view=, ?show=)."
  (:require [clojure.string :as str]
            [coach.awake :as awake]
            [coach.exercise-texts :as texts]
            [coach.i18n :refer [t tk]]
            [coach.sound :as sound]
            [coach.strength :as strength]
            [coach.strength-page :as page]
            [coach.strength-session :as session]
            [coach.strength-sports :as sports]
            [coach.ui :as ui]
            [coach.views.figure :as figure]))

(def url page/url)

(defn- act [& args] (into [:strength] args))
(defn- put [k] [:set-in-ui :strength k :event/target-value])

(defn- panel
  "A card; `look` is :top, with the purple edge of strength, a tint, or nil."
  [look & children]
  (into [:section.card.strength-card {:class (case look :top "top" nil nil (str "tint-" (name look)))}] children))

(defn- button [attrs & label]
  (into [:button (merge {:type "button" :replicant/key (first label)} attrs)] label))

;; ---------------------------------------------------------------------------
;; Words

(defn exercise-name [{:keys [exercise name]}] (or name (some-> (:name (texts/texts exercise)) t)))

(defn- number [x] (if (== x (js/Math.round x)) (str (js/Math.round x))
                      (ui/fixed x (if (== (* 10 x) (js/Math.round (* 10 x))) 1 2))))

(defn- kilos [entry kg]
  (if (:each (strength/exercise entry)) (t "{0} kg each" (number kg)) (str (number kg) " kg")))

(defn- amount
  "\"3 × 10 per side · 60 kg\" for an entry and its {:sets :reps :kg}."
  [entry {:keys [sets reps kg]}]
  (let [{:keys [timed sides]} (strength/exercise entry)
        n (str sets " × " reps (when timed " s"))]
    (str/join " · " (remove nil? [(if sides (t "{0} per side" n) n) (when (and kg (pos? kg)) (kilos entry kg))]))))

(defn- set-text "\"10 × 60 kg\"." [entry {:keys [reps kg]}]
  (str reps (when (:timed (strength/exercise entry)) " s") (when (and kg (pos? kg)) (str " × " (number kg) " kg"))))

(defn sets-text
  "All sets in short: \"10, 10, 9 × 60 kg\", or one by one where the weight changed."
  [entry sets]
  (if (apply = (map :kg sets))
    (str (str/join ", " (map :reps sets)) (subs (set-text entry (first sets)) (count (str (:reps (first sets))))))
    (str/join ", " (map #(set-text entry %) sets))))

(def ^:private phase-names
  {"learn" (tk "learn, lighter") "heavy1" (tk "heavy") "heavy2" (tk "heaviest") "keep" (tk "keep, once a week")})

(def ^:private change-tags {"up" (tk "one step up") "less" (tk "5% less") "phase" (tk "new phase")
                            "find" (tk "find your weight") "pause" (tk "the same again after a break")
                            "back" (tk "lighter after a long break")})

(defn- why [sport {:keys [why exercise]}]
  (some-> (or why (some (fn [[id _ _ w]] (when (= id exercise) w))
                        (mapcat (sports/of (keyword sport)) strength/letters))) t))

(defn- letter-title [l] (t "Session {0}" (name l)))

;; ---------------------------------------------------------------------------
;; Parts

(defn- thumb [{:keys [exercise] :as e}]
  (if (strength/own? e)
    [:span.fig-still.none {:replicant/key "none" :aria-hidden "true"}]
    [:a.strength-thumb {:replicant/key "thumb" :href (str "#/strength?show=" exercise)
                        :aria-label (t "Show {0}" (exercise-name e))}
     (figure/still exercise "")]))

(defn- weeks-card [{:keys [weeks phases equipment goal_name goal_date week]}]
  (let [here (when week (:id (strength/phase-of phases week)))]
    (panel nil
             [:h2.fig-h (if goal_date (t "{0} weeks, up to your goal" weeks) (t "A block of {0} weeks" weeks))]
             (when goal_date [:p.sub (str/join " · " (remove str/blank? [goal_name (ui/date-long goal_date)]))])
             [:div.strength-weeks
              (for [{:keys [id from to]} phases
                    :let [reps (strength/reps-in equipment (map #(update % :id keyword) phases) from)]]
                [:div {:replicant/key from :class (when (and week (= id here) (<= from week to)) "on")}
                 [:small (if (= from to) (t "Week {0}" from) (t "Weeks {0} to {1}" from to))]
                 [:b (if reps (str (if (= "keep" id) 2 3) " × " reps) (if (= "keep" id) (t "2 sets") (t "3 sets")))]
                 [:small (if (and week (<= from week to)) (t "you are here") (t (phase-names id)))]])]
             [:p.sub (if (= "none" equipment)
                       (t "Without weights, the repetitions grow instead. The last weeks before a goal keep the strength with one session a week.")
                       (t "The big leg exercises get heavier with fewer repetitions. Close to a goal, one session a week keeps the strength while your legs stay fresh, and the last 10 days are without heavy leg work."))])))

(defn- warnings [list]
  (for [w list] [:p.strength-warning {:replicant/key w} (t w)]))

(defn- entry-row [sport e right & below]
  [:div.strength-row {:replicant/key (str (:exercise e) (:name e))}
   (thumb e)
   [:div [:b (exercise-name e)] [:span.num right]
    (when-let [w (when sport (why sport e))] [:p.sub w])
    below]])

;; ---------------------------------------------------------------------------
;; The editor of a program

(defn- options [current equipment sessions-entries move]
  (let [free  (remove (set (map :exercise sessions-entries)) (strength/offered equipment))
        same  (filter #(= move (:move (strength/exercises %))) free)
        other (remove (set same) free)
        opt   (fn [id] [:option {:replicant/key id :value id} (exercise-name {:exercise id})])]
    (list [:option {:replicant/key "" :value "" :selected true} current]
          (when (seq same) [:optgroup {:replicant/key "same" :label (t "The same movement")} (map opt same)])
          [:optgroup {:replicant/key "other" :label (if (seq same) (t "Others") (t "Exercises"))} (map opt other)])))

(defn- stepper [label value minus plus]
  [:div.strength-stepper {:replicant/key label}
   [:small label]
   [:div (button {:aria-label (t "{0}: less" label) :on {:click [minus]}} "−") [:output.num value]
    (button {:aria-label (t "{0}: more" label) :on {:click [plus]}} "+")]])

(defn- entry-editor [id equipment entries letter i e]
  (let [change (fn [what & v] (into (act :edit id what letter i) v))
        shown  (if (and (:target e) (not (:changed e))) (:target e) e)
        {:keys [heavy timed move]} (strength/exercise e)
        weighs (session/weighs? e equipment)]
    [:div.strength-edit {:replicant/key "edit"}
     [:div.strength-steppers
      (stepper (t "Sets") (:sets e) (change :sets -1) (change :sets 1))
      (when-not (and heavy weighs)
        (stepper (if timed (t "Seconds") (t "Repetitions")) (:reps shown)
                 (change :reps (if timed -5 -1)) (change :reps (if timed 5 1))))
      (when weighs
        [:label.strength-kg {:replicant/key "kg"}
         [:small (if (:each (strength/exercise e)) (t "Kg each") (t "Weight in kg"))]
         [:input {:type "text" :inputmode "decimal" :value (if (:kg shown) (number (:kg shown)) "")
                  :placeholder (t "open")
                  :on {:change [(change :kg :event/target-value)]}}]])]
     (when (and heavy weighs) [:p.sub (t "The repetitions follow the weeks of the program.")])
     [:div.strength-buttons
      (button {:class "btn-ghost" :aria-pressed (str (boolean (:pin e))) :on {:click [(change :pin)]}} (t "Always in"))
      (when (pos? i) (button {:class "btn-ghost" :on {:click [(change :up)]}} (t "Move up")))
      (when (> (count entries) 1) (button {:class "btn-ghost" :on {:click [(change :remove)]}} (t "Remove")))]
     [:select {:replicant/key (str "swap" (:exercise e)) :aria-label (t "Swap for")
               :on {:change [(change :swap :event/target-value)]}}
      (options (t "Swap for…") equipment entries move)]]))

(defn- adder [id equipment entries letter {:keys [adding own-name]}]
  (if (= adding letter)
    [:div.strength-edit {:replicant/key "adder"}
     [:select {:aria-label (t "Exercise") :on {:change [(act :edit id :add letter nil :event/target-value)]}}
      (options (t "From the list…") equipment entries nil)]
     [:label.sub {:for "strength-own"} (t "or one of your own")]
     [:div.strength-buttons
      [:input.note {:id "strength-own" :type "text" :maxlength (:name strength/limits) :value (or own-name "")
                    :placeholder (t "Name of the exercise") :on {:input [(put :own-name)]}}]
      (button {:class "btn-ghost" :disabled (str/blank? own-name) :on {:click [(act :edit id :own letter)]}} (t "Add"))
      (button {:class "btn-ghost" :on {:click [[:set-in-ui :strength :adding nil]]}} (t "Cancel"))]]
    (button {:class "btn-ghost" :on {:click [[:set-in-ui :strength :adding letter]]}} (t "Add an exercise"))))

(defn- editor
  "Both sessions of `program`, to be changed. `live-entries`: those of the running program with their targets."
  [{:keys [id equipment] :as program} sport live-entries {:keys [edit draft busy? error] :as u}]
  (let [mine?     (= id (:id draft))
        equipment (or (when mine? (:equipment draft)) equipment)
        sessions  (if mine? (:sessions draft) (or live-entries (:sessions program)))]
    (list
     (for [letter strength/letters :let [entries (get sessions letter)]]
       (panel :top
                [:h2.fig-h (letter-title letter) " " [:span.sub (t "about {0} min" (strength/minutes entries))]]
                (map-indexed
                 (fn [i e]
                   (let [open? (= edit [letter i])]
                     (entry-row sport e (amount e (assoc (if (and (:target e) (not (:changed e))) (:target e) e)
                                                         :sets (:sets e)))
                                (when (:pin e) [:span.strength-tag {:replicant/key "pin"} (t "always in")])
                                (when open? (entry-editor id equipment entries letter i e))
                                (button {:class "link block" :aria-expanded (str open?)
                                         :on {:click [[:set-in-ui :strength :edit (when-not open? [letter i])]]}}
                                        (if open? (t "Done") (t "Edit"))))))
                 entries)
                (adder id equipment entries letter u)))
     (panel nil
              [:label.strength-field [:span (t "Equipment")]
               [:select {:on {:change [(act :equipment id :event/target-value)]}}
                (for [[v label] strength/equipments]
                  [:option {:replicant/key v :value v :selected (= v equipment)} (t label)])]]
              (warnings (strength/warnings sessions equipment)))
     (when mine?
       [:div.strength-save {:replicant/key "save"}
        (if-let [e (or error (strength/error sessions))] [:p.error e] [:p (t "You have changes that aren't saved.")])
        [:div.strength-buttons
         (button {:class "btn-ink" :disabled (or busy? (some? (strength/error sessions))) :on {:click [(act :save)]}} (t "Save"))
         (button {:class "btn-ghost" :on {:click [(act :undo)]}} (t "Undo"))]]))))

;; ---------------------------------------------------------------------------
;; Asking for a program or a change

(defn- wish-field [{:keys [wish]} label placeholder]
  [:label.strength-field {:replicant/key "wish"} [:span label]
   [:textarea {:rows 3 :maxlength 1000 :placeholder placeholder :value (or wish "") :on {:input [(put :wish)]}}]])

(defn- setup-card [{:keys [equipment busy? error] :as u} {:keys [goal]} claude? title]
  (let [equipment (or equipment "gym")]
    (panel :top
             [:h2.fig-h title]
             [:p (if (:date goal)
                   (t "Two sessions, A and B, that stay the same until your goal. Only repetitions and weight change. You approve or edit every exercise before anything counts.")
                   (t "Two sessions, A and B, that stay the same for 12 weeks. Only repetitions and weight change. You approve or edit every exercise before anything counts."))]
             [:label.strength-field [:span (t "What can you train with?")]
              [:select {:on {:change [(put :equipment)]}}
               (for [[v label] strength/equipments]
                 [:option {:replicant/key v :value v :selected (= v equipment)} (t label)])]]
             (when claude?
               (wish-field u (t "Anything the coach should know? (optional)")
                           (t "For example: my knee hurts in deep squats, I have 30 minutes, I want pull-ups in it")))
             (when error [:p.error error])
             (when claude?
               (button {:class "btn-ink" :disabled busy? :on {:click [(act :ask equipment)]}}
                       (t "Let Claude build a program")))
             (button {:class (if claude? "btn-ghost" "btn-ink") :disabled busy? :on {:click [(act :suggest equipment)]}}
                     (t "Start from the app's suggestion"))
             [:p.sub (if claude?
                       (t "Claude looks at your goal, your history and your words, which costs a few cents. The app's suggestion is the usual program for your sport and free.")
                       (t "The app's suggestion is the usual program for your sport."))])))

(defn- science-card [sport]
  (panel nil [:h2.fig-h (t "Why these exercises")] [:p.sub (t (:science (sports/of (keyword sport))))]))

(defn- waiting-card [{:keys [id]}]
  (panel :top
           [:h2.fig-h [:span.spinner] " " (t "Claude is working on your program")]
           [:p (t "This takes about a minute. You can leave the page.")]
           (button {:class "btn-ghost" :on {:click [(act :drop id)]}} (t "Cancel"))))

(defn- failed-card [{:keys [id error]}]
  (panel :top
           [:h2.fig-h (t "That didn't work")] [:p.error error]
           (button {:class "btn-ghost" :on {:click [(act :drop id)]}} (t "OK"))))

(defn- decide [id accept-label {:keys [busy? error draft]}]
  [:div.strength-buttons {:replicant/key "decide"}
   (when error [:p.error error])
   (button {:class "btn-ink big" :disabled (or busy?
                                               (and (= id (:id draft)) (some? (strength/error (:sessions draft)))))
            :on {:click [(act :accept id)]}} accept-label)
   (button {:class "btn-ghost" :disabled busy? :on {:click [(act :drop id)]}} (t "Turn it down"))])

(defn- proposal-view [{:keys [proposal sport]} u]
  (list
   [:p {:replicant/key "intro"} (t "This is a proposal. Nothing counts until you accept it. Change what you like first.")]
   (when-let [r (:reply proposal)] (panel nil [:h2.fig-h (t "What Claude says")] [:p r]))
   (editor proposal sport nil u)
   (weeks-card proposal)
   (decide (:id proposal) (t "Accept the program") u)
   (science-card sport)))

(defn- change-view
  "Claude's change of the running program: what is new, changed and gone."
  [{:keys [proposal today sport]} u]
  (panel :top
           [:h2.fig-h (t "Claude's suggestion")]
           [:p (:reply proposal)]
           (for [letter strength/letters
                 :let [before (get today letter) after (get-in proposal [:sessions letter])
                       was    (fn [e] (some #(when (strength/same-exercise? e %) %) before))]]
             [:div {:replicant/key letter}
              [:h3 (letter-title letter)]
              (for [e after
                    :let [b (was e) handmade? (and b (:set_at e) (not= (:set_at e) (:set_at b)))
                          shown (if (or (nil? b) handmade?) e (assoc (:target b) :sets (:sets e)))]]
                (entry-row sport e (amount e shown)
                           (cond (nil? b) [:span.strength-tag.new {:replicant/key "new"} (t "new")]
                                 (or handmade? (not= (:sets b) (:sets e)))
                                 [:span.strength-tag {:replicant/key "changed"} (t "changed")])))
              (when-let [gone (seq (remove (fn [b] (some #(strength/same-exercise? b %) after)) before))]
                [:p.sub (t "Taken out: {0}" (str/join ", " (map exercise-name gone)))])])
           (warnings (:warnings proposal))
           (decide (:id proposal) (t "Accept the change") u)))

(defn- ask-card [{:keys [busy? wish error] :as u} claude?]
  (when claude?
    (panel nil
             [:h2.fig-h (t "Ask Claude for a change")]
             (wish-field u (t "In your own words")
                         (t "For example: I only have 30 minutes, or: more for going downhill"))
             (when error [:p.error error])
             (button {:class "btn-ink" :disabled (or busy? (str/blank? wish)) :on {:click [(act :change)]}} (t "Ask Claude"))
             [:p.sub (t "You see the change first and accept it or not.")])))

;; ---------------------------------------------------------------------------
;; The tabs

(defn- tabs [current]
  [:nav.seg.strength-tabs {:replicant/key "tabs" :aria-label (t "Strength")}
   (for [[v label] [[nil (t "Next session")] ["program" (t "Program")] ["progress" (t "Progress")]]]
     [:a {:replicant/key (str v) :href (str "#/strength" (when v (str "?view=" v))) :class (when (= v current) "on")
          :aria-current (when (= v current) "page")} label])])

(defn- new-weeks-card [{:keys [id new_weeks]}]
  (when-let [{:keys [weeks over goal_date goal_name]} new_weeks]
    (panel :amber
             [:p (cond over      (t "The weeks of this program are over. The same exercises can go on for {0} more weeks." weeks)
                       goal_date (t "Your goal has changed: {0}, {1}. The program would then have {2} weeks."
                                    goal_name (ui/date-short goal_date) weeks)
                       :else     (t "Your goal has no date any more. The program would then be a block of {0} weeks." weeks))]
             (button {:class "btn-ink" :on {:click [(act :weeks id)]}} (if over (t "Go on") (t "Fit the weeks"))))))

(defn- next-view [{:keys [program today planned next]} {:keys [live] :as u}]
  (let [letter  (keyword (or (:session u) next))
        entries (get today letter)
        on      (some #(when (= (name letter) (:session %)) (:date %)) planned)
        rests   (filter :rest entries)
        all     (remove :rest entries)
        brief   (strength/short-version entries)
        short?  (boolean (and (:short? u) (> (count all) (count brief))))
        doing   (if short? brief all)]
    (list
     (when live
       (panel :purple
                [:p [:b (t "Session {0} is still open." (:session live))] " " (t "What you wrote down is kept.")]
                [:div.strength-buttons
                 [:a.btn-ink.inline {:href (str "#/strength?view=" (if (:after? live) "after" "gym"))} (t "Go on")]
                 (button {:class "btn-ghost" :on {:click [(act :throw-away)]}} (t "Throw away"))]))
     (new-weeks-card program)
     (panel :top
              [:div.strength-head
               [:div [:h2.fig-h (letter-title letter)]
                [:div.sub (str/join " · " (remove nil? [(when on (ui/date-long on))
                                                        (t "about {0} min" (strength/minutes doing))
                                                        (t "Week {0} of {1}" (:week program) (:weeks program))]))]]
               (ui/seg (name letter) [["A" "A"] ["B" "B"]] [:set-in-ui :strength :session] {:soft? true})]
              (when-not on [:p.sub (t "It isn't in your week plan yet. The coach places it with the next plan; you can also do it any day.")])
              (when (> (count all) (count brief))
                (ui/seg short? [[false (t "Full, about {0} min" (strength/minutes all))]
                                [true (t "Short, about {0} min" (strength/minutes brief))]]
                        [:set-in-ui :strength :short?] {:soft? true}))
              (for [{:keys [target] :as e} doing]
                (entry-row nil e (amount e target)
                           (when-let [tag (change-tags (:change target))]
                             [:span.strength-tag {:replicant/key "tag" :class (when (= "up" (:change target)) "new")}
                              (t tag)])
                           (when-let [l (:last e)]
                             [:p.sub.num {:replicant/key "last"} (t "Last time: {0}" (sets-text e (:sets l)))])))
              (when (seq rests)
                [:p.sub (t "Left out until your goal, so that your legs are fresh: {0}"
                           (str/join ", " (map exercise-name rests)))])
              (when short?
                [:p.sub (t "Left out today, and unchanged next time: {0}"
                           (str/join ", " (map exercise-name (drop (count brief) all))))])
              (when-not live
                (list (button {:class "btn-ink big" :disabled (empty? doing)
                               :on {:click [(act :begin letter false short?)]}} (t "Start in the gym"))
                      (button {:class "btn-ghost big" :disabled (empty? doing)
                               :on {:click [(act :begin letter true short?)]}}
                              (t "Write it down afterwards")))))
     (weeks-card program)
     (when (= 1 (:per_week program))
       [:p.sub {:replicant/key "once"} (t "One session this week is enough. A and B take turns.")]))))

(defn- program-view [{:keys [program today sport proposal]} {:keys [draft] :as u} claude?]
  (list
   (case (:status proposal)
     "writing"  (waiting-card proposal)
     "failed"   (failed-card proposal)
     "proposed" (when (:change proposal) (change-view {:proposal proposal :today today :sport sport} u))
     nil)
   ;; accepting a change replaces the sessions, so an edit made meanwhile would get lost
   (when-not (and (:change proposal) (#{"writing" "proposed"} (:status proposal)))
     (editor program sport today u))
   (when-not proposal (ask-card (cond-> u (:id draft) (dissoc :error)) claude?))
   (weeks-card program)
   (science-card sport)
   (panel nil
            [:h2.fig-h (t "Another program")]
            [:p.sub (t "For a new season or other equipment. This one stays until you accept a new one.")]
            [:div.strength-buttons
             [:a.btn-ghost {:href "#/strength?view=new"} (t "Start a new program")]
             (button {:class "btn-ghost danger" :on {:click [(act :end (:id program))]}} (t "End this program"))])))

;; ---------------------------------------------------------------------------
;; Progress

(defn- chart [{:keys [points] :as e}]
  (let [k     (if (some :kg points) :kg :reps)
        pts   (filterv k points)
        vs    (map k pts)
        step  (or (:step (strength/exercise e)) 2)
        lo    (- (apply min vs) step) hi (+ (apply max vs) (/ step 2))
        days  (map #(.getTime (ui/parse-date (:date %))) pts)
        d0    (first days) span (max 1 (- (last days) d0))
        x     (fn [d] (if (= 1 (count pts)) 160 (+ 14 (* 292 (/ (- d d0) span)))))
        y     (fn [v] (- 72 (* 50 (/ (- v lo) (- hi lo)))))
        text  #(if (= :kg k) (kilos e %) (str % (if (:timed (strength/exercise e)) " s" " ×")))]
    (panel nil
             [:h2.fig-h (exercise-name e)]
             [:svg.strength-chart {:viewBox "0 0 380 96" :role "img"
                                   :aria-label (t "{0}: from {1} to {2}" (exercise-name e) (text (first vs))
                                                  (text (last vs)))}
              [:line {:x1 8 :x2 330 :y1 76 :y2 76}]
              [:polyline {:points (str/join " " (map #(str (x %1) "," (y %2)) days vs))}]
              (map-indexed (fn [i [d v]] [:circle {:replicant/key i :cx (x d) :cy (y v) :r 4}]) (map vector days vs))
              [:text {:x 8 :y 92} (ui/date-short (:date (first pts)))]
              (when (> (count pts) 1) [:text {:x 330 :y 92 :text-anchor "end"} (ui/date-short (:date (last pts)))])
              (when (> (count pts) 1) [:text {:x 8 :y (- (y (first vs)) 9)} (number (first vs))])
              [:text.now {:x (+ (x (last days)) 9) :y (+ (y (last vs)) 5)} (number (last vs))]]
             [:p.sub.num (t "Latest: {0}" (text (last vs)))])))

(defn- log-row [{:keys [id date session exercises] :as l}]
  [:div.strength-log-row {:replicant/key id}
   [:div [:b (ui/date-long date)] (when session (str " · " (t "Session {0}" session)))
    [:div.sub.num (str/join " · " (for [x exercises] (str (exercise-name x) " " (sets-text x (:sets x)))))]]
   [:div.strength-buttons
    (button {:class "link" :on {:click [(act :correct l)]}} (t "Correct"))
    (button {:class "link" :on {:click [(act :delete-log id)]}} (t "Delete"))]])

(defn- progress-view [{:keys [progress logs]}]
  (if (empty? logs)
    (panel nil [:p (t "Nothing logged yet. After your first session you see your weights here.")])
    (list
     [:p.sub {:replicant/key "intro"} (t "For each exercise, the weight you held for all planned repetitions; without weight, the repetitions.")]
     [:div.strength-charts {:replicant/key "charts"}
      (for [e progress] [:div {:replicant/key (exercise-name e)} (chart e)])]
     (panel nil [:h2.fig-h (t "What you did")] (map log-row logs)))))

;; ---------------------------------------------------------------------------
;; One exercise

(defn- exercise-view [id {:keys [fig]}]
  (let [d (texts/texts id)
        m (some #(when (= (:mistake fig) (:id %)) %) (:mistakes d))]
    (list
     [:div {:replicant/key "back"} [:button.link-back {:on {:click [[:back]]}} (t "← Back")]]
     (if-not d
       [:div.empty (t "This exercise isn't in the list.")]
       (list
        [:h1 {:replicant/key "h"} (t (:name d))]
        [:p.sub {:replicant/key "works"} (t "Trains: {0}" (t (:works d)))]
        [:div {:replicant/key id}
         (figure/stage (merge fig {:move id :label (t (:name d)) :mistake-label (some-> m :what t)}))
         (figure/controls fig [:strength :fig])]
        (figure/notes d (:mistake fig) (fn [mid] [[:set-in-ui :strength :fig :mistake mid] [:scroll-to-stage]])))))))

;; ---------------------------------------------------------------------------
;; In the gym

(defn- screen-on
  "Keeps the phone's screen on while it is drawn, where the browser can."
  []
  [:span {:replicant/key "screen-on" :hidden true
          :replicant/on-render
          (fn [{:replicant/keys [life-cycle remember memory]}]
            (case life-cycle
              :replicant.life-cycle/mount (remember (awake/keep!))
              :replicant.life-cycle/unmount (when memory (memory))
              nil))}])

(defn- clock
  "Counts the rest down by itself; the page isn't drawn again for it. At its end the phone sounds and shakes, once, and
  not when that was a while ago."
  [until]
  [:output.num {:replicant/key until :role "timer"
                :replicant/on-render
                (fn [{:replicant/keys [life-cycle node remember memory]}]
                  (case life-cycle
                    :replicant.life-cycle/mount
                    (let [resting? (atom (< (js/Date.now) until))
                          show  (fn [] (let [s (js/Math.ceil (/ (- until (js/Date.now)) 1000))]
                                         (set! (.-textContent node) (if (pos? s) (ui/hms s) (t "Go!")))
                                         (when (and @resting? (not (pos? s)))
                                           (reset! resting? false)
                                           (when (> s -5)
                                             (sound/play! :rest)
                                             (when (.-vibrate js/navigator) (.vibrate js/navigator 200))))))]
                      (show)
                      (remember (js/setInterval show 1000)))
                    :replicant.life-cycle/unmount (js/clearInterval memory)
                    nil))}])

(defn- how-many-left [left action]
  [:div {:replicant/key "left"} [:p.sub (t "How many more could you have done?")]
   [:div.strength-left
    (for [[n label] [[0 "0"] [1 "1"] [2 "2"] [3 "3"] [4 "4+"]]]
      (button {:aria-pressed (str (= n left)) :on {:click [(action n)]}} label))]])

(defn- today-card
  "Another exercise for today, or none; the program stays. Only while nothing of it is done."
  [live it]
  (let [ids (page/swaps live)]
    (panel nil
           [:h2.fig-h (t "Only today")]
           (if-let [was (:for it)]
             (list [:p.sub (t "In place of {0}. Your program stays as it is." (exercise-name was))]
                   (button {:class "btn-ghost" :on {:click [(act :live :swap-back) [:set-in-ui :strength :fig nil]]}}
                           (t "Do {0} after all" (exercise-name was))))
             [:p.sub (t "Machine taken, or something hurts? Your program stays as it is.")])
           (when (seq ids)
             [:select {:replicant/key (str "today" (:exercise it)) :aria-label (t "Swap for today")
                       :on {:change [(act :swap-today :event/target-value)]}}
              [:option {:value "" :selected true} (t "Swap for the same movement…")]
              (for [id ids] [:option {:replicant/key id :value id} (exercise-name {:exercise id})])])
           (button {:class "btn-ghost" :on {:click [(act :live :skip) [:set-in-ui :strength :fig nil] [:scroll-top]]}}
                   (t "Skip today")))))

(defn- warm-up-line [live it]
  (when-let [sets (session/warm-up live)]
    [:p.strength-warm-up.num {:replicant/key "warm-up"}
     [:b (t "Warm up first")] " " (str/join ", " (map #(set-text it %) sets))
     [:span.sub " " (t "You don't log these.")]]))

(defn- gym-view [{:keys [live fig error]}]
  (let [{:keys [i items now rest-until equipment]} live
        {:keys [plan sets skip?] :as it} (session/item live)
        {:keys [step timed sides each]} (strength/exercise it)
        weighs (session/weighs? it equipment)
        over?  (>= (count sets) (:sets plan))
        last?  (= i (dec (count items)))
        d      (when-not skip? (texts/texts (:exercise it)))
        m      (some #(when (= (:mistake fig) (:id %)) %) (:mistakes d))
        live*  (fn [& args] (apply act :live args))
        reps-label (if timed (t "Seconds") (t "Repetitions"))]
    (list
     [:div.strength-head {:replicant/key "head"}
      [:a.back {:href "#/strength"} (t "← Leave, keep what I did")]
      (screen-on)
      (sound/button)
      [:span.sub (t "{0} of {1}" (inc i) (count items))]]
     [:div.strength-bar {:replicant/key "bar" :role "img"
                         :aria-label (t "{0}% done" (js/Math.round (* 100 (session/progress live))))}
      [:i {:style {:width (str (* 100 (session/progress live)) "%")}}]]
     [:h1 {:replicant/key "h"} (exercise-name it)]
     [:p.num {:replicant/key "plan"} [:b (amount it plan)]
      (when-let [l (:last it)] [:span.sub (str " " (t "Last time: {0}" (sets-text it (:sets l))))])]
     (when-not skip? (warm-up-line live it))
     (when (and weighs step (nil? (:kg plan)) (not skip?))
       [:p.sub {:replicant/key "find"} (t "Find your weight: start light, and add until about 2 more repetitions would have been possible.")])
     (when rest-until
       [:div.strength-rest {:replicant/key "rest"} [:span (t "Rest")] (clock rest-until)
        (button {:on {:click [(live* :longer)]}} (t "+30 s")) (button {:on {:click [(live* :go-on)]}} (t "Go on"))])
     (when d
       [:div {:replicant/key (str "fig" i (:exercise it))}
        (figure/stage (merge fig {:move (:exercise it) :label (exercise-name it) :mistake-label (some-> m :what t)
                                  :height 200}))])
     (if skip?
       (panel nil
              [:h2.fig-h (t "Left out today")] [:p.sub (t "Next time it is as it was.")]
              (button {:class "btn-ghost" :on {:click [(live* :unskip)]}} (t "Do it after all")))
       (panel nil
              [:h2.fig-h (if over? (t "All sets done") (t "Set {0} of {1}" (inc (count sets)) (:sets plan)))]
              [:div.strength-steppers.big
               (stepper (if sides (t "{0} per side" reps-label) reps-label) (:reps now) (live* :nudge :reps -1)
                        (live* :nudge :reps 1))
               (when weighs
                 (stepper (if each (t "Kg each") (t "Weight in kg")) (if (:kg now) (number (:kg now)) "–")
                          (live* :nudge :kg -1) (live* :nudge :kg 1)))]
              (when (and weighs step)
                (how-many-left (:left now) #(live* :left %)))
              (button {:class (if over? "btn-ghost big" "btn-ink big") :replicant/key "done"
                       :disabled (not (pos? (or (:reps now) 0)))
                       :on {:click [(act :set-done)]}}
                      (if over? (t "One more set") (t "Set done")))
              [:div.strength-sets.num {:replicant/key "sets"}
               (map-indexed (fn [j s] [:button
                                       {:replicant/key j :type "button" :aria-label (t "Correct set {0}" (inc j))
                                                :on {:click [(live* :take-back j)]}} (str "✓ " (set-text it s))]) sets)
               (for [j (range (count sets) (:sets plan))] [:span {:replicant/key j} (set-text it plan)])]
              (when (seq sets) [:p.sub (t "Tap a set to correct it.")])))
     (when error [:p.error {:replicant/key "error"} error])
     [:div.strength-buttons.wide {:replicant/key "nav"}
      (button {:class "btn-ghost big" :disabled (zero? i)
               :on {:click [(live* :goto (dec i)) [:set-in-ui :strength :fig nil] [:scroll-top]]}}
              (t "Previous"))
      (if last?
        (button {:class "btn-ink big" :on {:click [(act :finish) [:scroll-top]]}} (t "Finish"))
        (button {:class (if (or over? skip?) "btn-ink big" "btn-ghost big")
                 :on {:click [(live* :goto (inc i)) [:set-in-ui :strength :fig nil] [:scroll-top]]}}
                 (t "Next exercise")))]
     (when-not (or skip? (seq sets)) (today-card live it))
     (when d
       (list [:div {:replicant/key "controls"} (figure/controls fig [:strength :fig])]
             (figure/notes d (:mistake fig) (fn [mid]
                                              [[:set-in-ui :strength :fig :mistake mid] [:scroll-to-stage]])))))))

;; ---------------------------------------------------------------------------
;; Afterwards

(defn- after-view [{:keys [live error]}]
  (let [{:keys [items date again? equipment]} live]
    (list
     [:div {:replicant/key "back"} [:a.back {:href "#/strength"} (t "← Back")]]
     [:h1 {:replicant/key "h"} (if again? (t "Correct the log") (t "What did you do?"))]
     (when-not again?
       [:p.sub {:replicant/key "hint"} (t "Everything is filled in as planned. Change what was different, and empty a set you left out.")])
     [:label.strength-field {:replicant/key "day"} [:span (t "Day")]
      [:input {:type "date" :value date :max (ui/iso-today) :on {:change [(act :day :event/target-value)]}}]]
     (map-indexed
      (fn [i {:keys [sets] :as it}]
        (let [{:keys [timed each step]} (strength/exercise it) weighs (session/weighs? it equipment)]
          [:section.card.strength-card {:replicant/key i}
           [:h2.fig-h (exercise-name it)]
           [:div.strength-log {:class (when-not weighs "no-kg")}
            [:span] [:span.sub (if timed (t "Seconds") (t "Repetitions"))]
            (when weighs [:span.sub (if each (t "Kg each") (t "Weight in kg"))])
            (map-indexed
             (fn [j {:keys [reps kg]}]
               (let [field (fn [k v mode label]
                             [:input.num {:type "text" :inputmode mode :value (str v) :aria-label label
                                          :on {:input [(act :live :write i j k :event/target-value)]}}])]
                 (list [:span (t "Set {0}" (inc j))]
                       (field :reps reps "numeric" (t "Repetitions, set {0}" (inc j)))
                       (when weighs (field :kg kg "decimal" (t "Weight, set {0}" (inc j)))))))
             sets)]
           (button {:class "link" :on {:click [(act :live :add-set i)]}} (t "Another set"))
           (when (and weighs step (seq sets)) (how-many-left (:left (peek sets)) #(act :live :left-after i %)))]))
      items)
     (when error [:p.error {:replicant/key "error"} error])
     (button {:class "btn-ink big" :replicant/key "save" :on {:click [(act :finish) [:scroll-top]]}} (t "Save"))
     (button {:class "btn-ghost big" :replicant/key "throw" :on {:click [(act :throw-away)]}} (t "Throw away")))))

(defn- next-text [e {:keys [reps change] :as target}]
  (let [timed (:timed (strength/exercise e))
        value (if (:kg target) (kilos e (:kg target)) (if timed (t "{0} seconds" reps) (t "{0} repetitions" reps)))]
    (case change
      :up     (t "{0}: you did everything as planned." value)
      :close  (t "{0} again: all done, but close to your limit." value)
      :missed (t "{0} again, until every set works." value)
      :less   (t "{0}: a little less, as it didn't work twice in a row." value)
      ;; an exercise of the athlete's own may well be counted in seconds
      :top    (if (strength/own? e) value (t "{0} again. You are at the top: time for a harder exercise." value))
      value)))

(defn- saved-view [{:keys [saved]}]
  (let [{:keys [session sets kg next]} saved]
    (list
     [:h1 {:replicant/key "h"} (t "Saved")]
     (panel :top
              [:h2.fig-h (str/join " · " (remove nil? [(when session (t "Session {0}" session)) (t "{0} sets" sets)
                                                       (when (pos? kg) (t "{0} kg moved" (ui/thousands kg)))]))]
              [:p.sub (t "If your watch recorded the session too, both become one entry: heart rate and time from the watch, exercises and weights from here.")])
     (when (seq next)
       (panel nil [:h2.fig-h (t "Next time")]
                (for [{:keys [target] :as e} next]
                  [:div {:replicant/key (exercise-name e)} [:b (exercise-name e)]
                   [:p.sub (if target (next-text e target) (t "Left out. It stays as it was."))]])))
     [:a.btn-ink.inline.big {:replicant/key "done" :href "#/strength"} (t "Done")])))

(defn- outbox-card [{:keys [outbox]}]
  (when (seq outbox)
    (panel :amber
             (for [[id {:keys [date error]}] outbox]
               [:div {:replicant/key id}
                [:p (if error (t "The log of {0} could not be saved: {1}" (ui/date-short date) error)
                        (t "The log of {0} waits for a connection. It is kept on this device and sent by itself." (ui/date-short date)))]
                (when error
                  [:div.strength-buttons
                   (button {:class "btn-ink" :on {:click [(act :correct-waiting id)]}} (t "Correct"))
                   (button {:class "btn-ghost" :on {:click [(act :send-again id)]}} (t "Try again"))
                   (button {:class "btn-ghost" :on {:click [(act :drop-waiting id)]}} (t "Delete"))])]))))

;; ---------------------------------------------------------------------------

(defn- pages
  "The page without an exercise or an open session."
  [v {:keys [program proposal] :as d} u claude?]
  (let [new? (and proposal (not (:change proposal)))]
    (cond
      (and new? (or (nil? program) (= v "new")))
      (case (:status proposal)
        "writing" (waiting-card proposal)
        "failed"  (failed-card proposal)
        (proposal-view d u))

      (or (nil? program) (= v "new"))
      (list (setup-card u d claude? (if program (t "A new program") (t "Your strength program")))
            (when program [:a.back {:replicant/key "back" :href "#/strength?view=program"} (t "← Back")])
            (science-card (:sport d))
            ;; what was logged stays within reach without a program
            (when (and (nil? program) (seq (:logs d))) (progress-view d)))

      :else
      (let [v (#{"program" "progress"} v)]
        (list (tabs v)
              (when new?
                (panel :purple
                         [:p (t "A new program waits for your decision.")]
                         [:a.btn-ink.inline {:href "#/strength?view=new"} (t "Look at it")]))
              (when (and (nil? v) proposal (:change proposal))
                (panel :purple
                         [:p (if (= "writing" (:status proposal)) (t "Claude is working on your program")
                                 (t "Claude's suggestion waits for your decision."))]
                         [:a.btn-ink.inline {:href "#/strength?view=program"} (t "Look at it")]))
              (case v
                "program"  (program-view d u claude?)
                "progress" (progress-view d)
                (next-view d u)))))))

(defn view [{:keys [data errors sync route ui]}]
  (let [d (get data url)
        u (:strength ui)
        {:keys [show view]} (:params route)
        live (:live u)]
    [:div.strength-page {:replicant/key "strength"}
     (cond
       show                                (exercise-view show u)
       (and (= view "gym") live)           (gym-view u)
       (and (= view "after") live)         (after-view u)
       (and (= view "saved") (:saved u))   (list (saved-view u) (outbox-card u))
       :else
       (list
        (ui/back-link "#/strength-mobility" (t "← Strength & mobility"))
        [:div.page-head {:replicant/key "head"} [:div.title [:h1 (t "Strength")]]]
        (when-let [e (get errors url)] [:div.error {:replicant/key "error"} (t "Could not load: {0}" e)])
        (outbox-card u)
        ;; without a connection the open session is still there
        (if d
          (pages view d u (not (false? (get-in sync [:setup :claude]))))
          (when live [:a.btn-ink.inline {:replicant/key "live"
                                         :href (str "#/strength?view=" (if (:after? live) "after" "gym"))}
                      (t "Go on")]))))]))
