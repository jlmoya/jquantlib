/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.BlackIborCouponPricer.TimingAdjustment;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Rates and prices for each time of payment, against C++. Reference:
 * {@code migration-harness/cpp/probes/cashflows/black_ibor_timing_adjustment_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class BlackIborCouponPricerTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("cashflows/black_ibor_timing_adjustment");

    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Date START = new Date(18, 9, 2017);
    private static final Date END = new Date(19, 3, 2018);
    private static final Date LATE = new Date(18, 6, 2018);

    private final String name;
    private IborCoupon coupon;
    private BlackIborCouponPricer pricer;

    public BlackIborCouponPricerTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static Handle<OptionletVolatilityStructure> volatility(final double v, final VolatilityType type,
            final double shift) {
        return new Handle<>(new ConstantOptionletVolatility(TODAY, new Target(), BusinessDayConvention.Following, v,
                new Actual365Fixed(), type, shift));
    }

    private static IborCoupon coupon(final Date payment, final boolean inArrears, final Date start, final Date end,
            final IborIndex index) {
        return new IborCoupon(payment, 1000.0, start, end, 2, index, 1.5, 0.002, new Date(), new Date(),
                new Actual360(), inArrears);
    }

    private static Handle<Quote> correlation(final double value) {
        return new Handle<>(new SimpleQuote(value));
    }

    private void setUp() {
        final IborIndex euribor = new Euribor6M(
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, new Actual365Fixed())));
        final Handle<OptionletVolatilityStructure> lognormal = volatility(0.3, VolatilityType.ShiftedLognormal, 0.0);
        final TimingAdjustment bivariate = TimingAdjustment.BivariateLognormal;
        switch (name) {
            case "no_volatility_in_advance", "no_volatility_in_arrears" -> {
                coupon = coupon(END, name.endsWith("arrears"), START, END, euribor);
                pricer = new BlackIborCouponPricer();
            }
            case "no_correlation" -> {
                coupon = coupon(LATE, false, START, END, euribor);
                pricer = new BlackIborCouponPricer(lognormal, bivariate, new Handle<>());
            }
            case "no_correlation_black" -> {
                coupon = coupon(END, true, START, END, euribor);
                pricer = new BlackIborCouponPricer(lognormal, TimingAdjustment.Black76, new Handle<>());
            }
            case "no_curve" -> {
                coupon = coupon(END, true, START, END, new Euribor6M());
                pricer = new BlackIborCouponPricer(lognormal);
            }
            case "fixed_in_arrears" -> {
                euribor.addFixing(new Date(10, 9, 2015), 0.031);
                final Date end = new Date(14, 9, 2015);
                coupon = coupon(end, true, new Date(16, 3, 2015), end, euribor);
                pricer = new BlackIborCouponPricer(lognormal);
            }
            default -> {
                final int split = name.lastIndexOf('_');
                final Date payment = switch (name.substring(0, split)) {
                    case "on_time", "arrears" -> END;
                    case "late", "arrears_late" -> LATE;
                    case "within" -> new Date(18, 12, 2017);
                    case "at_start" -> START;
                    case "early" -> new Date(18, 7, 2017);
                    case "arrears_very_late" -> new Date(19, 12, 2018);
                    default -> throw new IllegalArgumentException(name);
                };
                coupon = coupon(payment, name.startsWith("arrears"), START, END, euribor);
                pricer = switch (name.substring(split + 1)) {
                    case "black" -> new BlackIborCouponPricer(lognormal);
                    case "bivariate" -> new BlackIborCouponPricer(lognormal, bivariate);
                    case "correlation" -> new BlackIborCouponPricer(
                            volatility(0.2, VolatilityType.ShiftedLognormal, 0.01), bivariate, correlation(0.6));
                    case "normal" -> new BlackIborCouponPricer(volatility(0.008, VolatilityType.Normal, 0.0), bivariate,
                            correlation(0.6));
                    default -> throw new IllegalArgumentException(name);
                };
            }
        }
    }

    private static void check(final JSONObject expected, final String what, final DoubleSupplier calculation) {
        final Object cpp = expected.get(what);
        final double calculated;
        try {
            calculated = calculation.getAsDouble();
        } catch (final LibraryException e) {
            assertEquals(what, cpp, e.getMessage());
            return;
        }
        assertTrue(what + ": C++ " + cpp + ", is " + calculated,
                cpp instanceof final Number n && Tolerance.tight(calculated, n.doubleValue()));
    }

    @Test
    public void testAgainstCpp() {
        new Settings().setEvaluationDate(TODAY.clone());
        setUp();
        coupon.setPricer(pricer);
        pricer.initialize(coupon);
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        check(expected, "swapletRate", pricer::swapletRate);
        check(expected, "swapletPrice", pricer::swapletPrice);
        check(expected, "capletRate", () -> pricer.capletRate(0.035));
        check(expected, "capletPrice", () -> pricer.capletPrice(0.035));
        check(expected, "floorletRate", () -> pricer.floorletRate(0.028));
        check(expected, "floorletPrice", () -> pricer.floorletPrice(0.028));
    }

    @Test
    public void testCorrelationNotifies() {
        final SimpleQuote correlation = new SimpleQuote(0.6);
        final BlackIborCouponPricer pricer = new BlackIborCouponPricer(new Handle<>(),
                TimingAdjustment.BivariateLognormal, new Handle<Quote>(correlation));
        final Flag flag = new Flag();
        pricer.addObserver(flag);
        correlation.setValue(0.7);
        assertTrue(flag.isUp());
    }
}
