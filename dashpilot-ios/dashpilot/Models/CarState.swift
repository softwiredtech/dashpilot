import Foundation

struct CarState: Codable {
    // Party bus (ADAS)
    var egoSteeringAngle: Float = 0
    var egoSpeed: Float = 0
    var leftBlinker: Float = 0
    var rightBlinker: Float = 0
    var gear: Float = 0
    var adasOn: Bool = false
    var leftBlindSpot: Float = 0
    var rightBlindSpot: Float = 0
    var fusedSpeedLimit: Float = 0
    var stopLineDist: Float = 0
    var trafficLightColor: Float = 0
    var anyDoorOpen: Float = 0
    var buckleStatus: Float = 0
    var accSetSpeed: Float = 0

    // Vehicle bus (BMS/Power)
    var fullPackEnergy: Float = 0
    var nominalEnergyRemaining: Float = 0
    var energyBuffer: Float = 0
    var maxRegenPower: Float = 0
    var maxDischargePower: Float = 0
    var packVoltage: Float = 0
    var packCurrent: Float = 0
    var packTMin: Float = 0
    var packTMax: Float = 0
    /// Set once a pack temperature was actually received; 0 °C is a real
    /// reading in winter, so 0 alone can't mean "no value".
    var packTempAvailable: Bool = false
    var odometer: Float = 0
    var acTemp: Float = 0
    var acTempRight: Float = 0
    var hvacFanLevel: Float = 0
    var hvacPowerState: Float = 0
    var hvacAcMode: Float = 0
    var hvacRecirc: Float = 0
    var hvacKeepClimateOn: Float = 0
    var powerLevel: Float = 0

    var ambientLightingAvailable: Bool = false
    var ambientLightingColor: UInt32 = 0 // Packed RGB (0xRRGGBB).
    var ambientLightingBrightness: Float = 0
    var accelPedalPos: Float = 0 // Accelerator pedal travel, 0..100 percent.
    var accelPedalAvailable: Bool = false

    // Openpilot state
    var madsActive: Bool = false
    var selfdriveActive: Bool = false
    var experimentalMode: Bool = false
    var changingLane: Bool = false

    // Tyre pressure (bar, -1 = none), temperature (degC, -100 = none) and sensor battery (V, -1 = none) per wheel.
    var tpmsPressureFL: Float = -1
    var tpmsPressureFR: Float = -1
    var tpmsPressureRL: Float = -1
    var tpmsPressureRR: Float = -1
    var tpmsTempFL: Float = -100
    var tpmsTempFR: Float = -100
    var tpmsTempRL: Float = -100
    var tpmsTempRR: Float = -100
    var tpmsBattFL: Float = -1
    var tpmsBattFR: Float = -1
    var tpmsBattRL: Float = -1
    var tpmsBattRR: Float = -1

    // Closures: 1 while the door/trunk latch is not closed, else 0. Trunk angle
    // in degrees from the powered liftgate (0 when closed or not powered).
    var doorOpenFL: Float = 0
    var doorOpenFR: Float = 0
    var doorOpenRL: Float = 0
    var doorOpenRR: Float = 0
    var trunkOpen: Float = 0
    var trunkPosition: Float = 0
    var frunkOpen: Float = 0

    // Last 3-5 finger tap; a change of gestureSeq is a new tap.
    var gestureFingers: Int = 0
    var gestureSeq: Int = 0

    init() {}

    init(from bridge: BridgeCarState) {
        egoSteeringAngle = Float(bridge.egoSteeringAngle)
        egoSpeed = Float(bridge.egoSpeed)
        leftBlinker = Float(bridge.leftBlinker)
        rightBlinker = Float(bridge.rightBlinker)
        gear = Float(bridge.gear)
        adasOn = bridge.adasOn > 0
        leftBlindSpot = Float(bridge.leftBlindSpot)
        rightBlindSpot = Float(bridge.rightBlindSpot)
        fusedSpeedLimit = Float(bridge.fusedSpeedLimit)
        stopLineDist = Float(bridge.stopLineDist)
        trafficLightColor = Float(bridge.trafficLightColor)
        anyDoorOpen = Float(bridge.anyDoorOpen)
        buckleStatus = Float(bridge.buckleStatus)
        accSetSpeed = Float(bridge.accSetSpeed)
        fullPackEnergy = Float(bridge.fullPackEnergy)
        nominalEnergyRemaining = Float(bridge.nominalEnergyRemaining)
        energyBuffer = Float(bridge.energyBuffer)
        maxRegenPower = Float(bridge.maxRegenPower)
        maxDischargePower = Float(bridge.maxDischargePower)
        packVoltage = Float(bridge.packVoltage)
        packCurrent = Float(bridge.packCurrent)
        packTMin = Float(bridge.packTMin)
        packTMax = Float(bridge.packTMax)
        odometer = Float(bridge.odometer)
        acTemp = Float(bridge.acTemp)
        acTempRight = Float(bridge.acTempRight)
        hvacFanLevel = Float(bridge.hvacFanLevel)
        hvacPowerState = Float(bridge.hvacPowerState)
        hvacAcMode = Float(bridge.hvacAcMode)
        hvacRecirc = Float(bridge.hvacRecirc)
        hvacKeepClimateOn = Float(bridge.hvacKeepClimateOn)
        powerLevel = Float(bridge.powerLevel)
        ambientLightingAvailable = bridge.ambientLightingAvailable > 0
        ambientLightingColor = bridge.ambientLightingColor
        ambientLightingBrightness = Float(bridge.ambientLightingBrightness)
        accelPedalPos = Float(bridge.accelPedalPos)
        accelPedalAvailable = bridge.accelPedalAvailable > 0
        madsActive = bridge.madsActive > 0
        selfdriveActive = bridge.selfdriveActive > 0
        experimentalMode = bridge.experimentalMode > 0
        changingLane = bridge.changingLane > 0
        tpmsPressureFL = Float(bridge.tpmsPressureFL)
        tpmsPressureFR = Float(bridge.tpmsPressureFR)
        tpmsPressureRL = Float(bridge.tpmsPressureRL)
        tpmsPressureRR = Float(bridge.tpmsPressureRR)
        tpmsTempFL = Float(bridge.tpmsTempFL)
        tpmsTempFR = Float(bridge.tpmsTempFR)
        tpmsTempRL = Float(bridge.tpmsTempRL)
        tpmsTempRR = Float(bridge.tpmsTempRR)
        tpmsBattFL = Float(bridge.tpmsBattFL)
        tpmsBattFR = Float(bridge.tpmsBattFR)
        tpmsBattRL = Float(bridge.tpmsBattRL)
        tpmsBattRR = Float(bridge.tpmsBattRR)
        doorOpenFL = Float(bridge.doorOpenFL)
        doorOpenFR = Float(bridge.doorOpenFR)
        doorOpenRL = Float(bridge.doorOpenRL)
        doorOpenRR = Float(bridge.doorOpenRR)
        trunkOpen = Float(bridge.trunkOpen)
        trunkPosition = Float(bridge.trunkPosition)
        frunkOpen = Float(bridge.frunkOpen)
        gestureFingers = Int(bridge.gestureFingers)
        gestureSeq = Int(bridge.gestureSeq)
    }

    private static let kmToMiles: Float = 0.621371

    private static let milesCountries: Set<String> = ["US", "GB", "MM", "LR"]

    private static func speedLimitSignsInKm() -> Bool {
        let country = Locale.current.region?.identifier ?? ""
        return !milesCountries.contains(country)
    }

    func toImperial() -> CarState {
        var c = self
        c.odometer = odometer * Self.kmToMiles
        c.packTMin = packTempAvailable ? packTMin * 1.8 + 32 : 0
        c.packTMax = packTempAvailable ? packTMax * 1.8 + 32 : 0
        // A setpoint is never below 15 °C, so 0 still means "none" here.
        c.acTemp = acTemp != 0 ? acTemp * 1.8 + 32 : 0
        c.acTempRight = acTempRight != 0 ? acTempRight * 1.8 + 32 : 0
        if Self.speedLimitSignsInKm() {
            c.fusedSpeedLimit = fusedSpeedLimit * Self.kmToMiles
        }
        return c
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        egoSteeringAngle     = try c.decodeIfPresent(Float.self, forKey: .egoSteeringAngle)     ?? 0
        egoSpeed             = try c.decodeIfPresent(Float.self, forKey: .egoSpeed)             ?? 0
        leftBlinker          = try c.decodeIfPresent(Float.self, forKey: .leftBlinker)          ?? 0
        rightBlinker         = try c.decodeIfPresent(Float.self, forKey: .rightBlinker)         ?? 0
        gear                 = try c.decodeIfPresent(Float.self, forKey: .gear)                 ?? 0
        adasOn               = try c.decodeIfPresent(Bool.self,  forKey: .adasOn)               ?? false
        leftBlindSpot        = try c.decodeIfPresent(Float.self, forKey: .leftBlindSpot)        ?? 0
        rightBlindSpot       = try c.decodeIfPresent(Float.self, forKey: .rightBlindSpot)       ?? 0
        fusedSpeedLimit      = try c.decodeIfPresent(Float.self, forKey: .fusedSpeedLimit)      ?? 0
        stopLineDist         = try c.decodeIfPresent(Float.self, forKey: .stopLineDist)         ?? 0
        trafficLightColor    = try c.decodeIfPresent(Float.self, forKey: .trafficLightColor)    ?? 0
        anyDoorOpen          = try c.decodeIfPresent(Float.self, forKey: .anyDoorOpen)          ?? 0
        buckleStatus         = try c.decodeIfPresent(Float.self, forKey: .buckleStatus)         ?? 0
        accSetSpeed          = try c.decodeIfPresent(Float.self, forKey: .accSetSpeed)          ?? 0
        fullPackEnergy       = try c.decodeIfPresent(Float.self, forKey: .fullPackEnergy)       ?? 0
        nominalEnergyRemaining = try c.decodeIfPresent(Float.self, forKey: .nominalEnergyRemaining) ?? 0
        energyBuffer         = try c.decodeIfPresent(Float.self, forKey: .energyBuffer)         ?? 0
        maxRegenPower        = try c.decodeIfPresent(Float.self, forKey: .maxRegenPower)        ?? 0
        maxDischargePower    = try c.decodeIfPresent(Float.self, forKey: .maxDischargePower)    ?? 0
        packVoltage          = try c.decodeIfPresent(Float.self, forKey: .packVoltage)          ?? 0
        packCurrent          = try c.decodeIfPresent(Float.self, forKey: .packCurrent)          ?? 0
        packTMin             = try c.decodeIfPresent(Float.self, forKey: .packTMin)             ?? 0
        packTMax             = try c.decodeIfPresent(Float.self, forKey: .packTMax)             ?? 0
        packTempAvailable    = try c.decodeIfPresent(Bool.self, forKey: .packTempAvailable)
            ?? (c.contains(.packTMin) || c.contains(.packTMax))
        odometer             = try c.decodeIfPresent(Float.self, forKey: .odometer)             ?? 0
        acTemp               = try c.decodeIfPresent(Float.self, forKey: .acTemp)               ?? 0
        acTempRight          = try c.decodeIfPresent(Float.self, forKey: .acTempRight)          ?? 0
        hvacFanLevel         = try c.decodeIfPresent(Float.self, forKey: .hvacFanLevel)         ?? 0
        hvacPowerState       = try c.decodeIfPresent(Float.self, forKey: .hvacPowerState)       ?? 0
        hvacAcMode           = try c.decodeIfPresent(Float.self, forKey: .hvacAcMode)           ?? 0
        hvacRecirc           = try c.decodeIfPresent(Float.self, forKey: .hvacRecirc)           ?? 0
        hvacKeepClimateOn    = try c.decodeIfPresent(Float.self, forKey: .hvacKeepClimateOn)    ?? 0
        powerLevel           = try c.decodeIfPresent(Float.self, forKey: .powerLevel)           ?? 0
        ambientLightingAvailable = try c.decodeIfPresent(Bool.self, forKey: .ambientLightingAvailable) ?? false
        ambientLightingColor = try c.decodeIfPresent(UInt32.self, forKey: .ambientLightingColor) ?? 0
        ambientLightingBrightness = try c.decodeIfPresent(Float.self, forKey: .ambientLightingBrightness) ?? 0
        accelPedalPos = try c.decodeIfPresent(Float.self, forKey: .accelPedalPos) ?? 0
        accelPedalAvailable = try c.decodeIfPresent(Bool.self, forKey: .accelPedalAvailable) ?? false
        madsActive           = try c.decodeIfPresent(Bool.self,  forKey: .madsActive)           ?? false
        selfdriveActive      = try c.decodeIfPresent(Bool.self,  forKey: .selfdriveActive)      ?? false
        experimentalMode     = try c.decodeIfPresent(Bool.self,  forKey: .experimentalMode)     ?? false
        changingLane         = try c.decodeIfPresent(Bool.self,  forKey: .changingLane)         ?? false
        tpmsPressureFL       = try c.decodeIfPresent(Float.self, forKey: .tpmsPressureFL)       ?? -1
        tpmsPressureFR       = try c.decodeIfPresent(Float.self, forKey: .tpmsPressureFR)       ?? -1
        tpmsPressureRL       = try c.decodeIfPresent(Float.self, forKey: .tpmsPressureRL)       ?? -1
        tpmsPressureRR       = try c.decodeIfPresent(Float.self, forKey: .tpmsPressureRR)       ?? -1
        tpmsTempFL           = try c.decodeIfPresent(Float.self, forKey: .tpmsTempFL)           ?? -100
        tpmsTempFR           = try c.decodeIfPresent(Float.self, forKey: .tpmsTempFR)           ?? -100
        tpmsTempRL           = try c.decodeIfPresent(Float.self, forKey: .tpmsTempRL)           ?? -100
        tpmsTempRR           = try c.decodeIfPresent(Float.self, forKey: .tpmsTempRR)           ?? -100
        tpmsBattFL           = try c.decodeIfPresent(Float.self, forKey: .tpmsBattFL)           ?? -1
        tpmsBattFR           = try c.decodeIfPresent(Float.self, forKey: .tpmsBattFR)           ?? -1
        tpmsBattRL           = try c.decodeIfPresent(Float.self, forKey: .tpmsBattRL)           ?? -1
        tpmsBattRR           = try c.decodeIfPresent(Float.self, forKey: .tpmsBattRR)           ?? -1
        doorOpenFL           = try c.decodeIfPresent(Float.self, forKey: .doorOpenFL)           ?? 0
        doorOpenFR           = try c.decodeIfPresent(Float.self, forKey: .doorOpenFR)           ?? 0
        doorOpenRL           = try c.decodeIfPresent(Float.self, forKey: .doorOpenRL)           ?? 0
        doorOpenRR           = try c.decodeIfPresent(Float.self, forKey: .doorOpenRR)           ?? 0
        trunkOpen            = try c.decodeIfPresent(Float.self, forKey: .trunkOpen)            ?? 0
        trunkPosition        = try c.decodeIfPresent(Float.self, forKey: .trunkPosition)        ?? 0
        frunkOpen            = try c.decodeIfPresent(Float.self, forKey: .frunkOpen)            ?? 0
    }
}
