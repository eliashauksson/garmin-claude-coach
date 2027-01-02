(ns coach.views.routes
  "The Routes side of the Map tab: draw a route on the map, have round trips suggested, keep routes. What the buttons do
  is in coach.route-page, the map in coach.route-map."
  (:require [clojure.string :as str]
            [coach.charts :as charts]
            [coach.i18n :refer [t tk]]
            [coach.route :as route]
            [coach.route-chart :as route-chart]
            [coach.route-draft :as draft]
            [coach.route-map :as route-map]
            [coach.route-page :as page]
            [coach.route-section :as section]
            [coach.sport :as sport]
            [coach.track :as track]
            [coach.ui :as ui]
            [coach.views.heatmap :as heatmap]))

(def urls "The last activity, to begin near it, and the key of the Tracestrack map." [heatmap/url heatmap/map-keys-url])

(def ^:private preferences
  "What each sport's preference is about, and its three steps."
  {"road"   [(tk "Traffic") [(tk "Direct") (tk "Balanced") (tk "Quiet roads")]]
   "gravel" [(tk "Gravel") [(tk "Some") (tk "More") (tk "Most")]]
   "hike"   [(tk "Way") [(tk "Direct") (tk "Balanced") (tk "Signed trails")]]
   "trail"  [(tk "Way") [(tk "Direct") (tk "Balanced") (tk "Mostly trails")]]})
(def ^:private sport-icons {"road" :sport-bike "gravel" :gravel-bike "hike" :sport-hike "trail" :sport-run})
(def ^:private grounds [(tk "Paved") (tk "Gravel") (tk "Natural ground") (tk "Straight line") (tk "No path")])

(defn- km [m] (route/fixed (/ m 1000) (if (< m 99950) 1 0)))
(def ^:private km-text "`km`, where that name is taken." km)
(defn- climb [m] (js/Math.round m))

(defn- duration [s]
  (let [m (js/Math.round (/ s 60))]
    (if (< m 60)
      (list m [:small "min"])
      (list (quot m 60) [:small "h"] " " (.padStart (str (rem m 60)) 2 "0") [:small "min"]))))

(defn- button
  "A button with only an icon."
  [icon label action & [{:keys [off? on]}]]
  [:button {:replicant/key label :type "button" :title (t label) :aria-label (t label) :disabled (boolean off?)
            :aria-pressed (when (some? on) (str (boolean on)))
            :on {:click [action]}}
   (if (string? icon) icon (ui/nav-icon icon))])

(defn- pick
  "A question with its choices, `options` as `ui/seg`."
  [label current options action]
  [:div.route-pref [:span.route-lab label] (ui/seg current options action {:soft? true})])

;; ---------------------------------------------------------------------------
;; Draw

(defn- ground-bar [figures]
  (let [total (max 1 (reduce + (:ground figures)))]
    [:span.route-bar {:aria-hidden "true"}
     (for [[i m] (map-indexed vector (:ground figures)) :when (> (/ m total) 0.004)]
       [:i {:replicant/key i :class (str "ground-" i) :style {:width (str (* 100 (/ m total)) "%")}}])]))

(defn- peaks-line [peaks & [only-new?]]
  (when (seq peaks)
    [:span.route-peaks {:replicant/key "peaks"}
     [:b (cond (= [1 true] [(count peaks) only-new?]) (t "1 new peak")
               only-new?           (t "{0} new peaks" (count peaks))
               (= 1 (count peaks)) (t "1 peak")
               :else               (t "{0} peaks" (count peaks)))] " "
     [:span (str/join " · " (map page/peak-text peaks))]]))

(defn- off-path-notes
  "What the athlete has to know about the parts without a path."
  [{:keys [metres steepest glacier]}]
  (list
   [:div.route-unsure.route-wild {:replicant/key "wild"}
    [:b (t "No path for {0} km" (route/fixed (/ metres 1000) 1))] " "
    [:span (t "Steepest spot: {0}°. The app calculated this line from maps and terrain data. Check on site whether you can walk there."
              steepest)]]
   (when (> glacier 0)
     [:div.route-unsure.route-wild {:replicant/key "ice"}
      [:b (t "On a glacier for {0} km" (route/fixed (/ (max glacier 100) 1000) 1))] " "
      [:span (t "The line may cross crevasses. Only go there with the right equipment and experience.")]])))

(defn- numbers [{:keys [found finding? history straight?]}]
  (if-let [{:keys [distance up time_s own_time assumed] :as figures} (:figures found)]
    (let [total (max 1 (reduce + (:ground figures)))]
      [:div.route-numbers {:replicant/key "numbers" :class (when finding? "finding")}
       [:div.route-nums
        [:div [:span (t "Distance")] [:b.xl (km distance) [:small "km"]]]
        [:div [:span (t "Climbing")] [:b (climb up) [:small "m"]]]
        [:div [:span (if own_time (t "Your time") (t "About"))] [:b (duration time_s)]]]
       (ground-bar figures)
       [:div.route-keys
        (for [[i m] (map-indexed vector (:ground figures)) :when (>= (/ m total) 0.005)]
          [:span {:replicant/key i} [:i.route-dot {:class (str "ground-" i)}] (t (grounds i)) " "
           [:b (js/Math.round (* 100 (/ m total))) "%"]])]
       (when (:no_heights figures)
         [:div.route-unsure
          (t "The app couldn't load elevations along the straight line. It calculated climbing and time without those elevations.")])
       (when (> assumed 150)
         [:div.route-unsure
          (t "The map has no surface information for {0} km. Dashed lines show where the app estimates the surface from the type of road or path."
             (km assumed))])
       (when (:off_path figures) (off-path-notes (:off_path figures)))
       (when (:new figures) [:div.route-extra [:b (js/Math.round (* 100 (:new figures))) "%"] " " (t "new to you")])
       (when (seq (:peaks figures)) [:div.route-extra (peaks-line (:peaks figures))])])
    (let [started? (seq (:points (:now history)))]
      [:div.route-empty {:replicant/key "empty"}
       [:b (cond finding? (t "Finding a route…") started? (t "Now tap where you want to go.")
                 :else (t "Tap the map to set the start."))]
       [:p (if started?
             (if straight?
               (t "Each tap adds a point. A dashed purple straight line connects it to the previous point. It ignores paths, water and cliffs. No one checks whether you can walk or ride there.")
               (t "Each tap adds a point. The route follows roads and paths that suit your sport."))
             (t "You can also open a saved route or ask the app to suggest a loop."))]])))

(defn- beeline
  "Offers a straight line to the points `is`."
  [s is]
  (when (and (= "draw" (:tab s "draw")) (seq is))
    [:button.btn {:type "button" :on {:click [[:route :beeline (vec is)]]}} (t "Draw a straight line there")]))

(defn- leave-card
  "Asks whether the route may have parts without a path."
  [text]
  [:div.route-need {:replicant/key "leave" :role "status"}
   [:b text]
   [:p (t "Allow parts without a path? The app then looks for the easiest line over the terrain.")]
   [:div.route-yes-no
    [:button.btn-ink {:type "button" :on {:click [[:route :pathless nil]]}} (t "Allow")]
    [:button.btn {:type "button" :on {:click [[:route :pathless false]]}} (t "Stay on paths")]]])

(defn- off-card
  "Says when the way doesn't go where the athlete tapped."
  [s]
  (when-let [[is m] (page/off-way s)]
    (if (page/could-leave? s)
      (leave-card (if (< m 1000)
                    (t "Your point is {0} m from the nearest path." (* 10 (js/Math.round (/ m 10))))
                    (t "Your point is {0} km from the nearest path." (route/fixed (/ m 1000) 1))))
      (when-not (seq (page/blocked-parts s))
        [:div.route-need {:replicant/key "off" :role "status"}
         [:p (t "The nearest road or path for this sport is {0} km from where you tapped." (route/fixed (/ m 1000) 1))]
         (beeline s is)]))))

(defn- obstacle
  "One thing in the way, in words."
  [{:keys [why steepest periods]}]
  (case why
    "steep"   (t "steep ground, up to {0}°" (js/Math.round steepest))
    "rock"    (t "steep rock, up to {0}°" (js/Math.round steepest))
    "glacier" (t "a glacier")
    "scree"   (t "scree")
    "bush"    (t "dense bushes")
    "water"   (t "water")
    "built"   (t "buildings")
    "rail"    (t "a railway or motorway")
    "zone"    (if (seq periods) (t "a wildlife rest zone ({0})" (str/join ", " periods)) (t "a wildlife rest zone"))
    nil))

(defn- blocked-card
  "Says what is in the way where no line without a path was found, and offers to allow it."
  [{:keys [history] :as s}]
  (when-let [parts (seq (page/blocked-parts s))]
    (let [allowed (:pathless (:now history))
          whys    (mapcat :why parts)
          names   (distinct (keep obstacle whys))
          more    (route/allowing allowed whys)]
      [:div.route-need {:replicant/key "blocked" :role "status"}
       [:b (t "No suitable line found without a path")]
       [:p (case (:why (first whys))
             "offline" (t "The app couldn't load the terrain. Check your internet connection and try again.")
             "unknown" (t "There is no detailed terrain data for this area, so the app can't look for a line here.")
             "far"     (t "The next path is too far away.")
             "no-path" (t "The app found no path nearby that leads on.")
             (t "In the way: {0}." (str/join ", " names)))]
       (when (and more (not= more allowed))
         [:button.btn-ink {:type "button" :on {:click [[:route :pathless more]]}} (t "Allow this")])])))

(defn- need-card
  "Asks before roads are downloaded, and shows how far that is."
  [{:keys [need squares] :as s}]
  (when (seq need)
    (let [by      (into {} (map (juxt :square identity)) squares)
          states  (map #(by (:square %)) need)
          busy    (filter :percent states)
          failed  (some :error states)
          mb      (reduce + (keep :mb need))]
      [:div.route-need {:replicant/key "need" :role "status"}
       [:b (t "Roads and paths for this area haven't been downloaded yet")]
       (if (seq busy)
         (list [:p (t "Downloading: {0}%" (js/Math.round (/ (reduce + (map :percent busy)) (count busy))))]
               [:progress {:max 100 :value (/ (reduce + (map :percent busy)) (count busy))}])
         (list
          [:p (t "The app finds your route itself, on the computer it runs on. For that it needs this area's roads and paths from OpenStreetMap, a one-time download of {0} MB."
                 (if (pos? mb) mb "?"))]
          (when failed [:p.route-error failed])
          [:button.btn-ink {:type "button" :on {:click [[:route :download (mapv :square need)]]}}
           (if failed (t "Try again") (t "Download"))]
          (beeline s (page/blocked s))))])))

(defn- problem [{:keys [error way?] :as s}]
  (when error
    (list [:div.route-error {:replicant/key "error" :role "alert"} error (when way? (beeline s (page/blocked s)))]
          (when (and way? (= "draw" (:tab s "draw")) (page/could-leave? s))
            (leave-card (t "No path leads there."))))))

(defn- peaks-card
  "Says that the summits of this area aren't here."
  [{:keys [no-peaks?]}]
  (when no-peaks?
    [:div.route-need {:replicant/key "no-peaks" :role "status"}
     [:p (t "The peaks of this area haven't been downloaded yet.") " "
      [:a {:href "#/peaks?download=1"} (t "Choose areas on the Peaks page")]]]))

(defn- signed
  "How much more or less: \"+3.2 km\"."
  [more text unit]
  (str (if (neg? more) "−" "+") (text (abs more)) " " unit))

(defn- offer-card
  "Asks whether the route on the map over one more summit is the one to take."
  [{:keys [found] :as s}]
  (when-let [{:keys [peak] to :found} (page/offer s)]
    (let [{was-km :distance was-up :up} (:figures found) {:keys [distance up]} (:figures to)]
      [:div.route-need.route-offer {:replicant/key "offer" :role "status"}
       [:b (t "Add {0}?" (page/peak-text peak))]
       [:p (t "Your route would be {0} km ({1}) with {2} m of climbing ({3}). The dashed line shows the way over the peak."
              (km distance) (signed (- distance was-km) km "km") (climb up)
              (signed (- (climb up) (climb was-up)) str "m"))]
       [:div.route-yes-no
        [:button.btn-ink {:type "button" :on {:click [[:route :accept]]}} (t "Add")]
        [:button.btn {:type "button" :on {:click [[:route :decline]]}} (t "No thanks")]]])))

(defn- section-card
  "Leads through changing one section: two marks, then another way between them, or only what lies between them."
  [{:keys [section found history] :as s}]
  (when-let [{:keys [marks other? redo? through busy? error new]} section]
    (let [line   (page/section-line s)
          length (when line (str (km (peek (route/distances line))) " km"))
          head   (fn [text]
                   [:div.route-menu-head [:b text]
                    [:button {:type "button" :aria-label (t "Cancel") :on {:click [[:route :section]]}} "×"]])]
      [:div.route-need.route-offer {:replicant/key "section" :role "status"}
       (cond
         (empty? marks) (list (head (t "Change a section"))
                              [:p (t "Tap the route where the section starts.")])
         (nil? line)    (list (head (t "Change a section"))
                              [:p (t "Now tap the route where the section ends.")])
         (not redo?)    (list (head (t "{0} section" length))
                              [:p (t "Tap the route again to move the nearest mark.")]
                              (when (:closed (:now history))
                                [:button.link {:type "button" :on {:click [[:route :section-other]]}}
                                 (t "Select the rest of the loop")])
                              (when other?
                                [:p (t "This section includes the start of the loop, so you can only keep it. To redo it, place both marks on the same side of the start.")]))
         :else          (let [{was-km :distance was-up :up} (:figures found)
                              {:keys [distance up]} (:figures (:found new))]
                          (list (head (t "New path for this section"))
                                [:p (if (seq through)
                                      (t "Tap the map to add places in order. Use Undo to remove the last place you added.")
                                      (t "Tap the map where you want the route to go. The dashed line shows the direct path between the marks."))]
                                (when new
                                  [:p (t "Your route would be {0} km ({1}) with {2} m of climbing ({3})."
                                         (km distance) (signed (- distance was-km) km "km") (climb up)
                                         (signed (- (climb up) (climb was-up)) str "m"))]))))
       (when error [:div.route-error {:role "alert"} error])
       (cond
         (nil? line) nil
         redo?       [:button.btn-ink {:replicant/key "apply" :type "button" :disabled (or (nil? new) (boolean busy?))
                                       :on {:click [[:route :section-take]]}}
                      (if busy? (t "Finding a route…") (t "Apply"))]
         :else       [:div.route-yes-no {:replicant/key "what"}
                      (when-not other?
                        [:button.btn-ink {:type "button" :on {:click [[:route :section-redo]]}}
                         (t "Redo this section")])
                      [:button.btn {:type "button" :disabled (boolean busy?) :on {:click [[:route :section-only]]}}
                       (t "Keep only this section")]])])))

(def ^:private climb-levels [[1 (tk "Avoid climbs")] [0 (tk "Normal")] [2 (tk "Seek climbs")]])

(def ^:private yes-no [[false (tk "Avoid")] [true (tk "Allow")]])

(defn- pathless-prefs
  "The switch for parts without a path, and what they may cross."
  [{:keys [sport pathless]}]
  (when (route/on-foot? sport)
    (list
     (pick (t "Parts without a path") (boolean pathless) [[false (tk "Off")] [true (tk "On")]] [:route :wild])
     (when pathless
       (let [{:keys [slope climb glacier scree bush alpine zones]} pathless]
         [:details.route-wilds {:replicant/key "wilds"}
          [:summary (t "What these parts may cross") " " [:span.sub (t "up to {0}°" slope)]]
          (pick (t "Steepest ground") slope (mapv #(vector % (str % "°")) route/slopes) [:route :allow :slope])
          (pick (t "Rock") climb [[0 (tk "No climbing")] [1 (tk "Scrambling")] [2 (tk "Rock climbing")]]
                [:route :allow :climb])
          (pick (t "Glaciers") glacier yes-no [:route :allow :glacier])
          (pick (t "Scree") scree yes-no [:route :allow :scree])
          (pick (t "Dense bushes") bush yes-no [:route :allow :bush])
          (pick (t "Alpine paths (T4 and harder)") alpine yes-no [:route :allow :alpine])
          (pick (t "Wildlife rest zones (Switzerland)") (not zones) yes-no [:route :allow-zones])])))))

(defn- draw-tab [{:keys [history need error climbing?] :as s}]
  (let [{:keys [sport pref climbs explore]} (:now history) [label steps] (preferences sport)]
    [:div.route-tab {:replicant/key "draw"}
     (need-card s)
     (problem s)
     (when-not (or (seq need) (and error (not (:found s)))) (list (numbers s) (off-card s) (blocked-card s)))
     (peaks-card s)
     (offer-card s)
     (section-card s)
     (when (and (:found s) (not (page/offer s)) (not (:section s)))
       [:button.btn.route-peak {:replicant/key "peak" :type "button" :on {:click [[:route :peak]]}
                                :disabled (or (boolean climbing?) (not (page/current? s)))}
        (ui/nav-icon :mountain) (if climbing? (t "Looking for a peak…") (t "Add the nearest peak"))])
     (when-not (:section s)
       [:div.route-prefs
        (pick (t label) pref (map-indexed vector steps) [:route :pref])
        (pick (t "Climbing") climbs climb-levels [:route :climbs])
        (pick (t "Roads and paths you know") (boolean explore) [[false (tk "Any")] [true (tk "Prefer new ones")]]
              [:route :explore])
        (pathless-prefs (:now history))])]))

;; ---------------------------------------------------------------------------
;; Round trips and saved routes

(defn- shape
  "The route's outline, small."
  [points]
  (let [[_ lat0] (first points)
        k     (js/Math.cos (* (or lat0 0) (/ js/Math.PI 180)))
        every (max 1 (quot (count points) 80))
        xy    (mapv (fn [[lon lat]] [(* k lon) (- lat)]) (concat (take-nth every points) [(peek (vec points))]))
        xs    (map first xy) ys (map second xy)
        x0    (reduce min xs) y0 (reduce min ys)
        w     (- (reduce max xs) x0) h (- (reduce max ys) y0)
        z     (min (/ 50 (max w 1e-9)) (/ 38 (max h 1e-9)))]
    [:svg {:viewBox "0 0 56 44" :aria-hidden "true"}
     [:polyline {:points (str/join " " (for [[x y] xy]
                                         (str (route/fixed (+ (* z (- x x0)) (/ (- 56 (* w z)) 2)) 1) ","
                                              (route/fixed (+ (* z (- y y0)) (/ (- 44 (* h z)) 2)) 1))))
                 :fill "none" :stroke "currentColor" :stroke-width 2 :stroke-linejoin "round"}]]))

(defn- card
  "A route to choose. `brief`: what stays of it where the panel is folded on a phone (app.css)."
  [{:keys [points figures title brief sub more on? action]}]
  [:button.route-card {:type "button" :class (when on? "on") :aria-pressed (when (some? on?) (str on?))
                       :on {:click [action]}}
   (shape points)
   [:span [:b title] brief [:span.sub sub] more (ground-bar figures)]])

(def ^:private ways
  [(tk "North") (tk "North-east") (tk "East") (tk "South-east") (tk "South") (tk "South-west") (tk "West")
   (tk "North-west")])

(def ^:private purposes [["any" (tk "Any")] ["new" (tk "New places")] ["peaks" (tk "Peaks")]])
(def ^:private purpose-texts
  {"new"   (tk "Prefers roads and paths that aren't on your heatmap yet. The search takes a little longer.")
   "peaks" (tk "Takes in as many peaks as the length allows. The loop can be up to a quarter longer and use some paths twice.")})

(defn- loop-tab [{:keys [history km direction loops need error purpose only-new? no-peaks?] :as s}]
  (let [{:keys [sport points pref climbs]} (:now history)
        [low high _ step] (:km (route/sports sport))
        [label steps] (preferences sport)
        {:keys [shown busy? on]} loops]
    [:div.route-tab {:replicant/key "loop"}
     (pick (t "Loop goal") purpose purposes [:route :purpose])
     (when-let [text (purpose-texts purpose)] [:p.sub {:replicant/key "purpose"} (t text)])
     (when (= "peaks" purpose)
       (pick (t "Which peaks") (boolean only-new?) [[false (tk "All peaks")] [true (tk "Only new ones")]]
             [:route :only-new]))
     [:div.route-pref
      [:label.route-lab {:for "route-km"} (t "Length") [:output (get km sport) " km"]]
      [:input#route-km {:type "range" :min low :max high :step step :value (get km sport)
                        :on {:input [[:route :km :event/target-value]]}}]]
     (pick (t "Direction") (or direction "any") page/directions [:route :direction])
     [:div.route-more
      (pick (t label) pref (map-indexed vector steps) [:route :pref])
      (pick (t "Climbing") climbs climb-levels [:route :climbs])]
     [:p.sub (if (seq points)
               (t "The loop starts at the green S. Tap the map to move the start.")
               (t "Tap the map to set the start of the loop."))]
     [:button.btn-ink {:type "button" :disabled (or (empty? points) (boolean busy?)) :on {:click [[:route :suggest]]}}
      (cond busy? (t "Looking for loops…") (seq shown) (t "Suggest again") :else (t "Suggest loops"))]
     (need-card s)
     (peaks-card s)
     (problem s)
     [:div.route-cards {:aria-live "polite"}
      (for [[i {:keys [line figures peaks] d :direction}] (map-indexed vector shown)]
        [:div {:replicant/key d}
         (card {:points line :figures figures :on? (= d on) :action [:route :loop i]
                :title (t "{0} km · {1} m up" (km-text (:distance figures)) (climb (:up figures)))
                :brief [:span.route-brief (km-text (:distance figures)) " km" [:small "↑ " (climb (:up figures)) " m"]]
                :sub   (str (t (ways (mod (js/Math.round (/ d 45)) 8))) " · "
                            (t "{0}% unpaved" (let [[a b c] (:ground figures)]
                                                (js/Math.round (* 100 (/ (+ b c) (max 1 (+ a b c)))))))
                            (when-let [share (:new figures)]
                              (str " · " (t "{0}% new" (js/Math.round (* 100 share))))))
                :more  (when (= "peaks" (:purpose loops)) (peaks-line peaks (:only-new? loops)))})])
      (when (and loops (not busy?) (not need) (not error) (not no-peaks?) (< (count shown) 3))
        [:p.sub {:replicant/key "few"}
         (if (empty? shown)
           (t "We couldn't find a loop here for your chosen length and direction. Try changing the length, direction or start point.")
           (t "We couldn't find any more loops here for your chosen length and direction."))])]]))

(defn- name-form [{:keys [naming]}]
  (let [{:keys [value busy? error]} naming]
    [:div.route-name {:replicant/key "name"}
     [:label.route-lab {:for "route-name"} (t "Name")]
     [:input#route-name {:type "text" :value value :maxlength 100 :autocomplete "off"
                         :replicant/on-mount (fn [{:replicant/keys [node]}] (.focus node) (.select node))
                         :on {:input [[:route :name-text :event/target-value]] :keydown [[:route-key]]}}]
     (when error [:div.route-error {:role "alert"} error])
     [:div.route-acts
      [:button.btn-ink {:type "button" :disabled (or (boolean busy?) (str/blank? value))
                        :on {:click [[:route :name-save]]}} (t "Save")]
      [:button.btn {:type "button" :on {:click [[:route :name-stop]]}} (t "Cancel")]]]))

(defn- sent-text
  "What became of the route just sent, and what is left to do."
  [service {:keys [device queued old_left]}]
  (list
   [:div.sub {:replicant/key "sent"}
    (cond (= "coros" service) (t "Open the route in your routes in the Coros app and tap “Sync with Your Device”. It may take a few minutes to appear.")
          queued              (t "On its way to your {0}. It arrives at the next sync with Garmin Connect." (:name device))
          :else               (t "It is in Garmin Connect now. Open it there and tap “Send to Device”."))]
   (when old_left
     [:div.sub.send-warn {:replicant/key "old"}
      (if (= "coros" service)
        (t "An older copy may still be in the Coros app. Delete it there.")
        (t "The old copy stays in Garmin Connect. Delete it there."))])))

(defn- send-panel
  "A row per service for the saved route `id`."
  [{:keys [saved services sending]} id]
  (let [route (first (filter #(= id (:id %)) saved))
        {:keys [busy service error sent]} sending
        {{:keys [others] device-name :name} :device} (:garmin services)
        row   (fn [k label sent-at & more]
                (apply ui/send-row {:service k :label label :sent-at sent-at
                                    :more (when (draft/changed-since? route sent-at)
                                            (str " · " (t "changed since sent"))) :busy busy :action [:route :send k]
                                    :reason (when (:reason (get services (keyword k))) (t ui/not-connected))}
                       (concat more
                               [(when (= k service)
                                  (cond error          [:div.error {:replicant/key "error" :role "alert"} error]
                                        (:choose sent) nil
                                        sent           (sent-text k sent)))])))]
    [:div.send-panel.route-send {:replicant/key "send" :role "group" :aria-label (t "Send to device")
                                 ;; the panel scrolls: what is new in it comes into view
                                 :data-now (hash sending)
                                 :replicant/on-render (fn [{:replicant/keys [life-cycle node]}]
                                                        (when-not (= :replicant.life-cycle/unmount life-cycle)
                                                          (.scrollIntoView ^js node #js {:block "nearest"})))}
     [:div.route-menu-head [:b (:name route)]
      [:button {:type "button" :aria-label (t "Close") :disabled (boolean busy)
                :on {:click [[:route :device-off]]}} "×"]]
     (row "garmin" (if device-name (str "Garmin · " device-name) "Garmin") (:garmin_sent_at route)
          (when-let [devices (:choose sent)]
            [:div {:replicant/key "choose"}
             [:div.sub (if (seq devices)
                          (t "Which device?")
                          (t "No device in your Garmin account takes routes. “Send” puts the route into Garmin Connect only."))]
             [:div.pills (for [{:keys [id] device-name :name} devices]
                           [:button.pill {:replicant/key id :type "button" :on {:click [[:route :send "garmin" id]]}}
                            device-name])]])
          (when (and others (not busy) (not (:choose sent)))
            [:button.link {:replicant/key "other" :type "button" :on {:click [[:route :send "garmin" 0]]}}
             (t "Other device")]))
     (row "coros" "Coros" (:coros_sent_at route))]))

(def ^:private import-steps
  "What is left to do on the page of the other app."
  {"strava" (tk "GPX file saved. Strava opens in a new tab. Upload the file there and save the route.")
   "komoot" (tk "GPX file saved. Komoot opens in a new tab. Select the file there, then “Plan a route”.")})

(defn- share-panel
  "What can be done with the route on the map: a link for others, its GPX file, other apps."
  [{:keys [sharing-panel can-link? linking?] :as s}]
  (let [url (page/shared-url s) {:keys [error app]} sharing-panel busy? linking?]
    [:div.send-panel.route-share {:replicant/key "share" :role "group" :aria-label (t "Share route")
                                  :data-now (hash [sharing-panel url busy?])
                                  :replicant/on-render (fn [{:replicant/keys [life-cycle node]}]
                                                         (when-not (= :replicant.life-cycle/unmount life-cycle)
                                                           (.scrollIntoView ^js node #js {:block "nearest"})))}
     [:div.route-menu-head [:b (t "Share route")]
      [:button {:type "button" :aria-label (t "Close") :on {:click [[:route :sharing]]}} "×"]]
     (cond
       url
       [:div.route-link {:replicant/key "link"}
        [:a {:href url :target "_blank" :rel "noopener"} url]
        [:p.sub (t "Anyone with the link can see the route, including start and finish. You can stop sharing anytime.")]
        [:div.route-link-acts
         (when (page/can-share-link?)
           [:button.btn-ink {:type "button" :on {:click [[:route :share-link]]}} (t "Share link")])
         [:button {:class (if (page/can-share-link?) "btn" "btn-ink") :type "button" :on {:click [[:route :copy-link]]}}
          (t "Copy link")]]
        [:button.link {:type "button" :disabled (boolean busy?) :on {:click [[:route :unlink]]}} (t "Stop sharing")]]
       can-link?
       [:div.route-link {:replicant/key "no-link"}
        [:p.sub (t "Friends can open the link in their browser, see the map and download the GPX file. Anyone with the link sees your starting point, often your home.")]
        [:div.route-link-acts
         [:button.btn-ink {:type "button" :disabled (boolean busy?) :on {:click [[:route :link]]}}
          (if busy? (t "Creating link…") (t "Create link"))]]]
       :else
       [:p.sub {:replicant/key "cannot"}
        (t "Links require a server running the app with sharing enabled. See the server guide.")])
     (when error [:div.route-error {:replicant/key "error" :role "alert"} error])
     [:div.route-apps {:replicant/key "apps"}
      [:button.btn {:type "button" :on {:click [[:route :device nil]]}} (t "Send to device")]
      [:button.btn {:type "button" :on {:click [[:route :gpx]]}} (t "GPX file")]
      [:button.btn {:type "button" :on {:click [[:route :to-app "strava"]]}} "Strava"]
      [:button.btn {:type "button" :on {:click [[:route :to-app "komoot"]]}} "Komoot"]]
     (when app [:p.sub {:replicant/key "steps" :role "status"} (t (import-steps app))])]))

(defn- saved-tab [{:keys [saved naming sending] :as s}]
  [:div.route-tab {:replicant/key "saved"}
   (problem s)
   [:div.route-cards
    (for [{:keys [id sport figures shape shared_url] route-name :name} saved]
      (if (= id (:id naming))
        [:div {:replicant/key id} (name-form s)]
        [:div.route-row {:replicant/key id}
         (card {:points shape :figures figures :title route-name :action [:route :open id]
                :sub (str (t "{0} · {1} km · {2} m up" (t (ui/route-sports sport)) (km (:distance figures))
                             (climb (:up figures)))
                          (when shared_url (str " · " (t "Shared"))))})
         [:button {:type "button" :title (t "Rename") :aria-label (t "Rename {0}" route-name)
                   :on {:click [[:route :name id route-name]]}} (ui/nav-icon :pencil)]
         [:button {:type "button" :title (t "Send to device") :aria-label (t "Send {0} to a device" route-name)
                   :aria-expanded (str (= id (:id sending)))
                   :on {:click [[:route :device id]]}} (ui/nav-icon :send)]
         [:button {:type "button" :title (t "Delete") :aria-label (t "Delete {0}" route-name)
                   :on {:click [[:route :delete id route-name]]}} (ui/nav-icon :bin)]
         (when (= id (:id sending)) (send-panel s id))]))
    (when (and saved (empty? saved)) [:p.sub (t "No saved routes yet.")])]])

;; ---------------------------------------------------------------------------
;; The height profile

(defn- draw-profile! [^js node]
  (let [{:keys [profile here]} (.-__props node)] (route-chart/draw! node profile here)))

(defn- pointed-at
  "The sample of the profile under the pointer."
  [^js e n]
  (let [{:keys [left right]} route-chart/room
        r (.getBoundingClientRect (.-currentTarget e))
        u (/ (- (.-clientX e) (.-left r) left) (max 1 (- (.-width r) left right)))]
    (js/Math.round (* (max 0 (min 1 u)) (dec n)))))

(defn- profile-view [{:keys [found here]}]
  (when-let [{:keys [figures profile]} found]
    (let [n    (count (:h profile))
          here (when (and here (< here n)) here)
          p    {:profile profile :here here}]
      [:section.route-profile {:replicant/key "profile" :aria-label (t "Elevation profile")}
       [:div.route-profile-head
        (if here
          (let [k (nth (:kinds profile) (max 1 here)) g (js/Math.round (route/slope profile here))]
            (list [:span [:b (route/fixed (/ (* here (:step profile)) 1000) 1) " km"]]
                  [:span [:b (climb (nth (:h profile) here)) " m"]]
                  [:span [:b (when (pos? g) "+") g "%"] " " (t "slope")]
                  [:span (t (grounds (route/ground-of k))) (when (route/assumed? k) (str ", " (t "assumed")))]))
          (list [:span (t "Highest point") " " [:b (climb (:high figures)) " m"]]
                [:span (t "Descent") " " [:b (climb (:down figures)) " m"]]
                [:span (t "On main roads") " " [:b (km (:main_roads figures)) " km"]]))]
       [:svg.route-chart
        {:role "img" :aria-label (t "Elevation along the route, with the surface shown below")
         :data-version (hash p)
         :on {:pointermove (fn [e] (page/handle [:here (pointed-at e n)]))
              :pointerdown (fn [e] (page/handle [:here (pointed-at e n)]))
              :pointerleave (fn [_] (page/handle [:here nil]))}
         :replicant/on-render
         (fn [{:replicant/keys [life-cycle node]}]
           (let [^js node node]
             (if (= :replicant.life-cycle/unmount life-cycle)
               (charts/once-gone! node #(some-> (.-__ro node) .disconnect))
               (do (set! (.-__props node) p)
                   (when-not (.-__ro node) (charts/observe-resize! node #(draw-profile! node)))
                   (draw-profile! node)))))}]])))

;; ---------------------------------------------------------------------------
;; The page

(defn- swipe!
  "The handle of the panel on a phone: a tap or a swipe changes how much of it is in sight (coach.route-sheet)."
  [^js node]
  (let [from (volatile! nil) swiped? (volatile! false)]
    (.addEventListener node "pointerdown" (fn [^js e] (vreset! from (.-clientY e)) (vreset! swiped? false)
                                            (.setPointerCapture node (.-pointerId e))))
    (.addEventListener node "pointerup" (fn [^js e]
                                          (let [d (- (.-clientY e) (or @from (.-clientY e)))]
                                            (when (> (js/Math.abs d) 24)
                                              (vreset! swiped? true)
                                              (page/handle [:handle (if (pos? d) :down :up)])))))
    (.addEventListener node "click" (fn [^js e] ; its detail is 0 when it came from a key
                                      (when-not @swiped? (page/handle [:handle (if (zero? (.-detail e)) :next :tap)]))
                                      (vreset! swiped? false)))))

(defn- panel [{:keys [tab low? away? history naming sending sharing-panel loops] :as s}]
  (let [tab (or tab "draw")]
    [:section.route-panel {:class (remove nil? [tab (when low? "low") (when away? "away")
                                                (when (and naming (not (:id naming))) "naming")])
                           :aria-label (t "Route builder")}
     [:button.route-grip {:type "button" :aria-label (t "Show or hide the settings") :aria-expanded (str (not away?))
                          :replicant/on-mount (fn [{:replicant/keys [node]}] (swipe! node))} [:i]]
     (ui/seg tab [["draw" (tk "Draw")] ["loop" (tk "Suggest a loop")] ["saved" (tk "Saved")]] [:route :tab])
     (when-not (= "saved" tab)
       [:div.route-sports {:role "group" :aria-label (t "Sport")}
        (for [[id label] ui/route-sports]
          (let [on? (= id (:sport (:now history)))]
            [:button {:replicant/key id :type "button" :class (when on? "on") :aria-pressed (str on?)
                      :on {:click [[:route :sport id]]}}
             (ui/nav-icon (sport-icons id)) (t label)]))])
     (case tab "draw" (draw-tab s) "loop" (loop-tab s) "saved" (saved-tab s))
     ;; on a phone the profile is part of the sheet (app.css shows one of the two)
     (when (= "draw" tab) [:div.route-inside (profile-view s)])
     (cond
       (or (= "saved" tab) (:section s)) nil
       (and naming (not (:id naming))) (name-form s)
       (and sending (= (:id sending) (page/saved-id s))) (send-panel s (:id sending))
       (and sharing-panel (page/current? s)) (share-panel s)
       ;; folded for loops of which none is found yet: what is on the map is still the route from before
       (and low? (= "loop" tab) (:busy? loops) (empty? (:shown loops))) nil
       :else
       [:div.route-acts
        (when (page/changed-route s)
          [:button.btn-ink.route-update {:replicant/key "update" :type "button"
                                         :disabled (or (not (page/current? s)) (boolean (:updating? s)))
                                         :on {:click [[:route :update]]}} (t "Update route")])
        [:button {:replicant/key "save" :type "button" :data-save "" :class (if (page/changed-route s) "btn" "btn-ink")
                  :disabled (not (page/current? s)) :on {:click [[:route :name nil (page/title s)]]}}
         (if (draft/origin (:now history) (:saved s)) (t "Save as new") (t "Save route"))]
        (when (and (= "loop" tab) (seq (:shown loops))) ; only where the panel is folded on a phone (app.css)
          [:button.btn.route-details {:replicant/key "details" :type "button" :disabled (not (page/current? s))
                                      :on {:click [[:route :details]]}} (t "Details")])
        [:button.btn {:type "button" :disabled (not (page/current? s)) :on {:click [[:route :sharing]]}} (t "Share route")]
        [:button.btn {:type "button" :disabled (not (page/current? s)) :title (t "Send to device")
                      :aria-label (t "Send to device") :on {:click [[:route :device nil]]}} (ui/nav-icon :send)]])]))

(defn- tools [{:keys [history straight? tab section] :as s}]
  (let [{:keys [now past future]} history n (count (:points now))]
    [:div.route-tools {:role "group" :aria-label (t "Edit the route")}
     (button :undo (tk "Undo") [:route :undo] {:off? (and (empty? past) (not section))})
     (button :redo (tk "Redo") [:route :redo] {:off? (or (empty? future) (some? section))})
     (when-not (= "loop" tab)
       (button :straight (tk "Straight line instead of paths") [:route :straight] {:on straight?}))
     (when (= "draw" (or tab "draw"))
       (button :section (tk "Change a section") [:route :section]
               {:on (some? section) :off? (and (not section) (not (page/current? s)))}))
     (button :turn (tk "Reverse the route") [:route :turn] {:off? (< n 2)})
     (button :loop (tk "End route at start") [:route :close] {:off? (or (< n 2) (:closed now))})
     (button :bin (tk "Clear the route") [:route :clear] {:off? (zero? n)})]))

(defn- views [{:keys [gravel? peaks? solid? menu? found]}]
  [:div.route-views {:role "group" :aria-label (t "Map view")}
   (button :plus (tk "Zoom in") [:route :zoom 1])
   (button :minus (tk "Zoom out") [:route :zoom -1])
   (button :fit (tk "Show the whole route") [:route :fit] {:off? (not found)})
   (button :rough (tk "Show all unpaved paths") [:route :gravel] {:on gravel?})
   (button :mountain (tk "Show peaks") [:route :peaks] {:on peaks?})
   (button "3D" (tk "3D view") [:route :solid] {:on solid?})
   (button :layers (tk "Maps and roads") [:route :menu] {:on menu?})])

(defn- menu
  "Which map lies under the route, and the roads downloaded."
  [{:keys [ground squares error]} map-key]
  [:section.route-menu {:replicant/key "menu" :aria-label (t "Maps and roads")}
   [:div.route-menu-head
    [:b (t "Map")]
    [:button {:type "button" :aria-label (t "Close") :on {:click [[:route :menu]]}} "×"]]
   (ui/seg ground
           (into [["map" (tk "Roads and paths")]] (remove (comp #{"dark" "light"} first)) (heatmap/grounds map-key))
           [:route :ground] {:soft? true})
   [:b (t "Downloaded roads and paths")]
   (if (empty? squares)
     [:p.sub (t "None yet. The app shows you the download size and asks for your approval first.")]
     (for [{:keys [square mb from percent] failed :error} squares]
       [:div.route-square {:replicant/key square}
        [:span [:b square] [:span.sub (str (when mb (str mb " MB")) (when from (str " · " (ui/date-short from))))]]
        (if percent
          [:span.sub (str percent "%")]
          [:button.btn {:type "button" :on {:click [[:route :download [square]]]}} (t "Download again")])
        (when failed [:div.route-error failed])]))
   (when error [:div.route-error error])
   [:p.sub (t "Each square is 5° wide and named after its south-west corner. Roads and paths come from OpenStreetMap. Each square downloads once, after you approve the download size. If roads or paths change, download the square again to update it. BRouter finds your route on the computer running the app. Your route leaves the app only if you share it or send it to a device.")]])

(defn- last-start
  "Where the newest activity with GPS began, [lon lat]."
  [items]
  (when-let [segment (->> items (filter (comp seq :track)) (sort-by :date) last :track first)]
    (let [[lat lon] (first (track/decode segment))] (when lat [lon lat]))))

(def ^:private last-start-once (memoize last-start))

(defn- known-lines
  "The heatmap's tracks as [lon lat] lines, without virtual rides, as the server counts what is known."
  [items]
  (vec (for [{:keys [track sport]} items :when (sport/real-place? sport) segment track]
         (mapv (fn [[lat lon]] [lon lat]) (track/decode segment)))))

(defonce ^:private known (atom nil)) ; [items lines] of the last time: decoding years of tracks takes a moment

(defn- known-lines-once [items]
  (second (if (identical? items (first @known)) @known (reset! known [items (known-lines items)]))))

(defn view [{:keys [data routes]}]
  (let [{:keys [history live found here note menu? gravel? peaks? solid? straight? ground fit zoom low? tab purpose
                section]
         :as s}
        (or routes page/first-state)
        map-key (not-empty (:tracestrack (get data heatmap/map-keys-url)))
        points  (:points (:profile found))]
    [:div.heat-base.route-base {:class (remove nil? [(when found "has-route") (when low? "low")])}
     (route-map/view {:draft (:now history) :line (:line found)
                      :vias (when (or live (= (:points (:question found)) (:points (:now history)))) (:vias found))
                      :here (when (and here (< here (count points))) (nth (:line found) (nth points here)))
                      :theme (.. js/document -documentElement -dataset -theme)
                      :ground ground :map-key map-key :gravel? (boolean gravel?) :solid? (boolean solid?)
                      :peaks? (boolean peaks?) :loop? (= "loop" tab)
                      :offer (if-let [new (:new section)]
                               {:line (:line (:found new))}
                               (when-let [{:keys [at peak found]} (when (= "draw" tab) (page/offer s))]
                                 {:line (:line found) :at at :label (page/peak-text peak)}))
                      :section (when section
                                 {:line (page/section-line s) :redo? (boolean (:redo? section))
                                  :marks (mapv #(section/place-of (:line found) %) (:marks section))
                                  :through (mapv #(vec (take 2 %)) (:through section))})
                      :straight? (boolean straight?)
                      :known (when (if (= "loop" tab) (= "new" purpose) (:explore (:now history)))
                               (some-> (get data heatmap/url) known-lines-once))
                      :start (last-start-once (get data heatmap/url)) :fit fit :zoom zoom
                      :act page/handle})
     (ui/map-sides "#/map/routes")
     (panel s)
     (tools s)
     (views s)
     (when menu? (menu s map-key))
     [:div.route-outside (profile-view s)]
     (when note [:div.route-note {:replicant/key "note" :role "status"} note])]))
