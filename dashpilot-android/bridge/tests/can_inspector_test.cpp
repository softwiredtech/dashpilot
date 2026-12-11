#include "common/vehicle_decoder.h"
#include "bridge_ios.h"
#include <cassert>
#include <fstream>
#include <iterator>
#include <set>

using IDs = std::set<std::pair<int, uint32_t>>;
static IDs decode(const std::vector<uint8_t>& payload) {
    IDs result;
    for (size_t i = 0; i < payload.size();) {
        const int bus = payload[i++], count = payload[i++];
        for (int n = 0; n < count; ++n) {
            uint32_t id = 0;
            for (int b = 0; b < 4; ++b) id |= uint32_t(payload[i++]) << (8 * b);
            assert(result.emplace(bus, id).second);
        }
    }
    return result;
}

int main() {
    std::ifstream file(std::string(DBC_DIR) + "/bus_1_tesla_vehicle.dbc");
    assert(file);
    const std::string dbc{std::istreambuf_iterator<char>(file), {}};
    VehicleDecoder decoder({dbc, dbc}, {0, 1}, "dashkit");
    const auto catalog = decoder.messageCatalog();
    assert(catalog.find("0\t921\tDAS_status\t") != std::string::npos);
    assert(catalog.find("DAS_suppressSpeedWarning") != std::string::npos);
    assert(catalog == bridge_can_message_catalog(&decoder));
    const auto baseline = decoder.canFilterPayload();
    const auto combined = decoder.canFilterPayload({{2, 0x1234}, {2, 0x1234}, {0, 0x1FFFFFFF}});
    const auto required = decode(baseline), selected = decode(combined);
    assert(std::includes(selected.begin(), selected.end(), required.begin(), required.end()));
    assert(selected.count({2, 0x1234}) && selected.count({0, 0x1FFFFFFF}));
    assert(decoder.canFilterPayload({{4, 1}}).empty());
    assert(decoder.canFilterPayload({{0, 0x20000000}}).empty());
    std::vector<std::pair<int, uint32_t>> tooMany;
    for (uint32_t id = 0; id < 128; ++id) tooMany.emplace_back(3, id);
    assert(decoder.canFilterPayload(tooMany).empty());
    assert(decoder.canFilterPayload() == baseline);
    uint8_t out[512];
    int bus = 2;
    uint32_t id = 0x1234;
    assert(bridge_can_inspector_filter(&decoder, &bus, &id, 1, out, 512) > 0);
    assert(bridge_can_inspector_filter(&decoder, &bus, &id, 1, out, 1) == 0);
    assert(bridge_can_inspector_filter(nullptr, &bus, &id, 1, out, 512) == 0);
}
