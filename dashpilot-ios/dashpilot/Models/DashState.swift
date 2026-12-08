import Foundation

/// Local saved configuration, not confirmation that the firmware has applied it.
struct KickdownSettings: Equatable {
    var enabled = false
    var thresholdPercent = 80

    static func fromUserDefaults(_ prefs: UserDefaults = .standard) -> KickdownSettings {
        let percent = prefs.object(forKey: "sport_kickdown_percent") as? Int ?? 80
        return KickdownSettings(enabled: prefs.bool(forKey: "sport_kickdown_automation"),
                                thresholdPercent: min(95, max(10, percent)))
    }
}

struct DashState {
    var carState: CarState = CarState()
    var displaySettings: DisplaySettingsState = DisplaySettingsState()
    var phoneBattery: Int = -1
    var currentTime: Int64 = 0
    var dataSourceType: DataSourceType? = nil
    var kickdownSettings = KickdownSettings()
}
