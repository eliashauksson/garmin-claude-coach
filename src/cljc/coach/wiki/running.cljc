(ns coach.wiki.running
  "The wiki's page Running, from RUNNING in training-principles.md. Texts only; `coach.wiki.pages` explains the keys."
  (:require [coach.i18n :refer [tk]]
            [coach.wiki.findings :as findings]))

(def page
  {:id "running" :title (tk "Running")
   :intro (tk "These are the rules your coach follows when it plans your runs. A label says how well a rule is supported, or that it is a default of the app. Rules without a label rest on the book \"Training for the Uphill Athlete\".")
   :sports [:running]
   :sections
   [{:id "decides" :title (tk "What decides")
     :items
     [{:text (tk "Your heart and lungs get fitter faster than your tendons, bones and muscles. That is why running time grows carefully, and why extra endurance work often goes on the bike or into another easy sport.")
       :src "Tissues adapt slower than cardio"}
      {:text (tk "Running downhill is hard on the muscles even when your heart rate is low. It is built up step by step, like any other load.")
       :src "Downhill = high eccentric load"}]}
    {:id "zones" :title (tk "Zones and how to steer")
     :items
     [{:text (tk "A run is planned by its time and its heart-rate zone, not by its kilometres. Heart rate comes first and pace second, because heat, hills and tiredness change your pace long before they change how hard you work.")
       :src "Prescribe time+zone"}]}
    {:id "week" :title (tk "The week")
     :items
     [{:text (tk "The day after a long run is always easy or a rest day.")
       :src "Long session always followed"}]}
    {:id "sessions" :title (tk "Key sessions")
     :table
     {:head [(tk "Session") (tk "How long") "Zone" (tk "What for")]
      :rows
      [{:cells [(tk "Recovery run")
                "20–45 min"
                (tk "up to Z1")
                (tk "Loosens the legs the day after a hard or long run")]
        :src "Recovery: 20–45 min"}
       {:cells [(tk "Easy run")
                "30–90 min"
                "Z1–Z2"
                (tk "The bulk of your training; never above your aerobic threshold")]
        :src "Easy: 30–90 min"}
       {:cells [(tk "Long run")
                (tk "from 75 min, shorter for a 5K")
                "Z1–Z2"
                (tk "Endurance; practise eating once it lasts over 90 min")]
        :src "Long: 75 min+"}
       {:cells [(tk "Strides")
                (tk "4–8 × 15–20 s, full recovery")
                (tk "about mile pace")
                (tk "Quick, relaxed form at the end of an easy run")]
        :src "Strides: 4–8 × 15–20 s"}
       {:cells ["Tempo"
                (tk "20–40 min, or 2–3 × 10–15 min")
                "Z3"
                (tk "Holding a steady, demanding effort. Only without a wide gap between your thresholds")]
        :src "Tempo: 20–40 min"}
       {:cells [(tk "Threshold")
                (tk "e.g. 4–6 × 5–8 min, 1–2 min easy between, 20–40 min of work")
                "Z4"
                (tk "Raises the pace you can hold for a long time. Only without a wide gap between your thresholds")]
        :src "Threshold: e.g. 4–6 × 5–8 min"}
       {:cells ["VO2max"
                (tk "5–6 × 3 min with equal recovery, or 8–10 × 1 min")
                "Z5"
                (tk "Raises your ceiling; used sparingly, close to the race")]
        :src "VO2max: 5–6 × 3 min"}
       {:cells [(tk "Race pace")
                (tk "blocks in a long run, or intervals")
                (tk "race pace")
                (tk "Makes the pace of the race familiar in the last weeks")]
        :src "Race pace: blocks in long run"}]}}
    {:id "growth" :title (tk "How fast to grow")
     :items
     [{:text (tk "Your running time grows by at most 10% a week. If you are new to running or coming back from an injury, it is 5–10%, and a recovery week follows after 2 building weeks.")
       :grade :d :src "Running time ≤10%/wk"}
      {:text (tk "No single run is more than 10% longer than your longest of the last 30 days. An extra 5 minutes are always allowed, more than 30 never. This holds for easy runs too, but not for races and race simulations. The test of your aerobic threshold takes about 75 minutes and counts, so you build up to it first.")
       :grade :d :src "Single run: none >10% longer"}
      {:text (tk "If you are new to running, you first get used to 3–4 easy runs a week. Planned intensity comes after that.")
       :src "New runners: 3–4 consistent"}]}
    {:id "periods" :title (tk "The periods to the goal")
     :items
     [{:text (tk "Transition: 3–4 easy runs a week without a fixed structure, with general strength and mobility. The body recovers from the last goal.")
       :src "Transition: easy unstructured"}
      {:text (tk "Base: 3–6 runs a week, almost all in Z1–Z2, with a long run every week. Strides come 1–2 times a week, hill sprints and heavy strength work build the legs. If your tests show no wide gap between the two thresholds, one Z3 session a week joins in the second half, and later Z4.")
       :src "Base: 3–6 runs/wk by history"}
      {:text (tk "Specific: training now resembles the race. At most 2 sessions a week are hard, and a long run with race pace counts as one of them. Strength work goes on, 1–2 times a week.")
       :src "Specific: ≤2 hard/wk"}
      {:text (tk "Taper: by race week your running time falls to 40–60%. Short stretches at race pace and light strength work stay, so the legs keep their feel. Demanding muscular endurance work stops 10 days before the race.")
       :src "Taper: volume to 40–60%"}]}
    {:id "warning" :title (tk "Warning signs")
     :items
     [{:text (tk "Take these seriously: pain that stays in one place, such as the shin, the Achilles tendon, the sole, the knee or the hip; a changed stride; pain that grows while you run. Stop what provokes it, switch to something that doesn't hurt, and see a professional if it lasts.")
       :src "Injury precursors"}
      {:text (tk "If one spot on a bone hurts, such as the shin, foot, hip or groin, stop running. See a doctor before your next run.")
       :grade :b :src "Pain at one spot on a bone"}
      {:text (tk "After several poor nights, your runs get no longer or harder until you sleep well again. Poor sleep went with about 36% more injuries in runners.")
       :grade :b :src "Several poor nights"}
      {:text (tk "The clearest sign of progress: at the same heart rate, your easy pace gets faster.")
       :src "Progress marker"}
      {:text (tk "Running shoes are worn out after about 600–800 km.")
       :grade :d :src "Flag shoes >600–800 km"}
      {:text (tk "Runners who switched between at least 2 pairs of shoes had fewer injuries.")
       :grade :b :src "Flag shoes >600–800 km"}]}
    {:id "fuel" :title (tk "Fuel, heat and breaks")
     :items
     [{:text (tk "On runs over 90 minutes, take 30–60 g of carbohydrate per hour. Over 2.5 hours, you can take up to 90 g per hour from glucose and fructose, once you've practised it.")
       :grade :b :src "Fuel: runs >90 min"}
      {:text (tk "Drink when you're thirsty and stop drinking once you've satisfied your thirst.")
       :grade :b :src "Drinking: by thirst"}
      {:text (tk "In the heat, follow your heart rate and let your pace drop: at 30 °C the pace at the aerobic threshold was about 7% lower than at 19 °C. Before a hot race, train easily in the heat for 1–2 weeks, starting at least 2 weeks ahead. Leave out hard sessions while you aren't used to it.")
       :grade :b :src "Heat: steer by HR"}
      {:text (tk "If you don't run for 7 days or more in the 16 weeks before a marathon, Claude adjusts your goal time and doesn't make up the training. Runners with such a break finished 5–8% slower.")
       :grade :b :src "≥7 d without running"}]}
    {:id "road" :title (tk "Road, 5K to marathon")
     :from "ROAD (5K–marathon)"
     :items
     [{:text (tk "From 3 runs a week on, the long run takes up to 50% of your running time, but no more than 3 hours, or 35% once that is more. At 3 hours a week that is 90 minutes, at 5 hours 150. With 1–2 runs a week it lasts up to 90 minutes, or 35% if that is more.")
       :grade :d :src "Long run ≤50% of the week's"}
      {:text (tk "For a marathon the long run ends at 2.5–3 hours: beyond that the pounding costs more recovery than the endurance is worth.")
       :grade :d :src "Marathon long run cap"}
      {:text (tk "For a 5K, a long run of 45–75 minutes is enough.")
       :grade :c :src "5K long run 45–75 min"}
      {:text (tk "In the last phase before a 5K there is one VO2max session a week with 12–24 minutes of hard running, such as 5 × 3 minutes at about 5K pace, and one at threshold. If your 5K takes more than about 25 minutes, the threshold session matters just as much. Jumping exercises help on top of heavy strength work, not instead of it.")
       :grade :b :src "5K: weekly VO2max"}
      {:text (tk "The usual limits stay in place before a 5K: at most 1 hard session a week until you have tested your aerobic threshold or with a gap above 10% between your thresholds, and none with a wide gap.")
       :grade :b :src "5K: weekly VO2max"}
      {:text (tk "With 3 runs a week or fewer, only one of these two sessions is planned.")
       :grade :c :src "5K: weekly VO2max"}
      {:text (tk "For 10K and the half marathon, threshold and VO2max sessions lead: 2 quality sessions and the long run each week.")
       :src "10K/HM: threshold + VO2max"}
      {:text (tk "For a marathon, blocks at race pace go into the long run, with threshold work and much easy running beside it. You practise eating and drinking as in the race, and running downhill if the course has descents.")
       :src "Marathon: long run + race-pace"}
      {:text (tk "Your first 5K starts with walking breaks: 3 times a week with a rest day between, from 1 minute of running and 1.5 minutes of walking to 30 minutes without a break, in 9 weeks or more. You may repeat a week as often as you like.")
       :grade :c :src "First 5K from no running"}
      {:text (tk "There are no hard sessions on the way to a first 5K.")
       :grade :b :src "First 5K from no running"}
      {:text (tk "The taper for a 5K lasts about 7 days. The intervals at race pace stay, only the easy running gets shorter.")
       :grade :b :src "Taper: 5K ~7 d"}
      {:text (tk "For 10K and the half marathon the taper lasts 7–10 days.")
       :grade :d :src "Taper: 5K ~7 d"}
      {:text (tk "For a marathon the taper lasts 3 weeks. Your running time falls every week and doesn't go up again in between.")
       :grade :b :src "Taper: 5K ~7 d"}]}
    {:id "trail" :title (tk "Trail and mountain running")
     :from "TRAIL / MOUNTAIN"
     :items
     [{:text (tk "On steep ground only your heart rate counts, not your pace. Walking uphill in Z1–Z2 is proper training for a mountain race.")
       :src "Steep terrain: HR over pace"}
      {:text (tk "Climbing and descending are counted each week beside the time, and the metres downhill grow slowly.")
       :src "Track weekly vert"}
      {:text (tk "Long runs have no fixed limit here. Running and hiking on ground like the race's count together, in Z1–Z2, and grow by about 30 minutes a week at most.")
       :grade :d :src "Long sessions: no fixed time cap"}
      {:text (tk "Hill repeats of 2–5 minutes on steep ground, or hikes with extra weight, build the strength to keep climbing, at Z3–Z4 or until the legs set the limit.")
       :src "Hill repeats/uphill ME: 2–5 min"}
      {:text (tk "The taper lasts 7–10 days if the race takes less than about 2 hours, otherwise 2–3 weeks.")
       :grade :d :src "Taper: race <~2 h"}]}
    {:id "ultra" :title "Ultra"
     :from "ULTRA (modifier: expected race time >~4–5 h (d), road or trail)"
     :items
     [{:text (tk "Long days last 3–6 hours or more on your feet, in Z1–Z2. Two long days in a row are better than one extreme one. The longest rarely needs to pass 50–60% of your expected race time.")
       :grade :d :src "Long sessions 3–6 h+"}
      {:text (tk "Runners who trained less in the 12 weeks before an ultra got injured more often. Claude keeps your running time steady within the limits. If it was too low, a shorter race or a slower goal is wiser.")
       :grade :b :src "Undertraining is a risk here"}
      {:text (tk "In an ultra, take 30–50 g of carbohydrate and 150–400 kcal per hour. Practise this on your long days.")
       :grade :b :src "Race fuel 30–50 g"}
      {:text (tk "Before the race you practise what it will ask of you: eating on the move, your race gear, and running at night if the race goes through one.")
       :src "Specific: back-to-backs"}
      {:text (tk "The taper lasts 2–3 weeks, and the recovery after the race may be longer than usual.")
       :grade :d :src "Taper 2–3 wk"}]}
    {:id "multi-race" :title (tk "Several races in a row")
     :from "MULTI-RACE EVENTS (modifier: same day or consecutive days)"
     :items
     [{:text (tk "If you race several times on one day or on days in a row, you train for the sum of them: tired legs, eating between the races, warming up again and again. The longest race sets the main target.")
       :src "Train total demand"}]}
    {:id "sure" :title (tk "How sure is this")
     :items
     [{:text (tk "The growth of 10% a week is a habit, not a proven limit: in a trial with 532 beginners, a plan built on it led to as many injuries as a faster one.")
       :also "A plan built on 10% a week had"
       :links [["Buist et al. 2008" "https://doi.org/10.1177/0363546507307505"]]}
      {:text (tk "The limit on a single run is better supported: among 5205 runners, one run more than 10% longer than the longest of the last 30 days went with more injuries. The change from week to week made no difference there.")
       :also "5205 runners the change from week to week"
       :links [["Schuster Brandt Frandsen et al. 2025" "https://doi.org/10.1136/bjsports-2024-109380"]]}
      {:text (tk "No study tests how long the long run for a 5K should be. The 45–75 minutes are a default.")
       :also "No study tests a long-run length for the 5K."}
      {:text (tk "No study was found that tests back-to-back long days, or how long the longest run before an ultra should be. Both rules are coaching practice.")
       :also "No study was found on back-to-back long days"}]}
    {:id "studies" :title (tk "Research findings")
     :intro (tk "These studies cover the 5K up to the ultra. The rules without a label come mainly from the book. We read most of the papers only as abstracts.")
     :items
     [findings/easy-share
      {:text (tk "World-class runners race 1500–5000 m at 90–99% of their VO2max. Amateurs run a 5K at a lower share: in 25 recreational men, its speed matched the critical speed, close to the threshold.")
       :grade :b :also "World-class runners race 1500–5000 m"
       :links [["Haugen et al. 2022" "https://doi.org/10.1186/s40798-022-00438-7"]
               ["Figueiredo et al. 2021" "https://doi.org/10.3389/fphys.2021.680790"]]}
      {:text (tk "In 60 well-trained men, 8 weeks of pyramidal training, with a fair share of moderate work, followed by 8 weeks of polarized training, with hardly any, gave the largest gain over 5 km, about 1.5%.")
       :grade :b :also "In 60 well-trained men 8 pyramidal weeks"
       :links [["Filipas et al. 2022" "https://doi.org/10.1111/sms.14101"]]}
      findings/intervals
      {:text (tk "Runners improved about as much over 5 km on 19 km a week as on 47 km (21 runners).")
       :grade :b :also "Recreational 10 km runners train about three times"
       :links [["Carnes & Mahoney 2019" "https://doi.org/10.1123/ijspp.2018-0040"]]}
      {:text (tk "Beginners had 17.8 injuries per 1000 hours of running, recreational runners 7.7.")
       :grade :a :also "Injuries per 1000 h: 17.8 in novices"
       :links [["Videbæk et al. 2015" "https://doi.org/10.1007/s40279-015-0333-8"]]}
      {:text (tk "Of 110 people on an adapted Couch-to-5K plan, 27% finished it and 19% got injured.")
       :grade :b :also "Of 110 people on a modified Couch-to-5K"
       :links [["Relph et al. 2023" "https://doi.org/10.3390/ijerph20176682"]]}
      {:text (tk "Among 1696 beginners, a harder week went with more injuries in the week after.")
       :grade :b :also "Higher intensity in the week before went with"
       :links [["Kluitenberg et al. 2016" "https://doi.org/10.1016/j.jsams.2015.09.006"]]}
      findings/strength
      {:text (tk "In the only taper trial over 5 km, 7 days with 85% less volume but with the intervals kept made runners 3% faster (8 in each group).")
       :grade :b :also "The only 5 km trial: 7 days with 85% less volume"
       :links [["Houmard et al. 1994" "https://doi.org/10.1249/00005768-199405000-00016"]]}
      {:text (tk "Among more than 158,000 recreational marathon runners, a strict taper of 3 weeks went with a finish about 5.5 minutes faster than a minimal one.")
       :grade :b :also "Strict tapers of 3 weeks went with"
       :links [["Smyth & Lawlor 2021" "https://doi.org/10.3389/fspor.2021.735220"]]}
      {:text (tk "Before the Boston Marathon, 42.5% of 546 women and 17.6% of 484 men had signs of eating too little. They ran slower and needed medical help more often.")
       :grade :b :also "Low energy signs were common in Boston"
       :links [["Whitney et al. 2025" "https://doi.org/10.1136/bjsports-2024-108181"]]}
      findings/taper]
     :links [findings/document]}]})
