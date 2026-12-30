(ns coach.figures-test
  "The moving figures of the exercises and stretches: one for each the app knows, and no pose that a body can't take.
  The poses are JavaScript, so test/figures.mjs walks through them with node."
  (:require [clojure.data.json :as json]
            [clojure.java.shell :as shell]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.exercise-texts :as texts]
            [coach.strength :as strength]
            [coach.stretch-texts :as stretch-texts]))

(def ^:private figures
  "What the script says, or nil on a computer without node."
  (delay (when (try (zero? (:exit (shell/sh "node" "--version"))) (catch java.io.IOException _ false))
           (let [{:keys [exit out err]} (shell/sh "node" "test/figures.mjs")]
             (if (zero? exit) (json/read-str out) (throw (ex-info (str "test/figures.mjs failed: " err) {})))))))

(deftest every-exercise-has-its-words
  (is (= (set (keys strength/exercises)) (set (keys texts/texts))))
  (doseq [[id {:keys [name works how feel mistakes easier]}] texts/texts]
    (testing id
      (is (every? (complement str/blank?)
                  (concat [name works feel easier] how (mapcat (juxt :id :what :fix) mistakes))))
      (is (<= 3 (count how) 4))
      (is (<= 1 (count mistakes) 3)))))

(deftest every-exercise-has-its-figure
  (if-let [{:strs [moves problems]} @figures]
    (do (is (= (set (concat (keys texts/texts) (keys stretch-texts/stretches))) (set (keys moves))))
        (is (= (merge (update-vals texts/texts #(mapv :id (:mistakes %)))
                      ;; a stretch's mistake without an :id is words only
                      (update-vals stretch-texts/stretches #(vec (keep :id (:mistakes %)))))
               moves)
            "Each mistake in the words is a pose of the figure, in the same order")
        (is (= [] problems)))
    (println "The poses of the figures were not checked: node is missing.")))
