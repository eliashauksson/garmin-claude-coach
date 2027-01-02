(ns coach.route-page
  "What the route builder does (its page: coach.views.routes, its map: coach.route-map): the route being drawn with undo
  and redo (coach.route-draft), the way through it from the server, round trips, saved routes, sending them to a device,
  downloading roads.
  All of it is under [:routes] in the app's state. The route being drawn is kept in the browser, so it survives a
  reload."
  (:require [cljs.reader :as reader]
            [clojure.string :as str]
            [coach.files :as files]
            [coach.i18n :refer [t tk]]
            [coach.route :as route]
            [coach.route-draft :as draft]
            [coach.route-picture :as route-picture]
            [coach.route-section :as section]
            [coach.route-sheet :as sheet]
            [coach.ui :as ui]))

(def url "/api/routes")
(def ^:private storage-key "route-draft")
(def ^:private at-once "Round trips asked for at the same time: as many as the engine works on." 2)

(defonce ^:private state (atom (atom {}))) ; the app's state, from `install!`

(defn- now "The builder's state." [] (:routes @@state))
(declare off-road)
(defn- set-now! [f & args] (swap! @state update :routes #(sheet/brought-back % (apply f % args) off-road)))

(defn- phone? [] (.-matches (js/matchMedia "(max-width: 760px)")))

(defn- stored []
  (try (let [h (reader/read-string (.getItem js/localStorage storage-key))]
         (when (and (map? (:now h)) (route/sports (:sport (:now h))) (vector? (:points (:now h))))
           (reduce (fn [h k] (update h k #(mapv draft/renewed %))) (update h :now draft/renewed) [:past :future])))
       (catch :default _ nil)))

(def ^:private allowed-key "route-pathless")

(defn- allowed-before
  "What parts without a path could cross the last time the athlete used them, on this browser."
  []
  (merge route/allowed-at-first
         (try (let [a (reader/read-string (.getItem js/localStorage allowed-key))]
                (when (map? a) (select-keys a (keys route/allowed-at-first))))
              (catch :default _ nil))))

(defn- keep-allowed! [allowed]
  (try (.setItem js/localStorage allowed-key (pr-str allowed)) (catch :default _ nil)))

(defn- keep! []
  ;; a full or forbidden storage only costs the reload
  (try (.setItem js/localStorage storage-key (pr-str (update (:history (now)) :past #(vec (take-last 20 %)))))
       (catch :default _ nil)))

(def first-state
  {:history draft/fresh :tab "draw" :purpose "any" :ground "map" :fit 0 :zoom 0
   :km (update-vals route/sports #(nth (:km %) 2))})

;; ---------------------------------------------------------------------------
;; Talking to the server

(defn- send!
  "A promise of the answer; what went wrong is an error with the server's own words."
  [method path body]
  (-> (js/fetch (str url path) #js {:method method :headers #js {"Content-Type" "application/json"}
                                    :body (when body (js/JSON.stringify (clj->js body)))})
      (.catch (fn [_] (throw (doto (js/Error. (t "The app can't be reached.")) (aset "offline" true)))))
      (.then (fn [res]
               (-> (.json res)
                   (.catch (fn [_] #js {:error (str "HTTP " (.-status res))}))
                   (.then #(if (.-ok res)
                             (js->clj % :keywordize-keys true)
                             (throw (doto (js/Error. (.-error %)) (aset "kind" (.-kind %)))))))))))

(defonce ^:private note-timer (atom nil))

(defn- note!
  "A short message over the map."
  [text]
  (js/clearTimeout @note-timer)
  (set-now! assoc :note text)
  (reset! note-timer (js/setTimeout #(set-now! dissoc :note) 4000)))


(defonce ^:private asking (atom {})) ; {:busy? :next}: one at a time, and of those that came meanwhile only the newest

(defn- answered [d {:keys [line need blocked] :as answer}]
  (cond
    need       {:need need}
    (not line) {:blocked {:for (draft/question d) :parts blocked} :found nil}
    :else
    {:blocked (when (seq blocked) {:for (draft/question d) :parts blocked})
     :found (assoc (select-keys answer [:line :vias :figures])
                   :question (draft/question d) :profile (route/profile line))}))

(defn- ask!
  "The way through `d`. While a point is dragged (`:live?`) what fails is left out: the line stays as it was."
  [{:keys [d live?] :as job}]
  (if (:busy? @asking)
    (swap! asking assoc :next job)
    (let [done (fn [r]
                 (let [{next-job :next} @asking]
                   (reset! asking {})
                   ;; the way of a route that has been cleared or changed since isn't shown, that on the way there is
                   (when (or (and live? (:live (now))) (= (draft/question d) (draft/question (:now (:history (now))))))
                     (set-now! #(cond-> (-> % (dissoc :need :error :way?) (merge r) (assoc :finding? (some? next-job)))
                                  (:found r) (assoc :worked (:question (:found r)))
                                  ;; the drawing of last time: now that its way is known, show all of it
                                  (and (:found r) (:fit-first? %)) (-> (dissoc :fit-first?) (update :fit inc)))))
                   (if next-job (ask! next-job) (set-now! assoc :finding? false))))]
      (reset! asking {:busy? true})
      (set-now! assoc :finding? true)
      (-> (send! "POST" "/find" (draft/question d))
          (.then #(done (answered d %)))
          (.catch #(done (when-not live? {:error (.-message %) :way? (some? (aget % "kind")) :found nil})))))))

(defn- find-way! []
  (let [{:keys [history found]} (now) d (:now history)]
    (keep!)
    (cond
      (< (count (:points d)) 2)              (do (swap! asking dissoc :next)
                                                 (set-now! dissoc :found :need :error :blocked))
      (= (draft/question d) (:question found))     (set-now! dissoc :need :error)
      :else                                  (ask! {:d d}))))

;; ---------------------------------------------------------------------------
;; Drawing

(defn peak-text "A summit's name and height." [{:keys [ele] peak-name :name}]
  (str/join ", " (remove nil? [peak-name (when ele (str ele " m"))])))

(defn- step!
  "Another state of the drawing: `f` of the history. Suggested loops, also those still looked for, belong to the
  drawing they were asked for: picking one of them would throw away what was drawn since."
  [f & args]
  (set-now! #(-> % (dissoc :live :here :fit-first? :loops :again :no-peaks? :offer :section)
                 (update :history (fn [h] (apply f h args)))))
  (find-way!))

(defn- change! [f]
  (let [full? (> (count (:points (f (:now (:history (now)))))) draft/max-points)]
    (step! draft/change f)
    (when full? (note! (t "A route can have at most {0} points." draft/max-points)))))

(defn- live! [d]
  (set-now! assoc :live d)
  (when (and (> (count (:points d)) 1) (route/follows-finger? (:figures (:found (now)))))
    (ask! {:d d :live? true})))

(defn- bend! [f]
  (change! f)
  (note! (t "Point added on the line. Drag it to change the route.")))

(defn- drop-loops! [] (set-now! dissoc :loops))

(defn- tap!
  "A tap on the map: the next point, or where the suggested loops start."
  [p]
  (if (= "loop" (:tab (now)))
    (do (drop-loops!) (change! #(assoc (draft/clear %) :points [p])))
    (change! #(draft/add-point % (cond-> p (and (:straight? (now)) (seq (:points %))) (conj true))))))

(declare redo-section!)

(defn- straight! []
  (set-now! update :straight? not)
  (when (:redo? (:section (now))) (redo-section!))
  (note! (if (:straight? (now))
           (t "A dashed purple straight line will connect the next points. It ignores paths, water and cliffs.")
           (t "The next points follow roads and paths again."))))

(defn blocked
  "The points whose way couldn't be found or needs a download: those not in the last way that worked."
  [{:keys [history worked]}]
  (draft/new-legs (:now history) worked))

(defn current?
  "Whether the way on the map is the one through the points as they are now."
  [{:keys [found history]}]
  (and (some? found) (= (:question found) (draft/question (:now history)))))

(defn- redrafted
  "The state with `f` of the draft on the map, which doesn't change its way."
  [s f & args]
  (let [new (apply update-in s [:history :now] f args)]
    (cond-> new (current? s) (assoc-in [:found :question] (draft/question (:now (:history new)))))))

(defn could-leave?
  "Whether the athlete can still be asked to allow parts without a path in this route."
  [{:keys [history]}]
  (let [{:keys [sport pathless]} (:now history)] (and (route/on-foot? sport) (nil? pathless))))

(defn blocked-parts
  "What was in the way of parts without a path in the route as it is now: [{:place :why}]."
  [{:keys [history] b :blocked}]
  (when (= (:for b) (draft/question (:now history))) (:parts b)))

(defn off-way
  "[points metres]: the furthest a point is from the way, and which points a straight line leads there over. On foot
  that is asked about much sooner, as long as the app may offer a way without a path."
  [{:keys [history found loops] :as s}]
  (let [{:keys [line vias question]} found {:keys [points closed]} (:now history)]
    (when (and line (not loops) (= (:points question) points))
      (when-let [[i m] (route/off-the-way points line vias (if (could-leave? s) route/far-off-m route/far-m))]
        [[(if (and (zero? i) (not closed)) 1 i)] m]))))

(defn- off-road "The point `off-way` is about, or nil." [s]
  (when-let [[is] (off-way s)] (nth (:points (:now (:history s))) (peek is))))

(defn- beeline! [is]
  (set-now! assoc :straight? true)
  (change! #(reduce (fn [d i] (draft/straighten d i true)) % is)))

(defn- add-peak!
  "Looks for the nearest summit beside the way and shows the route over it (`:offer`), for the athlete to accept."
  []
  (let [d     (:now (:history (now)))
        same? #(= (draft/question d) (draft/question (:now (:history (now)))))]
    (set-now! #(-> % (dissoc :error :no-peaks? :offer) (assoc :climbing? true)))
    (-> (send! "POST" "/peak" (draft/question d))
        (.then (fn [{:keys [points peak] :as answer}]
                 (if (and peak (same?))
                   (let [longer (assoc d :points points)]
                     (-> (send! "POST" "/find" (draft/question longer))
                         (.then #(merge answer (answered longer %)))))
                   answer)))
        (.then (fn [{:keys [need no_peaks points peak found]}]
                 (set-now! dissoc :climbing?)
                 (when (same?)
                   (cond need     (set-now! assoc :need need)
                         no_peaks (set-now! assoc :no-peaks? true)
                         peak     (when (= "draw" (:tab (now)))
                                    (set-now! #(-> % (assoc :offer {:for (draft/question d) :points points :peak peak
                                                                    :at (draft/added (:points d) points) :found found}
                                                            ;; on a phone the map is what there is to see
                                                            :low? (or (:low? %) (phone?)))
                                                   (update :fit inc))))
                         :else    (note! (t "There is no other peak with a way up near your route."))))))
        (.catch (fn [e]
                  (set-now! dissoc :climbing?)
                  (when (same?) (set-now! assoc :error (.-message e))))))))

(defn offer
  "The route over one more summit the athlete is asked about, while it is for the route as it is now."
  [{:keys [history] o :offer}]
  (when (= (:for o) (draft/question (:now history))) o))

(defn- accept! "The summit's route becomes the athlete's." []
  (when-let [{:keys [points peak found]} (offer (now))]
    (set-now! assoc :found found :worked (:question found)) ; its way is known already
    (change! #(assoc % :points points))
    (set-now! update :fit inc)
    (note! (t "Added: {0}" (peak-text peak)))))

;; ---------------------------------------------------------------------------
;; One section of the route (coach.route-section): {:marks [metres …] :other? :redo? :through [points] :busy? :error
;; :new (the answer)}, for the way on the map

(defn section-line
  "The line of the section between the two marks, or nil while there aren't two."
  [{:keys [section found history]}]
  (let [{:keys [marks other?]} section]
    (when (= 2 (count marks))
      (some-> (apply section/place (:line found) marks) (section/part (and other? (:closed (:now history))))))))

(defn- sectioning! []
  (set-now! #(if (:section %)
               (dissoc % :section :need)
               ;; on a phone the map is what there is to work on
               (-> % (dissoc :offer :here :sending :sharing-panel :naming :need)
                   ;; a name for the way as it is, to find it again when the change is undone
                   (redrafted draft/named (str (random-uuid)))
                   (assoc :section {:marks []} :low? (or (:low? %) (phone?)))))))

(defn- ask-section!
  "Has the server change the section, and gives `then` its answer: {:found :points :closed :edit}. Roads it needs are
  offered (`:need`), and then there is nothing to apply."
  [more then]
  (let [{:keys [found history section]} (now)
        d     (:now history)
        run   (random-uuid)
        same? #(= run (:run (:section (now))))]
    (set-now! #(-> % (dissoc :need) (update :section dissoc :error) (update :section assoc :run run :busy? true)))
    (-> (send! "POST" "/section" (merge (draft/question d)
                                        {:line (:line found) :marks (:marks section)
                                         :no_heights (boolean (:no_heights (:figures found)))}
                                        more))
        (.then (fn [{:keys [need] :as answer}]
                 (when (same?)
                   (set-now! assoc-in [:section :busy?] false)
                   (if need
                     (set-now! #(-> % (assoc :need need :again :section) (update :section dissoc :new)))
                     (let [new (select-keys answer [:points :closed :edit])]
                       (then (merge new (answered (merge d new) answer))))))))
        (.catch (fn [e] (when (same?) (set-now! update :section assoc :busy? false :new nil :error (.-message e))))))))

(defn- take-section!
  "What came of a section becomes the route."
  [{:keys [found] :as new}]
  (set-now! assoc :found found :worked (:question found)) ; its way is known already
  (change! #(merge % (select-keys new [:points :closed :edit]))))

(defn- redo-section!
  "Looks for the way through the places tapped so far; without any, the direct one."
  []
  (let [{:keys [section straight?]} (now)]
    (ask-section! {:through (:through section) :straight (boolean straight?)}
                  (fn [new] (set-now! assoc-in [:section :new] new)))))

(defn- section-tap!
  "A tap while a section is changed: a mark on the route, or the next place the new way goes through."
  [p on-line?]
  (let [{:keys [section found straight?]} (now) {:keys [marks redo?]} section]
    (cond
      redo?          (do (set-now! update-in [:section :through] (fnil conj []) (cond-> p straight? (conj true)))
                         (redo-section!))
      (not on-line?) (note! (t "Tap on the route itself."))
      :else          (let [new (section/marked marks (section/along (:line found) p))]
                       (if (or (< (count new) 2) (apply section/place (:line found) new))
                         (set-now! assoc :section {:marks new :other? (:other? section)})
                         (note! (t "The two places are too close together.")))))))

(defn- section-back!
  "Undo while a section is changed: the last place tapped, the last mark, or out of it."
  []
  (let [{:keys [marks redo? through]} (:section (now))]
    (cond (seq through) (do (set-now! update-in [:section :through] pop) (redo-section!))
          redo?         (set-now! #(-> % (dissoc :need) (assoc :section {:marks marks})))
          (seq marks)   (set-now! assoc :section {:marks (pop marks)})
          :else         (set-now! dissoc :section :need))))

;; ---------------------------------------------------------------------------
;; Parts without a path

(defn- pathless!
  "Allows parts without a path in this route, what they may cross being `allowed` (nil: as the last time), or with false
  none."
  [allowed]
  (let [allowed (if (nil? allowed) (allowed-before) allowed)]
    (when allowed (keep-allowed! allowed))
    (change! #(assoc % :pathless allowed))))

(defn- sport! [id]
  (drop-loops!)
  (change! #(assoc % :sport id :pref 1)))

;; ---------------------------------------------------------------------------
;; Round trips

(def directions
  [["any" (tk "Any")] ["0" (tk "North")] ["90" (tk "East")] ["180" (tk "South")] ["270" (tk "West")]])

(defn- wish!
  "Another wish for the loops: those suggested, or still looked for, are for the last one."
  [f & args]
  (set-now! #(apply f (dissoc % :loops :no-peaks?) args)))

(defn- show-loop! [i]
  (let [{:keys [loops]} (now) {:keys [base shown]} loops
        {:keys [figures] :as l} (nth shown i)
        d (merge (dissoc (:now base) :as :edit :pathless)
                 {:name nil :closed true :explore (boolean (:explore l)) :points (:points l)})]
    (set-now! #(-> % (dissoc :need :error :here :live)
                   (assoc :history (draft/change base (constantly d)) :found (:found (answered d l)) :worked d
                          :loops (assoc loops :on (:direction l)))
                   (update :fit inc)))
    (keep!)
    figures))

(defn- pick-loop!
  "The athlete's choice stays in the list, whatever is still found."
  [i]
  (set-now! assoc-in [:loops :picked?] true)
  (show-loop! i))

(defn- with-loop
  "The suggestions with one more loop found: the best three, and the one the athlete picked."
  [{:keys [found on picked? purpose climbs] :as l} new]
  (let [found  (cond-> found new (conj new))
        best   (route/pick-loops found purpose climbs)
        chosen (when picked? (first (filter #(= on (:direction %)) found)))]
    (assoc l :found found
           :shown (if (or (nil? chosen) (some #(= on (:direction %)) best)) best (conj (vec (take 2 best)) chosen)))))

(defn- suggest! []
  (let [{:keys [history km direction purpose only-new?]} (now)
        {:keys [points sport pref climbs]} (:now history)
        run  (random-uuid)
        same? #(sheet/searching? (now) run)
        ask  (fn ask [left]
               (when (same?)
                 (if-let [[d & more] (seq left)]
                   (-> (send! "POST" "/loop" {:sport sport :pref pref :climbs climbs :start (first points)
                                              :km (get km sport) :direction d
                                              :purpose purpose :only_new (boolean only-new?)})
                       (.then (fn [{:keys [need loop no_peaks]}]
                                (when (same?)
                                  (cond
                                    need     (set-now! sheet/search-over {:need need :again :loops})
                                    no_peaks (set-now! sheet/search-over {:no-peaks? true})
                                    :else
                                    (do
                                      (set-now! update :loops with-loop
                                                (when loop
                                                  (-> (merge loop (:figures loop) {:direction d})
                                                      (update :peaks route/wanted-peaks only-new?))))
                                      (let [{:keys [shown on]} (:loops (now))]
                                        ;; the one on the map is always one of the list
                                        (when (and (seq shown) (not-any? #(= on (:direction %)) shown)) (show-loop! 0)))
                                      (ask more))))))
                       (.catch (fn [e] (when (same?) (set-now! sheet/search-over {:error (.-message e)})))))
                   ;; the last of those under way ends it
                   (set-now! (fn [s]
                               (let [open (dec (:open (:loops s)))]
                                 (cond-> (update s :loops assoc :open open :busy? (pos? open))
                                   ;; the list has grown over the map since the first was shown
                                   (zero? open) (update :fit inc))))))))
        all  (route/towards (when-not (= "any" (or direction "any")) (js/parseInt direction 10)))]
    (set-now! #(-> % (dissoc :need :error :no-peaks?)
                   (assoc :low? (phone?)
                          :loops {:run run :purpose purpose :only-new? only-new? :climbs climbs
                                  :base history :found [] :shown []
                                  :busy? true :open at-once})))
    ;; every second one each, so that the first two lead to different sides
    (doseq [i (range at-once)] (ask (take-nth at-once (drop i all))))))

;; ---------------------------------------------------------------------------
;; The roads

(defn- load-squares! []
  (-> (send! "GET" "/squares" nil)
      (.then (fn [squares]
               (set-now! assoc :squares squares)
               (let [need (map :square (:need (now)))
                     by   (into {} (map (juxt :square identity)) squares)]
                 (cond
                   (some :percent squares) (do (set-now! assoc :loading? true) (js/setTimeout load-squares! 1500))
                   ;; what the route waited for is here
                   (and (seq need) (every? #(and (:from (by %)) (not (:error (by %)))) need))
                   (let [{:keys [again section]} (now)]
                     (set-now! dissoc :need :again :loading?)
                     (cond (= :loops again)                      (suggest!)
                           (and (= :section again) section)      (redo-section!)
                           :else                                 (find-way!)))
                   ;; roads loaded again: the way on the map may be another one now
                   (:loading? (now))
                   (do (set-now! #(cond-> (dissoc % :loading?) (:found %) (update :found dissoc :question)))
                       (find-way!))))))
      (.catch #(set-now! assoc :error (.-message %)))))

(defn- download! [squares]
  (-> (send! "POST" "/squares" {:squares squares})
      (.then (fn [_] (load-squares!)))
      (.catch #(set-now! assoc :error (.-message %)))))

;; ---------------------------------------------------------------------------
;; Saved routes

(defn title
  "A name to propose: \"Gravel, 35 km\"."
  [{:keys [history found]}]
  (or (:name (:now history))
      (str (t (get ui/route-sports (:sport (:now history)))) ", "
           (js/Math.round (/ (get-in found [:figures :distance] 0) 1000)) " km")))

(defn saved-id "The saved route that is the one on the map, or nil." [{:keys [history saved found]}]
  (draft/saved-id (:now history) found saved))

(defn- to-save
  "What the server gets to save or update the route: the line on the map too, so that it is this one that is saved."
  [{:keys [history found] :as s}]
  (cond-> (draft/question (:now history))
    (current? s) (assoc :line (:line found) :no_heights (boolean (:no_heights (:figures found))))))

(defn- now-saved
  "The state after the draft `d` was saved as the route `id`."
  [{:keys [saved] :as s} d id]
  (if-let [r (first (filter #(= id (:id %)) saved))] (redrafted s draft/once-saved d r) s))

(defn- save-name! []
  (let [{:keys [naming history] :as s} (now) {:keys [id value then]} naming d (:now history)]
    (set-now! assoc-in [:naming :busy?] true)
    (-> (if id
          (send! "PATCH" (str "/saved/" id) {:name value})
          ;; the map shows from now on what was saved
          (-> (send! "POST" "" (assoc (to-save s) :name value))
              (.then (fn [answer]
                       (-> (send! "GET" (str "/saved/" (:id answer)) nil)
                           (.then #(assoc answer :found (:found (answered d %))))
                           (.catch (constantly answer)))))))
        (.then (fn [{:keys [routes found] new-id :id}]
                 (set-now! #(cond-> (assoc % :saved routes :naming nil)
                              (and found (= (draft/question d) (draft/question (:now (:history %)))))
                              (assoc :found found)
                              (nil? then)       (assoc :tab "saved")
                              (= :send then)    (assoc :sending {:id new-id})
                              (= :share then)   (assoc :sharing-panel {})
                              (not id)          (now-saved d new-id)))
                 (keep!)
                 (note! (t "Saved."))))
        (.catch (fn [e] (set-now! update :naming assoc :busy? false :error (.-message e)))))))

(defn changed-route
  "The saved route the one on the map was opened from and no longer is, or nil."
  [{:keys [history saved] :as s}]
  (when-not (saved-id s) (draft/origin (:now history) saved)))

(defn- update!
  "Puts the route on the map in the place of the saved one it was opened from. A link keeps its address and gets new
  pictures."
  []
  (let [{:keys [history found] :as s} (now) {:keys [id]} (changed-route s)]
    (set-now! assoc :updating? true)
    (-> (send! "PUT" (str "/saved/" id) (to-save s))
        (.then (fn [{:keys [routes]}]
                 (set-now! #(now-saved (assoc % :saved routes) (:now history) id))
                 (keep!)
                 (note! (t "Route updated."))
                 (when-let [{:keys [changed_at]} (first (filter #(and (= id (:id %)) (:shared_url %)) routes))]
                   (-> (route-picture/make (:line found) (:figures found))
                       ;; not as a new link: the athlete may have ended it meanwhile
                       (.then #(send! "PUT" (str "/saved/" id "/share") (assoc % :changed_at changed_at)))
                       ;; the link shows the new way without them, too
                       (.catch #(js/console.warn "No new pictures for the link:" (.-message %)))))))
        (.catch #(note! (.-message %)))
        (.finally #(set-now! assoc :updating? false)))))

(defn- open! [id]
  (-> (send! "GET" (str "/saved/" id) nil)
      (.then (fn [r]
               (let [d (cond-> (select-keys r [:name :sport :pref :climbs :explore :closed :points])
                         (:pathless r) (assoc :pathless (:pathless r)))
                     d (draft/as-saved d r)]
                 (set-now! #(-> % (dissoc :loops :need :error :here :live :sending :sharing-panel :section)
                                (update :history draft/change (constantly d))
                                (assoc :found (:found (answered d r)) :worked d :tab "draw" :low? (phone?))
                                ;; another tab may have changed it since the list came
                                (update :saved (fn [rs] (mapv (fn [{i :id :as old}]
                                                                (cond-> old (= i id) (merge (dissoc r :line :vias))))
                                                              rs)))
                                (update :fit inc)))
                 (keep!))))
      (.catch #(note! (.-message %)))))

(defn- delete! [id route-name]
  (when (js/confirm (t "Delete the route “{0}”?" route-name))
    (-> (send! "DELETE" (str "/saved/" id) nil)
        (.then #(set-now! assoc :saved (:routes %)))
        (.catch #(note! (.-message %))))))

(defn- gpx! "Saves the route on the map as a GPX file." []
  (let [{:keys [found] :as s} (now)
        route-name (title s)
        file-name  (str (str/trim (str/replace route-name #"[\\/:*?\"<>|\u0000-\u001f]+" "-")) ".gpx")]
    (files/save! (js/File. #js [(route/gpx route-name (:line found))] file-name #js {:type "application/gpx+xml"}))))

;; ---------------------------------------------------------------------------
;; Sharing: a link for everybody who gets it, the GPX file, and other apps' import pages

(def import-pages
  "Where other apps take a GPX file. Neither lets an app add a route by itself (looked up 2026-12-30)."
  {"strava" "https://www.strava.com/maps/create" "komoot" "https://www.komoot.com/upload"})

(defn shared-url "The link of the route on the map, or nil." [{:keys [saved] :as s}]
  (when-let [id (saved-id s)] (:shared_url (first (filter #(= id (:id %)) saved)))))

(defn- panel! [& kvs] (set-now! update :sharing-panel (fn [p] (when p (apply assoc p kvs)))))

(defn- sharing! []
  (set-now! #(if (:sharing-panel %)
               (dissoc % :sharing-panel)
               (-> (sheet/chosen %) (dissoc :sending) (assoc :sharing-panel {})))))

(defn- linking!
  "Runs `f`, a promise that makes or ends a link and gives the new list of routes. Closing the panel doesn't forget
  that it runs: a second one meanwhile could bring back a link just ended."
  [f]
  (when-not (:linking? (now))
    (set-now! assoc :linking? true)
    (panel! :error nil)
    (-> (f)
        (.then (fn [{:keys [routes]}] (set-now! assoc :saved routes)))
        (.catch #(panel! :error (.-message %)))
        (.finally #(set-now! assoc :linking? false)))))

(defn- link!
  "Makes the link of the route on the map, which is saved first. A route without pictures is shared too."
  []
  (let [{:keys [found] :as s} (now) id (saved-id s)]
    (if (nil? id)
      (set-now! assoc :naming {:id nil :value (title s) :then :share})
      (linking! #(-> (route-picture/make (:line found) (:figures found))
                     (.then (fn [pictures] (send! "POST" (str "/saved/" id "/share") pictures))))))))

(defn- unlink! []
  (when-let [id (saved-id (now))]
    (when (js/confirm (t "Stop sharing? The link you sent will stop working."))
      (linking! #(send! "DELETE" (str "/saved/" id "/share") nil)))))

(defn can-share-link? "Whether this browser has a share sheet." [] (some? (.-share js/navigator)))

(defn- copy! []
  (-> (js/Promise. (fn [ok] (ok (.writeText js/navigator.clipboard (shared-url (now))))))
      (.then #(note! (t "Link copied.")))
      ;; the address stands in the panel, to be marked by hand
      (.catch #(note! (t "Your browser blocked copying. Select the link and copy it yourself.")))))

(defn- share-link! []
  (let [s (now)]
    (-> (.share js/navigator #js {:title (title s) :url (shared-url s)})
        (.catch (fn [^js e] (when-not (#{"AbortError" "InvalidStateError"} (.-name e)) (copy!)))))))

(defn- to-app!
  "Saves the GPX file and opens the app's page that takes it."
  [app]
  (js/window.open (import-pages app) "_blank" "noopener")
  (gpx!)
  (panel! :app app))

;; ---------------------------------------------------------------------------
;; Sending to a device

(defn- device!
  "Opens or closes the panel for the devices: of the saved route `id`, or of the one on the map, which is saved first."
  [id]
  (let [{:keys [sending] :as s} (now)
        id (or id (saved-id s))]
    (cond
      (nil? id)            (set-now! #(assoc (sheet/chosen %) :naming {:id nil :value (title s) :then :send}))
      (= id (:id sending)) (when-not (:busy sending) (set-now! dissoc :sending))
      (:busy sending)      nil
      :else                (set-now! #(-> % (dissoc :sharing-panel) (assoc :sending {:id id}))))))

(defn- send-to!
  "Sends the route of the open panel to \"garmin\" or \"coros\". Garmin's `device`: 0 asks for the list, nil takes the
  one the page shows, which another tab may have changed since."
  [service device]
  (let [{:keys [sending services]} (now)
        id     (:id sending)
        device (draft/device-for service device services)
        same? #(= id (:id (:sending (now))))]
    (set-now! assoc :sending {:id id :busy service})
    (-> (send! "POST" (str "/saved/" id "/send/" service) (when device {:device device}))
        (.then (fn [{:keys [sent routes services]}]
                 (set-now! assoc :saved routes :services services)
                 (when (same?) (set-now! assoc :sending {:id id :service service :sent sent}))))
        (.catch (fn [e] (when (same?) (set-now! assoc :sending
                                                  {:id id :service service
                                                   :error (if (aget e "offline")
                                                            (t "The app can't be reached. The route may already be sent. Check Garmin Connect or the Coros app before sending it again.")
                                                            (.-message e))})))))))

;; ---------------------------------------------------------------------------

(def ^:private operations
  {:tap       tap!
   :change    change!
   :bend      bend!
   :live      live!
   :undo      #(if (:section (now)) (section-back!) (step! draft/undo))
   :redo      #(step! draft/redo)
   :turn      #(change! draft/turn-around)
   :close     (fn [] (let [straight? (boolean (:straight? (now)))] (change! #(draft/close % straight?))))
   :straight  straight!
   :beeline   beeline!
   :clear     #(do (drop-loops!) (change! draft/clear))
   :section   sectioning!
   :section-tap section-tap!
   :section-other #(set-now! update-in [:section :other?] not)
   :section-redo (fn [] (set-now! assoc-in [:section :redo?] true) (redo-section!))
   :section-only #(ask-section! {:only true :other (boolean (:other? (:section (now))))}
                                  (fn [new] (take-section! new) (set-now! update :fit inc)))
   :section-take #(take-section! (:new (:section (now))))
   :update    update!
   :sport     sport!
   :pref      (fn [v] (change! #(assoc % :pref v)))
   :climbs    (fn [v] (change! #(assoc % :climbs v)))
   :explore   (fn [v] (change! #(assoc % :explore v)))
   :pathless  pathless!
   :wild      (fn [on?] (pathless! (if on? nil false)))
   :allow-zones (fn [v] (pathless! (assoc (:pathless (:now (:history (now)))) :zones (not v))))
   :allow     (fn [k v] (pathless! (assoc (:pathless (:now (:history (now)))) k v)))
   :purpose   (fn [v] (wish! assoc :purpose v))
   :only-new  (fn [v] (wish! assoc :only-new? v))
   :peak      add-peak!
   :accept    accept!
   :decline   #(set-now! (fn [s] (-> (dissoc s :offer) (update :fit inc))))
   :tab       (fn [v] (set-now! #(cond-> (assoc % :tab v :naming nil :low? false)
                                   (not (:busy (:sending %))) (dissoc :sending)
                                   (:section %) (dissoc :need) ; for the section's new way
                                   true (dissoc :sharing-panel :offer :section))))
   :handle    (fn [gesture] (set-now! sheet/moved gesture))
   :km        (fn [v] (wish! #(assoc-in % [:km (:sport (:now (:history %)))] (js/parseInt v 10))))
   :direction (fn [v] (wish! assoc :direction v))
   :suggest   suggest!
   :loop      pick-loop!
   :details   #(set-now! sheet/opened)
   :here      (fn [i] (when (not= i (:here (now))) (set-now! assoc :here i)))
   :fit       #(set-now! update :fit inc)
   :zoom      (fn [by] (set-now! update :zoom + by))
   :gravel    #(do (set-now! update :gravel? not)
                   (when (:gravel? (now))
                     (note!
                      (t "Zoom in to see unpaved roads and paths in orange. Dashed: assumed, the map doesn't give the surface."))))
   :peaks     #(set-now! update :peaks? not)
   :solid     #(set-now! update :solid? not)
   :menu      #(set-now! update :menu? not)
   :ground    (fn [v] (set-now! assoc :ground v))
   :download  download!
   :name      (fn [id value] (set-now! #(-> (if id % (sheet/chosen %)) (assoc :naming {:id id :value value}))))
   :name-text (fn [v] (set-now! assoc-in [:naming :value] v))
   :name-stop #(set-now! dissoc :naming)
   :name-save save-name!
   :open      open!
   :delete    delete!
   :gpx       gpx!
   :sharing   sharing!
   :link      link!
   :unlink    unlink!
   :copy-link copy!
   :share-link share-link!
   :to-app    to-app!
   :device    device!
   :device-off #(when-not (:busy (:sending (now))) (set-now! dissoc :sending))
   :send      send-to!})

(defn handle "The page's one action: [:route operation & arguments]." [[op & args]]
  (apply (operations op) args))

(defn enter!
  "The page opens: the drawing of last time, the saved routes, the roads that are here."
  []
  (set-now! #(or % (assoc first-state :history (or (stored) draft/fresh) :low? (phone?) :fit-first? true)))
  (-> (send! "GET" "" nil)
      (.then (fn [{:keys [routes squares services sharing]}]
               (set-now! assoc :saved routes :squares squares :services services :can-link? sharing)
               (when (some :percent squares) (load-squares!))))
      (.catch #(set-now! assoc :error (.-message %))))
  (find-way!))

(defn- on-key! [^js e]
  (when (and (= :routes (get-in @@state [:route :page])) (or (.-ctrlKey e) (.-metaKey e))
             (= "z" (str/lower-case (.-key e))) (not (.closest (.-target e) "input")))
    (.preventDefault e)
    (handle [(if (.-shiftKey e) :redo :undo)])))

(defn install! [app-state]
  (reset! state app-state)
  (js/addEventListener "keydown" on-key!))
