package org.jquantlib.testsuite.cashflow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.CmsCoupon;
import org.jquantlib.cashflow.CmsCouponPricer;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.LinearTsrPricer;
import org.jquantlib.cashflow.NumericHaganPricer;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.coupons.CmsSpreadCoupon;
import org.jquantlib.experimental.coupons.LognormalCmsSpreadPricer;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.OvernightIndexedSwapIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.math.Constants;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.volatilities.swaption.InterpolatedSwaptionVolatilityCube;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * CMS and CMS spread coupons whose swap index discounts with a curve of its own, for every pricer and every way to cut
 * the replication integral, on a flat volatility and on a cube. Reference:
 * {@code migration-harness/cpp/probes/cashflows/cms_pricers_two_curves_probe.cpp}.
 */
public class CmsPricersTwoCurvesTest {

    private static final Date TODAY = new Date(18, Month.March, 2024);
    private static final Date START = new Date(18, Month.June, 2029);
    private static final Date END = new Date(18, Month.December, 2029);
    private static final Date PAYMENT = new Date(20, Month.December, 2029);

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final ReferenceReader reference = ReferenceReader.load("cashflows/cms_pricers_two_curves");
    private final ReferenceCheck check = new ReferenceCheck();

    private final Handle<YieldTermStructure> forward = flat(0.030);
    private final Handle<YieldTermStructure> discount = flat(0.055);
    private final Handle<YieldTermStructure> couponCurve = flat(0.040);
    private final Handle<YieldTermStructure> none = new Handle<YieldTermStructure>();
    private final Handle<Quote> reversion = new Handle<Quote>(new SimpleQuote(0.03));

    private SwapIndex one;
    private SwapIndex two;
    private SwapIndex oneShort;
    private SwapIndex twoShort;
    private final Map<String, Handle<SwaptionVolatilityStructure>> flatVols = new LinkedHashMap<>();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        one = new EuriborSwapIsdaFixA(years(10), forward);
        two = new EuriborSwapIsdaFixA(years(10), forward, discount);
        oneShort = new EuriborSwapIsdaFixA(years(2), forward);
        twoShort = new EuriborSwapIsdaFixA(years(2), forward, discount);
        flatVols.put("lognormal", constant(0.25, VolatilityType.ShiftedLognormal, 0.0));
        flatVols.put("shifted", constant(0.18, VolatilityType.ShiftedLognormal, 0.01));
        flatVols.put("normal", constant(0.008, VolatilityType.Normal, 0.0));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static Handle<SwaptionVolatilityStructure> constant(final double v, final VolatilityType type,
            final double shift) {
        return new Handle<SwaptionVolatilityStructure>(new ConstantSwaptionVolatility(TODAY, new Target(),
                BusinessDayConvention.ModifiedFollowing, new Handle<Quote>(new SimpleQuote(v)), new Actual365Fixed(),
                type, shift));
    }

    private Handle<SwaptionVolatilityStructure> cube(final SwapIndex index, final SwapIndex shorter) {
        final List<List<Handle<Quote>>> spreads = new ArrayList<>();
        for (int i = 0; i < 4; ++i) {
            final List<Handle<Quote>> row = new ArrayList<>();
            for (int j = 0; j < 5; ++j) {
                row.add(new Handle<Quote>(
                        new SimpleQuote(0.02 * (2.0 - j) * (2.0 - j) - 0.01 * j + 0.004 * i)));
            }
            spreads.add(row);
        }
        final InterpolatedSwaptionVolatilityCube cube = new InterpolatedSwaptionVolatilityCube(
                flatVols.get("shifted"), List.of(years(1), years(10)), List.of(years(2), years(10)),
                List.of(-0.02, -0.01, 0.0, 0.01, 0.03), spreads, index, shorter, false);
        cube.enableExtrapolation();
        return new Handle<SwaptionVolatilityStructure>(cube);
    }

    private CmsCouponPricer pricer(final String name, final Handle<SwaptionVolatilityStructure> vol) {
        final String kind = name.substring(name.indexOf(' ') + 1);
        if (!name.startsWith("linear")) {
            final GFunctionFactory.YieldCurveModel model = switch (kind) {
                case "standard" -> GFunctionFactory.YieldCurveModel.Standard;
                case "exact_yield" -> GFunctionFactory.YieldCurveModel.ExactYield;
                case "parallel_shifts" -> GFunctionFactory.YieldCurveModel.ParallelShifts;
                default -> GFunctionFactory.YieldCurveModel.NonParallelShifts;
            };
            return name.startsWith("analytic") ? new AnalyticHaganPricer(vol, model, reversion)
                    : new NumericHaganPricer(vol, model, reversion);
        }
        final LinearTsrPricer.Settings cut = new LinearTsrPricer.Settings();
        return switch (kind) {
            case "default" -> new LinearTsrPricer(vol, reversion);
            case "bound" -> new LinearTsrPricer(vol, reversion, couponCurve, cut.withRateBound(0.001, 0.30), null);
            case "vega" -> new LinearTsrPricer(vol, reversion, couponCurve, cut.withVegaRatio(0.01), null);
            case "vega none" -> new LinearTsrPricer(vol, reversion, couponCurve,
                    cut.withVegaRatio(3.0, 0.001, 0.25), null);
            case "price" -> new LinearTsrPricer(vol, reversion, couponCurve, cut.withPriceThreshold(1e-7), null);
            default -> new LinearTsrPricer(vol, reversion, none, cut.withBSStdDevs(2.5), null);
        };
    }

    private void valueOrError(final String what, final Object cpp, final DoubleSupplier calculated) {
        if (cpp instanceof String) {
            check.error(what, cpp, calculated::getAsDouble);
        } else {
            check.value(what, cpp, calculated);
        }
    }

    private void compare(final String name, final JSONObject cpp, final FloatingRateCoupon coupon,
            final FloatingRateCouponPricer pricer) {
        coupon.setPricer(pricer);
        for (final String what : cpp.keySet()) {
            final DoubleSupplier value;
            if (what.equals("rate")) {
                value = coupon::rate;
            } else {
                final int space = what.indexOf(' ');
                final double k = space < 0 ? 0.0 : Integer.parseInt(what.substring(space + 1)) / 1e5;
                value = () -> {
                    pricer.initialize(coupon);
                    return space < 0 ? pricer.swapletPrice()
                            : what.startsWith("caplet") ? pricer.capletRate(k) : pricer.floorletPrice(k);
                };
            }
            valueOrError(name + " " + what, cpp.get(what), value);
        }
    }

    @Test
    public void cmsCouponsMatchCpp() {
        final Map<String, SwapIndex> indexes = new LinkedHashMap<>();
        indexes.put("one_curve", one);
        indexes.put("two_curves", two);
        indexes.put("overnight", new OvernightIndexedSwapIndex("EstrSwap", years(10), 2, new EURCurrency(),
                new Estr(forward)));
        final Map<String, Handle<SwaptionVolatilityStructure>> vols = new LinkedHashMap<>(flatVols);
        vols.put("cube", cube(one, oneShort));
        indexes.forEach((curves, index) -> vols.forEach((volName, vol) -> {
            final String name = "cms " + curves + " " + volName;
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            for (final String pricer : cpp.keySet()) {
                compare(name + " " + pricer, cpp.getJSONObject(pricer), new CmsCoupon(PAYMENT, 100.0, START, END, 2,
                        index, 1.1, 0.002, new Date(), new Date(), new Actual360(), false), pricer(pricer, vol));
            }
        }));
        check.assertNoDifference();
    }

    @Test
    public void cmsSpreadCouponsMatchCpp() {
        final Handle<Quote> correlation = new Handle<Quote>(new SimpleQuote(0.65));
        final double no = Constants.NULL_REAL;
        for (final boolean own : new boolean[] {false, true}) {
            final SwapSpreadIndex index = new SwapSpreadIndex("spread", own ? two : one, own ? twoShort : oneShort);
            final Map<String, Handle<SwaptionVolatilityStructure>> vols = new LinkedHashMap<>(flatVols);
            vols.put("cube", own ? cube(two, twoShort) : cube(one, oneShort));
            vols.forEach((volName, vol) -> {
                final String name = "spread " + (own ? "two_curves " : "one_curve ") + volName;
                final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
                final CmsCouponPricer cms = new LinearTsrPricer(vol, reversion);
                for (final String kind : cpp.keySet()) {
                    final LognormalCmsSpreadPricer pricer = switch (kind) {
                        case "inherited" -> new LognormalCmsSpreadPricer(cms, correlation, none);
                        case "inherited, coupon curve" -> new LognormalCmsSpreadPricer(cms, correlation, couponCurve);
                        case "shifted" -> new LognormalCmsSpreadPricer(cms, correlation, none, 16,
                                VolatilityType.ShiftedLognormal, 0.015, 0.02);
                        case "lognormal" -> new LognormalCmsSpreadPricer(cms, correlation, none, 16,
                                VolatilityType.ShiftedLognormal, no, no);
                        default -> new LognormalCmsSpreadPricer(cms, correlation, none, 16, VolatilityType.Normal, no,
                                no);
                    };
                    compare(name + " " + kind, cpp.getJSONObject(kind), new CmsSpreadCoupon(PAYMENT, 100.0, START, END,
                            2, index, 1.1, 0.002, new Date(), new Date(), new Actual360(), false), pricer);
                }
            });
        }
        check.assertNoDifference();
    }
}
