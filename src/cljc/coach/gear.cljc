(ns coach.gear
  "Pure. Wear of bikes, shoes, other things and their parts: what can be followed, from which use on it should be
  checked, when the next check comes, and what the athlete's worn-out gear teaches about the next one. Its DB glue
  is coach.gear-data."
  (:require [clojure.string :as str]
            [coach.i18n :refer [tk]]
            [coach.sport :as sport]))

(def items
  "What the athlete can add to a bike, and what a gear is itself (:itself?): a pair of shoes, or another thing. :range:
  from where on to check it and where it ends, in :unit (km unless given); without one it is only counted. The
  ranges are published ones: chain (Cycling Weekly), wax (Silca), sealant (BikeRadar), shoes
  (training-principles.md). A :job? is done again and again and wears nothing out."
  [{:id "shoes"       :label (tk "Shoes")         :range [600 800] :hint (tk "look at the sole and the midsole")
    :itself? true}
   {:id "whole"       :label (tk "Something else") :itself? true}
   {:id "chain"       :label (tk "Chain")         :range [3000 5000] :hint (tk "measure it with a chain checker")}
   {:id "cassette"    :label (tk "Cassette")}
   {:id "tyre-front"  :label (tk "Front tyre")}
   {:id "tyre-rear"   :label (tk "Rear tyre")}
   {:id "brake-pads"  :label (tk "Brake pads")}
   {:id "wax"         :label (tk "Wax the chain") :range [300 400] :job? true}
   {:id "oil"         :label (tk "Oil the chain") :job? true}
   {:id "sealant"     :label (tk "Tyre sealant")  :range [90 180] :unit "days" :job? true
    :hint (tk "see if it is still liquid")}
   {:id "service"     :label (tk "Bike service")  :job? true}])

(def units "What a part's use can be counted in." #{"km" "hours" "days"})

(def item "An item's entry by its id." (into {} (map (juxt :id identity)) items))

(defn itself? "Whether a part is the gear itself, not a part of it." [part]
  (boolean (:itself? (item (:item part)))))

(defn default? "Whether new activities go to this gear now." [{:keys [default_from default_to]}]
  (boolean (and default_from (nil? default_to))))

(def uses
  "What a bike or a pair of shoes is for: only gear with the same use teaches about each other. For another thing, the
  activities it goes with."
  {"bike"  [["road" (tk "Road")] ["gravel" (tk "Gravel")] ["mtb" (tk "Mountain bike")] ["other" (tk "Other")]]
   "shoes" [["road" (tk "Road")] ["trail" (tk "Trail")] ["hiking" (tk "Hiking")] ["other" (tk "Other")]]
   "other" [["any" (tk "All activities")] ["bike" (tk "Rides")] ["run" (tk "Runs")] ["hike" (tk "Hikes")]
            ["foot" (tk "Runs and hikes")] ["ski" (tk "Skiing")] ["swim" (tk "Swims")] ["strength" (tk "Strength")]]})

(defn use-label "The English label of a use." [kind use]
  (some (fn [[id label]] (when (= id use) label)) (uses kind)))

;; ---------------------------------------------------------------------------
;; Which gear an activity can have

(defn kind
  "The kind of gear an activity can be done with, by its sport: \"bike\", \"shoes\" or nil."
  [sport-key]
  (case (sport/family sport-key)
    "bike"         "bike"
    ("run" "hike") "shoes"
    nil))

(defn- indoors? [sport-key] (boolean (re-find #"indoor|virtual" (str/lower-case (str sport-key)))))
(defn- walk? [sport-key] (boolean (re-find #"walk" (str/lower-case (str sport-key)))))

(defn default-kind
  "Whose default a new activity gets, \"bike\" or \"shoes\", or nil: an e-bike is another bike, a ride indoors wears a
  chain but no tyres, and a walk is done in any shoes. The athlete can still choose one (`kind`)."
  [sport-key]
  (let [g (kind sport-key)]
    (when-not (or (and (= "bike" g) (or (not (sport/unassisted-ride? sport-key)) (indoors? sport-key)))
                  (and (= "shoes" g) (walk? sport-key)))
      g)))

(defn thing-fits?
  "Whether another thing with `use` (`uses`) can have been part of an activity."
  [use sport-key]
  (let [family (sport/family sport-key)]
    (case use
      "any"  true
      "foot" (contains? #{"run" "hike"} family)
      (= use family))))

(defn thing-counts?
  "Whether a new activity counts for it by itself, once that is switched on: what fits, but no ride indoors and no walk
  unless it goes with every activity, and of the strength family (`sport/family`) only the gym, no yoga."
  [use sport-key]
  (and (thing-fits? use sport-key)
       (case use
         "any"      true
         "bike"     (not (indoors? sport-key))
         "strength" (= :strength (sport/session-kind sport-key))
         (not (walk? sport-key)))))

(defn- default-on?
  "Whether a gear was given to new activities on `date`: from its :default_from up to, not including, its :default_to
  (dates; nil: still)."
  [{:keys [default_from default_to]} date]
  (boolean (and default_from (<= (compare default_from date) 0)
                (or (nil? default_to) (neg? (compare date default_to))))))

(defn gear-for
  "The bike or shoes a new activity gets: the default of its kind on that day, or nil."
  [{:keys [sport date]} gears]
  (when-let [k (default-kind sport)]
    (some #(when (and (= k (:kind %)) (default-on? % date)) %) gears)))

(defn things-for
  "The other things a new activity counts for: any number of them."
  [{:keys [sport date]} gears]
  (filter #(and (= "other" (:kind %)) (thing-counts? (:use %) sport) (default-on? % date)) gears))

;; ---------------------------------------------------------------------------
;; Wear

(defn next-check
  "The use at which the next check comes. The first at the range's lower end; after a check at `last-check` after a
  third of what is left to the upper end, but at least 5% of the upper end: so they come closer together, and
  regularly beyond the range."
  [[low high] last-check]
  (if (nil? last-check)
    low
    (max low (+ last-check (max (/ (- high last-check) 3.0) (* 0.05 high))))))

(defn learned
  "The range for an item, from its published one (or nil) and the athlete's worn-out ones with the same use, `past`:
  [{:km :same?}], :same? for the same model. The life to expect is a weighted mean: the middle of the published range
  counts 1, the same model 2, another model 1/2, and the range is scaled to it. Without a published range it is that
  life minus and plus 20%. nil when there is nothing to go by."
  [published past]
  (let [weight #(if (:same? %) 2.0 0.5)
        w      (reduce + (map weight past))
        s      (reduce + (map #(* (weight %) (:km %)) past))]
    (if-let [[low high] published]
      (let [mid (/ (+ low high) 2.0)
            r   (/ (/ (+ mid s) (+ 1 w)) mid)]
        [(* r low) (* r high)])
      (when (pos? w)
        [(* 0.8 (/ s w)) (* 1.2 (/ s w))]))))

(defn round-range
  "A learned range as it is shown and used: in tens, a short one (its end below 100) in ones. The end stays above the
  start."
  [[low high]]
  (let [step    (if (< high 100) 1 10)
        rounded #(* step (Math/round (/ % (double step))))
        low     (max step (rounded low))]
    [low (max (+ step low) (rounded high))]))

(defn state
  "How a part stands: \"ok\" before its range, \"check\" in it, \"past\" beyond it, \"counting\" without one."
  [rng used]
  (cond (nil? rng)             "counting"
        (>= used (second rng)) "past"
        (>= used (first rng))  "check"
        :else                  "ok"))

(defn same-name?
  "Whether two typed names mean the same model: ignoring case and spaces."
  [a b]
  (let [norm #(str/lower-case (str/replace (str %) #"\s+" ""))]
    (and (not (str/blank? (str a))) (= (norm a) (norm b)))))
