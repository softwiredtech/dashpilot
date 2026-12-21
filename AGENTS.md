# Agent guidelines

Read [README.md](./README.md) first for the repo layout, builds and contribution rules. Keep PRs small and prefix titles with the affected areas (`[android]`, `[ios]`, `[dash-apps]`, `[bridge]`).

## Working agreements

- Reviews are read-only unless the user asks for fixes. Stay in scope, preserve local changes and flag unrelated issues separately.
- Get permission before committing, pushing, changing a PR or publishing attachments. Never operate a real vehicle or send live car commands without explicit approval.
- Keep iOS and Android aligned in the same PR, including strings, colors and feature gates. Explain platform exceptions and missing German or Hungarian translations.
- Reuse existing code paths. Give each value one owner and comment on non-obvious constraints, not routine code.

## Task checklists

Read the relevant checklist before starting, even if your tool doesn't load skills automatically:

- [car-data](./.claude/skills/car-data/SKILL.md) — CAN signals, `CarState`, dashboard bindings, DashKit commands and automations.
- [hig-review](./.claude/skills/hig-review/SKILL.md) — design, accessibility and UX reviews, or verification of UI changes. Capture the baseline before editing UI.
- [github-attachments](./.claude/skills/github-attachments/SKILL.md) — inspect reviewer media or attach before/after screenshots and videos. Never commit PR media.

## Conventions

- **UI:** use `.dashFont` and 44 × 44 pt targets on iOS, `sp` and 48 × 48 dp on Android. Keep the dark palettes in sync. Label controls, respect safe areas and localize strings in `Localizable.xcstrings` and `res/values/strings.xml`.
- **Commands:** use `CommandFeedback`. Check `FirmwareFeature` for firmware-dependent actions. Require a fresh Park signal for doors and both trunks. Ask first for door unlatch and frunk commands. The powered rear trunk uses one button for both directions and needs no dialog.
- **Persistence:** preserve stored IDs and keys or migrate them. Re-sync durable settings on connect, never one-shot commands or temporary limits.
- **Decoding:** use the shared C++ mappers and update both apps' DBC copies. The Android `CarState` array is append-only.
- **Connection:** tabs, rotation and previews must not restart the live `ConnectionViewModel` session. Clear session state on link loss. On Android take `applicationContext` before launching long-lived work.
- **Bluetooth:** serialize Android GATT operations. On iOS, don't call `VehicleControl.send` from the BLE queue; it synchronously dispatches back to that queue.
- **Rendering:** stop screen-specific work off screen. On iOS use a fresh `dashStateStream()` per consumer; reading `latestDashState` in `body` redraws at the frame rate.
- **Dash apps:** edit [dash-apps/](./dash-apps/README.md), not synced copies. Regenerate web-compose widgets with `node scripts/build-compose-widgets.js`.
- **Builds:** register new bridge sources in Android CMake and the Xcode project. Check [CI's Xcode version](./.github/workflows/ios-build.yml) before using newer APIs. Keep experimental tools under Settings › Developer.

## Verification

Run checks for the affected areas. Prefer focused regression tests using existing infrastructure. A green build doesn't mean tests ran.

- **Android:** in `dashpilot-android`, run `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintVitalRelease`.
- **iOS:** build the `dashpilot` scheme for an iPhone simulator. For UI changes, run the affected screens on both platforms and include matching before/after screenshots in the PR.
- **Bridge:** in `dashpilot-android/bridge`, run `cmake -S . -B build-host && cmake --build build-host && ctest --test-dir build-host --output-on-failure`.
- **Dash apps:** run `node scripts/validate-manifests.js` and `node scripts/build-compose-widgets.js --check` from the repo root.

Use Settings › Developer › Data source › Demo for UI checks. Demo cannot validate real decoding, commands or connectivity. Report what ran, devices and firmware used, and any pending checks, including real-car validation.
