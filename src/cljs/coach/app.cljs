(ns coach.app
  (:require [clojure.string :as str]
            [coach.flyover-map :as flyover-map]
            [coach.heat :as heat]
            [coach.i18n :as i18n :refer [t]]
            [coach.layout :as layout]
            [coach.motion-film :as motion-film]
            [coach.own :as own]
            [coach.reach :as reach]
            [coach.route-page :as route-page]
            [coach.setup :as setup-rules]
            [coach.sound :as sound]
            [coach.strength-page :as strength-page]
            [coach.stretch-player :as stretch-player]
            [coach.ui :as ui]
            [coach.views.activity :as activity]
            [coach.views.animations :as animations]
            [coach.views.arrange :as arrange]
            [coach.views.athlete :as athlete]
            [coach.views.calendar :as calendar]
            [coach.views.coach :as coach]
            [coach.views.compare :as compare]
            [coach.views.costs :as costs]
            [coach.views.day :as day]
            [coach.views.eating :as eating]
            [coach.views.flyover :as flyover]
            [coach.views.fuel :as fuel]
            [coach.views.gear :as gear]
            [coach.views.heatmap :as heatmap]
            [coach.views.looking-back :as looking-back]
            [coach.views.metrics :as metrics]
            [coach.views.mobility :as mobility]
            [coach.views.more :as more]
            [coach.views.peaks :as peaks]
            [coach.views.plan :as plan]
            [coach.views.recipes :as recipes]
            [coach.views.routes :as routes]
            [coach.views.season :as season]
            [coach.views.settings :as settings]
            [coach.views.setup :as setup]
            [coach.views.status :as status]
            [coach.views.strength :as strength]
            [coach.views.stretching :as stretching]
            [coach.views.today :as today]
            [coach.views.trends :as trends]
            [coach.views.wiki :as wiki]
            [coach.views.workout :as workout]
            [coach.views.year :as year]
            [coach.views.year.summary :as summary]
            [replicant.dom :as r]))

(defn- arranged "The complete choice of pages and cards, from what the server or the browser kept." [saved]
  (into {} (for [part (keys layout/parts)] [part (layout/arrange part (get saved part))])))

(defonce state (atom {:route {:page :today} :data {} :loading #{} :errors {} :ui {}
                      ;; the browser's copy only avoids a jump on load; the server's wins (load-layout!)
                      :layout (arranged (try (js->clj (js/JSON.parse (.getItem js/localStorage "layout"))
                                                      :keywordize-keys true)
                                             (catch :default _ nil)))}))

;; ---------------------------------------------------------------------------
;; Routing (hash based: #/activities?range=90)

(defn parse-route [hash]
  (let [h          (str/replace (or hash "") #"^#" "")
        [path qs]  (str/split h #"\?" 2)
        segs       (remove str/blank? (str/split (or path "") #"/"))
        params     (into {} (for [kv (str/split (or qs "") #"&")
                                  :when (seq kv)
                                  :let [[k v] (str/split kv #"=" 2)]]
                              [(keyword k) (js/decodeURIComponent (or v ""))]))]
    (case (first segs)
      ;; an activity's page; the activities list and the Data page are gone
      "activities" (if-let [id (second segs)]
                     {:page (if (= "flyover" (nth segs 2 nil)) :flyover :activity) :id id}
                     {:page :today :params {}})
      ;; old link: the calendar is a view of the Plan page
      "calendar"   {:page :plan :params (assoc params :view "calendar")}
      "map"        {:page (if (= "routes" (second segs)) :routes :map) :params params}
      "peaks"      {:page :peaks :params params}
      "gear"       {:page :gear :params {}}
      "strength-mobility" {:page :strength-mobility :params {}}
      "strength"   {:page :strength :params params}
      "eating"     {:page :eating :params {}}
      "recipes"    {:page :recipes :params params}
      "stretching" {:page :stretching :params params}
      "year"       {:page :year :params params}
      "looking-back" {:page :looking-back :params params}
      "animations" {:page :animations :params params}
      ;; one planned session's card
      "workouts"   (if-let [id (second segs)] {:page :workout :id id} {:page :plan :params {}})
      "plan"       {:page :plan :params params}
      "trends"     {:page :trends :params params}
      "more"       {:page :more :params params}
      "athlete"    {:page :athlete :params {}}
      "coach"      {:page :coach :params {}}
      "day"        {:page :day :date (second segs)}
      "settings"   {:page :settings :params params}
      "setup"      {:page :setup :params params}
      "metrics"    {:page :metrics :params params}
      "wiki"       {:page :wiki :params params}
      ;; old links: the costs now live in Settings
      "costs"      {:page :settings :params (assoc params :tab "claude")}
      ;; Today is the start page
      {:page :today :params params})))

(defn route-hash [{:keys [page id params]}]
  (let [qs (str/join "&" (for [[k v] params :when (some? v)]
                           (str (name k) "=" (js/encodeURIComponent v))))]
    (str "#/" (case page :today "" :activity (str "activities/" id) :flyover (str "activities/" id "/flyover")
              :workout (str "workouts/" id)
              :routes "map/routes" (name page))
         (when (seq qs) (str "?" qs)))))

(defn urls [{:keys [page id] :as route}]
  (case page
    :day        [(day/url (:date route))]
    :activity   [(str "/api/activities/" id "?streams=true") (compare/url id) gear/url]
    :flyover    [(str "/api/activities/" id "?streams=true")]
    :workout    [(workout/url id) (fuel/url id)]
    :map        [heatmap/url heatmap/peaks-url heatmap/map-keys-url]
    :routes     routes/urls
    :peaks      [peaks/url peaks/squares-url]
    :gear       [gear/url]
    :strength-mobility (mobility/urls)
    :strength   [strength/url]
    :eating     [eating/url]
    :recipes    [recipes/data-url]
    :stretching (stretching/urls route)
    :year       (year/urls route)
    :looking-back (looking-back/urls route)
    :animations (animations/urls route)
    :plan       (plan/urls route (:ui @state))
    :today      (today/urls route)
    :trends     (trends/urls route)
    :athlete    [athlete/url]
    :settings   (settings/urls route (:sync @state))
    :setup      (setup/urls route (:sync @state))
    []))

;; ---------------------------------------------------------------------------
;; Data

(declare load-route! on-hash! to-metric! refresh! load-layout! poll-sync! enter-setup! begin-with-setup!)

(defn fetch! [url & [{:keys [force]}]]
  (when (or force (not (contains? (:data @state) url)))
    (when-not (contains? (:data @state) url) ; refetches keep the old render, no fade
      (swap! state update :loading conj url))
    (-> (js/fetch url)
        (.then (fn [res]
                 (if (.-ok res)
                   (.json res)
                   ;; the server sends {"error": "..."}; say that rather than "HTTP 500"
                   (-> (.json res)
                       (.catch (fn [_] nil))
                       (.then #(throw (js/Error. (or (some-> % .-error) (str "HTTP " (.-status res))))))))))
        (.then (fn [body]
                 (let [data   (js->clj body :keywordize-keys true)
                       before (get-in @state [:data url])]
                   (swap! state #(-> % (assoc-in [:data url] data)
                                     (update :loading disj url) (update :errors dissoc url)))
                   ;; a proposal, the athlete summary, an activity's coach's note or a year's review is
                   ;; being generated, or the past activities are being looked through: check again shortly
                   (if (or (= "running" (:status data)) (:summarising data) (:updating data)
                           (= "pending" (get-in data [:debrief :status]))
                           (= "pending" (get-in data [:review :status])))
                     (js/setTimeout #(fetch! url {:force true}) 4000)
                     ;; it just finished: other pages show it too (a season plan, the race from the
                     ;; athlete's summary), and it may have started more work (the week proposals)
                     (when (or (= "running" (:status before)) (:summarising before))
                       (refresh!))))))
        (.catch (fn [e]
                  (swap! state #(-> % (update :loading disj url)
                                    (assoc-in [:errors url] (.-message e)))))))))

(defn load-route!
  "Loads what the page needs and doesn't have. What is under way isn't asked for twice (each card of the year
  story is a new route), except with `:force`, which loads everything again."
  [& [{:keys [force] :as opts}]]
  (run! #(fetch! % opts) (cond->> (urls (:route @state))
                           (not force) (remove (:loading @state)))))

(defn- refresh!
  "After a change: loads the open page's data again, in place, and drops that of every other page, as the change may
  show there too (a session removed on the Plan page is on Today and in the year in review)."
  []
  (swap! state update :data select-keys (conj (vec (urls (:route @state))) status/backup-url))
  (load-route! {:force true})
  ;; the guided setup shows what is done from there
  (when (= :setup (:page (:route @state))) (poll-sync!)))

(defn api!
  "Sends a write request (JSON body), then reloads the data."
  [method url body]
  (-> (js/fetch url #js {:method method
                         :headers #js {"Content-Type" "application/json"}
                         :body (when body (js/JSON.stringify (clj->js body)))})
      (.then (fn [res]
               (if (.-ok res)
                 (refresh!)
                 (-> (.json res)
                     (.then #(swap! state assoc :flash (t "Error: {0}" (.-error %))))))))
      (.catch #(swap! state assoc :flash (t "Error: {0}" (.-message %))))))

(defonce sync-timer (atom nil))
(defonce ^:private newest-check (atom 0))
(def ^:private check-ms "A check without an answer after this long has failed." 10000)

(defn- kept-urls
  "The data that stays when everything is loaded again: the sidebar's backup status, a flyover's activity
  and the routes of an animation, as the film that is playing or being saved would end without them, and what a step of
  the setup shows, as the chat would lose the field someone is typing in."
  []
  (cond-> [status/backup-url]
    (#{:flyover :animations :year :setup} (:page (:route @state))) (into (urls (:route @state)))))

(defn- sync-state! [answer]
  (let [{was :running done :finished_at translating :translating setup-was :setup} (:sync @state)
        ;; what starts a sync answers without the setup's facts: the last known stay
        s (merge (when setup-was {:setup setup-was}) answer)]
    (swap! state assoc :sync s)
    (begin-with-setup!)
    (enter-setup!)
    ;; the season plan that waited is being written now or is finished, or a step was done elsewhere: what other steps
    ;; and pages have loaded is from before it. The open page stays while it loads again: someone may be typing there
    (when (and setup-was (not= setup-was (:setup s)))
      (swap! state update :data select-keys (conj (vec (urls (:route @state))) status/backup-url))
      (load-route! {:force true}))
    ;; Claude's texts were just translated: show them, in place
    (when (and translating (not (:translating s)))
      (refresh!))
    ;; a sync ended since the last poll (also one shorter than the interval)
    ;; (after a new athlete's first sync the history load follows at once, so `:running` may never be seen false)
    (when (or (and was (not (:running s)))
              (and (or was done) (:finished_at s) (not= done (:finished_at s))))
      ;; new data: drop the cache and reload this page. The sidebar's backup
      ;; status isn't page data: keep it, and refresh it (a sync can make the
      ;; day's backup)
      (swap! state update :data select-keys (kept-urls))
      (load-route! {:force true}) ; also what is under way: it may be from before the sync
      (fetch! status/backup-url {:force true}))))

(defn poll-sync!
  "Polls /api/sync every 3 s while a sync runs, else every 30 s (coach.reach), so syncs the
  server starts on its own show up too."
  []
  (js/clearTimeout @sync-timer)
  (let [check   (swap! newest-check inc)
        ;; an older one still under way no longer counts: its miss would be a second one
        newest? #(= check @newest-check)]
    (-> (js/fetch "/api/sync" (when (.-timeout js/AbortSignal) ; not in Safari before 16
                                #js {:signal (.timeout js/AbortSignal check-ms)}))
        (.then #(.json %))
        (.then (fn [body]
                 (when (newest?)
                   (let [b (js->clj body :keywordize-keys true)
                         restarted (when-let [{:keys [from]} (:restarting @state)]
                                     (not= from (:started_at b)))]
                     (when (or (reach/back? @state) restarted)
                       ;; back after a restart: reload what failed while it was down
                       (swap! state assoc :server-down false :missed? false :quit false :restarting nil :errors {})
                       (swap! state update :data select-keys (rest (kept-urls)))
                       (load-route! {:force true})
                       (load-layout!) ; a restored backup has its own
                       (fetch! status/backup-url))
                     (sync-state! b)))))
        (.catch (fn [_] (when (newest?) (swap! state reach/missed))))
        (.finally #(when (newest?) (reset! sync-timer (js/setTimeout poll-sync! (reach/next-check @state))))))))

(defn- restarting!
  "The server restarts (restore, data folder) or updates: say so and poll
  until a new server answers."
  [kind]
  (swap! state assoc :restarting {:kind kind :from (get-in @state [:sync :started_at])})
  (poll-sync!))

(defn- with-token [headers]
  (cond-> headers @ui/token (assoc "X-Coach-Token" @ui/token)))

(defn- app-request!
  "A request that may restart the app. Errors land in [:ui k :error]."
  [k method url body]
  (swap! state update-in [:ui k] assoc :busy true :error nil)
  (-> (js/fetch url (clj->js (cond-> {:method method
                                      :headers (with-token {})}
                               (some? body) (-> (assoc-in [:headers "Content-Type"] "application/json")
                                                (assoc :body (js/JSON.stringify (clj->js body)))))))
      (.then (fn [res] (.then (.json res) #(let [r (js->clj % :keywordize-keys true)]
                                             (if (.-ok res) r (throw (js/Error. (:error r))))))))
      (.then (fn [r]
               (swap! state update-in [:ui k] assoc :busy false :existing (when (:existing r) (:to r)))
               (cond (:restarting r) (restarting! k)
                     (:started r)    (restarting! :update))
               r))
      (.catch (fn [e] (swap! state update-in [:ui k] assoc :busy false :error (.-message e))))))

(defn start-sync! [& [url]]
  (-> (js/fetch (or url "/api/sync") #js {:method "POST"})
      (.then #(.json %))
      (.then (fn [body]
               (sync-state! (js->clj body :keywordize-keys true))
               (poll-sync!)))))

;; ---------------------------------------------------------------------------
;; Athlete chat: the conversation lives in [:ui :athlete :chat] until applied or closed

(defn- send-json [method url body]
  (-> (js/fetch url #js {:method method :headers #js {"Content-Type" "application/json"}
                         :body (js/JSON.stringify (clj->js body))})
      (.then (fn [res] (.then (.json res) #(if (.-ok res) (js->clj % :keywordize-keys true)
                                                (throw (js/Error. (.-error %)))))))))

(defn- post-json [url body] (send-json "POST" url body))

(defn- send-chat!
  "Sends the message typed in the chat at [:ui k :chat] to `url` with the conversation so far and what `more`
  adds to the request. `on-reply` adds what else the reply carries ({:proposal} for the athlete chat, {:adjust_note}
  for Ask the coach) to the chat's state: (on-reply chat reply) -> chat. An answer to a chat that was closed or
  started anew meanwhile is dropped."
  [k url more on-reply]
  (let [path  [:ui k :chat]
        {:keys [input messages busy?]} (get-in @state path)
        text  (str/trim (or input ""))]
    (when-not (or busy? (str/blank? text))
      (let [msgs    (conj (vec messages) {:role "user" :text text})
            update! (fn [f] (swap! state #(cond-> % (= msgs (get-in % (conj path :messages))) (update-in path f))))]
        (swap! state update-in path assoc :messages msgs :input "" :busy? true :error nil)
        (-> (post-json url (assoc more :messages msgs))
            (.then (fn [{:keys [reply usage] :as r}]
                     (update! #(-> % (assoc :busy? false)
                                   (update :messages conj {:role "assistant" :text reply})
                                   (update :cost (fnil + 0) (or (:cost_chf usage) 0))
                                   (on-reply r)))))
            (.catch (fn [e]
                      ;; give the message back so it can be sent again
                      (update! #(assoc % :busy? false :messages messages :input text
                                       :error (t "Error: {0}" (.-message e)))))))))))

(defn send-athlete-chat! []
  ;; without a file it is the first interview: Claude goes on from the file it proposed, which only the page has
  (let [{:keys [data ui]} @state
        draft (when-not (get-in data [athlete/url :exists]) (get-in ui [:athlete :chat :proposal :content]))]
    (send-chat! :athlete (str athlete/url "/chat") (when draft {:draft draft})
                (fn [chat {:keys [proposal suggestions]}]
                  (cond-> (assoc chat :suggestions suggestions) proposal (assoc :proposal proposal))))))

(defn send-coach-chat! []
  ;; a new question drops the previous offer of a plan change
  (send-chat! :coach "/api/coach/chat" nil (fn [chat {:keys [adjust_note]}] (assoc chat :adjust adjust_note))))

(defn- tapped
  "An action for a text to tap in the chat at [:ui k :chat]: typed into the chat and sent with `send!`."
  [k send!]
  (fn [[text]]
    (swap! state assoc-in [:ui k :chat :input] text)
    (send!)))

(defn- fuel-talk!
  "Opens the chat about the athlete file and lets the coach ask what they like to eat and drink in long sessions."
  [_]
  (set! (.-hash js/location) "#/athlete")
  ;; the page keeps an open chat; without an athlete file the interview has its own questions
  (-> (js/fetch athlete/url)
      (.then #(.json %))
      (.then (fn [^js file]
               (when (.-exists file)
                 ((tapped :athlete send-athlete-chat!)
                  [(t "I'd like to talk about what I like to eat and drink in long training and races.")]))))
      (.catch #(swap! state assoc :flash (t "Error: {0}" (.-message %))))))

(defn- fuel-test-save!
  "Saves a sweat test. When the server refuses it, the form stays with what was typed, and says why."
  [[test]]
  (-> (send-json "PUT" "/api/fuel" {:test test})
      (.then (fn [_] (swap! state assoc-in [:ui :fuel-test] nil) (refresh!)))
      (.catch (fn [e] (swap! state assoc-in [:ui :fuel-test :error] (.-message e))))))

(defn- use-proposal!
  "Saves the file the interview proposed, with its overview, and shows what comes next. An error keeps the chat."
  [_]
  (let [path [:ui :athlete :chat]
        {:keys [content summary]} (get-in @state (conj path :proposal))]
    (swap! state update-in path assoc :saving? true :error nil)
    (-> (send-json "PUT" athlete/url {:content content :summary summary})
        (.then (fn [saved]
                 (swap! state #(-> % (assoc :data (assoc (select-keys (:data %) [status/backup-url]) athlete/url saved))
                                   (assoc-in [:ui :athlete] {:ready? true})))
                 (poll-sync!)))
        (.catch (fn [e]
                  (swap! state update-in path assoc :saving? false :error (t "Error: {0}" (.-message e))))))))

(defn- first-season!
  "Has the season plan drafted for the new file, then shows it on the Plan page."
  [_]
  (swap! state update-in [:ui :athlete] assoc :drafting? true :error nil)
  (-> (post-json season/url {})
      (.then (fn [_]
               (swap! state #(-> % (update :data select-keys [status/backup-url]) (assoc-in [:ui :athlete] nil)))
               (set! (.-hash js/location) "#/plan?view=season")
               (poll-sync!)))
      (.catch (fn [e]
                (swap! state update-in [:ui :athlete] assoc :drafting? false :error (t "Error: {0}" (.-message e)))))))

(defn- coach-adjust!
  "The coach offered a plan change: asks for the usual adjustment with its note, then shows the Plan
  page, where the proposal is reviewed. Nothing changes until it is accepted there."
  [_]
  (let [path [:ui :coach :chat]
        note (get-in @state (conj path :adjust))]
    (swap! state update-in path assoc :adjusting? true :error nil)
    (-> (post-json "/api/plan/adjust" {:note note})
        (.then (fn [_]
                 (swap! state (fn [s] (-> s (update :data select-keys [status/backup-url])
                                          (update-in path assoc :adjusting? false :adjust nil))))
                 (set! (.-hash js/location) "#/plan")))
        (.catch (fn [e]
                  (swap! state update-in path assoc :adjusting? false
                         :error (t "Error: {0}" (.-message e))))))))

(def max-upload-chars "Same limit as the server (coach.athlete/max-chars)." 200000)

(defn read-athlete-file!
  "Reads the file picked for upload into [:ui :athlete :upload] for a preview;
  nothing is saved until the athlete confirms."
  [^js ev]
  (let [input (.-target ev)
        f     (aget (.-files input) 0)
        put!  #(swap! state assoc-in [:ui :athlete :upload] %)]
    (set! (.-value input) "") ; picking the same file again fires a new change
    (when f
      (-> (.text f)
          (.then (fn [text]
                   (put! (cond
                           (str/includes? text "\u0000")
                           {:error (t "{0} doesn't look like a text file. Upload Markdown (.md) or plain text (.txt)."
                                      (.-name f))}
                           (str/blank? text)  {:error (t "{0} is empty." (.-name f))}
                           (> (count text)
                              max-upload-chars) {:error (t "{0} is too long (over 200,000 characters)." (.-name f))}
                           :else {:name (.-name f) :content text}))))
          (.catch #(put! {:error (t "Could not read the file: {0}" (.-message %))}))))))

(defn summarise-athlete! []
  (swap! state assoc-in [:ui :athlete :summarising?] true)
  (-> (post-json (str athlete/url "/summary") {})
      (.then (fn [saved]
               (swap! state #(-> % (assoc-in [:data athlete/url] saved)
                                 (assoc-in [:ui :athlete :summarising?] false)))
               (refresh!))) ; the goal race on Today and in Trends comes from it
      (.catch #(swap! state (fn [s] (-> s (assoc :flash (t "Error: {0}" (.-message %)))
                                        (assoc-in [:ui :athlete :summarising?] false)))))))

;; ---------------------------------------------------------------------------
;; Theme: <html data-theme="light|dark">. A choice made with the toggle is kept in
;; localStorage; without one the system setting decides (also set early in index.html).

(declare render!)

(def system-dark (js/matchMedia "(prefers-color-scheme: dark)"))

(defn apply-theme! []
  (let [saved (.getItem js/localStorage "theme")]
    (set! (.. js/document -documentElement -dataset -theme)
          (if (#{"light" "dark"} saved) saved (if (.-matches system-dark) "dark" "light")))))

;; ---------------------------------------------------------------------------
;; Language: a server setting (it also decides the language Claude writes in);
;; localStorage only avoids a flash of the wrong language on load.

(defn- apply-lang! [lang]
  (when (i18n/language-ids lang)
    (reset! i18n/lang lang)
    (.setItem js/localStorage "lang" lang)
    (set! (.. js/document -documentElement -lang) lang)
    (swap! state assoc :lang lang)))

(defn- reload-in-lang!
  "Refetches the page's data in place: the server's own texts (signals,
  warnings) come back in the new language. What the open page shows isn't
  cleared first, so nothing goes missing while a request is in flight."
  []
  (refresh!)
  (fetch! status/backup-url {:force true}))

(defn load-lang!
  "Takes the language the server has (another browser may have changed it)."
  []
  (-> (js/fetch "/api/lang")
      (.then #(.json %))
      (.then (fn [body]
               (let [lang (.-lang body)]
                 ;; an extra athlete on a server: its name in the tab and on the home screen
                 (when-let [inst (.-instance body)]
                   (set! (.-title js/document) (str "Coach · " inst))
                   (swap! state assoc :instance inst))
                 (when (not= lang @i18n/lang)
                   (apply-lang! lang)
                   (reload-in-lang!)))))
      (.catch (fn [_]))))

(defn set-lang! [lang]
  (apply-lang! lang)
  ;; a switch may start a translation run: watch it closely from now
  (js/setTimeout poll-sync! 1500)
  (-> (js/fetch "/api/lang" #js {:method "PUT" :headers #js {"Content-Type" "application/json"}
                                 :body (js/JSON.stringify #js {:lang lang})})
      (.then (fn [_] (reload-in-lang!)))
      (.catch #(swap! state assoc :flash (t "Error: {0}" (.-message %))))))

(defn theme-choice
  "\"light\", \"dark\" or \"system\" (follow the system setting)."
  []
  (let [saved (.getItem js/localStorage "theme")]
    (if (#{"light" "dark"} saved) saved "system")))

(defn set-theme! [choice]
  (if (#{"light" "dark"} choice)
    (.setItem js/localStorage "theme" choice)
    (.removeItem js/localStorage "theme"))
  (apply-theme!)
  (render!))

;; ---------------------------------------------------------------------------
;; The menu, More and Today as the athlete arranged them (coach.layout), kept on the server

(defn- show-layout! [saved]
  (let [l (arranged saved)]
    (swap! state assoc :layout l)
    (try (.setItem js/localStorage "layout" (js/JSON.stringify (clj->js l)))
         (catch :default _ nil)))) ; full: then the next start only draws the default first

;; What is on its way: :loading and :last are the promises of the last GET and PUT, :waiting the choices by part that no
;; request has taken yet, :sent how many were made
(defonce ^:private layout-traffic
  (atom {:loading (js/Promise.resolve) :last (js/Promise.resolve) :waiting {} :sent 0}))

(defn load-layout!
  "Takes the choice the server has (another device may have changed it), unless a newer one was made here meanwhile."
  []
  (let [sent (:sent @layout-traffic)]
    (swap! layout-traffic assoc :loading
           (-> (js/fetch "/api/layout")
               (.then #(when (.-ok %) (.json %)))
               (.then #(when (and % (= sent (:sent @layout-traffic)))
                         (show-layout! (js->clj % :keywordize-keys true))))
               (.catch (fn [_]))))))

(defn- put-layout! "Sends the choice for `part` that waits; nil without one." [part]
  (when-let [[_ choice] (find (:waiting @layout-traffic) part)]
    (swap! layout-traffic update :waiting dissoc part)
    (js/fetch "/api/layout" #js {:method "PUT" :headers #js {"Content-Type" "application/json"} :keepalive true
                                 :body (js/JSON.stringify (clj->js {:part part :choice choice}))})))

(defn- save-layout!
  "Sends the choice for `part` (nil: the default) once the request before has its answer, so that they arrive in their
  order; of quick taps only the last one is sent."
  [part choice]
  (let [send (fn []
               (-> (js/Promise.resolve (put-layout! part))
                   (.then #(when (and % (not (.-ok %))) (throw (js/Error. (str "HTTP " (.-status %))))))
                   (.catch (fn [e]
                             (swap! state assoc :flash (t "Error: {0}" (.-message e)))
                             (load-layout!)))))]
    (swap! layout-traffic #(-> % (update :sent inc) (assoc-in [:waiting part] choice)
                               (assoc :last (.then (:last %) send))))))

(defn- flush-layout! "The page is being closed: what still waits is sent now." []
  (run! put-layout! (keys (:waiting @layout-traffic))))

(defn- arrange-now!
  "A tap in the lists of coach.views.arrange: two items swapped, one put into a group, or back to the default. The
  control `what` of the item keeps the focus; at the end of a list the other arrow gets it."
  [[part op & [a b c what]]]
  (let [before (get-in @state [:layout part])
        choice (case op
                 :swap  (update before a layout/swap b c)
                 :put   (layout/put before a b)
                 :reset nil)
        [id what] (case op :swap [b what] :put [a c] nil)]
    (when (not= before choice)
      (show-layout! (assoc (:layout @state) part choice))
      (save-layout! part choice)
      (when id
        (js/requestAnimationFrame
         (fn []
           (let [el (fn [what] (js/document.getElementById (arrange/dom-id part id what)))
                 at (el what)]
             (some-> (if (some-> at .-disabled) (el (if (= :up what) :down :up)) at) .focus))))))))

(defn- arrange!
  "`arrange-now!` once the server's choice is here: a tap saves the whole list, so it must not begin from an older one."
  [args]
  (.then (:loading @layout-traffic) #(arrange-now! args)))

;; ---------------------------------------------------------------------------
;; Actions (Replicant dispatches data; this interprets it)

;; Each action is a function of its arguments (the rest of the action vector);
;; `actions` maps the action's keyword to it, and `handle` looks it up.

(defn- set-hash! [h] (set! (.-hash js/location) h))

(defn- set-param! [[k v]]
  (set-hash! (route-hash (assoc-in (:route @state) [:params k] v))))

(defn- replace-params!
  "Changes parameters in the address without a history entry of their own (a search while typing, the two days
  compared); an empty value takes one out."
  [[changes]]
  (let [params (into {} (remove (fn [[_ v]] (or (nil? v) (= "" v)))) (merge (get-in @state [:route :params]) changes))]
    (.replaceState js/history nil "" (route-hash (assoc (:route @state) :params params)))
    (on-hash!)))

(defn- api-action! [[method url body]]
  (swap! state dissoc :flash)
  (api! method url body))

(defn- send-workout!
  "Sends a planned workout to a device (\"garmin\" or \"coros\"); the panel's state
  (busy, error, a COROS copy left on another day) is kept under [:ui :send id]."
  [[id service]]
  (swap! state update-in [:ui :send id] assoc :busy service :error nil :old-left nil)
  (-> (js/fetch (str "/api/plan/workouts/" id "/send/" service) #js {:method "POST"})
      (.then (fn [res]
               (-> (.json res)
                   (.then (fn [d] (if (.-ok res) d (throw (js/Error. (.-error d)))))))))
      (.then (fn [d]
               (swap! state update-in [:ui :send id] assoc :busy nil :old-left (.-old_left ^js d))
               (refresh!)))
      (.catch (fn [e] (swap! state update-in [:ui :send id] assoc :busy nil :error (.-message e))))))

(defn- own-close! [[id]]
  (swap! state update-in [:ui :own] dissoc id)
  ;; opened from a day: the date is in the address
  (when (get-in @state [:route :params :own]) (set-hash! "#/plan")))

(defn- own-save!
  "Saves the form of the athlete's own session `id` (:new or the day for one more), kept under [:ui :own id]. A :note
  then says for a while whether the coach looks at the days around it."
  [[id fields]]
  (swap! state update-in [:ui :own id] assoc :busy true :error nil)
  (-> (if-not (number? id)
        (post-json "/api/plan/workouts" (own/form-values fields))
        (send-json "PUT" (str "/api/plan/workouts/" id "/own") (own/form-values fields)))
      (.then (fn [{:keys [proposal]}]
               (own-close! [id])
               (let [at (if (number? id) id :new)]
                 (js/setTimeout #(swap! state update-in [:ui :own at] dissoc :note) 15000)
                 (swap! state assoc-in [:ui :own at]
                        {:note (if proposal
                               (t "Saved. The coach is reviewing the days before and after your session. You'll see the suggested changes on the Plan page.")
                               (t "Saved."))}))
               (refresh!)))
      (.catch (fn [e] (swap! state update-in [:ui :own id] assoc :busy nil :error (.-message e))))))

(defn- own-remove! [[id]]
  (-> (api! "DELETE" (str "/api/plan/workouts/" id) nil)
      (.then #(set-hash! "#/plan"))))

(defn- ai-setting! [[task field value]]
  (let [current (some #(when (= task (:id %)) %)
                      (get-in @state [:data costs/settings-url :tasks]))]
    (swap! state dissoc :flash)
    (api! "PUT" (str costs/settings-url "/" task)
          (assoc (select-keys current [:line :effort :delivery :scope :with_credit]) field value :field (name field)))))

(defn- claude-limits! [_]
  (let [{:keys [ui data route]} @state
        edits (:claude-limits ui)
        value (fn [r field k] (get-in edits [(or (:name r) "") field] (k r)))]
    (swap! state dissoc :flash)
    (api! "PUT" costs/limits-url
          {:limits (vec (for [r (get-in data [(costs/url route) :limits :athletes])]
                          {:name        (:name r)
                           :daily_usd   (value r :daily :daily_usd)
                           :monthly_usd (value r :monthly :monthly_usd)}))})))

(defn- claude-check! [_]
  (swap! state assoc-in [:ui :claude-check] {:checking true})
  (-> (js/fetch "/api/claude/check" #js {:method "POST"})
      (.then #(.json %))
      (.then (fn [body]
               (let [{:keys [ok error claude]} (js->clj body :keywordize-keys true)]
                 (swap! state assoc-in [:ui :claude-check]
                        (if ok nil {:checking false :result error
                                    :still-out (boolean (:credits_out claude))}))
                 (poll-sync!))))
      (.catch #(swap! state assoc-in [:ui :claude-check]
                      {:checking false :result (.-message %)}))))

(defn- claude-key! [[op]]
  (let [path [:ui :claude-key]
        [method url body] (case op
                            :save   ["PUT" settings/key-url {:key (get-in @state (conj path :input))}]
                            :test   ["POST" "/api/claude/test" nil]
                            :remove ["DELETE" settings/key-url nil])
        done (fn [r]
               (swap! state #(-> %
                                 (assoc-in path (cond-> {:result (when (not= op :remove) r)}
                                                  (and (= op :save) (not (:ok r)))
                                                  (assoc :input (get-in % (conj path :input)))))
                                 (cond-> (:key r) (assoc-in [:data settings/key-url] (:key r)))
                                 (cond-> (= op :remove) (assoc-in [:data settings/key-url] r))))
               (poll-sync!))]
    (swap! state update-in path assoc :busy true :result nil)
    (-> (js/fetch url #js {:method method :headers #js {"Content-Type" "application/json"}
                           :body (when body (js/JSON.stringify (clj->js body)))})
        (.then (fn [res] (.then (.json res) #(let [r (js->clj % :keywordize-keys true)]
                                               (if (.-ok res) r {:ok false :error (:error r)})))))
        (.then done)
        (.catch #(done {:ok false :error (.-message %)})))))

;; the Tracestrack map key (Settings): saved per athlete in config.edn
(defn- map-key! [[op]]
  (let [path [:ui :map-key]
        body {:tracestrack (if (= op :save) (get-in @state (conj path :input)) "")}]
    (swap! state update-in path assoc :busy true :error nil)
    (-> (js/fetch settings/map-keys-url #js {:method "PUT" :headers #js {"Content-Type" "application/json"}
                                             :body (js/JSON.stringify (clj->js body))})
        (.then (fn [res] (.then (.json res) #(let [r (js->clj % :keywordize-keys true)]
                                               (if (.-ok res) r {:error (:error r)})))))
        (.then (fn [r]
                 (swap! state #(cond-> (assoc-in % path {:error (:error r)})
                                 (not (:error r)) (assoc-in [:data settings/map-keys-url] r)))))
        (.catch #(swap! state assoc-in path {:error (.-message %)})))))

;; Garmin login from Settings: email + password, then the code if Garmin sends one
(defn- garmin-login!
  "Logs in with what stands in the form's fields. The state may not have it: a password manager can fill them without an
  event. An empty field gets the focus instead."
  [[op]]
  (let [path   [:ui :garmin-login]
        fields (vec (js/document.querySelectorAll ".garmin-login input"))
        [a b]  (map #(.-value ^js %) fields)
        {:keys [email password code] :as typed} (case op
                                                  :login {:email a :password b}
                                                  :code  {:code a}
                                                  nil)
        empty-field (when (not= op :cancel) (first (filter #(str/blank? (.-value ^js %)) fields)))
        done (fn [{:keys [status error]}]
               (swap! state update-in path
                      #(case status
                         "ok"  {:done true}
                         "mfa" (assoc % :busy false :step :mfa :code "" :error error)
                         (assoc % :busy false :step nil :password "" :error error)))
               (poll-sync!))]
    (cond
      (= op :cancel) (do (swap! state assoc-in path {})
                         (js/fetch "/api/garmin/login" #js {:method "DELETE"}))
      empty-field    (.focus ^js empty-field)
      :else
      (do (swap! state update-in path merge typed {:busy true :error nil :done nil})
          (-> (if (= op :code)
                (post-json "/api/garmin/code" {:code code})
                (post-json "/api/garmin/login" {:email email :password password}))
              (.then done)
              (.catch #(done {:status "error" :error (.-message %)})))))))

;; Coros: off to the Coros sign-in page, which sends the browser back to Settings
(defn- coros-login! [_]
  (swap! state assoc-in [:ui :coros] {:busy true})
  (-> (post-json "/api/coros/login" {})
      (.then #(set! (.-location js/window) (:url %)))
      (.catch #(swap! state assoc-in [:ui :coros] {:error (.-message %)}))))

(defn- coros-disconnect! [_]
  (when (js/confirm (t "Disconnect Coros? The rides already loaded stay."))
    (-> (js/fetch "/api/coros/login" #js {:method "DELETE"})
        (.then #(do (swap! state assoc-in [:ui :coros] {}) (poll-sync!))))))

;; the installed app: update, data folder, restore, start with the computer
(defn- data-dir! [[mode]]
  (app-request! :data-dir "POST" "/api/app/data-dir"
                {:path (get-in @state [:ui :data-dir :input]) :use_existing (= :use mode)}))

(defn- autostart! [[on]]
  (-> (app-request! :autostart "PUT" "/api/app/autostart" {:on on})
      (.then #(when (map? %) (swap! state assoc-in [:data settings/app-url] %)))))

(defn- restore! [[backup-name from]]
  (when (js/confirm (t "Restore the backup from {0}? The current state is backed up first, and the app restarts." from))
    (app-request! :restore "POST" (str status/backup-url "/restore") {:name backup-name})))

(defn- restore-file! [[ev]]
  (let [file (some-> ^js ev .-target .-files (aget 0))]
    (when (and file
               (js/confirm (t "Restore the backup {0}? The current state is backed up first, and the app restarts." (.-name file))))
      (swap! state update-in [:ui :restore] assoc :busy true :error nil)
      (-> (js/fetch (str status/backup-url "/restore-upload")
                    #js {:method "POST" :body file :headers (clj->js (with-token {"Content-Type" "application/zip"}))})
          (.then (fn [res] (.then (.json res) #(if (.-ok res) % (throw (js/Error. (.-error %)))))))
          (.then (fn [_] (swap! state assoc-in [:ui :restore :busy] false) (restarting! :restore)))
          (.catch (fn [e]
                    (swap! state update-in [:ui :restore] assoc
                           :busy false :error (.-message e))))))))

(defn- quit! [_]
  (-> (js/fetch "/api/quit" #js {:method "POST"})
      (.then #(swap! state assoc :quit true :server-down true))))

;; ---------------------------------------------------------------------------
;; The guided setup (coach.views.setup)

(defn- setup-answer!
  "Saves the `changes` (coach.setup/after, or the wish for the season plan) one after the other and goes to `hash`, if
  any."
  [[changes hash]]
  (swap! state update-in [:ui :setup] assoc :busy? true :error nil)
  (when hash
    (js/window.scrollTo 0 0)
    (set-hash! hash))
  (-> (reduce (fn [before change]
                (.then before (fn [_] (-> (send-json "PUT" "/api/setup" change)
                                          (.then #(swap! state assoc-in [:sync :setup] %))))))
              (js/Promise.resolve) changes)
      (.catch #(swap! state assoc-in [:ui :setup :error] (t "Error: {0}" (.-message %))))
      (.then (fn [_]
               (swap! state assoc-in [:ui :setup :busy?] false)
               (when (seq changes)
                 (load-route! {:force true})
                 (poll-sync!))))))

(defn- setup-gear!
  "Adds each of `gears` ([choice gear]), one after the other. What is saved is no longer chosen, so that trying again
  after an error adds nothing twice."
  [[gears]]
  (swap! state update-in [:ui :setup] assoc :busy? true :error nil)
  (-> (reduce (fn [before [choice g]]
                (.then before (fn [_] (-> (post-json gear/url g)
                                          (.then #(swap! state update-in [:ui :setup :gear] disj choice))))))
              (js/Promise.resolve) gears)
      (.catch #(swap! state assoc-in [:ui :setup :error] (t "Error: {0}" (.-message %))))
      (.then (fn [_] (swap! state assoc-in [:ui :setup :busy?] false) (refresh!)))))

(defonce ^:private setup-begun (atom {}))

(defn- begin-with-setup!
  "Once after the app was opened on Today: on to the setup when it is under way or the athlete is new."
  []
  (let [{:keys [route sync]} @state]
    (when (and (:setup sync) (not (:looked? @setup-begun)))
      (swap! setup-begun assoc :looked? true)
      (when (and (= :today (:page route)) (empty? (:params route)) (setup-rules/opens? (:setup sync)))
        (.replace js/location "#/setup")))))

(defn- enter-setup!
  "On the setup page, once it is known what is done: chooses the step when the address has none, and notes that a new
  athlete has seen it."
  []
  (let [{:keys [route] {facts :setup} :sync} @state]
    (when (and facts (= :setup (:page route)))
      (when (and (nil? (:status facts)) (setup-rules/opens? facts) (not (:open? @setup-begun)))
        (swap! setup-begun assoc :open? true)
        (setup-answer! [[{:status "open"}] nil]))
      (when-not (setup/step-of route)
        (.replace js/location (setup/href (setup/begin facts)))))))

(defn- load-history! [_]
  (-> (js/fetch "/api/history" #js {:method "POST"})
      (.then (fn [_] (poll-sync!)))))

(defn- backup-started! [_]
  (doseq [ms [3000 10000 30000]] ; the download starts once the zip is written
    (js/setTimeout #(fetch! status/backup-url {:force true}) ms)))

(defn- heat-setting
  "An action that sets a heatmap setting, until the Map tab is opened again."
  [k]
  (fn [[v]]
    (swap! state assoc-in [:ui k] v)))

(defn- scroll-to! [[id]]
  (some-> (js/document.getElementById id)
          (.scrollIntoView #js {:behavior "smooth" :block "start"})))

(defn- back! [_]
  (if (> (.-length js/history) 1) (.back js/history) (set-hash! "#/")))

(defn- delete-activity!
  "Deletes an activity, only in this app, and leaves its page. What was loaded goes: it may be on any page."
  [[id activity-name]]
  (when (js/confirm (str (t "Delete “{0}” from this app?" activity-name) "\n\n"
                         (t "Garmin Connect and COROS keep it, and values from Garmin, such as training readiness, still count it. You can bring it back in Settings.")))
    (-> (send-json "DELETE" (str "/api/activities/" id) nil)
        (.then (fn [_]
                 (swap! state update :data select-keys [status/backup-url])
                 (back! nil)))
        (.catch #(swap! state assoc :flash (t "Error: {0}" (.-message %)))))))

(defn- on-enter
  "An action for a key event: runs `f` on Enter only."
  [f]
  (fn [[ev :as args]] (when (= "Enter" (.-key ev)) (f args))))

(defn- square-ui! [f & args] (apply swap! state update-in [:ui :squares] f args))

(defn- search-places!
  "Looks the place up by name; the answer is listed under the search field."
  []
  (let [q (str/trim (or (get-in @state [:ui :squares :q]) ""))]
    (when-not (str/blank? q)
      (square-ui! assoc :busy true :error nil)
      (-> (js/fetch (str "/api/peaks/search?q=" (js/encodeURIComponent q)))
          (.then (fn [res] (-> (.json res)
                               (.then (fn [body]
                                        (if (.-ok res)
                                          (square-ui! assoc :results (js->clj body :keywordize-keys true) :busy false
                                                      :error (when (zero? (.-length body)) (t "Nothing found")))
                                          (square-ui! assoc :busy false :error (.-error body))))))))
          (.catch #(square-ui! assoc :busy false :error (.-message %)))))))

(defn- pick-place!
  "Flies the map to a search result, outlines it and selects the squares it covers that aren't asked for yet."
  [i]
  (let [{:keys [squares bbox outline too_big]} (nth (get-in @state [:ui :squares :results]) i)
        asked (into #{} (comp (filter :requested) (map :square)) (get-in @state [:data peaks/squares-url :squares]))]
    (square-ui! (fn [m] (assoc m :outline outline :fly bbox :fly-id (inc (or (:fly-id m) 0))
                               :selected (set (remove asked squares))
                               :error (when too_big (t "That place is too big: zoom in and tap squares instead.")))))))

(declare handle)

(def actions
  "Action keyword -> function of the action's arguments. Replicant's event
  handlers dispatch these as data (see `dispatch`)."
  {:navigate          (fn [[h]] (set-hash! h))
   :replace-hash      (fn [[h]] (.replace js/location h)) ; no history entry of its own
   :set-param         set-param!
   :replace-params    replace-params!
   :set-ui            (fn [[k v]] (swap! state assoc-in [:ui k] v))
   :set-in-ui         (fn [args] (swap! state assoc-in (into [:ui] (butlast args)) (last args)))
   :api               api-action!
   :send-workout      send-workout!
   :own-save          own-save!
   :stretch-play      stretch-player/command!
   :sound             (fn [_] (sound/toggle!) (swap! state update-in [:ui :sound] not)) ; draws the switch again
   :own-close         own-close!
   :own-remove        own-remove!
   :delete-activity   delete-activity!
   :sync              (fn [_] (start-sync!))
   :sync-coros        (fn [_] (start-sync! "/api/coros/sync"))
   :ai-setting        ai-setting!
   :claude-limits     claude-limits!
   :claude-check      claude-check!
   :claude-key        claude-key!
   :map-key           map-key!
   :garmin-login      garmin-login!
   :garmin-login-key  (fn [[op ev]] (when (= "Enter" (.-key ev)) (garmin-login! [op])))
   :coros-login       coros-login!
   :coros-disconnect  coros-disconnect!
   :app-update        (fn [_] (app-request! :app-update "POST" "/api/app/update" nil))
   :data-dir          data-dir!
   :data-dir-cancel   (fn [_] (swap! state assoc-in [:ui :data-dir] {}))
   :autostart         autostart!
   :autostart-set     (fn [[v]] (autostart! [(= "on" v)]))
   :dismiss-notice    (fn [_] (-> (js/fetch "/api/app/notice" #js {:method "DELETE"})
                                  (.then #(fetch! settings/app-url {:force true}))))
   :restore           restore!
   :restore-file      restore-file!
   :quit              quit!
   :load-history      load-history!
   :setup-answer      setup-answer!
   :setup-gear        setup-gear!
   :backup-started    backup-started!
   :set-theme         (fn [[choice]] (set-theme! choice))
   :heat-show         (heat-setting :heat-show)
   :heat-pins         (heat-setting :heat-pins)
   :heat-peaks        (heat-setting :heat-peaks)
   :square-key        (on-enter (fn [_] (search-places!)))
   :square-search     (fn [_] (search-places!))
   :square-pick       (fn [[i]] (pick-place! i))
   :square-toggle     (fn [[k]] (swap! state update-in [:ui :squares :selected]
                                       #(let [s (or % #{})] (if (contains? s k) (disj s k) (conj s k)))))
   :square-clear      (fn [_] (swap! state assoc-in [:ui :squares :selected] #{}))
   :square-download   (fn [_] (let [sel (get-in @state [:ui :squares :selected])]
                                (swap! state assoc-in [:ui :squares :selected] #{})
                                (api! "POST" peaks/squares-url {:squares (vec sel)})))
   :show-peak         (fn [[lat lng]]
                        (heat/show-at! lat lng)
                        (swap! state assoc-in [:ui :heat-next] {:heat-peaks "on"}) ; or the peak would be hidden
                        (set-hash! "#/map"))
   :heat-dim          (heat-setting :heat-dim)
   :heat-base         (heat-setting :heat-base)
   :heat-colors       (heat-setting :heat-colors)
   :choose-splits     (fn [[id tab]] (swap! state assoc-in [:ui :splits] {:id id :tab tab}))
   ;; an element that acts like a button: Enter does what a click does
   :on-enter-key      (fn [[action ev]] (when (= "Enter" (.-key ev)) (handle action)))
   :cal-extend        (fn [[n]] (calendar/extend! state fetch! n))
   :cal-jump          (fn [[d]] (calendar/jump! state fetch! d))
   :cal-month         (fn [[m]] (calendar/jump! state fetch! (calendar/month-monday m)))
   :scroll-to         scroll-to!
   :to-metric         (fn [args] (to-metric! args))
   :scroll-top        (fn [_] (js/window.scrollTo 0 0))
   :back              back!
   :route             route-page/handle
   :strength          strength-page/handle
   :scroll-to-stage   (fn [_] (some-> (js/document.querySelector ".fig-stage")
                                      (.scrollIntoView #js {:behavior "smooth" :block "center"})))
   :route-key         (on-enter (fn [_] (route-page/handle [:name-save])))
   :flyover           flyover-map/command!
   :film              motion-film/command!
   :film-state        (fn [[changes]] (swap! state update-in [:ui :film] merge changes))
   :flyover-state     (fn [[changes]] (swap! state update-in [:ui :flyover] merge changes))
   ;; another film: what the one before was doing no longer holds
   :flyover-option    (fn [[k v]] (swap! state update-in [:ui :flyover]
                                         #(if (= v (get % k ({:shape "upright" :hide? true} k)))
                                            %
                                            (assoc (select-keys % [:shape :hide?]) k v))))
   :year-picture-save  (fn [_] (summary/download!))
   :year-picture-share (fn [_] (summary/share!))
   :arrange           arrange!
   :set-lang          (fn [[lang]] (set-lang! lang))
   :fuel-talk         fuel-talk!
   :fuel-test-save    fuel-test-save!
   :athlete-chat-send (fn [_] (send-athlete-chat!))
   :athlete-chat-key  (on-enter (fn [_] (send-athlete-chat!)))
   :athlete-chat-say  (tapped :athlete send-athlete-chat!)
   :use-proposal      use-proposal!
   :first-season      first-season!
   :coach-chat-send   (fn [_] (send-coach-chat!))
   :coach-chat-key    (on-enter (fn [_] (send-coach-chat!)))
   :coach-ask         (tapped :coach send-coach-chat!)
   :coach-adjust      coach-adjust!
   :athlete-summary   (fn [_] (summarise-athlete!))
   :athlete-upload    (fn [[ev]] (read-athlete-file! ev))})

(defn handle [[kind & args :as action]]
  (if-let [f (actions kind)]
    (f args)
    (js/console.warn "unknown action" (pr-str action))))

(defn- open-vital!
  "A click, or Enter/Space, on a dashboard card opens its history; a link
  inside the card (the \"?\") keeps its own job."
  [ev k]
  (when (and (not (some-> ev .-target (.closest "a")))
             (or (= "click" (.-type ev)) (#{"Enter" " "} (.-key ev))))
    (when (= "keydown" (.-type ev)) (.preventDefault ev))
    (handle [:set-param :vital k])))

(defn dispatch [event-data actions]
  (let [ev (:replicant/dom-event event-data)]
    (doseq [action actions :when action]
      (case (first action)
        :open-vital     (open-vital! ev (second action))
        :prevent-default (.preventDefault ev) ; a form sent by its actions instead
        ;; only a click on the backdrop itself, not one inside the card
        :backdrop-close (when (identical? (.-target ev) (.-currentTarget ev))
                          (handle (or (second action) [:set-param :vital nil])))
        (handle (cond
                  ;; the typed or chosen value inside a map of parameters
                  (= :replace-params (first action))
                  [:replace-params (update-vals (second action)
                                                #(if (= :event/target-value %) (.. ev -target -value) %))]
                  (= :event/target-value (last action)) (conj (vec (butlast action)) (.. ev -target -value))
                  (= :athlete-chat-key (first action))  [:athlete-chat-key ev]
                  (= :coach-chat-key (first action))    [:coach-chat-key ev]
                  (= :square-key (first action))        [:square-key ev]
                  (= :route-key (first action))         [:route-key ev]
                  (= :on-enter-key (first action))      [:on-enter-key (second action) ev]
                  (= :garmin-login-key (first action))  [:garmin-login-key (second action) ev]
                  (= :restore-file (first action))      [:restore-file ev]
                  (= :athlete-upload (first action))    [:athlete-upload ev]
                  :else action))))))

;; ---------------------------------------------------------------------------
;; Shell

(defn- nav-items
  "[id href title icon] of the menu's pages, in the athlete's order between Today and More."
  [{{{:keys [menu]} :pages} :layout}]
  (concat [["today" "#/" (i18n/tk "Today") :nav-home]]
          (for [id menu, {:keys [href title icon] :as page} layout/pages :when (= id (:id page))] [id href title icon])
          [["more" "#/more" (i18n/tk "More") :nav-more]]))

(defn- menu-page
  "The id of the menu's page that `page` belongs to: its own or, when that isn't in the menu, More."
  [page items]
  (let [id (case page
             (:activity :flyover :day :workout) "plan"
             :coach   "today"
             :routes  "map"
             (:metrics :recipes) "wiki"
             (:strength :stretching) "strength-mobility"
             (name page))]
    (if (some #(= id (first %)) items) id "more")))

(defn- calendar-view? [{:keys [route]}]
  (and (= :plan (:page route)) (= "calendar" (plan/view-of route))))

(defn- shell "Every page but the guided setup: the menu and the page." [{:keys [route loading] :as s}]
  (let [page (:page route)
        items  (nav-items s)
        active (menu-page page items)
        ;; what a phone's bar has no room for is under More there
        beyond (set (map first (drop (inc layout/phone-room) (butlast items))))]
    [:div.shell
     [:nav.side {:aria-label (t "Main") :style {:--tabs (str (- (count items) (count beyond)))}}
      [:div.brand [:span.logo] "Coach"]
      (for [[k href label icon] items]
        [:a {:replicant/key k :href href :title (t label)
             :class (remove nil? [(when (= k active) "active") (when (beyond k) "beyond")
                                  (when (and (= "more" k) (beyond active)) "holds-active")])
             :aria-current (when (= k active) "page")
             :on {:click [[:scroll-top]]}}
         (ui/nav-icon icon) [:span (t label)]])]
     [:main {:class (remove nil? [(when (and (seq loading) (not (and (calendar-view? s) (calendar/loaded? s)))
                                            (not (looking-back/keeps-shown? s)))
                                   "loading")
                                 (when (#{:map :routes} page) "wide")
                                 (when (= :plan page) "plan")
                                 (when (calendar-view? s) "cal")
                                 (when (#{:map :routes} page) "full")
                                 (when (not= "more" active) (if (beyond active) "menu-beyond" "menu-page"))])}
      (status/view s)
      (case page
        :day        (day/view s (first (urls route)) (:date route))
        :activity   (activity/view s (first (urls route)))
        :flyover    (flyover/view s (first (urls route)))
        :workout    (workout/view s (first (urls route)))
        :map        (heatmap/view s)
        :routes     (routes/view s)
        :plan       (plan/view s (urls route))
        :today      (today/view s (setup/today-card (:sync s)))
        :trends     (trends/view s)
        :athlete    (athlete/view s)
        :coach      (coach/view s)
        :more       (more/view s)
        :settings   (settings/view s (theme-choice))
        :metrics    (metrics/view s)
        :wiki       (wiki/view s)
        :peaks      (peaks/view s)
        :gear       (gear/view s)
        :strength-mobility (mobility/view s)
        :strength   (strength/view s)
        :eating     (eating/view s)
        :recipes    (recipes/view s)
        :stretching (stretching/view s)
        :year       (year/view s)
        :looking-back (looking-back/view s)
        :animations (animations/view s))]]))

(defn view [{:keys [route] :as s}]
  (if (= :setup (:page route)) (setup/view s) (shell s)))

(defn render! []
  (r/render (js/document.getElementById "app") (view @state)))

(defn- enter-route
  "The state on `route`. Coming to the Map tab from elsewhere (or loading it) puts its settings back to
  their defaults, plus what the link there asked for (`:heat-next`). A flyover begins with its own, and a film of an
  animation is of what was on the page."
  [s route]
  ;; an open gear dialog and a guided stretching routine, too, don't wait elsewhere
  (cond-> (-> (assoc s :route route) (update :ui dissoc :flyover :film :gear :eating-day :fuel-test :stretch-play
                                                     :stretch-fig :stretch-short? :setup)
              ;; nor the mistake a figure shows, an old error or an exercise being edited
              (update-in [:ui :strength] dissoc :fig :error :edit :adding))
    ;; a planned session opens the one it is; what was chosen on the Strength page holds while the athlete is on it
    (or (get-in route [:params :session]) (not= (:page route) (get-in s [:route :page])))
    (assoc-in [:ui :strength :session] (get-in route [:params :session]))
    ;; little time today says nothing about the next session
    (not= (:page route) (get-in s [:route :page])) (update-in [:ui :strength] dissoc :short?)
    ;; a "?" leads to one entry, which an earlier search could hide
    (and (= :metrics (:page route)) (get-in route [:params :m])) (update-in [:ui :metrics] dissoc :q)
    (and (= :map (:page route)) (not= :map (get-in s [:route :page])))
    (update :ui (fn [ui]
                  (-> (apply dissoc ui :heat-next (keys heatmap/defaults))
                      (merge (:heat-next ui)))))))

(defn- to-metric!
  "Goes to an entry of the Metrics page from another one. The route changes before the browser says so: the entry has to
  be on the page to scroll to it (a search can hide it), and the one before must not scroll to itself."
  [[id]]
  (swap! state enter-route (parse-route (str "#/metrics?m=" id)))
  (scroll-to! [(str "m-" id)]))

(defn on-hash! []
  (let [before (get-in @state [:route :page])
        route  (parse-route (.-hash js/location))]
    (swap! state enter-route route)
    (when (and (= :routes (:page route)) (not= :routes before)) (route-page/enter!))
    (when (= :setup (:page route))
      (enter-setup!)
      ;; what was done on another page since the last look
      (when (not= :setup before) (poll-sync!)))
    (when (= :strength (:page route)) (strength-page/enter!))
    ;; a tap saves the whole list, so it begins from what the other devices saved
    (when (or (arrange/editing? route) (and (= :setup (:page route)) (= "today" (setup/step-of route))))
      (load-layout!)))
  (load-route!))

(defn ^:dev/after-load reload! [] (render!))

(defn init []
  (r/set-dispatch! dispatch)
  (reset! heat/action-handler handle) ; the map popups' buttons
  (add-watch state ::render (fn [_ _ _ _] (render!)))
  (.addEventListener js/window "hashchange" on-hash!)
  ;; Esc closes the dashboard's open card, or an open gear dialog
  (.addEventListener js/window "keydown"
                     #(when (= "Escape" (.-key %))
                        (cond (get-in @state [:ui :gear])              (handle [:set-in-ui :gear nil])
                              (get-in @state [:ui :setup :feature])   (handle setup/close-feature)
                              (get-in @state [:route :params :vital]) (handle [:set-param :vital nil]))))
  (calendar/install! state fetch!)
  (route-page/install! state)
  (strength-page/install! state {:refresh! refresh! :go! set-hash!})
  (stretch-player/install! state api!)
  (apply-theme!)
  (set! (.. js/document -documentElement -lang) @i18n/lang)
  (load-lang!)
  (load-layout!)
  (.addEventListener js/window "pagehide" flush-layout!)
  ;; back on an app that stayed open: the menu may have been changed on another device
  (.addEventListener js/document "visibilitychange" #(when-not (.-hidden js/document) (load-layout!)))
  (.addEventListener system-dark "change" #(do (apply-theme!) (render!)))
  (on-hash!)
  ;; the loopback token, for the download link and the self-update request
  (-> (js/fetch "/api/token")
      (.then (fn [res] (when (.-ok res) (.json res))))
      (.then (fn [body] (when body (reset! ui/token (:token (js->clj body :keywordize-keys true))))))
      (.catch (fn [_] nil)))
  (fetch! status/backup-url)
  (poll-sync!)
  (render!))
