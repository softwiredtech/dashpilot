---
name: hig-review
description: Review DashPilot screens against Apple's Human Interface Guidelines and Android Material conventions. Use for HIG, accessibility, design or UX reviews and verification of UI changes. Report findings by default.
---

# HIG review

**Review only unless the user requests fixes.** Follow [AGENTS.md](../../../AGENTS.md). Don't edit files, publish screenshots or change a PR as part of a review.

## Choose the scope first

- **Targeted review:** identify the requested screens or changed component and their counterparts on both platforms. Check the affected states and layouts, not the entire app.
- **Full audit:** for an app-wide request or a change to shared navigation or layout, cover Drive, Commands, Automations, Settings, Settings › DashKit, Battery, Climate and the driving dashboard.
- **Before editing UI:** capture the baseline on both platforms. Record the commit, device, data source, orientation, text size and screen state so the after shots are comparable. If no baseline is available, say so.

Start with [SwiftUI views](../../../dashpilot-ios/dashpilot/UI/), [iOS control views](../../../dashpilot-ios/dashpilot/Models/VehicleControls.swift), [Compose screens](../../../dashpilot-android/app/src/main/java/com/softwiredtech/dashpilot/ui/) and [dash apps](../../../dash-apps/) as relevant.

## Check each affected screen

**Layout and navigation**

- Keep essential content and controls clear of the notch, Dynamic Island, home indicator and camera cutout. Test portrait and landscape for layout changes. On iPhone Duo check folded and unfolded layouts, including the trailing status strip.
- On iOS, measure safe areas on a view that respects them; `GeometryReader` under `.ignoresSafeArea()` can report zero. Use the system tab bar in portrait and on foldables, and the custom rail on other landscape iPhones.
- Check titles, back navigation, tapping the selected tab to return to the root and a visible way out of the driving dashboard. Changing digit counts shouldn't move units or controls.
- In Compose, avoid intrinsic sizing above `BoxWithConstraints` or another `SubcomposeLayout`. Omit a disabled `clickable` if its parent must still receive a long press.

**Text, color and accessibility**

- Use `.dashFont(size, weight:)` on iOS and `sp` on Android. At the largest text size, allow wrapping or scrolling rather than clipping.
- Keep the app dark through startup and transitions. Match `UI/Theme/DashTheme.swift` to `ui/theme/Color.kt`. Measure contrast: at least 4.5:1 for normal text and 3:1 for large text and essential icons. Use `dashOnAccent` / `OnAccentColor` on accent green.
- Convey state with more than color. Verify VoiceOver and TalkBack labels, units, roles, selected states, headings, reading order and row grouping. Keep independent controls separately reachable.
- Localize strings on both platforms and flag missing German and Hungarian translations.

**Controls and safety**

- Check 44 × 44 pt / 48 × 48 dp touch targets, including trailing icons. Offer a visible or accessible alternative to gestures such as long-press pinning.
- If the actual state is unknown, use explicit actions instead of a guessed toggle. Explain why a control is unavailable.
- Check the confirmation dialogs for destructive actions, door unlatch and the frunk. The powered rear trunk uses the same command to open and close. It needs no dialog.
- Check that doors and both trunks require a fresh Park signal, including pinned controls. Check that a gear change blocks an open confirmation dialog. Check the same restriction before a firmware transfer starts.
- Check command feedback (haptic and visible failure) without operating a real vehicle. Bluetooth permission prompts need context and a recovery path if denied or switched off.

## Verify and report

1. Build and run the affected screens using the [project checks](../../../AGENTS.md#verification) and Demo data. If runtime checks are unavailable, label the review static and list what's unverified.
2. For a full audit, use a current iPhone, an iPhone Duo in both poses and an Android emulator with a cutout. Check both dashboard orientations. Exercise large text and the platform screen reader on affected screens.
3. Verify disconnection and disabled controls in a **Release** build when relevant. Debug bypasses connection checks in iOS `ControlsView.swift` and Android `ControlScreen.kt`. Demo alone doesn't prove release behavior.
4. If fixes were requested, make the smallest aligned change, repeat the checks and capture matching after shots. Use [github-attachments](../github-attachments/SKILL.md) for authorized PR uploads.
5. Report findings by severity with screen, platform, reproduction steps, impact and `file:line`. Separate confirmed fixes, deliberate product choices and skipped checks. Don't describe an untested fix as verified.
