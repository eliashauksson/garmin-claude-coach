(ns coach.strength-session-test
  (:require [clojure.test :refer [deftest is testing]]
            [coach.strength-session :as session]))

(def ^:private entries
  [{:exercise "squat" :sets 3 :reps 10 :kg 60 :target {:sets 3 :reps 6 :kg 70 :change :up}
    :last {:at "1" :plan {:sets 3 :reps 6 :kg 70} :sets [{:reps 6 :kg 70} {:reps 5 :kg 70}]}}
   {:exercise "split" :sets 2 :reps 10 :rest true :target {:sets 2 :reps 10 :kg 14}}
   {:exercise "plank" :sets 2 :reps 30 :target {:sets 2 :reps 30 :kg nil :change :start}}])

(defn- begun [& [m]]
  (session/begin (merge {:id "log-00001" :date "2027-02-01" :session "A" :entries entries :equipment "gym"} m)))

(deftest set-by-set
  (let [s (begun)]
    (is (= ["squat" "plank"] (map :exercise (:items s))) "what rests before the goal is left out")
    (is (= {:reps 6 :kg 70 :left nil} (:now s)))
    (let [s (-> s (session/nudge :kg 1) (session/nudge :reps -1) (session/how-many-left 2) (session/set-done 1000))]
      (is (= [{:reps 5 :kg 72.5 :left 2}] (:sets (session/item s))))
      (is (= {:reps 6 :kg 72.5 :left nil} (:now s)) "the weight stays, the repetitions are the planned ones")
      (is (= 151000 (:rest-until s)) "2.5 minutes after a heavy set")
      (is (= 181000 (:rest-until (session/longer s))))
      (is (= 1/5 (session/progress s)) "one of 3 + 2 sets")
      (testing "the last set of an exercise needs no clock"
        (is (nil? (:rest-until (nth (iterate #(session/set-done % 1000) s) 2)))))
      (testing "a set taken back is in the fields again"
        (is (= [[] {:reps 5 :kg 72.5 :left 2}] ((juxt (comp :sets session/item) :now) (session/take-back s 0))))))
    (let [s (-> s (session/goto 1) (session/nudge :reps 1) (session/set-done 0))]
      (is (= [{:reps 35 :kg nil}] (:sets (session/item s))) "seconds in steps of 5, no weight")
      (is (= 60000 (:rest-until s))))
    (is (nil? (get-in (session/how-many-left (session/how-many-left s 2) 2) [:now :left])) "tapped again it is off")
    (is (= 0 (get-in (session/nudge (session/begin {:entries [{:exercise "squat" :target {:sets 1 :reps 1}}]}) :kg -1)
                     [:now :kg])))))

(deftest all-at-once
  (let [s (begun {:after? true})]
    (is (= {:date "2027-02-01" :session "A"
            :exercises [{:exercise "squat" :plan {:sets 3 :reps 6 :kg 70} :sets (repeat 3 {:reps 6 :kg 70})}
                        {:exercise "plank" :plan {:sets 2 :reps 30 :kg nil} :sets (repeat 2 {:reps 30 :kg nil})}]}
           (session/payload s)))
    (let [s (-> s (session/write 0 0 :kg "72,5") (session/write 0 1 :reps "") (session/write 0 2 :reps "x")
                (session/write 1 0 :reps "0") (session/write 1 1 :reps "") (session/add-set 0))]
      (is (= [{:exercise "squat" :plan {:sets 3 :reps 6 :kg 70} :sets [{:reps 6 :kg 72.5}]}]
             (:exercises (session/payload s))) "what is empty or no number wasn't done"))))

(deftest the-weight-moved
  (is (= (+ (* 3 6 70)) (session/moved-kg (begun {:after? true}))))
  (is (= (* 2 10 14 2 2) (session/moved-kg (session/begin {:after? true :entries [(dissoc (second entries) :rest)]})))
      "two dumbbells, both sides"))

(deftest next-time-without-a-connection
  (let [ctx {:equipment "gym" :reps 6}
        of  (fn [s] (map (comp (juxt :kg :reps :change) :target) (session/next-time s ctx "2")))]
    (is (= [[72.5 6 :up] [nil 35 :up]] (of (begun {:after? true}))))
    (is (= [[65 6 :less] [nil 35 :up]] (of (session/write (begun {:after? true}) 0 0 :reps 4)))
        "missed twice at 70: 5% less is 66.5, in steps of 2.5")
    (is (nil? (:target (first (session/next-time (begun) ctx "2")))) "left out")))

(deftest a-log-reopened
  (let [log {:id "log-00001" :date "2027-02-01" :session "A"
             :exercises [{:exercise "own" :name "Wall sit" :plan {:sets 1 :reps 40 :kg nil}
                          :sets [{:reps 40 :kg 5 :left 1}]}]}]
    (is (= (dissoc log :id) (session/payload (session/reopen log "gym"))))))

(deftest numbers-as-typed
  (is (= [62.5 62.5 7.0 nil nil nil 3] (map session/number ["62,5" " 62.5 " "7" "" "-3" "4e9" 3]))))

(deftest without-weights-test
  (let [squat {:exercise "squat" :sets 2 :reps 10 :target {:sets 2 :reps 10 :kg 40}}
        start (fn [equipment] (session/begin {:id "x" :date "2026-12-29" :session "A" :entries [squat]
                                                    :equipment equipment}))
        did   (fn [equipment] (session/set-done (start equipment) 0))]
    (is (= [40 nil] (map #(get-in (did %) [:items 0 :sets 0 :kg]) ["gym" "none"]))
        "no weight is kept where none is used")
    (is (= [150000 90000] (map #(:rest-until (did %)) ["gym" "none"])) "the long rest is for lifted weight")
    (is (= [1/2 1 1] (map #(session/progress (nth (iterate (fn [s] (session/set-done s 0)) (start "gym")) %)) [1 2 3]))
        "a set more than planned isn't more than all of it")))

(deftest a-correction-loses-nothing
  (let [open  {:id "gym" :session "A"}
        first-log (session/set-aside open (session/reopen {:id "one" :exercises []} "gym"))]
    (is (= ["one" open] ((juxt :id :behind) first-log)) "the open session waits behind it")
    (is (= ["two" open] ((juxt :id :behind) (session/set-aside first-log (session/reopen {:id "two" :exercises []} "gym"))))
        "also behind a second correction")
    (is (not (contains? (session/set-aside nil (session/reopen {:id "one" :exercises []} "gym")) :behind)))))

(deftest what-the-server-would-refuse
  (let [with    (fn [sets & [date]] {:date (or date "2026-12-29") :items [{:exercise "squat" :sets sets}]})
        problem #(some? (session/problem % "2026-12-29"))]
    (is (= [false false false]
           (map problem [(with [{:reps "10" :kg "72,5"}]) (with [{:reps 10 :kg 400} {:reps "" :kg ""}])
                         (with [{:reps "360" :kg nil}])])))
    (is (every? problem [(with [{:reps "10" :kg "725"}]) (with [{:reps "10" :kg "60 kg"}]) (with [{:reps "361"}])
                         (with [{:reps "8.5"}]) (with [{:reps "ten"}]) (with [{:reps ""}]) (with [])
                         (with [{:reps 10}] "2026-12-30") (with [{:reps 10}] "") ]))))

(deftest another-day-afterwards
  (let [entry (fn [id reps kg] {:exercise id :target {:sets 2 :reps reps :kg kg}})
        s     (-> (session/begin {:id "one" :date "2026-12-29" :session "A" :program 7 :equipment "gym" :after? true
                                  :entries [(entry "squat" 6 60) (entry "plank" 40 nil) (entry "row" 8 30)]})
                  (session/write 1 0 :reps "35") (session/write 2 0 :reps "7"))
        moved (session/on-day s "2026-12-01" [(entry "calf" 10 14) (entry "squat" 10 50) (entry "plank" 30 nil)])]
    (is (= ["2026-12-01" "one" 7] ((juxt :date :id :program) moved)))
    (is (= ["calf" "squat" "plank" "row"] (map :exercise (:items moved))) "what that day had, and what was typed")
    (is (= [[10 50] [10 50]] (map (juxt :reps :kg) (:sets (nth (:items moved) 1)))) "as planned then")
    (is (= ["35" 40] (map :reps (:sets (nth (:items moved) 2)))) "typed sets stay")
    (is (= {:sets 2 :reps 30 :kg nil} (:plan (nth (:items moved) 2))) "against that day's plan")
    (is (= 7 (:program_id (session/payload moved))))
    (testing "the answer how many more isn't a changed set, and comes along"
      (let [sets (fn [s] (:sets (first (:items (session/on-day s "2026-12-01" [(entry "squat" 10 50)])))))]
        (is (= [{:reps 10 :kg 50} {:reps 10 :kg 50 :left 2}] (sets (session/left-after s 0 2))))
        (is (= [{:reps 10 :kg 50} {:reps 10 :kg 50}] (sets (-> s (session/left-after 0 2) (session/left-after 0 2))))
            "taken back")
        (is (= [6 6] (map :reps (sets (session/write s 0 1 :kg "55")))) "a typed weight does stay")))))

(deftest how-many-more-afterwards
  (let [s (-> (session/begin {:id "one" :date "2026-12-29" :session "A" :equipment "gym" :after? true
                              :entries [{:exercise "squat" :target {:sets 2 :reps 6 :kg 60}}]})
              (session/left-after 0 1))
        lefts #(map :left (get-in (session/payload %) [:exercises 0 :sets]))]
    (is (= [nil 1] (lefts s)) "it is about the last set")
    (is (= [nil nil] (lefts (session/left-after s 0 1))) "tapped again")))
