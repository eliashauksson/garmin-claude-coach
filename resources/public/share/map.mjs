// MapLibre GL for the page of a shared route: handed to coach.shared-page, which has run by now.
import * as maplibre from "/assets/maplibre-gl.mjs";
maplibre.setWorkerUrl("/assets/maplibre-gl-worker.mjs"); // the address the page has already asked for (coach.share-site)
window.coachSharedMap(maplibre);
