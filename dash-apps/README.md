# dash-apps

Dashboards that run inside the Dashpilot app, fed live car data.

| folder | |
|---|---|
| `web-*/` | web dashboards: `index.html`, `manifest.json`, `preview.jpg` |
| `rive/` | the Rive demo dashboard: built `.riv` file and its source |
| `rive-*/` | Rive dashboards: the `.riv`, `preview.jpg`, an optional `manifest.json`, and sources |
| `contest/` | [dash app contest](contest/README.md) rules |

## Getting data

The app sends a new state about 25 times a second.

| | delivery |
|---|---|
| Web, Android | calls `window.onCarStateUpdate()`; read values with `window.NativeCarState.getX()` / `isX()` |
| Web, iOS | calls `window.receiveMessage(state)` with a plain object |
| Rive | writes the same keys into the `DashViewModel` view model, see [Rive](#rive) |

A web app should handle both:

```js
const KEYS = ["egoSpeed", "gear", "leftBlinker", "rightBlinker", "isImperial"]; // the keys you use

function fromAndroid() {
  const n = window.NativeCarState, s = {};
  for (const k of KEYS) {
    const cap = k[0].toUpperCase() + k.slice(1);
    const m = k === "isImperial" ? k : n["get" + cap] ? "get" + cap : "is" + cap;
    s[k] = n[m]?.();
  }
  return s;
}

window.onCarStateUpdate = () => render(fromAndroid());
window.receiveMessage = (state) => render(state);
```

## DashState

What a dash app receives: the [CarState](#carstate) fields plus these phone and settings fields, all in one flat object.

| key | type | meaning |
|---|---|---|
| `currentTime` | ms since epoch | |
| `phoneBattery` | 0–100 | -1 = unknown |
| `isImperial` | bool | user prefers miles / °F |
| `darkMode` | bool | |
| `darkModeBackgroundGray` | 0–255 | background gray picked for dark mode |
| `showPhoneBattery`, `showCarBattery`, `showOdometer` | bool | user wants these visible |
| `alwaysOnBlindSpotMonitor` | bool | show blind spots even without a blinker |
| `renderQuality` | 1–3 | hint for expensive effects |
| `dataSourceType` | string | `"dashkit"`, `"websocket"`, `"demo"` |
| `speedCameraDistance` | meters | -1 = none nearby. **Android only** |

## CarState

Values not received yet are `0` / `false`. For speed limit, stop line and energy fields, 0 means unknown.

**Driving**

| key | type | meaning |
|---|---|---|
| `egoSpeed` | number | speed as the car displays it. Show as-is |
| `gear` | 0–4 | 0 unknown, 1 P, 2 R, 3 N, 4 D |
| `egoSteeringAngle` | degrees | steering wheel angle, negative = left |
| `leftBlinker`, `rightBlinker` | 0–2 | 0 off, 1 blinking (lamp dark), 2 blinking (lamp lit) |
| `anyDoorOpen` | 0/1 | |
| `doorOpenFL`, `doorOpenFR`, `doorOpenRL`, `doorOpenRR` | 0/1 | per door, 1 until the latch reports closed. **DashKit only** |
| `trunkOpen` | 0/1 | rear trunk latch. **DashKit only** |
| `trunkPosition` | degrees | powered liftgate angle, 0 when closed or not powered. **DashKit only** |
| `frunkOpen` | 0/1 | frunk latch, same rule as the doors (no position). **DashKit only** |
| `buckleStatus` | 0/1 | 1 = driver buckled |
| `odometer` | number | km, or miles when `isImperial` |

**ADAS**

| key | type | meaning |
|---|---|---|
| `adasOn` | bool | cruise / lane keeping engaged. Use this for "assist on": it works with every data source |
| `accSetSpeed` | number | cruise set speed, same unit as `egoSpeed` |
| `fusedSpeedLimit` | number | posted limit, in the user's unit |
| `leftBlindSpot`, `rightBlindSpot` | 0–2 | 0 clear, 1 vehicle, 2 vehicle + urgent |
| `trafficLightColor` | 0–3 | 0 none, 1 red, 2 green, 3 yellow |
| `stopLineDist` | meters | distance to the stop line |
| `changingLane` | bool | lane change in progress |
| `madsActive`, `experimentalMode` | bool | openpilot states. DashKit doesn't set them; they are `false` unless a WebSocket server or the demo sends them |
| `selfdriveActive` | bool | openpilot engaged, same as above. **iOS only** for web apps |

**Battery**

| key | type | meaning |
|---|---|---|
| `nominalEnergyRemaining`, `fullPackEnergy`, `energyBuffer` | kWh | charge = `(remaining - buffer) / (full - buffer)` |
| `powerLevel` | -100…100 | % of max regen (negative) or max discharge (positive) |
| `packVoltage` | V | |
| `packCurrent` | A | positive = discharging |
| `maxRegenPower`, `maxDischargePower` | kW | current limits |
| `packTMin`, `packTMax` | °C, or °F when `isImperial` | |

**Tyres** (Tesla via DashKit)

| key | type | meaning |
|---|---|---|
| `tpmsPressureFL`, `tpmsPressureFR`, `tpmsPressureRL`, `tpmsPressureRR` | bar | -1 = no reading |
| `tpmsTempFL`, `tpmsTempFR`, `tpmsTempRL`, `tpmsTempRR` | °C | -100 = no reading |
| `tpmsBattFL`, `tpmsBattFR`, `tpmsBattRL`, `tpmsBattRR` | V | sensor battery, -1 = no reading |

The app's CarState also has climate fields and the VIN; dash apps don't receive those yet.

## Raw CAN signals

A web app can read any signal in the car's DBC, without waiting for the app to add it to [CarState](#carstate). **DashKit only**, web apps only.

List the messages you need in `manifest.json`, by DBC message name:

```json
"canMessages": ["DI_torque", { "message": "BMS_status", "bus": 1 }]
```

A plain name is requested on every bus; the object form pins it to one bus (0 chassis, 1 vehicle) and saves room in the filter. While your app is on screen the DashKit forwards those messages on top of what the built-in dashboards use.

Then read signals by message and signal name:

```js
const torque = can_get["DI_torque"]["DI_torqueActual"];   // Nm, already scaled by the DBC
if (torque !== undefined) render(torque);
```

- A read returns a number with the DBC factor and offset applied, or `undefined` if the message is not in your manifest, the name is not in this car's DBC, or no frame has arrived yet. Enum signals return their numeric value.
- The value is decoded when you read it. Read inside your update handler (`onCarStateUpdate` / `receiveMessage`).
- Multiplexed signals work like any other: each one returns the value from the last frame that carried it.
- Legacy Model 3/Y and Juniper have different DBCs. A name that is missing from the connected car's DBC is skipped, so you can list both spellings.
- On iOS the first read of a signal returns `undefined` and the value follows on the next update.
- One filter holds about 125 ids for the app and your dash app together (about 60 on older DashKit firmware). If the list does not fit, your messages are dropped and the built-in data keeps working.

The DBC files are in [`dashpilot-android/app/src/main/assets/vehicles/tesla/`](../dashpilot-android/app/src/main/assets/vehicles/tesla/).

## Rive

A Rive dashboard gets the same [DashState](#dashstate) and [CarState](#carstate) keys as a web app, through a view model named `DashViewModel` (default instance) on the main artboard. Numbers are number properties, bools are boolean properties, `dataSourceType` is a string. Declare only the ones you use; the rest are skipped.

One difference: Rive numbers are 32-bit, so `currentTime` is **seconds since local midnight** (0–86399) instead of epoch milliseconds.

The app plays the file's default state machine and resizes the artboard to the screen (Fit = Layout): it is always **1080 units tall**, and its width follows the screen, from 1440 (4:3 tablet) to about 2340 (19.5:9 phone). Build the main artboard from layouts so it stretches.

[`rive/dash-demo/`](rive/dash-demo/) is a demo dashboard written in Rive markup. It declares every property, so it's a good starting point. `rive dash-apps/rive/dash-demo --once` with the [Rive CLI](https://rive.app) rebuilds `rive/dash_demo.riv`.

To try your own `.riv` on a phone, go to Settings → Developer → **Load Rive File**.

### Tesla interior ambient lighting

DashKit dashboards can bind these optional Rive properties:

| Property | Type | Value |
|---|---|---|
| `ambientLightingColor` | Color | Opaque interior accent color |
| `ambientLightingBrightness` | Number | Brightness percent, independently of color |
| `ambientLightingAvailable` | Boolean | Whether the app has received a valid lighting frame |

Use availability to select a fallback accent. Color and brightness come from the latest valid frame.

## Saving settings

Web apps get one string of storage, usually JSON.

| | Android | iOS |
|---|---|---|
| load | `NativeCarState.getAppData()`, `""` if none | `window.__DASHPILOT_APP_DATA__` |
| save | `NativeCarState.setAppData(string)` | `webkit.messageHandlers.appData.postMessage(string)` |
| pause the swipe-to-next-dashboard gesture while you drag | `NativeCarState.setEditing(bool)` | `webkit.messageHandlers.editing.postMessage(bool)` |

## Adding a web app to the apps

1. `dash-apps/web-<id>/` with `index.html`, `preview.jpg` (landscape, ~2:1) and a `manifest.json`:
   ```json
   { "$schema": "../manifest.schema.json", "manifestVersion": 1, "id": "<id>", "settings": ["useImperial", "darkMode"] }
   ```
   `id` is lowercase letters, digits and hyphens, matching the folder name. `settings` lists the display settings your app uses, so the app only offers those: `showPhoneBattery`, `showCarBattery`, `showOdometer`, `alwaysOnBlindSpotMonitor`, `useImperial`, `darkMode`, `renderQuality`, `darkModeBackgroundGray`. An optional `canMessages` list asks for [raw CAN signals](#raw-can-signals).
2. Add `web-<id>` to `DEFAULT_FOLDERS` in `scripts/sync-to-android.sh` and `scripts/sync-to-ios.sh`.
3. Android: an entry in `availableDashboards` (`datamodel/dash/DashboardConfig.kt`) and a `dashboard_name_<id>` string.
4. iOS: an entry in `availableDashboards` (`Models/DashboardConfig.swift`), `<id>` in `localApps` in `UI/WebDashView.swift`, and a `preview_<id>.imageset` in `Assets.xcassets` (copy an existing one).

`node scripts/validate-manifests.js` checks the manifests; CI runs it too.

## Adding a Rive dashboard to the apps

1. `dash-apps/rive-<id>/` with the `.riv` and a `preview.jpg`. If the dashboard uses GPU Canvas (scripted WGSL passes), also add a `manifest.json` that says so; the apps only turn GPU Canvas on for dashboards that declare it:
   ```json
   { "$schema": "../manifest.schema.json", "manifestVersion": 1, "id": "<id>", "settings": [], "requires": ["gpuCanvas"] }
   ```
2. Add `rive-<id>` to `RIVE_FOLDERS` in both sync scripts. They copy the `.riv` with its name lowercased and hyphens turned into underscores; that name, without `.riv`, is the entry's `url`.
3. Android: an entry in `availableDashboards` with `DashboardType.RIVE` and a `dashboard_name_<id>` string.
4. iOS: an entry in `availableDashboards` with `.rive`, and a `preview_<id>.imageset`.
