(ns coach.wiki-test
  "The wiki's texts (coach.wiki.*) against the app's rules and training-principles.md."
  (:require [clojure.set :as set]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.i18n :as i18n]
            [coach.main-sport :as main-sport]
            [coach.metrics :as metrics]
            [coach.plan-rules :as rules]
            [coach.planner :as planner]
            [coach.readiness :as readiness]
            [coach.season :as season]
            [coach.season-plan :as season-plan]
            [coach.test-helpers :refer [sources]]
            [coach.translate :as translate]
            [coach.wiki.pages :as pages]
            [coach.wiki.training :as training]
            [coach.workout :as workout]))

(def ^:private wiki-pages (conj pages/principles training/page))

;; ---------------------------------------------------------------------------
;; Metrics

(def ^:private entries (mapcat :items pages/metrics))

(def ^:private entry-ids
  "Every id a \"?\" link may name. Many links pass it by position, where no scan finds it, so a renamed or lost entry
  would only show as a link that leads nowhere."
  #{"basics-sources" "basics-trends" "basics-zones" "basics-load" "basics-recovery"
    "readiness" "readiness-estimate" "recovery-time" "sleep" "hrv" "rhr" "cycle" "body-battery" "respiration"
    "vital-history" "week-progress"
    "tss" "ctl" "atl" "tsb" "ramp" "form-state" "volume"
    "race-predictions"
    "sleep-need" "stress"
    "garmin-load" "load-estimate" "acwr" "load-focus" "zones-28d" "period" "year-review" "year-fitness" "year-recovery"
    "animations"
    "training-status"
    "ftp" "wkg" "vo2max-cycling" "power-curve"
    "vo2max" "endurance-score" "acclimation" "weight"
    "recovery-hr" "running-dynamics" "strength-sets" "moving-time" "ngp" "np" "if" "vi" "kj" "ef" "decoupling" "peaks"
    "planned-vs-actual" "aerobic-te"
    "best-efforts" "repeat-climbs" "repeat-routes" "same-heart-rate" "similar-activities" "splits" "laps" "ski-runs" "same-session"
    "lthr" "hr-zones" "threshold-pace" "rest-hr-scoring"
    "peaks-bagged" "prominence" "gear-wear"})

(deftest entries-are-all-there
  (is (= entry-ids (set (map :id entries))))
  (is (= 75 (count entries)) "none twice"))

(defn- found
  "The first group of every match of `re` in the texts."
  [re texts]
  (into #{} (comp (mapcat #(re-seq re %)) (map second)) texts))

(deftest links-lead-somewhere
  (let [ids   (set (map :id entries))
        cljs  (map slurp (sources "src/cljs"))
        all   (concat cljs (map slurp (sources "src/cljc")))
        links (into (found #"(?::info|\(ui/info)\s+\"([^\"]+)\"" cljs)
                    (found #"#/metrics\?m=([\w-]+)" all))
        see   (set (mapcat :see entries))
        wiki  (found #"#/wiki\?p=([\w-]+)" all)]
    (is (> (count links) 20) "the scan finds them")
    (is (> (count see) 20))
    (is (empty? (set/difference links ids)) "\"?\" links without an entry")
    (is (empty? (set/difference see ids)) "\"See also\" without an entry")
    (is (seq wiki) "the scan finds them")
    (is (empty? (set/difference wiki (set (map :id wiki-pages)))) "links to no wiki page")))

;; ---------------------------------------------------------------------------
;; The principles' pages

(deftest every-sport-has-a-page
  (is (= (sort (keys main-sport/sports)) (sort (mapcat :sports pages/principles)))))

(defn- principles-section
  "The section `## title` of training-principles.md, its heading line included."
  [title]
  (->> (str/split (slurp "training-principles.md") #"(?m)^(?=## )")
       (some #(when (str/starts-with? % (str "## " title "\n")) %))))

(def ^:private pages-of
  "Section of training-principles.md -> its page and the section's SHA-256, by
  awk '/^## /{on=($0==\"## CYCLING\")} on' training-principles.md | sha256sum"
  {"GENERAL" ["basics"
    "bee0f06e7e72dd2d89abf91f5317763a22c6cf9a43b75894f71b62bebb83c429"]
   "RUNNING" ["running"
    "f7ca1cc0a9c552c5da8136a5a3cadb8f8e8ed79e42aba7b9602f09d3ed2bf93c"]
   "CYCLING" ["cycling"
    "1688616b3c0c3ee6066a594bb6a2f548aa6265d60a69178169d260bdbd39e4b0"]
   "MOUNTAIN SPORTS" ["mountain"
    "c0970f67e3bcb5e9c9e9f0e88f9dda6df0cf1b7a9cee4ff1ce9272c060342b4f"]
   "SWIMMING" ["swimming"
    "2b4b986500f76c8f67dd090f0a4f4d987b3e3e5ef97b799437da85f27c9ed5b8"]
   "TRIATHLON / DUATHLON" ["triathlon"
    "bc2b5e8b474a25b4308963cd1455a6d8d0fb9f88b8271e169d685e12bf0724ee"]})

(deftest every-discipline-has-a-chapter
  (let [headings (for [title (keys (dissoc pages-of "GENERAL"))
                       [_ heading] (re-seq #"(?m)^### (.+)$" (principles-section title))
                       :when (not (re-find #"[a-z]" (first (str/split heading #"\("))))]
                   [(first (pages-of title)) heading])
        chapters (for [{:keys [id sections]} pages/principles
                       {:keys [from]} sections
                       :when from]
                   [id from])]
    (is (= 15 (count headings)) "the scan finds them")
    (is (= (sort headings) (sort chapters)))))

(deftest principles-unchanged-since-the-wiki
  (is (= (set (map :id pages/principles)) (set (map first (vals pages-of)))))
  (doseq [[title [page hash]] pages-of]
    (is (= hash (translate/text-hash (principles-section title)))
        (str title " in training-principles.md has changed. Check the wiki's page \"" page "\" (src/cljc/coach/wiki/"
             page ".cljc) and \"How a training is built\" against it, then put the new hash here."))))

;; ---------------------------------------------------------------------------
;; The example of "How a training is built"

(def ^:private monday "2027-03-01")

(def ^:private week
  (for [{:keys [day session_id duration_min]} training/week
        :when duration_min]
    {:id day :date (season/add-days monday day) :slot "AM" :session_id session_id :duration_min duration_min
     :status "planned"}))

(defn- warnings [workouts]
  (rules/check-week monday workouts
                    {:sport :running :phase "Specific" :race-date "2027-04-18" :full-week? true
                     :prev {:run_min 275 :peak_min 275} :runs [{:date "2027-02-28" :min 85}]
                     :settings {:aet_tested true :easy_hr_max 150 :lt_hr 166 :quality_max 2}}))

(deftest example-week
  (is (= [["REST" nil] ["THR" 60] ["EASY" 45] ["VO2" 55] ["GYM_LOWER" 45] ["EASY" 50] ["LONG" 90]]
         (map (juxt :session_id :duration_min) training/week)))
  (is (= (range 7) (map :day training/week)))
  (is (= 300 (rules/minutes (filter #(= :run (rules/kind %)) week))))
  (is (= [] (warnings week)))
  (testing "with the VO2max session on Wednesday, the day after the threshold session"
    (let [swapped (map #(case (:session_id %)
                          "VO2" (assoc % :date (season/add-days monday 2))
                          (cond-> % (= 2 (:id %)) (assoc :date (season/add-days monday 3))))
                       week)
          found   (warnings swapped)]
      (is (= 1 (count found)))
      (is (str/includes? (first found) "consecutive days")))))

(deftest example-season
  (is (= 16 (count training/season)))
  (is (= [4 8 12] (keep-indexed #(when (:recovery? %2) (inc %1)) training/season)))
  (reduce (fn [normal {:keys [tss recovery?]}]
            (if recovery?
              (do (is (<= (* 50 normal) (* 100 tss) (* 70 normal)) (str "recovery week of " tss)) normal)
              (do (is (<= (* 100 tss) (* 110 normal)) (str tss " after " normal)) tss)))
          (:tss (first training/season)) (rest training/season)))

(deftest example-session
  (is (= 3600 (workout/total-s training/session)))
  (is (= 1800 (reduce + (for [{:keys [kind start end]} (workout/expand training/session)
                              :when (= "work" kind)]
                          (- end start)))))
  (let [{:keys [repeat steps]} (second training/session)]
    (is (<= 4 repeat 6))
    (is (<= (* 5 60) (:duration_s (first steps)) (* 8 60)))))

(deftest example-mornings
  (is (= [nil {:to "EASY"} {:to "REST"} {:slot "PM"}] (map :change training/mornings)))
  (let [tuesday (first (filter #(= "THR" (:session_id %)) week))]
    (doseq [{:keys [change] :as morning} training/mornings]
      (is (= change (some-> (readiness/check [morning] [tuesday] training/limits nil :running)
                            :changes first (select-keys [:to :slot])))))))

;; ---------------------------------------------------------------------------
;; The texts against their sources

(defn- figures
  "The numbers in a text, in order: \"Z2, 1,050 m, 3.5–5%\" -> [\"2\" \"1050\" \"3.5\" \"5\"]."
  [s]
  (re-seq #"\d+(?:\.\d+)?" (str/replace s #"(?<=\d),(?=\d{3}(?!\d))" "")))

(defn- source-lines
  "The lines of training-principles.md or a section of it, without their bullets, as :src quotes them."
  [text]
  (map #(str/replace % #"^\s*- " "") (str/split-lines text)))

(def ^:private research-lines
  "The paragraphs, bullets and sources of the research document, each on one :line, with the numbered :sources of its
  chapter: {\"27\" \"Seiler S et al. (2013). … https://doi.org/…\"}."
  (delay
    (doall
     (for [chapter (str/split (slurp "docs/research/sport-training.md") #"(?m)^(?=## )")
           :let [lines (str/split-lines (str/replace chapter #"\n(?!- |#|\n|\d+\. )\s*" " "))
                 sources (into {} (keep #(some->> % (re-matches #"(\d+)\. (.+)") rest vec)) lines)]
           line lines]
       {:line line :sources sources}))))

(defn- research-found "The lines of the research document that hold `also`." [also]
  (filter #(str/includes? (:line %) also) @research-lines))

(def ^:private source-numbers "The numbers of a research line's sources: \"[27, 28]\"." #"\[\d+(?:, \d+)*\]")

(defn- text-of [{:keys [text cells]}] (or text (str/join " | " cells)))

(def ^:private rules-with-sources
  "Every item and table row of the principles' pages, with :page, :line (the one its :src begins), :research (the one
  that holds its :also) and :hits, how many lines each of the two fits."
  (delay
    (doall
     (for [[title [page-id]] pages-of
           :let [lines (source-lines (principles-section title))
                 page  (first (filter #(= page-id (:id %)) pages/principles))]
           {:keys [items table]} (:sections page)
           {:keys [src also] :as rule} (concat items (:rows table))
           :let [from-src  (when src (filter #(str/starts-with? % src) lines))
                 from-also (when also (map :line (research-found also)))]]
       (assoc rule :page page-id :line (first from-src) :research (first from-also)
              :hits (cond-> [] src (conj (count from-src)) also (conj (count from-also))))))))

(deftest figures-are-the-sources
  (is (> (count @rules-with-sources) 300) "the scan finds them")
  (doseq [{:keys [page line research hits] :as rule} @rules-with-sources]
    (is (contains? #{[1] [1 1]} hits) (str page ", not found exactly once: " (select-keys rule [:src :also])))
    (is (empty? (set/difference (set (figures (text-of rule)))
                                (set (figures (str line " " (some-> research (str/replace source-numbers "")))))))
        (str page ", figures that are not in the source line: " (text-of rule) "\nSource: " line research))))

(defn- grades
  "The grades in a source line's brackets, the strongest first: \"[B demands, C sessions]\" -> (:b :c)."
  [line]
  (->> (re-seq #"\[([^\]]+)\]" line)
       (mapcat #(re-seq #"\b[ABC]\b" (second %)))
       (map (comp keyword str/lower-case)) distinct sort))

(defn- default? "Is a value in the line marked (d), also as in \"(d; untested AeT ≤1)\"?" [line]
  (boolean (re-find #"\(d\b" line)))

(deftest labels-are-the-sources
  (doseq [[[page line] rules] (group-by (juxt :page :line) (filter :line @rules-with-sources))
          :let [on-line (grades line)
                labels  (map :grade rules)
                about   (str page ", labels " (pr-str labels) " for: " line)]]
    (testing "a label stands in the source line, and a graded line's rules all have one"
      (is (set/subset? (set labels)
                       (cond-> (set on-line)
                         (default? line)  (conj :d)
                         (empty? on-line) (conj nil)))
          about))
    (testing "a rule that covers a line of several grades alone has the weakest"
      (when (and (next on-line) (= 1 (count rules)))
        (is (= (last on-line) (first labels)) about)))
    (testing "the app's default is named where the line has no other grade"
      (when (and (default? line) (empty? on-line))
        (is (some #{:d} labels) about))))
  (testing "a rule from the research document alone may have a label of its line there"
    (doseq [{:keys [grade research text]} (remove :line @rules-with-sources)]
      (is (contains? (conj (set (grades research)) nil) grade) (str grade ", " text "\nSource: " research)))))

(def ^:private safety-rules
  "The rules that protect the athlete: a phrase found once in training-principles.md, and words that the item about it
  has. The words tell the rule from another item of the same source line."
  [["Fever/below-neck illness" #"fever.* stop training"]
   ["Pain (not soreness" #"pain.* stop .*professional"]
   ["Heart: chest pain" #"chest pain.* stop at once"]
   ["Eating too little for the training" #"eat too little.* see a doctor"]
   ["Pain at one spot on a bone" #"stop running\. See a doctor"]
   ["Low energy intake is common" #"miss periods.* stop losing weight"]
   ["Palpitations, fainting, chest pain" #"palpitations.* stop"]
   ["Crash: head hit" #"concussion, stop"]
   ["First 48 h: easy only" #"48 hours.* easily only"]
   ["altitude sickness until disproven" #"no higher\. Descend"]
   ["EMERGENCY, descend now" #"Descend immediately"]
   ["Medicines, past severe altitude illness" #"doctor before going to altitude"]
   ["Men >34 (d: anyone)" #"medical check"]
   ["Avalanche conditions override" #"Avalanche conditions take priority"]
   ["Never alone; bright cap" #"Never swim alone"]
   ["Water <16 °C: wetsuit" #"below 12 °C skip"]
   ["Water <16 °C: wetsuit" #"numb.* get out"]
   ["After a cold swim warm up slowly" #"warm up slowly.* Don't take a hot shower"]
   ["Warm water (>~24 °C (d))" #"31 °C or above, stay out"]
   ["Breathlessness or other breathing trouble" #"stop swimming, get out"]
   ["Any airway infection" #"Stay out of open water"]
   ["Higher risk of breathing trouble" #"medical check first"]
   ["bone stress injuries ~3×" #"bone pain, stop running"]
   ["Breathlessness, cough or pink sputum" #"stop, get out.* See a doctor first"]])

(deftest safety-rules-are-there
  (is (= 23 (count (distinct (map first safety-rules)))) "20 from S17's plan, 3 for every athlete")
  (let [lines (source-lines (slurp "training-principles.md"))]
    (doseq [[phrase words] safety-rules
            :let [[line :as found] (filter #(str/includes? % phrase) lines)
                  items (filter #(and (= line (:line %)) (:text %)) @rules-with-sources)]]
      (is (= 1 (count found)) (str "found exactly once: " phrase))
      (is (= 1 (count (keep #(re-find words (:text %)) items)))
          (str "an item says " words ", for: " line)))))

(deftest training-page-has-the-apps-figures
  (let [text       (str/join "\n" (mapcat #(cons (:intro %) (map :text (:items %))) (:sections training/page)))
        long-limit (:long-limit (main-sport/of :running))
        [_ road more] (re-find #"Long run ≤(\d+)% of the week's running time but ≤3 h; ≤(\d+)% once"
                               (principles-section "RUNNING"))
        [_ rest-week] (re-find #"Recovery wk = (\d+–\d+)% volume" (principles-section "GENERAL"))
        [_ growth] (re-find #"Weekly increase ≤(\d+)%" (principles-section "GENERAL"))]
    (doseq [phrase [(str "blocks of " season-plan/block-weeks " weeks")
                    (str "The next " planner/horizon-weeks " weeks are always kept planned")
                    (str "up to " road "% of the week's running time")
                    (str "up to " (Math/round (double (long-limit 100 5))) "% of the week's running time")
                    (str "at most " (long-limit 400 5) " minutes, or " more "% once")
                    (str "or " (Math/round (/ (double (long-limit 1000 5)) 10)) "% once")
                    (str "recovery weeks have " rest-week "% of the usual volume")
                    (str "the load grows by at most " growth "%")]]
      (is (true? (str/includes? text phrase)) phrase))))

;; ---------------------------------------------------------------------------
;; The research findings at the end of each page

(deftest every-page-ends-with-the-research
  (doseq [{:keys [id sections]} wiki-pages
          :let [{:keys [items links] section :id} (last sections)]]
    (is (= "studies" section) id)
    (is (<= 5 (count items)) id)
    (is (every? #(and (:grade %) (seq (:links %))) items) (str id ", a finding without a label or a study"))
    (is (some #(str/ends-with? (second %) "docs/research/sport-training.md") links) id))
  (is (set/subset? (set (map :text (:items (last (:sections training/page))))) (set (map :text @rules-with-sources)))
      "the findings of \"How a training is built\" stand on another page too, where their figures are checked"))

(deftest findings-lead-to-their-studies
  (let [findings (for [page wiki-pages, section (:sections page), item (:items section) :when (:links item)] item)]
    (is (> (count findings) 80) "the scan finds them")
    (doseq [{:keys [text also links]} findings
            :let [{:keys [line sources]} (first (research-found also))
                  named (set (mapcat #(re-seq #"\d+" %) (re-seq source-numbers line)))]
            [label url] links
            :let [[number source] (first (filter #(str/includes? (str (val %) " ") (str url " ")) sources))
                  [_ author year] (re-matches #"(.+?)(?: et al\.| & .+)? (\d{4})" label)]]
      (is (contains? named number) (str label ", " url " is no source of the line for: " text))
      (is (and (str/starts-with? (str source) author) (str/includes? source (str "(" year)))
          (str label " is not the author and year of: " source)))))

;; ---------------------------------------------------------------------------
;; The metrics' details

(deftest metrics-have-their-detail
  (let [detailed (filter :src entries) ; not the basics
        by-src   (group-by :src detailed)
        without  (fn [k items] (set (map :id (remove #(seq (get-in % [:more k])) items))))]
    (is (= 69 (count detailed)))
    (is (= #{:app :garmin} (set (keys by-src))))
    (is (= #{} (without :limits detailed)))
    (is (= #{"prominence"} (without :formula (:app by-src))) "the app doesn't calculate a summit's prominence")
    (is (= #{} (without :known (:garmin by-src))))
    (is (= #{} (without :links (:garmin by-src)))
        "a value that Garmin describes nowhere would be listed here, with the reason")))

(defn- after-lead
  "`k` (:ctl or :atl) after a day with `tss`, coming from 50: 1,000 days of 50 TSS lead there, as `metrics/pmc` starts
  at 0."
  [k tss]
  (let [start "2024-01-01"
        day   #(season/add-days start %)]
    (k (last (metrics/pmc (assoc (zipmap (map day (range 1000)) (repeat 50.0)) (day 1000) tss) start (day 1000))))))

(defn- details [id] (:more (first (filter #(= id (:id %)) entries))))

(deftest worked-examples
  (doseq [[id by-hand computed]
          [["tss" "64" (metrics/tss 3600 0.8)]                    ; 1 × 0.8² × 100
           ["ctl" "51.2" (after-lead :ctl 100.0)]                 ; 50 + 50/42
           ["ctl" "48.8" (after-lead :ctl 0.0)]                   ; 50 − 50/42
           ["atl" "57.1" (after-lead :atl 100.0)]                 ; 50 + 50/7
           ["atl" "42.9" (after-lead :atl 0.0)]                   ; 50 − 50/7
           ["ftp" "247" (metrics/eftp {1200 260})]                ; 0.95 × 260
           ["vo2max-cycling" "53.3" (metrics/cycling-vo2max 300 70)]] ; 10.8 × 300/70 + 7
          :let [{:keys [worked]} (details id)]]
    (is (< (abs (- (parse-double by-hand) computed)) 1e-9) (str id ": " computed))
    (is (some #{by-hand} (figures worked)) (str id ", the result is not in: " worked)))
  (testing "the formula names the app's constant: 41 days instead of 42 would give the same rounded results"
    (doseq [[id constant] [["ctl" metrics/ctl-days] ["atl" metrics/atl-days] ["ftp" metrics/eftp-20min-factor]]
            :let [{:keys [formula]} (details id)]]
      (is (some #{(str constant)} (figures formula)) (str id ", " constant " is not in: " formula)))))

;; ---------------------------------------------------------------------------
;; The translations

(defn- shown-texts
  "Every text in a page's or an entry's data. Ids, sources and links' addresses are left out."
  [x]
  (cond
    (string? x)     (when-not (re-find #"^(https?:|#/)" x) [x])
    (map? x)        (mapcat shown-texts (vals (dissoc x :id :src :also :from)))
    (sequential? x) (mapcat shown-texts x)))

(defn- translated-figures
  "As `figures`, for German and French: a decimal comma becomes a point, the separator of thousands goes."
  [s]
  (figures (-> s
               (str/replace #"(?<=\d)[ \u00a0\u202f'’](?=\d{3}(?!\d))" "")
               (str/replace #"(?<=\d),(?=\d)" "."))))

(deftest translations-keep-the-figures
  (let [texts (distinct (shown-texts [pages/principles training/page training/week training/session
                                      (keep :more entries)]))]
    (is (> (count texts) 600) "the scan finds them")
    (doseq [text texts, language ["de" "fr"]
            :let [translation (i18n/translate language text [])]]
      (is (= (sort (figures text)) (sort (translated-figures translation)))
          (str language ": " translation "\nEnglish: " text)))))
