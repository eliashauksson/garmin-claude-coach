(ns coach.motion-map
  "The animation Place by place: at the place with the most activities all routes start at once, on the map; then the
  camera flies to the place with the second most, and so on, and at the end up to the map with all of them. When each
  place has its turn and how a flight goes is coach.motion's; the routes come from `/api/animation/places`.

  At a place the camera begins near and rises as the routes grow, so that none ever leaves the picture.

  Three canvases lie on each other. `ground` is the map: we draw its tiles ourselves, as the camera needs them at every
  height and in step with the lines. All routes of a place run at the same time, so a frame only adds the piece each has
  gone since the last one: `lines` keeps them, drawn for a camera a little higher than now and enlarged by the browser
  until the camera is there (`bake!`). `heads` has all that moves."
  (:require [coach.i18n :refer [t]]
            [coach.motion :as motion]
            [coach.motion-canvas :as mc]
            [coach.track :as track]
            [coach.ui :as ui]))

(def ^:private nearest-zoom 15)
(def ^:private ground-alpha "How strong the map is behind the routes; app.css has the same for the page." 0.6)
(def ^:private tail "How long the bright end of a running line is, in pixels." 34)

(defn- mix [a b f] (+ a (* f (- b a))))
(defn- clamp [x] (max 0 (min 1 x)))
(defn- smooth [x] (* x x (- 3 (* 2 x))))

;; ---------------------------------------------------------------------------
;; Views: {:x :y :zoom}, the picture's middle in pixels of the whole world at zoom 0, as web maps draw it (256 wide)

(defn- mercator! "Puts a place into `out`, in pixels of the world at zoom 0." [lat lon ^js out]
  (let [sine (js/Math.sin (* lat (/ js/Math.PI 180)))]
    (aset out 0 (* 256 (+ 0.5 (/ lon 360))))
    (aset out 1 (* 256 (- 0.5 (/ (js/Math.log (/ (+ 1 sine) (- 1 sine))) (* 4 js/Math.PI)))))
    out))

(defn- on-picture! "Puts a place into `out`, in pixels of the picture `view`." [^js scene view lat lon ^js out]
  (let [scale (js/Math.pow 2 (:zoom view))]
    (mercator! lat lon out)
    (aset out 0 (+ (/ (.-w scene) 2) (* scale (- (aget out 0) (:x view)))))
    (aset out 1 (+ (/ (.-h scene) 2) (* scale (- (aget out 1) (:y view)))))
    out))

(defn- view-of
  "The view that shows `box` [x0 y0 x1 y1], in pixels of the world, with room at the edges, where the picture
  fades out."
  [^js scene [x0 y0 x1 y1]]
  (let [fits (fn [side size] (js/Math.log2 (/ side (max 1e-9 size))))]
    {:x (/ (+ x0 x1) 2) :y (/ (+ y0 y1) 2)
     :zoom (max 0 (min nearest-zoom
                       (fits (* 0.92 (.-w scene)) (- x1 x0))
                       (fits (* 0.74 (.-h scene)) (- y1 y0))))}))

;; ---------------------------------------------------------------------------
;; The ground

(defn- darkened
  "A canvas with the tile's `image` in the dark of the animations. A tile has few colours, so each is worked out once."
  [^js image ^js known]
  (let [canvas (js/document.createElement "canvas")
        side   (.-naturalWidth image)
        ctx    (do (set! (.-width canvas) side) (set! (.-height canvas) side) (.getContext canvas "2d"))
        _      (.drawImage ctx image 0 0)
        pixels (.getImageData ctx 0 0 side side)
        ^js v  (.-data pixels)]
    (loop [i 0]
      (when (< i (.-length v))
        (let [r (aget v i) g (aget v (+ i 1)) b (aget v (+ i 2))
              k (+ (* 65536 r) (* 256 g) b)
              ^js c (or (.get known k) (let [c (into-array (motion/dark [r g b]))] (.set known k c) c))]
          (aset v i (aget c 0)) (aset v (+ i 1) (aget c 1)) (aset v (+ i 2) (aget c 2))
          (recur (+ i 4)))))
    (.putImageData ctx pixels 0 0)
    canvas))

;; the map tiles asked for since the page was loaded, {"z/x/y" #js {:canvas}}, their colours, and the scene that plays
(defonce ^:private tiles (js/Map.))
(defonce ^:private colours (js/Map.))
(def ^:private most-tiles "The oldest go beyond this many, 80 MB; the browser keeps its own copies." 300)
(defonce ^:private failed (js/Map.)) ; {"z/x/y" #js {:at :times}}
(def ^:private pause-ms "A tile that failed isn't asked for again before this; for a film sooner." 30000)
(defonce ^:private playing #js {:scene nil})

(defn- arrived! "Has the scene draw its map again with the new tile." []
  (when-let [^js scene (.-scene playing)]
    (set! (.-drawn scene) nil)
    ;; without this an animation that is over would stay without it
    (when (and (not (.-sharp scene)) (>= (.-s scene) (.-total scene)) (not (.-stopped scene)))
      ((.-frame scene) scene))))

(defn- may-ask? [k]
  (let [^js last-time (.get failed k)]
    (or (nil? last-time)
        (> (- (js/Date.now) (.-at last-time)) (if (some-> ^js (.-scene playing) .-sharp) 1000 pause-ms)))))

(defn- tile! "The canvas of a tile, asked for on the first use; nil until it is there."
  [z x y]
  (let [k (str z "/" x "/" y)]
    (if-let [^js tile (.get tiles k)]
      (.-canvas tile)
      (when (may-ask? k)
        (let [image (js/Image.) tile #js {:canvas nil}]
          (set! (.-onload image) (fn []
                                   (set! (.-canvas tile) (darkened image colours))
                                   (.delete failed k)
                                   (arrived!)))
          (set! (.-onerror image) (fn [_]
                                    (.delete tiles k)
                                    (.set failed k #js {:at    (js/Date.now)
                                                        :times (inc (or (some-> ^js (.get failed k) .-times) 0))})))
          (when (>= (.-size tiles) most-tiles) (.delete tiles (.-value (.next (.keys tiles)))))
          ;; without it the browser won't let us read the pixels
          (set! (.-crossOrigin image) "anonymous")
          (set! (.-src image) (str "https://tile.openstreetmap.org/" k ".png"))
          (.set tiles k tile)
          nil)))))

(defn- there "The canvas of a tile that has come." [z x y] (some-> ^js (.get tiles (str z "/" x "/" y)) .-canvas))

(defn- each-tile
  "Calls `f` with x, y and the place and side on the picture of every tile of the level `z` that `view` shows."
  [^js scene view z f]
  (let [n    (js/Math.pow 2 z)
        side (* 256 (js/Math.pow 2 (- (:zoom view) z)))
        left (- (/ (.-w scene) 2) (* side n (/ (:x view) 256)))
        top  (- (/ (.-h scene) 2) (* side n (/ (:y view) 256)))]
    (doseq [x (range (js/Math.floor (/ (- left) side)) (js/Math.ceil (/ (- (.-w scene) left) side)))
            y (range (max 0 (js/Math.floor (/ (- top) side))) (min n (js/Math.ceil (/ (- (.-h scene) top) side))))]
      (f (mod x n) y (+ left (* side x)) (+ top (* side y)) side))))

(defn- level "The tiles' level for a view that stands still." [view] (max 0 (js/Math.round (:zoom view))))

(defn- flight-level
  "Under way only every second level, and none too fine: few tiles, that many flights share."
  [view]
  (* 2 (js/Math.floor (/ (level view) 2))))

(defn- fetch! "Asks for a view's tiles before its turn." [^js scene view z]
  (each-tile scene view z (fn [x y _ _ _] (tile! z x y))))

(defn- draw-tiles!
  "Draws the tiles of the level `z`. `fill?` asks for missing ones and puts a piece of a coarser one in their place.
  A film, which waits for them, asks for all it shows and counts the missing."
  [^js scene view z fill?]
  (let [^js ctx (.-ground scene)
        ask?    (or fill? (.-sharp scene))]
    (each-tile
     scene view z
     (fn [x y left top side]
       (let [tile (if ask? (tile! z x y) (there z x y))
             put! (fn [tile sx sy s] (.drawImage ctx tile sx sy s s left top (+ side 0.5) (+ side 0.5)))]
         (when (and ask? (not tile))
           (.push (.-missing scene) (str z "/" x "/" y)))
         (cond
           tile  (put! tile 0 0 256)
           fill? (loop [up 1]
                   (when (<= up z)
                     (let [k     (js/Math.pow 2 up)
                           above (there (- z up) (js/Math.floor (/ x k)) (js/Math.floor (/ y k)))]
                       (if above
                         (put! above (* (/ 256 k) (mod x k)) (* (/ 256 k) (mod y k)) (/ 256 k))
                         (recur (inc up))))))))))))

(defn missing
  "How many tiles the picture still lacks. One that failed is asked for again with the next frame after its pause.
  Throws when that didn't help twice."
  [^js scene]
  (let [^js keys (.-missing scene)]
    (when (.some keys #(<= 3 (or (some-> ^js (.get failed %) .-times) 0)))
      (throw (js/Error. (t "Part of the map could not be loaded."))))
    (when (.some keys #(and (not (.has tiles %)) (may-ask? %))) (set! (.-drawn scene) nil))
    (.-length keys)))

(defn forgive! "Forgets which tiles failed, for a new try." [] (.clear failed))

(defn- ground!
  "Draws the map for `view`. In a flight `ends` are the two views it connects: near them their own finer tiles come
  through as far as they are there (a film waits for them), so that neither start nor landing is a jump."
  [^js scene view ends]
  (let [^js ctx (.-ground scene)]
    (when-not (= [view ends] (.-drawn scene))
      (set! (.-drawn scene) [view ends])
      (set! (.-missing scene) #js [])
      (.clearRect ctx 0 0 (.-w scene) (.-h scene))
      (set! (.-globalAlpha ctx) 1)
      (if ends
        (draw-tiles! scene view (flight-level view) true)
        ;; around the change from one level to the next both show, or the map would jump under the rising camera
        (let [z    (level view)
              more (- (:zoom view) z) ; -0.5 to 0.5
              near (- 1 (/ (- 0.5 (js/Math.abs more)) 0.2))]
          (draw-tiles! scene view z true)
          (when (pos? near)
            (set! (.-globalAlpha ctx) (* 0.5 near))
            (draw-tiles! scene view (max 0 (if (pos? more) (inc z) (dec z))) false))))
      (doseq [end ends
              :let [near (- 1 (/ (js/Math.abs (- (:zoom end) (:zoom view))) 1.5))]
              :when (pos? near)]
        (set! (.-globalAlpha ctx) near)
        (draw-tiles! scene view (level end) false)))))

;; ---------------------------------------------------------------------------
;; The routes of a place: JS objects with their points `xs`, `ys` in pixels of the world, counted from the place's start
;; (a canvas has too few digits for the whole world), `way`, the pixels from the start to each, `cut`, 1 where the GPS
;; had a gap before it, `len` in all and `done`, how far it is drawn

(defn- routes [^js scene {:keys [routes start]}]
  (let [^js p #js [0 0]
        ^js origin (mercator! (first start) (second start) #js [0 0])]
    (into-array
     (for [{:keys [family lines]} routes]
       (let [xs #js [] ys #js [] way #js [] cut #js []]
         (doseq [line lines]
           (dorun (map-indexed
                   (fn [i [lat lon]]
                     (mercator! lat lon p)
                     (let [x (- (aget p 0) (aget origin 0))
                           ;; the short way across the 180th meridian
                           x (cond (> x 128) (- x 256) (< x -128) (+ x 256) :else x)
                           y (- (aget p 1) (aget origin 1)) k (.-length xs)]
                       ;; a gap takes no time: nobody knows the way there
                       (.push way (if (or (zero? k) (zero? i))
                                    (if (zero? k) 0 (aget way (dec k)))
                                    (+ (aget way (dec k))
                                       (js/Math.hypot (- x (aget xs (dec k))) (- y (aget ys (dec k)))))))
                       (.push cut (if (zero? i) 1 0))
                       (.push xs x)
                       (.push ys y)))
                   (if (string? line) (track/decode line) line))))
         #js {:xs xs :ys ys :way way :cut cut :len (aget way (dec (.-length way))) :done 0
              :color ((.-colours scene) (keyword family))})))))

(def ^:private moments "The camera's way at a place is worked out for so many moments." 60)

(defn- camera
  "The `:views` of a place's picture from its first moment to its last, each of what is drawn by then, and the `:box`
  around all of it."
  [^js scene ^js all origin longest haste]
  (let [boxes (js/Array.from #js {:length (inc moments)} (fn [] #js [0 0 0 0]))]
    (.forEach all
              (fn [^js route]
                (let [^js xs (.-xs route) ^js ys (.-ys route) ^js way (.-way route)]
                  (dotimes [k (.-length xs)]
                    ;; a point counts from when the line leaves the one before
                    (let [part    (motion/part-at (aget way (max 0 (dec k))) longest haste)
                          ^js box (aget boxes (min moments (js/Math.ceil (* moments part))))
                          x (aget xs k) y (aget ys k)]
                      (aset box 0 (min (aget box 0) x))
                      (aset box 1 (min (aget box 1) y))
                      (aset box 2 (max (aget box 2) x))
                      (aset box 3 (max (aget box 3) y)))))))
    (let [[ox oy] origin
          grown (->> (map vec boxes)
                     (reductions (fn [[a b c d] [e f g h]] [(min a e) (min b f) (max c g) (max d h)]))
                     (mapv (fn [[x0 y0 x1 y1]] [(+ ox x0) (+ oy y0) (+ ox x1) (+ oy y1)])))]
      {:views (mapv #(view-of scene %) (motion/foreseen grown 5)) :box (peek grown)})))

(defn- prepared
  "The place `k` ready to be drawn, made once for each size of the page: its `:routes`, `:origin`, the `:longest` way
  and all of them together (`:way`), its `:haste` and what `camera` gives."
  [^js scene k]
  (let [^js cache (.-prepared scene)]
    (or (aget cache k)
        (let [place   (nth (.-places scene) k)
              ^js all (routes scene place)
              lengths (sort (map (fn [^js route] (.-len route)) all))
              longest (max 1e-9 (or (last lengths) 0)) ; none where a film hides them all
              haste   (motion/haste longest (max 1e-9 (nth lengths (quot (count lengths) 2) 0)))
              origin  (vec (mercator! (first (:start place)) (second (:start place)) #js [0 0]))]
          (aset cache k (merge {:routes all :origin origin :longest longest :haste haste :way (reduce + lengths)}
                               (camera scene all origin longest haste)))))))

(defn- view-at "The camera's view at `part` of a place's time." [views part]
  (let [at (* moments part)
        i  (min (dec moments) (js/Math.floor at))
        a  (views i) b (views (inc i))]
    (merge-with #(mix %1 %2 (- at i)) a b)))

(defn- aim!
  "Has the context count in pixels of the world from `origin`, for a camera at `view`. Gives how much larger it draws."
  [^js scene ^js ctx [ox oy] {:keys [x y zoom]}]
  (let [scale (js/Math.pow 2 zoom) ratio (mc/pixel-ratio scene) k (* scale ratio)]
    (.setTransform ctx k 0 0 k (* ratio (+ (/ (.-w scene) 2) (* scale (- ox x))))
                   (* ratio (+ (/ (.-h scene) 2) (* scale (- oy y)))))
    scale))

(defn- level! "Has the context count in the picture's own pixels again." [scene ^js ctx]
  (let [ratio (mc/pixel-ratio scene)] (.setTransform ctx ratio 0 0 ratio 0 0)))

(defn- piece!
  "Adds the route's line from `from` to `to` pixels after its start to the path, and leaves the end in `out`."
  [^js ctx ^js route from to ^js out]
  (let [^js xs (.-xs route) ^js ys (.-ys route) ^js way (.-way route) ^js cut (.-cut route)
        n     (.-length xs)
        ;; the last point at or before `from`
        k     (loop [lo 0 hi (dec n)]
                (if (>= lo hi)
                  lo
                  (let [m (js/Math.ceil (/ (+ lo hi) 2))]
                    (if (<= (aget way m) from) (recur m hi) (recur lo (dec m))))))
        point! (fn [i d]
                 (let [j    (min (dec n) (inc i))
                       side (- (aget way j) (aget way i))
                       f    (if (pos? side) (min 1 (/ (- d (aget way i)) side)) 0)]
                   (aset out 0 (mix (aget xs i) (aget xs j) f))
                   (aset out 1 (mix (aget ys i) (aget ys j) f))))]
    (point! k from)
    (.moveTo ctx (aget out 0) (aget out 1))
    (loop [i (inc k)]
      (if (and (< i n) (<= (aget way i) to))
        (do (if (pos? (aget cut i))
              (.moveTo ctx (aget xs i) (aget ys i))
              (.lineTo ctx (aget xs i) (aget ys i)))
            (aset out 0 (aget xs i))
            (aset out 1 (aget ys i))
            (recur (inc i)))
        (when (and (< i n) (> to (aget way (dec i))))
          (point! (dec i) to)
          (.lineTo ctx (aget out 0) (aget out 1)))))))

(defn- line! [^js ctx ^js route from to alpha width out]
  (set! (.-strokeStyle ctx) (.-color route))
  (set! (.-globalAlpha ctx) alpha)
  (set! (.-lineWidth ctx) width)
  (.beginPath ctx)
  (piece! ctx route from to out)
  (.stroke ctx))

(defn- dot! [^js ctx x y r]
  (.beginPath ctx)
  (.arc ctx x y r 0 (* 2 js/Math.PI))
  (.fill ctx))

(defn- clear! [^js scene ^js ctx] (.clearRect ctx 0 0 (.-w scene) (.-h scene)))

(defn- strength "The finished lines' [opacity width]: stronger when there are few." [^js all]
  (let [few (motion/few (.-length all))] [(mix 0.4 0.85 few) (mix 1 2 few)]))

(defn- grow!
  "Adds to `lines` what each route has gone since it was last drawn there, up to `way`."
  [^js scene {:keys [origin] :as place} way]
  (let [^js lines (.-lines scene)
        ^js all   (:routes place)
        [alpha width] (strength all)
        scale (aim! scene lines origin (.-baked scene))
        out   #js [0 0]]
    ;; pieces that overlap at their round ends would leave a dot at every frame
    (set! (.-lineCap lines) "butt")
    (.forEach all (fn [^js route]
                    (let [to (min way (.-len route))]
                      (when (> to (.-done route))
                        (line! lines route (.-done route) to alpha (/ width scale) out)
                        (set! (.-done route) to)))))
    (level! scene lines)))

(defn- move! "Shows `lines` `x`, `y` pixels beside their place and `k` times as large, from the middle."
  [^js scene x y k]
  (set! (.-shift scene) #js [x y k])
  (set! (.. scene -lines -canvas -style -transform) (str "translate(" x "px," y "px) scale(" k ")")))

(def ^:private bake-step "`lines` is drawn anew after the camera has risen by so much of a zoom level." 0.25)

(defn- bake!
  "Makes `lines` ready for a camera at `part` of the place's time: when the camera has reached the view that they were
  drawn for, they are drawn again for one it will reach soon. Until then they are enlarged. Gives the camera's view."
  [^js scene {:keys [views routes]} part]
  (let [{:keys [zoom] :as view} (view-at views part)]
    (when (or (nil? (.-baked scene)) (< zoom (- (:zoom (.-baked scene)) 1e-9)))
      (set! (.-baked scene) (or (some #(when (<= (:zoom %) (- zoom bake-step)) %)
                                      (drop (js/Math.ceil (* moments part)) views))
                                (peek views)))
      (.forEach ^js routes (fn [^js route] (set! (.-done route) 0)))
      (clear! scene (.-lines scene)))
    (let [baked (.-baked scene)
          world (js/Math.pow 2 zoom)
          k     (js/Math.pow 2 (- zoom (:zoom baked)))]
      (move! scene (* world (- (:x baked) (:x view))) (* world (- (:y baked) (:y view))) k))
    view))

(defn- draw-on!
  "Draws the place at `part` of its time."
  [^js scene {:keys [routes origin longest haste] :as place} part]
  (let [^js heads (.-heads scene)
        ^js all   routes
        view  (bake! scene place part)
        way   (if (>= part 1) js/Infinity (motion/way-at part longest haste))
        few   (motion/few (.-length all))
        out   #js [0 0]]
    (set! (.-view scene) view)
    (ground! scene view nil)
    (grow! scene place way)
    (clear! scene heads)
    (let [scale (aim! scene heads origin view)]
      (.forEach all (fn [^js route]
                      (let [from (max 0 (- way (/ tail scale))) to (min way (.-len route))]
                        (when (> to from)
                          (line! heads route from to 0.95 (/ (mix 1.6 3 few) scale) out)
                          (when (< way (.-len route))
                            (set! (.-globalAlpha heads) 1)
                            (set! (.-fillStyle heads) "#fff")
                            (dot! heads (aget out 0) (aget out 1) (/ (mix 1.6 3.5 few) scale)))))))
      (level! scene heads))))

;; ---------------------------------------------------------------------------
;; The pictures: a place `k`, a flight from it [:from k], or `:all`, the map with every place

(defn- picture-view "Where the camera arrives in the picture `k`." [^js scene k]
  (if (= :all k)
    (or (.-all scene)
        (let [boxes (map #(:box (prepared scene %)) (range (count (.-places scene))))
              edge  (fn [i f] (apply f (map #(nth % i) boxes)))]
          (set! (.-all scene) (view-of scene [(edge 0 min) (edge 1 min) (edge 2 max) (edge 3 max)]))))
    (first (:views (prepared scene k)))))

(defn- after "The picture after the place `k`; nil when there is none." [^js scene k]
  (cond (< (inc k) (count (:slots (.-table scene)))) (inc k)
        (:ending (.-table scene))                    :all))

(defn- fetch-ahead!
  "Asks for the tiles of the next second. No more: OpenStreetMap's servers are there for what is looked at, not for
  loading a whole animation ahead (https://operations.osmfoundation.org/policies/tiles/)."
  [^js scene]
  (doseq [ahead [0.3 0.6 0.9 1.2]
          :let [{:keys [place part flight]} (motion/at-place (.-table scene) (+ ahead (.-s scene)))]]
    (cond
      flight (let [here (peek (:views (prepared scene place)))
                   view (motion/flight-view here (picture-view scene (after scene place)) (.-w scene) (smooth flight))]
               (fetch! scene view (flight-level view)))
      place  (let [view (view-at (:views (prepared scene place)) part)] (fetch! scene view (level view)))
      :else  (let [view (picture-view scene :all)] (fetch! scene view (level view))))))

(defn- spots
  "Where the starts of all places are in the picture `view`: JS objects with `x`, `y` and the dot's radius `r`."
  [^js scene view]
  (let [places (.-places scene)
        most   (:sessions (first places))]
    (into-array (for [{:keys [start sessions]} places]
                  (let [^js p (on-picture! scene view (first start) (second start) #js [0 0])]
                    #js {:x (aget p 0) :y (aget p 1) :r (max 3 (* 15 (js/Math.sqrt (/ sessions most))))})))))

(defn- enter-all! "The dots and the routes of every place." [^js scene]
  (let [^js lines (.-lines scene) out #js [0 0] view (picture-view scene :all)]
    (set! (.-view scene) view)
    (set! (.-spots scene) (spots scene view))
    (clear! scene lines)
    (move! scene 0 0 1)
    (dotimes [k (count (.-places scene))]
      (let [{:keys [origin routes]} (prepared scene k)
            scale (aim! scene lines origin view)]
        (.forEach ^js routes (fn [^js route] (line! lines route 0 (.-len route) 0.4 (/ 1 scale) out)))))
    (level! scene lines)))

(defn- enter! "Makes the picture `k` the scene's, unless it is already." [^js scene k]
  (when-not (= k (.-now scene))
    (set! (.-now scene) k)
    (clear! scene (.-heads scene))
    (cond (= :all k)   (enter-all! scene)
          (number? k)  (set! (.-baked scene) nil))))

(defn- fly!
  "A flight's picture at `part`: the map from the camera's height, the lines of the place it leaves growing smaller, and
  a white line that leads to the next place."
  [^js scene k part]
  (let [places  (.-places scene)
        ^js ctx (.-heads scene)
        next-k  (after scene k)
        here    (.-view scene)
        there   (picture-view scene next-k)
        view    (motion/flight-view here there (.-w scene) (smooth part))
        w (.-w scene) h (.-h scene)
        scale   (js/Math.pow 2 (- (:zoom view) (:zoom here)))
        world   (js/Math.pow 2 (:zoom view))
        x (+ (/ w 2) (* world (- (:x here) (:x view)))) y (+ (/ h 2) (* world (- (:y here) (:y view))))]
    (ground! scene view [here there])
    (clear! scene ctx)
    (set! (.-globalAlpha ctx) 1)
    (.drawImage ctx (.-canvas ^js (.-lines scene))
                (- x (/ (* w scale) 2)) (- y (/ (* h scale) 2)) (* w scale) (* h scale))
    (when-not (= :all next-k)
      (let [at   (fn [place] (on-picture! scene view (first (:start place)) (second (:start place)) #js [0 0]))
            ^js a (at (nth places k))
            ^js b (at (nth places next-k))
            whole (js/Math.hypot (- (:x there) (:x here)) (- (:y there) (:y here)))
            gone  (if (pos? whole) (/ (js/Math.hypot (- (:x view) (:x here)) (- (:y view) (:y here))) whole) part)
            x     (mix (aget a 0) (aget b 0) gone)
            y     (mix (aget a 1) (aget b 1) gone)]
        (js/Object.assign ctx #js {:strokeStyle "#fff" :fillStyle "#fff" :lineWidth 1.6
                                   :globalAlpha (* 0.9 (clamp (* 6 part)) (clamp (* 5 (- 1 part))))})
        (.beginPath ctx)
        (.moveTo ctx (aget a 0) (aget a 1))
        (.lineTo ctx x y)
        (.stroke ctx)
        (dot! ctx (aget a 0) (aget a 1) 3)
        (dot! ctx x y 4)))))

(defn- arc!
  "A curved line between two spots, the first `part` of it, and leaves its end in `out`."
  [^js ctx ^js a ^js b part ^js out]
  (let [mx (- (/ (+ (.-x a) (.-x b)) 2) (* 0.18 (- (.-y a) (.-y b))))
        my (- (/ (+ (.-y a) (.-y b)) 2) (* 0.18 (js/Math.abs (- (.-x b) (.-x a)))))
        at (fn [p q m f] (+ (* (- 1 f) (- 1 f) p) (* 2 f (- 1 f) m) (* f f q)))]
    (.beginPath ctx)
    (dotimes [i 33]
      (let [f (* part (/ i 32))]
        (aset out 0 (at (.-x a) (.-x b) mx f))
        (aset out 1 (at (.-y a) (.-y b) my f))
        (.lineTo ctx (aget out 0) (aget out 1))))
    (.stroke ctx)))

(defn- spots!
  "The ending: a dot for each place, larger the more activities it has, one after another, each with a line from the
  place with the most."
  [^js scene ending]
  (let [^js ctx (.-heads scene)
        ^js all (.-spots scene)
        n       (.-length all)]
    (clear! scene ctx)
    (.forEach all (fn [^js spot i]
                    (let [grown (max 0 (min 1 (/ (- ending (* 0.35 (/ i n))) 0.2)))]
                      (when (pos? grown)
                        (when (pos? i)
                          (js/Object.assign ctx #js {:strokeStyle "#fff" :lineWidth 1 :globalAlpha 0.35})
                          (arc! ctx (aget all 0) spot grown #js [0 0]))
                        (set! (.-fillStyle ctx) (.-spot scene))
                        (set! (.-globalAlpha ctx) (* 0.4 grown))
                        (dot! ctx (.-x spot) (.-y spot) (* grown (.-r spot)))
                        (set! (.-fillStyle ctx) "#fff")
                        (set! (.-globalAlpha ctx) grown)
                        (dot! ctx (.-x spot) (.-y spot) 2)))))))

(def ^:private countable [:sessions :km :hours :climb_m])

(defn- counts
  "The totals of the places before `k` and `part` of its own."
  [^js scene k part]
  (merge-with + (nth (.-sums scene) k)
              (update-vals (select-keys (nth (.-places scene) k) countable) #(* part %))))

(defn- place-text [places k]
  (let [{:keys [name sessions]} (nth places k)]
    (str (when name (str name " · "))
         (if (= 1 sessions)
           (t "Place {0} of {1} · 1 activity" (inc k) (count places))
           (t "Place {0} of {1} · {2} activities" (inc k) (count places) (ui/thousands sessions))))))

(defn- frame! [^js scene]
  (let [places (.-places scene)
        {:keys [place part flight ending]} (motion/at-place (.-table scene) (.-s scene))]
    (fetch-ahead! scene)
    (enter! scene (cond ending :all flight [:from place] :else place))
    ;; in a flight `heads` has the finished lines, on the map with all places they come in softly
    (set! (.-shown scene) (cond flight 0 ending (clamp (* 4 ending)) :else 1))
    (set! (.. scene -lines -canvas -style -opacity) (.-shown scene))
    (when ending (ground! scene (.-view scene) nil))
    (cond
      flight
      (do (fly! scene place flight)
          (let [next-k (after scene place)]
            ((.-tell scene)
             {:now (if (= :all next-k) (t "{0} places" (count places)) (place-text places next-k))})))

      place
      (let [{:keys [routes way] :as ready} (prepared scene place)
            _     (draw-on! scene ready part)
            ;; the counters go with the lines
            share (if (>= part 1) 1 (/ (reduce + (map (fn [^js route] (.-done route)) routes)) (max 1e-9 way)))]
        ((.-tell scene)
         (assoc (mc/totals (update (counts scene place share) :sessions js/Math.floor))
                        :now (if (next places) (place-text places place) (or (:name (first places)) "")))))

      :else
      (let [shown (count (:slots (.-table scene)))
            total (peek (.-sums scene))
            share (min 1 (* 2 ending))]
        (spots! scene ending)
        ;; the places that had no turn of their own are counted here
        ((.-tell scene)
         (assoc (mc/totals (update (merge-with #(mix %1 %2 share) (nth (.-sums scene) shown) total)
                                           :sessions js/Math.floor))
                        :now (t "{0} places" (count places))))))))

(defn- fit!
  "Gives the scene the page's size; its picture is drawn anew."
  [^js scene]
  (let [^js node (.-node scene) w (.-clientWidth node) h (.-clientHeight node)]
    (js/Object.assign scene #js {:w w :h h :now nil :drawn nil :all nil :prepared #js []
                                 :missing #js [] :shift #js [0 0 1] :shown 1})
    (doseq [[k ^js canvas] (js/Object.entries (.-canvases scene))]
      (aset scene k (mc/sized-canvas! canvas w h (mc/pixel-ratio scene))))
    ;; a flight needs the picture it leaves
    (let [{:keys [place flight]} (motion/at-place (.-table scene) (.-s scene))]
      (when (and flight (pos? w) (pos? h))
        (enter! scene place)
        (draw-on! scene (prepared scene place) 1)))))

(defn- canvases! "The three canvases, made once per node." [^js node]
  (or (.-__canvases node)
      (let [canvas #(js/Object.assign (js/document.createElement "canvas") #js {:className %})
            all    #js {:ground (canvas "motion-ground") :lines (canvas "") :heads (canvas "")}]
        (.append node (.-ground all) (.-lines all) (.-heads all))
        (set! (.-__canvases node) all)
        all)))

(defn compose!
  "Draws the scene as the page shows it, its three canvases in one, on `ctx`, `x`, `y` from its corner."
  [^js scene ^js ctx x y]
  (let [w (.-w scene) h (.-h scene) [dx dy k] (.-shift scene)]
    (set! (.-globalAlpha ctx) ground-alpha)
    (.drawImage ctx (.. scene -ground -canvas) x y w h)
    (set! (.-globalAlpha ctx) (.-shown scene))
    (.drawImage ctx (.. scene -lines -canvas) (+ x dx (* 0.5 w (- 1 k))) (+ y dy (* 0.5 h (- 1 k))) (* k w) (* k h))
    (set! (.-globalAlpha ctx) 1)
    (.drawImage ctx (.. scene -heads -canvas) x y w h)))

(defn scene! "Place by place on `node`, an element of a class that gives its canvases their place." [^js node {:keys [answer]}]
  (let [places  (:places answer)
        table   (motion/timetable (map :sessions places))
        colours (mc/colours node)
        scene   (js-obj)]
    (set! (.-scene playing) scene)
    (js/Object.assign
     scene
     ;; nothing of a route stays behind when the page is left
     #js {:gone #(when (identical? scene (.-scene playing)) (set! (.-scene playing) nil))
          :node node :places places :table table :total (:total table) :frame frame! :fit fit! :colours colours
         :spot (colours :run) :canvases (canvases! node)
         :sums (vec (reductions (fn [sums place] (merge-with + sums (select-keys place countable)))
                                {:sessions 0 :km 0 :hours 0 :climb_m 0} places))})))

(defn view
  "Place by place for an `/api/animation/places` answer, with its counters (see `motion-canvas/view`)."
  [{:keys [answer run]}]
  (let [{:keys [places without]} answer
        total (fn [k] (reduce + (map k places)))]
    [:div.motion {:replicant/key "places" :role "img"
                  :aria-label (mc/spoken (mc/label "places" nil) (total :km) (total :sessions))}
     [:div.motion-map
      [:div.motion-map-node {:replicant/on-render (mc/on-render scene! {:kind "places" :answer answer :run run})}]
      [:div.motion-credit
       "© " [:a {:href "https://www.openstreetmap.org/copyright" :target "_blank" :rel "noopener"} "OpenStreetMap"]]]
     (mc/counters (pos? (total :climb_m)))
     (when (pos? without)
       [:p.story-hint {:replicant/key "hint"}
        (t "Activities without GPS aren't on the map or in these numbers: {0}." (ui/thousands without))])]))
