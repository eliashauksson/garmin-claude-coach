(ns coach.wiki.cycling
  "The wiki's page Cycling, from CYCLING in training-principles.md. Texts only; `coach.wiki.pages` explains the keys."
  (:require [coach.i18n :refer [tk]]
            [coach.wiki.findings :as findings]))

(def page
  {:id "cycling" :title (tk "Cycling")
   :intro (tk "This page covers road, gravel and mountain biking. The shared basics apply too, but where the rules differ, this page takes priority. A label shows how well each rule is supported.")
   :sports [:cycling]
   :sections
   [{:id "zones" :title (tk "Zones and how to steer")
     :items
     [{:text (tk "Use your heart rates at the aerobic and lactate thresholds tested on the bike. Your cycling heart rate is usually lower than when running, by 4–15 bpm in two studies.")
       :grade :b :src "Use cycling-tested"}
      {:text (tk "Your heart rate sets the zone and power guides you within it. The aerobic threshold averages about 70% of critical power but varies widely, so your test result takes priority.")
       :grade :b :src "HR sets the zone"}
      {:text (tk "As a rough guide, you ride below 55% of FTP in the recovery zone, at 55–65% in Z1, 65–75% in Z2, 76–90% in Z3, 91–105% in Z4 and above 105% in Z5.")
       :grade :d :src "HR sets the zone"}
      {:text (tk "For intervals shorter than about 3 minutes, use power or how hard it feels because your heart rate responds late.")
       :grade :c :src "Intervals <~3 min"}
      {:text (tk "On long rides, keep to your heart rate limit and let power fall. The power you can produce at your aerobic threshold drops as the hours pass.")
       :grade :b :src "Long rides: hold the HR cap"}
      {:text (tk "Indoors, always use a strong fan. You can do about 15% more work at the same heart rate. Without a fan, lower your power and keep the same heart rate limit.")
       :grade :b :src "Always a strong fan"}]}
    {:id "week" :title (tk "The week")
     :items
     [{:text (tk "If you train only for cycling, your long ride takes up to half your weekly endurance time, capped at 4 hours. From about 11.5 hours a week, the limit becomes 35% instead. With 6, 8 or 14 hours a week, you can ride for up to 3, 4 or 4.9 hours respectively.")
       :grade :d :src "Long session: long ride"}
      {:text (tk "Ride long in Z1–Z2, adding race-pace blocks only in the specific period. Extend the ride by at most 15–20 minutes a week and go easy or rest the next day.")
       :grade :c :src "Long ride: Z1–Z2"}
      {:text (tk "Claude plans consecutive long days only for events that last several days. You ride in Z1–Z2 and take an easy day or rest after the block.")
       :grade :c :src "Back-to-back long days"}
      {:text (tk "You lose less strength after long rides than after long runs, so you can tolerate longer rides. Cycling gives your bones little stimulus.")
       :grade :b :src "Less strength loss"}
      {:text (tk "On rides of 2–3 hours, take up to 60 g of carbohydrate per hour. On longer or race-like rides, take up to 90 g per hour from glucose and fructose after practising this, and less on slow rides. Only trained riders take more than 90 g per hour.")
       :grade :b :src "Fuel: rides 2–3 h"}]}
    {:id "sessions" :title (tk "Key sessions")
     :items
     [{:text (tk "Claude adds tempo, threshold, VO2max and sprint sessions only when your thresholds are close together. See Shared basics.")
       :grade :c :src "Tempo: 3 × 10"}]
     :table
     {:head [(tk "Session") (tk "How long") "Zone" (tk "What for")]
      :rows
      [{:cells [(tk "Endurance ride")
                (tk "1–3 hours")
                "Z1–Z2"
                (tk "The bulk of your training")]
        :grade :c :src "Endurance: 1–3 h"}
       {:cells [(tk "Long ride")
                (tk "2.5–5 hours, within your long-ride limit")
                "Z1–Z2"
                (tk "Eating on the way")]
        :grade :c :src "Long: 2.5–5 h"}
       {:cells ["Tempo"
                (tk "From 3 × 10 to 3 × 20 min, 2–5 min recovery")
                "Z3"
                (tk "Only without a wide gap between your thresholds")]
        :grade :c :src "Tempo: 3 × 10"}
       {:cells [(tk "Threshold")
                (tk "4 × 8 min, 2–3 min recovery")
                "Z4"
                (tk "Better results in recreational riders than 4 × 4 or 4 × 16 min")]
        :grade :b :src "Threshold: 4 × 8 min"}
       {:cells ["VO2max"
                (tk "3–6 × 4–5 min with equal recovery, or 2–3 sets of 10–13 × 30 s hard with 15 s recovery")
                "Z5"
                (tk "Both ways raise your maximum oxygen uptake")]
        :grade :b :src "VO2max: 3–6 × 4–5"}
       {:cells ["Sprints"
                (tk "4–6 × 30 s all-out, at least 4 min recovery")
                "Z5"
                (tk "Second choice after longer intervals")]
        :grade :a :src "Sprints: 4–6 × 30 s"}]}}
    {:id "growth" :title (tk "How fast to grow")
     :items
     [{:text (tk "Trained amateurs in studies ride about 6–12 hours a week. No cycling study sets a safe weekly increase, so Claude follows the shared basics.")
       :grade :b :src "Trained amateurs in studies"}
      {:text (tk "Claude usually plans pyramidal training, with most time in Z1–Z2, less in Z3 and least in Z4–Z5. Polarised training puts almost nothing in Z3. It offers no time-trial advantage and at most a small VO2max gain in highly trained riders.")
       :grade :a :src "Pyramidal by default"}]}
    {:id "periods" :title (tk "The periods to the goal")
     :items
     [{:text (tk "In base, you do endurance rides, a long ride and heavy strength work 2 times a week. Without a wide gap between your thresholds, you add 1 weekly Z3 session, later Z4.")
       :grade :c :src "Base: endurance + long ride"}
      {:text (tk "In the specific period, you do 1–2 hard sessions a week. A long ride with race-pace blocks towards the end counts as 1.")
       :grade :c :src "Specific: 1–2 hard/wk"}
      {:text (tk "During your 7–14 days of taper, you cut volume by 40–60% and keep the same intensity and number of rides.")
       :grade :a :src "Taper: 7–14 d"}]}
    {:id "strength" :title (tk "Strength")
     :items
     [{:text (tk "Train your legs with heavy weights 2 times weekly for at least 8–12 weeks, longer than the usual 4–8. Do about 4 leg exercises, 3–4 sets each, progressing from a weight you can lift about 11 times to one you can lift 4 times. Evidence of similar performance and efficiency gains in women and men has low certainty.")
       :grade :a :src "Heavy leg strength 2×/wk"}
      {:text (tk "Then keep 1 strength session a week throughout the season. Without it, your gains fade within about 8 weeks.")
       :grade :b :src "Then 1×/wk"}
      {:text (tk "For your bones, add short bouts of jumping to strength training if your joints allow, especially if you don't run. The trial used 5 × 5 minutes a week.")
       :grade :b :src "Bones: strength work"}
      {:text (tk "You can choose whether to train at a low pedalling cadence. Studies disagree on the benefits.")
       :grade :b :src "Low-cadence work"}]}
    {:id "tests" :title "Tests"
     :items
     [{:text (tk "Your FTP is 95% of your average power in a 20-minute all-out test. Use the same warm-up, bike and place each time. Repeat results vary by about 3%, but yours may be about 10% above or below your true threshold, so check against heart rate and how you feel.")
       :grade :b :src "FTP = 95%"}
      {:text (tk "You can use critical power instead, for example from all-out efforts of 3, 7 and 12 minutes. Keep it separate from FTP.")
       :grade :b :src "Critical power (e.g."}
      {:text (tk "Indoor and outdoor FTP values agree on average, but yours may differ. Test where you train.")
       :grade :b :src "Indoor and outdoor FTP"}]}
    {:id "warning" :title (tk "Warning signs")
     :items
     [{:text (tk "If your heart rate rises or your cadence falls at the same power late in a steady ride, you're tiring. Compare only similar rides.")
       :grade :b :src "HR up or cadence down"}
      {:text (tk "If knee, back or shoulder pain persists, your hands go numb or you develop saddle sores, reduce your training load and have your bike fit checked.")
       :grade :b :src "Persistent knee, back"}
      {:text (tk "Eating too little for your training is common among amateurs too. If you miss periods, get ill repeatedly, suffer a stress fracture or see your power fall, stop losing weight and see a professional.")
       :grade :b :src "Low energy intake"}
      {:text (tk "If you have palpitations, faint or feel chest pain, stop riding and see a doctor. Endurance athletes more often develop atrial fibrillation, a heart rhythm disorder.")
       :grade :b :src "Palpitations, fainting"}]}
    {:id "road" :title (tk "Road")
     :from "ROAD CYCLING"
     :items
     [{:text (tk "What counts on the road is the power you can sustain, your power per kg on climbs and how much power you have left after hours of riding.")
       :grade :b :src "Decided by sustained power"}
      {:text (tk "For events lasting 4–8 hours, aim for long rides of 3–5 hours within your limit. You needn't cover the full distance. If time is short, combine 3-hour rides with interval training.")
       :grade :c :src "Long ride 3–5 h for events"}
      {:text (tk "In the specific period, train at threshold on climbs like those in your race. Ride 2 × 10–20 minutes in Z3–Z4 in the last hour of a long ride. Practise riding in a group, descending and eating.")
       :grade :c :src "Specific: threshold on climbs"}
      {:text (tk "Your taper lasts 7–10 days for a road race, or 10–14 days if it's hilly or lasts several days.")
       :grade :c :src "Taper 7–10 d"}]}
    {:id "gravel" :title "Gravel"
     :from "GRAVEL"
     :items
     [{:text (tk "We found no gravel training study. Your endurance, long ride and taper follow road cycling practice, while surges and bike handling come from mountain biking.")
       :src "No gravel training study"}
      {:text (tk "Within your long-ride limit, build towards 80–90% of race time for races lasting at most 6 hours. For longer races, ride at most 70% of race time, about every other week.")
       :grade :c :src "Long ride up to 80–90%"}
      {:text (tk "In the specific period, ride mostly on gravel or rough roads. Practise climbing on loose ground with your weight on the rear wheel, cornering on loose surfaces and choosing your line.")
       :grade :c :src "Mostly on gravel"}
      {:text (tk "Races average about 50–85% of FTP and 70–85% of maximum heart rate, with surges. For shorter races, add efforts lasting 30 seconds to 5 minutes.")
       :grade :c :src "Race average roughly"}
      {:text (tk "Carry food and drink and practise using them. In a 206 km race in cool weather, over half the riders lost more than 2% of their body weight.")
       :grade :b :src "Carry and practise food"}]}
    {:id "mtb" :title (tk "Mountain bike")
     :from "MTB (cross-country, marathon)"
     :items
     [{:text (tk "Power fluctuates sharply, and your power meter misses the effort of handling the bike. Claude plans by time and heart rate or how hard it feels.")
       :grade :b :src "Power is spiky"}
      {:text (tk "For cross-country, combine VO2max work with short repeats of 30 seconds or 20 seconds hard and 40 seconds easy. Practise fast starts and surges when tired.")
       :grade :b :src "Cross-country: VO2max"}
      {:text (tk "For marathons and stage races, first build power at your aerobic threshold, then at your lactate threshold and over 1 minute. Keep your effort even, including on climbs.")
       :grade :b :src "Marathon/stage: high power"}
      {:text (tk "For a marathon, your long ride lasts 3–5 hours within your limit, mostly off-road. For stage races, you train on consecutive long days.")
       :grade :c :src "Marathon: long ride 3–5 h"}
      {:text (tk "Practise bike handling 1 day a week when you're fresh, on terrain you can manage.")
       :grade :c :src "Skills 1×/wk"}
      {:text (tk "Alongside the heavy leg exercises above, train your trunk muscles and your grip strength.")
       :grade :b :src "Heavy leg strength as above"}
      {:text (tk "After a crash, if you hit your head or suspect a concussion, stop riding and get checked by a doctor.")
       :grade :d :src "Crash: head hit"}]}
    {:id "sure" :title (tk "How sure is this")
     :items
     [{:text (tk "We found no study establishing a safe weekly increase, how often you need recovery weeks or the best length for your long ride.")
       :also "A safe weekly increase, the rhythm of recovery weeks"}
      {:text (tk "Allowing half your weekly endurance time for a long ride, capped at 4 hours, draws on coaching practice and the smaller loss of strength after cycling. No trial has tested either figure.")
       :also "the long ride may take up to half of the week's time, with a cap of 4 hours"}
      {:text (tk "We found no training trials for gravel or mountain bike marathons, and none for women racing off-road or riders over 60.")
       :also "Training trials for gravel and marathon mountain biking"}]}
    {:id "studies" :title (tk "Research findings")
     :intro (tk "These are the most important studies behind this page, each with a link. Most trials are small and tested young, trained men, and we read most of the papers only as abstracts.")
     :items
     [{:text (tk "Riders who are equally strong when fresh differ after hours in the saddle: the more successful of 14 amateurs lost 6.5% of their 20-minute power, the less successful 12.5%.")
       :grade :b :also "Riders with similar fresh power differ after hours of work."
       :links [["Barsumyan et al. 2025" "https://doi.org/10.3389/fspor.2025.1530162"]]}
      {:text (tk "In 50 cyclists, the power at the same marker of intensity varied by 23% from person to person. Percentages are only a start, and your own test counts for more.")
       :grade :b :also "The first threshold lies about 30% below critical power"
       :links [["Meixner et al. 2025" "https://doi.org/10.1155/tsm2/2008291"]]}
      {:text (tk "Threshold heart rate was 14–15 beats per minute lower on the bike than on the treadmill in healthy adults, and about 4 lower in trained athletes.")
       :grade :b :also "Threshold heart rate was 14–15 bpm lower on the bike"
       :links [["Chuang et al. 2026" "https://doi.org/10.1186/s13102-026-02124-7"]
               ["Basset et al. 2000" "https://doi.org/10.1007/s004210050033"]]}
      {:text (tk "FTP from a 20-minute test repeats within about 3%. On average it matches the highest effort at which lactate stays level, but for a single rider it can be about 9% off.")
       :grade :b :also "FTP from a 20-minute test repeats within about 3%"
       :links [["Klitzke Borszcz et al. 2020" "https://doi.org/10.1055/a-1018-1965"]
               ["Klitzke Borszcz et al. 2019" "https://doi.org/10.1123/ijspp.2018-0572"]]}
      {:text (tk "Pyramidal training and polarized training, with hardly any moderate work, led to the same time-trial results (13 studies). Polarized training raised VO2max slightly more in highly trained people and short programmes (17 studies).")
       :grade :a :also "Polarized and pyramidal training lead to the same"
       :links [["Rosenblat et al. 2025" "https://doi.org/10.1007/s40279-024-02149-3"]
               ["Silva Oliveira et al. 2024" "https://doi.org/10.1007/s40279-024-02034-z"]]}
      {:text (tk "4 × 8 minutes at the highest effort they could hold, twice a week for 7 weeks, brought 35 recreational cyclists more than 4 × 4 minutes, 4 × 16 minutes or easy riding alone.")
       :grade :b :also "4 × 8 minutes at the highest effort that can be held"
       :links [["Seiler et al. 2013" "https://doi.org/10.1111/j.1600-0838.2011.01351.x"]]}
      {:text (tk "Repeats of 30 s with 15 s rest beat longer intervals in two small trials, while a review of 239 protocols favours repeats of 2 minutes and more. Both kinds work.")
       :grade :b :also "VO2max: repeats of 30 s with 15 s rest"
       :links [["Rønnestad et al. 2015" "https://doi.org/10.1111/sms.12165"]
               ["Rønnestad et al. 2021" "https://doi.org/10.1123/ijspp.2020-0647"]
               ["Schoenmakers et al. 2026" "https://doi.org/10.1186/s13102-026-01766-x"]]}
      {:text (tk "Longer intervals raised VO2max and peak power more than 30-second sprints in 12 trials of low quality. Another analysis saw no clear difference.")
       :grade :a :also "Longer intervals beat 30-second sprints"
       :links [["Xiao et al. 2026" "https://doi.org/10.1519/jsc.0000000000005374"]
               ["Yang et al. 2025" "https://doi.org/10.1186/s13102-025-01191-6"]]}
      {:text (tk "Late in rides of 3–4 hours, trained riders held their power better with 100 or 120 g of carbohydrate an hour than with 60 g.")
       :grade :b :also "Up to 60 g of carbohydrate an hour for 2–3 hours"
       :links [["Mazza et al. 2026" "https://doi.org/10.1249/mss.0000000000004180"]
               ["Norte et al. 2026" "https://doi.org/10.1111/sms.70326"]]}
      {:text (tk "Heavy strength training improved performance and efficiency without changing VO2max (17 studies, 262 cyclists, low certainty). Women gained as much as men.")
       :grade :a :also "Heavy lifting improves performance and efficiency"
       :links [["Llanos-Lagos et al. 2026" "https://doi.org/10.1007/s00421-025-05883-2"]
               ["Vikmoen et al. 2021" "https://doi.org/10.3390/jfmk6010029"]]}
      {:text (tk "One strength session a week kept the gains during the season. Elite riders who stopped lost much of them within 8 weeks.")
       :grade :b :also "One session a week kept the gains in season"
       :links [["Rønnestad et al. 2010" "https://doi.org/10.1007/s00421-010-1622-4"]
               ["Rønnestad et al. 2016" "https://doi.org/10.1123/ijspp.2015-0372"]]}
      {:text (tk "A taper of about two weeks with 41–60% less volume, at the same intensity and with as many sessions, helps most (27 studies, and 14 in endurance athletes).")
       :grade :a :also "About two weeks, 41–60% less volume"
       :links [["Bosquet et al. 2007" "https://doi.org/10.1249/mss.0b013e31806010e0"]
               ["Wang et al. 2023" "https://doi.org/10.1371/journal.pone.0282838"]]}
      {:text (tk "Among the overuse injuries of recreational riders, the knee came first (32%), then the shoulder (11%) and the lower back (8%).")
       :grade :b :also "Overuse injuries of recreational riders"
       :links [["du Toit et al. 2023" "https://doi.org/10.1080/00913847.2022.2136984"]]}
      {:text (tk "Low bone density in the spine is common among elite road cyclists and was also found in trained amateurs.")
       :grade :b :also "Low bone density at the spine is common"
       :links [["Hilkens et al. 2023" "https://doi.org/10.1249/mss.0000000000003113"]
               ["Mojock et al. 2016" "https://doi.org/10.1097/jsm.0000000000000186"]]}
      {:text (tk "Athletes of all sports have atrial fibrillation, an irregular heartbeat, more often than others. That's a reason to see a doctor if you have symptoms, not to avoid long rides.")
       :grade :b :also "Athletes, all sports together, have more atrial fibrillation"
       :links [["Newman et al. 2021" "https://doi.org/10.1136/bjsports-2021-103994"]]}
      {:text (tk "In cross-country mountain bike races, a quarter of the time is spent above maximal aerobic power, mostly in bursts of 1–5 s (53 studies, mostly competitive men).")
       :grade :b :also "In cross-country a quarter of the race is above"
       :links [["Protzen et al. 2026" "https://doi.org/10.1186/s40798-026-00976-4"]]}
      {:text (tk "In 49 amateurs, 1-minute power, threshold and body weight explained the time in a mountain bike marathon best.")
       :grade :b :also "Marathon in amateurs: 1-minute power"
       :links [["Ahrend et al. 2018" "https://doi.org/10.1136/bmjsem-2017-000293"]]}
      {:text (tk "Only one gravel event has been measured: over 206 km on a cool day, riders lost 2.2% of their body weight.")
       :grade :b :also "No study of gravel training, power, injuries or taper was found."
       :links [["Schuerger et al. 2024" "https://doi.org/10.70252/iwvs1647"]]}]
     :links [findings/document]}]})
