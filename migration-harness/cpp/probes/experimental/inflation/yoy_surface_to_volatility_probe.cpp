// migration-harness/cpp/probes/experimental/inflation/yoy_surface_to_volatility_probe.cpp
//
// From a surface of year-on-year cap and floor prices to the swap rates, the inflation curve and the
// optionlet volatilities, with the data of test-suite/inflationvolatility.cpp; and the prices that are refused.

#include <ql/version.hpp>
#include "../../common.hpp"

#include <ql/experimental/inflation/interpolatedyoyoptionletstripper.hpp>
#include <ql/experimental/inflation/kinterpolatedyoyoptionletvolatilitysurface.hpp>
#include <ql/experimental/inflation/yoycapfloortermpricesurface.hpp>
#include <ql/indexes/inflation/euhicp.hpp>
#include <ql/math/interpolations/bicubicsplineinterpolation.hpp>
#include <ql/math/interpolations/bilinearinterpolation.hpp>
#include <ql/math/interpolations/cubicinterpolation.hpp>
#include <ql/pricingengines/inflation/inflationcapfloorengines.hpp>
#include <ql/termstructures/inflation/interpolatedyoyinflationcurve.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>

using namespace jqml_harness;
using namespace QuantLib;

namespace {

    template <class F>
    std::string messageOf(F f) {
        try {
            f();
            return "";
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    const Real nominalTimes[] = {0.0109589, 0.0684932, 0.263014, 0.317808, 0.567123, 0.816438, 1.06575,
                                 1.31507, 1.56438, 2.0137, 3.01918, 4.01644, 5.01644, 6.01644, 7.01644,
                                 8.01644, 9.02192, 10.0192, 12.0192, 15.0247, 20.0301, 25.0356, 30.0329,
                                 40.0384, 50.0466};
    const Real nominalRates[] = {0.0415600, 0.0426840, 0.0470980, 0.0458506, 0.0449550, 0.0439784, 0.0431887,
                                 0.0426604, 0.0422925, 0.0424591, 0.0421477, 0.0421853, 0.0424016, 0.0426969,
                                 0.0430804, 0.0435011, 0.0439368, 0.0443825, 0.0452589, 0.0463389, 0.0472636,
                                 0.0473401, 0.0470629, 0.0461092, 0.0450794};
    const Real yoyRates[] = {0.0237951, 0.0238749, 0.0240334, 0.0241934, 0.0243567, 0.0245323, 0.0247213,
                             0.0249348, 0.0251768, 0.0254337, 0.0257258, 0.0260217, 0.0263006, 0.0265538,
                             0.0267803, 0.0269378, 0.0270608, 0.0271363, 0.0272, 0.0272512, 0.0272927, 0.027317,
                             0.0273615, 0.0273811, 0.0274063, 0.0274307, 0.0274625, 0.027527, 0.0275952,
                             0.0276734, 0.027794};
    const Real capPrices[6][7] = {{116.225, 204.945, 296.285, 434.29, 654.47, 844.775, 1132.33},
                                  {34.305, 71.575, 114.1, 184.33, 307.595, 421.395, 602.35},
                                  {6.37, 19.085, 35.635, 66.42, 127.69, 189.685, 296.195},
                                  {1.325, 5.745, 12.585, 26.945, 58.95, 94.08, 158.985},
                                  {0.501, 2.37, 5.38, 13.065, 31.91, 53.95, 96.97},
                                  {0.501, 0.695, 1.47, 4.415, 12.86, 23.75, 46.7}};
    const Real floorPrices[6][7] = {{0.501, 0.851, 2.44, 6.645, 16.23, 26.85, 46.365},
                                    {0.501, 2.236, 5.555, 13.075, 28.46, 44.525, 73.08},
                                    {1.025, 3.935, 9.095, 19.64, 39.93, 60.375, 96.02},
                                    {2.465, 7.885, 16.155, 31.6, 59.34, 86.21, 132.045},
                                    {6.9, 17.92, 32.085, 56.08, 95.95, 132.85, 194.18},
                                    {23.52, 47.625, 74.085, 114.355, 175.72, 229.565, 316.285}};

    struct Data {
        std::vector<Rate> caps = {0.02, 0.025, 0.03, 0.035, 0.04, 0.05};
        std::vector<Rate> floors = {-0.01, 0.00, 0.005, 0.01, 0.015, 0.02};
        std::vector<Period> maturities = {3 * Years, 5 * Years, 7 * Years, 10 * Years,
                                          15 * Years, 20 * Years, 30 * Years};
        Matrix capPrice = Matrix(6, 7), floorPrice = Matrix(6, 7);
        ext::shared_ptr<YoYInflationIndex> index;
        Handle<YieldTermStructure> nominal;

        Data() {
            for (Size i = 0; i < 6; ++i)
                for (Size j = 0; j < 7; ++j) {
                    capPrice[i][j] = capPrices[i][j];
                    floorPrice[i][j] = floorPrices[i][j];
                }
            const Date today = Settings::instance().evaluationDate();
            std::vector<Date> dates;
            std::vector<Real> rates;
            for (Size i = 0; i < std::size(nominalTimes); ++i) {
                Size years = (Size)std::floor(nominalTimes[i]);
                Size days = (Size)((nominalTimes[i] - (Real)years) * 365);
                dates.push_back(today + Period(years, Years) + Period(days, Days));
                rates.push_back(nominalRates[i]);
            }
            nominal = Handle<YieldTermStructure>(
                ext::make_shared<InterpolatedZeroCurve<Cubic>>(dates, rates, Actual365Fixed()));
            dates = {inflationPeriod(today - 1 * Months, Monthly).first};
            const Date start = TARGET().advance(today, -2, Months, ModifiedFollowing);
            for (Size i = 1; i < std::size(yoyRates); ++i)
                dates.push_back(TARGET().advance(start, i, Years, ModifiedFollowing));
            rates.assign(std::begin(yoyRates), std::end(yoyRates));
            index = ext::make_shared<YoYInflationIndex>(
                ext::make_shared<EUHICP>(),
                Handle<YoYInflationTermStructure>(ext::make_shared<InterpolatedYoYInflationCurve<Linear>>(
                    today, dates, rates, Monthly, Actual365Fixed())));
        }

        ext::shared_ptr<YoYCapFloorTermPriceSurface> surface() const {
            return ext::make_shared<InterpolatedYoYCapFloorTermPriceSurface<Bicubic, Cubic>>(
                0, 3 * Months, index, CPI::Linear, nominal, Actual365Fixed(), TARGET(), ModifiedFollowing, caps,
                floors, maturities, capPrice, floorPrice);
        }

        ext::shared_ptr<YoYCapFloorTermPriceSurface> linearSurface() const {
            return ext::make_shared<InterpolatedYoYCapFloorTermPriceSurface<Bilinear, Linear>>(
                0, 3 * Months, index, CPI::Flat, nominal, Actual365Fixed(), TARGET(), ModifiedFollowing, caps,
                floors, maturities, capPrice, floorPrice);
        }
    };

    json volatilities(const Data& data, const ext::shared_ptr<YoYCapFloorTermPriceSurface>& prices, Real slope) {
        auto pricer = ext::make_shared<YoYInflationUnitDisplacedBlackCapFloorEngine>(
            data.index, Handle<YoYOptionletVolatilitySurface>(), data.nominal);
        KInterpolatedYoYOptionletVolatilitySurface<Linear> surface(
            0, TARGET(), ModifiedFollowing, Actual365Fixed(), prices->observationLag(), prices, pricer,
            ext::make_shared<InterpolatedYoYOptionletStripper<Linear>>(), slope);
        json e;
        e["base date"] = surface.baseDate().serialNumber();
        e["max date"] = surface.maxDate().serialNumber();
        e["min strike"] = surface.minStrike();
        e["max strike"] = surface.maxStrike();
        e["interpolated"] = surface.indexIsInterpolated();
        for (Integer years : {1, 3, 8, 20}) {
            auto slice = surface.Dslice(surface.baseDate() + Period(years, Years));
            e["strikes"] = slice.first;
            e["slices"].push_back(slice.second);
        }
        for (Rate k : {0.002, 0.0225, 0.045})
            e["volatilities"].push_back(surface.volatility(Date(23, November, 2013), k));
        return e;
    }

    json rates(const ext::shared_ptr<YoYCapFloorTermPriceSurface>& s) {
        json e;
        e["swap times"] = s->atmYoYSwapTimeRates().first;
        e["swap rates"] = s->atmYoYSwapTimeRates().second;
        for (const Date& d : s->atmYoYSwapDateRates().first) {
            e["swap dates"].push_back(d.serialNumber());
            e["rates at the swap dates"].push_back(s->atmYoYRate(d));
            e["swap rates at the swap dates"].push_back(s->atmYoYSwapRate(d));
        }
        e["base date"] = s->baseDate().serialNumber();
        e["max date"] = s->maxDate().serialNumber();
        for (Rate k : {-0.005, 0.022, 0.028, 0.06})
            e["prices"].push_back(s->price(6 * Years, k));
        return e;
    }

}

int main() {
    ReferenceWriter out("experimental/inflation/yoy_surface_to_volatility", QL_VERSION,
                        "yoy_surface_to_volatility_probe");
    Settings::instance().evaluationDate() = Date(23, November, 2007);

    {
        const Data data;
        const auto surface = data.surface();
        out.addCase("rates, cubic", {{"interpolation", "Linear"}}, rates(surface));
        out.addCase("volatilities, cubic", {{"slope", -0.5}}, volatilities(data, surface, -0.5));
        const auto linear = data.linearSurface();
        out.addCase("rates, linear", {{"interpolation", "Flat"}}, rates(linear));
        out.addCase("volatilities, linear", {{"slope", -0.4}}, volatilities(data, linear, -0.4));
    }
    {
        json e;
        // the first maturity takes its rate from the bounds, and is far from the others
        for (Real factor : {2.0, 3.0})
            e["first caps times " + std::to_string((int)factor)] = messageOf([&] {
                Data data;
                for (Size i = 0; i < 6; ++i) data.capPrice[i][0] *= factor;
                data.linearSurface();
            });
        e["caps too high"] = messageOf([] {
            Data data;
            for (Size i = 0; i < 6; ++i) data.capPrice[i][3] *= 100.0;
            data.linearSurface();
        });
        e["short first maturity"] = messageOf([] {
            Data data;
            data.maturities[0] = 3 * Months;
            volatilities(data, data.linearSurface(), -0.5);
        });
        out.addCase("refusals", {{"evaluation date", "2007-11-23"}}, e);
    }

    out.write();
    return 0;
}
