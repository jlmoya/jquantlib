/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.termstructures.OvernightIndexedFundingRateHelper;
import org.jquantlib.indexes.ibor.Aonia;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Australia;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.After;
import org.junit.Test;

/** Port of C++ QuantLib v1.44.1 {@code test-suite/overnightindexedfundingratehelper.cpp}. */
public class OvernightIndexedFundingRateHelperTest {

    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;
    private static final BusinessDayConvention MODIFIED_FOLLOWING = BusinessDayConvention.ModifiedFollowing;

    private record FundingQuote(int length, TimeUnit unit, double margin) {
        Period tenor() {
            return new Period(length, unit);
        }
    }

    private final boolean includeReferenceDateEvents = new Settings().includeReferenceDateEvents();

    @After
    public void restoreSettings() {
        new Settings().setIncludeReferenceDateEvents(includeReferenceDateEvents);
    }

    private static YieldTermStructure flatCurve(final Date referenceDate, final double rate) {
        return new FlatForward(referenceDate, rate, new Actual365Fixed());
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static YieldTermStructure bootstrap(final Date today, final RateHelper... helpers) {
        return new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(Discount.class, LogLinear.class,
                IterativeBootstrap.class, today, helpers, new Actual365Fixed());
    }

    @Test
    public void testUsdCofStyleBootstrap() {
        final Date today = new Date(30, Month.September, 2025);
        new Settings().setEvaluationDate(today.clone());

        final Calendar calendar = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final Sofr sofr = new Sofr(new Handle<>(flatCurve(today, 0.04)));

        final double last = 0.0083935157;
        final FundingQuote[] quotes = {
                new FundingQuote(3, TimeUnit.Months, 0.0008750000), new FundingQuote(6, TimeUnit.Months, 0.0020333333),
                new FundingQuote(9, TimeUnit.Months, 0.0026166667), new FundingQuote(1, TimeUnit.Years, 0.0032250000),
                new FundingQuote(2, TimeUnit.Years, 0.0053769087), new FundingQuote(3, TimeUnit.Years, 0.0068085774),
                new FundingQuote(4, TimeUnit.Years, 0.0076010466), new FundingQuote(5, TimeUnit.Years, last),
                new FundingQuote(6, TimeUnit.Years, last), new FundingQuote(7, TimeUnit.Years, last),
                new FundingQuote(8, TimeUnit.Years, last), new FundingQuote(9, TimeUnit.Years, last),
                new FundingQuote(10, TimeUnit.Years, last), new FundingQuote(12, TimeUnit.Years, last),
                new FundingQuote(15, TimeUnit.Years, last), new FundingQuote(20, TimeUnit.Years, last),
                new FundingQuote(25, TimeUnit.Years, last), new FundingQuote(30, TimeUnit.Years, last),
                new FundingQuote(40, TimeUnit.Years, last)};

        final OvernightIndexedFundingRateHelper[] helpers = new OvernightIndexedFundingRateHelper[quotes.length];
        for (int i = 0; i < quotes.length; ++i) {
            helpers[i] = new OvernightIndexedFundingRateHelper(quote(quotes[i].margin()), quotes[i].tenor(), 2,
                    calendar, MODIFIED_FOLLOWING, false, sofr, new Period(3, TimeUnit.Months), new Actual360(), 2,
                    true);
        }
        final YieldTermStructure curve = bootstrap(today, helpers);
        curve.discount(helpers[helpers.length - 1].pillarDate());

        final Date start = calendar.advance(today, 2, TimeUnit.Days, FOLLOWING, false);
        for (int i = 0; i < quotes.length; ++i) {
            final Date maturity = calendar.advance(start, quotes[i].tenor(), MODIFIED_FOLLOWING, false);
            assertEquals(calendar.advance(maturity, 2, TimeUnit.Days, FOLLOWING, false), helpers[i].pillarDate());
            assertEquals("the " + quotes[i].tenor() + " funding margin", quotes[i].margin(),
                    helpers[i].impliedQuote(), 1.0e-11);
        }
    }

    @Test
    public void testLaggedCashFlowsAndDatedConstructor() {
        final Date today = new Date(30, Month.September, 2025);
        new Settings().setEvaluationDate(today.clone());

        final Calendar calendar = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final Sofr sofr = new Sofr(new Handle<>(flatCurve(today, 0.041)));
        final Date start = new Date(2, Month.October, 2025);
        final Date end = start.add(new Period(2, TimeUnit.Years));

        final OvernightIndexedFundingRateHelper helper = new OvernightIndexedFundingRateHelper(quote(0.003), start,
                end, calendar, MODIFIED_FOLLOWING, false, sofr, new Period(3, TimeUnit.Months), new Actual360(), 2,
                true);
        final YieldTermStructure discountCurve = flatCurve(today, 0.047);
        helper.setTermStructure(discountCurve);

        final Leg overnightLeg = helper.swap().leg(0);
        final Leg exchanges = helper.swap().leg(1);
        final Date expectedInitial = calendar.advance(start, 2, TimeUnit.Days, FOLLOWING, false);
        final Date expectedFinal =
                calendar.advance(calendar.adjust(end, MODIFIED_FOLLOWING), 2, TimeUnit.Days, FOLLOWING, false);

        assertEquals(2, exchanges.size());
        assertEquals(expectedInitial, exchanges.first().date());
        assertEquals(expectedFinal, exchanges.last().date());
        assertEquals(expectedFinal, overnightLeg.last().date());
        assertEquals(calendar.adjust(end, MODIFIED_FOLLOWING), helper.maturityDate());
        assertEquals(expectedFinal, helper.pillarDate());

        double overnightNpv = 0.0;
        double annuity = 0.0;
        for (final CashFlow cf : overnightLeg) {
            final Coupon coupon = (Coupon) cf;
            final double discount = discountCurve.discount(cf.date());
            overnightNpv += cf.amount() * discount;
            annuity += coupon.nominal() * coupon.accrualPeriod() * discount;
        }
        final double expectedMargin = (100.0 * discountCurve.discount(expectedInitial)
                - 100.0 * discountCurve.discount(expectedFinal) - overnightNpv) / annuity;
        assertTight(expectedMargin, helper.impliedQuote(), 1.0e-13);
    }

    @Test
    public void testSameDayOvernightPillar() {
        final Date today = new Date(15, Month.July, 2026);
        new Settings().setEvaluationDate(today.clone());
        new Settings().setIncludeReferenceDateEvents(false);

        final Aonia aonia = new Aonia(new Handle<>(flatCurve(today, 0.04)));
        final double margin = 0.0004;
        final OvernightIndexedFundingRateHelper helper = new OvernightIndexedFundingRateHelper(quote(margin),
                new Period(1, TimeUnit.Days), 0, new Australia(), FOLLOWING, false, aonia,
                new Period(12, TimeUnit.Months), new Actual365Fixed(), 0, true);
        final YieldTermStructure curve = bootstrap(today, helper);

        assertEquals(new Date(16, Month.July, 2026), helper.pillarDate());
        curve.discount(helper.pillarDate());
        assertEquals(margin, helper.impliedQuote(), 1.0e-11);
    }
}
