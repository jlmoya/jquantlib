/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.instruments.Swap;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.MultipleResetsSwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.OISRateHelper;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * What reaches the swap of a swap helper: how often the swap and the helper are told of a change, which coupons are still
 * calculated then, and what the swap is worth before and after a deep update, against C++. The coupons of these swaps
 * observe nothing.
 *
 * <p>Reference: {@code migration-harness/cpp/probes/termstructures/yield/swap_helper_graph_probe.cpp}.
 */
public class SwapHelperGraphTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/yield/swap_helper_graph");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date EURIBOR_FIXING = new Date(14, Month.September, 2015);
    private static final Date LATER = new Date(21, Month.September, 2015);
    private static final Period ONE_YEAR = new Period(1, TimeUnit.Years);
    private static final Period NOW = new Period(0, TimeUnit.Days);

    private final Settings settings = new Settings();
    private final Date savedDate = settings.evaluationDate().clone();
    private final ReferenceCheck check = new ReferenceCheck();

    private static final class Counter implements Observer {
        private int count;

        @Override
        public void update() {
            count++;
        }
    }

    private final class Market {
        private final SimpleQuote rate = new SimpleQuote(0.02);
        private final SimpleQuote discountRate = new SimpleQuote(0.01);
        private final SimpleQuote quote = new SimpleQuote(0.02);
        private final FlatForward curve = flat(rate);
        private final FlatForward discount = flat(discountRate);
        private final FloatingRateCouponPricer iborPricer = new BlackIborCouponPricer();
        private final FloatingRateCouponPricer overnightPricer = new CompoundingOvernightIndexedCouponPricer();
        private RateHelper helper;
        private Swap swap;

        private static FlatForward flat(final SimpleQuote q) {
            return new FlatForward(TODAY.clone(), new Handle<Quote>(q), new Actual365Fixed());
        }

        private void take(final String kind) {
            final Handle<Quote> h = new Handle<>(quote);
            final Handle<YieldTermStructure> d = new Handle<>(discount);
            switch (kind) {
            case "swap" -> {
                final SwapRateHelper made = new SwapRateHelper(h, new Period(2, TimeUnit.Years), new Target(),
                        Frequency.Annual, BusinessDayConvention.ModifiedFollowing,
                        new Thirty360(Thirty360.Convention.BondBasis), new Euribor6M(), new Handle<Quote>(), NOW, d, 0,
                        Pillar.Choice.LastRelevantDate, new Date(), false, null, null, iborPricer);
                helper = made;
                swap = made.swap();
            }
            case "ois" -> {
                final OISRateHelper made = new OISRateHelper(0, ONE_YEAR, h, new Estr(), d, false, 0,
                        BusinessDayConvention.Following, Frequency.Quarterly, new Calendar(), NOW,
                        new Handle<Quote>(new SimpleQuote(0.0)), Pillar.Choice.LastRelevantDate, new Date(),
                        RateAveraging.Type.Compound, null, null, new Calendar(), Constants.NULL_NATURAL, 0, false,
                        overnightPricer, DateGeneration.Rule.Backward, new Calendar(),
                        BusinessDayConvention.ModifiedFollowing);
                helper = made;
                swap = made.swap();
            }
            default -> {
                final MultipleResetsSwapRateHelper made = new MultipleResetsSwapRateHelper(0, ONE_YEAR, h,
                        new Euribor3M(), 2, d, RateAveraging.Type.Compound, 0.0, Frequency.NoFrequency, null,
                        BusinessDayConvention.ModifiedFollowing);
                helper = made;
                swap = made.swap();
            }
            }
            helper.setTermStructure(curve);
        }

        private void change(final String what) {
            switch (what) {
            case "curve" -> rate.setValue(0.03);
            case "discount" -> discountRate.setValue(0.02);
            case "quote" -> quote.setValue(0.03);
            case "Euribor fixing" -> {
                new Euribor6M().addFixing(EURIBOR_FIXING, 0.06, true);
                new Euribor3M().addFixing(EURIBOR_FIXING, 0.06, true);
            }
            case "Estr fixing" -> new Estr().addFixing(TODAY, 0.06, true);
            case "pricer" -> {
                iborPricer.update();
                overnightPricer.update();
            }
            case "evaluation date" -> settings.setEvaluationDate(LATER.clone());
            case "helper" -> helper.update();
            default -> throw new IllegalArgumentException(what);
            }
        }
    }

    @Before
    public void setUp() {
        IndexManager.getInstance().clearHistories();
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistories();
        settings.setEvaluationDate(savedDate);
    }

    private static String calculated(final Swap swap) {
        final JSONArray result = new JSONArray().put(swap.isCalculated());
        for (final Leg leg : swap.legs()) {
            for (final CashFlow flow : leg) {
                result.put(flow.isCalculated());
            }
        }
        return result.toString();
    }

    @Test
    public void changes() {
        for (final String name : REFERENCE.caseNames()) {
            final ReferenceReader.Case c = REFERENCE.getCase(name);
            final JSONObject cpp = (JSONObject) c.expectedRaw();
            settings.setEvaluationDate(TODAY.clone());
            for (final int day : new int[] {14, 15, 16, 17, 18, 21}) {
                final Date d = new Date(day, Month.September, 2015);
                new Euribor6M().addFixing(d, 0.05, true);
                new Euribor3M().addFixing(d, 0.05, true);
                new Estr().addFixing(d, 0.05, true);
            }
            final Market m = new Market();
            m.take(c.inputs().getString("helper"));
            check.value(name + ", implied quote", cpp.get("implied quote"), m.helper::impliedQuote);
            check.same(name + ", calculated", cpp.get("calculated").toString(), () -> calculated(m.swap));
            check.value(name + ", value", cpp.get("value"), m.swap::NPV);
            final Counter swapTold = new Counter();
            final Counter helperTold = new Counter();
            m.swap.addObserver(swapTold);
            m.helper.addObserver(helperTold);
            m.change(c.inputs().getString("change"));
            check.same(name + ", swap told", cpp.get("swap told"), () -> swapTold.count);
            check.same(name + ", helper told", cpp.get("helper told"), () -> helperTold.count);
            check.same(name + ", calculated after", cpp.get("calculated after").toString(), () -> calculated(m.swap));
            check.value(name + ", value after", cpp.get("value after"), m.swap::NPV);
            check.value(name + ", implied quote after", cpp.get("implied quote after"), m.helper::impliedQuote);
            m.swap.deepUpdate();
            check.value(name + ", value after a deep update", cpp.get("value after a deep update"), m.swap::NPV);
        }
        check.assertNoDifference();
    }
}
