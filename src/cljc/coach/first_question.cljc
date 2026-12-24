(ns coach.first-question
  "Pure. How the interview of a new athlete opens (`coach.interview`): the page shows the question at once, without a
  request, and the server puts it before the athlete's first message."
  (:require [coach.i18n :refer [tk]]))

(def question
  (tk "Hi! I'm your coach. A few questions, then I write your athlete file and you check it. First: what are you training for?"))

(def answers
  "Short answers to tap; the athlete can always type their own."
  [(tk "A running race") (tk "A cycling event") (tk "A mountain tour") (tk "A swimming event")
   (tk "A triathlon") (tk "Get fitter, no race")])
