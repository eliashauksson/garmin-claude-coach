(ns coach.route-picture
  "The picture WhatsApp and other apps show above the link of a shared route: the map with the route, its figures and
  the sources of the map, 1200 × 630, always light. Drawn on a map of its own outside the page, as the one on the page
  has the athlete's ground, zoom and points."
  (:require [coach.canvas-text :as canvas-text]
            [coach.charts :as charts]
            [coach.route :as route]
            [coach.route-style :as route-style]
            [coach.ui :as ui]
            [coach.vendor :as vendor]))

(def ^:private width 1200)
(def ^:private height 630)
(def ^:private foot 120)
(def ^:private patience-ms "A link shouldn't wait longer for its picture." 15000)
(def ^:private credit "© OpenStreetMap contributors · OpenFreeMap · Terrain © Mapterhorn")

(defn- dot! [^js ctx ^js at color]
  (doseq [[r fill] [[13 "#ffffff"] [9 color]]]
    (.beginPath ctx)
    (.arc ctx (.-x at) (.-y at) r 0 (* 2 js/Math.PI))
    (set! (.-fillStyle ctx) fill)
    (.fill ctx)))

(defn- write! [^js ctx text y font color]
  (set! (.-font ctx) (str font " " charts/font))
  (set! (.-fillStyle ctx) color)
  (.fillText ctx text 40 y))

(defn- paint!
  "The map as it is now, the start and end, and the figures below. Only within the map's `render`, or its canvas is empty."
  [^js m line {:keys [distance up]}]
  (let [film (js/document.createElement "canvas")
        ctx  (.getContext film "2d")
        spot (fn [[lon lat]] (.project m #js [lon lat]))
        y    (- height foot)]
    (set! (.-width film) width)
    (set! (.-height film) height)
    (.drawImage ctx (.getCanvas m) 0 0 width y)
    (dot! ctx (spot (peek line)) "#c63a2e")
    (dot! ctx (spot (first line)) "#1a7a43")
    (set! (.-fillStyle ctx) "#ffffff")
    (.fillRect ctx 0 y width foot)
    (write! ctx (str (route/fixed (/ distance 1000) (if (< distance 99950) 1 0)) " km  ·  ↑ "
                     (ui/thousands (js/Math.round up)) " m")
            (+ y 66) "800 50px" "#16181d")
    (write! ctx credit (+ y 100) "600 19px" "#5b6170")
    film))

(defn- photograph
  "A promise of what `paint` makes of the map with the route, in a box of `size` with `padding` around the route."
  [^js ml line {:keys [size padding ratio max-zoom paint]}]
  (let [node (js/document.createElement "div") [w h] size]
    (set! (.-cssText (.-style node)) (str "position:fixed;left:-3000px;top:0;width:" w "px;height:" h "px"))
    (.appendChild js/document.body node)
    (-> (js/Promise.
         (fn [resolve reject]
           (let [bounds (reduce (fn [^js b [lon lat]] (.extend b #js [lon lat])) (new (.-LngLatBounds ml)) line)
                 ^js m  (new (.-Map ml) #js {:container node :interactive false :fadeDuration 0
                                             :attributionControl false :pixelRatio ratio :bounds bounds
                                             :fitBoundsOptions #js {:padding padding :maxZoom max-zoom}
                                             :style (clj->js (route-style/style {}))})
                 end    (fn [f x] (js/setTimeout #(.remove m) 0) (f x))
                 timer  (js/setTimeout #(end reject (js/Error. "The map took too long.")) patience-ms)]
             (.on m "style.load" #(route-style/draw-line! m line))
             (.once m "load"
                    (fn []
                      (.once m "idle"
                             (fn []
                               (js/clearTimeout timer)
                               (.once m "render" #(try (end resolve (paint m))
                                                       (catch :default e (end reject e))))
                               (.triggerRepaint m))))))))
        (.finally #(.remove node)))))

(defn- jpeg [^js canvas quality]
  (second (re-find #"^data:image/jpeg;base64,(.+)$" (.toDataURL canvas "image/jpeg" quality))))

(defn- backdrop
  "The square picture of the map for the page (coach.route/backdrop-share), sharp enough for a phone."
  [ml line]
  (let [side 600]
    (photograph ml line {:size [side side] :ratio 2 :max-zoom 22 :padding (* side 0.5 (- 1 route/backdrop-share))
                         :paint #(jpeg (.getCanvas ^js %) 0.7)})))

(defn make
  "A promise of {:picture :backdrop} as base64 (JPEG); a nil in place of one that can't be made, as without a connection
  to the map."
  [line figures]
  (let [or-nil (fn [^js p] (.catch p (fn [e] (js/console.warn "No picture of the route:" e) nil)))]
    (-> (js/Promise.all #js [(vendor/maplibre) (canvas-text/load-fonts)])
        (.then (fn [[ml]]
                 (js/Promise.all
                  #js [(or-nil (photograph ml line {:size [width (- height foot)] :ratio 1 :max-zoom 15 :padding 45
                                                    :paint #(jpeg (paint! % line figures) 0.82)}))
                       (or-nil (backdrop ml line))])))
        (.then (fn [[picture backdrop]] {:picture picture :backdrop backdrop}))
        (or-nil))))
