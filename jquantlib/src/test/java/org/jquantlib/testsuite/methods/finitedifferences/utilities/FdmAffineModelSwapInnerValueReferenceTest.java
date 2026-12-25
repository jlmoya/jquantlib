package org.jquantlib.testsuite.methods.finitedifferences.utilities;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpIterator;
import org.jquantlib.methods.finitedifferences.utilities.FdmAffineModelSwapInnerValue;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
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
import org.json.JSONArray;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * An overnight indexed swap keeps its payment lag and its fixing conventions when {@link FdmAffineModelSwapInnerValue}
 * rebuilds it, as in C++. Reference: {@code migration-harness/cpp/probes/python/methods_oisinnervalue.cpp}.
 */
public class FdmAffineModelSwapInnerValueReferenceTest {

    private static final Date TODAY = new Date(15, Month.January, 2024);
    private static final Date START = new Date(15, Month.January, 2025);

    private final Date savedDate = new Settings().evaluationDate().clone();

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

    @Test
    public void matchesCpp() {
        final Handle<YieldTermStructure> discount = flat(0.045);
        final Handle<YieldTermStructure> forward = flat(0.050);
        final Sofr index = new Sofr(forward);
        final Schedule schedule = new MakeSchedule().from(START).to(new Date(15, Month.January, 2027))
                .withTenor(new Period(1, TimeUnit.Years)).withCalendar(index.fixingCalendar())
                .withConvention(BusinessDayConvention.ModifiedFollowing).schedule();
        final double time = new Actual365Fixed().yearFraction(TODAY, START);

        final ReferenceReader reference = ReferenceReader.load("python/methods_oisinnervalue");
        final ReferenceCheck check = new ReferenceCheck();
        check.value("exercise time", reference.getCase("exercise_time").expectedRaw(), () -> time);
        for (final String name : reference.caseNames()) {
            if (name.equals("exercise_time")) {
                continue;
            }
            final OvernightIndexedSwap swap = new OvernightIndexedSwap(VanillaSwap.Type.Payer, 1000.0, schedule,
                    0.0480, new Actual365Fixed(), index, 0.0010, name.startsWith("payment") ? 2 : 0,
                    BusinessDayConvention.ModifiedFollowing,
                    name.equals("payment_calendar") ? new Target() : new Calendar(), name.endsWith("telescopic"),
                    name.startsWith("averaged") ? RateAveraging.Type.Simple : RateAveraging.Type.Compound,
                    Constants.NULL_NATURAL, name.equals("lockout") ? 20 : 0, false);
            final FdmMesherComposite mesher = new FdmMesherComposite(new Uniform1dMesher(-0.04, 0.04, 5));
            final FdmAffineModelSwapInnerValue<HullWhite> calculator = new FdmAffineModelSwapInnerValue<>(
                    new HullWhite(discount, 0.05, 0.0075), new HullWhite(forward, 0.05, 0.0075), swap,
                    Map.of(time, START), mesher, 0);
            check.values(name, (JSONArray) reference.getCase(name).expectedRaw(), () -> {
                final List<Double> values = new ArrayList<>();
                for (final FdmLinearOpIterator point : mesher.layout()) {
                    values.add(calculator.innerValue(point, time));
                }
                return values.stream().mapToDouble(Double::doubleValue).toArray();
            });
        }
        check.assertNoDifference();
    }
}
