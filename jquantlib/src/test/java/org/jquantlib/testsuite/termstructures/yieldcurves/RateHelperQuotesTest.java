/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.FraRateHelper;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Dates and implied quotes of deposit, FRA and swap helpers for each argument of their constructors, and the arguments
 * they refuse, against C++. Reference:
 * {@code migration-harness/cpp/probes/termstructures/yield/rate_helper_quotes_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class RateHelperQuotesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/yield/rate_helper_quotes");

    private static final Date TODAY = new Date(26, 6, 2015);
    private static final Date PILLAR = new Date(15, 11, 2015);
    private static final Date SWAP_PILLAR = new Date(15, 11, 2016);
    private static final Date LATE = new Date(15, 1, 2030);
    private static final Date NONE = new Date();
    private static final Pillar.Choice MATURITY = Pillar.Choice.MaturityDate;
    private static final Pillar.Choice RELEVANT = Pillar.Choice.LastRelevantDate;
    private static final Pillar.Choice CUSTOM = Pillar.Choice.CustomDate;
    private static final BusinessDayConvention MODIFIED = BusinessDayConvention.ModifiedFollowing;
    private static final BusinessDayConvention UNADJUSTED = BusinessDayConvention.Unadjusted;
    private static final Period NOW = new Period(0, TimeUnit.Days);

    private final String name;

    private final Calendar target = new Target();
    private final DayCounter act365 = new Actual365Fixed();
    private final IborIndex euribor = new Euribor6M();
    private final Handle<Quote> rate = new Handle<>(new SimpleQuote(0.02));
    private final Handle<Quote> spread = new Handle<>(new SimpleQuote(0.003));
    private final Handle<Quote> noSpread = new Handle<>();
    private final Handle<YieldTermStructure> own = new Handle<>();
    private final Handle<YieldTermStructure> discount = new Handle<>(new FlatForward(TODAY, 0.05, act365));

    public RateHelperQuotesTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private RateHelper swap(final Handle<Quote> spread, final Period forward,
            final Handle<YieldTermStructure> discount, final Integer settlementDays, final Pillar.Choice pillar,
            final Date pillarDate, final boolean endOfMonth, final Boolean indexed,
            final BusinessDayConvention floatConvention, final Frequency frequency) {
        return new SwapRateHelper(rate, new Period(2, TimeUnit.Years), target, frequency, UNADJUSTED,
                new Thirty360(Thirty360.Convention.BondBasis), euribor, spread, forward, discount, settlementDays,
                pillar, pillarDate, endOfMonth, indexed, floatConvention, null);
    }

    private RateHelper swap(final Pillar.Choice pillar, final Date pillarDate) {
        return swap(noSpread, NOW, own, null, pillar, pillarDate, false, null, null, Frequency.Annual);
    }

    private RateHelper dated(final Frequency frequency, final Handle<YieldTermStructure> discount,
            final Pillar.Choice pillar, final Date pillarDate, final boolean endOfMonth, final Boolean indexed,
            final BusinessDayConvention floatConvention) {
        return new SwapRateHelper(rate, new Date(31, 7, 2015), new Date(31, 7, 2018), target, frequency, UNADJUSTED,
                new Thirty360(Thirty360.Convention.BondBasis), euribor, spread, discount, pillar, pillarDate,
                endOfMonth, indexed, floatConvention, null);
    }

    private RateHelper helper() {
        final Frequency annual = Frequency.Annual;
        final Period fiveWeeks = new Period(5, TimeUnit.Weeks);
        final SwapIndex index = new EuriborSwapIsdaFixA(new Period(3, TimeUnit.Years));
        return switch (name) {
            case "deposit" -> new DepositRateHelper(rate, euribor);
            case "deposit_no_index" -> new DepositRateHelper(rate, new Period(6, TimeUnit.Months), 2, target, MODIFIED,
                    true, act365);
            case "deposit_past_fixing" -> new DepositRateHelper(rate, new Date(10, 6, 2015), euribor);
            case "deposit_missing_fixing" -> new DepositRateHelper(rate, new Date(11, 6, 2015), euribor);
            case "fra" -> new FraRateHelper(rate, 3, euribor);
            case "fra_maturity" -> new FraRateHelper(rate, 3, euribor, MATURITY, NONE, true);
            case "fra_par" -> new FraRateHelper(rate, 3, euribor, RELEVANT, NONE, false);
            case "fra_months" -> new FraRateHelper(rate, 3, 9, 2, target, MODIFIED, true, act365);
            case "fra_months_custom" -> new FraRateHelper(rate, 3, 9, 2, target, MODIFIED, true, act365, CUSTOM,
                    PILLAR, false);
            case "fra_months_reversed" -> new FraRateHelper(rate, 9, 9, 2, target, MODIFIED, true, act365);
            case "fra_period" -> new FraRateHelper(rate, fiveWeeks, 6, 2, target, MODIFIED, true, act365, MATURITY,
                    NONE, false);
            case "fra_period_index" -> new FraRateHelper(rate, fiveWeeks, euribor, CUSTOM, PILLAR, true);
            case "fra_custom_too_early" -> new FraRateHelper(rate, 6, euribor, CUSTOM, PILLAR, true);
            case "fra_custom_too_late" -> new FraRateHelper(rate, 6, euribor, CUSTOM, LATE, true);
            case "fra_imm" -> new FraRateHelper(rate, 1, 3, euribor, RELEVANT, NONE, true);
            case "fra_imm_maturity" -> new FraRateHelper(rate, 2, 3, euribor, MATURITY, NONE, false);
            case "fra_dates" -> new FraRateHelper(rate, new Date(17, 8, 2015), new Date(15, 2, 2016), euribor,
                    RELEVANT, NONE, true);
            case "fra_past_fixing" -> new FraRateHelper(rate, new Date(12, 6, 2015), new Date(14, 12, 2015), euribor,
                    RELEVANT, NONE, true);
            case "fra_missing_fixing" -> new FraRateHelper(rate, new Date(15, 6, 2015), new Date(15, 12, 2015),
                    euribor, RELEVANT, NONE, true);
            case "swap" -> swap(RELEVANT, NONE);
            case "swap_spread_forward" -> swap(spread, new Period(3, TimeUnit.Months), own, null, RELEVANT, NONE,
                    false, null, null, annual);
            case "swap_discount" -> swap(noSpread, NOW, discount, null, RELEVANT, NONE, false, null, null, annual);
            case "swap_settlement_days" -> swap(noSpread, NOW, own, 5, RELEVANT, NONE, false, null, null, annual);
            case "swap_maturity" -> swap(MATURITY, NONE);
            case "swap_custom" -> swap(CUSTOM, SWAP_PILLAR);
            case "swap_custom_too_early" -> swap(CUSTOM, TODAY);
            case "swap_custom_too_late" -> swap(CUSTOM, LATE);
            case "swap_end_of_month" -> swap(noSpread, NOW, own, null, RELEVANT, NONE, true, null, null, annual);
            case "swap_indexed" -> swap(noSpread, NOW, own, null, RELEVANT, NONE, false, true, null, annual);
            case "swap_at_par" -> swap(noSpread, NOW, own, null, RELEVANT, NONE, false, false, null, annual);
            case "swap_float_convention" -> swap(noSpread, new Period(2, TimeUnit.Months), own, null, RELEVANT, NONE,
                    false, null, UNADJUSTED, annual);
            case "swap_once" -> swap(noSpread, NOW, own, null, RELEVANT, NONE, false, null, null, Frequency.Once);
            case "dates" -> dated(annual, own, RELEVANT, NONE, false, null, null);
            case "dates_all" -> dated(Frequency.Semiannual, discount, CUSTOM, SWAP_PILLAR, true, true,
                    BusinessDayConvention.Following);
            case "dates_once" -> dated(Frequency.Once, own, RELEVANT, NONE, false, null, null);
            case "swap_index" -> new SwapRateHelper(rate, index);
            case "swap_index_all" -> new SwapRateHelper(rate, index, spread, new Period(1, TimeUnit.Months), discount,
                    CUSTOM, SWAP_PILLAR, true, true, null);
            default -> throw new IllegalArgumentException(name);
        };
    }

    @Test
    public void testAgainstCpp() {
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        new Settings().setEvaluationDate(TODAY.clone());
        euribor.addFixing(new Date(10, 6, 2015), 0.0123);
        final RateHelper helper;
        final double impliedQuote;
        try {
            helper = helper();
            helper.setTermStructure(new FlatForward(TODAY, 0.02, act365));
            impliedQuote = helper.impliedQuote();
        } catch (final LibraryException e) {
            assertEquals(expected.optString("throws", "no exception"), e.getMessage());
            return;
        }
        if (expected.has("throws")) {
            fail("C++ refuses this: " + expected.getString("throws"));
        }
        assertEquals("earliest date", expected.getLong("earliestDate"), helper.earliestDate().serialNumber());
        assertEquals("maturity", expected.getLong("maturityDate"), helper.maturityDate().serialNumber());
        assertEquals("latest relevant date", expected.getLong("latestRelevantDate"),
                helper.latestRelevantDate().serialNumber());
        assertEquals("pillar", expected.getLong("pillarDate"), helper.pillarDate().serialNumber());
        assertEquals("latest date", expected.getLong("latestDate"), helper.latestDate().serialNumber());
        final double quote = expected.getDouble("impliedQuote");
        assertTrue("implied quote: expected " + quote + ", is " + impliedQuote,
                Tolerance.tight(impliedQuote, quote));
    }
}
