(ns coach.wiki.findings
  "What the wiki's pages share at their end: the research findings that stand on several of them, and the link to the
  whole research document."
  (:require [coach.i18n :refer [tk]]))

(def document
  [(tk "All findings and sources (in English)")
   "https://github.com/eliashauksson/garmin-claude-coach/blob/main/docs/research/sport-training.md"])

(def easy-share
  {:text (tk "Training with at least 70% easy running beat training with a lot of threshold work. How the rest was divided between moderate and hard made no difference in time trials.")
   :grade :a :also "Polarized and other distributions give the same time trials"
   :links [["Silva Oliveira et al. 2024" "https://doi.org/10.1007/s40279-024-02034-z"]
           ["Rosenblat et al. 2025" "https://doi.org/10.1007/s40279-024-02149-3"]
           ["Campos et al. 2022" "https://doi.org/10.1055/a-1559-3623"]]})

(def ten-percent
  {:text (tk "The growth of 10% a week is a habit, not a proven limit: in a trial with 532 beginners, a plan built on it led to as many injuries as a faster one.")
   :grade :b :also "A plan built on 10% a week had"
   :links [["Buist et al. 2008" "https://doi.org/10.1177/0363546507307505"]]})

(def single-run
  {:text (tk "The limit on a single run is better supported: among 5205 runners, one run more than 10% longer than the longest of the last 30 days went with more injuries. The change from week to week made no difference there.")
   :grade :b :also "5205 runners the change from week to week"
   :links [["Schuster Brandt Frandsen et al. 2025" "https://doi.org/10.1136/bjsports-2024-109380"]]})

(def intervals
  {:text (tk "Interval training improved time trials by about 2% in trained and up to 6% in less trained people. Longer repeats and more work in total helped more (29 studies).")
   :grade :a :also "Interval training improves time trials by about 2%"
   :links [["Rosenblat et al. 2021" "https://doi.org/10.1007/s40279-021-01457-2"]]})

(def strength
  {:text (tk "Heavy strength training, jumps and a mix of both make you run more economically. For race performance, heavy and mixed training help, while jumps alone made no clear difference.")
   :grade :b :also "Heavy, combined and plyometric training improve"
   :links [["Llanos-Lagos et al. 2024" "https://doi.org/10.1007/s40279-023-01978-y"]
           ["Llanos-Lagos et al. 2024" "https://doi.org/10.1007/s40279-024-02018-z"]]})

(def taper
  {:text (tk "Tapering for up to 21 days with 41–60% less volume, at the same intensity and with as many sessions, made endurance athletes faster (14 studies).")
   :grade :a :also "Up to 21 days, 41–60% less volume"
   :links [["Wang et al. 2023" "https://doi.org/10.1371/journal.pone.0282838"]]})
