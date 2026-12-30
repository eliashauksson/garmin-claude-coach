(ns coach.strength-test
  "The rules of a strength program. The expected values are worked out by hand from docs/plans/s31-plan.md."
  (:require [clojure.test :refer [are deftest is testing]]
            [coach.strength :as strength]
            [coach.strength-sports :as sports]))

(defn- split [weeks & [ongoing?]]
  (mapv (juxt :id :from :to) (strength/phases weeks ongoing?)))

(deftest the-weeks-follow-the-goal
  (is (= [[:learn 1 4] [:heavy1 5 10] [:heavy2 11 16] [:keep 17 20]] (split 20)) "the plan's example")
  (is (= [[:learn 1 4] [:heavy1 5 7] [:heavy2 8 9] [:keep 10 12]] (split 12)) "a near goal shortens the heavy part")
  (is (= [[:learn 1 4] [:keep 5 6]] (split 6)) "too near for anything heavy")
  (is (= [[:learn 1 3]] (split 3)))
  (is (= [[:learn 1 4] [:heavy1 5 8] [:heavy2 9 12]] (split 12 true)) "without a dated goal nothing is kept for")
  (is (= [[:learn 1 4] [:heavy1 5 10] [:heavy2 11 16] [:keep 17 26]] (split 26)) "10 weeks of keeping are allowed")
  (is (= [[:learn 1 4] [:heavy1 5 10] [:heavy2 11 16] [:keep 17 19] [:heavy1 20 23] [:heavy2 24 26] [:keep 27 30]]
         (split 30)) "more than that: a second heavy block")
  (testing "every length up to the longest"
    (doseq [weeks (range 1 (inc strength/max-weeks))
            :let [ps (strength/phases weeks) length #(inc (- (:to %) (:from %)))]]
      (is (= (range 1 (inc weeks)) (mapcat #(range (:from %) (inc (:to %))) ps)) "each week once, in order")
      (is (every? #(<= (length %) 10) (filter #(= :keep (:id %)) ps)) "never more than 10 weeks of keeping")
      (when (>= weeks 15)
        (is (<= 8 (reduce + (map length (take-while #(not= :keep (:id %)) (rest ps)))) 12) "8 to 12 heavy weeks")
        (is (= :keep (:id (last ps))) "the goal is met rested")))))

(deftest sessions-and-repetitions-per-phase
  (let [ps (strength/phases 20)]
    (are [week reps per-week] (= [reps per-week]
                                 [(strength/reps-in "gym" ps week)
                                  (strength/per-week 20 (strength/phase-of ps week))])
      1 10 2, 4 10 2, 5 6 2, 10 6 2, 11 4 2, 16 4 2, 17 4 1, 20 4 1, 21 4 1)
    (is (= [10 8 6 6] (map #(strength/reps-in "dumbbells" ps %) [1 5 11 17])))
    (is (nil? (strength/reps-in "none" ps 5))))
  (is (= 10 (strength/reps-in "gym" (strength/phases 6) 6)) "keeping what was learned")
  (is (= 1 (strength/per-week 3 (strength/phase-of (strength/phases 3) 1))) "right before a goal"))

(defn- log
  "A logged session: planned sets × reps at kg, then what was done as [reps kg left]."
  [sets reps kg & done]
  {:at "2027-01-10T10:00:00Z" :plan {:sets sets :reps reps :kg kg}
   :sets (mapv (fn [[r k l]] (cond-> {:reps r :kg k} l (assoc :left l))) done)})

(def ^:private squat {:exercise "squat" :sets 3 :reps 6 :kg 50})

(defn- next-time
  "[sets reps kg change] for `entry` in a phase of `reps` after `logs`, the newest first."
  [entry reps & logs]
  ((juxt :sets :reps :kg :change) (strength/target entry {:equipment "gym" :reps reps :logs logs})))

(deftest after-a-break
  (let [after (fn [entry reps away & logs]
                ((juxt :reps :kg :change) (strength/target entry {:equipment "gym" :reps reps :logs logs :away away})))
        held  (log 3 6 100 [6 100 2] [6 100 2] [6 100 2])
        plank {:exercise "plank" :sets 1 :reps 40}
        dead  {:exercise "deadbug" :sets 1 :reps 8}]
    (is (= [[6 102.5 :up] [6 102.5 :up] [6 100 :pause] [6 100 :pause] [6 90 :back] [6 90 :back]]
           (map #(after squat 6 % held) [0 14 15 27 28 120])) "two weeks, then the same, from four weeks 10% less")
    (testing "what wasn't going up"
      (is (= [6 60 :close] (after squat 6 20 (log 3 6 60 [6 60 3] [6 60 2] [6 60 1]))))
      ;; 60 × 0.9 = 54
      (is (= [6 52.5 :back] (after squat 6 30 (log 3 6 60 [6 60 3] [6 60 2] [6 60 1])))))
    ;; 60 × 42 / 38 = 66.3, so 65; × 0.9 = 58.5
    (is (= [6 57.5 :back] (after squat 6 35 (log 3 10 60 [10 60 2] [10 60 2] [10 60 2]))) "into another phase")
    (is (= [[6 65 :phase] [6 60 :pause]] (map #(after squat 6 % (log 3 10 60 [10 60 2] [10 60 2] [10 60 2])) [14 20]))
        "a new phase asks for no more either")
    (is (= [12 42.5 :phase] (after squat 12 20 (log 3 6 50 [6 50 2] [6 50 2] [6 50 2])))
        "but for less, 50 × 38 / 44 = 43.2")
    (is (= [6 55 :pause] (after squat 6 20 (log 3 6 60 [6 55 2] [6 55 2] [6 55 2])))
        "what was done, not what was planned")
    (is (= [12 2 :back] (after {:exercise "calf" :sets 1 :reps 12} nil 60 (log 1 12 2 [12 2 2]))) "never nothing")
    (is (= [12 1 :back] (after {:exercise "calf" :sets 1 :reps 12} nil 60 (log 1 12 1 [12 1 2]))) "never more")
    (testing "without weight, the repetitions"
      (is (= [[9 nil :up] [8 nil :pause] [7 nil :back]] (map #(after dead nil % (log 1 8 nil [8 nil])) [7 20 40])))
      (is (= [[45 nil :up] [40 nil :pause] [35 nil :back]]
             (map #(after plank nil % (log 1 40 nil [40 nil])) [7 20 40]))))
    (is (= [6 50 :start] (after (assoc squat :set_at "2027-02-20T10:00:00Z") 6 60 held))
        "a weight set by hand counts")))

(deftest the-next-weight
  (testing "without a log"
    (is (= [3 6 50 :start] (next-time squat 6)))
    (is (= [3 6 nil :find] (next-time (dissoc squat :kg) 6))))
  (testing "all repetitions done"
    (is (= [3 6 62.5 :up] (next-time squat 6 (log 3 6 60 [6 60 nil] [6 60 nil] [6 60 nil]))) "left unknown")
    (is (= [3 6 62.5 :up] (next-time squat 6 (log 3 6 60 [6 60 4] [6 60 3] [6 60 2]))) "2 left in the last set")
    (is (= [3 6 60 :close] (next-time squat 6 (log 3 6 60 [6 60 3] [6 60 2] [6 60 1]))) "1 left")
    (is (= [3 6 57.5 :up] (next-time squat 6 (log 3 6 60 [6 55 nil] [6 55 nil] [6 55 nil]))) "lighter than planned")
    (is (= [3 6 62.5 :up] (next-time squat 6 (log 3 6 60 [8 40 nil] [6 60 nil] [6 60 nil] [6 60 nil])))
        "a set to warm up doesn't count")
    (is (= [3 6 62.5 :up] (next-time squat 6 (log 3 6 60 [6 60 nil] [6 60 nil] [6 60 nil] [3 70 nil])))
        "nor does a heavy one on top")
    (is (= [3 6 67.5 :up] (next-time squat 6 (log 3 6 nil [6 65 nil] [6 65 nil] [6 65 nil]))) "weight found by trying")
    (is (= [3 10 60 :start] (next-time squat 10 (log 3 10 nil [10 40 nil] [10 50 nil] [10 60 2]))) "going up to it")
    (is (= [3 10 50 :start] (next-time squat 10 (log 3 10 nil [10 40 nil] [10 50 nil] [7 60 0]))) "one step too far")
    ;; 60 × 42 / 38 = 66.3
    (is (= [3 6 65 :phase] (next-time squat 6 (log 3 10 nil [10 40 nil] [10 50 nil] [10 60 2]))) "into the next phase")
    (is (= [3 10 nil :find] (next-time (assoc squat :kg nil) 10 (log 3 10 nil [10 nil] [10 nil] [10 nil])))
        "no weight written down: still to be found"))
  (testing "missed"
    (is (= [3 6 60 :missed] (next-time squat 6 (log 3 6 60 [6 60 0] [5 60 0] [4 60 0]))) "the same again")
    (is (= [3 6 60 :missed] (next-time squat 6 (log 3 6 60 [6 60 nil] [6 60 nil]))) "a set left out")
    (is (= [3 6 95 :less] (next-time squat 6 (log 3 6 100 [5 100 0] [5 100 0] [5 100 0]) (log 3 6 100 [5 100 0])))
        "twice: 5% less")
    (is (= [3 6 17.5 :less] (next-time squat 6 (log 3 6 20 [5 20 0]) (log 3 6 20 [5 20 0]))) "rounded down to a step")
    (is (= [3 6 100 :missed] (next-time squat 6 (log 3 6 100 [5 100 0]) (log 3 6 95 [5 95 0]))) "at another weight")
    (is (= [3 6 100 :missed] (next-time squat 6 (log 3 6 100 [5 100 0])
                                        (log 3 6 100 [6 100 1] [6 100 1] [6 100 1]))) "only once in a row"))
  (testing "a new phase: weight × (1 + limit/30) = new weight × (1 + (repetitions + 2)/30), rounded down to a step"
    ;; 60 × 1.4 / 1.2667 = 66.3; 60 × 42 / 36 = 70.0; 60 × 38 / 36 = 63.3
    (is (= [3 6 65 :phase] (next-time squat 6 (log 3 10 60 [10 60 nil] [10 60 nil] [10 60 nil]))))
    (is (= [3 4 70 :phase] (next-time squat 4 (log 3 10 60 [10 60 4] [10 60 4] [10 60 4]))) "never more than 2 left")
    (is (= [3 4 62.5 :phase] (next-time squat 4 (log 3 10 60 [10 60 0] [9 60 0] [8 60 0]))) "from what was managed")
    ;; 80 × 36 / 42 = 68.6
    (is (= [3 10 67.5 :phase] (next-time squat 10 (log 3 4 80 [4 80 2] [4 80 2] [4 80 2]))) "a new program: lighter")))

(deftest sets-repetitions-and-hands-on
  (let [plank {:exercise "plank" :sets 3 :reps 30} pullup {:exercise "pullup" :sets 3 :reps 5}
        held  (log 3 6 60 [6 60 2] [6 60 2] [6 60 2])]
    (is (= [3 35 nil :up] (next-time plank 6 (log 3 30 nil [30 nil] [30 nil] [30 nil]))) "seconds in fives")
    (is (= [3 60 nil :top] (next-time plank 6 (log 3 60 nil [60 nil] [60 nil] [60 nil]))))
    (is (= [3 6 nil :up] (next-time pullup 6 (log 3 5 nil [5 nil] [5 nil] [5 nil]))) "the phase is for heavy ones only")
    (is (= [3 5 nil :missed] (next-time pullup 6 (log 3 5 nil [5 nil] [4 nil] [3 nil]))))
    (is (= [3 20 nil :top] (next-time pullup 6 (log 3 20 nil [20 nil] [20 nil] [20 nil]))))
    (is (= 2 (:sets (strength/target squat {:equipment "gym" :reps 4 :keep? true}))) "two sets while keeping")
    (testing "what the athlete set by hand counts until the next log"
      (is (= [3 6 40 :start] (next-time (assoc squat :kg 40 :set_at "2027-01-11T08:00:00Z") 6 held)))
      (is (= [3 6 62.5 :up] (next-time (assoc squat :kg 40 :set_at "2027-01-09T08:00:00Z") 6 held))))
    (testing "without equipment only the repetitions grow"
      (is (= {:sets 3 :reps 11 :kg nil :change :up}
             (strength/target {:exercise "split" :sets 3 :reps 10}
                              {:equipment "none" :reps nil :logs [(log 3 10 nil [10 nil] [10 nil] [10 nil])]}))))
    (testing "an exercise of the athlete's own"
      (let [swing {:exercise "own" :name "Kettlebell swing" :sets 3 :reps 12}]
        (is (= [3 13 nil :up] (next-time swing 6 (log 3 12 nil [12 nil] [12 nil] [12 nil]))))
        (is (= [3 12 18.5 :up] (next-time swing 6 (log 3 12 nil [12 16 nil] [12 16 nil] [12 16 nil])))
            "weight counts once there was some")
        (is (= 16 (:kg (strength/target (assoc swing :kg 16) {:equipment "none" :logs []})))
            "with a weight of their own")))))

(deftest legs-rest-before-the-goal
  (are [exercise days rests?] (= rests? (strength/rests? {:exercise exercise} "gym" days))
    "squat" 10 true, "squat" 0 true, "squat" 11 false, "squat" nil false, "squat" -1 false
    "calf" 5 true, "pullup" 5 false, "plank" 5 false, "airsquat" 5 false)
  (is (false? (strength/rests? {:exercise "split"} "none" 5)) "nothing heavy about it without weights"))

(def ^:private good
  {:A [squat {:exercise "rdl" :sets 3 :reps 6 :kg 50} {:exercise "plank" :sets 2 :reps 30}]
   :B [{:exercise "split" :sets 3 :reps 6} {:exercise "own" :name "Swing" :sets 3 :reps 12}]})

(deftest what-a-program-must-look-like
  (is (nil? (strength/error good)))
  (is (= [] (strength/warnings good "gym")))
  (are [sessions] (string? (strength/error sessions))
    (assoc good :B [])
    (dissoc good :B)
    (update good :A conj squat)
    (update good :B conj {:exercise "own" :name " swing " :sets 1 :reps 1})
    (update good :A conj {:exercise "flying" :sets 3 :reps 6})
    (update good :A conj {:exercise "own" :name "" :sets 3 :reps 6})
    (assoc-in good [:A 0 :sets] 0)
    (assoc-in good [:A 0 :sets] 7)
    (assoc-in good [:A 0 :reps] 51)
    (assoc-in good [:A 0 :reps] 6.5)
    (assoc-in good [:A 0 :kg] -5)
    (assoc-in good [:A 0 :kg] "50")
    (assoc good :A (mapv #(hash-map :exercise % :sets 1 :reps 5) (take 9 (keys strength/exercises)))))
  (is (nil? (strength/error (assoc-in good [:A 2 :reps] 90))) "seconds may be more than repetitions")
  (testing "warnings"
    (is (= 1 (count (strength/warnings good "dumbbells"))) "no barbell at home")
    (is (= 3 (count (strength/warnings {:A [{:exercise "pushup" :sets 3 :reps 10}]
                                        :B [{:exercise "row" :sets 3 :reps 8}]} "gym"))) "no knees, hips or trunk")
    (is (= 1 (count (strength/warnings (assoc good :A (mapv #(assoc % :sets 6) (concat (:A good) (:B good)))) "gym")))
        "too long")))

(deftest minutes-of-a-session
  ;; 8 to warm up, 3 + 3 sets of 3 min and 2 of 1.7
  (is (= 29 (strength/minutes (:A good)))))

(deftest what-is-always-in-stays
  (let [before (assoc-in good [:A 1 :pin] true)
        pinned (get-in before [:A 1])]
    (is (= [squat pinned] (:A (strength/with-pinned before {:A [squat] :B (:B good)} "gym"))) "put back when left out")
    (is (= [squat] (:A (strength/with-pinned before {:A [squat] :B (:B good)} "none"))) "but not without a barbell")
    (is (= [pinned] (:A (strength/with-pinned before {:A [{:exercise "rdl" :sets 1 :reps 6 :kg 20}] :B (:B good)}
                                                   "gym")))
        "unchanged when kept")
    (is (= (:B good) (:B (strength/with-pinned before {:A [squat] :B (:B good)} "gym"))))))

(deftest claude-answers-with-the-weights-of-today
  (let [stored {:exercise "squat" :sets 3 :reps 10 :kg 50 :set_at "2027-01-11T08:00:00Z"}
        calf   {:exercise "calf" :sets 3 :reps 10 :kg 16}
        shown  {:A [(assoc stored :target {:sets 3 :reps 6 :kg 72.5}) (assoc calf :target {:sets 3 :reps 10 :kg 20})]
                :B []}
        answer (fn [e & [equipment]] (-> (strength/with-details shown {:A [] :B [e]} (or equipment "gym") "later")
                                         :B first
                           (select-keys [:kg :reps :set_at])))]
    (testing "today's values repeated: the log goes on"
      (is (= {:kg 50 :reps 10 :set_at "2027-01-11T08:00:00Z"}
             (answer {:exercise "squat" :sets 2 :reps 10 :kg 72.5})
             (answer {:exercise "squat" :sets 2 :reps 10 :kg nil}))
          "the repetitions of a heavy exercise belong to the phase")
      (is (= {:kg 16 :reps 10} (answer {:exercise "calf" :sets 3 :reps 10 :kg 20}))))
    (testing "others count from now on"
      (is (= {:kg 40 :reps 10 :set_at "later"} (answer {:exercise "squat" :sets 3 :reps 10 :kg 40})))
      (is (= {:kg 20 :reps 15 :set_at "later"} (answer {:exercise "calf" :sets 3 :reps 15 :kg 20}))))
    (testing "a heavy exercise whose weight isn't known yet, and without weights at all"
      (let [shown  {:A [{:exercise "split" :sets 3 :reps 10 :target {:sets 3 :reps 13 :kg nil}}] :B []}
            answer (fn [reps equipment] (-> {:A [{:exercise "split" :sets 3 :reps reps :kg nil}] :B []}
                                            (#(strength/with-details shown % equipment "later")) :A first :set_at))]
        (is (= [nil nil "later"] [(answer 10 "gym") (answer 13 "none") (answer 10 "none")]))))
    (is (= {:kg nil :reps 8} (answer {:exercise "row" :sets 3 :reps 8 :kg nil})) "a new exercise as it is")))

(deftest every-exercise-is-complete
  (doseq [[id {:keys [move with]}] strength/exercises]
    (is (and move (seq with) (every? strength/equipment-ids with)) id))
  (doseq [equipment strength/equipment-ids]
    (is (empty? (strength/warnings {:A (for [id (strength/offered equipment)] {:exercise id :sets 0})
                                    :B []} equipment))
        (str "a whole program is possible with " equipment))))

;; ---------------------------------------------------------------------------
;; A short day, the way up to the weight, and only today

(deftest the-short-version
  (is (= ["squat" "bridge"]
         (map :exercise (strength/short-version [{:exercise "squat"} {:exercise "split" :rest true} {:exercise "bridge"}
                                                 {:exercise "plank"}]))) "the first two that aren't left out")
  (is (= [{:exercise "squat"}] (strength/short-version [{:exercise "squat"}])))
  (is (= 26 (strength/minutes (strength/short-version (:A (sports/suggestion :running "gym")))))
      "two exercises of 3 sets: 6 x 3 + 8.5"))

(deftest warming-up
  (testing "5 at half, 3 at three quarters, rounded down by hand to what can be loaded"
    (are [id kg expected] (= expected (map (juxt :reps :kg) (strength/warm-up {:exercise id} kg)))
      "squat"  100  [[5 50] [3 75]]
      "squat"  62.5 [[5 30] [3 45]]    ; 31.25 and 46.875
      "rdl"    35   [[5 20] [3 25]]    ; 17.5 is less than the bar, 26.25
      "squat"  25   [[5 20]]           ; both would be the bar
      "squat"  20   []                 ; the bar is the working weight
      "goblet" 14   [[5 6] [3 10]]     ; 7 and 10.5 in steps of 2
      "split"  2    []
      "squat"  nil  []
      "calf"   40   []                 ; not a heavy one
      "own"    80   [])))

(deftest swaps-for-today
  (let [session [{:exercise "squat"} {:exercise "rdl"} {:exercise "plank"}]]
    (is (= ["goblet" "airsquat"] (strength/swaps (first session) session "gym" nil)))
    (is (= ["airsquat"] (strength/swaps {:exercise "goblet"} [{:exercise "goblet"}] "none" nil)))
    (is (= ["airsquat"] (strength/swaps {:exercise "squat"} session "gym" 5))
        "nothing heavy for the legs before the goal")
    (is (= [] (strength/swaps {:exercise "own" :name "Swing"} session "gym" nil)) "nobody knows its movement")))
