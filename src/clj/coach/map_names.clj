(ns coach.map-names
  "Names on the map (passes, summits, huts, viewpoints, villages) from OpenStreetMap, to call climbs and routes by
  (`coach.naming`). Fetched from Overpass a whole 0.25° tile at a time, as `coach.peaks` does for summit names, and kept
  in the shared database: Overpass sees the tile, never a track or a point of it."
  (:require [clojure.string :as str]
            [coach.db :as db]
            [coach.paths :as paths]
            [coach.peaks :as peaks]
            [coach.summits :as summits]
            [next.jdbc :as jdbc]))

(def query-version "Bump when `query` asks for more: the tiles are fetched again when a name is next looked for." 2)

(defn query
  "Overpass QL for the named places of a [south west north east] box."
  [[s w n e]]
  (let [box (str "(" s "," w "," n "," e ")")]
    (str "[out:json][timeout:120];("
         "node[\"name\"][\"mountain_pass\"=\"yes\"]" box ";"
         "node[\"name\"][\"natural\"~\"^(saddle|peak|volcano|hill)$\"]" box ";"
         "node[\"name\"][\"place\"~\"^(city|town|village|suburb|quarter|hamlet|locality|isolated_dwelling|farm)$\"]" box ";"
         "nwr[\"name\"][\"tourism\"~\"^(alpine_hut|viewpoint)$\"]" box ";"
         ");out center tags;")))

(defn element->place
  "One of Overpass's answers as {:id :kind :name :lat :lon :ele}, nil without a position."
  [{:keys [type id lat lon center tags]}]
  (let [{:keys [natural place tourism]} tags
        lat (or lat (:lat center)) lon (or lon (:lon center))
        kind (cond (or (= "yes" (:mountain_pass tags)) (= "saddle" natural)) "pass"
                   natural                  "peak"
                   (= "alpine_hut" tourism) "hut"
                   tourism                  "view"
                   :else                    place)]
    (when (and lat kind (:name tags))
      {:id (str type "/" id) :kind kind :name (:name tags) :lat lat :lon lon :ele (peaks/parse-ele (:ele tags))})))

(defn fetch!
  "Asks Overpass for a box. It also answers 200 when the question took too long, with a part of the places and a remark:
  that is a failure, or the tile would count as fetched."
  [box]
  (let [{:keys [elements remark]} (peaks/overpass (query box))]
    (when (some-> remark (str/includes? "error")) (throw (ex-info (str "Overpass: " remark) {})))
    elements))

(defn- fetched? [tile]
  (seq (db/query (peaks/shared) ["SELECT 1 FROM map_name_tiles WHERE tile = ? AND query_version >= ?"
                                 tile query-version])))

(defn- fetch-tile! [tile]
  (paths/with-lock "peaks-fetch" ; one request at a time for the whole install, with those for the summits
    (fn []
      (when-not (fetched? tile)
        (Thread/sleep 1000)
        (let [places (keep element->place (fetch! (summits/tile-bbox tile)))]
          (jdbc/with-transaction [tx (peaks/shared)]
            (jdbc/execute! tx ["DELETE FROM map_names WHERE tile = ?" tile])
            (doseq [{:keys [id kind name lat lon ele]} places]
              (jdbc/execute! tx ["INSERT OR REPLACE INTO map_names (id, tile, kind, name, lat, lon, ele)
                                  VALUES (?, ?, ?, ?, ?, ?, ?)" id tile kind name lat lon ele]))
            (jdbc/execute! tx ["INSERT OR REPLACE INTO map_name_tiles (tile, query_version, fetched_at) VALUES (?, ?, ?)"
                               tile query-version (str (java.time.Instant/now))])))))))

(def ^:private margin "Degrees around a track in which a village still names it, about 3 km." 0.03)

(defn around
  "The named places in and around a [south north west east] box, fetching the tiles it lies in that aren't there yet."
  [[s n w e]]
  (let [[s n w e] [(- s margin) (+ n margin) (- w margin) (+ e margin)]]
    (run! #(when-not (fetched? %) (fetch-tile! %)) (sort (summits/tiles-in [s w n e])))
    (db/query (peaks/shared) ["SELECT kind, name, lat, lon, ele FROM map_names
                               WHERE lat BETWEEN ? AND ? AND lon BETWEEN ? AND ?" s n w e])))
