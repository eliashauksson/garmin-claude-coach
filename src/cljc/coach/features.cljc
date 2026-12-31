(ns coach.features
  "Pure. What the app can do, as the gallery at the end of the guided setup shows it: every page of coach.layout, and
  what is easily missed on them. `:pages`: the pages an entry stands for. The pictures
  (resources/public/img/features/<id>.jpg) show made-up data."
  (:require [coach.i18n :refer [tk]]))

(def groups
  [{:title (tk "Every day")
    :features
    [{:id "today" :href "#/" :title (tk "Today")
      :sub (tk "Your readiness, sleep and recovery with today's training. Ask the coach anything from here.")}
     {:id "swim-session" :pages ["plan"] :href "#/plan" :title (tk "Each session in detail")
      :sub (tk "Warm-up, intervals and paces. Send it to your watch with one tap.")}
     {:id "strength" :pages ["strength-mobility"] :href "#/strength" :title (tk "Strength in the gym")
      :sub (tk "Every exercise shown, your sets written down, weights that grow with you.")}
     {:id "stretching" :pages ["strength-mobility"] :href "#/stretching" :title (tk "Guided stretching")
      :sub (tk "A figure shows each stretch. A timer and sounds lead you through.")}
     {:id "eating" :pages ["eating"] :href "#/eating" :title (tk "What to eat")
      :sub (tk "Meals and recipes for the day's training, and fuel for long sessions.")}]}
   {:title (tk "Your plan")
    :features
    [{:id "plan-week" :pages ["plan"] :href "#/plan" :title (tk "Weeks and calendar")
      :sub (tk "Two weeks ahead. Move sessions, add your own, or ask for changes.")}
     {:id "plan-season" :pages ["plan"] :href "#/plan?view=season" :title (tk "The whole season")
      :sub (tk "Every week up to your goal, and what you really did.")}
     {:id "trends" :pages ["trends"] :href "#/trends" :title (tk "Trends")
      :sub (tk "Training load, recovery and fitness over months and years.")}
     {:id "onboarding" :pages ["athlete"] :href "#/athlete" :title (tk "Your athlete file")
      :sub (tk "What the coach knows about you. Change it in a chat, or write it yourself.")}]}
   {:title (tk "Maps and mountains")
    :features
    [{:id "map-3d" :pages ["map"] :href "#/map" :title (tk "Your map in 3D")
      :sub (tk "All your tracks on one map.")}
     {:id "route" :pages ["map"] :href "#/map/routes" :title (tk "Route builder")
      :sub (tk "Draw a route or get a loop: to new places, over peaks, for road, gravel, hiking or trails. Share it or send it to your watch.")}
     {:id "peaks" :pages ["peaks"] :href "#/peaks" :title (tk "Peaks")
      :sub (tk "The summits you have reached, found from your tracks.")}]}
   {:title (tk "Looking back")
    :features
    [{:id "looking-back" :pages ["looking-back"] :href "#/looking-back" :title (tk "Climbs, laps and records")
      :sub (tk "The same climb or route over the years, side by side.")}
     {:id "year" :pages ["year"] :href "#/year" :title (tk "Year in review")
      :sub (tk "Your year in cards you can share.")}
     {:id "animations" :pages ["animations"] :href "#/animations" :title (tk "Animations")
      :sub (tk "All your routes in motion, also as a video.")}
     {:id "flyover" :title (tk "Flyover")
      :sub (tk "Fly along one activity and save the video. You find it on every activity with a track.")}]}
   {:title (tk "Good to know")
    :features
    [{:id "gear" :pages ["gear"] :href "#/gear" :title (tk "Gear")
      :sub (tk "Wear of bikes, shoes and their parts, and when to replace them.")}
     {:id "wiki" :pages ["wiki"] :href "#/wiki" :title (tk "Wiki")
      :sub (tk "What each number means, and why the coach plans as it does.")}
     {:id "arrange" :href "#/more?edit=1" :title (tk "Make it yours")
      :sub (tk "Choose the pages of the menu and the cards on Today.")}]}])

(def by-id (into {} (for [g groups, f (:features g)] [(:id f) f])))

(defn picture [id] (str "/img/features/" id ".jpg"))
