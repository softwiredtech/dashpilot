#pragma once

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <map>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>

#include "car/can_parsers.h"

// CAN messages a dash app asks for by DBC name, on top of what the vehicle's
// mapper reads. bus < 0 means every bus whose DBC defines the message.
struct AppCanMessage {
    int bus;
    std::string name;
};

class AppSignals {
public:
    // Replaces the declared set; returns how many entries the DBCs resolved.
    int setMessages(const CANParsers& parsers, const std::vector<AppCanMessage>& wanted) {
        std::map<uint64_t, Entry> next;
        int resolved = 0;
        for (const auto& w : wanted) {
            bool found = false;
            for (int bus : parsers.buses()) {
                if (w.bus >= 0 && (w.bus & 3) != bus) continue;
                const cabana::Msg* msg = parsers.message(bus, w.name);
                if (!msg) continue;
                found = true;
                uint64_t key = frameKey(bus, msg->address);
                if (next.count(key)) continue;
                Entry entry;
                auto old = entries_.find(key);
                if (old != entries_.end() && old->second.msg == msg) entry = std::move(old->second);
                entry.msg = msg;
                next.emplace(key, std::move(entry));
            }
            if (found) resolved++;
        }
        entries_ = std::move(next);
        byName_.clear();
        for (auto& [key, entry] : entries_) byName_[entry.msg->name].push_back(&entry);
        return resolved;
    }

    // (bus, address) pairs, sorted by bus then address.
    std::vector<std::pair<int, uint32_t>> subscriptions() const {
        std::vector<std::pair<int, uint32_t>> out;
        out.reserve(entries_.size());
        for (const auto& [key, entry] : entries_) {
            out.emplace_back(static_cast<int>(key >> 32), static_cast<uint32_t>(key));
        }
        return out;
    }

    void updateFrame(int bus, uint32_t address, const uint8_t* data, size_t len) {
        if (entries_.empty()) return;
        auto it = entries_.find(frameKey(bus, address));
        if (it == entries_.end()) return;
        Entry& entry = it->second;
        entry.latest.assign(data, data + len);
        // A muxed message carries one group of signals per frame, so keep the
        // last frame of each group: a read then never depends on arrival order.
        if (const cabana::Signal* mux = entry.msg->multiplexor) {
            int group = static_cast<int>(get_raw_value(data, len, *mux));
            entry.byMux[group] = entry.latest;
        }
    }

    // False if the message was not declared, the signal is unknown, or no
    // frame carrying it has arrived yet.
    bool get(const std::string& msgName, const std::string& sigName, double* out) const {
        auto it = byName_.find(msgName);
        if (it == byName_.end()) return false;
        for (const Entry* entry : it->second) {
            const cabana::Signal* sig = entry->msg->sig(sigName);
            if (!sig) continue;
            const std::vector<uint8_t>* frame = &entry->latest;
            if (sig->type == cabana::Signal::Type::Multiplexed) {
                auto f = entry->byMux.find(sig->multiplex_value);
                if (f == entry->byMux.end()) continue;
                frame = &f->second;
            }
            if (frame->empty()) continue;
            if (sig->getValue(frame->data(), frame->size(), out)) return true;
        }
        return false;
    }

private:
    struct Entry {
        const cabana::Msg* msg = nullptr;
        std::vector<uint8_t> latest;
        std::map<int, std::vector<uint8_t>> byMux;
    };

    static inline uint64_t frameKey(int bus, uint32_t address) {
        return (static_cast<uint64_t>(bus & 3) << 32) | address;
    }

    std::map<uint64_t, Entry> entries_;
    std::unordered_map<std::string, std::vector<Entry*>> byName_;
};
