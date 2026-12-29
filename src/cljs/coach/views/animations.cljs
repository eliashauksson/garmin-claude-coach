(ns coach.views.animations
  "The Animations page (`#/animations?a=layers&p=year`, under More): one of the animations (coach.motion-canvas) of a
  time frame the athlete picks. `p` is one of `periods`; \"own\" takes its dates from `from` and `to`."
  (:require [coach.cities :as cities]
            [coach.i18n :refer [t tk]]
            [coach.motion-canvas :as motion-canvas]
            [coach.motion-map :as motion-map]
            [coach.ui :as ui]))

(def ^:private periods
  [["year" (tk "This year")] ["12m" (tk "Last 12 months")] ["all" (tk "All time")] ["own" (tk "Own dates")]])

(defn- choice "The parameter `v` when it is one of `ids`, else the first of them." [v ids]
  (or (some #{v} ids) (first ids)))

(defn- year-before
  "The day after the same date a year ago, so that the time frame is a whole year."
  [today]
  (let [d (ui/parse-date today)]
    (.setFullYear d (dec (.getFullYear d)))
    (.setDate d (inc (.getDate d)))
    (str (.getFullYear d) "-" (.padStart (str (inc (.getMonth d))) 2 "0") "-" (.padStart (str (.getDate d)) 2 "0"))))

(defn- time-frame
  "{:period :from :to} of a route; `:from` is nil for everything."
  [{:keys [params]}]
  (let [today   (ui/iso-today)
        period  (choice (:p params) (map first periods))
        january (str (subs today 0 4) "-01-01")]
    (merge {:period period :to today}
           (case period
             "year" {:from january}
             "12m"  {:from (year-before today)}
             "all"  {:from nil}
             "own"  {:from (or (not-empty (:from params)) january) :to (or (not-empty (:to params)) today)}))))

(defn- query [from to] (str "?to=" to (when from (str "&from=" from))))
(defn url [from to] (str "/api/animation" (query from to)))
(defn places-url "Place by place has its own answer: only there are the routes where they were." [from to]
  (str "/api/animation/places" (query from to)))

(defn- kind-of [route] (choice (get-in route [:params :a]) (map :id motion-canvas/kinds)))
(defn- address [route]
  (let [{:keys [from to]} (time-frame route)]
    ((if (= "places" (kind-of route)) places-url url) from to)))
(defn urls [route] [(address route)])

(defn- date-field [label k value]
  [:label.date-field {:replicant/key k} label
   [:input {:type "date" :value value :max (ui/iso-today) :on {:change [[:set-param k :event/target-value]]}}]])

(defn- start-field [start]
  [:label.date-field (t "Start city")
   [:select {:on {:change [[:set-ui :animation-start :event/target-value]]}}
    (for [{:keys [id] :as city} (sort-by motion-canvas/city-name #(.localeCompare %1 %2) cities/cities)]
      [:option {:replicant/key id :value id :selected (= id start)} (motion-canvas/city-name city)])]])

(defn view [{:keys [route data errors ui]}]
  (let [{:keys [period from to]} (time-frame route)
        answer  (get data (address route))
        error   (get errors (address route))
        kind    (kind-of route)
        start   (or (:animation-start ui) (:start answer))
        run     (or (:animation-run ui) 0)
        routes  (if (= "places" kind) (mapcat :routes (:places answer)) (filter :shape (:activities answer)))
        drawn   (set (map (comp keyword :family) routes))]
    [:div {:style {:display "contents"}}
     (ui/back-link)
     [:div.page-head [:div.title [:h1 (t "Animations") " " (ui/info "animations")]
                      [:div.sub (t "Your routes and totals, drawn one activity after another.")]]]
     [:div.motion-choices
      (ui/seg period periods [:set-param :p] {:soft? true})
      (when (= "own" period)
        [:div.motion-dates {:replicant/key "dates"}
         (date-field (t "From") :from from)
         (date-field (t "To") :to to)])
      (ui/seg kind (for [{:keys [id label]} motion-canvas/kinds] [id label]) [:set-param :a] {:soft? true})]
     (cond
       error  [:div.error {:replicant/key "error"} (t "Could not load: {0}" error)]
       (nil? answer) [:div.sub {:replicant/key "loading"} (t "Loading…")]
       (empty? routes) (ui/card {} [:div (t "No GPS tracks in this time frame.")])
       :else
       [:div.motion-page {:replicant/key "stage"}
        [:div.motion-stage
         [:div.motion-title [:b (motion-canvas/label kind (:unit answer))]
          [:span (str (ui/date-short (:from answer)) " – " (ui/date-short (:to answer)))]]
         (if (= "places" kind)
           (motion-map/view {:answer answer :run run})
           (motion-canvas/view {:kind kind :answer answer :start start :run run}))]
        [:div.motion-side
         [:p (t (:text (some #(when (= kind (:id %)) %) motion-canvas/kinds)))]
         (ui/legend (for [{:keys [id label color]} ui/families :when (drawn id)]
                      {:label (t label) :color color}))
         (when (= "way" kind) (start-field start))
         (when-not (motion-canvas/still?)
           [:button.btn-ink {:type "button" :on {:click [[:set-ui :animation-run (inc run)]]}} (t "Play again")])]])]))
