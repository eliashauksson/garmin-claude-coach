(ns coach.views.flyover
  "An activity's flyover (`#/activities/:id/flyover`): the film in full screen, dark like the year in review, with its
  options and saving below. coach.flyover-map draws it and reports what it is doing under [:ui :flyover]."
  (:require [coach.files :as files]
            [coach.flyover-map :as flyover-map]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]))

(def ^:private can-save?
  "Whether the browser has a video encoder; Firefox on Android has none."
  (exists? js/VideoEncoder))
(def ^:private can-share? (delay (files/can-share? "flyover.mp4" "video/mp4")))

(defn- facts [a]
  {:title    (:name a)
   :sub      (str (t (:label (ui/family (:sport a)))) " · " (ui/date-long (:date a)))
   :date     (:date a)
   :family   (:id (ui/family (:sport a)))
   :distance (when (some-> (:distance_m a) pos?) (:distance_m a))
   :climb    (:elev_gain_m a)})

(defn- button [class what label & [file]]
  [:button {:replicant/key what :type "button" :class class :on {:click [[:flyover what file]]}} label])

(defn- hide-switch [hide?]
  [:button.story-switch {:type "button" :role "switch" :aria-checked (str hide?) :class (when hide? "on")
                         :on {:click [[:flyover-option :hide? (not hide?)]]}}
   [:span (t "Hide the first and last 200 m")]
   [:span.map-switch {:aria-hidden "true"}]])

(defn- controls [{:keys [phase done file error]} shape hide?]
  (case phase
    "saving"
    (list [:div.flyover-progress {:replicant/key "bar" :role "progressbar" :aria-valuenow (str done)
                                  :aria-valuemin "0" :aria-valuemax "100" :aria-label (t "Saving the video")}
           [:span {:style {:width (str done "%")}}]]
          [:p.story-hint {:replicant/key "hint"} (t "Saving the video: {0} %. Keep this page open." done)]
          [:div.story-buttons {:replicant/key "buttons"} (button "btn-ghost" "cancel" (t "Cancel"))])

    "ready"
    (list [:p.story-hint {:replicant/key "hint"} (t "Your video is ready.")]
          [:div.story-buttons {:replicant/key "buttons"}
           (button "btn-ink" "download" (t "Download") file)
           (when @can-share? (button "btn-ghost" "share" (t "Share video") file))
           (button "btn-ghost" "play" (t "Play again"))])

    (list [:div.flyover-options {:replicant/key "options"}
           (ui/seg shape [["upright" (tk "Upright")] ["wide" (tk "Wide")]] [:flyover-option :shape])
           (hide-switch hide?)]
          (when error [:p.error {:replicant/key "error" :role "alert"} error])
          (when-not can-save?
            [:p.story-hint {:replicant/key "hint"} (t "This browser can't save videos. Chrome and Safari can.")])
          [:div.story-buttons {:replicant/key "buttons"}
           (case phase
             "playing" (button "btn-ghost" "pause" (t "Pause"))
             "paused"  (button "btn-ghost" "play" (t "Play"))
             "ended"   (button "btn-ghost" "play" (t "Play again"))
             nil)
           (when (and can-save? (#{"playing" "paused" "ended"} phase))
             (button "btn-ink" "save" (t "Save video")))])))

(defn view [{:keys [data errors] ui-state :ui} url]
  (let [a (get data url)
        {:keys [phase shape hide? error] :or {shape "upright" hide? true} :as film} (:flyover ui-state)
        note (cond
               (get errors url)     (t "Could not load: {0}" (get errors url))
               (nil? a)             (t "Loading…")
               (= "short" phase)    (t "This activity's GPS track is too short for a flyover.")
               (= "failed" phase)   error
               (nil? phase)         (t "Loading the map…"))]
    [:div.story.blue.flyover {:replicant/key "flyover"}
     [:div.flyover-top {:replicant/key "top"}
      [:h1 (t "Flyover")]
      [:button.story-close {:aria-label (t "Close") :on {:click [[:back]]}} "×"]]
     [:div.flyover-box {:replicant/key "box"}
      (when a
        (flyover-map/stage (:id a) {:stream (select-keys (:streams a) [:t :lat :lon :alt :speed])
                                    :hide? hide? :shape shape :color (:color (ui/family (:sport a))) :facts (facts a)}))
      (when note [:p.flyover-note {:replicant/key "note"} note])]
     (when (and a (not (#{"short" "failed"} phase)))
       [:div.flyover-controls {:replicant/key "controls"} (controls film shape hide?)])]))
