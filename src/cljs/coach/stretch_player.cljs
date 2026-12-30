(ns coach.stretch-player
  "The clock of the guided stretching routine: counts [:ui :stretch-play] (coach.stretching/start) down, keeps the
  phone's screen on meanwhile, and ticks the planned routine off at the end."
  (:require [coach.awake :as awake]
            [coach.stretching :as stretching]))

(defonce ^:private app (atom nil)) ; {:state the app's state atom, :api! (fn [method url body])}
(defonce ^:private clock
  ;; {:timer, :last the instant the last whole second was counted, :let-go! ends keeping the screen on}
  (atom nil))

(def ^:private path [:ui :stretch-play])

(defn install! [state api!] (reset! app {:state state :api! api!}))

(defn- halt! []
  (when-let [{:keys [timer let-go!]} @clock]
    (js/clearInterval timer)
    (let-go!))
  (reset! clock nil))

(defn- change!
  "The play after `f`. Its end ticks the planned routine off, once."
  [f]
  (let [{:keys [state api!]} @app
        before (get-in @state path)]
    (when before
      (let [{:keys [done? workout]} (get-in (swap! state update-in path f) path)]
        (when (and done? (not (:done? before)))
          (halt!)
          (when workout (api! "PATCH" (str "/api/plan/workouts/" workout) {:status "done"})))))))

(defn- tick! []
  (if (get-in @(:state @app) path)
    (let [secs (js/Math.floor (/ (- (js/Date.now) (:last @clock)) 1000))]
      (when (pos? secs)
        (swap! clock update :last + (* 1000 secs))
        (change! #(stretching/tick % secs))))
    (halt!))) ; the page was left

(defn command!
  "[:start steps routine workout-id], [:pause], [:step ±1], [:mistake id] or [:close]."
  [[op & args]]
  (let [{:keys [state]} @app]
    (case op
      :start   (let [[steps routine workout] args]
                 (halt!)
                 (swap! state assoc-in path (assoc (stretching/start steps) :routine routine :workout workout))
                 (reset! clock {:last (js/Date.now) :timer (js/setInterval tick! 200) :let-go! (awake/keep!)})
                 (js/window.scrollTo 0 0))
      :pause   (do (change! #(update % :paused? not))
                   (swap! clock assoc :last (js/Date.now)))
      :step    (do (change! #(stretching/go-to % (+ (:i %) (first args))))
                   (swap! clock assoc :last (js/Date.now)))
      :mistake (change! #(assoc % :mistake (first args)))
      :close   (do (halt!) (swap! state update :ui dissoc :stretch-play)))))
