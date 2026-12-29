(ns coach.video
  "A drawing that depends on the time, saved as an MP4: `record!` asks for one frame after the other, waits until it is
  drawn and gives it to the browser's own encoder (WebCodecs), so a slow device makes the same film, only later. It
  knows nothing about what is drawn. The library mediabunny puts the frames into the file.

  WebCodecs is there only over HTTPS or on localhost."
  (:require [coach.vendor :as vendor]))

(def fps 30)
(def ^:private codecs "H.264 plays everywhere; the others are for browsers that can't write it." #js ["avc" "vp9" "av1"])
(def ^:private keep-awake-type "screen")

(defn- bitrate "8 Mbit/s for 1280 x 720 at 30 frames, in proportion for others." [w h]
  (js/Math.round (* 8e6 (/ (* w h) 921600))))

(defn- codec
  "A promise of the first codec this browser can write at that size, nil without any."
  [^js mb w h]
  (if (exists? js/VideoEncoder)
    (.getFirstEncodableVideoCodec mb codecs #js {:width w :height h :bitrate (bitrate w h)})
    (js/Promise.resolve nil)))

(defn supported?
  "A promise of whether this browser can save a video of that size."
  [w h]
  (if (exists? js/VideoEncoder)
    (-> (vendor/mediabunny) (.then #(codec % w h)) (.then some?))
    (js/Promise.resolve false)))

(defn- stay-awake!
  "Asks the phone not to switch its screen off, which would stop the drawing. A promise of a function that ends it."
  []
  (if-let [^js lock (.-wakeLock js/navigator)]
    (-> (.request lock keep-awake-type)
        (.then (fn [^js held] #(.release held)))
        (.catch (fn [_] (fn []))))
    (js/Promise.resolve (fn []))))

(defn record!
  "A promise of the film as a File; nil when it was cancelled.
  :canvas     what is filmed; its width and height are the film's, both even
  :seconds    how long the film is
  :draw       draws the second it is given on the canvas and returns a promise of being done
  :progress   called with the share done, 0 to 1
  :cancelled? asked before each frame"
  [{:keys [^js canvas seconds draw progress cancelled? file-name]}]
  (let [w (.-width canvas) h (.-height canvas)
        n (js/Math.round (* fps seconds))]
    (-> (vendor/mediabunny)
        ;; the library first: without it nothing would let the screen sleep again
        (.then (fn [mb] (.then (stay-awake!) (fn [let-sleep] #js [mb let-sleep]))))
        (.then
         (fn [[^js mb let-sleep]]
           (-> (codec mb w h)
               (.then
                (fn [codec]
                  (when-not codec (throw (js/Error. "no video encoder")))
                  (let [^js target (new (.-BufferTarget mb))
                        ^js output (new (.-Output mb) #js {:format (new (.-Mp4OutputFormat mb)) :target target})
                        ^js source (new (.-CanvasSource mb) canvas #js {:codec codec :bitrate (bitrate w h)})
                        frame! (fn frame! [i]
                                 (cond
                                   (cancelled?) (js/Promise.resolve false)
                                   (= i n)      (js/Promise.resolve true)
                                   :else (-> (draw (/ i fps))
                                             ;; waits when the encoder is behind
                                             (.then #(.add source (/ i fps) (/ 1 fps)))
                                             (.then (fn [_] (progress (/ (inc i) n)) (frame! (inc i)))))))]
                    (.addVideoTrack output source #js {:frameRate fps})
                    (-> (.start output)
                        (.then #(frame! 0))
                        (.then (fn [whole?]
                                 (if whole?
                                   (.then (.finalize output)
                                          #(when-not (cancelled?)
                                             (js/File. #js [(.-buffer target)] file-name #js {:type "video/mp4"})))
                                   (.then (.cancel output) (fn [_] nil)))))
                        (.catch (fn [e] (.catch (.cancel output) (fn [_])) (throw e)))))))
               (.finally let-sleep)))))))
