(ns coach.year-picture
  "Pure: what is on the year in review's picture (`blocks`, with raw numbers) and where each block stands on it
  (`layout`). coach.views.year.summary writes the texts and draws.")

(def width "The picture's width in pixels." 1080)
(def height "The picture's height in pixels." 1920)

(def ^:private margin 72)
(def ^:private gap "Between two blocks, at scale 1." 56)
(def ^:private min-tracks-height 520)
(def ^:private max-scale "How far the blocks grow on a picture without tracks." 1.3)

(def tiles-top "Where the totals' tiles begin, under the hours, at scale 1." 170)
(def tile-row "A row of two tiles, at scale 1." 120)
(def sport-row "A sport's row: its name, hours and bar, at scale 1." 100)

(defn- top-sports
  "The three sports with most hours; `:share` is their hours against the first's."
  [sports]
  (let [longest (:hours (first sports))]
    (mapv (fn [{:keys [family hours]}]
            {:family family :hours hours :share (if (pos? longest) (double (/ hours longest)) 0.0)})
          (take 3 sports))))

(defn blocks
  "The picture's blocks from top to bottom, from `/api/year/:year`'s answer; nil for a year without activities.
  `tracks?`: the athlete wants the drawing of the GPS tracks on it, and there is one."
  [{:keys [year to in_progress totals sports peaks]} tracks?]
  (when totals
    (cond-> [(cond-> {:block :header :year year}
               in_progress (assoc :to to))
             {:block :totals
              :hours (:hours totals)
              :tiles (filterv second (map (juxt identity totals) [:sessions :active_days :km :climb_m]))}]
      (seq sports) (conj {:block :sports :sports (top-sports sports)})
      peaks        (conj (cond-> {:block :peaks :peaks (:peaks peaks)}
                           (:highest peaks) (assoc :highest (select-keys (:highest peaks) [:name :near_name :ele]))))
      tracks?      (conj {:block :tracks}))))

(defn- block-height
  "A block's height at scale 1."
  [{:keys [block to tiles sports highest]}]
  (case block
    :header (if to 306 250)
    :totals (+ tiles-top (* tile-row (quot (inc (count tiles)) 2)))
    :sports (* sport-row (count sports))
    :peaks  (if highest 180 120)))

(defn layout
  "`blocks` with their `:rect` [x y w h], and the `:scale` their contents are drawn at. The tracks get what the
  others leave, at least `min-tracks-height`: the others shrink for it. Without tracks they grow to fill the
  picture and stand centred."
  [blocks]
  (let [tracks?   (= :tracks (:block (peek blocks)))
        stack     (if tracks? (pop blocks) blocks)
        room-w    (- width (* 2 margin))
        room-h    (- height (* 2 margin))
        ;; with tracks there is one more gap, between the stack and them
        stack-h   (+ (reduce + (map block-height stack)) (* gap (cond-> (count stack) (not tracks?) dec)))
        scale     (double (if tracks?
                            (min 1 (/ (- room-h min-tracks-height) stack-h))
                            (min max-scale (/ room-h stack-h))))
        top       (if tracks? margin (+ margin (/ (- room-h (* scale stack-h)) 2)))
        next-y    (fn [y block] (+ y (* scale (+ gap (block-height block)))))
        tops      (reductions next-y top stack)
        placed    (mapv (fn [block y] (assoc block :rect [margin y room-w (* scale (block-height block))])) stack tops)
        tracks-y  (last tops)]
    {:scale  scale
     :blocks (cond-> placed
               tracks? (conj (assoc (peek blocks) :rect [margin tracks-y room-w (- height margin tracks-y)])))}))
