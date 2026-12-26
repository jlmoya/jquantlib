/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.model.shortrate.calibrationhelpers;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.BlackCalibrationHelper.CalibrationErrorType;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.model.shortrate.calibrationhelpers.CapHelper;
import org.jquantlib.model.shortrate.calibrationhelpers.SwaptionHelper;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.AnalyticCapFloorEngine;
import org.jquantlib.pricingengines.swaption.BlackSwaptionEngine;
import org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Swaption and cap helpers: settlement days, overnight indexes, normal volatilities, errors and times. */
public class CalibrationHelpersTest {

    private final ReferenceReader cpp = ReferenceReader.load("model/shortrate/calibrationhelpers/calibration_helpers");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = new Date(16, Month.September, 2015);
    private final DayCounter thirty360 = new Thirty360(Thirty360.Convention.BondBasis);
    private final DayCounter actual360 = new Actual360();
    private final Period oneYear = years(1), twoYears = years(2), fiveYears = years(5);
    private Date savedDate;
    private Handle< YieldTermStructure > curve;
    private IborIndex euribor;
    private HullWhite model;

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Handle< Quote > quote(final double x) {
        return new Handle<>(new SimpleQuote(x));
    }

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(today);
        curve = new Handle<>(new FlatForward(today, 0.03, new Actual365Fixed()));
        euribor = new Euribor6M(curve);
        model = new HullWhite(curve, 0.05, 0.008);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private JSONObject expected(final String name) {
        return (JSONObject) cpp.getCase(name).expectedRaw();
    }

    private void error(final String name, final CalibrationErrorType error, final VolatilityType type,
            final double volatility, final double shift) {
        final JSONObject e = expected(name);
        final BlackCalibrationHelper swaption = new SwaptionHelper(twoYears, fiveYears, quote(volatility), euribor,
                oneYear, thirty360, actual360, curve, error, Constants.NULL_REAL, 1.0, type, shift);
        swaption.setPricingEngine(new JamshidianSwaptionEngine(model));
        final BlackCalibrationHelper cap = new CapHelper(fiveYears, quote(volatility), euribor, Frequency.Annual,
                thirty360, false, curve, error, type, shift);
        cap.setPricingEngine(new AnalyticCapFloorEngine(model));
        // implied volatilities have an absolute accuracy of 1e-12
        final double relative = error == CalibrationErrorType.ImpliedVolError ? 1.0e-9 : 1.0e-11;
        check.value(name + ", swaption", e.get("swaption"), relative, swaption::calibrationError);
        check.value(name + ", market value of the swaption", e.get("swaptionMarket"), swaption::marketValue);
        check.value(name + ", model value of the swaption", e.get("swaptionModel"), swaption::modelValue);
        check.value(name + ", cap", e.get("cap"), relative, cap::calibrationError);
        check.value(name + ", market value of the cap", e.get("capMarket"), cap::marketValue);
        check.value(name + ", model value of the cap", e.get("capModel"), cap::modelValue);
    }

    @Test
    public void testErrors() {
        final String[] names = { "relative price", "price", "implied volatility" };
        final CalibrationErrorType[] errors = { CalibrationErrorType.RelativePriceError,
                CalibrationErrorType.PriceError, CalibrationErrorType.ImpliedVolError };
        for ( int i = 0; i < names.length; i++ ) {
            error("lognormal, " + names[i], errors[i], VolatilityType.ShiftedLognormal, 0.25, 0.0);
            error("shifted lognormal, " + names[i], errors[i], VolatilityType.ShiftedLognormal, 0.15, 0.02);
            error("normal, " + names[i], errors[i], VolatilityType.Normal, 0.0075, 0.0);
            error("normal, far away, " + names[i], errors[i], VolatilityType.Normal, 0.49, 0.0);
        }
        check.assertNoDifference();
    }

    @Test
    public void testSettlementDays() {
        final Date[] exercises = { new Date(14, Month.April, 2017), new Date(16, Month.September, 2017),
                new Date(18, Month.September, 2017) };
        for ( int i = 0; i < exercises.length; i++ ) {
            for ( final int days : new int[] { Constants.NULL_NATURAL, 0, 5 } ) {
                final String name =
                        "exercise " + i + ", settlement days " + (days == Constants.NULL_NATURAL ? "none" : "" + days);
                final JSONObject e = expected(name);
                final SwaptionHelper toLength = new SwaptionHelper(exercises[i], fiveYears, quote(0.25), euribor,
                        oneYear, thirty360, actual360, curve, CalibrationErrorType.RelativePriceError, 0.035, 100.0,
                        VolatilityType.ShiftedLognormal, 0.0, days);
                final SwaptionHelper toDate = new SwaptionHelper(exercises[i], new Date(20, Month.September, 2021),
                        quote(0.25), euribor, oneYear, thirty360, actual360, curve,
                        CalibrationErrorType.RelativePriceError, 0.025, 100.0, VolatilityType.ShiftedLognormal, 0.0,
                        days);
                check.dates(name + ", length", e.get("length"), () -> toLength.underlying().fixedSchedule().dates());
                check.value(name + ", length, value", e.get("lengthValue"), toLength::marketValue);
                check.same(name + ", length, payer", e.get("lengthPayer"),
                        () -> toLength.underlying().type() == VanillaSwap.Type.Payer);
                check.dates(name + ", date", e.get("date"), () -> toDate.underlying().floatingSchedule().dates());
                check.value(name + ", date, value", e.get("dateValue"), toDate::marketValue);
                check.same(name + ", date, payer", e.get("datePayer"),
                        () -> toDate.underlying().type() == VanillaSwap.Type.Payer);
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void testOvernightIndex() {
        for ( final RateAveraging.Type averaging : RateAveraging.Type.values() ) {
            final String name = averaging == RateAveraging.Type.Simple ? "overnight, simple" : "overnight, compound";
            final JSONObject e = expected(name);
            final SwaptionHelper h = new SwaptionHelper(twoYears, fiveYears, quote(0.25), new Estr(curve), oneYear,
                    actual360, actual360, curve, CalibrationErrorType.RelativePriceError, Constants.NULL_REAL, 1.0,
                    VolatilityType.ShiftedLognormal, 0.0, Constants.NULL_NATURAL, averaging);
            h.setPricingEngine(new BlackSwaptionEngine(curve, 0.20));
            final OvernightIndexedSwap swap = (OvernightIndexedSwap) h.underlying();
            check.value(name + ", rate", e.get("rate"), swap::fixedRate);
            check.same(name + ", dates", e.get("overnightDates"), () -> swap.overnightSchedule().size());
            check.date(name + ", last date", e.get("lastOvernightDate"), () -> swap.overnightSchedule().dates().getLast());
            check.same(name + ", cash flows", e.get("floatingCashFlows"), () -> swap.overnightLeg().size());
            check.value(name + ", market value", e.get("market"), h::marketValue);
            check.value(name + ", model value", e.get("model"), h::modelValue);
            check.value(name + ", error", e.get("error"), 1.0e-11, h::calibrationError);
        }
        check.assertNoDifference();
    }

    private static double[] times(final BlackCalibrationHelper h) {
        final List< Double > times = new ArrayList<>(List.of(0.5));
        h.addTimesTo(times);
        return times.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private SwaptionHelper swaption() {
        return new SwaptionHelper(twoYears, fiveYears, quote(0.25), euribor, oneYear, thirty360, actual360, curve);
    }

    @Test
    public void testTimes() {
        check.values("swaption", cpp.getCase("times of a swaption").expectedRaw(), () -> times(swaption()));
        check.values("cap", cpp.getCase("times of a cap").expectedRaw(), () -> times(
                new CapHelper(years(3), quote(0.25), euribor, Frequency.Annual, thirty360, true, curve)));
        check.assertNoDifference();
    }

    @Test
    public void testPriceFromVolatilityKeepsTheEngine() {
        final JSONObject e = expected("a price in between");
        final PricingEngine engine = new JamshidianSwaptionEngine(model);
        final SwaptionHelper h = swaption();
        h.setPricingEngine(engine);
        check.value("model value", e.get("model"), h::modelValue);
        check.value("black price", e.get("black"), () -> h.blackPrice(0.30));
        check.value("value afterwards", e.get("after"), () -> h.swaption().NPV());
        check.error("no engine", cpp.getCase("no engine").expectedRaw(), () -> {
            final SwaptionHelper none = swaption();
            none.marketValue();
            none.swaption().NPV();
        });
        check.assertNoDifference();
    }
}
