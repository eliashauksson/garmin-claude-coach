(ns coach.views.arrange
  "The lists behind \"Edit\" on More and on Today (?edit=1): which pages are in the menu, under More or hidden,
  and which cards Today shows, with arrows for their order. The
  rules are in `coach.layout`; every tap is saved at once."
  (:require [coach.i18n :refer [t tk]]
            [coach.layout :as layout]
            [coach.ui :as ui]))

(defn editing? [route] (= "1" (get-in route [:params :edit])))

(defn edit-link "`href`: the page's own with ?edit=1." [href]
  [:a.pill.edit-link {:href href :on {:click [[:scroll-top]]}} (ui/nav-icon :pencil) (t "Edit")])

(defn head [title done-href]
  [:div.page-head
   [:div.title [:h1 title]]
   [:a.btn-ink.inline {:href done-href :on {:click [[:scroll-top]]}} (t "Done editing")]])

(defn dom-id
  "The id of an item's control, which keeps the focus while the item moves (coach.app/arrange!)."
  [part id what]
  (str "arrange-" (name part) "-" id "-" (name what)))

(defn- arrows
  "Up and down, past the neighbour that is on the list: `ids` are the ones shown there."
  [part group ids id title]
  (let [i (count (take-while #(not= id %) ids))]
    (for [[what icon other label] [[:up :chevron-up (when (pos? i) (nth ids (dec i))) (t "Move {0} up" title)]
                                   [:down :chevron-down (nth ids (inc i) nil) (t "Move {0} down" title)]]]
      [:button.arr-move {:replicant/key what :id (dom-id part id what) :aria-label label :title label
                         :disabled (nil? other)
                         :on {:click [[:arrange part :swap group id other what]]}}
       (ui/nav-icon icon)])))

(defn- item [{:keys [id icon accent tint title sub]} & controls]
  [:div.arr-row {:replicant/key (or id "fixed")}
   (ui/icon-chip icon accent tint {:soft? true})
   [:span.more-text [:b (t title)] [:span.sub (t sub)]]
   (into [:span.arr-controls] controls)])

(defn- heading [title sub]
  [:div {:replicant/key title} [:h2.section-title title] (when sub [:div.sub sub])])

(defn- flatten-rows "The rows in lists of lists; a row itself is a vector." [items]
  (mapcat #(if (seq? %) (flatten-rows %) [%]) items))

(defn- rows [empty-text & items]
  [:div.arr-list (or (seq (remove nil? (flatten-rows items))) [:div.arr-row.sub empty-text])])

(defn- reset [part]
  [:div [:button.pill {:on {:click [[:arrange part :reset]]}} (t "Back to the default")]])

(def ^:private by-id
  (into {} (for [[part {:keys [items]}] layout/parts] [part (into {} (map (juxt :id identity)) items)])))

(defn pages-view [{{choice :pages} :layout}]
  (let [groups [[:menu (t "Menu")] [:more (t "More")] [:hidden (t "Hidden")]]
        row    (fn [group id]
                 (let [{:keys [title] :as page} (get-in by-id [:pages id])]
                   (item page
                         (when (not= :hidden group) (arrows :pages group (group choice) id (t title)))
                         [:span.seg.soft {:role "group" :aria-label (t title)}
                          (for [[g label] groups]
                            [:button {:replicant/key g :id (dom-id :pages id g) :class (when (= g group) "on")
                                      :aria-pressed (= g group) :on {:click [[:arrange :pages :put id g g]]}}
                             label])])))]
    [:div {:style {:display "contents"}}
     (head (t "Edit the menu") "#/more")
     (heading (t "In the menu") (t "A phone has room for three pages between Today and More."))
     (rows nil
           (item {:icon :nav-home :accent "--blue" :tint "--tint-blue" :title (tk "Today") :sub (tk "Always first")})
           (for [[i id] (map-indexed vector (:menu choice))]
             (list (when (= i layout/phone-room)
                     [:div.arr-cut.sub {:replicant/key "cut"}
                      (t "On a phone, the pages below are at the top of More.")])
                   (row :menu id))))
     (heading (t "Under More") nil)
     (rows (t "None") (map #(row :more %) (:more choice)))
     (heading (t "Hidden") (t "You can bring them back here at any time."))
     (rows (t "None") (map #(row :hidden %) (:hidden choice)))
     (reset :pages)]))

(defn cards-lists
  "The cards of Today to arrange. `listed?` says of a card if it can ever show for this athlete; the others aren't
  offered."
  [{{choice :cards} :layout} listed?]
  (let [shown  (filterv listed? (:shown choice))
        hidden (filterv listed? (:hidden choice))
        row    (fn [on? id]
                 (let [{:keys [title] :as card} (get-in by-id [:cards id])]
                   (item card
                         (when on? (arrows :cards :shown shown id (t title)))
                         [:button.arr-switch {:id (dom-id :cards id :switch) :role "switch" :aria-checked (str on?)
                                              :aria-label (t "Show {0}" (t title))
                                              :on {:click [[:arrange :cards :put id (if on? :hidden :shown) :switch]]}}
                          [:span]])))]
    [:div {:style {:display "contents"}}
     (heading (t "Shown") nil)
     (rows (t "None") (map #(row true %) shown))
     (heading (t "Not shown") nil)
     (rows (t "None") (map #(row false %) hidden))
     (reset :cards)]))

(defn cards-view [s listed?]
  [:div {:style {:display "contents"}} (head (t "Edit Today") "#/") (cards-lists s listed?)])
