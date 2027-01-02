(ns coach.db
  "SQLite storage. Every table keeps the source's raw response as JSON so
  metrics can be recomputed without refetching."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.paths :as paths]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import (java.io ByteArrayInputStream ByteArrayOutputStream)
           (java.util.zip GZIPInputStream GZIPOutputStream)))

(defn default-path [] (paths/data-file "coach.db"))

(defn datasource
  ([] (datasource (default-path)))
  ([path]
   (some-> (java.io.File. ^String path) .getAbsoluteFile .getParentFile .mkdirs)
   ;; sync, backfill and the API server may write concurrently
   (jdbc/get-datasource {:dbtype "sqlite" :dbname path :busy_timeout 15000})))

(defn peaks-datasource
  "The database all athletes share (peaks, their prominence, loaded regions): shared/peaks.db."
  []
  (datasource (paths/shared-file "peaks.db")))

(defn read-only-datasource
  "Another athlete's database (coach.paths/athletes), opened read-only: their
  app keeps writing it."
  [path]
  (jdbc/get-datasource {:dbtype "sqlite" :dbname path :open_mode "1" :busy_timeout 5000}))

(def ^:private ddl
  ["CREATE TABLE IF NOT EXISTS activities (
      id               INTEGER PRIMARY KEY,
      start_time_local TEXT,
      start_time_gmt   TEXT,
      date             TEXT,
      sport            TEXT,
      name             TEXT,
      distance_m       REAL,
      duration_s       REAL,
      moving_s         REAL,
      elev_gain_m      REAL,
      avg_hr           REAL,
      max_hr           REAL,
      calories         REAL,
      training_load    REAL,
      aerobic_te       REAL,
      raw              TEXT NOT NULL,
      fetched_at       TEXT NOT NULL)"
   "CREATE INDEX IF NOT EXISTS activities_date ON activities(date)"
   ;; activities the athlete deleted (coach.deleted): the columns of `activities`, and when
   "CREATE TABLE IF NOT EXISTS deleted_activities (
      id               INTEGER PRIMARY KEY,
      start_time_local TEXT,
      start_time_gmt   TEXT,
      date             TEXT,
      sport            TEXT,
      name             TEXT,
      distance_m       REAL,
      duration_s       REAL,
      moving_s         REAL,
      elev_gain_m      REAL,
      avg_hr           REAL,
      max_hr           REAL,
      calories         REAL,
      training_load    REAL,
      aerobic_te       REAL,
      raw              TEXT NOT NULL,
      fetched_at       TEXT NOT NULL,
      deleted_at       TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS daily_wellness (
      date              TEXT PRIMARY KEY,
      rhr               INTEGER,
      hrv_avg           REAL,
      hrv_weekly_avg    REAL,
      hrv_status        TEXT,
      sleep_score       INTEGER,
      sleep_s           INTEGER,
      deep_sleep_s      INTEGER,
      rem_sleep_s       INTEGER,
      readiness         INTEGER,
      readiness_level   TEXT,
      avg_stress        INTEGER,
      body_battery_high INTEGER,
      body_battery_low  INTEGER,
      steps             INTEGER,
      raw               TEXT NOT NULL,
      fetched_at        TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS activity_streams (
      activity_id INTEGER PRIMARY KEY,
      samples     INTEGER NOT NULL,
      data        BLOB,
      error       TEXT,
      fetched_at  TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS thresholds (
      sport      TEXT NOT NULL,
      kind       TEXT NOT NULL,
      valid_from TEXT NOT NULL,
      value      REAL NOT NULL,
      source     TEXT NOT NULL,
      PRIMARY KEY (sport, kind, valid_from))"
   "CREATE TABLE IF NOT EXISTS vo2max (
      date            TEXT NOT NULL,
      sport           TEXT NOT NULL,
      value           REAL NOT NULL,
      carried_forward INTEGER NOT NULL,
      PRIMARY KEY (date, sport))"
   "CREATE TABLE IF NOT EXISTS activity_metrics (
      activity_id  INTEGER PRIMARY KEY,
      tss          REAL,
      tss_method   TEXT,
      intensity    REAL,
      tss_per_hour REAL,
      np           REAL,
      ngp_mps      REAL,
      vi           REAL,
      ef           REAL,
      decoupling   REAL,
      kj           REAL,
      hr_zones_s   TEXT,
      peaks        TEXT,
      inputs       TEXT,
      computed_at  TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS daily_intraday (
      date       TEXT PRIMARY KEY,
      data       BLOB,
      fetched_at TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS plan_weeks (
      monday     TEXT PRIMARY KEY,
      week_type  TEXT,
      note       TEXT,
      updated_at TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS plan_proposals (
      id         INTEGER PRIMARY KEY AUTOINCREMENT,
      monday     TEXT NOT NULL,
      status     TEXT NOT NULL,
      model      TEXT,
      context    TEXT,
      response   TEXT,
      warnings   TEXT,
      error      TEXT,
      usage      TEXT,
      created_at TEXT NOT NULL,
      updated_at TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS season_plans (
      id           INTEGER PRIMARY KEY AUTOINCREMENT,
      race_date    TEXT NOT NULL,
      start_monday TEXT NOT NULL,
      status       TEXT NOT NULL,
      model        TEXT,
      context      TEXT,
      response     TEXT,
      warnings     TEXT,
      error        TEXT,
      usage        TEXT,
      created_at   TEXT NOT NULL,
      updated_at   TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS proposal_items (
      proposal_id  INTEGER NOT NULL,
      idx          INTEGER NOT NULL,
      date         TEXT NOT NULL,
      slot         TEXT NOT NULL,
      session_id   TEXT NOT NULL,
      title        TEXT,
      duration_min INTEGER,
      distance_km  REAL,
      intensity    TEXT,
      description  TEXT,
      reason       TEXT,
      decision     TEXT NOT NULL DEFAULT 'pending',
      workout_id   INTEGER,
      PRIMARY KEY (proposal_id, idx))"
   "CREATE TABLE IF NOT EXISTS planned_workouts (
      id           INTEGER PRIMARY KEY AUTOINCREMENT,
      date         TEXT NOT NULL,
      slot         TEXT NOT NULL,
      session_id   TEXT NOT NULL,
      title        TEXT,
      duration_min INTEGER,
      distance_km  REAL,
      intensity    TEXT,
      description  TEXT,
      reason       TEXT,
      status       TEXT NOT NULL DEFAULT 'planned',
      proposal_id  INTEGER,
      created_at   TEXT NOT NULL,
      updated_at   TEXT NOT NULL)"
   "CREATE INDEX IF NOT EXISTS planned_workouts_date ON planned_workouts(date)"
   ;; the athlete's word on what an activity was: that planned workout, or an extra one (NULL); without a row the
   ;; app matches (coach.plan/with-done)
   "CREATE TABLE IF NOT EXISTS activity_plan (
      activity_id INTEGER PRIMARY KEY,
      workout_id  INTEGER)"
   "CREATE TABLE IF NOT EXISTS activity_feedback (
      activity_id   INTEGER PRIMARY KEY,
      rpe           INTEGER,
      pain          INTEGER NOT NULL DEFAULT 0,
      pain_location TEXT,
      note          TEXT,
      updated_at    TEXT NOT NULL)"
   ;; the coach's short note after a workout (coach.debrief); status pending | done | failed
   "CREATE TABLE IF NOT EXISTS activity_debriefs (
      activity_id INTEGER PRIMARY KEY,
      status      TEXT NOT NULL,
      text        TEXT,
      takeaway    TEXT,
      model       TEXT,
      error       TEXT,
      updated_at  TEXT NOT NULL)"
   ;; Claude's review of a year (coach.year-review): paragraphs a JSON list, numbers the input it was written from
   "CREATE TABLE IF NOT EXISTS year_reviews (
      year        INTEGER PRIMARY KEY,
      status      TEXT NOT NULL,
      paragraphs  TEXT,
      next_year   TEXT,
      numbers     TEXT,
      model       TEXT,
      error       TEXT,
      written_at  TEXT,
      updated_at  TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS adapt_signals (
      key         TEXT PRIMARY KEY,
      proposal_id INTEGER,
      first_seen  TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS sync_state (
      key   TEXT PRIMARY KEY,
      value TEXT)"
   ;; every Claude API request (coach.costs)
   "CREATE TABLE IF NOT EXISTS api_calls (
      id              INTEGER PRIMARY KEY AUTOINCREMENT,
      at              TEXT NOT NULL,
      task            TEXT NOT NULL,
      ref             TEXT,
      model_requested TEXT,
      model_used      TEXT,
      effort          TEXT,
      status          TEXT NOT NULL,
      stop_reason     TEXT,
      error           TEXT,
      input_tokens    INTEGER NOT NULL DEFAULT 0,
      output_tokens   INTEGER NOT NULL DEFAULT 0,
      cache_read      INTEGER NOT NULL DEFAULT 0,
      cache_write_5m  INTEGER NOT NULL DEFAULT 0,
      cache_write_1h  INTEGER NOT NULL DEFAULT 0,
      cost_usd        REAL,
      duration_ms     INTEGER,
      request_id      TEXT,
      lines           TEXT,
      usage_raw       TEXT,
      source          TEXT NOT NULL DEFAULT 'logged')"
   "CREATE INDEX IF NOT EXISTS api_calls_at ON api_calls(at)"
   ;; requests sent through the half-price Message Batches API, until their result is in
   "CREATE TABLE IF NOT EXISTS claude_batches (
      custom_id    TEXT PRIMARY KEY,
      batch_id     TEXT,
      task         TEXT NOT NULL,
      ref          TEXT,
      model        TEXT NOT NULL,
      effort       TEXT NOT NULL,
      data         TEXT,
      status       TEXT NOT NULL,
      submitted_at TEXT NOT NULL,
      ended_at     TEXT,
      error        TEXT)"
   ;; the dashboard's coach overview (coach.overview): one row per day synced
   "CREATE TABLE IF NOT EXISTS training_status (
      date       TEXT PRIMARY KEY,
      raw        TEXT NOT NULL,
      fetched_at TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS race_predictions (
      date       TEXT PRIMARY KEY,
      t5k        REAL,
      t10k       REAL,
      thalf      REAL,
      tmar       REAL,
      raw        TEXT NOT NULL,
      fetched_at TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS endurance_score (
      date       TEXT PRIMARY KEY,
      score      REAL,
      raw        TEXT NOT NULL,
      fetched_at TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS sleep_need (
      date       TEXT PRIMARY KEY,
      need_min   REAL,
      raw        TEXT NOT NULL,
      fetched_at TEXT NOT NULL)"
   ;; only for athletes and watches that have them
   "CREATE TABLE IF NOT EXISTS weigh_ins (
      date       TEXT PRIMARY KEY,
      weight_kg  REAL NOT NULL,
      body_fat   REAL,
      muscle_kg  REAL,
      water_pct  REAL,
      bone_kg    REAL,
      bmi        REAL,
      raw        TEXT NOT NULL,
      fetched_at TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS acclimation (
      date       TEXT PRIMARY KEY,
      heat_pct   REAL,
      altitude_m REAL,
      raw        TEXT NOT NULL,
      fetched_at TEXT NOT NULL)"
   ;; the laps of an activity (coach.laps) as JSON, \"[]\" for one asked about and without any; raw: as the source sent
   ;; them, to read them again if coach.laps should read them differently one day
   "CREATE TABLE IF NOT EXISTS activity_laps (
      activity_id INTEGER PRIMARY KEY,
      laps        TEXT NOT NULL,
      raw         TEXT NOT NULL,
      asked       INTEGER NOT NULL DEFAULT 1, -- 0: from COROS, and Garmin, which has the ride too, is still to be asked
      fetched_at  TEXT NOT NULL)"
   ;; summary: JSON list of exercises, \"[]\" for an activity checked and without any
   "CREATE TABLE IF NOT EXISTS exercise_sets (
      activity_id INTEGER PRIMARY KEY,
      summary     TEXT NOT NULL,
      raw         TEXT NOT NULL,
      fetched_at  TEXT NOT NULL)"
   ;; cycle tracking, only filled when the athlete turns it on (coach.cycle): days synced from the watch's app ...
   "CREATE TABLE IF NOT EXISTS cycle_days (
      date       TEXT PRIMARY KEY,
      cycle_day  INTEGER,
      phase      TEXT,
      period     INTEGER NOT NULL DEFAULT 0,
      predicted  INTEGER NOT NULL DEFAULT 0,
      raw        TEXT NOT NULL,
      fetched_at TEXT NOT NULL)"
   ;; ... and the athlete's own log: period start, flow, symptoms {name severity 1-3}
   "CREATE TABLE IF NOT EXISTS cycle_log (
      date         TEXT PRIMARY KEY,
      period_start INTEGER NOT NULL DEFAULT 0,
      flow         TEXT,
      symptoms     TEXT,
      note         TEXT,
      updated_at   TEXT NOT NULL)"
   ;; Claude's texts in every dashboard language (coach.translate)
   "CREATE TABLE IF NOT EXISTS translations (
      hash       TEXT NOT NULL,
      lang       TEXT NOT NULL,
      text       TEXT NOT NULL,
      created_at TEXT NOT NULL,
      PRIMARY KEY (hash, lang))"
   ;; Garmin's daily acute/chronic load (get_training_load_trend), to check ours against
   "CREATE TABLE IF NOT EXISTS load_trend (
      date       TEXT PRIMARY KEY,
      acute      REAL,
      chronic    REAL,
      raw        TEXT NOT NULL,
      fetched_at TEXT NOT NULL)"
   ;; activities from an activity-only source (Coros): which stored activity
   ;; each one became, merged = 1 when it was the same ride as one from Garmin
   "CREATE TABLE IF NOT EXISTS source_activities (
      source      TEXT NOT NULL,
      source_id   TEXT NOT NULL,
      activity_id INTEGER NOT NULL,
      merged      INTEGER NOT NULL DEFAULT 0,
      PRIMARY KEY (source, source_id))"
   ;; a peak reached: source gps (from an activity), manual, or dismissed (a wrong gps one, kept so it stays gone)
   "CREATE TABLE IF NOT EXISTS summits (
      id          INTEGER PRIMARY KEY AUTOINCREMENT,
      peak_id     INTEGER NOT NULL,
      activity_id INTEGER,
      date        TEXT NOT NULL,
      time_s      REAL,
      dist_m      REAL,
      source      TEXT NOT NULL,
      created_at  TEXT NOT NULL)"
   "CREATE UNIQUE INDEX IF NOT EXISTS summits_peak_activity ON summits(peak_id, activity_id)
      WHERE activity_id IS NOT NULL"
   "CREATE INDEX IF NOT EXISTS summits_activity ON summits(activity_id)"
   ;; routes the athlete drew and saved (coach.routes): `points` and `line` ([lon lat height kind]) and `figures`
   ;; (coach.route/measure) are JSON, the line zipped
   "CREATE TABLE IF NOT EXISTS routes (
      id         INTEGER PRIMARY KEY AUTOINCREMENT,
      name       TEXT NOT NULL,
      sport      TEXT NOT NULL,
      pref       INTEGER NOT NULL,
      flat       INTEGER NOT NULL DEFAULT 0, -- climbs: 0 as they come, 1 avoided, 2 sought (coach.route/setting)
      explore    INTEGER NOT NULL DEFAULT 0, -- prefer ways the athlete hasn't been on (coach.explored)
      closed     INTEGER NOT NULL DEFAULT 0,
      points     TEXT NOT NULL,
      line       BLOB NOT NULL,
      figures    TEXT NOT NULL,
      created_at TEXT NOT NULL,
      garmin_course_id INTEGER, -- the course the app made in Garmin Connect (coach.push)
      garmin_sent_at   TEXT,
      coros_sent_at    TEXT,
      changed_at       TEXT, -- when the athlete put a changed route in its place
      pathless         TEXT -- what parts without a path may cross (coach.route/allowed-at-first) as JSON; null: none
      )"
   ;; a saved route with a link that shows it to everybody who has it (coach.sharing)
   "CREATE TABLE IF NOT EXISTS shared_routes (
      code       TEXT PRIMARY KEY,
      route_id   INTEGER NOT NULL UNIQUE,
      picture    BLOB, -- what WhatsApp shows
      backdrop   BLOB, -- the map with the route, on the page until the live map is there
      created_at TEXT NOT NULL)"
   ;; looking back (coach.looking-back). All of it is worked out from the recordings again when a rule changes
   ;; (repeats/version), only a place's name and hidden and the exclusions are the athlete's.
   ;; a recording as a line of points 20 m apart (coach.repeats), packed
   "CREATE TABLE IF NOT EXISTS activity_lines (
      activity_id INTEGER PRIMARY KEY,
      family      TEXT NOT NULL,
      points      INTEGER NOT NULL,
      south REAL NOT NULL, north REAL NOT NULL, west REAL NOT NULL, east REAL NOT NULL,
      data        BLOB NOT NULL)"
   ;; a climb or a route done twice or more. full_points: how long the climb was before it was trimmed to what the
   ;; recordings share
   "CREATE TABLE IF NOT EXISTS places (
      id          INTEGER PRIMARY KEY AUTOINCREMENT,
      kind        TEXT NOT NULL,
      family      TEXT NOT NULL,
      name        TEXT,
      hidden      INTEGER NOT NULL DEFAULT 0,
      points      INTEGER NOT NULL,
      full_points INTEGER NOT NULL,
      south REAL NOT NULL, north REAL NOT NULL, west REAL NOT NULL, east REAL NOT NULL,
      data        BLOB NOT NULL,
      created_at  TEXT NOT NULL)"
   ;; one time on a place. first_point, last_point: where on the activity's line; along: the seconds at even steps on
   ;; the way as JSON, null where a loop was started elsewhere
   "CREATE TABLE IF NOT EXISTS place_efforts (
      place_id    INTEGER NOT NULL,
      activity_id INTEGER NOT NULL,
      first_point INTEGER NOT NULL,
      last_point  INTEGER NOT NULL,
      start_s     REAL NOT NULL,
      sec         REAL NOT NULL,
      hr          REAL,
      along       TEXT,
      PRIMARY KEY (place_id, activity_id, first_point))"
   "CREATE INDEX IF NOT EXISTS place_efforts_activity ON place_efforts(activity_id)"
   ;; a record (an :id of coach.efforts/kinds) that isn't real, left out by the athlete
   "CREATE TABLE IF NOT EXISTS record_exclusions (
      activity_id INTEGER NOT NULL,
      record      TEXT NOT NULL,
      created_at  TEXT NOT NULL,
      PRIMARY KEY (activity_id, record))"
   ;; bikes, shoes and other things (coach.gear-data). base_km: before the app counts. default_from/_to: the dates
   ;; between which new activities get it (coach.gear/gear-for)
   "CREATE TABLE IF NOT EXISTS gear (
      id           INTEGER PRIMARY KEY AUTOINCREMENT,
      kind         TEXT NOT NULL,
      name         TEXT NOT NULL,
      use          TEXT NOT NULL,
      base_km      REAL NOT NULL DEFAULT 0,
      default_from TEXT,
      default_to   TEXT,
      retired_at   TEXT,
      created_at   TEXT NOT NULL)"
   ;; parts and jobs; a pair of shoes, or another thing itself, is one part of its gear. base_km is in the row's
   ;; unit. A replaced part, or a job done, ends its row (ended_at) and starts a new one. item:
   ;; coach.gear/items, or null for one with a name of the athlete's. low/high: the athlete's own range.
   ;; started_at/ended_at: local date and time, as activities have them
   "CREATE TABLE IF NOT EXISTS gear_parts (
      id         INTEGER PRIMARY KEY AUTOINCREMENT,
      gear_id    INTEGER NOT NULL,
      item       TEXT,
      name       TEXT,
      model      TEXT,
      job        INTEGER NOT NULL DEFAULT 0,
      unit       TEXT NOT NULL DEFAULT 'km',
      low        REAL,
      high       REAL,
      base_km    REAL NOT NULL DEFAULT 0,
      started_at TEXT NOT NULL,
      last_check REAL,
      ended_at   TEXT,
      worn       INTEGER NOT NULL DEFAULT 0)"
   "CREATE INDEX IF NOT EXISTS gear_parts_gear ON gear_parts(gear_id)"
   ;; the gear of an activity; gear_id null: the athlete said none
   "CREATE TABLE IF NOT EXISTS activity_gear (
      activity_id INTEGER PRIMARY KEY,
      gear_id     INTEGER,
      by_hand     INTEGER NOT NULL DEFAULT 0)"
   "CREATE INDEX IF NOT EXISTS activity_gear_gear ON activity_gear(gear_id)"
   ;; other things (gear of kind other) an activity was done with, any number; used 0: the athlete said it wasn't
   "CREATE TABLE IF NOT EXISTS activity_things (
      activity_id INTEGER NOT NULL,
      gear_id     INTEGER NOT NULL,
      used        INTEGER NOT NULL DEFAULT 1,
      PRIMARY KEY (activity_id, gear_id))"
   "CREATE INDEX IF NOT EXISTS activity_things_gear ON activity_things(gear_id)"
   ;; strength programs (coach.strength-data): one is active; writing, proposed or failed is the one open proposal, a
   ;; change of the program `change_of` or a new one. sessions: {A: [entry], B: [entry]} (coach.strength)
   "CREATE TABLE IF NOT EXISTS strength_programs (
      id           INTEGER PRIMARY KEY AUTOINCREMENT,
      status       TEXT NOT NULL,
      change_of    INTEGER,
      equipment    TEXT NOT NULL,
      sessions     TEXT,
      start_monday TEXT,
      weeks        INTEGER,
      goal_date    TEXT,
      goal_name    TEXT,
      note         TEXT,
      reply        TEXT,
      error        TEXT,
      model        TEXT,
      created_at   TEXT NOT NULL,
      updated_at   TEXT NOT NULL)"
   ;; what the athlete wrote down of a strength session; the id is made on the phone, so sending it twice is one log
   "CREATE TABLE IF NOT EXISTS strength_logs (
      id         TEXT PRIMARY KEY,
      date       TEXT NOT NULL,
      program_id INTEGER,
      session    TEXT,
      workout_id INTEGER,
      exercises  TEXT NOT NULL,
      created_at TEXT NOT NULL,
      updated_at TEXT NOT NULL)"
   "CREATE INDEX IF NOT EXISTS strength_logs_date ON strength_logs(date)"
   ;; the athlete's choices for the stretching routines, one row of JSON (coach.stretching/clean)
   "CREATE TABLE IF NOT EXISTS stretch_prefs (
      id         INTEGER PRIMARY KEY CHECK (id = 1),
      prefs      TEXT NOT NULL,
      updated_at TEXT NOT NULL)"])

(def ^:private peaks-ddl
  "The shared peaks database (coach.peaks): the same for every athlete of an install; what an athlete
  bagged is in their own database (`summits`)."
  [;; peak bagging (coach.peaks): `peaks` are the summits of the prominence dataset, named from swisstopo or
   ;; OpenStreetMap (the `listed` columns are unused: peak lists were removed); `osm_peaks` per 0.25° tile and
   ;; `official_peaks` are those name sources, `peak_links` says which summit an OSM peak is
   "CREATE TABLE IF NOT EXISTS peak_tiles (
      tile       TEXT PRIMARY KEY,
      peaks      INTEGER NOT NULL,
      fetched_at TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS osm_peaks (
      osm_id         INTEGER PRIMARY KEY,
      name           TEXT,
      ele            REAL,
      lat            REAL NOT NULL,
      lon            REAL NOT NULL,
      prominence     REAL,
      prominence_src TEXT,
      listed         INTEGER NOT NULL DEFAULT 0,
      tags           TEXT,
      fetched_at     TEXT NOT NULL)"
   "CREATE INDEX IF NOT EXISTS osm_peaks_pos ON osm_peaks(lat, lon)"
   ;; id: made from the position for a dataset summit (summits/dataset-peak-id); ele: the best height known,
   ;; ele_dem: the dataset's own
   "CREATE TABLE IF NOT EXISTS peaks (
      id         INTEGER PRIMARY KEY,
      lat        REAL NOT NULL,
      lon        REAL NOT NULL,
      ele_dem    REAL,
      ele        REAL,
      prominence REAL,
      name       TEXT,
      name_src   TEXT,
      listed     INTEGER NOT NULL DEFAULT 0)"
   "CREATE INDEX IF NOT EXISTS peaks_pos ON peaks(lat, lon)"
   "CREATE INDEX IF NOT EXISTS peaks_prominence ON peaks(prominence)"
   ;; the 10° blocks of the dataset already loaded into `peaks`
   "CREATE TABLE IF NOT EXISTS dataset_blocks (
      block      TEXT PRIMARY KEY,
      rows       INTEGER NOT NULL,
      fetched_at TEXT NOT NULL)"
   "CREATE TABLE IF NOT EXISTS official_peaks (
      id   INTEGER PRIMARY KEY,
      lat  REAL NOT NULL,
      lon  REAL NOT NULL,
      ele  REAL,
      name TEXT NOT NULL)"
   ;; names on the map for the climbs and routes an athlete repeats (coach.map-names), per 0.25° tile
   "CREATE TABLE IF NOT EXISTS map_names (
      id   TEXT PRIMARY KEY,
      tile TEXT NOT NULL,
      kind TEXT NOT NULL,
      name TEXT NOT NULL,
      lat  REAL NOT NULL,
      lon  REAL NOT NULL,
      ele  REAL)"
   "CREATE INDEX IF NOT EXISTS map_names_pos ON map_names(lat, lon)"
   "CREATE TABLE IF NOT EXISTS map_name_tiles (
      tile          TEXT PRIMARY KEY,
      query_version INTEGER NOT NULL,
      fetched_at    TEXT NOT NULL)"
   "CREATE INDEX IF NOT EXISTS official_peaks_pos ON official_peaks(lat, lon)"
   "CREATE TABLE IF NOT EXISTS peak_links (
      donor_id INTEGER PRIMARY KEY,
      peak_id  INTEGER NOT NULL)"
   ;; a 1° square somebody asked to download ("46,7": its south-west corner), added by any athlete or by default
   "CREATE TABLE IF NOT EXISTS peak_squares (
      square   TEXT PRIMARY KEY,
      added_at TEXT NOT NULL,
      message  TEXT)"
   "CREATE TABLE IF NOT EXISTS meta (
      k TEXT PRIMARY KEY,
      v TEXT)"])

(def ^:private data-fixes
  ;; Garmin reports -1/-2 stress for "not enough data"; rows stored before
  ;; the normaliser filtered them.
  ["UPDATE daily_wellness SET avg_stress = NULL WHERE avg_stress < 0"
   ;; one current season plan: older finished drafts (made before backups existed) become backups
   "UPDATE season_plans SET status = 'archived', archived_at = updated_at, archived_reason = 'redraft'
    WHERE status = 'ready' AND id < (SELECT max(id) FROM season_plans WHERE status = 'ready')"
   ;; nights stored before blood oxygen had its own columns
   "UPDATE daily_wellness SET spo2_avg = json_extract(raw, '$.sleep.avg_spo2_percent'),
           spo2_low = json_extract(raw, '$.sleep.lowest_spo2_percent')
    WHERE spo2_avg IS NULL AND json_extract(raw, '$.sleep.avg_spo2_percent') IS NOT NULL"])

(def ^:private added-columns
  "Columns added after a table was first created: [table column type]."
  [;; unused: the thumbnail of a track, which nothing draws any more; older rows still hold one
   ["activity_metrics" "route" "TEXT"]
   ["season_plans" "archived_at" "TEXT"]
   ["season_plans" "archived_reason" "TEXT"]
   ["plan_proposals" "kind" "TEXT NOT NULL DEFAULT 'week'"]
   ["plan_proposals" "scope_end" "TEXT"]
   ["plan_proposals" "signals" "TEXT"]
   ["proposal_items" "op" "TEXT NOT NULL DEFAULT 'add'"]
   ["proposal_items" "target_id" "INTEGER"]
   ["proposal_items" "prev" "TEXT"]
   ["api_calls" "error_type" "TEXT"]
   ["api_calls" "batch" "INTEGER NOT NULL DEFAULT 0"]
   ["plan_proposals" "delivery" "TEXT"]
   ["season_plans" "delivery" "TEXT"]
   ;; "How did it go?" dismissed without an answer (not asked again)
   ["activity_feedback" "skipped" "INTEGER NOT NULL DEFAULT 0"]
   ;; what the athlete ate and drank during a long session (JSON ids of coach.fuel) and how the stomach was:
   ;; good | so-so | bad
   ["activity_feedback" "fuel_items" "TEXT"]
   ["activity_feedback" "stomach" "TEXT"]
   ;; our own Garmin-style training load (coach.epoc), for rides Garmin never saw
   ["activity_metrics" "load_est" "REAL"]
   ["activity_metrics" "load_method" "TEXT"]
   ;; a session's purpose and its structure (coach.workout), JSON blocks
   ["planned_workouts" "goal" "TEXT"]
   ["planned_workouts" "blocks" "TEXT"]
   ;; sent to a device by the athlete (coach.push): Garmin's library id, COROS's scheduled id and its date
   ["planned_workouts" "garmin_workout_id" "INTEGER"]
   ["planned_workouts" "garmin_sent_at" "TEXT"]
   ["planned_workouts" "coros_id_in_plan" "TEXT"]
   ["planned_workouts" "coros_date" "TEXT"]
   ["planned_workouts" "coros_sent_at" "TEXT"]
   ;; planned climbing in metres, only in a mountain athlete's plan (`main-sport/sports`, :climbing?)
   ["planned_workouts" "ascent_m" "INTEGER"]
   ["routes" "garmin_course_id" "INTEGER"]
   ["routes" "garmin_sent_at" "TEXT"]
   ["routes" "coros_sent_at" "TEXT"]
   ["routes" "explore" "INTEGER NOT NULL DEFAULT 0"]
   ["routes" "changed_at" "TEXT"]
   ["routes" "pathless" "TEXT"]
   ["proposal_items" "ascent_m" "INTEGER"]
   ["proposal_items" "goal" "TEXT"]
   ["proposal_items" "blocks" "TEXT"]
   ;; the heatmap's track: encoded polyline segments (coach.track), "[]" without GPS
   ["activity_metrics" "track" "TEXT"]
   ;; the coach.summits detector version that last looked at the activity (peak bagging)
   ["activity_metrics" "summits_checked" "INTEGER"]
   ;; the fastest distances and climbs in it (coach.efforts/best) as JSON, and the coach.repeats version and the
   ;; sport they and its climbs and routes were looked for with
   ["activity_metrics" "efforts" "TEXT"]
   ["activity_metrics" "efforts_checked" "INTEGER"]
   ["activity_metrics" "efforts_sport" "TEXT"]
   ;; what the map calls a climb or route (coach.naming's answer as JSON), and the naming/version that
   ;; asked; `name` is the athlete's own
   ["places" "map_name" "TEXT"]
   ["places" "map_version" "INTEGER"]
   ;; the cycle log's yes/no tags (mood, sex, discharge, other) as a JSON list
   ["cycle_log" "tags" "TEXT"]
   ;; the day she marked as the last bleeding day of a period
   ["cycle_log" "period_end" "INTEGER NOT NULL DEFAULT 0"]
   ;; breaths per minute and blood oxygen during sleep; watches without the sensors leave them empty
   ["daily_wellness" "resp_sleep" "REAL"]
   ["daily_wellness" "spo2_avg" "REAL"]
   ["daily_wellness" "spo2_low" "REAL"]])

(defn- ensure-column! [ds [table column type]]
  (let [cols (set (map :name (jdbc/execute! ds [(str "PRAGMA table_info(" table ")")]
                                            {:builder-fn rs/as-unqualified-lower-maps})))]
    (when-not (cols column)
      (jdbc/execute! ds [(str "ALTER TABLE " table " ADD COLUMN " column " " type)]))))

(defn- rename-summit-peak-column!
  "Bags were stored under the OSM id (`osm_id`), now under the peak's id (`peak_id`); coach.peaks moves the
  old ids over to the new ones."
  [ds]
  (let [cols (set (map :name (jdbc/execute! ds ["PRAGMA table_info(summits)"]
                                            {:builder-fn rs/as-unqualified-lower-maps})))]
    (when (and (cols "osm_id") (not (cols "peak_id")))
      (jdbc/execute! ds ["ALTER TABLE summits RENAME COLUMN osm_id TO peak_id"]))))

(defn migrate! [ds]
  (jdbc/execute! ds ["PRAGMA journal_mode=WAL"])
  (rename-summit-peak-column! ds)
  (doseq [stmt ddl] (jdbc/execute! ds [stmt]))
  (doseq [c added-columns] (ensure-column! ds c))
  (doseq [stmt data-fixes] (jdbc/execute! ds [stmt])))

(def ^:private peaks-added-columns
  [;; a summit nobody named: the nearest name around it and how far it is (m), shown as "near X"
   ["peaks" "near_name" "TEXT"]
   ["peaks" "near_m" "REAL"]
   ;; which Overpass query (coach.peaks/osm-query-version) fetched the tile; older ones are fetched again
   ["peak_tiles" "query_version" "INTEGER NOT NULL DEFAULT 1"]
   ;; the summit moved to the top of Mapterhorn's terrain (coach.terrain): nil where it stays; lat/lon stay
   ;; the dataset's (the id is made from them), snap_zoom is the zoom it was looked at
   ["peaks" "lat_snap" "REAL"]
   ["peaks" "lon_snap" "REAL"]
   ["peaks" "ele_snap" "REAL"]
   ["peaks" "snap_zoom" "INTEGER"]
   ;; track: some athlete's tracks cross the square (moved first); snapped_version: the coach.peaks/snap-version
   ;; its summits were moved with; snap_message: why that failed
   ["peak_squares" "track" "INTEGER NOT NULL DEFAULT 0"]
   ["peak_squares" "snapped_version" "INTEGER"]
   ["peak_squares" "snap_message" "TEXT"]])

(defn migrate-peaks! [ds]
  (jdbc/execute! ds ["PRAGMA journal_mode=WAL"])
  (doseq [stmt peaks-ddl] (jdbc/execute! ds [stmt]))
  (doseq [c peaks-added-columns] (ensure-column! ds c)))

(defn- now [] (str (java.time.Instant/now)))

(def ^:private keep-when-missing
  "Columns fetched on their own that may fail while the rest of the row arrives: a nil keeps what is stored."
  #{"resp_sleep"})

(defn- upsert-sql [table pk cols]
  (let [cs (map name cols)]
    (str "INSERT INTO " table " (" (str/join ", " cs) ") VALUES ("
         (str/join ", " (repeat (count cs) "?")) ") "
         "ON CONFLICT(" pk ") DO UPDATE SET "
         (str/join ", " (for [c cs :when (not= c pk)]
                          (if (keep-when-missing c)
                            (str c " = coalesce(excluded." c ", " table "." c ")")
                            (str c " = excluded." c)))))))

(defn- upsert! [ds table pk cols rows]
  (when (seq rows)
    (let [sql (upsert-sql table pk cols)
          ts  (now)]
      (jdbc/with-transaction [tx ds]
        (doseq [row rows]
          (jdbc/execute! tx (into [sql]
                                  (map (fn [c]
                                         (case c
                                           :raw        (json/write-str (:raw row))
                                           :fetched_at ts
                                           (get row c)))
                                       cols))))))))

(def activity-cols
  [:id :start_time_local :start_time_gmt :date :sport :name :distance_m :duration_s
   :moving_s :elev_gain_m :avg_hr :max_hr :calories :training_load :aerobic_te
   :raw :fetched_at])

(def wellness-cols
  [:date :rhr :hrv_avg :hrv_weekly_avg :hrv_status :sleep_score :sleep_s :deep_sleep_s
   :rem_sleep_s :readiness :readiness_level :avg_stress :body_battery_high
   :body_battery_low :steps :resp_sleep :spo2_avg :spo2_low :raw :fetched_at])

(defn upsert-activities! [ds rows] (upsert! ds "activities" "id" activity-cols rows))
(defn upsert-wellness!   [ds rows] (upsert! ds "daily_wellness" "date" wellness-cols rows))

(defn upsert-training-status! [ds rows] (upsert! ds "training_status" "date" [:date :raw :fetched_at] rows))
(defn upsert-race-predictions! [ds rows]
  (upsert! ds "race_predictions" "date" [:date :t5k :t10k :thalf :tmar :raw :fetched_at] rows))
(defn upsert-load-trend! [ds rows] (upsert! ds "load_trend" "date" [:date :acute :chronic :raw :fetched_at] rows))
(defn upsert-endurance! [ds rows] (upsert! ds "endurance_score" "date" [:date :score :raw :fetched_at] rows))
(defn upsert-sleep-need! [ds rows] (upsert! ds "sleep_need" "date" [:date :need_min :raw :fetched_at] rows))

(defn upsert-weigh-ins! [ds rows]
  (upsert! ds "weigh_ins" "date"
           [:date :weight_kg :body_fat :muscle_kg :water_pct :bone_kg :bmi :raw :fetched_at] rows))
(defn upsert-acclimation! [ds rows]
  (upsert! ds "acclimation" "date" [:date :heat_pct :altitude_m :raw :fetched_at] rows))
(defn upsert-exercise-sets! [ds rows]
  (upsert! ds "exercise_sets" "activity_id" [:activity_id :summary :raw :fetched_at] rows))

(defn save-laps! 
  "`laps` as read by coach.laps, `raw` as the source sent them; `asked` 0 when Garmin is still to be asked."
  [ds activity-id {:keys [laps raw asked] :or {asked 1}}]
  (upsert! ds "activity_laps" "activity_id" [:activity_id :laps :raw :asked :fetched_at]
           [{:activity_id activity-id :laps (json/write-str laps) :raw raw :asked asked}]))

(defn upsert-cycle-days! [ds rows]
  (upsert! ds "cycle_days" "date" [:date :cycle_day :phase :period :predicted :raw :fetched_at] rows))

(defn query [ds sqlvec]
  (jdbc/execute! ds sqlvec {:builder-fn rs/as-unqualified-lower-maps}))

(defn read-json
  "Parses JSON (a `raw` column, a state value) with keyword keys; nil for
  nil or invalid JSON."
  [s]
  (when s (try (json/read-str s :key-fn keyword) (catch Exception _ nil))))

(defn load-laps
  "The laps stored for an activity (coach.laps), nil when they weren't asked for yet."
  [ds activity-id]
  (read-json (:laps (first (query ds ["SELECT laps FROM activity_laps WHERE activity_id = ?" activity-id])))))

(defn laps-asked! "Garmin was asked for the laps, and the stored ones stay." [ds activity-id]
  (jdbc/execute! ds ["UPDATE activity_laps SET asked = 1 WHERE activity_id = ?" activity-id]))

(defn get-state [ds k]
  (:value (first (query ds ["SELECT value FROM sync_state WHERE key = ?" (name k)]))))

(defn state-json
  "A sync_state value stored as JSON, parsed (nil when absent or invalid)."
  [ds k]
  (read-json (get-state ds k)))

(defn set-state! [ds k v]
  (jdbc/execute! ds ["INSERT INTO sync_state (key, value) VALUES (?, ?)
                      ON CONFLICT(key) DO UPDATE SET value = excluded.value"
                     (name k) (str v)]))

;; ---------------------------------------------------------------------------
;; Streams (gzipped JSON)

(defn- gzip ^bytes [^String s]
  (let [bos (ByteArrayOutputStream.)]
    (with-open [gz (GZIPOutputStream. bos)]
      (.write gz (.getBytes s "UTF-8")))
    (.toByteArray bos)))

(defn- gunzip ^String [^bytes b]
  (with-open [gz (GZIPInputStream. (ByteArrayInputStream. b))]
    (String. (.readAllBytes gz) "UTF-8")))

(defn pack "Data as gzipped JSON, for a BLOB." ^bytes [x] (gzip (json/write-str x)))
(defn unpack "What `pack` packed, with keyword keys." [b] (some-> b gunzip (json/read-str :key-fn keyword)))

(defn save-stream!
  "Stores a stream, or a marker row (0 samples) with `error` so it isn't
  refetched on every sync."
  [ds activity-id stream error]
  (jdbc/execute! ds ["INSERT INTO activity_streams (activity_id, samples, data, error, fetched_at)
                      VALUES (?, ?, ?, ?, ?)
                      ON CONFLICT(activity_id) DO UPDATE SET samples = excluded.samples,
                        data = excluded.data, error = excluded.error, fetched_at = excluded.fetched_at"
                     activity-id (count (:t stream))
                     (when stream (gzip (json/write-str stream)))
                     error (now)]))

(defn load-stream [ds activity-id]
  (when-let [b (:data (first (jdbc/execute! ds ["SELECT data FROM activity_streams WHERE activity_id = ?" activity-id]
                                            {:builder-fn rs/as-unqualified-lower-maps})))]
    (json/read-str (gunzip b) :key-fn keyword)))

;; ---------------------------------------------------------------------------
;; Routes the athlete saved (coach.routes)

(defn save-route!
  "Stores a route ({:name :sport :pref :climbs :explore :pathless :closed :points :line :figures}); returns
  its id."
  [ds {:keys [name sport pref climbs explore pathless closed points line figures]}]
  (-> (jdbc/execute-one! ds ["INSERT INTO routes (name, sport, pref, flat, explore, closed, points, line, figures,
                                                  created_at, pathless)
                              VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id"
                             name sport pref climbs (if explore 1 0) (if closed 1 0) (json/write-str points)
                             (gzip (json/write-str line)) (json/write-str figures) (now)
                             (some-> pathless json/write-str)]
                         {:builder-fn rs/as-unqualified-lower-maps})
      :id))

(defn routes
  "The saved routes, or those with `id`, the newest first, with their lines."
  ([ds] (routes ds nil))
  ([ds id]
   (mapv (fn [r]
           (-> r
               (assoc :climbs (:flat r)) (dissoc :flat) (update :explore pos?) (update :closed pos?)
               (update :points json/read-str)
               (update :pathless #(some-> % (json/read-str :key-fn keyword)))
               (update :line (comp json/read-str gunzip))
               (update :figures #(json/read-str % :key-fn keyword))))
         (jdbc/execute! ds (if id ["SELECT * FROM routes WHERE id = ?" id] ["SELECT * FROM routes ORDER BY id DESC"])
                        {:builder-fn rs/as-unqualified-lower-maps}))))

(defn update-route!
  "Puts another way (as `save-route!`, without a name) in the place of the saved route `id`. Its link stays, without the
  pictures of the way it was. Returns whether the route is there."
  [ds id {:keys [sport pref climbs explore pathless closed points line figures]}]
  (jdbc/with-transaction [tx ds]
    (jdbc/execute! tx ["UPDATE shared_routes SET picture = NULL, backdrop = NULL WHERE route_id = ?" id])
    (pos? (::jdbc/update-count
           (jdbc/execute-one! tx ["UPDATE routes SET sport = ?, pref = ?, flat = ?, explore = ?, closed = ?, points = ?,
                                                     line = ?, figures = ?, changed_at = ?, pathless = ? WHERE id = ?"
                                  sport pref climbs (if explore 1 0) (if closed 1 0) (json/write-str points)
                                  (gzip (json/write-str line)) (json/write-str figures) (now)
                                  (some-> pathless json/write-str) id])))))

(defn rename-route! [ds id name] (jdbc/execute! ds ["UPDATE routes SET name = ? WHERE id = ?" name id]))
(defn mark-route-sent!
  "Keeps what was sent of a route: any of :garmin_course_id :garmin_sent_at :coros_sent_at."
  [ds id sent]
  (doseq [k [:garmin_course_id :garmin_sent_at :coros_sent_at] :when (contains? sent k)]
    (jdbc/execute! ds [(str "UPDATE routes SET " (name k) " = ? WHERE id = ?") (get sent k) id])))
(defn stop-sharing-route! [ds id] (jdbc/execute! ds ["DELETE FROM shared_routes WHERE route_id = ?" id]))
(defn delete-route!
  "Deletes the route and its link."
  [ds id]
  (stop-sharing-route! ds id)
  (jdbc/execute! ds ["DELETE FROM routes WHERE id = ?" id]))

(defn share-route!
  "Gives the route a link with `code`, or keeps the one it has. `picture` and `backdrop` (JPEG bytes) take the
  place of the earlier ones unless they are nil."
  [ds id code {:keys [picture backdrop]}]
  (jdbc/execute! ds ["INSERT INTO shared_routes (code, route_id, picture, backdrop, created_at)
                      SELECT ?, id, ?, ?, ? FROM routes WHERE id = ? -- none for a route deleted meanwhile
                      ON CONFLICT(route_id) DO UPDATE SET picture  = coalesce(excluded.picture, picture),
                                                          backdrop = coalesce(excluded.backdrop, backdrop)"
                     code picture backdrop (now) id]))

(defn new-route-pictures!
  "Puts pictures on the link of the route as it is since `changed-at`; without one nothing happens."
  [ds id changed-at {:keys [picture backdrop]}]
  (jdbc/execute! ds ["UPDATE shared_routes SET picture = ?, backdrop = ?
                      WHERE route_id = (SELECT id FROM routes WHERE id = ? AND changed_at = ?)"
                     picture backdrop id changed-at]))

(defn shared-codes "{route-id code} of the routes with a link." [ds]
  (into {} (map (juxt :route_id :code)) (query ds ["SELECT route_id, code FROM shared_routes"])))

(defn shared-route
  "The route behind a link, with its `:picture` and `:backdrop`; nil when there is none (any more)."
  [ds code]
  (when-let [{:keys [route_id] :as shared}
             (first (query ds ["SELECT route_id, picture, backdrop FROM shared_routes WHERE code = ?" code]))]
    (some-> (first (routes ds route_id)) (merge (select-keys shared [:picture :backdrop])))))

(defn save-intraday!
  "Stores one day's intraday series, including :raw so they can be recomputed."
  [ds {:keys [date] :as row}]
  (jdbc/execute! ds ["INSERT INTO daily_intraday (date, data, fetched_at) VALUES (?, ?, ?)
                      ON CONFLICT(date) DO UPDATE SET data = excluded.data, fetched_at = excluded.fetched_at"
                     date (gzip (json/write-str row)) (now)]))

(defn load-intraday
  "Intraday series for `date` without :raw, or nil if not synced."
  [ds date]
  (when-let [b (:data (first (jdbc/execute! ds ["SELECT data FROM daily_intraday WHERE date = ?" date]
                                            {:builder-fn rs/as-unqualified-lower-maps})))]
    (dissoc (json/read-str (gunzip b) :key-fn keyword) :raw)))

;; ---------------------------------------------------------------------------
;; Thresholds, VO2 max, metrics

(defn thresholds [ds]
  (query ds ["SELECT sport, kind, valid_from, value, source FROM thresholds ORDER BY valid_from"]))

(defn add-threshold! [ds {:keys [sport kind valid_from value source]}]
  (jdbc/execute! ds ["INSERT INTO thresholds (sport, kind, valid_from, value, source) VALUES (?, ?, ?, ?, ?)
                      ON CONFLICT(sport, kind, valid_from) DO UPDATE SET value = excluded.value,
                        source = excluded.source"
                     sport kind valid_from value source]))

(defn upsert-vo2max! [ds rows]
  (when (seq rows)
    (jdbc/with-transaction [tx ds]
      (doseq [{:keys [date sport value carried_forward]} rows]
        (jdbc/execute! tx ["INSERT INTO vo2max (date, sport, value, carried_forward) VALUES (?, ?, ?, ?)
                            ON CONFLICT(date, sport) DO UPDATE SET value = excluded.value,
                              carried_forward = excluded.carried_forward"
                           date sport value (if carried_forward 1 0)])))))

(def metric-cols
  [:activity_id :tss :tss_method :intensity :tss_per_hour :np :ngp_mps :vi :ef
   :decoupling :kj :hr_zones_s :peaks :inputs :track :load_est :load_method :computed_at])

(defn upsert-metrics! [ds rows]
  (when (seq rows)
    (let [sql (upsert-sql "activity_metrics" "activity_id" metric-cols)
          ts  (now)]
      (jdbc/with-transaction [tx ds]
        (doseq [row rows]
          (jdbc/execute! tx (into [sql]
                                  (map (fn [c]
                                         (case c
                                           (:hr_zones_s :peaks :inputs :track)
                                           (some-> (get row c) json/write-str)
                                           :computed_at ts
                                           (get row c)))
                                       metric-cols))))))))
