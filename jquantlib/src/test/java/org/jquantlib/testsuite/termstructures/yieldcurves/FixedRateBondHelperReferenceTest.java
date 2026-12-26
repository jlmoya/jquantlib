/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.instruments.Bond;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FixedRateBondHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * Dates, quotes and notifications of the helper for fixed-rate bonds, and a curve that is made of such helpers, against
 * C++. The last coupon of every bond is on a weekend.
 *
 * <p>Reference: {@code migration-harness/cpp/probes/termstructures/yield/fixed_rate_bond_helper_probe.cpp}.
 */
public class FixedRateBondHelperReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/yield/fixed_rate_bond_helper");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date LATER = new Date(14, Month.March, 2016);
    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;

    private final Settings settings = new Settings();
    private final Date savedDate = settings.evaluationDate().clone();
    private final DayCounter thirty360 = new Thirty360(Thirty360.Convention.BondBasis);
    private final DayCounter act365 = new Actual365Fixed();
    private final Calendar target = new Target();

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
    }

    private static final class Counter implements Observer {
        private int count;

        @Override
        public void update() {
            count++;
        }
    }

    private RateHelper helper(final String kind, final Quote quote, final int years, final double rate) {
        final Handle<Quote> price = new Handle<>(quote);
        final double[] coupons = {rate};
        final Schedule schedule = new Schedule(new Date(19, Month.March, 2015), new Date(19, Month.March, 2016 + years),
                new Period(6, TimeUnit.Months), target, BusinessDayConvention.Unadjusted,
                BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward, false);
        return switch (kind) {
            case "defaults" -> new FixedRateBondHelper(price, 3, 100.0, schedule, coupons, thirty360);
            case "unadjusted" -> new FixedRateBondHelper(price, 3, 100.0, schedule, coupons, thirty360,
                    BusinessDayConvention.Unadjusted);
            case "redemption" -> new FixedRateBondHelper(price, 3, 100.0, schedule, coupons, thirty360, FOLLOWING,
                    102.0);
            case "issued later" -> new FixedRateBondHelper(price, 3, 100.0, schedule, coupons, thirty360, FOLLOWING,
                    100.0, new Date(21, Month.March, 2016));
            case "payment calendar" -> new FixedRateBondHelper(price, 3, 100.0, schedule, coupons, thirty360,
                    FOLLOWING, 100.0, new Date(), new NullCalendar());
            case "ex coupon" -> new FixedRateBondHelper(price, 3, 100.0, schedule, coupons, thirty360, FOLLOWING,
                    100.0, new Date(), target, new Period(7, TimeUnit.Days), target, BusinessDayConvention.Preceding,
                    false);
            case "dirty" -> new FixedRateBondHelper(price, 3, 100.0, schedule, coupons, thirty360, FOLLOWING, 100.0,
                    new Date(), new Calendar(), new Period(), new Calendar(), BusinessDayConvention.Unadjusted, false,
                    Bond.Price.Type.Dirty);
            default -> throw new IllegalArgumentException(kind);
        };
    }

    @Test
    public void helpersMatchCpp() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String kind : REFERENCE.caseNames()) {
            if (kind.equals("curve")) {
                continue;
            }
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(kind).expectedRaw();
            settings.setEvaluationDate(TODAY);
            final SimpleQuote price = new SimpleQuote(101.0);
            final RateHelper helper = helper(kind, price, 2, 0.04);
            final Counter counter = new Counter();
            helper.addObserver(counter);
            check.date(kind + ", earliest", cpp.get("earliestDate"), helper::earliestDate);
            check.date(kind + ", latest", cpp.get("latestDate"), helper::latestDate);
            check.date(kind + ", maturity", cpp.get("maturityDate"), helper::maturityDate);
            check.date(kind + ", latest relevant", cpp.get("latestRelevantDate"), helper::latestRelevantDate);
            check.date(kind + ", pillar", cpp.get("pillarDate"), helper::pillarDate);
            check.error(kind + ", without curve", cpp.get("without curve"), helper::impliedQuote);

            final FlatForward curve = new FlatForward(TODAY, 0.03, act365);
            helper.setTermStructure(curve);
            check.value(kind + ", implied quote", cpp.get("impliedQuote"), helper::impliedQuote);
            check.value(kind + ", quote error", cpp.get("quoteError"), helper::quoteError);
            counter.count = 0;
            price.setValue(100.5);
            check.same(kind + ", told of the quote", cpp.get("told of the quote"), () -> counter.count);
            counter.count = 0;
            settings.setEvaluationDate(LATER);
            check.same(kind + ", told of the date", cpp.get("told of the date"), () -> counter.count);

            final FlatForward later = new FlatForward(LATER, 0.03, act365);
            helper.setTermStructure(later);
            check.value(kind + ", implied quote later", cpp.get("impliedQuote later"), helper::impliedQuote);
            check.date(kind + ", earliest later", cpp.get("earliestDate later"), helper::earliestDate);
        }
        check.assertNoDifference();
    }

    @Test
    public void curveMatchesCpp() {
        settings.setEvaluationDate(TODAY);
        final double[] prices = {100.4, 101.0, 101.2, 100.8};
        final RateHelper[] helpers = new RateHelper[prices.length];
        for (int i = 0; i < prices.length; ++i) {
            helpers[i] = helper("defaults", new SimpleQuote(prices[i]), i + 1, 0.02 + 0.004 * i);
        }
        final PiecewiseYieldCurve<?, ?, ?> curve = new PiecewiseYieldCurve<>(Discount.class, LogLinear.class,
                IterativeBootstrap.class, TODAY, helpers, act365, new LogLinear(), new IterativeBootstrap());
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("curve").expectedRaw();
        final ReferenceCheck check = new ReferenceCheck();
        check.dates("dates", cpp.get("dates"),
                () -> curve.nodes().stream().map(node -> node.first()).toList());
        check.values("discounts", cpp.get("discounts"),
                () -> curve.nodes().stream().mapToDouble(node -> node.second()).toArray());
        check.assertNoDifference();
    }
}
