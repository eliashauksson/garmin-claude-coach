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

;; ---------------------------------------------------------------------------
;; Only today

(def ^:private pull {:exercise "row" :sets 3 :reps 8 :target {:sets 3 :reps 8 :kg 30 :change :up}})

(deftest a-short-session
  (let [three (conj entries pull)
        s     (session/begin {:entries three :equipment "gym" :short? true :after? true})]
    (is (= [["squat" 3] ["plank" 2]] (map (juxt :exercise (comp count :sets)) (:items s))) "with all their sets")
    (is (= ["squat" "plank"] (map :exercise (:items (session/on-day s "2027-01-01" three)))) "also on another day")))

(deftest swapped-for-today
  (let [goblet {:exercise "goblet" :sets 3 :reps 10 :target {:sets 2 :reps 6 :kg 24 :change :up}
                :last {:at "0" :plan {:sets 3 :reps 6 :kg 22} :sets [{:reps 6 :kg 22}]}}
        s      (session/swap-today (begun) goblet)
        done   (session/set-done s 0)]
    (is (= [["goblet" {:sets 3 :reps 6 :kg 24}] ["plank" {:sets 2 :reps 30 :kg nil}]]
           (map (juxt :exercise :plan) (:items s))) "as many sets as the one it replaces")
    (is (= {:reps 6 :kg 24 :left nil} (:now s)))
    (is (= [["goblet" 24]] (map (juxt :exercise (comp :kg first :sets)) (:exercises (session/payload done))))
        "it is logged as what was done")
    (is (= [["squat" nil] ["plank" nil]]
           (map (juxt :exercise :target) (session/next-time done {:equipment "gym" :reps 6} "2")))
        "the program's exercise stays as it was")
    (is (= (begun) (session/swap-back s) (session/swap-back (session/swap-today s pull))) "also after a second swap")
    (is (= (begun) (session/swap-back (begun))) "nothing to go back to")))

(deftest skipped-for-today
  (let [s (session/skip-today (begun))]
    (is (= 1 (:i s)) "on to the next")
    (is (= 1/2 (session/progress (session/set-done s 0))) "one of the 2 sets that are left")
    (is (= ["plank"] (map :exercise (:exercises (session/payload (session/set-done s 0))))))
    (is (nil? (:target (first (session/next-time s {:equipment "gym" :reps 6} "2")))) "its weight stays as it was")
    (is (= (begun) (session/unskip (session/goto s 0))))
    (is (= 1 (:i (session/skip-today s))) "after the last there is no next")
    (is (= 0 (session/progress (session/skip-today s))))))

(deftest what-a-swap-starts-with
  (let [today {:A entries :B [{:exercise "goblet" :sets 3 :reps 10 :kg 26 :target {:sets 3 :reps 6 :kg 26}}
                              {:exercise "lunge" :rest true :target {:sets 3 :reps 6 :kg 10}}]}
        log   (fn [date kg] {:date date :plan {:sets 2 :reps 6 :kg kg} :sets [{:reps 6 :kg kg} {:reps 6 :kg kg}]})
        with  (fn [id logs ago] (:target (session/swap-entry id {:today today :days {"b" ago}
                                                                 :earlier [{:exercise "row" :logs [(log "b" 10)]}
                                                                           {:exercise id :logs logs}]
                                                                 :ctx {:equipment "gym" :reps 6}})))]
    (is (= 26 (:kg (with "goblet" [] 0))) "as the program has it in the other session")
    (is (= [nil :find] ((juxt :kg :change) (with "lunge" [] 0))) "one the goal leaves out isn't taken from there")
    (is (= [82.5 :up] ((juxt :kg :change) (with "hipthrust" [(log "b" 80) (log "a" 60)] 7))) "from its own newest log")
    (is (= [70 :back] ((juxt :kg :change) (with "hipthrust" [(log "b" 80)] 60)))
        "60 days ago: 10% less than the 80 held is 72, in steps of 2.5")
    (is (= [20 :back] ((juxt :kg :change) (with "goblet" [(log "b" 24)] 60)))
        "also one of the other session, whatever was trained since: 21.6 in steps of 2")
    (is (= [nil :find] ((juxt :kg :change) (:target (session/swap-entry "goblet" {:ctx {:equipment "gym"}}))))
        "without anything known about the program")))

(deftest warming-up-in-the-session
  (let [sets (fn [s] (map :kg (session/warm-up s)))
        s    (begun)]
    (is (= [35 52.5] (sets s)) "half and three quarters of 70")
    (is (= [20 30] (sets (nth (iterate #(session/nudge % :kg -1) s) 12))) "70 made 40 on the page: 20 and 30")
    (is (empty? (sets (session/set-done s 0))) "not once a set is done")
    (is (empty? (sets (session/goto s 1))) "not before another exercise")
    (is (empty? (sets (begun {:equipment "none"}))))
    (testing "only the first heavy one; the next when that is left out"
      (let [two (session/begin {:equipment "gym" :entries [(first entries)
                                                            {:exercise "rdl" :target {:sets 3 :reps 6 :kg 80}}]})]
        (is (empty? (sets (session/goto two 1))))
        (is (= [40 60] (sets (session/skip-today two))))))))
