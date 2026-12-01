// Host-run unit tests for dash-app CAN signals (repo/bridge/car/app_signals.h).
//   cmake -B build-host -S . && cmake --build build-host && ctest --test-dir build-host

#include "common/vehicle_decoder.h"

#include <cstdio>
#include <fstream>
#include <regex>
#include <sstream>
#include <string>

static int failures = 0;

#define CHECK(cond)                                                          \
    do {                                                                     \
        if (!(cond)) {                                                       \
            std::printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond);      \
            failures++;                                                      \
        }                                                                    \
    } while (0)

namespace {

const uint32_t kTorque = 264;     // DI_torque, not read by the mapper
const uint32_t kTpms = 537;       // VCSEC_TPMSData, muxed
const uint32_t kOdometer = 950;   // DI_odometerStatus

std::string readFile(const std::string& path) {
    std::ifstream f(path);
    std::stringstream ss;
    ss << f.rdbuf();
    return ss.str();
}

const std::string& dbc() {
    static const std::string content = readFile(std::string(DBC_DIR) + "/bus_1_tesla_vehicle.dbc");
    return content;
}

VehicleDecoder makeDecoder() {
    return VehicleDecoder({dbc(), dbc()}, {0, 1}, "dashkit");
}

size_t idCount(const std::vector<uint8_t>& payload) {
    size_t ids = 0, i = 0;
    while (i + 1 < payload.size()) {
        ids += payload[i + 1];
        i += 2 + 4 * payload[i + 1];
    }
    return ids;
}

bool hasId(const std::vector<uint8_t>& payload, int bus, uint32_t id) {
    size_t i = 0;
    while (i + 1 < payload.size()) {
        int n = payload[i + 1];
        for (int k = 0; k < n; k++) {
            const uint8_t* p = &payload[i + 2 + 4 * k];
            uint32_t v = p[0] | (p[1] << 8) | (p[2] << 16) | (static_cast<uint32_t>(p[3]) << 24);
            if (payload[i] == bus && v == id) return true;
        }
        i += 2 + 4 * n;
    }
    return false;
}

// DI_torqueActual raw 100 (27|13, factor 2) = 200 Nm.
const uint8_t kTorqueFrame[8] = {0, 0, 0, 0x20, 0x03, 0, 0, 0};

void declared_messages_join_the_filter() {
    VehicleDecoder d = makeDecoder();
    auto base = d.canFilterPayload();
    CHECK(!base.empty() && !hasId(base, 1, kTorque));

    CHECK(d.setAppMessages({{-1, "DI_torque"}, {-1, "NOT_a_message"}}) == 1);
    auto both = d.canFilterPayload();
    CHECK(hasId(both, 0, kTorque) && hasId(both, 1, kTorque));
    CHECK(idCount(both) == idCount(base) + 2);

    CHECK(d.setAppMessages({{1, "DI_torque"}}) == 1);
    auto one = d.canFilterPayload();
    CHECK(!hasId(one, 0, kTorque) && hasId(one, 1, kTorque));

    // Already read by the mapper: nothing is listed twice.
    CHECK(d.setAppMessages({{1, "DI_odometerStatus"}}) == 1);
    CHECK(d.canFilterPayload() == base);

    CHECK(d.setAppMessages({}) == 0);
    CHECK(d.canFilterPayload() == base);
}

void reads_decode_on_demand() {
    VehicleDecoder d = makeDecoder();
    double v = -1;
    d.setAppMessages({{-1, "DI_torque"}});
    CHECK(!d.appSignal("DI_torque", "DI_torqueActual", &v));

    d.updateFrame(1, kTorque, kTorqueFrame, sizeof(kTorqueFrame));
    CHECK(d.appSignal("DI_torque", "DI_torqueActual", &v) && v == 200.0);
    CHECK(d.appSignal("DI_torque", "DI_torqueCommand", &v) && v == 0.0);
    CHECK(!d.appSignal("DI_torque", "DI_noSuchSignal", &v));

    // Only declared messages are readable, whatever else the DashKit sends.
    const uint8_t odo[4] = {0x10, 0x27, 0, 0};
    d.updateFrame(1, kOdometer, odo, sizeof(odo));
    CHECK(!d.appSignal("DI_odometerStatus", "DI_odometer", &v));

    // The value survives re-declaring the message; dropping it forgets it.
    d.setAppMessages({{-1, "DI_torque"}, {-1, "DI_odometerStatus"}});
    CHECK(d.appSignal("DI_torque", "DI_torqueActual", &v) && v == 200.0);
    d.setAppMessages({});
    CHECK(!d.appSignal("DI_torque", "DI_torqueActual", &v));
}

void bus_restricts_the_read() {
    VehicleDecoder d = makeDecoder();
    double v = -1;
    d.setAppMessages({{1, "DI_torque"}});
    d.updateFrame(0, kTorque, kTorqueFrame, sizeof(kTorqueFrame));
    CHECK(!d.appSignal("DI_torque", "DI_torqueActual", &v));
    d.updateFrame(1, kTorque, kTorqueFrame, sizeof(kTorqueFrame));
    CHECK(d.appSignal("DI_torque", "DI_torqueActual", &v) && v == 200.0);
}

void muxed_signals_keep_their_last_frame() {
    VehicleDecoder d = makeDecoder();
    double v = -1;
    d.setAppMessages({{1, "VCSEC_TPMSData"}});
    const uint8_t group5[7] = {5, 0, 100, 0, 0, 0, 0};   // PressureFL = 100 * 0.025
    const uint8_t group0[7] = {0, 0, 60, 0, 0, 0, 0};    // Pressure0 = 60 * 0.05 - 1
    d.updateFrame(1, kTpms, group5, sizeof(group5));
    CHECK(d.appSignal("VCSEC_TPMSData", "VCSEC_TPMSPressureFL", &v) && v == 2.5);
    CHECK(!d.appSignal("VCSEC_TPMSData", "VCSEC_TPMSPressure0", &v));

    d.updateFrame(1, kTpms, group0, sizeof(group0));
    CHECK(d.appSignal("VCSEC_TPMSData", "VCSEC_TPMSPressure0", &v) && v == 2.0);
    CHECK(d.appSignal("VCSEC_TPMSData", "VCSEC_TPMSPressureFL", &v) && v == 2.5);
    CHECK(d.appSignal("VCSEC_TPMSData", "VCSEC_TPMSDataIndex", &v) && v == 0.0);
}

void too_many_messages_fall_back_to_the_mapper_list() {
    VehicleDecoder d = makeDecoder();
    auto base = d.canFilterPayload();
    std::vector<AppCanMessage> everything;
    std::regex bo(R"(BO_ \d+ (\w+):)");
    for (auto it = std::sregex_iterator(dbc().begin(), dbc().end(), bo); it != std::sregex_iterator(); ++it) {
        everything.push_back({-1, (*it)[1]});
    }
    CHECK(d.setAppMessages(everything) > 127);
    CHECK(d.canFilterPayload() == base);
}

}  // namespace

int main() {
    CHECK(!dbc().empty());
    declared_messages_join_the_filter();
    reads_decode_on_demand();
    bus_restricts_the_read();
    muxed_signals_keep_their_last_frame();
    too_many_messages_fall_back_to_the_mapper_list();

    if (failures) {
        std::printf("%d check(s) failed\n", failures);
        return 1;
    }
    std::printf("app_signals_test: all checks passed\n");
    return 0;
}
