(ns coach.views.wiki
  "The wiki: its start page (#/wiki), \"How a training is built\" (#/wiki?p=training) and the training principles
  (#/wiki?p=running&s=trail, `s` the section to scroll to). The texts are in coach.wiki.*, the Metrics page is
  coach.views.metrics."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.views.more :as more]
            [coach.views.season :as season]
            [coach.views.structure :as structure]
            [coach.wiki.pages :as pages]
            [coach.wiki.training :as training]))

(def ^:private icons
  "page id -> the icon and colours of its row on the start page"
  {"basics"    [:heart "--red" "--tint-red"]
   "running"   [:sport-run "--blue" "--tint-blue"]
   "cycling"   [:sport-bike "--amber" "--tint-amber"]
   "mountain"  [:sport-hike "--green" "--tint-green"]
   "swimming"  [:sport-swim "--fam-swim" "--chip-swim-bg"]
   "triathlon" [:bolt "--purple" "--tint-purple"]})

(def ^:private grades
  "How sure a rule is, as [colour label]."
  {:a ["--green" (tk "Strong evidence")]
   :b ["--blue" (tk "Some evidence")]
   :c ["--amber" (tk "Coaching practice")]
   :d ["--fam-other" (tk "The app's default")]})

(defn grade-pill [grade]
  (when-let [[color label] (grades grade)]
    (ui/pill color (t label))))

(defn- href [page & [section]]
  (str "#/wiki?p=" page (when section (str "&s=" section))))

(defn- link
  "A link to a page of the app, which opens at its top, or to a website, in a new tab."
  [[label url]]
  [:a (if (str/starts-with? url "http")
        {:replicant/key url :href url :target "_blank" :rel "noopener"}
        {:replicant/key url :href url :on {:click [[:scroll-top]]}})
   (t label)])

(defn- table
  "Rows of cells under `head`; on a phone one block per row, each cell under its column's name."
  [head rows]
  [:table.wiki-table
   [:thead [:tr (for [h head] [:th {:replicant/key h} h])]]
   [:tbody
    (for [[i cells] (map-indexed vector rows)]
      [:tr {:replicant/key i}
       (for [[h cell] (map vector head cells)]
         [:td {:replicant/key h :data-label h} cell])])]])

;; ---------------------------------------------------------------------------
;; The example of "How a training is built"

(defn- season-figure
  "The 16 weeks as touching bars: height by TSS, the phase as colour, recovery weeks hatched."
  []
  (let [weeks training/season
        top   (apply max (map :tss weeks))]
    [:div
     (season/phase-legend weeks)
     [:div.wiki-season {:role "img"
                        :aria-label (str/join ", " (for [[i {:keys [phase tss recovery?]}] (map-indexed vector weeks)]
                                                     (str (t "Week {0}" (inc i)) ": " (t phase) " " tss " TSS"
                                                          (when recovery? (str " (" (t "Recovery week") ")")))))}
      (for [[i {:keys [phase tss recovery?]}] (map-indexed vector weeks)]
        [:div.wiki-week {:replicant/key i}
         [:span.wiki-tss tss]
         [:div.wiki-bar {:class (when recovery? "recovery")
                         :style {:height (str (/ (* 150 tss) top) "px")
                                 :background-color (str "var(" (season/phase-colors phase) ")")}}]
         [:span.wiki-n (inc i)]])]
     [:div.sub.wiki-key [:span.wiki-swatch] (t "Recovery week")]]))

(defn- week-figure []
  (table [(t "Day") (t "Session") (t "Why")]
         (for [{:keys [day session_id duration_min why]} training/week]
           [(ui/long-weekdays (mod (inc day) 7))
            (str (ui/session-names session_id) (when duration_min (str " · " duration_min " min")))
            (t why)])))

(defn- session-figure []
  (let [blocks (mapv #(update % :label t) training/session)]
    [:div.wiki-session (structure/profile blocks) (structure/block-list blocks)]))

(defn- change-text [{:keys [to slot]}]
  (cond to    (ui/session-names to)
        slot  (t "Move the session to the evening")
        :else (t "Train as planned")))

(defn- mornings-figure []
  (table [(t "HRV") (t "Resting heart rate") (t "Sleep") (t "The app suggests")]
         (for [{:keys [hrv_avg rhr sleep_s change]} training/mornings]
           [(str hrv_avg " ms") (str rhr " bpm") (ui/hm sleep_s) (change-text change)])))

(def ^:private figures
  {:season season-figure :week week-figure :session session-figure :mornings mornings-figure})

;; ---------------------------------------------------------------------------
;; An article

(defn- section
  "One section. The one a link pointed to (`target`) is scrolled to when the page opens."
  [target {:keys [id title intro figure items links] rows :table}]
  [:section.card.wiki-section
   (cond-> {:replicant/key id :id (str "s-" id)}
     (= id target) (assoc :replicant/on-mount (ui/scroll-on-mount "start")))
   [:h2.section-title (t title)]
   (when intro [:p (t intro)])
   (when figure ((figures figure)))
   (when (seq items)
     [:ul (for [{:keys [text grade links]} items]
            [:li {:replicant/key text}
             (t text) " " (interpose ", " (map link links)) (when (seq links) " ") (grade-pill grade)])])
   (when rows
     (table (map t (:head rows))
            (for [{:keys [cells grade]} (:rows rows)]
              (conj (mapv t (butlast cells)) (list (t (last cells)) " " (grade-pill grade))))))
   (when (seq links)
     [:p (interpose ", " (map link links))])])

(defn- article
  "A page with its list of sections. `note` stands under the introduction."
  [{:keys [id title intro sections]} target note]
  [:div {:replicant/key (str id "/" target) :style {:display "contents"}}
   [:div.page-head [:div.title (ui/back-link "#/wiki" (t "← Wiki")) [:h1 (t title)]]]
   (ui/card {:class "wiki-section"}
            [:p (t intro)]
            (when note [:p.sub note])
            [:div.pills (ui/jump-pills (for [{:keys [id title]} sections] [(str "s-" id) title]))])
   (map (partial section target) sections)])

;; ---------------------------------------------------------------------------
;; The start page

(defn- principles-card [{:keys [id title sections]}]
  (let [[icon accent tint] (icons id)]
    [:div.wiki-sport {:replicant/key id}
     (ui/icon-chip icon accent tint {:soft? true})
     [:div
      [:b (link [title (href id)])]
      (when-let [disciplines (seq (filter :from sections))]
        [:div.wiki-disciplines
         (interpose " · " (for [d disciplines] (link [(:title d) (href id (:id d))])))])]]))

(defn- start-page []
  [:div {:replicant/key "start" :style {:display "contents"}}
   [:div.page-head [:div.title (ui/back-link) [:h1 (t "Wiki")]]]
   [:div.more-list
    (more/row {:href "#/metrics" :icon :nav-metrics :accent "--purple" :tint "--tint-purple" :click [[:scroll-top]]
               :title (t "Metrics") :sub (t "What each number means and where it comes from")})
    (more/row {:href (href (:id training/page)) :icon :nav-plan :accent "--blue" :tint "--tint-blue"
               :click [[:scroll-top]] :title (t (:title training/page))
               :sub (t "From the goal to the session of the day, with an example")})
    (more/row {:href "#/recipes" :icon :fork :accent "--green" :tint "--tint-green" :click [[:scroll-top]]
               :title (t "Recipes") :sub (t "All of them, with your favourites and those that aren't for you")})]
   [:section.card
    [:h2.section-title (t "Training principles")]
    [:p.sub (t "The rules behind your plans, a page for each sport.")]
    (map principles-card pages/principles)]])

(defn view [{:keys [route]}]
  (let [{:keys [p s]} (:params route)]
    (if (= p (:id training/page))
      (article training/page s nil)
      (if-let [page (some #(when (= p (:id %)) %) pages/principles)]
        (article page s (t "Your own athlete file wins over these pages. They are general and are not medical advice."))
        (start-page)))))
