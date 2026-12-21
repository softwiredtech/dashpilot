import Foundation

/// Locale-aware text for live car values, so decimal separators and unit
/// spacing follow the phone's region.
enum DashFormat {

    static func energy(_ kilowattHours: Float) -> String {
        Measurement(value: Double(kilowattHours), unit: UnitEnergy.kilowattHours)
            .formatted(.measurement(width: .abbreviated, usage: .asProvided,
                                    numberFormatStyle: .number.precision(.fractionLength(1))))
    }

    static func power(_ kilowatts: Float, fractionDigits: Int = 1) -> String {
        Measurement(value: Double(kilowatts), unit: UnitPower.kilowatts)
            .formatted(.measurement(width: .abbreviated, usage: .asProvided,
                                    numberFormatStyle: .number.precision(.fractionLength(fractionDigits))))
    }

    static func voltage(_ volts: Float) -> String {
        Measurement(value: Double(volts), unit: UnitElectricPotentialDifference.volts)
            .formatted(.measurement(width: .abbreviated, usage: .asProvided,
                                    numberFormatStyle: .number.precision(.fractionLength(1))))
    }

    static func current(_ amperes: Float) -> String {
        Measurement(value: Double(amperes), unit: UnitElectricCurrent.amperes)
            .formatted(.measurement(width: .abbreviated, usage: .asProvided,
                                    numberFormatStyle: .number.precision(.fractionLength(1))))
    }

    /// `fraction` is 0...1.
    static func percent(_ fraction: Float) -> String {
        Double(fraction).formatted(.percent.precision(.fractionLength(0)))
    }

    /// Whole degrees with the unit. Climate setpoints step in half degrees
    /// Celsius, so `halfDegrees` keeps a 21.5 °C setpoint from showing as 22.
    static func temperature(_ value: Float, imperial: Bool, halfDegrees: Bool = false) -> String {
        var rounded = halfDegrees && !imperial
            ? (Double(value) * 2).rounded() / 2
            : Double(value).rounded()
        if rounded == 0 { rounded = 0 } // no "-0" for readings just below zero
        return Measurement(value: rounded, unit: imperial ? UnitTemperature.fahrenheit : .celsius)
            .formatted(.measurement(width: .abbreviated, usage: .asProvided,
                                    numberFormatStyle: .number.precision(.fractionLength(0...1))))
    }
}
