(ns coach.wiki.metrics-daily
  "The Metrics page's entries about the day, the training load and the race: the basics, Today, load, goal race and
  recovery. Texts only; `coach.wiki.metrics-training` has the rest, `coach.views.metrics` shows them."
  (:require [coach.i18n :refer [tk]]))

;; Each entry: :id (anchor), :name, :src (:garmin = Garmin's own value, shown as it comes; :app = calculated
;; here from your data; nil = an idea, not a number), :what (plain words), :how (where it comes from),
;; :read (what a reading means for you). Optional: :levels [[range meaning]…] (a table), :example (a worked
;; number) and :see (ids of entries that explain a term used here).
;; :more, shown under a closed "More detail", is a map of texts: :formula, :known (what Garmin publishes about it),
;; :worked (a worked example), :moves, :limits (where it misleads), :used (by the coach) and :links ([[label url]…]).
;; None is required.
(def groups
  [{:id "basics" :title (tk "The basics")
    :intro (tk "Start here if training terms are new to you. The other entries build on these ideas.")
    :items
    [{:id "basics-sources" :name (tk "Garmin's numbers and the app's numbers")
      :what (tk "Some numbers come straight from your Garmin watch and Garmin Connect. Others are worked out by this app from your activities, including rides recorded on a Coros bike computer.")
      :how (tk "Every entry has a label. \"From Garmin\" means the value is Garmin's own, shown as it comes. \"Calculated by the app\" means the app computed it, in the style of the TrainingPeaks coaching software.")
      :read (tk "The two can differ even when they describe the same thing, for example Garmin's training load and the app's TSS. They are on different scales: use each one against itself over time, not against the other.")}
     {:id "basics-trends" :name (tk "Trends matter more than single days")
      :what (tk "Almost every body measurement moves up and down from one day to the next, for reasons that have nothing to do with fitness: a late dinner, a warm room, a bad night, a cold coming.")
      :how (tk "That is why the app shows averages (over 7 days, for example) and a normal range next to a day's value.")
      :read (tk "One odd number is no reason to worry. Several days in a row in the same direction is a signal worth acting on.")}
     {:id "basics-zones" :name (tk "Heart rate, zones and threshold")
      :what (tk "Your heart rate is how hard your body is working. Zones split it into five bands, from Z1 (very easy) to Z5 (all-out). Your threshold is the hardest effort you could hold for about an hour.")
      :how (tk "The zones are set in Garmin Connect from your maximum heart rate. Threshold is found by Garmin from your hard efforts, or estimated by the app.")
      :read (tk "Most of your training should feel easy.")
      :levels [["Z1" (tk "Very easy: warming up, recovery. You could chat in full sentences all day.")]
               ["Z2" (tk "Easy: the base of endurance. You can talk in full sentences, but you notice the effort.")]
               ["Z3" (tk "Moderate: steady and a little uncomfortable. You can say short sentences.")]
               ["Z4" (tk "Hard: around your threshold. A few words at a time. Sustainable for 20–60 minutes.")]
               ["Z5" (tk "Very hard: close to your maximum. Only for short intervals of a few minutes.")]]
      :see ["lthr" "hr-zones"]}
     {:id "basics-load" :name (tk "Training load, fitness and fatigue")
      :what (tk "Training load is how much a workout asks of your body. Fitness is what your body has gradually got used to. Fatigue is the tiredness left over from recent training.")
      :how (tk "Hard training makes you tired first (fatigue rises within days) and fitter later (fitness rises over weeks). The charts follow both.")
      :read (tk "Being tired after hard training is normal and not a sign of being unfit. You get fitter during the rest that follows it. Fitness is built by many steady weeks, not by one big one.")
      :see ["tss" "ctl" "atl" "tsb"]}
     {:id "basics-recovery" :name (tk "Recovery")
      :what (tk "You don't get fitter while you train but afterwards, while you rest and sleep. Recovery is when your body repairs itself and adapts to the effort.")
      :how (tk "The morning numbers (sleep, HRV, resting heart rate, Body Battery, stress) show how well that is going.")
      :read (tk "Good sleep and easy days are part of training, not time off from it.")
      :see ["readiness" "sleep" "hrv" "rhr"]}]}

   {:id "morning" :title (tk "Today")
    :intro (tk "The readiness ring, the four vitals under it (tap one to see its history) and the week strip on the Today page.")
    :items
    [{:id "readiness" :name (tk "Training readiness") :src :garmin
      :what (tk "A score from 1 to 100 that says how ready your body is for hard training today.")
      :how (tk "Garmin combines six things: last night's sleep, your sleep over the recent nights, how long it thinks you still need to recover, your recent training load against what you are used to, your stress over the last days, and your HRV. Each one is shown as a bar.")
      :read (tk "Use the level as a guide for the day. The lowest bar tells you why the score is not higher: it is usually sleep or too much recent training.")
      :levels [["95–100" (tk "Prime: you are at your best. A good day for a race or your hardest session.")]
               ["75–94" (tk "High: ready for hard training.")]
               ["50–74" (tk "Moderate: fine for normal training, perhaps not your hardest effort.")]
               ["25–49" (tk "Low: keep it easy or rest.")]
               ["1–24" (tk "Poor: rest. Training hard today would cost more than it gives.")]]
      :see ["recovery-time" "sleep" "hrv"]
      :more {:known (tk "The manual names the inputs: your sleep score of last night, the recovery time left, your HRV status, your recent training load, your sleep over the last 3 nights and your stress over the last 3 days. Diving watches add recent dives. The score is updated all day. The manual doesn't say how much each input counts.")
             :moves (tk "It climbs as your recovery time runs down and drops after a hard session. The bars under the score show which input is holding it back today.")
             :limits (tk "It knows what your watch measured, not how you feel. Heavy legs, a sore throat or a bad week at work outweigh a good score.")
             :used (tk "Below 30 in the morning, the check suggests an easy session in place of a hard, long or test session. The coach also sees your scores of the last 7 days when it plans a week. For the coach the score only supports the picture: your own feeling comes first.")
             :links [[(tk "Garmin manual: training readiness")
                      "https://www8.garmin.com/manuals/webhelp/GUID-EECCAC99-90D6-4AB1-9A3A-EC433D3365E2/EN-US/GUID-C21BE0C8-A08E-4DA1-B6C6-2E0E2DDDB372.html"]]}}
     {:id "readiness-estimate" :name (tk "Training readiness (estimate)") :src :app
      :what (tk "The app's own version of the readiness score. It appears only on mornings when Garmin has none, and is marked \"Estimate\".")
      :how (tk "Built like Garmin's from the same six things: last night's sleep, the two nights before, HRV against your normal range, recovery hours left from recent workouts, recent load and your stress over the last two days. How much each one counts was worked out from your own mornings that have a Garmin score, and is refitted after every sync.")
      :read (tk "Read it like Garmin's score, with the same levels. On your past mornings it was about 8 points away from Garmin's on average and never more than one level off. It tends to come out too high after a very hard workout.")
      :more {:formula (tk "100 minus a deduction for each of the 6 factors. A factor at 100% costs nothing, and the lower it is, the more it costs. How much each one can cost is fitted to your own mornings with a Garmin score. Before that, last night's sleep costs most, then the 2 nights before.")
             :limits (tk "It rebuilds Garmin's score from the outside. Garmin names the inputs but not how much each one counts. With few mornings to learn from, the estimate is less exact. And like Garmin's score, it doesn't know how you feel.")
             :used (tk "The morning check treats it like Garmin's score. Below 30 it suggests an easy session in place of a hard session, a long one or a test, and it says that the value is an estimate.")}}
     {:id "recovery-time" :name (tk "Recovery time") :src :garmin
      :what (tk "The number of hours Garmin thinks your body needs before another hard session.")
      :how (tk "Set after each activity from how hard it was, then adjusted by your sleep and stress.")
      :read (tk "A guide, not a rule. Easy training during recovery time is fine. It only says: don't go hard yet. A long recovery time after an ordinary day means you are carrying a lot of tiredness.")
      :more {:known (tk "Garmin compares training load (extra oxygen needed after exercise, estimated from heartbeats) with your fitness and recent training. The countdown to your next hard session lasts up to 4 days. Poor sleep or stress lengthens it. Good sleep and little stress shorten it. Garmin's formula is unpublished.")
             :limits (tk "The countdown tells you how long to wait before a hard session. You can train easy sooner. Rides you record on another device are missing.")
             :used (tk "The coach uses its own rules to space your hard sessions. The hours left count as 1 of 6 factors in the app's estimate of your training readiness.")
             :links [[(tk "Garmin: recovery time")
                      "https://www.garmin.com/en-US/garmin-technology/running-science/physiological-measurements/recovery-time/"]]}}
     {:id "sleep" :name (tk "Sleep score and stages") :src :garmin
      :what (tk "A score from 0 to 100 for last night, and how long you spent in deep sleep, light sleep, REM sleep (when you dream) and awake.")
      :how (tk "Your watch estimates the stages from your heart rate, HRV and movement during the night.")
      :read (tk "The score looks at how long you slept, the stages, and how restful the night was. The stage split is an estimate, so don't rely on the exact minutes. The trend over several nights matters more than one night.")
      :levels [["90–100" (tk "Excellent")]
               ["80–89" (tk "Good")]
               ["60–79" (tk "Fair: you could do with a bit more or better sleep.")]
               ["0–59" (tk "Poor")]]
      :example (tk "Adults need about 7 to 9 hours. Deep sleep is when the body repairs itself; REM sleep helps memory and mood.")
      :see ["sleep-need" "year-recovery"]
      :more {:known (tk "Heart rate, HRV and movement distinguish light sleep, deep sleep, REM sleep and wakefulness. Your score (0–100) combines sleep duration against age recommendations with stages, overnight stress, restlessness and how often you were awake for over 5 minutes. Garmin doesn't disclose the weights.")
             :limits (tk "Your watch estimates sleep stages from heart rate and movement. A sleep laboratory measures brain waves. If you lie still while awake, your watch may count that time as sleep.")
             :used (tk "If you slept less than 6 hours or scored below 50, the morning check suggests moving your morning session to the evening unless you need daylight for it. The coach also sees your last 7 days of sleep when planning your week.")
             :links [[(tk "Garmin: sleep tracking")
                      "https://www.garmin.com/en-US/garmin-technology/health-science/sleep-tracking/"]]}}
     {:id "hrv" :name (tk "Overnight HRV") :src :garmin
      :what (tk "Heart rate variability: how much the time between two heartbeats varies, in milliseconds (ms). A healthy, rested heart does not tick like a metronome; it varies a little.")
      :how (tk "Measured while you sleep and averaged over the night. The 7-day average is compared with your own balanced range, which Garmin learns from about three weeks of your nights.")
      :read (tk "Higher usually means better recovered, lower means stressed or tired. Only compare it with your own range, never with other people: a normal value for one person is low for another. A 7-day average below your range points to fatigue, illness or stress.")
      :see ["vital-history" "year-recovery"]
      :more {:known (tk "The watch compares the average of your last 7 nights with your own range, which it learns from 3 weeks of sleep. \"Balanced\" means inside that range and \"Unbalanced\" above or below it, so an unusually high value stands out too. \"Low\" is well below your range, \"Poor\" well below what is normal for your age. The manual doesn't say how the range is calculated.")
             :moves (tk "Garmin names tiredness, a greater need for recovery and stress behind an unbalanced or poor status, and training, sleep and food as what shapes HRV in general.")
             :limits (tk "A single night says little, and the values of two people can't be compared. In the second half of the menstrual cycle HRV is often a little lower, without any tiredness behind it: if you track your cycle, a low HRV alone changes nothing on those days.")
             :used (tk "Every morning the app compares last night with the limit in your athlete file. Below it, the check suggests easy training instead of a hard, long or test session, and a recovery session instead of an easy one. If your resting heart rate is too high as well, it suggests a rest day. After 2 days of an unbalanced or low status the coach proposes an adjusted plan. You decide each time.")
             :links [[(tk "Garmin manual: heart rate variability status")
                      "https://www8.garmin.com/manuals/webhelp/GUID-F41EAFB3-6CC9-42DE-9C6C-9E358DBB0671/EN-US/GUID-9282196F-D969-404D-B678-F48A13D8D0CB.html"]]}}
     {:id "rhr" :name (tk "Resting heart rate") :src :garmin
      :what (tk "Your lowest heart rate of the day while at rest, in beats per minute (bpm).")
      :how (tk "Measured by your watch. The tile compares today with your average of the 7 days before.")
      :read (tk "A fitter heart beats more slowly at rest, so over months of training it slowly falls. A few beats above your usual for several days in a row can mean fatigue, illness, heat, alcohol or stress.")
      :example (tk "Most adults are between 60 and 100 bpm, people who train a lot often between 40 and 60. What matters is your own usual value.")
      :see ["vital-history" "year-recovery"]
      :more {:known (tk "Garmin usually measures your resting heart rate while you sleep, shortly before you wake up. It gives 60–100 beats per minute as normal for adults, with lower values for some athletes. Good fitness, enough sleep and little stress lower it.")
             :limits (tk "A new watch, a loose strap or a night without your watch can change the reading even if nothing has changed in you. It's often slightly higher before your period. If you track your cycle, a high reading alone changes nothing on those days.")
             :used (tk "Each morning the app checks your athlete file's limit. At or above it, the check suggests easy training instead of a hard session, long session or test. With low HRV too, it suggests rest. After 2 such days the coach proposes an adjusted plan.")
             :links [[(tk "Garmin: heart rate")
                      "https://www.garmin.com/en-US/garmin-technology/health-science/heart-rate-monitoring/"]]}}
     {:id "cycle" :name (tk "Cycle and phase") :src :app
      :what (tk "Where you are in your menstrual cycle: the cycle day and the phase. Shown only when you turned on cycle tracking in Settings.")
      :how (tk "Counted from your period starts, which you log or Garmin's cycle tracking provides. Menstruation is as logged; ovulation (about 14 days before the next period) and the luteal phase are estimates from your usual cycle length, so they can be off by days. With hormonal contraception there is no natural cycle: only bleeding days are shown. The bar on the Today card shows the phases of this cycle, today and the window in which the next period is expected: half the usual swing in your cycle length either side, at least 1 and at most 5 days, 3 days until you have three cycles recorded.")
      :read (tk "Research finds at most tiny average differences in performance between phases and no benefit from training by phase, and people differ a lot. So the coach does not plan by phase: it adapts to the symptoms you log and how sessions felt. Resting heart rate tends to be a little higher and HRV lower in the luteal phase, so one of them alone is not read as fatigue then. These are worth mentioning to a doctor, over the last six months: no period for 45 days or only one or two periods (low energy availability), cycle lengths 17 or more days apart, two cycles under 21 days, two periods of ten days or more, spotting in two cycles, or heavy bleeding (iron deficiency). The app never diagnoses.")
      :see ["rhr" "hrv"]
      :more {:formula (tk "Your usual cycle length is the median of your last 6 recorded cycles, or 28 days until 2 periods are recorded. Ovulation = usual length − 14 days. Starts less than 15 days apart don't count as a cycle. A gap of more than 60 days counts as a missed period, not as a long cycle.")
             :limits (tk "Only the bleeding is recorded, the ovulation is calculated. Stress, illness, travel or eating too little can shift it without the app noticing. How much HRV and resting heart rate change over the cycle also differs: about 1 woman in 5 shows no drop in HRV.")
             :used (tk "In the luteal phase, a low HRV or a raised resting heart rate alone changes nothing in your plan, unless 3 recorded cycles show that yours don't shift. The coach sees your symptoms, how you feel and whether you are ill. Entries on sex and discharge are never sent to it. After 45 days without a period, the app points it out.")}}
     {:id "body-battery" :name (tk "Body Battery") :src :garmin
      :what (tk "Garmin's estimate of your energy reserve, from 5 (empty) to 100 (full), like a phone battery.")
      :how (tk "It charges while you rest and sleep and drains with activity and stress. Garmin works it out from your HRV and heart rate.")
      :read (tk "The chart shows each day's lowest to highest value. Waking up with a low value means a poor night of recovery. As a rough guide, waking up above 75 is well rested, and below 50 means you started the day tired.")
      :see ["vital-history"]
      :more {:known (tk "Garmin uses heart rate, HRV and movement. Its scale runs from 5 to 100: 5–25 \"Very low\", 26–50 \"Low\", 51–75 \"Medium\", 76–100 \"High\". Sleep and rest recharge it, while activity, stress and time awake drain it. Illness, alcohol and stress can prevent a full recharge overnight.")
             :limits (tk "You can't compare your value with someone else's. It tells you how rested you are, not how fit you are, and sore muscles don't show up in it.")
             :used (tk "If your highest morning value is below 30, the check suggests an easy session instead of a hard session, a long one or a test. The coach sees the last 7 days of values only as background.")
             :links [[(tk "Garmin: Body Battery")
                      "https://www.garmin.com/en-US/garmin-technology/health-science/body-battery/"]]}}
     {:id "respiration" :name (tk "Breathing rate and blood oxygen asleep") :src :garmin
      :what (tk "How many breaths a minute you take while asleep, and how much oxygen your blood carries then. Only newer watches measure them, and blood oxygen usually has to be switched on. Without data, the app leaves them out.")
      :how (tk "From the sensor on your wrist, averaged over the night. The app compares each night with your own 60 days before it.")
      :read (tk "Breathing rate hardly moves from night to night, so a rise of a breath or more over your normal can be an early sign of illness or heavy fatigue. After two such nights the coach suggests keeping it easy. Blood oxygen falls at altitude and also reads low with a loose watch. Neither is a medical measurement.")
      :more {:known (tk "Intervals between heartbeats shorten as you breathe in and lengthen as you breathe out, letting your watch track breathing. Garmin gives adults 12–20 breaths per minute at rest, often fewer if fit, and blood oxygen of 95% or more. Altitude, movement and a loose watch lower the oxygen reading.")
             :limits (tk "A loose watch, cold hands or movement can interfere with your blood oxygen reading. A single night tells you little.")
             :used (tk "Breathing limit = average over at least 14 previous nights + 1 breath per minute or your usual variation, whichever is greater. After 2 nights above it, the coach proposes an adjusted plan. Blood oxygen 3 points or more below average for 2 nights only triggers a note.")
             :links [[(tk "Garmin: breathing rate")
                      "https://www.garmin.com/en-US/garmin-technology/health-science/respiration-rate/"]]}}
     {:id "vital-history" :name (tk "History, 7-day average and normal range") :src :app
      :what (tk "Tap a card under the readiness ring to see how that value has moved over 30 days, 90 days, a year or all time.")
      :how (tk "The thin line is the value of each day, and the 7-day average smooths out the ups and downs. Over longer than about four months each day is a faint dot instead, and over more than about 13 months the thick line is the 28-day average. The shaded band is your normal range: the average of your last 60 days, give or take one typical swing (one standard deviation). It is worked out here from your own data, and is not Garmin's balanced range for HRV.")
      :read (tk "A day inside the band is an ordinary day for you. A day outside it is unusual, and several in a row are worth noticing. For resting heart rate, above the band is the worrying side. For HRV and sleep, below it is.")
      :see ["basics-trends"]
      :more {:formula (tk "Normal range = average of the last 60 days ± 1 standard deviation. Averages use only the days that have a value. A day without one is left out and doesn't count as 0.")
             :moves (tk "A few unusual days widen the band, steady weeks narrow it.")
             :limits (tk "The band moves with you. After several bad weeks it has shifted, and bad values look ordinary. Some days fall outside it by chance, even in healthy weeks. After a break from wearing the watch, it rests on few days.")}}
     {:id "week-progress" :name (tk "This week") :src :app
      :what (tk "The week strip: your planned sessions for each day, and how much of the week's training time and load you have done so far.")
      :how (tk "Time and training stress score (TSS) of this week's activities, against the planned sessions' time and the season plan's TSS for the week.")
      :read (tk "A bar close to full by Sunday means the week went as planned. Amber means you went past it, which is not always a good thing: more is not better if it leaves you too tired for the next week.")
      :see ["tss"]
      :more {:formula (tk "Time: minutes done ÷ minutes planned. Load: TSS done ÷ the TSS your season plan gives this week.")
             :limits (tk "The bars count minutes and load, not which session they came from. A full bar can hide a missed hard session, and it doesn't tell you whether your easy days were easy.")
             :used (tk "If you miss more than 30% of the week's planned minutes, the coach suggests an adjusted plan. It doesn't add the missed training on top of later days.")}}]}

   {:id "load" :title (tk "Training load (TSS)")
    :intro (tk "The Load section at the top of the Trends page. The app's own measure of how much you train, in the style of TrainingPeaks, from every activity including rides from Coros.")
    :items
    [{:id "tss" :name (tk "Training stress score (TSS)") :src :app
      :what (tk "A single number for how hard one activity was, taking its length and its intensity into account. 100 means one hour at your threshold, the hardest effort you could hold for an hour.")
      :how (tk "Length times intensity squared, so a hard hour counts for much more than an easy one. The method depends on the data: power and FTP on the bike (TSS), pace on runs (rTSS), otherwise heart rate, as for swims (hrTSS). \"hrTSS-scaled\" means heart rate was missing for part of the activity, \"hrTSS-est\" that only the average heart rate was there.")
      :read (tk "Power and pace scores are more precise than heart-rate scores. Compare TSS with TSS, not with Garmin's training load.")
      :levels [["< 150" (tk "Low: you will probably feel fine the next day.")]
               ["150–300" (tk "Medium: some tiredness the next day.")]
               ["300–450" (tk "High: tired for a day or two.")]
               ["450+" (tk "Very high: it can take several days to recover.")]]
      :example (tk "An easy hour is about 40–60 TSS, a hard hour 80–100, and a 4-hour steady ride about 200.")
      :see ["basics-zones"]
      :more {:formula (tk "With power or pace: hours × IF² × 100. By heart rate, every second counts by how far your heart rate lies between rest and maximum, and hard seconds count far more than easy ones. The scale is set so that 1 hour at your threshold heart rate gives 100. The curve differs between women and men.")
             :worked (tk "1 hour at an IF of 0.80: 1 × 0.80² × 100 = 64 TSS.")
             :moves (tk "Intensity counts squared. Going 10% longer adds 10%, but going 10% harder adds about 21%.")
             :limits (tk "Every score rests on your threshold. If it is set too low, all your scores come out too high. By heart rate, short hard repeats count too little, because the heart follows late, and heat counts too much. Long descents and strength training load your muscles more than TSS shows. On an e-bike, power isn't used.")
             :used (tk "Fitness, fatigue and form are made from it. Your season plan gives each week a target in TSS, and the coach plans the week towards it. The training rules and your recovery come first.")}}
     {:id "ctl" :name (tk "Fitness (CTL)") :src :app
      :what (tk "How much training your body has got used to: your average daily TSS over about the last 6 weeks (CTL stands for chronic training load).")
      :how (tk "A weighted average where recent days count more than old ones (time constant of 42 days), calculated from your first activity on.")
      :read (tk "Higher means more training absorbed. It rises slowly with steady training, and falls slowly in a break. It is yours alone: compare it with your own past, not with other people.")
      :example (tk "A CTL of 50 means you have been training about as much as 50 TSS every day, which is roughly an easy hour a day on average.")
      :see ["basics-load" "year-fitness"]
      :more {:formula (tk "Fitness today = fitness yesterday + (today's TSS − fitness yesterday) ÷ 42. The 42 is a number of days: it sets how slowly old training fades from the average.")
             :worked (tk "At a fitness of 50, a day with 100 TSS lifts it to 51.2, and a rest day lowers it to 48.8. So a week changes it a little, and a season changes it a lot.")
             :moves (tk "Only TSS moves it. Longer, harder or more frequent training raises it, rest lets it fall. It follows with a delay: after 42 days of 100 TSS a day, starting from 0, it stands at about 64, not at 100.")
             :limits (tk "It counts how much you trained, not how well your body took it: sleep, illness and stress don't show in it. It starts at 0 with your first recorded activity, so it reads too low for the first months. And if your threshold is wrong, every TSS is wrong with it, and so is this number.")
             :used (tk "The coach sees it, with fatigue and form, when it plans a week or a season. The season plan starts from there, so the first weeks fit what you have really done. If it rises by more than 8 in a week, the app calls your state \"Overloaded\".")}}
     {:id "atl" :name (tk "Fatigue (ATL)") :src :app
      :what (tk "How tired recent training has made you: your average daily TSS over about the last week (ATL stands for acute training load).")
      :how (tk "The same calculation as fitness, but with a 7-day time constant, so it reacts fast.")
      :read (tk "It jumps after hard days and drops after rest days. A high value only means you trained a lot lately.")
      :see ["basics-load"]
      :more {:formula (tk "Fatigue today = fatigue yesterday + (today's TSS − fatigue yesterday) ÷ 7.")
             :worked (tk "At a fatigue of 50, a day with 100 TSS lifts it to 57.1, and a rest day lowers it to 42.9.")
             :moves (tk "Only TSS moves it, and it reacts to each day about six times as strongly as fitness does.")
             :limits (tk "It is calculated from your training alone. A bad night, an illness or a stressful week make you tired without raising it, and sore legs after a long descent don't show in it either.")
             :used (tk "The coach sees it together with fitness and form when it plans a week or a season and when it writes about an activity.")}}
     {:id "tsb" :name (tk "Form (TSB)") :src :app
      :what (tk "The balance of fitness and fatigue: how fresh or tired you are going into the day (TSB stands for training stress balance).")
      :how (tk "Yesterday's fitness (CTL) minus yesterday's fatigue (ATL).")
      :read (tk "Below zero you are carrying tiredness, which is the normal price of building fitness. Above zero you are rested. For a race you want to be slightly above zero.")
      :levels [["> 0" (tk "Fresh: rested. Good for a race or a test.")]
               ["−10 – 0" (tk "Balanced: normal training.")]
               ["−30 – −10" (tk "Building: fitness is growing and so is tiredness. Keep recovery days easy.")]
               ["< −30" (tk "High strain: ease off before you get ill or injured.")]]
      :see ["ctl" "atl"]
      :more {:formula (tk "Form today = yesterday's fitness (CTL) − yesterday's fatigue (ATL). Today's session therefore shows only tomorrow.")
             :worked (tk "With a fitness of 50 and a fatigue of 65, form is 50 − 65 = −15. That is the state \"Building\".")
             :moves (tk "A hard day lowers it the next day. Rest raises it, because fatigue falls faster than fitness.")
             :limits (tk "The 42 and 7 days behind it are the same for everyone, though people recover at different speeds. A high value can also simply mean that you have trained too little.")
             :used (tk "Below −30, the app points out that your load is high. That alone doesn't change your plan. In the taper, less training lets form rise towards race day.")}}
     {:id "ramp" :name (tk "Ramp rate") :src :app
      :what (tk "How quickly your fitness is growing: the change of CTL over the last 7 days.")
      :how (tk "Today's CTL minus the CTL 7 days ago.")
      :read (tk "Fast progress feels good, but the body needs time to adapt. Rising too fast is when injuries and illness happen.")
      :levels [["< 0" (tk "Falling: you are training less than you are used to.")]
               ["0–5" (tk "A sustainable build.")]
               ["5–8" (tk "Fast: fine for a short time, not for weeks.")]
               ["> 8" (tk "Too fast: the app calls it overloaded.")]]
      :see ["ctl"]
      :more {:formula (tk "Ramp rate = today's fitness (CTL) − fitness 7 days ago.")
             :worked (tk "If your fitness goes from 50 to 56 within 7 days, your ramp rate is 56 − 50 = 6.")
             :limits (tk "In the first months after you start recording, fitness begins at 0 and climbs quickly even if you have trained for years, so the rate reads too high. It also looks at load alone: the same rise can be easy for one person and too much for another.")
             :used (tk "Above 8, your training state becomes \"Overloaded\", even when your form still looks good.")}}
     {:id "form-state" :name (tk "Training state") :src :app
      :what (tk "Your form in one word, plus a fitness and form forecast until race day or the end of your 12-week block.")
      :how (tk "From today's form (TSB) and ramp rate. The forecast spreads each season-plan week's TSS over its remaining days. In race week, half of it counts as the race itself.")
      :read (tk "Building is normal in a training block, and Fresh is what you want on race day. The dashed lines show where the plan takes you.")
      :levels [[(tk "Overloaded") (tk "Form below −30 or fitness rising by more than 8 a week. Ease off.")]
               [(tk "Building") (tk "Form between −30 and −10. Fitness is growing; fatigue is the price.")]
               [(tk "Maintaining") (tk "Form between −10 and 0. Load and recovery are balanced.")]
               [(tk "Recovering") (tk "Rested, but fitness is slipping. Fine for a short break.")]
               [(tk "Fresh") (tk "Rested and ready for a race or a hard session.")]]
      :see ["tsb" "ramp"]
      :more {:formula (tk "The app goes through the states in this order and takes the first one that fits. \"Overloaded\": form below −30 or a ramp rate above 8. \"Building\": form from −30 to −10. \"Maintaining\": form between −10 and 0. From 0 up it is \"Recovering\" while fitness is falling, otherwise \"Fresh\".")
             :limits (tk "It is one word for two numbers. Just on either side of a limit you will feel the same. The forecast assumes that you train every week exactly as planned.")
             :used (tk "The word is for you. The coach gets fitness, fatigue and form as numbers.")}}
     {:id "volume" :name (tk "Weekly volume") :src :app
      :what (tk "How much you trained each week, as hours, distance or TSS, with the sports stacked on each other.")
      :how (tk "Added up from your activities, Monday to Sunday.")
      :read (tk "It shows how steady your training is and how it builds towards a race. Steady weeks beat a few huge ones.")
      :more {:formula (tk "For each week and each sport: the sum of moving time, distance, climbing and TSS. If an activity has no moving time, its whole recorded time counts.")
             :limits (tk "Hours don't say how hard they were, and kilometres can't be compared between sports: 10 km of running is a different day from 10 km of cycling.")
             :used (tk "The coach sees your last 6 weeks when it plans a week and your last 12 when it plans a season. As a rule, a planned week grows by at most 10% over your last normal week.")}}]}

   {:id "race" :title (tk "Goal race")
    :intro (tk "The Goal race section on the Trends page: your race, your goal time and what Garmin predicts.")
    :items
    [{:id "race-predictions" :name (tk "Race predictions") :src :garmin
      :what (tk "The finishing times Garmin predicts for a 5 km, 10 km, half marathon and marathon run, if you ran them today.")
      :how (tk "Mostly from your VO₂ max and your recent training. The goal comparison uses the race and goal time from your athlete profile.")
      :read (tk "A prediction is a fitness score in the shape of a time, not a promise. It tends to be optimistic for long races unless you have trained for the distance.")
      :see ["vo2max"]
      :more {:known (tk "Garmin starts with your VO₂ max and data on how long people can sustain different efforts. It refines the prediction using your training load and kilometres over recent weeks. It takes a few runs to settle. Garmin doesn't publish the formula.")
             :limits (tk "Garmin doesn't know the course, what the weather will be like or how well you'll eat along the way.")
             :used (tk "The coach doesn't receive the prediction when it plans. It plans around your thresholds and the training you've actually done. Only the review of your year, if you ask for one, includes it.")
             :links [[(tk "Garmin: race time prediction")
                      "https://www.garmin.com/en-US/garmin-technology/running-science/physiological-measurements/race-time-prediction/"]]}}]}

   {:id "recovery" :title (tk "Recovery")
    :intro (tk "The Recovery section on the Trends page: the last 30 days of sleep, HRV, Body Battery, resting heart rate and stress. The first four are explained under Today.")
    :items
    [{:id "sleep-need" :name (tk "Sleep need") :src :garmin
      :what (tk "How much sleep Garmin thinks you needed last night, shown as the dark tick on the sleep chart.")
      :how (tk "Your baseline need, raised after hard training, poor sleep or high stress.")
      :read (tk "Sleeping well below your need several nights in a row builds up as fatigue, even if you feel fine.")
      :see ["sleep"]
      :more {:known (tk "Garmin uses 6 things: your age, your body's rhythm, your activity, your recent sleep, naps and HRV. The result always falls between 6.5 and 9.5 hours. A hard session and too little sleep raise your need, while a nap lowers it.")
             :limits (tk "Garmin estimates your sleep need rather than measuring it. Whether you wake up rested tells you more.")
             :used (tk "The coach doesn't receive your estimated sleep need. It sees how long you slept and your sleep score.")
             :links [[(tk "Garmin: sleep coach")
                      "https://www.garmin.com/en-US/garmin-technology/health-science/sleep-coach/"]]}}
     {:id "stress" :name (tk "Stress") :src :garmin
      :what (tk "How strained your body is, from 0 to 100, averaged over the day. It is not a feeling: your watch infers it from your heart rate and HRV while you are not moving.")
      :how (tk "Low HRV and a high heart rate at rest mean high stress.")
      :read (tk "It counts every kind of stress, not only mental: illness, heat, alcohol and hard training raise it too. Days with low stress are good recovery days.")
      :levels [["0–25" (tk "Rest")]
               ["26–50" (tk "Low")]
               ["51–75" (tk "Medium")]
               ["76–100" (tk "High")]]
      :see ["hrv"]
      :more {:known (tk "Garmin mainly uses heart rate and HRV. On its 0–100 scale, 0–25 means \"Rest\", 26–50 \"Low\", 51–75 \"Medium\" and 76–100 \"High\". Your watch adapts to you and gets more accurate the more you wear it, especially while you sleep.")
             :limits (tk "Your watch gives no stress reading during activities. Excitement and joy can raise the reading just as worry does.")
             :used (tk "Stress during your waking hours over the 48 hours before you got up is 1 of 6 factors in the app's estimate of your training readiness. The coach doesn't receive the stress value itself.")
             :links [[(tk "Garmin: stress tracking")
                      "https://www.garmin.com/en-US/garmin-technology/health-science/stress-tracking/"]]}}]}])
