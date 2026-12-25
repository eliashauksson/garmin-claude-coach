(ns coach.wiki.swimming
  "The wiki's page Swimming, from SWIMMING in training-principles.md. Texts only; `coach.wiki.pages` explains the keys."
  (:require [coach.i18n :refer [tk]]
            [coach.wiki.findings :as findings]))

(def page
  {:id "swimming" :title (tk "Swimming")
   :intro (tk "This page covers pool and open-water swimming. Shared basics also apply, but where the rules differ, this page takes priority. Critical swim speed (CSS) is your pace per 100 m from a test over 400 m and 200 m, and a label shows how well each rule is supported.")
   :sports [:swimming]
   :sections
   [{:id "decides" :title (tk "What decides")
     :items
     [{:text (tk "Your technique determines how much energy you use by shaping how much resistance you meet and how efficiently you propel yourself. Work on technique first in each session all year, with feedback from someone watching or from video.")
       :grade :b :src "Technique (drag"}]}
    {:id "zones" :title (tk "Zones and how to steer")
     :items
     [{:text (tk "Set your intensity by your CSS pace and how hard it feels. Use heart rate only as a cross-check because wrist sensors read low in water and chest straps lose the signal.")
       :grade :b :src "Set intensity by CSS pace"}
      {:text (tk "Maximum heart rate in swimming is about 7 beats per minute lower than in running for trained swimmers and 9–14 lower for triathletes and fitness swimmers. Use heart rates tested in the water.")
       :grade :b :src "Swim HRmax is"}
      {:text (tk "Without a test in the water, Claude takes 10 beats per minute off your thresholds on land and marks the values as estimates.")
       :grade :d :src "Swim HRmax is"}
      {:text (tk "With a CSS of 2:00 per 100 m, Z2 is about 2:15–2:21 per 100 m and steady Z4 about 2:02–2:06 per 100 m. How hard it feels takes priority over pace. If your stroke breaks down in Z2, swim repeats of 25–100 m with rests instead of swimming harder.")
       :grade :c :src "At CSS 2:00/100 m"}]
     :table
     {:head ["Zone" (tk "Share of CSS speed") (tk "Effort from 0 to 10")]
      :rows
      [{:cells [(tk "Recovery zone/Z1")
                (tk "Below 85%")
                (tk "At most 2")]
        :grade :d :src "Rec/Z1"}
       {:cells ["Z2"
                (tk "85–89%")
                (tk "At most 3")]
        :grade :d :src "Z2: 85–89%"}
       {:cells ["Z3"
                (tk "89–95%")
                "4–6"]
        :grade :d :src "Z3: 89–95%"}
       {:cells ["Z4"
                (tk "95–100%")
                (tk "About 7, above about 98% only in repeats with rests")]
        :grade :d :src "Z4: 95–100%"}
       {:cells ["Z5"
                (tk "Above 100%")
                "8–10"]
        :grade :d :src "Z5: >100%"}]}}
    {:id "week" :title (tk "The week")
     :items
     [{:text (tk "Your whole session counts as your watch records it, including rests at the wall.")
       :grade :d :src "Time: the whole session"}
      {:text (tk "For swimming alone, your longest swim is limited to half your weekly endurance time and at most 90 minutes, or 35% instead from about 4.3 hours a week. At 2, 3 and 5 hours a week, that gives 60, 90 and 105 minutes respectively. Below 3 swims a week, only the 90-minute or 35% limit applies, and two swims are about equally long.")
       :grade :d :src "Long session: longest swim"}]}
    {:id "sessions" :title (tk "Key sessions")
     :table
     {:head [(tk "Session") (tk "How long") "Zone" (tk "What for")]
      :rows
      [{:cells [(tk "Technique and recovery")
                "20–45 min"
                (tk "Recovery zone–Z1")
                (tk "Technique drills and 25–50 m repeats")]
        :grade :d :src "Technique/recovery"}
       {:cells [(tk "Aerobic endurance")
                "30–60 min"
                "Z1–Z2"
                (tk "100–400 m repeats with 10–20 s rest")]
        :grade :d :src "Aerobic: 30–60 min"}
       {:cells [(tk "Threshold")
                (tk "8–10 × 200 m with 30–45 s rest or 10–20 × 100 m with 15 s rest")
                (tk "Z4, at most CSS")
                (tk "Raises the pace you can hold, counts as hard")]
        :grade :c :src "Threshold: 8–10 × 200"}
       {:cells ["VO2max"
                (tk "5 × 3 min or 8 × 100 m with at least 30 s rest")
                "Z5"
                (tk "Raises your maximum oxygen uptake, counts as hard")]
        :grade :d :src "VO2max: 5 × 3 min"}
       {:cells ["Sprints"
                (tk "6–10 × 15–30 s with 2 min rest")
                "Z5"
                (tk "Speed, counts as hard")]
        :grade :b :src "Sprints: 6–10"}]}}
    {:id "growth" :title (tk "How fast to grow")
     :items
     [{:text (tk "For adults, swimming 2–3 times a week improves both fitness and swimming pace.")
       :grade :b :src "2–3 swims/wk improve"}
      {:text (tk "You gain more from swimming more often than from making individual swims longer.")
       :grade :c :src "2–3 swims/wk improve"}
      {:text (tk "In the pool and in open water, your longest swim grows by at most 10–15 minutes a week. The CSS test is long because of the rest, so it doesn't count as your longest swim.")
       :grade :d :src "Longest swim: ≤10–15"}
      {:text (tk "No weekly amount of swimming has been proven safe. Avoid sudden jumps in how much you swim.")
       :grade :b :src "No proven safe weekly volume"}
      {:text (tk "Increase your swimming by at most 10% a week, including after breaks and during training camps.")
       :grade :d :src "No proven safe weekly volume"}
      {:text (tk "In a small study of adult amateur swimmers, those swimming more than 5 km a week reported more shoulder pain. Watch your shoulders more closely above that distance, which serves as a guide rather than a limit.")
       :grade :b :src "In masters, >5 km/wk"}]}
    {:id "periods" :title (tk "The periods to the goal")
     :items
     [{:text (tk "In the base, you swim mostly in Z1–Z2, work on technique and do 1 threshold session a week.")
       :grade :b :src "Base: mostly Z1–Z2"}
      {:text (tk "In the specific period, you do 1–2 hard sessions a week, limited to 1 before the CSS test. For races up to 100–200 m, higher intensity can replace some volume. Distance races need the volume.")
       :grade :b :src "Specific: 1–2 hard/wk"}
      {:text (tk "Your taper lasts at most 21 days. You cut volume by 40–60% and keep the same intensity and frequency. The evidence comes from endurance athletes, and no trial with adult amateur swimmers was found.")
       :grade :a :src "Taper ≤21 d"}]}
    {:id "strength" :title (tk "Strength")
     :items
     [{:text (tk "Train your whole body with heavy weights 2 times a week. Add exercises to turn your upper arms outwards, draw your shoulder blades together and build endurance at the back of your shoulders. The evidence for heavy strength training is strongest in young competitive swimmers.")
       :grade :b :src "Strength 2×/wk, heavy"}]}
    {:id "tests" :title "Tests"
     :items
     [{:text (tk "Swimming has no aerobic threshold test, so you take the CSS test instead. Before it, you do at most 1 hard swim a week. Afterwards, the usual limits in Shared basics apply.")
       :grade :d :src "AeT test: swimming has none"}
      {:text (tk "The CSS test tells you nothing about the gap between your thresholds. A wide gap in running or cycling still allows you to do hard swims.")
       :grade :d :src "ADS: the CSS test"}
      {:text (tk "Allow about an hour in the pool. Warm up, swim 400 m all out, recover fully for about 30 minutes, mostly resting, then swim 200 m all out in the same pool and stroke, pushing off the wall both times. For CSS per 100 m, divide the difference between your 400 m and 200 m times by 2 and retest every 6–8 weeks.")
       :grade :b :src "Warm up; 400 m all-out"}
      {:text (tk "CSS differs from your lactate threshold pace. It's typically 1–5% faster than your fastest steady pace and you can hold it for about 15–40 minutes. Poor pacing on either swim spoils the result, changes below about 3% may be random, and adding an 800 m swim makes the test more accurate.")
       :grade :b :src "CSS is not LT"}]}
    {:id "warning" :title (tk "Warning signs")
     :items
     [{:text (tk "If your shoulder hurts, swim less, stop using paddles and check your technique. What Shared basics says about pain applies too.")
       :grade :d :src "Shoulder: pain"}
      {:text (tk "Adult amateur swimmers who also trained in other sports had fewer swimming injuries.")
       :grade :b :src "Other training besides swimming"}
      {:text (tk "Count your strokes per length at a fixed pace. If the count rises during an endurance set, slow down or end the set.")
       :grade :d :src "Count strokes per length"}
      {:text (tk "Track your progress by your CSS and your pace at the same perceived effort. Compare times from a 25 m pool only with times from another 25 m pool or the same one.")
       :grade :b :src "Progress: CSS"}]}
    {:id "pool" :title (tk "Pool")
     :from "POOL"
     :items
     [{:text (tk "For 50–100 m, practise sprints with full recovery, starts, turns and strength. For 200–400 m, work on your threshold and maximum oxygen uptake. For 800 m and longer, combine threshold work with plenty of aerobic swimming.")
       :grade :b :src "50–100 m: sprints"}
      {:text (tk "Your taper lasts 7–14 days, or 14–21 days for races of 800 m or longer or after a heavy training load.")
       :grade :d :src "Taper: 7–14 d"}
      {:text (tk "Adult amateur swimmers who swam more had faster times. The link grew stronger with age.")
       :grade :b :src "Masters: more volume"}]}
    {:id "open-water" :title (tk "Open water")
     :from "OPEN WATER (safety beats every training rule)"
     :intro (tk "In open water, your safety takes priority over every training rule on this page.")
     :items
     [{:text (tk "Never swim alone. Wear a brightly coloured cap, tow a swim float and plan where you can get out. Enter slowly and spend 1–2 minutes getting your breathing under control before you swim.")
       :grade :c :src "Never alone"}
      {:text (tk "Below 16 °C wear a wetsuit, and below 12 °C skip training swims.")
       :grade :d :src "Water <16 °C"}
      {:text (tk "Below about 15 °C keep swims short even in a wetsuit. Start with short cold swims and build up over at least 4 outings. If you shiver, feel numb or your stroke slows, get out, dry off and dress, as cooling continues on land.")
       :grade :b :src "Water <16 °C"}
      {:text (tk "After a cold swim, warm up slowly with warm clothes and a warm drink. Don't take a hot shower straight away.")
       :grade :c :src "After a cold swim"}
      {:text (tk "When you race, the event's own rules on water conditions and wetsuits take priority.")
       :grade :d :src "In a race the event's own"}
      {:text (tk "Above about 24 °C, leave off your wetsuit and swim more easily for less time. At 31 °C or above, stay out of the water.")
       :grade :b :src "Warm water"}
      {:text (tk "If you feel short of breath or have any other trouble breathing, stop swimming, get out of the water and get medical help.")
       :grade :b :src "Breathlessness or other"}
      {:text (tk "Stay out of open water with any respiratory infection, even if it only affects you above the neck.")
       :grade :b :src "Any airway infection"}
      {:text (tk "Breathing problems are more likely if you're a woman, over 60, have high blood pressure or heart disease, or have had breathing problems before, so get a medical check first. Mention asthma there, a weaker, unproven risk. Risk also rises if you haven't swum in open water this season, so start short and easy.")
       :grade :b :src "Higher risk of breathing"}
      {:text (tk "Practise in your race wetsuit and lift your head to see where you're swimming. Swim in open water at least 3 times before racing. Pool pace doesn't carry over, so go by how hard it feels.")
       :grade :c :src "Practise in race wetsuit"}
      {:text (tk "The fastest elite swimmers race 10 km at about 93% of CSS. As an amateur, start below that.")
       :grade :b :src "10 km pace"}
      {:text (tk "On swims longer than 90 minutes, practise taking in carbohydrates and avoid drinking too much.")
       :grade :b :src "Swims >90 min"}
      {:text (tk "Your taper lasts 1–3 weeks, depending on how long you'll be swimming in the race.")
       :grade :d :src "Taper 1–3 wk"}]}
    {:id "sure" :title (tk "How sure is this")
     :items
     [{:text (tk "No trials in adult amateurs were found on how to divide training between intensities, how to taper, how strength training affects swim times or how technique work compares with swimming more.")
       :also "In adult amateurs: trials of intensity distribution"}
      {:text (tk "No weekly swimming volume known to be safe for your shoulders was found, nor were heart rates for the thresholds specific to swimming.")
       :also "A safe weekly volume for the shoulder"}
      {:text (tk "If you train for swimming alone, your longest swim may take up to half your weekly training time, capped at 90 minutes. With two swims a week, one always takes at least half. No study has tested either limit.")
       :also "the longest swim may take up to half of the week's time, with a cap of 90"}]}
    {:id "studies" :title (tk "Research findings")
     :intro (tk "These are the most important studies behind this page, each with a link. Most trials are small and tested young, trained men, and we read most of the papers only as abstracts.")
     :items
     [{:text (tk "Immediate spoken feedback lengthened the stroke by 5–7% and raised speed by 2.9% over 25 m. In another study with 30 students, video worked better than spoken feedback.")
       :grade :b :also "Immediate spoken feedback raised stroke length"
       :links [["Zatoń & Szczepan 2014" "https://doi.org/10.2478/hukin-2014-0042"]
               ["Çelik et al. 2026" "https://doi.org/10.1371/journal.pone.0356397"]]}
      {:text (tk "Masters swimmers in the US who swam more had faster times, more so with age. That's an association and proves no cause.")
       :grade :b :also "More volume went with faster times in US masters"
       :links [["Lapierre et al. 2018" "https://doi.org/10.1055/a-0608-3568"]]}
      {:text (tk "The test for critical swim speed (CSS) repeats within about 4%. A third, longer swim makes its result more valid.")
       :grade :b :also "It repeats within about 4%"
       :links [["Scott et al. 2024" "https://doi.org/10.5114/jhk/170882"]
               ["Fernandes & Abraldes 2026" "https://doi.org/10.3390/sports14100419"]]}
      {:text (tk "CSS is faster than the pace you can hold steadily: by 3.2% in a 30-minute test and by about 5% in eight swimmers. Swimmers last about 14–39 minutes at it.")
       :grade :b :also "CSS is faster than the pace that can be held"
       :links [["Scott et al. 2024" "https://doi.org/10.5114/jhk/170882"]
               ["Dekerle et al. 2005" "https://doi.org/10.1055/s-2004-821227"]
               ["Dekerle et al. 2002" "https://doi.org/10.1055/s-2002-20125"]]}
      {:text (tk "In young swimmers, lactate stayed level over 10 × 200 m at CSS with 30–45 s rest. That's why this pace belongs in repeats with rest.")
       :grade :b :also "10 × 200 m at CSS with 30–45 s rest"
       :links [["Nikitakis et al. 2019" "https://doi.org/10.3390/sports7010025"]]}
      {:text (tk "Maximum heart rate in the water is about 7 beats per minute lower than in running for elite swimmers, and 9–14 lower for triathletes and fitness swimmers.")
       :grade :b :also "The maximum is about 7 bpm lower than running"
       :links [["Olstad et al. 2019" "https://doi.org/10.3390/sports7110235"]]}
      {:text (tk "In 19 swimmers, an optical sensor showed 148 instead of 159 beats per minute, and a chest strap recorded only 59% of the data.")
       :grade :b :also "An optical armband or wrist device read 148"
       :links [["Reynolds et al. 2026" "https://doi.org/10.70252/ijes2026701"]]}
      {:text (tk "Elite open-water swimmers spent 77% of their training time easy.")
       :grade :b :also "Reviewed elite programmes: sprinters polarized"
       :links [["Baldassarre et al. 2019" "https://doi.org/10.1123/ijspp.2017-0845"]]}
      {:text (tk "Strength, jump and core training made young competitive swimmers faster (37 studies), and strength with swimming beat swimming alone (27 studies). For masters, no trial with swim times was found.")
       :grade :b :also "Resistance, plyometric and core training improved"
       :links [["Mou et al. 2026" "https://doi.org/10.1186/s13102-026-01971-8"]
               ["Fone & van den Tillaar 2022" "https://doi.org/10.1186/s40798-022-00410-5"]]}
      {:text (tk "None of 80 possible causes of shoulder pain has strong evidence, and jumps in load are the most likely one. College swimmers had more injuries above 37 km a week or after sharp increases.")
       :grade :b :also "No strong evidence supports any of 80 risk factors"
       :links [["McKenzie et al. 2023" "https://doi.org/10.1111/sms.14454"]
               ["Pollen et al. 2022" "https://doi.org/10.4085/1062-6050-0135.21"]]}
      {:text (tk "Cold shock, with gasping, fast breathing and an irregular heartbeat, comes in the first seconds to minutes and causes many deaths. About four dips in cold water weaken it but don't remove it.")
       :grade :b :also "Cold shock (gasping, fast breathing"
       :links [["Leuci et al. 2026" "https://doi.org/10.1152/japplphysiol.00578.2026"]
               ["Knechtle et al. 2020" "https://doi.org/10.3390/ijerph17238984"]
               ["Barwood et al. 2024" "https://doi.org/10.1016/j.jtherbio.2023.103775"]]}
      {:text (tk "For 20 minutes of racing, a study of lean triathletes accepts water of 12 °C with a wetsuit and 16 °C without. At 10 °C with a wetsuit, 4 of 7 didn't finish.")
       :grade :b :also "For 20 minutes of racing, a study of lean triathletes"
       :links [["Saycell et al. 2018" "https://doi.org/10.1136/bjsports-2017-098914"]]}
      {:text (tk "Hypothermia also happens in mild water: in a 25 km race at 20–21 °C, 7 of 24 elite swimmers dropped out with it.")
       :grade :b :also "Hypothermia also happens in mild water"
       :links [["Drigny et al. 2021" "https://doi.org/10.1123/ijspp.2020-0875"]]}
      {:text (tk "In water near 31 °C, performance drops and the risk of overheating rises (20 studies).")
       :grade :b :also "Near 31 °C performance drops and the risk rises"
       :links [["Ramos da Silva et al. 2025" "https://doi.org/10.1007/s00421-025-05945-5"]]}
      {:text (tk "Fluid building up in the lungs while swimming (SIPE) was most strongly linked to an acute airway infection, then to an age of 61 and over, heart disease and being a woman (258 cases at a mass event in water of about 18 °C).")
       :grade :b :also "Swimming-induced pulmonary oedema (SIPE), 258 cases"
       :links [["Kristiansson et al. 2026" "https://doi.org/10.1016/j.chest.2026.02.039"]]}
      {:text (tk "After swimming 26 km, 36% of women and 8% of men had low blood sodium. Drinking too much is a real risk.")
       :grade :b :also "45 g of carbohydrate at two breaks helped"
       :links [["Wagner et al. 2012" "https://doi.org/10.1007/s00421-011-2070-5"]]}
      findings/taper]
     :links [findings/document]}]})
