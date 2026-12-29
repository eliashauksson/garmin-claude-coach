(ns coach.motion-map
  "The animation Place by place: at the place with the most activities all routes start at once, on the map; then comes
  the place with the second most, and so on, and at the end the map with all of them. The map is round,
  `d` pixels wide, like the circles of the other animations. When each place has its turn
  is coach.motion's; the routes come from `/api/animation/places`.

  All routes of a place run at the same time, so a frame only adds the piece each has gone since the last one: the
  canvas `lines` keeps them, the canvas `heads` shows the bright ends. Under them lies Leaflet's map, without controls."
  (:require ["leaflet" :as L]
            [coach.i18n :refer [t]]
            [coach.motion :as motion]
            [coach.motion-canvas :as mc]
            [coach.track :as track]
            [coach.ui :as ui]))

(def ^:private tile-url "https://tile.openstreetmap.org/{z}/{x}/{y}.png")
(def ^:private inside "The share of the round map's width that the routes may fill." 0.8)
(def ^:private nearest-zoom 15)
(def ^:private tail "How long the bright end of a running line is, in pixels." 34)

(defn- mix [a b f] (+ a (* f (- b a))))

;; ---------------------------------------------------------------------------
;; The view

(defn- mercator
  "A place in pixels of the whole world at `zoom`, as web maps draw it."
  [lat lon zoom]
  (let [size (* 256 (js/Math.pow 2 zoom))
        sine (js/Math.sin (* lat (/ js/Math.PI 180)))]
    #js [(* size (+ 0.5 (/ lon 360)))
         (* size (- 0.5 (/ (js/Math.log (/ (+ 1 sine) (- 1 sine))) (* 4 js/Math.PI))))]))

(defn- view-of
  "The part of the map that shows `box` [south west north east]: {:lat :lon :zoom}."
  [^js scene [south west north east]]
  (let [^js a (mercator north west 0)
        ^js b (mercator south east 0)
        size  (max 1e-9 (- (aget b 0) (aget a 0)) (- (aget b 1) (aget a 1)))
        zoom  (max 0 (min nearest-zoom (js/Math.log2 (/ (* inside (.-d scene)) size))))
        ;; the middle of the picture, not of the degrees
        ^js mid (.unproject ^js (.-map scene)
                            (L/point (/ (+ (aget a 0) (aget b 0)) 2) (/ (+ (aget a 1) (aget b 1)) 2)) 0)]
    {:lat (.-lat mid) :lon (.-lng mid) :zoom zoom}))

(defn- corner "The picture's top left corner in the world's pixels." [^js scene {:keys [lat lon zoom]}]
  (let [^js c (mercator lat lon zoom)]
    #js [(- (aget c 0) (/ (.-d scene) 2)) (- (aget c 1) (/ (.-d scene) 2))]))

(defn- look! "Moves the map there, at once." [^js scene {:keys [lat lon zoom]}]
  (.setView ^js (.-map scene) #js [lat lon] zoom #js {:animate false}))

(defn- fetch-tiles!
  "Loads the tiles of a view before its turn, so that the jump doesn't land on an empty map."
  [^js scene {:keys [lat lon zoom]}]
  (let [z     (js/Math.round zoom)
        n     (js/Math.pow 2 z)
        scale (js/Math.pow 2 (- z zoom))
        ^js c (mercator lat lon z)
        range-of (fn [k side] (range (js/Math.floor (/ (- (aget c k) (* 0.5 side scale)) 256))
                                     (inc (js/Math.floor (/ (+ (aget c k) (* 0.5 side scale)) 256)))))]
    (doseq [x (range-of 0 (.-d scene)) y (range-of 1 (.-d scene))
            :when (< -1 y n)]
      (set! (.-src (js/Image.)) (.template (.-Util L) tile-url #js {:z z :x (mod x n) :y y})))))

;; ---------------------------------------------------------------------------
;; The routes of a place: JS objects with their points `xs`, `ys` on the canvas, `way`, the pixels from the start to
;; each, `cut`, 1 where the GPS had a gap before it, `len` in all and `done`, the pixels drawn so far

(defn- routes [^js scene {:keys [routes]} view]
  (let [zoom   (:zoom view)
        ^js o  (corner scene view)]
    (into-array
     (for [{:keys [family lines]} routes]
       (let [xs #js [] ys #js [] way #js [] cut #js []]
         (doseq [line lines]
           (dorun (map-indexed
                   (fn [i [lat lon]]
                     (let [^js p (mercator lat lon zoom)
                           x (- (aget p 0) (aget o 0)) y (- (aget p 1) (aget o 1))
                           k (.-length xs)]
                       (.push way (if (or (zero? i) (zero? k))
                                    (if (zero? k) 0 (aget way (dec k)))
                                    (+ (aget way (dec k))
                                       (js/Math.hypot (- x (aget xs (dec k))) (- y (aget ys (dec k)))))))
                       (.push cut (if (zero? i) 1 0))
                       (.push xs x)
                       (.push ys y)))
                   (track/decode line))))
         ;; `seen`: where the route is last in the picture; the rest of a long ride isn't waited for
         (let [n    (.-length xs)
               in?  (fn [k] (and (< 0 (aget xs k) (.-d scene)) (< 0 (aget ys k) (.-d scene))))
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

(defn- clear! [^js scene ^js ctx] (.clearRect ctx 0 0 (.-d scene) (.-d scene)))

(defn- draw-on!
  "Draws the place's routes up to `way` pixels after their start."
  [^js scene way]
  (let [^js lines (.-lines scene)
        ^js heads (.-heads scene)
        ^js all   (.-routes scene)
        few   (motion/few (.-length all))
        alpha (mix 0.4 0.85 few)
        width (mix 1 2 few)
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
;; The scenes

(defn- overview
  "The box around the starts of all places."
  [places]
  (let [lats (map (comp first :start) places) lons (map (comp second :start) places)]
    [(apply min lats) (apply min lons) (apply max lats) (apply max lons)]))

(defn- spots
  "Where the starts of `places` are in the picture `here`: JS objects with `x`, `y` and the dot's radius `r`."
  [^js scene places here]
  (let [^js o (corner scene here)
        most  (:sessions (first (.-places scene)))]
    (into-array (for [{:keys [start sessions]} places]
                  (let [^js p (mercator (first start) (second start) (:zoom here))]
                    #js {:x (- (aget p 0) (aget o 0)) :y (- (aget p 1) (aget o 1))
                         :r (max 3 (* 15 (js/Math.sqrt (/ sessions most))))})))))

(defn- enter!
  "The scene's next picture: the place `k`, the flight there from the one before as [:to k], or `:all`, the map with
  every place."
  [^js scene k]
  (when-not (= k (.-now scene))
    (let [places (.-places scene)
          pair   (fn [to] (subvec places (dec to) (inc to)))
          view   (fn [k] (view-of scene (cond (= :all k)  (overview places)
                                              (vector? k) (overview (pair (second k)))
                                              :else       (:box (nth places k)))))
          here   (view k)]
      (set! (.-now scene) k)
      (look! scene here)
      (clear! scene (.-lines scene))
      (clear! scene (.-heads scene))
      (cond
        (vector? k) (set! (.-spots scene) (spots scene (pair (second k)) here))

        (= :all k)
        ;; the routes themselves only where one could see more than a speck
        (let [out #js [0 0]]
          (set! (.-spots scene) (spots scene places here))
          (doseq [{[south west north east] :box :as place} places
                  :let [^js a (mercator north west (:zoom here))
                        ^js b (mercator south east (:zoom here))]
                  :when (> (max (- (aget b 0) (aget a 0)) (- (aget b 1) (aget a 1))) 14)]
            (.forEach ^js (routes scene place here)
                      (fn [^js route] (line! (.-lines scene) route 0 (.-len route) 0.4 1 out)))))

        :else
        (let [^js all (routes scene (nth places k) here)]
          (set! (.-routes scene) all)
          (set! (.-longest scene) (.reduce all (fn [m ^js route] (max m (.-seen route))) 1))
          (doseq [after (cond (< (inc k) (count (:slots (.-table scene)))) [[:to (inc k)] (inc k)]
                              (:ending (.-table scene))                    [:all])]
            (fetch-tiles! scene (view after))))))))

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

(defn- fly!
  "The way from one place to the next: the line grows, and the dot of the next one with it."
  [^js scene part]
  (let [^js ctx (.-heads scene)
        ^js a   (aget (.-spots scene) 0)
        ^js b   (aget (.-spots scene) 1)
        gone    (min 1 (* 1.25 part))
        smooth  (* gone gone (- 3 (* 2 gone)))
        out     #js [0 0]]
    (clear! scene ctx)
    (js/Object.assign ctx #js {:strokeStyle "#fff" :fillStyle "#fff" :lineWidth 1.6 :globalAlpha 0.9})
    (arc! ctx a b smooth out)
    (dot! ctx (.-x a) (.-y a) 3)
    (dot! ctx (aget out 0) (aget out 1) 4)
    (js/Object.assign ctx #js {:fillStyle (.-spot scene) :globalAlpha 0.45})
    (dot! ctx (.-x a) (.-y a) (+ 3 (.-r a)))
    (dot! ctx (.-x b) (.-y b) (* smooth (+ 3 (.-r b))))))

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
        {:keys [place part flight ending veil]} (motion/at-place (.-table scene) (.-s scene))]
    (enter! scene (cond ending :all flight [:to (inc place)] :else place))
    (set! (.. scene -stage -style -opacity) veil)
    (cond
      flight
      (do (fly! scene flight)
          (mc/put! (.-box scene) {:now (place-text places (inc place))}))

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
  (let [^js node (.-node scene) w (.-clientWidth node) h (.-clientHeight node) d (max 1 (- (min w h) 16))]
    (js/Object.assign (.. scene -stage -style) #js {:width (str d "px") :height (str d "px")})
    (js/Object.assign scene #js {:w w :h h :d d :now nil
                                 :lines (mc/sized-canvas! (.-c1 scene) d d (mc/pixel-ratio))
                                 :heads (mc/sized-canvas! (.-c2 scene) d d (mc/pixel-ratio))})
    (.invalidateSize ^js (.-map scene) #js {:animate false})))

(defn- stage!
  "The map and the two canvases over it, made once per node."
  [^js node]
  (or (.-__stage node)
      (let [div    (fn [tag class] (js/Object.assign (js/document.createElement tag) #js {:className class}))
            stage  (div "div" "motion-ground")
            ground (div "div" "map")
            c1     (div "canvas" "")
            c2     (div "canvas" "")]
        (.append stage ground c1 c2)
        (.append node stage)
        (let [m (L/map ground #js {:zoomControl false :attributionControl false :dragging false :keyboard false
                                   :scrollWheelZoom false :doubleClickZoom false :boxZoom false :touchZoom false
                                   :zoomAnimation false :fadeAnimation false :zoomSnap 0 :minZoom 0})]
          (.setView m #js [0 0] 1)
          (.addTo (L/tileLayer tile-url #js {:maxZoom 19 :className "map-tiles"}) m)
          (set! (.-__stage node) #js {:map m :stage stage :c1 c1 :c2 c2})))))

(defn- scene! [^js node {:keys [answer]}]
  (let [places (:places answer)
        table  (motion/timetable (map :sessions places))
        colours (mc/colours node)]
    (js/Object.assign
     #js {:node node :places places :table table :total (:total table) :frame frame! :fit fit! :colours colours
          :spot (colours :run)
          :sums (vec (reductions (fn [sums place] (merge-with + sums (select-keys place countable)))
                                 {:sessions 0 :km 0 :hours 0 :climb_m 0} places))}
     (stage! node))))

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
