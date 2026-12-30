(ns coach.route-map
  "The map of the route builder (coach.route-page), on MapLibre GL (coach.vendor): the ground, the route with its
  points to drag, all gravel around, 3D. It keeps no state of the route: it draws the props it gets, and tells what the
  athlete did through `:act` ([:add-point p], [:live draft] …).

  The own map is drawn from OpenFreeMap's vector tiles (OpenStreetMap), light or dark as the theme; the other grounds
  are those of the Map tab (coach.heat)."
  (:require [coach.charts :as charts]
            [coach.heat :as heat]
            [coach.i18n :refer [t]]
            [coach.route :as route]
            [coach.route-draft :as draft]
            [coach.vendor :as vendor]))

;; ---------------------------------------------------------------------------
;; The style

(def ^:private light
  {:land "#f3f2ec" :wood "#d3e3c8" :grass "#e6ecd9" :water "#a9cfe8" :town "#e9e7e2" :build "#dbd7d0" :road "#ffffff"
   :case "#cdc8bf" :big "#fbdc94" :track "#a68250" :path "#8d8579" :text "#3a3f4a" :halo "#ffffff" :rail "#b4b1ac"
   :shade "#5a5648" :shine "#ffffff" :relief 0.38 :line-case "#ffffff" :arrow-halo "#16181d"
   :paved "#2577d9" :gravel "#e08a12" :natural "#7a4a21" :straight "#a3278f" :known "#5d6b82"})
(def ^:private dark
  {:land "#15181e" :wood "#18241d" :grass "#182019" :water "#1c3550" :town "#1b1f27" :build "#232833" :road "#3a4150"
   :case "#0f1115" :big "#566074" :track "#7d6a4b" :path "#6d7585" :text "#c3c8d2" :halo "#12151a" :rail "#444b5a"
   :shade "#000000" :shine "#3d4658" :relief 0.45 :line-case "#0f1115" :arrow-halo "#0f1115"
   :paved "#4c8dff" :gravel "#ffb547" :natural "#d08a56" :straight "#ee7fd8" :known "#a9b6cc"})

(defn- by-zoom [& stops] (into ["interpolate" ["exponential" 1.5] ["zoom"]] stops))
(defn- class? [& classes] ["in" ["get" "class"] ["literal" (vec classes)]])

(defn- way [id filter paint & [{:keys [cap minzoom]}]]
  (cond-> {:id id :type "line" :source "osm" :source-layer "transportation" :filter filter
           :layout {:line-cap (or cap "round") :line-join "round"} :paint paint}
    minzoom (assoc :minzoom minzoom)))

(defn- label [id source-layer c {:keys [minzoom filter] :as more}]
  (cond-> {:id id :type "symbol" :source "osm" :source-layer source-layer
           :layout (merge {:text-field ["get" "name"] :text-font ["Noto Sans Regular"]} (:layout more))
           :paint {:text-color (:text c) :text-halo-color (:halo c) :text-halo-width 1.6}}
    minzoom (assoc :minzoom minzoom)
    filter  (assoc :filter filter)))

(defn- own-ground [c]
  [{:id "town" :type "fill" :source "osm" :source-layer "landuse"
    :filter (class? "residential" "commercial" "industrial" "suburb" "neighbourhood" "retail")
    :paint {:fill-color (:town c)}}
   {:id "grass" :type "fill" :source "osm" :source-layer "landcover" :filter (class? "grass" "wetland")
    :paint {:fill-color (:grass c)}}
   {:id "wood" :type "fill" :source "osm" :source-layer "landcover" :filter (class? "wood")
    :paint {:fill-color (:wood c) :fill-antialias false}}
   {:id "hills" :type "hillshade" :source "hills"
    :paint {:hillshade-exaggeration (:relief c) :hillshade-shadow-color (:shade c)
            :hillshade-highlight-color (:shine c) :hillshade-accent-color (:shade c)}}
   {:id "water" :type "fill" :source "osm" :source-layer "water" :paint {:fill-color (:water c)}}
   {:id "stream" :type "line" :source "osm" :source-layer "waterway"
    :paint {:line-color (:water c) :line-width (by-zoom 11 0.6 16 3)}}
   {:id "build" :type "fill" :source "osm" :source-layer "building" :minzoom 13.5 :paint {:fill-color (:build c)}}
   (way "rail" (class? "rail" "transit") {:line-color (:rail c) :line-width (by-zoom 10 0.7 16 2.2)})
   (way "path" ["all" (class? "path") ["!=" ["get" "subclass"] "platform"]]
        {:line-color (:path c) :line-width (by-zoom 12.5 0.6 17 2) :line-dasharray [2 1.6] :line-opacity 0.8}
        {:minzoom 12.6 :cap "butt"})
   (way "track" (class? "track") {:line-color (:track c) :line-width (by-zoom 11.5 0.5 17 3) :line-opacity 0.8}
        {:minzoom 11.5})
   (way "small-case" (class? "minor" "service") {:line-color (:case c) :line-width (by-zoom 12 0.9 17 10)}
        {:minzoom 11.8})
   (way "road-case" (class? "tertiary" "secondary" "primary" "trunk" "motorway")
        {:line-color (:case c) :line-width (by-zoom 9 1.4 17 17)})
   (way "small" (class? "minor" "service") {:line-color (:road c) :line-width (by-zoom 12 0.4 17 8)} {:minzoom 11.8})
   (way "tertiary" (class? "tertiary") {:line-color (:road c) :line-width (by-zoom 10 0.8 17 12)})
   (way "big" (class? "secondary" "primary" "trunk" "motorway")
        {:line-color (:big c) :line-width (by-zoom 9 0.9 17 14)})])

(defn- labels [c]
  [(label "street" "transportation_name" c {:minzoom 14 :layout {:symbol-placement "line" :text-size 11}})
   (label "peak" "mountain_peak" c
          {:minzoom 11.5 :filter ["all" ["has" "name"] ["has" "ele"]]
           :layout {:text-field ["concat" ["get" "name"] "\n" ["to-string" ["get" "ele"]] " m"]
                    :text-font ["Noto Sans Italic"] :text-size 11.5}})
   (label "hamlet" "place" c {:minzoom 13 :filter (class? "hamlet" "suburb" "neighbourhood" "isolated_dwelling")
                              :layout {:text-size 12}})
   (label "village" "place" c {:minzoom 10.6 :filter (class? "village")
                               :layout {:text-size (by-zoom 10 11.5 15 16)}})
   (label "city" "place" c {:filter (class? "town" "city")
                            :layout {:text-font ["Noto Sans Bold"] :text-size (by-zoom 5 12 9 13 15 21)}})])

(def ^:private no-data {:type "FeatureCollection" :features []})

(defn- all-gravel
  "Every way without tarmac around: known as such, and tracks the map gives no surface for."
  [c gravel?]
  (let [layer (fn [id filter more]
                (-> (way id filter (merge {:line-color (:gravel c) :line-width (by-zoom 12 1.4 16 4)} more)
                         {:cap "butt"})
                    (assoc-in [:layout :visibility] (if gravel? "visible" "none"))))]
    [(layer "gravel-known" ["all" (class? "track" "minor" "service" "tertiary") ["==" ["get" "surface"] "unpaved"]]
            nil)
     (layer "gravel-assumed" ["all" (class? "track") ["!" ["has" "surface"]]]
            {:line-dasharray [2 2]})]))

(defn- route-layers [c]
  (let [round {:line-cap "round" :line-join "round"}
        width (fn [a b] ["interpolate" ["linear"] ["zoom"] 10 a 16 b])]
    [{:id "known" :type "line" :source "known" :layout round
      :paint {:line-color (:known c) :line-width (width 3 9) :line-opacity 0.4}}
     {:id "route-case" :type "line" :source "whole" :layout round
      :paint {:line-color (:line-case c) :line-width (width 7 12)}}
     {:id "route" :type "line" :source "route" :filter ["!=" ["get" "ground"] 3]
      :layout {:line-cap "butt" :line-join "round"}
      :paint {:line-width (width 4 7.5)
              :line-color ["match" ["get" "ground"] 0 (:paved c) 1 (:gravel c) (:natural c)]}}
     {:id "route-straight" :type "line" :source "route" :filter ["==" ["get" "ground"] 3] :layout {:line-join "round"}
      :paint {:line-width (width 4 7.5) :line-color (:straight c) :line-dasharray [1.6 0.9]}}
     {:id "route-assumed" :type "line" :source "route" :filter ["==" ["get" "assumed"] true]
      :layout {:line-join "round"}
      :paint {:line-width (width 1.6 3) :line-color (:line-case c) :line-dasharray [1.5 2.5]}}]))

(defn- route-top [c]
  [{:id "route-way" :type "symbol" :source "whole" :minzoom 11.5
    :layout {:symbol-placement "line" :symbol-spacing 110 :text-field ">" :text-font ["Noto Sans Bold"] :text-size 17
             :text-keep-upright false :text-allow-overlap true}
    :paint {:text-color "#ffffff" :text-halo-color (:arrow-halo c) :text-halo-width 1.2}}
   {:id "route-hit" :type "line" :source "whole" :layout {:line-cap "round" :line-join "round"}
    :paint {:line-width 24 :line-opacity 0}}])

(defn- style [{:keys [theme ground gravel? map-key]}]
  (let [c    (if (= "dark" theme) dark light)
        own? (= "map" ground)
        dem  {:type "raster-dem" :url heat/terrain-tilejson :encoding "terrarium" :tileSize 512}
        {:keys [max-native credit] :as g} (when-not own? (heat/ground-def ground map-key))]
    {:version 8
     :glyphs  "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"
     :sources (cond-> {:osm   {:type "vector" :url "https://tiles.openfreemap.org/planet"}
                       :land  (assoc dem :attribution heat/terrain-credit)
                       :known {:type "geojson" :data no-data}
                       :whole {:type "geojson" :data no-data}
                       :route {:type "geojson" :data no-data}}
                own? (assoc :hills dem) ; the shading and the 3D need a source each
                g    (assoc :ground {:type "raster" :tiles (heat/expand-subs g) :tileSize 256 :maxzoom max-native
                                     :attribution credit}))
     :layers  (vec (concat [{:id "land" :type "background" :paint {:background-color (:land c)}}]
                           (if own? (own-ground c) [{:id "ground" :type "raster" :source "ground"}])
                           (all-gravel c gravel?)
                           (route-layers c)
                           ;; maps with names of their own need no second ones
                           (cond own? (labels c) (= "satellite" ground) (rest (labels light)))
                           (route-top c)))}))

;; ---------------------------------------------------------------------------
;; What is on it

(defn- line-feature [points properties]
  #js {:type "Feature" :properties (clj->js properties)
       :geometry #js {:type "LineString" :coordinates (into-array (map (fn [[lon lat]] #js [lon lat]) points))}})

(defn- collection [features] #js {:type "FeatureCollection" :features (into-array features)})

(defn- draw-line! [^js node]
  (let [line (.-__line node) ^js m (.-__map node)]
    (when-let [^js whole (.getSource m "whole")]
      (.setData whole (collection (when (seq line) [(line-feature line {})])))
      (.setData ^js (.getSource m "route")
                (collection (for [{:keys [ground assumed points]} (when (seq line) (route/pieces line))]
                              (line-feature points {:ground ground :assumed assumed})))))))

(defn- draw-known!
  "Where the athlete has been, when that matters."
  [^js node]
  (when-let [^js known (.getSource ^js (.-__map node) "known")]
    (.setData known (collection (for [line (:known (.-__props node))] (line-feature line {}))))))

(defn- dom [tag class-name]
  (doto (js/document.createElement tag) (set! -className class-name)))

(defn- place [^js lng-lat] [(.-lng lng-lat) (.-lat lng-lat)])

(defn- props [^js node] (.-__props node))
(defn- act! [^js node & action] ((:act (props node)) (vec action)))

(defn- close-popup!
  "Closes the open popup; whether there was one."
  [^js node]
  (when-let [^js p (.-__popup node)]
    (set! (.-__popup node) nil)
    (let [open? (.isOpen p)] (.remove p) open?)))

(defn- open-popup!
  "What can be done with the route's point `i`."
  [^js node i]
  (close-popup! node)
  (let [{:keys [draft straight?]} (props node)
        ^js ml (.-__ml node)
        ^js p  (new (.-Popup ml) #js {:closeButton false :offset 18 :className "map-popup"})
        n    (count (:points draft))
        box  (dom "div" "route-popup")
        row  (fn [text action]
               (let [b (dom "button" "")]
                 (set! (.-type b) "button")
                 (set! (.-textContent b) text)
                 (.addEventListener b "click" (fn [_] (close-popup! node) (act! node :change action)))
                 (.appendChild box b)))]
    (row (t "Remove this point") #(draft/remove-point % i))
    (when (and (> n 1) (or (pos? i) (:closed draft)))
      (if (draft/straight? (nth (:points draft) i))
        (row (t "Follow roads and paths to here") #(draft/straighten % i false))
        (row (t "Straight line to here") #(draft/straighten % i true))))
    (when (and (zero? i) (> n 1) (not (:closed draft))) 
      (row (t "Close loop here") #(draft/close % straight?)))
    (when (and (pos? i) (:closed draft)) (row (t "Start here") #(draft/start-at % i)))
    (.setLngLat p (.getLngLat ^js (nth (.-__pins node) i)))
    (.setDOMContent p box)
    (.addTo p (.-__map node))
    (set! (.-__popup node) p)
    ;; the buttons at the right lie over the map: move a popup out from under them
    (when-let [^js views (.querySelector (.closest node ".heat-base") ".route-views")]
      (let [over (- (.-right (.getBoundingClientRect (.getElement p))) (- (.-left (.getBoundingClientRect views)) 8))]
        (when (pos? over) (.panBy ^js (.-__map node) #js [over 0]))))))

(defn- new-pin!
  "The marker of the route's point `i`: drag it to move the point, tap it for what else can be done with it."
  [^js node i]
  (let [el   (dom "div" "")
        ^js ml (.-__ml node)
        ^js m  (new (.-Marker ml) #js {:element el :draggable true})
        at   #(place (.getLngLat m))
        open (fn [^js e]
               (.stopPropagation e)
               (when-not (.-__dragged node) (open-popup! node i)))]
    (.setAttribute el "role" "button")
    (set! (.-tabIndex el) 0)
    (.on m "dragstart" (fn [] (set! (.-__dragged node) true) (close-popup! node)))
    (.on m "drag" (fn [] (act! node :live (draft/move-point (:draft (props node)) i (at)))))
    (.on m "dragend" (fn []
                       (js/setTimeout #(set! (.-__dragged node) false) 0) ; the click that ends the drag comes first
                       (let [p (at)] (act! node :change #(draft/move-point % i p)))))
    (.addEventListener el "click" open)
    (.addEventListener el "keydown" (fn [^js e] (when (#{"Enter" " "} (.-key e)) (.preventDefault e) (open e))))
    m))

(defn- draw-pins!
  "A marker for each point: S for the start, E for the end, a number between. It stands where the way passes, else
  where the athlete put it."
  [^js node]
  (let [{:keys [draft vias line]} (props node)
        {:keys [points closed]} draft
        n    (count points)
        pins (.-__pins node)]
    (doseq [^js m (drop n pins)] (.remove m))
    (set! (.-__pins node)
          (vec (map-indexed
                (fn [i p]
                  (let [^js m   (or (nth pins i nil) (new-pin! node i))
                        ^js el  (.getElement m)
                        end?    (and (pos? i) (= i (dec n)) (not closed))
                        [lon lat] (or (when (= n (count vias)) (nth line (nth vias i) nil)) p)]
                    (.setLngLat m #js [lon lat])
                    (when-not (nth pins i nil) (.addTo m (.-__map node)))
                    (.toggle (.-classList el) "route-pin" true)
                    (.toggle (.-classList el) "start" (zero? i))
                    (.toggle (.-classList el) "end" end?)
                    (set! (.-textContent el) (cond (zero? i) "S" end? "E" :else (str i)))
                    (.setAttribute el "aria-label" (cond (zero? i) (t "Start") end? (t "End") :else (t "Point {0}" i)))
                    m))
                points)))))

(defn- draw-here!
  "The place on the way the athlete points at in the height profile."
  [^js node]
  (let [{:keys [here]} (props node) ^js m (.-__here node)]
    (if here
      (doto m (.setLngLat #js [(first here) (second here)]) (.addTo (.-__map node)))
      (.remove m))))

(defn- calm? [] (.-matches (js/matchMedia "(prefers-reduced-motion: reduce)")))

(defn- fit!
  "The whole route in what the panels leave free of the map."
  [^js node slow?]
  (let [{:keys [line draft]} (props node)
        ^js ml  (.-__ml node)
        ^js m   (.-__map node)
        points  (or (seq line) (:points draft))
        box     (.getBoundingClientRect node)
        ;; the free part: right of a panel at the side, above one at the bottom
        [left bottom]
        (reduce (fn [[left bottom] ^js el]
                  (let [r     (.getBoundingClientRect el)
                        side? (and (< (.-width r) (* 0.6 (.-width box))) (< (.-left r) (* 0.25 (.-width box))))]
                    (cond (zero? (.-width r)) [left bottom] ; the profile that isn't shown
                          side?               [(max left (- (.-right r) (.-left box))) bottom]
                          :else               [left (max bottom (- (.-bottom box) (.-top r)))])))
                [0 0]
                (array-seq (.querySelectorAll (.closest node ".heat-base") ".route-panel, .route-profile")))]
    (when (seq points)
      (.fitBounds m (reduce (fn [^js b [lon lat]] (.extend b #js [lon lat])) (new (.-LngLatBounds ml)) points)
                  #js {:padding #js {:top (min 120 (* 0.2 (.-height box))) :left (+ left 30) :right 76
                                     :bottom (min (+ bottom 30) (* 0.6 (.-height box)))}
                       :maxZoom 15 :duration (if (and slow? (not (calm?))) 700 0)
                       :pitch (.getPitch m) :bearing (.getBearing m)}))))

(defn- set-3d! [^js node move?]
  (let [^js m (.-__map node) {:keys [solid?]} (props node)]
    (when (.getSource m "land") (.setTerrain m (when solid? #js {:source "land" :exaggeration 1.4})))
    (when move?
      (.easeTo m #js {:pitch (if solid? 60 0) :bearing (if solid? -20 0) :duration (if (calm?) 0 900)}))))

(defn- on-line? [^js node ^js e]
  (let [^js m (.-__map node)]
    (and (.getLayer m "route-hit")
         (pos? (.-length (.queryRenderedFeatures m (.-point e) #js {:layers #js ["route-hit"]}))))))

(defn- on-pin? [^js e] (some? (.closest (.. e -originalEvent -target) ".route-pin, .maplibregl-popup")))

(defn- leg-at
  "The piece of the route, counted by its points, that the place `p` on the line is on."
  [^js node p]
  (let [{:keys [line vias]} (props node)] (route/leg-at line vias p)))

(defn- draw-with-the-line!
  "Tapping the map adds a point, tapping the line puts one in between, and a mouse can pull the line itself."
  [^js node]
  (let [^js m     (.-__map node)
        ^js ghost (new (.-Marker ^js (.-__ml node)) #js {:element (dom "div" "route-ghost")})
        held      (volatile! nil)   ; {:x :y :leg :draft :to} while the line is pulled
        skip?     (volatile! false) ; the click that ends the pull
        inserted  (fn [{:keys [draft leg]} p] (draft/insert-point draft leg p))]
    (.on m "mousemove"
         (fn [^js e]
           (if-let [{:keys [x y to] :as h} @held]
             (when (or to (> (js/Math.hypot (- (.. e -point -x) x) (- (.. e -point -y) y)) 4))
               (let [p (place (.-lngLat e))]
                 (.setLngLat ghost (.-lngLat e))
                 (vswap! held assoc :to p)
                 (act! node :live (inserted h p))))
             (let [on? (and (on-line? node e) (not (on-pin? e)))]
               (set! (.. m getCanvas -style -cursor) (if on? "grab" "crosshair"))
               (if on? (doto ghost (.setLngLat (.-lngLat e)) (.addTo m)) (.remove ghost))))))
    (.on m "mousedown"
         (fn [^js e]
           (when (and (zero? (.. e -originalEvent -button)) (not (on-pin? e)) (on-line? node e))
             (.preventDefault e) ; or the map would move
             (vreset! held {:x (.. e -point -x) :y (.. e -point -y) :leg (leg-at node (place (.-lngLat e)))
                            :draft (:draft (props node))}))))
    (let [release (fn [_]
                    (when-let [{:keys [to leg]} @held]
                      (vreset! held nil)
                      (.remove ghost)
                      (when to
                        (vreset! skip? true)
                        (js/setTimeout #(vreset! skip? false) 60)
                        (act! node :change #(draft/insert-point % leg to)))))]
      (js/addEventListener "mouseup" release)
      (set! (.-__release node) #(js/removeEventListener "mouseup" release)))
    (.on m "click"
         (fn [^js e]
           (when-not (or @skip? (on-pin? e) (close-popup! node))
             (let [p (place (.-lngLat e))]
               (if (and (seq (:line (props node))) (on-line? node e))
                 (let [leg (leg-at node p)] (act! node :bend #(draft/insert-point % leg p)))
                 (act! node :tap p))))))))

;; ---------------------------------------------------------------------------
;; Mounting

(defn- style-key [p] (select-keys p [:theme :ground :map-key]))

(defn- mount! [^js node ^js ml]
  (let [{:keys [draft start]} (props node)
        {:keys [lng lat zoom]} @heat/camera ; on Leaflet's scale, one more than MapLibre's
        [lon0 lat0] (or (first (:points draft)) (when lng [lng lat]) start)
        ^js m (new (.-Map ml) #js {:container node :style (clj->js (style (props node))) :attributionControl false
                                     :center (if lon0 #js [lon0 lat0] #js [8.2 46.8])
                               :zoom (cond (seq (:points draft)) 12 lng (dec zoom) lon0 11 :else 6.5)
                               :maxPitch 75})]
    (set! (.-__ml node) ml)
    (set! (.-__map node) m)
    (set! (.-__pins node) [])
    (set! (.-__here node) (new (.-Marker ml) #js {:element (dom "div" "route-here")}))
    (set! (.-__style node) (style-key (props node)))
    (set! (.-__waiting node) (nil? lon0)) ; for the athlete's last activity, to start near it
    (.addControl m (new (.-AttributionControl ml) #js {:compact true}) "bottom-right")
    (.once m "load" (fn [] (some-> (.querySelector node ".maplibregl-ctrl-attrib") .-classList
                                   (.remove "maplibregl-compact-show"))))
    (.on m "dragstart" #(set! (.-__waiting node) false))
    (.on m "error" (fn [^js e] (js/console.warn (some-> (.-error e) .-message))))
    (.on m "style.load" (fn [] (draw-known! node) (draw-line! node) (when (:solid? (props node)) (set-3d! node false))))
    (.on m "moveend" (fn [] (let [c (.getCenter m)]
                              (reset! heat/camera {:lat (.-lat c) :lng (.-lng c) :zoom (inc (.getZoom m))
                                                   :bearing (.getBearing m) :pitch (.getPitch m)}))))
    (set! (.-__ready node) true)
    (draw-pins! node)
    (draw-with-the-line! node)
    (fit! node false)
    (charts/observe-resize! node #(.resize m))))

(defn- update! [^js node before]
  (let [{:keys [draft line gravel? solid? fit zoom here start] :as now} (props node)
        ^js m    (.-__map node)
        changed? (fn [& ks] (some #(not (identical? (get before %) (get now %))) ks))]
    (set! (.-__line node) line)
    (when (not= (style-key now) (.-__style node))
      (set! (.-__style node) (style-key now))
      (.setStyle m (clj->js (style now)) #js {:diff false}))
    (when (changed? :known) (draw-known! node))
    (when (changed? :line) (draw-line! node)) ; a style still loading draws it itself, on "style.load"
    (when (and (changed? :draft :line :vias) (not (.-__dragged node)))
      (when (not= draft (:draft before)) (close-popup! node))
      (draw-pins! node))
    (when (not= here (:here before)) (draw-here! node))
    (when (not= gravel? (:gravel? before))
      (doseq [id ["gravel-known" "gravel-assumed"] :when (.getLayer m id)]
        (.setLayoutProperty m id "visibility" (if gravel? "visible" "none"))))
    (when (not= solid? (:solid? before)) (set-3d! node true))
    (when (and start (.-__waiting node))
      (set! (.-__waiting node) false)
      (when (empty? (:points draft)) (.jumpTo m #js {:center (clj->js start) :zoom 11})))
    (when (not= zoom (:zoom before)) (if (> zoom (:zoom before)) (.zoomIn m) (.zoomOut m)))
    ;; once the panels have their new size
    (when (not= fit (:fit before)) (js/requestAnimationFrame #(when-not (.-__gone node) (fit! node true))))))

(defn view
  "Props: `:draft`, its `:line` and `:vias` (coach.routes), `:here` a place on it to mark, `:theme`, `:ground` (\"map\" or
  one of coach.heat's) with `:map-key`, `:gravel?`, `:solid?`, `:straight?` how a round trip is finished,
  `:start` where to begin without a route, `:known` the athlete's own tracks to show below it, `:act`.
  `:fit` and `:zoom` are counters: a new number shows the whole route, or goes nearer (up) or further (down)."
  [p]
  [:div.map.route-map
   {:replicant/key "route-map"
    :aria-label (t "Map. Tap to add a point to the route.")
    :data-version (str (hash (-> (dissoc p :act) (update :known count))))
    :replicant/on-render
    (fn [{:replicant/keys [life-cycle node]}]
      (let [^js node node before (.-__props node)]
        (case life-cycle
          :replicant.life-cycle/mount
          (do (set! (.-__props node) p)
              (set! (.-__line node) (:line p))
              (-> (vendor/maplibre)
                  (.then (fn [ml] (when-not (.-__gone node) (mount! node ml))))
                  (.catch (fn [e]
                            (js/console.error e)
                            (set! (.-textContent node) (t "The map could not be loaded: {0}" (ex-message e)))))))
          :replicant.life-cycle/update
          (do (set! (.-__props node) p)
              (set! (.-__line node) (:line p))
              (when (.-__ready node) (update! node before)))
          :replicant.life-cycle/unmount
          (charts/once-gone! node #(do (some-> (.-__release node) (.call))
                                       (some-> (.-__ro node) .disconnect)
                                       (some-> ^js (.-__map node) .remove)))
          nil)))}])
