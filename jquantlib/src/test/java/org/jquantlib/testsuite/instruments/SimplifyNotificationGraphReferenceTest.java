/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.testsuite.instruments;

import static org.jquantlib.instruments.SimplifyNotificationGraph.simplifyNotificationGraph;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.CPICoupon;
import org.jquantlib.cashflow.CPICouponPricer;
import org.jquantlib.cashflow.CappedFlooredCoupon;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.DigitalIborCoupon;
import org.jquantlib.cashflow.EquityCashFlow;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.PricerSetter;
import org.jquantlib.cashflow.YoYInflationCoupon;
import org.jquantlib.cashflow.YoYInflationCouponPricer;
import org.jquantlib.cashflow.ZeroInflationCashFlow;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.EquityIndex;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.Swap;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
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

import java.util.List;
import java.util.function.IntSupplier;

/**
 * Which changes reach an instrument and its cash flows, and what the instrument is worth afterwards, when its
 * notification graph was simplified, against C++.
 *
 * <p>Reference: {@code migration-harness/cpp/probes/instruments/simplify_notification_graph_probe.cpp}.
 */
public class SimplifyNotificationGraphReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/simplify_notification_graph");
    private static final List<String> CHANGES = List.of("curve", "discount", "volatility", "spot", "Euribor fixing",
            "inflation fixing", "pricer", "evaluation date");
    private static final Date TODAY = new Date(18, Month.September, 2015);
    private static final Date FIXING = new Date(17, Month.September, 2015);
    private static final Date START = new Date(21, Month.September, 2015);
    private static final Date MIDDLE = new Date(21, Month.March, 2016);
    private static final Date END = new Date(21, Month.September, 2016);
    private static final Date YEAR_START = new Date(16, Month.March, 2014);
    private static final Date YEAR_END = new Date(16, Month.March, 2015);
    private static final Date CPI_BASE = new Date(1, Month.December, 2013);
    private static final Date CPI_FIXING = new Date(1, Month.December, 2014);
    private static final Period LAG = new Period(3, TimeUnit.Months);
    private static final double NOMINAL = 100.0;
    private static final double NONE = Constants.NULL_REAL;

    private final Settings settings = new Settings();
    private final Date savedDate = settings.evaluationDate().clone();
    private final ReferenceCheck check = new ReferenceCheck();

    /** Counts how often it is told, not only the first time after a calculation. */
    private static final class CountingSwap extends Swap {
        private int updates;

        private CountingSwap(final Leg first, final Leg second) {
            super(first, second);
        }

        @Override
        public void update() {
            ++updates;
            super.update();
        }
    }

    private static final class CountingBond extends Bond {
        private int updates;

        private CountingBond(final Leg flows) {
            super(0, new Target(), new Date(), flows);
        }

        @Override
        public void update() {
            ++updates;
            super.update();
        }
    }

    private static final class Counter implements Observer {
        private int count;

        @Override
        public void update() {
            count++;
        }
    }

    private final class Market {
        private final SimpleQuote rate = new SimpleQuote(0.03);
        private final SimpleQuote discountRate = new SimpleQuote(0.02);
        private final SimpleQuote vol = new SimpleQuote(0.2);
        private final SimpleQuote spot = new SimpleQuote(110.0);
        private final Handle<YieldTermStructure> discount = flat(discountRate);
        private final IborIndex euribor = new Euribor6M(flat(rate));
        private final ZeroInflationIndex rpi = new UKRPI();
        private final EquityIndex equity = new EquityIndex("eqIndex", new Target(), new EURCurrency(), flat(rate),
                new Handle<YieldTermStructure>(), new Handle<Quote>(spot));
        private final CPICouponPricer cpiPricer = new CPICouponPricer();
        private final Leg floating = new Leg();
        private final Leg others = new Leg();

        private Market() {
            settings.setEvaluationDate(TODAY.clone());
            euribor.addFixing(FIXING, 0.05, true);
            rpi.addFixing(CPI_BASE, 250.0, true);
            rpi.addFixing(CPI_FIXING, 255.0, true);
            equity.addFixing(FIXING, 100.0, true);
            floating.addAll(List.of(ibor(START, MIDDLE), new CappedFlooredCoupon(ibor(MIDDLE, END), 0.031, NONE),
                    new DigitalIborCoupon(ibor(MIDDLE, END), 0.035, Position.Long, false, 0.01, 0.02, Position.Long,
                            false, NONE, null, false)));
            PricerSetter.setCouponPricer(floating, new BlackIborCouponPricer(new Handle<OptionletVolatilityStructure>(
                    new ConstantOptionletVolatility(TODAY.clone(), new Target(),
                            BusinessDayConvention.ModifiedFollowing, new Handle<Quote>(vol), new Actual365Fixed()))));

            final YoYInflationCoupon yoy = new YoYInflationCoupon(END, NOMINAL, YEAR_START, YEAR_END, 0,
                    new YoYInflationIndex(rpi), LAG, CPI.InterpolationType.Flat, new Actual365Fixed());
            yoy.setPricer(new YoYInflationCouponPricer());
            final CPICoupon cpi = new CPICoupon(250.0, END, NOMINAL, YEAR_START, YEAR_END, rpi, LAG,
                    CPI.InterpolationType.Flat, new Actual365Fixed(), 0.02);
            cpi.setPricer(cpiPricer);
            others.addAll(List.of(new FixedRateCoupon(END, NOMINAL, 0.03, new Actual365Fixed(), START, END), yoy, cpi,
                    new ZeroInflationCashFlow(NOMINAL, rpi, CPI.InterpolationType.Flat, YEAR_START, YEAR_END, LAG, END),
                    new EquityCashFlow(NOMINAL, equity, FIXING, MIDDLE, END)));
        }

        private static Handle<YieldTermStructure> flat(final SimpleQuote quote) {
            return new Handle<YieldTermStructure>(
                    new FlatForward(TODAY.clone(), new Handle<Quote>(quote), new Actual365Fixed()));
        }

        private IborCoupon ibor(final Date from, final Date to) {
            return new IborCoupon(to, NOMINAL, from, to, 2, euribor);
        }

        private void change(final String what) {
            switch (what) {
            case "curve" -> rate.setValue(0.04);
            case "discount" -> discountRate.setValue(0.03);
            case "volatility" -> vol.setValue(0.3);
            case "spot" -> spot.setValue(120.0);
            case "Euribor fixing" -> euribor.addFixing(FIXING, 0.06, true);
            case "inflation fixing" -> rpi.addFixing(CPI_FIXING, 256.0, true);
            case "pricer" -> cpiPricer.update();
            default -> settings.setEvaluationDate(TODAY.add(4));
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

    private void compare(final String name, final JSONObject cpp, final Market m, final Instrument instrument,
            final IntSupplier updates, final String change) {
        check.value(name + " before", cpp.get("before"), instrument::NPV);
        final Counter counter = new Counter();
        instrument.addObserver(counter);
        final int first = updates.getAsInt();
        m.change(change);
        final int told = updates.getAsInt() - first;
        if (cpp.has("updated")) {
            check.same(name + " updated", cpp.get("updated"), () -> told > 0);
        } else {
            check.same(name + " updates", cpp.get("updates"), () -> told);
        }
        check.same(name + " observer", cpp.get("observer"), () -> counter.count);
        final JSONArray calculated = new JSONArray().put(instrument.isCalculated());
        for (final Leg leg : List.of(m.floating, m.others)) {
            for (final CashFlow flow : leg) {
                calculated.put(flow.isCalculated());
            }
        }
        check.same(name + " calculated", cpp.get("calculated").toString(), calculated::toString);
        check.value(name + " after", cpp.get("after"), instrument::NPV);
        instrument.deepUpdate();
        check.value(name + " after a deep update", cpp.get("after a deep update"), instrument::NPV);
    }

    @Test
    public void swaps() {
        for (final String change : CHANGES) {
            final JSONObject cpp = (JSONObject) REFERENCE.getCase("swap/" + change).expectedRaw();
            for (final String how : cpp.keySet()) {
                final Market m = new Market();
                final CountingSwap swap = new CountingSwap(m.floating, m.others);
                swap.setPricingEngine(new DiscountingSwapEngine(m.discount));
                switch (how) {
                case "simplified" -> simplifyNotificationGraph(swap);
                case "coupons unregistered" -> simplifyNotificationGraph(swap, true);
                case "one leg" -> simplifyNotificationGraph(swap, m.others, true);
                default -> { }
                }
                compare(change + ", " + how, cpp.getJSONObject(how), m, swap, () -> swap.updates, change);
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void bonds() {
        for (final String change : CHANGES) {
            final JSONObject cpp = (JSONObject) REFERENCE.getCase("bond/" + change).expectedRaw();
            for (final String how : cpp.keySet()) {
                final Market m = new Market();
                final Leg flows = new Leg();
                flows.addAll(m.floating);
                flows.addAll(m.others);
                final CountingBond bond = new CountingBond(flows);
                bond.setPricingEngine(new DiscountingBondEngine(m.discount));
                switch (how) {
                case "simplified" -> simplifyNotificationGraph(bond);
                case "coupons unregistered" -> simplifyNotificationGraph(bond, true);
                default -> { }
                }
                compare(change + ", " + how, cpp.getJSONObject(how), m, bond, () -> bond.updates, change);
            }
        }
        check.assertNoDifference();
    }
}
