---
name: car-data
description: Trace or change DashPilot CAN decoding, CarState fields, web and Rive dashboard bindings, DashKit commands, VehicleControl opcodes or automation settings across iOS and Android.
---

# Car data and DashKit commands

Use the sections that apply. A new signal, a dashboard binding and a command are different changes. Follow [AGENTS.md](../../../AGENTS.md) for scope, permissions and build commands. Examples: `df4639a` (accelerator pedal) and `c6b2a26` (Signal Off).

Paths below use [A/](../../../dashpilot-android/app/src/main/java/com/softwiredtech/dashpilot/) for Android sources and [I/](../../../dashpilot-ios/dashpilot/) for iOS sources.

## CAN signals

1. Find the message and signal in `bus_1_tesla_vehicle.dbc` (legacy) and `new_gen_juniper.dbc` (Juniper). Add missing `BO_`/`SG_` entries only for supported variants. Keep each changed DBC byte-identical (`cmp`) in `dashpilot-android/app/src/main/assets/vehicles/tesla/` and `I/Resources/vehicles/tesla/`.
2. **Confirm the bus per variant.** Both buses load the same DBC for a given car. Use the existing [Tesla mappers](../../../bridge/car/cars/tesla.h), firmware routing or a recorded frame, not the DBC filename. For example, `UI_hvacRequest` is on bus 1 for `TeslaDashKitMapper` and bus 0 for `TeslaJuniperMapper`.
3. Decode in the mapper with `cp.get(bus, "MSG", "SIG")`, not a second parser in Kotlin or Swift. A missing frame can look like zero. When zero is valid, check availability (see TPMS `getRaw`). For multiplexed messages, update only on the matching page.
4. The [subscription probe](../../../bridge/car/can_subscriptions.h) runs a fresh mapper, usually without frames. Read each message unconditionally or gate on that same message, never another message's value. In `can_subscriptions_test.cpp`, check the expected `(bus, ID)` and change counts only when the number of distinct pairs changes.
5. Check firmware support. Link the firmware PR if forwarding needs a change. Document unsupported variants rather than guessing values or adding speculative fallbacks.

## CarState and dashboard bindings

- **Native layout:** add the field in [car_state.h](../../../bridge/car/car_state.h). Append its offset and `toArray` slots after the last group; preserve all existing indices. Update C++ `FIELD_COUNT`, `A/datamodel/dash/CarState.kt` and `A/vehicle/CanFrameDecoder.kt` (`arrayToCarState`). Keep Kotlin defaults for missing WebSocket keys.
- **Layout tests:** search for `FIELD_COUNT` in `dashpilot-android/app/src/test` and `dashpilot-android/bridge/tests`. Update expected totals in `TapGestureBindingTest.kt`, `tesla_tap_gesture_test.cpp` and `tesla_accel_pedal_test.cpp` without moving old offsets. Check that the new slot maps to the intended field.
- **iOS:** update `BridgeCarState` in `bridge/bridge_ios.h`, `carStateToBridge` in `bridge/bridge_ios.cpp`, and `I/Models/CarState.swift` (property, bridge initializer and `init(from decoder:)` with `decodeIfPresent` and a matching default). Keep the header C-compatible.
- **Units:** follow the [dashboard contract](../../../dash-apps/README.md#carstate). Convert only user-unit-dependent fields in both `toImperial()` methods. Preserve missing values and availability flags. `egoSpeed` is already in display units, `stopLineDist` stays in metres and TPMS temperatures stay in °C.
- **Demo:** use representative values in both `DemoDataSource` implementations. For new `DashState` properties, check `A/ui/DashboardPreviewScreen.kt` too.
- **Web, if exposed:** update `A/js/CarStateBridge.kt` (`@Volatile` field, `update()`, no-argument `@JavascriptInterface` getter `getX()` or `isX()`) and the JSON in `I/JS/CarStateBridge.swift`. Check web-compose's `core/host.js` (`NATIVE_GETTERS`) and `core/signals.js`.
- **Rive, if exposed:** update `A/datamodel/dash/DashValues.kt`, `I/Models/DashValues.swift` and `dash-apps/rive/dash-demo/viewmodel.rml`. Document the public key, unit and unavailable value in the dash-apps README. Expose interpreted values, not raw bits or private identifiers.

## Commands and automations

- Match the firmware's `vehicle_control.h` in `A/ble/VehicleControl.kt` and `I/BLE/VehicleControl.swift` (`[opcode][value_lo][value_hi]`). Match `gestureValue` to `multi_finger_action_t`. Preserve `ControlAction.id`, `CarModel` IDs and preference keys; migrate stored values if necessary.
- Apply the same data source, gear and firmware checks on both platforms. Add the first supported version to `FirmwareFeature`. For regen commands and gestures, also check the SET opcode in the status frame.
- Use a fresh Park sample from the current connection for closures and firmware installs. A cached dashboard value or an unknown gear cannot authorize either action. Check Park again at dispatch.
- Route user commands through `CommandFeedback`. Match each response to its own write. Never replay a one-shot action.
- **Durable settings:** on Android, store the preference in `DashboardPrefs.kt`, load it in `ConnectionViewModel.loadAutomations()`, save and send changes in `update*()` and re-sync in `connect()`. On iOS, use `@AppStorage`, send on change and update `resyncDashKitAutomations()`. Match defaults everywhere, including when a key has never been written.
- **Temporary limits:** never persist or re-send a value the firmware clears on its own, such as the regen limit. Clear stale session state on disconnect.
- Android accepts one GATT operation at a time. Use `DashKitBleManager`'s retry helpers for setup operations, not delayed replay of car actions. On iOS, leave the BLE queue before calling `VehicleControl.send`; `characteristic()` calls `queue.sync`.

## Verify the affected path

- For decoding, run the bridge host tests and Android binding tests. Prefer real recorded frames in `dashpilot-android/bridge/tests/` and register new host tests in the adjacent `CMakeLists.txt`.
- For public bindings, check web and Rive on both platforms with Demo, including missing data and both unit settings. For durable settings, check a fresh install, an offline edit and reconnect.
- Real decoding, firmware behavior and connectivity need a car and DashKit. Obtain explicit approval before live operation; otherwise report validation as pending. Record the phone, car, firmware and what was actually verified.
