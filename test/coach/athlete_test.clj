(ns coach.athlete-test
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.athlete :as athlete]
            [coach.athlete-chat :as chat]
            [coach.claude :as claude]
            [coach.test-helpers :as helpers]))

(defn- temp-dir []
  (str (java.nio.file.Files/createTempDirectory "athlete" (make-array java.nio.file.attribute.FileAttribute 0))))

(defmacro with-temp [& body]
  `(let [d# (temp-dir)]
     (binding [athlete/*doc-file*     (str d# "/athlete.md")
               athlete/*backup-dir*   (str d# "/backups")
               athlete/*summary-file* (str d# "/summary.json")]
       (spit athlete/*doc-file* "# Athlete\nLTHR 170\n")
       ~@body)))

(deftest save-backup-delete-restore-test
  (with-temp
    (testing "save keeps a backup and the summary for the new text"
      (athlete/save! "# Athlete\nLTHR 172" {:race "City Marathon" :stats [{:label "LTHR" :value "172 bpm"}]})
      (is (= "# Athlete\nLTHR 172" (athlete/content)))
      (is (= {:race "City Marathon" :stats [{:label "LTHR" :value "172 bpm"}]} (athlete/summary)))
      (is (= ["edit"] (map :action (athlete/backups)))))
    (testing "only the newest 3 backups stay"
      (doseq [n [177 178 179]]
        (Thread/sleep 5)
        (athlete/save! (str "# Athlete\nLTHR " n) nil))
      (is (= 3 (count (athlete/backups))))
      (is (= "# Athlete\nLTHR 178" (slurp (io/file athlete/*backup-dir* (:id (first (athlete/backups))))))))
    (testing "a summary for older text isn't shown"
      (is (nil? (athlete/summary))))
    (testing "delete backs up, then restore brings it back"
      (Thread/sleep 5)
      (athlete/delete!)
      (is (nil? (athlete/content)))
      (is (= "delete" (:action (first (athlete/backups)))))
      (athlete/restore! (:id (first (athlete/backups))))
      (is (= "# Athlete\nLTHR 179" (athlete/content))))
    (testing "bad input"
      (is (thrown? clojure.lang.ExceptionInfo (athlete/save! "  " nil)))
      (is (thrown? clojure.lang.ExceptionInfo (athlete/restore! "../athlete.md"))))))

(deftest apply-edits-test
  (let [doc "## A1\nLTHR 170\n## A3\nT 165-172\n"]
    (is (= "## A1\nLTHR 172\n## A3\nT 167-174\n"
           (chat/apply-edits doc [{:old_text "LTHR 170" :new_text "LTHR 172"}
                                  {:old_text "T 165-172" :new_text "T 167-174"}])))
    (testing "an empty old_text writes the whole file"
      (is (= "new" (chat/apply-edits nil [{:old_text "" :new_text "new"}]))))
    (testing "no match or several matches is an error"
      (is (thrown? clojure.lang.ExceptionInfo (chat/apply-edits doc [{:old_text "LTHR 999" :new_text "x"}])))
      (is (thrown? clojure.lang.ExceptionInfo (chat/apply-edits doc [{:old_text "## A" :new_text "x"}]))))))

(deftest aet-tested-setting-test
  (with-temp
    (athlete/save-summary-only! {:race "x" :settings {:aet_tested 1 :lt_hr 170}})
    (is (= {:aet_tested 1 :lt_hr 170} (athlete/settings)))
    (testing "0 means untested, like a missing value"
      (athlete/save-summary-only! {:race "x" :settings {:aet_tested 0 :lt_hr 170}})
      (is (= {:lt_hr 170} (athlete/settings))))))

(deftest sport-test
  (with-temp
    (is (= :running (athlete/sport)) "never known")
    (athlete/save-summary-only! {:race "x" :sport "running"})
    (is (= :running (athlete/sport)))
    (athlete/save-summary-only! {:race "x" :sport "cycling"})
    (is (= :cycling (athlete/sport)))
    (athlete/save-summary-only! {:race "x" :sport "mountain"})
    (is (= :mountain (athlete/sport)))
    (athlete/save-summary-only! {:race "x" :sport "swimming"})
    (is (= :swimming (athlete/sport)))
    (athlete/save-summary-only! {:race "x" :sport "cycling"})
    (testing "the last known sport holds until the new text has its overview"
      (athlete/save! "# Athlete\nLTHR 171" nil)
      (is (nil? (athlete/summary)))
      (is (= :cycling (athlete/sport)))
      (athlete/save! "# Athlete\nLTHR 172" nil "upload")
      (is (= :cycling (athlete/sport)) "after a second change too")
      (Thread/sleep 5)
      (athlete/restore! (:id (first (athlete/backups))))
      (is (= :cycling (athlete/sport)) "and after a restore")
      (spit athlete/*doc-file* "# Edited outside the app")
      (is (= :cycling (athlete/sport))))
    (testing "a new overview with another sport changes it, one from before the sport was in it means running"
      (athlete/save-summary-only! {:race "x" :sport "running"})
      (is (= :running (athlete/sport)))
      (athlete/save-summary-only! {:race "x"})
      (is (= [{:race "x"} :running] [(athlete/summary) (athlete/sport)])))
    (testing "deleting the document forgets it"
      (athlete/save-summary-only! {:race "x" :sport "cycling"})
      (athlete/delete!)
      (is (= :running (athlete/sport))))))

(deftest sports-of-the-overview-test
  (is (= ["running" "cycling" "mountain" "swimming" "triathlon" "duathlon"]
         (get-in chat/schema ["properties" "summary" "properties" "sport" "enum"])))
  (doseq [s ["\"mountain\" is mountaineering, ski touring,\n  skimo, trekking and hiking" "trail running is \"running\""
             "the first day of a goal over several days" "mountain: one mountain day"
             "\"swimming\" is swimming in a pool or in open water" "\"triathlon\" is swim, bike and\n  run"
             "\"duathlon\" is run, bike, run" "nor does a triathlon or duathlon they once did"
             "The next six are only for \"triathlon\" and \"duathlon\", 0 for every other sport" "swimmer: one swim"
             "only when they were tested in the water, else 0" "1 only when the file gives a CSS from the"
             "swimmer: swimming-time" "CSS / 1:45 per 100 m"]]
    (is (str/includes? chat/system-intro s) s)))

(deftest ongoing-test
  (is (some #{"ongoing"} (get-in chat/schema ["properties" "summary" "required"])))
  (is (= {"type" "boolean"} (get-in chat/schema ["properties" "summary" "properties" "ongoing"])))
  (is (str/includes? chat/system-intro "- `ongoing`: true only when"))
  (with-temp
    (doseq [[overview expected] [[{:race_date "" :ongoing true} [nil true]]
                                 [{:race_date "2027-04-11" :ongoing true} ["2027-04-11" false]]
                                 [{:race_date "" :ongoing false} [nil false]]
                                 [{:race_date ""} [nil false]]]]
      (athlete/save-summary-only! overview)
      (is (= expected ((juxt :date :ongoing) (athlete/race))) overview))))

(deftest ensure-summary-test
  (with-temp
    (let [requests (atom 0)
          fresh    {:race "City Marathon" :race_legs [] :sport "running" :ongoing false
                    :settings {:lt_hr 170 :aet_tested 0}}
          ;; the job runs in the background: wait until it is done
          ensure!  (fn []
                     (chat/ensure-summary!)
                     (helpers/until #(not (:running @chat/summary-job)))
                     @requests)]
      (reset! chat/summary-job {:running false :failed nil})
      (with-redefs [claude/knowledge       (constantly "K")
                    claude/translate-soon! (fn [& _])
                    claude/request         (fn [_] (swap! requests inc) {:response {:summary fresh} :usage {}})]
        (testing "a summary that says whether the AeT is tested is kept, also when it says no"
          (athlete/save-summary-only! fresh)
          (is (= 0 (ensure!))))
        (testing "one from before that is rewritten, once"
          (athlete/save-summary-only! (update fresh :settings dissoc :aet_tested))
          (is (= 1 (ensure!)))
          (is (= 0 (get-in (athlete/summary) [:settings :aet_tested])))
          (is (= 1 (ensure!))))
        (testing "so is one without race legs or settings"
          (athlete/save-summary-only! (dissoc fresh :race_legs))
          (is (= 2 (ensure!)))
          (athlete/save-summary-only! (dissoc fresh :settings))
          (is (= 3 (ensure!))))
        (testing "and one without the sport, once"
          (athlete/save-summary-only! (dissoc fresh :sport))
          (is (= 4 (ensure!)))
          (is (= "running" (:sport (athlete/summary))))
          (is (= 4 (ensure!))))
        (testing "and one that says running from before a sport was added to the list, once; not a cyclist's"
          (doseq [[sport requests] [["cycling" 4] ["running" 5]]]
            (athlete/save-summary-only! (assoc fresh :sport sport))
            (let [f (#'athlete/summary-file)]
              (spit f (json/write-str (dissoc (json/read-str (slurp f)) "sports"))))
            (is (= requests (ensure!)) sport)
            (is (= requests (ensure!)) sport)))
        (testing "one that doesn't say how they eat: only when the eating suggestions ask for it"
          (athlete/save-summary-only! (assoc fresh :sport "cycling"))
          (is (= 5 (ensure!)))
          (with-redefs [claude/request (fn [_] (swap! requests inc)
                                         {:response {:summary (assoc fresh :sport "cycling" :eating {:way "vegan"})}
                                          :usage {}})]
            (is (= {:pending true} (athlete/eating)))
            (dotimes [_ 2]
              (chat/ensure-summary! :eating)
              (helpers/until #(not (:running @chat/summary-job))))
            (is (= 6 @requests) "once")
            (is (= {:way "vegan"} (athlete/eating))))
          (testing "after an edit the last known holds, marked as such"
            (athlete/save! "# Me, now with diabetes" nil)
            (is (= {:way "vegan" :pending true} (athlete/eating))))
          (testing "an answer for the text before an edit doesn't pass for the new one"
            (with-redefs [claude/request (fn [_] (athlete/save! "# Me, now with a nut allergy" nil)
                                           {:response {:summary (assoc fresh :eating {:way "keto"})} :usage {}})]
              (chat/summarise!)
              (is (nil? (athlete/summary)))
              (is (= {:way "vegan" :pending true} (athlete/eating)))))
          (athlete/save-summary-only! fresh)
          (reset! requests 5))
        (testing "one that doesn't say whether the athlete trains without a race is kept with a date, rewritten without"
          (athlete/save-summary-only! (assoc (dissoc fresh :ongoing) :race_date "2027-04-11"))
          (is (= 5 (ensure!)))
          (athlete/save-summary-only! (assoc (dissoc fresh :ongoing) :race_date ""))
          (is (= 6 (ensure!)))
          (is (false? (:ongoing (athlete/summary))))
          (is (= 6 (ensure!)))))
      (testing "before the app plans by itself it waits for the sport of a changed document; a failure doesn't hold it up"
        (with-redefs [claude/knowledge       (constantly "K")
                      claude/api-key?        (constantly true)
                      claude/translate-soon! (fn [& _])
                      claude/request         (fn [_]
                                               (Thread/sleep 150)
                                               {:response {:summary (assoc fresh :sport "cycling")}})]
          (athlete/save! "# Athlete\nMain sport: cycling" nil)
          (is (= :running (athlete/sport)))
          (chat/await-summary!)
          (is (= :cycling (athlete/sport))))
        (with-redefs [claude/knowledge (constantly "K")
                      claude/api-key?  (constantly true)
                      claude/request   (fn [_] (throw (ex-info "no answer" {})))]
          (athlete/save! "# Athlete\nMain sport: running" nil)
          (chat/await-summary!)
          (is (= "no answer" (get-in @chat/summary-job [:failed :error])))
          (is (= :cycling (athlete/sport))))
        (with-redefs [claude/api-key? (constantly false)
                      claude/request  (fn [_] (throw (ex-info "asked without a key" {})))]
          (athlete/save! "# Athlete\nLTHR 160" nil)
          (chat/await-summary!)
          (is (= "no answer" (get-in @chat/summary-job [:failed :error]))))))))

(deftest upload-test
  (with-temp
    (testing "an upload replaces the document, backs up the old one and asks for a new summary"
      (athlete/save! "# Athlete\nLTHR 170" {:race "Old" :settings {:hrv_low 40}})
      (athlete/save! "# My notes\nGoal: autumn marathon\n" nil "upload")
      (is (= "# My notes\nGoal: autumn marathon" (athlete/content)))
      (is (nil? (athlete/summary)))
      (is (= "upload" (:action (first (athlete/backups))))))
    (testing "binary, empty and very long files are refused"
      (is (thrown? Exception (athlete/save! "PK\u0003\u0004\u0000\u0000" nil "upload")))
      (is (thrown? Exception (athlete/save! "   " nil "upload")))
      (is (thrown? Exception (athlete/save! (apply str (repeat (inc athlete/max-chars) "x")) nil "upload")))
      (is (= "# My notes\nGoal: autumn marathon" (athlete/content))))))
