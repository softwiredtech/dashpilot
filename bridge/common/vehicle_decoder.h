#pragma once

#include "car/app_signals.h"
#include "car/can_parsers.h"
#include "car/can_subscriptions.h"
#include "car/car_state.h"
#include "car/car_state_mapper.h"
#include "car/cars/tesla.h"
#include <algorithm>
#include <vector>
#include <memory>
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
    }

    // The CAN filter payload a DashKit needs for this vehicle (see
    // car/can_subscriptions.h): what the mapper reads plus what the dash app
    // declared. Probes with a throwaway mapper so the live one keeps its state.
    std::vector<uint8_t> canFilterPayload() const {
        std::vector<std::pair<int, uint32_t>> mapperSubs;
        if (auto probe = createMapper(vehicleType_)) mapperSubs = probeCanSubscriptions(parsers_, *probe);
        auto appSubs = app_.subscriptions();
        if (appSubs.empty()) return encodeCanFilter(mapperSubs);

        std::vector<std::pair<int, uint32_t>> all = mapperSubs;
        all.insert(all.end(), appSubs.begin(), appSubs.end());
        std::sort(all.begin(), all.end());
        all.erase(std::unique(all.begin(), all.end()), all.end());
        auto payload = encodeCanFilter(all);
        // Too many ids for one write: the built-in dashboard data wins.
        return payload.empty() ? encodeCanFilter(mapperSubs) : payload;
    }

    int setAppMessages(const std::vector<AppCanMessage>& messages) {
        return app_.setMessages(parsers_, messages);
    }

    bool appSignal(const std::string& message, const std::string& signal, double* out) const {
        return app_.get(message, signal, out);
    }

    void updateFrame(int bus, uint32_t address, const uint8_t* data, size_t len) {
        parsers_.updateFrame(bus, address, data, len);
        app_.updateFrame(bus, address, data, len);
    }

    void updateMapper() {
        if (mapper_) mapper_->update(parsers_, state_);
    }

    CarState& state() { return state_; }

private:
    CANParsers parsers_;
    AppSignals app_;
    std::unique_ptr<CarStateMapper> mapper_;
    std::string vehicleType_;
    CarState state_;
};
