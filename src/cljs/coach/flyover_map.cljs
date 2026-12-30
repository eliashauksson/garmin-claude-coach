(ns coach.flyover-map
  "Draws the flight over a route (coach.flyover) and saves it as a video (coach.video). MapLibre draws the satellite map
  on the terrain, and each of its pictures is copied to a canvas of the film's size, which gets the texts. That canvas
  is what the page shows, scaled to fit, and what is filmed, so the film is what was seen.

  The player is `.-__fly` on the element; the page sends it `command!`s, and it tells the page its phase with the
  action :flyover-state: loading, playing, paused, ended, saving (with :done, in per cent; then ended, with the :file),
  short (no flight over so short a route) or failed (with the :error). Beside its phase it tells whether the browser
  :can-save?."
  (:require [coach.canvas-text :as canvas-text :refer [fit-text!]]
            [coach.charts :as c]
            [coach.files :as files]
            [coach.flyover :as flyover]
            [coach.heat :as heat]
            [coach.i18n :refer [t]]
            [coach.route-style :as route-style]
            [coach.ui :as ui]
            [coach.vendor :as vendor]
            [coach.video :as video]))

(def sizes "The film's width and height for each shape." {"upright" [720 1280] "wide" [1280 720]})
(def ^:private short-side 720)
(def ^:private credit "In every frame, as the owners of the pictures ask for it."
  "Imagery © Esri and its licensors · Terrain © Mapterhorn")
(def ^:private patience-ms "How long a frame may wait for its map." 20000)
(def ^:private tries "How often a frame asks again for tiles that failed." 3)

(defn- tell! [^js fly state]
  (when-not (.-gone fly) (@heat/action-handler [:flyover-state state])))

;; ---------------------------------------------------------------------------
;; The map

(defn- lon-lats [points] (into-array (map (fn [[lat lon]] #js [lon lat]) points)))

(defn- style [points color]
  (let [dem #js {:type "raster-dem" :url route-style/terrain-tilejson :tileSize 512 :encoding "terrarium"}]
    #js {:version 8
         :sources #js {:sat #js {:type "raster" :tiles #js [heat/satellite-url] :tileSize 256 :maxzoom 18}
                       :dem dem
                       :route #js {:type "geojson" :lineMetrics true
                                   :data #js {:type "Feature" :properties #js {}
                                              :geometry #js {:type "LineString" :coordinates (lon-lats points)}}}}
         :terrain #js {:source "dem" :exaggeration 1}
         :sky (clj->js {"sky-color" "#9cc3e6" "horizon-color" "#e8eef4" "fog-color" "#e8eef4"
                        "sky-horizon-blend" 0.6 "horizon-fog-blend" 0.6 "fog-ground-blend" 0.85})
         :layers (clj->js
                  (into [{:id "bg" :type "background" :paint {"background-color" "#0f1115"}}
                         {:id "sat" :type "raster" :source "sat" :paint {"raster-fade-duration" 0}}]
                        (for [[id width color] [["edge" 10 "#ffffff"] ["line" 6 color]]]
                          {:id id :type "line" :source "route" :layout {"line-join" "round"}
                           :metadata {:color color}
                           :paint {"line-width" width "line-gradient" ["step" ["line-progress"] color 1 color]}})))}))

(defn- up-to "The line's colour up to the share `p` of the route, and nothing after it." [color p]
  (let [none "rgba(0,0,0,0)"]
    (if (pos? p)
      #js ["step" #js ["line-progress"] color (min p 0.99999) none]
      #js ["step" #js ["line-progress"] none 1 none])))

(defn- zoom-for "The zoom at which `width-m` metres are as wide as the film's shorter side." [lat width-m]
  (min 17 (js/Math.log2 (/ (* 78271.517 (js/Math.cos (/ (* lat js/Math.PI) 180)) short-side) width-m))))

(defn- show!
  "Moves the map to the film's second `s`; it is drawn with the map's next picture."
  [^js fly s]
  (let [^js m (.-map fly)
        {:keys [lat lon alt width-m pitch bearing progress] :as now} (flyover/at (.-route fly) s)]
    (set! (.-s fly) s)
    (set! (.-now fly) now)
    (.jumpTo m (cond-> #js {:center #js [lon lat] :zoom (zoom-for lat width-m) :pitch pitch :bearing bearing
                            :padding (.-padding fly)}
                 alt (doto (aset "elevation" alt))))
    (doseq [[id color] [["edge" "#ffffff"] ["line" (.-color fly)]]]
      (.setPaintProperty m id "line-gradient" (up-to color progress)))
    (.triggerRepaint m)))

;; ---------------------------------------------------------------------------
;; The film's canvas

(defn- shade! "A dark veil from `y0`, where it is clear, to `y1`." [^js ctx w y0 y1 strength]
  (let [veil (.createLinearGradient ctx 0 y0 0 y1)]
    (.addColorStop veil 0 "rgba(10,12,16,0)")
    (.addColorStop veil 1 (str "rgba(10,12,16," strength ")"))
    (set! (.-fillStyle ctx) veil)
    (.fillRect ctx 0 (min y0 y1) w (abs (- y1 y0)))))

(defn- dot! [^js ctx x y r color]
  (.beginPath ctx)
  (.arc ctx x y r 0 (* 2 js/Math.PI))
  (set! (.-fillStyle ctx) color)
  (.fill ctx))

(defn- profile!
  "The route's heights in the box, its first `share` in the sport's colour."
  [^js ctx points [x y w h] share color]
  (let [n    (count points)
        alts (map peek points)
        low  (apply min alts)
        span (max 50 (- (apply max alts) low))
        shape! (fn []
                 (.beginPath ctx)
                 (.moveTo ctx x (+ y h))
                 (doseq [[i a] (map-indexed vector alts)]
                   (.lineTo ctx (+ x (* w (/ i (dec n)))) (- (+ y h) 3 (* (- h 3) (/ (- a low) span)))))
                 (.lineTo ctx (+ x w) (+ y h))
                 (.closePath ctx))]
    (shape!)
    (set! (.-fillStyle ctx) "rgba(255,255,255,.28)")
    (.fill ctx)
    (.save ctx)
    (.beginPath ctx)
    (.rect ctx x y (* w share) h)
    (.clip ctx)
    (shape!)
    (set! (.-fillStyle ctx) color)
    (.fill ctx)
    (.restore ctx)))

(defn- metres "Whole metres; never \"-0 m\"." [x] (str (ui/thousands (+ 0 (js/Math.round x))) " m"))

(defn- highlight-text "[label value] of a highlight." [{:keys [kind value]} family]
  (case kind
    :highest [(t "Highest point") (metres value)]
    :fastest (if (= :run family)
               [(t "Fastest minute") (str (ui/pace value) " /km")]
               [(t "Top speed") (str (ui/kmh value) " km/h")])))

(defn- box! [^js ctx x y w h r color]
  (.beginPath ctx)
  (.moveTo ctx (+ x r) y)
  (doseq [[x1 y1 x2 y2] [[(+ x w) y (+ x w) (+ y h)] [(+ x w) (+ y h) x (+ y h)] [x (+ y h) x y] [x y (+ x w) y]]]
    (.arcTo ctx x1 y1 x2 y2 r))
  (.closePath ctx)
  (set! (.-fillStyle ctx) color)
  (.fill ctx))

(def ^:private label-size [230 92])

(defn- label-spots
  "Where the labels stand: above their points and inside the picture between `top` and `foot`, a later one above an
  earlier one that it would cover."
  [points w top foot]
  (let [[lw lh] label-size]
    (reduce (fn [spots [px py]]
              (let [x (max 20 (min (- w lw 20) (- px (/ lw 2))))
                    y (max top (min (- foot lh) (- py lh 46)))]
                (conj spots (reduce (fn [[x y] [ox oy]]
                                      (if (and (< (abs (- x ox)) (+ lw 8)) (< (abs (- y oy)) (+ lh 8)))
                                        [x (if (>= (- oy lh 10) top) (- oy lh 10) (+ oy lh 10))]
                                        [x y]))
                                    [x y] spots))))
            [] points)))

(defn- highlights!
  "A pin on each highlight the flight has reached, and its label while `labels` says so."
  [^js ctx ^js m {:keys [highlights]} {:keys [progress labels]} {:keys [family]} {:keys [w top foot color]}]
  (let [points (mapv (fn [{[lat lon] :at}] (let [^js p (.project m #js [lon lat])] [(.-x p) (.-y p)])) highlights)
        spots  (label-spots points w top foot)
        [lw lh] label-size]
    (doseq [[[x y] light] (map vector points highlights) :when (>= progress (:progress light))]
      (dot! ctx x y 9 "#ffffff")
      (dot! ctx x y 5 "#0f1115"))
    ;; all stems first: one may pass behind the other label
    (doseq [[[px py] [x y] strength] (map vector points spots labels) :when (pos? strength)]
      (set! (.-globalAlpha ctx) strength)
      (.beginPath ctx)
      (.moveTo ctx (max (+ x 20) (min (- (+ x lw) 20) px)) (+ y (/ lh 2)))
      (.lineTo ctx px (- py 9))
      (set! (.-strokeStyle ctx) "#ffffff")
      (set! (.-lineWidth ctx) 3)
      (.stroke ctx))
    (doseq [[[x y] light strength] (map vector spots highlights labels)
            :when (pos? strength)
            :let [[label value] (highlight-text light family)]]
      (set! (.-globalAlpha ctx) strength)
      (box! ctx x y lw lh 14 "rgba(15,17,21,.92)")
      (box! ctx x (+ y 20) 6 (- lh 40) 3 color)
      (fit-text! ctx label {:x (+ x 24) :y (+ y 34) :w (- lw 40) :size 21 :weight 700 :color "--text-2"})
      (fit-text! ctx value {:x (+ x 24) :y (+ y 74) :w (- lw 40) :size 36 :weight 800 :color "--text"}))
    (set! (.-globalAlpha ctx) 1)))

(defn- numbers
  "[label value] of what is shown at this moment. The distance and the climbing are the activity's own totals at the
  end, not what the route adds up to."
  [{:keys [progress climbed here]} {:keys [distance climb]}]
  (cond-> [[(t "Distance") (str (.toFixed (/ (* progress distance) 1000) 1) " km")]]
    (peek here)         (conj [(t "Altitude") (metres (peek here))])
    (and climbed climb) (conj [(t "Elevation gain") (metres (* climbed climb))])))

(defn- paint!
  "The map's picture and the texts on the film's canvas."
  [^js fly]
  (when-let [{:keys [here progress] :as now} (.-now fly)]
    (let [^js film (.-film fly) ^js ctx (.getContext film "2d") ^js m (.-map fly)
          w (.-width film) h (.-height film)
          {:keys [title sub] :as facts} (.-facts fly)
          color  (.-color fly)
          ^js at (.project m #js [(second here) (first here)])
          margin 40
          room   (- w margin margin)
          wide?  (> w h)
          foot   (- h (if wide? 145 200))]
      (.drawImage ctx (.getCanvas m) 0 0 w h)
      (dot! ctx (.-x at) (.-y at) 13 "#ffffff")
      (dot! ctx (.-x at) (.-y at) 8 color)
      (shade! ctx w 190 0 0.7)
      (shade! ctx w (- h 380) h 0.9)
      (binding [c/*tokens* (.-node fly)]
        (highlights! ctx m (.-route fly) now facts {:w w :top 140 :foot (- foot 90) :color color})
        (fit-text! ctx title {:x margin :y 78 :w room :size 40 :weight 800 :color "--text"})
        (fit-text! ctx sub {:x margin :y 114 :w room :size 24 :weight 600 :color "--text"})
        (doseq [[i [label value]] (map-indexed vector (numbers now facts))
                :let [column (/ (min room 760) 3) x (+ margin (* i column))]]
          (fit-text! ctx label {:x x :y (- foot 42) :w (- column 16) :size 22 :weight 700 :color "--text"})
          (fit-text! ctx value {:x x :y foot :w (- column 16) :size 40 :weight 800 :color "--text"}))
        (when (seq (.-profile fly))
          (profile! ctx (.-profile fly) [margin (+ foot 24) room (if wide? 60 100)] progress color))
        (fit-text! ctx credit {:x margin :y (- h 26) :w room :size 16 :weight 600 :color "--text"})))))

;; ---------------------------------------------------------------------------
;; Playing

(defn- play! [^js fly]
  (when (>= (.-s fly) (.-seconds fly)) (set! (.-s fly) 0))
  (set! (.-playing fly) true)
  (tell! fly {:phase "playing" :error nil})
  (let [before (volatile! nil)
        step (fn step [now]
               (when (and (.-playing fly) (not (.-gone fly)))
                 ;; a page that was in the background goes on where it was
                 (let [s (min (.-seconds fly) (+ (.-s fly) (if @before (min 0.1 (/ (- now @before) 1000)) 0)))]
                   (vreset! before now)
                   (show! fly s)
                   (if (< s (.-seconds fly))
                     (js/requestAnimationFrame step)
                     (do (set! (.-playing fly) false)
                         (tell! fly {:phase "ended"}))))))]
    (js/requestAnimationFrame step)))

(defn- pause! [^js fly]
  (set! (.-playing fly) false)
  (tell! fly {:phase "paused"}))

(defn- when-idle!
  "Runs `move!`, which changes the map, and returns a promise of everything of the map being there. While the page is
  in the background the browser draws nothing, and that time doesn't count."
  [^js fly move!]
  (js/Promise.
   (fn [resolve reject]
     (let [^js m (.-map fly)
           waited (volatile! 0)
           timer  (volatile! nil)
           done   (fn [] (js/clearInterval @timer) (resolve nil))]
       (vreset! timer (js/setInterval
                       (fn []
                         (when-not js/document.hidden (vswap! waited + 1000))
                         (when (or (.-gone fly) (.-cancelled fly) (> @waited patience-ms))
                           (js/clearInterval @timer)
                           (.off m "idle" done)
                           (if (or (.-gone fly) (.-cancelled fly))
                             (resolve nil) ; nobody wants the picture any more
                             (reject (js/Error. (t "the map servers aren't responding"))))))
                       1000))
       (move!)
       (.once m "idle" done)))))

(defn- ask-again!
  "Asks for the tiles that failed once more; those that are out of the picture by now don't matter."
  [^js fly]
  (let [^js m (.-map fly) failed (.-failed fly)]
    (set! (.-failed fly) [])
    (doseq [[source ^js tile] failed]
      (.refreshTiles m source #js [(.. tile -tileID -canonical)])
      ;; MapLibre takes a tile that is asked for again for one it can draw, and this one has no picture yet
      (when (= "expired" (.-state tile)) (set! (.-state tile) "loading")))
    (.triggerRepaint m)))

(defn- still!
  "A promise of second `s` on the film's canvas, with all of its map: MapLibre counts a tile that failed as done, so
  those are asked for again, and the promise fails when they keep failing."
  [^js fly s]
  (let [complete! (fn complete! [n]
                    (cond
                      (or (empty? (.-failed fly)) (.-gone fly) (.-cancelled fly)) nil
                      (= n tries) (throw (js/Error. (t "the map servers aren't responding")))
                      :else (-> (js/Promise. (fn [resolve] (js/setTimeout resolve (* 1000 n))))
                                (.then #(when-not (.-gone fly) (when-idle! fly (fn [] (ask-again! fly)))))
                                (.then #(complete! (inc n))))))]
    (.then (when-idle! fly #(show! fly s)) #(complete! 0))))

(defn- file-name [{:keys [title date]}]
  (str date " " (.trim (.replace title (js/RegExp. "[^\\p{L}\\p{N} _-]+" "gu") " ")) ".mp4"))

(defn- save! [^js fly]
  (set! (.-playing fly) false)
  (set! (.-cancelled fly) false)
  (tell! fly {:phase "saving" :done 0 :error nil})
  (let [shown (volatile! 0)]
    (-> (video/record! {:canvas     (.-film fly)
                        :seconds    (.-seconds fly)
                        :draw       #(still! fly %)
                        :cancelled? #(or (.-gone fly) (.-cancelled fly))
                        :file-name  (file-name (.-facts fly))
                        :progress   (fn [share]
                                      (let [percent (js/Math.floor (* 100 share))]
                                        (when (not= percent @shown)
                                          (vreset! shown percent)
                                          (tell! fly {:done percent}))))})
        (.then (fn [file]
                 ;; the film's last picture is a moment before its end
                 (when file (set! (.-s fly) (.-seconds fly)))
                 (tell! fly (if file {:phase "ended" :file file} {:phase "paused"}))))
        (.catch (fn [^js e]
                  (js/console.error "Video not saved" e)
                  (tell! fly {:phase "paused" :error (t "The video could not be saved: {0}" (.-message e))}))))))

;; ---------------------------------------------------------------------------
;; The element

(defn- fit! "Scales the film's canvas so that all of it is in the element." [^js node ^js film]
  (let [k (min (/ (.-clientWidth node) (.-width film)) (/ (.-clientHeight node) (.-height film)))]
    (set! (.. film -style -width) (str (* k (.-width film)) "px"))
    (set! (.. film -style -height) (str (* k (.-height film)) "px"))))

(defn- look-over!
  "A promise of the route with a camera that no mountain blocks: loads the terrain around the whole route once, from
  high above. Without it (slow map servers) the route stays as it is."
  [^js fly]
  (let [^js m (.-map fly)
        {:keys [whole width-m] :as route} (.-route fly)
        [w h] [(.-width (.-film fly)) (.-height (.-film fly))]
        reach (/ (* 1.5 h) (min w h))
        {:keys [lat lon]} whole]
    (-> (when-idle! fly #(.jumpTo m #js {:center #js [lon lat] :pitch 0 :bearing 0
                                         :zoom (zoom-for lat (+ (:width-m whole) (* 2 reach width-m)))}))
        (.then (fn [_]
                 (when-not (.-gone fly)
                   (set! (.-route fly)
                         (flyover/clear-view route (fn [lat lon] (.queryTerrainElevation m #js [lon lat])) reach)))))
        (.catch (fn [_])))))

(defn- start! [^js ml ^js fly points still?]
  (let [^js m (new (.-Map ml)
                   #js {:container (.-ground fly) :style (style points (.-color fly)) :interactive false
                        :attributionControl false :fadeDuration 0 :pixelRatio 1 :maxPitch 80})]
    (set! (.-map fly) m)
    ;; the camera's height comes from the smoothed route; over the bare ground it would jump with every bump
    (.setCenterClampedToGround m (nil? (peek (first points))))
    (.on m "render" #(paint! fly))
    (.on m "error" (fn [^js e]
                     (js/console.warn "Flyover map" (some-> e .-error .-message))
                     (when-let [^js tile (.-tile e)]
                       (set! (.-failed fly) (conj (.-failed fly) [(.-sourceId e) tile])))))
    (.once m "load"
           (fn []
             (-> (look-over! fly)
                 (.then #(still! fly (if still? (.-seconds fly) 0)))
                 (.catch (fn [_]))      ; slow map servers: it plays with what is there
                 (.then #(when-not (.-gone fly)
                           (if still? (tell! fly {:phase "ended"}) (play! fly)))))))))

(defn- mount! [^js node {:keys [stream hide? shape color facts]}]
  (let [[w h]  (sizes shape)
        wide?  (= "wide" shape)
        route  (some-> (flyover/route stream (:family facts) (if hide? flyover/hidden-m 0))
                       ;; the numbers cover more of a wide picture's height
                       (cond-> wide? (update-in [:whole :width-m] * 1.4)))
        ground (js/document.createElement "div")
        film   (js/document.createElement "canvas")
        still? (.-matches (js/matchMedia "(prefers-reduced-motion: reduce)"))
        points (:points route)
        fly    #js {:node node :route route :seconds (:seconds route) :ground ground :film film :s 0
                    :failed [] ; [source tile] of the map's tiles that didn't come
                    :color (binding [c/*tokens* node] (c/css-var color))
                    :facts (update facts :distance #(or % (:length-m route)))
                    :profile (when (peek (first points)) (take-nth 16 points))
                    :padding #js {:top 60 :bottom (if wide? 210 260) :left 0 :right 0}}]
    (set! (.-__fly node) fly)
    (if-not route
      (js/setTimeout #(tell! fly {:phase "short"}))
      (do
        (set! (.-className ground) "flyover-ground")
        (set! (.. ground -style -width) (str w "px"))
        (set! (.. ground -style -height) (str h "px"))
        (set! (.-className film) "flyover-film")
        (set! (.-width film) w)
        (set! (.-height film) h)
        (.append node ground film)
        (fit! node film)
        (c/observe-resize! node #(fit! node film))
        (-> (video/supported? w h)
            (.then #(tell! fly {:can-save? %}))
            (.catch (fn [_]))) ; saving will say what is wrong
        (-> (js/Promise.all #js [(vendor/maplibre) (canvas-text/load-fonts)])
            (.then (fn [[ml]] (when-not (.-gone fly) (start! ml fly points still?))))
            (.catch (fn [^js e]
                      (js/console.error e)
                      (tell! fly {:phase "failed"
                                  :error (t "The 3D map could not be loaded: {0}" (ex-message e))}))))))))

(defn stage
  "The film, playing in the space it gets. `props`: the activity's GPS `:stream`, whether to `:hide?` its ends, the
  `:shape` (`sizes`), the sport's `:color` (a CSS variable) and the `:facts`
  {:title :sub :date :family :distance :climb}. Another shape or other ends are another film."
  [id {:keys [hide? shape] :as props}]
  [:div.flyover-stage
   {:replicant/key (str "flyover|" id "|" shape "|" hide?)
    :role "img" :aria-label (t "Flyover of {0}" (:title (:facts props)))
    :replicant/on-render
    (fn [{:replicant/keys [life-cycle] :as hook}]
      (let [^js node (:replicant/node hook)]
        (case life-cycle
          :replicant.life-cycle/mount (mount! node props)
          :replicant.life-cycle/unmount (when-let [^js fly (.-__fly node)]
                                          (set! (.-gone fly) true)
                                          (some-> (.-map fly) .remove))
          nil)))}])

(defn command!
  "play, pause, save, cancel; `file` is the finished film for download and share."
  [[what file]]
  (when-let [^js fly (some-> (js/document.querySelector ".flyover-stage") .-__fly)]
    (case what
      "play"     (play! fly)
      "pause"    (pause! fly)
      "save"     (save! fly)
      "cancel"   (set! (.-cancelled fly) true)
      "download" (files/save! file)
      "share"    (files/share! file false))))
