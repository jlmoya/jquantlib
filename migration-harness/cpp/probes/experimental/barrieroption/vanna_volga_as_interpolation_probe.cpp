// migration-harness/cpp/probes/experimental/barrieroption/vanna_volga_as_interpolation_probe.cpp
// The Vanna-Volga interpolation through the interface of every interpolation: its range, its points, what it refuses,
// and its values after an update, where the premia of the first update stay in use.

#include "../../common.hpp"
#include <functional>
#include <ql/experimental/barrieroption/vannavolgainterpolation.hpp>
#include <ql/version.hpp>

using namespace jqml_harness;
using namespace QuantLib;

int main() {
    ReferenceWriter out("experimental/barrieroption/vanna_volga_as_interpolation", QL_VERSION,
                        "vanna_volga_as_interpolation_probe");
    const std::vector<Real> strikes = {1.2, 1.3, 1.45};
    std::vector<Real> vols = {0.11, 0.10, 0.12};
    const auto text = [](const std::function<void()>& f) -> json {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "accepted";
    };
    VannaVolgaInterpolation smile(strikes.begin(), strikes.end(), vols.begin(), 1.3, 0.98, 0.97, 0.75);
    json expected;
    expected["range"] = {smile.xMin(), smile.xMax()};
    expected["in range"] = {smile.isInRange(1.1), smile.isInRange(1.2), smile.isInRange(1.5)};
    expected["outside"] = text([&] { smile(1.1); });
    expected["primitive"] = text([&] { smile.primitive(1.3); });
    expected["derivative"] = text([&] { smile.derivative(1.3); });
    expected["second derivative"] = text([&] { smile.secondDerivative(1.3); });
    expected["two strikes"] = text([&] {
        VannaVolgaInterpolation(strikes.begin(), strikes.begin() + 2, vols.begin(), 1.3, 0.98, 0.97, 0.75);
    });
    const std::vector<Real> four = {1.2, 1.3, 1.4, 1.5};
    expected["four strikes"] = text([&] {
        VannaVolgaInterpolation(four.begin(), four.end(), four.begin(), 1.3, 0.98, 0.97, 0.75);
    });
    const auto values = [&] {
        std::vector<Real> result;
        for (const Real k : {1.1, 1.2, 1.25, 1.3, 1.4, 1.5})
            result.push_back(smile(k, true));
        return result;
    };
    expected["values"] = values();
    expected["by the factory"] =
        VannaVolga(1.3, 0.98, 0.97, 0.75).interpolate(strikes.begin(), strikes.end(), vols.begin())(1.35);
    vols[0] = 0.13;
    vols[1] = 0.115;
    smile.update();
    expected["values after an update"] = values();
    out.addCase("smile", json::object(), expected);
    out.write();
    return 0;
}
