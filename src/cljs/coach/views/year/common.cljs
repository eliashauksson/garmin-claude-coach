(ns coach.views.year.common
  "Pieces the cards of the year in review share: how a change, hours and dates read, a card's headline and tiles."
  (:require [coach.i18n :refer [t]]
            [coach.ui :as ui]
            [coach.views.dashboard.common :refer [axis-date]]))

(defn change
  "The change from `before` in whole percent (\"+12 %\"), nil without both."
  [now before]
  (when (and now before (pos? before))
    (str (ui/signed (js/Math.round (* 100 (/ (- now before) before)))) " %")))

(defn count-change
  "The change from `before` as a count (\"+4\"), for numbers too small for percent; nil without it."
  [now before]
  (when before (ui/signed (- now before))))

(defn whole-change
  "The change between two numbers as they are shown, rounded (\"+5\"); nil without `before`."
  [now before]
  (count-change (js/Math.round now) (some-> before js/Math.round)))

(defn hours-text [h] (str (if (< h 10) h (ui/thousands h)) " h"))

(defn height-text [{:keys [ele]}] (when ele (str (ui/thousands ele) " m")))

(defn sessions-text [n]
  (if (= 1 n) (t "1 session") (t "{0} sessions" (ui/thousands n))))

(defn dates-text [{:keys [from to]}]
  (if (= from to) (axis-date from) (str (axis-date from) " – " (axis-date to))))

(defn headline
  "A card's one big thing, with a line over and one under it, and under that
  its `change`. `word?` is for text, which needs a smaller size than a number
  to fit a phone."
  [{:keys [over text under change word?]}]
  [:div.story-top
   (when over [:div.story-over over])
   [:h1.story-head {:class (when word? "word")} text]
   (when under [:div.story-under under])
   (when change [:div.story-change change])])

(defn tile [label value unit change]
  [:div.story-tile {:replicant/key label}
   [:div.story-label label]
   [:div.story-value (ui/thousands value) (when unit [:small unit])]
   (when change [:div.story-change change])])

(defn compared-hint
  "What the changes on a card compare with."
  [{:keys [year in_progress]}]
  [:p.story-hint (if in_progress
                   (t "Compared with the same dates of {0}." (dec year))
                   (t "Compared with {0}." (dec year)))])

(defn family-legend [families]
  (ui/legend (for [{:keys [label color]} families] {:label (t label) :color color})))
