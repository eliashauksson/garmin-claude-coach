(ns coach.setup-data-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.athlete :as athlete]
            [coach.athlete-chat :as athlete-chat]
            [coach.auth :as auth]
            [coach.claude :as claude]
            [coach.coros-auth :as coros-auth]
            [coach.db :as db]
            [coach.plan :as plan]
            [coach.season :as season]
            [coach.season-plan :as season-plan]
            [coach.setup-data :as setup-data]
            [coach.stretching-data :as stretching-data]))

(defn- temp-ds []
  (let [f (java.io.File/createTempFile "coach-setup" ".db")]
    (.deleteOnExit f)
    (doto (db/datasource (str f)) db/migrate!)))

(defn- with-athlete-of
  "Calls (f ds drafted): Garmin connected, Claude there, an athlete file with a goal; `drafted` counts the season plans."
  [f]
  (let [drafted (atom 0)]
    (with-redefs [auth/connected?              (constantly true)
                  coros-auth/connected?        (constantly false)
                  claude/api-key?              (constantly true)
                  claude/api-key               (constantly "key")
                  claude/principles            (constantly "principles")
                  athlete/content              (constantly "made up")
                  athlete/race                 (constantly {:ongoing true})
                  athlete/summary              (constantly {:ongoing true})
                  athlete-chat/await-summary!  (constantly nil)
                  season-plan/draft!           (fn [_ & _] (swap! drafted inc))]
      (f (temp-ds) drafted))))

(deftest what-the-page-gets
  (with-athlete-of
    (fn [ds _]
      (let [s (setup-data/overview ds)]
        (is (= {:garmin true :coros false :claude true :synced false :history false :weeks false :athlete true
                :season false :season_running false :plan_waits false :strength false :eating false :woman false
                :cycle false :gear false :no_stretching false :plan_error nil :status nil :marks {} :hidden false}
               (dissoc s :admin))))
      (db/set-state! ds :sex_override "FEMALE")
      (db/set-state! ds :eating "true")
      (db/query ds ["INSERT INTO gear (kind, name, use, base_km, created_at)
                     VALUES ('shoes', 'Made up', 'road', 0, '2026-01-01') RETURNING id"])
      (is (= {:woman true :eating true :gear true}
             (select-keys (setup-data/overview ds) [:woman :eating :gear]))))))

(deftest answers-are-kept
  (with-athlete-of
    (fn [ds _]
      (is (nil? (setup-data/status ds)))
      (is (= "open" (:status (setup-data/change! ds {:status "open"}))))
      (setup-data/change! ds {:step "gear" :mark "later"})
      (is (= {:gear "later" :eating "no"} (:marks (setup-data/change! ds {:step "eating" :mark "no"}))))
      (is (= "open" (setup-data/status ds)) "one answer leaves the others alone")
      (is (thrown? clojure.lang.ExceptionInfo (setup-data/change! ds {:step "watch" :mark "no"})))
      (is (= {:gear "later" :eating "no"} (:marks (setup-data/overview ds)))))))

(deftest declined-stretching-stays-out-of-the-weeks
  (with-athlete-of
    (fn [ds _]
      (stretching-data/change! ds {:change "stiff" :id "calves" :on true})
      (setup-data/change! ds {:step "stretching" :mark "no"})
      (is (true? (:off (stretching-data/prefs ds))))
      (is (= ["calves"] (:stiff (stretching-data/prefs ds))) "what was chosen stays")
      (is (true? (:no_stretching (setup-data/overview ds))))
      (setup-data/change! ds {:step "stretching" :mark "later"})
      (is (nil? (:off (stretching-data/prefs ds))) "the refusal is taken back")
      (testing "switched off on the Stretching page"
        (stretching-data/change! ds {:change "off" :on true})
        (setup-data/change! ds {:step "stretching" :mark "later"})
        (is (true? (:off (stretching-data/prefs ds))) "later leaves it")
        (is (false? (:no_stretching (setup-data/change! ds {:step "stretching" :mark "done"})))
            "wanting them doesn't")))))

(deftest the-season-plan-waits-for-the-weeks
  (with-athlete-of
    (fn [ds drafted]
      (testing "18 weeks are 126 days: a day less isn't enough"
        (db/set-state! ds :backfill_before (season/add-days (season/today) -125))
        (is (true? (:plan_waits (setup-data/request-plan! ds false))))
        (setup-data/weeks-arrived! ds)
        (is (= 0 @drafted)))
      (testing "drafted once when they are there"
        (db/set-state! ds :backfill_before (season/add-days (season/today) -126))
        (setup-data/weeks-arrived! ds)
        (setup-data/weeks-arrived! ds)
        (is (= 1 @drafted))
        (is (false? (:plan_waits (setup-data/overview ds)))))
      (testing "with the weeks there, or for who doesn't want to wait, at once"
        (is (false? (:plan_waits (setup-data/request-plan! ds false))))
        (is (= 2 @drafted))
        (db/set-state! ds :backfill_before (season/today))
        (is (false? (:plan_waits (setup-data/request-plan! ds true))))
        (is (= 3 @drafted)))
      (testing "without Garmin there is nothing to wait for"
        (with-redefs [auth/connected? (constantly false)]
          (setup-data/request-plan! ds false)
          (is (= 4 @drafted))))
      (testing "without a goal it says so at once, and nothing waits"
        (with-redefs [athlete/race (constantly {})]
          (is (thrown? clojure.lang.ExceptionInfo (setup-data/request-plan! ds false)))
          (is (false? (:plan_waits (setup-data/overview ds)))))))))

(deftest the-older-years-load-by-themselves-only-after-the-guided-setup
  (with-athlete-of
    (fn [ds _]
      (is (false? (setup-data/load-history? ds)) "an athlete from before it still presses Load")
      (setup-data/request-plan! ds false)
      (is (true? (setup-data/load-history? ds)) "unless their season plan waits for the weeks")
      (setup-data/request-plan! ds true)
      (is (false? (setup-data/load-history? ds)))
      (setup-data/change! ds {:status "open"})
      (is (true? (setup-data/load-history? ds)))
      (db/set-state! ds :history_complete "true")
      (is (true? (setup-data/load-history? ds)) "all activities, but not yet the older VO2 max")
      (db/set-state! ds :history_loaded "true")
      (is (false? (setup-data/load-history? ds))))))

(deftest a-plan-made-elsewhere-meanwhile-stays
  (with-athlete-of
    (fn [ds drafted]
      (is (true? (:plan_waits (setup-data/request-plan! ds false))))
      (plan/create-season-plan! ds nil (season/monday (season/today)) "made-up model" nil)
      (db/set-state! ds :backfill_before (season/add-days (season/today) -126))
      (setup-data/weeks-arrived! ds)
      (is (= 0 @drafted) "no second one in its place")
      (is (false? (:plan_waits (setup-data/overview ds))) "and the wish has ended"))))

(deftest a-second-plan-is-not-drafted-from-a-page-out-of-date
  (with-athlete-of
    (fn [ds drafted]
      (plan/create-season-plan! ds nil (season/monday (season/today)) "made-up model" nil)
      (testing "the weeks aren't there, or are, or nobody waits for them"
        (is (false? (:plan_waits (setup-data/request-plan! ds false))))
        (setup-data/request-plan! ds true)
        (db/set-state! ds :backfill_before (season/add-days (season/today) -126))
        (is (true? (:season_running (setup-data/request-plan! ds false)))))
      (is (= 0 @drafted))
      (testing "one that failed doesn't count"
        (db/query ds ["UPDATE season_plans SET status = 'failed' RETURNING id"])
        (setup-data/request-plan! ds false)
        (is (= 1 @drafted))))))

(deftest a-waiting-plan-is-not-lost-without-a-word
  (with-athlete-of
    (fn [ds drafted]
      (setup-data/request-plan! ds false)
      (db/set-state! ds :backfill_before (season/add-days (season/today) -126))
      (testing "stopped while Claude still writes the overview: the wish is there at the next start"
        (with-redefs [athlete-chat/await-summary! #(throw (Error. "stopped"))]
          (is (thrown? Error (setup-data/weeks-arrived! ds))))
        (is (true? (:plan_waits (setup-data/overview ds)))))
      (testing "Claude couldn't write it: the file may well name the goal"
        (with-redefs [athlete/summary     (constantly nil)
                      season-plan/target! #(throw (ex-info "no race date" {}))]
          (setup-data/weeks-arrived! ds)
          (is (= [true nil] ((juxt :plan_waits :plan_error) (setup-data/overview ds))))))
      (testing "the goal is gone: the page says why"
        (with-redefs [season-plan/target! #(throw (ex-info "no race date" {}))]
          (setup-data/weeks-arrived! ds))
        (is (= 0 @drafted))
        (is (= [false "no race date"] ((juxt :plan_waits :plan_error) (setup-data/overview ds)))))
      (testing "until one is asked for on another page"
        (setup-data/plan-asked-elsewhere! ds)
        (is (nil? (:plan_error (setup-data/overview ds)))))
      (testing "without a file there is nothing to wait for"
        (setup-data/request-plan! ds true)
        (reset! drafted 0)
        (db/set-state! ds :backfill_before (season/today))
        (setup-data/request-plan! ds false)
        (db/set-state! ds :backfill_before (season/add-days (season/today) -126))
        (with-redefs [athlete/content     (constantly nil)
                      athlete/summary     (constantly nil)
                      season-plan/target! #(throw (ex-info "no race date" {}))]
          (setup-data/weeks-arrived! ds)
          (is (= [false "no race date"] ((juxt :plan_waits :plan_error) (setup-data/overview ds))))))
      (testing "until the next try"
        (db/set-state! ds :backfill_before (season/today))
        (is (= [true nil] ((juxt :plan_waits :plan_error) (setup-data/request-plan! ds false))))
        (db/set-state! ds :backfill_before (season/add-days (season/today) -126))
        (is (nil? (:plan_error (setup-data/request-plan! ds false))))
        (is (= 1 @drafted))))))

(deftest each-athlete-has-their-own-answers
  (with-athlete-of
    (fn [anna _]
      (let [ben (temp-ds)]
        (setup-data/change! anna {:status "left"})
        (setup-data/change! anna {:step "gear" :mark "no"})
        (is (= [nil {}] ((juxt :status :marks) (setup-data/overview ben))))))))
