(ns coach.interview-test
  "The first interview of an athlete without athlete.md: when it is used, what Claude gets and what the page gets back.
  Claude is never asked. All data is made up."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.api :as api]
            [coach.athlete :as athlete]
            [coach.athlete-chat :as athlete-chat]
            [coach.claude :as claude]
            [coach.db :as db]
            [coach.first-question :as first-question]
            [coach.i18n :as i18n]
            [coach.interview :as interview]
            [coach.season :as season]))

(def today "2027-01-14") ; a Thursday; the 12 whole weeks before begin on 2026-10-19

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-interview" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(def summary {:race "Sample Half" :race_date "2027-04-25" :ongoing false :race_legs ["half"] :sport "running"
              :stats [] :settings {:lt_hr 171 :aet_tested 0}})

(defn- with-chat
  "Calls (f send) with a temporary athlete, whose file is `doc` (nil: none). (send messages draft response) posts to the
  chat's route while Claude answers `response`, and returns {:status :body :request}, the request sent to Claude."
  [doc f]
  (let [dir (.toFile (java.nio.file.Files/createTempDirectory
                      "interview" (make-array java.nio.file.attribute.FileAttribute 0)))
        ds  (temp-ds)
        app (api/app ds)]
    (binding [athlete/*doc-file*     (str (io/file dir "athlete.md"))
              athlete/*backup-dir*   (str (io/file dir "backups"))
              athlete/*summary-file* (str (io/file dir "summary.json"))]
      (when doc (spit athlete/*doc-file* doc))
      (f (fn [messages draft response]
           (let [seen (atom nil)]
             (with-redefs [claude/api-key (constantly "key")
                           season/today   (constantly today)
                           claude/request (fn [opts] (reset! seen opts) {:response response :usage {:cost_chf 0.01}})]
               (let [r (app {:request-method :post :uri "/api/athlete/chat"
                             :body (io/input-stream (.getBytes (json/write-str {:messages messages :draft draft})
                                                               "UTF-8"))})]
                 {:status  (:status r)
                  :body    (json/read-str (:body r) :key-fn keyword)
                  :request (some-> @seen (update :messages vec))}))))))))

(def hello [{:role "user" :text "A half marathon"}])
(def talk {:reply "How long have you been running?" :suggestions ["A year" "Many years"] :edits [] :summary {}})

(deftest routing-test
  (testing "without a file: the interview"
    (with-chat nil
      (fn [send]
        (let [{:keys [status body request]} (send hello nil talk)]
          (is (= 200 status))
          (is (= {:reply "How long have you been running?" :suggestions ["A year" "Many years"] :proposal nil
                  :usage {:cost_chf 0.01}}
                 body))
          (is (= (str athlete-chat/system-intro interview/instructions) (:system request)))
          (is (= interview/schema (:schema request)))
          (is (= [:athlete_chat true] ((juxt :task :cache?) request)))
          (is (str/includes? (:knowledge request) "(no athlete.md yet)"))
          (is (every? #(str/includes? (:knowledge request) %) ["\n## RUNNING" "\n## CYCLING"
                                                                 "\n## MOUNTAIN SPORTS" "\n## SWIMMING"
                                                                 "\n## TRIATHLON / DUATHLON"])
              "the rules of every sport it can turn out to be")))))
  (testing "with a file: the chat as it was, and a draft is ignored"
    (with-chat "# Athlete\nLTHR 170\n"
      (fn [send]
        (let [{:keys [status body request]}
              (send hello "# Athlete\nLTHR 999" {:reply "Done." :edits [{:old_text "LTHR 170" :new_text "LTHR 172"}]
                                                 :summary summary})]
          (is (= 200 status))
          (is (= #{:reply :proposal :usage} (set (keys body))))
          (is (= "# Athlete\nLTHR 172" (get-in body [:proposal :content])))
          (is (= {:knowledge (claude/knowledge "# Athlete\nLTHR 170") :system athlete-chat/system-intro :cache? true
                  :messages  [[:user "A half marathon"]] :schema athlete-chat/schema :task :athlete_chat}
                 request)))))))

(deftest draft-test
  (with-chat nil
    (fn [send]
      (let [whole   "# Athlete\n\n## Constraints\n5 hours a week\n"
            propose {:reply "Here is your file." :suggestions [] :summary summary
                     :edits [{:old_text "" :new_text whole}]}
            {proposal :proposal} (:body (send hello nil propose))]
        (is (= whole (:content proposal)))
        (is (= summary (:summary proposal)) "the overview that is saved with it")
        (testing "Claude's next edits change the draft, which it has as the file"
          (let [{:keys [body request]}
                (send (into hello [{:role "assistant" :text "Here is your file."} {:role "user" :text "4 hours"}])
                      (:content proposal)
                      {:reply "Changed." :suggestions [] :summary summary
                       :edits [{:old_text "5 hours" :new_text "4 hours"}]})]
            (is (= "# Athlete\n\n## Constraints\n4 hours a week\n" (get-in body [:proposal :content])))
            (is (str/includes? (:knowledge request) whole))
            (is (str/ends-with? (:system request) interview/draft-instructions))))
        (testing "nothing is saved"
          (is (nil? (athlete/content)))
          (is (nil? (athlete/summary)))
          (is (= [] (athlete/backups))))
        (testing "a draft may be as long as a file, not longer"
          (is (= 200 (:status (send hello (apply str (repeat athlete/max-chars "x")) talk))))
          (let [{:keys [status request]} (send hello (apply str (repeat (inc athlete/max-chars) "x")) talk)]
            (is (= [400 nil] [status request]) "Claude isn't asked"))
          (is (= :draft-too-long
                 (try (interview/chat nil hello (apply str (repeat (inc athlete/max-chars) "x")))
                      (catch clojure.lang.ExceptionInfo e (:type (ex-data e)))))))))))

(deftest suggestions-test
  (is (some #{"suggestions"} (get interview/schema "required")))
  (is (not (contains? (get athlete-chat/schema "properties") "suggestions")))
  (with-chat nil
    (fn [send]
      (let [suggested #(get-in (send hello nil (assoc talk :suggestions %)) [:body :suggestions])]
        (is (= ["a" "b" "c" "d"] (suggested ["a" "b" "c" "d" "e"])))
        (is (= ["a" "b"] (suggested ["a" " " "a" "b"])) "each is a button of its own")
        (is (= [] (suggested [])))))))

(deftest first-messages-test
  (doseq [lang i18n/language-ids]
    (with-chat nil
      (fn [send]
        (try
          (reset! i18n/lang lang)
          (let [messages (into hello [{:role "assistant" :text "Since when?"} {:role "user" :text "2024"}])
                [[role0 data] [role1 asked] & more] (get-in (send messages nil talk) [:request :messages])]
            (is (= [:user (str "A new athlete opens the chat. Today is " today ". `recorded` as JSON:\n{}")]
                   [role0 data]) lang)
            (is (= [:assistant (i18n/translate lang first-question/question [])] [role1 asked]) lang)
            (is (= [[:user "A half marathon"] [:assistant "Since when?"] [:user "2024"]] more) lang))
          (finally (reset! i18n/lang "en")))))))

(deftest instructions-test
  (is (not (str/includes? athlete-chat/system-intro "If there is no athlete.md yet")))
  (testing "the headings, in order"
    (is (re-find (re-pattern (str "(?s)" (str/join ".*" ["# Athlete" "## Profile" "## Goal" "## Constraints"
                                                         "## Preferences" "## Thresholds & zones" "## Baselines"
                                                         "## Overrides & specifics" "## Proposed macro"])))
                 interview/instructions)))
  (doseq [s ["one of: running, cycling, swimming, triathlon, duathlon, mountaineering, ski touring, trekking, hiking."
             "A swimmer or triathlete: also the length of their pool" "A triathlete or duathlete: also whether they have"
             "no Markdown" "Always ask for the age" "`recorded_since`" "Ongoing training, no race date"]]
    (is (str/includes? interview/instructions s) s)))

;; ---------------------------------------------------------------------------
;; What was recorded

(defn- activity [id date sport more]
  (merge {:id id :date date :start_time_local (str date "T07:00:00") :sport sport :name "Secret Valley loop"
          :moving_s 3600 :duration_s 3600 :raw {}}
         more))

(defn- nights
  "`n` nights up to `today` with a resting heart rate and HRV."
  [n]
  (for [i (range n)]
    {:date (season/add-days today (- i)) :rhr (if (even? i) 50 52) :hrv_avg (if (even? i) 50.0 60.0) :raw {}}))

(defn- recorded [acts wellness & [state]]
  (let [ds (temp-ds)]
    (doseq [[k v] state] (db/set-state! ds k v))
    (when (seq acts)
      (db/upsert-activities! ds (map #(dissoc % :unscored) acts))
      (db/upsert-metrics! ds (for [a acts :when (not (:unscored a))]
                             {:activity_id (:id a) :tss 50.0 :tss_method "hrTSS"})))
    (when (seq wellness) (db/upsert-wellness! ds wellness))
    (db/add-threshold! ds {:sport "all" :kind "lthr" :valid_from "2026-01-01" :value 171.0 :source "garmin"})
    (interview/recorded ds today)))

(deftest recorded-weeks-test
  (let [r     (recorded [(activity 1 "2026-05-01" "running" {})
                         (activity 2 "2026-10-18" "running" {}) ; the Sunday before the 12 weeks
                         (activity 3 "2026-10-19" "running" {:elev_gain_m 100})
                         (activity 4 "2026-10-20" "cycling" {:moving_s 7200})
                         (activity 8 "2026-10-21" "lap_swimming" {:moving_s 2400 :duration_s 2700 :distance_m 2000.0})
                         (activity 5 "2026-10-24" "mountaineering" {:moving_s 7200 :duration_s 18000 :elev_gain_m 1200})
                         (activity 6 "2027-01-10" "backcountry_skiing" {:duration_s 10800 :elev_gain_m 900})
                         (activity 7 "2027-01-13" "running" {})] ; this week
                        [])
        weeks (:last_12_weeks r)]
    (is (= "2026-05-01" (:recorded_since r)))
    (is (= [12 "2026-10-19" "2027-01-04"] [(count weeks) (:monday (first weeks)) (:monday (last weeks))]))
    (is (= {:runs 1 :run_min 60 :rides 1 :ride_min 120 :mountain_sessions 1 :mountain_min 360 :ascent_m 1300
            :swims 1 :swim_min 45 :swim_km 2.0 :tss 200}
           (select-keys (first weeks)
                        [:runs :run_min :rides :ride_min :mountain_sessions :mountain_min :ascent_m :swims :swim_min
                         :swim_km :tss])))
    (is (= {:runs 0 :mountain_min 180 :ascent_m 900} (select-keys (last weeks) [:runs :mountain_min :ascent_m])))
    (is (= [0 0 0] ((juxt :runs :rides :mountain_min) (second weeks))) "a week without training is one")
    (is (not-any? #(contains? % :easy_pct) weeks))
    (is (= #{:ctl :atl :tsb} (set (keys (:load_today r)))))
    (is (every? int? (vals (:load_today r))))
    (is (= {:bpm 171 :source "garmin"} (:lthr r)))
    (testing "what isn't known is left out"
      (is (= #{:recorded_since :last_12_weeks :load_today :lthr} (set (keys r))))
      (is (not (str/includes? (json/write-str r) "null"))))
    (testing "no names"
      (is (not (str/includes? (json/write-str r) "Secret"))))))

(deftest recorded-while-the-history-loads-test
  (let [{:keys [last_12_weeks load_today]}
        (recorded [(activity 1 "2026-10-19" "running" {:unscored true}) (activity 2 "2026-10-27" "running" {})] [])]
    (is (= [[60 nil] [60 50]] (map (juxt :run_min :tss) (take 2 last_12_weeks))) "a load not worked out isn't 0")
    (is (nil? load_today))))

(deftest recorded-after-a-first-sync-test
  (testing "only whole weeks since the first day with data"
    (let [r (recorded [(activity 1 "2026-12-23" "running" {}) (activity 2 "2026-12-28" "running" {})] [])]
      (is (= "2026-12-23" (:recorded_since r)))
      (is (= ["2026-12-28" "2027-01-04"] (map :monday (:last_12_weeks r))))))
  (testing "a night before the first activity counts, and data from a Monday on is a whole week"
    (let [r (recorded [(activity 1 "2027-01-05" "running" {})] [{:date "2026-12-21" :rhr 50 :raw {}}])]
      (is (= ["2026-12-21" "2026-12-21"] [(:recorded_since r) (:monday (first (:last_12_weeks r)))]))))
  (testing "old COROS rides before the days loaded from Garmin: those weeks are unknown, not without runs"
    (let [acts  [(activity 1 "2020-06-01" "cycling" {}) (activity 2 "2026-12-23" "running" {})]
          since #(:recorded_since (recorded acts [] %))]
      (is (= "2026-12-16" (since {:backfill_before "2026-12-16" :history_complete "false"})))
      (is (= "2020-06-01" (since {:backfill_before "2026-12-16" :history_complete "true"})) "all of it is loaded")
      (is (= "2020-06-01" (since {})) "only COROS")
      (is (= "2026-12-23" (:recorded_since (recorded [(activity 2 "2026-12-23" "running" {})] []
                                                     {:backfill_before "2026-12-16" :history_complete "false"})))
          "never before the first data")))
  (testing "no whole week yet"
    (is (= #{:recorded_since :load_today :lthr}
           (set (keys (recorded [(activity 1 "2027-01-12" "running" {})] [])))))))

(deftest recorded-nights-test
  (testing "from 14 nights on"
    (is (= {:resting_hr 51 :hrv_range [50 60]} (select-keys (recorded [] (nights 14)) [:resting_hr :hrv_range])))
    (is (= #{:recorded_since :lthr :last_12_weeks} (set (keys (recorded [] (nights 13)))))))
  (testing "of the last 28, each value for itself"
    (let [r (recorded [] (map-indexed (fn [i n] (cond-> n (< i 20) (assoc :hrv_avg nil))) (nights 40)))]
      (is (= [51 nil] ((juxt :resting_hr :hrv_range) r))))))

(deftest recorded-without-data-test
  (is (= {} (recorded [] []))))
