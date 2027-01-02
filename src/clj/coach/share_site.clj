(ns coach.share-site
  "The pages behind the links to shared routes (coach.sharing), the only part of the app that people on the internet can
  reach. It is a server of its own, on 127.0.0.1 and its own port, which Tailscale Funnel passes on; the dashboard's
  port stays private. It knows nothing of the dashboard's routes: it answers GET for a link's page, line, picture and
  GPX file, and for the few files of the page (`files`). Everything else is 404, and nothing here writes.

  A page shows a route's name, sport, line and figures, never the athlete's name, their times or an activity."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [coach.api.http :as http]
            [coach.context :as context]
            [coach.db :as db]
            [coach.i18n :as i18n]
            [coach.route :as route]
            [coach.sharing :as sharing]
            [ring.adapter.jetty :as jetty]))

(def files
  "What the page loads besides its route: name -> [resource type]."
  (into {"share.css"               ["public/share/share.css" "text/css; charset=utf-8"]
         "share.js"                ["public/share/js/share.js" "text/javascript; charset=utf-8"]
         "map.mjs"                 ["public/share/map.mjs" "text/javascript; charset=utf-8"]
         "maplibre-gl.mjs"         ["public/vendor/maplibre/maplibre-gl.mjs" "text/javascript; charset=utf-8"]
         "maplibre-gl-worker.mjs"  ["public/vendor/maplibre/maplibre-gl-worker.mjs" "text/javascript; charset=utf-8"]
         "maplibre-gl.css"         ["public/vendor/maplibre/maplibre-gl.css" "text/css; charset=utf-8"]
         "icon.png"                ["public/img/icon-192.png" "image/png"]}
        (for [w [500 700 800]]
          [(str "font-" w ".woff2") [(str "public/fonts/plus-jakarta-sans-latin-" w "-normal.woff2") "font/woff2"]])))

(def ^:private safe-headers
  "The page may load its own files and the map, and nothing else; no other site learns the link from it."
  {"Content-Security-Policy"
   (str "default-src 'none'; script-src 'self'; style-src 'self'; font-src 'self'; worker-src 'self' blob:; "
        "img-src 'self' data: blob: https://tiles.mapterhorn.com https://tiles.openfreemap.org; "
        "connect-src 'self' https://tiles.mapterhorn.com https://tiles.openfreemap.org; "
        "base-uri 'none'; form-action 'none'; frame-ancestors 'none'")
   "Referrer-Policy"        "no-referrer"
   "X-Content-Type-Options" "nosniff"
   "X-Robots-Tag"           "noindex, nofollow"})

;; ---------------------------------------------------------------------------
;; The page

(defn- esc [s] (str/escape (str s) {\& "&amp;" \< "&lt;" \> "&gt;" \" "&quot;" \' "&#39;"}))

(defn language
  "The first language of an Accept-Language header that the app speaks."
  [header]
  (or (some #(i18n/language-ids (str/lower-case (first (str/split (str/trim %) #"[-;]"))))
            (str/split (or header "") #","))
      "en"))

(def ^:private sports
  {"road" (i18n/tk "Road") "gravel" (i18n/tk "Gravel") "hike" (i18n/tk "Hike") "trail" (i18n/tk "Trail run")})
(def ^:private grounds
  [(i18n/tk "Paved") (i18n/tk "Gravel") (i18n/tk "Natural ground") (i18n/tk "Straight line") (i18n/tk "No path")])

(defn- km [m] (route/fixed (/ m 1000.0) (if (< m 99950) 1 0)))

(defn- shell
  "A whole page: `head` and `body` are HTML."
  [lang title head body]
  (str "<!DOCTYPE html>\n<html lang=\"" lang "\"><head><meta charset=\"utf-8\">"
       "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, viewport-fit=cover\">"
       "<title>" (esc title) "</title><link rel=\"icon\" href=\"/assets/icon.png\">"
       "<link rel=\"stylesheet\" href=\"/assets/share.css\">" head "</head><body>" body "</body></html>"))

(defn- ground-bar
  "The surfaces as a bar and in words. Widths are attributes of an svg: the page allows no inline styles."
  [say ground]
  (let [total  (max 1.0 (reduce + ground))
        shares (keep-indexed (fn [i m] (when (>= (/ m total) 0.005) [i (/ m total)])) ground)]
    (str "<svg class=\"bar\" viewBox=\"0 0 100 4\" preserveAspectRatio=\"none\" aria-hidden=\"true\">"
         (str/join (map (fn [[i share] x]
                          (str "<rect class=\"ground-" i "\" x=\"" (route/fixed (* 100 x) 2)
                               "\" y=\"0\" height=\"4\" width=\"" (route/fixed (* 100 share) 2) "\"/>"))
                        shares (reductions + 0.0 (map second shares))))
         "</svg><p class=\"keys\">"
         (str/join (for [[i share] shares]
                     (str "<span><i class=\"ground-" i "\"></i>" (esc (say (grounds i))) " <b>"
                          (Math/round (* 100.0 share)) "%</b></span>")))
         "</p>")))

(defn- off-path-notes
  "What a visitor has to know about the parts without a path."
  [say {:keys [metres steepest glacier]}]
  (when metres
    (let [note (fn [title text] (str "<p class=\"wild\"><b>" (esc title) "</b> " (esc text) "</p>"))]
      (str (note (say (i18n/tk "No path for {0} km") (route/fixed (/ metres 1000) 1))
                 (say (i18n/tk "Steepest spot: {0}°. The app calculated this line from maps and terrain data. Check on site whether you can walk there.")
                      steepest))
           (when (pos? glacier)
             (note (say (i18n/tk "On a glacier for {0} km") (route/fixed (/ (max glacier 100) 1000) 1))
                   (say (i18n/tk "The line may cross crevasses. Only go there with the right equipment and experience."))))))))

(defn- mercator
  "Where the map draws a point, as a share of the world's width: x to the right, y down."
  [[lon lat]]
  [(/ (+ lon 180.0) 360.0)
   (/ (- 1.0 (/ (Math/log (Math/tan (+ (/ Math/PI 4) (/ (Math/toRadians lat) 2)))) Math/PI)) 2.0)])

(defn sketch
  "The route as a drawing, at the place and in the colours the map will show it: the friend sees it at once, and the
  map covers it when it has arrived. `backdrop` is the address of the picture of the map below it, or nil."
  [line backdrop]
  (let [places    (map mercator line)
        [x0 x1]   (apply (juxt min max) (map first places))
        [y0 y1]   (apply (juxt min max) (map second places))
        scale     (/ 1000.0 (max (- x1 x0) (- y1 y0) 1e-9))
        number    #(route/fixed (* scale %) 1)
        box       (fn [from to] (route/fixed (max 1.0 (* scale (- to from))) 1))
        place     (fn [from to] (route/fixed (- (/ (* scale (- to from)) 2) (/ route/backdrop-side 2)) 1))
        point     (fn [p] (let [[x y] (mercator p)] (str (number (- x x0)) "," (number (- y y0)))))]
    ;; a box without width or height would show nothing at all, as for a way straight to the north
    (str "<svg class=\"sketch\" viewBox=\"0 0 " (box x0 x1) " " (box y0 y1) "\" aria-hidden=\"true\">"
         (when backdrop
           (str "<image href=\"" backdrop "\" x=\"" (place x0 x1) "\" y=\"" (place y0 y1) "\" width=\""
                (route/fixed route/backdrop-side 1) "\" height=\"" (route/fixed route/backdrop-side 1) "\"/>"))
         (str/join (for [{:keys [ground points]} (route/pieces line)]
                     (str "<polyline class=\"way-" ground "\" points=\"" (str/join " " (map point points)) "\"/>")))
         "</svg>")))

(defn page
  "The HTML of a shared route; `address` is its link."
  [lang address path {:keys [name sport figures picture backdrop line]}]
  (let [say   (fn [s & args] (i18n/translate lang s args))
        {:keys [distance up down high ground off_path]} figures
        facts (say "{0} · {1} km · {2} m up" (say (sports sport)) (km distance) (Math/round (double up)))
        fact  (fn [label value unit]
                (str "<div><span>" (esc (say label)) "</span><b>" value " <small>" unit "</small></b></div>"))
        meta-tag (fn [k v] (str "<meta property=\"og:" k "\" content=\"" (esc v) "\">"))]
    (shell lang name
           (str "<link rel=\"stylesheet\" href=\"/assets/maplibre-gl.css\">"
                ;; asked for at once, not one after the other: each round trip through Funnel takes time
                (when backdrop
                  (str "<link rel=\"preload\" as=\"image\" fetchpriority=\"high\" href=\"" path "/map.jpg\">"))
                "<link rel=\"modulepreload\" href=\"/assets/maplibre-gl.mjs\">"
                "<link rel=\"modulepreload\" href=\"/assets/maplibre-gl-worker.mjs\">"
                "<link rel=\"preconnect\" href=\"https://tiles.openfreemap.org\" crossorigin>"
                (meta-tag "type" "website") (meta-tag "title" name) (meta-tag "description" facts)
                (meta-tag "url" address)
                (when picture
                  (str (meta-tag "image" (str address "/picture.jpg")) (meta-tag "image:type" "image/jpeg")
                       (meta-tag "image:width" 1200) (meta-tag "image:height" 630)
                       "<meta name=\"twitter:card\" content=\"summary_large_image\">"))
                "<script defer src=\"/assets/share.js\"></script>"
                "<script type=\"module\" src=\"/assets/map.mjs\"></script>")
           (str "<main data-route=\"" path "/route.json\">"
                "<div class=\"map\" role=\"region\" aria-label=\"" (esc (say (i18n/tk "Map"))) "\">"
                (sketch line (when backdrop (str path "/map.jpg")))
                (when backdrop
                  "<p class=\"credit\">© OpenStreetMap contributors · OpenFreeMap · Terrain © Mapterhorn</p>")
                "<div class=\"canvas\"></div></div>"
                "<section class=\"facts\"><p class=\"sport\">" (esc (say (sports sport))) "</p><h1>" (esc name) "</h1>"
                "<div class=\"nums\">"
                (fact (i18n/tk "Distance") (km distance) "km")
                (fact (i18n/tk "Climbing") (Math/round (double up)) "m")
                (fact (i18n/tk "Descent") (Math/round (double down)) "m")
                (fact (i18n/tk "Highest point") (Math/round (double high)) "m")
                "</div>" (ground-bar say ground) (off-path-notes say off_path)
                "<svg class=\"route-chart\" role=\"img\" aria-label=\""
                (esc (say (i18n/tk "Elevation along the route, with the surface shown below"))) "\"></svg>"
                "<a class=\"download\" href=\"" path "/route.gpx\" download>"
                (esc (say (i18n/tk "Download GPX"))) "</a>"
                "<p class=\"hint\">" (esc (say (i18n/tk "Open the GPX file in your sports app or transfer it to your watch or bike computer.")))
                " " (esc (say (i18n/tk "Nobody has checked this route. Watch for closures, weather and private property."))) "</p>"
                "</section></main>"))))

(defn- gone [lang]
  (let [text (i18n/translate lang (i18n/tk "This route link is invalid or no longer works.") [])]
    (shell lang text "" (str "<main class=\"gone\"><h1>" (esc text) "</h1></main>"))))

;; ---------------------------------------------------------------------------
;; Answers

(defn- html [status body] {:status status :headers {"Content-Type" "text/html; charset=utf-8"} :body body})

(def ^:private file-answer
  "Kept ready, also gzipped: the map's code is over 1 MB, and to pack it again for every visitor costs the server time."
  (memoize
   (fn [asset gzip?]
     (let [[path type] (files asset)]
       (when-let [r (io/resource path)]
         ((http/wrap-gzip (constantly {:status 200 :headers {"Content-Type" type "Cache-Control" "public, max-age=600"}
                                       :body (with-open [in (io/input-stream r)] (.readAllBytes in))}))
          {:headers (if gzip? {"accept-encoding" "gzip"} {})}))))))

(defn- gpx-name
  "For Content-Disposition: plain letters for old browsers, the whole name beside it."
  [route-name]
  (let [file  (str (str/trim (str/replace route-name #"[\\/:*?\"<>|\p{Cntrl}]+" "-")) ".gpx")
        plain (str/replace file #"[^A-Za-z0-9 ._-]" "_")]
    (str "attachment; filename=\"" plain "\"; filename*=UTF-8''"
         (str/replace (java.net.URLEncoder/encode file "UTF-8") "+" "%20"))))

(defn- route-answer [lang address path part {:keys [name line picture backdrop] :as shared}]
  (case part
    nil           (html 200 (page lang address path shared))
    "route.json"  {:status 200 :headers {"Content-Type" "application/json; charset=utf-8"}
                   :body   (json/write-str {:line line})}
    "route.gpx"   {:status 200 :headers {"Content-Type"        "application/gpx+xml; charset=utf-8"
                                         "Content-Disposition" (gpx-name name)}
                   :body   (route/gpx name line)}
    "picture.jpg" (when picture {:status 200 :headers {"Content-Type" "image/jpeg"} :body picture})
    "map.jpg"     (when backdrop {:status 200 :headers {"Content-Type" "image/jpeg"} :body backdrop})
    nil))

(def ^:private most-per-minute
  "Requests answered in a minute, from everybody together: a page needs about a dozen." 900)

(defn- limited
  "Answers 429 beyond `most` requests in the same minute."
  [handler most]
  (let [seen (atom [0 0])]
    (fn [req]
      (let [minute (quot (System/currentTimeMillis) 60000)
            [_ n]  (swap! seen (fn [[m n]] (if (= m minute) [m (inc n)] [minute 1])))]
        (if (> n most)
          {:status 429 :headers {"Content-Type" "text/plain" "Retry-After" "60"} :body "Too many requests."}
          (handler req))))))

(defn- answer
  "`find-shared`: code -> the route behind a link, or nil."
  [find-shared {:keys [request-method uri headers]}]
  (let [lang           (language (get headers "accept-language"))
        [_ asset]      (re-matches #"/assets/([a-z0-9.-]+)" (or uri ""))
        [_ code part]  (re-matches (re-pattern (str "/r/(" sharing/code-pattern ")(?:/([a-z.]+))?")) (or uri ""))]
    (or (when (= :get request-method)
          (cond
            (files asset) (file-answer asset (str/includes? (get headers "accept-encoding" "") "gzip"))
            ;; without sharing.edn the athlete no longer sees the links, so they are closed at once
            code          (when-let [shared (when (sharing/settings) (find-shared code))]
                            (some-> (route-answer lang (str (:url (sharing/settings)) "/r/" code) (str "/r/" code)
                                                  part shared)
                                    (assoc-in [:headers "Cache-Control"] "no-store")))))
        (html 404 (gone lang)))))

(defn handler
  "The whole public site as a Ring handler."
  ([find-shared] (handler find-shared most-per-minute))
  ([find-shared most]
   (let [site (http/wrap-gzip (partial answer find-shared))]
     (limited (fn [req]
                (-> (try (site req)
                         (catch Throwable e ; what went wrong is for the log, not for the internet
                           (println "Error on a shared route:" (str e))
                           {:status 500 :headers {"Content-Type" "text/plain"} :body "Something went wrong."}))
                    (update :headers merge safe-headers)))
              most))))

;; ---------------------------------------------------------------------------
;; The server

(defonce ^:private datasource (context/per-athlete-atom nil))
(defonce ^:private server (atom nil))

(defn find-shared
  "The route behind a code, of any of the athletes."
  [athletes code]
  (some (fn [a] (context/with-athlete a #(some-> @datasource (db/shared-route code)))) athletes))

(defn start!
  "Remembers the current athlete's database and starts the site, once for all athletes, where sharing is set up.
  `athletes` gives those the app serves. That it can't start doesn't stop the dashboard,
  but no links are made then."
  [ds athletes]
  (reset! datasource ds)
  (locking server
    (when-let [{:keys [url port]} (when-not @server (sharing/settings))]
      (try
        (reset! server (jetty/run-jetty (handler #(find-shared (athletes) %))
                                        {:port port :host "127.0.0.1" :join? false :max-threads 8
                                         :send-server-version? false}))
        (reset! sharing/site-down? false)
        (println (str "Shared routes on http://127.0.0.1:" port "/, for everybody at " url))
        (catch Throwable e
          (reset! sharing/site-down? true)
          (println "Shared routes can't be shown:" (str e)))))))

(defn stop! []
  (locking server
    (when-let [s @server] (.stop ^org.eclipse.jetty.server.Server s) (reset! server nil))))
