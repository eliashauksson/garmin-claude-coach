(ns coach.views.figure
  "The moving figure of an exercise and the words under it, for strength and stretching. The figure is drawn by
  resources/public/figures (docs/figures.md), which is loaded when the first one is shown."
  (:require [coach.i18n :refer [t]]
            [coach.vendor :as vendor]))

(def ^:private moves "The files that add moves, after the figure itself."
  ["/figures/strength.js" "/figures/stretches.js"])

(defn- figures
  "A promise of the figure's module, with all moves known."
  []
  (-> (vendor/module "/figures/figure.js")
      (.then (fn [^js m] (.then (js/Promise.all (into-array (map vendor/module moves))) (fn [_] m))))))

(defn- keep-side!
  "For a guided routine, the figure stays on the side being stretched, and in the held position while it's held."
  [^js fig ^js moves {:keys [move mistake] {:keys [side hold?]} :guide}]
  (let [^js m  (aget moves move)
        [b0 b1 b2 b3] (.-beat m)
        round  (+ b0 b1 b2 b3)
        base   (* side round)
        at     (mod (.-t fig) round)
        to     (cond
                 (and hold? (not mistake) (or (< at b0) (> at (+ b0 b1 -0.3)))) (+ base b0 0.05)
                 (not= side (mod (js/Math.floor (/ (.-t fig) round)) 2))        (+ base at))]
    (when to
      (set! (.-t fig) to)
      ;; one that stands still (paused, or less motion wished for) doesn't draw by itself
      (when-not (.-playing fig) (.draw fig)))))

(defn- show! [^js fig {:keys [move mistake paused? yaw]} before]
  (when (not= paused? (:paused? before)) (set! (.-playing fig) (not paused?)))
  (when (not= [move mistake] [(:move before) (:mistake before)]) (.set fig move (or mistake nil)))
  (when (not= yaw (:yaw before)) (.look fig yaw)))

(defn- hook
  "Replicant's life cycle for a canvas: makes the figure, tells it what changed, stops it at the end."
  [{:keys [move still?] :as opts}]
  (fn [{:replicant/keys [life-cycle node remember memory]}]
    (case life-cycle
      :replicant.life-cycle/mount
      (let [box (atom {:opts opts})]
        (remember box)
        (-> (figures)
            (.then (fn [^js m]
                     (when-not (:gone? @box)
                       (let [Figure (.-Figure m)
                             fig (new Figure node (:move (:opts @box)) (boolean still?))]
                         (swap! box assoc :fig fig)
                         (show! fig (:opts @box) {:move move})
                         (when (:guide opts)
                           (swap! box assoc :timer (js/setInterval #(keep-side! fig (.-MOVES m) (:opts @box)) 60)))))))
            ;; without a connection: the words are there
            (.catch (fn [_]))))

      :replicant.life-cycle/update
      (when memory
        (let [{:keys [fig] before :opts} @memory]
          (swap! memory assoc :opts opts)
          (when fig (show! fig opts before))))

      :replicant.life-cycle/unmount
      (when memory
        (swap! memory assoc :gone? true)
        (js/clearInterval (:timer @memory))
        (some-> ^js (:fig @memory) .stop)))))

(defn- canvas [{:keys [label move mistake paused? yaw guide] :as opts}]
  [:canvas {:replicant/key "canvas" :role "img" :aria-label label
            ;; what changes must be in the attributes, or the hook isn't called
            :data-show (str move "/" mistake "/" paused? "/" yaw "/" guide)
            :replicant/on-render (hook opts)}])

(defn still
  "A small picture of a move at its turning point, for lists."
  [move label]
  [:span.fig-still {:replicant/key (str "still-" move)} (canvas {:move move :label label :still? true})])

(defn stage
  "The figure, moving. `opts`: :move, :mistake (the id of the one shown, or nil), :mistake-label, :paused?, :yaw (turned
  to that side, nil for the usual one), :guide {:side 0 or 1, :hold?} for a guided
  routine, :stretch? for the words under the figure, :height in px, :label for those who can't see it."
  [{:keys [mistake mistake-label height label stretch?] :as opts}]
  [:div.fig-stage
   [:div {:style {:height (str (or height 290) "px")}}
    (canvas (assoc opts :label (t "Moving figure: {0}" label)))]
   [:span.fig-cap {:class (when mistake "bad")}
    (if mistake (t "Mistake: {0}" mistake-label) (t "Like this"))]
   ;; a mistake has its ring instead of the colours; the line keeps its place, so that nothing jumps
   [:div.fig-legend {:style (when mistake {:visibility "hidden"})}
    [:span.main (if stretch? (t "Stretched most") (t "Main muscles"))]
    [:span.help (if stretch? (t "Also stretched") (t "Helping muscles"))]]])

(defn controls
  "The buttons under a stage. `shown` is the state at `path` under the ui state: {:mistake :paused? :yaw}."
  [{:keys [mistake paused? yaw]} path]
  (let [button (fn [label k v & [on?]]
                 [:button.btn-ghost {:replicant/key label :type "button" :aria-pressed (str (boolean on?))
                                     :on {:click [(-> (into [:set-in-ui] path) (conj k v))]}} label])]
    [:div.fig-controls
     (button (if paused? (t "Play") (t "Pause")) :paused? (not paused?))
     (button (t "From the side") :yaw (if (= 0 yaw) nil 0) (= 0 yaw))
     (button (t "From the front") :yaw (if (= 88 yaw) nil 88) (= 88 yaw))
     (when mistake (button (t "Show it right") :mistake nil))
     [:span.sub (t "Drag the figure to turn it.")]]))

(defn notes
  "The words of an exercise (`coach.exercise-texts`, still in English). `shown`: the id of the mistake on the figure;
  `on-mistake`: a function from an id (nil: none) to the actions of a tap. A mistake without an :id is only words."
  [{:keys [how feel mistakes easier]} shown on-mistake]
  (list
   [:section.card {:replicant/key "how"} [:h2.fig-h (t "How to do it")]
    (into [:ol.fig-how] (for [h how] [:li (t h)]))]
   [:section.card {:replicant/key "feel"} [:h2.fig-h (t "What you should feel")] [:p (t feel)]]
   [:section.card {:replicant/key "mistakes"} [:h2.fig-h (t "Common mistakes")]
    (when (some :id mistakes) [:p.sub (t "Tap one to see it on the figure.")])
    (for [{:keys [id what fix]} mistakes]
      (if id
        [:button.fig-mistake {:replicant/key what :type "button" :aria-pressed (str (= id shown))
                              :on {:click (on-mistake (when (not= id shown) id))}}
         [:b (t what)] [:span (t fix)]]
        [:div.fig-mistake {:replicant/key what} [:b (t what)] [:span (t fix)]]))]
   (when easier
     [:section.card {:replicant/key "easier"} [:h2.fig-h (t "If it is too hard")] [:p (t easier)]])))
