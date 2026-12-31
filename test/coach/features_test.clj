(ns coach.features-test
  (:require [clojure.java.io :as io]
            [clojure.set :as set]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [coach.features :as features]
            [coach.layout :as layout]))

(def ^:private all (mapcat :features features/groups))

(deftest every-page-of-the-app-is-in-the-gallery
  (let [pages (set (map :id layout/pages))]
    (is (= pages (set (mapcat :pages all))) "a new page of the menu needs an entry with a picture")
    (is (= (count all) (count features/by-id)) "each once")))

(deftest every-entry-has-its-picture-and-words
  (doseq [{:keys [id title sub]} all]
    (is (.exists (io/file "resources/public" (subs (features/picture id) 1))) id)
    (is (not-any? str/blank? [title sub]) id))
  (is (empty? (set/difference (set (map #(.getName %) (.listFiles (io/file "resources/public/img/features"))))
                              (set (map #(str (:id %) ".jpg") all))))
      "and no picture is left over"))
