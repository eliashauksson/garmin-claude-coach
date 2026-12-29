(ns coach.motion-film
  "An animation of a time frame saved as a video. The scenes of coach.motion-canvas and coach.motion-map draw on a stage
  nobody sees, always of the same size, and each of their pictures is put on the film's canvas with the title and
  the totals. That canvas is on the page while the film is made: the map's tiles are only for what somebody looks at.
  What it is doing stands under [:ui :film]."
  (:require [coach.canvas-text :as canvas-text]
            [coach.charts :as c]
            [coach.files :as files]
            [coach.heat :as heat]
            [coach.hidden :as hidden]
            [coach.i18n :refer [t]]
            [coach.motion-canvas :as mc]
            [coach.motion-globe :as globe]
            [coach.motion-map :as motion-map]
            [coach.video :as video]))

(def ^:private width 360)
(def ^:private height 640)
(def ^:private sharp "The film's pixels for each of the stage's: 720 x 1280." 2)
(def ^:private edge 20)
(def ^:private rest-s "Seconds the last picture stays, so that one can read it." 1.5)
(def ^:private patience-ms "How long a picture waits for its map." 30000)

(def ^:private frames
  "Where the drawing lies on the film, and between which shares of its height it fades out above and below."
  {"way"    {:x 0 :y 44 :w 360 :h 436 :fade [0.09 0.91]}
   "places" {:x 0 :y 34 :w 360 :h 456 :fade [0.16 0.82]}
   :else    {:x 20 :y 56 :w 320 :h 424}})

(defn- frame-of [kind] (get frames kind (:else frames)))

(defn possible?
  "Does this browser have an encoder? Whether it takes the film's size is only asked when saving: that needs a library."
  []
  (exists? js/VideoEncoder))

(defn- tell! [changes] (@heat/action-handler [:film-state changes]))

;; ---------------------------------------------------------------------------
;; The picture

(defn- text! [ctx text opts]
  (canvas-text/fit-text! ctx text (merge {:x edge :w (- width (* 2 edge)) :color "--text" :weight 600} opts)))

(defn- ground! "The page's dark, with some blue from above." [^js ctx]
  (set! (.-globalAlpha ctx) 1)
  (set! (.-fillStyle ctx) (c/css-var "--page"))
  (.fillRect ctx 0 0 width height)
  (let [blue (c/css-var "--blue") glow (.createRadialGradient ctx 0 0 0 0 0 1)]
    (.addColorStop glow 0 blue)
    (.addColorStop glow 1 (str blue "00"))
    (.save ctx)
    (.translate ctx (/ width 2) 0)
    (.scale ctx (* 1.2 width) (* 0.55 height))
    (set! (.-globalAlpha ctx) 0.3)
    (set! (.-fillStyle ctx) glow)
    (.fillRect ctx -1 0 2 1)
    (.restore ctx)))

(defn- fade! "Fades the picture of `ctx` out above and below." [^js ctx {:keys [w h fade]}]
  (let [[from to] fade shade (.createLinearGradient ctx 0 0 0 h)]
    (doseq [[at color] [[0 "rgba(0,0,0,0)"] [from "#000"] [to "#000"] [1 "rgba(0,0,0,0)"]]]
      (.addColorStop shade at color))
    (set! (.-globalAlpha ctx) 1)
    (set! (.-globalCompositeOperation ctx) "destination-in")
    (set! (.-fillStyle ctx) shade)
    (.fillRect ctx 0 0 w h)
    (set! (.-globalCompositeOperation ctx) "source-over")))

(defn- paint!
  "Puts the film's picture together from the scene's."
  [^js film]
  (let [^js ctx (.-ctx film) ^js scene (.-scene film) ^js between (.-between film)
        {:keys [kind title dates climb?]} (.-props film)
        {:keys [x y w h fade] :as frame} (frame-of kind)
        {:keys [now km sessions hours climb]} (.-texts film)
        totals (cond-> [[(t "Activities") sessions] [(t "Time") hours]] climb? (conj [(t "Elevation gain") climb]))
        column (/ (- width (* 2 edge)) 3)]
    (ground! ctx)
    (if fade
      (do (.clearRect between 0 0 w h)
          (if (= "places" kind)
            (motion-map/compose! scene between 0 0)
            (.drawImage between (.. scene -ctx -canvas) 0 0 w h))
          (fade! between frame)
          (.drawImage ctx (.-canvas between) x y w h))
      (.drawImage ctx (.. scene -ctx -canvas) x y w h))
    (let [long (text! ctx dates {:x (- width edge) :y 34 :w 190 :size 13 :color "--text-2" :align "right"})]
      (text! ctx title {:y 34 :w (- width (* 2 edge) long 12) :size 15 :weight 700}))
    (when (= "places" kind)
      (text! ctx "© OpenStreetMap contributors" {:x (- width edge) :y 484 :size 10 :color "--text-3" :align "right"}))
    (text! ctx now {:x (/ width 2) :y 508 :size 14 :color "--text-2" :align "center"})
    (let [long (text! ctx km {:y 562 :w 280 :size 52 :weight 800})]
      (text! ctx "km" {:x (+ edge long 6) :y 562 :size 20 :color "--text-2"}))
    (doseq [[i [label value]] (map-indexed vector totals)
            :let [x (+ edge (* i column))]]
      (text! ctx label {:x x :y 592 :w (- column 8) :size 12 :color "--text-2"})
      (text! ctx value {:x x :y 614 :w (- column 8) :size 18 :weight 800}))))

;; ---------------------------------------------------------------------------
;; Making it

(defn- draw!
  "A promise of the film's picture `s` seconds after its start, with all of its map."
  [^js film s]
  (let [^js scene (.-scene film)
        places?   (= "places" (:kind (.-props film)))
        until     (+ (js/Date.now) patience-ms)
        ;; the film's last picture is a moment before its end, but the drawing has to come to its own
        _         (set! (.-s scene) (min s (.-total scene)))]
    (js/Promise.
     (fn [done failed]
       ((fn try! []
          (try
            (when-not (.-cancelled film) ((.-frame scene) scene))
            (cond
              (.-cancelled film) (done)
              (and places? (pos? (motion-map/missing scene)))
              (if (> (js/Date.now) until)
                (throw (js/Error. (t "Part of the map could not be loaded.")))
                (js/setTimeout try! 50))
              :else (do (binding [c/*tokens* (.-node film)] (paint! film))
                        (done)))
            (catch :default e (failed e)))))))))

(defn- scene!
  "The animation on a hidden stage in `node`."
  [^js node ^js film {:keys [kind answer hide?] :as props}]
  (let [places? (= "places" kind)
        {:keys [w h]} (frame-of kind)
        stage   (js/document.createElement (if places? "div" "canvas"))
        _       (js/Object.assign (.-style stage) #js {:position "absolute" :inset "0 auto auto 0" :visibility "hidden"
                                                       :width (str w "px") :height (str h "px")})
        _       (set! (.-className stage) (if places? "motion-map-node" ""))
        _       (.append node stage)
        scene   (if places?
                  (motion-map/scene! stage {:answer (cond-> answer hide? (update :places hidden/hide))})
                  (mc/scene! stage props))]
    (js/Object.assign scene #js {:sharp sharp :s 0 :tell #(set! (.-texts film) (merge (.-texts film) %))})
    ((.-fit scene) scene)
    scene))

(defn- file-name [{:keys [title from to]}] (str title " " from " " to ".mp4"))

(defn- end! [^js film]
  (set! (.-cancelled film) true)
  (when-let [^js scene (.-scene film)]
    (set! (.-stopped scene) true)
    (when-let [gone (.-gone scene)] (gone))
    (set! (.-scene film) nil)))

(defn- make! [^js film]
  (let [{:keys [kind key answer] :as props} (.-props film)
        shown (volatile! 0)]
    (set! (.-scene film) (scene! (.-node film) film props))
    (when (= "places" kind) (motion-map/forgive!))
    (-> (video/record! {:canvas     (.. film -ctx -canvas)
                        :seconds    (+ rest-s (.-total ^js (.-scene film)))
                        :draw       #(draw! film %)
                        :cancelled? #(.-cancelled film)
                        :file-name  (file-name props)
                        :progress   (fn [share]
                                      (let [percent (js/Math.floor (* 100 share))]
                                        (when (and (not= percent @shown) (not (.-cancelled film)))
                                          (vreset! shown percent)
                                          (tell! {:done percent}))))})
        (.then (fn [file]
                 (when file
                   (set! (.-done film) true)
                   (tell! {:phase "ready" :file file :key key :answer answer})))))))

(defn- mount! [^js node props]
  (let [canvas #(js/Object.assign (js/document.createElement "canvas") #js {:width (* sharp %1) :height (* sharp %2)})
        {:keys [w h]} (frame-of (:kind props))
        picture (canvas width height)
        film    #js {:node node :props props :cancelled false :texts {}
                     :ctx (.getContext picture "2d") :between (.getContext (canvas w h) "2d")}]
    (.scale (.-ctx film) sharp sharp)
    (.scale (.-between film) sharp sharp)
    (set! (.-className picture) "motion-film")
    (.append node picture)
    (set! (.-__film node) film)
    (-> (js/Promise.all #js [(video/supported? (* sharp width) (* sharp height)) (canvas-text/load-fonts)
                             (when (= "way" (:kind props)) @globe/loaded)])
        (.then (fn [[can-save?]]
                 (cond (.-cancelled film) nil
                       can-save?          (make! film)
                       :else              (tell! {:phase nil :can-save? false}))))
        (.catch (fn [^js e]
                  (when-not (.-cancelled film)
                    (js/console.error "Video not saved" e)
                    (tell! {:phase nil :error (t "The video could not be saved: {0}" (.-message e))}))))
        (.finally #(end! film)))))

(defn- leave!
  "Ends a film that goes from the page unfinished (another start city, an answer that failed), and says so: else it
  would begin again by itself as soon as the page is as it was."
  [^js film]
  (when-not (or (.-done film) (.-cancelled film)) (js/setTimeout #(tell! {:phase nil}) 0))
  (end! film))

(defn view
  "Makes the film while it is on the page. `props`: the `:kind` and `:answer` as for `motion-canvas/view`, the city One
  way begins in (`:start`), whether Place by place leaves the areas around starts and finishes empty (`:hide?`), the
  `:title`, the `:dates` in words, `:from` and `:to`, and a `:key`, which the
  finished film keeps, as it does the answer."
  [{:keys [title] :as props}]
  [:div.motion-film-box
   {:replicant/key "film" :role "img" :aria-label title
    :replicant/on-render (fn [{:replicant/keys [life-cycle node]}]
                           (case life-cycle
                             :replicant.life-cycle/mount   (mount! node props)
                             :replicant.life-cycle/unmount (some-> ^js node .-__film leave!)
                             nil))}])

(defn command! "cancel; `file` is the finished film for download and share." [[what file]]
  (case what
    "cancel"   (do (some-> ^js (js/document.querySelector ".motion-film-box") .-__film end!)
                   (tell! {:phase nil}))
    "download" (files/save! file)
    "share"    (files/share! file false)))
