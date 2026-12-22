(ns coach.coros-auth-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [coach.coros-auth :as auth]))

(deftest the-login-checks-its-state
  (let [dir       (.toFile (java.nio.file.Files/createTempDirectory
                            "coach-coros" (make-array java.nio.file.attribute.FileAttribute 0)))
        file      (io/file dir "coach" "coros.json")
        exchanged (atom [])
        refused?  (fn [answer]
                    (try (auth/finish-login! answer) false
                         (catch clojure.lang.ExceptionInfo e
                           (= "The Coros login was interrupted. Please start again." (ex-message e)))))
        start!    #(second (re-find #"[?&]state=([^&]+)" (:url (auth/start-login! "http://127.0.0.1/cb"))))]
    (with-redefs-fn {#'auth/discover! (constantly {:authorization_endpoint "https://coros.test/login"
                                                   :registration_endpoint  "https://coros.test/register"
                                                   :token_endpoint         "https://coros.test/token"
                                                   :resource               "https://coros.test/mcp"})
                     #'auth/post      (fn [url _ payload _]
                                        (if (= "https://coros.test/register" url)
                                          {:status 201 :body {:client_id "client"}}
                                          (do (swap! exchanged conj payload)
                                              {:status 200 :body {:access_token "a" :refresh_token "r"}})))}
      #(binding [auth/*token-file* (str file)]
         (auth/disconnect!)
         (testing "no login was started"
           (is (refused? {:state "made-up" :code "c"}))
           (is (refused? {:code "c"}) "nor is a missing state the missing login's"))
         (let [state (start!)]
           (testing "a login was started"
             (is (refused? {:state "made-up" :code "c"}) "a wrong state")
             (is (refused? {:code "c"}) "none")
             (is (refused? {:state "" :code "c"}))
             (is (empty? @exchanged) "no code was exchanged")
             (is (not (.exists file)) "and nothing stored"))
           (testing "its own state"
             (is (= {:ok true} (auth/finish-login! {:state state :code "c"})))
             (is (= 1 (count @exchanged)))
             (is (auth/connected?)))
           (testing "works once"
             (is (refused? {:state state :code "c"}))
             (is (= 1 (count @exchanged)))))))))
