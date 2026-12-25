package org.jquantlib.testsuite.pricingengines.swaption;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swaption.FdG2SwaptionEngine;
import org.jquantlib.pricingengines.swaption.FdHullWhiteSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Finite-difference swaption engines whose index forecasts from another curve than the model discounts with, against
 * C++. Reference: {@code migration-harness/cpp/probes/pricingengines/fd_swaption_two_curves_probe.cpp}.
 */
public class FdSwaptionEngineTwoCurvesTest {

    private static final Date TODAY = new Date(15, Month.January, 2024);

    private final Date savedDate = new Settings().evaluationDate().clone();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Handle<YieldTermStructure> flat(final double rate, final DayCounter dc) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, dc));
    }

    private static Schedule schedule(final int months) {
        return new MakeSchedule().from(new Date(15, Month.January, 2025)).to(new Date(15, Month.January, 2028))
                .withTenor(new Period(months, TimeUnit.Months)).withCalendar(new Target())
                .withConvention(BusinessDayConvention.ModifiedFollowing).schedule();
    }

    @Test
    public void matchesCpp() {
        final Handle<YieldTermStructure> discount = flat(0.045, new Actual365Fixed());
        final HullWhite hullWhite = new HullWhite(discount, 0.05, 0.0075);
        final G2 g2 = new G2(discount, 0.05, 0.0075, 0.10, 0.0060, -0.6);
        final ReferenceReader reference = ReferenceReader.load("pricingengines/fd_swaption_two_curves");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            final Handle<YieldTermStructure> forward = name.equals("payer_one_curve") ? discount
                    : flat(0.050, name.equals("other_day_counter") ? new Actual360() : new Actual365Fixed());
            final VanillaSwap.Type type = name.endsWith("receiver")
                    ? VanillaSwap.Type.Receiver : VanillaSwap.Type.Payer;
            final Date first = new Date(13, Month.January, 2025);
            final Exercise exercise = name.endsWith("bermudan")
                    ? new BermudanExercise(new Date[] {first, new Date(13, Month.January, 2026)})
                    : new EuropeanExercise(first);
            final Swaption swaption;
            if (name.startsWith("overnight")) {
                swaption = new Swaption(new OvernightIndexedSwap(type, 1000.0, schedule(12), 0.048,
                        new Actual365Fixed(), new Sofr(forward), 0.001, 2, BusinessDayConvention.Following,
                        new Calendar(), false, RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false),
                        exercise);
            } else {
                swaption = new Swaption(new VanillaSwap(type, 1000.0, schedule(12), 0.048,
                        new Thirty360(Thirty360.Convention.BondBasis), schedule(6),
                        new Euribor(new Period(6, TimeUnit.Months), forward), 0.001, new Actual360()), exercise);
            }
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            compare(check, name + " hull_white", cpp.get("hull_white"), swaption,
                    new FdHullWhiteSwaptionEngine(hullWhite, 20, 25));
            compare(check, name + " g2", cpp.get("g2"), swaption, new FdG2SwaptionEngine(g2, 10, 11, 9));
        }
        check.assertNoDifference();
    }

    private static void compare(final ReferenceCheck check, final String what, final Object cpp,
            final Swaption swaption, final PricingEngine engine) {
        if (cpp instanceof String) {
            check.error(what, cpp, () -> {
                swaption.setPricingEngine(engine);
                swaption.NPV();
            });
        } else {
            check.value(what, cpp, () -> {
                swaption.setPricingEngine(engine);
                return swaption.NPV();
            });
        }
    }
}
