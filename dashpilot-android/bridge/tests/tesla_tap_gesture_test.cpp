// TapGesture on real UI_status2 frames (byte 3 = touch points) around a 3-finger tap.
#include "common/vehicle_decoder.h"

#include <cstdio>
#include <fstream>
#include <iterator>
#include <string>
#include <vector>

static int failures = 0;
#define CHECK(cond)                                                          \
    do {                                                                     \
        if (!(cond)) {                                                       \
            std::printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond);      \
            failures++;                                                      \
        }                                                                    \
    } while (0)

static std::vector<uint8_t> hex(const char* s) {
    std::vector<uint8_t> out;
    for (; s[0] && s[1]; s += 2) out.push_back(static_cast<uint8_t>(std::stoi(std::string(s, 2), nullptr, 16)));
    return out;
}

static void check(const char* dbcPath, const char* profile) {
    std::ifstream dbcFile(dbcPath);
    const std::string dbc{std::istreambuf_iterator<char>(dbcFile), {}};
    CHECK(!dbc.empty());
    VehicleDecoder decoder({dbc, dbc}, {0, 1}, profile);
    const auto& cs = decoder.state();
    auto feed = [&](const char* data) {
        auto d = hex(data);
        decoder.updateFrame(0, 0x3DF, d.data(), d.size());
        decoder.updateMapper();
    };

    CHECK(cs.gestureFingers == 0 && cs.gestureSeq == 0);
    feed("0000C20002C80113");             // no fingers
    feed("0000C20302C80113");             // 3 fingers down
    CHECK(cs.gestureSeq == 0);            // not complete until they lift
    feed("0000C20302C80113");             // the same frame again
    feed("0000C20002C80113");             // lifted: one 3-finger tap
    CHECK(cs.gestureFingers == 3 && cs.gestureSeq == 1);
    feed("0000C20002C80113");             // still lifted: no new tap
    CHECK(cs.gestureSeq == 1);
    feed("0000C20102C80113");             // a 1-finger touch is ordinary screen use
    feed("0000C20002C80113");
    CHECK(cs.gestureFingers == 3 && cs.gestureSeq == 1);
    feed("0000C20302C80113");             // 3, then 4 before lifting: a 4-finger tap
    feed("0000C20402C80113");
    feed("0000C20002C80113");
    CHECK(cs.gestureFingers == 4 && cs.gestureSeq == 2);

    double out[CarState::FIELD_COUNT];
    cs.toArray(out);
    CHECK(out[CarState::GESTURE_OFFSET] == 4 && out[CarState::GESTURE_OFFSET + 1] == 2);
    CHECK(CarState::GESTURE_OFFSET == 63 && CarState::FIELD_COUNT == 65);
}

int main(int argc, char** argv) {
    if (argc != 3) return 1;
    check(argv[1], "dashkit");
    check(argv[2], "tesla_juniper");
    if (failures) {
        std::printf("%d check(s) failed\n", failures);
        return 1;
    }
    std::printf("tesla_tap_gesture_test: all checks passed\n");
    return 0;
}
