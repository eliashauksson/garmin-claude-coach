(ns coach.views.peaks
  "The Peaks page (komoot-style peak bagging): a map of the peaks the GPS tracks passed, the numbers, the sortable
  list, and at the bottom the download map."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t]]
            [coach.peaks-map :as peaks-map]
            [coach.square-map :as square-map]
            [coach.ui :as ui]))

(def url "/api/peaks/summary")
(def squares-url square-map/squares-url)
(def max-squares 100)

(def sorts
  "How the athlete's peaks can be ordered: [key label]."
  [["last" "Last summit"] ["ele" "Height"] ["visits" "Times summited"]])

(defn sort-peaks
  "`peaks` ordered by `how` (a key of `sorts`): the last summit, height or visit count, biggest first; ties
  and peaks without a height go by the last summit."
  [how peaks]
  (let [by-last (sort-by #(or (:last %) "") #(compare %2 %1) peaks)]
    (case how
      "ele"    (sort-by #(or (:ele %) js/Number.NEGATIVE_INFINITY) > by-last)
      "visits" (sort-by #(or (:visits %) 0) > by-last)
      by-last)))

(defn- visit-row [{:keys [id date activity_id activity_name source]}]
  [:div.peak-visit {:replicant/key id}
   (if activity_id
     [:a {:href (str "#/activities/" activity_id)}
      (ui/date-short date) (when-not (str/blank? activity_name) (str " · " activity_name))]
     [:span (ui/date-short date) " · " (t "Marked by hand")])
   [:button.link {:title (if (= "manual" source) (t "Remove this visit") (t "This wasn't a summit visit"))
                  :on {:click [[:api "DELETE" (str "/api/peak-bags/" id) nil]]}}
    (t "Remove")]])

;; The link (`?peak=`, `?download=`) this visit to the page has scrolled to: after a sync the page mounts again, and
;; must not jump there a second time.
(defonce ^:private scrolled (atom nil))

(defn- scroll-once
  "An on-mount hook that scrolls to its element, once per visit to the page."
  [target block]
  (fn [hook]
    (when (not= target @scrolled)
      (reset! scrolled target)
      ((ui/scroll-on-mount block) hook))))

(defn- peak-row [open-id {:keys [id ele prominence visits last visit_list lat lon] :as peak}]
  [:details.peak {:replicant/key id :id (peaks-map/row-id id) :open (= (str id) open-id)}
   ;; a link to one peak (the Map tab, the year in review) lands on its row, not on the map above
   [:summary {:replicant/on-mount (when (= (str id) open-id) (scroll-once open-id "center"))}
    [:span.peak-name (ui/peak-label peak)]
    [:span.sub (str/join " · " (remove nil? [(ui/metres ele)
                                            (when prominence (t "{0} m prominence" (js/Math.round prominence)))]))]
    [:span.sp]
    [:span.peak-count (if (= 1 visits) (t "1 visit") (t "{0} visits" visits))]
    [:span.sub (ui/date-short last)]]
   [:div.peak-body
    (for [v visit_list] (visit-row v))
    [:a.link {:href "#/map" :on {:click [[:show-peak lat lon]]}} (t "Show on the map")]]])

(defn- legend []
  [:div.square-legend
   (for [[cls label] [["free" (t "Not downloaded")] ["selected" (t "Selected")] ["queued" (t "Waiting")]
                      ["peaks" (t "Peaks, no names")] ["names" (t "Adding names")] ["ready" (t "Ready")]
                      ["failed" (t "Failed, trying again")]]]
     [:span {:replicant/key cls} [:i {:class ["sq" cls]}] label])])

(defn- result-row [i {:keys [name detail kind squares too_big]}]
  [:button.area-result {:replicant/key i :class (when too_big "too-big")
                        :on {:click [[:square-pick i]]}}
   [:b name] [:span.sub (str/join " · " (remove str/blank? [kind (when-not (= detail name) detail)]))]
   [:span.sp]
   [:span.sub (if too_big (t "too big") (t "{0} squares" (count squares)))]])

(defn- terrain-line
  "How far moving the summits to the top of the terrain is, while it isn't done."
  [{:keys [done squares message]}]
  (when (< done squares)
    (list [:div.sub {:replicant/key "terrain"}
           (t "Placing summits on the terrain: {0} of {1} squares done." done squares)]
          (when message [:div.error {:replicant/key "terrain-error"} message]))))

(defn- download-card
  [{:keys [squares downloaded loading peaks world terrain]}
   {:keys [q results selected busy error outline fly fly-id]} linked?]
  (let [n (count selected)]
    [:div {:replicant/key "download" :replicant/on-mount (when linked? (scroll-once :download "start"))}
     (ui/card {}
              [:div.lab (t "Download peaks")]
              [:div.sub (t "The world is cut into squares of one degree. Squares your activities touch (and those of the other athletes here) are downloaded automatically. To get more, tap squares to select them, or search for a place, then download. Everybody on this server gets the peaks of a downloaded square. Searching sends your text to OpenStreetMap's place search.")]
              [:div.area-search
               [:input {:type "search" :value (or q "") :placeholder (t "Find a place: a country, a mountain range…")
                        :on {:input [[:set-in-ui :squares :q :event/target-value]]
                             :keydown [[:square-key]]}}]
               [:button.btn-ghost {:disabled (or busy (str/blank? q)) :on {:click [[:square-search]]}}
                (if busy (t "Searching…") (t "Search"))]]
              (when error [:div.error error])
              (when (seq results) (into [:div.area-results] (map-indexed result-row results)))
              (square-map/view {:squares squares :selected (or selected #{}) :outline outline :fly fly :fly-id fly-id
                                 :world world})
              (legend)
              (terrain-line terrain)
              [:div.square-bar
               [:span (cond (pos? n) (t "{0} squares selected" n)
                            :else (t "{0} squares downloaded · {1} peaks · {2} loading" downloaded peaks loading))]
               [:span.sp]
               (when (pos? n) [:button.link {:on {:click [[:square-clear]]}} (t "Clear")])
               [:button.btn-ghost {:disabled (or (zero? n) (> n max-squares))
                                   :title (when (> n max-squares) (t "Too many: at most {0} at once" max-squares))
                                   :on {:click [[:square-download]]}}
                (t "Download")]])]))

(defn- world-card
  "The whole world's dataset in one go: the main athlete starts it (it fills the shared database for the
  whole server), everybody sees how far it is."
  [{:keys [requested blocks loaded disk_mb message]} admin?]
  (let [done? (and (pos? blocks) (= loaded blocks))
        gb    (/ (js/Math.round (/ disk_mb 100)) 10)]
    (when (or admin? requested)
      [:div {:replicant/key "world"}
       (ui/card {}
                [:div.lab (t "The whole world")]
                [:div.sub (t "Download the peaks of every continent at once, to find summits anywhere on the Map tab. They take about {0} GB on this server. Names are only added to the squares you download above: the public name server would need weeks for the whole world, so other summits show their height or the nearest name." gb)]
                (cond
                  done?     [:div.ok-line (t "All {0} blocks of the world are downloaded." blocks)]
                  requested (list [:div.sub {:replicant/key "p"}
                                   (t "Downloading in the background: {0} of {1} blocks." loaded blocks)]
                                  (when admin?
                                    [:button.btn-ghost {:replicant/key "stop"
                                                        :on {:click [[:api "DELETE" "/api/peaks/world" nil]]}}
                                     (t "Stop")]))
                  :else     [:button.btn-ghost {:on {:click [[:api "POST" "/api/peaks/world" nil]]}}
                             (t "Download the whole world")])
                (when message [:div.error message]))])))

(defn view [{:keys [data errors route sync] ui-state :ui}]
  (let [d       (get data url)
        sq      (get data squares-url)
        open-id (get-in route [:params :peak])]
    [:div {:style {:display "contents"} :replicant/key "peaks-page"
           :replicant/on-unmount (fn [_] (reset! scrolled nil))}
     (ui/back-link)
     [:div.page-head [:div.title [:h1 (t "Peaks")]
                      [:div.sub (t "Summits your GPS tracks passed: within 75 m of the top, on a hike, run or ride.")]]]
     (when-let [e (get errors url)] [:div.error (t "Could not load: {0}" e)])
     (when d
       (list
        (when (seq (:peaks d)) (peaks-map/view (:peaks d)))
        [:div.row {:replicant/key "tiles"}
         (ui/tile {:label (t "Peaks bagged") :value (str (:bagged d)) :tint "green" :size "md" :info "peaks-bagged"})
         (ui/tile {:label (t "This year") :value (str (:this_year d)) :size "md"})
         (ui/tile {:label (t "Summit visits") :value (str (:visits d)) :size "md"})
         (ui/tile {:label (t "Highest") :value (some-> (:highest d) :ele js/Math.round str) :unit "m" :size "md"
                   :sub (get-in d [:highest :name])})]
        [:div {:replicant/key "peaks"}
         (ui/card {}
                  [:div.lab (t "Your peaks")]
                  (when (pos? (:loading d))
                    [:div.sub (t "Adding names to {0} more squares in the background; the peaks are already on the map." (:loading d))])
                  (when (seq (:peaks d))
                    (ui/seg (or (get-in ui-state [:peaks :sort]) "last") sorts [:set-in-ui :peaks :sort]
                            {:soft? true}))
                  (if (seq (:peaks d))
                    (into [:div.peak-list]
                          (map #(peak-row open-id %) (sort-peaks (get-in ui-state [:peaks :sort]) (:peaks d))))
                    [:div.sub (t "No peaks yet. They appear here after a sync, once an activity passes a summit.")]))]
        (when sq (download-card sq (:squares ui-state) (some? (get-in route [:params :download]))))
        (when-let [w (:world sq)] (world-card w (true? (:admin sync))))))]))
