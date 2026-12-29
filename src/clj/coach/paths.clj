(ns coach.paths
  "Where the app and its data live.

  The app folder is the installed app's folder (the one holding app/ and
  runtime/), found from the jar's own location, so it doesn't matter which
  folder the app was started from (Windows starts login items in System32).
  In development it is the project folder.

  The data folder is, in order: $COACH_DATA_DIR, the folder chosen in
  Settings (config.edn in the app folder), or data/ in the app folder. It
  is fixed while the app runs; changing it restarts the app.

  A lock file in the data folder makes sure only one running app uses it.

  Extra athletes on a server (installer/add-athlete.sh) are more copies of
  the same installed app, each run with $COACH_INSTANCE (its name) and its
  own $COACH_DATA_DIR: config.edn and the Coros login are then per instance,
  the Claude key is shared."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [coach.context :as context]
            [coach.i18n :as i18n])
  (:import (java.io File RandomAccessFile)
           (java.nio.channels FileLock)))

(defn windows? []
  (str/starts-with? (str/lower-case (System/getProperty "os.name")) "windows"))

(defn- jar-app-dir
  "The installed layout: <app folder>/app/garmin-coach.jar."
  []
  (try
    (let [f (some-> (Class/forName "coach.paths__init") .getProtectionDomain .getCodeSource .getLocation .toURI
                    io/file)]
      (when (and f (.isFile f) (= "app" (some-> f .getParentFile .getName)))
        (-> f .getParentFile .getParentFile)))
    (catch Throwable _ nil)))

(def ^:private app-dir* (delay (.getAbsoluteFile ^File (or (jar-app-dir) (io/file (System/getProperty "user.dir"))))))

(defn app-dir ^File [] @app-dir*)

(defn app-file ^File [& parts] (apply io/file (app-dir) parts))

(defn installed?
  "Whether this is the installed app (with its own Java), not a development run."
  []
  (.isDirectory (app-file "runtime" "jre")))

;; ---------------------------------------------------------------------------
;; config.edn: settings that can't live in the database because they say
;; where the database is

(defn parse-instance
  "Pure: an instance name (lower-case letters, digits, dashes) or nil."
  [s]
  (let [s (some-> s str/trim str/lower-case not-empty)]
    (when s
      (if (re-matches #"[a-z0-9][a-z0-9-]{0,31}" s)
        s
        (throw (ex-info (str "COACH_INSTANCE must be letters, digits and dashes, not: " s) {}))))))

(defonce env-instance
  (reset! context/env-athlete (parse-instance (System/getenv "COACH_INSTANCE"))))

(defn instance
  "The current athlete's name on a server with several athletes (this
  process's $COACH_INSTANCE, or the one a request or job runs for, see
  coach.context); nil for the usual single install and the first athlete."
  []
  (context/athlete))

(defn per-instance
  "\"name.ext\" for the usual install, \"name-<instance>.ext\" for an extra athlete."
  ([file-name] (per-instance file-name (instance)))
  ([file-name inst]
   (if-not inst
     file-name
     (let [i (str/last-index-of file-name ".")]
       (if (and i (pos? i))
         (str (subs file-name 0 i) "-" inst (subs file-name i))
         (str file-name "-" inst))))))

(defn config-file ^File [] (app-file (per-instance "config.edn")))

(defn garmin-token-dir
  "Where the Garmin login is kept: $GARMINTOKENS, else ~/.garminconnect, or
  ~/.garminconnect-<instance> for an extra athlete on a server."
  []
  (or (not-empty (System/getenv "GARMINTOKENS"))
      (str (System/getProperty "user.home") "/" (per-instance ".garminconnect"))))

(defn garmin-token-env
  "The token locations for the Garmin connector's processes, so every athlete
  reads and writes only their own login (the base64 copy is an export it
  writes next to it)."
  []
  (let [dir (garmin-token-dir)]
    {"GARMINTOKENS" dir
     "GARMINTOKENS_BASE64" (or (not-empty (System/getenv "GARMINTOKENS_BASE64")) (str dir "_base64"))}))

(defn read-config []
  (let [f (config-file)]
    (or (when (.isFile f) (try (edn/read-string (slurp f)) (catch Exception _ nil))) {})))

;; ---------------------------------------------------------------------------
;; Owner-only files, for the secrets in ~/.config/coach (API key, Coros
;; tokens, the dashboard token). POSIX: 0600 file / 0700 dir. Non-POSIX
;; (Windows): an ACL that allows only the file's owner.

(defn- posix-fs? []
  (contains? (.supportedFileAttributeViews (java.nio.file.FileSystems/getDefault)) "posix"))

(defn- restrict-acl!
  "Replaces `path`'s ACL with a single entry allowing only its owner. A no-op
  on file systems without ACL support (plain POSIX handles those via perms)."
  [^java.nio.file.Path path]
  (when-let [view (java.nio.file.Files/getFileAttributeView
                   path java.nio.file.attribute.AclFileAttributeView
                   (make-array java.nio.file.LinkOption 0))]
    (let [entry (-> (java.nio.file.attribute.AclEntry/newBuilder)
                    (.setType java.nio.file.attribute.AclEntryType/ALLOW)
                    (.setPrincipal (.getOwner view))
                    (.setPermissions (java.util.EnumSet/allOf java.nio.file.attribute.AclEntryPermission))
                    (.build))]
      (.setAcl view (java.util.Collections/singletonList entry)))))

(defn- lock-owner-only! [^java.nio.file.Path path dir?]
  (if (posix-fs?)
    (java.nio.file.Files/setPosixFilePermissions
     path (java.nio.file.attribute.PosixFilePermissions/fromString (if dir? "rwx------" "rw-------")))
    (restrict-acl! path)))

(defn private!
  "Makes `f` readable by its owner only, on POSIX: on Windows a new ACL would drop what the folder inherits. A file
  system that can't (a USB stick) is only reported: the app works there as before."
  [^File f dir?]
  (when (posix-fs?)
    (try (lock-owner-only! (.toPath f) dir?)
         (catch Exception e
           (println "Other users of this computer may be able to read" (str f) "-" (str e))))))

(defn write-config!
  "Writes config.edn, readable by its owner only (it can hold the Tracestrack key)."
  [m]
  (let [f (config-file)]
    (spit f "" :append true) ; it exists before anything is in it, so nobody reads it in between
    (private! f false)
    (spit f (pr-str (into (sorted-map) (remove (comp nil? val) m))))))

(defn update-config! [f & args] (write-config! (apply f (read-config) args)))

(defn secure-spit!
  "Writes `content` to `f`, making both the file and its parent folder
  readable only by this user. Perms are set before the write (so the content
  is never briefly world-readable) and again after. Returns the File."
  [f content]
  (let [f    (io/file f)
        dir  (.getAbsoluteFile (.getParentFile (.getAbsoluteFile f)))
        path (.toPath f)]
    (java.nio.file.Files/createDirectories (.toPath dir) (make-array java.nio.file.attribute.FileAttribute 0))
    (lock-owner-only! (.toPath dir) true)
    (when-not (.exists f)
      (if (posix-fs?)
        (java.nio.file.Files/createFile
         path (into-array [(java.nio.file.attribute.PosixFilePermissions/asFileAttribute
                            (java.nio.file.attribute.PosixFilePermissions/fromString "rw-------"))]))
        (.createNewFile f)))
    (lock-owner-only! path false)
    (spit f content)
    (lock-owner-only! path false)
    f))

(defn read-edn-map
  "The map in the EDN file `f`; {} without the file or, printed as `what`, when it can't be read."
  [^File f what]
  (or (when (.isFile f)
        (try (let [m (edn/read-string (slurp f))] (when (map? m) m))
             (catch Exception e (println "Could not read" (str what ":") (ex-message e)))))
      {}))

(def ^:private replace-lock (Object.))

(defn replace-file!
  "Writes `content` to `f` in one move, so a reader never sees half a file. One at a time, as
  two at once would share the temporary file."
  [^File f content]
  (locking replace-lock
    (let [tmp (io/file (str f ".tmp"))]
      (spit tmp content)
      (java.nio.file.Files/move (.toPath tmp) (.toPath f)
                                (into-array java.nio.file.CopyOption
                                            [java.nio.file.StandardCopyOption/REPLACE_EXISTING
                                             java.nio.file.StandardCopyOption/ATOMIC_MOVE]))
      nil)))

;; ---------------------------------------------------------------------------

(defn default-data-dir ^File [] (app-file "data"))

(defn env-data-dir
  "$COACH_DATA_DIR, for the athlete of this process only (one app serving
  several athletes keeps the others' folders apart)."
  []
  (when (= (context/athlete) @context/env-athlete)
    (not-empty (System/getenv "COACH_DATA_DIR"))))

(defn configured-data-dir
  "The data folder as configured now (before any restart): $COACH_DATA_DIR,
  the folder chosen in Settings, else data/ in the app folder, or
  athletes/<name>/data for an extra athlete."
  ^File []
  (.getAbsoluteFile ^File (io/file (or (env-data-dir)
                                       (:data-dir (read-config))
                                       (when-let [i (instance)] (app-file "athletes" i "data"))
                                       (default-data-dir)))))

(def ^:private data-dir* (context/per-athlete-atom nil))

(defn data-dir
  "The data folder this run uses."
  ^File []
  (or @data-dir* (reset! data-dir* (configured-data-dir))))

(defn use-data-dir! [dir] (reset! data-dir* (.getAbsoluteFile (io/file dir))))

(defn private-at-start!
  "Only the user who runs the app can open the data folder and config.edn, also those from before this was so."
  []
  (private! (data-dir) true)
  (when (.isFile ^File (config-file)) (private! (config-file) false)))

(defn data-file
  "Path (a string) of a file in the data folder."
  [& parts]
  (str (apply io/file (data-dir) parts)))

;; ---------------------------------------------------------------------------
;; Shared by every athlete of this install (data that is the same for all of them)

(def ^:private shared-dir* (atom nil))

(defn shared-dir
  "The folder for what all athletes share (the peaks database, the elevation tile cache):
  $COACH_SHARED_DIR, else shared/ in the app folder, which every copy of the app already shares
  and which updates leave alone."
  ^File []
  (or @shared-dir*
      (.getAbsoluteFile (io/file (or (not-empty (System/getenv "COACH_SHARED_DIR")) (app-file "shared"))))))

(defn use-shared-dir! [dir] (reset! shared-dir* (some-> dir io/file .getAbsoluteFile)))

(defn shared-file
  "Path (a string) of a file in the shared folder."
  [& parts]
  (str (apply io/file (shared-dir) parts)))

(defonce ^:private named-locks (atom {}))

(defn- jvm-lock ^java.util.concurrent.locks.ReentrantLock [lock-name]
  (or (get @named-locks lock-name)
      (get (swap! named-locks (fn [m] (if (contains? m lock-name) m
                                          (assoc m lock-name (java.util.concurrent.locks.ReentrantLock. true)))))
           lock-name)))

(def busy "What `try-lock` returns when somebody else holds the lock." ::busy)

(defn- locked [lock-name wait? f]
  (let [jl (jvm-lock lock-name)]
    (if-not (if wait? (do (.lock jl) true) (.tryLock jl))
      busy
      (try
        (.mkdirs (shared-dir))
        (with-open [raf (RandomAccessFile. (io/file (shared-dir) (str lock-name ".lock")) "rw")]
          (let [ch (.getChannel raf)
                ^FileLock fl (if wait? (.lock ch) (.tryLock ch))]
            (if fl (try (f) (finally (.release fl))) busy)))
        (finally (.unlock jl))))))

(defn with-lock
  "Runs `f` holding the named lock, waiting for whoever has it. The lock is a file in the shared
  folder (held between separate apps) plus one inside this app (a file lock can't be taken twice by one
  process, and one app serves all athletes on a server). Not re-entrant per name."
  [lock-name f]
  (locked lock-name true f))

(defn try-lock
  "Like `with-lock`, but returns `busy` at once when somebody else holds the lock."
  [lock-name f]
  (locked lock-name false f))

(defn clean-label
  "Pure: a display name as written in a label file: one line, spaces
  collapsed, at most 40 characters; nil when empty."
  [s]
  (some-> s str/trim (str/replace #"\s+" " ") not-empty (#(subs % 0 (min 40 (count %))))))

(defn instance-label
  "An extra athlete's display name (\"Anna\"), from
  <app folder>/athletes/<name>/label (add-athlete.sh writes it); else the
  name itself. nil for the first athlete."
  ([] (instance-label (instance)))
  ([inst]
   (when inst
     (or (try (let [f (app-file "athletes" inst "label")]
                (when (.isFile f)
                  (clean-label (slurp f))))
              (catch Exception _ nil))
         inst))))

(defn main-label
  "The first athlete's display name (\"Zoë\"), from <app folder>/label; nil
  when none is set."
  []
  (try (let [f (app-file "label")]
         (when (.isFile f) (clean-label (slurp f))))
       (catch Exception _ nil)))

(defn athlete-label
  "The display name of athlete `inst` (nil = the first athlete); nil for the
  first athlete without a name."
  [inst]
  (if inst (instance-label inst) (main-label)))

(defn main-name
  "How messages refer to the first athlete: their display name, else \"the main athlete\"."
  []
  (or (main-label) (i18n/t "the main athlete")))

(defn- extra-athletes
  "The names of the folders in <app folder>/athletes, sorted."
  []
  (sort (for [^File d (.listFiles (app-file "athletes"))
              :when (and (.isDirectory d) (re-matches #"[a-z0-9][a-z0-9-]{0,31}" (.getName d)))]
          (.getName d))))

(defn- data-dir-of
  "The data folder of the athlete `name` (nil: the first), wherever their own settings put it. Read anew for an
  athlete this process doesn't serve, as their own app may move it meanwhile."
  ^File [name]
  (context/with-athlete name #(or @data-dir* (configured-data-dir))))

(defn athletes
  "Every athlete on this install, for comparing costs: [{:name nil-or-instance
  :data-dir File :current bool}]. Extra ones have a folder in
  <app folder>/athletes. Only those with a database count, and
  this run's own folder always does."
  []
  (vec (for [n (cons nil (extra-athletes))
             :let [dir (data-dir-of n) current (= n (instance))]
             :when (or current (.isFile (io/file dir "coach.db")))]
         {:name n :data-dir dir :current current})))

(defn unreadable-folder
  "A folder of an athlete that is there but can't be listed, or that their settings name and that isn't there (a disk
  not mounted): `athletes` leaves its athlete out. nil without one."
  ^File []
  (let [names (cons nil (extra-athletes))
        named (keep (fn [n] (when (context/with-athlete n #(:data-dir (read-config))) (data-dir-of n))) names)]
    (or (some (fn [^File d] (when-not (.exists d) d)) named)
        (some (fn [^File d] (when (and (.exists d) (nil? (.listFiles d))) d))
              (concat [(app-file "athletes")]
                      (map #(app-file "athletes" %) (extra-athletes))
                      (map data-dir-of names))))))

;; ---------------------------------------------------------------------------
;; One app per data folder

(defonce ^:private lock (context/per-athlete-atom nil))

(defn lock-data-dir!
  "Takes the data folder's lock, waiting up to `wait-ms` for another app (or
  the one restarting) to let go. Returns true when held."
  [wait-ms]
  (let [dir (doto (data-dir) .mkdirs)
        raf (RandomAccessFile. (io/file dir "app.lock") "rw")
        ch  (.getChannel raf)
        deadline (+ (System/currentTimeMillis) wait-ms)]
    (loop []
      (let [^FileLock l (try (.tryLock ch) (catch java.nio.channels.OverlappingFileLockException _ nil))]
        (cond l (do (reset! lock {:lock l :raf raf}) true)
              (< (System/currentTimeMillis) deadline) (do (Thread/sleep 500) (recur))
              :else (do (.close raf) false))))))

(defonce ^:private turn (java.util.concurrent.locks.ReentrantLock. true))

(defn one-at-a-time
  "Runs `f` while holding the lock file `lock-name` in the app folder, which
  every copy of the app shares, and a lock inside this app (a file lock
  can't be taken twice by one process, and one app serves all athletes on a
  server). Another athlete holding either makes this wait: `on-wait` runs
  once first. So on a small server the athletes' syncs take turns instead of
  competing for memory."
  [lock-name on-wait f]
  (let [waited? (volatile! false)
        wait!   #(when-not @waited? (vreset! waited? true) (on-wait))
        file    (app-file lock-name)]
    (when-not (.tryLock turn) (wait!) (.lock turn))
    (try
      (with-open [raf (RandomAccessFile. file "rw")]
        (let [ch (.getChannel raf)
              ^FileLock l (or (.tryLock ch) (do (wait!) (.lock ch)))]
          (try (f) (finally (.release l)))))
      (finally (.unlock turn)))))

(def log-max-bytes "A log is trimmed once it is bigger than this…" (* 1024 1024))
(def log-keep-bytes "…to about its newest this much." (* 256 1024))

(defn trim-log!
  "Keeps only the end of log `f` once it has grown past `max-bytes`: whole
  lines, the newest about `keep-bytes`. Call it while the log isn't open
  (Windows can't replace an open file). Returns true when it trimmed."
  ([f] (trim-log! f log-max-bytes log-keep-bytes))
  ([f max-bytes keep-bytes]
   (let [f (io/file f)]
     (when (and (.isFile f) (> (.length f) max-bytes))
       (let [len   (.length f)
             buf   (byte-array keep-bytes)
             _     (with-open [raf (RandomAccessFile. f "r")]
                     (.seek raf (- len keep-bytes))
                     (.readFully raf buf))
             nl    (loop [i 0] (cond (>= i (alength buf)) -1 (= 10 (aget buf i)) i :else (recur (inc i))))
             tail  (if (neg? nl) buf (java.util.Arrays/copyOfRange buf (inc nl) (alength buf)))
             tmp   (io/file (str f ".trim"))]
         (with-open [out (io/output-stream tmp)]
           (.write out (.getBytes (str "[" (java.time.LocalDateTime/now) ": older lines removed]\n") "UTF-8"))
           (.write out ^bytes tail))
         (java.nio.file.Files/move (.toPath tmp) (.toPath f)
                                   (into-array java.nio.file.CopyOption
                                               [java.nio.file.StandardCopyOption/REPLACE_EXISTING]))
         true)))))

(defn unlock-data-dir! []
  (when-let [{l :lock ^RandomAccessFile raf :raf} @lock]
    (try (.release ^FileLock l) (.close raf) (catch Exception _))
    (reset! lock nil)))

;; ---------------------------------------------------------------------------
;; Running on a server (docs/server.md): systemd keeps the app running and
;; restarts it, and the dashboard is opened through other host names (a
;; Tailscale address) besides 127.0.0.1.

(defonce ^:private server-mode (atom (= "1" (System/getenv "COACH_SERVER"))))

(defn server?
  "Whether this run is the server install (--server or COACH_SERVER=1)."
  []
  @server-mode)

(defn use-server-mode! [on?] (reset! server-mode (boolean on?)))

(defn parse-hosts
  "Pure: lower-case host names from \"a.ts.net, b\" or [\"a.ts.net\" \"b\"]."
  [v]
  (->> (if (string? v) (str/split v #"[,\s]+") v)
       (map (comp str/lower-case str/trim str))
       (remove str/blank?)
       set))

(def ^:private allowed-hosts* (atom {}))

(defn allowed-hosts
  "Host names besides this computer's that may open the dashboard: from
  $COACH_ALLOWED_HOSTS (comma-separated) and :allowed-hosts in the athlete's
  config.edn. Read once per run and athlete."
  []
  (let [k (instance)]
    (or (get @allowed-hosts* k)
        (get (swap! allowed-hosts* assoc k
                    (into (parse-hosts (System/getenv "COACH_ALLOWED_HOSTS"))
                          (parse-hosts (:allowed-hosts (read-config)))))
             k))))

;; ---------------------------------------------------------------------------
;; All athletes of a server in one app (athletes.edn in the app folder)

(defn server-athletes
  "The athletes this app serves, each on its own port, from athletes.edn in
  the app folder: [{:name nil-or-instance :port n}], the first athlete's name
  being nil. nil when there is no such file (one athlete per app)."
  []
  (let [f (app-file "athletes.edn")]
    (when (.isFile f)
      (try (not-empty (mapv (fn [{:keys [name port]}] {:name (parse-instance name) :port (long port)})
                            (:athletes (edn/read-string (slurp f)))))
           (catch Exception e
             (throw (ex-info (str "athletes.edn can't be read: " (ex-message e)) {})))))))
