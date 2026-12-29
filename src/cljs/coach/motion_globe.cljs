(ns coach.motion-globe
  "The globe under the animation One way: land, borders and names of the countries, seen from far away (an orthographic
  projection). Its lines come from world.json (`dev/world_data.mjs` says what is in it), so it needs no map service."
  (:require [coach.charts :as c]
            [coach.i18n :as i18n]))

(def ^:private tau (* 2 js/Math.PI))
(defn- rad [deg] (* deg (/ js/Math.PI 180)))
(defn- clamp [x] (max 0 (min 1 x)))

(defn unit-vector [lat lon]
  (let [a (rad lat) o (rad lon)]
    #js [(* (js/Math.cos a) (js/Math.cos o)) (* (js/Math.cos a) (js/Math.sin o)) (js/Math.sin a)]))

;; ---------------------------------------------------------------------------
;; The world: arcs are JS objects with `all` their points [x y z ...] on the unit sphere, `few` the same with less
;; detail, and the cap that holds them, its middle `at` and radius `wide`

(def ^:private rough "Points nearer than this, in radians, are left out of an arc's `few`." 0.006)

(defn- arc [^js steps]
  (let [n   (/ (.-length steps) 2)
        all (js/Float32Array. (* 3 n))
        few #js []]
    (loop [i 0 lon 0 lat 0]
      (when (< i n)
        (let [lon (+ lon (aget steps (* 2 i))) lat (+ lat (aget steps (inc (* 2 i))))
              ^js p (unit-vector (/ lat 100) (/ lon 100))
              k   (.-length few)]
          (.set all p (* 3 i))
          (when (or (zero? i) (= i (dec n))
                    (> (js/Math.hypot (- (aget p 0) (aget few (- k 3))) (- (aget p 1) (aget few (- k 2)))
                                      (- (aget p 2) (aget few (- k 1))))
                       rough))
            (.push few (aget p 0) (aget p 1) (aget p 2)))
          (recur (inc i) lon lat))))
    (let [mid  (fn [k] (loop [i k sum 0] (if (< i (.-length all)) (recur (+ i 3) (+ sum (aget all i))) (/ sum n))))
          x (mid 0) y (mid 1) z (mid 2)
          wide (loop [i 0 far 0]
                 (if (< i (.-length all))
                   (recur (+ i 3) (max far (js/Math.hypot (- (aget all i) x) (- (aget all (+ i 1)) y)
                                                          (- (aget all (+ i 2)) z))))
                   far))]
      #js {:all all :few (js/Float32Array. few) :x x :y y :z z :wide wide})))

(defn- world [^js data]
  (let [arcs (.map (.-arcs data) arc)
        side (fn [i] (if (neg? i) #js {:arc (aget arcs (bit-not i)) :back true} #js {:arc (aget arcs i) :back false}))]
    #js {:land    (.map (.-land data) (fn [^js ring] (.map ring side)))
         :borders (.map (.-borders data) side)
         :names   (.map (.-names data) (fn [[lat lon size en de fr]]
                                         #js {:at (unit-vector lat lon) :size size :names {:en en :de de :fr fr}}))}))

(defonce loaded
  (delay (-> (js/fetch "/world.json") (.then #(.json %)) (.then world)
             ;; the line and its cities say enough without the land
             (.catch (fn [_] nil)))))

;; ---------------------------------------------------------------------------
;; The camera

(defn camera
  "Looks at `lat`, `lon`, which come to lie in the middle `cx`, `cy` of a picture of `w` × `h`; `r` is the
  globe's radius in pixels."
  [lat lon r w h cx cy]
  (let [a (rad lat) o (rad lon)]
    #js {:sa (js/Math.sin a) :ca (js/Math.cos a) :so (js/Math.sin o) :co (js/Math.cos o)
         :r r :w w :h h :cx cx :cy cy}))

(defn project!
  "Puts the unit vector `p`, lifted to `far` radii, into `out`: x and y on the picture, and a third number that is
  negative on the globe's far side."
  [^js cam ^js p far ^js out]
  (let [x (aget p 0) y (aget p 1) z (aget p 2)
        k     (* (.-r cam) far)
        ahead (+ (* x (.-co cam)) (* y (.-so cam)))]
    (aset out 0 (+ (.-cx cam) (* k (- (* y (.-co cam)) (* x (.-so cam))))))
    (aset out 1 (- (.-cy cam) (* k (- (* z (.-ca cam)) (* (.-sa cam) ahead)))))
    (aset out 2 (+ (* z (.-sa cam)) (* (.-ca cam) ahead)))))

(def ^:private o #js [0 0 0])
(def ^:private p #js [0 0 0])

(defn- in-sight? "Could any of the arc be in the picture?" [^js cam ^js arc]
  (aset p 0 (.-x arc)) (aset p 1 (.-y arc)) (aset p 2 (.-z arc))
  (project! cam p 1 o)
  (let [d (* (.-r cam) (.-wide arc))]
    (and (> (aget o 2) (- (.-wide arc)))
         (< (- d) (aget o 0) (+ d (.-w cam)))
         (< (- d) (aget o 1) (+ d (.-h cam))))))

(defn- points
  "An arc's points, with all their detail where one could see it; an outline only has to come round outside the picture."
  [^js cam ^js arc outline?]
  (if (and (> (.-r cam) 450) (or (not outline?) (in-sight? cam arc))) (.-all arc) (.-few arc)))

(defn- border! "Adds an arc's part on the near side to the path." [^js ctx ^js cam ^js side]
  (let [^js pts (points cam (.-arc side) false)]
    (loop [i 0 down? false]
      (when (< i (.-length pts))
        (aset p 0 (aget pts i)) (aset p 1 (aget pts (+ i 1))) (aset p 2 (aget pts (+ i 2)))
        (project! cam p 1 o)
        (let [front? (pos? (aget o 2))]
          (when front? (if down? (.lineTo ctx (aget o 0) (aget o 1)) (.moveTo ctx (aget o 0) (aget o 1))))
          (recur (+ i 3) front?))))))

(defn- outline!
  "Adds an outline to the path, what is on the far side moved out to the globe's rim. True when it holds the point
  farthest from us: then this path is what the outline does not hold."
  [^js ctx ^js cam ^js ring]
  (let [r (.-r cam) cx (.-cx cam) cy (.-cy cam) sa (.-sa cam) ca (.-ca cam) so (.-so cam) co (.-co cam)
        ;; how often it goes around the middle, counted on the ray to the right. The inside is on the left, so an
        ;; outline that goes around clockwise holds the far side
        ^js state #js {:turns 0 :u 0 :v 0 :begun false}]
    (.forEach
     ring
     (fn [^js side]
       (let [back?   (.-back side)
             ^js pts (points cam (.-arc side) true)
             n       (.-length pts)]
         (loop [i (if back? (- n 3) 0)]
           (when (and (>= i 0) (< i n))
             (let [x (aget pts i) y (aget pts (+ i 1)) z (aget pts (+ i 2))
                   ahead (+ (* x co) (* y so))
                   u     (- (* y co) (* x so))
                   v     (- (* z ca) (* sa ahead))
                   k     (if (pos? (+ (* z sa) (* ca ahead))) r (/ r (max 1e-6 (js/Math.sqrt (+ (* u u) (* v v))))))
                   px (+ cx (* k u)) py (- cy (* k v))
                   u0 (.-u state) v0 (.-v state)]
               (if (.-begun state) (.lineTo ctx px py) (.moveTo ctx px py))
               (when (and (.-begun state) (not= (neg? v) (neg? v0)) (pos? (- u0 (/ (* v0 (- u u0)) (- v v0)))))
                 (set! (.-turns state) (+ (.-turns state) (if (> v v0) 1 -1))))
               (set! (.-u state) u)
               (set! (.-v state) v)
               (set! (.-begun state) true)
               (recur (if back? (- i 3) (+ i 3)))))))))
    (.closePath ctx)
    (neg? (.-turns state))))

;; ---------------------------------------------------------------------------
;; Drawing

(defn colours "The globe's colours where `node` is." [node]
  (binding [c/*tokens* node] {:sea (c/css-var "--globe-sea") :land (c/css-var "--globe-land")
                              :edge (c/css-var "--globe-edge") :text (c/css-var "--text-2")}))

(defn- names!
  "The countries' names, each where the country is large enough on the picture to hold it."
  [^js ctx ^js cam ^js names color free?]
  (set! (.-font ctx) (str "600 11px " c/font))
  (set! (.-textAlign ctx) "center")
  (set! (.-fillStyle ctx) color)
  (.forEach names
            (fn [^js entry]
              (project! cam (.-at entry) 1 o)
              (let [x (aget o 0) y (aget o 1)]
                (when (and (> (aget o 2) 0.35) (< 0 x (.-w cam)) (< 0 y (.-h cam)))
                  (let [text  (get (.-names entry) (keyword @i18n/lang))
                        width (.-width (.measureText ctx text))
                        alpha (* 0.75 (clamp (* 4 (- (/ (* (.-size entry) (.-r cam)) (max 40 width)) 0.9)))
                                 (clamp (* 4 (- (aget o 2) 0.35))))]
                    (when (and (pos? alpha) (free? x y width))
                      (set! (.-globalAlpha ctx) alpha)
                      (.fillText ctx text x (+ y 4)))))))))

(defn globe!
  "Draws the globe as `cam` sees it; `world` may still be nil. `free?` [x y width] says whether a name may stand there."
  [^js ctx ^js cam ^js world {:keys [sea land edge text]} free?]
  (let [r (.-r cam) cx (.-cx cam) cy (.-cy cam)]
    (set! (.-globalAlpha ctx) 1)
    (set! (.-fillStyle ctx) sea)
    (.beginPath ctx)
    (.arc ctx cx cy r 0 tau)
    (.fill ctx)
    (when world
      (set! (.-fillStyle ctx) land)
      (set! (.-strokeStyle ctx) edge)
      (set! (.-lineWidth ctx) 0.8)
      (.beginPath ctx)
      (let [^js inverted (.filter ^js (.-land world)
                                  (fn [^js ring]
                                    ;; the picture may lie wholly inside an outline of several arcs
                                    (when (or (next ring) (in-sight? cam (.-arc ^js (aget ring 0))))
                                      (outline! ctx cam ring))))]
        ;; the whole globe once more turns an inverted picture round
        (when (odd? (.-length inverted))
          (.moveTo ctx (+ cx r) cy)
          (.arc ctx cx cy r 0 tau)))
      (.fill ctx "evenodd")
      (.beginPath ctx)
      (.forEach ^js (.-borders world) (fn [^js side] (when (in-sight? cam (.-arc side)) (border! ctx cam side))))
      (set! (.-globalAlpha ctx) 0.8)
      (.stroke ctx)
      (names! ctx cam (.-names world) text free?))
    ;; the rim, softly lit, makes it a ball
    (set! (.-globalAlpha ctx) 1)
    (let [shade (.createRadialGradient ctx cx cy (* 0.6 r) cx cy r)]
      (.addColorStop shade 0 "rgba(0,0,0,0)")
      (.addColorStop shade 1 "rgba(0,0,0,.45)")
      (set! (.-fillStyle ctx) shade)
      (.beginPath ctx)
      (.arc ctx cx cy r 0 tau)
      (.fill ctx))))
