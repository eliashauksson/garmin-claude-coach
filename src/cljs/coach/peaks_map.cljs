(ns coach.peaks-map
  "The map on top of the Peaks page: every peak the athlete bagged, and only those. Peaks too close to tell apart
  are one bubble with their number; a tap on it zooms in until they part."
  (:require ["leaflet" :as L]
            [coach.charts :as charts]
            [coach.heat :as heat]
            [coach.i18n :refer [t]]
            [coach.track :as track]))

(def ^:private cell "Peaks closer than this many px (on screen) share a bubble; a little overlap still reads as two." 22)
(def ^:private max-zoom 17)

(defn row-id "The DOM id of a peak's row in the page's list." [id] (str "peak-" id))

(defn- open-row!
  "Opens the peak's row in the list below the map and scrolls to it."
  [id]
  (when-let [^js row (js/document.getElementById (row-id id))]
    (set! (.-open row) true)
    ;; the line with the name: a row with many visits is taller than the screen
    (.scrollIntoView (.querySelector row "summary") #js {:behavior "smooth" :block "center"})))

(defn- popup-node
  "The peak's popup as on the Map tab; its link opens the row on this page."
  [p]
  (let [^js node (heat/peak-popup-node p)]
    (some-> (.querySelector node ".map-popup-open")
            (.addEventListener "click" (fn [^js e] (.preventDefault e) (open-row! (:id p)))))
    node))

(defn- fit-bounds! [^js m peaks opts]
  (when (seq peaks)
    (.fitBounds m (clj->js (mapv (juxt :lat :lon) peaks)) (clj->js (merge {:padding [36 36] :maxZoom 12} opts)))))

(defn- bubble [ll n]
  (.marker L (clj->js ll)
           #js {:icon (heat/pin-icon "map-pin-group peaks" (str ">" n) (cond (< n 10) 26 (< n 100) 32 :else 38))
                :title (t "{0} peaks" n)}))

(defn- redraw! [^js node]
  (let [^js m (.-__map node) ^js layer (.-__layer node)
        b     (.pad (.getBounds m) 0.2)
        zoom  (.getZoom m)
        pts   (for [{:keys [lat lon] :as p} (.-__peaks node)
                    :when (.contains b #js [lat lon])]
                (let [px (.latLngToContainerPoint m #js [lat lon])]
                  {:px [(.-x px) (.-y px)] :ll [lat lon] :v p}))]
    (.clearLayers layer)
    ;; as close as the map goes every peak stands alone, or two near tops could never be told apart
    (doseq [{:keys [ll vs]} (if (>= zoom max-zoom)
                              (map #(hash-map :ll (:ll %) :vs [(:v %)]) pts)
                              (track/cluster pts cell))]
      (if (next vs)
        (.addTo (.on (bubble ll (count vs)) "click" #(fit-bounds! m vs {:padding [60 60] :maxZoom max-zoom})) layer)
        (let [p (first vs)]
          (.addTo (.on (heat/peak-marker p (>= zoom 11)) "click"
                       #(.openOn (doto (.popup L #js {:className "map-popup" :maxWidth 300})
                                   (.setLatLng (clj->js ll))
                                   (.setContent (popup-node p)))
                                 m))
                  layer))))))

(defn view
  "`peaks`: the bagged peaks of /api/peaks/summary."
  [peaks]
  [:div.peaks-map
   {:replicant/key "peaks-map"
    :data-sig (str (hash peaks))
    :replicant/on-render
    (fn [{:replicant/keys [life-cycle] :as hook}]
      (let [^js node (:replicant/node hook)]
        (case life-cycle
          :replicant.life-cycle/mount
          ;; the wheel scrolls the page, as over an activity's map: this one is in the way of everybody who scrolls down
          ;; zoom 0: on a phone peaks on two continents need it
          (let [^js m (L/map node #js {:scrollWheelZoom false :zoomControl false :attributionControl false
                                       :minZoom 0})]
            (.addTo (L/tileLayer "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
                                 #js {:maxZoom max-zoom :className "map-tiles"})
                    m)
            (.addTo (.. L -control (zoom #js {:position "topright"})) m)
            (.addTo (charts/reset-control #(fit-bounds! m (.-__peaks node) nil) (t "Show all your peaks")) m)
            (.addTo (doto (.. L -control (attribution #js {:prefix false}))
                      (.addAttribution "&copy; <a href=\"https://www.openstreetmap.org/copyright\">OpenStreetMap</a>"))
                    m)
            (.createPane m "peaks") ; where heat/peak-marker draws
            (set! (.. (.getPane m "peaks") -style -zIndex) "600")
            (set! (.-__map node) m)
            (set! (.-__peaks node) peaks)
            (set! (.-__layer node) (.addTo (L/layerGroup) m))
            (fit-bounds! m peaks {:animate false})
            (.on m "moveend" #(redraw! node))
            (redraw! node)
            (charts/observe-resize! node #(.invalidateSize m)))
          :replicant.life-cycle/update
          (when (not= peaks (.-__peaks node))
            (let [^js m (.-__map node)
                  known (set (map :id (.-__peaks node)))
                  b     (.getBounds m)]
              (set! (.-__peaks node) peaks)
              (.closePopup m)
              (redraw! node)
              ;; a peak new to the map shows, also when it lies outside the view
              (when (some #(not (or (known (:id %)) (.contains b #js [(:lat %) (:lon %)]))) peaks)
                (fit-bounds! m peaks nil))))
          :replicant.life-cycle/unmount
          (charts/once-gone! node #(do (some-> (.-__ro node) .disconnect)
                                       (some-> (.-__map node) .remove)))
          nil)))}])
