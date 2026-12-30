(ns coach.sound
  "Short tones for the guided stretching routine and the end of a rest, made in the browser (Web Audio), without files
  or a voice. A phone allows them only once a tap has started them (`unlock!`); whether one set to
  silent keeps quiet differs from phone to phone. Whether they are on belongs to the device, not to the athlete: it is
  kept in the browser."
  (:require [coach.i18n :refer [t]]))

(def ^:private stored "sounds")

(defonce ^:private switched (atom nil)) ; :on or :off once tapped here, as a browser may refuse to keep it

(defn on? []
  (if-let [s @switched]
    (= :on s)
    (try (not= "off" (.getItem js/localStorage stored)) (catch :default _ true))))

(defonce ^:private audio (atom nil))

(defn unlock! "Call it in the handler of a tap: from then on `play!` is heard." []
  (when (on?)
    (try
      (when-not @audio
        (when-let [ctx (or js/window.AudioContext js/window.webkitAudioContext)]
          (reset! audio (new ctx))))
      ;; a call or another app may have stopped it
      (when-let [^js a @audio] (when (not= "running" (.-state a)) (.catch (.resume a) (fn [_] nil))))
      (catch :default _ nil))))

(def ^:private tones
  "Each sound as [hertz start seconds]: told apart without looking."
  {:change [[660 0 0.14] [660 0.2 0.14]]
   :hold   [[880 0 0.25]]
   :end    [[660 0 0.16] [880 0.2 0.16] [1100 0.4 0.4]]
   :rest   [[880 0 0.14] [880 0.2 0.14] [1100 0.4 0.3]]})

(defn play! "`cue`: a key of `tones`." [cue]
  (when-let [^js a (when (on?) @audio)]
    (when (= "running" (.-state a))
      (doseq [[hertz start secs] (tones cue)
              :let [from (+ (.-currentTime a) start 0.02) until (+ from secs)
                    ^js tone (.createOscillator a) ^js loud (.createGain a)]]
        (set! (.. tone -frequency -value) hertz)
        ;; swells and fades within the tone, as a bare start and stop click
        (doto (.-gain loud) (.setValueAtTime 0 from) (.linearRampToValueAtTime 0.4 (+ from 0.02))
              (.setValueAtTime 0.4 (- until 0.05)) (.linearRampToValueAtTime 0 until))
        (.connect tone loud)
        (.connect loud (.-destination a))
        (.start tone from)
        (.stop tone until)))))

(defn toggle! "Switches the sounds; turned on, one is heard, so that the loudness can be set." []
  (let [now-on? (not (on?))]
    (reset! switched (if now-on? :on :off))
    (try (.setItem js/localStorage stored (if now-on? "on" "off")) (catch :default _ nil))
    (when now-on? (unlock!) (js/setTimeout #(play! :hold) 150))))

(defn button "The switch, for the pages that make sounds." []
  [:button.sound-switch {:replicant/key "sound" :type "button" :aria-pressed (str (on?)) :on {:click [[:sound]]}}
   (if (on?) (t "Sounds on") (t "Sounds off"))])
