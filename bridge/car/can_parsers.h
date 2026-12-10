#pragma once

#include <map>
#include <set>
#include <unordered_map>
#include <utility>
#include <vector>
#include <string>
#include <cstring>
#include "dbc/dbcfile.h"

class CANParsers {
public:
    ~CANParsers() {
        for (auto& [_, dbc] : busDbcFiles_) {
            delete dbc;
        }
    }

    void addBus(int busIndex, const std::string& dbcContent) {
        busDbcFiles_[busIndex] = new DBCFile("bus_" + std::to_string(busIndex), dbcContent);
    }

    // Pre-resolve all (msgName, sigName) pairs per bus to avoid expensive runtime lookups.
    // Must be called once after all addBus() calls.
    void buildCache() {
        busSignalCache_.clear();
        for (const auto& [busIdx, dbc] : busDbcFiles_) {
            auto& cache = busSignalCache_[busIdx & 3];
            for (const auto& [addr, msg] : dbc->getMessages()) {
                for (const auto* sig : msg.getSignals()) {
                    std::string key = msg.name + "::" + sig->name;
                    cache[key] = { msg.address, sig };
                }
            }
        }
    }

    std::string messageCatalog() const {
        std::string out;
        for (const auto& [bus, dbc] : busDbcFiles_) {
            for (const auto& [address, message] : dbc->getMessages()) {
                out += std::to_string(bus) + "\t" + std::to_string(address & 0x1FFFFFFF)
                    + "\t" + message.name;
                for (const auto* signal : message.getSignals()) out += "\t" + signal->name;
                out += "\n";
            }
        }
        return out;
    }

    void updateFrame(int bus, uint32_t address, const uint8_t* data, size_t len) {
        uint64_t key = frameKey(bus, address);
        auto& stored = latestFrames_[key];
        stored.resize(len);
        std::memcpy(stored.data(), data, len);
    }

    double get(int bus, const std::string& msgName, const std::string& sigName) const {
        int maskedBus = bus & 3;
        auto busIt = busSignalCache_.find(maskedBus);
        if (busIt == busSignalCache_.end()) return 0.0;

        auto it = busIt->second.find(msgName + "::" + sigName);
        if (it == busIt->second.end()) return 0.0;

        const auto& cached = it->second;
        if (recording_) used_.insert(frameKey(maskedBus, cached.address));
        auto frameIt = latestFrames_.find(frameKey(maskedBus, cached.address));
        if (frameIt == latestFrames_.end()) return 0.0;

        double value = 0.0;
        cached.signal->getValue(frameIt->second.data(), frameIt->second.size(), &value);
        return value;
    }

    // Unscaled signal bits; false if the signal is unknown, no frame has been
    // seen, or the frame's multiplexor doesn't select this signal.
    bool getRaw(int bus, const std::string& msgName, const std::string& sigName, uint64_t* out,
                size_t minLength = 0) const {
        int maskedBus = bus & 3;
        auto busIt = busSignalCache_.find(maskedBus);
        if (busIt == busSignalCache_.end()) return false;

        auto it = busIt->second.find(msgName + "::" + sigName);
        if (it == busIt->second.end()) return false;

        const auto& cached = it->second;
        if (recording_) used_.insert(frameKey(maskedBus, cached.address));
        auto frameIt = latestFrames_.find(frameKey(maskedBus, cached.address));
        if (frameIt == latestFrames_.end() || frameIt->second.size() < minLength) return false;

        return cached.signal->getRawBits(frameIt->second.data(), frameIt->second.size(), out);
    }

    // Subscription discovery (see car/can_subscriptions.h): between begin and
    // end, every message a get()/getRaw() resolves in the DBC is remembered,
    // whether or not a frame for it has arrived. Returns (bus, address) pairs
    // sorted by bus, then address.
    void beginRecording() const {
        used_.clear();
        recording_ = true;
    }

    std::vector<std::pair<int, uint32_t>> endRecording() const {
        recording_ = false;
        std::vector<std::pair<int, uint32_t>> out;
        out.reserve(used_.size());
        for (uint64_t key : used_) {
            out.emplace_back(static_cast<int>(key >> 32), static_cast<uint32_t>(key));
        }
        used_.clear();
        return out;
    }

private:
    struct CachedSignal {
        uint32_t address;
        const cabana::Signal* signal;
    };

    static inline uint64_t frameKey(int bus, uint32_t address) {
        return (static_cast<uint64_t>(bus & 3) << 32) | address;
    }

    std::map<int, DBCFile*> busDbcFiles_;
    std::map<uint64_t, std::vector<uint8_t>> latestFrames_;
    std::map<int, std::unordered_map<std::string, CachedSignal>> busSignalCache_;
    mutable bool recording_ = false;
    mutable std::set<uint64_t> used_;
};
