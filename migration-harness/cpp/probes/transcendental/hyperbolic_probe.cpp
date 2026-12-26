// migration-harness/cpp/probes/transcendental/hyperbolic_probe.cpp
// sinh, cosh and tanh of CORE-MATH, bit for bit: the ends of all branches, the hard cases of the sources, arguments over
// the whole range, and arguments whose result is so near to the middle between two doubles that the fast paths give up.
//
// Output: migration-harness/references/math/transcendental/hyperbolic.json
// Arguments and results are the bits of the doubles in hexadecimal digits.

#include <ql/version.hpp>
#include <boost/multiprecision/cpp_bin_float.hpp>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <functional>
#include <limits>
#include <random>
#include <string>
#include <vector>
#include "../common.hpp"

// The three files (MIT-licensed, see there) have static functions with the same names.
extern "C" {
namespace core_sinh {
#include "coremath/sinh.c"
}
namespace core_cosh {
#include "coremath/cosh.c"
}
namespace core_tanh {
#include "coremath/tanh.c"
}
}

using namespace jqml_harness;
typedef boost::multiprecision::cpp_bin_float_quad Quad;

namespace {

    std::string bits(double y) {
        std::uint64_t b;
        std::memcpy(&b, &y, sizeof b);
        char text[17];
        std::snprintf(text, sizeof text, "%016llx", (unsigned long long)b);
        return text;
    }

    // Where the result lies between two doubles: 0 on one of them, 0.5 in the middle.
    double distanceToMiddle(const Quad& exact, double rounded) {
        const double next = std::nextafter(rounded, exact > rounded ? HUGE_VAL : -HUGE_VAL);
        return std::fabs(static_cast<double>((exact - rounded) / (Quad(next) - rounded)) - 0.5);
    }

    void add(ReferenceWriter& out, const std::string& name, const std::function<double(double)>& f,
             const std::function<Quad(Quad)>& exact, const std::vector<double>& hard, double end) {
        const double inf = std::numeric_limits<double>::infinity();
        std::vector<double> xs = {0.0, inf, std::numeric_limits<double>::quiet_NaN(), std::numeric_limits<double>::max(),
                                  std::numeric_limits<double>::min(), std::numeric_limits<double>::denorm_min()};
        xs.insert(xs.end(), hard.begin(), hard.end());
        for (const double limit : {0x1p-1022, 0x1.d12ed0af1a27fp-27, 0x1p-26, 0x1.7137449123ef7p-26, 0.125, 0.25, 0.5, 1.0,
                                   3.683, 0x1.d76c8b439581p+1, 5.0, 0x1.30fc1931f09cap+4, 0x1.f666666666666p+4,
                                   0x1.25e4f7b2737fap+5, 709.782712893384, 0x1.633ce8fb9f87dp+9})
            for (const double x : {limit, std::nextafter(limit, 0.0), std::nextafter(limit, inf)})
                xs.push_back(x);
        std::mt19937_64 g(20260816);
        std::uniform_real_distribution<double> unit(0.0, 1.0);
        for (int e = -1074; e < 1024; e += 7)
            xs.push_back(std::ldexp(1.0 + unit(g), e));
        for (const double top : {0.25, 1.0, 5.0, 40.0, end})
            for (int i = 0; i < 200; ++i)
                xs.push_back(top * unit(g));
        for (const double top : {0.125, 0.25, 1.0, 3.7, 5.0, 31.4, 37.0, end})
            for (int i = 0, found = 0; found < 25 && i < 100000; ++i) {
                const double x = top * (0.5 + 0.5 * unit(g));
                if (distanceToMiddle(exact(x), f(x)) < 0x1p-10) {
                    xs.push_back(x);
                    ++found;
                }
            }
        json x = json::array(), y = json::array();
        for (const double v : xs)
            for (const double s : {v, -v}) {
                x.push_back(bits(s));
                y.push_back(bits(f(s)));
            }
        out.addCase(name, {{"x", x}}, y);
    }
}

int main() {
    ReferenceWriter out("math/transcendental/hyperbolic", QL_VERSION, "hyperbolic_probe");
    add(out, "sinh", core_sinh::cr_sinh, [](Quad x) { return Quad(sinh(x)); },
        {0x1.364303e1ad8f6p-2, 0x1.4169f234f23b9p-2, 0x1.616cc75d49226p-2, 0x1.ae3773250e7d2p-2, 0x1.b7efa91915c95p-2,
         0x1.d68039861ab53p-2, 0x1.e90f16eb88c09p-2, 0x1.a3fc7e4dd47d1p-1, 0x1.aa3b649a96091p-1,
         0x1.c13876341b62ep-1, 0x1.2f5d3b178914ap+0, 0x1.3ffc12b81cbc2p+0, 0x1.44f65dff00782p+0,
         0x1.7346e3c591a14p+0, 0x1.b6e2c73f41415p+0, 0x1.dc5059d4e507dp+0, 0x1.f737f1e8378c7p+0,
         0x1.3359640329982p+1, 0x1.58a4ff5adac35p+1, 0x1.8c0a26d055288p+1, 0x1.bc3c2d0c95f52p+1,
         0x1.0a19aebb51e9p+3, 0x1.3eb8f61734227p+3, 0x1.43a81752eabe7p+3, 0x1.16369cd53bb69p+4,
         0x1.20e29ea8b51e2p+4, 0x1.92a5c27afbe82p+4, 0x1.a1e4f11b513d7p+4, 0x1.c089fcf166171p+4,
         0x1.e42a98b3a0be5p+4, 0x1.04db52248cbb8p+5, 0x1.21bc021eeb97ep+5, 0x1.39fc4d3bb711p+5,
         0x1.3c895d86e96c9p+5, 0x1.e07e71bfcf06fp+5, 0x1.f7216c4b435c9p+5, 0x1.6474c604cc0d7p+6,
         0x1.7a60ee15e3e9dp+6, 0x1.1f0da93354198p+7, 0x1.54cd1fea7663ap+7, 0x1.556c678d5e976p+7,
         0x1.7945e34b18a9ap+7, 0x1.2da9e5e6af0bp+8, 0x1.54ceba01331d5p+8, 0x1.9e7b643238a14p+8,
         0x1.c7206c1b753e4p+8, 0x1.d6479eba7c971p+8, 0x1.eb9914d4ac1c8p+8, 0x1.0bc04af1b09f5p+9,
         0x1.26ee1a46d8c8bp+9, 0x1.4a869881f72acp+9}, 710.0);
    add(out, "cosh", core_cosh::cr_cosh, [](Quad x) { return Quad(cosh(x)); },
        {0x1.9a5e3cbe1985ep-4, 0x1.52a11832e847dp-3, 0x1.bf0305e2c6c37p-3, 0x1.17326ffc09f68p-2, 0x1.3d27bf16d8bdbp-2,
         0x1.03923f2b47c07p-1, 0x1.a6031cd5f93bap-1, 0x1.104b648f113a1p+0, 0x1.1585720f35cd9p+0,
         0x1.e9cc7ed2e1a7ep+0, 0x1.43180ea854696p+1, 0x1.725811dcf6782p+2, 0x1.5afd56f7d565bp+3,
         0x1.759a2ad4c4d56p+3, 0x1.7fce95ea5c653p+3, 0x1.743d5609348acp+4, 0x1.e07e71bfcf06fp+5,
         0x1.6474c604cc0d7p+6, 0x1.54cd1fea7663ap+7, 0x1.2da9e5e6af0bp+8, 0x1.d6479eba7c971p+8}, 710.0);
    add(out, "tanh", core_tanh::cr_tanh, [](Quad x) { return Quad(tanh(x)); },
        {0x1.ac343b179fec4p-3, 0x1.00764a988bf73p-2, 0x1.17d1e8a63711fp-2, 0x1.291c601a05276p-2, 0x1.36f33d51c264dp-2,
         0x1.43eaea23649c3p-2, 0x1.d88d7550b2826p-2, 0x1.e611aa58ab608p-2, 0x1.01efe7ac8c15dp-1,
         0x1.1005ec0bccabbp-1, 0x1.33dfeb0fa4bfep-1, 0x1.49f24ac5cac35p-1}, 19.0);
    out.write();
    return 0;
}
