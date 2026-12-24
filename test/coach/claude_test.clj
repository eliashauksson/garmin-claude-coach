(ns coach.claude-test
  "What every Claude request is told: the shared rules without the sports the athlete's plan isn't for."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.athlete :as athlete]
            [coach.claude :as claude]))

(deftest without-sections-test
  (let [text "# T\nintro\n\n## A\na\n### B\nb\n\n## B\nb2\n\n## B AND C\nc\n"]
    (testing "a section in the middle goes with its ### parts, the rest stays word for word"
      (is (= "# T\nintro\n\n## B\nb2\n\n## B AND C\nc\n" (claude/without-sections text #{"## A"}))))
    (testing "a ### heading or a longer heading with the same start is not the section"
      (is (= "# T\nintro\n\n## A\na\n### B\nb\n\n## B AND C\nc\n" (claude/without-sections text #{"## B"}))))
    (testing "the last section"
      (is (= "# T\nintro\n\n## A\na\n### B\nb\n\n## B\nb2\n\n" (claude/without-sections text #{"## B AND C"}))))
    (testing "several, none, and one that isn't there"
      (is (= "# T\nintro\n\n## B AND C\nc\n" (claude/without-sections text #{"## A" "## B"})))
      (is (= text (claude/without-sections text #{})))
      (is (= text (claude/without-sections text #{"## Z"}))))))

(defn- lines-of
  "The lines of the rules file's section `heading`, up to the next ## one."
  [lines heading]
  (->> lines (drop-while #(not= heading %)) rest (take-while #(not (str/starts-with? % "## ")))))

(deftest unsent-sections-test
  (is (= #{"## CYCLING" "## MOUNTAIN SPORTS" "## SWIMMING" "## TRIATHLON / DUATHLON"}
         (claude/unsent-sections :running)))
  (is (= #{"## MOUNTAIN SPORTS" "## SWIMMING" "## TRIATHLON / DUATHLON"} (claude/unsent-sections :cycling)))
  (is (= #{"## CYCLING" "## SWIMMING" "## TRIATHLON / DUATHLON"} (claude/unsent-sections :mountain)))
  (is (= #{} (claude/unsent-sections :any)) "a sport not known yet")
  (is (= #{"## CYCLING" "## MOUNTAIN SPORTS" "## TRIATHLON / DUATHLON"} (claude/unsent-sections :swimming)))
  (is (= #{"## MOUNTAIN SPORTS"} (claude/unsent-sections :triathlon)))
  (is (= #{"## MOUNTAIN SPORTS" "## SWIMMING"} (claude/unsent-sections :duathlon)))
  (doseq [[sport own] {:running [] :cycling ["## CYCLING"] :mountain ["## MOUNTAIN SPORTS"]
                       :swimming ["## SWIMMING"]
                       :triathlon ["## TRIATHLON / DUATHLON" "## SWIMMING" "## CYCLING"]
                       :duathlon ["## TRIATHLON / DUATHLON" "## CYCLING"]}]
    (testing (name sport)
      (let [lines    (str/split-lines (claude/doc-text claude/general-file))
            headings (claude/unsent-sections sport)
            sent     (claude/knowledge "MY ATHLETE" sport)
            sent?    (set (str/split-lines sent))
            unsent   (mapcat #(lines-of lines %) headings)
            ;; a line such as "### Specifics" is in the sent sections too
            shared   (set (mapcat #(lines-of lines %) (into ["## GENERAL" "## RUNNING" "## PLAN PROCEDURE"] own)))]
        (testing "every heading on the list is in the file, once"
          (doseq [h headings]
            (is (= 1 (count (filter #{h} lines))) h)))
        (testing "neither the headings nor a line that only these sections have is sent"
          (is (> (count unsent) 70) "the sections were found")
          (is (empty? (filter sent? headings)))
          (is (empty? (filter sent? (remove shared unsent)))))
        (testing "the rest is sent: every line of the other sections, with the 5K rules, and athlete.md"
          (is (every? sent? shared))
          (is (every? sent? (into ["## GENERAL" "## RUNNING" "### ROAD (5K–marathon)" "## PLAN PROCEDURE"] own)))
          (is (str/includes? sent "5K: weekly VO2max"))
          (is (str/ends-with? sent "# Current athlete.md\n\nMY ATHLETE")))))))

(deftest mountain-knowledge-test
  (let [sent (set (str/split-lines (claude/knowledge "x" :mountain)))]
    (testing "the rules of all three mountain sports, with the climbing limit the checks follow, and the runner's"
      (doseq [h ["### MOUNTAINEERING" "### SKI TOURING / SKIMO" "### TREKKING" "## RUNNING" "### TRAIL / MOUNTAIN"]]
        (is (contains? sent h) h))
      (is (some #(str/includes? % "≤+20%, at least +300 m allowed; when time rises >5%, ≤+5%, at least +100 m") sent)))))

(deftest knowledge-follows-the-athlete
  (doseq [sport [:running :cycling :mountain :swimming]]
    (with-redefs [athlete/sport   (constantly sport)
                  athlete/content (constantly "MY ATHLETE")]
      (is (= (claude/knowledge "MY ATHLETE" sport) (claude/knowledge "MY ATHLETE") (claude/principles))))))
