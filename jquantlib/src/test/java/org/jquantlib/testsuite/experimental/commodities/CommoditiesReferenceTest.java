/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.commodities;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.ExchangeRate;
import org.jquantlib.currencies.ExchangeRateManager;
import org.jquantlib.currencies.Money;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.commodities.BarrelUnitOfMeasure;
import org.jquantlib.experimental.commodities.Commodity;
import org.jquantlib.experimental.commodities.CommodityCashFlow;
import org.jquantlib.experimental.commodities.CommodityCurve;
import org.jquantlib.experimental.commodities.CommodityIndex;
import org.jquantlib.experimental.commodities.CommoditySettings;
import org.jquantlib.experimental.commodities.CommodityType;
import org.jquantlib.experimental.commodities.CommodityUnitCost;
import org.jquantlib.experimental.commodities.EnergyBasisSwap;
import org.jquantlib.experimental.commodities.EnergyDailyPosition;
import org.jquantlib.experimental.commodities.EnergyFuture;
import org.jquantlib.experimental.commodities.EnergySwap;
import org.jquantlib.experimental.commodities.EnergyVanillaSwap;
import org.jquantlib.experimental.commodities.PricingPeriod;
import org.jquantlib.experimental.commodities.Quantity;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Energy swaps and futures against the values, warnings, errors and notifications of C++. */
public class CommoditiesReferenceTest {

    private static final double[] PRICES = {68.0, 0.0, 71.0};

    private final ReferenceReader reference = ReferenceReader.load("experimental/commodities");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = september(16);

    private CommodityIndex old;
    private CommodityIndex full;
    private CommodityIndex gap;
    private CommodityIndex none;
    private CommodityIndex nothing;
    private CommodityIndex weekdays;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        CommoditySettings.getInstance().setCurrency(new USDCurrency());
        CommoditySettings.getInstance().setUnitOfMeasure(new BarrelUnitOfMeasure());
        ExchangeRateManager.getInstance().add(new ExchangeRate(new EURCurrency(), new USDCurrency(), 1.25));

        old = index("OLD", forwardCurve("OLD-FWD", PRICES), new NullCalendar());
        old.addFixing(september(11), 66.0);
        old.addFixing(september(13), 67.0);

        full = index("FULL", forwardCurve("FULL-FWD", 61.0, 61.5, 62.0), new NullCalendar());
        for (int day = 14; day <= 22; ++day) {
            full.addFixing(september(day), 60.0 + (day - 16) * 0.25);
        }

        gap = index("GAP", forwardCurve("GAP-FWD", PRICES), new NullCalendar());
        gap.addFixing(september(14), 66.0);
        gap.addFixing(september(17), 67.0);

        none = index("NONE", forwardCurve("NONE-FWD", PRICES), new NullCalendar());
        nothing = index("NOTHING", new CommodityCurve("NOTHING-FWD", wti(), new USDCurrency(),
                new BarrelUnitOfMeasure(), new NullCalendar()), new NullCalendar());

        weekdays = index("WEEKDAYS", null, new Target());
        for (int day = 17; day <= 22; ++day) {
            if (new Target().isBusinessDay(september(day))) {
                weekdays.addFixing(september(day), 61.0);
            }
        }
    }

    @After
    public void tearDown() {
        ExchangeRateManager.getInstance().clear();
        for (final CommodityIndex index : List.of(old, full, gap, none, nothing, weekdays)) {
            index.clearFixings();
        }
    }

    @Test
    public void swapsNeedPeriods() {
        final JSONObject cpp = expected("no periods");
        check.error("vanilla", cpp.get("vanilla"), () -> vanilla(old, new ArrayList<>()));
        check.error("basis", cpp.get("basis"), () -> basis(old, old, old, new ArrayList<>()));
        check.assertNoDifference();
    }

    @Test
    public void vanillaSwaps() {
        priced("vanilla on old quotes", vanilla(old, twoPeriods()));
        priced("vanilla receiver on old quotes", vanilla(old, twoPeriods(), new NullCalendar(), false));
        priced("vanilla on quotes", vanilla(full, twoPeriods()));
        refused("vanilla with a missing quote", vanilla(gap, twoPeriods()));
        refused("vanilla without quotes", vanilla(none, twoPeriods()));
        refused("vanilla without quotes and prices", vanilla(nothing, twoPeriods()));
        refused("vanilla on a holiday of the index", vanilla(weekdays, periods(17, 22, 200.0)));
        priced("vanilla without days", vanilla(full, periods(19, 20, 200.0), new Target(), true));
        refused("vanilla without quantity", vanilla(full, periods(14, 18, 0.0)));
        check.assertNoDifference();
    }

    @Test
    public void basisSwaps() {
        priced("basis on old quotes", basis(full, full, old, twoPeriods()));
        priced("basis on quotes", basis(full, full, full, twoPeriods()));
        refused("basis with a missing pay quote", basis(full, gap, full, twoPeriods()));
        refused("basis with a missing receive quote", basis(full, full, gap, twoPeriods()));
        refused("basis without pay quotes", basis(full, none, full, twoPeriods()));
        refused("basis without receive quotes", basis(full, full, none, twoPeriods()));
        refused("basis without pay quotes and prices", basis(full, nothing, full, twoPeriods()));
        check.assertNoDifference();
    }

    @Test
    public void futures() {
        priced("future on old quotes", future(old));
        priced("future on quotes", future(full));
        refused("future with a missing quote", future(gap));
        refused("future without quotes", future(none));
        check.assertNoDifference();
    }

    @Test
    public void aSwapHasTheCommodityOfItsPeriods() {
        check.same("name", expected("commodity type of a swap").get("name"),
                () -> vanilla(full, twoPeriods()).commodityType().name());
        check.assertNoDifference();
    }

    @Test
    public void instrumentsFollowTheirIndexAndTheEvaluationDate() {
        final JSONObject cpp = expected("notifications");
        final CommodityIndex moving = index("MOVING", forwardCurve("MOVING-FWD", PRICES), new NullCalendar());
        moving.addFixing(september(15), 66.0);
        moving.addFixing(today, 66.0);
        try {
            final EnergyVanillaSwap v = vanilla(moving, periods(15, 18, 200.0));
            final EnergyBasisSwap b = basis(moving, full, full, periods(15, 18, 200.0));
            final EnergyFuture f = future(moving);
            final Flag[] flags = {new Flag(), new Flag(), new Flag(), new Flag()};
            moving.addObserver(flags[0]);
            v.addObserver(flags[1]);
            b.addObserver(flags[2]);
            f.addObserver(flags[3]);

            check.values("before", cpp.get("before"), () -> new double[] {v.NPV(), b.NPV(), f.NPV()});
            raised(flags);
            moving.addFixing(today, 68.0, true);
            check.same("byFixing", cpp.get("byFixing").toString(), () -> raised(flags));
            check.values("after", cpp.get("after"), () -> new double[] {v.NPV(), b.NPV(), f.NPV()});
            raised(flags);
            new Settings().setEvaluationDate(september(17));
            check.same("byDate", cpp.get("byDate").toString(), () -> raised(flags));
        } finally {
            moving.clearFixings();
        }
        check.assertNoDifference();
    }

    private static String raised(final Flag[] flags) {
        final JSONArray result = new JSONArray();
        for (final Flag flag : flags) {
            result.put(flag.isUp());
            flag.lower();
        }
        return result.toString();
    }

    private JSONObject expected(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    private void priced(final String name, final Commodity instrument) {
        final JSONObject cpp = expected(name);
        check.value(name + ", NPV", cpp.get("npv"), instrument::NPV);
        check.same(name + ", pricingErrors", cpp.get("pricingErrors").toString(), () -> errors(instrument));
        check.same(name + ", costNames", cpp.get("costNames").toString(),
                () -> new JSONArray(instrument.secondaryCostAmounts().keySet()).toString());
        check.values(name + ", costs", cpp.get("costs"), () -> instrument.secondaryCostAmounts().values().stream()
                .mapToDouble(Money::value).toArray());
        if (instrument instanceof final EnergySwap swap) {
            check.values(name + ", dailyPositions", cpp.get("dailyPositions"), () -> dailyPositions(swap));
            check.values(name + ", cashFlows", cpp.get("cashFlows"), () -> cashFlows(swap));
        }
    }

    private void refused(final String name, final Commodity instrument) {
        final JSONObject cpp = expected(name);
        check.error(name, cpp.get("error"), instrument::NPV);
        check.same(name + ", pricingErrors", cpp.get("pricingErrors").toString(), () -> errors(instrument));
    }

    private static String errors(final Commodity instrument) {
        final JSONArray result = new JSONArray();
        instrument.pricingErrors().forEach(e -> result.put(e.toString()));
        return result.toString();
    }

    private static double[] dailyPositions(final EnergySwap swap) {
        final List<Double> result = new ArrayList<>();
        for (final EnergyDailyPosition p : swap.dailyPositions().values()) {
            result.addAll(List.of(p.payLegPrice, p.receiveLegPrice, p.quantityAmount, p.riskDelta));
        }
        return result.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private static double[] cashFlows(final EnergySwap swap) {
        final List<Double> result = new ArrayList<>();
        for (final Map.Entry<Date, CommodityCashFlow> e : swap.paymentCashFlows().entrySet()) {
            final CommodityCashFlow f = e.getValue();
            result.addAll(List.of(f.discountedAmount().value(), f.undiscountedAmount().value(),
                    f.discountedPaymentAmount().value(), f.undiscountedPaymentAmount().value()));
        }
        return result.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private static Date september(final int day) {
        return new Date(day, Month.September, 2015);
    }

    private static CommodityType wti() {
        return new CommodityType("WTI", "WTI");
    }

    private static CommodityCurve forwardCurve(final String name, final double... prices) {
        return new CommodityCurve(name, wti(), new USDCurrency(), new BarrelUnitOfMeasure(), new NullCalendar(),
                List.of(september(15), september(18), new Date(1, Month.October, 2015)),
                List.of(prices[0], prices[1], prices[2]), new Actual365Fixed());
    }

    private static CommodityIndex index(final String name, final CommodityCurve curve, final Calendar calendar) {
        return new CommodityIndex(name, wti(), new USDCurrency(), new BarrelUnitOfMeasure(), calendar, 10.0, curve,
                null, 0);
    }

    private static List<PricingPeriod> periods(final int start, final int end, final double amount) {
        final List<PricingPeriod> result = new ArrayList<>();
        result.add(new PricingPeriod(september(start), september(end), september(end + 5),
                new Quantity(wti(), new BarrelUnitOfMeasure(), amount)));
        return result;
    }

    private static List<PricingPeriod> twoPeriods() {
        final List<PricingPeriod> result = periods(14, 18, 200.0);
        result.add(new PricingPeriod(september(19), september(22), september(28),
                new Quantity(wti(), new BarrelUnitOfMeasure(), 100.0)));
        return result;
    }

    private static Commodity.SecondaryCosts costs() {
        final Commodity.SecondaryCosts result = new Commodity.SecondaryCosts();
        result.put("pipeline", new CommodityUnitCost(new Money(new USDCurrency(), 0.1), new BarrelUnitOfMeasure()));
        result.put("broker", new Money(new USDCurrency(), 3.7));
        result.put("agency", new Money(new EURCurrency(), 1.3));
        return result;
    }

    private static Handle<YieldTermStructure> curve(final double rate) {
        return new Handle<>(new FlatForward(september(16), rate, new Actual365Fixed()));
    }

    private static EnergyVanillaSwap vanilla(final CommodityIndex index, final List<PricingPeriod> periods) {
        return vanilla(index, periods, new NullCalendar(), true);
    }

    private static EnergyVanillaSwap vanilla(final CommodityIndex index, final List<PricingPeriod> periods,
            final Calendar calendar, final boolean payer) {
        return new EnergyVanillaSwap(payer, calendar, new Money(new USDCurrency(), 65.0), new BarrelUnitOfMeasure(),
                index, new EURCurrency(), new USDCurrency(), periods, new CommodityType("other", "other"), costs(),
                curve(0.02), curve(0.03), curve(0.04));
    }

    private static EnergyBasisSwap basis(final CommodityIndex spread, final CommodityIndex pay,
            final CommodityIndex receive, final List<PricingPeriod> periods) {
        return new EnergyBasisSwap(new NullCalendar(), spread, pay, receive, true, new EURCurrency(),
                new USDCurrency(), periods,
                new CommodityUnitCost(new Money(new USDCurrency(), 1.5), new BarrelUnitOfMeasure()), wti(), costs(),
                curve(0.02), curve(0.03), curve(0.04));
    }

    private static EnergyFuture future(final CommodityIndex index) {
        return new EnergyFuture(1, new Quantity(wti(), new BarrelUnitOfMeasure(), 100.0),
                new CommodityUnitCost(new Money(new USDCurrency(), 65.0), new BarrelUnitOfMeasure()), index, wti(),
                costs());
    }
}
