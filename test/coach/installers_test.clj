(ns coach.installers-test
  "The Java the installers download: a fixed version, used only if its checksum matches."
  (:require [clojure.java.io :as io]
            [clojure.java.shell :as shell]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]])
  (:import (java.io File)
           (java.security MessageDigest)))

(def ^:private linux (slurp "installer/install.sh"))
(def ^:private windows (slurp "installer/install.ps1"))

(defn- values
  "What `script` sets the variable `k` to, each time it does."
  [script k]
  (map second (re-seq (re-pattern (str "(?mi)^\\s*\\$?" k "\\s*=\\s*[\"']([^\"']*)[\"']")) script)))

(defn- javas
  "[version file checksum] of each processor's Java in `script`. A version set once counts for all."
  [script]
  (let [versions (values script "java_?version")
        files    (values script "java_?file")]
    (map vector
         (if (= 1 (count versions)) (repeat (count files) (first versions)) versions)
         files
         (values script "java_?sha256"))))

(deftest java-is-fixed
  (doseq [[system script ending versions] [["linux" linux "tar.gz" 1] ["windows" windows "zip" 2]]]
    (testing system
      (is (not (str/includes? script "api.adoptium.net")))
      (is (= 1 (count (re-seq #"https?://\S*(?i:adoptium|temurin)" script))) "one Java address, the one checked below")
      (is (= [versions 2 2] (map #(count (values script %)) ["java_?version" "java_?file" "java_?sha256"]))
          "one for each processor, and none set again later")
      (doseq [[arch [version file sha256]] (map vector ["x64" "aarch64"] (javas script))]
        (is (= (str "OpenJDK21U-jre_" arch "_" system "_hotspot_" (str/replace version "+" "_") "." ending) file))
        (is (re-matches #"[0-9a-f]{64}" sha256)))
      (is (= 2 (count (set (map last (javas script))))) "each file has its own checksum")))
  (testing "the address is made from the version and the file name"
    (let [release "https://github.com/adoptium/temurin21-binaries/releases/download/"]
      (is (str/includes? linux (str release "jdk-${JAVA_VERSION/+/%2B}/$JAVA_FILE\"")))
      (is (str/includes? windows (str release "jdk-$($javaVersion.Replace('+', '%2B'))/$javaFile\"")))))
  (testing "the same version everywhere, except on Windows ARM, which has no newer one"
    (let [[[linux-x64] [linux-arm]] (javas linux)
          [[windows-x64]]           (javas windows)]
      (is (= linux-x64 linux-arm windows-x64)))))

(deftest java-is-verified-before-it-is-unpacked
  (is (re-find #"(?x) download\ \"[^\"]+/\$JAVA_FILE\"\ \"\$TMP/jre\.tar\.gz\"\n
                 \s*  verify\ \"\$TMP/jre\.tar\.gz\"\ \"\$JAVA_SHA256\"\ \"Java\"\n
                 (?s:.*) tar\ -xzf\ \"\$TMP/jre\.tar\.gz\"" linux))
  (is (re-find #"(?x) Download\ \"[^\"]+/\$javaFile\"\ \"\$tmp\\jre\.zip\"\n
                 \s*  Verify\ \"\$tmp\\jre\.zip\"\ \$javaSha256\ 'Java'\n
                 \s*  Expand-Single\ \"\$tmp\\jre\.zip\"" windows))
  (doseq [[script unpack] [[linux "tar -xzf \"$TMP/jre.tar.gz\""] [windows "Expand-Single \"$tmp\\jre.zip\""]]]
    (is (= (str/index-of script unpack) (str/last-index-of script unpack)) "unpacked in one place only")))

(defn- sha256 [^String s]
  (apply str (map #(format "%02x" %) (.digest (MessageDigest/getInstance "SHA-256") (.getBytes s "UTF-8")))))

(deftest verify-stops-at-a-wrong-file
  (let [verify  (re-find #"(?ms)^verify\(\) \{.*?^\}" linux)
        run     (fn [file sum]
                  (shell/sh "bash" "-c"
                            (str "set -euo pipefail\nfail() { echo \"stopped: $*\"; exit 1; }\n" verify
                                 "\nverify \"$1\" \"$2\" Java\necho unpacking")
                            "bash" (str file) sum))
        file    (File/createTempFile "installer-test" ".tar.gz")
        missing (io/file (str file ".missing"))
        refused #"^stopped: the downloaded Java isn't the file this installer expects"]
    (try
      (spit file "made-up archive")
      (testing "the right file"
        (is (= {:exit 0 :out "unpacking\n" :err ""} (run file (sha256 "made-up archive")))))
      (doseq [[what file sum] [["a wrong checksum" file (sha256 "another archive")]
                               ["a missing file" missing (sha256 "made-up archive")]
                               ["a missing file, not taken for an empty one" missing (sha256 "")]]]
        (testing what
          (let [{:keys [exit out]} (run file sum)]
            (is (= 1 exit))
            (is (re-find refused out))
            (is (not (str/includes? out "unpacking"))))))
      (finally (.delete file)))))
