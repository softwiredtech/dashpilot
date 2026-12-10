#include "common/vehicle_decoder.h"
#include <cassert>
#include <cmath>
#include <fstream>
#include <iterator>

static void check(const char* path, const char* profile, int bus) {
    std::ifstream dbc(path);
    assert(dbc);
    const std::string content{std::istreambuf_iterator<char>(dbc), {}};
    VehicleDecoder decoder({content}, {bus}, profile);
    const auto& state = decoder.state();
    const auto feed = [&](int sourceBus, uint8_t raw, size_t length = 8) {
        uint8_t data[8] = {};
        data[4] = raw;
        decoder.updateFrame(sourceBus, 0x118, data, length);
        decoder.updateMapper();
    };
    decoder.updateMapper();
    assert(!state.accelPedalAvailable && state.accelPedalPos == 0);
    feed(bus + 1, 125);
    assert(!state.accelPedalAvailable);
    for (uint8_t raw : {0, 1, 125, 250}) {
        feed(bus, raw);
        assert(state.accelPedalAvailable);
        assert(std::abs(state.accelPedalPos - raw * 0.4) < 0.00001);
        double values[CarState::FIELD_COUNT];
        state.toArray(values);
        assert(values[61] == state.accelPedalPos && values[62] == 1);
        assert(values[1] == state.egoSpeed && values[60] == state.ambientLightingBrightness);
    }
    for (int raw = 251; raw <= 255; ++raw) {
        feed(bus, static_cast<uint8_t>(raw));
        assert(!state.accelPedalAvailable && state.accelPedalPos == 0);
    }
    feed(bus, 125);
    feed(bus, 125, 7);
    assert(!state.accelPedalAvailable && state.accelPedalPos == 0);
    feed(bus, 0);
    assert(state.accelPedalAvailable && state.accelPedalPos == 0);
}

int main(int argc, char** argv) {
    if (argc != 3) return 1;
    static_assert(CarState::PEDAL_OFFSET == 61 && CarState::FIELD_COUNT == 65);
    check(argv[1], "dashkit", 0);
    check(argv[2], "tesla_juniper", 0);
}
