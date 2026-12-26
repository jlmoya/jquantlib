/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertFalse;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.BlackCompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.BlackYoYInflationCouponPricer;
import org.jquantlib.cashflow.CPICashFlow;
import org.jquantlib.cashflow.CPICoupon;
import org.jquantlib.cashflow.CPICouponPricer;
import org.jquantlib.cashflow.CappedFlooredCoupon;
import org.jquantlib.cashflow.CappedFlooredOvernightIndexedCoupon;
import org.jquantlib.cashflow.CappedFlooredYoYInflationCoupon;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CmsCoupon;
import org.jquantlib.cashflow.CompoundingMultipleResetsPricer;
import org.jquantlib.cashflow.DigitalIborCoupon;
import org.jquantlib.cashflow.EquityCashFlow;
import org.jquantlib.cashflow.EquityCashFlowPricer;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.InflationCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.LinearTsrPricer;
import org.jquantlib.cashflow.MultipleResetsCoupon;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.cashflow.YoYInflationCoupon;
import org.jquantlib.cashflow.ZeroInflationCashFlow;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.coupons.StrippedCappedFlooredCoupon;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.EquityIndex;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.Index;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.Cap;
import org.jquantlib.instruments.CompositeInstrument;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.instruments.bonds.FloatingRateBond;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.BlackSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.AbstractYieldTermStructure;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.volatility.inflation.ConstantYoYOptionletVolatility;
import org.jquantlib.termstructures.volatility.inflation.YoYOptionletVolatilitySurface;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * Cash flows are lazy objects: what their observers see when something changes, and which amounts they keep, against C++.
 * Then the same for the instruments that hold cash flows.
 *
 * <p>Reference: {@code migration-harness/cpp/probes/cashflows/lazy_cash_flows_probe.cpp}.
 */
public class LazyCashFlowsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("cashflows/lazy_cash_flows");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date FIXING = new Date(17, Month.September, 2015);
    private static final Date START = new Date(21, Month.September, 2015);
    private static final Date END = new Date(21, Month.March, 2016);
    private static final Date YEAR_START = new Date(16, Month.March, 2014);
    private static final Date YEAR_END = new Date(16, Month.March, 2015);
    private static final Date CPI_FIXING = new Date(1, Month.December, 2014);
    private static final Date CPI_BASE = new Date(1, Month.December, 2013);
    private static final Period LAG = new Period(3, TimeUnit.Months);
    private static final Period ONE_YEAR = new Period(1, TimeUnit.Years);
    private static final Period TEN_YEARS = new Period(10, TimeUnit.Years);
    private static final BusinessDayConvention MODIFIED = BusinessDayConvention.ModifiedFollowing;
    private static final CPI.InterpolationType FLAT = CPI.InterpolationType.Flat;
    private static final double NOMINAL = 100.0;
    private static final double NONE = Constants.NULL_REAL;

    private final Settings settings = new Settings();
    private final Date savedDate = settings.evaluationDate().clone();
    private final ReferenceCheck check = new ReferenceCheck();

    private static final class Counter implements Observer {
        private int count;

        @Override
        public void update() {
            count++;
        }

        private int take() {
            final int n = count;
            count = 0;
            return n;
        }
    }

    /** @param held what the object is made from, or null */
    private record Subject(Observable object, Observable held, DoubleSupplier value, Map<String, Runnable> changes) {
    }

    /** Counts what the observers of a subject and of what it is made from are told. */
    private static final class Watch {
        private final Counter own = new Counter();
        private final Counter held = new Counter();

        private Watch(final Subject s) {
            s.object.addObserver(own);
            if (s.held != null) {
                s.held.addObserver(held);
            }
        }

        private String take() {
            return "[" + own.take() + "," + held.take() + "]";
        }
    }

    /**
     * A flat curve that notifies as the one of C++, which is a lazy object: twice if it was asked for a discount since the
     * last change, else once. {@code FlatForward} of the port always notifies once.
     */
    private static final class FlatCurve extends AbstractYieldTermStructure {
        private final Quote quote;
        private InterestRate rate;

        private FlatCurve(final Quote quote) {
            super(TODAY.clone(), new Calendar(), new Actual365Fixed());
            this.quote = quote;
            quote.addObserver(this);
        }

        @Override
        protected double discountImpl(final double t) {
            if (rate == null) {
                rate = new InterestRate(quote.value(), dayCounter(), Compounding.Continuous, Frequency.Annual);
            }
            return rate.discountFactor(t);
        }

        @Override
        public Date maxDate() {
            return Date.maxDate();
        }

        @Override
        public void update() {
            if (rate != null) {
                rate = null;
                notifyObservers();
            }
            super.update();
        }
    }

    private static final class Market {
        private final SimpleQuote rate = new SimpleQuote(0.03);
        private final SimpleQuote discountRate = new SimpleQuote(0.02);
        private final SimpleQuote vol = new SimpleQuote(0.2);
        private final Handle<Quote> volHandle = new Handle<Quote>(vol);
        private final Handle<YieldTermStructure> curve = flat(rate);
        private final Handle<YieldTermStructure> discount = flat(discountRate);

        private static Handle<YieldTermStructure> flat(final SimpleQuote quote) {
            return new Handle<YieldTermStructure>(new FlatCurve(quote));
        }

        private Handle<OptionletVolatilityStructure> optionletVol() {
            return new Handle<OptionletVolatilityStructure>(new ConstantOptionletVolatility(TODAY.clone(),
                    new Target(), MODIFIED, volHandle, new Actual365Fixed()));
        }

        private Handle<SwaptionVolatilityStructure> swaptionVol() {
            return new Handle<SwaptionVolatilityStructure>(new ConstantSwaptionVolatility(TODAY.clone(), new Target(),
                    MODIFIED, volHandle, new Actual365Fixed()));
        }

        private FloatingRateCouponPricer iborPricer() {
            return new BlackIborCouponPricer(optionletVol());
        }

        private FloatingRateCouponPricer overnightPricer() {
            return new BlackCompoundingOvernightIndexedCouponPricer(optionletVol());
        }

        private IborCoupon ibor() {
            return ibor(START, END);
        }

        private IborCoupon ibor(final Date from, final Date to) {
            return new IborCoupon(to, NOMINAL, from, to, 2, new Euribor6M(curve));
        }

        private OvernightIndexedCoupon overnight() {
            final Date to = new Date(17, Month.December, 2015);
            return new OvernightIndexedCoupon(to, NOMINAL, FIXING, to, new Sofr(curve));
        }

        private CmsCoupon cms() {
            return new CmsCoupon(END, NOMINAL, START, END, 2, new EuriborSwapIsdaFixA(TEN_YEARS, curve));
        }
    }

    @After
    public void restoreDate() {
        settings.setEvaluationDate(savedDate);
    }

    private void reset(final boolean fixed) {
        settings.setEvaluationDate(fixed ? FIXING.add(1) : TODAY.clone());
        final Market m = new Market();
        for (final Index index : List.of(new Euribor6M(m.curve), new Sofr(m.curve),
                new EuriborSwapIsdaFixA(TEN_YEARS, m.curve))) {
            index.addFixing(FIXING, 0.05, true);
        }
    }

    //
    // changes
    //

    private static Runnable bump(final SimpleQuote quote) {
        return () -> quote.setValue(1.1 * quote.value());
    }

    private static Runnable newFixing(final Index index, final Date date, final double first) {
        index.addFixing(date, first, true);
        final double[] value = {first};
        return () -> index.addFixing(date, value[0] *= 1.1, true);
    }

    private void nextDay() {
        settings.setEvaluationDate(settings.evaluationDate().add(1));
    }

    //
    // subjects
    //

    private Subject cashFlow(final CashFlow flow, final CashFlow held, final Map<String, Runnable> changes) {
        final Map<String, Runnable> all = new HashMap<>(changes);
        all.put("deep update", flow::deepUpdate);
        all.put("update", flow::update);
        all.put("evaluation date", this::nextDay);
        return new Subject(flow, held, flow::amount, all);
    }

    private Subject floating(final FloatingRateCoupon coupon, final CashFlow held, final Market m,
            final Supplier<FloatingRateCouponPricer> newPricer, final Map<String, Runnable> changes) {
        final FloatingRateCouponPricer pricer = newPricer.get();
        coupon.setPricer(pricer);
        final Map<String, Runnable> all = new HashMap<>(changes);
        all.put("curve", bump(m.rate));
        all.put("volatility", bump(m.vol));
        all.put("pricer notifies", pricer::update);
        all.put("pricer", () -> coupon.setPricer(newPricer.get()));
        all.put("fixing", newFixing(coupon.index(), FIXING, 0.05));
        return cashFlow(coupon, held, all);
    }

    private static FixedRateCoupon fixedRate() {
        return new FixedRateCoupon(NOMINAL, END, 0.03, new Actual365Fixed(), START, END);
    }

    private Map<String, Supplier<Subject>> fixedFlows() {
        return Map.of("simple cash flow", () -> cashFlow(new SimpleCashFlow(NOMINAL, END), null, Map.of()),
                "fixed dividend", () -> cashFlow(new FixedDividend(NOMINAL, END), null, Map.of()),
                "fixed-rate coupon", () -> cashFlow(fixedRate(), null, Map.of()));
    }

    private static final class RatioPricer extends EquityCashFlowPricer {
        @Override
        public void initialize(final EquityCashFlow flow) {
            index_ = (EquityIndex) flow.index();
            baseDate_ = flow.baseDate();
            fixingDate_ = flow.fixingDate();
        }

        @Override
        public double price() {
            return index_.fixing(fixingDate_) / index_.fixing(baseDate_);
        }
    }

    private Subject equity(final boolean withPricer) {
        final Market m = new Market();
        final SimpleQuote spot = new SimpleQuote(100.0);
        final EquityIndex index = new EquityIndex("eqIndex", new Target(), new EURCurrency(), m.curve,
                new Handle<YieldTermStructure>(), new Handle<Quote>(spot));
        final Map<String, Runnable> changes = new HashMap<>();
        changes.put("fixing", newFixing(index, TODAY, 100.0));
        changes.put("curve", bump(m.rate));
        changes.put("spot", bump(spot));
        final EquityCashFlow flow = new EquityCashFlow(NOMINAL, index, TODAY, END, END);
        if (withPricer) {
            final EquityCashFlowPricer pricer = new RatioPricer();
            flow.setPricer(pricer);
            changes.put("pricer notifies", pricer::update);
            changes.put("pricer", () -> flow.setPricer(new RatioPricer()));
            changes.put("no pricer", () -> flow.setPricer(null));
        }
        return cashFlow(flow, null, changes);
    }

    private static UKRPI ukrpi() {
        final UKRPI index = new UKRPI();
        index.addFixing(CPI_BASE, 250.0, true);
        return index;
    }

    private Map<String, Supplier<Subject>> indexedFlows() {
        return Map.of("CPI cash flow", () -> {
            final UKRPI index = ukrpi();
            return cashFlow(new CPICashFlow(NOMINAL, index, new Date(), 250.0, YEAR_END, LAG, FLAT, YEAR_END), null,
                    Map.of("fixing", newFixing(index, CPI_FIXING, 255.0)));
        }, "zero inflation cash flow", () -> {
            final UKRPI index = ukrpi();
            return cashFlow(new ZeroInflationCashFlow(NOMINAL, index, FLAT, YEAR_START, YEAR_END, LAG, YEAR_END), null,
                    Map.of("fixing", newFixing(index, CPI_FIXING, 255.0)));
        }, "equity cash flow", () -> equity(false), "equity cash flow with a pricer", () -> equity(true));
    }

    private Subject cappedOvernight(final double floor, final boolean naked, final boolean forwarding) {
        final Market m = new Market();
        final OvernightIndexedCoupon coupon = m.overnight();
        final CappedFlooredOvernightIndexedCoupon capped =
                new CappedFlooredOvernightIndexedCoupon(coupon, 0.035, floor, naked, false);
        if (forwarding) {
            capped.alwaysForwardNotifications();
        }
        return floating(capped, coupon, m, m::overnightPricer, Map.of("held coupon", coupon::update));
    }

    private static DigitalIborCoupon digital(final IborCoupon coupon, final double call, final double put) {
        return new DigitalIborCoupon(coupon, call, Position.Long, false, 0.01, put, Position.Long, false, NONE, null,
                false);
    }

    private Map<String, Supplier<Subject>> floatingRateCoupons() {
        final Map<String, Supplier<Subject>> makers = new HashMap<>();
        makers.put("Ibor coupon", () -> {
            final Market m = new Market();
            final IborCoupon coupon = m.ibor();
            return floating(coupon, null, m, m::iborPricer, Map.of("no pricer", () -> coupon.setPricer(null)));
        });
        makers.put("capped Ibor coupon", () -> {
            final Market m = new Market();
            final IborCoupon coupon = m.ibor();
            return floating(new CappedFlooredCoupon(coupon, 0.035, 0.02), coupon, m, m::iborPricer,
                    Map.of("held coupon", coupon::update, "pricer of the held coupon",
                            () -> coupon.setPricer(m.iborPricer())));
        });
        makers.put("digital Ibor coupon", () -> {
            final Market m = new Market();
            final IborCoupon coupon = m.ibor();
            return floating(digital(coupon, 0.035, 0.02), coupon, m, m::iborPricer,
                    Map.of("held coupon", coupon::update));
        });
        makers.put("stripped capped Ibor coupon", () -> {
            final Market m = new Market();
            final CappedFlooredCoupon capped = new CappedFlooredCoupon(m.ibor(), 0.035, 0.02);
            return floating(new StrippedCappedFlooredCoupon(capped), capped, m, m::iborPricer,
                    Map.of("held coupon", capped::update));
        });
        makers.put("overnight coupon", () -> {
            final Market m = new Market();
            return floating(m.overnight(), null, m, m::overnightPricer, Map.of());
        });
        makers.put("capped overnight coupon", () -> cappedOvernight(0.02, false, false));
        makers.put("naked cap on an overnight coupon", () -> cappedOvernight(NONE, true, false));
        makers.put("forwarding capped overnight coupon", () -> cappedOvernight(0.02, false, true));
        makers.put("CMS coupon", () -> {
            final Market m = new Market();
            final SimpleQuote reversion = new SimpleQuote(0.02);
            return floating(m.cms(), null, m, () -> new AnalyticHaganPricer(m.swaptionVol(),
                    GFunctionFactory.YieldCurveModel.ParallelShifts, new Handle<Quote>(reversion)),
                    Map.of("mean reversion", bump(reversion)));
        });
        makers.put("CMS coupon with a linear pricer", () -> {
            final Market m = new Market();
            final SimpleQuote reversion = new SimpleQuote(0.02);
            return floating(m.cms(), null, m, () -> new LinearTsrPricer(m.swaptionVol(), new Handle<Quote>(reversion),
                    m.discount, new LinearTsrPricer.Settings(), null),
                    Map.of("mean reversion", bump(reversion), "discount", bump(m.discountRate)));
        });
        makers.put("multiple resets coupon", () -> {
            final Market m = new Market();
            final Schedule resets = new Schedule(Arrays.asList(START, new Date(21, Month.December, 2015), END));
            return floating(new MultipleResetsCoupon(END, NOMINAL, resets, 2, new Euribor3M(m.curve)), null, m,
                    CompoundingMultipleResetsPricer::new, Map.of());
        });
        return makers;
    }

    private static YoYInflationCoupon yoyCoupon(final YoYInflationIndex index, final Date from, final Date to) {
        return new YoYInflationCoupon(NOMINAL, to, from, to, 0, index, LAG, FLAT, new Actual365Fixed());
    }

    private static BlackYoYInflationCouponPricer yoyPricer() {
        return new BlackYoYInflationCouponPricer(new Handle<YoYOptionletVolatilitySurface>(
                new ConstantYoYOptionletVolatility(0.1, 0, new Target(), MODIFIED, new Actual365Fixed(), LAG,
                        Frequency.Monthly, false)), new Handle<YieldTermStructure>());
    }

    private Subject yoy(final InflationCoupon coupon, final CashFlow held, final Runnable fixing) {
        final BlackYoYInflationCouponPricer pricer = yoyPricer();
        setPricer(coupon, pricer);
        return cashFlow(coupon, held, Map.of("fixing", fixing, "pricer notifies", pricer::update, "pricer",
                () -> setPricer(coupon, yoyPricer())));
    }

    private static void setPricer(final InflationCoupon coupon, final BlackYoYInflationCouponPricer pricer) {
        if (coupon instanceof final CappedFlooredYoYInflationCoupon capped) {
            capped.setPricer(pricer);
        } else {
            coupon.setPricer(pricer);
        }
    }

    private Map<String, Supplier<Subject>> inflationCoupons() {
        return Map.of("year-on-year coupon", () -> {
            final UKRPI zero = ukrpi();
            return yoy(yoyCoupon(new YoYInflationIndex(zero), YEAR_START, YEAR_END), null,
                    newFixing(zero, CPI_FIXING, 255.0));
        }, "capped year-on-year coupon around another", () -> {
            final UKRPI zero = ukrpi();
            final YoYInflationCoupon coupon = yoyCoupon(new YoYInflationIndex(zero), YEAR_START, YEAR_END);
            return yoy(new CappedFlooredYoYInflationCoupon(coupon, 0.03, NONE), coupon,
                    newFixing(zero, CPI_FIXING, 255.0));
        }, "capped year-on-year coupon on its own", () -> {
            final UKRPI zero = ukrpi();
            return yoy(new CappedFlooredYoYInflationCoupon(NOMINAL, YEAR_END, YEAR_START, YEAR_END, 0,
                    new YoYInflationIndex(zero), LAG, FLAT, new Actual365Fixed(), 1.0, 0.0, 0.03, NONE, new Date(),
                    new Date()), null, newFixing(zero, CPI_FIXING, 255.0));
        }, "CPI coupon", () -> {
            final UKRPI index = ukrpi();
            final CPICoupon coupon = new CPICoupon(250.0, YEAR_END, NOMINAL, YEAR_START, YEAR_END, index, LAG, FLAT,
                    new Actual365Fixed(), 0.02);
            final CPICouponPricer pricer = new CPICouponPricer();
            coupon.setPricer(pricer);
            return cashFlow(coupon, null, Map.of("fixing", newFixing(index, CPI_FIXING, 255.0), "pricer notifies",
                    pricer::update, "pricer", () -> coupon.setPricer(new CPICouponPricer())));
        });
    }

    private Subject instrument(final Instrument instrument, final Observable held, final Market m,
            final Map<String, Runnable> changes) {
        final Map<String, Runnable> all = new HashMap<>(changes);
        all.put("deep update", instrument::deepUpdate);
        all.put("update", instrument::update);
        all.put("evaluation date", this::nextDay);
        all.put("curve", bump(m.rate));
        all.put("discount", bump(m.discountRate));
        return new Subject(instrument, held, instrument::NPV, all);
    }

    private static VanillaSwap swap(final Market m) {
        final VanillaSwap swap = new MakeVanillaSwap(new Period(2, TimeUnit.Years), new Euribor6M(m.curve), 0.03,
                ONE_YEAR).value();
        swap.setPricingEngine(new DiscountingSwapEngine(m.discount));
        return swap;
    }

    private static Schedule schedule() {
        return new Schedule(START, new Date(21, Month.September, 2017), new Period(6, TimeUnit.Months), new Target(),
                MODIFIED, MODIFIED, DateGeneration.Rule.Backward, false);
    }

    private static FloatingRateBond floater(final Market m) {
        final FloatingRateBond bond = new FloatingRateBond(2, NOMINAL, schedule(), new Euribor6M(m.curve),
                new Actual360(), BusinessDayConvention.Following);
        bond.setPricingEngine(new DiscountingBondEngine(m.discount));
        return bond;
    }

    private Map<String, Supplier<Subject>> instruments() {
        return Map.of("swap", () -> {
            final Market m = new Market();
            final VanillaSwap swap = swap(m);
            return instrument(swap, swap.leg(1).get(0), m, Map.of());
        }, "swaption", () -> {
            final Market m = new Market();
            final VanillaSwap swap = swap(m);
            final Swaption swaption = new Swaption(swap, new EuropeanExercise(new Date(16, Month.September, 2016)));
            swaption.setPricingEngine(new BlackSwaptionEngine(m.discount, m.volHandle, new Actual365Fixed()));
            return instrument(swaption, swap, m,
                    Map.of("volatility", bump(m.vol), "deep update of the swap", swap::deepUpdate));
        }, "cap", () -> {
            final Market m = new Market();
            final Leg leg = new IborLeg(schedule(), new Euribor6M(m.curve)).withNotionals(NOMINAL).Leg();
            final Cap cap = new Cap(leg, List.of(0.03));
            cap.setPricingEngine(new BlackCapFloorEngine(m.discount, m.volHandle, new Actual365Fixed()));
            return instrument(cap, leg.get(0), m, Map.of("volatility", bump(m.vol)));
        }, "floating-rate bond", () -> {
            final Market m = new Market();
            final FloatingRateBond bond = floater(m);
            return instrument(bond, bond.cashflows().get(0), m, Map.of());
        }, "fixed-rate bond", () -> {
            final Market m = new Market();
            final FixedRateBond bond =
                    new FixedRateBond(2, NOMINAL, schedule(), new double[] {0.03}, new Actual360());
            bond.setPricingEngine(new DiscountingBondEngine(m.discount));
            return instrument(bond, bond.cashflows().get(0), m, Map.of());
        }, "composite", () -> {
            final Market m = new Market();
            final VanillaSwap swap = swap(m);
            final CompositeInstrument composite = new CompositeInstrument();
            composite.add(swap);
            composite.subtract(floater(m), 0.5);
            return instrument(composite, swap, m, Map.of());
        });
    }

    //
    // checks
    //

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    /** A number, or the message of an error. */
    private void outcome(final String what, final JSONObject cpp, final String key, final DoubleSupplier calculated) {
        final Object value = cpp.get(key);
        if (value instanceof String) {
            check.error(what + ", " + key, value, calculated::getAsDouble);
        } else {
            check.value(what + ", " + key, value, calculated);
        }
    }

    private void seen(final String what, final JSONObject cpp, final String key, final Supplier<?> actual) {
        check.same(what + ", " + key, cpp.get(key).toString(), () -> actual.get().toString());
    }

    /** The notifications of a change before a calculation, after one, and once more without one. */
    private void steps(final String name, final JSONObject cpp, final Subject s, final Runnable change) {
        final Watch watch = new Watch(s);
        change.run();
        seen(name, cpp, "never calculated", watch::take);
        outcome(name, cpp, "value", s.value);
        seen(name, cpp, "value seen", watch::take);
        change.run();
        seen(name, cpp, "calculated", watch::take);
        change.run();
        seen(name, cpp, "not calculated since", watch::take);
        outcome(name, cpp, "next value", s.value);
        watch.take();
        change.run();
        seen(name, cpp, "calculated again", watch::take);
        outcome(name, cpp, "last value", s.value);
    }

    /** Every change of the reference for each of these subjects. */
    private void changes(final Map<String, Supplier<Subject>> makers) {
        makers.forEach((subject, maker) -> {
            final List<String> names =
                    REFERENCE.caseNames().stream().filter(n -> n.startsWith(subject + ": ")).toList();
            assertFalse("no reference for " + subject, names.isEmpty());
            for (final String name : names) {
                final String change = name.substring(subject.length() + 2);
                // a new fixing only matters once it is in the past
                reset(change.equals("fixing"));
                final Subject s = maker.get();
                steps(name, expected(name), s, s.changes.get(change));
            }
        });
        check.assertNoDifference();
    }

    @Test
    public void changesOfFixedFlows() {
        changes(fixedFlows());
    }

    @Test
    public void changesOfIndexedFlows() {
        changes(indexedFlows());
    }

    @Test
    public void changesOfFloatingRateCoupons() {
        changes(floatingRateCoupons());
    }

    @Test
    public void changesOfInflationCoupons() {
        changes(inflationCoupons());
    }

    @Test
    public void changesOfInstruments() {
        changes(instruments());
    }

    /** A calculation that fails, and what follows. */
    @Test
    public void failedCalculations() {
        final Map<String, Supplier<Subject>> makers = floatingRateCoupons();
        for (final String name : List.of("Ibor coupon", "capped Ibor coupon", "digital Ibor coupon", "overnight coupon",
                "capped overnight coupon")) {
            reset(false);
            final JSONObject cpp = expected("failed: " + name);
            final Subject s = makers.get(name).get();
            final Watch watch = new Watch(s);
            outcome(name, cpp, "first value", s.value);
            final Index index = ((FloatingRateCoupon) s.object).index();
            settings.setEvaluationDate(FIXING.add(2));
            index.clearFixings();
            seen(name, cpp, "fixing gone", watch::take);
            outcome(name, cpp, "value without fixing", s.value);
            index.addFixing(FIXING, 0.05);
            seen(name, cpp, "fixing back", watch::take);
            index.addFixing(FIXING, 0.05);
            seen(name, cpp, "fixing repeated", watch::take);
            if (name.contains("overnight")) {
                index.addFixing(FIXING.add(1), 0.05);
            }
            outcome(name, cpp, "value with fixing", s.value);
        }
        check.assertNoDifference();
    }

    /** A kept rate does not ask the pricer, which stays with the coupon that asked last. */
    @Test
    public void onePricerForTwoIborCoupons() {
        reset(false);
        final Market m = new Market();
        final IborCoupon first = m.ibor();
        final IborCoupon second = m.ibor(END, new Date(21, Month.September, 2016));
        final FloatingRateCouponPricer pricer = m.iborPricer();
        final DigitalIborCoupon digital = digital(first, 0.03, 0.03);
        digital.setPricer(pricer);
        final CappedFlooredCoupon capped = new CappedFlooredCoupon(first, 0.03, NONE);
        second.setPricer(pricer);
        final String name = "one pricer for two Ibor coupons";
        final JSONObject cpp = expected(name);
        outcome(name, cpp, "call", digital::callOptionRate);
        outcome(name, cpp, "put", digital::putOptionRate);
        outcome(name, cpp, "digital", digital::rate);
        outcome(name, cpp, "capped", capped::rate);
        outcome(name, cpp, "second", second::rate);
        outcome(name, cpp, "call after another coupon", digital::callOptionRate);
        outcome(name, cpp, "put after another coupon", digital::putOptionRate);
        outcome(name, cpp, "digital after another coupon", digital::rate);
        outcome(name, cpp, "capped after another coupon", capped::rate);
        capped.update();
        digital.update();
        outcome(name, cpp, "capped updated after another coupon", capped::rate);
        outcome(name, cpp, "digital updated after another coupon", digital::rate);
        capped.deepUpdate();
        outcome(name, cpp, "capped deeply updated", capped::rate);
        second.update();
        second.rate();
        digital.deepUpdate();
        outcome(name, cpp, "digital deeply updated", digital::rate);
        check.assertNoDifference();
    }

    @Test
    public void onePricerForTwoCappedYearOnYearCoupons() {
        reset(false);
        final UKRPI zero = new UKRPI();
        zero.addFixing(new Date(1, Month.December, 2012), 240.0, true);
        zero.addFixing(CPI_BASE, 250.0, true);
        zero.addFixing(CPI_FIXING, 265.0, true);
        final YoYInflationIndex index = new YoYInflationIndex(zero);
        final CappedFlooredYoYInflationCoupon first = new CappedFlooredYoYInflationCoupon(
                yoyCoupon(index, new Date(16, Month.March, 2013), YEAR_START), 0.03, NONE);
        final CappedFlooredYoYInflationCoupon second =
                new CappedFlooredYoYInflationCoupon(yoyCoupon(index, YEAR_START, YEAR_END), 0.03, NONE);
        final BlackYoYInflationCouponPricer pricer = yoyPricer();
        first.setPricer(pricer);
        second.setPricer(pricer);
        final String name = "one pricer for two capped year-on-year coupons";
        final JSONObject cpp = expected(name);
        outcome(name, cpp, "first", first::rate);
        outcome(name, cpp, "second", second::rate);
        outcome(name, cpp, "first again", first::rate);
        outcome(name, cpp, "second again", second::rate);
        first.update();
        outcome(name, cpp, "first updated", first::rate);
        first.deepUpdate();
        outcome(name, cpp, "first deeply updated", first::rate);
        check.assertNoDifference();
    }

    @Test
    public void volatilitiesOfACappedOvernightCoupon() {
        reset(false);
        final Market m = new Market();
        final CappedFlooredOvernightIndexedCoupon capped =
                new CappedFlooredOvernightIndexedCoupon(m.overnight(), 0.035, 0.02);
        final FloatingRateCouponPricer pricer = m.overnightPricer();
        capped.setPricer(pricer);
        final String name = "volatilities of a capped overnight coupon";
        final JSONObject cpp = expected(name);
        final boolean before = capped.isCalculated();
        outcome(name, cpp, "caplet volatility", capped::effectiveCapletVolatility);
        outcome(name, cpp, "floorlet volatility", capped::effectiveFloorletVolatility);
        seen(name, cpp, "calculated by the caplet volatility", () -> "[" + before + "," + capped.isCalculated() + "]");
        final CappedFlooredOvernightIndexedCoupon other =
                new CappedFlooredOvernightIndexedCoupon(m.overnight(), 0.01, 0.005);
        other.setPricer(pricer);
        other.rate();
        outcome(name, cpp, "caplet volatility after another coupon", capped::effectiveCapletVolatility);
        check.assertNoDifference();
    }

    @Test
    public void whatCalculates() {
        reset(false);
        final Date d = new Date(1, Month.December, 2015);
        final Market m = new Market();
        final JSONObject cpp = expected("calculated");
        final FixedRateCoupon fixed = fixedRate();
        calculated(cpp, "accrued amount of a fixed-rate coupon", fixed, () -> fixed.accruedAmount(d));
        calculated(cpp, "rate of a fixed-rate coupon", fixed, fixed::rate);
        calculated(cpp, "amount of a fixed-rate coupon", fixed, fixed::amount);
        final IborCoupon ibor = m.ibor();
        ibor.setPricer(new BlackIborCouponPricer());
        calculated(cpp, "fixing of an Ibor coupon", ibor, ibor::indexFixing);
        calculated(cpp, "accrued amount of an Ibor coupon", ibor, () -> ibor.accruedAmount(d));
        final IborCoupon adjusted = m.ibor();
        adjusted.setPricer(new BlackIborCouponPricer());
        calculated(cpp, "adjusted fixing of an Ibor coupon", adjusted, adjusted::adjustedFixing);
        final OvernightIndexedCoupon overnight = m.overnight();
        calculated(cpp, "accrued amount of an overnight coupon", overnight, () -> overnight.accruedAmount(d));
        calculated(cpp, "amount of an overnight coupon", overnight, overnight::amount);
        final SimpleCashFlow simple = new SimpleCashFlow(NOMINAL, END);
        calculated(cpp, "amount of a simple cash flow", simple, simple::amount);
        check.assertNoDifference();
    }

    private void calculated(final JSONObject cpp, final String name, final CashFlow flow, final DoubleSupplier f) {
        f.getAsDouble();
        check.same(name, cpp.get(name), flow::isCalculated);
    }
}
