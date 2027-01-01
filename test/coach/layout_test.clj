(ns coach.layout-test
  "The expected orders are written by hand from the rules in coach.layout's docstrings."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [coach.api :as api]
            [coach.context :as context]
            [coach.db :as db]
            [coach.layout :as layout]
            [coach.layout-data :as layout-data]))

(def by-default
  "The menu, More and Today as they were before anything could be arranged (v1.31.0, Eating, Strength & mobility)."
  {:pages {:menu   ["plan" "trends" "map"]
           :more   ["athlete" "peaks" "looking-back" "strength-mobility" "gear" "eating" "year" "animations" "wiki"]
           :hidden []}
   :cards {:shown  ["takeaway" "today" "eating" "year" "cycle" "readiness" "sleep" "hrv" "rhr" "bb" "note" "feedback"
                    "gear" "week" "last"]
           :hidden ["race" "form"]}})

(def ^:private letters
  {:pages {:items  [{:id "a" :group :menu} {:id "b" :group :menu} {:id "c" :group :more} {:id "d" :group :more}
                    {:id "e" :group :more}]
           :groups [:menu :more :hidden]}})

(deftest nothing-chosen
  (doseq [part [:pages :cards] nonsense [nil {} [] "x" 7 {:menu "x" :shown 3}]]
    (is (= (part by-default) (layout/arrange part nonsense)) (str part " " (pr-str nonsense)))))

(deftest arranging
  (with-redefs [layout/parts letters]
    (let [arrange #(layout/arrange :pages %)]
      (testing "a complete choice stays as it is"
        (is (= {:menu ["d" "a"] :more ["c"] :hidden ["e" "b"]}
               (arrange {:menu ["d" "a"] :more ["c"] :hidden ["e" "b"]}))))
      (testing "ids that are gone or come again are dropped; the first place counts"
        (is (= {:menu ["b" "a"] :more ["c" "d"] :hidden ["e"]}
               (arrange {:menu ["b" "x" "a" "b"] :more ["c" "a" "d"] :hidden ["e" "c"]}))))
      (testing "a new one goes behind the nearest one before it that is in its default group"
        (is (= ["c" "d" "e"] (:more (arrange {:menu ["a" "b"] :more ["c" "e"] :hidden []}))))
        (is (= ["e" "c" "d"] (:more (arrange {:menu ["a" "b"] :more ["e" "c"] :hidden []}))) "also in another order")
        (is (= ["c" "e"] (:more (arrange {:menu ["d" "a" "b"] :more ["c"] :hidden []}))) "d has moved, so behind c"))
      (testing "and in front when there is none"
        (is (= ["c" "e"] (:more (arrange {:menu ["a" "b" "d"] :more ["e"] :hidden []})))))
      (testing "two new ones keep their order"
        (is (= {:menu ["a" "b"] :more ["c" "d" "e"] :hidden []} (arrange {:menu ["a" "b"] :more ["c"]})))))))

(deftest a-page-in-the-place-of-two
  (let [rest-of ["athlete" "peaks" "looking-back" "gear" "eating" "year" "animations" "wiki"]
        saved   (fn [menu more hidden] (layout/arrange :pages {:menu menu :more more :hidden hidden}))]
    (testing "a menu saved with Strength and Stretching: one entry, where the more visible of them was"
      (is (= {:menu ["plan" "strength-mobility" "trends" "map"] :more rest-of :hidden []}
             (saved ["plan" "stretching" "trends" "map"] (into ["strength"] rest-of) [])
             (saved ["plan" "strength" "trends" "map"] rest-of ["stretching"])))
      (is (= {:menu ["plan" "trends" "map"] :more (conj rest-of "strength-mobility") :hidden []}
             (saved ["plan" "trends" "map"] (conj rest-of "stretching") ["strength"])))
      (is (= {:menu ["plan" "trends" "map"] :more rest-of :hidden ["strength-mobility"]}
             (saved ["plan" "trends" "map"] rest-of ["strength" "stretching"])) "both hidden: it stays hidden"))
    (testing "a page opened before the update can still save"
      (is (nil? (layout/problem :pages {:menu ["plan" "stretching"] :more ["strength"]})))
      (is (some? (layout/problem :pages {:menu ["plan" "yoga"]}))))))

(deftest each-item-once
  (let [r (java.util.Random. 36)]
    (doseq [part [:pages :cards]
            :let [{:keys [items groups]} (layout/parts part) ids (map :id items)]
            _ (range 300)
            :let [pool     (vec (cons "gone" ids))
                  some-ids #(vec (repeatedly (.nextInt r 9) (fn [] (nth pool (.nextInt r (count pool))))))
                  choice   (into {} (for [g groups :when (.nextBoolean r)] [g (some-ids)]))
                  out      (layout/arrange part choice)]]
      (is (= (sort ids) (sort (mapcat out groups))) (pr-str choice))
      (is (= out (layout/arrange part out)) "arranging again changes nothing"))))

(deftest moving
  (is (= ["c" "b" "a"] (layout/swap ["a" "b" "c"] "a" "c")))
  (is (= {:menu ["a"] :more ["c" "b"] :hidden []} (layout/put {:menu ["a" "b"] :more ["c"] :hidden []} "b" :more)))
  (is (= {:menu ["a" "b"] :more []} (layout/put {:menu ["a" "b"] :more []} "a" :menu))
      "already there: keeps its place"))

(deftest the-lists-are-drawn
  (let [source #(slurp (io/file "src/cljs/coach" %))
        app    (source "app.cljs") icons (source "ui.cljs")]
    (testing "every page has a route"
      (doseq [{:keys [id href]} layout/pages]
        (is (= (str "#/" id) href))
        (is (some #(and (str/includes? % (str "\"" id "\" ")) (str/includes? % (str " :" id))
                        (str/includes? % "{:page"))
                  (str/split-lines app)) id)
        (is (some #(str/starts-with? (str/triml %) (str ":" id " ")) (str/split-lines app)) id)))
    (testing "every icon exists"
      (doseq [{:keys [icon id]} (concat layout/pages layout/cards)]
        (is (some #(str/includes? % (str icon " ")) (str/split-lines icons)) id)))
    (testing "Today draws every card"
      (let [today (source "views/today.cljs")
            card  (subs today (str/index-of today "(defn- card\n") (str/index-of today "(defn- cards\n"))]
        (doseq [{:keys [id]} layout/cards]
          (is (some #(re-find (re-pattern (str "^ +\\(?(\"\\w+\" )*\"" id "\"[ )]")) %) (str/split-lines card)) id))))))

(deftest today-set-out
  (testing "as it was before anything could be arranged"
    (is (= ["takeaway" "today" "offer" "year" [["sleep"]] "week"]
           (layout/rows (layout/with-offer ["takeaway" "today" "year" "sleep" "week"]))))
    (is (= ["today" ["readiness" ["sleep" "hrv" "rhr" "bb"]] "week"]
           (layout/rows ["today" "readiness" "sleep" "hrv" "rhr" "bb" "week"]))))
  (testing "readiness between the tiles stays between them"
    (is (= [[["sleep"] "readiness" ["hrv" "rhr"]]] (layout/rows ["sleep" "readiness" "hrv" "rhr"]))))
  (testing "tiles apart from each other are in rows of their own"
    (is (= [[["sleep"]] "week" [["hrv"]]] (layout/rows ["sleep" "week" "hrv"]))))
  (testing "no card is lost and none moves, whatever the order"
    (let [ids (map :id layout/cards) r (java.util.Random. 36)]
      (dotimes [_ 200]
        (let [order (java.util.ArrayList. ^java.util.Collection ids)]
          (java.util.Collections/shuffle order r)
          (is (= order (flatten (layout/rows order))))))))
  (testing "the offer without today's training"
    (is (= ["today" "eating" "offer" "year"] (layout/with-offer ["today" "eating" "year"])))
    (is (= ["today" "offer" "year" "eating"] (layout/with-offer ["today" "year" "eating"])) "eating isn't next")
    (is (= ["eating" "today" "offer"] (layout/with-offer ["eating" "today"])))
    (is (= ["offer" "year"] (layout/with-offer ["year"])))
    (is (= ["offer"] (layout/with-offer [])))))

(deftest the-route
  (let [ds   #(doto (db/datasource (str (java.io.File/createTempFile "coach-layout" ".db"))) db/migrate!)
        one  (context/with-athlete nil (let [d (ds)] #(api/app d)))
        anna (context/with-athlete "anna" (let [d (ds)] #(api/app d)))
        send (fn [app method body & [headers]]
               (let [r (app {:request-method method :uri "/api/layout"
                             :headers        (merge {"host" "127.0.0.1:8080"} headers)
                             :body           (some-> body json/write-str (.getBytes "UTF-8") io/input-stream)})]
                 [(:status r) (json/read-str (:body r) :key-fn keyword)]))
        mine (layout/put (:pages by-default) "peaks" :menu)]
    (is (= [200 by-default] (send one :get nil)))
    (is (= [200 (assoc by-default :pages mine)] (send one :put {:part "pages" :choice mine}) (send one :get nil)))
    (is (= [200 by-default] (send anna :get nil)) "the other athlete's stays")
    (is (= [400 {:error "Unknown page or card"}] (send one :put {:part "pages" :choice {:menu ["nothing"]}})))
    (is (= 400 (first (send one :put {:choice mine}))) "without a part")
    (is (= 400 (first (send one :put {:part "pages"}))) "without a choice: only null is the default")
    (is (= 403 (first (send one :put {:part "pages" :choice nil} {"origin" "https://example.com"}))) "another website")
    (is (= [200 (assoc by-default :pages mine)] (send one :get nil)) "nothing of that changed it")
    (is (= [200 by-default] (send one :put {:part "pages" :choice nil})) "back to the default")))

(deftest saving
  (let [dir   (.toFile (java.nio.file.Files/createTempDirectory
                        "coach-layout" (make-array java.nio.file.attribute.FileAttribute 0)))
        ds    #(doto (db/datasource (str (io/file dir %))) db/migrate!)
        one   (ds "one.db") other (ds "other.db")
        mine  (-> (:pages by-default) (layout/put "peaks" :menu) (layout/put "wiki" :hidden))]
    (is (= by-default (layout-data/current one)))
    (is (= (assoc by-default :pages mine) (layout-data/save! one {:part :pages :choice mine})
           (layout-data/current one)))
    (is (= by-default (layout-data/current other)) "each athlete has their own")
    (testing "what can't be is refused, and the saved choice stays"
      (doseq [[part choice] [[:pages {:menu ["nothing"]}] [:pages {:shown ["plan"]}] [:pages {:menu "plan"}]
                             [:pages ["plan"]] [:pages false] [:cards {:shown ["peaks"]}] [:other {}] [nil nil]]]
        (is (thrown? clojure.lang.ExceptionInfo (layout-data/save! one {:part part :choice choice}))
            (pr-str part choice)))
      (is (= mine (:pages (layout-data/current one)))))
    (testing "the parts are kept apart"
      (let [today (layout/put (:cards by-default) "last" :hidden)]
        (is (= {:pages mine :cards today} (layout-data/save! one {:part :cards :choice today})))))
    (testing "the default isn't kept, so a later one applies"
      (is (= (:pages by-default) (:pages (layout-data/save! one {:part :pages :choice nil}))))
      (is (nil? (db/state-json one :layout_pages)))
      (layout-data/save! one {:part :cards :choice (:cards by-default)})
      (is (nil? (db/state-json one :layout_cards))))
    (testing "a broken value counts as none"
      (db/set-state! one :layout_pages "{\"menu\": 5")
      (is (= by-default (layout-data/current one)))
      (db/set-state! one :layout_pages "[1]")
      (is (= by-default (layout-data/current one))))))

(deftest the-strip-covers-nothing-on-the-map
  ;; on a wide screen the menu is a strip at the map's left edge, as tall as the menu is long; 12 + 56 px wide
  (let [css  (slurp (io/resource "public/css/app.css"))
        left (fn [control]
               (some (fn [[_ selector px]] (when (str/includes? selector control) (parse-long px)))
                     (re-seq #"(?m)^  (\.shell:has\(main\.full\) [^{\n]*)\{ left: (\d+)px; \}" css)))]
    (doseq [control [".map-overlay" ".map-sides" ".map-peaks"]]
      (is (< (+ 12 56) (or (left control) 0)) control))))

(deftest the-map-s-credits-are-below-its-buttons-on-a-phone
  ;; the route builder's buttons at the right: 12 px from the top, 44 px each
  (let [css     (slurp (io/resource "public/css/app.css"))
        source  (slurp (io/file "src/cljs/coach/views/routes.cljs"))
        buttons (count (re-seq #"\(button " (second (re-find #"(?s)\(defn- views (.*?)\n\n" source))))
        top     (parse-long (second (re-find #"\.route-map \.maplibregl-ctrl-bottom-right \{ top: (\d+)px" css)))]
    (is (pos? buttons))
    (is (< (+ 12 (* 44 buttons)) top))))

(deftest the-map-ends-where-a-phone-s-screen-does
  ;; 100vh is the height without the browser's bars, 100dvh what is visible: with the bars on the screen (Safari on an
  ;; iPhone), a page of at least 100vh ends below the screen, and the map's lower controls with it
  (let [css   (slurp (io/resource "public/css/app.css"))
        shell (second (re-find #"(?m)^  \.shell:has\(main\.full\) \{([^}]*)\}" css))]
    (is (str/includes? css "\n.shell { display: flex; flex-wrap: wrap; min-height: 100vh; }"))
    (is (str/includes? shell " height: 100dvh;"))
    (is (str/includes? shell " min-height: 0;"))))
