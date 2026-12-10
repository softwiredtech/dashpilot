#pragma once

#include <cstddef>
#include <cstring>

struct CarState {
    // Party bus
    double egoSteeringAngle = 0;
    double egoSpeed = 0;
    double leftBlinker = 0;
    double rightBlinker = 0;
    double gear = 0;
    double adasOn = 0;
    double leftBlindSpot = 0;
    double rightBlindSpot = 0;
    double fusedSpeedLimit = 0;
    double stopLineDist = 0;
    double trafficLightColor = 0;
    double anyDoorOpen = 0;
    double buckleStatus = 0;
    double accSetSpeed = 0;

    // Vehicle bus
    double fullPackEnergy = 0;
    double nominalEnergyRemaining = 0;
    double energyBuffer = 0;
    double maxRegenPower = 0;
    double maxDischargePower = 0;
    double packVoltage = 0;
    double packCurrent = 0;
    double packTMin = 0;
    double packTMax = 0;
    double odometer = 0;
    double acTemp = 0;
    double acTempRight = 0;
    double hvacFanLevel = 0;
    double hvacPowerState = 0;
    double hvacAcMode = 0;
    double hvacRecirc = 0;
    double hvacKeepClimateOn = 0;
    double powerLevel = 0;

    // Assist state. No current data source sets these.
    double madsActive = 0;
    double selfdriveActive = 0;
    double experimentalMode = 0;
    double changingLane = 0;

    // Tyre pressure (bar), temperature (degC) and sensor battery (V) per wheel from
    // VCSEC_TPMSData; pressure -1, temperature -100 and battery -1 = no reading.
    double tpmsPressureFL = -1;
    double tpmsPressureFR = -1;
    double tpmsPressureRL = -1;
    double tpmsPressureRR = -1;
    double tpmsTempFL = -100;
    double tpmsTempFR = -100;
    double tpmsTempRL = -100;
    double tpmsTempRR = -100;
    double tpmsBattFL = -1;
    double tpmsBattFR = -1;
    double tpmsBattRL = -1;
    double tpmsBattRR = -1;

    // Closures from VCLEFT_doorStatus / VCRIGHT_doorStatus latch state: 1 while
    // the latch is anything but closed (opened, opening, ajar, closing), else 0.
    double doorOpenFL = 0;
    double doorOpenFR = 0;
    double doorOpenRL = 0;
    double doorOpenRR = 0;
    double trunkOpen = 0;
    // Powered liftgate angle in degrees from VCLEFT_liftgateStatus (mux 1);
    // 0 when closed or when the car has no powered liftgate.
    double trunkPosition = 0;
    // Frunk latch from VCFRONT_status (mux 0), same rule as the doors; it has no position.
    double frunkOpen = 0;

    // Vehicle VIN, empty until fully assembled by the mapper.
    static constexpr size_t VIN_LENGTH = 17;
    char vin[VIN_LENGTH + 1] = {};

    static constexpr size_t VIN_DOUBLE_COUNT = 3;
    static constexpr size_t VIN_OFFSET = 36;
    static constexpr size_t TPMS_OFFSET = VIN_OFFSET + VIN_DOUBLE_COUNT;
    static constexpr size_t TPMS_COUNT = 12;
    static constexpr size_t DOOR_OFFSET = TPMS_OFFSET + TPMS_COUNT;
    static constexpr size_t DOOR_COUNT = 7;
    // Append fields after closures to preserve all existing array indices.
    double ambientLightingAvailable = 0;
    double ambientLightingColor = 0;  // Packed RGB (0xRRGGBB).
    double ambientLightingBrightness = 0;
    static constexpr size_t AMBIENT_OFFSET = DOOR_OFFSET + DOOR_COUNT;
    double accelPedalPos = 0; // Accelerator pedal travel, 0..100 percent.
    double accelPedalAvailable = 0;
    static constexpr size_t PEDAL_OFFSET = AMBIENT_OFFSET + 3;
    // Last 3-5 finger tap (TapGesture); gestureSeq counts taps.
    double gestureFingers = 0;
    double gestureSeq = 0;
    static constexpr size_t GESTURE_OFFSET = PEDAL_OFFSET + 2;
    static constexpr size_t FIELD_COUNT = GESTURE_OFFSET + 2;

    void toArray(double* out) const {
        // Party bus
        out[0] = egoSteeringAngle;
        out[1] = egoSpeed;
        out[2] = leftBlinker;
        out[3] = rightBlinker;
        out[4] = gear;
        out[5] = adasOn;
        out[6] = leftBlindSpot;
        out[7] = rightBlindSpot;
        out[8] = fusedSpeedLimit;
        out[9] = stopLineDist;
        out[10] = trafficLightColor;
        out[11] = anyDoorOpen;
        out[12] = buckleStatus;
        out[13] = accSetSpeed;

        // Vehicle bus
        out[14] = fullPackEnergy;
        out[15] = nominalEnergyRemaining;
        out[16] = energyBuffer;
        out[17] = maxRegenPower;
        out[18] = maxDischargePower;
        out[19] = packVoltage;
        out[20] = packCurrent;
        out[21] = packTMin;
        out[22] = packTMax;
        out[23] = odometer;

        // Assist state
        out[24] = selfdriveActive;
        out[25] = experimentalMode;
        out[26] = madsActive;
        out[27] = changingLane;

        out[28] = acTemp;
        out[29] = acTempRight;
        out[30] = hvacFanLevel;
        out[31] = hvacPowerState;
        out[32] = hvacAcMode;
        out[33] = hvacRecirc;
        out[34] = hvacKeepClimateOn;
        out[35] = powerLevel;

        // VIN chars ride the double array as raw bit patterns, 8 bytes per
        // double; decoded by CanFrameDecoder.arrayToCarState.
        char padded[VIN_DOUBLE_COUNT * sizeof(double)] = {};
        std::memcpy(padded, vin, VIN_LENGTH);
        std::memcpy(out + VIN_OFFSET, padded, sizeof(padded));

        // TPMS (after VIN): pressures FL FR RL RR, temperatures FL FR RL RR, sensor batteries FL FR RL RR.
        out[TPMS_OFFSET + 0] = tpmsPressureFL;
        out[TPMS_OFFSET + 1] = tpmsPressureFR;
        out[TPMS_OFFSET + 2] = tpmsPressureRL;
        out[TPMS_OFFSET + 3] = tpmsPressureRR;
        out[TPMS_OFFSET + 4] = tpmsTempFL;
        out[TPMS_OFFSET + 5] = tpmsTempFR;
        out[TPMS_OFFSET + 6] = tpmsTempRL;
        out[TPMS_OFFSET + 7] = tpmsTempRR;
        out[TPMS_OFFSET + 8] = tpmsBattFL;
        out[TPMS_OFFSET + 9] = tpmsBattFR;
        out[TPMS_OFFSET + 10] = tpmsBattRL;
        out[TPMS_OFFSET + 11] = tpmsBattRR;

        // Closures (after TPMS): doors FL FR RL RR, trunk open, trunk position, frunk open.
        out[DOOR_OFFSET + 0] = doorOpenFL;
        out[DOOR_OFFSET + 1] = doorOpenFR;
        out[DOOR_OFFSET + 2] = doorOpenRL;
        out[DOOR_OFFSET + 3] = doorOpenRR;
        out[DOOR_OFFSET + 4] = trunkOpen;
        out[DOOR_OFFSET + 5] = trunkPosition;
        out[DOOR_OFFSET + 6] = frunkOpen;

        out[AMBIENT_OFFSET + 0] = ambientLightingAvailable;
        out[AMBIENT_OFFSET + 1] = ambientLightingColor;
        out[AMBIENT_OFFSET + 2] = ambientLightingBrightness;
        out[PEDAL_OFFSET] = accelPedalPos;
        out[PEDAL_OFFSET + 1] = accelPedalAvailable;

        out[GESTURE_OFFSET + 0] = gestureFingers;
        out[GESTURE_OFFSET + 1] = gestureSeq;
    }
};
