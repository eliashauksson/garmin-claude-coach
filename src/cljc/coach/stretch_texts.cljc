(ns coach.stretch-texts
  "Pure. The words of the stretching routines (S32): how each stretch is done, what you feel, common mistakes and an
  easier version, the names of the routines, and why they were chosen, with sources. The research behind them:
  docs/research/sport-training.md, Stretching. Not checked by a physiotherapist."
  (:require [coach.i18n :refer [tk]]))

(def stretches
  "id (`stretching/stretches`) -> :name, what it :works on, :how in steps, :feel, :mistakes, with an :id where
  the figure shows it (resources/public/figures/stretches.js), and :easier."
  {"calf_straight"
   {:name (tk "Calf stretch, straight knee") :works (tk "Calf")
    :how [(tk "Stand facing a wall with your hands on it.")
          (tk "Step one foot well back and keep that knee straight.")
          (tk "Press the back heel down and lean forward from the ankle.")]
    :feel (tk "A steady pull in the upper, thick part of the back leg's calf.")
    :mistakes [{:id "heel" :what (tk "The back heel lifts.")
                :fix (tk "Take a shorter step back until the heel stays down.")}
               {:what (tk "The back foot turns out.")
                :fix (tk "Point the toes straight at the wall.")}]
    :easier (tk "Stand closer to the wall.")}
   "calf_bent"
   {:name (tk "Calf stretch, bent knee") :works (tk "Lower calf")
    :how [(tk "Start as in the straight-knee stretch, with a shorter step.")
          (tk "Bend the back knee and keep the heel down.")
          (tk "Move the knee forward over the toes.")]
    :feel (tk "A deeper, lower pull, just above the Achilles tendon.")
    :mistakes [{:id "cave" :what (tk "The knee falls inwards.")
                :fix (tk "Guide it over the second toe.")}
               {:what (tk "You push into sharp pain at the tendon.")
                :fix (tk "Ease off. A stretch pulls, it never stings.")}]
    :easier (tk "Bend the knee less.")}
   "hip_flexor"
   {:name (tk "Half-kneeling hip flexor stretch") :works (tk "Front of the hip")
    :how [(tk "Kneel on one knee with the other foot in front.")
          (tk "Tighten the buttock of the kneeling side and tuck your tailbone under.")
          (tk "Shift your weight a little forward and stay tall.")]
    :feel (tk "A pull at the front of the hip and the top of the thigh on the kneeling side.")
    :mistakes [{:id "arch" :what (tk "The lower back arches.")
                :fix (tk "Tuck the tailbone first, then move forward. A few centimetres are enough.")}
               {:what (tk "The knee hurts on the floor.")
                :fix (tk "Put a folded towel under it.")}]
    :easier (tk "Hold on to a chair and only tuck the tailbone.")}
   "quad_stand"
   {:name (tk "Standing quad stretch") :works (tk "Front of the thigh")
    :how [(tk "Stand next to a wall or chair and hold on with one hand.")
          (tk "Bend the other knee and take hold of the ankle behind you.")
          (tk "Draw the heel towards your buttock and tuck your tailbone under.")]
    :feel (tk "A pull along the front of the thigh, from the hip to above the knee.")
    :mistakes [{:id "knee" :what (tk "The knee moves forward or out to the side.")
                :fix (tk "Keep both knees next to each other, pointing to the floor.")}
               {:id "arch" :what (tk "The lower back arches.")
                :fix (tk "Tighten your belly and the buttock of that leg.")}]
    :easier (tk "Loop a towel around the ankle, or lie on your side.")}
   "ankle_front"
   {:name (tk "Front of the ankles") :works (tk "Front of the ankles")
    :how [(tk "Kneel with the tops of your feet flat on the mat.")
          (tk "Sit back slowly towards your heels.")
          (tk "Keep your weight on your hands or thighs as long as you need to.")]
    :feel (tk "A pull across the top of the feet and the front of the ankles.")
    :mistakes [{:what (tk "The feet turn in or out.")
                :fix (tk "Keep them straight behind your knees.")}
               {:what (tk "Pressure in the knees.")
                :fix (tk "Put a cushion between your heels and buttocks, or stop here.")}]
    :easier (tk "Put a rolled towel under your ankles.")}
   "hamstring_strap"
   {:name (tk "Hamstring stretch with a strap") :works (tk "Back of the thigh")
    :how [(tk "Lie on your back with a strap or towel around one foot.")
          (tk "Raise that leg with the knee almost straight.")
          (tk "Pull until you feel the stretch and let the other leg rest on the floor.")]
    :feel (tk "A pull in the middle of the back of the thigh.")
    :mistakes [{:id "hips" :what (tk "The buttocks lift off the floor.")
                :fix (tk "Lower the leg until they lie flat again.")}
               {:what (tk "Tingling in the foot or a pull behind the knee.")
                :fix (tk "Relax the foot and bend the knee slightly.")}]
    :easier (tk "Bend the leg that lies on the floor.")}
   "figure_four"
   {:name (tk "Figure four on your back") :works (tk "Buttock")
    :how [(tk "Lie on your back with both knees bent.")
          (tk "Rest one ankle on the other thigh, just above the knee.")
          (tk "Hold the lower thigh with both hands and draw it towards you.")]
    :feel (tk "A pull deep in the buttock of the crossed leg.")
    :mistakes [{:what (tk "The head and shoulders lift.")
                :fix (tk "Put a pillow under your head or hold a strap around the thigh.")}
               {:what (tk "Pressure in the knee.")
                :fix (tk "Keep the crossed foot flexed and pull less.")}]
    :easier (tk "Leave the lower foot on the floor and push the crossed knee gently away.")}
   "adductor_rock"
   {:name (tk "Inner thigh rock on all fours") :works (tk "Inner thigh")
    :how [(tk "Start on hands and knees and stretch one leg out to the side, foot flat.")
          (tk "Move your hips slowly back towards your heel.")
          (tk "Come forward again and repeat.")]
    :feel (tk "A pull on the inside of the straight leg as you move back.")
    :mistakes [{:id "round" :what (tk "The back rounds.")
                :fix (tk "Stop moving back as soon as it does.")}]
    :easier (tk "Make the movement smaller.")}
   "child_reach"
   {:name (tk "Child's pose with a side reach") :works (tk "Side of the back")
    :how [(tk "Kneel, sit back towards your heels and stretch your arms out in front.")
          (tk "Walk both hands to one side.")
          (tk "Breathe into the long side of your ribs.")]
    :feel (tk "A long pull from the hip to the armpit.")
    :mistakes [{:what (tk "The hips lift and move with the hands.")
                :fix (tk "Keep them heavy over your heels.")}
               {:what (tk "The knees hurt.")
                :fix (tk "Put a cushion between your heels and buttocks.")}]
    :easier (tk "Rest your forehead on a cushion.")}
   "open_book"
   {:name (tk "Open book") :works (tk "Upper back and chest")
    :how [(tk "Lie on your side with knees bent and arms stretched out in front.")
          (tk "Open the upper arm in a wide arc to the other side and follow it with your eyes.")
          (tk "Breathe out, stay for a moment and return.")]
    :feel (tk "A turn in the upper back and a light pull across the chest.")
    :mistakes [{:what (tk "The knees slide apart.")
                :fix (tk "Press them together or put a cushion between them.")}
               {:what (tk "The arm is forced to the floor.")
                :fix (tk "Turn from the ribs. The arm need not touch.")}]
    :easier (tk "Rest your hand on your ribs instead of stretching the arm.")}
   "chest_door"
   {:name (tk "Chest stretch at a door frame") :works (tk "Chest")
    :how [(tk "Place your forearm on a door frame, elbow at shoulder height.")
          (tk "Step forward with the leg of the same side.")
          (tk "Turn your chest gently away from the arm.")]
    :feel (tk "A pull across the chest, not in the shoulder joint.")
    :mistakes [{:what (tk "The shoulder rises to the ear.")
                :fix (tk "Let it sink before you turn.")}
               {:what (tk "A pinch at the front of the shoulder.")
                :fix (tk "Lower the elbow a little.")}]
    :easier (tk "Turn less.")}
   "shoulder_cross"
   {:name (tk "Arm across the chest") :works (tk "Back of the shoulder")
    :how [(tk "Bring one arm across your chest.")
          (tk "Hold it above the elbow with the other hand.")
          (tk "Draw it closer and keep the shoulder low.")]
    :feel (tk "A pull at the back of the shoulder.")
    :mistakes [{:id "turn" :what (tk "The body turns along.")
                :fix (tk "Keep your chest facing forward.")}]
    :easier (tk "Hold the arm lower.")}
   "cat_cow"
   {:name (tk "Cat and cow") :works (tk "Spine")
    :how [(tk "Start on hands and knees, hands under your shoulders.")
          (tk "Breathe out and round your back from the tailbone to the head.")
          (tk "Breathe in and let the belly sink while you look forward.")]
    :feel (tk "Easy movement along the whole back. It shouldn't pull hard.")
    :mistakes [{:what (tk "Only the neck moves.")
                :fix (tk "Start each movement at the tailbone.")}
               {:what (tk "The elbows bend.")
                :fix (tk "Push the floor away.")}]
    :easier (tk "Make the movement smaller.")}
   "ankle_rock"
   {:name (tk "Knee to wall") :works (tk "Ankle")
    :how [(tk "Kneel in front of a wall with one foot a hand's width away from it.")
          (tk "Push the knee forward until it touches the wall, heel down.")
          (tk "Go back and repeat.")]
    :feel (tk "Movement in the front of the ankle and a light pull in the lower calf.")
    :mistakes [{:id "heel" :what (tk "The heel lifts.")
                :fix (tk "Move the foot closer to the wall.")}
               {:what (tk "The knee falls inwards.")
                :fix (tk "Guide it over the second toe.")}]
    :easier (tk "Move the foot closer to the wall.")}
   "lunge_turn"
   {:name (tk "Lunge with a turn") :works (tk "Hips and upper back")
    :how [(tk "Take a long step forward and lower the back knee.")
          (tk "Put both hands on the floor inside the front foot.")
          (tk "Open the arm next to the front leg towards the ceiling, then lower it.")]
    :feel (tk "The front of the back hip opens, and your upper back turns.")
    :mistakes [{:what (tk "The hips turn along.")
                :fix (tk "Keep the front knee over the foot.")}]
    :easier (tk "Rest your hands on a step or a chair.")}})

(def props {:wall (tk "a wall or door frame") :mat (tk "a mat") :strap (tk "a strap or towel")})

(def routines
  {"legs" (tk "Legs") "mountain" (tk "Legs for the mountains") "hips" (tk "Hips and back")
   "shoulders" (tk "Shoulders and upper back") "allround" (tk "All-round") "morning" (tk "Morning mobility")})

(def times {:evening (tk "Evening") :morning (tk "Morning")})

(def stiff-areas
  {"calves" (tk "Calves") "hips" (tk "Front of the hips") "hams" (tk "Back of the thighs") "glutes" (tk "Buttocks")
   "back" (tk "Upper back") "chest" (tk "Chest and shoulders")})

(defn- doi [id] (str "https://doi.org/" id))

(def ^:private triathlon
  {:why (tk "One routine takes the most useful stretches of the three sports, to save time.")
   :evidence [{:grade "C" :text (tk "No stretching trial with triathletes or duathletes was found. The routine is put together from the single sports.")}]})

(def sports
  "Main sport -> :why its routine, and the :evidence with its limits; :grade as in the training principles."
  {:running
   {:why (tk "Calves, hips and the backs of the thighs carry most of the work in running. For a goal in the hills, the routine adds the ankles and the front of the thighs.")
    :evidence
    [{:grade "C" :text (tk "Which muscles to stretch comes from coaching practice. No trial that compares routines for runners was found.")}
     {:grade "A" :text (tk "Stretching wasn't shown to prevent running injuries (6 trials with 5130 people, most of them soldiers).")
      :url (doi "10.1002/14651858.CD001256.pub2")}
     {:grade "B" :text (tk "Stretching before a run didn't change running economy (15 small studies). Little is known about months of stretching.")
      :url (doi "10.1186/s40798-025-00859-0")}
     {:grade "B" :text (tk "Three weeks of hip flexor stretches improved the range of stiff hips, but people ran the same way (20 people).")
      :url (doi "10.1519/JSC.0000000000002586")}
     {:grade "A" :text (tk "Calf stretches add about 2 to 3° at the ankle (5 trials). It is unclear whether you notice it.")
      :url (doi "10.1136/bjsm.2006.029348")}]}
   :mountain
   {:why (tk "Steep ground bends the ankle further, and descents load the front of the thighs.")
    :evidence
    [{:grade "C" :text (tk "No stretching trial with hikers, mountaineers or ski tourers was found. The choice is coaching practice.")}
     {:grade "B" :text (tk "A review for trail runners calls the evidence on stretching against overuse injuries conflicting.")
      :url (doi "10.1016/j.asmr.2021.09.032")}
     {:grade "B" :text (tk "Gentle stretching is the usual way to end a muscle cramp on the way.")
      :url (doi "10.4085/1062-6050-0696.20")}]}
   :cycling
   {:why (tk "On the bike your hips stay bent and your upper back rounded, so the routine opens both.")
    :evidence
    [{:grade "C" :text (tk "No trial that tests a stretching routine for cyclists was found. The choice is coaching practice.")}
     {:grade "B" :text (tk "Cyclists with looser hamstrings sit on the bike the same way (96 riders), so hamstrings aren't in this routine.")
      :url (doi "10.2478/v10078-011-0035-8")}
     {:grade "B" :text (tk "Riders with back pain bend their lower back more on the bike, and lower handlebars add to it (8 studies). A check of your position comes before stretching.")
      :url (doi "10.1177/1941738116676260")}]}
   :swimming
   {:why (tk "The routine works on the shoulders, chest and upper back, and on ankles that point well for the kick.")
    :evidence
    [{:grade "B" :text (tk "Strength and stretching together improved the shoulder posture of swimmers, stretching alone the range (11 studies, mostly of low quality). Less pain wasn't shown.")
      :url (doi "10.3390/ejihpe12060044")}
     {:grade "B" :text (tk "Taped, stiffer ankles slowed the underwater kick. Stretching them once didn't make swimmers faster (10 swimmers).")
      :url (doi "10.3389/fspor.2022.948034")}
     {:grade "C" :text (tk "Strength for the back of the shoulder matters at least as much.")}]}
   :triathlon triathlon
   :duathlon triathlon})

(def general
  "What is known about stretching in any sport."
  [{:grade "A" :text (tk "Stretching makes you more flexible, stiff people most. Gains level off at about 10 minutes a week per muscle (189 studies).")
    :url (doi "10.1007/s40279-024-02143-9")}
   {:grade "B" :text (tk "Experts don't recommend it as a general protection against injuries, for faster recovery or for a better posture (20 experts, 2025).")
    :url (doi "10.1016/j.jshs.2025.101067")}
   {:grade "A" :text (tk "It wasn't shown to reduce sore muscles after training (11 small trials, very low certainty).")
    :url (doi "10.3389/fphys.2021.677581")}
   {:grade "A" :text (tk "Stretching a muscle for more than 60 seconds costs 4 to 7.5% of its strength right afterwards. That is why long holds are in the evening, after your training.")
    :url (doi "10.3389/fphys.2019.01468")}
   {:grade "A" :text (tk "Strength training makes you about as flexible as stretching (11 trials).")
    :url (doi "10.3390/healthcare9040427")}])
