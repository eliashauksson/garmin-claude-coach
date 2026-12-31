(ns coach.views.interview
  "The first interview on the Athlete page, for an athlete without a file (coach.interview on the server): the chat with
  answers to tap, the file Claude proposes, and what comes after it was saved. The conversation lives in
  [:ui :athlete :chat], without the fixed first question, which the server adds too."
  (:require [coach.first-question :as first-question]
            [coach.i18n :refer [t]]
            [coach.ui :as ui]))

(defn- sync-hint
  "Before the first sync: `text`, what it is good for."
  [{:keys [setup]} text]
  (when (false? (:synced setup)) [:div.sub {:replicant/key "sync"} text]))

(defn- proposal-block
  "The whole file as it would be saved, also after Claude changed only a line of it."
  [{:keys [proposal saving? busy?]}]
  [:div.athlete-proposal {:replicant/key "proposal"}
   [:b (t "Your athlete file")]
   [:div.change (:content proposal)]
   [:div.plan-footer
    [:button.btn-ink {:disabled (or saving? busy?) :on {:click [[:use-proposal]]}} (t "Use this file")]
    [:span.sub (t "Nothing is saved until you use this file. To change something, write it in the chat.")]]])

(defn- no-key [{:keys [admin admin_name]} claude-href]
  [:div.empty
   (t "No athlete information yet; the coach can't plan without it. Add it in a chat with Claude, or upload a file you already have (Markdown or plain text).")
   " "
   (if (false? admin)
     (t "Ask {0} to add the Claude key." (or admin_name (t "the main athlete")))
     [:a {:href (or claude-href "#/settings")} (t "How to connect")])])

(defn block
  "The interview. `chat` is nil until the first answer; `sync` the polled /api/sync state."
  [{:keys [messages proposal cost] :as chat} {:keys [setup] :as sync} & [claude-href]]
  (if (false? (:claude setup))
    (no-key sync claude-href)
    [:div.athlete-chat
     (sync-hint sync (t "Once your watch is synced, the coach knows your recent training and can ask better questions."))
     (ui/chat-thread (cond-> (update chat :messages #(into [{:role "assistant" :text (t first-question/question)}] %))
                       (empty? messages) (assoc :suggestions (map t first-question/answers)))
                     [:athlete-chat-say])
     (when proposal (proposal-block chat))
     [:div.plan-footer {:replicant/key "input"}
      (ui/chat-input chat {:ui-path [:athlete :chat] :placeholder (t "Your answer…")
                           :send [:athlete-chat-send] :on-key [:athlete-chat-key]})]
     (when cost [:div.sub {:replicant/key "cost"} (t "This chat so far: about CHF {0}" (.toFixed cost 3))])]))

(defn- history-offer
  "Until the weeks a season plan builds on are loaded: one made now would know four weeks only."
  [{:keys [setup running job]}]
  (when (and (:synced setup) (not (:weeks setup)))
    (if (and running (= "history" job))
      [:div.sub (t "Your history is loading. Wait until it is done before you create the season plan, or older weeks will be missing.")]
      (list
       [:div.sub (t "Only the last 4 weeks are loaded so far. Load your full history first, or the season plan will build on those alone.")]
       [:div.plan-footer
        [:button.pill {:disabled running :on {:click [[:load-history]]}} (t "Load full history")]]))))

(defn ready-block
  "Once the proposed file is saved: on to the season plan, on the athlete's click. One that exists already (the athlete
  had a file before) is only linked, as drafting would replace it."
  [{:keys [drafting? error]} {:keys [setup] :as sync}]
  [:div.athlete-proposal
   [:b (t "Your file is ready")]
   (if (:season setup)
     [:a {:href "#/plan?view=season"} (t "Open the season plan")]
     (list
      (sync-hint sync (t "Sync your watch before you create the season plan, so that it builds on your recent training."))
      (history-offer sync)
      [:div.plan-footer
       [:button.btn-ink {:disabled drafting? :on {:click [[:first-season]]}} (t "Create season plan")]]))
   (when error [:div.error error])])
