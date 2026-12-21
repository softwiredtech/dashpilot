#pragma once

#include "car/can_parsers.h"
#include "car/can_subscriptions.h"
#include "car/car_state.h"
#include "car/car_state_mapper.h"
#include "car/cars/tesla.h"
#include <algorithm>
#include <vector>
#include <memory>
#include <utility>
#include <string>

inline std::unique_ptr<CarStateMapper> createMapper(const std::string& vehicleType) {
    if (vehicleType == "dashkit") return std::make_unique<TeslaDashKitMapper>();
    if (vehicleType == "tesla_juniper") return std::make_unique<TeslaJuniperMapper>();
    return nullptr;
}

class VehicleDecoder {
public:
    VehicleDecoder(const std::vector<std::string>& dbcContents,
                   const std::vector<int>& busIndices,
                   const std::string& vehicleType) {
        for (size_t i = 0; i < dbcContents.size(); i++) {
            parsers_.addBus(busIndices[i], dbcContents[i]);
        }
        parsers_.buildCache();
        mapper_ = createMapper(vehicleType);
        vehicleType_ = vehicleType;
        if (mapper_) gearKey_ = parsers_.signalFrameKey(0, "DI_systemStatus", "DI_gear");
    }

    // The CAN filter payload a DashKit needs for this vehicle (see
    // car/can_subscriptions.h); empty if the vehicle type has no mapper.
    // Probes with a throwaway mapper so the live one keeps its state.
    std::vector<uint8_t> canFilterPayload() const {
        auto probe = createMapper(vehicleType_);
        if (!probe) return {};
        return encodeCanFilter(probeCanSubscriptions(parsers_, *probe));
    }

    void updateFrame(int bus, uint32_t address, const uint8_t* data, size_t len) {
        parsers_.updateFrame(bus, address, data, len);
    }

    void updateMapper() {
        if (mapper_) mapper_->update(parsers_, state_);
    }

    // One BLE packet's frames: the mapper runs once, in finishPacket(), and
    // before a frame that would overwrite one of the same message it hasn't
    // seen yet, so multiplexed messages (TPMS, VIN, liftgate) still reach it
    // page by page.
    void addPacketFrame(int bus, uint32_t address, const uint8_t* data, size_t len) {
        uint64_t key = (static_cast<uint64_t>(bus & 3) << 32) | address;
        if (std::find(pending_.begin(), pending_.end(), key) != pending_.end()) finishPacket();
        pending_.push_back(key);
        if (key == gearKey_ && bus == 0) gearLength_ = static_cast<int>(len);
        parsers_.updateFrame(bus, address, data, len);
    }

    void finishPacket() {
        if (pending_.empty()) return;
        updateMapper();
        pending_.clear();
    }

    // Only an actual gear frame can renew Park. Never use a cached snapshot.
    // -1 means no sample in this packet. 0 means an invalid sample.
    int takeGearSample() {
        int length = std::exchange(gearLength_, -1);
        if (length < 0) return -1;
        if (length != 8 || state_.gear < 1 || state_.gear > 4) return 0;
        return static_cast<int>(state_.gear);
    }

    CarState& state() { return state_; }

private:
    uint64_t gearKey_ = UINT64_MAX;
    int gearLength_ = -1;
    CANParsers parsers_;
    std::unique_ptr<CarStateMapper> mapper_;
    std::string vehicleType_;
    CarState state_;
    std::vector<uint64_t> pending_;  // messages of the current packet not mapped yet
};
