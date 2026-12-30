(ns coach.layout
  "Pure. What the athlete can arrange: which pages are in the menu, under More or hidden, and which cards Today
  shows, each in their own order. `pages` and `cards` are the one list of them, in the default order: a new page or
  card goes in here, and shows for everyone at its default place, also for an athlete who arranged the rest before it
  existed.

  A choice is {:menu [ids] :more [ids] :hidden [ids]} for the pages and {:shown [ids] :hidden [ids]} for the cards,
  kept by the server (coach.layout-data). Today, More and Settings have
  fixed places and aren't in it."
  (:require [coach.i18n :refer [tk]]))

(def pages
  "`:group` is where a page is by default. The id is its route's :page in coach.app. `:was`: the ids of the pages it
  took the place of; it stands where a saved choice has the first of them."
  [{:id "plan" :group :menu :href "#/plan" :icon :nav-plan :accent "--blue" :tint "--tint-blue"
    :title (tk "Plan") :sub (tk "Your week, the calendar and the season")}
   {:id "trends" :group :menu :href "#/trends" :icon :nav-trends :accent "--green" :tint "--tint-green"
    :title (tk "Trends") :sub (tk "Training load, recovery and fitness over time")}
   {:id "map" :group :menu :href "#/map" :icon :nav-map :accent "--green" :tint "--tint-green"
    :title (tk "Map") :sub (tk "Your tracks on one map, and the route builder")}
   {:id "athlete" :group :more :href "#/athlete" :icon :heart :accent "--blue" :tint "--tint-blue"
    :title (tk "Athlete") :sub (tk "Your goal race, availability and history for the coach")}
   {:id "peaks" :group :more :href "#/peaks" :icon :mountain :accent "--green" :tint "--tint-green"
    :title (tk "Peaks") :sub (tk "The summits you have reached")}
   {:id "looking-back" :group :more :href "#/looking-back" :icon :history :accent "--blue" :tint "--tint-blue"
    :title (tk "Looking back") :sub (tk "Past activities, climbs and routes you repeat, records, and the years")}
   {:id "strength-mobility" :was ["strength" "stretching"] :group :more :href "#/strength-mobility"
    :icon :sport-strength :accent "--purple" :tint "--tint-purple"
    :title (tk "Strength & mobility") :sub (tk "Your strength program, stretching routines and the week's goal")}
   {:id "gear" :group :more :href "#/gear" :icon :wrench :accent "--amber" :tint "--tint-amber"
    :title (tk "Gear") :sub (tk "Use of your bikes, shoes, other gear and their parts")}
   {:id "eating" :group :more :href "#/eating" :icon :fork :accent "--green" :tint "--tint-green"
    :title (tk "Eating") :sub (tk "How much and what to eat for your training")}
   {:id "year" :group :more :href "#/year" :icon :nav-calendar :accent "--pink" :tint "--chip-ski-bg"
    :title (tk "Year in review") :sub (tk "Your hours, sports, biggest days and streaks, card by card")}
   {:id "animations" :group :more :href "#/animations" :icon :play :accent "--amber" :tint "--tint-amber"
    :title (tk "Animations") :sub (tk "Your routes in motion, for any time frame")}
   {:id "wiki" :group :more :href "#/wiki" :icon :nav-metrics :accent "--purple" :tint "--tint-purple"
    :title (tk "Wiki") :sub (tk "The numbers, how a training is built and the principles behind it")}])

(def cards
  "`coach.views.today` draws each by its id. `:has`: the optional data it needs (coach.analysis/available)."
  [{:id "takeaway" :group :shown :has :readiness :icon :chat :accent "--blue" :tint "--tint-blue"
    :title (tk "Readiness in a sentence") :sub (tk "At the top of the page by default")}
   {:id "today" :group :shown :icon :bolt :accent "--blue" :tint "--tint-blue"
    :title (tk "Today's training") :sub (tk "The planned session, or tomorrow's")}
   {:id "eating" :group :shown :icon :fork :accent "--green" :tint "--tint-green"
    :title (tk "Eating") :sub (tk "Only while eating suggestions are on")}
   {:id "year" :group :shown :icon :nav-calendar :accent "--pink" :tint "--chip-ski-bg"
    :title (tk "Year in review") :sub (tk "Only in December and January")}
   {:id "cycle" :group :shown :icon :heart :accent "--pink" :tint "--chip-ski-bg"
    :title (tk "Cycle") :sub (tk "Where you are in your cycle")}
   {:id "readiness" :group :shown :has :readiness :icon :bolt :accent "--green" :tint "--tint-green"
    :title (tk "Training readiness") :sub (tk "The score and its six factors")}
   {:id "sleep" :group :shown :has :sleep :icon :moon :accent "--purple" :tint "--tint-purple"
    :title (tk "Sleep score") :sub (tk "Last night")}
   {:id "hrv" :group :shown :has :hrv :icon :pulse :accent "--fam-swim" :tint "--chip-swim-bg"
    :title (tk "Overnight HRV") :sub (tk "Last night, and your normal range")}
   {:id "rhr" :group :shown :has :rhr :icon :heart :accent "--red" :tint "--tint-red"
    :title (tk "Resting heart rate") :sub (tk "Compared with the 7 days before")}
   {:id "bb" :group :shown :has :body_battery :icon :battery :accent "--blue" :tint "--tint-blue"
    :title (tk "Body Battery") :sub (tk "Now, and over the last 14 days")}
   {:id "note" :group :shown :icon :chat :accent "--blue" :tint "--tint-blue"
    :title (tk "Coach's note") :sub (tk "Only for two days after an activity")}
   {:id "feedback" :group :shown :icon :footprints :accent "--purple" :tint "--tint-purple"
    :title (tk "How did it go?") :sub (tk "Only after an activity. Your answers go to the coach.")}
   {:id "gear" :group :shown :icon :wrench :accent "--amber" :tint "--tint-amber"
    :title (tk "Gear") :sub (tk "Only when something is due")}
   {:id "week" :group :shown :icon :pulse :accent "--blue" :tint "--tint-blue"
    :title (tk "This week") :sub (tk "The seven days, hours and training load")}
   {:id "last" :group :shown :icon :mountain :accent "--text" :tint "--surface-2"
    :title (tk "Last activity") :sub (tk "With distance, time and load")}
   {:id "race" :group :hidden :icon :nav-trends :accent "--amber" :tint "--tint-amber"
    :title (tk "Goal race") :sub (tk "Days to go, and Garmin's prediction against your goal")}
   {:id "form" :group :hidden :icon :nav-trends :accent "--green" :tint "--tint-green"
    :title (tk "Fitness and form") :sub (tk "Today's fitness, fatigue, form and ramp rate")}])

(def parts "What can be arranged: its items and the groups they can be in."
  {:pages {:items pages :groups [:menu :more :hidden]}
   :cards {:items cards :groups [:shown :hidden]}})

(def phone-room "How many pages of the menu fit into the bar of a phone, between Today and More." 3)

(defn- place
  "`choice` with the new `item`: in its default group, behind the nearest item before it (`before`, nearest first)
  that is there; in front without one."
  [choice {:keys [id group]} before]
  (update choice group
          (fn [ids]
            (let [prev   (some (set ids) before)
                  [a b]  (if prev (split-at (inc (count (take-while #(not= prev %) ids))) ids) [[] ids])]
              (vec (concat a [id] b))))))

(defn arrange
  "Every item of `part` exactly once, in its group: the athlete's `choice`, without ids that are gone or repeated, and
  with the items it doesn't know at their default place. Anything that isn't a choice counts as none."
  [part choice]
  (let [{:keys [items groups]} (parts part)
        known  (set (map :id items))
        now-is (into {} (for [{:keys [id was]} items, old was] [old id]))
        [kept seen] (reduce (fn [[out seen] g]
                              (let [ids (when (map? choice) (get choice g))
                                    ids (into [] (comp (map #(now-is % %)) (filter known) (remove seen) (distinct))
                                              (when (sequential? ids) ids))]
                                [(assoc out g ids) (into seen ids)]))
                            [{} #{}] groups)]
    (first (reduce (fn [[choice before] {:keys [id] :as item}]
                     [(if (seen id) choice (place choice item before)) (cons id before)])
                   [kept ()] items))))

(defn swap "`ids` with `a` and `b` in each other's place." [ids a b]
  (mapv #(condp = % a b b a %) ids))

(defn put "`choice` with `id` at the end of `group`, or unchanged if it is there already." [choice id group]
  (if (some #{id} (get choice group))
    choice
    (update (update-vals choice (fn [ids] (filterv #(not= id %) ids))) group conj id)))

(defn with-offer
  "The ids of Today's `shown` cards with \"offer\", what always shows (the next block's): behind today's training, and
  behind the eating card if that comes next; without today's training, first."
  [shown]
  (let [[before [today & after]] (split-with #(not= "today" %) shown)
        [eating after]           (split-at (if (= "eating" (first after)) 1 0) after)]
    (if today
      (vec (concat before [today] eating ["offer"] after))
      (into ["offer"] shown))))

(def ^:private tiles #{"sleep" "hrv" "rhr" "bb"})

(defn rows
  "How Today sets out the cards `ids`, in their order: an id has the width of the page. Neighbours among readiness and
  the tiles share a row, [part …], where a part is \"readiness\" or the tiles next to each other, [id …]."
  [ids]
  (mapcat (fn [run]
            (if (some #(or (= "readiness" %) (tiles %)) run)
              [(vec (mapcat #(if (tiles (first %)) [(vec %)] %) (partition-by (comp boolean tiles) run)))]
              run))
          (partition-by #(boolean (or (= "readiness" %) (tiles %))) ids)))

(defn problem
  "Why `choice` can't be saved for `part`, in English; nil when it can."
  [part choice]
  (let [{:keys [items groups]} (parts part)
        ;; a page opened before an update still sends the old ids
        known (into (set (map :id items)) (mapcat :was) items)]
    (cond
      (nil? items)                                 "Unknown part"
      (not (map? choice))                          "Not a choice"
      (not-every? (set groups) (keys choice))      "Unknown group"
      (not-every? sequential? (vals choice))       "Not a list"
      (not-every? known (mapcat val choice))       "Unknown page or card")))
