(ns coach.canvas-text
  "Text on a canvas in the app's font, for the pictures and videos an athlete saves."
  (:require [clojure.string :as str]
            [coach.charts :as c]))

(def ^:private weights "The font weights used on a canvas." [600 700 800])
(defn- font [weight size] (str weight " " size "px " c/font))

(defn- shortened
  "`text` cut with \"…\" until it is at most `w` wide in the context's font."
  [^js ctx text w]
  (loop [text text]
    (let [cut (str (str/trimr text) "…")]
      (if (or (= "" text) (<= (.-width (.measureText ctx cut)) w)) cut (recur (subs text 0 (dec (count text))))))))

(defn fit-text!
  "Writes `text` with its baseline at `x`, `y` and returns its width. Wider than `w` it gets a smaller font, down to
  60 %, and is then cut."
  [^js ctx text {:keys [x y w size weight color align]}]
  ;; a smaller font is not exactly that much narrower, so it shrinks again until the text fits or is at 60 %
  (loop [s size]
    (set! (.-font ctx) (font weight s))
    (let [wide (.-width (.measureText ctx text))
          less (max (* 0.6 size) (* s 0.99 (/ w wide)))]
      (when (and (> wide w) (< less s)) (recur less))))
  (set! (.-fillStyle ctx) (c/css-var color))
  (set! (.-textAlign ctx) (or align "left"))
  ;; half a pixel of grace: a font made to fit can measure a hair wider
  (let [shown (if (<= (.-width (.measureText ctx text)) (+ w 0.5)) text (shortened ctx text w))]
    (.fillText ctx shown x y)
    (.-width (.measureText ctx shown))))

(defn load-fonts
  "The fonts, also those the page has not used yet; without them it is drawn in the system's font."
  []
  (-> (js/Promise.all (into-array (map #(.load js/document.fonts (font % 40)) weights)))
      (.catch (fn [_]))))
