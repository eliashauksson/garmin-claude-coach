(ns coach.vendor
  "Libraries that are not in the app bundle: ES modules under /vendor/ (copied there by `npm install`), each loaded
  the first time something needs it.")

(defonce ^:private loading (atom {}))

(defn- import! [url]
  (js/Promise.
   (fn [resolve reject]
     (let [s  (js/document.createElement "script")
           id (str "__coachVendor" (count @loading))]
       (aset js/window id #js {:ok resolve :fail reject})
       (set! (.-textContent s)
             (str "import('" url "').then(function (m) { window." id ".ok(m); },"
                  " function (e) { window." id ".fail(e); });"))
       (.appendChild js/document.head s)))))

(defn module
  "A promise of the module at `url`. One that failed (no connection) is asked for again the next time."
  [url]
  (or (get @loading url)
      (let [p (import! url)]
        (swap! loading assoc url p)
        (.catch p (fn [_] (swap! loading dissoc url)))
        p)))

(defn maplibre
  "A promise of MapLibre GL, with its CSS."
  []
  (when-not (js/document.getElementById "maplibre-css")
    (let [link (js/document.createElement "link")]
      (set! (.-id link) "maplibre-css")
      (set! (.-rel link) "stylesheet")
      (set! (.-href link) "/vendor/maplibre/maplibre-gl.css")
      (.appendChild js/document.head link)))
  (module "/vendor/maplibre/maplibre-gl.mjs"))

(defn mediabunny
  "A promise of mediabunny, which writes video files (coach.video)."
  []
  (module "/vendor/mediabunny/mediabunny.mjs"))
