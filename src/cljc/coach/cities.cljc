(ns coach.cities
  "Pure. Large cities and capitals, and the great circles between them: the One way animation lays a time frame's
  kilometres end to end from one of them. The places are Natural Earth's populated places at 1:110 m (public domain).
  The German and French names, where they differ, were written by hand.")

(def ^:private rows
  "[id latitude longitude name], and the German and French names where one differs."
  [["abidjan" 5.32 -4.02 "Abidjan"]
   ["abu-dhabi" 24.47 54.37 "Abu Dhabi"]
   ["abuja" 9.05 7.49 "Abuja"]
   ["accra" 5.55 -0.22 "Accra"]
   ["addis-ababa" 9.04 38.70 "Addis Ababa" "Addis Abeba" "Addis-Abeba"]
   ["algiers" 36.77 3.05 "Algiers" "Algier" "Alger"]
   ["amman" 31.95 35.93 "Amman"]
   ["amsterdam" 52.35 4.91 "Amsterdam"]
   ["andorra" 42.51 1.53 "Andorra" "Andorra la Vella" "Andorre-la-Vieille"]
   ["ankara" 39.93 32.86 "Ankara"]
   ["antananarivo" -18.91 47.51 "Antananarivo"]
   ["apia" -13.84 -171.77 "Apia"]
   ["ashgabat" 37.95 58.38 "Ashgabat" "Aschgabat" "Achgabat"]
   ["asmara" 15.33 38.93 "Asmara"]
   ["astana" 51.18 71.43 "Astana"]
   ["asuncion" -25.29 -57.63 "Asunción"]
   ["athens" 37.99 23.73 "Athens" "Athen" "Athènes"]
   ["atlanta" 33.74 -84.37 "Atlanta"]
   ["auckland" -36.85 174.76 "Auckland"]
   ["baghdad" 33.34 44.39 "Baghdad" "Bagdad" "Bagdad"]
   ["baguio" 16.43 120.57 "Baguio"]
   ["baku" 40.40 49.86 "Baku" "Baku" "Bakou"]
   ["bamako" 12.65 -8.00 "Bamako"]
   ["bandar-seri-begawan" 4.88 114.93 "Bandar Seri Begawan"]
   ["bangkok" 13.75 100.51 "Bangkok"]
   ["bangui" 4.37 18.56 "Bangui"]
   ["banjul" 13.45 -16.59 "Banjul"]
   ["basseterre" 17.30 -62.72 "Basseterre"]
   ["beijing" 39.90 116.39 "Beijing" "Peking" "Pékin"]
   ["beirut" 33.87 35.51 "Beirut" "Beirut" "Beyrouth"]
   ["belgrade" 44.82 20.47 "Belgrade" "Belgrad" "Belgrade"]
   ["belmopan" 17.25 -88.77 "Belmopan"]
   ["bengaluru" 12.97 77.56 "Bengaluru"]
   ["berlin" 52.52 13.40 "Berlin"]
   ["bern" 46.92 7.47 "Bern" "Bern" "Berne"]
   ["bishkek" 42.88 74.58 "Bishkek" "Bischkek" "Bichkek"]
   ["bissau" 11.87 -15.60 "Bissau"]
   ["bloemfontein" -29.12 26.23 "Bloemfontein"]
   ["bogota" 4.60 -74.09 "Bogotá"]
   ["brasilia" -15.78 -47.92 "Brasília"]
   ["bratislava" 48.15 17.12 "Bratislava"]
   ["brazzaville" -4.26 15.28 "Brazzaville"]
   ["bridgetown" 13.10 -59.62 "Bridgetown"]
   ["brussels" 50.84 4.33 "Brussels" "Brüssel" "Bruxelles"]
   ["bucharest" 44.44 26.10 "Bucharest" "Bukarest" "Bucarest"]
   ["budapest" 47.50 19.08 "Budapest"]
   ["buenos-aires" -34.61 -58.43 "Buenos Aires"]
   ["bujumbura" -3.38 29.36 "Bujumbura"]
   ["cairo" 30.05 31.25 "Cairo" "Kairo" "Le Caire"]
   ["canberra" -35.28 149.13 "Canberra"]
   ["cape-town" -33.92 18.43 "Cape Town" "Kapstadt" "Le Cap"]
   ["caracas" 10.50 -66.92 "Caracas"]
   ["casablanca" 33.60 -7.62 "Casablanca"]
   ["castries" 14.01 -60.99 "Castries"]
   ["chengdu" 30.67 104.07 "Chengdu"]
   ["chicago" 41.85 -87.64 "Chicago"]
   ["chisinau" 47.01 28.86 "Chișinău"]
   ["colombo" 6.93 79.86 "Colombo"]
   ["conakry" 9.53 -13.68 "Conakry"]
   ["copenhagen" 55.68 12.56 "Copenhagen" "Kopenhagen" "Copenhague"]
   ["cotonou" 6.36 2.40 "Cotonou"]
   ["dakar" 14.72 -17.48 "Dakar"]
   ["damascus" 33.50 36.30 "Damascus" "Damaskus" "Damas"]
   ["dar-es-salaam" -6.80 39.27 "Dar es Salaam" "Daressalam" "Dar es Salam"]
   ["denver" 39.74 -104.99 "Denver"]
   ["dhaka" 23.73 90.41 "Dhaka"]
   ["dili" -8.56 125.58 "Dili"]
   ["djibouti" 11.60 43.15 "Djibouti" "Dschibuti" "Djibouti"]
   ["dodoma" -6.18 35.75 "Dodoma"]
   ["doha" 25.29 51.53 "Doha"]
   ["dubai" 25.21 55.29 "Dubai" "Dubai" "Dubaï"]
   ["dublin" 53.35 -6.26 "Dublin"]
   ["dushanbe" 38.56 68.77 "Dushanbe" "Duschanbe" "Douchanbé"]
   ["freetown" 8.47 -13.24 "Freetown"]
   ["funafuti" -8.52 179.22 "Funafuti"]
   ["gaborone" -24.65 25.91 "Gaborone"]
   ["geneva" 46.21 6.14 "Geneva" "Genf" "Genève"]
   ["georgetown" 6.80 -58.17 "Georgetown"]
   ["guatemala-city" 14.62 -90.53 "Guatemala City" "Guatemala-Stadt" "Guatemala"]
   ["hanoi" 21.04 105.85 "Hanoi" "Hanoi" "Hanoï"]
   ["harare" -17.82 31.04 "Harare"]
   ["hargeisa" 9.56 44.07 "Hargeisa"]
   ["havana" 23.13 -82.37 "Havana" "Havanna" "La Havane"]
   ["helsinki" 60.16 24.93 "Helsinki"]
   ["hong-kong" 22.31 114.18 "Hong Kong" "Hongkong" "Hong Kong"]
   ["honiara" -9.44 159.95 "Honiara"]
   ["houston" 29.74 -95.35 "Houston"]
   ["islamabad" 33.69 73.08 "Islamabad"]
   ["istanbul" 41.02 28.97 "Istanbul"]
   ["jakarta" -6.17 106.83 "Jakarta"]
   ["jerusalem" 31.78 35.21 "Jerusalem" "Jerusalem" "Jérusalem"]
   ["johannesburg" -26.17 28.03 "Johannesburg"]
   ["juba" 4.83 31.58 "Juba" "Juba" "Djouba"]
   ["kabul" 34.52 69.18 "Kabul" "Kabul" "Kaboul"]
   ["kampala" 0.32 32.58 "Kampala"]
   ["kathmandu" 27.72 85.31 "Kathmandu" "Kathmandu" "Katmandou"]
   ["khartoum" 15.59 32.53 "Khartoum" "Khartum" "Khartoum"]
   ["kigali" -1.95 30.06 "Kigali"]
   ["kingston" 17.98 -76.77 "Kingston"]
   ["kingstown" 13.16 -61.22 "Kingstown"]
   ["kinshasa" -4.33 15.31 "Kinshasa"]
   ["kolkata" 22.57 88.37 "Kolkata"]
   ["kuala-lumpur" 3.14 101.69 "Kuala Lumpur"]
   ["kuwait-city" 29.37 47.98 "Kuwait City" "Kuwait-Stadt" "Koweït"]
   ["kyiv" 50.44 30.51 "Kyiv" "Kyjiw" "Kyiv"]
   ["kyoto" 35.03 135.75 "Kyoto"]
   ["la-paz" -16.50 -68.15 "La Paz"]
   ["laayoune" 27.15 -13.20 "Laayoune" "El Aaiún" "Laâyoune"]
   ["lagos" 6.45 3.39 "Lagos"]
   ["libreville" 0.39 9.46 "Libreville"]
   ["lilongwe" -13.98 33.78 "Lilongwe"]
   ["lima" -12.05 -77.05 "Lima"]
   ["lisbon" 38.72 -9.15 "Lisbon" "Lissabon" "Lisbonne"]
   ["ljubljana" 46.06 14.51 "Ljubljana"]
   ["lome" 6.13 1.22 "Lomé"]
   ["london" 51.50 -0.12 "London" "London" "Londres"]
   ["los-angeles" 34.05 -118.23 "Los Angeles"]
   ["luanda" -8.84 13.23 "Luanda"]
   ["lusaka" -15.41 28.28 "Lusaka"]
   ["luxembourg" 49.61 6.13 "Luxembourg" "Luxemburg" "Luxembourg"]
   ["madrid" 40.40 -3.69 "Madrid"]
   ["majuro" 7.10 171.38 "Majuro"]
   ["malabo" 3.75 8.78 "Malabo"]
   ["male" 4.17 73.51 "Malé"]
   ["managua" 12.15 -86.27 "Managua"]
   ["manama" 26.24 50.58 "Manama"]
   ["manila" 14.61 120.98 "Manila" "Manila" "Manille"]
   ["maputo" -25.95 32.59 "Maputo"]
   ["maseru" -29.32 27.48 "Maseru"]
   ["mbabane" -26.32 31.13 "Mbabane"]
   ["melbourne" -37.82 144.97 "Melbourne"]
   ["melekeok" 7.49 134.63 "Melekeok"]
   ["mexico-city" 19.44 -99.13 "Mexico City" "Mexiko-Stadt" "Mexico"]
   ["miami" 25.79 -80.23 "Miami"]
   ["minsk" 53.90 27.56 "Minsk"]
   ["mogadishu" 2.07 45.36 "Mogadishu" "Mogadischu" "Mogadiscio"]
   ["monaco" 43.74 7.41 "Monaco"]
   ["monrovia" 6.31 -10.80 "Monrovia"]
   ["monterrey" 25.67 -100.33 "Monterrey"]
   ["montevideo" -34.91 -56.19 "Montevideo"]
   ["moroni" -11.70 43.24 "Moroni"]
   ["moscow" 55.75 37.61 "Moscow" "Moskau" "Moscou"]
   ["mumbai" 19.07 72.88 "Mumbai"]
   ["muscat" 23.59 58.38 "Muscat" "Maskat" "Mascate"]
   ["n-djamena" 12.12 15.05 "N'Djamena"]
   ["nairobi" -1.28 36.81 "Nairobi"]
   ["nassau" 25.08 -77.35 "Nassau"]
   ["naypyidaw" 19.77 96.12 "Naypyidaw"]
   ["new-delhi" 28.60 77.20 "New Delhi" "Neu-Delhi" "New Delhi"]
   ["new-york" 40.72 -74.00 "New York"]
   ["niamey" 13.52 2.11 "Niamey"]
   ["nicosia" 35.17 33.37 "Nicosia" "Nikosia" "Nicosie"]
   ["nouakchott" 18.09 -15.98 "Nouakchott"]
   ["nuku-alofa" -21.14 -175.22 "Nuku'alofa"]
   ["osaka" 34.69 135.50 "Osaka"]
   ["oslo" 59.92 10.75 "Oslo"]
   ["ottawa" 45.42 -75.70 "Ottawa"]
   ["ouagadougou" 12.37 -1.53 "Ouagadougou"]
   ["palikir" 6.92 158.15 "Palikir"]
   ["panama-city" 8.97 -79.53 "Panama City" "Panama-Stadt" "Panama"]
   ["paramaribo" 5.84 -55.17 "Paramaribo"]
   ["paris" 48.86 2.35 "Paris"]
   ["phnom-penh" 11.55 104.91 "Phnom Penh"]
   ["podgorica" 42.47 19.27 "Podgorica"]
   ["port-au-prince" 18.54 -72.34 "Port-au-Prince"]
   ["port-louis" -20.17 57.50 "Port Louis"]
   ["port-moresby" -9.46 147.19 "Port Moresby"]
   ["port-of-spain" 10.65 -61.52 "Port-of-Spain" "Port of Spain" "Port-d'Espagne"]
   ["port-vila" -17.73 168.32 "Port Vila"]
   ["porto-novo" 6.48 2.62 "Porto-Novo"]
   ["prague" 50.09 14.42 "Prague" "Prag" "Prague"]
   ["praia" 14.92 -23.52 "Praia"]
   ["pretoria" -25.70 28.23 "Pretoria"]
   ["pristina" 42.67 21.17 "Pristina"]
   ["pyongyang" 39.02 125.75 "Pyongyang" "Pjöngjang" "Pyongyang"]
   ["quito" -0.21 -78.50 "Quito"]
   ["rabat" 34.03 -6.84 "Rabat"]
   ["reykjavik" 64.14 -21.94 "Reykjavík"]
   ["riga" 56.95 24.10 "Riga"]
   ["rio-de-janeiro" -22.91 -43.21 "Rio de Janeiro"]
   ["riyadh" 24.63 46.72 "Riyadh" "Riad" "Riyad"]
   ["rome" 41.90 12.48 "Rome" "Rom" "Rome"]
   ["roseau" 15.30 -61.39 "Roseau"]
   ["saint-george-s" 12.05 -61.74 "Saint George's"]
   ["saint-john-s" 17.12 -61.85 "Saint John's"]
   ["san-francisco" 37.78 -122.40 "San Francisco"]
   ["san-jose" 9.93 -84.08 "San José"]
   ["san-marino" 43.94 12.44 "San Marino" "San Marino" "Saint-Marin"]
   ["san-salvador" 13.70 -89.22 "San Salvador"]
   ["sanaa" 15.36 44.20 "Sanaa"]
   ["santiago" -33.44 -70.65 "Santiago" "Santiago de Chile" "Santiago"]
   ["santo-domingo" 18.47 -69.93 "Santo Domingo" "Santo Domingo" "Saint-Domingue"]
   ["sao-paulo" -23.56 -46.63 "São Paulo"]
   ["sao-tome" 0.34 6.73 "São Tomé"]
   ["sarajevo" 43.85 18.38 "Sarajevo"]
   ["seoul" 37.57 127.00 "Seoul" "Seoul" "Séoul"]
   ["shanghai" 31.22 121.43 "Shanghai"]
   ["singapore" 1.29 103.85 "Singapore" "Singapur" "Singapour"]
   ["skopje" 42.00 21.43 "Skopje"]
   ["sofia" 42.69 23.31 "Sofia"]
   ["stockholm" 59.32 18.07 "Stockholm"]
   ["sucre" -19.04 -65.26 "Sucre"]
   ["suva" -18.13 178.44 "Suva"]
   ["sydney" -33.87 151.21 "Sydney"]
   ["taipei" 25.04 121.57 "Taipei" "Taipeh" "Taipei"]
   ["tallinn" 59.43 24.73 "Tallinn"]
   ["tarawa" 1.34 173.02 "Tarawa"]
   ["tashkent" 41.30 69.27 "Tashkent" "Taschkent" "Tachkent"]
   ["tbilisi" 41.73 44.79 "Tbilisi" "Tiflis" "Tbilissi"]
   ["tegucigalpa" 14.10 -87.22 "Tegucigalpa"]
   ["tehran" 35.67 51.42 "Tehran" "Teheran" "Téhéran"]
   ["tel-aviv" 32.08 34.77 "Tel Aviv"]
   ["the-hague" 52.08 4.27 "The Hague" "Den Haag" "La Haye"]
   ["thimphu" 27.47 89.64 "Thimphu"]
   ["tirana" 41.33 19.82 "Tirana"]
   ["tokyo" 35.69 139.75 "Tokyo" "Tokio" "Tokyo"]
   ["toronto" 43.66 -79.39 "Toronto"]
   ["tripoli" 32.89 13.18 "Tripoli" "Tripolis" "Tripoli"]
   ["tunis" 36.80 10.18 "Tunis"]
   ["ulaanbaatar" 47.92 106.91 "Ulaanbaatar" "Ulaanbaatar" "Oulan-Bator"]
   ["urumqi" 43.81 87.57 "Ürümqi"]
   ["vaduz" 47.13 9.52 "Vaduz"]
   ["valletta" 35.90 14.51 "Valletta" "Valletta" "La Valette"]
   ["valparaiso" -33.05 -71.62 "Valparaíso"]
   ["vancouver" 49.28 -123.12 "Vancouver"]
   ["victoria" -4.62 55.45 "Victoria"]
   ["vienna" 48.20 16.36 "Vienna" "Wien" "Vienne"]
   ["vientiane" 17.97 102.60 "Vientiane"]
   ["vilnius" 54.68 25.32 "Vilnius"]
   ["warsaw" 52.23 21.01 "Warsaw" "Warschau" "Varsovie"]
   ["washington-d-c" 38.90 -77.01 "Washington, D.C."]
   ["wellington" -41.29 174.78 "Wellington"]
   ["windhoek" -22.57 17.08 "Windhoek"]
   ["yamoussoukro" 6.82 -5.28 "Yamoussoukro"]
   ["yangon" 16.79 96.16 "Yangon" "Rangun" "Rangoun"]
   ["yaounde" 3.87 11.51 "Yaoundé"]
   ["yerevan" 40.18 44.51 "Yerevan" "Jerewan" "Erevan"]
   ["zagreb" 45.80 16.00 "Zagreb"]])

(def cities "The cities as {:id :lat :lon :en :de :fr}, by id."
  (mapv (fn [[id lat lon en de fr]] {:id id :lat lat :lon lon :en en :de (or de en) :fr (or fr en)}) rows))

(def ^:private by-id (into {} (map (juxt :id identity)) cities))
(defn city "The city with `id`, nil for none." [id] (by-id id))

(def earth-km "The Earth's radius as a sphere." 6371.0)
(def around-km "Once around the Earth." (* 2 Math/PI earth-km))

(defn- rad [deg] (* deg (/ Math/PI 180)))
(defn- deg [r] (* r (/ 180 Math/PI)))

(defn- unit
  "A place as a point on the unit sphere."
  [{:keys [lat lon]}]
  (let [a (rad lat) o (rad lon)]
    [(* (Math/cos a) (Math/cos o)) (* (Math/cos a) (Math/sin o)) (Math/sin a)]))

(defn- dot [a b] (reduce + (map * a b)))
(defn- length [a] (Math/sqrt (dot a a)))
(defn- cross [[a b c] [d e f]] [(- (* b f) (* c e)) (- (* c d) (* a f)) (- (* a e) (* b d))])

(defn- angle [a b] (Math/atan2 (length (cross a b)) (dot a b)))

(defn distance-km "Between two places {:lat :lon}, along the great circle." [a b]
  (* earth-km (angle (unit a) (unit b))))

(defn nearest "The city nearest to a place." [place]
  (apply min-key #(distance-km place %) cities))

(defn target
  "Of `choices`, without `start` itself, the one whose distance from it is closest to `km`."
  ([start km] (target start km cities))
  ([start km choices]
   (apply min-key #(abs (- km (distance-km start %))) (remove #(= (:id start) (:id %)) choices))))

(defn along
  "[lat lon] after `km` on the great circle from `start` towards `end`, which goes on beyond it."
  [start end km]
  (let [a (unit start)
        b (unit end)
        ;; the direction at the start: what of b stands at right angles to a
        d (map - b (map #(* (dot a b) %) a))
        d (map #(/ % (length d)) d)
        r (/ km earth-km)
        [x y z] (map + (map #(* (Math/cos r) %) a) (map #(* (Math/sin r) %) d))]
    [(deg (Math/atan2 z (Math/sqrt (+ (* x x) (* y y))))) (deg (Math/atan2 y x))]))

(defn passed
  "Of `choices` the ones the line of `km` from `start` towards `end` passes within `near-km`, as {:city :km}, :km where
  on the line that is, in this order. They lie at least `apart-km` from each other and from both ends of the line; the
  ones nearest to it come first. Only the first time around counts."
  ([start end km near-km apart-km] (passed start end km near-km apart-km cities))
  ([start end km near-km apart-km choices]
   (let [a    (unit start)
         n    (cross a (unit end))
         n    (map #(/ % (length n)) n)
         side (cross n a) ; the direction at the start
         turn (* 2 Math/PI)
         on   (for [c choices
                    :let [p     (unit c)
                          off   (* earth-km (abs (Math/asin (max -1.0 (min 1.0 (dot n p))))))
                          angle (Math/atan2 (dot side p) (dot a p))
                          at    (* earth-km (if (neg? angle) (+ turn angle) angle))]
                    :when (and (<= off near-km) (<= apart-km at (- (min km around-km) apart-km)))]
                {:city c :km at :off off})]
     (->> (reduce (fn [kept c] (if (every? #(>= (abs (- (:km c) (:km %))) apart-km) kept) (conj kept c) kept))
                  [] (sort-by :off on))
          (sort-by :km)
          (mapv #(dissoc % :off))))))
