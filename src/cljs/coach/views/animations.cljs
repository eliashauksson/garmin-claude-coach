(ns coach.views.animations
  "The Animations page (`#/animations?a=layers&p=year`, under More): one of the animations (coach.motion-canvas) of a
  time frame the athlete picks. `p` is one of `periods`; \"own\" takes its dates from `from` and `to`."
  (:require [coach.cities :as cities]
            [coach.files :as files]
            [coach.i18n :as i18n :refer [t tk]]
            [coach.motion :as motion]
            [coach.motion-canvas :as motion-canvas]
            [coach.motion-film :as motion-film]
            [coach.motion-map :as motion-map]
            [coach.ui :as ui]))

(def ^:private periods
  [["year" (tk "This year")] ["12m" (tk "Last 12 months")] ["all" (tk "All time")] ["own" (tk "Own dates")]])

(defn- choice "The parameter `v` when it is one of `ids`, else the first of them." [v ids]
  (or (some #{v} ids) (first ids)))

(defn- time-frame
  "{:period :from :to} of a route; `:from` is nil for everything."
  [{:keys [params]}]
  (let [today   (ui/iso-today)
        period  (choice (:p params) (map first periods))
        january (str (subs today 0 4) "-01-01")]
    (merge {:period period :to today}
           (case period
             "year" {:from january}
             "12m"  {:from (motion/year-before today)}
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

(def ^:private can-share? (delay (files/can-share? "animation.mp4" "video/mp4")))

(defn- film-button [class what label & [file]]
  [:button {:replicant/key what :type "button" :class class :on {:click [[:film what file]]}} label])

(defn- save-button [key]
  [:button.btn-ghost {:replicant/key "save" :type "button"
                      :on {:click [[:film-state {:phase "saving" :done 0 :error nil :file nil :key key}]]}}
   (t "Save video")])

(defn- saving
  "What is under the film while it is made, and else the button that starts it. `film` is [:ui :film], `key` what is on
  the page now."
  [{:keys [phase done error file can-save?] :as film} kind answer hide? key]
  [:div.motion-saving {:replicant/key "saving"}
   (if (= "saving" phase)
     (list [:div.flyover-progress {:replicant/key "bar" :role "progressbar" :aria-valuenow (str done)
                                   :aria-valuemin "0" :aria-valuemax "100" :aria-label (t "Saving the video")}
            [:span {:style {:width (str done "%")}}]]
           [:p {:replicant/key "hint"} (t "Saving the video: {0}%. Keep this page open." done)]
           (film-button "btn-ghost" "cancel" (t "Cancel")))
     (list
      (when (= "places" kind)
        [:button.story-switch {:replicant/key "hide" :type "button" :role "switch" :aria-checked (str hide?)
                               :class (when hide? "on") :on {:click [[:film-state {:hide? (not hide?)}]]}}
         [:span (t "In the video, hide the areas around starts and finishes")]
         [:span.map-switch {:aria-hidden "true"}]])
      (when error [:p.error {:replicant/key "error" :role "alert"} error])
      (cond
        (or (false? can-save?) (not (motion-film/possible?)))
        [:p {:replicant/key "hint"} (t "This browser can't save videos. Try Chrome or Safari.")]

        file
        (list [:p {:replicant/key "hint"} (t "Your video is ready.")]
              [:div.motion-buttons {:replicant/key "buttons"}
               (when @can-share? (film-button "btn-ghost" "share" (t "Share video") file))
               (film-button "btn-ink" "download" (t "Download") file)
               ;; a sync has brought new activities since
               (when (not= answer (:answer film)) (save-button key))])

        :else (save-button key))))])

(defn view [{:keys [route data errors ui]}]
  (let [{:keys [period from to]} (time-frame route)
        answer  (get data (address route))
        error   (get errors (address route))
        kind    (kind-of route)
        start   (or (:animation-start ui) (:start answer))
        run     (or (:animation-run ui) 0)
        routes  (if (= "places" kind) (mapcat :routes (:places answer)) (filter :shape (:activities answer)))
        ;; One way has a pin for every activity with a distance
        shown   (if (= "way" kind) (filter #(some-> (:km %) pos?) (:activities answer)) routes)
        drawn   (set (map (comp keyword :family) shown))
        ;; the film: another animation, time frame, city or language is another one
        hide?   (:hide? (:film ui) true)
        key     [(address route) kind start hide? @i18n/lang]
        film    (cond-> (:film ui) (not= key (:key (:film ui))) (dissoc :phase :file))
        title   (motion-canvas/label kind (:unit answer))
        dates   (str (ui/date-short (:from answer)) " – " (ui/date-short (:to answer)))]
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
        (if (= "saving" (:phase film))
          [:div.motion-stage.filming {:replicant/key "filming"}
           (motion-film/view {:kind kind :answer answer :start start :hide? hide? :title title :dates dates :key key
                              :from (:from answer) :to (:to answer)
                              :climb? (some #(some-> (:climb_m %) pos?) (or (:places answer) (:activities answer)))})]
          [:div.motion-stage {:replicant/key "playing"}
           [:div.motion-title [:b title] [:span dates]]
           (if (= "places" kind)
             (motion-map/view {:answer answer :run run})
             (motion-canvas/view {:kind kind :answer answer :start start :run run}))])
        [:div.motion-side
         [:p (t (:text (some #(when (= kind (:id %)) %) motion-canvas/kinds)))]
         (ui/legend (for [{:keys [id label color]} ui/families :when (drawn id)]
                      {:label (t label) :color color}))
         (when (= "way" kind) (start-field start))
         (when-not (or (motion-canvas/still?) (= "saving" (:phase film)))
           [:button.btn-ink {:replicant/key "again" :type "button" :on {:click [[:set-ui :animation-run (inc run)]]}}
            (t "Play again")])
         (saving film kind answer hide? key)]])]))
