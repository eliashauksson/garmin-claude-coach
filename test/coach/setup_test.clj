(ns coach.setup-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.setup :as setup]))

(def new-athlete {:admin true :marks {}})
(def all-done {:admin true :woman true :garmin true :claude true :athlete true :strength true :eating true :cycle true
               :season true :gear true :marks {:stretching "done" :today "done" :features "done"}})

(defn- ids [steps] (map :id steps))

(deftest who-sees-which-step
  (is (= ["watch" "claude" "you" "strength" "stretching" "eating" "plan" "gear" "today" "features"]
         (ids (setup/shown new-athlete))))
  (is (= ["watch" "claude" "you" "strength" "stretching" "eating" "cycle" "plan" "gear" "today" "features"]
         (ids (setup/shown (assoc new-athlete :woman true)))) "a woman also gets the cycle, before the plan")
  (let [second-athlete (assoc new-athlete :admin false)]
    (is (= ["watch" "you" "strength"] (take 3 (ids (setup/shown (assoc second-athlete :claude true)))))
        "the main athlete's key serves everybody")
    (is (= ["watch" "claude" "you"] (take 3 (ids (setup/shown second-athlete))))
        "without a key they are told who has to connect Claude"))
  (is (= "claude" (second (ids (setup/shown (assoc new-athlete :claude true))))) "the main athlete sees it as done"))

(deftest a-step-is-done-by-what-is-there
  (doseq [[id fact] {"watch" :garmin "claude" :claude "you" :athlete "strength" :strength "eating" :eating
                     "cycle" :cycle "plan" :season "gear" :gear}]
    (is (nil? (setup/state-of new-athlete id)) id)
    (is (= "done" (setup/state-of (assoc new-athlete fact true) id)) id)
    (is (= "done" (setup/state-of (assoc new-athlete fact true :marks {(keyword id) "later"}) id))
        "set up elsewhere meanwhile: the old answer no longer counts")
    (is (nil? (setup/state-of (assoc new-athlete :marks {(keyword id) "done"}) id)) "a mark can't claim it"))
  (is (= "done" (setup/state-of (assoc new-athlete :coros true) "watch")) "COROS alone is enough")
  (doseq [id ["stretching" "today" "features"]]
    (is (= "done" (setup/state-of (assoc new-athlete :marks {(keyword id) "done"}) id)))))

(deftest what-is-left-for-today
  (testing "after leaving the setup: all but the done and the declined ones, the features never"
    (is (= ["watch" "claude" "you" "eating" "plan" "gear" "today"]
           (ids (setup/left {:admin true :status "left" :strength true :marks {:stretching "no" :eating "later"}})))))
  (testing "an athlete from before the guided setup sees only what planning needs"
    (is (= ["watch" "claude" "you" "plan"] (ids (setup/left new-athlete))))
    (is (= [] (ids (setup/left {:admin true :garmin true :claude true :athlete true :season true :marks {}})))))
  (is (= [] (setup/left (assoc all-done :status "left")))))

(deftest when-the-app-begins-with-it
  (is (true? (setup/opens? new-athlete)))
  (is (true? (setup/opens? (assoc new-athlete :garmin true :claude true))) "a login alone is no setup")
  (is (false? (setup/opens? (assoc new-athlete :athlete true))) "an athlete with a file sees no change")
  (is (false? (setup/opens? (assoc new-athlete :season true))))
  (is (false? (setup/opens? (assoc new-athlete :season_running true))))
  (is (true? (setup/opens? (assoc all-done :status "open"))) "stopped in the middle: goes on")
  (is (false? (setup/opens? (assoc new-athlete :status "left"))) "left: never by itself again"))

(deftest going-on
  (is (= "claude" (setup/first-open (assoc new-athlete :garmin true))))
  (is (= "you" (setup/first-open (assoc new-athlete :garmin true :marks {:claude "later"}))) "what waits is passed")
  (is (= "features" (setup/first-open all-done)))
  (is (= "plan" (setup/neighbour new-athlete "eating" 1)) "no cycle step for a man")
  (is (= "cycle" (setup/neighbour (assoc new-athlete :woman true) "eating" 1)))
  (is (nil? (setup/neighbour new-athlete "watch" -1)))
  (is (nil? (setup/neighbour new-athlete "features" 1)))
  (testing "from a step that has just gone: another athlete's Claude, once the main athlete has added the key"
    (let [s (assoc new-athlete :admin false :claude true)]
      (is (= ["watch" "you"] [(setup/neighbour s "claude" -1) (setup/neighbour s "claude" 1)]))
      (is (= ["watch"] (setup/before s "claude"))))))

(deftest the-answers
  (let [kept {:status "open" :marks {:strength "later"}}]
    (is (= {:status "left" :marks {:strength "later"}} (setup/after kept {:status "left"})))
    (is (= (assoc kept :hidden true) (setup/after kept {:hidden true})))
    (is (= {:status "open" :marks {:strength "no"}} (setup/after kept {:step "strength" :mark "no"})))
    (is (= {:status "open" :marks {}} (setup/after kept {:step "strength" :mark nil})) "taken back")
    (is (= {:marks {:watch "later"}} (setup/after nil {:step "watch" :mark "later"})))
    (testing "what isn't an answer"
      (doseq [bad [{} {:status "x"} {:hidden "yes"} {:step "x" :mark "later"} {:step "strength" :mark "x"}
                   {:step "watch" :mark "no"} {:step "you" :mark "no"} {:step "plan" :mark "no"}
                   {:step "strength" :mark "done"}]]
        (is (nil? (setup/after kept bad)) bad)))))

(deftest every-step-has-its-words
  (is (= (count setup/ids) (count (set setup/ids))))
  (doseq [{:keys [id title todo]} setup/steps]
    (is (not (str/blank? title)) id)
    (is (= (= "features" id) (nil? todo)) id)))
