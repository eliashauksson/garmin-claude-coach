(ns coach.push-route-test
  "Sending a planned route. Nothing here reaches Garmin or COROS: the script and the connector are stood in for, and
  one test runs the real script with a stand-in for Garmin's library."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.java.shell :as shell]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.api.jobs :as jobs]
            [coach.auth :as auth]
            [coach.coros-auth :as coros-auth]
            [coach.coros-mcp :as coros]
            [coach.db :as db]
            [coach.garmin-courses :as courses]
            [coach.garmin-mcp :as garmin]
            [coach.paths :as paths]
            [coach.push :as push]
            [coach.routes :as routes]))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-push-route" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- add! [ds]
  (db/save-route! ds {:name "Hill" :sport "gravel" :pref 1 :climbs 0 :closed false :points [[7.5 46.9] [7.5 46.91]]
                      :line [[7.5 46.9 500 0] [7.5 46.91 520 0]]
                      :figures {:up 20 :down 0 :distance 1112 :seconds 200}}))

(defn- route [ds id] (first (db/routes ds id)))

(defn- garmin!
  ([ds id] (garmin! ds id nil))
  ([ds id device] (push/garmin-route! ds (route ds id) device)))
(defn- coros! [ds id] (push/coros-route! ds (route ds id)))

(def ^:private watch {:id 11 :name "Watch" :courses true})
(def ^:private bike {:id 22 :name "Bike computer" :courses true})
(def ^:private scale {:id 33 :name "Scale" :courses false})

(defn- with-garmin
  "Runs `f` with a stand-in for the script, `answers` by command (a function of the arguments), and returns the calls."
  [devices answers f]
  (let [calls (atom []) ids (atom 100)]
    (with-redefs [auth/connected? (constantly true)
                  courses/start!  (constantly :client)
                  courses/stop!   (fn [_] (swap! calls conj [:stop]))
                  courses/call!   (fn [_ command args]
                                    (swap! calls conj [command (dissoc args :course)])
                                    (if-let [answer (answers command)]
                                      (answer args)
                                      (case command
                                        "devices" {:devices devices}
                                        "create"  {:course_id (swap! ids inc)}
                                        "queue"   {:queued true}
                                        "delete"  {:deleted true})))]
      (f)
      @calls)))

(defn- fails [kind] (fn [_] (throw (ex-info "no" {:kind kind}))))

(deftest garmin-route-test
  (let [ds (temp-ds) id (add! ds)]
    (testing "the only device that takes courses gets it"
      (let [sent  (atom nil)
            calls (with-garmin [scale watch] {} #(reset! sent (garmin! ds id)))]
        (is (= [["devices" {}] ["create" {}] ["queue" {:course_id 101 :device_id 11 :name "Hill"}] [:stop]] calls))
        (is (= {:device {:id 11 :name "Watch" :others false} :queued true :old_left false} @sent))
        (is (= 101 (:garmin_course_id (route ds id))))
        (is (some? (:garmin_sent_at (route ds id))))
        (is (false? (:running @jobs/sync-state)))))
    (testing "what is changed while it is sent isn't sent"
      (let [during (atom nil)]
        (with-garmin [watch] {"create" (fn [_]
                                         (reset! during (str (java.time.Instant/now)))
                                         (Thread/sleep 5)
                                         {:course_id 102})}
          #(garmin! ds id))
        (is (neg? (compare (:garmin_sent_at (route ds id)) @during)))))
    (testing "sent again: the new one first, then the old one is deleted"
      (is (= ["devices" "create" "queue" "delete" :stop] (map first (with-garmin [watch] {} #(garmin! ds id))))))
    (testing "Garmin refuses the new one: the old one stays and is still the one we know"
      (db/mark-route-sent! ds id {:garmin_course_id 7})
      (let [calls (with-garmin [watch] {"create" (fails :garmin)}
                    #(is (thrown? clojure.lang.ExceptionInfo (garmin! ds id))))]
        (is (not-any? #{"delete"} (map first calls)))
        (is (= 7 (:garmin_course_id (route ds id))))
        (is (false? (:running @jobs/sync-state)))))
    (testing "queued it isn't, but it is there and known, so the next one replaces it"
      (with-garmin [watch] {"queue" (fails :garmin) "delete" (fails :garmin)}
        #(is (= {:queued false :old_left true} (select-keys (garmin! ds id) [:queued :old_left]))))
      (is (= 101 (:garmin_course_id (route ds id)))))
    (testing "the connection breaks while it is made: Garmin may have it, and the athlete is told"
      (with-garmin [watch] {"create" (fails :lost)}
        #(is (thrown-with-msg? clojure.lang.ExceptionInfo #"may already be in Garmin Connect" (garmin! ds id)))))
    (testing "so for any error but a clear no"
      (doseq [[message sure?] [["API Error 502 - Bad Gateway" false] ["API Error 400 - Bad course" true]
                               ["('Connection aborted.', RemoteDisconnected('Remote end closed connection'))" false]]]
        (with-garmin [watch] {"create" (fn [_] (throw (ex-info message {:kind :other})))}
          #(is (thrown-with-msg? clojure.lang.ExceptionInfo (if sure? #"Bad course" #"may already be in Garmin Connect")
                                 (garmin! ds id))
               message))))))

(deftest choice-of-device-test
  (let [ds (temp-ds) id (add! ds)]
    (testing "two devices: nothing is made before the athlete has picked one"
      (is (= ["devices" :stop]
             (map first (with-garmin [watch bike] {}
                          #(is (= {:choose [{:id 11 :name "Watch"} {:id 22 :name "Bike computer"}]}
                                  (garmin! ds id))))))))
    (testing "the choice is remembered"
      (doseq [device [22 nil]]
        (is (some #{["queue" {:course_id 101 :device_id 22 :name "Hill"}]}
                  (with-garmin [watch bike] {} #(garmin! ds id device)))))
      (is (= {:id 22 :name "Bike computer" :others true} (:device (:garmin (push/route-services ds))))))
    (testing "0 asks for the list again"
      (with-garmin [watch bike] {} #(is (:choose (garmin! ds id 0)))))
    (testing "asked for the list, or for a device that is gone: nothing is sent to the one that is left"
      (doseq [device [0 22]]
        (with-garmin [watch] {} #(is (= {:choose [{:id 11 :name "Watch"}]} (garmin! ds id device))))))
    (testing "asked for one, and none is left: nothing is sent, and the page no longer shows the old one"
      (is (= ["devices" :stop] (map first (with-garmin [scale] {} #(is (= {:choose []} (garmin! ds id 22)))))))
      (is (nil? (:device (:garmin (push/route-services ds))))))
    (testing "no device that takes courses: it goes to Garmin Connect only"
      (is (= ["devices" "create" "delete" :stop]
             (map first (with-garmin [scale] {} #(is (false? (:queued (garmin! ds id)))))))))))

(deftest refused-test
  (let [ds (temp-ds) id (add! ds)]
    (with-redefs [courses/start! (fn [] (throw (ex-info "must not start" {})))
                  coros/connect! (fn [] (throw (ex-info "must not connect" {})))]
      (testing "not connected"
        (with-redefs [auth/connected? (constantly false) coros-auth/connected? (constantly false)]
          (is (thrown-with-msg? clojure.lang.ExceptionInfo #"isn't connected" (garmin! ds id)))
          (is (= [:not-connected :not-connected] (map :reason (vals (push/route-services ds)))))))
      (testing "while a sync runs"
        (with-redefs [auth/connected? (constantly true)]
          (swap! jobs/sync-state assoc :running true)
          (try (is (thrown-with-msg? clojure.lang.ExceptionInfo #"sync is running" (garmin! ds id)))
               (is (thrown-with-msg? clojure.lang.ExceptionInfo #"sync is running" (coros! ds id)))
               (finally (swap! jobs/sync-state assoc :running false)))))
      (testing "a route this athlete doesn't have"
        (is (nil? (routes/send! ds 99 "garmin" nil)))
        (is (nil? (routes/send! ds nil "coros" nil)))))))

(deftest coros-route-test
  (let [ds (temp-ds) id (add! ds) calls (atom []) answer (atom (constantly "Accepted."))]
    (with-redefs [coros/connect! (constantly :client) coros/stop! (constantly nil)
                  coros/call-write (fn [_ tool args] (swap! calls conj [tool args]) (@answer args))]
      (testing "refused as known, in an answer or as an error: our message, and nothing counts as sent"
        (doseq [a [(constantly "This file was already imported") (fn [_] (throw (ex-info "Coros: already exists" {})))]]
          (reset! answer a)
          (is (thrown-with-msg? clojure.lang.ExceptionInfo #"already has this route" (coros! ds id))))
        (is (nil? (:coros_sent_at (route ds id)))))
      (testing "an answer without a word: it may be there, and doesn't count as sent"
        (doseq [a [(constantly nil) (fn [_] (json/read-str "{\"content\": ["))]]
          (reset! answer a)
          (is (thrown-with-msg? clojure.lang.ExceptionInfo #"may already be in the Coros app" (coros! ds id))))
        (is (nil? (:coros_sent_at (route ds id)))))
      (testing "the connection breaks: COROS may have it, and the athlete is told; a refusal stays one"
        (doseq [[e message] [[(ex-info "Coros: timed out" {:kind :timeout}) #"may already be in the Coros app"]
                             [(ex-info "Coros: HTTP 502" {:kind :other} (ex-info "HTTP 502" {:kind :server-error}))
                              #"may already be in the Coros app"]
                             [(ex-info "Coros: log in again" {:kind :auth}) #"log in again"]]]
          (reset! answer (fn [_] (throw e)))
          (is (thrown-with-msg? clojure.lang.ExceptionInfo message (coros! ds id)))))
      (reset! answer (constantly "Accepted."))
      (reset! calls [])
      (is (= {:old_left false} (coros! ds id)))
      (is (= [["uploadRouteFile" 1 "Hill"]] (map (fn [[tool a]] [tool (a "routeType") (a "routeName")]) @calls)))
      (is (some? (:coros_sent_at (route ds id))))
      (let [during (atom nil)]
        (reset! answer (fn [_] (reset! during (str (java.time.Instant/now))) (Thread/sleep 5) "Accepted."))
        (coros! ds id)
        (is (neg? (compare (:coros_sent_at (route ds id)) @during)) "what is changed while it is sent isn't sent")
        (reset! answer (constantly "Accepted.")))
      (is (= {:old_left true} (coros! ds id)) "the earlier copy stays in the COROS app"))))

(deftest send-test
  (testing "the page's request reaches the right service, with the device"
    (let [ds (temp-ds) id (add! ds)]
      (with-redefs [push/garmin-route! (fn [_ r device] [:garmin (:id r) device])
                    push/coros-route!  (fn [_ r] [:coros (:id r)])]
        (is (= [[:garmin id 22] [:garmin id nil] [:coros id]]
               (map :sent [(routes/send! ds id "garmin" 22) (routes/send! ds id "garmin" nil)
                           (routes/send! ds id "coros" nil)])))))))

(deftest only-four-commands-test
  (is (= #{"devices" "create" "delete" "queue"} courses/commands))
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Refusing" (courses/call! nil "rename" {}))))

;; ---------------------------------------------------------------------------
;; The script itself, where a Python is at hand, with a stand-in for Garmin's library that writes down each request

(def ^:private stand-in "
import json, sys, types
sys.path.insert(0, sys.argv[1])
import courses
asked = []
class Client:
    def post(self, domain, path, json=None, api=False):
        asked.append(['POST', path, json])
        return {'courseId': 5} if api else types.SimpleNamespace(status_code=204)
    def delete(self, domain, path):
        asked.append(['DELETE', path, None])
        if path.endswith('404'): raise RuntimeError('API Error 404 - Not Found')
        if path.endswith('500'): raise RuntimeError('API Error 500')
class Garmin:
    client = Client()
    def get_devices(self):
        return [{'deviceId': 1, 'productDisplayName': 'Watch', 'courseCapable': True},
                {'deviceId': 2, 'courseCapable': False}]
    def get_device_last_used(self): return {'userDeviceId': 1}
print(json.dumps([[courses.answer(r, Garmin) for r in json.loads(sys.argv[2])], asked]))
")

(def ^:private python
  (delay (some #(when (try (zero? (:exit (shell/sh % "--version"))) (catch java.io.IOException _ false)) %)
               ["python3" "python"])))

(deftest process-test
  (testing "the script as a process, with a Python kept from any packages (-S), so never with a real login: each command gets an answer"
    (if-let [python @python]
      (with-redefs [garmin/server-cmd (fn [exe path] (is (= "python" exe)) [python "-I" "-S" path])
                    paths/data-file   (constantly (str (java.io.File/createTempFile "coach-push-route" ".log")))]
        (let [{:keys [^Process process ^java.io.File script] :as client} (courses/start!)]
          (try
            (dotimes [_ 2]
              (is (= :auth (try (courses/call! client "devices" {})
                                (catch clojure.lang.ExceptionInfo e
                                  (is (str/starts-with? (ex-message e) "Garmin login failed"))
                                  (:kind (ex-data e)))))))
            (finally (courses/stop! client)))
          (is (false? (.isAlive process)))
          (is (false? (.exists (.getParentFile script))))
          (is (= :lost (try (courses/call! client "devices" {})
                            (catch clojure.lang.ExceptionInfo e (:kind (ex-data e)))))
              "it is gone: Garmin may have done what was asked")))
      (println "No Python here: the start of the script for Garmin courses isn't tested."))))

;; Whether a real process that dies leaves bytes unsent is a race, so it is stood in for.
(deftest stop-test
  (let [folder (.toFile (java.nio.file.Files/createTempDirectory
                         "garmin" (make-array java.nio.file.attribute.FileAttribute 0)))
        script (doto (io/file folder "courses.py") (spit ""))
        dead   (proxy [Process] []
                 (getOutputStream [] (proxy [java.io.OutputStream] []
                                       (close [] (throw (java.io.IOException. "Broken pipe")))))
                 (waitFor [_ _] true))]
    (courses/stop! {:process dead :script script})
    (is (false? (.exists folder)) "the script died with a command unread: stopping it still tidies up, without an error")))

(def ^:private stand-in-library "
import json, os, types
class Client:
    def _note(self, *what):
        with open(os.environ['ASKED'], 'a') as f: f.write(json.dumps(what) + chr(10))
    def post(self, domain, path, json=None, api=False):
        self._note('POST', path, json)
        return {'courseId': 5} if api else types.SimpleNamespace(status_code=204)
    def delete(self, domain, path): self._note('DELETE', path, None)
class Garmin:
    def __init__(self, is_cn=False): self.client = Client()
    def login(self, path): print('noise of the library')
    def get_devices(self): return [{'deviceId': 1, 'productDisplayName': 'Watch', 'courseCapable': True}]
    def get_device_last_used(self): return {'userDeviceId': 1}
")

(deftest whole-way-test
  (testing "from the button to the requests, with only Garmin's library stood in for"
    (if-let [python @python]
      (let [ds (temp-ds) id (add! ds)
            dir   (.toFile (java.nio.file.Files/createTempDirectory
                            "garmin" (make-array java.nio.file.attribute.FileAttribute 0)))
            asked (io/file dir "asked")]
        (io/make-parents (io/file dir "garmin_mcp" "x"))
        (spit (io/file dir "garminconnect.py") stand-in-library)
        (spit (io/file dir "garmin_mcp" "__init__.py") "")
        (spit (io/file dir "garmin_mcp" "token_utils.py") "def get_token_path(): return ''")
        (db/mark-route-sent! ds id {:garmin_course_id 4})
        (with-redefs [auth/connected?   (constantly true)
                      garmin/server-cmd (fn [_ path] [python path])
                      garmin/python-env (constantly {"PYTHONPATH" (str dir) "ASKED" (str asked)})
                      paths/data-file   (constantly (str (io/file dir "log")))]
          (is (= {:device {:id 1 :name "Watch" :others false} :queued true :old_left false} (garmin! ds id))))
        (let [[[_ _ course] :as requests] (mapv json/read-str (str/split-lines (slurp asked)))]
          (is (= [["POST" "/course-service/course"] ["POST" "device-service/devicemessage/messages"]
                  ["DELETE" "/course-service/course/4"]]
                 (map (partial take 2) requests)))
          (is (= ["Hill" [500 520] 20] [(course "courseName") (map #(% "elevation") (course "geoPoints"))
                                        (course "elevationGainMeter")])))
        (is (= 5 (:garmin_course_id (route ds id)))))
      (println "No Python here: the whole way to Garmin isn't tested."))))

(deftest script-test
  (if-let [python @python]
    (let [{:keys [out err]} (shell/sh python "-c" stand-in (.getParent (io/file (io/resource "garmin/courses.py")))
                                      (json/write-str [{:command "devices"}
                                                       {:command "create" :course {:courseName "x"}}
                                                       {:command "queue" :course_id 5 :device_id 1 :name "x"}
                                                       {:command "delete" :course_id 5} {:command "rename" :course_id 5}
                                                       {:command "delete" :course_id "5/../6"}
                                                       {:command "delete" :course_id 500}
                                                       {:command "delete" :course_id 404}])
                                      :env (assoc (into {} (System/getenv)) "PYTHONDONTWRITEBYTECODE" "1"))
          [answers asked] (when (str/blank? err) (json/read-str out :key-fn keyword))]
      (is (= "" err))
      (is (= [true false] (map :courses (:devices (first answers)))))
      (is (= [{:course_id 5} {:queued true} {:deleted true}] (subvec (vec answers) 1 4)))
      (is (every? :error (subvec (vec answers) 4 7)) "no fifth command, and a number is a number")
      (is (= {:deleted true} (last answers)) "gone already is as good as deleted")
      (is (= [["POST" "/course-service/course"] ["POST" "device-service/devicemessage/messages"]
              ["DELETE" "/course-service/course/5"]]
             (map (partial take 2) (take 3 asked))))
      (is (= {:deviceId 1 :messageType "courses" :metaDataId 5
              :messageUrl "course-service/course/fit/5/1?elevation=true"}
             (select-keys (first (last (second asked))) [:deviceId :messageType :metaDataId :messageUrl]))))
    (println "No Python here: the script for Garmin courses isn't tested.")))
