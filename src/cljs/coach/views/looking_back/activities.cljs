(ns coach.views.looking-back.activities
  "Looking back › Activities: finding an old one again, and what was done a year ago this week. The search is in the
  address, so the way back from an activity leads to the same list."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.views.looking-back.parts :as parts]))

(def ^:private page-size 15)

(def ^:private filters "The search's fields in the address." [:q :family :when :km :up :sort :n])

(defn- between
  "The dates a choice of :when means: the last 90 days or a year."
  [w]
  (cond (= "90" w)                     {:from (ui/days-ago 90)}
        (re-matches #"\d{4}" (str w))  {:from (str w "-01-01") :to (str w "-12-31")}))

(defn url [{:keys [q family km up sort n] w :when}]
  (let [params (merge {:q q :family family :km km :up up :sort sort :n n} (between w))]
    (str "/api/looking-back/activities?"
         (str/join "&" (for [[k v] params :when (not (str/blank? (str v)))]
                       (str (name k) "=" (js/encodeURIComponent v)))))))

(defonce ^:private shown (atom nil)) ; the last answer, so that the list stays while the next one is on its way

(defn answer [data params]
  (if-let [d (get data (url params))] (reset! shown d) @shown))

(defn- marked
  "The text with the parts that match a searched word marked."
  [text q]
  (let [words (remove str/blank? (str/split (str/trim (or q "")) #"\s+"))]
    (if (or (empty? words) (str/blank? text))
      text
      (let [escaped (map #(str/replace % #"[.*+?^${}()|\[\]\\]" "\\$&") words)
            parts   (.split text (js/RegExp. (str "(" (str/join "|" escaped) ")") "i"))]
        (into [:span] (map-indexed (fn [i part] (if (odd? i) [:mark part] part)) parts))))))

(defn- row [{:keys [id name date sport distance_m moving_s duration_s elev_gain_m avg_hr note track]} q]
  (let [family (cljs.core/name (:id (ui/family sport)))]
    [:a.look-row {:replicant/key id :href (str "#/activities/" id)}
     (parts/thumbnail track family)
     [:span.look-text
      [:b (marked name q)]
      [:span.sub (ui/sport-label sport) " · " (ui/date-long date)]
      (when-not (str/blank? note) [:span.sub "“" (marked note q) "”"])]
     [:span.look-nums
      (when-let [d (ui/distance sport distance_m)] [:span d])
      [:span (ui/hms (or moving_s duration_s))]
      (when (and elev_gain_m (pos? elev_gain_m)) [:span (t "{0} m up" (ui/thousands elev_gain_m))])
      (when avg_hr [:span.narrow-hide (str (js/Math.round avg_hr) " bpm")])]]))

(defn- select [k label value options]
  [:label.look-field label
   [:select {:value (or value "") :on {:change [[:replace-params {k :event/target-value :n nil}]]}}
    (for [[v text] options]
      [:option {:replicant/key v :value v :selected (= (str v) (str (or value "")))} text])]])

(def ^:private quick
  "Searches to tap."
  [[(tk "Runs over 20 km") {:family "run" :km "20"}]
   [(tk "Over 1,000 m of climbing") {:up "1000"}]
   [(tk "Longest rides") {:family "bike" :sort "km"}]
   [(tk "Notes about pain") {:q (tk "pain")}]])

(defn view [{:keys [data route]}]
  (let [{:keys [q family km up sort] w :when :as params} (:params route)
        d       (answer data params)
        no-more #(zipmap filters (repeat nil))
        search? (some #(not (str/blank? (str (get params %)))) [:q :family :when :km :up])]
    (list
     [:div {:replicant/key "find"}
      (ui/card {}
               [:div.look-find
                [:label.look-field.wide (t "Search names and your notes")
                 [:input {:type "search" :value (or q "") :placeholder (t "For example a place, headwind, knee")
                          :on {:input [[:replace-params {:q :event/target-value :n nil}]]}}]]
                (select :family (t "Sport") family
                        (cons ["" (t "All sports")]
                              (for [f ui/families :when (some #{(cljs.core/name (:id f))} (:families d))]
                                [(cljs.core/name (:id f)) (t (:label f))])))
                (select :when (t "When") w (concat [["" (t "All time")] ["90" (t "Last 90 days")]]
                                                   (for [y (:years d)] [(str y) (str y)])))
                (select :km (t "Distance") km (cons ["" (t "Any")]
                                               (for [n [5 10 20 40 80]] [(str n) (t "Over {0} km" n)])))
                (select :up (t "Climbing") up
                        (cons ["" (t "Any")] (for [n [200 500 1000 1500]] [(str n) (t "Over {0} m" (ui/thousands n))])))
                (select :sort (t "Sort by") sort [["" (t "Newest")] ["old" (t "Oldest")] ["km" (t "Longest distance")]
                                                  ["time" (t "Longest time")] ["up" (t "Most climbing")]])]
               (into [:div.pills]
                     (for [[label change] quick]
                       [:button.pill {:replicant/key label
                                      :on {:click [[:replace-params
                                                    (merge (no-more) (cond-> change (:q change) (update :q t)))]]}}
                        (t label)])))]
     (when (and d (not search?) (seq (:year_ago d)))
       [:div {:replicant/key "ago"}
        (ui/card {:class "look-list"} [:div.lab.card-title (t "A year ago this week")]
                 (for [a (:year_ago d)] (row a nil)))])
     (when d
       [:div.look-section {:replicant/key "found"}
        [:div.look-head
         [:b (if (= 1 (:count d)) (t "1 activity") (t "{0} activities" (ui/thousands (:count d))))]
         [:span.sub (t "{0} km · {1} h · {2} m climbed" (ui/thousands (/ (:distance_m d) 1000))
                       (ui/thousands (/ (:sec d) 3600)) (ui/thousands (:up_m d)))]
         [:span.sp]
         (when search? [:button.link {:on {:click [[:replace-params (no-more)]]}} (t "Clear the search")])]
        (when (contains? #{nil "" "ski"} family) (parts/lift-days-switch (:lift_days d)))
        (if (seq (:activities d))
          (ui/card {:class "look-list"} (for [a (:activities d)] (row a q)))
          (ui/card {} [:b (t "Nothing found.")] [:div.sub (t "Try fewer words or a longer period.")]))
        (let [n (count (:activities d))]
          (when (< n (min 200 (:count d)))
            [:div [:button.btn-ghost {:on {:click [[:replace-params {:n (str (+ n page-size))}]]}}
                  (t "Show more")]]))]))))
