#include <ql/version.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/termstructures/bootstraperror.hpp>
#include <ql/termstructures/yield/piecewiseyieldcurve.hpp>
#include <ql/termstructures/yield/ratehelpers.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("termstructures/bootstrap_helper_identity", QL_VERSION, "bootstrap_helper_identity_probe");
    Settings::instance().evaluationDate() = Date(16, September, 2015);
    auto deposit = ext::make_shared<DepositRateHelper>(0.025, ext::make_shared<Euribor6M>());
    BootstrapError<PiecewiseYieldCurve<Discount, LogLinear>> error(nullptr, deposit, 1);
    out.addCase("same helper", json::object(), error.helper() == deposit);
    out.write();
}
