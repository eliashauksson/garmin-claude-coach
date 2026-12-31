(ns coach.strength-page
  "What the Strength page does (its views: coach.views.strength): the session being written down, the logs on their way
  to the server, changes of the program. Under [:ui :strength] in the app's state. The open session and the logs not
  yet sent are kept in the browser, as a gym often has no reception."
  (:require [cljs.reader :as reader]
            [clojure.string :as str]
            [coach.i18n :refer [t]]
            [coach.sound :as sound]
            [coach.strength :as strength]
            [coach.strength-session :as session]
            [coach.ui :as ui]))

(def url "/api/strength")
(def ^:private live-key "strength-live")
(def ^:private outbox-key "strength-outbox")

(defonce ^:private app (atom nil)) ; {:state :refresh! :go!}, from `install!`

(defn- now "The page's state." [] (get-in @(:state @app) [:ui :strength]))
(defn- set-now! [f & args] (apply swap! (:state @app) update-in [:ui :strength] f args))
(defn- data [] (get-in @(:state @app) [:data url]))
(defn- go! [view]
  ((:go! @app) (str "#/strength" (when view (str "?view=" view))))
  (js/window.scrollTo 0 0))

(defonce ^:private outbox-kept? (atom true)) ; whether this browser holds the logs on their way

(defn- stored [k]
  (try (some-> (.getItem js/localStorage k) reader/read-string) (catch :default _ nil)))

(defn- store! [k v]
  ;; whether it is kept: in a full or forbidden storage it isn't, and lives in this page alone
  (try (if (seq v) (.setItem js/localStorage k (pr-str v)) (.removeItem js/localStorage k))
       true
       (catch :default _ false)))

(defn- live! "Changes the open session, and keeps it." [f & args]
  (set-now! update :live #(apply f % args))
  (store! live-key (:live (now))))

(defn- outbox!
  "Changes the logs on their way. Another tab may have put one there, so what counts is what the browser holds."
  [f & args]
  (let [waiting (apply f (if @outbox-kept? (stored outbox-key) (:outbox (now))) args)]
    (set-now! assoc :outbox waiting)
    (reset! outbox-kept? (store! outbox-key waiting))))

(defn- new-id []
  (if (.-randomUUID js/crypto) (.randomUUID js/crypto) ; missing where the app isn't opened over https
      (str "log-" (.toString (js/Date.now) 36) "-" (.toString (js/Math.floor (* 1e9 (js/Math.random))) 36))))

;; ---------------------------------------------------------------------------
;; Logs on their way

(defonce ^:private sending (atom false))

(defn flush!
  "Sends the logs that wait. One the server doesn't take stays with its reason; without a connection all stay."
  []
  (let [waiting (first (remove (comp :error val) (:outbox (now))))]
    (when (and waiting (not @sending))
      (let [[id body] waiting]
        (reset! sending true)
        (-> (js/fetch (str url "/logs/" id)
                      #js {:method "PUT" :headers #js {"Content-Type" "application/json"}
                           :body (js/JSON.stringify (clj->js body))})
            (.then (fn [res]
                     (cond (.-ok res)
                           (outbox! (fn [o] (if (= body (get o id)) (dissoc o id) o))) ; corrected meanwhile: once more
                           ;; the app itself is not well: later
                           (>= (.-status res) 500) (throw (js/Error. "later"))
                           :else
                           (.then (.json res) (fn [^js e] (outbox! update id assoc :error (or (.-error e) "?")))))))
            (.then (fn [_]
                     (reset! sending false)
                     (if (some (comp not :error val) (:outbox (now))) (flush!) ((:refresh! @app)))))
            (.catch (fn [_] (reset! sending false))))))))

;; ---------------------------------------------------------------------------
;; Requests

(defn- request!
  "A change of the program or a proposal. The answer is the page's data, for `then`."
  [method path body then]
  (set-now! assoc :busy? true :error nil)
  (-> (js/fetch (str url path) #js {:method method :headers #js {"Content-Type" "application/json"}
                                    :body (when body (js/JSON.stringify (clj->js body)))})
      (.then (fn [res] (.then (.json res) #(if (.-ok res) % (throw (js/Error. (.-error %)))))))
      (.then (fn [answer]
               (set-now! assoc :busy? false)
               (when then (then (js->clj answer :keywordize-keys true)))
               ((:refresh! @app))))
      (.catch (fn [e] (set-now! assoc :busy? false :error (.-message e))))))

;; ---------------------------------------------------------------------------
;; Editing a program. What is changed waits in :draft until it is saved

(defn- program-or-proposal [id]
  (some #(when (= id (:id %)) %) [(:program (data)) (:proposal (data))]))

(defn- with-targets
  "The program's entries as the page shows them: an edit starts from the weight and repetitions of today."
  [{:keys [id sessions]}]
  (if (= id (get-in (data) [:program :id]))
    (update-vals (:today (data)) (fn [es] (mapv #(-> (dissoc % :last :rest) (assoc :shown (:target %))) es)))
    sessions))

(defn draft-of
  "The sessions of `program` being edited, or as they are."
  [ui-state {:keys [id sessions]}]
  (let [d (:draft ui-state)] (if (= id (:id d)) (:sessions d) sessions)))

(defn- edit! [id f & args]
  (set-now! update :draft
            (fn [d] (let [d (if (= id (:id d)) d {:id id :sessions (with-targets (program-or-proposal id))})]
                      (update d :sessions #(apply f % args))))))

(defn- amount
  "The entry with its repetitions or weight changed by hand: from the values shown today, both."
  [{:keys [target] :as e} k v]
  (-> (if (and target (not (:changed e))) (assoc e :reps (:reps target) :kg (:kg target)) e)
      (assoc k v :changed true) (dissoc :target)))

(defn- moved [entries i] (let [e (nth entries i)] (assoc entries i (nth entries (dec i)) (dec i) e)))

(defn- changes-draft [[id what letter i v]]
  (case what
    :pin    (edit! id update-in [letter i :pin] not)
    :sets   (edit! id update-in [letter i :sets] #(-> (+ % v) (max 1) (min (:sets strength/limits))))
    :reps   (edit! id update-in [letter i] #(amount % :reps (max 1 (+ v (or (:reps (when-not (:changed %) (:target %)))
                                                                           (:reps %))))))
    :kg     (edit! id update-in [letter i] #(amount % :kg (session/number v)))
    :up     (do (edit! id update letter moved i) (set-now! assoc :edit [letter (dec i)]))
    :remove (do (edit! id update letter #(into (subvec % 0 i) (subvec % (inc i)))) (set-now! dissoc :edit))
    :swap   (when-not (str/blank? v)
              (edit! id update-in [letter i] #(cond-> (strength/fresh v) (:pin %) (assoc :pin true))))
    :add    (when-not (str/blank? v)
              (edit! id update letter conj (assoc (strength/fresh v) :pin true))
              (set-now! dissoc :adding))
    :own    (let [name (str/trim (or (:own-name (now)) ""))]
              (when-not (str/blank? name)
                (edit! id update letter conj (assoc (strength/fresh "own" name) :pin true))
                (set-now! dissoc :adding :own-name)))))

(defn- save-draft! [then]
  (let [{:keys [id sessions equipment]} (:draft (now))]
    (if id
      (request! "PUT" (str "/programs/" id) (cond-> {:sessions sessions} equipment (assoc :equipment equipment))
                #(do (set-now! dissoc :draft :edit :adding) (when then (then))))
      (when then (then)))))

;; ---------------------------------------------------------------------------
;; The session

(defn- context []
  (let [{:keys [equipment reps phase]} (:program (data))]
    {:equipment equipment :reps reps :keep? (= "keep" phase)}))

(defn- for-swaps
  "What a swap for today needs. The open session keeps it, as the page may be opened again without a connection."
  []
  (when-let [{:keys [today earlier program]} (data)]
    (when today {:today today :earlier earlier :goal_date (:goal_date program)})))

(defn- begin! [letter after? short?]
  (let [{:keys [program today]} (data)]
    (live! (constantly (assoc (session/begin {:id (new-id) :date (ui/iso-today) :session (name letter)
                                              :program (:id program)
                                              :after? after? :short? short?
                                              :entries (get today letter) :equipment (:equipment program)})
                              :ctx (context) :swap (for-swaps))))
    (set-now! dissoc :short?) ; for this session only
    (go! (if after? "after" "gym"))))

(defn- days-since [date] (quot (- (js/Date.parse (ui/iso-today)) (js/Date.parse date)) 86400000))

(defn swaps
  "The ids that can stand in today for the exercise shown in the open session `live`."
  [{:keys [items equipment] :as live}]
  (strength/swaps (session/item live) (mapcat (juxt identity :for) items) equipment
                  (some-> (:goal_date (or (for-swaps) (:swap live))) days-since -)))

(defn- swap-today! [id]
  (let [{:keys [ctx swap]} (:live (now))]
    (when-not (str/blank? id)
      (live! session/swap-today (session/swap-entry id (assoc (or (for-swaps) swap) :ctx ctx :days days-since))))))

(defn- finish! []
  (let [{:keys [id again? ctx date] :as live} (:live (now))
        body (session/payload live)]
    (if-let [problem (session/problem live (ui/iso-today))]
      (set-now! assoc :error problem)
      (do (outbox! assoc id body)
          (set-now! assoc :error nil
                    :saved {:session (:session live) :sets (reduce + (map (comp count :sets) (:exercises body)))
                            :kg (session/moved-kg live)
                            ;; what comes next follows from the newest session, not from one before it
                            :next (when-not (or again? (some #(pos? (compare (:date %) date)) (:logs (data))))
                                    (session/next-time live (assoc ctx :away (days-since date))
                                                       (.toISOString (js/Date.))))})
          (live! :behind)
          (go! "saved")
          (flush!)))))

(defn- on-day!
  "Another day for a session written down afterwards, with what the program asked for on that day. Without a connection
  only the day changes."
  [date]
  (live! assoc :date date)
  (set-now! dissoc :error)
  (let [{:keys [id again? session]} (:live (now))]
    (when-not (or again? (str/blank? date))
      (-> (js/fetch (str url "/day/" date))
          (.then #(if (.-ok %) (.json %) (throw (js/Error. "no plan"))))
          (.then (fn [plan]
                   (let [entries (get (js->clj plan :keywordize-keys true) (keyword session))]
                     (when (and (seq entries) (= [id date] ((juxt :id :date) (:live (now)))))
                       (live! session/on-day date entries)))))
          (.catch (fn [_] nil))))))

(defn- correct! "Opens a log again; a session still open waits behind it." [log]
  (live! session/set-aside (session/reopen log (get-in (data) [:program :equipment])))
  (set-now! dissoc :error)
  (go! "after"))

(defn handle [[op & args]]
  (case op
    :suggest  (request! "POST" "/proposals" {:equipment (first args) :suggested true} nil)
    :ask      (request! "POST" "/proposals" {:equipment (first args) :note (:wish (now))}
                        (fn [_] (set-now! dissoc :wish)))
    ;; the app's suggestion taken as it is, in the guided setup
    :take     (request! "POST" "/proposals" {:equipment (first args) :suggested true}
                        (fn [answer]
                          (request! "POST" (str "/programs/" (:id (:proposal answer)) "/accept") {} nil)))
    ;; the same with one that is there
    :accept-here (request! "POST" (str "/programs/" (first args) "/accept") {} nil)
    ;; what is edited but not saved goes into the program first, so that Claude sees it
    :change   (save-draft! (fn [] (request! "POST" "/proposals" {:change true :note (:wish (now))}
                                            (fn [_] (set-now! dissoc :wish)))))
    ;; an edit of the proposal comes along; one of the running program, made in another tab, can't
    :accept   ((if (= (first args) (:id (:draft (now)))) save-draft! (fn [then] (set-now! dissoc :draft) (then)))
               (fn [] (request! "POST" (str "/programs/" (first args) "/accept") {} (fn [_] (go! nil)))))
    :drop     (request! "DELETE" (str "/programs/" (first args)) nil (fn [_] (set-now! dissoc :draft)))
    :end      (when (js/confirm (t "End this program? What you logged stays."))
                (request! "DELETE" (str "/programs/" (first args)) nil (fn [_] (set-now! dissoc :draft))))
    :weeks    (request! "POST" (str "/programs/" (first args) "/weeks") {} nil)
    :edit     (changes-draft args)
    :equipment (let [[id v] args] (edit! id identity) (set-now! assoc-in [:draft :equipment] v))
    :save     (save-draft! nil)
    :undo     (set-now! dissoc :draft :edit :adding :error)
    :begin    (apply begin! args)
    :live     (do (set-now! dissoc :error)
                  (apply live! ({:nudge session/nudge :left session/how-many-left :take-back session/take-back
                                 :goto session/goto :longer session/longer :go-on session/go-on
                                 :skip session/skip-today :unskip session/unskip :swap-back session/swap-back
                                 :left-after session/left-after :write session/write :add-set session/add-set}
                                (first args))
                         (rest args)))
    :swap-today (do (set-now! dissoc :fig) (swap-today! (first args)))
    ;; the tap that lets the end of the rest be heard
    :set-done (do (sound/unlock!) (set-now! dissoc :error) (live! session/set-done (js/Date.now)))
    :day      (on-day! (first args))
    :finish   (finish!)
    :throw-away (when (js/confirm (t "Throw away what you wrote down for this session?"))
                  (live! :behind) (set-now! dissoc :error) (go! nil))
    :correct  (correct! (first args))
    ;; one the server didn't take: saving it again takes its place
    :correct-waiting (let [id (first args)] (correct! (assoc (get-in (now) [:outbox id]) :id id)))
    :delete-log (when (js/confirm (t "Delete this log?"))
                  (request! "DELETE" (str "/logs/" (first args)) nil nil))
    :send-again (do (outbox! update (first args) dissoc :error) (flush!))
    :drop-waiting (when (js/confirm (t "Delete this log?")) (outbox! dissoc (first args)))))

(defn enter! "The page was opened." [] (outbox! identity) (flush!))

(defn install!
  "`handlers`: :refresh! loads the page's data again, :go! opens a hash."
  [state handlers]
  (reset! app (assoc handlers :state state))
  (set-now! assoc :live (stored live-key) :outbox (stored outbox-key))
  (js/addEventListener "online" flush!)
  (flush!))
