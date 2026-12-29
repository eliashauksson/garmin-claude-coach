(ns coach.strength-sports
  "Pure. The strength exercises suggested for each main sport, why, and what the research says. What the page proposes
  without Claude, and what Claude starts from (coach.strength-plan). The sources are in docs/research/sport-training.md,
  \"Strength\"."
  (:require [coach.i18n :refer [tk]]
            [coach.strength :as strength]))

(def sports
  "Main sport -> :science for the page, and the sessions for a gym as [exercise sets repetitions why]. The repetitions
  of the heavy ones follow the phase."
  {:running
   {:science (tk "Heavy lifting makes runners a little more economical: loads of at least 80% of the maximum helped, lighter ones showed no clear effect. In a trial with 325 new runners, those who trained hips and trunk had about a third fewer leg injuries. Trials test whole programs, so nobody knows how much each exercise adds.")
    :A [["squat" 3 10 (tk "Heavy leg work for better running economy")]
        ["rdl" 3 10 (tk "Strong back of the thighs for climbs and speed")]
        ["calf" 3 10 (tk "The calves carry the largest load when you run")]
        ["plank" 2 30 (tk "Trunk and hips: fewer injuries in new runners")]]
    :B [["split" 3 10 (tk "One leg at a time, as in running")]
        ["stepup" 3 10 (tk "For climbing, and for braking on the way down")]
        ["calf" 3 10 (tk "Twice a week, so that the tendon adapts")]
        ["deadbug" 2 8 (tk "A quiet trunk while your legs work")]]}
   :cycling
   {:science (tk "In 17 studies with 262 cyclists, heavy leg training improved time trials and efficiency, though the certainty is low. Typical were about 4 leg exercises with 3 to 4 sets, twice a week. Hinge, row and trunk are added from coaching practice.")
    :A [["squat" 3 10 (tk "The basic exercise in most cycling trials")]
        ["split" 3 10 (tk "Each leg pushes alone, as on the pedal")]
        ["calf" 3 10 (tk "Part of the programs in the trials")]
        ["deadbug" 2 8 (tk "A steady trunk on the saddle")]]
    :B [["rdl" 3 10 (tk "Hips and back, which cycling trains little")]
        ["stepup" 3 10 (tk "Force from a deep hip angle")]
        ["row" 3 8 (tk "Upper back against the bent position")]
        ["plank" 2 30 (tk "Hips stay still when you push hard")]]}
   :swimming
   {:science (tk "Swimming plus strength training beat swimming alone in most studies, but no kind of strength training was clearly best, and nearly all swimmers were young competitors. For adults the evidence is weaker.")
    :A [["pullup" 3 5 (tk "The pull through the water")]
        ["squat" 3 10 (tk "Starts and turns")]
        ["pushup" 3 10 (tk "Balance to all the pulling")]
        ["rotate" 2 15 (tk "Keeps the small shoulder muscles strong")]]
    :B [["row" 3 8 (tk "Shoulder blades back and down")]
        ["rdl" 3 10 (tk "Starts, turns and a long body line")]
        ["rotate" 2 15 (tk "Keeps the small shoulder muscles strong")]
        ["plank" 2 30 (tk "A straight position in the water")]]}
   :mountain
   {:science (tk "Strength plus endurance training improved marching with a pack in 10 studies, all with soldiers. The choice of step-ups, squats, hinge, calves and trunk is coaching practice; it was not tested on hikers.")
    :A [["stepup" 3 10 (tk "The movement of climbing, and slow lowering for the way down")]
        ["rdl" 3 10 (tk "Hips and back under a pack")]
        ["calf" 3 10 (tk "Steep ground")]
        ["plank" 2 30 (tk "Holds the pack steady")]]
    :B [["squat" 3 10 (tk "Strong thighs for long descents")]
        ["split" 3 10 (tk "Balance on one leg")]
        ["calf" 3 10 (tk "Steep ground")]
        ["deadbug" 2 8 (tk "A steady trunk")]]}
   :triathlon
   {:science (tk "In a trial with 25 long-distance triathletes, 26 weeks of strength training (first 8 to 12 repetitions, then 1 to 6 heavy ones) improved bike and run economy. The group without it didn't improve.")
    :A [["squat" 3 10 (tk "For bike and run")]
        ["pullup" 3 5 (tk "The pull through the water")]
        ["calf" 3 10 (tk "Running off the bike")]
        ["deadbug" 2 8 (tk "A steady trunk in all three sports")]]
    :B [["rdl" 3 10 (tk "Hips and back of the thighs")]
        ["split" 3 10 (tk "One leg at a time")]
        ["rotate" 2 15 (tk "Keeps the small shoulder muscles strong")]
        ["plank" 2 30 (tk "Trunk and hips")]]}})

(def ^:private instead
  "What takes an exercise's place without a gym: [with dumbbells, without equipment]."
  {"squat"  ["goblet" "airsquat"]
   "rdl"    ["rdldb" "bridge"]
   "pullup" ["row" "birddog"]
   "row"    ["row" "birddog"]
   "rotate" ["rotate" "hipside"]})

(defn- for-equipment [equipment id]
  (case equipment
    "gym"       id
    "dumbbells" (get-in instead [id 0] id)
    "none"      (get-in instead [id 1] id)))

(defn of "The entry of a main sport; one without its own trains like a runner." [sport]
  (get sports sport (:running sports)))

(defn suggestion
  "The sessions suggested for `sport` with `equipment`: {:A [entry] :B [entry]}. The weights are open: the athlete finds
  them in the first session."
  [sport equipment]
  (into {} (for [letter strength/letters]
             [letter (->> (letter (of sport))
                          (mapv (fn [[id sets reps why]]
                                  (let [now (for-equipment equipment id)]
                                    {:exercise now :sets sets :reps (if (= "pullup" id) (if (= now id) reps 8) reps)
                                     :kg nil :why why})))
                          (reduce (fn [out e] (if (some #(strength/same-exercise? e %) out) out (conj out e))) []))])))
