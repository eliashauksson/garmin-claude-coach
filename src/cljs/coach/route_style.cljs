(ns coach.route-style
  "How a planned route looks on MapLibre GL: the own map (OpenFreeMap's vector tiles of OpenStreetMap), light or dark,
  and the route on it, coloured by its surface. Used by the route builder's map (coach.route-map), the picture of a
  shared route (coach.route-picture) and the page friends see (coach.shared-page), which must stay small: it needs
  nothing of the dashboard."
  (:require [coach.route :as route]))

(def terrain-tilejson "https://tiles.mapterhorn.com/tilejson.json")
(def terrain-credit "Terrain <a href=\"https://mapterhorn.com/attribution\">&copy; Mapterhorn</a>")

;; ---------------------------------------------------------------------------
;; The style

(def ^:private light
  {:land "#f3f2ec" :wood "#d3e3c8" :grass "#e6ecd9" :water "#a9cfe8" :town "#e9e7e2" :build "#dbd7d0" :road "#ffffff"
   :case "#cdc8bf" :big "#fbdc94" :track "#a68250" :path "#8d8579" :text "#3a3f4a" :halo "#ffffff" :rail "#b4b1ac"
   :shade "#5a5648" :shine "#ffffff" :relief 0.38 :line-case "#ffffff" :arrow-halo "#16181d"
   :paved "#2577d9" :gravel "#e08a12" :natural "#7a4a21" :straight "#a3278f" :wild "#00796b"
   :known "#5d6b82" :offer "#c91a59"})
(def ^:private dark
  {:land "#15181e" :wood "#18241d" :grass "#182019" :water "#1c3550" :town "#1b1f27" :build "#232833" :road "#3a4150"
   :case "#0f1115" :big "#566074" :track "#7d6a4b" :path "#6d7585" :text "#c3c8d2" :halo "#12151a" :rail "#444b5a"
   :shade "#000000" :shine "#3d4658" :relief 0.45 :line-case "#0f1115" :arrow-halo "#0f1115"
   :paved "#4c8dff" :gravel "#ffb547" :natural "#d08a56" :straight "#ee7fd8" :wild "#4ad3bd"
   :known "#a9b6cc" :offer "#ff6b9d"})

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
     {:id "part" :type "line" :source "part" :layout round
      :paint {:line-color (:offer c) :line-width (width 16 26) :line-opacity 0.45}}
     ;; under the route: only where it goes another way is it seen
     {:id "offer-case" :type "line" :source "offer" :layout round
      :paint {:line-color (:line-case c) :line-width (width 7 12)}}
     {:id "offer" :type "line" :source "offer" :layout {:line-join "round"}
      :paint {:line-color (:offer c) :line-width (width 4 7.5) :line-dasharray [1.6 0.9]}}
     {:id "route-case" :type "line" :source "whole" :layout round
      :paint {:line-color (:line-case c) :line-width (width 7 12)}}
     {:id "route" :type "line" :source "route" :filter ["<" ["get" "ground"] 3]
      :layout {:line-cap "butt" :line-join "round"}
      :paint {:line-width (width 4 7.5)
              :line-color ["match" ["get" "ground"] 0 (:paved c) 1 (:gravel c) (:natural c)]}}
     {:id "route-straight" :type "line" :source "route" :filter ["==" ["get" "ground"] 3] :layout {:line-join "round"}
      :paint {:line-width (width 4 7.5) :line-color (:straight c) :line-dasharray [1.6 0.9]}}
     {:id "route-wild" :type "line" :source "route" :filter ["==" ["get" "ground"] 4] :layout {:line-join "round"}
      :paint {:line-width (width 4 7.5) :line-color (:wild c) :line-dasharray [0.7 0.7]}}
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

(defn style
  "The map's style. `:dark?`; `:raster`, another ground in place of the own map: {:tiles :maxzoom :attribution}, with
  `:names?` when it has none of its own; `:gravel?` shows every unpaved way."
  [{:keys [dark? raster names? gravel?]}]
  (let [c   (if dark? dark light)
        dem {:type "raster-dem" :url terrain-tilejson :encoding "terrarium" :tileSize 512}]
    {:version 8
     :glyphs  "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"
     :sources (cond-> {:osm   {:type "vector" :url "https://tiles.openfreemap.org/planet"}
                       :land  (assoc dem :attribution terrain-credit)
                       :known {:type "geojson" :data no-data} ; where the athlete has been, only in the builder
                       :offer {:type "geojson" :data no-data} ; a route the athlete is asked about, only there too
                       :part  {:type "geojson" :data no-data} ; the section being changed, only there too
                       :whole {:type "geojson" :data no-data}
                       :route {:type "geojson" :data no-data}}
                (not raster) (assoc :hills dem) ; the shading and the 3D need a source each
                raster       (assoc :ground (merge {:type "raster" :tileSize 256} raster)))
     :layers  (vec (concat [{:id "land" :type "background" :paint {:background-color (:land c)}}]
                           (if raster [{:id "ground" :type "raster" :source "ground"}] (own-ground c))
                           (all-gravel c gravel?)
                           (route-layers c)
                           (cond (not raster) (labels c) names? (rest (labels light)))
                           (route-top c)))}))

;; ---------------------------------------------------------------------------
;; The line

(defn line-feature [points properties]
  #js {:type "Feature" :properties (clj->js properties)
       :geometry #js {:type "LineString" :coordinates (into-array (map (fn [[lon lat]] #js [lon lat]) points))}})

(defn collection [features] #js {:type "FeatureCollection" :features (into-array features)})

(defn draw-line!
  "Puts the route's line on a map with this style."
  [^js m line]
  (when-let [^js whole (.getSource m "whole")]
    (.setData whole (collection (when (seq line) [(line-feature line {})])))
    (.setData ^js (.getSource m "route")
              (collection (for [{:keys [ground assumed points]} (when (seq line) (route/pieces line))]
                            (line-feature points {:ground ground :assumed assumed}))))))
