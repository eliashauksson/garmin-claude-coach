(ns coach.reach
  "Pure. Whether the page reaches the server, from its regular checks (coach.app/poll-sync!), in the app's state: one
  that fails (`:missed?`) may be a phone whose connection is just coming back, the second in a row means the server
  can't be reached (`:server-down`).")

(defn missed
  "The state after a check got no answer."
  [{:keys [missed?] :as s}]
  (cond-> (assoc s :missed? true) missed? (assoc :server-down true)))

(defn back?
  "Did checks go unanswered before the one that was just answered? What the page asked for meanwhile failed too."
  [{:keys [missed? server-down]}]
  (boolean (or missed? server-down)))

(defn next-check
  "Milliseconds until the next check."
  [{:keys [restarting missed? server-down sync]}]
  (cond restarting                                 1500
        (or (:running sync) (:translating sync))   3000
        (and missed? (not server-down))            4000
        :else                                      30000))
