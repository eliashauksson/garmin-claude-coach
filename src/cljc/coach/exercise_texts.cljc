(ns coach.exercise-texts
  "What the app says about each exercise of coach.strength: its name, what it trains, how it is done, what it should
  feel like, common mistakes with their remedy, and an easier version. A mistake's :id is the pose that shows it on
  the figure (resources/public/figures/strength.js, held together by coach.figures-test). Shown by
  coach.views.figure."
  (:require [coach.i18n :refer [tk]]))

(def texts
  {"squat"
   {:name (tk "Back squat")
    :works (tk "Thighs and buttocks")
    :how [(tk "Bar on your upper back, feet a little wider than your hips, toes turned out slightly.")
          (tk "Breathe in and tighten your belly as if someone were about to poke it.")
          (tk "Sit down between your heels until your thighs are about level with the floor.")
          (tk "Push the floor away and stand up. Breathe out near the top.")]
    :feel (tk "Your thighs and buttocks do the work, and your whole foot stays pressed into the floor. You shouldn't feel it in your lower back or as a pinch in the knee.")
    :mistakes [{:id "cave" :what (tk "Knees fall inwards")
                :fix (tk "Push your knees out over your little toes on the way up. If they still fall in, take less weight.")}
               {:id "round" :what (tk "The back rounds")
                :fix (tk "Tighten your belly before each repetition, and stop a little higher, where your back stays firm.")}
               {:id "heels" :what (tk "Heels lift off")
                :fix (tk "Keep the weight on the middle of your foot. Small plates under your heels help if your ankles are stiff.")}]
    :easier (tk "Squat with one dumbbell in front of your chest (goblet squat), or sit down onto a bench and stand up again.")}
   "goblet"
   {:name (tk "Goblet squat")
    :works (tk "Thighs and buttocks")
    :how [(tk "Hold one dumbbell upright, close to your chest.")
          (tk "Stand a little wider than your hips, toes turned out slightly.")
          (tk "Sit down between your heels, with your chest up, until your thighs are about level.")
          (tk "Push the floor away and stand up.")]
    :feel (tk "Thighs and buttocks, with the belly working to keep you upright.")
    :mistakes [{:id "cave" :what (tk "Knees fall inwards")
                :fix (tk "Push your knees out over your little toes. At the bottom, your elbows can touch the inside of your knees.")}
               {:id "round" :what (tk "The back rounds")
                :fix (tk "Hold the dumbbell close, lift your chest, and go less deep.")}
               {:id "heels" :what (tk "Heels lift off")
                :fix (tk "Keep the weight on the middle of your foot. Small plates under your heels help if your ankles are stiff.")}]
    :easier (tk "Without weight, or down onto a chair.")}
   "airsquat"
   {:name (tk "Squat without weight")
    :works (tk "Thighs and buttocks")
    :how [(tk "Stand a little wider than your hips, toes turned out slightly.")
          (tk "Stretch your arms forward for balance as you go down.")
          (tk "Sit down between your heels, with your chest up, until your thighs are about level.")
          (tk "Take three seconds to go down, then stand up quickly.")]
    :feel (tk "Thighs and buttocks. If it stays easy, go down even more slowly.")
    :mistakes [{:id "cave" :what (tk "Knees fall inwards")
                :fix (tk "Push your knees out over your little toes. At the bottom, your elbows can touch the inside of your knees.")}
               {:id "round" :what (tk "The back rounds")
                :fix (tk "Lift your chest, look ahead, and go less deep.")}
               {:id "heels" :what (tk "Heels lift off")
                :fix (tk "Keep the weight on the middle of your foot. Small plates under your heels help if your ankles are stiff.")}]
    :easier (tk "Down onto a chair, or with a hand on a table.")}
   "rdl"
   {:name (tk "Romanian deadlift")
    :works (tk "Back of the thighs, buttocks and back")
    :how [(tk "Stand tall with the bar in front of your thighs, feet as wide as your hips.")
          (tk "Bend your knees a little and keep them like that.")
          (tk "Push your hips straight back, as if closing a door with them. The weight slides down along your legs.")
          (tk "Stop when the back of your thighs pulls, usually just below the knee. Bring your hips forward again.")]
    :feel (tk "A strong pull along the back of your thighs on the way down, and your buttocks on the way up. Your lower back holds still and shouldn't burn.")
    :mistakes [{:id "round" :what (tk "The back rounds")
                :fix (tk "Pull your shoulder blades down and tighten your belly. Stop higher, as soon as your back wants to bend.")}
               {:id "far" :what (tk "The weight drifts away from the legs")
                :fix (tk "Keep it touching your thighs and shins all the way. That keeps the strain off your back.")}
               {:id "bend" :what (tk "It turns into a squat")
                :fix (tk "Your hips go back, not down. Your shins stay almost upright.")}]
    :easier (tk "With two light dumbbells, or first without weight, with your back to a wall that your hips touch.")}
   "rdldb"
   {:name (tk "Romanian deadlift with dumbbells")
    :works (tk "Back of the thighs, buttocks and back")
    :how [(tk "Stand tall, a dumbbell in each hand in front of your thighs.")
          (tk "Bend your knees a little and keep them like that.")
          (tk "Push your hips straight back, as if closing a door with them. The weight slides down along your legs.")
          (tk "Stop when the back of your thighs pulls, usually just below the knee. Bring your hips forward again.")]
    :feel (tk "A strong pull along the back of your thighs on the way down, and your buttocks on the way up. Your lower back holds still and shouldn't burn.")
    :mistakes [{:id "round" :what (tk "The back rounds")
                :fix (tk "Pull your shoulder blades down and tighten your belly. Stop higher, as soon as your back wants to bend.")}
               {:id "far" :what (tk "The weight drifts away from the legs")
                :fix (tk "Keep it touching your thighs and shins all the way. That keeps the strain off your back.")}
               {:id "bend" :what (tk "It turns into a squat")
                :fix (tk "Your hips go back, not down. Your shins stay almost upright.")}]
    :easier (tk "Without weight, with your back to a wall that your hips touch.")}
   "hipthrust"
   {:name (tk "Hip thrust")
    :works (tk "Buttocks and back of the thighs")
    :how [(tk "Sit in front of a bench with your shoulder blades on its edge. The bar lies in the fold of your hips, with a pad under it.")
          (tk "Feet flat and as wide as your hips, so that your shins are upright at the top.")
          (tk "Push through your heels and lift your hips until body and thighs form a line.")
          (tk "Squeeze your buttocks for a second, chin towards your chest, then lower slowly.")]
    :feel (tk "Your buttocks, clearly, at the top. Not your lower back.")
    :mistakes [{:id "arch" :what (tk "The lower back arches")
                :fix (tk "Stop when your body is a line. Pull your ribs down and tighten your belly before you lift.")}
               {:id "far" :what (tk "The feet are too far away")
                :fix (tk "Move them closer until your shins are upright at the top.")}]
    :easier (tk "Without a bar, or lying on the floor.")}
   "bridge"
   {:name (tk "Bridge on one leg")
    :works (tk "Buttocks and back of the thighs")
    :how [(tk "Lie on your back with one foot flat on the floor, close to your buttocks.")
          (tk "Stretch the other leg out in line with the thigh.")
          (tk "Push through your heel until shoulders, hips and knee form a line.")
          (tk "Hold for a second and lower slowly. Do all repetitions, then change legs.")]
    :feel (tk "The buttock of the leg on the floor. A cramp in the back of the thigh means your foot is too far away.")
    :mistakes [{:id "arch" :what (tk "The lower back arches")
                :fix (tk "Stop when your body is a line. Pull your ribs down and tighten your belly before you lift.")}
               {:id "far" :what (tk "The foot is too far away")
                :fix (tk "Move it closer until your shin is upright at the top.")}]
    :easier (tk "With both feet on the floor.")}
   "split"
   {:name (tk "Bulgarian split squat")
    :works (tk "Thigh and buttock of the front leg")
    :how [(tk "Put the top of your back foot on a bench. Your front foot stands about two foot lengths ahead of it.")
          (tk "Keep most of your weight on the front leg.")
          (tk "Lower yourself straight down until your front thigh is about level.")
          (tk "Push up through the whole front foot. Do all repetitions, then change legs.")]
    :feel (tk "The thigh and buttock of the front leg. The back leg only balances, though a light stretch at the front of its hip is normal.")
    :mistakes [{:id "cave" :what (tk "The knee falls inwards")
                :fix (tk "Steer the knee over your second toe. Hold on to something if you wobble.")}
               {:id "lean" :what (tk "The chest drops forward")
                :fix (tk "Look ahead and take less weight. A slight lean is fine.")}
               {:id "near" :what (tk "The front foot is too close")
                :fix (tk "Step further forward until your heel stays down at the bottom.")}]
    :easier (tk "Both feet on the floor in a long step, without weight, one hand on a wall.")}
   "stepup"
   {:name (tk "Step-up")
    :works (tk "Thigh and buttock of the upper leg")
    :how [(tk "Stand in front of a box about as high as your knee or a little lower.")
          (tk "Put one whole foot on it.")
          (tk "Stand up with the strength of the upper leg.")
          (tk "Come down slowly, taking about three seconds. Do all repetitions, then change legs.")]
    :feel (tk "The thigh and buttock of the leg on the box, above all on the slow way down.")
    :mistakes [{:id "cave" :what (tk "The knee falls inwards")
                :fix (tk "Steer the knee over your second toe. Hold on to something if you wobble.")}
               {:id "lean" :what (tk "You throw yourself up with your upper body")
                :fix (tk "Keep your chest up and barely push off with the lower foot. If that isn't possible, use a lower box.")}]
    :easier (tk "A normal stair step, without weight.")}
   "lunge"
   {:name (tk "Lunge backwards")
    :works (tk "Thigh and buttock of the front leg")
    :how [(tk "Stand tall, feet as wide as your hips.")
          (tk "Take a long step back and lower your back knee until it almost touches the floor.")
          (tk "Your weight stays on the front foot.")
          (tk "Push yourself back up with the front leg. Do all repetitions, then change legs.")]
    :feel (tk "The thigh and buttock of the front leg.")
    :mistakes [{:id "cave" :what (tk "The knee falls inwards")
                :fix (tk "Steer the knee over your second toe. Hold on to something if you wobble.")}
               {:id "lean" :what (tk "The chest drops forward")
                :fix (tk "Look ahead and take less weight. A slight lean is fine.")}]
    :easier (tk "A shorter step and less deep, one hand on a wall.")}
   "calf"
   {:name (tk "Calf raise on a step")
    :works (tk "Calves")
    :how [(tk "Stand on a step with the front half of your feet, heels in the air.")
          (tk "Rise as high as you can and hold for a second.")
          (tk "Lower slowly, for about three seconds, until your heels are below the step.")
          (tk "Touch a wall with one hand if you need balance.")]
    :feel (tk "Your calves working at the top and a stretch in them at the bottom. A sharp pain in the Achilles tendon means stop.")
    :mistakes [{:id "short" :what (tk "Only half the movement")
                :fix (tk "All the way up and all the way down. Better less weight and the full way.")}
               {:id "knees" :what (tk "Bouncing out of the knees")
                :fix (tk "Keep your knees straight, so that only your ankles move.")}]
    :easier (tk "On the floor instead of a step, without weight.")}
   "calfseat"
   {:name (tk "Calf raise sitting")
    :works (tk "Deep calves")
    :how [(tk "Sit on a bench with the front half of your feet on a low step, a dumbbell on each knee.")
          (tk "Lift your heels as high as you can and hold for a second.")
          (tk "Lower slowly, for about three seconds, until your heels are below the step.")]
    :feel (tk "The lower part of your calves, close to the Achilles tendon. A sharp pain in the tendon means stop.")
    :mistakes [{:id "short" :what (tk "Only half the movement")
                :fix (tk "All the way up and all the way down. Better less weight and the full way.")}]
    :easier (tk "Without weight, feet on the floor.")}
   "hipside"
   {:name (tk "Leg raise lying on your side")
    :works (tk "Side of the hips")
    :how [(tk "Lie on your side, the lower leg bent, the upper one straight.")
          (tk "Lift the upper leg, heel first, toes pointing forward.")
          (tk "Stop when your hip wants to tip, and lower slowly. Do all repetitions, then change sides.")]
    :feel (tk "The outside of the upper hip, behind the bone. Not the front of your thigh.")
    :mistakes [{:id "roll" :what (tk "The hip tips backwards")
                :fix (tk "Stack one hip above the other, and lift less high.")}
               {:id "front" :what (tk "The leg drifts forward")
                :fix (tk "Keep it in line with your body, or a little behind it.")}]
    :easier (tk "With both knees bent, lift only the upper knee.")}
   "deadbug"
   {:name (tk "Dead bug")
    :works (tk "Deep belly muscles")
    :how [(tk "Lie on your back, arms up, hips and knees bent at right angles.")
          (tk "Press your lower back gently into the floor.")
          (tk "Slowly stretch out one arm and the opposite leg while you breathe out.")
          (tk "Come back and change sides.")]
    :feel (tk "Your belly, deep and steady. Your lower back stays on the floor and feels nothing.")
    :mistakes [{:id "arch" :what (tk "The lower back lifts off")
                :fix (tk "Stretch out only as far as your back stays down. A smaller movement is the better one here.")}]
    :easier (tk "Move only the legs, or tap the floor with a heel instead of stretching the leg.")}
   "birddog"
   {:name (tk "Bird dog")
    :works (tk "Trunk, back and buttocks")
    :how [(tk "On hands and knees, hands under your shoulders, knees under your hips.")
          (tk "Tighten your belly and slowly stretch out one arm and the opposite leg.")
          (tk "Hold for a second with your back level, then change sides.")]
    :feel (tk "A steady belly and the buttock of the stretched leg.")
    :mistakes [{:id "arch" :what (tk "The lower back arches")
                :fix (tk "Lift the leg only as high as your hips.")}
               {:id "twist" :what (tk "The body turns to one side")
                :fix (tk "Imagine a glass of water on your lower back. Move more slowly.")}]
    :easier (tk "Stretch out only the leg, and keep both hands down.")}
   "plank"
   {:name (tk "Side plank")
    :works (tk "Side of the trunk and hips")
    :how [(tk "Lie on your side, elbow under your shoulder, legs straight.")
          (tk "Lift your hips until your body is a straight line.")
          (tk "Hold and keep breathing.")
          (tk "Change sides.")]
    :feel (tk "The side of your trunk facing the floor, and the outside of that hip. Your shoulder holds but shouldn't hurt.")
    :mistakes [{:id "sag" :what (tk "Hips sink")
                :fix (tk "End the hold when they sink. Three short holds are better than one long, crooked one.")}
               {:id "bend" :what (tk "Hips drift backwards")
                :fix (tk "Push them forward, as if standing with your back against a wall.")}]
    :easier (tk "With bent knees, so that you support yourself on elbow and knee.")}
   "frontplank"
   {:name (tk "Front plank")
    :works (tk "Front of the trunk")
    :how [(tk "On your forearms and toes, elbows under your shoulders.")
          (tk "Tighten belly and buttocks until your body is a straight line.")
          (tk "Look at the floor, hold, and keep breathing.")]
    :feel (tk "Your belly, more and more. If you feel your lower back, stop and rest.")
    :mistakes [{:id "sag" :what (tk "Hips sink")
                :fix (tk "Tighten your buttocks. End the hold when they sink again.")}
               {:id "pike" :what (tk "Hips too high")
                :fix (tk "Lower them until a broom would lie on your head, back and buttocks.")}]
    :easier (tk "On your knees instead of your toes.")}
   "pallof"
   {:name (tk "Pallof press with a band")
    :works (tk "Trunk against turning")
    :how [(tk "Fix a band at chest height and stand with your side to it, feet a little wider than your hips.")
          (tk "Hold it with both hands in front of your chest.")
          (tk "Push your hands straight forward and hold for two seconds.")
          (tk "Come back slowly. Do all repetitions, then turn round.")]
    :feel (tk "Your belly and sides holding against the pull. Your arms hardly work.")
    :mistakes [{:id "turn" :what (tk "The body turns with the band")
                :fix (tk "Take a lighter band or stand closer. Belt buckle and nose stay forward.")}
               {:id "lean" :what (tk "You lean back")
                :fix (tk "Pull your ribs down and bend your knees a little.")}]
    :easier (tk "A lighter band, or push your hands only half the way.")}
   "row"
   {:name (tk "One-arm row")
    :works (tk "Upper back and arm")
    :how [(tk "One knee and one hand on a bench, back flat like a table.")
          (tk "Let the dumbbell hang under your shoulder.")
          (tk "Pull your elbow back towards your hip.")
          (tk "Lower it slowly until your arm is straight. Do all repetitions, then change sides.")]
    :feel (tk "The muscles beside and below your shoulder blade, more than your upper arm.")
    :mistakes [{:id "twist" :what (tk "The upper body turns with it")
                :fix (tk "Keep both shoulders level with the floor. If you have to turn, the weight is too heavy.")}
               {:id "jerk" :what (tk "You pull with a swing")
                :fix (tk "Hold the top for a moment. If you can't, take less weight.")}]
    :easier (tk "Less weight, or a rubber band fixed in front of you.")}
   "pullup"
   {:name (tk "Pull-up")
    :works (tk "Upper back and arms")
    :how [(tk "Hang from the bar, hands a little wider than your shoulders.")
          (tk "Pull your shoulder blades down first.")
          (tk "Pull until your chin is over the bar.")
          (tk "Lower yourself slowly until your arms are straight.")]
    :feel (tk "The wide muscles below your armpits, then your arms.")
    :mistakes [{:id "half" :what (tk "Only half the way")
                :fix (tk "Straight arms at the bottom, chin over the bar at the top. Use a band for help rather than half the way.")}
               {:id "swing" :what (tk "Swinging up")
                :fix (tk "Cross your feet, tighten your belly, and wait until you hang still.")}]
    :easier (tk "With a rubber band under your knees, or pulldowns on a machine.")}
   "pulldown"
   {:name (tk "Pulldown")
    :works (tk "Upper back and arms")
    :how [(tk "Sit under the cable, hands on the bar a little wider than your shoulders.")
          (tk "Pull your shoulder blades down first.")
          (tk "Pull the bar to the top of your chest, elbows towards the floor.")
          (tk "Let it up slowly until your arms are straight.")]
    :feel (tk "The wide muscles below your armpits, then your arms.")
    :mistakes [{:id "half" :what (tk "Only half the way")
                :fix (tk "Straight arms at the top, the bar at your chest at the bottom. Take less weight if it doesn't reach.")}
               {:id "swing" :what (tk "You pull with a swing")
                :fix (tk "Lean back only slightly and keep your body still. If you have to swing, take less weight.")}]
    :easier (tk "Less weight.")}
   "pushup"
   {:name (tk "Push-up")
    :works (tk "Chest and back of the arms")
    :how [(tk "Hands a little wider than your shoulders, body in one line from head to heels.")
          (tk "Tighten belly and buttocks.")
          (tk "Lower yourself until your chest almost touches the floor, elbows at about 45 degrees.")
          (tk "Push the floor away.")]
    :feel (tk "Chest and the back of your arms, with a firm belly.")
    :mistakes [{:id "sag" :what (tk "Hips sink")
                :fix (tk "Tighten your buttocks. If your hips still sink, put your hands on a bench.")}
               {:id "flare" :what (tk "Elbows point straight out")
                :fix (tk "Bring them closer to your body. From above you look like an arrow, not a T.")}]
    :easier (tk "Hands on a bench or a table: the higher, the easier.")}
   "bench"
   {:name (tk "Bench press")
    :works (tk "Chest and back of the arms")
    :how [(tk "Lie on the bench, feet flat on the floor, eyes under the bar.")
          (tk "Pull your shoulder blades together and keep them there.")
          (tk "Lower the bar to the lower part of your chest, elbows at about 45 degrees.")
          (tk "Push it up until your arms are straight. With heavy weights, have someone stand behind you.")]
    :feel (tk "Your chest, then the back of your arms.")
    :mistakes [{:id "flare" :what (tk "Elbows point straight out")
                :fix (tk "Bring them closer to your body. It is easier on your shoulders.")}
               {:id "lift" :what (tk "Buttocks leave the bench")
                :fix (tk "Take less weight, and press your feet into the floor.")}]
    :easier (tk "With two dumbbells, or push-ups.")}
   "press"
   {:name (tk "Shoulder press")
    :works (tk "Shoulders and back of the arms")
    :how [(tk "Stand tall, a dumbbell in each hand at your shoulders.")
          (tk "Tighten belly and buttocks.")
          (tk "Push the weights straight up until your arms are stretched, next to your ears.")
          (tk "Lower them slowly.")]
    :feel (tk "Your shoulders, with a firm belly. Not a pinch at the top of the shoulder.")
    :mistakes [{:id "arch" :what (tk "The lower back arches")
                :fix (tk "Pull your ribs down and squeeze your buttocks. If your back still bends, take less weight.")}
               {:id "front" :what (tk "The weights drift forward")
                :fix (tk "Push them up over your shoulders, not in front of your face.")}]
    :easier (tk "Sitting, with lighter weights, or one arm at a time.")}
   "rotate"
   {:name (tk "Turning the arm out with a band")
    :works (tk "Small muscles behind the shoulder")
    :how [(tk "Fix a light band at elbow height, with your side to it.")
          (tk "Elbow at your side, bent at a right angle, hand in front of your belly.")
          (tk "Turn your forearm outwards.")
          (tk "Come back slowly. Do all repetitions, then change sides.")]
    :feel (tk "A small, tiring burn behind your shoulder. It never needs a strong band.")
    :mistakes [{:id "elbow" :what (tk "The elbow leaves the body")
                :fix (tk "Hold a rolled towel between elbow and ribs.")}
               {:id "turn" :what (tk "The whole body turns")
                :fix (tk "Stand still and move only the forearm. Take a lighter band.")}]
    :easier (tk "A lighter band, or lying on your side without weight.")}})
