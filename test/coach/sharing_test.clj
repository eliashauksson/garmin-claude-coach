(ns coach.sharing-test
  "Links to saved routes, and the public site behind them: what it shows, and above all what it doesn't."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.api :as api]
            [coach.context :as context]
            [coach.db :as db]
            [coach.paths :as paths]
            [coach.route :as route]
            [coach.share-site :as site]
            [coach.sharing :as sharing]
            [reitit.core :as reitit]
            [reitit.ring :as ring])
  (:import (java.net ServerSocket URI)
           (java.net.http HttpClient HttpRequest HttpResponse$BodyHandlers)))

(def ^:private address "https://my-server.my-net.ts.net:10000")

(defn- temp-dir []
  (.toFile (java.nio.file.Files/createTempDirectory
            "coach-share" (make-array java.nio.file.attribute.FileAttribute 0))))

(defn- temp-db [] (doto (db/datasource (str (io/file (temp-dir) "test.db"))) db/migrate!))

(defn- with-sharing
  "Runs `f` with an app folder whose sharing.edn holds `content` (none when nil)."
  [content f]
  (let [dir (temp-dir)]
    (when content (spit (io/file dir "sharing.edn") content))
    (with-redefs [paths/app-dir (constantly dir)] (f))))

(def ^:private set-up (pr-str {:url (str address "/") :port 8079}))

;; 0.1° of a meridian is 11.12 km; 100 m up and 40 m down; half paved, half gravel
(def ^:private line [[7.0 46.0 500.0 0] [7.0 46.05 600.0 0] [7.0 46.1 560.0 1]])

(defn- save-route! [ds route-name]
  (db/save-route! ds {:name route-name :sport "gravel" :pref 1 :climbs 1 :explore false :closed false
                      :points [[7.0 46.0] [7.0 46.1]] :line line
                      :figures {:distance 11119.5 :up 100 :down 40 :high 600 :seconds 1234
                                :ground [5560 5560 0 0] :main_roads 0 :assumed 0}}))

(defn- api-of [ds]
  (let [app (api/app ds)]
    (fn [method path & [body]]
      (let [r (app {:request-method method :uri (str "/api/routes" path) :headers {"host" "127.0.0.1:8080"}
                    :body (io/input-stream (.getBytes (json/write-str body) "UTF-8"))})]
        [(:status r) (json/read-str (:body r) :key-fn keyword)]))))

(defn- visit
  "What the public site answers, over the databases of the athletes."
  [dbs uri & [{:keys [method headers] :or {method :get}}]]
  ((site/handler (fn [code] (some #(db/shared-route % code) dbs)))
   {:request-method method :uri uri :headers (or headers {})}))

(def ^:private jpeg (byte-array (map unchecked-byte [0xff 0xd8 0xff 0xe0 1 2 3])))
(def ^:private backdrop (byte-array (map unchecked-byte [0xff 0xd8 0xff 0xe0 9 9])))
(defn- base64 [b] (.encodeToString (java.util.Base64/getEncoder) b))
(defn- code-of [url] (last (str/split url #"/")))

(deftest settings-of-the-install
  (is (= {:url address :port 8079} (with-sharing set-up sharing/settings)) "the address without its last slash")
  (is (nil? (with-sharing nil sharing/settings)))
  (doseq [bad ["{:url \"http://a.b\" :port 8079}" "{:url \"https://a.b/x\" :port 8079}" "{:url \"https://a.b\"}"
               "{:url \"https://a.b\" :port 0}" "{:url \"https://a.b\\\" x=\\\"\" :port 1}" "{" "[]" ""]]
    (let [r (atom :unread)]
      (is (str/includes? (with-out-str (reset! r (with-sharing bad sharing/settings))) "can't be used") bad)
      (is (nil? @r) bad))))

(deftest codes-are-long-and-new
  (let [codes (repeatedly 1000 sharing/new-code)]
    (is (every? #(re-matches sharing/code-pattern %) codes))
    (is (= 1000 (count (set codes))))
    (is (= 16 (alength (.decode (java.util.Base64/getUrlDecoder) ^String (first codes)))) "128 bits")))

(deftest a-link-is-made-kept-and-ended
  (let [ds (temp-db) send (api-of ds) id (save-route! ds "Round the hill") path (str "/saved/" id "/share")]
    (testing "not where sharing isn't set up"
      (with-sharing nil
        (fn []
          (is (= [400 {:error "Link sharing is off on this computer."}] (send :post path {})))
          (is (empty? (db/shared-codes ds))))))
    (with-sharing set-up
      (fn []
        (let [[status {:keys [url routes]}] (send :post path {:picture (base64 jpeg)}) code (code-of url)]
          (is (= 200 status))
          (is (= (str address "/r/" code) url (:shared_url (first routes))))
          (is (re-matches sharing/code-pattern code))
          (is (= (seq jpeg) (seq (:picture (db/shared-route ds code)))))
          (send :post path {:backdrop (base64 backdrop)})
          (is (= [(seq jpeg) (seq backdrop)] (map seq ((juxt :picture :backdrop) (db/shared-route ds code))))
              "each picture stays until a new one of its kind comes")
          (testing "again: the same link, without a new picture the old one"
            (is (= url (:url (second (send :post path {})))))
            (is (= (seq jpeg) (seq (:picture (db/shared-route ds code))))))
          (testing "what isn't a picture is refused"
            (doseq [bad ["%%%" "" (base64 (.getBytes "<svg/>"))
                         (base64 (byte-array 700000 (map unchecked-byte [0xff 0xd8 0xff])))]]
              (is (= 400 (first (send :post path {:picture bad}))))
              (is (= 400 (first (send :post path {:backdrop bad}))))))
          (testing "ending it"
            (is (= 200 (:status (visit [ds] (str "/r/" code)))))
            (is (nil? (:shared_url (first (:routes (second (send :delete path nil)))))))
            (doseq [part ["" "/route.gpx" "/route.json" "/picture.jpg" "/map.jpg"]]
              (is (= 404 (:status (visit [ds] (str "/r/" code part)))) part)))
          (testing "a new one is another"
            (is (not= url (:url (second (send :post path {}))))))
          (testing "it goes with its route"
            (send :delete (str "/saved/" id) nil)
            (is (empty? (db/shared-codes ds)))))
        (is (= 404 (first (send :post "/saved/999/share" {}))) "no route of this athlete")
        (is (= 404 (first (send :delete "/saved/999/share" nil))))))))

(deftest the-page
  (let [ds (temp-db) id (save-route! ds "Tea & <b>\"cake\"</b>")]
    (with-sharing set-up
      (fn []
        (let [url  (sharing/share! ds id {:picture (base64 jpeg) :backdrop (base64 backdrop)})
              path (str "/r/" (code-of url))
              get* (fn [part & [lang]] (visit [ds] (str path part) {:headers {"accept-language" lang}}))
              page (:body (get* "" "en-GB"))]
          (is (str/includes? page "<h1>Tea &amp; &lt;b&gt;&quot;cake&quot;&lt;/b&gt;</h1>"))
          (is (not (str/includes? page "<b>\"cake\"")))
          (doseq [text ["<meta property=\"og:description\" content=\"Gravel · 11.1 km · 100 m up\">"
                        (str "<meta property=\"og:image\" content=\"" url "/picture.jpg\">")
                        (str "<meta property=\"og:url\" content=\"" url "\">")
                        "11.1 <small>km" "100 <small>m" "40 <small>m" "600 <small>m" "Paved <b>50%" "Gravel <b>50%"]]
            (is (str/includes? page text) text))
          (is (= (str "Tea &amp; &lt;b&gt;&quot;cake&quot;&lt;/b&gt; © OpenStreetMap contributors · OpenFreeMap · Terrain © Mapterhorn Gravel "
                      "Tea &amp; &lt;b&gt;&quot;cake&quot;&lt;/b&gt; Distance 11.1 km Climbing 100 m Descent 40 m Highest point 600 m "
                      "Paved 50% Gravel 50% Download GPX Open the GPX file in your sports app or transfer it to your watch or bike "
                      "computer. Nobody has checked this route. Watch for closures, weather and private property.")
                 (str/trim (str/replace (str/replace page #"<[^>]*>" " ") #"\s+" " ")))
              "every word on it: no athlete, no time, no date")
          (is (not (re-find #"1234|created|points\\?\":" page)) "nor in what isn't seen")
          (testing "in the friend's language"
            (is (str/includes? (:body (get* "" "de-CH,de;q=0.9,en;q=0.8")) "GPX herunterladen"))
            (is (str/includes? (:body (get* "" "it, fr-CH;q=0.8")) "Télécharger le GPX"))
            (is (str/includes? (:body (get* "" nil)) "Download GPX")))
          (is (= {"line" line} (json/read-str (:body (get* "/route.json")))) "the line and nothing else")
          (is (= (route/gpx "Tea & <b>\"cake\"</b>" line) (:body (get* "/route.gpx"))) "the same file as from the app")
          (is (= "attachment; filename=\"Tea _ -b-cake-b-.gpx\"; filename*=UTF-8''Tea%20%26%20-b-cake-b-.gpx"
                 (get-in (get* "/route.gpx") [:headers "Content-Disposition"])))
          (is (= (seq jpeg) (seq (:body (get* "/picture.jpg")))))
          (is (= (seq backdrop) (seq (:body (get* "/map.jpg")))))
          (is (str/includes? page (str "<image href=\"" path "/map.jpg\"")))
          (is (str/includes? page "© OpenStreetMap contributors") "the picture of the map names its sources")
          (doseq [part ["" "/route.gpx" "/route.json" "/picture.jpg" "/map.jpg" "/nothing"]
                  :let [h (:headers (get* part))]]
            (is (= ["noindex, nofollow" "no-referrer"] [(h "X-Robots-Tag") (h "Referrer-Policy")]) part)
            (is (nil? (h "Set-Cookie")))
            (when (not= "/nothing" part) (is (= "no-store" (h "Cache-Control")) "an ended link ends at once"))))
        (testing "without a picture there is none"
          (let [id (save-route! ds "Plain") path (str "/r/" (code-of (sharing/share! ds id nil)))]
            (is (not (str/includes? (:body (visit [ds] path)) "og:image")))
            (is (not (str/includes? (:body (visit [ds] path)) "map.jpg")))
            (is (= 404 (:status (visit [ds] (str path "/map.jpg")))))
            (is (= 404 (:status (visit [ds] (str path "/picture.jpg")))))))))))

(deftest nothing-else-is-public
  (with-sharing set-up
    (fn []
      (let [ds   (temp-db)
            path (str "/r/" (code-of (sharing/share! ds (save-route! ds "One") nil)))
            uris (map #(str/replace (first %) #":[a-z]+" "1") (reitit/routes (ring/router (api/routes ds))))]
        (is (> (count uris) 100) "the scan finds the dashboard's routes")
        (doseq [uri (concat uris ["/" "/index.html" "/js/main.js" "/r" "/r/" "/r/x" (str path "x") (str path "/")
                                  (str path "/../..") "/assets/" "/assets/../index.html" "/assets/main.js"
                                  "/assets/app.css" "/r/AAAAAAAAAAAAAAAAAAAAAA" "//" nil])]
          (is (= 404 (:status (visit [ds] uri))) uri))
        (doseq [method [:post :put :patch :delete :head :options]]
          (is (= 404 (:status (visit [ds] path {:method method}))) method))
        (is (= 200 (:status (visit [ds] path))))))))

(deftest its-files-are-there
  (doseq [[asset [path _]] site/files
          ;; those `npm install` and the build put there aren't in git
          :when (or (not (re-find #"/(js|vendor|fonts)/" path)) (io/resource path))]
    (is (= 200 (:status (visit [] (str "/assets/" asset)))) asset)))

(defn- unzip [^bytes b]
  (with-open [in (java.util.zip.GZIPInputStream. (io/input-stream b))] (.readAllBytes in)))

(deftest its-scripts-and-styles-travel-gzipped
  (doseq [[asset [path type]] site/files
          :when (re-find #"^text/" type)
          :let [found (io/resource path)] :when found ; the build's own files aren't in git
          :let [raw  (with-open [in (io/input-stream found)] (.readAllBytes in))
                r    (visit [] (str "/assets/" asset) {:headers {"accept-encoding" "gzip, deflate, br"}})
                r-as-is (visit [] (str "/assets/" asset))]
          :when (< 1024 (alength raw))]
    (is (= "gzip" (get-in r [:headers "Content-Encoding"])) asset)
    (is (< (alength ^bytes (:body r)) (* 0.4 (alength raw))) asset)
    (is (java.util.Arrays/equals raw ^bytes (unzip (:body r))) asset)
    (is (nil? (get-in r-as-is [:headers "Content-Encoding"])) "not for those who can't read it")
    (is (java.util.Arrays/equals raw ^bytes (:body r-as-is)) asset)))

(deftest the-page-asks-early-for-files-that-exist
  (let [html   (site/page "en" address "/r/x" {:name "A" :sport "gravel" :line line
                                                 :figures {:distance 1 :up 0 :down 0 :high 0 :ground [1 0 0 0]}})
        early  (map second (re-seq #"modulepreload\" href=\"/assets/([^\"]+)" html))
        script (slurp (io/resource "public/share/map.mjs"))]
    (is (= 2 (count early)))
    (doseq [asset early]
      (is (contains? site/files asset))
      (is (str/includes? script (str "\"/assets/" asset "\"")) "the script uses the very same address"))))

(deftest errors-say-nothing
  (let [r (atom nil)]
    (with-sharing set-up
      (fn []
        (with-out-str (reset! r ((site/handler (fn [_] (throw (ex-info "SELECT secret" {}))))
                                 {:request-method :get :uri "/r/AAAAAAAAAAAAAAAAAAAAAA" :headers {}})))))
    (is (= [500 "Something went wrong."] ((juxt :status :body) @r)))))

(deftest too-many-requests
  (let [handler (site/handler (constantly nil) 3)
        answers (repeatedly 8 #(:status (handler {:request-method :get :uri "/" :headers {}})))]
    ;; a minute can end in between, once: then up to 3 more get through
    (is (= [404 404 404] (take 3 answers)))
    (is (<= 2 (count (filter #{429} answers))))))

(defn- free-port [] (with-open [s (ServerSocket. 0)] (.getLocalPort s)))

(deftest one-site-for-all-athletes
  (let [port (free-port) anna (temp-db) main (temp-db)
        fetch (fn [path]
                (let [request (.build (HttpRequest/newBuilder (URI. (str "http://127.0.0.1:" port path))))]
                  (.statusCode (.send (HttpClient/newHttpClient) request (HttpResponse$BodyHandlers/ofString)))))]
    (with-sharing (pr-str {:url address :port port})
      (fn []
        (try
          (with-out-str
            (site/start! main (constantly [nil "anna"]))
            (context/with-athlete "anna" #(site/start! anna (constantly [nil "anna"]))))
          (let [codes (into {} (for [[ds route-name] [[main "Main's way"] [anna "Anna's way"]]
                                     :let [id (save-route! ds route-name)]]
                                 [route-name (code-of (sharing/share! ds id nil))]))
                page  #(:body (visit [main anna] (str "/r/" (codes %))))]
            (doseq [[_ code] codes] (is (= 200 (fetch (str "/r/" code)))))
            (is (str/includes? (page "Main's way") "<h1>Main&#39;s way</h1>"))
            (is (str/includes? (page "Anna's way") "<h1>Anna&#39;s way</h1>")))
          (testing "through the dashboard, an athlete reaches only their own routes"
            (let [id (save-route! main "Second way") link (sharing/share! main id nil)]
              (doseq [method [:post :delete]]
                (is (= 404 (first ((api-of anna) method (str "/saved/" id "/share") {})))))
              (is (= 200 (fetch (str "/r/" (code-of link)))))))
          (is (= 404 (fetch "/api/overview")))
          (finally (site/stop!)))
        (is (thrown? java.net.ConnectException (fetch "/")))))))

(deftest links-close-with-the-settings
  (let [ds (temp-db)
        path (with-sharing set-up #(str "/r/" (code-of (sharing/share! ds (save-route! ds "Route") nil))))]
    (is (= 200 (with-sharing set-up #(:status (visit [ds] path)))))
    (is (= 404 (with-sharing nil #(:status (visit [ds] path)))))
    (is (= 200 (with-sharing set-up #(:status (visit [ds] path)))) "and open with them again")))

(deftest no-link-for-a-route-that-is-gone
  (with-sharing set-up
    (fn []
      (let [ds (temp-db) id (save-route! ds "Route")]
        (db/delete-route! ds id)
        (is (nil? (sharing/share! ds id {:picture (base64 jpeg)})))
        (is (= {} (db/shared-codes ds)))))))

(deftest no-links-without-their-pages
  (with-open [other (ServerSocket. 0 1 (java.net.InetAddress/getByName "127.0.0.1"))]
    (with-sharing (pr-str {:url address :port (.getLocalPort other)})
      (fn []
        (let [ds (temp-db) id (save-route! ds "Route") send (api-of ds)]
          (try
            (is (str/includes? (with-out-str (site/start! ds (constantly [nil]))) "can't be shown") "the port is taken")
            (is (not (sharing/can-share?)))
            (is (= 400 (first (send :post (str "/saved/" id "/share") {}))))
            (.close other)
            (with-out-str (site/start! ds (constantly [nil])))
            (is (= 200 (first (send :post (str "/saved/" id "/share") {}))))
            (finally (site/stop!) (reset! sharing/site-down? false))))))))

(defn- drawn [svg] (for [[_ way points] (re-seq #"way-(\d)\" points=\"([^\"]+)" svg)]
                     [way (mapv #(mapv parse-double (str/split % #",")) (str/split points #" "))]))

(deftest the-sketch-lies-as-the-map-draws-it
  (testing "a square of the map near 46° north: 0.1° of longitude is as wide as 0.1° * cos(46°) of latitude is high"
    (let [high (* 0.1 (Math/cos (Math/toRadians 46.0)))
          svg  (site/sketch [[7.0 46.0 0 0] [7.1 46.0 0 0] [7.1 (+ 46.0 high) 0 1]] "/m.jpg")
          [[a [p q]] [b [r s]]] (drawn svg)]
      (is (= ["0" "1"] [a b]) "paved, then gravel")
      (is (= q r) "without a gap")
      (doseq [[[x y] [ex ey]] [[p [0 1000]] [q [1000 1000]] [s [1000 0]]]]
        (is (< (abs (- x ex)) 2)) (is (< (abs (- y ey)) 2) "north is up"))
      (testing "the picture of the map: the route takes three quarters of it, in the middle"
        (let [[x y w h] (for [k ["x" "y" "width" "height"]]
                          (parse-double (second (re-find (re-pattern (str "<image [^>]*\\b" k "=\"([^\"]+)")) svg))))]
          (is (= w h)) (is (< (abs (- 0.75 (/ 1000 w))) 0.001))
          (is (< (abs (- 500 (+ x (/ w 2)))) 2)) (is (< (abs (- 500 (+ y (/ h 2)))) 2))))))
  (testing "a way straight north or east has a box too, or the browser shows nothing"
    (doseq [end [[7.0 46.1 0 0] [7.1 46.0 0 0] [7.0 46.0 0 0]]
            :let [svg (site/sketch [[7.0 46.0 0 0] end] nil)]
            side (map parse-double (rest (re-find #"viewBox=\"0 0 ([^ ]+) ([^ ]+)\"" svg)))]
      (is (pos? side) end)))
  (is (seq (drawn (site/sketch [[7.0 46.0 0 0] [7.0 46.0 0 0]] nil))) "a route that goes nowhere breaks nothing"))

(deftest says-where-there-is-no-path
  (let [html (fn [figures] (site/page "en" "https://a.b/r/x" "/r/x"
                                      {:name "Wild" :sport "hike"
                                       :line [[7.0 46.0 500.0 2] [7.0 46.01 500.0 (+ 17 (* 32 38))]]
                                       :figures (merge {:distance 1112 :up 0 :down 0 :high 500
                                                        :ground [0 0 0 0 1112]} figures)}))
        off  {:metres 1112 :glacier 0 :scree 0 :rock 0 :steepest 38}]
    (is (not (str/includes? (html {}) "class=\"wild\"")) "a route saved before there were such parts")
    (let [page (html {:off_path off})]
      (is (str/includes? page "No path for 1.1 km"))
      (is (str/includes? page "38°"))
      (is (str/includes? page "class=\"way-4\""))
      (is (not (str/includes? page "crevasses"))))
    (is (str/includes? (html {:off_path (assoc off :glacier 300)}) "crevasses"))))
