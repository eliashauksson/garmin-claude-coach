(ns coach.motion-map
  "The animation Place by place: at the place with the most activities all routes start at once, on the map; then the
  camera flies to the place with the second most, and so on, and at the end up to the map with all of them. When each
  place has its turn and how a flight goes is coach.motion's; the routes come from `/api/animation/places`.

  Four canvases lie on each other. `ground` is the map: we draw its tiles ourselves, as a flight needs them at every
  height and in step with the lines. All routes of a place run at the same time, so a frame only adds the piece each has
  gone since the last one: `lines` keeps them. `wide`, never shown itself, has them once more with what lies around the
  picture, for the flight away. `heads` has all that moves."
  (:require [coach.i18n :refer [t]]
            [coach.motion :as motion]
            [coach.motion-canvas :as mc]
            [coach.track :as track]
            [coach.ui :as ui]))

(def ^:private nearest-zoom 15)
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
  "The view that shows `box` [south west north east], with room at the edges, where the picture fades out."
  [^js scene [south west north east]]
  (let [^js a (mercator! north west #js [0 0])
        ^js b (mercator! south east #js [0 0])
        fits  (fn [side k] (js/Math.log2 (/ side (max 1e-9 (- (aget b k) (aget a k))))))]
    {:x (/ (+ (aget a 0) (aget b 0)) 2) :y (/ (+ (aget a 1) (aget b 1)) 2)
     :zoom (max 0 (min nearest-zoom (fits (* 0.9 (.-w scene)) 0) (fits (* 0.8 (.-h scene)) 1)))}))

;; ---------------------------------------------------------------------------
;; The ground

;; the map tiles asked for since the page was loaded, {"z/x/y" image}, and the scene that plays
(defonce ^:private tiles (js/Map.))
(defonce ^:private playing #js {:scene nil})

(defn- loaded? [^js image] (and image (.-complete image) (pos? (.-naturalWidth image))))

(defn- arrived! "Has the scene draw its map again with the new tile." []
  (when-let [^js scene (.-scene playing)]
    (set! (.-drawn scene) nil)
    ;; without this an animation that is over would stay without it
    (when (and (>= (.-s scene) (.-total scene)) (not (.-stopped scene))) ((.-frame scene) scene))))

(defn- tile! "The image of a tile, asked for on the first use."
  [z x y]
  (let [k (str z "/" x "/" y)]
    (or (.get tiles k)
        (let [image (js/Image.)]
          (set! (.-onload image) arrived!)
          ;; asked for again the next time
          (set! (.-onerror image) #(.delete tiles k))
          (set! (.-src image) (str "https://tile.openstreetmap.org/" k ".png"))
          (.set tiles k image)
          image))))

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

(defn- fetch-world! "Asks for the 21 tiles of the whole world, which stand in wherever a finer one isn't there yet." []
  (doseq [z (range 3) x (range (js/Math.pow 2 z)) y (range (js/Math.pow 2 z))] (tile! z x y)))

(defn- draw-tiles!
  "Draws the tiles of the level `z`. `fill?` asks for missing ones and puts a piece of a coarser one in their place."
  [^js scene view z fill?]
  (let [^js ctx (.-ground scene)]
    (each-tile
     scene view z
     (fn [x y left top side]
       (let [image (if fill? (tile! z x y) (.get tiles (str z "/" x "/" y)))
             put!  (fn [image sx sy s] (.drawImage ctx image sx sy s s left top (+ side 0.5) (+ side 0.5)))]
         (cond
           (loaded? image) (put! image 0 0 256)
           fill? (loop [up 1]
                   (when (<= up z)
                     (let [k     (js/Math.pow 2 up)
                           above (.get tiles (str (- z up) "/" (js/Math.floor (/ x k)) "/" (js/Math.floor (/ y k))))]
                       (if (loaded? above)
                         (put! above (* (/ 256 k) (mod x k)) (* (/ 256 k) (mod y k)) (/ 256 k))
                         (recur (inc up))))))))))))

(defn- ground!
  "Draws the map for `view`. In a flight `ends` are the two views it connects: near them their own finer tiles, which
  are there already, come through, so that neither start nor landing is a jump."
  [^js scene view ends]
  (let [^js ctx (.-ground scene)]
    (when-not (= [view ends] (.-drawn scene))
      (set! (.-drawn scene) [view ends])
      (.clearRect ctx 0 0 (.-w scene) (.-h scene))
      (set! (.-globalAlpha ctx) 1)
      (draw-tiles! scene view (if ends (flight-level view) (level view)) true)
      (doseq [end ends
              :let [near (- 1 (/ (js/Math.abs (- (:zoom end) (:zoom view))) 1.5))]
              :when (pos? near)]
        (set! (.-globalAlpha ctx) near)
        (draw-tiles! scene view (level end) false)))))

;; ---------------------------------------------------------------------------
;; The routes of a place: JS objects with their points `xs`, `ys` on the canvas, `way`, the pixels from the start to
;; each (a tenth of them beyond the picture), `cut`, 1 where the GPS had a gap before it, `len` in all
;; and `done`, the pixels drawn so far

(defn- routes [^js scene {:keys [routes]} view]
  (let [^js p #js [0 0]]
    (into-array
     (for [{:keys [family lines]} routes]
       (let [xs #js [] ys #js [] way #js [] cut #js []]
         (doseq [line lines]
           (dorun (map-indexed
                   (fn [i [lat lon]]
                     (on-picture! scene view lat lon p)
                     (let [x (aget p 0) y (aget p 1) k (.-length xs)
                           off? (fn [x y] (not (and (< 0 x (.-w scene)) (< 0 y (.-h scene)))))
                           ;; beyond the picture a long ride goes ten times as fast, or one would wait for it
                           pace (if (and (pos? k) (off? x y) (off? (aget xs (dec k)) (aget ys (dec k)))) 0.1 1)]
                       (.push way (if (or (zero? i) (zero? k))
                                    (if (zero? k) 0 (aget way (dec k)))
                                    (+ (aget way (dec k))
                                       (* pace (js/Math.hypot (- x (aget xs (dec k))) (- y (aget ys (dec k))))))))
                       (.push cut (if (zero? i) 1 0))
                       (.push xs x)
                       (.push ys y)))
                   (track/decode line))))
         ;; `seen`: where the route is last in the picture; the rest of a long ride isn't waited for
         (let [n    (.-length xs)
               in?  (fn [k] (and (< 0 (aget xs k) (.-w scene)) (< 0 (aget ys k) (.-h scene))))
               last-in (loop [k (dec n)] (if (or (zero? k) (in? k)) k (recur (dec k))))]
           #js {:xs xs :ys ys :way way :cut cut :len (aget way (dec n)) :done 0
                :seen (aget way (min (dec n) (inc last-in))) :color ((.-colours scene) (keyword family))}))))))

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

(defn- draw-on!
  "Draws the place's routes up to `way` pixels after their start."
  [^js scene way]
  (let [^js lines (.-lines scene)
        ^js heads (.-heads scene)
        ^js all   (.-routes scene)
        few   (motion/few (.-length all))
        [alpha width] (strength all)
        out   #js [0 0]]
    ;; pieces that overlap at their round ends would leave a dot at every frame
    (set! (.-lineCap lines) "butt")
    (.forEach all (fn [^js route]
                    (let [to (min way (.-len route))]
                      (when (> to (.-done route))
                        (line! lines route (.-done route) to alpha width out)
                        (set! (.-done route) to)))))
    (clear! scene heads)
    (.forEach all (fn [^js route]
                    (let [from (max 0 (- way tail)) to (min way (.-len route))]
                      (when (> to from)
                        (line! heads route from to 0.95 (mix 1.6 3 few) out)
                        (when (< way (.-len route))
                          (set! (.-globalAlpha heads) 1)
                          (set! (.-fillStyle heads) "#fff")
                          (dot! heads (aget out 0) (aget out 1) (mix 1.6 3.5 few)))))))))

;; ---------------------------------------------------------------------------
;; The pictures: a place `k`, a flight from it [:from k], or `:all`, the map with every place

(defn- picture-view [^js scene k]
  (let [places (.-places scene)]
    (view-of scene
             (if (= :all k)
               (let [lats (map (comp first :start) places) lons (map (comp second :start) places)]
                 [(apply min lats) (apply min lons) (apply max lats) (apply max lons)])
               (:box (nth places k))))))

(defn- after "The picture after the place `k`; nil when there is none." [^js scene k]
  (cond (< (inc k) (count (:slots (.-table scene)))) (inc k)
        (:ending (.-table scene))                    :all))

(def ^:private around "`wide` shows this many times the picture's width." 4)

(defn- enter-place! [^js scene k]
  (let [^js all (routes scene (nth (.-places scene) k) (.-view scene))
        next-k  (after scene k)]
    (set! (.-routes scene) all)
    (set! (.-longest scene) (.reduce all (fn [m ^js route] (max m (.-seen route))) 1))
    (when next-k
      (let [here (.-view scene) there (picture-view scene next-k)]
        (fetch! scene there (level there))
        (doseq [step (range 1 20)
                :let [view (motion/flight-view here there (.-w scene) (/ step 20))]]
          (fetch! scene view (flight-level view)))))))

(defn- enter-flight! [^js scene]
  (let [^js ctx (.-wide scene)
        ^js all (.-routes scene)
        [alpha width] (strength all)
        out #js [0 0]]
    (clear! scene ctx)
    (.save ctx)
    (.translate ctx (/ (.-w scene) 2) (/ (.-h scene) 2))
    (.scale ctx (/ 1 around) (/ 1 around))
    (.translate ctx (/ (.-w scene) -2) (/ (.-h scene) -2))
    (.forEach all (fn [^js route] (line! ctx route 0 (.-len route) alpha width out)))
    (.restore ctx)))

(defn- spots
  "Where the starts of all places are in the picture `view`: JS objects with `x`, `y` and the dot's radius `r`."
  [^js scene view]
  (let [places (.-places scene)
        most   (:sessions (first places))]
    (into-array (for [{:keys [start sessions]} places]
                  (let [^js p (on-picture! scene view (first start) (second start) #js [0 0])]
                    #js {:x (aget p 0) :y (aget p 1) :r (max 3 (* 15 (js/Math.sqrt (/ sessions most))))})))))

(defn- enter-all!
  "The dots, and the routes themselves where one could see more than a speck."
  [^js scene]
  (let [view (.-view scene) out #js [0 0]]
    (set! (.-spots scene) (spots scene view))
    (doseq [{[south west north east] :box :as place} (.-places scene)
            :let [^js a (on-picture! scene view north west #js [0 0])
                  ^js b (on-picture! scene view south east #js [0 0])]
            :when (> (max (- (aget b 0) (aget a 0)) (- (aget b 1) (aget a 1))) 14)]
      (.forEach ^js (routes scene place view)
                (fn [^js route] (line! (.-lines scene) route 0 (.-len route) 0.4 1 out))))))

(defn- enter! "Makes the picture `k` the scene's, unless it is already." [^js scene k]
  (when-not (= k (.-now scene))
    (set! (.-now scene) k)
    (clear! scene (.-heads scene))
    (if (vector? k)
      (enter-flight! scene)
      (do (set! (.-view scene) (picture-view scene k))
          (clear! scene (.-lines scene))
          (if (= :all k) (enter-all! scene) (enter-place! scene k))))))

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
        ^js mid (let [world (js/Math.pow 2 (:zoom view))]
                  #js [(+ (/ w 2) (* world (- (:x here) (:x view)))) (+ (/ h 2) (* world (- (:y here) (:y view))))])
        put!    (fn [^js canvas size]
                  (let [cw (* w size) ch (* h size)]
                    (.drawImage ctx canvas (- (aget mid 0) (/ cw 2)) (- (aget mid 1) (/ ch 2)) cw ch)))]
    (ground! scene view [here there])
    (clear! scene ctx)
    (set! (.-globalAlpha ctx) 1)
    ;; the picture itself, and around it what only `wide` has
    (put! (.-canvas ^js (.-lines scene)) scale)
    (.save ctx)
    (.beginPath ctx)
    (.rect ctx 0 0 w h)
    (.rect ctx (- (aget mid 0) (/ (* w scale) 2)) (- (aget mid 1) (/ (* h scale) 2)) (* w scale) (* h scale))
    (.clip ctx "evenodd")
    (put! (.-canvas ^js (.-wide scene)) (* scale around))
    (.restore ctx)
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
    (enter! scene (cond ending :all flight [:from place] :else place))
    ;; in a flight `heads` has the finished lines, on the map with all places they come in softly
    (set! (.. scene -lines -canvas -style -opacity) (cond flight 0 ending (clamp (* 4 ending)) :else 1))
    (when-not flight (ground! scene (.-view scene) nil))
    (cond
      flight
      (do (fly! scene place flight)
          (let [next-k (after scene place)]
            (mc/put! (.-box scene)
                     {:now (if (= :all next-k) (t "{0} places" (count places)) (place-text places next-k))})))

      place
      (let [longest (.-longest scene)
            way     (if (>= part 1) js/Infinity (motion/way-at part longest))
            share   (motion/way-at part 1)]
        (draw-on! scene way)
        (mc/put! (.-box scene)
                 (assoc (mc/totals (update (counts scene place share) :sessions js/Math.floor))
                        :now (if (next places) (place-text places place) (or (:name (first places)) "")))))

      :else
      (let [shown (count (:slots (.-table scene)))
            total (peek (.-sums scene))
            share (min 1 (* 2 ending))]
        (spots! scene ending)
        ;; the places that had no turn of their own are counted here
        (mc/put! (.-box scene)
                 (assoc (mc/totals (update (merge-with #(mix %1 %2 share) (nth (.-sums scene) shown) total)
                                           :sessions js/Math.floor))
                        :now (t "{0} places" (count places))))))))

(defn- fit!
  "Gives the scene the page's size; its picture is drawn anew."
  [^js scene]
  (let [^js node (.-node scene) w (.-clientWidth node) h (.-clientHeight node)]
    (js/Object.assign scene #js {:w w :h h :now nil :drawn nil})
    (doseq [[k ^js canvas] (js/Object.entries (.-canvases scene))]
      (aset scene k (mc/sized-canvas! canvas w h (mc/pixel-ratio))))
    ;; a flight needs the picture it leaves
    (let [{:keys [place flight]} (motion/at-place (.-table scene) (.-s scene))]
      (when (and flight (pos? w) (pos? h))
        (enter! scene place)
        (draw-on! scene js/Infinity)))))

(defn- canvases! "The four canvases, made once per node; `wide` isn't on the page." [^js node]
  (or (.-__canvases node)
      (let [canvas #(js/Object.assign (js/document.createElement "canvas") #js {:className %})
            all    #js {:ground (canvas "motion-ground") :lines (canvas "") :wide (canvas "") :heads (canvas "")}]
        (.append node (.-ground all) (.-lines all) (.-heads all))
        (set! (.-__canvases node) all)
        all)))

(defn- scene! [^js node {:keys [answer]}]
  (let [places  (:places answer)
        table   (motion/timetable (map :sessions places))
        colours (mc/colours node)
        scene   (js-obj)]
    (set! (.-scene playing) scene)
    (when (next places) (fetch-world!))
    (js/Object.assign
     scene
     #js {:node node :places places :table table :total (:total table) :frame frame! :fit fit! :colours colours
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
