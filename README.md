# Remind me

An Android app that rings when you get close to a place you saved.

Save a place by pasting a Google Maps link or by tapping the map. Pick a distance (100 m, 250 m, 500 m, 1 km, or anything from 50 m to 5 km), and the app sounds an alarm or shows a notification once you are inside that circle. No account and no server: places stay on the phone.

<p>
  <img src="docs/screenshots/map.png" width="200" alt="Map with saved places and their alarm circles">
  <img src="docs/screenshots/list.png" width="200" alt="List of saved places">
  <img src="docs/screenshots/place.png" width="200" alt="A place's alarm settings">
  <img src="docs/screenshots/add.png" width="200" alt="Adding a place picked on the map">
</p>

## How it works

- **UI:** one HTML page (`www/index.html`) in a [Capacitor](https://capacitorjs.com/) shell. The map is [MapLibre GL](https://maplibre.org/) with [OpenFreeMap](https://openfreemap.org/) tiles, so no API key is needed.
- **Links:** full Google Maps links are parsed in the page (`!3d!4d`, `?q=`, `@lat,lon`, `/place/Name`). Short `maps.app.goo.gl` links are followed natively, and only to Google hosts.
- **Watching:** a foreground location service (`NearbyService.java`) takes a fix every 20 s or 20 m and asks `Engine.java` whether to ring. The engine:
  - never rings on the first fix after a start, so a restart inside a circle stays quiet;
  - ignores fixes worse than 400 m accuracy;
  - uses 75 m of hysteresis, so standing on the edge does not ring repeatedly;
  - waits 30 minutes before the same place can ring again.
- **Alarm:** a full-screen alarm with Snooze (10 min) and Stop that stops by itself after 2 minutes (`Alerts.java`, `AlarmActivity.java`).

## Build

Needs Node, JDK 21 and the Android SDK (platform 35).

```
npm install
npx cap sync android
cd android && ./gradlew assembleDebug
```

The APK lands in `android/app/build/outputs/apk/debug/`.

## Credits

Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, tiles by OpenFreeMap. MapLibre GL JS is bundled under its BSD 3-Clause licence (`www/vendor/maplibre/LICENSE.txt`).
