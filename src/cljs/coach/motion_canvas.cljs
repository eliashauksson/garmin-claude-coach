(ns coach.motion-canvas
  "The animations of a time frame's routes: four drawings on a canvas, the loop that plays them and the counters
  under them. What is drawn when is coach.motion's; the routes come from `/api/animation` as shapes without a place.

  Finished lines are drawn once, on canvases of their own (`bake!`), so a frame costs only the new ones however long
  the time frame is. Only the stack is drawn whole each time, as it turns: it has at most `motion/max-layers` lines."
  (:require [clojure.string :as str]
            [coach.charts :as c]
            [coach.cities :as cities]
            [coach.i18n :as i18n :refer [t tk]]
            [coach.motion :as motion]
            [coach.track :as track]
            [coach.ui :as ui]))

(def kinds
  "The animations: id, name and what they show."
  [{:id "tangle" :label (tk "Tangle") :text (tk "Every route in one circle, whatever its length. Routes you repeat turn into bold bands.")}
   {:id "months" :label (tk "Month by month") :text (tk "A small drawing for each part of the time. At the end they become one.")}
   {:id "layers" :label (tk "Layers") :text (tk "Your routes as a turning stack, the first at the bottom. Gaps are days without a route.")}
   {:id "way" :label (tk "One way") :text (tk "All your kilometres laid end to end across the globe, with a pin for each activity.")}
   {:id "places" :label (tk "Place by place")
    :text (tk "On the map, all routes of a place start at once. Your most frequent place comes first, then the next, and in the end you see them all.")}])

(defn label
  "The name of the animation `id`; the one of small drawings is called after what each of them holds."
  [id unit]
  (case [id unit]
    ["months" "week"] (t "Week by week")
    ["months" "year"] (t "Year by year")
    (t (:label (some #(when (= id (:id %)) %) kinds)))))

(def ^:private tau (* 2 js/Math.PI))
(defn- mix [a b f] (+ a (* f (- b a))))
(defn- clamp [x] (max 0 (min 1 x)))
(defn- smooth [x] (* x x (- 3 (* 2 x))))

;; ---------------------------------------------------------------------------
;; Lines. A route is a JS object: `pts` its shape [x y x y ...] (100 is the circle's edge), `i` its place among all
;; activities, `group` and `color`.

(defn- routes [activities colours]
  (into-array
   (keep-indexed (fn [i {:keys [shape group family date]}]
                   (when shape
                     #js {:i i :pts (into-array shape) :group group :color (colours (keyword family))
                          :day (js/Date.parse date)}))
                 activities)))

(defn- line!
  "Draws the first `part` (0 to 1) of a route through `place!`, which turns a shape's point into one on the canvas
  (it fills `out`, a pair). `fresh` makes it bright and thick, else it has the opacity `dim`; `few` (`motion/few`)
  says how alone it is, and an almost lonely line stays stronger."
  [^js ctx ^js route place! ^js out part fresh dim few]
  (let [^js pts (.-pts route)
        last-i  (dec (/ (.-length pts) 2))
        k       (* last-i part)
        whole   (js/Math.floor k)
        rest-k  (- k whole)]
    (set! (.-strokeStyle ctx) (.-color route))
    (set! (.-globalAlpha ctx) (mix (mix dim 0.8 few) 0.95 fresh))
    (set! (.-lineWidth ctx) (mix (mix 0.8 1.8 few) 2.2 fresh))
    (.beginPath ctx)
    (loop [i 0]
      (when (<= i whole)
        (place! (aget pts (* 2 i)) (aget pts (inc (* 2 i))))
        (.lineTo ctx (aget out 0) (aget out 1))
        (recur (inc i))))
    (when (pos? rest-k)
      (place! (mix (aget pts (* 2 whole)) (aget pts (+ 2 (* 2 whole))) rest-k)
              (mix (aget pts (+ 1 (* 2 whole))) (aget pts (+ 3 (* 2 whole))) rest-k))
      (.lineTo ctx (aget out 0) (aget out 1)))
    (.stroke ctx)))

(defn- dot! [^js ctx x y r color]
  (set! (.-fillStyle ctx) color)
  (.beginPath ctx)
  (.arc ctx x y r 0 tau)
  (.fill ctx))

(defn- head!
  "The white dot at the end of the line being drawn."
  [^js ctx ^js out part]
  (when (< part 1)
    (set! (.-globalAlpha ctx) 1)
    (dot! ctx (aget out 0) (aget out 1) 4 "#fff")))

(defn- circle
  "A `place!` that puts the shapes into the circle around `x`, `y` with radius `r`."
  [^js out x y r]
  (fn [u v]
    (aset out 0 (+ x (* 0.01 r u)))
    (aset out 1 (- y (* 0.01 r v)))))

;; ---------------------------------------------------------------------------
;; Finished lines

(defn- layer [w h ratio]
  (let [node (js/document.createElement "canvas")
        ctx  (do (set! (.-width node) (js/Math.round (* w ratio)))
                 (set! (.-height node) (js/Math.round (* h ratio)))
                 (.getContext node "2d"))]
    (.scale ctx ratio ratio)
    (set! (.-lineJoin ctx) "round")
    (set! (.-lineCap ctx) "round")
    #js {:node node :ctx ctx}))

(defn- layer! "The scene's canvas `k` for finished lines, made on the first use." [^js scene k]
  (or (aget scene k)
      (let [l (layer (.-w scene) (.-h scene) (.-ratio scene))] (aset scene k l) l)))

(defn- bake!
  "Draws every route that has faded since the last frame with `draw-one!`, for good, and calls `fresh!` with each
  that is being drawn or still bright: how much of it, and how bright. The last ones fade in the ending."
  [^js scene {:keys [at ending]} draw-one! fresh!]
  (let [^js routes (.-routes scene)
        n          (.-n scene)]
    (loop [j (.-baked scene)]
      (let [^js route (aget routes j)]
        (when (and route (>= at (inc (.-i route))) (zero? (motion/freshness (.-i route) at n)))
          (draw-one! route)
          (set! (.-baked scene) (inc j))
          (recur (inc j)))))
    (loop [j (.-baked scene)]
      (let [^js route (aget routes j)]
        (when (and route (> at (.-i route)))
          (fresh! route (min 1 (- at (.-i route))) (* (- 1 ending) (motion/freshness (.-i route) at n)))
          (recur (inc j)))))))

(defn- show! "Draws the finished lines `k` on the canvas, at `alpha`." [^js scene k alpha]
  (let [^js ctx (.-ctx scene)]
    (set! (.-globalAlpha ctx) alpha)
    (.drawImage ctx (.-node ^js (layer! scene k)) 0 0 (.-w scene) (.-h scene))))

(def ^:private finished-dim "How strong a faded line stays: many of them lie on each other." 0.22)

(defn- big-circle [^js scene out]
  (circle out (/ (.-w scene) 2) (/ (.-h scene) 2) (- (/ (min (.-w scene) (.-h scene)) 2) 8)))

(defn- glow!
  "The ending: the finished drawing once more over itself, so it brightens."
  [scene k ending]
  (when (pos? ending) (show! scene k (* 0.8 ending))))

;; ---------------------------------------------------------------------------
;; The drawings. Each draws one frame of `scene` for the state {:at :ending} after `s` seconds.

(defn- tangle! [^js scene {:keys [ending] :as state} _]
  (let [out    #js [0 0]
        place! (big-circle scene out)
        few    (motion/few (.-length ^js (.-routes scene)))
        ^js l  (layer! scene "lines")]
    (bake! scene state #(line! (.-ctx l) % place! out 1 0 finished-dim few) (fn [_ _ _]))
    (show! scene "lines" 1)
    (bake! scene state (fn [_])
           (fn [route part fresh]
             (line! (.-ctx scene) route place! out part fresh finished-dim few)
             (head! (.-ctx scene) out part)))
    (glow! scene "lines" ending)))

(defn- group-text
  "A small drawing's caption: the first day of a week, the month, or the year."
  [unit start]
  (let [d (ui/parse-date start)]
    (case unit "week" (ui/day-month d) "year" (subs start 0 4) (ui/months (.getMonth d)))))

(defn- cells
  "Where the small drawings lie: {:x :y :r} for each group."
  [w h n]
  (let [cols (motion/columns n)
        cw   (/ w cols)
        ch   (/ h (js/Math.ceil (/ n cols)))
        r    (- (/ (min cw (- ch 20)) 2) 3)]
    (mapv (fn [i] {:x (* cw (+ 0.5 (mod i cols))) :y (+ (* ch (quot i cols)) 18 (/ (- ch 20) 2)) :r r}) (range n))))

(defn- months! [^js scene {:keys [at ending] :as state} _]
  (let [{:keys [unit groups activities]} (.-answer scene)
        ^js ctx (.-ctx scene)
        w (.-w scene) h (.-h scene)
        out     #js [0 0]
        cells   (cells w h (count groups))
        places  (mapv (fn [{:keys [x y r]}] (circle out x y r)) cells)
        big!    (big-circle scene out)
        few     (motion/few (.-length ^js (.-routes scene)))
        grid    (.-ctx ^js (layer! scene "grid"))
        whole   (.-ctx ^js (layer! scene "lines"))
        current (:group (nth activities (js/Math.floor at) nil))
        go      (smooth ending)]
    ;; the one drawing at the end is made along the way: all at once it would hold up the first frame of the ending
    (bake! scene state
           (fn [^js route]
             (line! grid route (places (.-group route)) out 1 0 0.45 few)
             (line! whole route big! out 1 0 finished-dim few))
           (fn [_ _ _]))
    (if (zero? ending)
      (show! scene "grid" 1)
      (let [ratio (.-ratio scene) big (- (/ (min w h) 2) 8)]
        (set! (.-globalAlpha ctx) (- 1 go))
        (doseq [{:keys [x y r]} cells
                :let [side (+ r 2) to (mix side big go) cx (mix x (/ w 2) go) cy (mix y (/ h 2) go)]]
          (.drawImage ctx (.-node ^js (.-grid scene))
                      (* ratio (- x side)) (* ratio (- y side)) (* 2 ratio side) (* 2 ratio side)
                      (- cx to) (- cy to) (* 2 to) (* 2 to)))
        (show! scene "lines" go)
        (glow! scene "lines" ending)))
    (bake! scene state (fn [_])
           (fn [^js route part fresh]
             (let [{:keys [x y r]} (cells (.-group route))]
               (line! ctx route (circle out (mix x (/ w 2) go) (mix y (/ h 2) go)
                                        (mix r (- (/ (min w h) 2) 8) go))
                      out part fresh 0.45 few)
               (head! ctx out part))))
    (set! (.-font ctx) (str "700 12px " c/font))
    (set! (.-textAlign ctx) "center")
    (set! (.-globalAlpha ctx) (- 1 (clamp (* 3 ending))))
    (doseq [[i start] (map-indexed vector groups)
            :let [{:keys [x y r]} (cells i)]]
      (set! (.-fillStyle ctx) (if (= i current) "#fff" (.-faint scene)))
      (.fillText ctx (group-text unit start) x (- y r 5)))))

(defn- layers! [^js scene {:keys [at ending]} s]
  (let [{:keys [unit groups from to]} (.-answer scene)
        ^js ctx (.-ctx scene)
        w (.-w scene) h (.-h scene)
        go     (smooth ending)
        turn   (* 0.32 s)
        tilt   (js/Math.sin (mix 0.3 (/ js/Math.PI 2) go))
        r      (mix (min (* 0.4 w) (* 0.4 h)) (- (/ (min w h) 2) 8) go)
        tall   (* 0.62 h (- 1 go))
        foot   (+ (/ h 2) (/ tall 2))
        cos-a  (js/Math.cos turn)
        sin-a  (js/Math.sin turn)
        first-day (js/Date.parse from)
        days   (max 1 (- (js/Date.parse to) first-day))
        height (fn [day] (- foot (* tall (clamp (/ (- day first-day) days)))))
        out    #js [0 0]
        ;; the faded lines get brighter as the stack folds, like the other drawings
        dim    (mix 0.34 0.42 go)
        few    (motion/few (.-length ^js (.-stack scene)))]
    (.forEach ^js (.-stack scene)
              (fn [^js route]
                (when (> at (.-i route))
                  (let [y    (height (.-day route))
                        part (min 1 (- at (.-i route)))]
                    (line! ctx route
                           (fn [u v]
                             (aset out 0 (+ (/ w 2) (* 0.01 r (+ (* u cos-a) (* v sin-a)))))
                             (aset out 1 (- y (* 0.01 r tilt (- (* v cos-a) (* u sin-a))))))
                           out part (* (- 1 ending) (motion/freshness (.-i route) at (.-n scene))) dim few)
                    (head! ctx out part)))))
    (set! (.-globalAlpha ctx) (- 1 (clamp (* 3 ending))))
    (set! (.-font ctx) (str "600 12px " c/font))
    (set! (.-textAlign ctx) "left")
    (set! (.-fillStyle ctx) (.-faint scene))
    (doseq [start (take-nth (js/Math.ceil (/ (count groups) 7)) groups)]
      (.fillText ctx (group-text unit start) 0 (+ 4 (height (js/Date.parse start)))))))

;; ---------------------------------------------------------------------------
;; One way: the globe

(defn- unit-vector [lat lon]
  (let [a (* lat (/ js/Math.PI 180)) o (* lon (/ js/Math.PI 180))]
    #js [(* (js/Math.cos a) (js/Math.cos o)) (* (js/Math.cos a) (js/Math.sin o)) (js/Math.sin a)]))

(def ^:private lowest-lat "The latitude of the first row of land.json, two degrees below the next (dev/land_data.mjs)." -56)

(defn- land-dots [^js rows]
  (let [dots #js []]
    (dotimes [k (.-length rows)]
      (let [lat (+ lowest-lat (* 2 k))
            n   (js/Math.round (* 180 (js/Math.cos (* lat (/ js/Math.PI 180)))))
            row (aget rows k)]
        (dotimes [i n]
          (when (bit-test (js/parseInt (.charAt row (quot i 4)) 16) (- 3 (mod i 4)))
            (.push dots (unit-vector lat (+ -180 (/ (* 360 i) n))))))))
    dots))

(defonce ^:private land
  (delay (-> (js/fetch "/land.json") (.then #(.json %)) (.then land-dots)
             ;; the line and its pins say enough without the land
             (.catch (fn [_] #js [])))))

(defn- journey
  "The line across the globe from the city `start`: {:start :end cities, :km, :pins and :path as unit vectors}."
  [start activities sums]
  (let [km    (:km (peek sums))
        end   (cities/target start km)
        point (fn [d] (let [[lat lon] (cities/along start end d)] (unit-vector lat lon)))]
    {:start start :end end :km km :reached (motion/ending km (cities/distance-km start end) cities/around-km)
     :pins  (into-array (map-indexed (fn [i a] #js {:i i :at (point (:km (nth sums (inc i)))) :km (or (:km a) 0)
                                                    :family (keyword (:family a))})
                                     activities))
     :path  (into-array (map #(point (* km (/ % 160))) (range 161)))
     :place (fn [d] (cities/along start end d))}))

(defn city-name [city] (get city (keyword @i18n/lang)))

(defn- journey-end
  "What the line reaches, in words; nil when no listed city is near its end."
  [{:keys [start end reached]}]
  (let [{:keys [city around]} reached]
    (cond around (t "{0} times around the Earth" around)
          city   (t "As far as from {0} to {1}" (city-name start) (city-name end)))))

(defn- way! [^js scene {:keys [at ending]} _]
  (let [{:keys [start end km reached pins path place]} (.-journey scene)
        ^js ctx (.-ctx scene)
        w (.-w scene) h (.-h scene)
        cx (/ w 2) cy (/ h 2)
        base (- (/ (min w h) 2) 8)
        so-far (:km (motion/so-far (:activities (.-answer scene)) (.-sums scene) at))
        ;; near enough to see a short line, and never so near that no land is left
        r    (* base (max 1 (min 10 (/ 1.1 (max 0.01 (/ km cities/earth-km))))))
        ;; seen from the south, so that the pins stand up
        lean (js/Math.asin (/ (* 0.55 base) r))
        [lat lon] (place (mix (* 0.7 so-far) (* 0.5 (min km (/ cities/around-km 2))) (smooth ending)))
        a    (max -1.4 (- (* lat (/ js/Math.PI 180)) lean))
        o    (* lon (/ js/Math.PI 180))
        sa (js/Math.sin a) ca (js/Math.cos a) so (js/Math.sin o) co (js/Math.cos o)
        out  #js [0 0 0]
        project! (fn [^js p far]
                   (let [x (aget p 0) y (aget p 1) z (aget p 2) k (* r far)]
                     (aset out 0 (+ cx (* k (- (* y co) (* x so)))))
                     (aset out 1 (- cy (* k (- (* z ca) (* sa (+ (* x co) (* y so)))))))
                     (aset out 2 (+ (* z sa) (* ca (+ (* x co) (* y so)))))))]
    (.save ctx)
    (when (> r base)
      (.beginPath ctx)
      (.arc ctx cx cy base 0 tau)
      (.clip ctx))
    (set! (.-globalAlpha ctx) 1)
    (dot! ctx cx cy (min r base) (.-globe scene))
    (set! (.-fillStyle ctx) (.-faint scene))
    (.forEach ^js (or (.-land scene) #js [])
              (fn [p]
                (project! p 1)
                (when (> (aget out 2) 0.05)
                  (set! (.-globalAlpha ctx) (+ 0.2 (* 0.5 (aget out 2))))
                  (.fillRect ctx (- (aget out 0) 0.8) (- (aget out 1) 0.8) 1.6 1.6))))
    ;; the pins, each as high as its activity was long
    (set! (.-lineWidth ctx) 1.3)
    (.forEach ^js pins
              (fn [^js pin]
                (when (and (> at (.-i pin)) (pos? (.-km pin)))
                  (project! (.-at pin) 1)
                  (when (pos? (aget out 2))
                    (let [x (aget out 0) y (aget out 1)
                          px (* (+ 3 (* 3 (js/Math.sqrt (.-km pin)))) (min 1 (- at (.-i pin))))]
                      (project! (.-at pin) (+ 1 (/ px (* r (js/Math.sin lean)))))
                      (set! (.-strokeStyle ctx) ((.-colours scene) (.-family pin)))
                      (set! (.-globalAlpha ctx) 0.8)
                      (.beginPath ctx)
                      (.moveTo ctx x y)
                      (.lineTo ctx (aget out 0) (aget out 1))
                      (.stroke ctx)
                      (dot! ctx (aget out 0) (aget out 1) 1.6 (.-strokeStyle ctx)))))))
    (set! (.-globalAlpha ctx) 1)
    (set! (.-strokeStyle ctx) "#fff")
    (set! (.-lineWidth ctx) 2)
    (.beginPath ctx)
    (let [[la lo] (place so-far)
          head    (unit-vector la lo)
          done    (js/Math.floor (* 160 (if (pos? km) (/ so-far km) 1)))]
      (loop [i 0 down? false]
        (when (<= i (inc done))
          (project! (if (> i done) head (aget path i)) 1)
          (let [front? (pos? (aget out 2))]
            (when front? (if down? (.lineTo ctx (aget out 0) (aget out 1)) (.moveTo ctx (aget out 0) (aget out 1))))
            (recur (inc i) front?))))
      (.stroke ctx)
      (.restore ctx)
      (set! (.-font ctx) (str "700 13px " c/font))
      (set! (.-textAlign ctx) "center")
      ;; a short line has no room for the name under its first point: it goes beside it, on the side away from the end
      (let [beside   (when (< (* r (/ km cities/earth-km)) 60) (if (< (:lon end) (:lon start)) 1 -1))
            caption! (fn [p city dy]
                       (project! p 1)
                       (when (pos? (aget out 2))
                         (dot! ctx (aget out 0) (aget out 1) 4 "#fff")
                         (when city
                           (let [text (city-name city)
                                 half (/ (.-width (.measureText ctx text)) 2)
                                 x    (+ (aget out 0) (if beside (* beside (+ half 10)) 0))]
                             (.fillText ctx text (max half (min (- w half) x)) (+ (if beside 5 dy) (aget out 1)))))))]
        (caption! (unit-vector (:lat start) (:lon start)) start 20)
        (caption! head (when (and (>= ending 1) (:city reached)) end)
                  34)))))

(def ^:private draws {"tangle" tangle! "months" months! "layers" layers! "way" way!})

;; ---------------------------------------------------------------------------
;; Playing

(defn put!
  "Writes the counters in `box`, {name text}, straight into their elements: through the app's state every frame would
  render the page."
  [^js box texts]
  (doseq [[k text] texts]
    (when-let [node (.querySelector box (str "[data-count=" (name k) "]"))]
      (when-not (= text (.-textContent node)) (set! (.-textContent node) text)))))

(defn totals "The counters' texts for these totals." [{:keys [km sessions hours climb_m]}]
  {:km (ui/thousands km) :sessions (ui/thousands sessions) :hours (str (ui/thousands hours) " h")
   :climb (str (ui/thousands climb_m) " m")})

(defn- frame! [^js scene]
  (let [^js ctx (.-ctx scene)
        s       (.-s scene)
        acts    (:activities (.-answer scene))
        {:keys [at] :as state} (motion/state s (.-n scene))
        {:keys [now] :as sums} (motion/so-far acts (.-sums scene) at)]
    (.clearRect ctx 0 0 (.-w scene) (.-h scene))
    ((draws (.-kind scene)) scene state s)
    (put! (.-box scene)
          (assoc (totals sums)
                 :now (cond now (str (ui/date-short (:date now))
                                     (when (:km now) (str " · " (.toFixed (:km now) 1) " km")))
                            (.-journey scene) (or (journey-end (.-journey scene)) "")
                            :else "")))))

(defn sized-canvas!
  "Makes the pixels of the canvas `node` fit its size on the page and gives its context, which counts in CSS pixels."
  [^js node w h ratio]
  (set! (.-width node) (js/Math.round (* w ratio)))
  (set! (.-height node) (js/Math.round (* h ratio)))
  (doto (.getContext node "2d")
    (.scale ratio ratio)
    (js/Object.assign #js {:lineJoin "round" :lineCap "round"})))

(defn pixel-ratio [] (min 2 (or js/window.devicePixelRatio 1)))

(defn- fit!
  "Gives the scene the canvas's size; the finished lines are drawn anew."
  [^js scene]
  (let [^js node (.-node scene)
        w (.-clientWidth node) h (.-clientHeight node) ratio (pixel-ratio)]
    (js/Object.assign scene #js {:ctx (sized-canvas! node w h ratio) :w w :h h :ratio ratio
                                 :baked 0 :lines nil :grid nil})))

(defn- ready? [^js scene] (and (> (.-w scene) 60) (> (.-h scene) 60)))

(defn- play!
  "Runs the scene to its end. The browser gives a hidden page no frames, so it waits there and goes on after."
  [^js scene]
  (let [step (fn step [now]
               (when-not (.-stopped scene)
                 (let [dt (if-let [before (.-before scene)] (min 0.1 (/ (- now before) 1000)) 0)]
                   (set! (.-before scene) now)
                   (set! (.-s scene) (min (.-total scene) (+ (.-s scene) dt)))
                   (when (ready? scene) ((.-frame scene) scene))
                   (when (< (.-s scene) (.-total scene)) (js/requestAnimationFrame step)))))]
    (js/requestAnimationFrame step)))

(defn- stop! [^js node]
  (when-let [^js scene (.-__scene node)]
    (set! (.-stopped scene) true)))

(defn colours "The sport families' colours where `node` is." [node]
  (binding [c/*tokens* node] (into {} (map (juxt :id #(c/css-var (:color %)))) ui/families)))

(defn still? "Does the athlete want no movement?" []
  (.-matches (js/window.matchMedia "(prefers-reduced-motion: reduce)")))

(defn- scene!
  "One of this namespace's animations on the canvas `node`."
  [^js node {:keys [kind answer start]}]
  (let [acts  (:activities answer)
        sums  (motion/running acts)
        cols  (colours node)
        lines (routes acts cols)
        scene #js {:node node :kind kind :answer answer :sums sums :n (count acts) :total motion/total-s
                   :frame frame! :fit fit!
                   :routes lines :stack (into-array (track/evenly lines motion/max-layers)) :colours cols
                   :faint (binding [c/*tokens* node] (c/css-var "--text-3"))
                   :globe (binding [c/*tokens* node] (c/css-var "--tint-blue"))}]
    (when (= "way" kind)
      (set! (.-journey scene) (journey (cities/city start) acts sums))
      (.then @land (fn [dots]
                     (set! (.-land scene) dots)
                     ;; without this a drawing that has already ended would stay without it
                     (when (and (>= (.-s scene) motion/total-s) (not (.-stopped scene)) (ready? scene))
                       (frame! scene)))))
    scene))

(defn- start!
  "A new scene on `node`, in place of the one before."
  [^js node make opts]
  (stop! node)
  (let [^js scene (make node opts)]
    (js/Object.assign scene #js {:box (.closest node ".motion") :s (if (still?) (.-total scene) 0)})
    (set! (.-__scene node) scene)
    ((.-fit scene) scene)
    (play! scene)))

(defn on-render
  "Starts the animation when what it shows, or `:run`, is another; the app renders the page more often than that.
  `make` [node opts] gives its scene: a JS object with `node`, its running time `total`, `frame`, which draws the moment
  `s`, and `fit`, which takes the node's size over as `w` and `h`."
  [make {:keys [kind answer start run] :as opts}]
  (fn [{:replicant/keys [life-cycle] :as hook}]
    (let [^js node (:replicant/node hook)
          what     [kind start run @i18n/lang]]
      (cond
        (= life-cycle :replicant.life-cycle/unmount)
        (do (stop! node)
            (some-> ^js (.-__ro node) .disconnect))

        (not (and (= what (.-__what node)) (identical? answer (.-__answer node))))
        (do (set! (.-__what node) what)
            (set! (.-__answer node) answer)
            (start! node make opts)
            (when-not (.-__ro node)
              (c/observe-resize! node (fn []
                                        (let [^js scene (.-__scene node)]
                                          (when-not (and (= (.-w scene) (.-clientWidth node))
                                                         (= (.-h scene) (.-clientHeight node)))
                                            ((.-fit scene) scene)
                                            (when (ready? scene) ((.-frame scene) scene))))))))))))

(defn counters
  "The place of the counters under a drawing (`put!` fills them)."
  [climb?]
  (list
   [:div.motion-now {:data-count "now"}]
   [:div.motion-km [:span {:data-count "km"}] [:small "km"]]
   [:div.motion-totals
    (for [[k text] (cond-> [["sessions" (t "Activities")] ["hours" (t "Time")]]
                     climb? (conj ["climb" (t "Elevation gain")]))]
      [:div {:replicant/key k} [:div.story-label text] [:b {:data-count k}]])]))

(defn spoken "What a screen reader says instead of the drawing." [name km sessions]
  (str/join ", " [name (str (ui/thousands km) " km") (t "{0} activities" (ui/thousands sessions))]))

(defn view
  "The animation `:kind` of an `/api/animation` answer with its counters; it plays when it appears, and again when
  `:run` changes. `:start` is the city One way begins in, else the answer's own."
  [{:keys [kind answer start run]}]
  (let [acts  (:activities answer)
        sums  (peek (motion/running acts))
        drawn (count (filter :shape acts))]
    [:div.motion {:replicant/key kind :role "img"
                  :aria-label (spoken (label kind (:unit answer)) (:km sums) (count acts))}
     [:canvas {:replicant/on-render (on-render scene! {:kind kind :answer answer :start (or start (:start answer))
                                                       :run run})}]
     (counters (pos? (:climb_m sums)))
     (when (and (= "layers" kind) (> drawn motion/max-layers))
       [:p.story-hint {:replicant/key "hint"}
        (t "{0} of {1} routes are drawn, evenly chosen. The numbers count all."
           motion/max-layers (ui/thousands drawn))])]))
