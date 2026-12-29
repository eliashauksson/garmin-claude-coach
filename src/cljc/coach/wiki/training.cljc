(ns coach.wiki.training
  "The wiki's page \"How a training is built\" and the made-up runner it follows: a half marathon in 16 weeks, tested
  aerobic threshold, easy up to 150 bpm, threshold 166 bpm. Texts and data only. `coach.wiki-test` holds the example
  to the app's own rules; a section's :figure names what `coach.views.wiki` draws in it."
  (:require [coach.i18n :refer [tk]]
            [coach.wiki.findings :as findings]))

(def season
  "TSS per week. The app labels whole weeks; the taper itself is the last 7 to 10 days. Race week includes the race."
  [{:phase "Base" :tss 200} {:phase "Base" :tss 220} {:phase "Base" :tss 240} {:phase "Base" :tss 150 :recovery? true}
   {:phase "Base" :tss 240} {:phase "Base" :tss 264} {:phase "Base" :tss 290} {:phase "Base" :tss 180 :recovery? true}
   {:phase "Specific" :tss 290} {:phase "Specific" :tss 310} {:phase "Specific" :tss 330}
   {:phase "Specific" :tss 210 :recovery? true} {:phase "Specific" :tss 330} {:phase "Specific" :tss 340}
   {:phase "Taper" :tss 300} {:phase "Race week" :tss 270}])

(def week
  "Week 10, Monday (:day 0) to Sunday. The week before had 275 min of running, the longest run was 85 min."
  [{:day 0 :session_id "REST"
    :why (tk "The body adapts after Sunday's long run.")}
   {:day 1 :session_id "THR" :duration_min 60
    :why (tk "The first hard session, fresh after the rest day.")}
   {:day 2 :session_id "EASY" :duration_min 45
    :why (tk "Easy between the two hard sessions.")}
   {:day 3 :session_id "VO2" :duration_min 55
    :why (tk "The second and last hard session of the week.")}
   {:day 4 :session_id "GYM_LOWER" :duration_min 45
    :why (tk "Strength on a day without a run.")}
   {:day 5 :session_id "EASY" :duration_min 50
    :why (tk "Keeps the legs fresh for Sunday.")}
   {:day 6 :session_id "LONG" :duration_min 90
    :why (tk "The longest run of the week, 30% of its running time.")}])

(def session
  "Tuesday's threshold session, as blocks of `coach.workout`. The labels are translated before they are drawn."
  [{:label (tk "Warm-up") :repeat 1
    :steps [{:kind "warmup" :duration_s 900 :target "hr" :from "125" :to "145"}]}
   {:label (tk "Threshold") :repeat 5
    :steps [{:kind "work" :duration_s 360 :target "pace" :from "4:40" :to "4:50"}
            {:kind "recovery" :duration_s 90 :target "hr" :from "120" :to "145"}]}
   {:label (tk "Cool-down") :repeat 1
    :steps [{:kind "cooldown" :duration_s 450 :target "hr" :from "120" :to "140"}]}])

(def limits "The runner's own limits, from which the morning counts as bad." {:hrv_low 45 :rhr_high 56})

(def mornings
  "Four mornings before Tuesday's session, and what `coach.readiness` suggests (:change, nil: nothing)."
  [{:hrv_avg 58 :rhr 48 :sleep_s 27000 :change nil}
   {:hrv_avg 41 :rhr 48 :sleep_s 27000 :change {:to "EASY"}}
   {:hrv_avg 41 :rhr 58 :sleep_s 27000 :change {:to "REST"}}
   {:hrv_avg 58 :rhr 48 :sleep_s 19020 :change {:slot "PM"}}])

(def page
  {:id "training" :title (tk "How a training is built")
   :intro (tk "A single session makes sense only inside a week, and a week only inside a season. This page follows one made-up runner from the goal to one Tuesday morning. The runner trains for a half marathon in 16 weeks and has tested both thresholds: easy running goes up to 150 bpm, the threshold is at 166 bpm.")
   :sections
   [{:id "goal" :title (tk "From goal to session")
     :intro (tk "Everything starts with your athlete file: your goal, your time, your history, your thresholds. From it Claude drafts the season plan, then one week at a time, and each session with its blocks. The app checks every week against the training rules and warns you, but it never rejects a plan. You accept, change or decline each session. Nothing reaches your watch until you send it there.")}
    {:id "season" :title (tk "The season")
     :intro (tk "The plan is made backwards from the race. The base phase builds easy volume and strength. In the specific phase training starts to resemble the race. The taper lets the tiredness go while the legs stay awake, and race week holds the race itself. Each week gets a phase and a target in TSS, the app's measure of training load.")
     :figure :season
     :items
     [{:text (tk "Load rises for 3 weeks and then falls for one: these recovery weeks have 50–70% of the usual volume, because the body gets stronger while it rests. From one normal week to the next the load grows by at most 10%.")}
      {:text (tk "Without a race the coach plans blocks of 12 weeks. They have no taper, and the next block starts from where you stand.")}]}
    {:id "week" :title (tk "The week")
     :intro (tk "This is week 10, in the specific phase, with 300 minutes of running. Two sessions are hard, Tuesday and Thursday, and no hard or long run follows directly on another. Strength for the legs is on Friday, 2 days before the long run, so that the legs are fresh again. Most of the time is easy running.")
     :figure :week
     :items
     [{:text (tk "Before you see a week, the app checks it. It looks at how much your running time grows, how long the longest run is, how many sessions are hard and whether two of them touch, and it looks for a rest day and a strength session.")}
      {:text (tk "From 3 runs a week on, the long run may take up to 50% of the week's running time, but at most 180 minutes, or 35% once that is more. The app warns above these shares of your endurance time, rides and hikes included.")}
      {:text (tk "If the coach moved Thursday's session to Wednesday, you would read: hard sessions on consecutive days.")}]}
    {:id "session" :title (tk "The session")
     :intro (tk "Tuesday's session is built around 30 minutes at the threshold. In one piece they would be too hard to repeat every week, so they are cut into 5 parts with short easy breaks.")
     :figure :session
     :items
     [{:text (tk "Warm-up: heart, muscles and joints get ready, so the first hard part doesn't come as a shock.")}
      {:text (tk "Work: this is what the session is for. Its length and pace decide what the body learns.")}
      {:text (tk "Recovery: just long enough that the next part succeeds at the same pace, and no longer.")}
      {:text (tk "Cool-down: easy running that brings the body back to rest.")}
      {:text (tk "Each step has the target that matters in it. Heart rate, where you should stay in a zone, as in warm-ups and easy runs. Pace, where a certain speed counts, as in the hard parts here. Power, for the hard parts on the bike. No target, where feel is better, as in strides and in the gym.")}]}
    {:id "morning" :title (tk "The morning")
     :intro (tk "On the day itself the app looks at your night before you train. It compares your HRV and your resting heart rate with the limits in your athlete file, here 45 ms and 56 bpm, and it looks at your sleep. It only suggests: you decide.")
     :figure :mornings}
    {:id "afterwards" :title (tk "Afterwards")
     :intro (tk "After the sync the app lays your recording over the plan and shows, block by block, whether you hit the target. How it felt counts just as much: your effort rating, pain and notes go to the coach.")
     :items
     [{:text (tk "Some signs make the coach propose a change, for example pain, a missed key session, an easy or long run that felt very hard, HRV or resting heart rate off for 2 days, many missed minutes, or key sessions that felt too easy. There is at most one such proposal a day.")}
      {:text (tk "The next 2 weeks are always kept planned, so each week builds on what you really did.")}]}
    {:id "other-sports" :title (tk "Other sports")
     :intro (tk "The path is the same in every sport; the building blocks differ. Cyclists steer hard parts by power, swimmers train in sets of metres with rests at the wall, mountain athletes count climbing metres and the weight of the pack, and triathletes share two hard sessions a week between all their sports.")
     :links [[(tk "Cycling") "#/wiki?p=cycling"]
             [(tk "Mountain sports") "#/wiki?p=mountain"]
             [(tk "Swimming") "#/wiki?p=swimming"]
             [(tk "Triathlon and duathlon") "#/wiki?p=triathlon"]]}
    {:id "studies" :title (tk "Research findings")
     :intro (tk "These studies deal with the rules used in the example. You'll find more on your sport's page.")
     :items
     [findings/easy-share
      findings/ten-percent
      findings/single-run
      findings/intervals
      findings/taper]
     :links [findings/document]}]})
