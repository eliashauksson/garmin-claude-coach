(ns coach.files
  "Files made in the browser (the year's picture, a video): saving and sharing them. They go nowhere unless the athlete
  shares them.")

(defn save! [^js file]
  (let [url (js/URL.createObjectURL file)
        a   (js/document.createElement "a")]
    (set! (.-href a) url)
    (set! (.-download a) (.-name file))
    (.click a)
    ;; Safari still reads it after the click
    (js/setTimeout #(js/URL.revokeObjectURL url) 60000)))

(defn share!
  "Opens the share sheet with the file. Closing the sheet is fine, and so is a second tap while it opens
  (InvalidStateError); when it can't open, the file is saved. A tap before the file was made (`waited?`) has lost its
  permission to share by the time it is there (NotAllowedError in Safari): that is no reason to save, the next tap
  shares."
  [file waited?]
  (-> (.share js/navigator #js {:files #js [file]})
      (.catch (fn [^js e]
                (when-not (or (#{"AbortError" "InvalidStateError"} (.-name e))
                              (and waited? (= "NotAllowedError" (.-name e))))
                  (save! file))))))

(defn can-share?
  "Whether the browser can share a file of this name and type; many can't share files, or share nothing at all."
  [file-name mime]
  (boolean (and (.-canShare js/navigator)
                (.canShare js/navigator #js {:files #js [(js/File. #js [] file-name #js {:type mime})]}))))
