(ns coach.paths-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.api :as api]
            [coach.context :as context]
            [coach.paths :as paths])
  (:import (java.nio.file Files LinkOption)
           (java.nio.file.attribute FileAttribute PosixFilePermissions)))

(deftest instance-names
  (is (nil? (paths/parse-instance nil)))
  (is (nil? (paths/parse-instance "  ")))
  (is (= "anna" (paths/parse-instance " Anna ")))
  (is (= "team-2" (paths/parse-instance "team-2")))
  (testing "nothing that could leave the folder or break a file name"
    (doseq [bad ["../x" "a b" "-a" "a/b" (apply str (repeat 33 "a"))]]
      (is (thrown? clojure.lang.ExceptionInfo (paths/parse-instance bad)) bad))))

(deftest per-instance-files
  (is (= "config.edn" (paths/per-instance "config.edn" nil)))
  (is (= "config-anna.edn" (paths/per-instance "config.edn" "anna")))
  (is (= "coros-anna.json" (paths/per-instance "coros.json" "anna")))
  (is (= "token-anna" (paths/per-instance "token" "anna"))))

(deftest one-at-a-time-runs-and-releases
  (let [waited (atom 0)
        lock   "sync-test.lock"]
    (try
      (is (= 1 (paths/one-at-a-time lock #(swap! waited inc) (constantly 1))))
      (is (= 2 (paths/one-at-a-time lock #(swap! waited inc) (constantly 2))) "released after the first")
      (is (zero? @waited))
      (finally (.delete (paths/app-file lock))))))

(deftest per-instance-dotfiles
  (is (= ".garminconnect-anna" (paths/per-instance ".garminconnect" "anna")))
  (is (= "dashboard-token-anna" (paths/per-instance "dashboard-token" "anna"))))

(deftest garmin-token-env-pairs-the-export-with-the-folder
  (let [{dir "GARMINTOKENS" b64 "GARMINTOKENS_BASE64"} (paths/garmin-token-env)]
    (is (= dir (paths/garmin-token-dir)))
    (when-not (System/getenv "GARMINTOKENS_BASE64")
      (is (= (str dir "_base64") b64)))))

(deftest display-labels
  (is (= "Anna" (paths/clean-label "Anna\n")))
  (is (= "Anna Muster" (paths/clean-label "  Anna \t Muster ")))
  (is (nil? (paths/clean-label " \n")))
  (is (= 40 (count (paths/clean-label (apply str (repeat 50 "x"))))))
  (is (nil? (paths/instance-label nil)) "the first athlete has no label")
  (is (= "no-such-athlete" (paths/instance-label "no-such-athlete")) "no label file: the name"))

(deftest main-athlete-label
  (let [f (paths/app-file "label")
        had (.isFile f)]
    (when-not had
      (is (nil? (paths/main-label)) "no label file: nil")
      (is (= (paths/main-label) (paths/athlete-label nil)))
      (is (= "the main athlete" (paths/main-name)))
      (try (spit f "Zoë\n")
           (is (= "Zoë" (paths/main-label)))
           (is (= "Zoë" (paths/athlete-label nil)))
           (is (= "Zoë" (paths/main-name)))
           (finally (.delete f))))))

(defn- permissions [f]
  (PosixFilePermissions/toString (Files/getPosixFilePermissions (.toPath (io/file f)) (make-array LinkOption 0))))

(defn- open-to-everyone!
  "Gives `f` the permissions it had before they were the owner's only."
  [f perms]
  (Files/setPosixFilePermissions (.toPath (io/file f)) (PosixFilePermissions/fromString perms)))

(deftest the-data-is-the-owners-only
  (when-not (paths/windows?)
    (let [dir (.toFile (Files/createTempDirectory "coach-perms" (make-array FileAttribute 0)))
          run (fn [f] (context/with-athlete "perms" #(with-redefs [paths/app-dir (constantly dir)] (f))))]
      (testing "config.edn, a new one and one from before; the folder around it stays as it is"
        (open-to-everyone! dir "rwxrwxr-x")
        (run #(paths/write-config! {:tracestrack-key "k1"}))
        (let [f (io/file dir "config-perms.edn")]
          (is (= "rw-------" (permissions f)))
          (open-to-everyone! f "rw-rw-r--")
          (run #(paths/update-config! assoc :tracestrack-key "k2"))
          (is (= "rw-------" (permissions f)))
          (is (= "{:tracestrack-key \"k2\"}" (slurp f))))
        (is (= "rwxrwxr-x" (permissions dir))))
      (testing "the data folder and a config.edn from before, when the app starts"
        (let [data (doto (io/file dir "athletes" "perms" "data") .mkdirs)]
          (open-to-everyone! data "rwxrwxr-x")
          (open-to-everyone! (io/file dir "config-perms.edn") "rw-rw-r--")
          (run #(with-redefs [api/start! (constantly :started)]
                  (try (is (= :started (#'api/start-app! {} false)))
                       (finally (paths/unlock-data-dir!)))))
          (is (= "rwx------" (permissions data)))
          (is (= "rw-------" (permissions (io/file dir "config-perms.edn"))))))
      (testing "a file system that refuses is reported and stops nothing"
        (let [out (with-out-str
                    (run (fn []
                           (with-redefs-fn {#'paths/lock-owner-only!
                                            (fn [& _] (throw (java.nio.file.FileSystemException. "not here")))}
                             #(do (paths/private-at-start!)
                                  (paths/write-config! {:tracestrack-key "k3"}))))))]
          (is (= 3 (count (re-seq #"Other users of this computer may be able to read" out))))
          (is (str/includes? (slurp (io/file dir "config-perms.edn")) "k3"))))
      (testing "Windows keeps what the folder inherits"
        (with-redefs-fn {#'paths/posix-fs?        (constantly false)
                         #'paths/lock-owner-only! (fn [& _] (throw (ex-info "not touched" {})))}
          (fn [] (is (= "" (with-out-str (run #(paths/private-at-start!)))))))))))

(deftest athletes-wherever-their-data-is
  (let [app     (.toFile (Files/createTempDirectory "coach-athletes" (make-array FileAttribute 0)))
        file!   (fn [content & parts] (let [f (apply io/file app parts)] (io/make-parents f) (spit f content)))
        folder! (fn [& parts] (.mkdirs (apply io/file app parts)))
        moved!  (fn [config & parts] (file! (pr-str {:data-dir (str (apply io/file app parts))}) config))
        path    (fn [f] (when f (str (.relativize (.toPath app) (.toPath (io/file f))))))
        found   (fn [] (into {} (map (juxt :name (comp path :data-dir))) (paths/athletes)))]
    (try
      ;; the first athlete's folder is stored once their app runs here; this process serves only current-one
      (with-redefs [paths/app-dir    (constantly app)
                    paths/data-dir*  (context/per-athlete-atom nil)]
        (context/with-athlete "current-one"
          (fn []
            (testing "no athletes folder yet: nothing is unreadable"
              (is (nil? (paths/unreadable-folder))))
            (file! "" "data" "coach.db")
            (file! "" "athletes" "stays-one" "data" "coach.db")
            (file! "" "athletes" "current-one" "data" "coach.db")
            (file! "" "elsewhere" "coach.db")
            (moved! "config-moved-one.edn" "elsewhere")
            (folder! "athletes" "moved-one")
            (folder! "athletes" "new-one")
            (testing "the folder of an athlete's own settings counts; one without a database doesn't"
              (is (= {nil "data" "stays-one" "athletes/stays-one/data" "moved-one" "elsewhere"
                      "current-one" "athletes/current-one/data"}
                     (found)))
              (is (= ["current-one"] (map :name (filter :current (paths/athletes)))))
              (is (nil? (paths/unreadable-folder)) "a new athlete has no data folder yet"))
            (testing "the first athlete moves their data while this process runs"
              (file! "" "moved" "coach.db")
              (moved! "config.edn" "moved")
              (is (= "moved" (get (found) nil))))
            (testing "a folder named in the settings that isn't there"
              (moved! "config-moved-one.edn" "not-mounted")
              (is (= "not-mounted" (path (paths/unreadable-folder))))
              (moved! "config-moved-one.edn" "elsewhere"))
            (testing "a data folder that is there but can't be listed"
              (file! "" "athletes" "new-one" "data")
              (is (= "athletes/new-one/data" (path (paths/unreadable-folder))))
              (.delete (io/file app "athletes" "new-one" "data"))))))
      (testing "the athletes folder itself"
        (let [app (io/file app "second")]
          (io/make-parents (io/file app "x"))
          (spit (io/file app "athletes") "")
          (with-redefs [paths/app-dir   (constantly app)
                        paths/data-dir* (context/per-athlete-atom nil)]
            (is (= (io/file app "athletes") (paths/unreadable-folder))))))
      (finally (run! #(.delete %) (reverse (file-seq app)))))))
