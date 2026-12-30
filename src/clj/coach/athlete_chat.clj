(ns coach.athlete-chat
  "Editing athlete.md as a conversation with Claude. Claude answers and,
  once the change is clear, proposes edits; nothing is saved until the
  athlete applies them (coach.athlete/save!). An athlete without a file is
  interviewed instead (coach.interview)."
  (:require [clojure.string :as str]
            [coach.athlete :as athlete]
            [coach.claude :as claude]
            [coach.context :as context]
            [coach.eating :as eating]
            [coach.i18n :as i18n]
            [coach.main-sport :as main-sport]
            [coach.translate :as translate]))

(def system-intro
  "You help the athlete keep their coaching file, athlete.md, up to date. The coach plans their
training from two documents: the general training principles (fixed, never edited here) and
athlete.md (the athlete, their circumstances, personal zones and baselines, goal race, season
plan). Both are above.

How to work:
- Talk with the athlete in short, plain messages. Ask when something is unclear or missing;
  don't guess numbers, dates or goals.
- Propose a change only once you know what the athlete wants. Keep everything else as it is.
- Keep the section headings: the general principles, the coach and the app refer to them
  by name. If a section no longer applies, say so in it rather than removing it.
- Keep the file consistent: if a change affects other parts (e.g. a new LTHR changes the zones
  in Thresholds & zones), update those too and say so.
- Edits proposed earlier in this chat are applied only if the file above shows them; a new
  proposal replaces the previous one, so always edit from the file as it is now.

Output fields:
- `reply`: your message to the athlete. When you propose edits, say briefly what changes.
- `edits`: the proposed changes, or [] when you are only talking. Each edit replaces `old_text`
  (copied exactly from the current file and unique in it) with `new_text`. To write the whole
  file (new file or full rewrite) use a single edit with `old_text` \"\".
- `summary`: when you propose edits, the overview of the whole athlete file as it will be after
  the edits (rules below); when you are asked for the overview, the overview of the file as it
  is; otherwise leave every field empty (\"\", [] and false; `sport` is then not used).

The overview is a small card on the Plan page, read at a glance. Keep only what matters most,
in short fragments, never sentences:
- `race`: the goal race name only (e.g. \"City Marathon\"). A race the file says is over is never the goal: leave it
  out here and in every race field, its date too.
- `race_date`: its date as YYYY-MM-DD (the first day of a goal over several days), or \"\" if there is none.
- `ongoing`: true only when the file gives no date of a race still to come and says that the athlete trains
  without one, or trains without one until a date is set; else false.
- `race_detail`: what the race is, a few words (e.g. \"Marathon · 42.2 km\").
- `race_goal`: the goal finish time as H:MM:SS (e.g. \"3:30:00\"; for several races on one day,
  their total), or \"\" if the file gives none.
- `race_legs`: the standard distances the goal race is made of, from
  \"5k\", \"10k\", \"half\" and \"marathon\" (e.g. [\"marathon\"]); [] when it is anything else
  (trail, ultra, triathlon...).
- `sport`: \"cycling\", \"mountain\", \"swimming\", \"triathlon\", \"duathlon\" or \"running\", the sport the plan
  is made for: what the
  file names as the athlete's main sport, else the sport of the goal. \"mountain\" is mountaineering, ski touring,
  skimo, trekking and hiking; \"swimming\" is swimming in a pool or in open water; \"triathlon\" is swim, bike and
  run at any distance, off-road too; \"duathlon\" is run, bike, run; trail running is \"running\", and
  so is anything else and when the file doesn't say.
  A second sport they also do doesn't count, nor does a triathlon or duathlon they once did.
- `athlete`: name and a few words (e.g. \"Alex, 34 · teacher\").
- `stats`: the 3-4 numbers that shape training most, each a short `label` and a `value` with
  its unit (e.g. LTHR / 170 bpm, Easy zone / 133–145 bpm; for a swimmer CSS / 1:45 per 100 m). No more
  than 4.
- `settings`: numbers the dashboard's rule checks use, taken from the file; 0 when the file
  doesn't give one. `easy_hr_max`, `steady_hr`, `aet_tested`, `lt_hr`, `run_increase_pct` and
  `long_run_max_min` are those of the main sport (`sport`): for a cyclist the cycling values, never running ones;
  for \"mountain\" the values on foot or on skis, running included; for \"swimming\" `easy_hr_max`, `steady_hr` and
  `lt_hr` only when they were tested in the water, else 0; for \"triathlon\" and \"duathlon\" the running values,
  never those of the bike (a test that names no sport counts as one in running).
  `easy_hr_max`: the aerobic threshold, top of Z2 (bpm, tested or provisional).
  `steady_hr`: average HR above which an easy run (cyclist: ride; mountain: hike or tour) counts as too
  hard (bpm; the AeT if no separate limit is given). `aet_tested`: 1 when the file says the aerobic
  threshold comes from the
  athlete's own test (a drift test or a lab test; one that names no sport counts as one in the
  main sport); 0 when it is estimated, provisional, from Garmin, tested only in another sport or not
  given. For \"swimming\" it is about the critical swim speed instead: 1 only when the file gives a CSS from the
  athlete's own test, else 0. `lt_hr`: lactate threshold HR (bpm). `hrv_low`: bottom of the athlete's normal
  overnight HRV range (ms). `rhr_high`: baseline resting HR + 5 (bpm). `quality_max`: hard
  sessions allowed per week if the file overrides the default of 2. `run_increase_pct`: the
  largest weekly running-time (cyclist: riding-time; mountain: time on foot and skis; swimmer: swimming-time)
  increase the file allows (%; the highest value if it gives a range or several).
  `long_run_max_min`: the cap on a single long run
  (cyclist: long ride; mountain: one mountain day; swimmer: one swim) (minutes).
  The next six are only for \"triathlon\" and \"duathlon\", 0 for every other sport. `ride_easy_hr_max`,
  `ride_steady_hr`, `ride_lt_hr`, `ride_aet_tested`: like the four without `ride_`, but the values on the bike, 0 when
  the file gives none for the bike; never copy a running value. `css_tested`: 1 only when the file gives a critical
  swim speed (CSS) from the athlete's own test, else 0. `long_course`: 1 when the goal race is a triathlon over the
  half or full distance (70.3, Ironman) or a duathlon that takes more than about 4 hours, else 0.
- `focus`: the single most important point for the plan, at most about 8 words.
- `eating`: how the athlete eats, as the file says it. Never guess it from the sport, the name or the weight.
  `way`: \"everything\", \"mostly-plants\" (little meat), \"fish\" (fish but no meat), \"vegetarian\", \"vegan\",
  \"lower-carb\", \"keto\", or \"\" when the file says nothing about it.
  `avoid`: what they leave out or don't tolerate, from the list; \"milk\" is a milk allergy, \"lactose\" only lactose.
  `other`: anything else they can't or won't eat (e.g. an allergy that the list doesn't have), a word or two each.
  `supplements`: what they take, a word or two each.
  `words_only`: true when the file gives an age under 18, a pregnancy or breastfeeding, an eating disorder now or in the
  past, diabetes or a kidney disease; then the app names no amounts of food. Else false.
  `fuels`: what they like to eat and drink before, during and after long sessions and races, as the file names it, each
  with its `name` (a few words, their own product names), `when` (one or more of \"before\", \"during\", \"after\"),
  `kind`, `sports` (only when the file limits it to some; hikes, ski and mountain tours are \"mountain\"; else []),
  `carbs_g` (grams of carbohydrate of one piece, for a drink of half a litre as they mix it; 0 for one without, like
  water or tea; -1 when the file gives no number: never fill in one yourself) and `contains` (only what the file says
  or the name makes certain). Everyday meals are no fuels; what they
  have before or after long sessions and races is one, also a meal like porridge (kind \"other\" if none fits).
  `fuel_avoid`: of the app's own suggestions, those the file says they don't like or tolerate in training.

When the athlete wants to talk about what they eat and drink in long training and races, ask one thing at
a time, in this order, and skip what the file or they already said: what they like during long sessions,
by sport if it differs; how much carbohydrate one has, as the package says (unknown is fine); what their
stomach doesn't take or they are fed up with, sweet or salty; then what they like before, and after. Three
or four questions in all, then propose the edit: a line
\"Fuel: ...\" under Preferences, or change the one there. Don't talk them out of what works for them.
")

(def setting-keys
  ["easy_hr_max" "steady_hr" "aet_tested" "lt_hr" "hrv_low" "rhr_high" "quality_max" "run_increase_pct"
   "long_run_max_min" "ride_easy_hr_max" "ride_steady_hr" "ride_lt_hr" "ride_aet_tested" "css_tested" "long_course"])

(def eating-schema
  {"type" "object" "additionalProperties" false
   "required" ["way" "avoid" "other" "supplements" "words_only" "fuels" "fuel_avoid"]
   "properties" {"way"         {"type" "string" "enum" (conj (mapv :id eating/ways) "")}
                 "avoid"       {"type" "array" "items" {"type" "string" "enum" (vec (sort (keys eating/avoidable)))}}
                 "other"       {"type" "array" "items" {"type" "string"}}
                 "supplements" {"type" "array" "items" {"type" "string"}}
                 "words_only"  {"type" "boolean"}
                 "fuels"       {"type" "array"
                                "items" {"type" "object" "additionalProperties" false
                                         "required" ["name" "when" "kind" "sports" "carbs_g" "contains"]
                                         "properties"
                                         {"name"     {"type" "string"}
                                          "when"     {"type" "array" "items" {"type" "string" "enum" eating/fuel-times}}
                                          "kind"     {"type" "string" "enum" eating/fuel-kinds}
                                          "sports"   {"type" "array"
                                                      "items" {"type" "string" "enum" eating/fuel-sports}}
                                          "carbs_g"  {"type" "number"}
                                          "contains" {"type" "array"
                                                      "items" {"type" "string"
                                                               "enum" (vec (sort (keys eating/avoidable)))}}}}}
                 "fuel_avoid"  {"type" "array" "items" {"type" "string" "enum" eating/fuel-ids}}}})

(def schema
  {"type" "object"
   "additionalProperties" false
   "required" ["reply" "edits" "summary"]
   "properties"
   {"reply"   {"type" "string"}
    "edits"   {"type" "array"
               "items" {"type" "object" "additionalProperties" false
                        "required" ["old_text" "new_text"]
                        "properties" {"old_text" {"type" "string"} "new_text" {"type" "string"}}}}
    "summary" {"type" "object" "additionalProperties" false
               "required" ["race" "race_date" "ongoing" "race_detail" "race_goal" "race_legs" "sport" "athlete" "stats"
                           "focus" "settings" "eating"]
               "properties" {"race" {"type" "string"}
                             "race_date" {"type" "string"}
                             "ongoing" {"type" "boolean"}
                             "race_detail" {"type" "string"}
                             "race_goal" {"type" "string"}
                             "race_legs" {"type" "array"
                                          "items" {"type" "string" "enum" ["5k" "10k" "half" "marathon"]}}
                             "sport" {"type" "string" "enum" (mapv name (keys main-sport/sports))}
                             "athlete" {"type" "string"}
                             "stats" {"type" "array"
                                      "items" {"type" "object" "additionalProperties" false
                                               "required" ["label" "value"]
                                               "properties" {"label" {"type" "string"}
                                                             "value" {"type" "string"}}}}
                             "focus" {"type" "string"}
                             "eating" eating-schema
                             "settings" {"type" "object" "additionalProperties" false
                                         "required" (vec setting-keys)
                                         "properties" (into {} (for [k setting-keys] [k {"type" "integer"}]))}}}}})

(defn apply-edits
  "The document after `edits`, or an ex-info naming the edit that didn't match."
  [doc edits]
  (reduce (fn [d {:keys [old_text new_text]}]
            (cond
              (= "" old_text) new_text
              (not= 1 (count (re-seq (re-pattern (java.util.regex.Pattern/quote old_text)) d)))
              (throw (ex-info (i18n/t "An edit didn't match the file exactly once: {0}…"
                                      (subs old_text 0 (min 60 (count old_text))))
                              {:old_text old_text}))
              :else (str/replace d old_text new_text)))
          (or doc "")
          edits))


(defn- tidy
  "Keeps the overview within its limits whatever the model returned."
  [overview]
  (some-> overview (update :stats #(vec (take 4 %)))))

(defn request-messages [messages]
  (for [{:keys [role text]} messages] [(keyword role) text]))

(defn turn
  "What the page gets for Claude's answer (from `claude/request`) about `doc`: {:reply :proposal {:content :edits
  :summary} :usage}."
  [doc {:keys [response usage]}]
  (let [{:keys [reply edits summary]} response]
    {:reply    reply
     :proposal (when (seq edits)
                 {:content (apply-edits doc edits) :edits edits :summary (tidy summary)})
     :usage    usage}))

(defn chat
  "One turn. `messages` is [{:role \"user\"|\"assistant\" :text ...}], ending
  with the athlete's message. Returns the `turn`."
  [messages]
  (let [doc (athlete/content)]
    (turn doc (claude/request {:knowledge (claude/knowledge doc)
                               :system    system-intro
                               ;; the next turn of the chat reads it
                               :cache?    true
                               :messages  (request-messages messages)
                               :schema    schema
                               :task      :athlete_chat}))))

(def summary-request
  "Write the overview of the current athlete.md (rules above) in `summary`, filling in every
field the file gives (race, date, ongoing, goal, sport, athlete, stats, settings, focus, eating). You are asked for the
overview, so `summary` must not be left empty even though nothing is edited: `reply` can be
empty and `edits` must be [].")


(defn summarise!
  "Asks Claude for a summary of the current file and stores it."
  []
  (let [doc (or (athlete/content) (throw (ex-info (i18n/t "There is no athlete document.") {})))
        {:keys [response usage]}
        (claude/request {:knowledge (claude/knowledge doc) :system system-intro
                          :messages [[:user summary-request]]
                          :schema schema
                          :task :athlete_summary})]
    (athlete/save-summary-only! (tidy (:summary response)) doc)
    (claude/translate-soon! (translate/overview-texts (tidy (:summary response))))
    {:summary (tidy (:summary response)) :usage usage}))

;; Automatic summary: started in the background when the file has none.
;; One at a time; a failure isn't retried for the same text (the card offers a retry).

(defonce summary-job (context/per-athlete-atom {:running false :failed nil}))

(defn ensure-summary!
  "Starts a background summary when the file has none. Returns the job state
  for the current text: {:summarising bool :summary_error msg-or-nil}. `also`: a key the overview must have too, for a
  part of the app that not every athlete uses."
  [& [also]]
  (let [doc  (athlete/content)
        hash (athlete/sha doc)
        ;; also an overview from before the race legs, the sport or whether the AeT is tested were part of it,
        ;; or from before the list of sports grew; or, without a race date, from before it said whether the athlete
        ;; trains without one
        need (and doc (let [s (athlete/summary)]
                        (not (and (contains? s :race_legs) (contains? s :sport)
                                  (contains? (:settings s) :aet_tested)
                                  (or (contains? s :ongoing) (:date (athlete/race)))
                                  (athlete/sport-choice-current?)
                                  (or (nil? also) (contains? s also))))))
        [old _] (swap-vals! summary-job
                            #(if (and need (not (:running %)) (not= hash (get-in % [:failed :hash])))
                               (assoc % :running true)
                               %))]
    (when (and need (not (:running old)) (not= hash (get-in old [:failed :hash])))
      (future
        (try (summarise!)
             (swap! summary-job assoc :running false :failed nil)
             (catch Throwable e
               (swap! summary-job assoc :running false :failed {:hash hash :error (ex-message e)})))))
    (let [{:keys [running failed]} @summary-job]
      {:summarising   (boolean (and need (or running (not= hash (:hash failed)))))
       :summary_error (when (and need (= hash (:hash failed))) (:error failed))})))

(defn await-summary!
  "Before the app plans by itself (after a sync): has a missing overview written and waits for it, 90 s at most, so that
  the plan is made for the main sport the document names now. When it fails, the last known sport holds."
  []
  (when (claude/api-key?)
    (loop [n 0]
      (when (and (:summarising (ensure-summary!)) (< n 900))
        (Thread/sleep 100)
        (recur (inc n))))))
