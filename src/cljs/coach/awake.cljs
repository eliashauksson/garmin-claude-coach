(ns coach.awake
  "Keeps the phone's screen on, where the browser can (only over HTTPS or on localhost).")

(defn keep!
  "Asks for the screen to stay on, and asks again whenever the page comes back: the browser lets go when it is hidden.
  Returns the function that ends it."
  []
  (let [held (atom nil) ended? (atom false)
        let-go! (fn [] (when-let [^js l @held] (reset! held nil) (.catch (.release l) (fn [_] nil))))
        ask!    (fn []
                  (when-let [^js wake (.-wakeLock js/navigator)]
                    (when (= "visible" (.-visibilityState js/document))
                      (-> (.request wake "screen")
                          (.then (fn [l] (let-go!) (reset! held l) (when @ended? (let-go!))))
                          (.catch (fn [_] nil))))))]
    (.addEventListener js/document "visibilitychange" ask!)
    (ask!)
    (fn []
      (reset! ended? true)
      (.removeEventListener js/document "visibilitychange" ask!)
      (let-go!))))
