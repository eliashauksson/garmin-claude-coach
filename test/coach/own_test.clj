(ns coach.own-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.own :as own]
            [coach.plan-rules :as rules]))

(deftest form-and-rules-agree
  (testing "every sport and effort of the form is one the server knows, in every main sport"
    (doseq [main [:running :mountain] [sport _] own/sports effort (keys rules/efforts)
            :let [id (rules/own-id main sport effort)]]
      (is (contains? rules/own-sessions id))
      (is (= {:sport sport :effort effort} (own/parts id)) "the form opens with what was saved")))
  (is (= "hike" (own/family "OWN_MTN_EASY") (own/family "OWN_HIKE_HARD")))
  (is (= "bike" (own/family "OWN_RIDE_MOD")))
  (is (nil? (own/family "THR")))
  (is (nil? (own/parts nil))))

(def week
  [{:id 1 :session_id "THR" :duration_min 60 :status "done" :activity_id 11}
   {:id 2 :session_id "LONG" :duration_min 120 :status "planned"}
   {:id 3 :session_id "EASY" :duration_min 45 :status "skipped"}
   {:id 4 :session_id "OWN_RIDE_EASY" :own true :duration_min 150 :status "planned"}
   {:id 5 :session_id "OWN_HIKE_EASY" :own true :duration_min 90 :status "done" :activity_id 12}
   {:id 6 :session_id "OWN_SWIM_EASY" :own true :duration_min 30 :status "missed"}])

(deftest a-weeks-time
  (testing "planned: 60 + 120, neither what was skipped nor what the athlete added"
    (is (= 180 (own/planned-min week))))
  (testing "extra: the ride ahead (150) and the hike as recorded (6000 s), not its planned 90; the missed swim is gone"
    (is (== 250 (own/extra-min week [{:id 12 :s 6000}] :s)))
    (is (== 150 (own/extra-min week [{:id 12}] :s)) "an activity without a time adds none"))
  (is (== 0 (own/extra-min [] [] :s))))

(deftest plan-hours-test
  (let [extra (fn [sport mins] {:sport sport :duration_s (* 60 mins)})]
    (testing "an hour's run and two extras of 16 min (0.267 h, a row of 0.3 h each)"
      (is (== 1.0 (own/plan-hours [{:family "run" :hours 1.0} {:family "bike" :hours 0.3} {:family "hike" :hours 0.3}]
                                  [(extra "cycling" 16) (extra "hiking" 16)]))))
    (testing "an extra run beside a planned one"
      (is (== 1.5 (own/plan-hours [{:family "run" :hours 2.0}] [(extra "running" 30)]))))
    (is (== 2.4 (own/plan-hours [{:family "run" :hours 1.4} {:family "bike" :hours 1.0}] [])))))

(deftest form-values-test
  (is (= {:date "2026-01-05" :duration_min 90.0 :distance_km 42.5 :ascent_m nil}
         (own/form-values {:date "2026-01-05" :duration_min " 90 " :distance_km "42,5" :ascent_m ""})))
  (is (nil? (:duration_min (own/form-values {:duration_min "an hour"})))))
