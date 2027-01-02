(ns coach.sharing
  "Links to saved routes, for everybody who has one: whether this install can make them, their codes and pictures. The
  pages behind the links are coach.share-site's.

  An install can only share where its owner opened a public address for it (docs/server.md, \"Shared routes\"). That
  address and the port of the pages are in sharing.edn in the app folder, for all athletes of the app:
  {:url \"https://my-server.my-net.ts.net:10000\" :port 8079}."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [coach.db :as db]
            [coach.i18n :as i18n]
            [coach.paths :as paths]))

(defn check-settings
  "Pure: the settings {:url :port} of a sharing.edn, the address without a slash at its end; nil when they can't be used."
  [{:keys [url port]}]
  (let [url (some-> url str str/trim (str/replace #"/+$" ""))]
    (when (and url (re-matches #"(?i)https://[a-z0-9.-]+(:\d{1,5})?" url) (int? port) (< 0 port 65536))
      {:url url :port port})))

(defn settings
  "The settings of this install, or nil when it can't share."
  []
  (let [f (paths/app-file "sharing.edn")]
    (when (.isFile f)
      (or (try (check-settings (edn/read-string (slurp f))) (catch Exception _ nil))
          (println "sharing.edn can't be used: it needs {:url \"https://…\" :port 8079}")))))

(def site-down?
  "Whether the pages behind the links couldn't start (coach.share-site/start!), as when another program has their port."
  (atom false))

(defn can-share? "Whether a link made now would open." [] (and (some? (settings)) (not @site-down?)))

(def code-pattern "What a link's code looks like." #"[A-Za-z0-9_-]{22}")

(defn new-code
  "128 random bits, so that nobody finds a link by trying."
  []
  (let [bits (byte-array 16)]
    (.nextBytes (java.security.SecureRandom.) bits)
    (.encodeToString (.withoutPadding (java.util.Base64/getUrlEncoder)) bits)))

(defn- url-of [{:keys [url]} code] (str url "/r/" code))

(defn urls
  "{route-id address} of the routes with a link; none while this install can't share."
  [ds]
  (if-let [s (settings)] (update-vals (db/shared-codes ds) #(url-of s %)) {}))

(def max-picture-bytes "WhatsApp shows no picture larger than 600 KB." 600000)

(defn- picture-bytes
  "The JPEG the page sent as base64; nil when it sent none."
  ^bytes [s]
  (when s
    (let [b (try (.decode (java.util.Base64/getDecoder) (str s)) (catch IllegalArgumentException _ (byte-array 0)))]
      (if (and (< 3 (alength b) max-picture-bytes) (= [0xff 0xd8 0xff] (map #(bit-and 0xff %) (take 3 b))))
        b
        (throw (ex-info "Not a JPEG picture, or too large." {}))))))

(defn new-pictures!
  "As `share!`, for the link the route has: one that was ended stays so."
  [ds id changed-at {:keys [picture backdrop]}]
  (db/new-route-pictures! ds id changed-at {:picture (picture-bytes picture) :backdrop (picture-bytes backdrop)}))

(defn share!
  "Gives the saved route `id` a link, or keeps the one it has with new pictures: `:picture` for the apps it
  is sent with and `:backdrop` for the page, both base64 or nil. Returns the address; nil when the
  route is gone."
  [ds id {:keys [picture backdrop]}]
  (let [s (or (when (can-share?) (settings)) (throw (ex-info (i18n/t "Link sharing is off on this computer.") {})))]
    (db/share-route! ds id (new-code) {:picture (picture-bytes picture) :backdrop (picture-bytes backdrop)})
    (when-let [code ((db/shared-codes ds) id)] (url-of s code))))
