// migration-harness/cpp/probes/transcendental/erf_probe.cpp
// Correctly rounded erf(x), from 50 digits. std::erf cannot be the reference: that of macOS is off by up to 2.5 units
// in the last place.
//
// Output: migration-harness/references/math/transcendental/erf.json

#include <ql/version.hpp>
#include <boost/math/special_functions/erf.hpp>
#include <boost/multiprecision/cpp_dec_float.hpp>
#include <cmath>
#include <cstdlib>
#include <vector>
#include "../common.hpp"

using namespace jqml_harness;

int main() {
    ReferenceWriter out("math/transcendental/erf", QL_VERSION, "erf_probe");
    typedef boost::multiprecision::cpp_dec_float_50 Exact;
    std::vector<double> xs;
    for (int i = 0; i <= 610; ++i)
        xs.push_back(i * 0.01 + i * i * 1.0e-9);
    // around the points between which the table of the Java kernel changes
    for (int k = 0; k < 192; k += 7)
        for (const double side : {0.0, 1.0})
            xs.push_back(std::nextafter((k + 0.5) / 32.0, side * 10.0));
    for (int i = 5; i < 300; i += 11)
        xs.push_back(std::ldexp(1.3, -i));
    json x = json::array(), y = json::array();
    for (const double v : xs)
        for (const double s : {v, -v}) {
            x.push_back(s);
            // the conversion of the type itself does not always round to nearest
            y.push_back(std::strtod(boost::math::erf(Exact(s)).str(40, std::ios::scientific).c_str(), nullptr));
        }
    out.addCase("values", {{"x", x}}, y);
    out.write();
    return 0;
}
