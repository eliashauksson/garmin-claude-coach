(ns coach.wiki.triathlon
  "The wiki's page Triathlon and duathlon, from TRIATHLON / DUATHLON in training-principles.md. Texts only; `coach.wiki.pages` explains the keys."
  (:require [coach.i18n :refer [tk]]
            [coach.wiki.findings :as findings]))

(def page
  {:id "triathlon" :title (tk "Triathlon and duathlon")
   :intro (tk "This page covers only what changes when you combine sports. You'll find each sport's rules under Running, Cycling and Swimming, but where they differ, this page takes priority. A brick is a ride followed immediately by a run, and a label shows how well each rule is supported.")
   :sports [:triathlon :duathlon]
   :sections
   [{:id "decides" :title (tk "What decides")
     :items
     [{:text (tk "Cycling and running account for most of your race time. Swimming has the least influence on your time, except among professionals racing the Olympic distance.")
       :grade :b :src "Bike and run decide"}
      {:text (tk "Some fitness carries over between cycling and running, but very little carries over to or from swimming. You improve your swimming only by swimming.")
       :grade :b :src "Fitness transfers partly"}
      {:text (tk "Running accounts for most injuries, so Claude adds extra endurance time on the bike and in the water instead of extending your running time.")
       :grade :b :src "Run load causes most"}]}
    {:id "zones" :title (tk "Zones and how to steer")
     :items
     [{:text (tk "Your thresholds vary by sport. Test your aerobic and lactate thresholds separately for cycling and running, and use swim pace in the water. Never copy heart rate zones from one sport to another.")
       :grade :b :src "Thresholds differ by sport"}
      {:text (tk "If there's a wide gap between your two thresholds (see Shared basics), Claude leaves out Z3–Z5 only in the sport where the gap was found. With a gap of 10–15%, that sport has 1 hard session a week.")
       :grade :d :src "ADS is per sport"}]}
    {:id "week" :title (tk "The week")
     :items
     [{:text (tk "In triathlon, swimming, cycling and running all count as your own sports. In duathlon, cycling and running count. Only other sports count as cross-training.")
       :grade :d :src "Cross-training: swimming, cycling"}
      {:text (tk "You do at most 2 hard sessions a week across all sports, including hard swims. In a sport where you haven't tested your aerobic threshold, or CSS for swimming, you do at most 1 a week. Never do hard sessions on consecutive days, even in different sports.")
       :grade :d :src "Hard sessions: ≤2/wk"}
      {:text (tk "Your long ride, long run and longest swim each take at most 30–35% of your weekly endurance time across all sports. The 50% limit on the Cycling page doesn't apply.")
       :grade :d :src "Long sessions: long ride"}
      {:text (tk "From 3 runs a week, your long run takes up to half your running time, capped at 90 minutes for short races or 2 hours for long races, switching to 30% when that allows more. A duathlon counts as short up to about 4 hours. The single-run limit under Running still applies.")
       :grade :d :src "Long run, instead of ROAD's"}
      {:text (tk "Your long run falls midweek, never the day before or after your long ride. After either, the next day is for easy training, swimming or rest.")
       :grade :c :src "Long ride and long run never"}
      {:text (tk "Take at least 1 day a week completely off training. An easy swim, a recovery ride or a recovery run still counts as training.")
       :grade :c :src "≥1 day/wk with no training"}
      {:text (tk "A brick counts as one session, hard if either part is hard. Each sport gets its own minutes. An easy 10–20 minute run straight after your long ride counts as part of that ride.")
       :grade :c :src "A brick is one session"}]}
    {:id "split" :title (tk "Splitting the week")
     :items
     [{:text (tk "Claude starts with the hours you actually train in each sport and gradually moves towards the split for your distance. These splits describe how triathletes train. No trial has compared them.")
       :grade :c :src "Start from the athlete's actual"}
      {:text (tk "Claude plans at least 2 training sessions a week for each of your sports.")
       :grade :c :src "At least 2 sessions/wk"}
      {:text (tk "For a block of 4–8 weeks, Claude shifts 5–10 percentage points of your weekly training time from your strongest sport to your weakest. If swimming is weakest, you swim more often. If running is weakest, you add short easy runs without raising intensity.")
       :grade :c :src "Weakest sport: +5–10"}]}
    {:id "sessions" :title (tk "Key sessions")
     :items
     [{:text (tk "Bricks help you change to running faster and cover the first few hundred metres faster. Over the whole ride and run, you improve just as much with separate sessions.")
       :grade :b :src "Bricks make the change"}
      {:text (tk "On the bike, 5-minute efforts improve your running more than sprints of 10–40 seconds do.")
       :grade :b :src "Bike intervals: 5 min"}]
     :table
     {:head [(tk "Session") (tk "How long") "Zone" (tk "What for")]
      :rows
      [{:cells [(tk "Easy brick")
                (tk "45–90 min ride + 10–20 min run")
                "Z1–Z2"
                (tk "Gets your legs used to running after cycling, suitable even with a wide gap between your thresholds")]
        :grade :c :src "Easy brick"}
       {:cells [(tk "Race brick")
                (tk "Ride with blocks at race effort + 15–30 min run at race effort")
                (tk "Race effort")
                (tk "Only in the specific period, counts as hard above Z2")]
        :grade :c :src "Race brick"}
       {:cells [(tk "Recovery swim")
                "20–40 min"
                (tk "Recovery zone–Z1")
                (tk "Recovery the day after a hard run")]
        :grade :b :src "Recovery swim"}]}}
    {:id "growth" :title (tk "How fast to grow")
     :items
     [{:text (tk "Your total training time and your running time each grow by at most 10% a week. Swimming and cycling can each grow by 10% or 20 minutes a week, whichever is greater, within the overall limit of 10%. This also replaces the 10% on the Swimming page.")
       :grade :d :src "Weekly increase: ≤10% for the total"}
      {:text (tk "Claude checks each sport separately, running first, because a steady total can hide a jump in running.")
       :grade :b :src "Weekly increase: ≤10% for the total"}
      {:text (tk "After a break, total time and running time still grow by at most 10%, even when returning to a previous level, so there's no 20% increase. A sport you didn't train in the comparison week has no separate limit that week.")
       :grade :d :src "After a break the total"}
      {:text (tk "Claude increases your training time in only one sport at a time.")
       :grade :c :src "Raise one sport at a time"}]}
    {:id "periods" :title (tk "The periods to the goal")
     :items
     [{:text (tk "In every period, about 75–85% of your total time is in Z1–Z2. Check each sport separately, as amateurs often spend only about 50% of their time training easily, especially on the bike and run.")
       :grade :b :src "All periods: ~75–85%"}
      {:text (tk "In the base, you build training volume and work on technique in your weakest sport. You train maximum strength 2 times a week to use less energy cycling and running.")
       :grade :b :src "Base: volume, technique"}
      {:text (tk "During the base, Claude leaves bricks out of your training plan for now.")
       :grade :d :src "Base: volume, technique"}
      {:text (tk "In the specific period, you do 1 brick a week and practise taking on fuel on the bike. If your race includes open water, you swim there too.")
       :grade :c :src "Specific: 1 brick/wk"}
      {:text (tk "During the taper, you gradually cut volume by 41–60% in all sports. You train just as often and keep short bursts of intensity in each sport.")
       :grade :b :src "Taper: cut volume"}]}
    {:id "tests" :title "Tests"
     :items
     [{:text (tk "You do at most 1 test a week and never test in a recovery week. The days before and after are easy or rest days, with no long or hard sessions.")
       :grade :d :src "≤1 test/wk"}
      {:text (tk "Test critical swim speed (CSS) first, then your aerobic threshold on the bike and then on the run. The cycling power and lactate threshold tests come last. Skip tests that don't apply or that you've already done.")
       :grade :d :src "Order: CSS"}]}
    {:id "race" :title (tk "On race day")
     :items
     [{:text (tk "Run the first kilometre a little easier, about 5% slower than your pace in a standalone 10 km race, then settle into your rhythm. This was tested over the Olympic distance.")
       :grade :b :src "First run km slightly easier"}
      {:text (tk "If cycling feels harder as you go despite steady power, ease off. Rising effort on the bike predicts a run that costs you more energy.")
       :grade :b :src "Rising effort on the bike"}
      {:text (tk "Drink when you're thirsty and stop drinking once you've satisfied your thirst.")
       :grade :b :src "Drink to thirst"}
      {:text (tk "The race is your training for the day, so Claude schedules no other session.")
       :grade :d :src "No session on race day"}]}
    {:id "warning" :title (tk "Warning signs")
     :items
     [{:text (tk "Overuse problems are common in the knee, lower leg and lower back. Claude asks regularly about pain because previous injuries and a high running volume raise your risk.")
       :grade :b :src "Overuse problems are common"}
      {:text (tk "If you're injured in one sport, keep your usual load in the others without adding extra training to make up for it. Cycling and running loads add up.")
       :grade :b :src "Injured in one sport"}
      {:text (tk "Among elite athletes, women have about 3 times the rate of bone stress injuries seen in men. If you have bone pain, stop running and see a doctor. If you miss periods, see a doctor.")
       :grade :b :src "Women: bone stress injuries"}
      {:text (tk "If you feel breathless, cough or cough up pink mucus in the water, stop, get out and get medical help. See a doctor first if you have chest symptoms or if you're racing for the first time after 40 and have heart risk factors.")
       :grade :c :src "Breathlessness, cough"}]}
    {:id "short" :title (tk "Short: sprint and Olympic")
     :from "SHORT (sprint, Olympic)"
     :items
     [{:text (tk "As an amateur, you typically train for about 5–9 hours a week across 5–9 sessions.")
       :grade :b :src "Volume: ~5–9 h/wk"}
      {:text (tk "You spend 20–25% of your weekly training time swimming, 45–50% cycling and 25–30% running.")
       :grade :c :src "Split (d): swim 20–25%"}
      {:text (tk "Ride at the highest effort you can hold evenly. In sprint tests, about 90% of FTP slowed the run a little but gave the best overall time. The Olympic distance wasn't tested, so start slightly lower there.")
       :grade :b :src "Bike: ride at the highest"}
      {:text (tk "In the specific period, alternate threshold work on the bike and on the run. Do a race brick every 1–2 weeks.")
       :grade :c :src "Specific: threshold work on bike"}
      {:text (tk "In a sprint, you need little or no fuel. Over the Olympic distance, take up to 60 g of carbohydrate per hour on the bike.")
       :grade :b :src "Fuel: sprint, little"}
      {:text (tk "For a sprint or Olympic-distance race, your taper lasts 7–14 days before the race.")
       :grade :b :src "Taper 7–14 d"}]}
    {:id "long" :title (tk "Long: half and full distance")
     :from "LONG (half, full)"
     :items
     [{:text (tk "For a half distance, you train about 6.5–11.5 hours a week for 20–24 weeks. For a full distance, you train about 13–15 hours a week. In one survey, amateurs training more than 14 hours a week finished no faster.")
       :grade :b :src "Volume: half ~6.5"}
      {:text (tk "You spend 15–20% of your weekly training time swimming, 50–55% cycling and 25–30% running.")
       :grade :c :src "Split (d): swim 15–20%"}
      {:text (tk "In the specific period, you train mostly in Z1–Z2 and include blocks at race effort in your long ride. The limits for your long run are under \"The week\", further up on this page. Never run a marathon in training or go straight from a long ride into a long run.")
       :grade :c :src "Specific: mostly Z1–Z2"}
      {:text (tk "As an amateur, cap your bike power at 70–79% of FTP for the half distance and 60–70% for the full distance. Use the lower end for your first race or if running is a weakness. Keep power steady.")
       :grade :c :src "Bike cap, amateurs"}
      {:text (tk "Take 60–90 g of carbohydrate per hour, mostly on the bike. Above 60 g per hour, combine glucose and fructose. Practise this at least 2 weeks before the race.")
       :grade :b :src "Fuel: 60–90 g/h"}
      {:text (tk "Your taper lasts 2–3 weeks. After a full-distance race, spend 2–3 weeks without a structured training plan.")
       :grade :b :src "Taper 2–3 wk"}]}
    {:id "duathlon" :title "Duathlon"
     :from "DUATHLON"
     :items
     [{:text (tk "There's very little research on duathlon training, so the rules below come from triathlon and the Running page.")
       :grade :c :src "Almost no training research"}
      {:text (tk "With two runs and no swim, running takes a larger share of your training. The limits on how fast your running can grow set the plan, and extra training time goes on the bike.")
       :grade :c :src "Two runs and no swim"}
      {:text (tk "You spend 55–65% of your weekly training time cycling and 35–45% running.")
       :grade :c :src "Split (d): bike 55–65%"}
      {:text (tk "In the specific period, you run, ride and run again at race effort every 2 weeks. This counts as a hard session.")
       :grade :c :src "Specific: run-bike-run"}
      {:text (tk "Keep your effort on run 1 below what you'd give in a standalone running race. At the same threshold, run 2 is slower, and that's where faster finishers stand out.")
       :grade :b :src "Pace run 1 below"}
      {:text (tk "Your race time determines whether you follow the taper and fuelling rules for a short or a long triathlon.")
       :grade :c :src "Taper and fueling as SHORT"}]}
    {:id "sure" :title (tk "How sure is this")
     :items
     [{:text (tk "No study was found on how many hard sessions, long sessions and rest days to plan, how to space them or how to train your weakest sport.")
       :also "Number and spacing of hard sessions, long sessions"}
      {:text (tk "Your long run may take up to half your running time, capped at 90 minutes for short races and 2 hours for long ones. With two or three runs a week, 30% of 3 hours would be under an hour. No study tests either figure, and the limit based on your longest run in the last 30 days still applies.")
       :also "with a cap of 90 minutes for short"}
      {:text (tk "Women and amateurs over 50 rarely appear in trials. No research on duathlon training was found.")
       :also "Women and amateurs over 50 in trials"}]}
    {:id "studies" :title (tk "Research findings")
     :intro (tk "These are the most important studies behind this page, each with a link. Most trials are small and tested young, trained men, and we read most of the papers only as abstracts.")
     :items
     [{:text (tk "In 687,696 results over the full distance, bike and run times went with the finish time more than the swim. Part of the reason is that these legs last longer.")
       :grade :b :also "Bike and run splits go with the finish time more"
       :links [["Knechtle et al. 2025" "https://doi.org/10.1186/s40798-025-00835-8"]]}
      {:text (tk "Over 4–10 weeks, training only by running or only by cycling gave no clear difference in VO2max or running time trials (7 trials). It never beat training the sport itself.")
       :grade :b :also "Run-only and bike-only training gave no clear difference"
       :links [["Menges et al. 2026" "https://doi.org/10.3389/fspor.2026.1843803"]
               ["Tanaka 1994" "https://doi.org/10.2165/00007256-199418050-00005"]]}
      {:text (tk "Bike intervals of 5 minutes improved the 5 km run off the bike, sprints of 10–40 s didn't (14 men).")
       :grade :b :also "Bike intervals of 5 minutes improved the 5 km run"
       :links [["Etxebarria et al. 2014" "https://doi.org/10.1080/17461391.2013.853841"]]}
      {:text (tk "Amateurs who trained more than 14 hours a week finished a full distance no faster than the others (99 athletes, one reported week).")
       :grade :b :also "Typical hours a week: about 6 for recreational"
       :links [["Sinisgalli et al. 2021" "https://doi.org/10.1016/j.physbeh.2021.113344"]]}
      {:text (tk "In ten coached athletes, the few injuries mostly followed an increase in running of more than 30%. It was a small pilot study.")
       :grade :b :also "In ten coached athletes most weeks changed"
       :links [["Procida et al. 2024" "https://doi.org/10.3390/sports12090261"]]}
      {:text (tk "Coached amateurs spent 68–69% of their time easy for the full distance and about 80% for the half. Without a coach it was only about half (47%).")
       :grade :b :also "Coached full-distance amateurs did 68–69% easy"
       :links [["Falk Neto et al. 2021" "https://doi.org/10.3390/sports9070094"]
               ["Neal et al. 2011" "https://doi.org/10.1080/02640414.2011.596217"]
               ["Selles-Perez et al. 2019" "https://pmc.ncbi.nlm.nih.gov/articles/PMC6873141/"]]}
      {:text (tk "In 12 competitive athletes, 6 weeks of bricks improved the whole bike and run as much as separate intervals did. The change to the run with its first 333 m improved more.")
       :grade :b :also "One trial compared bricks with separate intervals"
       :links [["Hue et al. 2002" "https://doi.org/10.1080/02701367.2002.10609022"]]}
      {:text (tk "After an easy swim 10 hours after hard run intervals, 9 athletes ran longer the next day than after rest.")
       :grade :b :also "An easy swim 10 hours after hard run intervals"
       :links [["Lum et al. 2010" "https://doi.org/10.1055/s-0029-1239498"]]}
      {:text (tk "Over the sprint distance, men who rode at 90% instead of 80% of FTP ran 35 s slower but finished 58 s faster. Women finished 81 s faster (38 athletes in all).")
       :grade :b :also "Sprint: riding at 90% of FTP slowed the run"
       :links [["Vivan et al. 2024" "https://doi.org/10.1055/a-2404-8537"]]}
      {:text (tk "In 10 trained men, running the first kilometre 5% slower than their usual 10 km pace worked better than 5% faster or 10% slower.")
       :grade :b :also "A first run kilometre 5% slower than open 10 km pace"
       :links [["Hausswirth et al. 2010" "https://doi.org/10.1007/s00421-009-1322-0"]]}
      {:text (tk "Long-distance triathletes became more economical on the bike and in the run after 26 weeks of strength training. The group without it didn't (25 athletes).")
       :grade :b :also "26 weeks of strength training improved bike and run economy"
       :links [["Luckin-Baldwin et al. 2021" "https://doi.org/10.1123/ijspp.2020-0170"]]}
      {:text (tk "Tapering for up to 21 days with 41–60% less volume helped in 14 studies, mostly from other sports. In triathletes, 10 and 13 days at half volume helped.")
       :grade :b :also "41–60% less volume in steps, same intensity"
       :links [["Wang et al. 2023" "https://doi.org/10.1371/journal.pone.0282838"]
               ["Zarkadas et al. 1995" "https://doi.org/10.1007/978-1-4615-1933-1_35"]]}
      {:text (tk "After a full distance, signs of muscle damage and inflammation were still raised after 5 days, and slightly after 19.")
       :grade :b :also "Muscle damage and inflammation were still raised 5 days"
       :links [["Neubauer et al. 2008" "https://doi.org/10.1007/s00421-008-0787-6"]]}
      {:text (tk "Two weeks of practising with carbohydrate halved stomach and gut trouble in small studies.")
       :grade :b :also "Up to 60 g an hour for 2–3 hours, about 90 g"
       :links [["Martinez et al. 2023" "https://doi.org/10.1007/s40279-023-01841-0"]]}
      {:text (tk "Over 26 weeks, 56% of full-distance athletes had an overuse problem at any one time, mostly in the knee, lower leg or lower back. Over short distances, 45–92% of injuries come from running.")
       :grade :b :also "Over 26 weeks 56% of full-distance athletes had"
       :links [["Andersen et al. 2013" "https://doi.org/10.1136/bjsports-2013-092397"]
               ["Guevara et al. 2024" "https://doi.org/10.1016/j.jshs.2023.03.002"]]}
      {:text (tk "Elite women had bone stress injuries three times as often as men. Missed periods can be a sign of too little energy.")
       :grade :b :also "Elite women had three times the men's rate"
       :links [["Crunkhorn et al. 2024" "https://doi.org/10.1136/bjsports-2023-107327"]
               ["Mountjoy et al. 2023" "https://doi.org/10.1136/bjsports-2023-106994"]]}
      {:text (tk "In US triathlons, 1.74 of 100,000 participants died or had a cardiac arrest, mostly in the swim. Most were middle-aged and older men, often with a heart disease nobody knew about.")
       :grade :b :also "Deaths and cardiac arrests in US triathlons"
       :links [["Harris et al. 2017" "https://doi.org/10.7326/m17-0847"]]}
      {:text (tk "Duathlon: after 10 km of running and 30 km of cycling near the threshold, 7 trained athletes ran 5 km more than 2 minutes slower.")
       :grade :b :also "After 10 km of running and 30 km of cycling"
       :links [["Berry et al. 2016" "https://pmc.ncbi.nlm.nih.gov/articles/PMC4879437/"]]}]
     :links [findings/document]}]})
