(ns coach.shared-page
  "The page of a shared route (coach.share-site writes its HTML and texts): draws the map and the height profile. A
  build of its own, `:share`, which must stay small: nothing of the dashboard."
  (:require [coach.route :as route]
            [coach.route-chart :as route-chart]
            [coach.route-style :as route-style]))

(defn- dark? [] (.-matches (js/matchMedia "(prefers-color-scheme: dark)")))

(defn- pin! [^js ml m letter class-name [lon lat]]
  (let [el (js/document.createElement "div")
        ^js marker (new (.-Marker ml) #js {:element el})]
    (set! (.-className el) (str "pin " class-name))
    (set! (.-textContent el) letter)
    (.setLngLat marker #js [lon lat])
    (.addTo marker m)))

;; The hills' shading weighs four times as much as the rest of the map: it comes when the route and the map are there.
(defn- hills? [layer] (= "hills" (:id layer)))
(defn- without-hills [style]
  (-> style (update :layers #(vec (remove hills? %))) (update :sources dissoc :hills :land))) ; land is for the 3D view
(defn- add-hills! [^js m {:keys [layers sources]}]
  (let [[hills above] (drop-while (complement hills?) layers)]
    (.addSource m "hills" (clj->js (assoc (:hills sources) :attribution route-style/terrain-credit)))
    (.addLayer m (clj->js hills) (:id above))))

(defn- draw-map! [^js ml line]
  (let [node   (js/document.querySelector ".canvas")
        bounds (reduce (fn [^js b [lon lat]] (.extend b #js [lon lat])) (new (.-LngLatBounds ml)) line)
        style  (route-style/style {:dark? (dark?)})
        ^js m  (new (.-Map ml) #js {:container node :style (clj->js (without-hills style))
                                    :attributionControl false :bounds bounds
                                    :fitBoundsOptions #js {:padding 40 :maxZoom 15}})
        start  (first line) end (peek line)]
    (.addControl m (new (.-AttributionControl ml) #js {:compact true}) "bottom-right")
    (.once m "load" #(add-hills! m style))
    (.once m "load" (fn [] (some-> (.querySelector node ".maplibregl-ctrl-attrib") .-classList
                                   (.remove "maplibregl-compact-show")))) ; its texts would cover the route on a phone
    (.addControl m (new (.-NavigationControl ml) #js {:showCompass false}) "top-right")
    (.on m "error" (fn [^js e] (js/console.warn (some-> (.-error e) .-message))))
    (.on m "style.load" #(route-style/draw-line! m line))
    ;; the sketch below stays in sight until the map has the line too
    (.on m "sourcedata" (fn [^js e] (when (and (= "route" (.-sourceId e)) (.-isSourceLoaded e) (.-tile e))
                                      (.once m "render" #(.add (.-classList node) "drawn")))))
    (.once m "load" #(.add (.-classList node) "drawn"))
    (when (> (route/metres start end) 50) ; a round trip has one pin
      (pin! ml m "E" "end" end))
    (pin! ml m "S" "start" start)))

(defn- draw-profile! [line]
  (let [svg     (js/document.querySelector ".route-chart")
        profile (route/profile line)
        draw    #(route-chart/draw! svg profile nil)]
    (.observe (js/ResizeObserver. draw) svg)))

(defn init []
  (when-let [^js main (js/document.querySelector "[data-route]")]
    (let [line (-> (js/fetch (.. main -dataset -route))
                   (.then #(.json ^js %))
                   (.then (fn [^js r] (js->clj (.-line r)))))]
      ;; called by map.mjs once MapLibre is there; without it the rest of the page still works
      (aset js/window "coachSharedMap" (fn [ml] (.then line #(draw-map! ml %))))
      (.then line draw-profile!))))
