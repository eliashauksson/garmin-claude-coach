;; The app for the smoke test, cut off from logins, sync, Claude and downloads. Run through serve.sh.
(require 'coach.api 'coach.api.jobs 'coach.claude)
(assert (.endsWith (str (System/getProperty "user.home")) "out/smoke/home") "needs its own home: no logins")
(assert (.endsWith (str (System/getenv "HOME")) "out/smoke/home") "the Garmin and COROS servers read HOME")
(assert (.contains (str (System/getenv "COACH_DATA_DIR")) "/out/smoke/") "only made-up data")
(assert (not (coach.claude/api-key?)) "no Claude key here")
(alter-var-root #'coach.api.jobs/peaks-soon! (constantly (fn [_] nil)))
(coach.api/start! {:port (parse-long (System/getenv "PORT")) :sync? false}) (println "READY")
