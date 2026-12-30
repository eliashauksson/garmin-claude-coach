(ns coach.routing-test
  "Starting, asking and stopping the routing engine, with a small process standing in for it (stand_in/BRouter.java),
  and its downloads, from a server of this test. Nothing leaves the machine."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [coach.paths :as paths]
            [coach.routing :as routing])
  (:import (com.sun.net.httpserver HttpHandler HttpServer)
           (java.io ByteArrayOutputStream File)
           (java.net InetSocketAddress)
           (java.security MessageDigest)
           (java.util.zip ZipEntry ZipOutputStream)))

(def ^:private ^:dynamic *dir* nil)

(defn- in-dir ^File [& parts] (apply io/file *dir* parts))

(defn- reset-engine! []
  (routing/stop!)
  (reset! @#'routing/loading {})
  (reset! @#'routing/sizes {}))

(use-fixtures :each
  (fn [f]
    (let [dir (.toFile (java.nio.file.Files/createTempDirectory
                        "coach-routing" (make-array java.nio.file.attribute.FileAttribute 0)))
          was @@#'paths/shared-dir*]
      (paths/use-shared-dir! dir)
      (binding [*dir* dir]
        (try (reset-engine!) (f)
             (finally (reset-engine!) (reset! @#'paths/shared-dir* was)))))))

(defn- release-zip
  "A zip with the files the engine needs, laid out as in BRouter's release."
  ^bytes []
  (let [out (ByteArrayOutputStream.)]
    (with-open [z (ZipOutputStream. out)]
      (doseq [[n text] {"brouter-9/lib/other.jar" "x" "brouter-9/brouter-9-all.jar" "the program"
                        "brouter-9/profiles2/lookups.dat" "the tags" "brouter-9/profiles2/gravel.brf" "x"}]
        (.putNextEntry z (ZipEntry. ^String n))
        (.write z (.getBytes ^String text))))
    (.toByteArray out)))

(defn- sha256 [^bytes b] (apply str (map #(format "%02x" %) (.digest (MessageDigest/getInstance "SHA-256") b))))

(defn- with-server
  "Calls `f` with the address of a server that has `files` ({path bytes}) and the requests it gets in `seen`."
  [files seen f]
  (let [server (HttpServer/create (InetSocketAddress. "127.0.0.1" 0) 0)]
    (.createContext server "/" (reify HttpHandler
                                 (handle [_ x]
                                   (let [path (str (.getRequestURI x)) ^bytes b (files path)]
                                     (swap! seen conj [(.getRequestMethod x) path])
                                     (when (and b (= "HEAD" (.getRequestMethod x)))
                                       (.set (.getResponseHeaders x) "Content-Length" (str (alength b))))
                                     (.sendResponseHeaders x (if b 200 404)
                                                           (if (and b (= "GET" (.getRequestMethod x))) (alength b) -1))
                                     (when (and b (= "GET" (.getRequestMethod x)))
                                       (.write (.getResponseBody x) b))
                                     (.close x)))))
    (.start server)
    (try (f (str "http://127.0.0.1:" (.getPort (.getAddress server)) "/"))
         (finally (.stop server 0)))))

(defn- wait-for [f]
  (loop [n 0] (cond (f) true (< n 200) (do (Thread/sleep 25) (recur (inc n))) :else false)))

(defn- error-of [f] (try (f) nil (catch clojure.lang.ExceptionInfo e e)))

(defn- with-stand-in
  "Calls `f` with the log's lines as a function, the engine being the stand-in and already installed."
  [f]
  (let [log (in-dir "log.txt")]
    (doseq [p [["brouter.jar"] ["profiles" "lookups.dat"]] :let [t (apply in-dir "brouter" routing/version p)]]
      (io/make-parents t)
      (spit t "x"))
    (with-redefs [routing/command (fn [port] ["java" "test/coach/stand_in/BRouter.java" (str log) (str port)])]
      (f #(if (.isFile log) (str/split-lines (slurp log)) [])))))

(deftest one-engine-for-all-routes
  (with-stand-in
    (fn [log]
      (is (not (routing/running?)) "nothing runs before the first route")
      (is (= {"features" []} (routing/answer "bike" 110 [[7.4 46.9] [7.5 46.95]])))
      (routing/answer "foot" 10 [[7.4 46.9] [7.5 46.95]])
      (is (= ["start"
              (str "profile=bike&alternativeidx=0&format=geojson&profile:setting=110"
                   "&lonlats=7.400000,46.900000%7C7.500000,46.950000")]
             (take 2 (log))))
      (is (= 1 (count (filter #{"start"} (log)))) "started once for two routes")
      (is (= (slurp (io/resource "brouter/bike.brf"))
             (slurp (in-dir "brouter" routing/version "profiles" "bike.brf"))) "with our profiles")
      (testing "it stops once nobody asked for a while"
        (routing/stop-when-idle!)
        (is (routing/running?) "not yet")
        (with-redefs [routing/idle-ms 0]
          (Thread/sleep 5)
          (routing/stop-when-idle!))
        (is (not (routing/running?)))
        (is (empty? (filter #(str/starts-with? (.getName ^File %) "engine-") (.listFiles (in-dir "brouter"))))))
      (testing "and starts again"
        (routing/answer "bike" 110 [[7.4 46.9] [7.5 46.95]])
        (is (= 2 (count (filter #{"start"} (log)))))))))

(deftest an-engine-that-died
  (with-stand-in
    (fn [log]
      (routing/answer "bike" 0 [[7.4 46.9] [7.5 46.95]])
      (.waitFor (.destroyForcibly ^Process (:process @@#'routing/engine)))
      (is (= {"features" []} (routing/answer "bike" 0 [[7.4 46.9] [7.5 46.95]])) "the next route starts a new one")
      (is (= 2 (count (filter #{"start"} (log)))))
      (testing "a route that learns of it late leaves alone the new one that another has started"
        (let [ask-once @#'routing/ask-once late (atom true)]
          (with-redefs-fn {#'routing/ask-once
                           (fn [port & args]
                             (if @late
                               (do (reset! late false) ; meanwhile: the engine dies and the other route starts one
                                   (routing/stop!)
                                   (#'routing/used!)
                                   (throw (java.io.IOException. "gone")))
                               (apply ask-once port args)))}
            #(is (= {"features" []} (routing/answer "bike" 0 [[7.4 46.9] [7.5 46.95]]))))
          (is (= 3 (count (filter #{"start"} (log)))) "one more start, not two")))
      (testing "one that dies of the route itself is started again once, then it is said"
        (is (re-find #"stopped" (ex-message (error-of #(routing/answer "bike" 0 [[8.9 46.9] [7.5 46.95]])))))
        (is (= 4 (count (filter #{"start"} (log)))))))))

(deftest an-engine-that-cannot-be-noted
  (with-stand-in
    (fn [log]
      ;; a folder in the note's place: writing it fails, as on a full disk
      (with-redefs-fn {#'routing/note-file (fn [] (in-dir "brouter"))}
        #(is (= {"features" []} (routing/answer "bike" 0 [[7.4 46.9] [7.5 46.95]]))))
      (is (routing/running?) "it is still known, so it can be stopped")
      (is (= 1 (count (filter #{"start"} (log))))))))

(deftest lines-to-avoid
  (with-stand-in
    (fn [log]
      (routing/answer "bike" 0 [[7.4 46.9] [7.5 46.95]]
                      {:lines [[[7.41 46.9] [7.42 46.91]] [[7 46] [8 47]]] :cost 2000})
      (is (str/ends-with? (last (log)) (str "&polylines=7.41000,46.90000,7.42000,46.91000,2000"
                                            "%7C7.00000,46.00000,8.00000,47.00000,2000"))
          "BRouter's own format: lon,lat,lon,lat,…,weight and | between two"))))

(deftest what-went-wrong-in-words
  (with-stand-in
    (fn [log]
      (let [kind (fn [x] (:kind (ex-data (error-of #(routing/answer "bike" 0 [[x 46.9] [7.5 46.95]])))))]
        (is (= [:no-road :too-long :no-way] (map kind [8.1 8.2 8.3])))
        (testing "no way between two places: also tried from just beside them"
          (is (= ["7.500000,46.950000" "7.500000,46.950200" "7.500000,46.950400"]
                 (map #(second (str/split % #"%7C")) (take-last 3 (log)))))
          (is (= {"features" []} (routing/answer "bike" 0 [[9.0 46.9] [7.5 46.1]])) "which can help"))
        (testing "a round trip still ends where it starts"
          (error-of #(routing/answer "bike" 0 [[8.3 46.9] [7.5 46.95] [8.3 46.9]]))
          (let [tried (map #(str/split (second (re-find #"lonlats=(.*)" %)) #"%7C") (take-last 3 (log)))]
            (is (= 3 (count (distinct tried))))
            (is (every? #(= (first %) (last %)) tried))))))))

(deftest the-program-is-checked
  (let [zip (release-zip) seen (atom [])]
    (with-server {"/b.zip" zip} seen
      (fn [url]
        (with-redefs-fn {#'routing/program-url (str url "b.zip")}
          (fn []
            (testing "another checksum: refused, nothing is kept"
              (is (re-find #"didn't match the expected version" (ex-message (error-of #(#'routing/install!)))))
              (is (empty? (filter #(.isFile ^File %) (remove #(str/ends-with? (str %) ".lock") (file-seq (in-dir)))))))
            (with-redefs [routing/program-sha256 (sha256 zip)]
              (#'routing/install!)
              (is (= "the program" (slurp (in-dir "brouter" routing/version "brouter.jar"))))
              (is (= "the tags" (slurp (in-dir "brouter" routing/version "profiles" "lookups.dat"))))
              (#'routing/install!)
              (is (= 2 (count @seen)) "downloaded once"))))))))

(deftest squares-are-asked-for
  (let [seen (atom []) points [[9.9 46.0] [10.1 46.0]]]
    (with-server {"/E5_N45.rd5" (byte-array 3000000 (byte 1)) "/E10_N45.rd5" (byte-array 1000000 (byte 2))} seen
      (fn [url]
        (with-redefs [routing/squares-url url]
          (is (= ["E5_N45" "E10_N45"] (routing/missing points)))
          (is (= [{:square "E5_N45" :mb 3} {:square "E10_N45" :mb 1}] (routing/offer (routing/missing points))))
          (is (= #{"HEAD"} (set (map first @seen))) "nothing is downloaded before the athlete agrees")
          (routing/load-squares! ["E5_N45"])
          (is (wait-for #(= ["E10_N45"] (routing/missing points))))
          (is (wait-for #(= [["E5_N45" 3 nil]] (map (juxt :square :mb :percent) (routing/squares)))))
          (testing "again only when asked: then the new file takes the old one's place"
            (let [before (count (filter #{["GET" "/E5_N45.rd5"]} @seen))]
              (routing/offer (routing/missing points))
              (is (= 1 before (count (filter #{["GET" "/E5_N45.rd5"]} @seen))))
              (let [roads (routing/roads)]
                (.setLastModified (in-dir "brouter" "squares" "E5_N45.rd5") 1000)
                (is (not= roads (routing/roads))))
              (routing/load-squares! ["E5_N45"])
              (is (wait-for #(= 2 (count (filter #{["GET" "/E5_N45.rd5"]} @seen)))))
              (is (wait-for #(nil? (:percent (first (routing/squares))))))
              (is (= 3000000 (.length (in-dir "brouter" "squares" "E5_N45.rd5"))))))
          (testing "one that doesn't exist (the open sea) says so and can be tried again"
            (let [e (error-of #(routing/offer ["W30_N10"]))]
              (is (re-find #"No roads or paths are available" (ex-message e)))
              (is (= :no-road (:kind (ex-data e))) "so the page offers a straight line"))
            (routing/load-squares! ["W30_N10"])
            (is (wait-for #(:error (last (routing/squares)))))
            (is (= ["E5_N45" "W30_N10"] (map :square (routing/squares)))))
          (testing "too little space: said, and nothing half done stays"
            (with-redefs-fn {#'routing/spare-bytes (quot Long/MAX_VALUE 2)}
              (fn []
                (routing/load-squares! ["E10_N45"])
                (is (wait-for (fn [] (some #(and (= "E10_N45" (:square %))
                                                 (re-find #"enough disk space" (str (:error %))))
                                           (routing/squares)))))))
            (is (= ["E5_N45.rd5"] (map #(.getName ^File %) (.listFiles (in-dir "brouter" "squares")))))))))))

(deftest only-squares-are-loaded
  (doseq [bad ["../../x" "E5_N45/../y" "E7_N45" "E5_N46" "E200_N45" "W30_N95" "" nil 5]]
    (is (error-of #(routing/load-squares! [bad])) (str bad)))
  (is (empty? (routing/squares)))
  (is (= "W180_S90" (routing/check-square! "W180_S90"))))
