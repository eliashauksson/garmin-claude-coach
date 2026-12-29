(ns coach.views.more
  "The More tab: a list of the pages that aren't daily ones, each with a line
  saying what it holds."
  (:require [coach.i18n :refer [t]]
            [coach.ui :as ui]
            [coach.views.settings :as settings]))

(defn row
  "A large link: an icon, a title and a line saying what is behind it. `click`: actions to run
  besides following the link."
  [{:keys [href icon accent tint title sub click]}]
  [:a.more-row (cond-> {:replicant/key href :href href} click (assoc :on {:click click}))
   (ui/icon-chip icon accent tint {:soft? true})
   [:span.more-text [:b title] [:span.sub sub]]
   [:span.more-chevron {:aria-hidden "true"} "›"]])

(defn view [{:keys [sync instance]}]
  [:div {:style {:display "contents"}}
   [:div.page-head [:div.title [:h1 (t "More")]]]
   (when instance
     (ui/card {} [:div (t "This is {0}'s dashboard." instance)]))
   [:div.more-list
    (row {:href "#/athlete" :icon :heart :accent "--blue" :tint "--tint-blue" :title (t "Athlete")
          :sub (t "Your goal race, availability and history for the coach")})
    (row {:href "#/peaks" :icon :mountain :accent "--green" :tint "--tint-green" :title (t "Peaks")
          :sub (t "The summits you have reached")})
    (row {:href "#/looking-back" :icon :history :accent "--blue" :tint "--tint-blue" :title (t "Looking back")
          :sub (t "Past activities, climbs and routes you repeat, records, and the years")})
    (row {:href "#/strength" :icon :sport-strength :accent "--purple" :tint "--tint-purple" :title (t "Strength")
          :sub (t "Your program, every exercise as a moving figure, and what you lifted")})
    (row {:href "#/gear" :icon :wrench :accent "--amber" :tint "--tint-amber" :title (t "Gear")
          :sub (t "Use of your bikes, shoes, other gear and their parts")})
    (row {:href "#/stretching" :icon :stretch :accent "--fam-swim" :tint "--chip-swim-bg" :title (t "Stretching")
          :sub (t "Short routines for your sport, each stretch shown and explained")})
    (row {:href "#/year" :icon :nav-calendar :accent "--pink" :tint "--chip-ski-bg" :title (t "Year in review")
          :sub (t "Your hours, sports, biggest days and streaks, card by card")})
    (row {:href "#/animations" :icon :play :accent "--amber" :tint "--tint-amber" :title (t "Animations")
          :sub (t "Your routes in motion, for any time frame")})
    (row {:href "#/wiki" :icon :nav-metrics :accent "--purple" :tint "--tint-purple" :title (t "Wiki")
          :sub (t "The numbers, how a training is built and the principles behind it")})
    (row {:href "#/settings" :icon :nav-settings :accent "--text-2" :tint "--surface-2" :title (t "Settings")
          :sub (t "Language, appearance, Garmin, Coros and backups")})
    (when (settings/admin? sync)
      (row {:href "#/settings?tab=claude" :icon :bolt :accent "--amber" :tint "--tint-amber"
            :title (t "Claude & API costs") :sub (t "Models and delivery per task, and what the requests cost")}))]])
