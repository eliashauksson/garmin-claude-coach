(ns coach.athlete
  "The athlete-specific document (athlete.md): read, save, delete and
  restore. Every save, delete and restore first backs up the current text;
  the newest `keep-backups` backups are kept in data/athlete-backups/."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [coach.i18n :as i18n]
            [coach.main-sport :as main-sport]
            [coach.paths :as paths])
  (:import (java.time Instant)))

(def ^:dynamic *doc-file*
  "Personal, so it lives in the data folder (not in git). nil: the default there."
  nil)
(def old-doc-file "Where the document used to be (project root); moved on first read." "athlete.md")
(def ^:dynamic *backup-dir* nil)
(def ^:dynamic *summary-file* nil)

(defn- doc-file [] (or *doc-file* (paths/data-file "athlete.md")))
(defn- backup-dir [] (or *backup-dir* (paths/data-file "athlete-backups")))
(defn- summary-file [] (or *summary-file* (paths/data-file "athlete-summary.json")))
(def keep-backups 3)

(defn- move-old-doc! []
  (let [old (io/file old-doc-file) f (io/file (doc-file))]
    (when (and (nil? *doc-file*) (.exists old) (not (.exists f)))
      (io/make-parents f)
      (.renameTo old f))))

(defn content
  "The document text, or nil when there is none."
  []
  (move-old-doc!)
  (let [f (io/file (doc-file))]
    (when (.exists f) (not-empty (str/trim (slurp f))))))

(defn sha [^String s]
  (when s
    (let [d (.digest (java.security.MessageDigest/getInstance "SHA-256") (.getBytes s "UTF-8"))]
      (apply str (map #(format "%02x" %) (take 8 d))))))

(defn- stored-summary
  "The overview's file: {:hash :overview :sports}, or nil. It can be one for an older text (`summary`)."
  []
  (let [f (io/file (summary-file))]
    (when (.exists f) (json/read-str (slurp f) :key-fn keyword))))

(defn summary
  "The stored overview map ({:race :race_date :ongoing :race_detail :sport :athlete
  :stats :focus}), if it was made for the current text."
  []
  (when-let [c (content)]
    (let [{:keys [hash overview]} (stored-summary)]
      (when (= hash (sha c)) overview))))

(defn sport
  "The athlete's main sport (a key of `main-sport/sports`). A new text has no overview until Claude has written one:
  the sport of the one before holds until then."
  []
  (or (main-sport/parse (get-in (stored-summary) [:overview :sport])) :running))

(defn- all-sports [] (mapv name (keys main-sport/sports)))

(defn sport-choice-current?
  "Whether the stored overview could choose its sport among all of today's. An older one may say running only because
  the athlete's sport wasn't on the list yet."
  []
  (let [{:keys [overview sports]} (stored-summary)]
    (or (not= "running" (:sport overview)) (= (all-sports) sports))))

(defn- save-summary!
  "Stores the `overview` for `text`, with the sports it could choose from. Without one the file stays: its hash no
  longer matches, so `summary` ignores it, but `sport` still reads it. Without a text it goes."
  [text overview]
  (let [f (io/file (summary-file))]
    (io/make-parents f)
    (cond
      (nil? text) (.delete f)
      (and (map? overview) (seq overview)) (spit f (json/write-str {:hash (sha text) :overview overview
                                                                   :sports (all-sports)})))))

;; ---------------------------------------------------------------------------
;; Backups: <timestamp>__<action>.md, newest first

(defn- backup-files []
  (let [d (io/file (backup-dir))]
    (->> (.listFiles d)
         (filter #(str/ends-with? (.getName %) ".md"))
         (sort-by #(.getName %) #(compare %2 %1)))))

(defn backups []
  (vec (for [f (backup-files)
             :let [[at action] (str/split (str/replace (.getName f) #"\.md$" "") #"__")]]
         {:id (.getName f) :at (str/replace at #"_" ":") :action action
          :chars (count (slurp f))})))

(defn- backup! [action]
  (when-let [c (content)]
    (let [at (str/replace (str (Instant/now)) #":" "_")
          f  (io/file (backup-dir) (str at "__" action ".md"))]
      (io/make-parents f)
      (spit f c)
      (doseq [old (drop keep-backups (backup-files))] (.delete old)))))

;; ---------------------------------------------------------------------------

(def max-chars "Longest document accepted (an upload can be any file)." 200000)

(defn save!
  "Replaces the document with `text` (backing up the old one) and stores
  the `overview` map for it (nil: Claude writes one in the background).
  `action` names the backup: \"edit\" (default) or \"upload\"."
  [text overview & [action]]
  (when (str/blank? text) (throw (ex-info (i18n/t "The athlete document can't be empty; delete it instead.") {})))
  (when (> (count text) max-chars)
    (throw (ex-info (i18n/t "The athlete document is too long (over {0} characters)." max-chars) {})))
  (when (str/includes? text "\u0000")
    (throw (ex-info (i18n/t "That doesn't look like a text file. Upload Markdown (.md) or plain text (.txt).") {})))
  (backup! (if (= "upload" action) "upload" "edit"))
  (spit (doc-file) (str (str/trim text) "\n"))
  (save-summary! (content) overview))

(defn delete! []
  (when-not (content) (throw (ex-info (i18n/t "There is no athlete document to delete.") {})))
  (backup! "delete")
  (.delete (io/file (doc-file)))
  (save-summary! nil nil))

(defn restore!
  "Puts backup `id` back as the document; the current one is backed up first."
  [id]
  (let [f (io/file (backup-dir) id)]
    (when-not (and (re-matches #"[\w.:-]+__\w+\.md" id) (.exists f))
      (throw (ex-info "Unknown backup" {:id id})))
    (let [text (slurp f)]
      (backup! "restore")
      (spit (doc-file) (str (str/trim text) "\n"))
      (save-summary! (content) nil))))

(defn save-summary-only!
  "Stores the `overview` made for `text` (default: the current one). One for a text that has changed meanwhile is
  dropped: it knows nothing of what was added."
  ([overview] (save-summary-only! overview (content)))
  ([overview text] (when (= text (content)) (save-summary! text overview))))

(defn status []
  {:exists  (boolean (content))
   :content (content)
   :summary (summary)
   :backups (backups)})

;; ---------------------------------------------------------------------------
;; What the code needs from the document, via its summary (Claude reads the
;; file and fills these in). Nothing personal is hard-coded.

(defn settings
  "Personal thresholds for the rule checks, from the summary. Keys:
  :easy_hr_max (AeT, top of Z2), :steady_hr (avg HR above which an easy run
  is too hard), :lt_hr, :hrv_low, :rhr_high (readiness, principles: Monitoring),
  :quality_max, :run_increase_pct, :long_run_max_min (coach.plan-rules),
  :aet_tested (1 when :easy_hr_max comes from the athlete's own test; missing
  means untested, which limits hard sessions).
  In a sport made of several these are those of running; :ride_easy_hr_max :ride_steady_hr :ride_lt_hr
  :ride_aet_tested are the bike's, :css_tested the swim's (`main-sport/part-settings`), and :long_course is 1 for
  a long race.
  Unknown values are left out, and their checks skipped."
  []
  (into {} (filter #(and (number? (val %)) (pos? (val %)))) (:settings (summary))))

(defn eating
  "How the athlete eats, from the summary: {:way :avoid :other :supplements :words_only}. When there is none for the
  current text, or it is from before the app asked, the last known one with :pending true. Nil without a document.
  `coach.eating/from-summary` makes it safe to use."
  []
  (when (content)
    (or (:eating (summary))
        (assoc (get-in (stored-summary) [:overview :eating]) :pending true))))

(defn clock->s
  "\"7:00:00\" / \"3:30\" (h:mm) -> seconds; nil for anything else."
  [s]
  (when (string? s)
    (when-let [[_ h m sec] (re-matches #"\s*(\d{1,2}):(\d{2})(?::(\d{2}))?\s*" s)]
      (+ (* 3600 (parse-long h)) (* 60 (parse-long m)) (if sec (parse-long sec) 0)))))

(def race-legs #{"5k" "10k" "half" "marathon"})

(defn race
  "The goal race from the summary: {:name :date :ongoing :goal_s :legs}; :date nil
  when not set, :ongoing true when the athlete trains without a date (never
  with one), :goal_s nil without a goal time, :legs [] unless the race is
  made of standard road distances (see coach.athlete-chat)."
  []
  (let [{:keys [race race_date ongoing race_goal race_legs]} (summary)
        date (when (and race_date (re-matches #"\d{4}-\d{2}-\d{2}" race_date)) race_date)]
    {:name    (not-empty race)
     :date    date
     :ongoing (and (nil? date) (true? ongoing))
     :goal_s  (clock->s race_goal)
     :legs    (vec (filter race-legs race_legs))}))
