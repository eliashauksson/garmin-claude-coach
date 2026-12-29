(ns coach.wiki.mountain
  "The wiki's page Mountain sports, from MOUNTAIN SPORTS in training-principles.md. Texts only; `coach.wiki.pages` explains the keys."
  (:require [coach.i18n :refer [tk]]
            [coach.wiki.findings :as findings]))

(def page
  {:id "mountain" :title (tk "Mountain sports")
   :intro (tk "This page covers mountaineering, ski touring and trekking. The shared basics and trail running rules apply too, but this page takes priority where they differ. A label shows how well each rule is supported.")
   :sports [:mountain]
   :sections
   [{:id "decides" :title (tk "What decides")
     :items
     [{:text (tk "Your maximum oxygen uptake and power at threshold per kg of combined body and gear weight matter most, then how long your legs resist fatigue. Claude builds your aerobic training volume first.")
       :grade :b :src "Performance = VO2max"}]}
    {:id "zones" :title (tk "Zones and how to steer")
     :items
     [{:text (tk "Claude tracks your time in each zone, metres of climbing and descent, and pack weight in kg. Climbing alone can't measure your load because the effort varies with the slope.")
       :grade :b :src "Load = time in zone"}
      {:text (tk "With a pack or on descents, your heart rate understates the work your muscles do. Include how hard it feels.")
       :grade :b :src "Pack and descent"}
      {:text (tk "Your aerobic power falls by about 6% per 1000 m of altitude. Use breathing and how hard it feels instead of your low-altitude heart rate or pace.")
       :grade :b :src "Altitude: aerobic power drops"}]}
    {:id "week" :title (tk "The week")
     :items
     [{:text (tk "Your long day has no fixed share of the week. Claude follows the trail running and mountain rules to extend it and plans an easy day afterwards.")
       :grade :c :src "Long session: no fixed share"}
      {:text (tk "During a multi-day event itself, the rest-day rule and the easy day after a long day don't apply. In training, keep consecutive long days in Z1–Z2 and follow them with easy days.")
       :grade :c :src "Rest day and easy day after"}]}
    {:id "sessions" :title (tk "Key sessions")
     :items
     [{:text (tk "Only when your thresholds are close together (see Shared basics), train muscular endurance on slopes of at least 30%, stairs or a box. Start with 5–10% of your body weight and increase either weight or metres of climbing. Do 1 session a week, 6–10 in all, with at least 3 easy days after each.")
       :grade :c :src "Uphill ME"}]
     :table
     {:head [(tk "Session") (tk "How long") "Zone" (tk "What for")]
      :rows
      [{:cells [(tk "Easy uphill hiking, climbing on touring skis with skins or climbing stairs")
                "45–120 min"
                "Z1–Z2"
                (tk "The bulk of your training")]
        :grade :c :src "Easy uphill hike"}
       {:cells [(tk "Long mountain day")
                (tk "Building towards your goal day's duration and metres of climbing")
                "Z1–Z2"
                (tk "Practising with your planned gear and food")]
        :grade :c :src "Long mountain day"}
       {:cells [(tk "Hike with a loaded pack")
                "60–180 min"
                (tk "Up to your aerobic threshold")
                (tk "Gradual increase in pack weight, also allowed with a wide gap between your thresholds")]
        :grade :c :src "Loaded hike"}
       {:cells [(tk "Uphill muscular endurance")
                (tk "Building to about 60 min of steep climbing in total")
                (tk "Limited by your legs, not your breathing")
                (tk "Muscular endurance on steep climbs")]
        :grade :c :src "Uphill ME"}
       {:cells [(tk "Descent")
                "10–70 min"
                "Z1–Z2"
                (tk "Easy training for 48–72 hours after a big descent")]
        :grade :b :src "Downhill: 10–70 min"}
       {:cells [(tk "Consecutive mountain days")
                (tk "2 days, day 2 shorter or lighter at first")
                "Z1–Z2"
                (tk "Every 2–3 weeks in the specific period")]
        :grade :c :src "Back-to-back: 2 days"}]}}
    {:id "growth" :title (tk "How fast to grow")
     :items
     [{:text (tk "Each week, raise only one of these: time, metres of climbing, pack weight or difficulty of the terrain. Time grows by at most 10%.")
       :grade :c :src "Weekly increase: besides"}
      {:text (tk "You can add up to 20% more metres of climbing a week, with 300 m extra always allowed. If time also rises by more than 5%, the limit is 5% more climbing, with 100 m extra always allowed. If both return to levels held in the last 6 weeks, the limit is 20%. Time counts short breaks in the mountains, but not on runs.")
       :grade :d :src "Weekly time = mountain sessions"}
      {:text (tk "Hike without a load for 3–4 weeks, then carry 5% of your body weight. Add another 5% of body weight about every 2 weeks until you reach your goal load, with a maximum of about 20% on long hikes.")
       :grade :c :src "Pack: 3–4 wk unloaded"}
      {:text (tk "Carry as little as possible. Heavier packs are associated with more injuries and illness.")
       :grade :b :src "Carry as little as possible"}
      {:text (tk "Studies of soldiers give these figures. Do 1 loaded session every 7–14 days, never more than 4 per month, and combine these sessions with aerobic and strength training for at least 4 weeks.")
       :grade :c :src "Loaded sessions 1 per 7–14 d"}
      {:text (tk "Start with about 100–450 m of descent and repeat weekly, building from 10 to 30, then 50 and 70 minutes. Even 1 descent offers some protection. Plan your last big descent 1–2 weeks before your goal.")
       :grade :b :src "Downhill: start small"}
      {:text (tk "Use poles on long or steep days or when carrying a load. They reduce muscle damage and probably help you stay steadier under load.")
       :grade :b :src "Poles for long"}]}
    {:id "periods" :title (tk "The periods to the goal")
     :items
     [{:text (tk "In base, you do at least 4 aerobic sessions a week and train maximum strength 2 times a week with step-ups, squats, hip hinges, calf and trunk exercises.")
       :grade :c :src "Base: ≥4 aerobic"}
      {:text (tk "In the specific period, you move from muscular endurance to loaded hikes and long days on terrain like your goal's. Your biggest day comes 3–4 weeks before your goal.")
       :grade :c :src "Specific: ME"}
      {:text (tk "During your 7–14 days of taper, you reduce your training volume by 40–60% and keep the same intensity.")
       :grade :a :src "Taper: 7–14 d"}
      {:text (tk "In the last 10 days, leave out heavy packs and muscular endurance training. An easy approach trek can replace part of your taper.")
       :grade :c :src "Taper: 7–14 d"}]}
    {:id "strength" :title (tk "Strength")
     :items
     [{:text (tk "You train muscular endurance 1 time a week instead of the 1–2 times in Shared basics. Uphill muscular endurance with weight also counts as a loaded session, so both limits apply.")
       :grade :c :src "ME: 1×/wk, not 1–2"}]}
    {:id "altitude" :title (tk "Altitude")
     :intro (tk "These altitude guidelines apply when you sleep at an elevation above 2500 m.")
     :items
     [{:text (tk "Above 2500–3000 m, raise your sleeping altitude by at most 500 m per night. The UIAA recommends 300–500 m. Spend an extra night at the same altitude every 3 days or 1000 m of ascent, and climb high but sleep low.")
       :grade :b :src "Above 2500–3000 m"}
      {:text (tk "Coming straight from low altitude, sleep no higher than about 2750 m on your first night. If you plan to sleep higher, spend 2–3 nights at about 2450–2750 m first.")
       :grade :b :src "First night not above"}
      {:text (tk "Fitness doesn't protect you from altitude sickness. A slower ascent and nights spent at altitude in the last 2 months do help.")
       :grade :b :src "Fitness does not protect"}
      {:text (tk "Getting used to real or simulated altitude beforehand lowers your risk of altitude sickness, though the evidence has low certainty.")
       :grade :a :src "Pre-acclimatization"}
      {:text (tk "More hours getting used to altitude beforehand help more. This makes you no fitter and doesn't replace a gradual ascent.")
       :grade :b :src "Pre-acclimatization"}
      {:text (tk "For your first 48 hours at altitude, train easily only. Do no tests or hard sessions.")
       :grade :b :src "First 48 h: easy only"}
      {:text (tk "Treat a headache with nausea, dizziness, fatigue or poor appetite as altitude sickness until proven otherwise. Go no higher. Descend if you get worse or don't improve within 24 hours.")
       :grade :b :src "Headache + nausea"}
      {:text (tk "Stumbling, being unable to walk heel to toe, confusion, breathlessness at rest, a sudden drop in performance or a wet cough are all emergencies. Descend immediately and get medical help.")
       :grade :b :src "EMERGENCY, descend now"}
      {:text (tk "See a doctor before going to altitude if you take medicines, have had severe altitude illness, are pregnant or have heart or lung disease.")
       :grade :b :src "Medicines, past severe"}
      {:text (tk "A higher resting or exercise heart rate is expected in your first days at altitude. Claude judges fatigue by your symptoms, how you feel and how these change over time.")
       :grade :b :src "Fatigue flags: raised RHR"}]}
    {:id "warning" :title (tk "Warning signs")
     :items
     [{:text (tk "Most falls happen on the way down, so plan to keep enough energy in reserve for your descent.")
       :grade :b :src "Most falls happen descending"}
      {:text (tk "If you have heart disease, high cholesterol, diabetes or little recent mountain activity, get a medical check and take the first day easy. The study covered men over 34, and the app applies this advice to everyone.")
       :grade :b :src "Men >34"}
      {:text (tk "During several weeks of training or when training volume is high, watch for weight loss, missed periods or repeated infections. If any occur, eat more, train less and see a doctor.")
       :grade :b :src "Multi-week or high-volume"}]}
    {:id "mountaineering" :title (tk "Mountaineering")
     :from "MOUNTAINEERING"
     :items
     [{:text (tk "There are no mountaineering training trials, so Claude draws on other sports and coaching practice to plan your training.")
       :grade :c :src "No training trials exist"}
      {:text (tk "Allow 16–24 weeks, with a minimum of 8. You move from base to strength, then muscular endurance and the specific period. Claude plans 5–10 hours a week depending on your training history.")
       :grade :c :src "Plan 16–24 wk"}
      {:text (tk "Before your goal, aim to climb as many metres as on the day with your planned pack, staying at or below Z2 and able to go again the next day.")
       :grade :c :src "Benchmark before goal"}
      {:text (tk "Practise technical skills when fresh, with a qualified guide or on a course with qualified instruction. These sessions are for skills, not fitness.")
       :grade :d :src "Practise technical skills"}
      {:text (tk "On technical or exposed terrain, your turn-around time and reserves take priority over training targets.")
       :grade :d :src "Technical/exposed terrain"}
      {:text (tk "Over 40, fewer people reach the summit, but altitude sickness isn't clearly more common. Claude plans more strength work and recovery for you.")
       :grade :c :src "Age >40"}]}
    {:id "ski" :title (tk "Ski touring and skimo")
     :from "SKI TOURING / SKIMO"
     :items
     [{:text (tk "Claude plans backwards from the snow season. Off snow, you hike steep slopes with poles, run uphill, cycle or roller ski and train strength 2 times a week.")
       :grade :c :src "Plan backwards from snow"}
      {:text (tk "When there's no snow, steep hiking with poles and roller skiing count as training specific to skiing.")
       :grade :c :src "Cross-training: without snow"}
      {:text (tk "For your first 3–4 weeks on snow, replace existing sessions with easy skiing and technique work. Keep your total training time from increasing, then add intensity.")
       :grade :c :src "First 3–4 wk on snow"}
      {:text (tk "On a typical recreational ski tour, you spend about 3 hours out and climb about 1050 m.")
       :grade :b :src "Typical recreational tour"}
      {:text (tk "Only when your thresholds are close together (see Shared basics), Claude plans 2 uphill threshold and VO2max sessions a week for vertical or individual races lasting about 20 minutes to 2 hours. With a gap above 10% it's 1. For sprints, you practise hard uphill efforts of 1.5–3 minutes that you can repeat.")
       :grade :c :src "Skimo racing, non-ADS"}
      {:text (tk "Practise switching between climbing with skins and skiing down for 10–15 minutes each week. Later, practise when you're tired.")
       :grade :c :src "Transitions: 10–15 min"}
      {:text (tk "Most falls and knee injuries happen downhill, so start your ski descent while your legs are still fresh enough.")
       :grade :b :src "Falls/knee injuries"}
      {:text (tk "During the racing season, your races take the place of hard training sessions.")
       :grade :c :src "Race season: races"}
      {:text (tk "Avalanche conditions take priority over your training plan. You need avalanche safety training and equipment.")
       :grade :d :src "Avalanche conditions"}]}
    {:id "trekking" :title (tk "Trekking")
     :from "TREKKING"
     :items
     [{:text (tk "Train before you leave. Long-distance hikers who set out without training reported injuries more often than those who trained.")
       :grade :b :src "Train before going"}
      {:text (tk "Allow at least 8 weeks to prepare, or 16–24 for hard treks. Each week, you do 3–4 aerobic sessions and 2 strength sessions.")
       :grade :c :src "8 wk minimum"}
      {:text (tk "In the specific period, you train on 2 consecutive days, then 3, each at about 60–80% of a day on your trek.")
       :grade :c :src "Specific: 2 → 3"}
      {:text (tk "Keep your pack close to 10% of your body weight if possible. A load above 20% needs its own gradual build-up.")
       :grade :c :src "Pack: near 10%"}
      {:text (tk "Start your trek below the daily load you reached in training. Build up over 1–2 weeks and plan easy days.")
       :grade :c :src "Start the trek below"}
      {:text (tk "Train with the shoes, socks and pack you'll use on your trek. Treat any spots where your feet start to rub straight away.")
       :grade :c :src "Feet: goal shoes"}
      {:text (tk "On long treks, it's common to eat less energy than you use and to lose weight. Plan your food and where you'll replenish supplies.")
       :grade :b :src "Long treks: energy deficit"}]}
    {:id "sure" :title (tk "How sure is this")
     :items
     [{:text (tk "We found no study establishing how much climbing, descent or time to train, or what share of body weight hikers can safely carry, especially older hikers.")
       :also "How much climb, descent and time to train; a safe share"}
      {:text (tk "Your long day has no fixed share of the week because a goal day often exceeds a third of an amateur's weekly training time. No evidence supports a limit of a third or a higher share.")
       :also "no fixed share of the week for the long day, as goal days"}
      {:text (tk "We found no trials of consecutive long training days and no evidence showing how long the protection from downhill training lasts.")
       :also "Trials of back-to-back days"}]}
    {:id "studies" :title (tk "Research findings")
     :intro (tk "These are the most important studies behind this page, each with a link. Most trials are small and tested young, trained men, and we read most of the papers only as abstracts.")
     :items
     [{:text (tk "In two groups of 10 and 21 ski mountaineering racers, those with a higher VO2max and higher thresholds per kg of body weight were faster.")
       :grade :b :also "Skimo race time goes with VO2max and thresholds"
       :links [["Duc et al. 2011" "https://doi.org/10.1055/s-0031-1279721"]
               ["Lasshofer et al. 2021" "https://doi.org/10.52082/jssm.2021.250"]]}
      {:text (tk "At 4300 m, people lost between 9 and 54% of their aerobic power. Your paces and zones from low altitude don't carry over.")
       :grade :b :also "At 4300 m the loss of aerobic power ranged"
       :links [["Young et al. 1985" "https://doi.org/10.1007/bf00426291"]]}
      {:text (tk "The same climb and descent in the same time cost 8% more energy on changing slopes than on a steady one. Metres of climbing alone don't tell you your load.")
       :grade :b :also "The same climb and descent in the same time cost 8% more"
       :links [["Jessup et al. 2023" "https://doi.org/10.1152/japplphysiol.00349.2023"]]}
      {:text (tk "Aerobic and strength training at least three times a week for 4 weeks or more clearly improved marching with a load (10 studies, all with soldiers).")
       :grade :b :also "Aerobic and strength training at least three times a week for 4 weeks"
       :links [["Knapik et al. 2012" "https://doi.org/10.1519/jsc.0b013e3182429853"]]}
      {:text (tk "Among 1206 hikers on 12-day treks, injuries rose with the weight of the pack compared with body weight.")
       :grade :b :also "On 12-day treks injuries rose with the ratio of pack"
       :links [["Stoltzfus et al. 2022" "https://doi.org/10.1016/j.wem.2021.11.010"]]}
      {:text (tk "With poles, hikers had less soreness and lost less strength after a day in the mountains (37 people).")
       :grade :b :also "Poles on one mountain day meant less soreness"
       :links [["Howatson et al. 2011" "https://doi.org/10.1249/mss.0b013e3181e4b649"]]}
      {:text (tk "Five minutes of steep descent a week before a long one cut soreness and the loss of strength by about half to two thirds (12 untrained men in each group).")
       :grade :b :also "Five minutes of steep descent a week before a long one"
       :links [["Maeo et al. 2017" "https://doi.org/10.1371/journal.pone.0173909"]]}
      {:text (tk "Above 2500–3000 m, the mountaineering federation UIAA advises sleeping at most 300–500 m higher than the night before, with a second night at the same height every 2–4 days.")
       :grade :b :also "Ascent: above 2500–3000 m the next night"
       :links [["Küpper et al. 2012" "https://theuiaa.org/documents/mountainmedicine/English_UIAA_MedCom_Rec_No_2_AMS_HAPE_HACE_2012_V3.3.pdf"]]}
      {:text (tk "Of the mountaineers at 4559 m who were prone to altitude sickness, 58% fell ill after a fast ascent without earlier days at altitude, but only 7% after a slow ascent with more than 4 days above 3000 m in the 2 months before. Training made no clear difference (827 people).")
       :grade :b :also "In 827 mountaineers at 4559 m, susceptible people"
       :links [["Schneider et al. 2002" "https://doi.org/10.1097/00005768-200212000-00005"]]}
      {:text (tk "Acclimatizing before the trip lowered the risk of altitude sickness (13 randomized trials, very low to moderate certainty).")
       :grade :b :also "Acclimatizing before the trip lowers the risk"
       :links [["Chen et al. 2026" "https://doi.org/10.1093/jtm/taag087"]]}
      {:text (tk "Of 5665 people who fell in the Austrian Alps, 75% were on the way down.")
       :grade :b :also "75% of 5665 people who fell in the Austrian Alps"
       :links [["Faulhaber et al. 2017" "https://doi.org/10.1136/bmjsem-2017-000304"]]}
      {:text (tk "About half of all deaths while hiking are sudden cardiac deaths, and about half of those happen on the first day. Men over 34 with heart disease, diabetes, high cholesterol or little mountain activity are at higher risk. Women weren't studied.")
       :grade :b :also "Sudden cardiac death makes up about half of deaths"
       :links [["Burtscher et al. 2007" "https://doi.org/10.1055/s-2007-964850"]
               ["Niebauer & Burtscher 2021" "https://doi.org/10.3390/ijerph18041621"]]}
      {:text (tk "On Everest, success becomes rarer from about 40 years of age, and the risk of death rises from about 60.")
       :grade :b :also "On Everest success falls from about 40 years"
       :links [["Huey et al. 2020" "https://doi.org/10.1371/journal.pone.0236919"]]}
      {:text (tk "191 ski tourers had 2.5 injuries per 1000 hours, 63% of them on the way down.")
       :grade :b :also "191 tourers averaged about 2.8 h"
       :links [["Mueller et al. 2019" "https://doi.org/10.1177/2325967119867676"]]}
      {:text (tk "An individual ski mountaineering race of about 100 minutes is raced at 93% of maximum heart rate.")
       :grade :b :also "An individual race of about 100 minutes is raced"
       :links [["Duc et al. 2011" "https://doi.org/10.1055/s-0031-1279721"]]}
      {:text (tk "Among 1295 hikers on the Appalachian Trail, those who hadn't trained reported injuries more often. This is self-reported and proves no cause.")
       :grade :b :also "Of 1295 Appalachian Trail hikers"
       :links [["Chrusch & Kavin 2021" "https://doi.org/10.1016/j.wem.2021.04.004"]]}
      findings/taper]
     :links [findings/document]}]})
