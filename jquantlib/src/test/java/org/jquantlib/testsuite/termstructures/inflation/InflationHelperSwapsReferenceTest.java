/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.inflation;

import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.InflationIndex;
import org.jquantlib.indexes.inflation.EUHICP;
import org.jquantlib.indexes.inflation.YYEUHICP;
import org.jquantlib.instruments.YearOnYearInflationSwap;
import org.jquantlib.instruments.ZeroCouponInflationSwap;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BootstrapHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.termstructures.inflation.YearOnYearInflationSwapHelper;
import org.jquantlib.termstructures.inflation.ZeroCouponInflationSwapHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The swaps in the helpers of inflation curves, against C++: their values, which are not discounted for a zero-coupon
 * swap, and whether the helpers tell of a move of the evaluation date. Reference:
 * {@code migration-harness/cpp/probes/termstructures/inflation/inflation_helper_swaps_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class InflationHelperSwapsReferenceTest {

    private final YoYHelperFixture yoyHelpers = new YoYHelperFixture();

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/inflation/inflation_helper_swaps");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date END = new Date(16, Month.September, 2020);
    private static final Date[] NODES =
            { new Date(1, Month.June, 2015), new Date(1, Month.June, 2018), new Date(1, Month.June, 2026) };
    private static final double[] RATES = { 0.01, 0.03, 0.02 };
    private static final Period LAG = new Period(3, TimeUnit.Months);
    private static final Calendar CALENDAR = new Target();
    private static final BusinessDayConvention CONVENTION = BusinessDayConvention.ModifiedFollowing;
    private static final DayCounter DC = new Thirty360(Thirty360.Convention.BondBasis);
    private static final CPI.InterpolationType FLAT = CPI.InterpolationType.Flat;

    private final String name;
    private final Handle<Quote> quote = new Handle<>(new SimpleQuote(0.02));
    private final Date savedDate = new Settings().evaluationDate().clone();
    private final ReferenceCheck check = new ReferenceCheck();

    public InflationHelperSwapsReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
        IndexManager.getInstance().clearHistories();
    }

    @After
    public void restore() {
        yoyHelpers.close();
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void swapsAsInCpp() {
        final ReferenceReader.Case reference = REFERENCE.getCase(name);
        final long start = reference.inputs().getLong("start");
        final Date startDate = start == 0 ? new Date() : new Date(start);
        if ( name.startsWith("zero") ) {
            final EUHICP index = new EUHICP();
            for (int month = 5; month <= 8; month++) {
                addFixing(index, month, 100.0 + month);
            }
            final ZeroCouponInflationSwapHelper helper = new ZeroCouponInflationSwapHelper(quote, LAG, startDate, END,
                    CALENDAR, CONVENTION, DC, index, FLAT);
            helper.setTermStructure(new InterpolatedZeroInflationCurve<>(Linear.class, TODAY, NODES, RATES,
                    Frequency.Monthly, new Actual365Fixed()));
            compare(reference, helper, () -> helper.swap().startDate(), () -> {
                final ZeroCouponInflationSwap swap = helper.swap();
                return new double[] { swap.fixedLegNPV(), swap.inflationLegNPV(), swap.legBPS(0) };
            });
        } else {
            final YYEUHICP index = new YYEUHICP();
            for (int month = 5; month <= 8; month++) {
                addFixing(index, month, 0.01);
            }
            final Handle<YieldTermStructure> nominal =
                    new Handle<>(new FlatForward(TODAY, 0.04, new Actual365Fixed()));
            final YearOnYearInflationSwapHelper helper = yoyHelpers.track(new YearOnYearInflationSwapHelper(
                    quote, LAG, startDate, END,
                    CALENDAR, CONVENTION, DC, index, FLAT, nominal));
            helper.setTermStructure(new InterpolatedYoYInflationCurve<>(Linear.class, TODAY, NODES, RATES,
                    Frequency.Monthly, new Actual365Fixed()));
            compare(reference, helper, () -> helper.swap().startDate(), () -> {
                final YearOnYearInflationSwap swap = helper.swap();
                return new double[] { swap.fixedLegNPV(), swap.yoyLegNPV(), swap.legBPS(0) };
            });
        }
        check.assertNoDifference();
    }

    private static void addFixing(final InflationIndex index, final int month, final double value) {
        index.addFixing(new Date(1, Month.valueOf(month), 2015), value, true);
    }

    private void compare(final ReferenceReader.Case reference, final BootstrapHelper<?> helper,
            final Supplier<Date> startDate, final Supplier<double[]> values) {
        final Flag flag = new Flag();
        helper.addObserver(flag);
        new Settings().setEvaluationDate(TODAY.add(reference.inputs().getInt("move")));
        final JSONObject expected = (JSONObject) reference.expectedRaw();
        assertEquals("told", expected.getBoolean("told"), flag.isUp());
        check.date("start", expected.get("start"), startDate);
        final Object implied = expected.get("implied");
        if ( implied instanceof final JSONObject refused ) {
            check.error("implied quote", refused.get("error"), helper::impliedQuote);
        } else {
            check.value("implied quote", implied, helper::impliedQuote);
        }
        check.values("values", expected.get("values"), values);
    }
}
