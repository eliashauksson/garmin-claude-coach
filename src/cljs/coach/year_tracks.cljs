(ns coach.year-tracks
  "The year in review's drawing of GPS tracks: lines on a canvas without a map under them, so no tile
  server is asked. What is drawn (which area, how fine) is coach.year/drawing's choice."
  (:require [coach.charts :as c]
            [coach.track :as track]
            [coach.ui :as ui]))

(def ^:private min-side-deg "A frame is at least this wide and high, or one short track would fill it." 0.005)

(defn draw!
  "Draws a `drawing` (coach.year/drawing) into the rectangle of the 2D context, as large as fits and
  centred, with `colours` by sport family id. A route repeated grows to its sport's full
  colour (not \"lighter\" as on the Map tab: it would turn white, and the colour is the legend's)."
  [^js ctx [x y w h] {:keys [bbox lines]} colours width]
  (let [[south west north east] bbox
        mid-lat (/ (+ south north) 2)
        mid-lon (/ (+ west east) 2)
        shrink  (js/Math.cos (* mid-lat (/ js/Math.PI 180))) ; a degree of longitude against one of latitude
        scale   (min (/ w (* shrink (max min-side-deg (- east west))))
                     (/ h (max min-side-deg (- north south))))
        centre-x (+ x (/ w 2))
        centre-y (+ y (/ h 2))]
    (.save ctx)
    (set! (.-globalAlpha ctx) 0.65)
    (set! (.-lineWidth ctx) width)
    (set! (.-lineJoin ctx) "round")
    (doseq [{:keys [id]} ui/families
            line         (get lines id)]
      (set! (.-strokeStyle ctx) (colours id))
      (.beginPath ctx)
      (doseq [[lat lon] (track/decode line)]
        (.lineTo ctx (+ centre-x (* scale shrink (- lon mid-lon))) (- centre-y (* scale (- lat mid-lat)))))
      (.stroke ctx))
    (.restore ctx)))

(defn colours
  "The sport families' colours by id, as `draw!` takes them; call it inside a `c/*tokens*` binding."
  []
  (into {} (map (juxt :id #(c/css-var (:color %)))) ui/families))

(defn- fill!
  "Sizes the canvas to its box in the screen's own pixels and draws into it."
  [^js node drawing]
  (let [ratio   (or js/window.devicePixelRatio 1)
        w       (.-clientWidth node)
        h       (.-clientHeight node)
        margin  12
        colours (binding [c/*tokens* node] (colours))]
    (set! (.-width node) (js/Math.round (* ratio w)))
    (set! (.-height node) (js/Math.round (* ratio h)))
    (when (and (> w (* 2 margin)) (> h (* 2 margin)))
      (let [ctx (.getContext node "2d")]
        (.scale ctx ratio ratio)
        (draw! ctx [margin margin (- w (* 2 margin)) (- h (* 2 margin))] drawing colours 1.6)))))

(defn canvas
  "The drawing as an element; drawn again when its size changes, not on every render of the page (the app
  renders on each sync poll, and a year of tracks takes a phone a while)."
  [drawing]
  [:canvas.story-map
   {:aria-hidden "true"
    :replicant/on-render
    (fn [{:replicant/keys [life-cycle] :as hook}]
      (let [^js node (:replicant/node hook)]
        (cond
          (= life-cycle :replicant.life-cycle/unmount)
          (some-> (.-__ro node) .disconnect)

          (not (identical? drawing (.-__drawing node)))
          (do (set! (.-__drawing node) drawing)
              (if (.-__ro node)
                (fill! node drawing)
                ;; the observer also calls once at the start, when the box has its size
                (c/observe-resize! node #(fill! node (.-__drawing node))))))))}])
