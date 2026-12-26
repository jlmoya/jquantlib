package org.jquantlib.testsuite.patterns;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.AmortizingPayment;
import org.jquantlib.cashflow.AverageBMACoupon;
import org.jquantlib.cashflow.CPICashFlow;
import org.jquantlib.cashflow.CPICoupon;
import org.jquantlib.cashflow.Callability;
import org.jquantlib.cashflow.CappedFlooredCmsCoupon;
import org.jquantlib.cashflow.CappedFlooredCoupon;
import org.jquantlib.cashflow.CappedFlooredIborCoupon;
import org.jquantlib.cashflow.CappedFlooredOvernightIndexedCoupon;
import org.jquantlib.cashflow.CappedFlooredYoYInflationCoupon;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CmsCoupon;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.DigitalCmsCoupon;
import org.jquantlib.cashflow.DigitalCoupon;
import org.jquantlib.cashflow.DigitalIborCoupon;
import org.jquantlib.cashflow.Dividend;
import org.jquantlib.cashflow.EquityCashFlow;
import org.jquantlib.cashflow.Event;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.FractionalDividend;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IndexedCashFlow;
import org.jquantlib.cashflow.InflationCoupon;
import org.jquantlib.cashflow.MultipleResetsCoupon;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RangeAccrualFloatersCoupon;
import org.jquantlib.cashflow.Redemption;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.cashflow.SimpleEvent;
import org.jquantlib.cashflow.YoYInflationCoupon;
import org.jquantlib.cashflow.ZeroInflationCashFlow;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.coupons.CappedFlooredCmsSpreadCoupon;
import org.jquantlib.experimental.coupons.CmsSpreadCoupon;
import org.jquantlib.experimental.coupons.DigitalCmsSpreadCoupon;
import org.jquantlib.experimental.coupons.StrippedCappedFlooredCoupon;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.experimental.fx.FxReset;
import org.jquantlib.experimental.fx.FxResetCoupon;
import org.jquantlib.experimental.fx.FxResetNotionalExchange;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.EquityIndex;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.AssetOrNothingPayoff;
import org.jquantlib.instruments.AverageBasketPayoff;
import org.jquantlib.instruments.BasketPayoff;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.DoubleStickyRatchetPayoff;
import org.jquantlib.instruments.FloatingTypePayoff;
import org.jquantlib.instruments.ForwardTypePayoff;
import org.jquantlib.instruments.GapPayoff;
import org.jquantlib.instruments.MaxBasketPayoff;
import org.jquantlib.instruments.MinBasketPayoff;
import org.jquantlib.instruments.NullPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.Payoff;
import org.jquantlib.instruments.PercentageStrikePayoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.RatchetMaxPayoff;
import org.jquantlib.instruments.RatchetMinPayoff;
import org.jquantlib.instruments.RatchetPayoff;
import org.jquantlib.instruments.SpreadBasketPayoff;
import org.jquantlib.instruments.StickyMaxPayoff;
import org.jquantlib.instruments.StickyMinPayoff;
import org.jquantlib.instruments.StickyPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.SuperFundPayoff;
import org.jquantlib.instruments.SuperSharePayoff;
import org.jquantlib.instruments.TypePayoff;
import org.jquantlib.instruments.VanillaForwardPayoff;
import org.jquantlib.instruments.bonds.SoftCallability;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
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
import org.jquantlib.util.PolymorphicVisitable;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The visitors that payoffs, events and cash flows accept, against C++. Reference:
 * {@code migration-harness/cpp/probes/patterns/visitors_probe.cpp}.
 */
public class VisitorsReferenceTest {

    private static final List<Class<?>> PAYOFFS = List.of(Payoff.class, TypePayoff.class, StrikedTypePayoff.class,
            FloatingTypePayoff.class, NullPayoff.class, PlainVanillaPayoff.class, PercentageStrikePayoff.class,
            AssetOrNothingPayoff.class, CashOrNothingPayoff.class, GapPayoff.class, SuperFundPayoff.class,
            SuperSharePayoff.class, VanillaForwardPayoff.class, ForwardTypePayoff.class,
            DoubleStickyRatchetPayoff.class, RatchetPayoff.class, StickyPayoff.class, RatchetMaxPayoff.class,
            RatchetMinPayoff.class, StickyMaxPayoff.class, StickyMinPayoff.class, BasketPayoff.class,
            MinBasketPayoff.class, MaxBasketPayoff.class, AverageBasketPayoff.class, SpreadBasketPayoff.class);

    private static final List<Class<?>> EVENTS = List.of(Event.class, Callability.class, SoftCallability.class,
            CashFlow.class, SimpleCashFlow.class, Redemption.class, AmortizingPayment.class, Dividend.class,
            FixedDividend.class, FractionalDividend.class, IndexedCashFlow.class, EquityCashFlow.class,
            ZeroInflationCashFlow.class, CPICashFlow.class, Coupon.class, FixedRateCoupon.class,
            FloatingRateCoupon.class, IborCoupon.class, CmsCoupon.class, CmsSpreadCoupon.class,
            OvernightIndexedCoupon.class, AverageBMACoupon.class, MultipleResetsCoupon.class,
            RangeAccrualFloatersCoupon.class, CappedFlooredCoupon.class, CappedFlooredIborCoupon.class,
            CappedFlooredCmsCoupon.class, CappedFlooredCmsSpreadCoupon.class,
            CappedFlooredOvernightIndexedCoupon.class, StrippedCappedFlooredCoupon.class, DigitalCoupon.class,
            DigitalIborCoupon.class, DigitalCmsCoupon.class, DigitalCmsSpreadCoupon.class, InflationCoupon.class,
            CPICoupon.class, YoYInflationCoupon.class, CappedFlooredYoYInflationCoupon.class, FxResetCoupon.class,
            FxResetNotionalExchange.class);

    private final Date savedDate = new Settings().evaluationDate().clone();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(new Date(16, Month.September, 2015));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    /** Knows some classes, and records under which of them it was called. */
    private static class RecordingVisitor implements PolymorphicVisitor {
        private final List<Class<?>> known;
        private final JSONArray visited = new JSONArray();

        RecordingVisitor(final List<Class<?>> known) {
            this.known = known;
        }

        @Override
        public <T> Visitor<T> visitor(final Class<? extends T> klass) {
            return known.contains(klass) ? element -> visited.put(klass.getSimpleName()) : null;
        }
    }

    private static JSONArray accepted(final PolymorphicVisitable visitable, final List<Class<?>> classes) {
        final JSONArray accepted = new JSONArray();
        for (final Class<?> c : classes) {
            final RecordingVisitor visitor = new RecordingVisitor(List.of(c));
            try {
                visitable.accept(visitor);
            } catch (final RuntimeException e) {
                // the visitor is refused, perhaps after a visit to a part of the object
            }
            visitor.visited.forEach(accepted::put);
        }
        return accepted;
    }

    @Test
    public void matchesCpp() {
        final Map<String, PolymorphicVisitable> objects = new HashMap<>();
        payoffs(objects);
        events(objects);
        final ReferenceReader reference = ReferenceReader.load("patterns/visitors");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final PolymorphicVisitable visitable = objects.remove(name);
            final List<Class<?>> classes = visitable instanceof Payoff ? PAYOFFS : EVENTS;
            check.same(name + " accepts", cpp.get("accepted").toString(),
                    () -> accepted(visitable, classes).toString());
            check.same(name + " chooses", cpp.get("chosen").toString(), () -> {
                final RecordingVisitor visitor = new RecordingVisitor(classes);
                visitable.accept(visitor);
                return visitor.visited.toString();
            });
            check.error(name + ", other visitor", cpp.get("none"),
                    () -> visitable.accept(new RecordingVisitor(List.of())));
        }
        check.same("objects without a reference", "[]", () -> objects.keySet().toString());
        check.assertNoDifference();
    }

    private static void payoffs(final Map<String, PolymorphicVisitable> objects) {
        final Option.Type call = Option.Type.Call;
        final List<Payoff> payoffs = new ArrayList<>(List.of(new NullPayoff(), new FloatingTypePayoff(call),
                new PlainVanillaPayoff(call, 100.0), new PercentageStrikePayoff(call, 1.1),
                new AssetOrNothingPayoff(call, 100.0), new CashOrNothingPayoff(call, 100.0, 10.0),
                new GapPayoff(call, 100.0, 110.0), new SuperFundPayoff(100.0, 110.0),
                new SuperSharePayoff(100.0, 110.0, 10.0), new VanillaForwardPayoff(call, 100.0),
                new ForwardTypePayoff(Position.Long, 100.0),
                new DoubleStickyRatchetPayoff(1, 1, 1, 1, 1, 0, 0, 0, 0.02, 0.03, 0.5),
                new RatchetPayoff(1, 1, 0, 0, 0.02, 0.5), new StickyPayoff(1, 1, 0, 0, 0.02, 0.5),
                new RatchetMaxPayoff(1, 1, 1, 0, 0, 0, 0.02, 0.03, 0.5),
                new RatchetMinPayoff(1, 1, 1, 0, 0, 0, 0.02, 0.03, 0.5),
                new StickyMaxPayoff(1, 1, 1, 0, 0, 0, 0.02, 0.03, 0.5),
                new StickyMinPayoff(1, 1, 1, 0, 0, 0, 0.02, 0.03, 0.5)));
        final Payoff base = new PlainVanillaPayoff(call, 100.0);
        payoffs.addAll(List.of(new MinBasketPayoff(base), new MaxBasketPayoff(base),
                new AverageBasketPayoff(base, 2), new SpreadBasketPayoff(base)));
        payoffs.forEach(p -> objects.put(p.getClass().getSimpleName(), p));
    }

    private static void events(final Map<String, PolymorphicVisitable> objects) {
        final Date start = new Date(16, Month.November, 2015);
        final Date end = new Date(16, Month.May, 2016);
        final DayCounter dc = new Actual360();
        final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                new FlatForward(new Date(16, Month.September, 2015), 0.03, dc));
        final IborIndex ibor = new Euribor6M(curve);
        final SwapIndex cms = new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years), curve);
        final SwapSpreadIndex spread = new SwapSpreadIndex("spread", cms,
                new EuriborSwapIsdaFixA(new Period(2, TimeUnit.Years), curve));
        final ZeroInflationIndex rpi = new UKRPI();
        final EquityIndex equity = new EquityIndex("equity", new Target(), new EURCurrency());
        final Period lag = new Period(3, TimeUnit.Months);
        final CPI.InterpolationType flat = CPI.InterpolationType.Flat;
        final Schedule resets = new Schedule(start, end, lag, new Target(), BusinessDayConvention.Following,
                BusinessDayConvention.Following, DateGeneration.Rule.Forward, false);
        final Callability.Price price = new Callability.Price(101.0, Callability.Price.Type.Clean);

        final IborCoupon iborCoupon = new IborCoupon(end, 100.0, start, end, 2, ibor);
        final CmsCoupon cmsCoupon = new CmsCoupon(end, 100.0, start, end, 2, cms);
        final CmsSpreadCoupon spreadCoupon = new CmsSpreadCoupon(end, 100.0, start, end, 2, spread);
        final OvernightIndexedCoupon overnight = new OvernightIndexedCoupon(end, 100.0, start, end, new Estr(curve));
        final YoYInflationCoupon yoyCoupon = new YoYInflationCoupon(end, 100.0, start, end, 0,
                new YoYInflationIndex(rpi), lag, flat, dc);
        final CappedFlooredIborCoupon cappedIbor = new CappedFlooredIborCoupon(end, 100.0, start, end, 2, ibor, 1.0,
                0.0, 0.04, 0.01);
        final double none = Constants.NULL_REAL;

        final List<Event> events = new ArrayList<>(List.of(new SimpleEvent(end),
                new Callability(price, Callability.Type.Call, end), new SoftCallability(price, end, 1.2),
                new SimpleCashFlow(1.0, end), new Redemption(1.0, end), new AmortizingPayment(1.0, end),
                new FixedDividend(1.0, end), new FractionalDividend(0.01, 100.0, end),
                new IndexedCashFlow(100.0, equity, start, end, end),
                new EquityCashFlow(100.0, equity, start, end, end),
                new ZeroInflationCashFlow(100.0, rpi, flat, start, end, lag, end),
                new CPICashFlow(100.0, rpi, start, 250.0, end, lag, flat, end)));
        events.addAll(List.of(new FixedRateCoupon(end, 100.0, 0.02, dc, start, end),
                new FloatingRateCoupon(end, 100.0, start, end, 2, ibor, 1.0, 0.0, new Date(), new Date(), dc, false,
                        new Date()),
                iborCoupon, cmsCoupon, spreadCoupon, overnight, new AverageBMACoupon(end, 100.0, start, end, new BMAIndex(curve)),
                new MultipleResetsCoupon(end, 100.0, resets, 2, new Euribor3M(curve)),
                new RangeAccrualFloatersCoupon(end, 100.0, ibor, start, end, 2, dc, 1.0, 0.0, start, end, resets,
                        0.01, 0.05),
                new CappedFlooredCoupon(iborCoupon, 0.04, 0.01), cappedIbor,
                new CappedFlooredCmsCoupon(end, 100.0, start, end, 2, cms, 1.0, 0.0, 0.04, 0.01),
                new CappedFlooredCmsSpreadCoupon(end, 100.0, start, end, 2, spread, 1.0, 0.0, 0.04, 0.01),
                new CappedFlooredOvernightIndexedCoupon(overnight, 0.04, 0.01),
                new StrippedCappedFlooredCoupon(new CappedFlooredCoupon(iborCoupon, 0.04, 0.01)),
                new DigitalCoupon(iborCoupon, 0.04, Position.Long, false, none, none, Position.Long, false, none,
                        null, false),
                new DigitalIborCoupon(iborCoupon, 0.04, Position.Long, false, none, none, Position.Long, false, none,
                        null, false),
                new DigitalCmsCoupon(cmsCoupon, 0.04, Position.Long, false, none, none, Position.Long, false, none,
                        null, false),
                new DigitalCmsSpreadCoupon(spreadCoupon, 0.04),
                new CPICoupon(250.0, end, 100.0, start, end, rpi, lag, flat, dc, 0.02), yoyCoupon,
                new CappedFlooredYoYInflationCoupon(yoyCoupon, 0.04, 0.01),
                new FxResetCoupon(iborCoupon, 100.0, new FxReset(start, start)),
                new FxResetNotionalExchange(end, 100.0, new FxReset(start, start), null)));
        events.forEach(e -> objects.put(e.getClass().getSimpleName(), e));
        objects.put("StrippedCappedFlooredCoupon on Ibor", new StrippedCappedFlooredCoupon(cappedIbor));
    }
}
