package org.jquantlib.testsuite.cashflows;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.ArithmeticAveragedOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackAveragingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackCompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.CmsCoupon;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.OvernightIndexedCouponPricer;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Pricers of floating coupons against C++ (cashflows/coupon_pricers_probe.cpp): the volatility they follow after it was
 * replaced, and what they and the coupons refuse.
 */
public class CouponPricersReferenceTest {

    private static final Handle<OptionletVolatilityStructure> NO_VOLATILITY = new Handle<>();

    private final ReferenceReader reference = ReferenceReader.load("cashflows/coupon_pricers");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = new Date(16, Month.September, 2015);
    private final Date start = new Date(18, Month.September, 2016);
    private final Date end = new Date(18, Month.March, 2017);
    private final Handle<YieldTermStructure> curve;
    private final IborIndex e6;
    private final SwapIndex swap;
    private final OvernightIndex estr;
    private final BlackIborCouponPricer black = new BlackIborCouponPricer();
    private final BlackCompoundingOvernightIndexedCouponPricer compounding =
            new BlackCompoundingOvernightIndexedCouponPricer();
    private final AnalyticHaganPricer hagan = new AnalyticHaganPricer(new Handle<SwaptionVolatilityStructure>(),
            GFunctionFactory.YieldCurveModel.Standard, new Handle<Quote>(new SimpleQuote(0.0)));

    public CouponPricersReferenceTest() {
        new Settings().setEvaluationDate(today);
        curve = new Handle<>(new FlatForward(today, 0.03, new Actual365Fixed()));
        e6 = new Euribor6M(curve);
        swap = new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years), curve);
        estr = new Estr(curve);
    }

    private JSONObject cpp(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    private static final class Counter implements Observer {
        private int count;

        @Override
        public void update() {
            ++count;
        }
    }

    private OptionletVolatilityStructure optionlet(final Handle<Quote> quote) {
        return new ConstantOptionletVolatility(today, new Target(), BusinessDayConvention.Following, quote,
                new Actual365Fixed());
    }

    private SwaptionVolatilityStructure swaption(final Handle<Quote> quote) {
        return new ConstantSwaptionVolatility(today, new Target(), BusinessDayConvention.Following, quote,
                new Actual365Fixed());
    }

    private <V extends Observable> void followed(final String name, final Function<Handle<Quote>, V> volatility,
            final FloatingRateCouponPricer pricer, final Consumer<Handle<V>> set) {
        final SimpleQuote first = new SimpleQuote(0.1);
        final SimpleQuote second = new SimpleQuote(0.2);
        final RelinkableHandle<V> h1 = new RelinkableHandle<>(volatility.apply(new Handle<>(first)));
        final RelinkableHandle<V> h2 = new RelinkableHandle<>(volatility.apply(new Handle<>(second)));
        final Counter counter = new Counter();
        pricer.addObserver(counter);
        final JSONArray counts = new JSONArray();
        final Consumer<Runnable> count = f -> {
            counter.count = 0;
            f.run();
            counts.put(counter.count);
        };
        count.accept(() -> set.accept(h1));
        count.accept(() -> first.setValue(0.11));
        count.accept(() -> second.setValue(0.21));
        count.accept(() -> set.accept(h2));
        count.accept(() -> first.setValue(0.12));
        count.accept(() -> second.setValue(0.22));
        count.accept(() -> h1.linkTo(null));
        count.accept(() -> h2.linkTo(null));
        count.accept(() -> set.accept(new Handle<V>()));
        count.accept(() -> second.setValue(0.23));
        check.same(name, cpp("notifications").get(name).toString(), counts::toString);
    }

    @Test
    public void aPricerFollowsOnlyItsPresentVolatility() {
        followed("ibor", this::optionlet, black, black::setCapletVolatility);
        followed("overnight", this::optionlet, compounding, compounding::setCapletVolatility);
        followed("cms", this::swaption, hagan, hagan::setSwaptionVolatility);
        check.assertNoDifference();
    }

    private void noOptions(final String name, final OvernightIndexedCouponPricer p) {
        final JSONArray cpp = cpp("no options").getJSONArray(name);
        check.error(name + " 0", cpp.get(0), p::swapletPrice);
        check.error(name + " 1", cpp.get(1), () -> p.capletPrice(0.03));
        check.error(name + " 2", cpp.get(2), () -> p.capletRate(0.03));
        check.error(name + " 3", cpp.get(3), () -> p.floorletPrice(0.03));
        check.error(name + " 4", cpp.get(4), () -> p.floorletRate(0.03));
        check.error(name + " 5", cpp.get(5), () -> p.capletRate(0.03, true));
        check.error(name + " 6", cpp.get(6), () -> p.floorletRate(0.03, false));
    }

    @Test
    public void overnightPricersWithoutOptions() {
        noOptions("compounding", new CompoundingOvernightIndexedCouponPricer());
        noOptions("averaging", new ArithmeticAveragedOvernightIndexedCouponPricer());
        check.assertNoDifference();
    }

    private IborCoupon ibor(final Date from, final Date to, final IborIndex index,
            final FloatingRateCouponPricer pricer) {
        final IborCoupon coupon = new IborCoupon(to, 100.0, from, to, 2, index);
        if (pricer != null) {
            coupon.setPricer(pricer);
        }
        return coupon;
    }

    private OvernightIndexedCoupon overnight(final RateAveraging.Type averaging) {
        return new OvernightIndexedCoupon(end, 100.0, start, end, estr, 1.0, 0.0, new Date(), new Date(),
                new DayCounter(), false, averaging, Constants.NULL_NATURAL, 0, false, false);
    }

    private static IborIndex monthEnd(final Handle<YieldTermStructure> curve) {
        return new IborIndex("End", new Period(1, TimeUnit.Days), 0, new EURCurrency(), new NullCalendar(),
                BusinessDayConvention.Unadjusted, false, new Thirty360(Thirty360.Convention.European), curve);
    }

    private void refused(final String name, final Runnable what) {
        check.error(name, cpp("refused").get(name), what);
    }

    @Test
    public void refused() {
        final Date thirtieth = new Date(30, Month.October, 2016);
        final Date thirtyFirst = new Date(31, Month.October, 2016);
        final IborCoupon withoutPricer = ibor(start, end, e6, null);
        final CmsCoupon cms = new CmsCoupon(end, 100.0, start, end, 2, swap);
        cms.setPricer(black);
        final IborCoupon noTime = new IborCoupon(thirtyFirst, 100.0, thirtieth, thirtyFirst, 0, monthEnd(curve), 1.0,
                0.0, new Date(), new Date(), new Actual360());
        noTime.setPricer(black);
        final BlackIborCouponPricer initialized = new BlackIborCouponPricer();
        initialized.initialize(ibor(start, end, e6, black));
        final Handle<OptionletVolatilityStructure> volatility =
                new Handle<>(optionlet(new Handle<Quote>(new SimpleQuote(0.1))));
        final BlackCompoundingOvernightIndexedCouponPricer effective =
                new BlackCompoundingOvernightIndexedCouponPricer(volatility, true);
        final BlackAveragingOvernightIndexedCouponPricer averaging =
                new BlackAveragingOvernightIndexedCouponPricer(NO_VOLATILITY);
        final BlackAveragingOvernightIndexedCouponPricer effectiveAveraging =
                new BlackAveragingOvernightIndexedCouponPricer(volatility);
        effectiveAveraging.setEffectiveVolatilityInput(true);
        compounding.initialize(overnight(RateAveraging.Type.Compound));
        effective.initialize(overnight(RateAveraging.Type.Compound));
        averaging.initialize(overnight(RateAveraging.Type.Simple));
        effectiveAveraging.initialize(overnight(RateAveraging.Type.Simple));

        refused("rate without pricer", withoutPricer::rate);
        refused("fixing without pricer", withoutPricer::indexFixing);
        refused("end date without pricer", withoutPricer::fixingEndDate);
        refused("fixing with a CMS pricer", () -> ibor(start, end, e6, hagan).indexFixing());
        refused("CMS coupon with an Ibor pricer", cms::rate);
        refused("no time", noTime::indexFixing);
        refused("no time of the index", () -> monthEnd(curve).fixing(thirtieth));
        refused("no time of the index, no curve",
                () -> monthEnd(new Handle<YieldTermStructure>()).fixing(thirtieth));
        refused("past fixing missing", () -> ibor(new Date(18, Month.March, 2015), end, e6, black).indexFixing());
        refused("no curve", () -> ibor(start, end, new Euribor6M(), black).indexFixing());
        refused("no accrual", () -> ibor(start, start, e6, black).rate());
        refused("no volatility", () -> initialized.capletRate(0.03));
        refused("compounding, no volatility", () -> compounding.capletRate(0.03));
        refused("averaging, no volatility", () -> averaging.capletRate(0.03));
        refused("compounding, effective and daily", () -> effective.capletRate(0.03, true));
        refused("averaging, effective and daily", () -> effectiveAveraging.floorletRate(0.03, true));
        refused("compounding, swaplet price", compounding::swapletPrice);
        refused("compounding, caplet price", () -> compounding.capletPrice(0.03));
        refused("compounding, floorlet price", () -> compounding.floorletPrice(0.03));
        refused("averaging, swaplet price", averaging::swapletPrice);
        refused("averaging, caplet price", () -> averaging.capletPrice(0.03));
        refused("averaging, floorlet price", () -> averaging.floorletPrice(0.03));
        refused("averaging a compounded coupon",
                () -> averaging.initialize(overnight(RateAveraging.Type.Compound)));
        refused("overnight pricer, Ibor coupon", () -> compounding.initialize(ibor(start, end, e6, black)));
        refused("simple cash flow without date", () -> new SimpleCashFlow(1.0, new Date()));
        refused("simple cash flow without amount", () -> new SimpleCashFlow(Constants.NULL_REAL, today));
        check.assertNoDifference();
    }
}
