/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.function.BiConsumer;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencySwapRateHelper;
import org.jquantlib.experimental.termstructures.IborIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.MtMCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightIndexedFundingRateHelper;
import org.jquantlib.experimental.termstructures.OvernightOvernightBasisSwapRateHelper;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.Euribor1M;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.Index;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.BMASwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.BondHelper;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.FixedRateBondHelper;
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
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * What the rate helpers listen to, against C++. The curve under construction must not notify them, because the curve
 * would then start again. The same for the swap, the future or the bond of a helper. Reference:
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
    private static final String INSTRUMENT_OF = "instrument of ";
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
                case "overnight_overnight" -> new OvernightOvernightBasisSwapRateHelper(quote, FIVE_YEARS, 2, target,
                        FOLLOWING, false, new Eonia(otherForwarding.handle), estr, discount.handle, false);
                case "bond" -> new FixedRateBondHelper(quote, 2, 100.0,
                        new MakeSchedule().from(START).to(END).withFrequency(ANNUAL).withCalendar(target).schedule(),
                        new double[] {0.03}, thirty360);
                // only a candidate for the stubs has the forwarding curve and the new fixing
                case "ibor_ibor_stub" -> {
                    final IborIndex sixMonths = new Euribor6M(otherForwarding.handle);
                    yield new IborIborBasisSwapRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING, false,
                            new Euribor3M(), sixMonths, discount.handle, true, true, DateGeneration.Rule.Backward, 0,
                            new StubIndexSelection(),
                            new StubIndexSelection(StubIndexSelection.Convention.ClosestIndex,
                                    List.of(new Euribor1M(forwarding.handle), sixMonths)));
                }
                case "funding" -> new OvernightIndexedFundingRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING,
                        false, estr, new Period(3, TimeUnit.Months), new Actual365Fixed());
                case "funding_dates" -> new OvernightIndexedFundingRateHelper(quote, START, END, target, FOLLOWING,
                        false, estr, new Period(3, TimeUnit.Months), new Actual365Fixed());
                default -> throw new IllegalArgumentException(name);
            };
        }
    }

    /** The swap, the future or the bond of a helper. */
    private static Instrument instrument(final RateHelper helper) {
        return switch (helper) {
            case final SwapRateHelper h -> h.swap();
            case final OISRateHelper h -> h.swap();
            case final MultipleResetsSwapRateHelper h -> h.swap();
            case final BMASwapRateHelper h -> h.swap();
            case final OvernightIndexFutureRateHelper h -> h.future();
            case final BondHelper h -> h.bond();
            case final IborIborBasisSwapRateHelper h -> h.swap();
            case final OvernightIborBasisSwapRateHelper h -> h.swap();
            case final OvernightOvernightBasisSwapRateHelper h -> h.swap();
            case final OvernightIndexedFundingRateHelper h -> h.swap();
            case final ConstNotionalCrossCurrencyBasisSwapRateHelper h -> h.swap();
            case final MtMCrossCurrencyBasisSwapRateHelper h -> h.swap();
            case final ConstNotionalCrossCurrencySwapRateHelper h -> h.swap();
            default -> throw new IllegalArgumentException(helper.getClass().getName());
        };
    }

    /** The index that gets a new fixing. */
    private static Index index(final String name) {
        return switch (name) {
            case "futures", "multiple_resets", "overnight_ibor", "xccy_basis", "xccy_mtm_basis" -> new Euribor3M();
            case "ois", "ois_dates", "overnight_future", "overnight_overnight", "funding", "funding_dates" ->
                    new Estr();
            case "ibor_ibor_stub" -> new Euribor1M();
            case "bma_swap" -> new BMAIndex();
            case "xccy_swap" -> new USDLibor(new Period(3, TimeUnit.Months));
            default -> new Euribor6M();
        };
    }

    @After
    public void forgetFixings() {
        IndexManager.getInstance().clearHistories();
    }

    @Test
    public void testNotifications() {
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        new Settings().setEvaluationDate(TODAY.clone());
        if (name.startsWith(INSTRUMENT_OF)) {
            checkInstrument(expected, name.substring(INSTRUMENT_OF.length()));
        } else if (name.equals("convexity linked later")) {
            checkConvexityLinkedLater(expected);
        } else {
            checkHelper(expected);
        }
    }

    private void checkHelper(final JSONObject expected) {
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

    /** The instrument keeps its value while the curve moves, until the helper is asked for its quote. */
    private static void checkInstrument(final JSONObject expected, final String helperName) {
        // for the swap that starts tomorrow
        new USDLibor(new Period(3, TimeUnit.Months)).addFixing(TODAY.sub(1), 0.02);
        final Market m = new Market();
        final RateHelper helper = m.helper(helperName);
        final Curve curve = new Curve();
        helper.setTermStructure(curve.curve);
        final Instrument instrument = instrument(helper);
        final Flag flag = new Flag();
        instrument.addObserver(flag);

        final JSONObject events = expected.getJSONObject("notified");
        final JSONObject values = expected.getJSONObject("values");
        final JSONObject actual = new JSONObject();
        // an instrument passes on what it hears only after it was calculated
        final BiConsumer<String, Runnable> notified = (event, change) -> {
            helper.impliedQuote();
            instrument.NPV();
            event(actual, event, flag, change);
        };
        notified.accept("curve_moves", () -> {
            checkValue(values, "npv", instrument);
            move(curve.rate);
            checkValue(values, "npv_when_the_curve_has_moved", instrument);
        });
        helper.impliedQuote();
        checkValue(values, "npv_after_implied_quote", instrument);
        notified.accept("quote", () -> move(m.first));
        notified.accept("second_quote", () -> move(m.second));
        notified.accept("forwarding", () -> move(m.forwarding.rate));
        notified.accept("other_forwarding", () -> move(m.otherForwarding.rate));
        notified.accept("discount", () -> move(m.discount.rate));
        if (events.has("fixing")) {
            notified.accept("fixing", () -> index(helperName).addFixing(FIXING_DATE, 0.02));
        }
        notified.accept("evaluation_date", () -> new Settings().setEvaluationDate(TODAY.add(1)));
        assertEquals(sorted(events), sorted(actual));
    }

    private static void checkConvexityLinkedLater(final JSONObject expected) {
        final Market m = new Market();
        final RelinkableHandle<Quote> convexity = new RelinkableHandle<>();
        final RateHelper helper = new OvernightIndexFutureRateHelper(m.quote, DECEMBER, new Date(16, 3, 2016),
                new Estr(m.forwarding.handle), convexity);
        helper.setTermStructure(new Curve().curve);
        final Flag flag = new Flag();
        helper.addObserver(flag);
        final JSONObject values = expected.getJSONObject("values");
        final JSONObject actual = new JSONObject();
        final double before = values.getDouble("implied_quote");
        assertEquals(before, helper.impliedQuote(), 1.0e-12 * before);
        event(actual, "linked", flag, () -> convexity.linkTo(m.second));
        final double linked = values.getDouble("implied_quote_when_linked");
        assertEquals(linked, helper.impliedQuote(), 1.0e-12 * linked);
        event(actual, "second_quote", flag, () -> move(m.second));
        assertEquals(sorted(expected.getJSONObject("notified")), sorted(actual));
    }

    /** The values are what is left of flows of 100. */
    private static void checkValue(final JSONObject values, final String key, final Instrument instrument) {
        assertTight(key, values.getDouble(key), instrument.NPV(), 1.0e-12 * 100.0);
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
