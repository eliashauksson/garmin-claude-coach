(ns coach.ground-tiles
  "The ground for ways without a path (coach.pathless), from map tiles: heights from Mapterhorn, paths, rock, scree,
  glaciers, bushes, water and railways from OpenFreeMap's vector tiles (OpenStreetMap), and in Switzerland the wildlife
  rest zones from swisstopo. The three see which of their tiles are asked for. Nothing is kept on disk.

  A vector tile is a protocol buffer: https://github.com/mapbox/vector-tile-spec/tree/master/2.1. `layers` reads the
  little of it that is needed here."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.pathless :as pathless]
            [coach.peaks :as peaks]
            [coach.terrain :as terrain])
  (:import (java.awt BasicStroke Color Graphics2D RenderingHints)
           (java.awt.geom AffineTransform Path2D Path2D$Double)
           (java.awt.image BufferedImage)
           (java.io ByteArrayInputStream)
           (java.net URI)
           (java.net.http HttpClient HttpRequest HttpResponse$BodyHandlers)
           (java.nio ByteBuffer ByteOrder)
           (java.time Duration)
           (java.util Arrays)
           (java.util.concurrent ExecutionException Executors ExecutorService Future Future$State Semaphore
                                 ThreadFactory)
           (java.util.zip GZIPInputStream)))

(set! *warn-on-reflection* true)

(def map-url "The address of the newest vector tiles is in the answer." "https://tiles.openfreemap.org/planet")
(def zones-url
  "https://api3.geo.admin.ch/rest/services/all/MapServer/identify?geometryType=esriGeometryEnvelope&geometry=%s,%s,%s,%s&sr=4326&tolerance=0&layers=all:ch.bafu.wrz-wildruhezonen_portal&returnGeometry=true&geometryFormat=geojson&limit=200&lang=en")
(def ^:private map-zoom "The finest vector tiles: each covers four elevation tiles of zoom 15." 14)
(def ^:private zones-zoom "The squares, some 7 km wide, the rest zones are asked for in." 12)

;; ---------------------------------------------------------------------------
;; Protocol buffers

(defn- varint ^long [^ByteBuffer b]
  (loop [shift 0 n 0]
    (let [x (long (.get b)) n (bit-or n (bit-shift-left (bit-and x 127) shift))]
      (if (neg? x) (recur (+ shift 7) n) n))))

(defn- part ^ByteBuffer [^ByteBuffer b]
  (let [n (varint b) p (.slice b)]
    (.limit p (int n))
    (.position b (+ (.position b) (int n)))
    (.order p ByteOrder/LITTLE_ENDIAN)))

(defn- fields
  "The fields of a message, in their order: [[number value]]; a value is a number, or a part of the buffer."
  [^ByteBuffer b]
  (loop [out (transient [])]
    (if-not (.hasRemaining b)
      (persistent! out)
      (let [k (varint b) n (bit-shift-right k 3)]
        (recur (conj! out [n (case (bit-and k 7)
                               0 (varint b)
                               1 (.getDouble b)
                               2 (part b)
                               5 (.getFloat b)
                               (throw (ex-info "Not a vector tile." {})))]))))))

(defn- text [^ByteBuffer b] (let [a (byte-array (.remaining b))] (.get (.duplicate b) a) (String. a "UTF-8")))
(defn- numbers [^ByteBuffer b]
  (let [b (.duplicate b)] (loop [out []] (if (.hasRemaining b) (recur (conj out (varint b))) out))))

(defn- shape
  "The lines or rings of a geometry: [[[x y] …] …]."
  [numbers]
  (let [signed (fn [^long n] (bit-xor (unsigned-bit-shift-right n 1) (- (bit-and n 1))))]
    (loop [[command & more] numbers x 0 y 0 out []]
      (if-not command
        out
        (let [n (bit-shift-right (long command) 3)]
          (case (bit-and (long command) 7)
            7 (recur more x y out) ; a ring closes by itself when it is filled
            (1 2) (let [move? (= 1 (bit-and (long command) 7))
                        [x y out] (reduce (fn [[x y out] [dx dy]]
                                            (let [x (+ (long x) (long (signed dx))) y (+ (long y) (long (signed dy)))]
                                              [x y (if move?
                                                     (conj out [[x y]])
                                                     (update out (dec (count out)) conj [x y]))]))
                                          [x y out] (partition 2 (take (* 2 n) more)))]
                    (recur (drop (* 2 n) more) (long x) (long y) out))
            (throw (ex-info "Not a vector tile." {}))))))))

(defn layers
  "The `wanted` layers of a vector tile, each {:extent :features}; a feature is {:type 1 point 2 line 3 area :tags
  :shape}, its shape in the tile's own units from the north-west corner."
  [^bytes data wanted]
  (let [data (if (and (> (alength data) 1) (= 31 (aget data 0)) (= -117 (aget data 1)))
               (.readAllBytes (GZIPInputStream. (ByteArrayInputStream. data)))
               data)]
    (into {}
          (for [[n layer] (fields (.order (ByteBuffer/wrap data) ByteOrder/LITTLE_ENDIAN)) :when (= 3 n)
                :let [fs    (fields layer)
                      all   (fn [k] (map second (filter #(= k (first %)) fs)))
                      title (text (first (all 1)))]
                :when (wanted title)
                :let [names  (mapv text (all 3))
                      values (mapv (fn [v] (let [[k x] (first (fields v))] (if (= 1 k) (text x) x))) (all 4))]]
            [title {:extent (or (first (all 5)) 4096)
                    :features (vec (for [f (all 2) :let [{tags 2 kind 3 geometry 4} (into {} (fields f))]
                                         :when (and kind geometry)]
                                     {:type  kind
                                      :tags  (into {} (map (fn [[k v]] [(names k) (values v)]))
                                                   (partition 2 (when tags (numbers tags))))
                                      :shape (shape (numbers geometry))}))}]))))

;; ---------------------------------------------------------------------------
;; What the map shows, as squares

(def ^:private cover
  "The ground of an area on the map, by its `subclass` or `class` (openmaptiles.org/schema), what is drawn last counting."
  [["wood" :forest] ["scrub" :bush] ["wetland" :swamp] ["sand" :scree] ["scree" :scree] ["bare_rock" :rock]
   ["ice" :glacier]])

(def ^:private ways #{"path" "track" "minor" "service" "tertiary" "secondary" "primary" "trunk"})

(defn- picture ^BufferedImage [side] (BufferedImage. side side BufferedImage/TYPE_INT_RGB))

(defn- painter
  "Draws into a picture whose side stands for `extent` units."
  ^Graphics2D [^BufferedImage image extent]
  (let [k (/ (.getWidth image) (double extent))]
    (doto (.createGraphics image)
      (.setRenderingHint RenderingHints/KEY_ANTIALIASING RenderingHints/VALUE_ANTIALIAS_OFF)
      (.setRenderingHint RenderingHints/KEY_STROKE_CONTROL RenderingHints/VALUE_STROKE_PURE)
      (.transform (AffineTransform/getScaleInstance k k))
      (.setStroke (BasicStroke. (float (/ 1.0 k)))))))

(defn- outline ^Path2D [shape]
  (let [p (Path2D$Double. Path2D/WIND_EVEN_ODD)]
    (doseq [[[x y] & more] shape]
      (.moveTo p (double x) (double y))
      (doseq [[x y] more] (.lineTo p (double x) (double y))))
    p))

(defn- fill! [^Graphics2D g number shape]
  (.setColor g (Color. (int number)))
  (.fill g (outline shape)))

(defn- line! [^Graphics2D g number shape]
  (.setColor g (Color. (int number)))
  (.draw g (outline shape)))

(defn- pixels ^ints [^BufferedImage image]
  (let [side (.getWidth image) a (.getRGB image 0 0 side side nil 0 side)]
    (dotimes [i (alength a)] (aset a i (int (bit-and (aget a i) 0xffffff))))
    a))

(defn squares
  "What a vector tile shows on `side` by `side` squares: {:ground :flags} (coach.pathless), row by row. `zones`: the
  rest zones' shapes in the tile's units, for an extent of 4096."
  [tile side zones]
  (let [number  (zipmap pathless/grounds (range))
        found   (fn [layer kind] (filter #(= kind (:type %)) (get-in tile [layer :features])))
        is?     (fn [f v] (or (= v (get (:tags f) "subclass")) (= v (get (:tags f) "class"))))
        under?  #(= "tunnel" (get (:tags %) "brunnel"))
        drawn   (fn [layer draw] ; a picture of its own, as each says something of its own about a square
                  (let [image (picture side) g (painter image (get-in tile [layer :extent] 4096))]
                    (draw g) (.dispose g) (pixels image)))
        land    (drawn "landcover" (fn [g] (doseq [[v ground] cover f (found "landcover" 3) :when (is? f v)]
                                             (fill! g (number ground) (:shape f)))))
        built   (drawn "building" (fn [g] (doseq [f (found "building" 3)] (fill! g 1 (:shape f)))))
        water   (drawn "water" (fn [g] (doseq [f (found "water" 3)
                                               :when (not (or (is? f "swimming_pool") (under? f)))]
                                         (fill! g 1 (:shape f)))))
        rivers  (drawn "waterway" (fn [g] (doseq [[v n] [["stream" 1] ["canal" 2] ["river" 2]] f (found "waterway" 2)
                                                  :when (and (is? f v) (not (under? f)))]
                                            (line! g n (:shape f)))))
        roads   (drawn "transportation"
                       (fn [g] (doseq [[wanted n] [[#{"rail" "motorway"} 2] [ways 4]] f (found "transportation" 2)
                                       :when (and (wanted (get (:tags f) "class")) (not (under? f)))]
                                 (line! g n (:shape f)))))
        ^ints resting (let [image (picture side) g (painter image 4096)]
                        (doseq [z zones] (fill! g 1 z))
                        (.dispose g)
                        (pixels image))
        size    (* side side)
        ground  (byte-array size) flags (byte-array size)]
    (dotimes [i size]
      (let [river (aget ^ints rivers i)]
        (aset ground i (byte (cond (or (pos? (aget ^ints water i)) (= 2 river)) (number :water)
                                   (pos? (aget ^ints built i))                  (number :built)
                                   :else                                        (aget ^ints land i))))
        (aset flags i (byte (+ (if (= 1 river) 1 0) (aget ^ints roads i) (* 8 (aget resting i)))))))
    {:ground ground :flags flags}))

;; ---------------------------------------------------------------------------
;; Heights and steepness

(def ^:private coarse-allowance
  "Where the terrain is known half as finely it looks smoother than it is: so many degrees are added." 3.0)

(defn steepness
  "{:h :steep :real} of `n` by `n` squares from `px` by `px` heights, `m` metres apart, which begin at `x0` `y0` of a
  picture `row` heights wide. The steepness that decides is the median of a square, or 6 degrees less than what four
  fifths of it stay below, if that is more: a small step doesn't close a square, a band of rock does."
  [^floats hs row x0 y0 px m n]
  (let [row (long row) x0 (long x0) y0 (long y0) px (long px) n (long n) m (double m)
        size (* n n) h (float-array size) steep (float-array size) real (float-array size)
        at   (fn ^double [^long x ^long y] (double (aget hs (+ x0 x (* row (+ y0 y))))))
        edge (fn [^long c] (long (Math/ceil (- (/ (* c px) (double n)) 1e-9))))
        buf  (double-array (let [w (+ 2 (quot px n))] (* w w)))
        part-of (fn ^double [^long k ^double q]
                  (let [p (* q (dec k)) i (long p)]
                    (+ (aget buf i) (* (- p i) (- (aget buf (min (dec k) (inc i))) (aget buf i))))))]
    (dotimes [cy n]
      (let [y1 (long (edge cy)) y2 (long (edge (inc cy)))]
        (dotimes [cx n]
          (let [x1 (long (edge cx)) x2 (long (edge (inc cx)))]
            (loop [y y1 x x1 k 0 sum 0.0]
              (cond
                (= y y2) (let [s (+ cx (* n cy))]
                           (Arrays/sort buf 0 (int k))
                           (let [p80 (double (part-of k 0.8))]
                             (aset h s (float (/ sum k)))
                             (aset real s (float p80))
                             (aset steep s (float (Math/max (double (part-of k 0.5)) (- p80 6.0))))))
                (= x x2) (recur (inc y) x1 k sum)
                :else
                (let [l (max 0 (dec x)) r (min (dec px) (inc x)) u (max 0 (dec y)) d (min (dec px) (inc y))
                      gx (/ (- (double (at r y)) (double (at l y))) (* m (- r l)))
                      gy (/ (- (double (at x d)) (double (at x u))) (* m (- d u)))]
                  (aset buf k (Math/toDegrees (Math/atan (Math/sqrt (+ (* gx gx) (* gy gy))))))
                  (recur y (inc x) (inc k) (+ sum (double (at x y)))))))))))
    {:h h :steep steep :real real}))

;; ---------------------------------------------------------------------------
;; The servers

(defonce ^:private http
  (delay (-> (HttpClient/newBuilder) (.connectTimeout (Duration/ofSeconds 10)) (.build))))

(defonce ^:private ^ExecutorService loaders
  (Executors/newCachedThreadPool (reify ThreadFactory
                                   (newThread [_ r] (doto (Thread. r "ground-tiles") (.setDaemon true))))))
(defonce ^:private turns (Semaphore. 6)) ; requests at the same time

(defn- body
  "The bytes at `url`, nil where there is nothing."
  ^bytes [url]
  (.acquire ^Semaphore turns)
  (try
    (let [resp (.send ^HttpClient @http
                      (-> (HttpRequest/newBuilder (URI/create url)) (.timeout (Duration/ofSeconds 20))
                          (.header "User-Agent" "garmin-claude-coach") (.GET) (.build))
                      (HttpResponse$BodyHandlers/ofByteArray))]
      (case (.statusCode resp)
        200       (.body resp)
        (204 404) nil
        (throw (ex-info (str "HTTP " (.statusCode resp) " from " (.getHost (URI/create url))) {}))))
    (finally (.release ^Semaphore turns))))

(defonce ^:private kept (atom {})) ; {key [future last-used]}
(def ^:private most-kept "Mostly blocks of 0.1 MB." 300)

(defn- kept!
  "The future of `(f)`, made in the background, under the key `k`. What failed is tried again the next time."
  ^Future [k f]
  (locking kept
    (let [[^Future old] (@kept k)
          job (if (and old (not (and (.isDone old) (= Future$State/FAILED (.state old)))))
                old
                (.submit loaders ^Callable f))]
      (when (>= (count @kept) most-kept)
        (swap! kept #(into {} (drop (quot most-kept 4) (sort-by (comp second val) %)))))
      (swap! kept assoc k [job (System/nanoTime)])
      job)))

(defn- had [^Future f]
  (try (.get f) (catch ExecutionException e (throw (ex-cause e)))))

(defn- tiles-url []
  (get-in (json/read-str (String. (body map-url) "UTF-8")) ["tiles" 0]))

(defn- map-tile [x y]
  (let [url (had (kept! [:url (quot (System/currentTimeMillis) 86400000)] tiles-url))]
    (if-let [data (body (reduce-kv #(str/replace %1 %2 (str %3)) url {"{z}" map-zoom "{x}" x "{y}" y}))]
      (layers data #{"landcover" "building" "water" "waterway" "transportation"})
      {})))

(defn- zones-at [box] (apply format zones-url box))

(defn- in-switzerland? [[west south east north]] (and (< west 10.5) (> east 5.9) (< south 47.9) (> north 45.8)))

(defn- box
  "[west south east north] of a tile."
  [z x y]
  (let [[north west] (terrain/lat-lon z (* terrain/tile-size x) (* terrain/tile-size y))
        [south east] (terrain/lat-lon z (* terrain/tile-size (inc x)) (* terrain/tile-size (inc y)))]
    [west south east north]))

(defn- zones
  "The rest zones of a square: [{:period :rings}], the days of the year they hold for and rings of [lon lat]; those of
  the winter too, as nobody says when a planned route will be walked."
  [x y]
  (let [b (box zones-zoom x y)]
    (when (in-switzerland? b)
      (for [{:strs [geometry properties]} (get (json/read-str (String. (body (zones-at b)) "UTF-8"))
                                                       "results")
            :let [{:strs [type coordinates]} geometry]
            polygon (case type "Polygon" [coordinates] "MultiPolygon" coordinates nil)]
        {:period (get properties "schutzzeit") :rings polygon}))))

(defn- zones-around [x y] (had (kept! [:zones x y] #(vec (zones x y)))))

(defn rest-periods
  "When the rest zones at a place [lon lat] hold, such as \"01.12. - 20.04.\"."
  [[lon lat]]
  (let [[x y] (terrain/tile-at zones-zoom lat lon)]
    (vec (distinct (for [{:keys [period rings]} (zones-around x y)
                         :when (and period (.contains (outline rings) (double lon) (double lat)))]
                     period)))))

(defn- zones-on
  "The rest zones in the units of a vector tile."
  [x y]
  (let [k (bit-shift-left 1 (- map-zoom zones-zoom))
        at (fn [[lon lat]]
             (let [[px py] (terrain/world-px map-zoom lat lon) u (/ 4096.0 terrain/tile-size)]
               [(* u (- px (* terrain/tile-size x))) (* u (- py (* terrain/tile-size y)))]))]
    (for [{:keys [rings]} (zones-around (quot x k) (quot y k))] (map #(map at %) rings))))

(defn- ground-of
  "The ground of a vector tile as squares, `n` along a quarter."
  [x y n zones?]
  (squares (map-tile x y) (* 2 n) (when zones? (zones-on x y))))

(defn- block-of [x y n zones?]
  (let [tile #(some-> (body (format peaks/terrain-url %1 %2 %3)) peaks/decode-tile)
        half (quot terrain/tile-size 2)
        [_ south _ north] (box pathless/zoom x y)
        m    (terrain/m-per-px pathless/zoom (/ (+ south north) 2))
        mx   (quot x 2) my (quot y 2)
        ground (kept! [:ground mx my n zones?] #(ground-of mx my n zones?))
        heights (if-let [hs (tile pathless/zoom x y)]
                  (steepness hs terrain/tile-size 0 0 terrain/tile-size m n)
                  (when-let [hs (tile (dec pathless/zoom) mx my)]
                    (update (steepness hs terrain/tile-size (* half (mod x 2)) (* half (mod y 2)) half (* 2 m) n) :steep
                            (fn [^floats s]
                              (dotimes [i (alength s)] (aset s i (float (+ coarse-allowance (aget s i)))))
                              s))))]
    (when heights
      (let [{:keys [^bytes ground ^bytes flags]} (had ground)
            quarter (fn [^bytes all]
                      (let [out (byte-array (* n n))]
                        (dotimes [row n]
                          (System/arraycopy all (+ (* n (mod x 2)) (* 2 n (+ row (* n (mod y 2))))) out (* n row) n))
                        out))]
        (assoc heights :ground (quarter ground) :flags (quarter flags))))))

(def ^:private most-blocks "So many blocks one search may load, each a request of some 160 kB." 120)

(defn blocks
  "The function that gives a search (coach.pathless/explore) the blocks with `n` squares along a side, loading the ones
  next to each already. With `zones?` they have the rest zones. After `most-blocks` there are no more, and `full!` is
  told."
  [n zones? full!]
  (let [asked (atom #{})
        get!  (fn [[x y]] (kept! [:block x y n zones?] #(block-of x y n zones?)))]
    (fn [[x y :as at]]
      (if (and (not (@asked at)) (>= (count @asked) most-blocks))
        (do (full!) nil)
        (let [f (get! at)]
          (swap! asked conj at)
          (when-not (.isDone ^Future f)
            (run! get! [[(inc x) y] [(dec x) y] [x (inc y)] [x (dec y)]]))
          (had f))))))
