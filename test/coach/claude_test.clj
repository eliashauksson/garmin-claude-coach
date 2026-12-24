(ns coach.claude-test
  "What every Claude request is told: the shared rules without the sports the app can't plan yet."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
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
  (let [lines  (str/split-lines (claude/doc-text claude/general-file))
        sent   (claude/knowledge "MY ATHLETE")
        sent?  (set (str/split-lines sent))
        unsent (mapcat #(lines-of lines %) claude/unsent-sections)
        ;; a line such as "### Specifics" is in the sent sections too
        shared (set (mapcat #(lines-of lines %) ["## GENERAL" "## RUNNING" "## PLAN PROCEDURE"]))]
    (testing "every heading on the list is in the file, once"
      (doseq [h claude/unsent-sections]
        (is (= 1 (count (filter #{h} lines))) h)))
    (testing "neither the headings nor a line that only these sections have is sent"
      (is (> (count unsent) 200) "the sections were found")
      (is (empty? (filter sent? claude/unsent-sections)))
      (is (empty? (filter sent? (remove shared unsent)))))
    (testing "the rest is sent: every line of the other sections, with the 5K rules, and athlete.md"
      (is (every? sent? shared))
      (is (every? sent? ["## GENERAL" "## RUNNING" "### ROAD (5K–marathon)" "## PLAN PROCEDURE"]))
      (is (str/includes? sent "5K: weekly VO2max"))
      (is (str/ends-with? sent "# Current athlete.md\n\nMY ATHLETE")))))
