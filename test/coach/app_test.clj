(ns coach.app-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.app :as app]
            [coach.backup :as backup]
            [coach.context :as context]
            [coach.db :as db]
            [coach.paths :as paths])
  (:import (java.nio.file Files LinkOption)
           (java.nio.file.attribute PosixFilePermissions)))

(deftest versions
  (is (= [1 2 3] (app/parse-version "v1.2.3")))
  (is (= [1 10 0] (app/parse-version "1.10.0")))
  (is (nil? (app/parse-version "v1.2.3-4-gabc1234")) "a build between releases")
  (is (nil? (app/parse-version "e3e5420")))
  (is (app/newer? "v1.10.0" "v1.9.2") "numbers, not text")
  (is (not (app/newer? "v1.0.0" "v1.0.0")))
  (is (not (app/newer? "v0.9.0" "v1.0.0")))
  (is (not (app/newer? "v1.1.0" "dev")) "a development build never asks to update")
  (is (not (app/newer? nil "v1.0.0"))))

(defn- temp-dir []
  (doto (.toFile (java.nio.file.Files/createTempDirectory "coach-app"
                                                          (make-array java.nio.file.attribute.FileAttribute 0)))
    .deleteOnExit))

(deftest check-data-dir-test
  (let [current (temp-dir)]
    (spit (io/file current "coach.db") "x")
    (paths/use-data-dir! current)
    (try
      (testing "a new or empty folder"
        (let [to (io/file (temp-dir) "Garmin Coach")]
          (is (= {:ok true :to (str to)} (app/check-data-dir (str to))))))
      (testing "a folder with coach data: use it instead?"
        (let [other (temp-dir)]
          (spit (io/file other "coach.db") "y")
          (is (:existing (app/check-data-dir (str other))))))
      (testing "refused"
        (is (:error (app/check-data-dir "")))
        (is (:error (app/check-data-dir "relative/folder")))
        (is (:error (app/check-data-dir (str current))) "the same folder")
        (is (:error (app/check-data-dir (str (io/file current "inside")))))
        (let [full (temp-dir)]
          (spit (io/file full "holiday.jpg") "")
          (is (:error (app/check-data-dir (str full))) "a folder with other files"))
        (let [f (io/file (temp-dir) "a-file")]
          (spit f "")
          (is (:error (app/check-data-dir (str f))))))
      (finally (paths/use-data-dir! (paths/configured-data-dir))))))

(deftest trim-log-test
  (let [f (io/file (temp-dir) "x.log")]
    (spit f (apply str (for [i (range 1000)] (str "line " i "\n"))))
    (is (not (paths/trim-log! f 100000 1000)) "small enough: untouched")
    (is (paths/trim-log! f 5000 1000))
    (let [lines (str/split-lines (slurp f))]
      (is (re-find #"older lines removed" (first lines)))
      (is (= "line 999" (last lines)) "the newest lines stay")
      (is (every? #(re-matches #"line \d+" %) (rest lines)) "whole lines only")
      (is (< (.length f) 1100)))))

(defn- with-pending
  "Calls (f data) as an athlete of their own with a temporary app folder, whose data folder `data` holds a few files."
  [f]
  (let [dir  (temp-dir)
        data (io/file dir "athletes" "pending" "data")]
    (io/make-parents (io/file data "backups" "x"))
    (spit (io/file data "coach.db") "the database")
    (spit (io/file data "athlete.md") "# Athlete")
    (spit (io/file data "backups" "b.zip") "a backup")
    (context/with-athlete "pending"
      #(with-redefs [paths/app-dir (constantly dir)]
         (paths/use-data-dir! data)
         (reset! app/notice nil)
         (try (binding [*out* (java.io.StringWriter.)] (f data))
              (finally (paths/unlock-data-dir!)))))))

(defn- content
  "{path text} of the files below `dir`, without the lock."
  [dir]
  (into {} (for [f (file-seq (io/file dir)) :when (and (.isFile f) (not= "app.lock" (.getName f)))]
             [(str (.relativize (.toPath (io/file dir)) (.toPath f))) (slurp f)])))

(def all-files {"coach.db" "the database" "athlete.md" "# Athlete" "backups/b.zip" "a backup"})
(defn- no-restore [_] (throw (ex-info "nothing to restore" {})))

(deftest moving-the-data-test
  (testing "everything is in the new folder before the old one goes"
    (with-pending
      (fn [data]
        (let [to   (io/file (temp-dir) "new")
              seen (atom nil)]
          (app/set-pending! {:move-data (str to)})
          (is (paths/lock-data-dir! 0))
          (app/apply-pending! no-restore {:after-switch #(reset! seen [(content data) (content to)])})
          (is (= [all-files all-files] @seen))
          (is (= all-files (content to)))
          (is (not (.exists data)))
          (is (= to (paths/data-dir)))
          (is (= {:data-dir (str to)} (paths/read-config)) "the next start finds it, and has nothing left to do")
          (is (:ok @app/notice))))))
  (testing "a copy that fails half way"
    (with-pending
      (fn [data]
        (let [to (temp-dir)]
          (io/make-parents (io/file to "coach.db" "in the way")) ; a folder can't be replaced by a file
          (spit (io/file to "coach.db" "in the way") "x")
          (when-not (paths/windows?)
            (Files/setPosixFilePermissions (.toPath to) (PosixFilePermissions/fromString "rwxrwxr-x")))
          (app/set-pending! {:move-data (str to)})
          (app/apply-pending! no-restore)
          (when-not (paths/windows?)
            (is (= "rwx------" (PosixFilePermissions/toString
                                (Files/getPosixFilePermissions (.toPath to) (make-array LinkOption 0))))
                "what was copied so far is the owner's only"))
          (is (= all-files (content data)) "the old folder is whole")
          (is (= data (paths/data-dir)) "and still the one in use")
          (is (= {} (paths/read-config)))
          (is (false? (:ok @app/notice)))))))
  (testing "a new folder that another app holds"
    (with-pending
      (fn [data]
        (let [to (io/file (temp-dir) "new")]
          (app/set-pending! {:move-data (str to)})
          (with-redefs [paths/lock-data-dir! (constantly false)]
            (app/apply-pending! no-restore))
          (is (= all-files (content data) (content to)))
          (is (false? (:ok @app/notice))))))))

(deftest a-failed-restore-test
  (with-pending
    (fn [data]
      (.delete (io/file data "coach.db"))
      (let [ds       (doto (db/datasource (str (io/file data "coach.db"))) db/migrate!)
            upload   (io/file data "restore-upload.zip")
            pending! (fn [] (app/set-pending! {:restore (str upload) :delete-after true})
                       (app/apply-pending! #(backup/restore! ds %)))
            whole    (backup/write-zip! ds (io/file (temp-dir) "b.zip"))
            bytes    (java.nio.file.Files/readAllBytes (.toPath whole))]
        (db/set-state! ds :synced_through "2026-10-31")
        (spit (io/file data "athlete.md") "# Newer than the backup")
        (testing "a damaged backup changes nothing, and the file stays"
          (with-open [out (io/output-stream upload)] (.write out bytes 0 (quot (alength bytes) 2)))
          (pending!)
          (is (false? (:ok @app/notice)))
          (is (= "2026-10-31" (db/get-state ds :synced_through)))
          (is (= "# Newer than the backup" (slurp (io/file data "athlete.md"))))
          (is (.exists upload))
          (is (= {} (paths/read-config)) "not tried again at every start"))
        (testing "a whole one is restored, and the uploaded copy goes"
          (io/copy whole upload)
          (pending!)
          (is (:ok @app/notice))
          (is (nil? (db/get-state ds :synced_through)))
          (is (= "# Athlete" (slurp (io/file data "athlete.md"))))
          (is (= 1 (count (backup/backups))) "what was there before is a backup")
          (is (not (.exists upload))))))))
