(ns coach.sync.sources
  "Activity-only sources (a Coros bike computer) and how their rides meet Garmin's.
  Each new activity is fetched once, in full, and stored right away, so a
  failure halfway (a daily download limit, the connection) keeps what came
  before and the next sync picks up the rest.

  A ride can also be on Garmin (imported into Garmin Connect): an activity
  starting within `same-ride-s` of a Garmin one is the same ride and counts
  once. The Garmin entry stays (feedback and plan links point to it) and
  gets the per-second data if it has none.

  An activity the athlete deleted (coach.deleted) isn't stored again, from
  neither side."
  (:require [coach.analysis :as analysis]
            [coach.db :as db]
            [coach.laps :as laps]
            [coach.season :as season]
            [coach.source :as source]
            [next.jdbc])
  (:import (java.time LocalDate LocalDateTime ZoneOffset)))

(def refresh-days
  "How many days before the last sync to re-fetch, for late-arriving data."
  2)

(def local-id-base
  "Ids for activities from activity-only sources. Their own ids can be too
  big for the browser (JavaScript counts exactly only up to 2^53; Coros ids
  are ~4.7e17), so they get this plus their start in Unix seconds: far above
  Garmin's ids (~2.4e10), below 2^53."
  4000000000000000)

(def ^:private js-max-int 9007199254740991)

(def same-ride-s "Starts this close (seconds) are the same ride." 300)

(defn local-id
  "Pure: the id for an activity starting at `start-gmt` (ISO, UTC)."
  [start-gmt]
  (+ local-id-base (.toEpochSecond (LocalDateTime/parse start-gmt) ZoneOffset/UTC)))

(defn- same-rides
  "The stored activities ({:id :moving_s :duration_s}) starting within same-ride-s of `activity`, among Garmin's
  (`garmin?` true) or the activity-only sources' ones. `table`: \"activities\" or \"deleted_activities\"."
  [ds {:keys [start_time_gmt start_time_local]} garmin? table]
  (when (or start_time_gmt start_time_local)
    (db/query ds [(str "SELECT id, moving_s, duration_s FROM " table " WHERE id " (if garmin? "<" ">=") " ?
                          AND ((? IS NOT NULL AND start_time_gmt IS NOT NULL
                                AND abs(strftime('%s', start_time_gmt) - strftime('%s', ?)) <= ?)
                            OR ((? IS NULL OR start_time_gmt IS NULL)
                                AND abs(strftime('%s', start_time_local) - strftime('%s', ?)) <= ?))
                          ORDER BY id")
                  local-id-base
                  start_time_gmt start_time_gmt same-ride-s
                  start_time_gmt start_time_local same-ride-s])))

(defn same-ride
  "The id of a stored activity that is the same ride as `activity`, among
  Garmin's (`garmin?` true) or the activity-only sources' ones."
  [ds activity garmin?]
  (:id (first (same-rides ds activity garmin? "activities"))))

(defn- about-as-long?
  "Whether the shorter of two recordings lasts at least half the longer one, by the time in motion or by the whole time:
  Garmin's whole time leaves out pauses and COROS's doesn't. Unknown counts as yes."
  [a b]
  (let [pairs (for [k [:moving_s :duration_s] :when (and (k a) (k b))] [(k a) (k b)])]
    (or (empty? pairs) (boolean (some (fn [[x y]] (>= (* 2 (min x y)) (max x y))) pairs)))))

(defn- same-deleted-ride
  "The id of a deleted activity that is this ride: it starts with it and is about as long. A deleted false start mustn't
  keep out the ride that began minutes later; a ride stored once too often can be deleted too."
  [ds activity garmin?]
  (:id (first (filter #(about-as-long? activity %) (same-rides ds activity garmin? "deleted_activities")))))

(defn- deleted? "Whether the athlete deleted the activity with this id." [ds id]
  (boolean (seq (db/query ds ["SELECT 1 AS x FROM deleted_activities WHERE id = ?" id]))))

(defn drop-deleted!
  "Right after storing activities: takes out those the athlete deleted between the check and the storing."
  [ds]
  (next.jdbc/execute! ds ["DELETE FROM activities WHERE id IN (SELECT id FROM deleted_activities)"]))

(defn- seconds-between "From the start of the stored activity `id` to that of `activity`, nil without both." [ds id activity]
  (:s (first (db/query ds ["SELECT strftime('%s', ?) - strftime('%s', start_time_gmt) AS s
                            FROM (SELECT id, start_time_gmt FROM activities
                                  UNION ALL SELECT id, start_time_gmt FROM deleted_activities) WHERE id = ?"
                           (:start_time_gmt activity) id]))))

(defn samples [ds id]
  (or (:samples (first (db/query ds ["SELECT samples FROM activity_streams WHERE activity_id = ?" id]))) 0))

(defn link! [ds source source-id activity-id merged?]
  (next.jdbc/execute! ds ["INSERT INTO source_activities (source, source_id, activity_id, merged) VALUES (?, ?, ?, ?)
                           ON CONFLICT(source, source_id) DO UPDATE SET activity_id = excluded.activity_id,
                             merged = excluded.merged"
                          source (str source-id) activity-id (if merged? 1 0)]))

(defn- merge-laps!
  "The laps of a ride that Garmin has too, when it has none of its own but automatic ones. If it wasn't asked yet, that
  is left to `sync-laps!`. `shift`: seconds from the start of the recording that is kept to the start of this one."
  [ds id read shift]
  (when (and (:laps read) (not (laps/automatic? (:laps read))) (laps/automatic? (db/load-laps ds id)))
    (db/save-laps! ds id {:raw   (:raw read)
                          :asked (if (db/load-laps ds id) 1 0)
                          :laps  (vec (for [{:keys [start sec span] :as l} (:laps read)
                                            :let [from (+ start shift)]]
                                        (cond-> (assoc l :start (max 0 from))
                                          (neg? from) (assoc :span (max 0 (+ (or span sec) from))))))})))

(defn store-source-activity!
  "Stores one activity from source `source` (its own id `source-id`):
  merged into the same ride from Garmin, else as an activity of its own.
  A deleted ride from Garmin takes it too, and stays deleted.
  Returns the stored activity's id."
  [ds source source-id {:keys [activity stream laps]}]
  (if-let [gid (or (same-ride ds activity true) (same-deleted-ride ds activity true))]
    (let [ours? (and stream (zero? (samples ds gid)))]
      (when ours? (db/save-stream! ds gid stream nil))
      (merge-laps! ds gid laps (if ours? 0 (or (seconds-between ds gid activity) 0)))
      (link! ds source source-id gid true)
      gid)
    (let [id (local-id (:start_time_gmt activity))]
      (when-not (deleted? ds id)
        (db/upsert-activities! ds [(-> activity
                                       (assoc :id id)
                                       (update :raw assoc :source source :source_id (str source-id)))])
        (drop-deleted! ds)
        (db/save-stream! ds id stream (when-not stream "no per-second data"))
        (when laps (db/save-laps! ds id laps)))
      (link! ds source source-id id false)
      id)))

(defn drop-activity! [ds id]
  (doseq [t ["activity_streams" "activity_metrics" "activity_gear" "activity_things" "activity_lines"
             "activity_laps" "place_efforts" "record_exclusions"]]
    (next.jdbc/execute! ds [(str "DELETE FROM " t " WHERE activity_id = ?") id]))
  ;; a climb or route keeps a piece of a recording: it goes with the last activity on it, unless the athlete named
  ;; or hid it
  (next.jdbc/execute! ds ["DELETE FROM places WHERE name IS NULL AND hidden = 0
                           AND id NOT IN (SELECT place_id FROM place_efforts)"])
  (next.jdbc/execute! ds ["DELETE FROM activities WHERE id = ?" id]))

(defn relink-stored!
  "Activities stored under their source's own id (before local-id-base, too
  big for the browser) are stored again through store-source-activity!,
  without fetching anything. Feedback and gear move along. Returns the new ids."
  [ds]
  (let [rows (db/query ds ["SELECT * FROM activities WHERE id > ?" js-max-int])]
    (vec
     (for [row rows
           :let [old (:id row)
                 raw (db/read-json (:raw row))
                 new (store-source-activity! ds (or (:source raw) "coros") old
                                             {:activity (-> (select-keys row db/activity-cols)
                                                            (assoc :raw raw))
                                              :stream   (db/load-stream ds old)})]]
       (do
         (next.jdbc/execute! ds
                             ["UPDATE OR IGNORE activity_feedback SET activity_id = ? WHERE activity_id = ?" new old])
         (next.jdbc/execute! ds ["DELETE FROM activity_feedback WHERE activity_id = ?" old])
         ;; if the new one has gear already: the athlete's choice wins over a default, a "no" over a thing counted
         (next.jdbc/execute! ds ["INSERT INTO activity_gear (activity_id, gear_id, by_hand)
                                  SELECT ?, gear_id, by_hand FROM activity_gear WHERE activity_id = ?
                                  ON CONFLICT(activity_id) DO UPDATE SET gear_id = excluded.gear_id, by_hand = 1
                                    WHERE excluded.by_hand = 1 AND activity_gear.by_hand = 0" new old])
         (next.jdbc/execute! ds ["INSERT INTO activity_things (activity_id, gear_id, used)
                                  SELECT ?, gear_id, used FROM activity_things WHERE activity_id = ?
                                  ON CONFLICT(activity_id, gear_id) DO UPDATE SET used = min(used, excluded.used)"
                                 new old])
         ;; and their word on which planned session it was
         (next.jdbc/execute! ds ["UPDATE OR IGNORE activity_plan SET activity_id = ? WHERE activity_id = ?" new old])
         (next.jdbc/execute! ds ["DELETE FROM activity_plan WHERE activity_id = ?" old])
         (drop-activity! ds old)
         new)))))

(defn garmin-skip?
  "Whether a Garmin activity isn't to be stored: it is a ride already stored
  from an activity-only source, or the athlete deleted it or that ride. Of two
  recordings on Garmin one can be deleted, so those are told by their id."
  [ds activity]
  (or (deleted? ds (:id activity))
      (some? (same-ride ds activity false))
      (some? (same-deleted-ride ds activity false))))

(defn activities-only!
  "Stores the activities of `src` (a coach.source/ActivitySource, called
  `source`) since a little before `state-key`'s date (from `epoch` the first
  time), skipping ones already stored. Scores the new ones. Returns the ids
  of the activities stored or updated. A failed fetch throws with
  :remaining, the number of new activities not stored."
  [src ds source state-key epoch]
  (let [relinked (relink-stored! ds)
        t      (season/today)
        last   (db/get-state ds state-key)
        from   (if last (str (.minusDays (LocalDate/parse last) refresh-days)) epoch)
        listed (source/list-activities src from t)
        known  (into #{} (map :source_id)
                     (db/query ds ["SELECT source_id FROM source_activities WHERE source = ?" source]))
        fresh  (remove #(known (str (:id %))) listed)
        stored (atom (vec relinked))]
    (println (format "  %s → %s  %d listed, %d new" from t (count listed) (count fresh)))
    (try
      (doseq [[i summary] (map-indexed vector fresh)]
        (swap! stored conj (store-source-activity!
                            ds source (:id summary)
                            (try (source/fetch-full-activity src summary)
                                 ;; how many are still to come, for the message
                                 (catch Throwable e
                                   (throw (ex-info (ex-message e)
                                                   (assoc (ex-data e) :remaining (- (count fresh) i))
                                                   e)))))))
      (db/set-state! ds state-key t)
      (finally
        (when (seq @stored)
          (analysis/compute-metrics! ds (distinct @stored))
          (analysis/update-eftp! ds))))
    (vec (distinct @stored))))

(defn coros!
  "Syncs the rides on Coros (coach.coros-mcp). Returns {:new n}."
  [ds]
  (println "Coros")
  (let [src ((requiring-resolve 'coach.coros-mcp/start!))]
    (try {:new (count (activities-only! src ds "coros" :coros_synced_through
                                        @(requiring-resolve 'coach.coros-mcp/epoch)))}
         (finally ((requiring-resolve 'coach.coros-mcp/stop!) src)))))
