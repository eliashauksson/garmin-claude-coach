(ns coach.route-map
  "The map of the route builder (coach.route-page), on MapLibre GL (coach.vendor): the ground, the route with its
  points to drag, all gravel around, 3D. It keeps no state of the route: it draws the props it gets, and tells what the
  athlete did through `:act` ([:add-point p], [:live draft] …).

  The own map and the route's look are coach.route-style's, light or dark as the theme; the other grounds are those of
  the Map tab (coach.heat)."
  (:require [coach.charts :as charts]
            [coach.heat :as heat]
            [coach.i18n :refer [t]]
            [coach.route :as route]
            [coach.route-draft :as draft]
            [coach.route-style :as route-style]
            [coach.vendor :as vendor]))

;; ---------------------------------------------------------------------------
;; The style

(defn- style [{:keys [theme ground gravel? map-key]}]
  (let [{:keys [max-native credit] :as g} (when-not (= "map" ground) (heat/ground-def ground map-key))]
    (route-style/style
     {:dark? (= "dark" theme) :gravel? gravel?
      :raster (when g {:tiles (heat/expand-subs g) :maxzoom max-native :attribution credit})
      :names? (= "satellite" ground)}))) ; the other maps have names of their own

;; ---------------------------------------------------------------------------
;; What is on it

(defn- draw-line! [^js node] (route-style/draw-line! (.-__map node) (.-__line node)))

(defn- draw-known!
  "Where the athlete has been, when that matters."
  [^js node]
  (when-let [^js known (.getSource ^js (.-__map node) "known")]
    (.setData known (route-style/collection (for [line (:known (.-__props node))]
                                             (route-style/line-feature line {}))))))

(defn- dom [tag class-name]
  (doto (js/document.createElement tag) (set! -className class-name)))

(defn- place [^js lng-lat] [(.-lng lng-lat) (.-lat lng-lat)])

(defn- props [^js node] (.-__props node))
(defn- act! [^js node & action] ((:act (props node)) (vec action)))

(defn- draw-offer!
  "A route the athlete is asked about: its way, dashed, and the summit it is for."
  [^js node]
  (let [{{:keys [line at label]} :offer} (props node) ^js m (.-__map node) ^js mark (.-__summit node)]
    (when-let [^js offer (.getSource m "offer")]
      (.setData offer (route-style/collection (when line [(route-style/line-feature line {})]))))
    (if at
      (do (set! (.-textContent (.getElement mark)) (str "▲ " label))
          (doto mark (.setLngLat (clj->js at)) (.addTo m)))
      (.remove mark))))

(defn- draw-section!
  "The section the athlete is changing: its part of the route, its marks, and the places the new way goes through."
  [^js node]
  (let [{{:keys [line marks through]} :section} (props node) ^js m (.-__map node)]
    (when-let [^js part (.getSource m "part")]
      (.setData part (route-style/collection (when (seq line) [(route-style/line-feature line {})]))))
    (doseq [^js mark (.-__marks node)] (.remove mark))
    (set! (.-__marks node)
          (vec (for [[places class-name] [[marks "route-mark"] [through "route-ghost"]] [lon lat] places]
                 (let [^js mark (new (.-Marker ^js (.-__ml node)) #js {:element (dom "div" class-name)})]
                   (doto mark (.setLngLat #js [lon lat]) (.addTo m))))))))

(defn- names-below-peaks!
  "The own map writes its summits' names where the triangles are: they move down for them."
  [^js node]
  (let [^js m (.-__map node) on? (:peaks? (props node))]
    (when (.getLayer m "peak")
      (.setLayoutProperty m "peak" "text-anchor" (if on? "top" "center"))
      (.setLayoutProperty m "peak" "text-offset" (if on? #js [0 0.9] #js [0 0])))))

(defn- close-popup!
  "Closes the open popup; whether there was one."
  [^js node]
  (when-let [^js p (.-__popup node)]
    (set! (.-__popup node) nil)
    (let [open? (.isOpen p)] (.remove p) open?)))

(defn- new-popup! [^js node]
  (close-popup! node)
  (new (.-Popup ^js (.-__ml node)) #js {:closeButton false :offset 18 :className "map-popup"}))

(defn- popup-row!
  "A button in the popup's `box`: closes it and does `f`."
  [^js node ^js box text f]
  (let [b (dom "button" "")]
    (set! (.-type b) "button")
    (set! (.-textContent b) text)
    (.addEventListener b "click" (fn [_] (close-popup! node) (f)))
    (.appendChild box b)))

(defn- show-popup! [^js node ^js p ^js box at]
  (.setLngLat p at)
  (.setDOMContent p box)
  (.addTo p (.-__map node))
  (set! (.-__popup node) p)
  ;; the buttons at the right lie over the map: move a popup out from under them
  (when-let [^js views (.querySelector (.closest node ".heat-base") ".route-views")]
    (let [over (- (.-right (.getBoundingClientRect (.getElement p))) (- (.-left (.getBoundingClientRect views)) 8))]
      (when (pos? over) (.panBy ^js (.-__map node) #js [over 0])))))

(defn- open-peak!
  "Which summit it is, and the way there."
  [^js node {:keys [lat lon] :as peak}]
  (let [p    (new-popup! node)
        box  (dom "div" "route-popup")
        text (fn [class-name s] (.appendChild box (doto (dom "div" class-name) (set! -textContent s))))]
    (text "map-popup-head" (heat/peak-title peak))
    (text "sub" (heat/peak-facts peak))
    (when (heat/bagged? peak) (text "sub" (heat/bagged-text peak)))
    (popup-row! node box (if (or (:loop? (props node)) (empty? (:points (:draft (props node)))))
                           (t "Start here")
                           (t "Add to the route"))
                #(act! node :tap [lon lat]))
    (show-popup! node p box #js [lon lat])))

(defn- open-popup!
  "What can be done with the route's point `i`."
  [^js node i]
  (let [{:keys [draft straight?]} (props node)
        p    (new-popup! node)
        n    (count (:points draft))
        box  (dom "div" "route-popup")
        row  (fn [text action] (popup-row! node box text #(act! node :change action)))]
    (row (t "Remove this point") #(draft/remove-point % i))
    (when (and (> n 1) (or (pos? i) (:closed draft)))
      (if (draft/straight? (nth (:points draft) i))
        (row (t "Follow roads and paths to here") #(draft/straighten % i false))
        (row (t "Straight line to here") #(draft/straighten % i true))))
    (when (and (zero? i) (> n 1) (not (:closed draft))) 
      (row (t "Close loop here") #(draft/close % straight?)))
    (when (and (pos? i) (:closed draft)) (row (t "Start here") #(draft/start-at % i)))
    (show-popup! node p box (.getLngLat ^js (nth (.-__pins node) i)))))

(defn- new-pin!
  "The marker of the route's point `i`: drag it to move the point, tap it for what else can be done with it."
  [^js node i]
  (let [el   (dom "div" "")
        ^js ml (.-__ml node)
        ^js m  (new (.-Marker ml) #js {:element el :draggable true})
        at   #(place (.getLngLat m))
        open (fn [^js e]
               (.stopPropagation e)
               (when-not (.-__dragged node)
                 (if (:section (props node)) (act! node :section-tap (at) true) (open-popup! node i))))]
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
  (let [{:keys [line draft offer]} (props node)
        ^js ml  (.-__ml node)
        ^js m   (.-__map node)
        points  (concat (or (seq line) (:points draft)) (:line offer))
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
             (let [{:keys [section]} (props node)
                   on? (and (on-line? node e) (not (on-pin? e)) (not (:redo? section)))]
               (set! (.. m getCanvas -style -cursor)
                     (cond section (if on? "pointer" "crosshair") (heat/peak-at node e) "pointer" on? "grab"
                           :else "crosshair"))
               (if on? (doto ghost (.setLngLat (.-lngLat e)) (.addTo m)) (.remove ghost))))))
    (.on m "mousedown"
         (fn [^js e]
           (when (and (zero? (.. e -originalEvent -button)) (not (:section (props node))) (not (on-pin? e))
                      (on-line? node e))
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
             (let [p (place (.-lngLat e)) peak (heat/peak-at node e)]
               (cond
                 (:section (props node)) (act! node :section-tap p (on-line? node e))
                 peak (open-peak! node peak)
                 (and (seq (:line (props node))) (on-line? node e))
                 (let [leg (leg-at node p)] (act! node :bend #(draft/insert-point % leg p)))
                 :else (act! node :tap p))))))))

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
    (set! (.-__summit node) (new (.-Marker ml) #js {:element (dom "div" "route-summit") :anchor "bottom"}))
    (set! (.-__peaks node) (when (:peaks? (props node)) []))
    (set! (.-__style node) (style-key (props node)))
    (set! (.-__waiting node) (nil? lon0)) ; for the athlete's last activity, to start near it
    (.addControl m (new (.-AttributionControl ml) #js {:compact true}) "bottom-right")
    (.once m "load" (fn [] (some-> (.querySelector node ".maplibregl-ctrl-attrib") .-classList
                                   (.remove "maplibregl-compact-show"))))
    (.on m "dragstart" #(set! (.-__waiting node) false))
    (.on m "error" (fn [^js e] (js/console.warn (some-> (.-error e) .-message))))
    (.on m "style.load" (fn []
                          (draw-known! node) (draw-line! node) (draw-offer! node) (draw-section! node)
                          (heat/put-peaks! node "route-way") (names-below-peaks! node)
                          (when (:solid? (props node)) (set-3d! node false))))
    (.on m "moveend" (fn [] (let [c (.getCenter m)]
                              (reset! heat/camera {:lat (.-lat c) :lng (.-lng c) :zoom (inc (.getZoom m))
                                                   :bearing (.getBearing m) :pitch (.getPitch m)}))
                       (when (.-__loaded node) (heat/load-peaks! node))))
    (set! (.-__ready node) true)
    (draw-pins! node)
    (draw-with-the-line! node)
    (fit! node false)
    (charts/observe-resize! node #(.resize m))))

(defn- update! [^js node before]
  (let [{:keys [draft line gravel? solid? fit zoom here start offer section peaks?] :as now} (props node)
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
    (when (not= offer (:offer before)) (draw-offer! node))
    (when (not= section (:section before)) (close-popup! node) (draw-section! node))
    (when (not= (:loop? now) (:loop? before)) (close-popup! node)) ; what its button does has changed
    (when (not= peaks? (:peaks? before))
      (close-popup! node)
      (heat/show-peaks! node peaks?)
      (names-below-peaks! node))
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
  `:peaks?` whether the summits show, `:loop?` whether a tap says where the loops start, `:offer` a route the athlete is
  asked about: {:line, :at a summit's place, :label its name}, `:section` the one being changed: {:line, :marks and
  :through [[lon lat] …], :redo? whether a tap is for the new way}, `:start` where to begin without a route, `:known`
  the athlete's own tracks to show below it, `:act`.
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
