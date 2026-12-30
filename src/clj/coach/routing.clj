(ns coach.routing
  "The routing engine of the route builder: BRouter (https://github.com/abrensch/brouter, MIT License) in a process
  of its own, which only this machine can reach.

  Its program is downloaded from its GitHub release at the first use and refused unless its checksum is the one
  below. It finds its way by OpenStreetMap's roads, in files for squares of 5° (\"E5_N45\": most of Switzerland, 255 MB)
  that BRouter's author makes anew every week and pays to deliver: a square is downloaded after the athlete agreed to
  it, and again only when asked. Both are the same for every athlete and live in shared/brouter/.

  The engine starts with the first route and stops after `idle-ms` without one. What leaves the machine is which
  square is asked for (its size, before the athlete is asked, then the download); the routes don't. The
  engine would log each one with its coordinates, so what it prints is thrown away."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [coach.i18n :as i18n]
            [coach.paths :as paths]
            [coach.route :as route])
  (:import (java.io File InputStream)
           (java.lang ProcessHandle)
           (java.net InetSocketAddress ServerSocket Socket URI)
           (java.net.http HttpClient HttpClient$Builder HttpClient$Redirect HttpRequest
                          HttpRequest$BodyPublishers HttpResponse HttpResponse$BodyHandlers)
           (java.nio.file CopyOption Files StandardCopyOption)
           (java.security MessageDigest)
           (java.time Duration Instant)
           (java.util.concurrent Executors Semaphore ThreadFactory TimeUnit)
           (java.util.zip ZipInputStream)))

(def version "1.7.10")
(def ^:private program-url
  (str "https://github.com/abrensch/brouter/releases/download/v" version "/brouter-" version ".zip"))
(def program-sha256
  "Of the release's zip. A newer version needs its own, compared with a second download from another network."
  "023fec3ba997758e8cd7ab9e1bae52e962af3f00b57683e3de86b84ffad01532")
(def squares-url "https://brouter.de/brouter/segments4/")

(def memory-mb "What the engine may use for its work; the process takes about 320 MB in all." 128)
(def at-once "Routes worked out at the same time." 2)
(def ^:private longest-search-s 25)
(def idle-ms "The engine stops after this long without a route." (* 10 60 1000))

(defn- problem
  "An error with a sentence for the athlete."
  ([message] (problem message {}))
  ([message data] (ex-info message data)))

;; ---------------------------------------------------------------------------
;; Files

(defn- file ^File [& parts] (io/file (apply paths/shared-file "brouter" parts)))
(defn- program-file ^File [] (file version "brouter.jar"))
(defn- square-file ^File [square] (file "squares" (str square ".rd5")))

(defn- move! [^File from ^File to]
  (Files/move (.toPath from) (.toPath to)
              (into-array CopyOption [StandardCopyOption/REPLACE_EXISTING StandardCopyOption/ATOMIC_MOVE])))

(def ^:private http
  (delay (-> (HttpClient/newBuilder) (.connectTimeout (Duration/ofSeconds 20))
             (.followRedirects HttpClient$Redirect/NORMAL) (.build))))

(defn- request ^HttpRequest [url method]
  (-> (HttpRequest/newBuilder (URI/create url))
      (.timeout (Duration/ofSeconds 60))
      (.header "User-Agent" "garmin-claude-coach")
      (.method method (HttpRequest$BodyPublishers/noBody))
      (.build)))

(defn- content-length [^HttpResponse resp]
  (.orElse (.firstValueAsLong (.headers resp) "Content-Length") -1))

(defn- check-status! [^HttpResponse resp]
  (case (.statusCode resp)
    200 resp
    404 (throw (problem (i18n/t "No roads or paths are available to download for this area.") {:kind :no-road}))
    (throw (problem (i18n/t "The server for roads and paths returned HTTP {0}. Try again later." (.statusCode resp))))))

(defn- offline
  "Runs `f`; no connection becomes a sentence for the athlete."
  [f]
  (try (f)
       (catch java.net.ConnectException _
         (throw (problem (i18n/t "Can't reach the server for roads and paths. Check your internet connection."))))
       (catch java.net.http.HttpTimeoutException _
         (throw (problem (i18n/t "Can't reach the server for roads and paths. Check your internet connection."))))))

(def ^:private spare-bytes "Left free on the disk after a download." (* 200 1024 1024))

(defn- download!
  "Downloads `url` to `target` in one move; `(progress done size)` in bytes on the way. Returns the SHA-256. With
  `check`, `(check sha256)` may throw before the file is in its place."
  [url ^File target progress check]
  (io/make-parents target)
  (let [part   (io/file (str target ".part"))
        digest (MessageDigest/getInstance "SHA-256")
        buf    (byte-array 65536)]
    (try
      (let [resp (offline #(check-status! (.send ^HttpClient @http (request url "GET")
                                                 (HttpResponse$BodyHandlers/ofInputStream))))
            size (content-length resp)]
        (when (< (.getUsableSpace (.getParentFile target)) (+ size spare-bytes))
          (.close ^InputStream (.body ^HttpResponse resp))
          (throw (problem (i18n/t "Not enough disk space. You need {0} MB."
                                  (quot (+ size spare-bytes) 1000000)))))
        (with-open [in ^InputStream (.body ^HttpResponse resp) out (io/output-stream part)]
          (loop [done 0]
            (progress done size)
            (let [n (.read in buf)]
              (when (pos? n)
                (.write out buf 0 n)
                (.update digest buf 0 n)
                (recur (+ done n))))))
        (when (and (pos? size) (not= size (.length part)))
          (throw (problem (i18n/t "The download was interrupted. Try again."))))
        (let [sha (apply str (map #(format "%02x" %) (.digest digest)))]
          (when check (check sha))
          (move! part target)
          sha))
      (catch java.io.IOException e
        (println "Download failed:" url "-" (str e))
        (throw (problem (i18n/t "The download was interrupted. Try again."))))
      (finally (.delete part)))))

(defn- unpack!
  "Takes the program and the list of tags out of the release's zip."
  [^File zip]
  (let [wanted {"-all.jar" (program-file) "/profiles2/lookups.dat" (file version "profiles" "lookups.dat")}]
    (with-open [in (ZipInputStream. (io/input-stream zip))]
      (loop []
        (when-let [entry (.getNextEntry in)]
          (doseq [[end ^File target] wanted :when (str/ends-with? (.getName entry) end)
                  :let [part (io/file (str target ".part"))]]
            (io/make-parents target)
            (io/copy in part)
            (move! part target))
          (recur))))
    (when-not (every? #(.isFile ^File %) (vals wanted))
      (throw (problem "BRouter's release doesn't hold the files the app expects.")))))

(defn- installed? [] (and (.isFile (program-file)) (.isFile (file version "profiles" "lookups.dat"))))

(defn- install!
  "Downloads the program once per install (7 MB)."
  []
  (when-not (installed?)
    (paths/with-lock "brouter"
      (fn []
        (when-not (installed?)
          (let [zip (file "release.zip")]
            (try
              (download! program-url zip (fn [_ _])
                         (fn [sha]
                           (when-not (= sha program-sha256)
                             (println "BRouter's download has the checksum" sha "instead of" program-sha256)
                             (throw (problem (i18n/t "The downloaded program didn't match the expected version of BRouter, so the app didn't use it."))))))
              (unpack! zip)
              (finally (.delete zip)))))))))

;; ---------------------------------------------------------------------------
;; The process

(defonce ^:private engine (atom nil)) ; {:process :port :used-at (ms)}

(defn command
  "How the engine is started on `port`. BRouter also takes profiles by upload and writes them to its fifth
  argument; a folder that doesn't exist turns that off. On Windows `java.exe` would open a console window."
  [port]
  [(str (io/file (System/getProperty "java.home") "bin" (if (paths/windows?) "javaw.exe" "java")))
   (str "-Xmx" memory-mb "M") "-Xms32M" (str "-DmaxRunningTime=" longest-search-s)
   "-cp" (str (program-file)) "btools.server.RouteServer"
   (str (file "squares")) (str (file version "profiles")) (str (file "no-uploads"))
   (str port) (str at-once) "127.0.0.1"])

(defn- write-profiles!
  "Our profiles beside BRouter's list of tags, as this version of the app has them."
  []
  (doseq [n ["bike.brf" "foot.brf"]
          :let [text (slurp (io/resource (str "brouter/" n))) f (file version "profiles" n)]
          :when (not (and (.isFile f) (= text (slurp f))))]
    (paths/replace-file! f text)))

(defn- free-port [] (with-open [s (ServerSocket. 0)] (.getLocalPort s)))

(defn- answers? [port]
  (try (with-open [s (Socket.)]
         (.connect s (InetSocketAddress. "127.0.0.1" (int port)) 500)
         true)
       (catch java.io.IOException _ false)))

(defn- alive? [e] (boolean (some-> ^Process (:process e) .isAlive)))

(defn running? [] (alive? @engine))

(defn- started-at [^ProcessHandle h] (some-> h .info .startInstant (.orElse nil) str))

(defn- note-file ^File [] (file (str "engine-" (.pid (ProcessHandle/current)) ".txt")))

(defn- stop-orphans!
  "Stops engines whose app was killed before it could stop them: each app notes its engine's process number and
  start time, which together name one process."
  []
  (doseq [^File f (.listFiles (file "."))
          :let [app (some->> (.getName f) (re-matches #"engine-(\d+)\.txt") second parse-long)]
          :when (and app (not (.isPresent (ProcessHandle/of app))))]
    (let [[pid start] (str/split (slurp f) #" " 2)
          h (some-> (parse-long pid) ProcessHandle/of (.orElse nil))]
      (when (and h start (= start (started-at h))) (.destroy ^ProcessHandle h))
      (.delete f))))

(defn stop! []
  (locking engine
    (when-let [{:keys [^Process process]} @engine]
      (.destroy process)
      (when-not (.waitFor process 5 TimeUnit/SECONDS) (.destroyForcibly process))
      (.delete (note-file))
      (reset! engine nil))))

(defonce ^:private stop-with-app
  (delay (.addShutdownHook (Runtime/getRuntime) (Thread. ^Runnable stop!))))

(defn stop-when-idle! []
  (locking engine
    (when-let [{:keys [used-at]} @engine]
      (when (> (- (System/currentTimeMillis) used-at) idle-ms) (stop!)))))

(defonce ^:private idle-watch
  (delay (.scheduleWithFixedDelay
          (Executors/newSingleThreadScheduledExecutor
           (reify ThreadFactory (newThread [_ r] (doto (Thread. r "brouter-idle") (.setDaemon true)))))
          ^Runnable #(try (stop-when-idle!) (catch Throwable e (println "Routing engine:" (str e))))
          1 1 TimeUnit/MINUTES)))

(defn- start! []
  (install!)
  (write-profiles!)
  (.mkdirs (file "squares"))
  (stop-orphans!)
  (let [port    (free-port)
        process (.start (doto (ProcessBuilder. ^java.util.List (command port))
                          (.redirectErrorStream true)
                          (.redirectOutput java.lang.ProcessBuilder$Redirect/DISCARD)))
        e       {:process process :port port :used-at (System/currentTimeMillis)}]
    (reset! engine e)
    ;; a full disk costs only the clean-up after an app that was killed
    (try (spit (note-file) (str (.pid process) " " (started-at (.toHandle process))))
         (catch java.io.IOException e (println "Routing engine not noted:" (str e))))
    @stop-with-app
    @idle-watch
    (loop [n 0]
      (cond (answers? port)                       e
            (and (alive? e) (< n 150))            (do (Thread/sleep 100) (recur (inc n)))
            :else (do (stop!)
                      (throw (problem (i18n/t "BRouter didn't start. Try again or restart the app."))))))))

(defn- used!
  "The running engine, started when it isn't, and noted as just used."
  []
  (locking engine
    (let [e (if (running?) @engine (start!))]
      (:port (swap! engine assoc :process (:process e) :port (:port e) :used-at (System/currentTimeMillis))))))

;; ---------------------------------------------------------------------------
;; Asking it

(defonce ^:private turns (Semaphore. at-once true))

(def ^:private local-http
  (delay (-> (HttpClient/newBuilder) (.proxy HttpClient$Builder/NO_PROXY) (.connectTimeout (Duration/ofSeconds 5))
             (.build))))

(defn- ask-once
  "[status text] of the answer of the engine on `port`."
  [port profile setting points avoid]
  (let [url  (str "http://127.0.0.1:" port "/brouter?profile=" profile "&alternativeidx=0&format=geojson"
                  "&profile:setting=" setting
                  "&lonlats=" (str/join "%7C" (for [[lon lat] points]
                                             (str (route/fixed lon 6) "," (route/fixed lat 6))))
                  (when-let [{:keys [lines cost]} avoid]
                    (str "&polylines="
                         (str/join "%7C" (for [line lines]
                                           (str (str/join "," (for [p line x p] (route/fixed x 5))) "," cost))))))
        resp (.send ^HttpClient @local-http
                    (-> (HttpRequest/newBuilder (URI/create url)) (.timeout (Duration/ofSeconds (+ 5 longest-search-s)))
                        (.GET) (.build))
                    (HttpResponse$BodyHandlers/ofString))]
    [(.statusCode resp) (.body resp)]))

(defn- ask
  "ask-once, and once more with a new engine when the running one was gone (killed, out of memory)."
  [profile setting points avoid]
  (.acquire turns)
  (try
    (let [port (used!)]
      (try (ask-once port profile setting points avoid)
           (catch java.net.http.HttpTimeoutException _ [500 "timeout"])
           (catch java.io.IOException _
             ;; another route may have started a new one already
             (locking engine (when (= port (:port @engine)) (stop!)))
             (try (ask-once (used!) profile setting points avoid)
                  (catch java.io.IOException e
                    (println "Routing engine:" (str e))
                    (throw (problem (i18n/t "BRouter stopped. Try again or restart the app."))))))))
    (finally (.release turns))))

(defn- nudged
  "The points, 20 to 40 m further north. Now and then BRouter finds no way between two particular places, where it does
  find one from just beside them. A round trip still ends where it starts."
  [points]
  [points
   (let [end (peek (vec points)) beside (fn [[x y :as p]] (if (= p end) [x (+ y 0.0002)] p))]
     (if (= end (first points))
       (mapv beside points)
       (conj (pop (vec points)) (beside end))))
   (mapv (fn [[x y]] [x (+ y 0.0004)]) points)])

(defn- refusal
  "BRouter's own words for what went wrong as a sentence for the athlete, with :kind."
  [text]
  (condp re-find text
    #"not mapped"
    (problem (i18n/t "There is no road or path for this sport near there.") {:kind :no-road})
    #"(?i)timeout|killed|watchdog"
    (problem (i18n/t "Calculating the route took too long. Place the points closer together.") {:kind :too-long})
    #"island|no track found"
    (problem (i18n/t "No route through here for your sport. Move the point or undo the last change.") {:kind :no-way})
    (do (println "Routing engine:" (str/trim (subs text 0 (min 200 (count text)))))
        (problem (i18n/t "BRouter couldn't calculate the route. Move the point or undo the last change.") {:kind :other}))))

(defn answer
  "BRouter's answer (GeoJSON, keys as strings) for a way through `points` ([lon lat]) with a profile and its setting
  (coach.route/setting). `avoid`, if any: {:lines :cost}, lines of [lon lat], and how many metres of ordinary
  way it costs to cross one. Throws a sentence for the athlete, with :kind, when there
  is no way."
  [profile setting points & [avoid]]
  (loop [[ps & more] (nudged points)]
    (let [[status ^String text] (ask profile setting ps avoid)]
      (if (and (= 200 status) (str/starts-with? text "{"))
        (json/read-str text)
        (let [e (refusal text)]
          (if (and more (= :no-way (:kind (ex-data e)))) (recur more) (throw e)))))))

;; ---------------------------------------------------------------------------
;; Squares

(defonce ^:private loading (atom {})) ; {square {:done bytes :size bytes} or {:error sentence}}
(defonce ^:private sizes (atom {}))
(defonce ^:private loader
  (delay (Executors/newSingleThreadExecutor
          (reify ThreadFactory (newThread [_ r] (doto (Thread. r "brouter-squares") (.setDaemon true)))))))

(defn check-square!
  "`square` when it is the name of one, else an error."
  [square]
  (let [[_ ew x ns y] (when (string? square) (re-matches #"([EW])(\d{1,3})_([NS])(\d{1,2})" square))
        x (some-> x parse-long) y (some-> y parse-long)]
    (if (and x y (zero? (mod x 5)) (zero? (mod y 5)) (<= x (if (= "E" ew) 175 180)) (<= y (if (= "N" ns) 85 90)))
      square
      (throw (problem (str "Not a square: " square))))))

(defn- megabytes [bytes] (when (and bytes (pos? bytes)) (Math/round (/ bytes 1e6))))

(defn- square-size
  "The bytes of a square not downloaded yet, asked for once per run of the app; nil when nobody knows."
  [square]
  (or (@sizes square)
      (let [n (try (content-length (check-status! (.send ^HttpClient @http
                                                         (request (str squares-url square ".rd5") "HEAD")
                                                         (HttpResponse$BodyHandlers/discarding))))
                   (catch java.io.IOException _ nil))]
        (when n (swap! sizes assoc square n))
        n)))

(defn missing
  "The squares a way through `points` needs and that aren't here yet."
  [points]
  (into [] (remove #(.isFile (square-file %))) (route/squares points)))

(defn roads
  "Which roads are here, as a value that is another one after a download."
  []
  (into {} (map (fn [^File f] [(.getName f) (.lastModified f)])) (.listFiles (file "squares"))))

(defn squares
  "The squares downloaded and on their way: [{:square :mb :from (date) :percent :error}]."
  []
  (let [here (into {} (keep (fn [^File f]
                              (when-let [[_ s] (re-matches #"([EW]\d+_[NS]\d+)\.rd5" (.getName f))]
                                [s {:mb   (megabytes (.length f))
                                    :from (subs (str (Instant/ofEpochMilli (.lastModified f))) 0 10)}])))
                   (.listFiles (file "squares")))]
    (vec (for [s (sort (distinct (concat (keys here) (keys @loading))))
               :let [{:keys [done size error] :as l} (@loading s)]]
           (cond-> (assoc (here s) :square s)
             error            (assoc :error error)
             (and l (not error)) (assoc :percent (if (and size (pos? size)) (quot (* 100 done) size) 0)
                                        :mb (megabytes size)))))))

(defn offer
  "What the athlete is asked before a download: [{:square :mb}] for the squares."
  [squares]
  (mapv (fn [s] {:square s :mb (megabytes (square-size s))}) squares))

(defn- load-square! [square]
  (try
    (paths/with-lock "brouter-squares"
      (fn []
        (let [here (square-file square)
              old? (.isFile here)
              next (io/file (str here ".new"))]
          (download! (str squares-url square ".rd5") next
                     (fn [done size] (swap! loading assoc square {:done done :size size})) nil)
          (locking engine
            (when old? (stop!)) ; it may have the old one open, which Windows wouldn't let go of
            (move! next here)))))
    (swap! loading dissoc square)
    (catch Throwable e
      (println "Roads of" square "not downloaded:" (ex-message e))
      (swap! loading assoc square {:error (if (instance? clojure.lang.ExceptionInfo e)
                                            (ex-message e)
                                            (i18n/t "The download was interrupted. Try again."))}))))

(defn load-squares!
  "Downloads these squares in the background, one after the other, also those already here. Returns at once."
  [squares]
  (run! check-square! squares)
  (doseq [s squares]
    (let [[old _] (swap-vals! loading update s #(if (and % (not (:error %))) % {:done 0 :size nil}))]
      (when (or (nil? (old s)) (:error (old s)))
        ;; bound-fn: messages in the language of the athlete who asked
        (.execute ^java.util.concurrent.Executor @loader (bound-fn* #(load-square! s)))))))
