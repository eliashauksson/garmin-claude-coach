(ns coach.views.more
  "The More tab: a list of the pages that aren't in the menu, each with a line
  saying what it holds. The athlete arranges them (coach.layout, coach.views.arrange)."
  (:require [coach.i18n :refer [t]]
            [coach.layout :as layout]
            [coach.ui :as ui]
            [coach.views.arrange :as arrange]
            [coach.views.settings :as settings]))

(defn row
  "A large link: an icon, a title and a line saying what is behind it. `click`: actions to run
  besides following the link."
  [{:keys [href icon accent tint title sub click]}]
  [:a.more-row (cond-> {:replicant/key href :href href} click (assoc :on {:click click}))
   (ui/icon-chip icon accent tint {:soft? true})
   [:span.more-text [:b title] [:span.sub sub]]
   [:span.more-chevron {:aria-hidden "true"} "›"]])

(defn- page-row [id]
  (let [{:keys [title sub] :as page} (first (filter #(= id (:id %)) layout/pages))]
    (row (assoc page :title (t title) :sub (t sub)))))

(defn view [{:keys [sync instance route] {{:keys [menu more]} :pages} :layout :as s}]
  (if (arrange/editing? route)
    (arrange/pages-view s)
    [:div {:style {:display "contents"}}
     [:div.page-head [:div.title [:h1 (t "More")]] (arrange/edit-link "#/more?edit=1")]
     (when instance
       (ui/card {} [:div (t "This is {0}'s dashboard." instance)]))
     [:div.more-list
      ;; the pages of the menu that a phone's bar has no room for
      (when-let [ids (seq (drop layout/phone-room menu))]
        [:div.more-list.phone-only {:replicant/key "menu"} (map page-row ids)])
      (map page-row more)
      (row {:href "#/setup" :icon :bolt :accent "--blue" :tint "--tint-blue" :title (t "Setup and features")
            :sub (t "Go through the setup again, and see everything the app can do")})
      (row {:href "#/settings" :icon :nav-settings :accent "--text-2" :tint "--surface-2" :title (t "Settings")
            :sub (t "Language, appearance, Garmin, Coros and backups")})
      (when (settings/admin? sync)
        (row {:href "#/settings?tab=claude" :icon :bolt :accent "--amber" :tint "--tint-amber"
              :title (t "Claude & API costs")
              :sub (t "Models and delivery per task, and what the requests cost")}))]]))
