(ns coach.wiki.pages
  "The wiki's pages, in the order they are listed. A page's file holds its texts only:
  `coach.views.wiki` shows them, `coach.wiki-test` holds them to training-principles.md.

  page:    {:id :title :intro :sports :sections}, :sports the keys of `coach.main-sport/sports` it covers (the shared
           basics have none)
  section: {:id :title :intro :items :table :links}, :links [[label href]…]; the chapter of a discipline also has
           :from, its `###` heading in training-principles.md. The last section, \"studies\", lists what the research
           found; what stands on several pages is in coach.wiki.findings
  item:    {:text :grade :src :also :links}. :grade is :a (strong evidence), :b (some), :c (coaching practice), :d (the
           app's default) or missing; :src the beginning of the rule's line in training-principles.md, without its
           bullet; :also words found once in docs/research/sport-training.md. Neither is shown. A finding's :links are
           its studies, sources that this line names there
  table:   {:head [text…] :rows [{:cells [text…] :grade :src}]}"
  (:require [coach.wiki.basics :as basics]
            [coach.wiki.cycling :as cycling]
            [coach.wiki.metrics-daily :as metrics-daily]
            [coach.wiki.metrics-training :as metrics-training]
            [coach.wiki.mountain :as mountain]
            [coach.wiki.running :as running]
            [coach.wiki.swimming :as swimming]
            [coach.wiki.triathlon :as triathlon]))

(def principles
  [basics/page running/page cycling/page mountain/page swimming/page triathlon/page])

(def metrics
  "The groups of the Metrics page, with their entries."
  (into metrics-daily/groups metrics-training/groups))
