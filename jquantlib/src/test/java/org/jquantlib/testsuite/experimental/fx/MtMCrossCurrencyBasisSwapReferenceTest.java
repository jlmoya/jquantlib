/*
 Copyright (C) 2026 Jose Moya

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.testsuite.experimental.fx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Asia.JPYCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.Europe.GBPCurrency;
import org.jquantlib.currencies.ExchangeRate;
import org.jquantlib.currencies.ExchangeRateManager;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.fx.DiscountingFxResetPricer;
import org.jquantlib.experimental.fx.DiscountingMtMCrossCurrencyBasisSwapEngine;
import org.jquantlib.experimental.fx.FxReset;
import org.jquantlib.experimental.fx.FxResetConvention;
import org.jquantlib.experimental.fx.FxResetCoupon;
import org.jquantlib.experimental.fx.FxResetNotionalExchange;
import org.jquantlib.experimental.fx.FxResetPricer;
import org.jquantlib.experimental.fx.MtMCrossCurrencyBasisSwap;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingConstNotionalCrossCurrencySwapEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.Flag;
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
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.jquantlib.util.Observable;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The cash flows with FX resets, the mark-to-market cross-currency basis swap and its engine against C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/fx/mtm_cross_currency_basis_swap_probe.cpp}.
 */
public class MtMCrossCurrencyBasisSwapReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/fx/mtm_cross_currency_basis_swap");
    private static final Date TODAY = new Date(28, Month.January, 2026);
    private static final Currency EUR = new EURCurrency();
    private static final Currency USD = new USDCurrency();
    private static final Calendar AMERICAN = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
    private static final Handle<YieldTermStructure> NO_CURVE = new Handle<>();
    private static final Handle<Quote> NO_QUOTE = new Handle<>();

    private final Settings settings = new Settings();
    private final Date savedEvaluationDate = settings.evaluationDate().clone();
    private final boolean savedEnforcing = settings.isEnforcesTodaysHistoricFixings();
    private final ExchangeRateManager manager = ExchangeRateManager.getInstance();
    private final ReferenceCheck check = new ReferenceCheck();

    private YieldTermStructure eurCurve;
    private YieldTermStructure usdCurve;
    private Handle<YieldTermStructure> eur;
    private Handle<YieldTermStructure> usd;
    private SimpleQuote spot; // USD per EUR
    private IborIndex euribor;
    private IborIndex libor;
    private OvernightIndex estr;
    private OvernightIndex sofr;

    @Before
    public void market() {
        settings.setEvaluationDate(TODAY.clone());
        IborCoupon.Settings.getInstance().createAtParCoupons();
        eurCurve = curve(0.010, 0.025, 0.040);
        usdCurve = curve(0.030, 0.035, 0.045);
        eur = new Handle<>(eurCurve);
        usd = new Handle<>(usdCurve);
        spot = new SimpleQuote(1.17);
        euribor = index(3, false);
        libor = index(3, true);
        estr = new Estr(eur);
        sofr = new Sofr(usd);
        int k = 0;
        for (Date d = new Date(1, Month.November, 2025); d.lt(TODAY); d = d.add(1), k++) {
            fix(euribor, d, 0.0200 + 0.0001 * (k % 7));
            fix(libor, d, 0.0380 + 0.0001 * (k % 5));
            fix(estr, d, 0.0190 + 0.0001 * (k % 6));
            fix(sofr, d, 0.0360 + 0.0001 * (k % 4));
            add(EUR, USD, 1.12 + 0.001 * (k % 11), d);
        }
    }

    @After
    public void restore() {
        settings.setEnforcesTodaysHistoricFixings(savedEnforcing);
        settings.setEvaluationDate(savedEvaluationDate);
        IndexManager.getInstance().clearHistories();
        manager.clear();
    }

    private static void fix(final IborIndex index, final Date d, final double value) {
        if (index.isValidFixingDate(d)) {
            index.addFixing(d, value);
        }
    }

    private void add(final Currency source, final Currency target, final double rate, final Date d) {
        manager.add(new ExchangeRate(source, target, rate), d, d);
    }

    private static YieldTermStructure curve(final double... rates) {
        return new InterpolatedZeroCurve<>(Linear.class,
                new Date[] {TODAY, TODAY.add(new Period(3, TimeUnit.Years)), TODAY.add(new Period(40, TimeUnit.Years))},
                rates, new Actual365Fixed());
    }

    private IborIndex index(final int months, final boolean american) {
        final Period tenor = new Period(months, TimeUnit.Months);
        return american ? new USDLibor(tenor, usd) : new Euribor(tenor, eur);
    }

    private StubIndexSelection selection(final String kind, final boolean american) {
        final List<IborIndex> indexes = List.of(index(1, american), index(3, american));
        return switch (kind) {
            case "none" -> new StubIndexSelection();
            case "closest" -> new StubIndexSelection(StubIndexSelection.Convention.ClosestIndex, indexes);
            case "interpolated" -> new StubIndexSelection(StubIndexSelection.Convention.Interpolated, indexes);
            default -> throw new IllegalArgumentException(kind);
        };
    }

    private static List<String> cases(final String prefix) {
        return REFERENCE.caseNames().stream().filter(name -> name.startsWith(prefix)).toList();
    }

    private static Object expected(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    private static JSONObject defaults() {
        return new JSONObject(REFERENCE.getCase("swap/defaults/quote resets").inputs().toString());
    }

    private static Date date(final JSONObject in, final String key) {
        return in.isNull(key) ? new Date() : new Date(in.getLong(key));
    }

    private static Boolean flag(final JSONObject in, final String key) {
        return in.isNull(key) ? null : (Boolean) in.getBoolean(key);
    }

    private static int lookback(final JSONObject o) {
        return o.isNull("lookback_days") ? Constants.NULL_NATURAL : o.getInt("lookback_days");
    }

    private static RateAveraging.Type averaging(final JSONObject o) {
        return o.getBoolean("simple") ? RateAveraging.Type.Simple : RateAveraging.Type.Compound;
    }

    private static Calendar calendar(final String name) {
        return switch (name) {
            case "none" -> new Calendar();
            case "target" -> new Target();
            case "us" -> AMERICAN;
            default -> throw new IllegalArgumentException(name);
        };
    }

    private static BusinessDayConvention convention(final int number) {
        return switch (number) {
            case 0 -> BusinessDayConvention.Following;
            case 1 -> BusinessDayConvention.ModifiedFollowing;
            case 2 -> BusinessDayConvention.Preceding;
            default -> throw new IllegalArgumentException(String.valueOf(number));
        };
    }

    private static Schedule schedule(final JSONObject in, final int months, final Calendar calendar) {
        final boolean unadjusted = in.getBoolean("unadjusted");
        return new Schedule(date(in, "start"), date(in, "end"), new Period(months, TimeUnit.Months), calendar,
                unadjusted ? BusinessDayConvention.Unadjusted : BusinessDayConvention.ModifiedFollowing,
                unadjusted ? BusinessDayConvention.Unadjusted : BusinessDayConvention.Following,
                DateGeneration.Rule.Backward, false);
    }

    private MtMCrossCurrencyBasisSwap swap(final JSONObject in) {
        return swap(in, 100.0, 118.0);
    }

    private MtMCrossCurrencyBasisSwap swap(final JSONObject in, final double baseNominal, final double quoteNominal) {
        final boolean overnight = in.getBoolean("overnight");
        final JSONObject base = in.getJSONObject("base");
        final JSONObject quote = in.getJSONObject("quote");
        return new MtMCrossCurrencyBasisSwap(
                in.getBoolean("pay_base") ? MtMCrossCurrencyBasisSwap.Type.PayFxBaseCurrency
                        : MtMCrossCurrencyBasisSwap.Type.ReceiveFxBaseCurrency,
                baseNominal, EUR, schedule(in, 3, new Target()), overnight ? estr : euribor, 0.0015, 1.1, quoteNominal,
                USD, schedule(in, overnight ? 6 : 3, AMERICAN), overnight ? sofr : libor, 0.0005, 0.9,
                in.getBoolean("reset_base"), in.getInt("fixing_days"), calendar(in.getString("calendar")),
                in.getJSONArray("lags").getInt(0), in.getJSONArray("lags").getInt(1),
                convention(in.getJSONArray("conventions").getInt(0)),
                convention(in.getJSONArray("conventions").getInt(1)), base.getBoolean("compound_spread"),
                lookback(base), base.getBoolean("observation_shift"), base.getInt("lockout_days"), averaging(base),
                quote.getBoolean("compound_spread"), lookback(quote), quote.getBoolean("observation_shift"),
                quote.getInt("lockout_days"), averaging(quote), in.getBoolean("telescopic"), flag(in, "indexed"),
                selection(in.getJSONArray("stubs").getString(0), false),
                selection(in.getJSONArray("stubs").getString(1), true));
    }

    private PricingEngine engine(final JSONObject in) {
        final Boolean include = flag(in, "include");
        final Date settlement = date(in, "settlement");
        final Date npvDate = date(in, "npv_date");
        final Date fxDate = date(in, "fx_date");
        if (in.getBoolean("domestic_base")) {
            return new DiscountingMtMCrossCurrencyBasisSwapEngine(EUR, eur, USD, usd,
                    new Handle<Quote>(new SimpleQuote(1.0 / spot.value())), include, settlement, npvDate, fxDate);
        }
        return new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usd, EUR, eur, new Handle<Quote>(spot), include,
                settlement, npvDate, fxDate);
    }

    private DiscountingFxResetPricer pricer(final boolean resetBase, final Date settle) {
        return resetBase ? new DiscountingFxResetPricer(USD, EUR, usd, eur, new Handle<Quote>(spot), false, settle)
                : new DiscountingFxResetPricer(EUR, USD, eur, usd, new Handle<Quote>(spot), true, settle);
    }

    private DiscountingFxResetPricer pricer(final boolean resetBase) {
        return resetBase ? new DiscountingFxResetPricer(USD, EUR, usd, eur, new Handle<Quote>(spot), false)
                : new DiscountingFxResetPricer(EUR, USD, eur, usd, new Handle<Quote>(spot), true);
    }

    private static String text(final FxReset reset) {
        return reset == null ? "null" : "[" + reset.fixingDate().serialNumber() + ","
                + reset.valueDate().serialNumber() + "]";
    }

    /** A number, or the message of an error. */
    private void valueOrError(final String what, final Object cpp, final DoubleSupplier calculated) {
        if (cpp instanceof String) {
            check.error(what, cpp, calculated::getAsDouble);
        } else {
            check.value(what, cpp, calculated);
        }
    }

    //
    // tests
    //

    @Test
    public void swaps() {
        for (final String name : cases("swap/")) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) expected(name);
            final MtMCrossCurrencyBasisSwap swap = swap(in);
            swap.setPricingEngine(engine(in));
            check.value(name + ": NPV", cpp.get("npv"), swap::NPV);
            check.date(name + ": valuation date", cpp.get("valuation_date"), swap::valuationDate);
            check.value(name + ": discount", cpp.get("npv_date_discount"), swap::npvDateDiscount);
            check.values(name + ": rates", cpp.get("rates"), swap::fxResetRates);
            check.values(name + ": notionals", cpp.get("notionals"), swap::fxResetNotionals);
            check.values(name + ": fair spreads", cpp.get("fair"), () -> new double[] {swap.fairFxBaseSpread(),
                swap.fairFxQuoteSpread(), swap.fairPaySpread(), swap.fairRecSpread()});
            check.same(name + ": indices", cpp.get("indices").toString(),
                    () -> "[" + swap.resettingLegIndex() + "," + swap.constantLegIndex() + "]");
            check.value(name + ": constant notional", cpp.get("constant_notional"), swap::constantLegNotional);
            check.same(name + ": fixing days", in.get("fixing_days"), swap::fxResetFixingDays);
            check.same(name + ": has a calendar", cpp.get("has_fixing_calendar"),
                    () -> !swap.fxResetFixingCalendar().empty());
            terms(name + ": pay", cpp.getJSONArray("pay"), swap.payNominal(), swap.payCurrency(), swap.payIndex(),
                    swap.paySpread(), swap.payGearing(), swap.paySchedule());
            terms(name + ": receive", cpp.getJSONArray("rec"), swap.recNominal(), swap.recCurrency(), swap.recIndex(),
                    swap.recSpread(), swap.recGearing(), swap.recSchedule());

            FxResetPricer.setFxResetPricer(swap.resettingLeg(), pricer(in.getBoolean("reset_base")));
            for (int i = 0; i < 2; i++) {
                final int legNo = i;
                final String what = name + ", leg " + i + ": ";
                final JSONObject leg = cpp.getJSONArray("legs").getJSONObject(i);
                flows(what, leg.getJSONArray("flows"), swap.leg(i));
                check.same(what + "payer", leg.get("payer"), () -> swap.payer(legNo));
                check.same(what + "currency", leg.get("currency"), () -> swap.legCurrency(legNo).code());
                check.value(what + "NPV", leg.get("npv"), () -> swap.legNPV(legNo));
                check.value(what + "BPS", leg.get("bps"), () -> swap.legBPS(legNo));
                check.value(what + "NPV in its currency", leg.get("npv_in_currency"), () -> swap.inCcyLegNPV(legNo));
                check.value(what + "BPS in its currency", leg.get("bps_in_currency"), () -> swap.inCcyLegBPS(legNo));
                check.value(what + "discount", leg.get("npv_date_discount"), () -> swap.npvDateDiscounts(legNo));
                valueOrError(what + "start discount", leg.get("start_discount"), () -> swap.startDiscounts(legNo));
                valueOrError(what + "end discount", leg.get("end_discount"), () -> swap.endDiscounts(legNo));
            }
        }
        check.assertNoDifference();
    }

    private void terms(final String what, final JSONArray cpp, final double nominal, final Currency currency,
            final IborIndex index, final double spread, final double gearing, final Schedule schedule) {
        check.value(what + " nominal", cpp.get(0), () -> nominal);
        check.same(what + " currency", cpp.get(1), currency::code);
        check.same(what + " index", cpp.get(2), index::name);
        check.value(what + " spread", cpp.get(3), () -> spread);
        check.value(what + " gearing", cpp.get(4), () -> gearing);
        check.same(what + " schedule", cpp.get(5), schedule::size);
    }

    private void flows(final String what, final JSONArray cpp, final Leg leg) {
        check.same(what + "size", cpp.length(), leg::size);
        for (int i = 0; i < Math.min(leg.size(), cpp.length()); i++) {
            final JSONObject row = cpp.getJSONObject(i);
            final String flow = what + "flow " + i;
            final CashFlow cf = leg.get(i);
            check.date(flow + ", date", row.get("date"), cf::date);
            check.value(flow + ", amount", row.get("amount"), cf::amount);
            if (cf instanceof final FxResetCoupon coupon) {
                check.same(flow, row.get("kind"), () -> "reset coupon");
                check.same(flow + ", reset", row.optString("reset"), () -> text(coupon.fxReset()));
                check.same(flow + ", dates", row.optString("reset"),
                        () -> text(new FxReset(coupon.fxResetDate(), coupon.fxResetValueDate())));
            } else if (cf instanceof final FxResetNotionalExchange exchange) {
                check.same(flow, row.get("kind"), () -> "reset exchange");
                check.same(flow + ", previous", row.get("previous").toString(), () -> text(exchange.previousReset()));
                check.same(flow + ", current", row.get("current").toString(), () -> text(exchange.currentReset()));
            } else {
                check.same(flow, row.get("kind"), () -> cf instanceof Coupon ? "coupon" : "exchange");
            }
            if (cf instanceof final Coupon coupon) {
                check.value(flow + ", nominal", row.get("nominal"), coupon::nominal);
                check.value(flow + ", rate", row.get("rate"), coupon::rate);
            }
        }
    }

    @Test
    public void coupons() {
        final Schedule schedule = new Schedule(new Date(8, Month.December, 2025), new Date(8, Month.June, 2026),
                new Period(3, TimeUnit.Months), new Target(), BusinessDayConvention.Following,
                BusinessDayConvention.Following, DateGeneration.Rule.Forward, false);
        final Leg ibor = new IborLeg(schedule, euribor).withNotionals(250.0).withSpreads(0.001).withGearings(1.2).Leg();
        final Leg overnight =
                new OvernightLeg(schedule, estr).withNotionals(250.0).withSpreads(0.001).withGearings(1.2).leg();
        for (final String name : cases("coupon/")) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) expected(name);
            final FloatingRateCoupon underlying =
                    (FloatingRateCoupon) (in.getBoolean("overnight") ? overnight : ibor).get(in.getInt("number"));
            final Date start = underlying.accrualStartDate();
            final FxResetCoupon coupon = new FxResetCoupon(underlying, 1000.0, new FxReset(start, start));
            coupon.setFxResetPricer(pricer(true));
            assertSame(underlying, coupon.underlying());
            assertEquals(1000.0, coupon.constantLegNotional(), 0.0);
            check.date(name + ": fixing date", cpp.get("fixing_date"), coupon::fixingDate);
            check.value(name + ": nominal", cpp.get("nominal"), coupon::nominal);
            check.value(name + ": rate", cpp.get("rate"), coupon::rate);
            check.value(name + ": amount", cpp.get("amount"), coupon::amount);
            check.value(name + ": accrual period", cpp.get("accrual_period"), coupon::accrualPeriod);
            check.value(name + ": index fixing", cpp.get("index_fixing"), coupon::indexFixing);
            check.value(name + ": adjusted fixing", cpp.get("adjusted_fixing"), coupon::adjustedFixing);
            check.value(name + ": convexity adjustment", cpp.get("convexity_adjustment"), coupon::convexityAdjustment);
            check.value(name + ": price", cpp.get("price"), () -> coupon.price(eur));
            for (final Object item : cpp.getJSONArray("accrued")) {
                final JSONArray row = (JSONArray) item;
                final Date d = new Date(row.getLong(0));
                check.value(name + ": accrued period " + d, row.get(1), () -> coupon.accruedPeriod(d));
                check.value(name + ": accrued amount " + d, row.get(2), () -> coupon.accruedAmount(d));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void fxRates() {
        final List<String> checked = new ArrayList<>();
        final Consumer<String> rates = what -> {
            final Date later = new Date(30, Month.January, 2026);
            final Map<String, FxResetPricer> pricers = Map.of("dollars per euro", pricer(false), "euros per dollar",
                    pricer(true), "settles later", pricer(false, later));
            pricers.forEach((suffix, pricer) -> {
                final String name = "pricer/" + what + ", " + suffix;
                checked.add(name);
                for (final Object item : (JSONArray) expected(name)) {
                    final JSONArray row = (JSONArray) item;
                    final FxReset reset = new FxReset(new Date(row.getLong(0)), new Date(row.getLong(1)));
                    valueOrError(name + " " + text(reset), row.get(2), () -> pricer.fxRate(reset));
                }
            });
        };
        final Date past = new Date(15, Month.January, 2026);
        rates.accept("without the rate of today");
        settings.setEnforcesTodaysHistoricFixings(true);
        rates.accept("today enforced and missing");
        add(USD, EUR, 0.8, TODAY);
        rates.accept("today enforced and known");
        settings.setEnforcesTodaysHistoricFixings(false);
        rates.accept("today known");
        manager.clear();
        rates.accept("no history");
        add(USD, new GBPCurrency(), 0.75, past);
        add(EUR, new GBPCurrency(), 0.86, past);
        rates.accept("triangulated");
        manager.clear();
        add(EUR, USD, -1.1, past);
        rates.accept("negative");
        manager.clear();
        spot.setValue(0.0);
        rates.accept("no spot value");
        assertSameCases("pricer/", checked);
        check.assertNoDifference();
    }

    private static void assertSameCases(final String prefix, final List<String> checked) {
        assertEquals(cases(prefix).stream().sorted().toList(), checked.stream().sorted().toList());
    }

    @Test
    public void conventions() {
        for (final String name : cases("convention/")) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final FxResetConvention convention =
                    new FxResetConvention(in.getInt("days"), calendar(in.getString("calendar")));
            for (final Object item : (JSONArray) expected(name)) {
                final JSONArray row = (JSONArray) item;
                final Date d = new Date(row.getLong(0));
                dateOrError(name + ": fixing date of " + d, row.get(1), () -> convention.reset(d).fixingDate());
                dateOrError(name + ": value date of " + d, row.get(2), () -> convention.valueDate(d));
            }
        }
        check.assertNoDifference();
    }

    private void dateOrError(final String what, final Object cpp, final Supplier<Date> calculated) {
        if (cpp instanceof String) {
            check.error(what, cpp, calculated::get);
        } else {
            check.date(what, cpp, calculated);
        }
    }

    private void forwards(final String name, final Observable subject, final Map<String, ? extends Observable> sources,
            final Runnable calculate) {
        final JSONObject cpp = (JSONObject) expected("forwards/" + name);
        assertEquals(cpp.keySet(), sources.keySet());
        sources.forEach((source, observable) -> {
            calculate.run();
            final Flag ear = new Flag();
            subject.addObserver(ear);
            observable.notifyObservers();
            check.same(name + " <- " + source, cpp.get(source), ear::isUp);
            subject.deleteObserver(ear);
        });
    }

    @Test
    public void notifications() {
        final Map<String, Observable> sources = new LinkedHashMap<>();
        sources.put("eur curve", eurCurve);
        sources.put("usd curve", usdCurve);
        sources.put("spot", spot);
        sources.put("euribor", euribor);
        sources.put("libor", libor);
        sources.put("estr", estr);
        final Runnable nothing = () -> { };

        final FxResetPricer pricer = pricer(false);
        forwards("pricer", pricer, sources, nothing);
        final DiscountingMtMCrossCurrencyBasisSwapEngine engine =
                new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usd, EUR, eur, new Handle<Quote>(spot));
        forwards("engine", engine, sources, nothing);
        final MtMCrossCurrencyBasisSwap swap = swap(defaults());
        swap.setPricingEngine(engine);
        forwards("swap", swap, sources, swap::NPV);
        forwards("swap, its flows", swap,
                Map.of("constant coupon", swap.constantLeg().get(1), "reset coupon", swap.resettingLeg().get(1),
                        "constant exchange", swap.constantLeg().get(0), "reset exchange", swap.resettingLeg().get(0)),
                swap::NPV);

        final MtMCrossCurrencyBasisSwap noEngine = swap(defaults());
        final FxResetCoupon coupon = (FxResetCoupon) noEngine.resettingLeg().get(1);
        final CashFlow exchange = noEngine.resettingLeg().get(0);
        FxResetPricer.setFxResetPricer(noEngine.resettingLeg(), pricer);
        final Map<String, Observable> more = new LinkedHashMap<>(sources);
        more.put("pricer", pricer);
        more.put("underlying", coupon.underlying());
        forwards("reset coupon", coupon, more, coupon::amount);
        forwards("reset exchange", exchange, more, exchange::amount);
        forwards("reset coupon, not calculated", coupon, more, coupon::update);
        FxResetPricer.setFxResetPricer(noEngine.resettingLeg(), pricer(false));
        forwards("former pricer", coupon, Map.of("pricer", pricer), coupon::amount);
        check.assertNoDifference();
    }

    /** An engine that knows only some of the results. */
    private static final class Some extends MtMCrossCurrencyBasisSwap.EngineImpl {

        private final double[] bps;

        private Some(final double... bps) {
            this.bps = bps;
        }

        @Override
        public void calculate() {
            final MtMCrossCurrencyBasisSwap.ResultsImpl r = (MtMCrossCurrencyBasisSwap.ResultsImpl) results_;
            r.value = 7.0;
            r.legBPS = bps;
        }
    }

    private static MtMCrossCurrencyBasisSwap.ArgumentsImpl arguments() {
        final MtMCrossCurrencyBasisSwap.ArgumentsImpl a = new MtMCrossCurrencyBasisSwap.ArgumentsImpl();
        final Leg leg = new Leg();
        leg.add(new SimpleCashFlow(1.0, TODAY));
        a.legs = List.of(leg, leg);
        a.payer = new double[] {1.0, -1.0};
        a.currencies = List.of(EUR, USD);
        a.resettingLegIndex = 0;
        a.constantLegIndex = 1;
        a.fxBaseSpread = 0.0;
        a.fxQuoteSpread = 0.0;
        return a;
    }

    @Test
    public void refused() {
        final List<String> checked = new ArrayList<>(List.of("error/arguments, complete"));
        final Date none = new Date();
        final Date before = TODAY.sub(1);
        final Handle<Quote> fx = new Handle<Quote>(spot);
        final Map<String, Runnable> all = new LinkedHashMap<>();
        all.put("reset, no fixing date", () -> new FxReset(none, TODAY));
        all.put("reset, no value date", () -> new FxReset(TODAY, none));
        all.put("reset, fixing after value", () -> new FxReset(TODAY.add(1), TODAY));
        all.put("convention, no value date", () -> new FxResetConvention(2).reset(none));
        all.put("convention, no fixing date", () -> new FxResetConvention(2).valueDate(none));
        all.put("pricer, no constant curve", () -> new DiscountingFxResetPricer(EUR, USD, NO_CURVE, usd, fx, true));
        all.put("pricer, no resettable curve",
                () -> new DiscountingFxResetPricer(EUR, USD, eur, NO_CURVE, NO_QUOTE, true));
        all.put("pricer, no spot", () -> new DiscountingFxResetPricer(EUR, USD, eur, usd, NO_QUOTE, true));
        all.put("exchange, no date",
                () -> new FxResetNotionalExchange(none, 1.0, new FxReset(TODAY, TODAY), null));
        all.put("exchange, no reset", () -> new FxResetNotionalExchange(TODAY, 1.0, null, null));
        all.put("swap, no constant notional", () -> swap(defaults(), Constants.NULL_REAL, 118.0));
        all.put("swap, zero constant notional", () -> swap(defaults(), 0.0, 118.0));
        all.put("swap, zero resettable notional", () -> swap(defaults(), 100.0, 0.0));

        final MtMCrossCurrencyBasisSwap swap = swap(defaults());
        final CashFlow exchange = swap.resettingLeg().get(0);
        final FxResetCoupon coupon = (FxResetCoupon) swap.resettingLeg().get(1);
        all.put("flows, coupon without pricer", coupon::amount);
        all.put("flows, nominal without pricer", coupon::nominal);
        all.put("flows, exchange without pricer", exchange::amount);
        all.put("swap, no engine", swap::NPV);
        all.put("swap, engine of a plain swap", () -> price(swap, new DiscountingSwapEngine(eur)));
        all.put("swap, engine of constant notionals", () -> price(swap,
                new DiscountingConstNotionalCrossCurrencySwapEngine(USD, usd, EUR, eur, fx)));
        all.put("swap, zero base BPS", () -> price(swap, new Some(0.0, 1.0)));
        all.put("swap, zero quote BPS", () -> price(swap, new Some(1.0, 0.0)));
        all.put("swap, no BPS, base spread", () -> {
            price(swap, new Some());
            swap.fairFxBaseSpread();
        });
        all.put("swap, no BPS, quote spread", () -> {
            price(swap, new Some());
            swap.fairFxQuoteSpread();
        });
        all.put("engine, no domestic curve",
                () -> price(swap, new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, NO_CURVE, EUR, eur, NO_QUOTE)));
        all.put("engine, no foreign curve",
                () -> price(swap, new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usd, EUR, NO_CURVE, NO_QUOTE)));
        all.put("engine, no spot",
                () -> price(swap, new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usd, EUR, eur, NO_QUOTE)));
        final Handle<YieldTermStructure> tomorrow =
                new Handle<>(new FlatForward(TODAY.add(1), 0.02, new Actual365Fixed()));
        all.put("engine, two reference dates",
                () -> price(swap, new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usd, EUR, tomorrow, fx, null)));
        all.put("engine, early settlement", () -> price(swap,
                new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usd, EUR, eur, fx, null, before)));
        all.put("engine, early npv date", () -> price(swap,
                new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usd, EUR, eur, fx, null, none, before)));
        all.put("engine, early fx date", () -> price(swap,
                new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usd, EUR, eur, fx, null, none, none, before)));
        all.put("engine, third currency", () -> price(swap,
                new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usd, new JPYCurrency(), eur, fx)));
        all.put("engine, no exchange rate", () -> {
            manager.clear();
            final JSONObject in = defaults().put("start", new Date(8, Month.December, 2025).serialNumber());
            price(swap(in), engine(in));
        });
        all.put("engine, spot settles before the curves", () -> {
            settings.setEvaluationDate(TODAY.sub(7));
            final JSONObject in = defaults().put("fixing_days", 2);
            price(swap(in), engine(in));
        });

        final Map<String, Consumer<MtMCrossCurrencyBasisSwap.ArgumentsImpl>> changes = new LinkedHashMap<>();
        changes.put("currencies", a -> a.currencies = List.of(EUR));
        changes.put("no resetting leg", a -> a.resettingLegIndex = Constants.NULL_NATURAL);
        changes.put("no constant leg", a -> a.constantLegIndex = Constants.NULL_NATURAL);
        changes.put("resetting leg out of range", a -> a.resettingLegIndex = 2);
        changes.put("constant leg out of range", a -> a.constantLegIndex = 3);
        changes.put("same leg", a -> a.constantLegIndex = 0);
        changes.put("no base spread", a -> a.fxBaseSpread = Constants.NULL_REAL);
        changes.put("no quote spread", a -> a.fxQuoteSpread = Constants.NULL_REAL);
        changes.forEach((what, change) -> all.put("arguments, " + what, () -> {
            final MtMCrossCurrencyBasisSwap.ArgumentsImpl a = arguments();
            change.accept(a);
            a.validate();
        }));
        arguments().validate();

        all.forEach((name, action) -> {
            checked.add("error/" + name);
            check.error(name, expected("error/" + name), action);
        });
        assertSameCases("error/", checked);
        check.assertNoDifference();
    }

    private static void price(final MtMCrossCurrencyBasisSwap swap, final PricingEngine engine) {
        swap.setPricingEngine(engine);
        swap.NPV();
    }

    /** In C++ the nominal of the resettable leg can even be {@code Null<Real>()}. */
    @Test
    public void nominalOfTheResettableLegDoesNotMatter() {
        final JSONObject cpp = (JSONObject) expected("swap/defaults/quote resets");
        for (final double nominal : new double[] {Constants.NULL_REAL, 1.0, 118.0}) {
            final MtMCrossCurrencyBasisSwap swap = swap(defaults(), 100.0, nominal);
            swap.setPricingEngine(engine(defaults()));
            check.value("NPV with a nominal of " + nominal, cpp.get("npv"), swap::NPV);
        }
        check.assertNoDifference();
    }

    @Test
    public void pricingLeavesTheFlowsOfTheSwapAlone() {
        final MtMCrossCurrencyBasisSwap swap = swap(defaults());
        final FxResetCoupon coupon = (FxResetCoupon) swap.resettingLeg().get(1);
        final int observers = coupon.underlying().countObservers();
        price(swap, engine(defaults()));
        for (final CashFlow cf : swap.resettingLeg()) {
            assertNull(cf instanceof final FxResetCoupon c ? c.fxResetPricer()
                    : ((FxResetNotionalExchange) cf).fxResetPricer());
        }
        assertEquals("observers of an underlying coupon", observers, coupon.underlying().countObservers());
    }

    /** Each shorter constructor takes the defaults of C++ for the rest. */
    @Test
    public void shorterConstructors() {
        final JSONObject in = defaults();
        final Schedule european = schedule(in, 3, new Target());
        final Schedule american = schedule(in, 3, AMERICAN);
        final double cpp = ((JSONObject) expected("swap/defaults/quote resets")).getDouble("npv");
        final MtMCrossCurrencyBasisSwap.Type pay = MtMCrossCurrencyBasisSwap.Type.PayFxBaseCurrency;
        final BusinessDayConvention following = BusinessDayConvention.Following;
        final List<MtMCrossCurrencyBasisSwap> swaps = List.of(
                new MtMCrossCurrencyBasisSwap(pay, 100.0, EUR, european, euribor, 0.0015, 1.1, 118.0, USD, american,
                        libor, 0.0005, 0.9, false),
                new MtMCrossCurrencyBasisSwap(pay, 100.0, EUR, european, euribor, 0.0015, 1.1, 118.0, USD, american,
                        libor, 0.0005, 0.9, false, 0, new Calendar(), 0, 0, following),
                new MtMCrossCurrencyBasisSwap(pay, 100.0, EUR, european, euribor, 0.0015, 1.1, 118.0, USD, american,
                        libor, 0.0005, 0.9, false, 0, new Calendar(), 0, 0, following, following, false,
                        Constants.NULL_NATURAL, false, 0, RateAveraging.Type.Compound, false));
        for (final MtMCrossCurrencyBasisSwap swap : swaps) {
            swap.setPricingEngine(engine(in));
            check.value("NPV", cpp, swap::NPV);
        }
        check.assertNoDifference();
    }

    @Test
    public void theReferenceIsComplete() {
        final int sum = List.of("swap/", "coupon/", "pricer/", "convention/", "forwards/", "error/").stream()
                .mapToInt(prefix -> cases(prefix).size()).sum();
        assertEquals(REFERENCE.caseNames().size(), sum);
    }

    /** A past fixing that is missing is an error, whatever the settings say. */
    @Test(expected = LibraryException.class)
    public void pastFixingIsRequired() {
        manager.clear();
        pricer(false).fxRate(new FxReset(TODAY.sub(1), TODAY));
    }
}
