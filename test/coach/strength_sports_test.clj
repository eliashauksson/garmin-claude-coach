(ns coach.strength-sports-test
  "The app's own suggestion: allowed for every sport and every kind of equipment, without a word from Claude."
  (:require [clojure.test :refer [deftest is testing]]
            [coach.strength :as strength]
            [coach.strength-sports :as sports]))

(deftest suggestions-are-programs
  (doseq [sport (keys sports/sports) equipment (map first strength/equipments)
          :let [sessions (sports/suggestion sport equipment)]]
    (testing (str sport " with " equipment)
      (is (nil? (strength/error sessions)))
      (is (every? #(contains? (set (strength/offered equipment)) (:exercise %)) (mapcat val sessions))
          "only exercises that this equipment allows")
      (is (every? #(<= 3 (count %)) (vals sessions)))
      (is (= #{nil} (set (map :kg (mapcat val sessions)))) "the athlete finds the weight")
      (is (empty? (strength/warnings sessions equipment)) "legs, back of the legs and trunk are all in it"))))

(deftest pull-ups-make-room-for-rows
  (let [pull (fn [equipment] (some #(when (#{"pullup" "row" "birddog"} (:exercise %)) ((juxt :exercise :reps) %))
                                   (:A (sports/suggestion :swimming equipment))))]
    (is (= "pullup" (first (pull "gym"))))
    (is (= ["row" 8] (pull "dumbbells")))))

(deftest an-unknown-sport-trains-like-a-runner
  (is (= (sports/suggestion :running "gym") (sports/suggestion :duathlon "gym"))))
