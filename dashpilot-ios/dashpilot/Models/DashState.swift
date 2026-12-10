import Foundation

struct KickdownSettings: Equatable {
    var enabled = false
    var thresholdPercent = 80

    static func fromUserDefaults(_ prefs: UserDefaults = .standard) -> KickdownSettings {
        let percent = prefs.object(forKey: "sport_kickdown_percent") as? Int ?? 80
        return KickdownSettings(enabled: prefs.bool(forKey: "sport_kickdown_automation"),
                                thresholdPercent: percent)
    }
}

struct DashState {
    var carState: CarState = CarState()
    var displaySettings: DisplaySettingsState = DisplaySettingsState()
    var phoneBattery: Int = -1
    var currentTime: Int64 = 0
    var dataSourceType: DataSourceType? = nil
}
