package org.jquantlib.testsuite.instruments;

import java.util.List;
import java.util.function.Consumer;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CappedFlooredOvernightIndexedCoupon;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.PricerSetter;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.CPISwap;
import org.jquantlib.instruments.InflationCapFloor;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MakeMultipleResetsSwap;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.MakeYoYInflationCapFloor;
import org.jquantlib.instruments.MultipleResetsSwap;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.OvernightIndexFuture;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Stock;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.instruments.bonds.ConvertibleBond;
import org.jquantlib.instruments.bonds.ConvertibleBondOption;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * A missing number is {@link Constants#NULL_REAL}, and NaN is a value like any other, against C++. Reference:
 * {@code migration-harness/cpp/probes/instruments/instrument_missing_values_probe.cpp}.
 */
public class MissingValuesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/missing_values");
    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual365Fixed();
    private Date savedDate;
    private Handle<YieldTermStructure> curve;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.02, dc));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private static double number(final String name) {
        return "NaN".equals(name) ? Double.NaN : Constants.NULL_REAL;
    }

    @Test
    public void fixedRates() {
        final JSONObject cpp = expected("fixed rate");
        final Period length = new Period(2, TimeUnit.Years);
        for (final String name : cpp.keySet()) {
            final JSONObject e = cpp.getJSONObject(name);
            final VanillaSwap vanilla = new MakeVanillaSwap(length, new Euribor6M(curve), number(name)).value();
            check.value(name + ", vanilla swap", e.get("vanilla"), vanilla::fixedRate);
            check.value(name + ", NPV of the vanilla swap", e.get("vanilla NPV"), vanilla::NPV);
            final MultipleResetsSwap resets = new MakeMultipleResetsSwap(length, new Euribor3M(curve), 2)
                    .withFixedRate(number(name)).value();
            check.value(name + ", multiple-resets swap", e.get("resets"), resets::fixedRate);
            check.value(name + ", NPV of the multiple-resets swap", e.get("resets NPV"), resets::NPV);
        }
        check.value("no rate given", cpp.getJSONObject("missing").get("vanilla"),
                () -> new MakeVanillaSwap(length, new Euribor6M(curve)).value().fixedRate());
        check.assertNoDifference();
    }

    @Test
    public void inflation() {
        final JSONObject nominals = expected("inflation nominal");
        final JSONObject strikes = expected("strike");
        final ZeroInflationIndex rpi = new UKRPI();
        final IborIndex ibor = new Euribor6M(curve);
        final Period lag = new Period(3, TimeUnit.Months);
        final BusinessDayConvention following = BusinessDayConvention.Following;
        final Schedule schedule = new Schedule(new Date(20, Month.October, 2015), new Date(20, Month.October, 2017),
                new Period(6, TimeUnit.Months), new Target(), following, following, DateGeneration.Rule.Forward,
                false);
        for (final String name : nominals.keySet()) {
            check.value(name + " inflation nominal", nominals.get(name),
                    () -> new CPISwap(CPISwap.Type.Payer, 100.0, true, 0.0, dc, schedule, following, 2, ibor, 0.01, 250.0,
                            dc, schedule, following, lag, rpi, CPI.InterpolationType.Flat, number(name))
                                    .inflationNominal());
            final Runnable strikeTwice = () -> new MakeYoYInflationCapFloor(InflationCapFloor.Type.Cap,
                    new YoYInflationIndex(rpi), 2, new Target(), lag, CPI.InterpolationType.Flat)
                            .withStrike(number(name)).withAtmStrike(curve);
            if ("no error".equals(strikes.get(name))) {
                strikeTwice.run();
            } else {
                check.error(name + " strike", strikes.get(name), strikeTwice);
            }
        }
        check.assertNoDifference();
    }

    /** An instrument without arguments, for engines that set nothing but the results given to them. */
    private static class Contract extends Instrument {

        Contract(final Consumer<Instrument.ResultsImpl> set) {
            setPricingEngine(new GenericEngine<Instrument.Arguments, Instrument.ResultsImpl>(() -> {
            }, new Instrument.ResultsImpl()) {
                @Override
                public void calculate() {
                    set.accept(results_);
                }
            });
        }

        @Override
        public boolean isExpired() {
            return false;
        }

        @Override
        protected void setupArguments(final PricingEngine.Arguments arguments) {
            // nothing to do
        }
    }

    private void results(final String name, final Instrument instrument) {
        final JSONObject cpp = expected("results").getJSONObject(name);
        result(name + ", NPV", cpp.get("NPV"), instrument, true);
        result(name + ", error estimate", cpp.get("error"), instrument, false);
    }

    private void result(final String what, final Object cpp, final Instrument instrument, final boolean npv) {
        if (cpp instanceof String && !"NaN".equals(cpp)) {
            check.error(what, cpp, () -> {
                final double ignored = npv ? instrument.NPV() : instrument.errorEstimate();
            });
        } else {
            check.value(what, cpp, () -> npv ? instrument.NPV() : instrument.errorEstimate());
        }
    }

    @Test
    public void results() {
        results("set to nothing", new Contract(r -> {
        }));
        results("missing", new Contract(r -> r.value = r.errorEstimate = Constants.NULL_REAL));
        results("NaN", new Contract(r -> r.value = r.errorEstimate = Double.NaN));
        results("values", new Contract(r -> {
            r.value = 1.5;
            r.errorEstimate = 0.25;
        }));
        results("stock", new Stock(new Handle<Quote>(new SimpleQuote(12.5))));
        final RelinkableHandle<Quote> convexity = new RelinkableHandle<>();
        final OvernightIndexFuture future = new OvernightIndexFuture(new Sofr(curve),
                new Date(16, Month.December, 2015), new Date(16, Month.March, 2016), convexity);
        results("overnight future", future);
        convexity.linkTo(new SimpleQuote(0.001));
        results("overnight future with a convexity adjustment", future);
        check.assertNoDifference();
    }

    @Test
    public void convertibleBond() {
        final JSONObject cpp = expected("convertible bond");
        for (final String what : cpp.keySet()) {
            final double ratio = switch (what) {
            case "conversion ratio" -> Constants.NULL_REAL;
            case "low conversion ratio" -> -1.25;
            default -> 2.5;
            };
            final double redemption = switch (what) {
            case "redemption" -> Constants.NULL_REAL;
            case "low redemption" -> -2.5;
            default -> 100.0;
            };
            final ConvertibleBond.ArgumentsImpl a = new ConvertibleBond.ArgumentsImpl();
            a.exercise = new EuropeanExercise(TODAY.add(365));
            a.conversionRatio = ratio;
            a.redemption = redemption;
            a.settlementDate = TODAY.clone();
            a.settlementDays = 3;
            a.cashflows.add(new SimpleCashFlow(100.0, TODAY.add(365)));
            check.error(what, cpp.get(what), a::validate);
            final ConvertibleBondOption.ArgumentsImpl b = new ConvertibleBondOption.ArgumentsImpl();
            b.payoff = new PlainVanillaPayoff(Option.Type.Call, 40.0);
            b.exercise = a.exercise;
            b.conversionRatio = ratio;
            b.redemption = redemption;
            b.settlementDate = TODAY.clone();
            b.settlementDays = 3;
            check.error(what + " of the option", cpp.get(what), b::validate);
        }
        check.assertNoDifference();
    }

    @Test
    public void couponPricer() {
        final JSONObject cpp = expected("coupon pricer");
        final Date end = new Date(16, Month.May, 2016);
        final OvernightIndexedCoupon overnight = new OvernightIndexedCoupon(end, 100.0,
                new Date(16, Month.November, 2015), end, new Estr(curve));
        final CappedFlooredOvernightIndexedCoupon capped = new CappedFlooredOvernightIndexedCoupon(overnight, 0.04,
                0.01);
        for (final String what : List.of("none", "none, by setCouponPricer")) {
            check.error(what, cpp.get(what), switch (what) {
            case "none" -> () -> capped.setPricer(null);
            default -> () -> {
                final Leg leg = new Leg();
                leg.add(capped);
                PricerSetter.setCouponPricer(leg, (FloatingRateCouponPricer) null);
            };
            });
        }
        // these two are accepted
        overnight.setPricer(null);
        capped.setPricer(new CompoundingOvernightIndexedCouponPricer());
        check.assertNoDifference();
    }
}
