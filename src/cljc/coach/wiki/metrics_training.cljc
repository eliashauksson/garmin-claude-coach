(ns coach.wiki.metrics-training
  "The Metrics page's entries about the training itself: Training, cycling power, fitness, one activity, thresholds and
  peaks. Texts only; their keys are explained in `coach.wiki.metrics-daily`."
  (:require [coach.i18n :refer [tk]]))

(def groups
  [{:id "training" :title (tk "Training")
    :intro (tk "The Training section on the Trends page. It uses Garmin's training load per activity, or the app's estimate for rides Garmin never saw. The Training load (TSS) section above it uses the app's own TSS.")
    :items
    [{:id "garmin-load" :name (tk "Garmin training load") :src :garmin
      :what (tk "How much one activity asked of your body, on Garmin's scale. The heatmap, the weekly bars and the 28-day totals add these up.")
      :how (tk "From EPOC, the extra oxygen your body keeps using after exercise, which Garmin estimates from your heart rate.")
      :read (tk "It lets you compare a run, a ride and a swim fairly. It is on a different scale from TSS, so don't mix them. A hard hour is often around 100–150 on this scale.")
      :see ["tss"]
      :more {:known (tk "Garmin estimates from heartbeats the extra oxygen you need after exercise to regain balance (EPOC). For acute training load, each activity counts fully, then fades over 10 days. Garmin scales the total to 7 days. Older watches just add up the last 7 days.")
             :limits (tk "Garmin uses heart rate alone, so strength training and downhill running count for less than they cost your muscles. For rides you record on another device, Garmin's value is missing and the app supplies its own estimate.")
             :used (tk "The coach plans your training using TSS. It sees Garmin's training load only when writing about a single activity.")
             :links [[(tk "Garmin: training load")
                      "https://www.garmin.com/en-US/garmin-technology/running-science/physiological-measurements/training-load/"]]}}
     {:id "load-estimate" :name (tk "Training load (estimate)") :src :app
      :what (tk "The app's own version of Garmin's training load, for activities Garmin has none for, such as rides recorded on a Coros bike computer. They count in the Training cards and the readiness estimate like Garmin's.")
      :how (tk "Like Garmin, from EPOC: the load builds up while you train above about a third of your maximum heart rate, much faster the harder you go, eases off when you go easy, and keeps building through long efforts. On a ride with a power meter, power is used as well, so short surges count that a slow heart rate misses. The constants are fitted to Garmin's own load on your activities and refitted as new ones come in.")
      :read (tk "Read it like Garmin's load. On your past activities it was about 12% from Garmin's in the middle case and 9% for rides. Single workouts can be further off.")
      :more {:formula (tk "The app follows your training in steps of 30 seconds. Each step adds load by its intensity, raised to nearly the 4th power, and takes a little away for recovery. The highest point reached is the load.")
             :limits (tk "Garmin also reads the time between single heartbeats and your breathing, which the recording doesn't contain. A faulty heart rate, for example from a loose watch, goes straight into the estimate.")
             :used (tk "It fills the gap for activities without a load from Garmin, so that your recent load is complete. The app fits it to at least 100 of your activities and again after 20 new Garmin values.")}}
     {:id "acwr" :name (tk "Acute vs chronic load") :src :garmin
      :what (tk "Your training of the last 7 days (acute) compared with what you are used to over the last 4 weeks (chronic).")
      :how (tk "Garmin's acute and chronic load, with their ratio and its optimal range, shown as a band.")
      :read (tk "Around 1 means you train as usual. A sudden jump well above the band is when injuries and illness become more likely. A ratio far below it means you have been resting or detraining.")
      :levels [["< 0.8" (tk "Low: less than you are used to.")]
               ["0.8–1.4" (tk "Optimal: a steady load.")]
               ["1.5–1.9" (tk "High: a quick increase.")]
               ["≥ 2.0" (tk "Very high: a big jump. Take care.")]]
      :see ["basics-load"]
      :more {:known (tk "Garmin divides your training load over the last 7 days by that over the last 28 days. Below 0.8 is \"Low\", 0.8–1.4 \"Optimal\", 1.5–1.9 \"High\" and 2.0 or more \"Very high\". The ratio appears after 2 weeks of training.")
             :limits (tk "Whether a particular ratio really predicts injuries is disputed. After a break, the ratio jumps even if you train very little.")
             :used (tk "The coach doesn't receive this ratio. It uses its own rules to limit how much your training grows from week to week and how much your longest session grows.")
             :links [[(tk "Garmin manual: load ratio")
                      "https://www8.garmin.com/manuals/webhelp/GUID-025D75CF-3445-49E1-8D81-1AA74AB4E00F/EN-US/GUID-200689D7-F65C-40F0-BB82-3C51236C676A.html"]]}}
     {:id "load-focus" :name (tk "Load focus") :src :garmin
      :what (tk "How your last 4 weeks of training split into three kinds: low aerobic (long easy work), high aerobic (hard steady work) and anaerobic (short, very hard efforts).")
      :how (tk "Garmin sorts each activity's load by intensity and shows a target range for each kind.")
      :read (tk "A kind that sits below its range shows what your training is missing. A runner who only jogs easy has no high aerobic or anaerobic work.")
      :more {:known (tk "Garmin splits 4 weeks' training load into \"Low aerobic\" (conversational effort), \"High aerobic\" (efforts lasting a few minutes to over 30 minutes) and \"Anaerobic\" (seconds to about 2 minutes). Initial results take 7 days, detailed targets 4 weeks. Garmin doesn't publish how it sets targets.")
             :limits (tk "Garmin sets the target ranges without taking your race or training period into account. During your base period, it's right for the higher intensity ranges to stay nearly empty.")
             :used (tk "The coach doesn't receive Garmin's breakdown. It checks for itself how much of your training that week was easy.")
             :links [[(tk "Garmin manual: load focus")
                      "https://www8.garmin.com/manuals/webhelp/GUID-025D75CF-3445-49E1-8D81-1AA74AB4E00F/EN-US/GUID-C3205D96-DAB6-4C93-A225-5B8D7B5A5621.html"]]}}
     {:id "zones-28d" :name (tk "Time in heart-rate zones") :src :app
      :what (tk "How many minutes you spent in each heart-rate zone, over the last 28 days or in one activity.")
      :how (tk "Counted second by second from each activity's heart rate, with the zone limits from Garmin.")
      :read (tk "Most endurance training should be in the low zones. Hard sessions add a little time in the high ones. If most of your time is in Z3 and Z4, you train a bit too hard for the easy days and too easy for the hard ones.")
      :see ["basics-zones" "year-fitness"]
      :more {:formula (tk "Every second with a heart rate counts in the zone it falls in. Seconds below Z1 are not shown.")
             :limits (tk "Your heart follows an effort with a delay, so in short hard repeats much of the work is counted a zone too low. If the limits don't fit your thresholds, the whole split is off.")}}
     {:id "period" :name (tk "28-day totals") :src :app
      :what (tk "Hours, distance, Garmin load and number of sessions over the last 28 days, with the change from the 28 days before.")
      :how (tk "Added up from your activities.")
      :read (tk "Large jumps from one period to the next are worth a second look, in either direction.")
      :more {:formula (tk "Sum of the last 28 days, today included, compared with the sum of the 28 days before them.")
             :limits (tk "A race, a holiday or an illness in one of the two periods changes the comparison more than your training does. The window moves on every day, so a big week can drop out of it overnight.")}}
     {:id "year-review" :name (tk "Year in review") :src :app
      :what (tk "Your calendar year as a story: time, sessions, distance, elevation gain and training load in total, then by sport, month and weekday, your biggest days, your longest streaks, a drawing of your GPS tracks and the summits you reached. On the card before the last, Claude writes a short review of the year when you ask for it, from these numbers and the names of the summits you reached; the request is listed under the API costs. The last card puts the year on one picture to save or share. The picture is made in your browser and nothing is uploaded; your GPS tracks are on it only when you switch them on.")
      :how (tk "Added up from your activities. Hours run from start to stop, pauses included, as on the Today page. A day is active when it has an activity, and a week counts for a streak when it has one between Monday and Sunday. Training load is Garmin's, or the app's estimate where Garmin has none. The drawing shows the tracks that start within 50 km of where most of them start. A peak is reached for the first time when no earlier visit is recorded in any year.")
      :read (tk "The change in percent compares with the same dates of the year before, so a year still running is not measured against a whole one. It is left out when your records only begin in that year. Peaks are compared as a count, not in percent.")
      :see ["period" "load-estimate" "peaks-bagged" "year-fitness" "year-recovery"]
      :more {:formula (tk "Totals from 1 January to the end of the year, or to today while the year is running. Change = (this year − year before) ÷ year before.")
             :limits (tk "It only knows what was recorded. A year without a watch, or with activities missing, looks weaker than it was.")
             :used (tk "If you ask for it, Claude writes a short review of your year. It gets these numbers and the names of the summits you reached, but no tracks and no names of activities.")}}
     {:id "year-fitness" :name (tk "Year in review: fitness, power and zones") :src :app
      :what (tk "What the year's training did: your peak fitness (CTL) and your hardest week, your estimated FTP and best cycling power, your running VO₂ max with Garmin's race predictions, and how your heart-rate time was split over the zones.")
      :how (tk "The hardest week is the week from Monday to Sunday with the most TSS. Best power is the highest average over each length of effort, from the year's bike rides. The FTP is the app's estimate, never Garmin's. VO₂ max counts only the days Garmin measured it. A change since the start of the year is measured from the value in force on 1 January or, without one, from the first value of the year. The zone share is the time in Z1 and Z2 out of all time in Z1 to Z5.")
      :read (tk "Peak fitness, best power and the zone share are compared with the same dates of the year before. FTP, VO₂ max and the race predictions are compared with your own start of the year. A large share in Z1 and Z2 is normal for endurance training.")
      :see ["ctl" "tss" "ftp" "power-curve" "vo2max" "race-predictions" "zones-28d" "year-review" "year-recovery"]
      :more {:formula (tk "Peak fitness = the highest CTL of the year. Zone share = time in Z1 and Z2 ÷ time in Z1 to Z5.")
             :limits (tk "Best power needs all-out efforts, so a year without them looks weaker than it was. The zone share is only as good as your heart-rate zones.")}}
     {:id "year-recovery" :name (tk "Year in review: recovery, plan and coach") :src :app
      :what (tk "How you recovered and how you used the plan: your average sleep with your sleep score and daily steps, your resting heart rate and overnight HRV with their lowest and highest months, and your planned sessions, your RPE, the plan adjustments you accepted and the coach's notes.")
      :how (tk "Averages are over the days that were measured; a night without data is left out, and so are today's steps. A month needs 10 measured days to be named lowest or highest. A planned session is done when an activity of its kind was recorded that day or you marked it done, skipped when you marked it so, and missed when its day passed without it. Cancelled sessions and today's open ones aren't counted. RPE is the one you gave in the app, else the one from the watch. A plan adjustment counts when you accepted at least one of its changes.")
      :read (tk "Sleep, steps, resting heart rate and HRV are compared with the same dates of the year before only when that year has at least half as many measured days. Compare your resting heart rate and HRV only with your own. The plan and the coach aren't compared with the year before.")
      :see ["sleep" "rhr" "hrv" "year-review" "year-fitness"]
      :more {:formula (tk "Average = sum of the measured days ÷ number of measured days.")
             :limits (tk "A few measured days can distort an average, which is why a month needs 10 of them. Another watch may measure sleep and HRV differently, so a jump on the day you changed watches says little about you.")}}
     {:id "animations" :name (tk "Animations")
      :what (tk "Five animations of a time frame you pick: this year, the last 12 months, everything, or your own dates. Tangle draws every route in one circle. Month by month gives each week, month or year a small drawing of its own. Layers stacks the routes by date. One way lays all your kilometres end to end across the globe. Place by place draws the routes on the map, first where you were most often. The year in review shows all five for its year.")
      :how (tk "The numbers count every activity of the time frame, also those without GPS, which have no route to draw. Hours run from start to stop, pauses included, as in the year in review. In the first three, each route is scaled to the same size and loses its place. One way starts in the large city nearest to where most of your routes start, until you pick another. In Place by place, routes that start within 5 km of the most frequent start form one place, and the largest ones are shown one by one, for up to 90 seconds; it counts only activities with GPS. Its map tiles come from OpenStreetMap, as on the Map page.")
      :read (tk "Bold bands are routes you repeat. Gaps in the stack are days without a route. In One way a pin is taller the longer the activity was.")
      :see ["year-review" "period"]}
     {:id "training-status" :name (tk "Training status") :src :garmin
      :what (tk "Garmin's one-word summary of how your training is going.")
      :how (tk "From your VO₂ max trend and your training load. It depends on activities recorded with Garmin, so rides recorded only on another device are missing from it.")
      :read (tk "Productive and Maintaining are good. Unproductive, Strained and Overreaching say your training is not paying off or is too much.")
      :levels [[(tk "Productive") (tk "Your fitness is rising with your training.")]
               [(tk "Maintaining") (tk "Your fitness is steady.")]
               [(tk "Peaking") (tk "You are in top shape, ready to race.")]
               [(tk "Recovery") (tk "A light period to recover.")]
               [(tk "Unproductive") (tk "You train, but your fitness is not rising.")]
               [(tk "Strained") (tk "You train more than your body copes with.")]
               [(tk "Overreaching") (tk "Far too much for too long: rest.")]
               [(tk "Detraining") (tk "Too little training: you are losing fitness.")]]
      :more {:known (tk "Garmin compares trends in your VO₂ max, acute training load and HRV status. It needs about 2 weeks with several activities and at least 1 VO₂ max estimate per week. Unrecorded activities, heat and altitude can distort the result. Garmin doesn't publish the cut-offs between states.")
             :limits (tk "Garmin judges the trend from just a few numbers. A hot week or a hilly route can lower your estimated VO₂ max and make good training look \"Unproductive\".")
             :used (tk "The app only displays your status. The coach doesn't receive it and judges your training by your sessions, your recovery and the preceding weeks.")
             :links [[(tk "Garmin: training status")
                      "https://www.garmin.com/en-US/garmin-technology/running-science/physiological-measurements/training-status/"]]}}]}

   {:id "power" :title (tk "Cycling power")
    :intro (tk "Shown once a ride has power from a power meter, from Coros or Garmin. Power is how hard you push the pedals, measured in watts (W).")
    :items
    [{:id "ftp" :name (tk "FTP") :src :app
      :what (tk "Functional threshold power: the most power you could hold for about an hour, in watts. It is the cycling version of your threshold.")
      :how (tk "Estimated as the higher of 95 % of your best 20 minutes and your best hour in the last 90 days. If Garmin has an FTP too, the newer of the two is used.")
      :read (tk "It only goes up when you ride hard for 20 minutes or more, so it can lag behind your real fitness. Training zones and TSS are based on it.")
      :see ["basics-zones" "power-curve" "year-fitness"]
      :more {:formula (tk "FTP = the higher of 0.95 × your best 20 minutes and your best 60 minutes, from the rides of the last 90 days. A new value replaces the old one when it differs by at least 2%.")
             :worked (tk "Best 20 minutes at 260 W, without a longer hard effort: 0.95 × 260 = 247 W.")
             :moves (tk "A new best over 20 or 60 minutes raises it. It falls when an old best is more than 90 days ago and your newer ones are lower. Without any effort of 20 minutes in that time, the last value stays.")
             :limits (tk "The 95% is an average. Your real threshold can lie about 10% higher or lower. After months of only easy riding, the value is too low.")
             :used (tk "The coach gets it, and is told whether it comes from Garmin or from this estimate, to set power targets for your rides. It also decides the TSS of every ride with power.")}}
     {:id "wkg" :name (tk "Watts per kg") :src :app
      :what (tk "Your FTP divided by your body weight: how much power you have for each kilogram you carry.")
      :how (tk "Your weight is your last weigh-in of the past 30 days, or else the one in your Garmin profile.")
      :read (tk "It decides how fast you climb. A heavier rider needs more watts for the same speed uphill.")
      :levels [["< 2" (tk "A beginner or an occasional rider.")]
               ["2–3" (tk "A regular rider.")]
               ["3–4" (tk "A fit amateur.")]
               ["4–5" (tk "A strong club racer.")]
               ["5+" (tk "Elite.")]]
      :see ["ftp"]
      :more {:formula (tk "FTP ÷ body weight in kg.")
             :worked (tk "280 W at 70 kg: 280 ÷ 70 = 4.0 W/kg.")
             :limits (tk "An old weight makes it wrong. It says little about flat roads, where the wind counts more than your weight. Raising it by eating too little costs you training and health.")
             :used (tk "The coach gets it together with your FTP.")}}
     {:id "vo2max-cycling" :name (tk "VO2 max · cycling") :src :app
      :what (tk "An estimate of your VO₂ max (the most oxygen your body can use, a measure of aerobic fitness) from your cycling power.")
      :how (tk "10.8 × your best 5-minute W/kg + 7 (ACSM cycling equation), from the last 90 days.")
      :read (tk "Only as good as your hardest 5 minutes: without an all-out effort it underestimates. It is not comparable with Garmin's running VO₂ max.")
      :see ["vo2max"]
      :more {:formula (tk "VO₂ max = 10.8 × best 5 minutes in W ÷ body weight in kg + 7, in ml of oxygen per kg and minute.")
             :worked (tk "300 W over 5 minutes at 70 kg: 10.8 × 300 ÷ 70 + 7 = 53.3.")
             :limits (tk "The formula assumes that everybody turns oxygen into power equally well, but people differ. The value also moves with your weight when your fitness stays the same.")
             :used (tk "The coach sees it, marked as an estimate, next to your FTP.")}}
     {:id "power-curve" :name (tk "Power curve") :src :app
      :what (tk "Your best average power for each length of effort, from 1 second to 1 hour.")
      :how (tk "The best of all rides in the last 90 days, in the 90 days before, and of all time.")
      :read (tk "The left end shows your sprint power, the right end your endurance. Compare the lines to see where you got stronger.")
      :more {:formula (tk "For each length of time, the highest average power you held for that long in any ride. The app uses 1, 5, 15 and 30 seconds and 1, 2, 5, 10, 20, 30 and 60 minutes.")
             :limits (tk "It shows only what you tried. A dip often means that you never rode all out for that long. A power meter that reads wrong for a moment can set a false best at the short end.")
             :used (tk "The app takes your FTP and your VO₂ max for cycling from it.")}}]}

   {:id "fitness" :title (tk "Fitness")
    :intro (tk "The Fitness section on the Trends page: your fitness over the last 6 months, on Garmin's scale.")
    :items
    [{:id "vo2max" :name (tk "VO₂ max (running)") :src :garmin
      :what (tk "The most oxygen your body can use while exercising, in millilitres per kilogram of body weight per minute. The best single measure of aerobic fitness.")
      :how (tk "Garmin estimates it from your pace and heart rate on outdoor runs. The chart shows each day it changed.")
      :read (tk "A higher value means a fitter body, but it changes slowly: look at weeks, not a single step. Heat, trails and hills can lower it for a while. It falls with age.")
      :example (tk "A healthy untrained adult is typically in the 30s or low 40s. A well-trained recreational athlete is around 50–60, and elite endurance athletes reach 70 or more.")
      :see ["race-predictions" "year-fitness"]
      :more {:known (tk "Garmin compares pace and heart rate during steady stretches of your run. You need to run outdoors with GPS at 70% of your maximum heart rate or more for at least 10 or 15 minutes, depending on your watch. Garmin publishes neither the formula nor the margin of error.")
             :limits (tk "Garmin estimates your VO₂ max from pace and heart rate without a laboratory measurement. If your maximum heart rate is wrong, the estimate is wrong too.")
             :used (tk "The coach plans by your thresholds because they guide your training. Your VO₂ max appears in your year in review.")
             :links [[(tk "Garmin: VO₂ max")
                      "https://www.garmin.com/en-US/garmin-technology/running-science/physiological-measurements/vo2-max/"]]}}
     {:id "endurance-score" :name (tk "Endurance score") :src :garmin
      :what (tk "How well you can keep up long efforts, as a single number placed on a scale from Recreational to Elite.")
      :how (tk "Garmin combines your VO₂ max with the load of all your activities over recent weeks and months. The limits between the levels are Garmin's, for your age and sex.")
      :read (tk "It rises with consistent training of any kind and falls during long breaks. The line under the gauge tells you how many points are left to the next level.")
      :more {:known (tk "Your VO₂ max carries the most weight. Garmin also considers your last 2 to 3 months of training and, separately, your last 2 weeks. Your longest activities carry extra weight. Every sport you record with heart rate counts.")
             :limits (tk "The score tells you nothing about your speed or how ready you are to train today. Training you record on another device is missing.")
             :used (tk "You can see your endurance score in the app. The coach doesn't receive it.")
             :links [[(tk "Garmin: endurance score")
                      "https://www.garmin.com/en-US/garmin-technology/running-science/physiological-measurements/endurance-score/"]]}}
     {:id "acclimation" :name (tk "Heat and altitude acclimation") :src :garmin
      :what (tk "How used your body is to training in heat and living or training at altitude.")
      :how (tk "Garmin builds it up from outdoor activities in warm weather or high up. It fades within a few weeks without them. It is shown only when there is something to show, and only a reading from the last 14 days.")
      :read (tk "Heat runs from 0 to 100 percent. Altitude is the height in metres you are currently used to. Useful before a hot race or one high in the mountains.")
      :more {:known (tk "Activities above 22 °C count for heat, above 800 m for altitude. Garmin adjusts VO₂ max and training status so slow runs in heat don't suggest lost fitness. Heat acclimation takes 1 to 2 weeks of prolonged daily exposure. Garmin doesn't publish the calculation.")
             :limits (tk "Garmin only knows about activities you record with your watch. A stay in the mountains or a sauna visit won't show up without a recording.")
             :used (tk "When planning your week, the coach receives your latest value if it's at most 14 days old.")
             :links [[(tk "Garmin: heat and altitude acclimation")
                      "https://www.garmin.com/en-US/garmin-technology/running-science/physiological-measurements/heat-and-altitude-acclimation/"]]}}
     {:id "weight" :name (tk "Weight and body fat") :src :garmin
      :what (tk "Your weigh-ins, from a Garmin scale or what you entered in Garmin Connect.")
      :how (tk "Shown as they come from Garmin, the last one of each day. Body fat appears only if your scale measures it. Watts per kg uses your last weigh-in of the past 30 days, otherwise the weight in your Garmin profile.")
      :read (tk "Weight swings by a kilo or two from day to day with water and food. Look at weeks, not days.")
      :more {:known (tk "A Garmin scale estimates body fat by passing a weak current from foot to foot. Garmin advises weighing yourself barefoot at the same time of day and waiting 2 hours after eating, drinking, exercising or using a sauna.")
             :limits (tk "How much you've drunk affects the scale's estimate of body fat from a weak current. For body fat, the trend matters more than a single reading.")
             :used (tk "The coach receives your latest weigh-in from the past 90 days, your weight change over about 4 weeks and your body fat if available.")
             :links [[(tk "Garmin manual: body fat from its scales")
                      "https://www8.garmin.com/manuals/webhelp/GUID-0BADEBCF-960D-4961-856C-86B9204BC169/EN-US/GUID-CB348359-1E39-491B-86B5-79CB12FB6A8C.html"]]}}]}

   {:id "activity" :title (tk "One activity")
    :intro (tk "The values on an activity's page, calculated from its second-by-second data.")
    :items
    [{:id "recovery-hr" :name (tk "Heart rate recovery") :src :garmin
      :what (tk "How far your heart rate fell in the first minutes after you stopped.")
      :how (tk "Measured by the watch if you leave it running briefly after stopping. Many activities don't have it.")
      :read (tk "A bigger drop is generally better, but it depends on how hard the end of the activity was. Compare similar workouts with each other.")
      :more {:known (tk "Heart rate recovery = heart rate when you stop your watch − heart rate 2 minutes later. A higher number generally suggests a healthier heart. Garmin advises standing still for those 2 minutes and gives no ranges for good or poor readings.")
             :worked (tk "In Garmin's example, your heart rate is 140 bpm at the end and 90 bpm after 2 minutes. Your drop is 140 − 90 = 50 bpm.")
             :limits (tk "You'll get different readings if you stop abruptly or keep walking. Heat and tiredness also change the result.")
             :used (tk "You can see your heart rate recovery in the app. The coach doesn't receive it.")
             :links [[(tk "Garmin manual: recovery heart rate")
                      "https://www8.garmin.com/manuals/webhelp/GUID-025D75CF-3445-49E1-8D81-1AA74AB4E00F/EN-US/GUID-4A13852E-C46C-47A7-B552-F6CF50E526EE.html"]]}}
     {:id "running-dynamics" :name (tk "Running dynamics") :src :garmin
      :what (tk "How you move: ground contact time (how long a foot stays on the ground), vertical oscillation (how much you bounce) and stride length.")
      :how (tk "From a compatible watch or chest strap. Values your device doesn't measure are left out.")
      :read (tk "They change with speed, slope and tiredness, so compare runs at a similar pace. There is no single ideal value.")
      :more {:known (tk "Garmin's middle ranges among runners are 163–173 steps per minute, 249–277 ms ground contact and 8.2–9.7 cm vertical oscillation at the chest. Taller runners take fewer steps and bounce more. Faster pace increases bounce. Left-right balance requires a chest strap or another accessory.")
             :limits (tk "Be careful about changing your stride just to improve a number. It helps little and can hurt you.")
             :used (tk "You can see your running dynamics in the app. The coach doesn't receive these values.")
             :links [[(tk "Garmin manual: running dynamics")
                      "https://www8.garmin.com/manuals/webhelp/GUID-025D75CF-3445-49E1-8D81-1AA74AB4E00F/EN-US/GUID-EE9E7F6F-49BE-4452-82E6-B40371D0AEC1.html"]]}}
     {:id "strength-sets" :name (tk "Strength sets") :src :garmin
      :what (tk "The exercises of a strength workout with their sets, repetitions and heaviest weight.")
      :how (tk "Your watch counts repetitions and guesses the exercise; you can correct them in Garmin Connect. Rests and exercises it couldn't name are left out. Weight appears only if it was entered.")
      :read (tk "Use it to see what you did and how the weights progress. The coach sees it too.")
      :more {:known (tk "Your watch counts each return of the arm wearing it to its starting position and displays the count after 4 repetitions. Garmin says leg exercises may go uncounted. You can correct repetitions and weight on the watch after each set and the rest later in Garmin Connect.")
             :limits (tk "Your watch counts wrist movements. It often miscounts exercises where your hand stays still, such as barbell squats or the leg press.")
             :used (tk "The coach sees the exercises, sets, repetitions and weight from your gym sessions and uses them to plan your next sessions.")
             :links [[(tk "Garmin manual: recording strength training")
                      "https://www8.garmin.com/manuals/webhelp/GUID-0221611A-992D-495E-8DED-1DD448F7A066/EN-US/GUID-7C8D56F5-E9F5-4825-9F66-3CC9124B2979.html"]]}}
     {:id "moving-time" :name (tk "Moving time") :src :app
      :what (tk "The time you actually spent moving. The elapsed time next to it includes stops, such as waiting at a traffic light.")
      :how (tk "From the activity's data. Gaps longer than 10 seconds count as pauses.")
      :read (tk "Pace, speed and TSS use moving time, so a coffee stop doesn't make you look slow.")
      :more {:formula (tk "The number of seconds with data. A gap of up to 10 seconds is filled with the last value, a longer one counts as a pause.")
             :limits (tk "If the watch goes on recording while you stand still, that time counts as moving. The other way round, a watch that pauses by itself can miss a very slow climb.")
             :used (tk "TSS and pace are calculated from it. There are 2 exceptions in the coach's planning: for mountain athletes, hikes and ski tours count with their short breaks, and for swimmers and triathletes, swims count with the rests at the wall.")}}
     {:id "ngp" :name (tk "Grade-adjusted pace (NGP)") :src :app
      :what (tk "Your running pace as if the run had been on flat ground. Running uphill is slower but harder, and this corrects for that.")
      :how (tk "Each second's speed is adjusted for the slope (Minetti's energy cost of running), then averaged so that the hard parts count more, like NP.")
      :read (tk "It makes hilly and flat runs comparable. It is used for the running TSS (rTSS).")
      :see ["np"]
      :more {:formula (tk "The slope is taken over the last 10 seconds, and the speed is multiplied by what running costs on that slope compared with flat ground. Then the same steps as for NP: averages over 30 seconds, 4th power, average, 4th root.")
             :limits (tk "It knows the slope, not the ground. Mud, snow, steps, wind and altitude don't count. On steep technical descents it makes you look slower than your effort. Slopes above 45% count as 45%.")
             :used (tk "The TSS of your runs and the efficiency factor (EF) are made from it. The pace targets in your sessions are real pace, not this one.")}}
     {:id "np" :name (tk "Normalized power (NP)") :src :app
      :what (tk "The steady power that would have cost your body the same effort as your uneven ride, in watts. Surges are harder on the body than steady riding at the same average.")
      :how (tk "A 30-second rolling average of power, raised to the 4th power, averaged, then the 4th root (Coggan).")
      :read (tk "It is higher than the average power when the ride was uneven, and about equal when it was steady. It is used for TSS and IF.")
      :more {:formula (tk "Take the average power of every 30 seconds in a row, raise each to the 4th power, average them, and take the 4th root.")
             :worked (tk "Ride 1 hour at 100 W and 1 hour at 200 W: the average is 150 W, but NP is about 171 W.")
             :moves (tk "Surges, climbs and sprints lift it above the average. Coasting counts as 0 W.")
             :limits (tk "It says how hard the ride was as a whole, not at any one moment. In short rides with a few sprints it can come out higher than the power you could have held steadily.")}}
     {:id "if" :name (tk "Intensity factor (IF)") :src :app
      :what (tk "How hard the activity was compared with your threshold. 1.00 is the hardest effort you could hold for an hour.")
      :how (tk "NP ÷ FTP on the bike, NGP ÷ threshold pace on runs.")
      :read (tk "A long ride has a low IF and a short race a high one, because nobody can keep a high intensity for hours.")
      :levels [["< 0.75" (tk "Easy: recovery or a long, relaxed ride.")]
               ["0.75–0.85" (tk "Steady: a solid endurance ride.")]
               ["0.85–0.95" (tk "Tempo: comfortably hard.")]
               ["0.95–1.05" (tk "Threshold: close to the most you could do for an hour.")]
               ["> 1.05" (tk "Very hard: a short race or intervals.")]]
      :see ["np" "basics-zones"]
      :more {:formula (tk "Ride: NP ÷ FTP. Run: NGP ÷ threshold pace, both taken as speeds.")
             :worked (tk "NP of 200 W with an FTP of 250 W: 200 ÷ 250 = 0.80.")
             :limits (tk "It is only as good as your threshold. If you see more than 1 on an effort of well over an hour, your threshold is probably set too low.")
             :used (tk "Squared, it gives the TSS. The coach sees it when it writes about an activity.")}}
     {:id "vi" :name (tk "Variability index (VI)") :src :app
      :what (tk "How even your power was over the ride.")
      :how (tk "NP ÷ average power.")
      :read (tk "A high value means lots of stopping, starting and surging, which is more tiring than steady riding at the same average.")
      :levels [["1.00–1.05" (tk "Very steady, like a time trial.")]
               ["1.05–1.10" (tk "Mostly steady.")]
               ["> 1.10" (tk "Lots of surges, like a group ride or hilly terrain.")]]
      :see ["np"]
      :more {:formula (tk "VI = NP ÷ average power. A perfectly steady ride gives 1.00.")
             :worked (tk "NP of 210 W at an average of 200 W: 210 ÷ 200 = 1.05.")
             :limits (tk "Hills, traffic lights and riding in a group raise it without you having ridden badly.")}}
     {:id "kj" :name (tk "Work (kJ)") :src :app
      :what (tk "The mechanical work you did on the pedals, in kilojoules.")
      :how (tk "The sum of power over every second.")
      :read (tk "Roughly the number of food calories you burned, because the body turns about 4 kcal of food into 1 kcal of pedalling work: so 1 kJ of work is about 1 kcal used.")
      :more {:formula (tk "Work in kJ = average power in W × seconds ÷ 1000.")
             :worked (tk "200 W for 1 hour: 200 × 3600 ÷ 1000 = 720 kJ, so roughly 720 kcal of food.")
             :limits (tk "It counts work, not strain. An hour of sprints and a steady hour can have the same number. The kcal are a rough figure, because people differ in how much of their energy reaches the pedals.")}}
     {:id "ef" :name (tk "Efficiency factor (EF)") :src :app
      :what (tk "How much output you get for each heartbeat: the faster or harder you go for the same heart rate, the better.")
      :how (tk "NP ÷ average heart rate on the bike, NGP in metres per minute ÷ average heart rate on runs.")
      :read (tk "Compare similar easy sessions over weeks: a rising EF means better aerobic fitness. Don't compare different kinds of session or different days with heat or hills.")
      :more {:formula (tk "Ride: NP ÷ average heart rate. Run: NGP in metres per minute ÷ average heart rate.")
             :worked (tk "NP of 200 W at an average of 140 bpm: 200 ÷ 140 = 1.43.")
             :moves (tk "It rises when you go faster at the same heart rate. Heat, tiredness and drinking too little raise your heart rate and lower it.")
             :limits (tk "Rides and runs have different scales, and so do two power meters. In hard or very uneven sessions the number means little.")
             :used (tk "The app compares your easy sessions of the last 3 weeks with those of the 3 weeks before. If the EF is more than 5% higher, it tells you that you have become fitter.")}}
     {:id "decoupling" :name (tk "Aerobic decoupling") :src :app
      :what (tk "How much your output per heartbeat dropped from the first half of the activity to the second. A sign that your body is tiring or overheating.")
      :how (tk "EF of the first half compared with EF of the second, in percent. Needs at least 20 minutes.")
      :read (tk "A small drop means your endurance holds up at that effort. Heat and hills raise it too.")
      :levels [["< 5 %" (tk "Good: your aerobic endurance holds up at that effort.")]
               ["5–8 %" (tk "Acceptable.")]
               ["> 8 %" (tk "High: you tired or overheated. The coach flags long runs above this.")]]
      :see ["ef"]
      :more {:formula (tk "(EF of the first half − EF of the second half) ÷ EF of the first half, in percent. Here the EF uses average power or average grade-adjusted speed.")
             :worked (tk "EF 1.50 in the first half and 1.44 in the second: (1.50 − 1.44) ÷ 1.50 = 4%.")
             :moves (tk "Heat, drinking too little, a start that was too fast and a lack of endurance raise it.")
             :limits (tk "It needs a steady effort. With intervals or a hilly second half it says nothing about your endurance. A negative value usually means that you started slowly.")
             :used (tk "If a long session shows more than 8% and the next long one is planned longer, the coach suggests changing the plan.")}}
     {:id "peaks" :name (tk "Peak values") :src :app
      :what (tk "Your best average heart rate, speed and power over 5 seconds, 1, 5, 20 and 60 minutes within the activity.")
      :how (tk "The best rolling average for each length of time in the activity.")
      :read (tk "Shows what you did in the hardest parts. The short ones show your sprint, the long ones your endurance.")
      :more {:formula (tk "The highest average of heart rate, pace and power over 5 seconds and over 1, 5, 20 and 60 minutes in a row. Lengths longer than the activity are left out.")
             :limits (tk "Jumps in the GPS signal can make a false best pace over 5 seconds. Your best heart rate and your best pace don't have to come from the same minutes.")}}
     {:id "planned-vs-actual" :name (tk "Planned vs actual") :src :app
      :what (tk "For an activity that fulfilled a planned session: each block's target next to what you did. The coloured bars in the charts are the targets, one per block.")
      :how (tk "The coach gives every step a target: heart rate when the point is staying in a zone, pace (min/km) when it is about a specific speed, power on rides. The blocks are laid over the activity by time from its start. Each step's actual value is its average over that time (pace from the average speed). A single target value gets a small band (±2 bpm, ±5 s/km, ±5 W). Swims are not compared: their pace targets are per 100 m, and a pool recording has no speed second by second.")
      :read (tk "Look at the work blocks first. Pauses and a late start shift the activity against the plan, so later blocks can be off by a few minutes.")
      :more {:formula (tk "For each step: the average from its planned start to its planned end, compared with the target's range. The result is below, within or above it.")
             :limits (tk "Your heart rate needs some time to rise, so the first repeat often reads too low although you did it well. An average also hides an uneven step.")
             :used (tk "When the coach writes about the activity, it sees every step with its target, your value and the result.")}}
     {:id "aerobic-te" :name (tk "Aerobic training effect") :src :garmin
      :what (tk "Garmin's rating from 0 to 5 of how much an activity improved your aerobic fitness.")
      :how (tk "From the activity's heart rate and your fitness level.")
      :read (tk "Most sessions should be between 2 and 4. A 5 means more than your body can absorb: expect to need rest.")
      :levels [["0–0.9" (tk "No effect.")]
               ["1.0–1.9" (tk "Minor: recovery.")]
               ["2.0–2.9" (tk "Maintaining your fitness.")]
               ["3.0–3.9" (tk "Improving your fitness.")]
               ["4.0–4.9" (tk "Highly improving.")]
               ["5.0" (tk "Overreaching: more than you can absorb.")]]
      :more {:known (tk "Garmin scales the training load estimate from 0 to 5 for your fitness. Fitter people score lower for the same effort. Typical scores are 2.0–3.0 for a long slow run, at least 3.5 for a 5 km race and at least 4.0 for 10 km.")
             :limits (tk "The score tells you how strong the effect was, not whether the session was right for you. A long easy session and a short hard one can score the same.")
             :used (tk "For your activities over the last 14 days, the coach sees this score alongside heart rate, TSS and how hard each activity felt.")
             :links [[(tk "Garmin: training effect")
                      "https://www.garmin.com/en-US/garmin-technology/running-science/physiological-measurements/training-effect/"]]}}]}

   {:id "looking-back" :title (tk "Looking back")
    :intro (tk "How an activity compares with your earlier ones: under every activity, and on the page Looking back. The app works all of it out from your recordings.")
    :items
    [{:id "best-efforts" :name (tk "Best efforts and records") :src :app
      :what (tk "Your fastest 1, 5 and 10 km, half marathon and climbing, your best power on the bike, and your longest activities.")
      :how (tk "The fastest stretch anywhere in an activity counts, not only from its start. Stops count too, as in a race. A climbing record is the fastest stretch that ends so many metres higher than it began. Flat parts and descents on the way take their time but add no metres. The longest time leaves breaks out.")
      :read (tk "Under an activity you see what it was worth on that day. A record beaten since still says so. An activity gets a place once you have at least five others to compare it with.")
      :see ["repeat-climbs" "power-curve"]
      :more {:formula (tk "For distances and climbing: the shortest time between two points of the recording that far apart, or with the second that many metres higher than the first.")
             :limits (tk "Where the GPS jumps, that stretch doesn't count. A wrong recording, such as a lift or a car ride, can still set a record. Leave it out under Looking back › Records, and the next best takes its place.")
             :used (tk "Only shown to you. The coach doesn't use them to plan.")}}
     {:id "repeat-climbs" :name (tk "Climbs you repeat") :src :app
      :what (tk "A climb of at least 80 m with an average of 3 % or more that you did several times, with every time you took for it.")
      :how (tk "The app looks for the climbs in each recording and compares them with your other activities of the same kind of sport. It doesn't matter which way you came or went on after. Runs, rides and hikes are kept apart.")
      :read (tk "The time runs from the bottom to the top, stops included. A climb is listed after three times. If you mostly start or finish it elsewhere, the app keeps the part your recordings share.")
      :see ["repeat-routes" "same-heart-rate"]
      :more {:formula (tk "Average grade = metres climbed ÷ length. Climbing rate in m/h = metres climbed ÷ time × 3600.")
             :limits (tk "GPS is off by a few metres, so times can be off by some seconds, more so on short climbs. Two parallel paths less than about 45 m apart count as one. Climbs by lift are left out by their speed.")
             :used (tk "Only shown to you. The app names a climb after the map: the pass, summit, hut or place at the top, and the village it starts from. You can rename or hide it at any time under Looking back › Repeats.")}}
     {:id "repeat-routes" :name (tk "Routes you repeat") :src :app
      :what (tk "The same way from start to finish, done several times in the same direction.")
      :how (tk "Two activities are on the same route when they run close to each other all the way and their lengths differ by no more than 3 %. On a round trip you may start somewhere else.")
      :read (tk "The time is for the whole activity, stops included. The other direction is a route of its own.")
      :see ["repeat-climbs"]
      :more {:formula (tk "Speed on a route = its length ÷ your time from start to finish.")
             :limits (tk "A short extra loop makes it another route. Its climbs are still compared.")
             :used (tk "Only shown to you. The app names a route after the map: the village it starts from and the most notable place on the way. You can rename or hide it at any time under Looking back › Repeats.")}}
     {:id "same-heart-rate" :name (tk "Time at the same heart rate") :src :app
      :what (tk "What each of your times on a climb or route would have been at your usual heart rate there.")
      :how (tk "The app compares how far your heart rate was above resting with how far it usually is there, and changes the time in the same proportion.")
      :read (tk "If these times fall over months, you have become faster for the same effort. Look at the direction, not at single days.")
      :see ["ef" "repeat-climbs"]
      :more {:formula (tk "Time × (your heart rate that day − resting heart rate) ÷ (your usual heart rate there − resting heart rate).")
             :limits (tk "Heat, little sleep, caffeine and stress move the heart rate too. The app takes your resting heart rate of today for all years, and assumes that speed rises evenly with heart rate, which is only roughly true.")
             :used (tk "Only shown to you, as an estimate.")}}
     {:id "similar-activities" :name (tk "Against similar ones") :src :app
      :what (tk "How this activity went against others of a similar length and climbing in the 12 months before.")
      :how (tk "The app takes the middle pace and heart rate of the similar ones. Then it allows for how hard you went by comparing heart rates above resting.")
      :read (tk "\"Faster than usual\" with heart rate allowed for is a good sign. Within 1.5 % it counts as your usual form.")
      :see ["ef" "same-heart-rate"]
      :more {:formula (tk "Similar means the same kind of sport, a length within 25 % and climbing per km within 8 m or 35 %. For each: pace × (average heart rate − resting heart rate). The difference to the middle value is the percentage shown.")
             :limits (tk "Heat, wind, ground and tired legs show up here too. It needs a few similar activities with heart rate.")
             :used (tk "Only shown to you.")}}
     {:id "splits" :name (tk "Splits") :src :app
      :what (tk "The activity cut into kilometres, 5 km pieces on a ride, or its climbs.")
      :how (tk "From the recording: time, pace or speed, heart rate and climbing for each piece. These are not the laps of your watch.")
      :read (tk "Tap one to see it in the charts and on the map. Compare pieces with similar climbing.")
      :more {:formula (tk "Pace = time of the piece ÷ its length. Its heart rate is the average over that time.")
             :limits (tk "The last piece is often shorter. Stops count in the time of a piece.")
             :used (tk "Only shown to you.")}}
     {:id "ski-runs" :name (tk "Runs and lifts") :src :app
      :what (tk "A day on skis or a snowboard cut into its runs and lift rides, a ski tour into its climbs and runs.")
      :how (tk "From the recorded height: wherever you went up at least 30 m is a lift or a climb, the rest is a run. Queueing at a lift and resting at its top belong to the run.")
      :read (tk "Tap one to see it in the charts and on the map. The map shows runs and ways up in two colours.")
      :see ["splits"]
      :more {:formula (tk "Speed = distance ÷ time of the run or ride, stops included, but not the time your watch was paused.")
             :limits (tk "Two lifts with hardly any descent between them count as one. A ride down in a cable car counts as a run. Cross-country skiing keeps its kilometres.")
             :used (tk "Only shown to you.")}}
     {:id "laps" :name (tk "Laps") :src :app
      :what (tk "The laps your watch recorded: those of a workout, or those you pressed yourself.")
      :how (tk "They come from Garmin or COROS as recorded. Automatic laps, such as one every kilometre, only repeat the splits, so they aren't shown.")
      :read (tk "Small differences between the fast laps mean that you paced them well. Tap a lap to see it in the charts and on the map.")
      :see ["splits" "same-session"]
      :more {:formula (tk "If the watch had a workout, it says which laps were fast. Otherwise the app takes every second lap when each is at least 12 % quicker than those beside it. It needs at least three.")
             :limits (tk "Laps you pressed can be read wrongly, for example when a break is as long as a fast lap. Older activities get their laps bit by bit, over a day or two. Rides from COROS that were stored earlier have none.")
             :used (tk "Only shown to you. The coach doesn't use them to plan.")}}
     {:id "same-session" :name (tk "The same interval session") :src :app
      :what (tk "The last times you did an interval session like this one, up to five.")
      :how (tk "Two sessions count as the same when their fast laps are equally long, within 8 %, and their number differs by one at most. So 5 × 1 km and 6 × 1 km are compared, 3 × 1 km and 8 × 1 km are not.")
      :read (tk "Faster at the same heart rate, or as fast at a lower one, is progress. Hills, heat and tired legs change a single session.")
      :see ["laps" "similar-activities"]
      :more {:formula (tk "Pace = time of all fast laps ÷ their distance. The heart rate is their average, weighted by time.")
             :limits (tk "The breaks between the fast laps aren't compared. A pyramid, with laps of different lengths, has no such comparison, nor have e-bike rides.")
             :used (tk "Only shown to you. The coach doesn't use them to plan.")}}]}

   {:id "thresholds" :title (tk "Thresholds")
    :intro (tk "The personal values the app scores your activities with. The line under an activity shows the ones it used.")
    :items
    [{:id "lthr" :name (tk "Lactate threshold heart rate (LTHR)") :src :garmin
      :what (tk "The heart rate you can hold for about an hour. Above it, the body tires quickly; below it, it can go on for a long time.")
      :how (tk "From Garmin's lactate threshold detection. A new value applies from the day it was measured. If Garmin has none, the app estimates it from your hardest efforts of the last year, and marks it as an estimate. The coach then plans a test to find the real one.")
      :read (tk "The heart-rate TSS (hrTSS) counts one hour at this heart rate as 100. A wrong threshold makes all your scores too high or too low, so a measured value is better than an estimate.")
      :see ["basics-zones"]
      :more {:known (tk "Garmin uses VO₂ max, heart rate and pace from recent runs. Chest straps help detect changes in heart rate, HRV and breathing across sustained stretches above and below threshold. Experienced runners reach it around 90% of maximum heart rate, others often much lower.")
             :limits (tk "Your watch often measures heart rate at the wrist, where readings can lag or go astray during hard efforts. A chest strap works better. This threshold is for running. On the bike it's usually lower.")
             :used (tk "Your heart-rate TSS is based on this value. The coach receives it and knows whether it was measured or estimated.")
             :links [[(tk "Garmin: lactate threshold")
                      "https://www.garmin.com/en-US/garmin-technology/running-science/physiological-measurements/lactate-threshold/"]]}}
     {:id "hr-zones" :name (tk "Heart-rate zones and max HR") :src :garmin
      :what (tk "Your five heart-rate zones and your maximum heart rate (the highest you can reach).")
      :how (tk "As set in Garmin Connect.")
      :read (tk "Used for the time in zones and, with resting heart rate, for hrTSS. Your real maximum is higher than any formula guesses for some people and lower for others, so check it after an all-out effort.")
      :see ["basics-zones"]
      :more {:known (tk "Garmin defaults to 220 − your age, sometimes 12 bpm high or low, and raises your maximum with higher readings. Zones span 50–60%, 60–70%, 70–80%, 80–90% and 90–100% of maximum. You can instead set zones by threshold, which separates zones 4 and 5.")
             :worked (tk "At age 40, your estimated maximum is 220 − 40 = 180 bpm. Zone 2 covers 60–70% of that, or 108–126 bpm.")
             :limits (tk "Zones based on percentages of your maximum fit some people poorly because thresholds fall at different percentages. An incorrect maximum shifts all your zones.")
             :used (tk "The app uses these zones to count your time in each. The coach sets its own targets from the thresholds in your athlete file.")
             :links [[(tk "Garmin manual: heart rate zones")
                      "https://www8.garmin.com/manuals/webhelp/GUID-025D75CF-3445-49E1-8D81-1AA74AB4E00F/EN-US/GUID-A8716C0B-B267-4C42-B45F-B9C7928BCA19.html"]]}}
     {:id "threshold-pace" :name (tk "Threshold pace") :src :garmin
      :what (tk "The running pace you can hold for about an hour.")
      :how (tk "From Garmin's lactate threshold detection.")
      :read (tk "The running TSS (rTSS) counts one hour at this pace, adjusted for hills, as 100.")
      :more {:known (tk "Garmin estimates your threshold pace alongside your threshold heart rate. For experienced runners, it falls between 10 km race pace and half marathon pace.")
             :limits (tk "This pace applies to flat, firm ground on the day you measured it. After a break, it's too fast.")
             :used (tk "The app uses your threshold pace as the basis for calculating the TSS of your runs.")
             :links [[(tk "Garmin: lactate threshold")
                      "https://www.garmin.com/en-US/garmin-technology/running-science/physiological-measurements/lactate-threshold/"]]}}
     {:id "rest-hr-scoring" :name (tk "Resting heart rate for scoring") :src :garmin
      :what (tk "The resting heart rate of the activity's day, used to work out how hard your heart worked.")
      :how (tk "From Garmin's daily data. On days without it, your usual resting heart rate.")
      :read (tk "hrTSS is based on your heart rate reserve: the range between resting and maximum heart rate. How far up that range you went is what counts.")
      :more {:known (tk "In your Garmin profile, you can use the average your watch measures or enter your own value.")
             :limits (tk "If your resting heart rate is set too low or too high, every heart-rate TSS changes a little.")
             :used (tk "The app uses this resting heart rate only to calculate your TSS from heart rate.")
             :links [[(tk "Garmin manual: heart rate zones")
                      "https://www8.garmin.com/manuals/webhelp/GUID-025D75CF-3445-49E1-8D81-1AA74AB4E00F/EN-US/GUID-A8716C0B-B267-4C42-B45F-B9C7928BCA19.html"]]}}]}

   {:id "peaks-page" :title (tk "Peaks")
    :intro (tk "The Peaks page and the peaks on the Map tab: summits your GPS tracks passed.")
    :items
    [{:id "peaks-bagged" :name (tk "Peaks bagged") :src :app
      :what (tk "The number of different summits you have reached. A summit counts as bagged when the GPS track of a hike, run or ride passes within 75 m of its top, at about its height. Because watches measure altitude by air pressure, which drifts, a track within 25 m of the top may be up to 120 m lower, otherwise up to 80 m. Virtual and indoor rides never count.")
      :how (tk "After each sync the app loads the peaks of the map areas your tracks touch (the world prominence dataset of Andrew Kirmse and Jonathan de Ferranti, from GitHub; names from swisstopo in Switzerland and from OpenStreetMap elsewhere), once per area, and checks every new track against them. Only coarse map blocks and squares are asked for, never your tracks. The dataset's positions can be tens of metres off, so in each downloaded square the app also moves every summit to the highest nearby point of Mapterhorn's terrain model, which the 3D map shows; passing either position counts. A peak you reached without recording (or one that was wrongly counted) can be added or removed by hand.")
      :read (tk "A peak reached again counts as another visit, not as another peak.")
      :see ["prominence"]
      :more {:formula (tk "A peak counts when your track passes within 75 m of it and, where the recording has altitude, comes no lower than 80 m below the summit. For a pass within 25 m, 120 m are allowed, because watches measure altitude by air pressure, which drifts.")
             :limits (tk "With a weak GPS signal a peak can be missed, and a path close under a summit can count although you didn't go up. Indoor and virtual activities never count. Where the recording jumps by more than 500 m, the app doesn't join the two points.")}}
     {:id "prominence" :name (tk "Prominence") :src :app
      :what (tk "How far a summit stands above the lowest saddle that leads to higher ground. A 3000 m peak in a big range can have 50 m of prominence if it is only a shoulder of its neighbour; a 170 m hill in Denmark has little more than 10 m.")
      :how (tk "The heights and prominences come from the world prominence dataset of Andrew Kirmse and Jonathan de Ferranti (2023), worked out from a 30 m elevation model; the app calculates nothing itself. Names and surveyed heights come from swisstopo's swissNAMES3D (Switzerland) and OpenStreetMap contributors.")
      :read (tk "The usual rule for a summit of its own is 30 m, and that is the smallest summit the app shows (the dataset has nothing below it). The elevation model is smoothed, so prominences of sharp alpine summits are a little low.")
      :see ["peaks-bagged"]
      :more {:limits (tk "It tells you how much a summit stands out from its surroundings, not how high, hard or beautiful it is. A famous peak on a long ridge can have little prominence.")}}]}
   {:id "gear" :title (tk "Gear")
    :intro (tk "The Gear page shows how much you've used your bikes, shoes and other gear, and their parts.")
    :items
    [{:id "gear-wear" :name (tk "Wear of your gear") :src :app
      :what (tk "See how many kilometres, hours or days you've used a chain, a tyre or a pair of shoes, or how long it's been since a job like waxing the chain. You'll see when to check again. The bar ends at the upper limit of the range. The dotted line marks the first check.")
      :how (tk "Each new ride counts for your default bike and each new run or hike for your default shoes. For other gear, like skis or a backpack, you choose which types of activity count automatically. To choose different gear for an activity, go to \"How did it go?\" on Today or open the activity's page. For bikes and shoes, indoor rides, e-bike rides and walks count only if you choose them. For other gear, indoor rides and walks count automatically only if it goes with all activities.")
      :read (tk "Green means you're below the range, amber means you're in it and red means you're past it. Amber means it's time to check for wear. If you select Still good, the app reminds you again at shorter intervals each time.")
      :more {:formula (tk "After each check, the next is due a third of the way to the upper limit of the range. The gap is at least 5% of that limit. The app adjusts the range using gear you wore out for the same use. The usual value counts once, each item of the same model twice and each of another model half as much as the usual value. For gear with no usual range, the range extends from 20% below to 20% above the lifespan of the first item you wear out.")
             :limits (tk "Distance is only a guide. Rain, dirt, your weight and your power affect how fast your gear wears out. The app ignores these factors. The weights given to earlier parts were chosen for the app and don't come from a study.")
             :known (tk "Starting ranges: chain 3000 to 5000 km, chain waxing 300 to 400 km, tyre sealant 90 to 180 days, shoes 600 to 800 km. You can set your own range for each.")
             :links [[(tk "Cycling Weekly: when to replace a chain") "https://www.cyclingweekly.com/products/how-often-should-you-replace-your-chain-and-cassette-and-does-cross-chaining-really-matter"]]}}]}])
