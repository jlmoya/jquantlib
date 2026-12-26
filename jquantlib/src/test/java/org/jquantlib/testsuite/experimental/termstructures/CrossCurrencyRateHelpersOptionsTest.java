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

package org.jquantlib.testsuite.experimental.termstructures;

import static org.junit.Assert.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.ExchangeRate;
import org.jquantlib.currencies.ExchangeRateManager;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.fx.MtMCrossCurrencyBasisSwap;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencySwapRateHelper;
import org.jquantlib.experimental.termstructures.MtMCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.ConstNotionalCrossCurrencyBasisSwap;
import org.jquantlib.instruments.ConstNotionalCrossCurrencyFixedVsFloatingSwap;
import org.jquantlib.instruments.CrossCurrencySwap;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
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
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The options of the three cross-currency rate helpers and the swaps that they expose, against C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/termstructures/cross_currency_rate_helpers_options_probe.cpp}.
 */
public class CrossCurrencyRateHelpersOptionsTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/termstructures/cross_currency_rate_helpers_options");
    private static final Date TODAY = new Date(28, Month.January, 2026);

    private final Settings settings = new Settings();
    private final Date savedEvaluationDate = settings.evaluationDate().clone();
    private final ReferenceCheck check = new ReferenceCheck();

    private Handle<YieldTermStructure> collateral;
    private YieldTermStructure solved;
    private IborIndex base1M;
    private IborIndex base3M;
    private IborIndex quote1M;
    private IborIndex quote3M;
    private IborIndex estr;
    private IborIndex sofr;

    @Before
    public void market() {
        settings.setEvaluationDate(TODAY.clone());
        IborCoupon.Settings.getInstance().createAtParCoupons();
        final Handle<YieldTermStructure> baseForecast = new Handle<>(curve(0.010, 0.025, 0.040));
        final Handle<YieldTermStructure> quoteForecast = new Handle<>(curve(0.030, 0.035, 0.045));
        collateral = new Handle<>(curve(0.028, 0.033, 0.042));
        solved = curve(0.012, 0.030, 0.043);
        base1M = new Euribor(new Period(1, TimeUnit.Months), baseForecast);
        base3M = new Euribor(new Period(3, TimeUnit.Months), baseForecast);
        quote1M = new USDLibor(new Period(1, TimeUnit.Months), quoteForecast);
        quote3M = new USDLibor(new Period(3, TimeUnit.Months), quoteForecast);
        estr = new Estr(baseForecast);
        sofr = new Sofr(quoteForecast);
        // the FX rate of the first reset, if that is fixed before today
        final Date yesterday = TODAY.sub(1);
        ExchangeRateManager.getInstance().add(new ExchangeRate(new EURCurrency(), new USDCurrency(), 1.02), yesterday,
                yesterday);
    }

    @After
    public void restore() {
        IborCoupon.Settings.getInstance().createAtParCoupons();
        ExchangeRateManager.getInstance().clear();
        settings.evaluationDate().deleteObservers();
        settings.setEvaluationDate(savedEvaluationDate);
    }

    private static YieldTermStructure curve(final double... rates) {
        return new InterpolatedZeroCurve<>(Linear.class,
                new Date[] {TODAY, TODAY.add(new Period(3, TimeUnit.Years)), TODAY.add(new Period(40, TimeUnit.Years))},
                rates, new Actual365Fixed());
    }

    private static Calendar calendar(final String name) {
        return switch (name) {
            case "none" -> new Calendar();
            case "target" -> new Target();
            case "us" -> new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
            default -> throw new IllegalArgumentException(name);
        };
    }

    private static BusinessDayConvention convention(final int number) {
        return switch (number) {
            case 0 -> BusinessDayConvention.Following;
            case 1 -> BusinessDayConvention.ModifiedFollowing;
            case 2 -> BusinessDayConvention.Preceding;
            case 4 -> BusinessDayConvention.Unadjusted;
            default -> throw new IllegalArgumentException(String.valueOf(number));
        };
    }

    private static Frequency frequency(final JSONObject in, final String key) {
        return in.isNull(key) ? null : Frequency.valueOf(in.getInt(key));
    }

    private static StubIndexSelection selection(final String kind, final IborIndex first, final IborIndex second) {
        return switch (kind) {
            case "none" -> new StubIndexSelection();
            case "closest" -> new StubIndexSelection(StubIndexSelection.Convention.ClosestIndex,
                    List.of(first, second));
            case "interpolated" -> new StubIndexSelection(StubIndexSelection.Convention.Interpolated,
                    List.of(first, second));
            default -> throw new IllegalArgumentException(kind);
        };
    }

    private RateHelper make(final JSONObject in, final Handle<YieldTermStructure> discount) {
        final Handle<Quote> q = new Handle<>(new SimpleQuote(0.0));
        final Period tenor = new Period(in.getInt("months"), TimeUnit.Months);
        final Calendar calendar = calendar(in.getString("calendar"));
        final BusinessDayConvention convention = convention(in.getInt("convention"));
        final boolean endOfMonth = in.getBoolean("end_of_month");
        final boolean overnight = in.getBoolean("overnight");
        final IborIndex base = overnight ? estr : base3M;
        final IborIndex quote = overnight ? sofr : quote3M;
        final boolean collateralOnBase = in.getBoolean("collateral_on_base");
        final boolean basisOnBase = in.getBoolean("basis_on_base");
        final Frequency frequency = frequency(in, "frequency");
        final Frequency quoteFrequency = frequency(in, "quote_frequency");
        final int lag = in.getInt("lag");
        final Boolean indexed = in.isNull("indexed") ? null : (Boolean) in.getBoolean("indexed");
        final StubIndexSelection baseStubs = selection(in.getJSONArray("stubs").getString(0), base1M, base3M);
        final StubIndexSelection quoteStubs = selection(in.getJSONArray("stubs").getString(1), quote1M, quote3M);
        return switch (in.getString("kind")) {
            case "const_basis" -> new ConstNotionalCrossCurrencyBasisSwapRateHelper(q, tenor, 2, calendar, convention,
                    endOfMonth, base, quote, discount, collateralOnBase, basisOnBase, frequency, lag, quoteFrequency,
                    indexed, in.getBoolean("lag_on_exchanges"), baseStubs, quoteStubs);
            case "mtm_basis" -> new MtMCrossCurrencyBasisSwapRateHelper(q, tenor, 2, calendar, convention, endOfMonth,
                    base, quote, discount, collateralOnBase, basisOnBase, in.getBoolean("base_resettable"), frequency,
                    lag, quoteFrequency, in.getInt("fixing_days"), calendar(in.getString("fixing_calendar")), indexed,
                    baseStubs, quoteStubs);
            case "fixed_float" -> new ConstNotionalCrossCurrencySwapRateHelper(q, tenor, 2, calendar, convention,
                    endOfMonth, Frequency.Semiannual, new Thirty360(Thirty360.Convention.BondBasis), base, discount,
                    collateralOnBase, lag, indexed, frequency, baseStubs);
            default -> throw new IllegalArgumentException(in.toString());
        };
    }

    private RateHelper make(final JSONObject in) {
        return make(in, collateral);
    }

    private static CrossCurrencySwap swap(final RateHelper helper) {
        if (helper instanceof final ConstNotionalCrossCurrencyBasisSwapRateHelper c) {
            return c.swap();
        }
        if (helper instanceof final MtMCrossCurrencyBasisSwapRateHelper m) {
            return m.swap();
        }
        return ((ConstNotionalCrossCurrencySwapRateHelper) helper).swap();
    }

    private static List<String> cases(final String prefix) {
        return REFERENCE.caseNames().stream().filter(name -> name.startsWith(prefix)).toList();
    }

    private static JSONObject inputs(final String name) {
        return REFERENCE.getCase(name).inputs();
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private void checkHelper(final String name, final JSONObject cpp, final RateHelper helper) {
        check.dates(name + ": dates", cpp.get("dates"), () -> List.of(helper.earliestDate(), helper.maturityDate(),
                helper.latestRelevantDate(), helper.pillarDate(), helper.latestDate()));
        check.value(name + ": quote", cpp.get("quote"), helper::impliedQuote);
        checkSwap(name + ", swap", cpp.getJSONObject("swap"), helper);
    }

    private void checkSwap(final String name, final JSONObject cpp, final RateHelper helper) {
        final CrossCurrencySwap swap = swap(helper);
        check.value(name + ": NPV", cpp.get("npv"), swap::NPV);
        check.values(name + ": fair", cpp.get("fair"), () -> switch (swap) {
            case final ConstNotionalCrossCurrencyBasisSwap c -> new double[] {c.fairPaySpread(), c.fairRecSpread()};
            case final MtMCrossCurrencyBasisSwap m -> new double[] {m.fairFxBaseSpread(), m.fairFxQuoteSpread()};
            case final ConstNotionalCrossCurrencyFixedVsFloatingSwap f ->
                new double[] {f.fairRate(), f.fairSpread()};
            default -> throw new IllegalStateException(name);
        });
        final boolean resets = swap instanceof MtMCrossCurrencyBasisSwap;
        if (resets) {
            final MtMCrossCurrencyBasisSwapRateHelper mtm = (MtMCrossCurrencyBasisSwapRateHelper) helper;
            final MtMCrossCurrencyBasisSwap s = mtm.swap();
            check.values(name + ": rates", cpp.get("rates"), s::fxResetRates);
            check.values(name + ": notionals", cpp.get("notionals"), s::fxResetNotionals);
            check.same(name + ": fixing days", cpp.get("fixing_days").toString(),
                    () -> "[" + mtm.fxResetFixingDays() + "," + s.fxResetFixingDays() + "]");
            check.same(name + ": no calendar", cpp.get("no_calendar").toString(),
                    () -> "[" + mtm.fxResetFixingCalendar().empty() + "," + s.fxResetFixingCalendar().empty() + "]");
        }
        final JSONArray legs = cpp.getJSONArray("legs");
        assertEquals(name + ": number of legs", legs.length(), swap.numberOfLegs());
        for (int i = 0; i < legs.length(); i++) {
            final int legNo = i;
            final String what = name + ", leg " + i;
            final JSONObject leg = legs.getJSONObject(i);
            check.same(what + ": payer", leg.get("payer"), () -> swap.payer(legNo));
            check.same(what + ": currency", leg.get("currency"),
                    () -> swap.legCurrency(legNo).empty() ? "" : swap.legCurrency(legNo).code());
            check.value(what + ": NPV", leg.get("npv"), () -> swap.legNPV(legNo));
            check.value(what + ": BPS", leg.get("bps"), () -> swap.legBPS(legNo));
            final JSONArray flows = leg.getJSONArray("flows");
            assertEquals(what + ": number of flows", flows.length(), swap.leg(i).size());
            for (int j = 0; j < flows.length(); j++) {
                final CashFlow flow = swap.leg(i).get(j);
                check.date(what + ", flow " + j + ": date", flows.getJSONArray(j).get(0), flow::date);
                if (!resets) { // the flows of the other swap have no pricer outside of its engine
                    check.value(what + ", flow " + j + ": amount", flows.getJSONArray(j).get(1), flow::amount);
                }
            }
        }
    }

    @Test
    public void quotesAndSwaps() {
        for (final String name : cases("quote/")) {
            if (name.startsWith("quote/globally indexed")) {
                IborCoupon.Settings.getInstance().createIndexedCoupons();
            } else {
                IborCoupon.Settings.getInstance().createAtParCoupons();
            }
            final RateHelper helper = make(inputs(name));
            helper.setTermStructure(solved);
            checkHelper(name, expected(name), helper);
        }
        check.assertNoDifference();
    }

    @Test
    public void swapsAfterAChangeOfTheEvaluationDate() {
        for (final String name : cases("moved/")) {
            settings.setEvaluationDate(TODAY.clone());
            final RateHelper helper = make(inputs(name));
            helper.setTermStructure(solved);
            helper.impliedQuote();
            final CrossCurrencySwap before = swap(helper);
            settings.setEvaluationDate(TODAY.add(40));
            checkHelper(name, expected(name), helper);
            check.same(name + ": another swap", true, () -> swap(helper) != before);
        }
        check.assertNoDifference();
    }

    @Test
    public void observedIndexes() {
        for (final String name : cases("observed/")) {
            final JSONObject cpp = expected(name);
            final RateHelper helper = make(inputs(name));
            final Flag flag = new Flag();
            helper.addObserver(flag);
            final Map<String, IborIndex> indexes = new LinkedHashMap<>();
            indexes.put("base index", base3M);
            indexes.put("quote index", quote3M);
            indexes.put("base candidate", base1M);
            indexes.put("quote candidate", quote1M);
            indexes.put("other index", estr);
            indexes.forEach((source, index) -> {
                flag.lower();
                index.notifyObservers();
                check.same(name + ": " + source, cpp.get(source), flag::isUp);
            });
            flag.lower();
            collateral.currentLink().notifyObservers();
            check.same(name + ": collateral", cpp.get("collateral"), flag::isUp);
        }
        check.assertNoDifference();
    }

    @Test
    public void messagesWithoutCurves() {
        for (final String name : cases("error/")) {
            final JSONObject cpp = expected(name);
            final RateHelper noCurve = make(inputs(name));
            final RateHelper noCollateral = make(inputs(name), new Handle<>());
            noCollateral.setTermStructure(solved);
            check.error(name + ": no curve", cpp.get("no curve"), noCurve::impliedQuote);
            check.error(name + ": no curve, swap", cpp.get("no curve, swap"), () -> swap(noCurve).NPV());
            check.error(name + ": no collateral", cpp.get("no collateral"), noCollateral::impliedQuote);
            check.error(name + ": no collateral, swap", cpp.get("no collateral, swap"),
                    () -> swap(noCollateral).NPV());
        }
        check.assertNoDifference();
    }

    @Test
    public void refusedTerms() {
        for (final String name : cases("refused/")) {
            final Object message = expected(name).get("message");
            final Runnable attempt = () -> {
                if (name.equals("refused/no floating index")) {
                    new ConstNotionalCrossCurrencySwapRateHelper(new Handle<Quote>(new SimpleQuote(0.0)),
                            new Period(5, TimeUnit.Years), 2, new Target(), BusinessDayConvention.Following, false,
                            Frequency.Annual, new Actual365Fixed(), null, collateral, true);
                } else {
                    final RateHelper helper = make(inputs(name));
                    helper.setTermStructure(solved);
                    helper.impliedQuote();
                }
            };
            if (message.equals("no error")) {
                attempt.run();
            } else {
                check.error(name, message, attempt);
            }
        }
        check.assertNoDifference();
    }
}
