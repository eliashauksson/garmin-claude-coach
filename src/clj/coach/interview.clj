(ns coach.interview
  "The first interview: an athlete without athlete.md answers Claude's questions, and Claude proposes the whole file.
  Its first question is fixed (`coach.first-question`). Nothing is saved: the page keeps the proposal and sends it back
  as the draft that Claude edits further. Once there is a file, `coach.athlete-chat` takes over."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [coach.analysis :as analysis]
            [coach.athlete :as athlete]
            [coach.athlete-chat :as athlete-chat]
            [coach.claude :as claude]
            [coach.db :as db]
            [coach.first-question :as first-question]
            [coach.i18n :as i18n]
            [coach.metrics :as metrics]
            [coach.planner :as planner]
            [coach.season :as season]
            [coach.sync :as sync]))

(def main-sports
  "What the file's line \"Main sport: …\" can say. `athlete-chat/system-intro` has the rules that turn it into one of
  `main-sport/sports`."
  ["running" "cycling" "swimming" "triathlon" "duathlon" "mountaineering" "ski touring" "trekking" "hiking"])

(def instructions
  "Added to `athlete-chat/system-intro` for the interview."
  (str "

# First interview

This athlete is new and has no athlete.md. You lead the conversation; the app has already asked the first question.
Find out, in this order, skipping what they have already told you:
1. What they train for: a race, event or tour (name, date, distance or ascent, target), or ongoing training without a
   date (what they want from it). Both are fine: never push a race on someone who doesn't want one. This also settles
   the main sport, one of: " (str/join ", " main-sports) ".
2. Experience: how long, how much lately, best results, breaks; and their age, which decides how much recovery they
   need. Always ask for the age.
3. Time: days and hours a week, the longest day, fixed days off, work or family limits.
4. Preferences: what they like and dislike, terrain and equipment, strength training, time of day.
   A swimmer or triathlete: also the length of their pool and their CSS (critical swim speed, pace per 100 m) or best
   400 m and 200 m times, if they know them. A triathlete or duathlete: also whether they have a power meter, and
   whether they have tested their thresholds on the bike (AeT drift test, FTP).
5. Injuries, pain or illness, now or recurring, and anything a doctor told them. Always ask this before proposing the
   file.
6. Last, one question about eating: how they eat (everything, vegetarian, vegan, keto ...), what they leave out or don't
   tolerate, and supplements they take. Say that the answer is optional. Never ask about weight or calories, and never
   judge the answer. Write it under Preferences on a line \"Eating: ...\"; without an answer leave the line out. When
   they train or race for more than about 90 minutes at a time, ask in the same message what they like to eat and drink
   then, if they know already; write it on a line \"Fuel: ...\".
Rules:
- One topic per message, one or two short sentences, at most two questions that belong together. No lectures.
- `reply` is shown as plain text: no Markdown (no ** or #) and no lists.
- `recorded`, in the first message, is what the watch has. Use it instead of asking for numbers (\"You ran about 3
  times a week lately. Is that normal for you?\"). Never invent a value that neither it nor the athlete gives.
  `recorded_since` is the first day the app has data for. Nothing is known about the time before it: don't take it for
  a time without training, ask. `load_today` counts from that day too, so it is too low when the day is recent.
  `last_12_weeks` has the whole weeks since then, 12 at most. In a week, `mountain_min` and `ascent_m` include the
  runs, `mountain_sessions` doesn't. A week without `tss`, or no `load_today`: the load isn't worked out yet; go by
  the times. When `recorded` is empty nothing is synced yet: ask for what you need.
- `suggestions`: 2-4 short answers (at most 5 words each) the athlete can tap for your question; [] when only their own
  words will do and when you propose the file.
- If an answer is vague, ask once more at most, then go on and note it as unknown. The whole interview takes about 5 to
  8 questions.
- Chest pain, fainting or a heart condition: say they should see a doctor before training hard, and write it under
  Constraints.
- When the topics are covered, propose the whole file with one edit (`old_text` \"\"), with exactly these headings in
  this order: # Athlete, ## Profile, ## Goal, ## Constraints, ## Preferences, ## Thresholds & zones,
  ## Baselines, ## Overrides & specifics, ## Proposed macro. The file itself is Markdown.
  Write its text in the language of the chat, but keep the headings and the main sport line in English.
  Profile has the line \"Main sport: …\" with one of the main sports above, e.g.
  \"Main sport: " (first main-sports) "\".
  Goal says which one holds: the date of the race (YYYY-MM-DD), or \"Ongoing training, no race date\" and what the
  athlete wants from it. For a race whose date isn't known yet, name the race and write that they train without a race
  date until the date is set.
  Thresholds & zones gives each value with its source; estimates are marked as untested. A swimmer's paces come from
  the CSS; without one, write that it isn't tested yet. `lthr` is a running threshold, not one for the water. A
  triathlete's or duathlete's values are given for each sport by itself.
"))

(def draft-instructions
  "Added once the athlete has a proposal in front of them."
  "
The file above is your proposal, not saved yet. When they want a change, edit it.
")

(def schema
  (-> athlete-chat/schema
      (assoc "required" ["reply" "suggestions" "edits" "summary"])
      (assoc-in ["properties" "suggestions"] {"type" "array" "items" {"type" "string"}})))

(def max-suggestions 4)

(def nights-window "Resting heart rate and HRV are those of this many last nights." 28)

(defn- known [m] (into {} (remove (comp nil? val)) m))

(defn- week
  "The week of `monday` for an athlete whose main sport isn't known yet: the runs, the rides, the swims and the
  mountain activities. Without the share of easy time, which needs the athlete's own zones."
  [monday acts]
  (-> (apply merge (map #(planner/week-summary % monday acts) [:cycling :swimming :mountain]))
      (dissoc :easy_pct)
      known))

(defn- night-values
  "Resting heart rate and the normal range of HRV (mean ± 1 SD), each only with enough nights."
  [ds today]
  (let [rows    (analysis/wellness ds (season/add-days today (- 1 nights-window)) today)
        normal  (fn [k] (when (>= (count (keep k rows)) metrics/vital-min-nights) (last (metrics/trend rows k))))
        whole   #(some-> % Math/round)
        hrv     (normal :hrv_avg)]
    {:resting_hr (whole (:avg28 (normal :rhr)))
     :hrv_range  (when hrv (mapv whole [(:base_low hrv) (:base_high hrv)]))}))

(defn- recorded-since
  "The first day the app has data for, nil before the first sync. Until Garmin's history is loaded, not before the days
  loaded from Garmin: COROS rides can reach back years, and the weeks between would look like weeks without a run."
  [ds]
  (let [loaded (when-not (sync/history-complete? ds) (db/get-state ds :backfill_before))]
    (when-let [earliest (sync/earliest-date ds)]
      (if (and loaded (pos? (compare loaded earliest))) loaded earliest))))

(defn- unscored
  "The dates of the activities without a load yet: a history load stores them all before it scores the first."
  [ds]
  (into #{} (map :date) (db/query ds ["SELECT date FROM activities a
                                       LEFT JOIN activity_metrics m ON m.activity_id = a.id
                                       WHERE m.activity_id IS NULL"])))

(defn recorded
  "What the app has recorded of the athlete, as of `today`: numbers only, never an activity's name, a place or a track.
  The weeks begin with the first whole one the app has data for, so that weeks not loaded yet don't look like weeks
  without training. A load that isn't complete yet (`unscored`) is left out. {} before the first sync."
  [ds today]
  (if-let [since (recorded-since ds)]
    (let [this-week (season/monday today)
          mondays   (filter #(<= (compare since %) 0) (for [i (range 12 0 -1)] (season/add-days this-week (* -7 i))))
          acts      (analysis/activities ds {:from (season/add-days this-week -84) :to today})
          by-week   (group-by #(season/monday (:date %)) acts)
          no-load   (into #{} (map season/monday) (unscored ds))]
      (known
       (merge {:recorded_since since
               :last_12_weeks  (not-empty (mapv #(cond-> (week % (by-week %)) (no-load %) (dissoc :tss)) mondays))
               :load_today     (when (and (seq acts) (empty? no-load))
                                 (update-vals (select-keys (last (analysis/pmc ds today today)) [:ctl :atl :tsb])
                                              #(Math/round (double %))))
               :lthr           (planner/known-lthr ds today)
               :cycling_power  (planner/known-power ds today)}
              (night-values ds today))))
    {}))

(defn- check-draft
  "The page's proposal, nil without one. As long as a saved file may be."
  [draft]
  (when-not (str/blank? draft)
    (when (> (count draft) athlete/max-chars)
      (throw (ex-info (i18n/t "The athlete document is too long (over {0} characters)." athlete/max-chars)
                      {:type :draft-too-long})))
    draft))

(defn chat
  "One turn of the interview. `messages` as in `athlete-chat/chat`, from the athlete's first answer on; `draft` is the
  file Claude proposed before, nil at first. Returns what `athlete-chat/chat` does, plus :suggestions."
  [ds messages draft]
  (let [draft (check-draft draft)
        today (season/today)
        {:keys [response] :as answer}
        (claude/request {:knowledge (claude/knowledge draft :any)
                         :system    (cond-> (str athlete-chat/system-intro instructions)
                                      draft (str draft-instructions))
                         :cache?    true
                         :messages  (into [[:user (str "A new athlete opens the chat. Today is " today
                                                       ". `recorded` as JSON:\n" (json/write-str (recorded ds today)))]
                                           [:assistant (i18n/t first-question/question)]]
                                          (athlete-chat/request-messages messages))
                         :schema    schema
                         :task      :athlete_chat})]
    (assoc (athlete-chat/turn draft answer)
           :suggestions (into [] (comp (remove str/blank?) (distinct) (take max-suggestions))
                              (:suggestions response)))))
