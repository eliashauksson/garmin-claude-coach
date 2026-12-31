(ns coach.views.athlete
  "Athlete page: a summary of athlete.md, creating or
  editing it as a chat with Claude, in a plain text editor or by uploading
  a file, and delete / restore with backups."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.views.eating :as eating]
            [coach.views.interview :as interview]))

(def url "/api/athlete")

(defn- when-text [iso]
  (let [d (js/Date. iso)]
    (str (ui/day-month d) " "
         (.padStart (str (.getHours d)) 2 "0") ":" (.padStart (str (.getMinutes d)) 2 "0"))))

(def action-label {"edit" (tk "before an edit") "upload" (tk "before an upload") "delete" (tk "deleted")
                   "restore" (tk "before a restore")})

(defn- days-until [iso]
  (when (re-matches #"\d{4}-\d{2}-\d{2}" (str iso))
    (js/Math.round (/ (- (ui/parse-date iso) (ui/parse-date (ui/iso-today))) 86400000))))

(defn- main-sport-chip
  "The main sport as the chip activities have. \"mountain\" is no activity type, so it has its own."
  [sport]
  (if (= "mountain" sport)
    [:span.chip.hike (ui/sport-icon (ui/family-by-id :hike) 13) (t "Mountain sports")]
    (ui/sport-chip sport)))

(defn- overview
  "Race countdown (or that they train without a date) as the hero figure, the key numbers as stat tiles, the focus line.
  The summary's own texts are written by Claude (in the language set when it was made)."
  [{:keys [race race_date ongoing race_detail sport athlete stats focus]}]
  (let [days (days-until race_date)]
    [:div.athlete-overview
     [:div.ao-top
      [:div.ao-race
       [:div.ao-eyebrow (str/join " · " (remove str/blank? [race (ui/date-long race_date)]))]
       (cond
         (and days (pos? days)) [:div.big.md days [:small (if (= 1 days) (t "day to go") (t "days to go"))]]
         (= 0 days)             [:div.big.md (t "Race day")]
         (and ongoing (nil? days)) [:div.big.md (t "Ongoing training")])
       (when-not (str/blank? race_detail) [:div.sub race_detail])]
      (when (seq stats)
        [:div.ao-stats
         (for [{:keys [label value]} stats]
           [:div.ao-stat {:replicant/key label}
            [:div.stat-label label]
            [:div.stat-value value]])])]
     (when-not (every? str/blank? [focus sport athlete])
       [:div.ao-foot
        (when-not (str/blank? focus) [:span.ao-focus [:b (t "Focus")] focus])
        ;; what the coach plans for; an overview from before it had the sport shows none until it is written anew
        (when-not (str/blank? sport) (main-sport-chip sport))
        (when-not (str/blank? athlete) [:span.sub athlete])])]))

(defn summary-block [{:keys [summary summarising summary_error]} busy?]
  (cond
    (map? summary) (overview summary)
    (or summarising busy?) [:div.athlete-chat [:div.typing [:span.spinner] (t "Claude is writing a summary…")]]
    :else [:div.plan-footer
           [:span.sub (if summary_error (t "The summary failed: {0}" summary_error) (t "No summary yet."))]
           [:button.pill {:on {:click [[:athlete-summary]]}} (t "Try again")]]))

(defn- chat-block [{:keys [proposal cost] :as chat}]
  [:div.athlete-chat
   (ui/chat-thread chat)
   (when proposal
     [:div.athlete-proposal
      [:b (t "Proposed changes")]
      (for [[i {:keys [old_text new_text]}] (map-indexed vector (:edits proposal))]
        [:div.change {:replicant/key i}
         (when (seq old_text) [:del old_text])
         [:ins (if (and (empty? old_text) (> (count new_text) 600))
                 (str (subs new_text 0 600) "…")
                 new_text)]])
      [:div.plan-footer
       [:button.btn-ink {:on {:click [[:api "PUT" url {:content (:content proposal) :summary (:summary proposal)}]
                                      [:set-ui :athlete nil]]}}
        (t "Apply changes")]
       [:span.sub (t "Nothing changes until you apply. The current version is backed up.")]]])
   [:div.plan-footer
    (ui/chat-input chat {:ui-path [:athlete :chat] :placeholder (t "e.g. My LTHR is now 176 bpm")
                         :send [:athlete-chat-send] :on-key [:athlete-chat-key]})
    [:button.pill {:on {:click [[:set-ui :athlete nil]]}} (t "Close")]]
   (when cost [:div.sub (t "This chat so far: about CHF {0}" (.toFixed cost 3))])])

(defn- backups-block [{:keys [backups]}]
  (when (seq backups)
    [:details.athlete-backups
     [:summary (t "Backups ({0})" (count backups))]
     (for [{:keys [id at action]} backups]
       [:div.plan-footer {:replicant/key id}
        [:span (str (when-text at) " · " (t (action-label action action)))]
        ;; an open chat is about another text, an interview about none
        [:button.pill {:on {:click [[:api "POST" (str url "/restore") {:id id}] [:set-ui :athlete nil]]}}
         (t "Restore")]])
     [:div.sub (t "Restoring backs up the current version first. The newest 3 backups are kept.")]]))

(defn- upload-button []
  ;; a label around a hidden file input: clicking it opens the file picker
  [:label.pill.upload
   (t "Upload file")
   [:input.visually-hidden {:type "file" :accept ".md,.markdown,.txt,text/markdown,text/plain"
                            :on {:change [[:athlete-upload]]}}]])

(defn- upload-block
  "Preview of the picked file, then Use / Cancel. Nothing is saved before that."
  [{:keys [name content error]} exists?]
  (if error
    [:div.plan-footer [:span.error error] [:button.pill {:on {:click [[:set-in-ui :athlete :upload nil]]}} (t "OK")]]
    [:div.athlete-proposal
     [:b (t "Upload {0}" name)]
     [:div.change [:ins (if (> (count content) 600) (str (subs content 0 600) "…") content)]]
     [:div.sub (str (t "{0} lines · {1} characters." (ui/thousands (count (str/split-lines content)))
                       (ui/thousands (count content)))
                    " "
                    (when exists?
                      (str (t "This replaces the current athlete information; the current version is kept as a backup.")
                           " "))
                    (t "Claude then writes the summary. To reshape the file, use Edit with Claude afterwards."))]
     [:div.plan-footer
      [:button.btn-ink {:on {:click [[:api "PUT" url {:content content :source "upload"}] [:set-ui :athlete nil]]}}
       (if exists? (t "Replace with this file") (t "Use this file"))]
      [:button.pill {:on {:click [[:set-in-ui :athlete :upload nil]]}} (t "Cancel")]]]))

(defn- editor-block
  "The whole of athlete.md in a text area. Nothing is saved until Save."
  [{:keys [text original]} exists?]
  (let [changed? (not= (str/trim (or text "")) (str/trim (or original "")))]
    [:div.athlete-editor
     [:textarea.athlete-text {:value (or text "") :spellcheck false
                              :rows (min 40 (max 12 (inc (count (str/split-lines (or text ""))))))
                              :placeholder (t "Write about yourself as an athlete: your goal race and date, training history, heart rate zones, injuries, how many days a week you can train…")
                              :on {:input [[:set-in-ui :athlete :editor :text :event/target-value]]}}]
     [:div.plan-footer
      [:button.btn-ink {:disabled (or (not changed?) (str/blank? text))
                        :on {:click [[:api "PUT" url {:content text}] [:set-ui :athlete nil]]}}
       (t "Save")]
      ;; only the editor: the interview may be under way
      [:button.pill {:on {:click [[:set-in-ui :athlete :editor nil]]}} (t "Cancel")]
      [:span.sub (str (t "{0} lines · {1} characters." (ui/thousands (count (str/split-lines (or text ""))))
                         (ui/thousands (count (or text ""))))
                      " "
                      (when exists? (str (t "The current version is backed up.") " "))
                      (t "Claude then writes the summary."))]]]))

(defn card
  "`sync` is the polled /api/sync state: what a new install still needs (:setup). `claude-href`: where Claude is
  connected, for the interview."
  [{:keys [exists] :as athlete} ui-state sync & [claude-href]]
  (let [{:keys [chat editor confirm-delete? summarising? upload ready?]} ui-state
        open? (or (and exists (some? chat)) (some? editor))]
    (ui/card {}
             (ui/label-row {:icon :heart :accent "--blue" :tint "--tint-blue" :soft? true :label (t "Athlete")
                            :right (when-not open?
                                     [:span.plan-actions
                                      ;; without a file the interview is open already
                                      (when exists
                                        [:button.btn-ink {:on {:click [[:set-in-ui :athlete :chat {:messages []}]]}}
                                         (t "Edit with Claude")])
                                      [:button.pill {:on {:click [[:set-in-ui :athlete :editor
                                                                   {:text (:content athlete)
                                                                    :original (:content athlete)}]]}}
                                       (if exists (t "Edit file") (t "Write file"))]
                                      (upload-button)
                                      (when exists
                                        [:button.pill {:on {:click [[:set-in-ui :athlete :confirm-delete? true]]}}
                                         (t "Delete")])])})
             (when exists (summary-block athlete summarising?))
             (when (and exists ready? (not open?)) (interview/ready-block ui-state sync))
             (when upload (upload-block upload exists))
             (when confirm-delete?
               [:div.banner.critical
                [:span.icon "!"]
                [:div
                 [:div [:b (t "Delete the athlete information?")]]
                 [:div.sub (t "The coach can't plan until you add it again. A backup is kept, so you can restore it.")]
                 [:div.plan-footer
                  [:button.btn-ink {:on {:click [[:api "DELETE" url nil] [:set-ui :athlete nil]]}} (t "Yes, delete")]
                  [:button.pill {:on {:click [[:set-in-ui :athlete :confirm-delete? false]]}} (t "Cancel")]]]])
             (cond
               exists                    (when chat (chat-block chat))
               (not (or editor upload)) (interview/block chat sync claude-href))
             (when editor (editor-block editor exists))
             (backups-block athlete))))

(defn view [{:keys [data errors sync] ui-state :ui}]
  (let [a (get data url)]
    [:div {:style {:display "contents"}}
     [:div.page-head [:div.title (ui/back-link) [:h1 (t "Athlete")]]]
     (when-let [e (get errors url)] [:div.error (t "Could not load: {0}" e)])
     (when a (card a (:athlete ui-state) sync))
     ;; from the overview, so only once Claude has written it
     (when (and (:exists a) (map? (:summary a)) (:eats a))
       (eating/way-card (:eats a) (when-not (or (get-in ui-state [:athlete :chat]) (get-in ui-state [:athlete :editor]))
                                    [:button.pill {:on {:click [[:set-in-ui :athlete :chat {:messages []}]]}}
                                     (t "Change")])))]))
