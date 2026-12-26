/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencySwapRateHelper;
import org.jquantlib.experimental.termstructures.IborIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.MtMCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightIborBasisSwapRateHelper;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.Index;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.BMASwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.FraRateHelper;
import org.jquantlib.termstructures.yieldcurves.FuturesRateHelper;
import org.jquantlib.termstructures.yieldcurves.FxSwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.MultipleResetsSwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.OISRateHelper;
import org.jquantlib.termstructures.yieldcurves.OvernightIndexFutureRateHelper;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * What the rate helpers listen to, against C++. The curve under construction must not notify them, because the curve
 * would then start again. Reference:
 * {@code migration-harness/cpp/probes/termstructures/yield/rate_helper_notifications_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class RateHelperNotificationsTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/yield/rate_helper_notifications");

    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Date FIXING_DATE = new Date(9, 9, 2015);
    private static final Date START = new Date(18, 9, 2015);
    private static final Date END = new Date(18, 9, 2020);
    private static final Date DECEMBER = new Date(16, 12, 2015);
    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;
    private static final Frequency ANNUAL = Frequency.Annual;
    private static final Period FIVE_YEARS = new Period(5, TimeUnit.Years);
    private static final Period NOW = new Period(0, TimeUnit.Days);

    private final String name;

    public RateHelperNotificationsTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static final class Curve {
        final SimpleQuote rate = new SimpleQuote(0.02);
        final YieldTermStructure curve = new FlatForward(TODAY, new Handle<Quote>(rate), new Actual365Fixed());
        final Handle<YieldTermStructure> handle = new Handle<>(curve);
    }

    private static final class Market {
        final SimpleQuote first = new SimpleQuote(0.02);
        final SimpleQuote second = new SimpleQuote(0.001);
        final Handle<Quote> quote = new Handle<>(first);
        final Handle<Quote> other = new Handle<>(second);
        final Curve forwarding = new Curve();
        final Curve otherForwarding = new Curve();
        final Curve discount = new Curve();

        RateHelper helper(final String name) {
            final Calendar target = new Target();
            final DayCounter thirty360 = new Thirty360(Thirty360.Convention.BondBasis);
            final IborIndex euribor6 = new Euribor6M(forwarding.handle);
            final IborIndex euribor3 = new Euribor3M(otherForwarding.handle);
            final IborIndex libor = new USDLibor(new Period(3, TimeUnit.Months), otherForwarding.handle);
            final Estr estr = new Estr(forwarding.handle);
            return switch (name) {
                case "deposit" -> new DepositRateHelper(quote, euribor6);
                case "fra" -> new FraRateHelper(quote, new Period(3, TimeUnit.Months), euribor6);
                case "futures" -> new FuturesRateHelper(quote, DECEMBER, euribor3, other);
                case "swap" -> new SwapRateHelper(quote, FIVE_YEARS, target, ANNUAL,
                        BusinessDayConvention.Unadjusted, thirty360, euribor6, other, NOW, discount.handle);
                case "swap_without_discount" -> new SwapRateHelper(quote, FIVE_YEARS, target, ANNUAL,
                        BusinessDayConvention.Unadjusted, thirty360, euribor6);
                case "swap_dates" -> new SwapRateHelper(quote, START, END, target, ANNUAL,
                        BusinessDayConvention.Unadjusted, thirty360, euribor6, other, discount.handle,
                        Pillar.Choice.LastRelevantDate, new Date(), false, null, null, null);
                case "swap_index" -> new SwapRateHelper(quote, new EuriborSwapIsdaFixA(FIVE_YEARS, forwarding.handle),
                        other, NOW, discount.handle, Pillar.Choice.LastRelevantDate, new Date(), false, null, null);
                case "ois" -> new OISRateHelper(2, FIVE_YEARS, quote, estr, discount.handle, false, 0, FOLLOWING,
                        ANNUAL, new Calendar(), NOW, other, Pillar.Choice.LastRelevantDate, new Date(),
                        RateAveraging.Type.Compound);
                case "ois_dates" -> new OISRateHelper(START, END, quote, estr, discount.handle, false, 0, FOLLOWING,
                        ANNUAL, new Calendar(), other, Pillar.Choice.LastRelevantDate, new Date(),
                        RateAveraging.Type.Compound);
                case "multiple_resets" -> new MultipleResetsSwapRateHelper(2, FIVE_YEARS, quote, euribor3, 2,
                        discount.handle, RateAveraging.Type.Compound, 0.0, Frequency.NoFrequency, null,
                        BusinessDayConvention.ModifiedFollowing);
                case "overnight_future" -> new OvernightIndexFutureRateHelper(quote, DECEMBER, new Date(16, 3, 2016),
                        estr, other);
                case "bma_swap" -> new BMASwapRateHelper(quote, FIVE_YEARS, 1,
                        new UnitedStates(UnitedStates.Market.SETTLEMENT), new Period(3, TimeUnit.Months), FOLLOWING,
                        new Actual365Fixed(), new BMAIndex(forwarding.handle), libor);
                case "fx_swap" -> new FxSwapRateHelper(quote, other, new Period(1, TimeUnit.Years), 2, target,
                        FOLLOWING, false, true, discount.handle);
                case "deposit_date" -> new DepositRateHelper(quote, new Date(18, 9, 2015), euribor6);
                case "fra_dates" -> new FraRateHelper(quote, START, new Date(18, 3, 2016), euribor6,
                        Pillar.Choice.LastRelevantDate, new Date(), true);
                case "fx_swap_dates" -> new FxSwapRateHelper(quote, other, START, END, true, discount.handle);
                case "ibor_ibor_base" -> new IborIborBasisSwapRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING,
                        false, euribor3, euribor6, discount.handle, true);
                case "ibor_ibor_other" -> new IborIborBasisSwapRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING,
                        false, euribor3, euribor6, discount.handle, false);
                case "overnight_ibor" -> new OvernightIborBasisSwapRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING,
                        false, estr, euribor3, discount.handle);
                case "xccy_basis" -> new ConstNotionalCrossCurrencyBasisSwapRateHelper(quote, FIVE_YEARS, 2, target,
                        FOLLOWING, false, euribor3, libor, discount.handle, true, true);
                case "xccy_mtm_basis" -> new MtMCrossCurrencyBasisSwapRateHelper(quote, FIVE_YEARS, 2, target,
                        FOLLOWING, false, euribor3, libor, discount.handle, true, true, true);
                case "xccy_swap" -> new ConstNotionalCrossCurrencySwapRateHelper(quote, FIVE_YEARS, 2, target,
                        FOLLOWING, false, ANNUAL, thirty360, libor, discount.handle, true);
                default -> throw new IllegalArgumentException(name);
            };
        }
    }

    /** The index that gets a new fixing. */
    private static Index index(final String name) {
        return switch (name) {
            case "futures", "multiple_resets", "overnight_ibor", "xccy_basis", "xccy_mtm_basis" -> new Euribor3M();
            case "ois", "ois_dates", "overnight_future" -> new Estr();
            case "bma_swap" -> new BMAIndex();
            case "xccy_swap" -> new USDLibor(new Period(3, TimeUnit.Months));
            default -> new Euribor6M();
        };
    }

    @Test
    public void testNotifications() {
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        new Settings().setEvaluationDate(TODAY.clone());
        final Market m = new Market();
        final RateHelper helper = m.helper(name);
        final Flag flag = new Flag();
        helper.addObserver(flag);
        final JSONObject actual = new JSONObject();
        final Curve curve = new Curve();
        final Curve another = new Curve();
        event(actual, "curve", flag, () -> helper.setTermStructure(curve.curve));
        event(actual, "another_curve", flag, () -> helper.setTermStructure(another.curve));
        event(actual, "curve_moves", flag, () -> move(another.rate));
        event(actual, "quote", flag, () -> move(m.first));
        event(actual, "second_quote", flag, () -> move(m.second));
        event(actual, "forwarding", flag, () -> move(m.forwarding.rate));
        event(actual, "other_forwarding", flag, () -> move(m.otherForwarding.rate));
        event(actual, "discount", flag, () -> move(m.discount.rate));
        if (expected.has("fixing")) {
            event(actual, "fixing", flag, () -> index(name).addFixing(FIXING_DATE, 0.02));
        }
        event(actual, "evaluation_date", flag, () -> new Settings().setEvaluationDate(TODAY.add(1)));
        assertEquals(sorted(expected), sorted(actual));
    }

    private static void event(final JSONObject result, final String name, final Flag flag, final Runnable action) {
        flag.lower();
        action.run();
        result.put(name, flag.isUp());
    }

    private static void move(final SimpleQuote quote) {
        quote.setValue(quote.value() * 1.01);
    }

    private static String sorted(final JSONObject events) {
        final StringBuilder s = new StringBuilder();
        for (final String key : events.keySet().stream().sorted().toList()) {
            s.append(key).append('=').append(events.getBoolean(key)).append(' ');
        }
        return s.toString();
    }
}
