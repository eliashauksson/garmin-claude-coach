(ns coach.views.year.summary
  "The year in review's last card: the year as one picture to save or share. coach.year-picture says what is on it
  and where; here it gets its texts and is drawn on a canvas, which is also what the card shows.

  The PNG is made right after every drawing, not on the tap: Safari opens the share sheet only straight from a tap.
  It never leaves the browser unless the athlete shares it."
  (:require [clojure.string :as str]
            [coach.canvas-text :as canvas-text :refer [fit-text!]]
            [coach.charts :as c]
            [coach.files :as files]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.views.dashboard.common :refer [axis-date]]
            [coach.views.year.common :refer [height-text hours-text]]
            [coach.year-picture :as picture]
            [coach.year-tracks :as year-tracks]))

;; ---------------------------------------------------------------------------
;; Texts

(def ^:private totals
  "A total's label and unit."
  {:sessions    [(tk "Sessions")]
   :active_days [(tk "Active days")]
   :km          [(tk "Distance") " km"]
   :climb_m     [(tk "Elevation gain") " m"]})

(defn- texts
  "A block's texts in reading order; its draw function takes them apart again."
  [{:keys [block year to hours tiles sports peaks highest]}]
  (case block
    :header [(t "Year in review") (str year) (when to (t "So far, to {0}" (axis-date to)))]
    :totals (into [(t "Time") (hours-text hours)]
                  (mapcat (fn [[k n]] (let [[label unit] (totals k)] [(t label) (str (ui/thousands n) unit)])))
                  tiles)
    :sports (mapcat (fn [{:keys [family hours]}] [(t (:label (ui/family-by-id family))) (hours-text hours)]) sports)
    :peaks  (cond-> [(ui/thousands peaks) (if (= 1 peaks) (t "different peak reached") (t "different peaks reached"))]
              highest (conj (t "Highest")
                            (str (ui/peak-label highest) (some->> (height-text highest) (str " · ")))))
    :tracks nil))

;; ---------------------------------------------------------------------------
;; Drawing. A block is drawn from its own corner and at scale 1, `w` wide; `draw!` moves and scales the context.

(defn- draw-header! [ctx [over year under] w]
  (fit-text! ctx over {:x 0 :y 38 :w w :size 42 :weight 700 :color "--text-2"})
  (fit-text! ctx year {:x -7 :y 222 :w w :size 200 :weight 800 :color "--blue"})
  (when under (fit-text! ctx under {:x 0 :y 290 :w w :size 40 :weight 700 :color "--text"})))

(defn- draw-totals! [ctx [label hours & tiles] w]
  (fit-text! ctx label {:x 0 :y 30 :w w :size 32 :weight 600 :color "--text-2"})
  (fit-text! ctx hours {:x -3 :y 134 :w w :size 108 :weight 800 :color "--text"})
  (let [room    (- (/ w 2) 24)
        right-x (+ (/ w 2) 24)]
    (doseq [[i [label value]] (map-indexed vector (partition 2 tiles))
            :let [x (if (even? i) 0 right-x)
                  y (+ picture/tiles-top (* picture/tile-row (quot i 2)))]]
      (fit-text! ctx label {:x x :y (+ y 30) :w room :size 30 :weight 600 :color "--text-2"})
      (fit-text! ctx value {:x x :y (+ y 90) :w room :size 58 :weight 800 :color "--text"}))))

(defn- draw-sports! [^js ctx sports texts w]
  (doseq [[i {:keys [family share]} [label hours]] (map vector (range) sports (partition 2 texts))
          :let [y (* picture/sport-row i)]]
    (fit-text! ctx label {:x 0 :y (+ y 38) :w (* 0.6 w) :size 38 :weight 700 :color "--text"})
    (fit-text! ctx hours {:x w :y (+ y 38) :w (* 0.35 w) :size 38 :weight 700 :color "--text" :align "right"})
    ;; a thick line with round ends, 16 high: older Safaris have no .roundRect
    (set! (.-strokeStyle ctx) (c/css-var (:color (ui/family-by-id family))))
    (set! (.-lineWidth ctx) 16)
    (set! (.-lineCap ctx) "round")
    (.beginPath ctx)
    (.moveTo ctx 8 (+ y 66))
    (.lineTo ctx (max 9 (- (* share w) 8)) (+ y 66))
    (.stroke ctx)))

(defn- draw-peaks! [^js ctx [n under label highest] w]
  (let [x (+ 20 (fit-text! ctx n {:x -3 :y 88 :w (/ w 2) :size 108 :weight 800 :color "--text"}))]
    (fit-text! ctx under {:x x :y 88 :w (- w x) :size 38 :weight 700 :color "--text"}))
  (when highest
    (let [x (+ 20 (fit-text! ctx label {:x 0 :y 158 :w (* 0.3 w) :size 34 :weight 600 :color "--text-2"}))]
      (fit-text! ctx highest {:x x :y 158 :w (- w x) :size 34 :weight 700 :color "--text"}))))

(defn- draw-background!
  "The story's background: the page's colour with a glow of the accent from the top (.story in app.css)."
  [^js ctx]
  (let [glow (.createRadialGradient ctx 0 0 0 0 0 1)]
    (set! (.-fillStyle ctx) (c/css-var "--page"))
    (.fillRect ctx 0 0 picture/width picture/height)
    (.addColorStop glow 0 (c/alpha "--blue" 0.3))
    (.addColorStop glow 1 (c/alpha "--blue" 0))
    (set! (.-fillStyle ctx) glow)
    (.save ctx)
    (.translate ctx (/ picture/width 2) 0)
    (.scale ctx (* 1.2 picture/width) (* 0.55 picture/height))
    (.fillRect ctx -1 0 2 1)
    (.restore ctx)))

(defn- draw!
  "Draws the picture (a coach.year-picture/layout whose blocks have their `:texts`) on the canvas. The tokens are
  bound here, as this runs after a promise, where a binding around it is gone."
  [^js node {:keys [scale blocks]} drawing]
  (binding [c/*tokens* node]
    (let [ctx (.getContext node "2d")]
      (draw-background! ctx)
      (doseq [{:keys [block rect texts sports]} blocks
              :let [[x y w] rect
                    w       (/ w scale)]]
        (.save ctx)
        (when-not (= :tracks block)
          (.translate ctx x y)
          (.scale ctx scale scale))
        (case block
          :header (draw-header! ctx texts w)
          :totals (draw-totals! ctx texts w)
          :sports (draw-sports! ctx sports texts w)
          :peaks  (draw-peaks! ctx texts w)
          :tracks (year-tracks/draw! ctx rect drawing (year-tracks/colours) 3))
        (.restore ctx)))))

;; ---------------------------------------------------------------------------
;; The canvas and its file

(defn- png
  "A promise of what the canvas shows now, as a file; nil when the browser can't make one (too little memory)."
  [^js node file-name]
  (js/Promise. (fn [resolve]
                 (.toBlob node
                          (fn [blob] (resolve (when blob (js/File. #js [blob] file-name #js {:type "image/png"}))))
                          "image/png"))))

(defn- redraw!
  "Draws the newest picture and makes its file. The file before is dropped at once, so that a tap never saves what
  the athlete has just switched off; `__making` is the promise of the new one (nil when a newer took over)."
  [^js node picture drawing file-name]
  (let [version (inc (or (.-__version node) 0))
        newest? #(= version (.-__version node))]
    (set! (.-__version node) version)
    (set! (.-__file node) nil)
    (set! (.-__making node)
          (-> (canvas-text/load-fonts)
              (.then (fn [_] (when (newest?)
                               (draw! node picture drawing)
                               (png node file-name))))
              (.then (fn [file] (when (newest?)
                                  (set! (.-__file node) file)
                                  file)))))))

(defn- picture-canvas
  "The picture as an element; drawn again when it or the drawing changed, not on every render of the page. Its texts
  are part of it, so another language is another picture."
  [year-picture drawing file-name]
  [:canvas.story-picture
   {:width picture/width
    :height picture/height
    :role "img"
    :aria-label (str/join ", " (remove nil? (mapcat :texts (:blocks year-picture))))
    :replicant/on-render
    (fn [{:replicant/keys [life-cycle] :as hook}]
      (let [^js node (:replicant/node hook)]
        (when-not (or (= life-cycle :replicant.life-cycle/unmount)
                      (and (= year-picture (.-__picture node)) (identical? drawing (.-__drawing node))))
          (set! (.-__picture node) year-picture)
          (set! (.-__drawing node) drawing)
          (redraw! node year-picture drawing file-name))))}])

(defn- with-file!
  "Calls `f` with the picture's file and whether it had to wait for it: at once when it is there, as sharing needs
  it, else when it is made."
  [f]
  (when-let [^js node (js/document.querySelector "canvas.story-picture")]
    (if-let [file (.-__file node)]
      (f file false)
      (some-> (.-__making node) (.then #(some-> % (f true)))))))

(defn download! [] (with-file! (fn [file _] (files/save! file))))
(defn share! [] (with-file! files/share!))

(def ^:private can-share? (delay (files/can-share? "year.png" "image/png")))

;; ---------------------------------------------------------------------------
;; The card

(defn- tracks-switch [on?]
  [:button.story-switch {:type "button" :role "switch" :aria-checked (str on?) :class (when on? "on")
                         :on {:click [[:set-ui :year-picture-tracks (not on?)]]}}
   [:span (t "Show my tracks")]
   [:span.map-switch {:aria-hidden "true"}]])

(defn summary-card
  "`with-tracks?`: the athlete has switched the GPS tracks on; off at every start of the app. Until their drawing
  has come there is nothing to save, or the file would lack them."
  [{:keys [year tracks drawing drawing-error with-tracks?] :as d}]
  (let [waiting? (and tracks with-tracks? (not drawing) (not drawing-error))
        drawn    (when (and with-tracks? (seq (:lines drawing))) drawing)
        picture  (update (picture/layout (picture/blocks d (some? drawn)))
                         :blocks (partial mapv #(assoc % :texts (texts %))))]
    (list
     [:div.story-picture-box (picture-canvas picture drawn (str "year-in-review-" year ".png"))]
     (when tracks
       [:div.story-option
        (tracks-switch (boolean with-tracks?))
        [:p.story-hint (cond
                         waiting? (t "Loading…")
                         (and with-tracks? drawing-error) (t "Could not load: {0}" drawing-error)
                         :else (t "The drawing shows where you start most often."))]])
     [:div.story-buttons
      [:button.btn-ink {:type "button" :disabled waiting? :on {:click [[:year-picture-save]]}} (t "Save picture")]
      (when @can-share?
        [:button.btn-ghost {:type "button" :disabled waiting? :on {:click [[:year-picture-share]]}}
         (t "Share picture")])])))
