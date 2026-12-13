# Remind me

An Android app that rings when you get close to a place you saved.

Save a place by pasting a Google Maps link or by tapping the map. Pick a distance (100 m, 250 m, 500 m, 1 km, or anything from 50 m to 5 km), and the app sounds an alarm or shows a notification once you are inside that circle. No account and no server: places stay on the phone.

## Using it

### 1. The map

Every saved place is a pin in its category's colour, with a dashed circle showing how close you have to get before it rings. Your own position is the blue dot. A gray pin is a place whose alarm is off.

Tap a pin to see how far away it is, open it in Google Maps, or go to its details.

**Example:** you saved the pharmacy near home. On the way back you see it is 246 m away and its alarm is on, so it will ring when you walk past.

<img src="docs/screenshots/map.png" width="260" alt="Map with saved places and their alarm circles">

### 2. The list

The same places as a list. Each row shows the category, the distance that triggers the alarm, and whether the alarm is on. The bell turns a place's alarm on or off; the arrow opens the place in Google Maps.

**Example:** you only get your hair cut once a month, so you tap the bell next to Barber. It turns gray and stops ringing, but the place stays saved for next time.

<img src="docs/screenshots/list.png" width="260" alt="List of saved places">

### 3. A place's settings

Tap a place to change it: rename it, pick a distance (100 m, 250 m, 500 m, 1 km, or Custom from 50 m to 5 km on the slider), choose an alarm or a quiet notification, and pick the ringtone. A Save button appears once something changes.

**Example:** the bookshop is on a street you only pass on foot, so 200 m is enough warning. Choose Custom and slide to 200 m.

<img src="docs/screenshots/place.png" width="260" alt="A place's alarm settings">

### 4. Tapping the map

A place does not have to be on Google Maps. Tap any empty spot on the map and a card asks "Add an alarm here?". "Add alarm" opens the Add screen with that spot already filled in; "Not now" closes the card. Tapping a saved pin shows that place's card instead.

**Example:** your dry cleaner has no Google Maps listing. Find its building on the map and tap it.

<img src="docs/screenshots/tap.png" width="260" alt="Tapping the map: Add an alarm here?">

### 5. Adding a place

Paste a Google Maps link, or come here from a tap on the map. Then give the place a name, a category and a distance, and save.

**Example:** after tapping the dry cleaner's building, name it "Dry cleaner", keep 250 m and save. Next time you pass, you are reminded to pick up your shirts.

<img src="docs/screenshots/add.png" width="260" alt="Adding a place picked on the map">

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
