(ns coach.api.http
  "Response helpers shared by the API's namespaces: JSON answers, the request
  body, and the turning of bad input (ex-info) into a 400 and of anything else
  into a 500."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [coach.i18n :as i18n]
            [coach.translate :as translate])
  (:import (java.io ByteArrayOutputStream InputStream)
           (java.util.zip GZIPOutputStream)))

(defn json-response [status body]
  {:status  status
   :headers {"Content-Type" "application/json; charset=utf-8"}
   :body    (json/write-str body)})

(defn ok [body] (json-response 200 body))

(defn ok-tr
  "ok, with Claude's texts in the current dashboard language (coach.translate)."
  [ds body]
  (ok (translate/localize ds @i18n/lang body)))

(defn athlete-tr
  "The athlete status with its overview (Claude's) in the current language;
  athlete.md itself is never translated."
  [ds status]
  (update status :summary #(when % (translate/localize ds @i18n/lang %))))

(defn iso-date!
  "`s` when it is a YYYY-MM-DD date that exists, else an error for the athlete."
  [s]
  (if (and (string? s) (re-matches #"\d{4}-\d{2}-\d{2}" s)
           (try (java.time.LocalDate/parse s) (catch java.time.format.DateTimeParseException _ nil)))
    s
    (throw (ex-info (i18n/t "Not a date: {0}" s) {}))))

(defn year!
  "`s` as a year, when it is one, else an error for the athlete."
  [s]
  (if (re-matches #"[12]\d{3}" (str s))
    (parse-long s)
    (throw (ex-info (i18n/t "Not a year: {0}" s) {}))))

(defn body [req]
  (some-> (:body req) slurp not-empty (json/read-str :key-fn keyword)))

(defn save-body!
  "Writes the request's body to file `f`, but no more than `max-bytes`, whatever its Content-Length says. Returns
  whether it fitted; when it didn't, or reading it failed, no part of it stays."
  [req f max-bytes]
  (let [whole? (volatile! false)
        buf    (byte-array 65536)]
    (try
      (with-open [in  ^InputStream (:body req)
                  out (io/output-stream f)]
        (loop [size 0]
          (let [n (.read in buf)]
            (cond (neg? n)                  (vreset! whole? true)
                  (> (+ size n) max-bytes) nil
                  :else                     (do (.write out buf 0 n) (recur (+ size n)))))))
      @whole?
      (finally (when-not @whole? (io/delete-file f true))))))

(defn guarded
  "Turns bad input (ex-info) into a 400 instead of a 500, with the `:kind` of what went wrong if it has one."
  [handler]
  (fn [req]
    (try (handler req)
         (catch clojure.lang.ExceptionInfo e
           (json-response 400 (into {:error (ex-message e)} (select-keys (ex-data e) [:kind])))))))

(defn wrap-errors
  "Unexpected exceptions become a JSON 500 with the message (and a log line),
  so the page can say what went wrong instead of \"HTTP 500\"."
  [handler]
  (fn [req]
    (try (handler req)
         (catch Throwable e
           (println "Error on" (:request-method req) (:uri req) "-" (str e))
           (json-response 500 {:error (str "Server error: " (or (ex-message e) (str (class e))))})))))

(def ^:private compressible
  #"(?i)^(application/(json|javascript|manifest\+json)|text/|image/svg\+xml)")

(defn- body-bytes
  "The response body as bytes (a string, bytes, file or stream), or nil for other kinds."
  ^bytes [body]
  (cond
    (bytes? body)                            body
    (string? body)                           (.getBytes ^String body "UTF-8")
    (instance? java.io.File body)            (with-open [in (io/input-stream body)] (.readAllBytes in))
    (instance? java.io.InputStream body)     (with-open [in ^java.io.InputStream body] (.readAllBytes in))))

(defn wrap-gzip
  "Gzips JSON, JS, CSS, HTML and SVG answers (over 1 KB) for clients that accept it:
  the JS bundle and the heatmap tracks are the big ones."
  [handler]
  (fn [req]
    (let [r  (handler req)
          ct (get-in r [:headers "Content-Type"] "")]
      (if (and r
               (= 200 (:status r))
               (some-> (get-in req [:headers "accept-encoding"]) (str/includes? "gzip"))
               (re-find compressible ct)
               (not (get-in r [:headers "Content-Encoding"])))
        (if-let [raw (body-bytes (:body r))]
          (if (< (alength raw) 1024)
            (assoc r :body raw)
            (let [out (ByteArrayOutputStream.)]
              (with-open [gz (GZIPOutputStream. out)] (.write gz raw))
              (-> r
                  (assoc :body (.toByteArray out))
                  (update :headers #(-> (dissoc % "Content-Length")
                                        (assoc "Content-Encoding" "gzip" "Vary" "Accept-Encoding"))))))
          r)
        r))))
