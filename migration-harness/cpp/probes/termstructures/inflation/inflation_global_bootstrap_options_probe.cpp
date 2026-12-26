// migration-harness/cpp/probes/termstructures/inflation/inflation_global_bootstrap_options_probe.cpp
// Zero and year-on-year inflation curves solved for as a whole with everything that GlobalBootstrap can be given:
// accuracy, weights, additional helpers, dates, penalties and variables, and a function for the first guess.

#include <ql/version.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/math/optimization/levenbergmarquardt.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/globalbootstrap.hpp>
#include <ql/termstructures/globalbootstrapvars.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
// these curves have no argument for their bootstrap, so the probe replaces the one that they have
#define private public
#include <ql/termstructures/inflation/piecewiseyoyinflationcurve.hpp>
#include <ql/termstructures/inflation/piecewisezeroinflationcurve.hpp>
#undef private
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    const Date today(16, September, 2015), baseDate(1, July, 2015);
    const std::vector<Integer> years = {1, 2, 5, 10};
    const std::vector<Rate> rates = {0.012, 0.016, 0.021, 0.024};

    // Levenberg-Marquardt that keeps the point each minimization starts from
    class Recorder : public OptimizationMethod {
      public:
        explicit Recorder(Real accuracy) : lm_(accuracy, accuracy, accuracy) {}
        EndCriteria::Type minimize(Problem& p, const EndCriteria& endCriteria) override {
            guesses.push_back(p.currentValue());
            return lm_.minimize(p, endCriteria);
        }
        std::vector<Array> guesses;

      private:
        LevenbergMarquardt lm_;
    };

    Rate rate(const ZeroInflationTermStructure* t, const Date& d) { return t->zeroRate(d, true); }
    Rate rate(const YoYInflationTermStructure* t, const Date& d) { return t->yoyRate(d, true); }

    // quotes the mean of the rate at its pillar and one year earlier, plus a spread
    template <class TS>
    class MeanRateHelper : public BootstrapHelper<TS> {
      public:
        MeanRateHelper(const Handle<Quote>& quote, const Date& pillar, ext::shared_ptr<Quote> spread = {})
        : BootstrapHelper<TS>(quote), spread_(std::move(spread)) {
            this->earliestDate_ = today;
            this->latestDate_ = this->maturityDate_ = this->pillarDate_ = pillar;
            this->latestRelevantDate_ = pillar + 40;
        }
        Real impliedQuote() const override {
            return 0.5 * (rate(this->termStructure_, this->pillarDate_) +
                          rate(this->termStructure_, this->pillarDate_ - 1 * Years)) +
                   (spread_ ? spread_->value() : 0.0);
        }

      private:
        ext::shared_ptr<Quote> spread_;
    };

    typedef PiecewiseZeroInflationCurve<Linear, GlobalBootstrap> Zero;
    typedef PiecewiseYoYInflationCurve<Linear, GlobalBootstrap> YoY;

    ext::shared_ptr<Zero>
    make(const std::vector<ext::shared_ptr<BootstrapHelper<ZeroInflationTermStructure>>>& helpers, Zero*) {
        return ext::make_shared<Zero>(today, baseDate, Monthly, Actual365Fixed(), helpers,
                                      ext::shared_ptr<Seasonality>(), 1.0e-11);
    }
    ext::shared_ptr<YoY>
    make(const std::vector<ext::shared_ptr<BootstrapHelper<YoYInflationTermStructure>>>& helpers, YoY*) {
        return ext::make_shared<YoY>(today, baseDate, 0.011, Monthly, Actual365Fixed(), helpers,
                                     ext::shared_ptr<Seasonality>(), 1.0e-11);
    }

    json serials(const std::vector<Date>& dates) {
        json a = json::array();
        for (const Date& d : dates)
            a.push_back(d.serialNumber());
        return a;
    }

    json values(const Array& a) { return std::vector<Real>(a.begin(), a.end()); }

    template <class Curve>
    class Runner {
        typedef typename Curve::traits_type::helper Helper;
        typedef typename std::conditional<std::is_same<Curve, Zero>::value, ZeroInflationTermStructure,
                                          YoYInflationTermStructure>::type TS;
        typedef std::function<Array(const std::vector<Time>&, const std::vector<Real>&)> Function;

      public:
        Runner(ReferenceWriter& out, std::string name) : out_(out), name_(std::move(name)) {}

        ext::shared_ptr<Helper> helper(Rate r, const Date& pillar, const ext::shared_ptr<Quote>& spread = {}) {
            quotes_.push_back(ext::make_shared<SimpleQuote>(r));
            return ext::make_shared<MeanRateHelper<TS>>(Handle<Quote>(quotes_.back()), pillar, spread);
        }

        std::vector<ext::shared_ptr<Helper>> helpers() {
            quotes_.clear();
            std::vector<ext::shared_ptr<Helper>> h;
            for (Size i = 0; i < years.size(); ++i)
                h.push_back(helper(rates[i], today + years[i] * Years));
            return h;
        }

        void run(const std::string& what, const std::vector<ext::shared_ptr<Helper>>& h,
                 const std::function<GlobalBootstrap<Curve>(const ext::shared_ptr<Recorder>&)>& bootstrap,
                 const ext::shared_ptr<Quote>& solved = {}, Real accuracy = 1.0e-11) {
            json steps = json::array();
            try {
                const auto curve = make(h, static_cast<Curve*>(nullptr));
                const auto recorder = ext::make_shared<Recorder>(accuracy);
                curve->bootstrap_ = bootstrap(recorder);
                curve->bootstrap_.setup(curve.get());
                for (const Real shift : {0.0, 0.003, -0.004}) {
                    for (const auto& q : quotes_)
                        q->setValue(q->value() + shift);
                    const std::vector<Real> data = curve->data();
                    json step{{"data", data},
                              {"dates", serials(curve->dates())},
                              {"times", curve->times()},
                              {"max_date", curve->maxDate().serialNumber()},
                              {"bootstraps", recorder->guesses.size()}};
                    if (!recorder->guesses.empty())
                        step["guess"] = values(recorder->guesses.back());
                    if (solved)
                        step["solved"] = solved->value();
                    steps.push_back(step);
                }
            } catch (const std::exception& e) {
                steps.push_back(std::string("error: ") + e.what());
            }
            out_.addCase(name_ + "/" + what, json::object(), steps);
        }

        void all() {
            typedef GlobalBootstrap<Curve> Bootstrap;
            typedef ext::shared_ptr<Recorder> R;
            const auto crowded = [&] {
                // two helpers on one pillar and one that has expired
                auto h = helpers();
                h.push_back(helper(0.018, today + 2 * Years));
                h.push_back(helper(0.018, baseDate - 10));
                return h;
            };
            const auto slopes = [](const std::vector<Time>& t, const std::vector<Real>& x) {
                Array p(x.size() - 2);
                for (Size i = 0; i < p.size(); ++i)
                    p[i] = 0.1 * ((x[i + 2] - x[i + 1]) / (t[i + 2] - t[i + 1]) - (x[i + 1] - x[i]) / (t[i + 1] - t[i]));
                return p;
            };
            const auto dates = [] {
                return std::vector<Date>{today + 7 * Years, baseDate - 100, today + 3 * Years, today + 2 * Years,
                                         baseDate, today + 12 * Years};
            };
            const auto level = [](const std::vector<Time>& t, const std::vector<Real>& x) {
                Array g(t.size() - 1);
                for (Size i = 0; i < g.size(); ++i)
                    g[i] = x.empty() ? 0.01 + 0.001 * t[i + 1] : x[i + 1] + 0.0005;
                return g;
            };

            run("defaults", helpers(), [](const R&) { return Bootstrap(); });
            run("recorded", helpers(), [](const R& r) { return Bootstrap(Null<Real>(), r); });
            run("accuracy", crowded(), [](const R&) { return Bootstrap(1.0e-3); });
            run("shared pillar", crowded(), [](const R& r) { return Bootstrap(Null<Real>(), r); });
            run("weights", crowded(), [](const R& r) {
                return Bootstrap(Null<Real>(), r, nullptr, {1.0, 3.0, 0.5, 2.0, 1.0, 7.0});
            });
            run("first guess", helpers(), [&](const R& r) { return Bootstrap(Null<Real>(), r, nullptr, {}, level); });
            run("additional dates and penalties", helpers(),
                [&](const R& r) { return Bootstrap({}, dates, slopes, Null<Real>(), r); });
            {
                auto h = helpers();
                const std::vector<ext::shared_ptr<Helper>> more = {helper(0.0235, today + 8 * Years),
                                                                   helper(0.025, today + 11 * Years),
                                                                   helper(0.02, baseDate - 5)};
                const auto errors = [=](const std::vector<Time>& t, const std::vector<Real>& x) {
                    const Array s = slopes(t, x);
                    Array p(s.size() + 2);
                    std::copy(s.begin(), s.end(), p.begin());
                    p[s.size()] = more[0]->quoteError();
                    p[s.size() + 1] = 2.0 * more[1]->quoteError();
                    return p;
                };
                run("additional helpers", h, [=](const R& r) {
                    return Bootstrap(more, dates, errors, Null<Real>(), r, nullptr, nullptr, {1.0, 2.0, 3.0, 4.0}, level);
                });
            }
            {
                const auto spread = ext::make_shared<SimpleQuote>(0.0);
                auto h = helpers();
                h.push_back(helper(0.0215, today + 5 * Years, spread));
                run("additional variable", h, [=](const R& r) {
                    return Bootstrap({}, std::function<std::vector<Date>()>(), Function(), Null<Real>(), r, nullptr,
                                     ext::make_shared<SimpleQuoteVariables>(
                                         std::vector<ext::shared_ptr<SimpleQuote>>{spread}, std::vector<Real>{0.001},
                                         std::vector<Real>{-0.01}));
                }, spread);
            }

            run("number of weights", helpers(),
                [](const R& r) { return Bootstrap(Null<Real>(), r, nullptr, {1.0, 2.0}); });
            run("few evaluations", crowded(), [](const R& r) {
                return Bootstrap(Null<Real>(), r, ext::make_shared<EndCriteria>(3, 2, 1e-12, 1e-12, 1e-12));
            });
            {
                auto h = helpers();
                h[1] = ext::make_shared<MeanRateHelper<TS>>(Handle<Quote>(ext::make_shared<SimpleQuote>()),
                                                            today + 2 * Years);
                run("invalid quote", h, [](const R& r) { return Bootstrap(Null<Real>(), r); });
            }
            {
                const std::vector<ext::shared_ptr<Helper>> more = {ext::make_shared<MeanRateHelper<TS>>(
                    Handle<Quote>(ext::make_shared<SimpleQuote>()), today + 8 * Years)};
                run("invalid additional quote", helpers(),
                    [=](const R& r) { return Bootstrap(more, dates, slopes, Null<Real>(), r); });
            }
            quotes_.clear();
            run("expired", {helper(0.02, baseDate - 5)}, [](const R& r) { return Bootstrap(Null<Real>(), r); });
        }

      private:
        ReferenceWriter& out_;
        std::string name_;
        std::vector<ext::shared_ptr<SimpleQuote>> quotes_;
    };
}

int main() {
    ReferenceWriter out("termstructures/inflation/inflation_global_bootstrap_options", QL_VERSION,
                        "inflation_global_bootstrap_options_probe");
    Settings::instance().evaluationDate() = today;
    Runner<Zero>(out, "zero").all();
    Runner<YoY>(out, "yoy").all();
    out.write();
    return 0;
}
