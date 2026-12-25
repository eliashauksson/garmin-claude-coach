(ns coach.conventions-test
  "Rules that are written down in more than one place, held together (docs/conventions.md)."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.java.shell :as shell]
            [clojure.set :as set]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [coach.test-helpers :refer [sources]])
  (:import (java.io PushbackReader)))

(defn- namespace-doc
  "[name docstring] of a source file."
  [file]
  (with-open [r (PushbackReader. (io/reader file))]
    (let [[_ ns-name doc] (read {:read-cond :allow} r)]
      [(str ns-name) (when (string? doc) doc)])))

(deftest pure-namespaces-are-linted
  (let [docs   (into {} (map namespace-doc) (sources "src"))
        listed (->> (edn/read-string (slurp ".clj-kondo/config.edn"))
                    :ns-groups (some #(when (= 'pure (:name %)) (:pattern %))) re-pattern)
        pure   (set (keep (fn [[n doc]] (when (re-find #"\bPure\b" (str doc)) n)) docs))]
    (is (> (count pure) 10) "the scan finds them")
    (is (= pure (set (filter #(re-find listed %) (keys docs))))
        "\"Pure\" in a namespace's docstring, and the `pure` ns-group of .clj-kondo/config.edn")))

(defn- root-files
  "The files in the repository root, without the ignored ones (a local install's config.edn)."
  []
  (->> (shell/sh "git" "ls-files" "-co" "--exclude-standard") :out str/split-lines
       (remove #(str/includes? % "/")) set))

(deftest root-files-ship-and-are-tested
  (let [literals (fn [s] (set (map second (re-seq #"\"([^\"\s]+)\"" s))))
        read-by-app (set/intersection (root-files)
                                      (into #{} (mapcat (comp literals slurp)) (sources "src/clj" "src/cljc")))
        shipped  (literals (second (re-find #"\[doc \[([^\]]*)\]" (slurp "build.clj"))))
        hashed   (-> (re-find #"(?m)^paths=\((.*)\)$" (slurp ".claude/hooks/test-on-stop.sh"))
                     second (str/split #" ") set)]
    (is (contains? read-by-app "training-principles.md") "the scan finds them")
    (is (= read-by-app shipped) "build.clj copies what the app reads from the repository root into the jar")
    (is (set/subset? read-by-app hashed) "and the stop hook tests again when one of them changes")
    (let [read-by-tests (into #{} (mapcat #(map second (re-seq #"\(slurp \"([^\"]+)\"" (slurp %)))) (sources "test"))]
      (is (contains? read-by-tests "docs/research/sport-training.md") "the scan finds them")
      (doseq [file read-by-tests :when (not= file ".claude/hooks/test-on-stop.sh")] ; the hook always hashes itself
        (is (some #(or (= file %) (str/starts-with? file (str % "/"))) hashed)
            (str "a test reads " file ", so the stop hook must test again when it changes"))))))
