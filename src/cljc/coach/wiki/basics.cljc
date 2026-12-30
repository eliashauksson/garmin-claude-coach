(ns coach.wiki.basics
  "The wiki's page Shared basics, from GENERAL in training-principles.md. Texts only; `coach.wiki.pages` explains the keys."
  (:require [coach.i18n :refer [tk]]
            [coach.wiki.findings :as findings]))

(def page
  {:id "basics" :title (tk "Shared basics")
   :intro (tk "These rules apply to every sport unless its own page adds or replaces a rule. Most come from the book \"Training for the Uphill Athlete\". A label shows how well studies support a rule, or that the app chose the figure itself.")
   :sections
   [{:id "decides" :title (tk "What decides")
     :items
     [{:text (tk "You build your aerobic base first. Intensity can sharpen the base you already have, but it can never replace it.")
       :src "Aerobic base first"}
      {:text (tk "Training regularly matters more than any single session. Claude favours the option that keeps you training next week.")
       :src "Consistency > single sessions"}
      {:text (tk "Claude always builds up cautiously. When in doubt, Claude chooses the lighter load because doing too little costs you little, while injury or overtraining can cost you weeks. The exception is an ultra, where too little training is a risk of its own.")
       :src "Conservative build always"}
      {:text (tk "Your body adapts during recovery. Claude tailors your training to your thresholds, your training history and how you respond.")
       :src "Adaptation happens in recovery"}
      {:text (tk "When rules conflict, your health and injury prevention come first, followed in order by recovery, consistency, your aerobic base, training specific to your goal and intensity.")
       :src "health/injury > recovery"}]}
    {:id "zones" :title (tk "Zones and how to steer")
     :items
     [{:text (tk "Your aerobic threshold is the top of zone 2, where you can still speak comfortably in full sentences. Your lactate threshold is about the hardest effort you can hold steadily for 30–60 minutes.")
       :grade :b :src "AeT = top of Z2"}
      {:text (tk "Your test results take priority over Garmin estimates, which Claude marks as estimates. Until you test your aerobic threshold, Claude puts it 10–15% below your lactate threshold heart rate, favouring the easier end. Claude recalculates your zones after every test.")
       :grade :d :src "Use tested values"}
      {:text (tk "Claude plans your training load by the time you spend in each zone, not by distance.")
       :src "Plan load in time per zone"}
      {:text (tk "The gap between your threshold heart rates, as a percentage of your lactate threshold heart rate, shows how well developed your aerobic base is. The book calls a wide gap aerobic deficiency syndrome (ADS). Claude assesses each sport separately and only uses a tested aerobic threshold.")
       :src "gap = (LT_HR"}
      {:text (tk "With a gap above 15%, 95–100% of your training stays below or in Z1–Z2, with no Z3–Z5 sessions. Hill sprints, strides and strength training are still allowed. Closing the gap takes months, and Claude explains why you hold off on intensity. The book draws this line at 10%, but no study sets a figure.")
       :grade :d :src "gap >15% = ADS"}
      {:text (tk "While the gap is above 10%, you repeat your aerobic threshold test every 4–6 weeks.")
       :grade :d :src "gap >15% = ADS"}
      {:text (tk "With a gap of 10–15%, your aerobic base comes first. At least 90% of your training stays below or in Z1–Z2, and you do at most 1 hard session a week in that sport, first in Z3, later in Z4.")
       :grade :d :src "gap >10–15%"}
      {:text (tk "With a gap of at most 10%, you gradually add Z3, then Z4, then Z5. Most of your training stays in Z1–Z2.")
       :src "gap ≤10%"}
      {:text (tk "Until you test your aerobic threshold, Claude draws no conclusion from the gap. Claude plans the test for the next suitable week and at most 1 hard session a week until then. Your athlete file can lower that limit but not raise it.")
       :grade :d :src "Untested AeT (estimated"}]
     :table
     {:head ["Zone" (tk "Heart rate")]
      :rows
      [{:cells [(tk "Recovery zone")
                (tk "below Z1")]
        :src "Rec: <Z1"}
       {:cells ["Z1"
                (tk "at least 10% below your aerobic threshold")]
        :src "Z1: ≤ AeT"}
       {:cells ["Z2"
                (tk "from 10% below your aerobic threshold up to the threshold itself")]
        :src "Z2: AeT−10%"}
       {:cells ["Z3"
                (tk "above your aerobic threshold to just below your lactate threshold")]
        :src "Z3: AeT →"}
       {:cells ["Z4"
                (tk "around your lactate threshold")]
        :src "Z4: ≈LT"}
       {:cells ["Z5"
                (tk "above your lactate threshold")]
        :src "Z5: >LT"}]}}
    {:id "week" :title (tk "The week")
     :items
     [{:text (tk "In the base period, if you have no wide gap between your thresholds, you spend 80–90% of your training time in Z1–Z2. With a gap above 10% it's at least 90%.")
       :src "Base (non-ADS)"}
      {:text (tk "In the specific period, most of your training stays in Z1–Z2. You do at most 2 hard sessions a week. It's 1 until you test your aerobic threshold, or with a gap above 10% between your thresholds. You always start rested and never do them on consecutive days.")
       :grade :d :src "Specific: Z1–Z2 still majority"}
      {:text (tk "On easy days planned for Z1–Z2, keep the effort easy throughout and stay out of Z3.")
       :src "Easy must stay easy"}
      {:text (tk "Your long session takes at most 30–35% of your weekly endurance time. Long runs have their own limit on the page Running. For an ultra or expedition, Claude may plan long days back to back.")
       :grade :d :src "Long session ≤30–35%"}
      {:text (tk "After a hard or long day, you train easily, rest or do strength work only. You have at least 1 rest day a week.")
       :grade :d :src "Hard/long day"}
      {:text (tk "Other sports count towards your aerobic training load by zone, but not towards time in your own sport. In the specific period, they can't replace training in your sport.")
       :src "Counts toward aerobic load by zone"}]}
    {:id "growth" :title (tk "How fast to grow")
     :items
     [{:text (tk "Your training grows by at most 10% from your last normal week, not a recovery week. The limit rises to 15–20% only if you train under 5 hours a week or return to a volume you held recently. From year to year, the limit is about 10%.")
       :grade :d :src "Weekly increase ≤10%"}
      {:text (tk "After 3 weeks of building up, you have 1 recovery week. If you're older, under heavy stress or coming back from illness, it's 2 weeks of building up to 1 of recovery. You keep 50–70% of your usual volume and a little intensity.")
       :grade :d :src "Recovery week: 3:1"}
      {:text (tk "After a break shorter than 1 week, you restart at 80% of your usual volume. After 1–3 weeks off, you restart at 50–70% and build back up over 2–3 weeks.")
       :src "Return after break"}
      {:text (tk "If you have a fever or an illness with symptoms below the neck, stop training until it's gone. Then train easily for several days.")
       :src "Return after break"}]}
    {:id "periods" :title (tk "The periods to the goal")
     :items
     [{:text (tk "During the 2–8 weeks of transition, you recover with easy aerobic activity without a fixed schedule and work on general strength.")
       :src "Transition 2–8 wk"}
      {:text (tk "During the 8–24 weeks of base training, you build volume, move from maximum strength to muscular endurance and work on closing any wide gap between your thresholds. You add Z3, then Z4, only without a wide gap.")
       :src "Base 8–24 wk"}
      {:text (tk "During the 6–10 weeks of the specific period, you match your event's terrain, duration, intensity, food and equipment in training. Your volume levels off or falls slightly.")
       :src "Specific 6–10 wk"}
      {:text (tk "Your taper lasts 1–3 weeks, longer for longer events. By race week, you train at about 40–60% of your usual volume and keep short bursts of intensity.")
       :src "Taper 1–3 wk"}
      {:text (tk "If time is short, Claude shortens your base, never your taper, and explains what you lose. You get a full build-up for an A race and a short taper of 3–5 days for a B race. A C race counts as a training day.")
       :src "Short on time"}]}
    {:id "strength" :title (tk "Strength")
     :items
     [{:text (tk "Strength training is central all year, even for long endurance events. You always keep at least 1 session a week to maintain your strength.")
       :src "Strength training is a year-round"}
      {:text (tk "In transition and early base, you build general strength with high repetitions, core work, single-leg exercises and mobility. After the block of maximum strength, and with enough base, you build muscular endurance (ME) over 6–10 weeks, 1–2 times weekly, for example carrying weight uphill.")
       :grade :c :src "Sequence: general strength"}
      {:text (tk "In base, you train maximum strength twice weekly for 8–12 weeks with 3–5 heavy repetitions and long rests.")
       :grade :b :src "Sequence: general strength"}
      {:text (tk "You can finish an easy session with 6–10 hill sprints of 8–10 seconds at full effort on a steep slope, recovering fully for 2–3 minutes between sprints. These are allowed even with a wide gap between your thresholds.")
       :src "Hill sprints: 6–10"}
      {:text (tk "Claude plans strength on easy days and keeps maximum strength and muscular endurance out of the 48 hours before a hard session or race. If both fall on one day, do the endurance session first and strength some hours later. During your taper and busy racing periods, 1 short session a week with heavy weights maintains your strength. Older athletes may need 2.")
       :grade :b :src "Scheduling: strength on easy days"}]}
    {:id "stretching" :title (tk "Stretching")
     :items
     [{:text (tk "Stretching makes you more flexible. A routine isn't a training session: it adds no load, and a rest day stays a rest day. Strength training through the full range of motion gains about as much.")
       :grade :a :src "Purpose: range of motion"}
      {:text (tk "Claude doesn't promise you fewer injuries, less soreness, faster recovery or a better posture from stretching. Studies don't support that.")
       :grade :b :src "Never promise fewer injuries"}
      {:text (tk "Claude suggests 4 routines a week: 3 in the evening of about 15 minutes and 1 in the morning of about 7. In weeks with 2 strength sessions it is 2 or 3 routines, as strength training makes you more flexible too. Gains level off at about 10 minutes a week per muscle.")
       :grade :d :src "Dose (d): 4 routines"}
      {:text (tk "You hold stretches in the evening, after your last session. Stretching a muscle for more than 60 seconds costs 4–7.5% of its strength right afterwards, so in the morning you only move.")
       :grade :a :src "Timing: held stretches"}
      {:text (tk "The choice of stretches fits your sport and your goal. It rests on coaching practice, as hardly any trial compared routines.")
       :grade :c :src "Choice: fits the sport"}
      {:text (tk "There is no routine on race day or while you are ill. Leave out stretches on a spot that hurts, and never make up a routine.")
       :src "None on race day"}]}
    {:id "tests" :title "Tests"
     :items
     [{:text (tk "Every 4–8 weeks in base, warm up for 10–15 minutes, then hold a steady pace or power for 60 minutes from your estimated aerobic threshold heart rate. Compare average heart rate across halves. A rise under 3.5% means retest higher, 3.5–5% confirms your estimate and over 5% puts your threshold lower.")
       :grade :c :src "AeT drift"}
      {:text (tk "Claude plans this test every 6 weeks by default.")
       :grade :d :src "AeT drift"}
      {:text (tk "Every 8–12 weeks or at the start of a training block, go as hard as you can for 30 minutes alone. Your average heart rate over the last 20 minutes approximates your lactate threshold heart rate.")
       :grade :b :src "LT: 30 min solo"}
      {:text (tk "Test after a rest day or an easy day. Claude flags and rejects results affected by heat, altitude, illness, poor sleep, dehydration or fatigue.")
       :src "Invalid if heat"}]}
    {:id "warning" :title (tk "Warning signs")
     :items
     [{:text (tk "Watch for signs of fatigue: a resting heart rate at least 5 beats per minute above normal for 2 days or more, HRV below your normal range for several days, several bad nights, an unusually high or low heart rate at an easy pace, intervals in which your heart rate no longer rises, easy training that feels hard, legs that stay heavy, little motivation or falling performance.")
       :src "Fatigue flags (≥2"}
      {:text (tk "With 2 or more of these signs, you train less. How you feel outweighs good numbers. Garmin's training readiness, Body Battery and training status only support the picture.")
       :src "Fatigue flags (≥2"}
      {:text (tk "If you have 1 bad day, switch to easy training or rest and keep the week's structure.")
       :src "1 bad day"}
      {:text (tk "If the signs last several days, you spend the rest of the week recovering. Claude reduces next week's training too.")
       :src "Multi-day flags"}
      {:text (tk "Never pile up missed sessions or make up lost training time. Claude moves a hard session only if the spacing between hard and easy days still works.")
       :src "Missed sessions"}
      {:text (tk "If you feel sharp, localised or worsening pain, distinct from muscle soreness, stop what provokes it and switch to a gentle activity that doesn't hurt. See a professional if it lasts more than about a week.")
       :src "Pain (not soreness"}
      {:text (tk "If you have chest pain, faint, feel your heart race or stumble, or get unusually short of breath, stop at once. See a doctor before you train again.")
       :grade :b :src "Heart: chest pain"}
      {:text (tk "Missed periods, unwanted weight loss, repeated illness, a bone injury or lasting fatigue can mean that you eat too little for your training. Your load then stays where it is. Eat more around training and see a doctor.")
       :grade :b :src "Eating too little"}
      {:text (tk "Stress from work, military service, travel, exams or poor sleep reduces how much training you can handle, so Claude lowers your load.")
       :src "Life stress"}]}
    {:id "sure" :title (tk "How sure is this")
     :intro (tk "Rules without a label draw on the book and established coaching practice. A label shows how well studies support a rule, or that the app chose the figure itself. You'll find the research for your sport on its page.")}
    {:id "studies" :title (tk "Research findings")
     :intro (tk "Most shared rules come from the book. These studies from several sports deal with the same questions. We read most of the papers only as abstracts.")
     :items
     [findings/easy-share
      {:text (tk "In 371 people, the threshold heart rate in running didn't predict the one on the bike, or the other way round. That's why the thresholds are tested in each sport.")
       :grade :b :also "Threshold heart rate was 14–15 bpm lower on the bike"
       :links [["Roecker et al. 2003" "https://doi.org/10.1055/s-2003-39087"]]}
      findings/ten-percent
      findings/single-run
      findings/strength
      {:text (tk "In 18 trained cyclists, the point where talking stopped being comfortable matched the first threshold on average.")
       :grade :b :also "The talk test found the first threshold"
       :links [["Rodríguez-Marroyo et al. 2013" "https://doi.org/10.1519/jsc.0b013e3182736af3"]]}
      {:text (tk "Heavy strength training made runners more economical than jumping exercises did. Loads of at least 90% of the maximum and longer programmes helped most.")
       :grade :a :also "Heavy strength training beat jumping"
       :links [["Eihara et al. 2022" "https://doi.org/10.1186/s40798-022-00511-1"]]}
      {:text (tk "Experts of the International Olympic Committee agree on the signs and consequences of eating too little for your training.")
       :grade :b :also "Low energy intake was common in competitive riders"
       :links [["Mountjoy et al. 2023" "https://doi.org/10.1136/bjsports-2023-106994"]]}
      findings/taper]
     :links [findings/document]}]})
