package org.jquantlib.testsuite.instruments;

import java.util.function.UnaryOperator;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.OvernightIndexedSwapIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.instruments.MakeSwaption;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Swap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.BlackSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * What {@link MakeSwaption} takes from the swap index: its curves, the overnight swap of an overnight index, and the
 * kind of ibor coupon asked for. Reference:
 * {@code migration-harness/cpp/probes/instruments/make_swaption_index_probe.cpp}.
 */
public class MakeSwaptionIndexTest {

    private static final Date TODAY = new Date(16, Month.March, 2024); // a Saturday
    private static final Period FIVE_YEARS = new Period(5, TimeUnit.Years);

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final ReferenceReader reference = ReferenceReader.load("instruments/make_swaption_index");
    private final ReferenceCheck check = new ReferenceCheck();

    private final Handle<YieldTermStructure> forward = flat(0.030);
    private final Handle<YieldTermStructure> discount = flat(0.055);

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private void compare(final String name, final SwapIndex index, final double strike,
            final UnaryOperator<MakeSwaption> set, final boolean byDate) {
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        final MakeSwaption maker = set.apply((byDate
                ? new MakeSwaption(index, new Date(17, Month.June, 2026), strike)
                : new MakeSwaption(index, new Period(2, TimeUnit.Years), strike)).withNominal(100.0)
                .withPricingEngine(new BlackSwaptionEngine(discount, 0.20)));
        if (cpp.has("error")) {
            check.error(name, cpp.get("error"), maker::value);
            return;
        }
        final Swaption swaption;
        try {
            swaption = maker.value();
        } catch (final RuntimeException e) {
            check.same(name, "a swaption", e::toString);
            return;
        }
        final VanillaSwap vanilla = swaption.underlying();
        final OvernightIndexedSwap overnight = swaption.underlyingOis();
        final Swap swap = vanilla != null ? vanilla : overnight;
        swap.setPricingEngine(new DiscountingSwapEngine(flat(0.040)));
        // first, because the engine of the swaption gives the swap its own curve
        check.value(name + " swap npv", cpp.get("swap_npv"), swap::NPV);
        check.value(name + " npv", cpp.get("npv"), swaption::NPV);
        check.date(name + " exercise", cpp.get("exercise"), () -> swaption.exercise().date(0));
        check.value(name + " fixed rate", cpp.get("fixed_rate"),
                () -> vanilla != null ? vanilla.fixedRate() : overnight.fixedRate());
        check.same(name + " type", cpp.get("type"),
                () -> (vanilla != null ? vanilla.type() : overnight.type()) == VanillaSwap.Type.Payer ? 1 : -1);
        check.date(name + " start", cpp.get("start"), swap::startDate);
        final Leg fixed = swap.leg(0);
        final Leg floating = swap.leg(1);
        check.dates(name + " fixed dates", cpp.getJSONArray("fixed_dates"),
                () -> fixed.stream().map(cf -> cf.date()).toList());
        check.dates(name + " floating dates", cpp.getJSONArray("floating_dates"),
                () -> floating.stream().map(cf -> cf.date()).toList());
        check.values(name + " floating amounts", cpp.getJSONArray("floating_amounts"),
                () -> floating.stream().mapToDouble(cf -> cf.amount()).toArray());
    }

    @Test
    public void matchesCpp() {
        final SwapIndex one = new EuriborSwapIsdaFixA(FIVE_YEARS, forward);
        final SwapIndex two = new EuriborSwapIsdaFixA(FIVE_YEARS, forward, discount);
        final SwapIndex empty = new EuriborSwapIsdaFixA(FIVE_YEARS, new Handle<YieldTermStructure>());
        final SwapIndex overnight = new OvernightIndexedSwapIndex("SofrSwap", FIVE_YEARS, 2, new USDCurrency(),
                new Sofr(forward));
        final double atm = Constants.NULL_REAL;
        compare("atm", one, atm, m -> m, false);
        compare("atm_two_curves", two, atm, m -> m, false);
        compare("atm_no_curve", empty, atm, m -> m, false);
        compare("strike_two_curves", two, 0.028, m -> m, false);
        compare("indexed_coupons", two, atm, m -> m.withIndexedCoupons(true), false);
        compare("par_coupons", two, atm, m -> m.withAtParCoupons(true), false);
        compare("receiver_by_date", two, atm, m -> m.withUnderlyingType(VanillaSwap.Type.Receiver), true);
        compare("exercise_date", two, 0.03, m -> m.withExerciseDate(new Date(1, Month.June, 2026)), true);
        compare("exercise_date_too_late", two, 0.03, m -> m.withExerciseDate(new Date(18, Month.June, 2026)), true);
        compare("exercise_calendar", two, atm,
                m -> m.withExerciseCalendar(new UnitedStates(UnitedStates.Market.GOVERNMENTBOND))
                        .withOptionConvention(BusinessDayConvention.Preceding), false);
        compare("overnight_atm", overnight, atm, m -> m, false);
        compare("overnight_receiver", overnight, 0.031, m -> m.withUnderlyingType(VanillaSwap.Type.Receiver), true);
        check.assertNoDifference();
    }
}
