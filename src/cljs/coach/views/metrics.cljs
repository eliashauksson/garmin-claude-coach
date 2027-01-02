(ns coach.views.metrics
  "The Metrics page: what every number in the app means, where it comes from
  and what a given value tells you, written for someone with no sports
  background. Searchable. The texts are in coach.wiki.metrics-daily and
  coach.wiki.metrics-training, listed in coach.wiki.pages."
  (:require [clojure.string :as str]
            [coach.i18n :refer [t tk]]
            [coach.ui :as ui]
            [coach.wiki.pages :as pages]))

;; An entry's :more, in the order it is shown: [key label]
(def ^:private detail-labels
  [[:formula (tk "The formula")]
   [:known (tk "What Garmin says about it")]
   [:worked (tk "Worked example")]
   [:moves (tk "What moves it")]
   [:limits (tk "Where it misleads")]
   [:used (tk "How the coach uses it")]])

;; ---------------------------------------------------------------------------
;; Search

(defn- norm-char
  "One character without accents, lower case, with sub- and superscripts as normal digits. One in, one out,
  so that positions in a normalised text match the original."
  [c]
  (let [d (str/replace (.normalize c "NFKD") #"[̀-ͯ]" "")]
    (if (seq d) (subs d 0 1) c)))

(defn norm
  "`s` for comparing: lower case, no accents (ü = u, é = e), ₂ = 2. Same length as `s`. Every key typed in the search
  sends all texts through here, so plain letters skip `norm-char`."
  [s]
  (str/replace (str/lower-case (str s)) #"[^\x00-\x7f]" norm-char))

(defn words
  "The words of a search text, normalised."
  [q]
  (vec (remove str/blank? (str/split (norm q) #"\s+"))))

(defn- texts
  "Everything a search looks at for an entry, in the current language."
  [group {:keys [name what how read levels example more]}]
  (concat (map t [(:title group) name what how read])
          (when example [(t example)])
          (keep #(some-> (get more (first %)) t) detail-labels)
          (map (comp t first) (:links more))
          (mapcat (fn [[rng meaning]] [(t rng) (t meaning)]) levels)))

(defn matches?
  "True when every word of `ws` is somewhere in the entry (or in its group's title)."
  [ws group entry]
  (or (empty? ws)
      (let [hay (norm (str/join "\n" (texts group entry)))]
        (every? #(str/includes? hay %) ws))))

(defn- occurrences
  "[start end] of each place the normalised word `w` occurs in the normalised text `n`."
  [n w]
  (loop [from 0, acc []]
    (let [i (.indexOf n w from)]
      (if (neg? i) acc (recur (+ i (count w)) (conj acc [i (+ i (count w))]))))))

(defn highlight
  "`s` as a vector of strings and [:mark …] where a word of `ws` occurs, to splice into an element."
  [s ws]
  (if (empty? ws)
    [s]
    (let [n      (norm s)
          merged (reduce (fn [acc [a b]]
                           (if-let [[a0 b0] (peek acc)]
                             (if (<= a b0) (conj (pop acc) [a0 (max b b0)]) (conj acc [a b]))
                             (conj acc [a b])))
                         [] (sort (mapcat #(occurrences n %) ws)))
          [out pos] (reduce (fn [[out pos] [a b]] [(conj out (subs s pos a) [:mark (subs s a b)]) b])
                            [[] 0] merged)]
      (vec (remove #{""} (conj out (subs s pos)))))))

(defn- hl [tag ws s] (into [tag] (highlight s ws)))

;; ---------------------------------------------------------------------------
;; View

(def ^:private names
  "id -> name, for the \"see also\" links."
  (into {} (for [g pages/metrics, i (:items g)] [(:id i) (:name i)])))

(defn- source-pill [src]
  (case src
    :garmin (ui/pill "--blue" (t "From Garmin"))
    :app    (ui/pill "--green" (t "Calculated by the app"))
    nil))

(defn- detail
  "An entry's :more, closed unless there is a search (`ws`): what it found may be in here."
  [ws more]
  [:details.metric-more {:open (boolean (seq ws))}
   [:summary (t "More detail")]
   [:dl
    (for [[k label] detail-labels
          :when (k more)]
      (list [:dt {:replicant/key (str k "-label")} (t label)]
            (hl :dd ws (t (k more)))))
    (when (seq (:links more))
      (list [:dt {:replicant/key "links-label"} (t "Read more")]
            [:dd {:replicant/key "links"}
             (interpose ", " (for [[label url] (:links more)]
                               (into [:a {:replicant/key url :href url :target "_blank" :rel "noopener"}]
                                     (highlight (t label) ws))))]))]])

(defn- entry
  "One metric. The one a \"?\" link pointed to (`target`) is highlighted and
  scrolled to when the page opens. Words of `ws` (a search) are marked."
  [target ws {:keys [id name src what how read levels example more see]}]
  [:div.metric (cond-> {:id (str "m-" id) :replicant/key id}
                 (= id target) (assoc :class "target"
                                      :replicant/on-mount (ui/scroll-on-mount "center")))
   [:div.metric-head (hl :h3 ws (t name)) (source-pill src)]
   (hl :p ws (t what))
   [:dl
    [:dt (t "How it's worked out")] (hl :dd ws (t how))
    [:dt (t "What it means for you")] (hl :dd ws (t read))]
   (when (seq levels)
     (into [:dl.metric-levels]
           (mapcat (fn [[rng meaning]] [(hl :dt ws (t rng)) (hl :dd ws (t meaning))]))
           levels))
   (when example (hl :p.metric-example ws (t example)))
   (when more (detail ws more))
   (when (seq see)
     [:p.metric-see (t "See also") ": "
      (interpose ", "
                 (for [i see]
                   [:a {:replicant/key i :href (str "#/metrics?m=" i)
                      ;; a search could hide the entry
                      :on {:click [[:set-in-ui :metrics :q ""] [:scroll-to (str "m-" i)]]}}
                   (t (names i))]))])])

(defn- search-box [q n]
  [:div.metric-search
   [:input.note {:type "search" :value (or q "") :placeholder (t "Search the metrics")
                 :aria-label (t "Search the metrics")
                 :on {:input [[:set-in-ui :metrics :q :event/target-value]]}}]
   (when-not (str/blank? q)
     [:span.sub (if (zero? n) (t "No metric matches \"{0}\"." q) (t "{0} found" n))
      " " [:button.pill {:on {:click [[:set-in-ui :metrics :q ""]]}} (t "Clear")]])])

(defn view [{:keys [route] :as s}]
  (let [q       (get-in s [:ui :metrics :q])
        ws      (words q)
        target  (get-in route [:params :m])
        shown   (for [g pages/metrics
                      :let [items (filter #(matches? ws g %) (:items g))]
                      :when (seq items)]
                  (assoc g :items items))
        n       (reduce + (map (comp count :items) shown))]
    [:div {:style {:display "contents"}}
     [:div.page-head [:div.title (ui/back-link "#/wiki" (t "← Wiki")) [:h1 (t "Metrics")]]]
     (ui/card {}
              [:p
               (t "What each number in the app means, where it comes from and what a reading tells you. Values marked \"From Garmin\" are Garmin's own, shown as they come. Values marked \"Calculated by the app\" are worked out here from your activities, including rides from Coros.")]
              (search-box q n)
              (when (empty? ws)
                [:div.pills (ui/jump-pills (for [{:keys [id title]} pages/metrics] [(str "g-" id) title]))]))
     (for [g shown]
       [:section.card.metric-group {:replicant/key (:id g) :id (str "g-" (:id g))}
        [:h2.section-title (t (:title g))]
        [:p.sub (t (:intro g))]
        (map (partial entry target ws) (:items g))])]))
