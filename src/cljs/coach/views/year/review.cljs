(ns coach.views.year.review
  "The year in review's card with Claude's review of the year (coach.year-review on the server), written when the
  athlete asks for it."
  (:require [coach.i18n :refer [t]]
            [coach.ui :as ui]
            [coach.views.year.common :refer [headline]]))

(defn- ask-button [year label]
  [:div.story-buttons {:replicant/key "ask"}
   [:button.btn-ink {:type "button" :on {:click [[:api "POST" (str "/api/year/" year "/review") nil]]}} label]])

(defn- written
  "The review's text, whatever has become of a later request."
  [{:keys [paragraphs next_year]}]
  [:div.story-review {:replicant/key "text"}
   (for [[i text] (map-indexed vector paragraphs)]
     [:p.story-text {:replicant/key i} text])
   [:div.story-build {:replicant/key "build"}
    [:div.story-label (t "To build on")]
    [:p.story-text next_year]]])

(defn review-card
  "`review` is {:status :error}, with a text also :paragraphs, :next_year, :written and :stale.
  `refused` is why the last click started nothing (no key, no connection)."
  [{:keys [year review refused]}]
  (let [{:keys [status error paragraphs stale] date :written} review]
    (list
     (headline {:word? true :text (t "Your review")})
     (when paragraphs (written review))
     (when refused [:div.error {:replicant/key "refused"} refused])
     (case status
       "pending" [:div.typing {:replicant/key "pending" :role "status"}
                  [:span.spinner-inline {:aria-hidden "true"}] (t "The coach is writing your review…")]
       "failed"  (list [:div.error {:replicant/key "error"} (t "The review could not be written: {0}" error)]
                       (ask-button year (t "Try again")))
       "done"    (list [:p.story-hint {:replicant/key "written"}
                        (t "Written on {0}." (ui/date-short date))
                        (when stale (str " " (t "Your numbers have changed since.")))]
                       (when stale (ask-button year (t "Write again"))))
       (list [:p.story-hint {:replicant/key "about"}
              (t "Claude reads this year's numbers and writes a short review: what stood out and what to build on.")]
             (ask-button year (t "Write my review")))))))
